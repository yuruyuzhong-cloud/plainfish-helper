package io.github.plainfish.shizuku

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.annotation.Keep
import java.io.FileOutputStream

@Keep
class ShellUserService : IShellUserService.Stub {
    @Keep
    constructor()

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context)

    override fun destroy() {
        kotlin.system.exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun execTap(x: Int, y: Int): Int {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("input", "tap", x.toString(), y.toString()))
            val code = p.waitFor()
            p.destroy()
            code
        } catch (_: Exception) {
            -1
        }
    }

    override fun execPress(x: Int, y: Int, durationMs: Long): Int {
        return try {
            val p = Runtime.getRuntime().exec(
                arrayOf(
                    "input", "swipe",
                    x.toString(), y.toString(),
                    x.toString(), y.toString(),
                    durationMs.coerceAtLeast(1L).toString(),
                )
            )
            val code = p.waitFor()
            p.destroy()
            code
        } catch (_: Exception) {
            -1
        }
    }

    override fun holdDown(x: Int, y: Int): Int = motion("DOWN", x, y)

    override fun holdUp(x: Int, y: Int): Int = motion("UP", x, y)

    override fun execSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): Int {
        return try {
            val p = Runtime.getRuntime().exec(
                arrayOf(
                    "input", "swipe",
                    x1.toString(), y1.toString(),
                    x2.toString(), y2.toString(),
                    durationMs.coerceAtLeast(1L).toString(),
                )
            )
            val code = p.waitFor()
            p.destroy()
            code
        } catch (_: Exception) {
            -1
        }
    }

    private fun motion(action: String, x: Int, y: Int): Int {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("input", "motionevent", action, x.toString(), y.toString()))
            val code = p.waitFor()
            p.destroy()
            code
        } catch (_: Exception) {
            -1
        }
    }

    override fun captureScreencapRaw(): ParcelFileDescriptor? {
        return try {
            val pipe = ParcelFileDescriptor.createPipe()
            val readFd = pipe[0]
            val writeFd = pipe[1]
            val t = Thread {
                var proc: java.lang.Process? = null
                try {
                    proc = Runtime.getRuntime().exec(arrayOf("screencap"))
                    FileOutputStream(writeFd.fileDescriptor).use { out ->
                        proc.inputStream.use { inp ->
                            val buf = ByteArray(1 shl 16)
                            while (true) {
                                val n = inp.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                            }
                            out.flush()
                        }
                    }
                    proc.waitFor()
                } catch (_: Exception) {
                } finally {
                    try { proc?.destroy() } catch (_: Exception) {}
                    try { writeFd.close() } catch (_: Exception) {}
                }
            }
            t.isDaemon = true
            t.start()
            readFd
        } catch (_: Exception) {
            null
        }
    }
}
