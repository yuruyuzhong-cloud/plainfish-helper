package io.github.plainfish.a11y

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import io.github.plainfish.common.PixelSource
import io.github.plainfish.common.RgbaPixelSource

object ScreenCaptureHub {
    private val lock = Any()
    @Volatile var isRunning: Boolean = false
        private set
    @Volatile var lastError: String? = null
        private set

    private var cachedBytes: ByteArray? = null
    private var cachedW = 0
    private var cachedH = 0
    private var cachedRowStride = 0
    private var cachedPixelStride = 4
    private var frameCount = 0L
    @Volatile private var lastUpdateAt = 0L
    @Volatile private var reader: ImageReader? = null
    private val readerLock = Any()

    fun attachReader(r: ImageReader?) {
        reader = r
    }

    /** Milliseconds since the cached frame was last replaced by a captured image. */
    fun frameAgeMs(): Long {
        val t = lastUpdateAt
        if (t == 0L) return Long.MAX_VALUE
        return android.os.SystemClock.elapsedRealtime() - t
    }

    fun framesSeen(): Long = synchronized(lock) { frameCount }

    /**
     * Pull the newest image directly from the reader.
     * The listener normally does this, but if it ever misses a callback the queue fills
     * (maxImages = 2) and the virtual display stops delivering frames, leaving a stale cache.
     */
    fun pullLatest() {
        val r = reader ?: return
        synchronized(readerLock) {
            var img: Image? = null
            try {
                img = r.acquireLatestImage()
                if (img != null) updateFromImage(img)
            } catch (_: Exception) {
            } finally {
                try { img?.close() } catch (_: Exception) {}
            }
        }
    }

    fun onImageAvailable(r: ImageReader) {
        synchronized(readerLock) {
            var img: Image? = null
            try {
                img = r.acquireLatestImage()
                if (img != null) updateFromImage(img)
            } catch (_: Exception) {
            } finally {
                try { img?.close() } catch (_: Exception) {}
            }
        }
    }

    private val stateListeners = java.util.concurrent.CopyOnWriteArrayList<(Boolean) -> Unit>()

    /** Notified (on the caller thread) whenever capture starts or stops, so the overlay can refresh its idle status. */
    fun addStateListener(l: (Boolean) -> Unit) {
        stateListeners.add(l)
    }

    fun removeStateListener(l: (Boolean) -> Unit) {
        stateListeners.remove(l)
    }

    private fun notifyState(running: Boolean) {
        for (l in stateListeners) {
            try { l(running) } catch (_: Exception) {}
        }
    }

    fun markStarted() {
        synchronized(lock) {
            isRunning = true
            lastError = null
        }
        notifyState(true)
    }

    fun markStopped(err: String? = null) {
        val wasRunning = isRunning
        synchronized(lock) {
            isRunning = false
            lastError = err
            cachedBytes = null
            cachedW = 0
            cachedH = 0
            lastUpdateAt = 0L
        }
        if (wasRunning) notifyState(false)
    }

    fun updateFromImage(image: Image) {
        val plane = image.planes[0]
        val buf = plane.buffer
        val w = image.width
        val h = image.height
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        // Some devices hand back a buffer whose position is not 0; read the whole plane.
        try { buf.rewind() } catch (_: Exception) {}
        val needed = buf.remaining()
        synchronized(lock) {
            var arr = cachedBytes
            if (arr == null || arr.size < needed) {
                arr = ByteArray(needed)
                cachedBytes = arr
            }
            buf.get(arr, 0, needed)
            cachedW = w
            cachedH = h
            cachedRowStride = rowStride
            cachedPixelStride = pixelStride
            frameCount++
            lastUpdateAt = android.os.SystemClock.elapsedRealtime()
        }
    }

    /** Returns an immutable snapshot of the latest captured RGBA frame, or null if none yet. */
    fun latestFrame(): PixelSource? {
        synchronized(lock) {
            val arr = cachedBytes ?: return null
            if (cachedW <= 0 || cachedH <= 0) return null
            val snap = arr.copyOf()
            return RgbaPixelSource(snap, cachedW, cachedH, cachedRowStride, cachedPixelStride)
        }
    }

    /**
     * Run vision against the latest frame without copying the full buffer.
     * The capture writer waits on the same lock, so the bytes stay stable while sampled.
     */
    fun <T> withLatestFrame(block: (PixelSource) -> T): T? {
        synchronized(lock) {
            val arr = cachedBytes ?: return null
            if (cachedW <= 0 || cachedH <= 0) return null
            return block(RgbaPixelSource(arr, cachedW, cachedH, cachedRowStride, cachedPixelStride))
        }
    }
}

class ScreenCaptureService : Service() {
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var bgThread: HandlerThread? = null
    private var bgHandler: Handler? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }

        // Android 14 requires startForeground with MEDIA_PROJECTION type BEFORE getMediaProjection
        startAsForeground()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }

        if (resultCode != Activity.RESULT_OK || data == null) {
            ScreenCaptureHub.markStopped("截屏授权无效")
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            stopCapture()
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(resultCode, data)
            if (mp == null) {
                ScreenCaptureHub.markStopped("无法创建截屏通道")
                stopSelf()
                return START_NOT_STICKY
            }
            mediaProjection = mp

            val ht = HandlerThread("plainfish-capture").also { it.start() }
            bgThread = ht
            val handler = Handler(ht.looper)
            bgHandler = handler

            // Android 14 requires registering a callback BEFORE createVirtualDisplay
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopCapture()
                    stopSelf()
                }
            }, handler)

            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val bounds = wm.maximumWindowMetrics.bounds
            val width = bounds.width()
            val height = bounds.height()
            val density = resources.displayMetrics.densityDpi

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            ScreenCaptureHub.attachReader(reader)
            reader.setOnImageAvailableListener({ r ->
                ScreenCaptureHub.onImageAvailable(r)
            }, handler)

            virtualDisplay = mp.createVirtualDisplay(
                "plainfish_cap",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler,
            )
            ScreenCaptureHub.markStarted()
        } catch (e: Exception) {
            ScreenCaptureHub.markStopped("截屏启动失败: " + (e.message ?: e.javaClass.simpleName))
            stopCapture()
            stopSelf()
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    private fun stopCapture() {
        ScreenCaptureHub.attachReader(null)
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { imageReader?.close() } catch (_: Exception) {}
        imageReader = null
        try { mediaProjection?.stop() } catch (_: Exception) {}
        mediaProjection = null
        try { bgThread?.quitSafely() } catch (_: Exception) {}
        bgThread = null
        bgHandler = null
        if (ScreenCaptureHub.isRunning) {
            ScreenCaptureHub.markStopped(null)
        }
    }

    private fun startAsForeground() {
        val channelId = "fishing_capture"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "普通钓鱼截屏", NotificationManager.IMPORTANCE_LOW)
        )
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("快来当领主钓鱼助手·无障碍")
            .setContentText("高速截屏运行中")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(pi)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(41, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(41, n)
        }
    }

    companion object {
        const val ACTION_START = "io.github.plainfish.a11y.START_CAPTURE"
        const val ACTION_STOP = "io.github.plainfish.a11y.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"
    }
}
