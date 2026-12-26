package io.github.plainfish.shizuku

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import io.github.plainfish.common.BotAction
import io.github.plainfish.common.BotEngine
import io.github.plainfish.common.CoordMapper
import io.github.plainfish.common.FishingVision
import java.util.concurrent.Executors

class FishingOverlayService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var mapper: CoordMapper
    private lateinit var vision: FishingVision
    private lateinit var engine: BotEngine
    private var overlay: View? = null
    private var chrome: io.github.plainfish.common.OverlayChrome? = null
    private var overlayHost: io.github.plainfish.common.OverlayBlurHost? = null
    private var statusTv: TextView? = null
    private var loopStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        mapper = CoordMapper()
        vision = FishingVision(mapper)
        engine = BotEngine(mapper, vision)
        startAsForeground()
        showOverlay()
        if (!loopStarted) {
            loopStarted = true
            worker.execute { fishingLoop() }
        }
    }

    private var themeListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null

    private fun watchTheme(view: android.view.View) {
        themeListener?.let {
            io.github.plainfish.common.UiTheme.prefsOf(this).unregisterOnSharedPreferenceChangeListener(it)
        }
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == io.github.plainfish.common.UiTheme.KEY_THEME) {
                view.post { io.github.plainfish.common.UiTheme.applyOverlay(view) }
            }
        }
        themeListener = l
        io.github.plainfish.common.UiTheme.prefsOf(this).registerOnSharedPreferenceChangeListener(l)
    }

    override fun onDestroy() {
        themeListener?.let {
            io.github.plainfish.common.UiTheme.prefsOf(this).unregisterOnSharedPreferenceChangeListener(it)
        }
        themeListener = null
        if (::engine.isInitialized) engine.requestStop("服务已关闭", manual = true)
        ShizukuUserServiceHub.unbind()
        removeOverlay()
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val channelId = "fishing_overlay"
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "普通钓鱼悬浮球", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("快来当领主钓鱼助手·Shizuku")
            .setContentText("悬浮球运行中")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(pi)
            .build()
        startForeground(42, n)
    }

    private fun showOverlay() {
        if (overlay != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_controls, null)
        // v1.6.2: glass overlay follows the appearance theme chosen in the app settings.
        io.github.plainfish.common.UiTheme.applyOverlay(view)
        watchTheme(view)
        statusTv = view.findViewById<TextView>(R.id.overlayStatus)
        io.github.plainfish.common.TargetOverlay.bind(
            view,
            this,
            engine,
            io.github.plainfish.common.TargetOverlay.Ids(
                R.id.btnTarget, R.id.targetPanel, R.id.btnTUnlimited,
                R.id.btnT10, R.id.btnT30, R.id.btnT50, R.id.btnT100,
                R.id.btnTMinus10, R.id.btnTPlus10, R.id.btnTMinus1, R.id.btnTPlus1, R.id.btnTClose,
            ),
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                // v1.6.1: lets the idle floating ball tuck partly past the screen edge.
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        params.gravity = Gravity.START or Gravity.TOP
        // v1.6.4: real system Gaussian backdrop blur behind the floating glass (Android 12+)
        // v1.6.6: no FLAG_BLUR_BEHIND — it blurred the whole game screen behind the overlay.
        // The frost is drawn only inside the ball / menu by the glass drawable itself.
        io.github.plainfish.common.SoftGlassBlur.disableOverlayBlur(params)
        // v1.6.1: starts as a floating ball at the top right edge (OverlayChrome docks it precisely).
        params.x = resources.displayMetrics.widthPixels
        params.y = (64 * resources.displayMetrics.density).toInt()

        // v1.6.8: host the overlay in a Dialog window so the public Window.setBackgroundBlurRadius
        // can frost only the area behind the ball / menu. Falls back to a plain addView window.
        val blurHost = io.github.plainfish.common.OverlayBlurHost(
            this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, view, (18 * resources.displayMetrics.density).toInt().coerceIn(22, 34),
        ).also { it.expandedId = R.id.expandedBar }
        val hosted = blurHost.show { }
        var chromeParams = params
        if (hosted != null) {
            overlayHost = blurHost
            chromeParams = hosted
        } else {
            wm.addView(view, params)
        }
        overlay = view
        val chromeRef = io.github.plainfish.common.OverlayChrome(
            wm, view, chromeParams,
            io.github.plainfish.common.OverlayChrome.Ids(
                expanded = R.id.expandedBar,
                pill = R.id.collapsedPill,
                collapse = R.id.btnCollapse,
                status = R.id.overlayStatus,
                stats = R.id.overlayStats,
                dragHandles = listOf(R.id.overlayStatus, R.id.overlayStats),
            ),
        )
        overlayHost?.let { host -> chromeRef.layoutApplier = { p -> host.applyLayout(p) } }
        chrome = chromeRef

        view.findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (!ShizukuGate.permissionGranted()) {
                setStatus("未授权")
                Toast.makeText(this, "Shizuku 未连接或未授权", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            engine.targetRounds = io.github.plainfish.common.FishingPrefs.targetRounds(this)
            engine.resetSession()
            engine.stopped = false
            engine.running = true
            engine.paused = false
            setStatus("连接中")
            setStats("已钓 0")
            updateKeepAwake()
        }
        view.findViewById<Button>(R.id.btnPause).setOnClickListener {
            if (engine.stopped) return@setOnClickListener
            engine.paused = !engine.paused
            setStatus(if (engine.paused) "已暂停" else "运行中")
            updateKeepAwake()
        }
        view.findViewById<Button>(R.id.btnStop).setOnClickListener {
            engine.requestStop("手动停止", manual = true)
            setStatus("已停止")
            updateKeepAwake()
        }

        setStatus("待开始")
        setStats("已钓 0")
    }

    private fun updateKeepAwake() {
        val on = ::engine.isInitialized && engine.running && !engine.paused && !engine.stopped
        mainHandler.post { chrome?.setKeepAwake(on) }
    }

    private fun removeOverlay() {
        val v = overlay ?: return
        val host = overlayHost
        if (host != null) host.dismiss() else
            try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
        overlayHost = null
        overlay = null
        chrome = null
    }

    private fun setStatus(s: String) {
        mainHandler.post { chrome?.setStatus(s) ?: run { statusTv?.text = s } }
    }

    private fun setStats(s: String) {
        mainHandler.post { chrome?.setStats(s) }
    }

    private fun fishingLoop() {
        val touch = ShizukuTouch(this)
        val capture = ShizukuCapture(this)
        var failCount = 0
        while (!Thread.currentThread().isInterrupted) {
            try {
                if (!engine.running || engine.paused || engine.stopped) {
                    Thread.sleep(80)
                    continue
                }
                val svc = ShizukuUserServiceHub.ensureBound(this)
                if (svc == null) {
                    setStatus("服务未连")
                    failCount++
                    if (failCount == 3) {
                        val err = ShizukuUserServiceHub.lastError ?: "UserService 连接失败"
                        mainHandler.post { Toast.makeText(this, err, Toast.LENGTH_LONG).show() }
                    }
                    Thread.sleep(400)
                    continue
                }
                val src = capture.capture()
                if (src == null) {
                    failCount++
                    if (failCount >= 3) setStatus("截屏失败")
                    Thread.sleep(250)
                    continue
                }
                failCount = 0
                mapper.ensure(src.width, src.height)
                val step = engine.onFrame(src, System.currentTimeMillis(), touch)
                setStatus(step.status)
                setStats(engine.statsLabel(System.currentTimeMillis()))
                if (step.stopReason != null) updateKeepAwake()
                if (step.stopReason != null) {
                    val reason = step.stopReason
                    mainHandler.post {
                        Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
                        if (!engine.stoppedManually) {
                            io.github.plainfish.common.StopAlert.notifyAutoStop(this, reason ?: "")
                        }
                    }
                }
                // SLEEP: wait the release duration computed by the reel control.
                // PRESS_HOLD: ShizukuTouch.press already waited for the swipe to finish.
                val delay = when (step.action) {
                    BotAction.SLEEP -> step.durationMs
                    BotAction.PRESS_HOLD -> 20L
                    else -> 150L
                }
                if (delay > 0) Thread.sleep(delay)
            } catch (ie: InterruptedException) {
                break
            } catch (e: Exception) {
                setStatus("异常:" + e.javaClass.simpleName)
                try { Thread.sleep(300) } catch (_: InterruptedException) { break }
            }
        }
    }
}
