package io.github.plainfish.common

import android.graphics.Bitmap
import java.nio.ByteBuffer

class BitmapPixelSource(private val bmp: Bitmap) : PixelSource {
    override val width: Int get() = bmp.width
    override val height: Int get() = bmp.height

    override fun rgb(x: Int, y: Int): IntArray {
        val c = bmp.getPixel(x, y)
        return intArrayOf((c shr 16) and 0xff, (c shr 8) and 0xff, c and 0xff)
    }
}

/** Raw RGBA8888 buffer (row-major), supports arbitrary rowStride and pixelStride. */
class RgbaPixelSource(
    private val rgba: ByteArray,
    override val width: Int,
    override val height: Int,
    private val rowStride: Int = width * 4,
    private val pixelStride: Int = 4,
) : PixelSource {
    override fun rgb(x: Int, y: Int): IntArray {
        val off = y * rowStride + x * pixelStride
        return intArrayOf(
            rgba[off].toInt() and 0xff,
            rgba[off + 1].toInt() and 0xff,
            rgba[off + 2].toInt() and 0xff,
        )
    }
}

/** Direct ByteBuffer RGBA8888 source (zero-copy from ImageReader Plane). */
class ByteBufferRgbaSource(
    private val buf: ByteBuffer,
    override val width: Int,
    override val height: Int,
    private val rowStride: Int,
    private val pixelStride: Int = 4,
) : PixelSource {
    override fun rgb(x: Int, y: Int): IntArray {
        val off = y * rowStride + x * pixelStride
        return intArrayOf(
            buf.get(off).toInt() and 0xff,
            buf.get(off + 1).toInt() and 0xff,
            buf.get(off + 2).toInt() and 0xff,
        )
    }
}
