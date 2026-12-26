package io.github.plainfish.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.View
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/**
 * v1.6.12: one screen-sized frosted-glass bitmap, rendered once off the main thread
 * whenever the viewport size or theme changes. Glass surfaces then blit the slice
 * under their current position. No per-frame root snapshot and no per-frame blur.
 */
object PrerenderedGlass {
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "prerender-glass").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    var glass: Bitmap? = null
        private set

    @Volatile
    var anchorWidth: Int = 0
        private set

    @Volatile
    var anchorHeight: Int = 0
        private set

    private var anchorRef: WeakReference<View>? = null
    private var generation = 0
    private var lastKey = ""
    private val listeners = ArrayList<WeakReference<View>>()
    private var layoutAnchor: View? = null

    private val layoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        val spec = pending ?: return@OnLayoutChangeListener
        if (v.width > 0 && v.height > 0) {
            request(v, spec.themeId, spec.wallpaper, spec.base, spec.orb1, spec.orb2, spec.orb3, spec.dark, spec.luminosity, spec.noiseAlpha)
        }
    }

    private class Spec(
        val themeId: String,
        val wallpaper: Bitmap?,
        val base: Int,
        val orb1: Int,
        val orb2: Int,
        val orb3: Int,
        val dark: Boolean,
        val luminosity: Int,
        val noiseAlpha: Int,
    )

    private var pending: Spec? = null

    fun request(
        anchor: View,
        themeId: String,
        wallpaper: Bitmap?,
        base: Int,
        orb1: Int,
        orb2: Int,
        orb3: Int,
        dark: Boolean,
        luminosity: Int,
        noiseAlpha: Int,
    ) {
        pending = Spec(themeId, wallpaper, base, orb1, orb2, orb3, dark, luminosity, noiseAlpha)
        if (layoutAnchor !== anchor) {
            layoutAnchor?.removeOnLayoutChangeListener(layoutListener)
            layoutAnchor = anchor
            anchor.addOnLayoutChangeListener(layoutListener)
        }
        anchorRef = WeakReference(anchor)
        val w = anchor.width
        val h = anchor.height
        if (w <= 0 || h <= 0) return
        val key = themeId + "|" + w + "x" + h + "|" + (wallpaper?.generationId ?: 0) + "|" + dark
        if (key == lastKey && glass != null && glass?.isRecycled == false) return
        lastKey = key
        val gen = ++generation
        val wall = wallpaper
        executor.execute {
            val rendered = try {
                render(w, h, wall, base, orb1, orb2, orb3, dark, luminosity, noiseAlpha)
            } catch (_: Throwable) {
                null
            }
            main.post {
                if (gen != generation) {
                    rendered?.recycle()
                    return@post
                }
                val old = glass
                glass = rendered
                anchorWidth = w
                anchorHeight = h
                if (old != null && old !== rendered && !old.isRecycled) old.recycle()
                notifyListeners()
            }
        }
    }

    fun watch(view: View) {
        listeners.removeAll { it.get() == null || it.get() === view }
        listeners.add(WeakReference(view))
    }

    fun anchor(): View? = anchorRef?.get()

    private fun notifyListeners() {
        val it = listeners.iterator()
        while (it.hasNext()) {
            val v = it.next().get()
            if (v == null) it.remove() else v.invalidate()
        }
    }

    private fun render(
        w: Int,
        h: Int,
        wallpaper: Bitmap?,
        base: Int,
        orb1: Int,
        orb2: Int,
        orb3: Int,
        dark: Boolean,
        luminosity: Int,
        noiseAlpha: Int,
    ): Bitmap {
        val scale = if (maxOf(w, h) > 1400) 0.5f else 1f
        val bw = (w * scale).toInt().coerceAtLeast(8)
        val bh = (h * scale).toInt().coerceAtLeast(8)
        val crisp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(crisp)
        canvas.scale(bw.toFloat() / w.toFloat(), bh.toFloat() / h.toFloat())
        val backdrop = AmbientGlassBackdrop(base, orb1, orb2, orb3, blurRadiusDp = 0f)
        backdrop.wallpaper = wallpaper
        backdrop.setBounds(0, 0, w, h)
        backdrop.draw(canvas)

        val radius = (10f * 0.55f * scale * 3f).toInt().coerceIn(4, 16)
        val blurred = SoftGlassBlur.stackBlur(crisp, radius)
        if (blurred !== crisp) crisp.recycle()

        val out = Canvas(blurred)
        if (Color.alpha(luminosity) > 0) {
            out.drawColor(luminosity)
        }
        if (noiseAlpha > 0) {
            val noise = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = SoftGlassDrawable.sharedNoise()
                alpha = noiseAlpha.coerceIn(0, 24)
            }
            out.drawRect(0f, 0f, blurred.width.toFloat(), blurred.height.toFloat(), noise)
        }
        // dark flag kept for future tint; luminosity already encodes the theme veil.
        if (dark && Color.alpha(luminosity) == 0) {
            out.drawColor(0x18080D18)
        }
        return blurred
    }
}
