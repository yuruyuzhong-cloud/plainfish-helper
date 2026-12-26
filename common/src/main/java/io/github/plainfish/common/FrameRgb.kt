package io.github.plainfish.common

/**
 * Dense RGB snapshot of a frame for fast region sampling during main-story vision.
 * Built once per tick from PixelSource (device pixels).
 */
class FrameRgb(val width: Int, val height: Int, private val r: ByteArray, private val g: ByteArray, private val b: ByteArray) {
    fun rgb(x: Int, y: Int): IntArray {
        if (x < 0 || y < 0 || x >= width || y >= height) return intArrayOf(0, 0, 0)
        val i = y * width + x
        return intArrayOf(r[i].toInt() and 0xff, g[i].toInt() and 0xff, b[i].toInt() and 0xff)
    }

    fun meanRect(x1: Int, y1: Int, x2: Int, y2: Int): FloatArray {
        val xa = x1.coerceIn(0, width - 1)
        val ya = y1.coerceIn(0, height - 1)
        val xb = x2.coerceIn(xa + 1, width)
        val yb = y2.coerceIn(ya + 1, height)
        var sr = 0L; var sg = 0L; var sb = 0L; var n = 0L
        var y = ya
        while (y < yb) {
            var x = xa
            val row = y * width
            while (x < xb) {
                val i = row + x
                sr += r[i].toInt() and 0xff
                sg += g[i].toInt() and 0xff
                sb += b[i].toInt() and 0xff
                n++; x++
            }
            y++
        }
        if (n == 0L) return floatArrayOf(0f, 0f, 0f)
        return floatArrayOf(sr.toFloat() / n, sg.toFloat() / n, sb.toFloat() / n)
    }

    fun ratio(x1: Int, y1: Int, x2: Int, y2: Int, pred: (Int, Int, Int) -> Boolean): Float {
        val xa = x1.coerceIn(0, width - 1)
        val ya = y1.coerceIn(0, height - 1)
        val xb = x2.coerceIn(xa + 1, width)
        val yb = y2.coerceIn(ya + 1, height)
        var hit = 0; var n = 0
        var y = ya
        while (y < yb) {
            var x = xa
            val row = y * width
            while (x < xb) {
                val i = row + x
                if (pred(r[i].toInt() and 0xff, g[i].toInt() and 0xff, b[i].toInt() and 0xff)) hit++
                n++; x++
            }
            y++
        }
        return if (n == 0) 0f else hit.toFloat() / n
    }

    companion object {
        fun from(src: PixelSource, step: Int = 1): FrameRgb {
            val w = src.width
            val h = src.height
            if (step <= 1) {
                val r = ByteArray(w * h)
                val g = ByteArray(w * h)
                val b = ByteArray(w * h)
                var i = 0
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val p = src.rgb(x, y)
                        r[i] = p[0].toByte(); g[i] = p[1].toByte(); b[i] = p[2].toByte()
                        i++
                    }
                }
                return FrameRgb(w, h, r, g, b)
            }
            val nw = (w + step - 1) / step
            val nh = (h + step - 1) / step
            val r = ByteArray(nw * nh)
            val g = ByteArray(nw * nh)
            val b = ByteArray(nw * nh)
            var i = 0
            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) {
                    val p = src.rgb(x, y)
                    r[i] = p[0].toByte(); g[i] = p[1].toByte(); b[i] = p[2].toByte()
                    i++; x += step
                }
                y += step
            }
            return FrameRgb(nw, nh, r, g, b)
        }
    }
}
