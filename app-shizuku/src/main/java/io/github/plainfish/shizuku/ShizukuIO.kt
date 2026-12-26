package io.github.plainfish.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import io.github.plainfish.common.PixelSource
import io.github.plainfish.common.RgbaPixelSource
import io.github.plainfish.common.TouchSink
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object ShizukuGate {
    const val MANAGER_PKG = "moe.shizuku.privileged.api"

    fun isManagerInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(MANAGER_PKG, 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun ping(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Exception) {
        false
    }

    fun isPreV11(): Boolean = try {
        Shizuku.isPreV11()
    } catch (_: Exception) {
        false
    }

    fun permissionGranted(): Boolean = try {
        ping() && !isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Exception) {
        false
    }

    fun serverSummary(): String {
        if (!ping()) return "未连接"
        return try {
            "API v" + Shizuku.getVersion() + " / uid=" + Shizuku.getUid()
        } catch (_: Exception) {
            "已连接"
        }
    }
}

object ShizukuUserServiceHub {
    private val lock = Any()
    @Volatile var service: IShellUserService? = null
        private set
    @Volatile var lastError: String? = null
        private set

    private var boundArgs: Shizuku.UserServiceArgs? = null
    private var connLatch: CountDownLatch? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            synchronized(lock) {
                service = if (binder != null && binder.pingBinder()) {
                    IShellUserService.Stub.asInterface(binder)
                } else null
                lastError = if (service == null) "UserService binder 无效" else null
                connLatch?.countDown()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            synchronized(lock) {
                service = null
            }
        }
    }

    fun isBound(): Boolean {
        val s = service ?: return false
        return try {
            s.asBinder().pingBinder()
        } catch (_: Exception) {
            false
        }
    }

    fun ensureBound(context: Context, waitMs: Long = 3000L): IShellUserService? {
        if (isBound()) return service
        if (!ShizukuGate.permissionGranted()) {
            lastError = "Shizuku 未授权"
            return null
        }
        val latch: CountDownLatch
        synchronized(lock) {
            if (isBound()) return service
            latch = CountDownLatch(1)
            connLatch = latch
            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, ShellUserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("shell")
                .debuggable(false)
                .version(2)
            boundArgs = args
            try {
                Shizuku.bindUserService(args, connection)
            } catch (e: Exception) {
                lastError = "bindUserService 失败: " + (e.message ?: e.javaClass.simpleName)
                return null
            }
        }
        try {
            latch.await(waitMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {}
        if (!isBound() && lastError == null) {
            lastError = "UserService 连接超时"
        }
        return service
    }

    fun unbind() {
        synchronized(lock) {
            val args = boundArgs
            service = null
            boundArgs = null
            if (args != null) {
                try {
                    Shizuku.unbindUserService(args, connection, true)
                } catch (_: Exception) {}
            }
        }
    }
}

class ShizukuTouch(private val context: Context) : TouchSink {

    override fun tap(x: Int, y: Int) {
        val svc = ShizukuUserServiceHub.ensureBound(context) ?: return
        try { svc.execTap(x, y) } catch (_: Exception) {}
    }

    override fun press(x: Int, y: Int, durationMs: Long) {
        val svc = ShizukuUserServiceHub.ensureBound(context) ?: return
        try { svc.execPress(x, y, durationMs) } catch (_: Exception) {}
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) {
        val svc = ShizukuUserServiceHub.ensureBound(context) ?: return
        try { svc.execSwipe(x1, y1, x2, y2, durationMs) } catch (_: Exception) {}
    }
}

class ShizukuCapture(private val context: Context) {
    fun capture(): PixelSource? {
        val svc = ShizukuUserServiceHub.ensureBound(context) ?: return null
        var pfd: ParcelFileDescriptor? = null
        return try {
            pfd = svc.captureScreencapRaw() ?: return null
            val bytes = FileInputStream(pfd.fileDescriptor).use { inp ->
                val bos = ByteArrayOutputStream(1 shl 20)
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    bos.write(buf, 0, n)
                }
                bos.toByteArray()
            }
            parseRawScreencap(bytes)
        } catch (_: Exception) {
            null
        } finally {
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    private fun parseRawScreencap(bytes: ByteArray): PixelSource? {
        if (bytes.size < 16) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val w = bb.int
        val h = bb.int
        @Suppress("UNUSED_VARIABLE")
        val fmt = bb.int
        if (w <= 0 || h <= 0 || w > 10000 || h > 10000) return null
        val pixelsBytes = w * h * 4
        val header = when {
            bytes.size == 16 + pixelsBytes -> 16
            bytes.size == 12 + pixelsBytes -> 12
            bytes.size >= 16 + pixelsBytes -> 16
            bytes.size >= 12 + pixelsBytes -> 12
            else -> return null
        }
        val rgba = bytes.copyOfRange(header, header + pixelsBytes)
        return RgbaPixelSource(rgba, w, h)
    }
}
