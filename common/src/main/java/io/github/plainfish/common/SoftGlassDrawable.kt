package io.github.plainfish.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.min

/**
 * v1.6.9 Two-layer Acrylic/Mica + Liquid Glass surface.
 *
 * Inspired by DeskBox (Tianyu199509/DeskBox) material separation (low-tint Thin Acrylic /
 * Mica luminosity base + crisp glass rim/highlight) adapted for Android Views:
 *
 * Layer 1 — Acrylic / Mica Base:
 *  1. Blurred backdrop (SoftGlassBlur snapshot in-app, or Window.setBackgroundBlurRadius on overlay)
 *  2. Optional luminosity-balancing veil (keeps underlying colors vivid without milky washout)
 *  3. Low-opacity Acrylic/Mica tint gradient
 *  4. Ultra-light tileable Acrylic micro-grain noise (~1.8% alpha) for tactile frosted depth
 *
 * Layer 2 — Glass Top Layer:
 *  5. Delicate top-edge glass sheen (confined to top 22% so center stays crystal clear)
 *  6. Subtle inset inner-bevel highlight for physical glass thickness
 *  7. Crisp specular outer rim (bright top-left -> soft mid -> delicate bottom-right, zero outer shadow)
 */
class SoftGlassDrawable(
    private val ctx: Context,
    private val fillTop: Int,
    private val fillBottom: Int,
    private val rimTopLeft: Int,
    private val rimMid: Int,
    private val rimBottomRight: Int,
    private val sheenTop: Int,
    @Suppress("UNUSED_PARAMETER") glowColor: Int = Color.TRANSPARENT,
    private val radiusDp: Float = 22f,
    private val strokeDp: Float = 1.15f,
    @Suppress("UNUSED_PARAMETER") glowPadDp: Float = 0f,
    private val isOval: Boolean = false,
    private val luminosityColor: Int = Color.TRANSPARENT,
    private val acrylicNoiseAlpha: Int = 5,
) : Drawable() {

    companion object {
        // Shared 64x64 deterministic monochrome micro-grain tile for Acrylic texture.
        private val noiseShader: BitmapShader by lazy {
            val size = 64
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(size * size)
            var seed = 0x5DEECE66DL
            for (i in pixels.indices) {
                seed = (seed * 0x5DEECE66DL + 0xBL) and 0xFFFFFFFFFFFFL
                val v = ((seed ushr 40) and 0xFFL).toInt()
                // Subtle bright/dark grain centered around neutral
                val c = if (v > 128) 255 else 0
                val a = kotlin.math.abs(v - 128) * 2
                pixels[i] = Color.argb(a.coerceIn(0, 255), c, c, c)
            }
            bmp.setPixels(pixels, 0, size, 0, 0, size, size)
            BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }

    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val luminosityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = luminosityColor
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val noisePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = noiseShader
        alpha = acrylicNoiseAlpha.coerceIn(0, 24)
    }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val innerBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(0.85f).coerceAtLeast(1f)
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(strokeDp).coerceAtLeast(1f)
    }

    private val bodyRect = RectF()
    private val innerBevelRect = RectF()
    private val rimRect = RectF()
    private val clipPath = Path()
    private var lastW = -1
    private var lastH = -1

    @Volatile
    var blurredBackdrop: Bitmap? = null
        set(value) {
            if (field !== value) {
                field = value
                invalidateSelf()
            }
        }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rebuildGeometry(bounds)
    }

    private fun rebuildGeometry(b: Rect) {
        val w = b.width()
        val h = b.height()
        if (w <= 0 || h <= 0) return
        lastW = w
        lastH = h
        bodyRect.set(b)

        val halfStroke = rimPaint.strokeWidth * 0.5f
        rimRect.set(
            bodyRect.left + halfStroke,
            bodyRect.top + halfStroke,
            bodyRect.right - halfStroke,
            bodyRect.bottom - halfStroke,
        )

        val bevelInset = rimPaint.strokeWidth + innerBevelPaint.strokeWidth * 0.5f
        innerBevelRect.set(
            bodyRect.left + bevelInset,
            bodyRect.top + bevelInset,
            bodyRect.right - bevelInset,
            bodyRect.bottom - bevelInset,
        )

        fillPaint.shader = LinearGradient(
            bodyRect.left, bodyRect.top,
            bodyRect.left, bodyRect.bottom,
            fillTop, fillBottom,
            Shader.TileMode.CLAMP,
        )

        // Confine glass sheen to top 22% so the center remains deeply translucent.
        val sheenEnd = bodyRect.top + bodyRect.height() * 0.22f
        sheenPaint.shader = LinearGradient(
            bodyRect.left, bodyRect.top,
            bodyRect.left, sheenEnd,
            intArrayOf(sheenTop, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )

        // Delicate inner glass bevel: soft bright top edge fading into transparent body.
        val bevelTop = (rimTopLeft and 0x00FFFFFF) or ((Color.alpha(rimTopLeft) * 0.28f).toInt() shl 24)
        val bevelBot = (rimBottomRight and 0x00FFFFFF) or ((Color.alpha(rimBottomRight) * 0.14f).toInt() shl 24)
        innerBevelPaint.shader = LinearGradient(
            innerBevelRect.left, innerBevelRect.top,
            innerBevelRect.left, innerBevelRect.bottom,
            intArrayOf(bevelTop, Color.TRANSPARENT, bevelBot),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )

        rimPaint.shader = LinearGradient(
            rimRect.left, rimRect.top,
            rimRect.right, rimRect.bottom,
            intArrayOf(rimTopLeft, rimMid, rimBottomRight),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP,
        )

        val r = effectiveRadius(bodyRect)
        clipPath.reset()
        if (isOval) {
            clipPath.addOval(bodyRect, Path.Direction.CW)
        } else {
            clipPath.addRoundRect(bodyRect, r, r, Path.Direction.CW)
        }
    }

    private fun effectiveRadius(rect: RectF): Float {
        val maxR = min(rect.width(), rect.height()) * 0.5f
        return if (radiusDp >= 500f) maxR else min(dp(radiusDp), maxR)
    }

    override fun draw(canvas: Canvas) {
        if (SoftGlassBlur.capturing) return
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        if (b.width() != lastW || b.height() != lastH) rebuildGeometry(b)

        val r = effectiveRadius(bodyRect)
        val save = canvas.save()
        canvas.clipPath(clipPath)

        // --- Layer 1: Acrylic / Mica Base ---
        // 1a. Blurred backdrop (in-app snapshot; overlay uses Window.setBackgroundBlurRadius)
        blurredBackdrop?.let { bmp ->
            if (!bmp.isRecycled) {
                canvas.drawBitmap(bmp, null, bodyRect, blurPaint)
            }
        }

        // 1b. Optional luminosity-balancing veil (DeskBox Thin Acrylic / Mica separation)
        if (Color.alpha(luminosityColor) > 0) {
            if (isOval) {
                canvas.drawOval(bodyRect, luminosityPaint)
            } else {
                canvas.drawRoundRect(bodyRect, r, r, luminosityPaint)
            }
        }

        // 1c. Low-opacity Acrylic/Mica tint gradient
        if (isOval) {
            canvas.drawOval(bodyRect, fillPaint)
        } else {
            canvas.drawRoundRect(bodyRect, r, r, fillPaint)
        }

        // 1d. Ultra-subtle Acrylic micro-grain noise
        if (acrylicNoiseAlpha > 0) {
            if (isOval) {
                canvas.drawOval(bodyRect, noisePaint)
            } else {
                canvas.drawRoundRect(bodyRect, r, r, noisePaint)
            }
        }

        // --- Layer 2: Glass Top Layer ---
        // 2a. Delicate top-edge glass sheen (top 22% only)
        if (Color.alpha(sheenTop) > 0) {
            canvas.drawRect(
                bodyRect.left,
                bodyRect.top,
                bodyRect.right,
                bodyRect.top + bodyRect.height() * 0.22f,
                sheenPaint,
            )
        }

        // 2b. Subtle inset inner-bevel reflection
        if (strokeDp > 0f && innerBevelRect.width() > 4f && innerBevelRect.height() > 4f) {
            val innerR = (r - rimPaint.strokeWidth - innerBevelPaint.strokeWidth * 0.5f).coerceAtLeast(0f)
            if (isOval) {
                canvas.drawOval(innerBevelRect, innerBevelPaint)
            } else {
                canvas.drawRoundRect(innerBevelRect, innerR, innerR, innerBevelPaint)
            }
        }

        canvas.restoreToCount(save)

        // 2c. Crisp specular outer glass rim — zero dirty outer shadow
        if (strokeDp > 0f) {
            val rimR = (r - rimPaint.strokeWidth * 0.5f).coerceAtLeast(0f)
            if (isOval) {
                canvas.drawOval(rimRect, rimPaint)
            } else {
                canvas.drawRoundRect(rimRect, rimR, rimR, rimPaint)
            }
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        luminosityPaint.alpha = (Color.alpha(luminosityColor) * alpha) / 255
        noisePaint.alpha = (acrylicNoiseAlpha * alpha) / 255
        rimPaint.alpha = alpha
        innerBevelPaint.alpha = alpha
        sheenPaint.alpha = alpha
        blurPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        rimPaint.colorFilter = colorFilter
        blurPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * High-contrast atmospheric backdrop so frosted SoftGlass surfaces have something
 * clearly visible to blur and show through. When a wallpaper bitmap is present,
 * orbs are kept very subtle so they never wash out the illustration.
 */
class AmbientGlassBackdrop(
    private val baseColor: Int,
    private val orb1Color: Int,
    private val orb2Color: Int,
    private val orb3Color: Int,
    @Suppress("UNUSED_PARAMETER") blurRadiusDp: Float = 0f,
) : Drawable() {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = baseColor }
    private val wallpaperPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 255 }
    private val orb1Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orb2Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orb3Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastW = -1
    private var lastH = -1

    /** Optional hero/banner artwork drawn under the orbs so glass has recognizable content to frost. */
    var wallpaper: Bitmap? = null
        set(value) {
            if (field !== value) {
                field = value
                invalidateSelf()
            }
        }

    fun setDensity(@Suppress("UNUSED_PARAMETER") d: Float) {
        // Kept for call-site compatibility; orbs are drawn in view pixels.
    }

    private fun rebuild(b: Rect) {
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        lastW = b.width()
        lastH = b.height()

        val dim = min(w, h).coerceAtLeast(280f)
        orb1Paint.shader = RadialGradient(
            b.left + w * 0.18f, b.top + h * 0.55f, dim * 0.55f,
            intArrayOf(orb1Color, (orb1Color and 0x00FFFFFF) or 0x30000000, Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        orb2Paint.shader = RadialGradient(
            b.left + w * 0.78f, b.top + h * 0.62f, dim * 0.60f,
            intArrayOf(orb2Color, (orb2Color and 0x00FFFFFF) or 0x30000000, Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        orb3Paint.shader = RadialGradient(
            b.left + w * 0.55f, b.top + h * 0.22f, dim * 0.50f,
            intArrayOf(orb3Color, (orb3Color and 0x00FFFFFF) or 0x24000000, Color.TRANSPARENT),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP,
        )
        bandPaint.shader = LinearGradient(
            b.left.toFloat(), b.top + h * 0.40f,
            b.right.toFloat(), b.top + h * 0.85f,
            intArrayOf(Color.TRANSPARENT, (orb2Color and 0x00FFFFFF) or 0x33000000, Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rebuild(bounds)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        if (b.width() != lastW || b.height() != lastH) rebuild(b)
        canvas.drawRect(b, basePaint)
        val hasWall = wallpaper != null && wallpaper?.isRecycled == false
        wallpaper?.let { bmp ->
            if (!bmp.isRecycled) {
                val src = android.graphics.Rect(0, 0, bmp.width, bmp.height)
                val darkBase = Color.red(baseColor) + Color.green(baseColor) + Color.blue(baseColor) < 120
                // Keep wallpaper rich and crisp on light themes; dark theme stays deep obsidian.
                wallpaperPaint.alpha = if (darkBase) 115 else 255
                canvas.drawBitmap(bmp, src, b, wallpaperPaint)
            }
        }
        // v1.6.9: when wallpaper is present, keep orbs ultra-subtle so they never wash out
        // the illustration into a milky haze behind the glass cards.
        val orbAlpha = if (hasWall) 46 else 255
        orb1Paint.alpha = orbAlpha
        bandPaint.alpha = orbAlpha
        orb2Paint.alpha = orbAlpha
        orb3Paint.alpha = orbAlpha
        canvas.drawRect(b, orb1Paint)
        canvas.drawRect(b, bandPaint)
        canvas.drawRect(b, orb2Paint)
        canvas.drawRect(b, orb3Paint)
    }

    override fun setAlpha(alpha: Int) {
        basePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        basePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/**
 * Frosted glass sidebar rail with a luminous right-edge hairline divider.
 */
class GlassRailDrawable(
    ctx: Context,
    private val topColor: Int,
    private val bottomColor: Int,
    private val rightBorderColor: Int,
) : Drawable() {

    private val density = ctx.resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = rightBorderColor
        strokeWidth = (1f * density).coerceAtLeast(1f)
    }
    private var lastH = -1

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        if (b.height() != lastH) {
            lastH = b.height()
            fillPaint.shader = LinearGradient(
                0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
                topColor, bottomColor, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(b, fillPaint)
        val x = b.right - borderPaint.strokeWidth * 0.5f
        canvas.drawLine(x, b.top.toFloat(), x, b.bottom.toFloat(), borderPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
