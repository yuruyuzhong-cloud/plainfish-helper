package io.github.plainfish.common

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import java.lang.ref.WeakReference

/**
 * v1.6.5 glass blur — BlurView-style snapshot → Gaussian → light tint.
 *
 * References (technique only):
 *  - https://github.com/Dimezis/BlurView (PreDrawBlurController matrix + overlayColor)
 *  - https://chrisbanes.me/posts/haze-2.2.0/ (Clear glass = very light tint over blur)
 *  - https://github.com/Kyant0/AndroidLiquidGlass (thin rim, see-through body)
 */
object SoftGlassBlur {

    @Volatile
    var capturing: Boolean = false

    /** The glass view whose backdrop is being snapshotted; it must not draw itself. */
    @Volatile
    var hiddenView: View? = null

    fun skipInCapture(v: View): Boolean = capturing && hiddenView === v

    /**
     * v1.6.6: FLAG_BLUR_BEHIND blurs EVERYTHING behind the overlay window, i.e. the whole game.
     * Never enable it. This clears it (also for windows that were updated from older params).
     */
    fun disableOverlayBlur(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
            params.setBlurBehindRadius(0)
        } catch (_: Throwable) {
        }
    }

    /**
     * v1.6.7: Android 12+ backgroundBlurRadius blurs only the area behind THIS window,
     * clipped to the window bounds. Unlike FLAG_BLUR_BEHIND it does not blur the whole
     * screen. The field is hidden API, so this is best-effort; returns false if unset.
     * Never changes overlay alpha or visibility.
     */
    fun applyClippedBackgroundBlur(params: WindowManager.LayoutParams, radiusPx: Int): Boolean {
        disableOverlayBlur(params)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return try {
            val f = WindowManager.LayoutParams::class.java.getDeclaredField("backgroundBlurRadius")
            f.isAccessible = true
            f.setInt(params, radiusPx.coerceIn(0, 150))
            android.util.Log.i("SoftGlassBlur", "backgroundBlurRadius=" + f.getInt(params))
            true
        } catch (t: Throwable) {
            android.util.Log.w("SoftGlassBlur", "backgroundBlurRadius unavailable: $t")
            false
        }
    }

    @Deprecated("FLAG_BLUR_BEHIND blurs the whole screen behind the overlay; use disableOverlayBlur")
    fun enableOverlayBlur(params: WindowManager.LayoutParams, radiusPx: Int = 72) = disableOverlayBlur(params)

    fun enableActivityBlur(window: Window, radiusPx: Int = 40) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            window.setBackgroundBlurRadius(radiusPx.coerceIn(1, 150))
        } catch (_: Throwable) {
        }
    }

    fun enableActivityBlur(activity: Activity, radiusPx: Int = 40) =
        enableActivityBlur(activity.window, radiusPx)

    fun bind(view: View, drawable: SoftGlassDrawable, root: View, radiusDp: Float = 24f) {
        // v1.6.12: main-screen glass no longer snapshots the view tree on pre-draw.
        // The frosted backdrop is pre-rendered once and sliced by SoftGlassDrawable.
        val existing = view.getTag(TAG_BINDER) as? Binder
        existing?.detach()
        view.setTag(TAG_BINDER, null)
        val anchor = root.findViewById<View>(root.resources.getIdentifier("mainScroll", "id", root.context.packageName)) ?: root
        drawable.attachPrerendered(view, anchor)
        PrerenderedGlass.watch(view)
    }

    fun unbind(view: View) {
        (view.getTag(TAG_BINDER) as? Binder)?.detach()
        view.setTag(TAG_BINDER, null)
    }

    fun stackBlur(src: Bitmap, radius: Int): Bitmap {
        val r = radius.coerceIn(1, 50)
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return src

        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)

        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = r + r + 1

        val rArr = IntArray(wh)
        val gArr = IntArray(wh)
        val bArr = IntArray(wh)

        var rsum: Int; var gsum: Int; var bsum: Int
        var x: Int; var y: Int; var i: Int; var p: Int; var yp: Int; var yi: Int; var yw: Int
        val vmin = IntArray(maxOf(w, h))
        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        i = 0
        while (i < dv.size) { dv[i] = i / divsum; i++ }

        yi = 0; yw = 0
        val stack = Array(div) { IntArray(3) }
        var stackpointer: Int; var stackstart: Int; var sir: IntArray; var rbs: Int
        val r1 = r + 1
        var routsum: Int; var goutsum: Int; var boutsum: Int
        var rinsum: Int; var ginsum: Int; var binsum: Int

        y = 0
        while (y < h) {
            rinsum = 0; ginsum = 0; binsum = 0
            routsum = 0; goutsum = 0; boutsum = 0
            rsum = 0; gsum = 0; bsum = 0
            i = -r
            while (i <= r) {
                p = pix[yi + minOf(wm, maxOf(i, 0))]
                sir = stack[i + r]
                sir[0] = (p shr 16) and 0xff
                sir[1] = (p shr 8) and 0xff
                sir[2] = p and 0xff
                rbs = r1 - kotlin.math.abs(i)
                rsum += sir[0] * rbs; gsum += sir[1] * rbs; bsum += sir[2] * rbs
                if (i > 0) { rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2] }
                else { routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2] }
                i++
            }
            stackpointer = r
            x = 0
            while (x < w) {
                rArr[yi] = dv[rsum]; gArr[yi] = dv[gsum]; bArr[yi] = dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - r + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (y == 0) vmin[x] = minOf(x + r + 1, wm)
                p = pix[yw + vmin[x]]
                sir[0] = (p shr 16) and 0xff; sir[1] = (p shr 8) and 0xff; sir[2] = p and 0xff
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer % div]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi++; x++
            }
            yw += w; y++
        }

        x = 0
        while (x < w) {
            rinsum = 0; ginsum = 0; binsum = 0
            routsum = 0; goutsum = 0; boutsum = 0
            rsum = 0; gsum = 0; bsum = 0
            yp = -r * w
            i = -r
            while (i <= r) {
                yi = maxOf(0, yp) + x
                sir = stack[i + r]
                sir[0] = rArr[yi]; sir[1] = gArr[yi]; sir[2] = bArr[yi]
                rbs = r1 - kotlin.math.abs(i)
                rsum += rArr[yi] * rbs; gsum += gArr[yi] * rbs; bsum += bArr[yi] * rbs
                if (i > 0) { rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2] }
                else { routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2] }
                if (i < hm) yp += w
                i++
            }
            yi = x
            stackpointer = r
            y = 0
            while (y < h) {
                val a = (pix[yi] ushr 24) and 0xff
                pix[yi] = (a shl 24) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - r + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (x == 0) vmin[y] = minOf(y + r1, hm) * w
                p = x + vmin[y]
                sir[0] = rArr[p]; sir[1] = gArr[p]; sir[2] = bArr[p]
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi += w; y++
            }
            x++
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pix, 0, w, 0, 0, w, h)
        return out
    }

    private const val TAG_BINDER = 0x5759424C

    private class Binder(
        view: View,
        private val drawable: SoftGlassDrawable,
        root: View,
        private val radiusDp: Float,
    ) : View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        private val viewRef = WeakReference(view)
        private val rootRef = WeakReference(root)
        private var attached = false
        private var busy = false
        private var tick = 0
        private val viewLoc = IntArray(2)
        private val rootLoc = IntArray(2)

        fun attach() {
            val v = viewRef.get() ?: return
            if (attached) return
            attached = true
            v.addOnAttachStateChangeListener(this)
            v.viewTreeObserver.addOnPreDrawListener(this)
        }

        fun detach() {
            val v = viewRef.get()
            if (attached && v != null) {
                v.removeOnAttachStateChangeListener(this)
                try { v.viewTreeObserver.removeOnPreDrawListener(this) } catch (_: Throwable) {}
            }
            attached = false
        }

        override fun onViewAttachedToWindow(v: View) {
            try { v.viewTreeObserver.addOnPreDrawListener(this) } catch (_: Throwable) {}
        }

        override fun onViewDetachedFromWindow(v: View) {
            try { v.viewTreeObserver.removeOnPreDrawListener(this) } catch (_: Throwable) {}
        }

        override fun onPreDraw(): Boolean {
            if (busy) return true
            tick++
            val need = drawable.blurredBackdrop == null || drawable.blurredBackdrop?.isRecycled == true
            if (!need && tick % 4 != 0) return true
            refresh()
            return true
        }

        private fun refresh() {
            val view = viewRef.get() ?: return
            val root = rootRef.get() ?: return
            if (view.width <= 4 || view.height <= 4 || !view.isShown) return

            busy = true
            try {
                // v1.6.7: 0.2 downscale + bilinear upscale smeared the backdrop into a haze.
                // 0.5 keeps the picture behind the glass recognizable after a soft blur.
                // v1.6.8: full resolution snapshot; any downscale + upscale softens the
                // backdrop texture and reads as a milky haze.
                val scale = 1f
                val bw = (view.width * scale).toInt().coerceAtLeast(8)
                val bh = (view.height * scale).toInt().coerceAtLeast(8)
                val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                bmp.eraseColor(Color.TRANSPARENT)

                // BlurView PreDrawBlurController.setupInternalCanvasMatrix (no rotation path):
                // map the blur-view's on-screen region into this bitmap.
                root.getLocationOnScreen(rootLoc)
                view.getLocationOnScreen(viewLoc)
                val layoutLeft = (viewLoc[0] - rootLoc[0]).toFloat()
                val layoutTop = (viewLoc[1] - rootLoc[1]).toFloat()
                val rootCenterX = layoutLeft + view.width / 2f
                val rootCenterY = layoutTop + view.height / 2f
                val scaleFactorW = view.width.toFloat() / bw
                val scaleFactorH = view.height.toFloat() / bh
                val bitmapCenterX = bw / 2f
                val bitmapCenterY = bh / 2f

                canvas.save()
                canvas.translate(bitmapCenterX, bitmapCenterY)
                canvas.scale(1f / scaleFactorW, 1f / scaleFactorH)
                canvas.translate(-rootCenterX, -rootCenterY)

                capturing = true
                // v1.6.6: exclude the glass view itself (its labels, icons, children) from the
                // snapshot. Only what is BEHIND the glass may be blurred; otherwise a blurred
                // copy of the text ends up underneath the real text and the labels look soft.
                val previousVisibility = view.visibility
                try {
                    // Exclude the glass view and its labels from the offscreen snapshot.
                    // This runs inside onPreDraw and is restored before the frame is drawn,
                    // so it is not presented on screen.
                    hiddenView = view
                    view.visibility = View.INVISIBLE
                    root.draw(canvas)
                } catch (_: Throwable) {
                    canvas.restore()
                    bmp.recycle()
                    return
                } finally {
                    hiddenView = null
                    capturing = false
                    view.visibility = previousVisibility
                }
                canvas.restore()

                if (isMostlyEmpty(bmp)) {
                    bmp.recycle()
                    return
                }

                // v1.6.8: lighter frost (was radiusDp 10..18) so shapes behind the glass stay recognizable.
                // v1.6.9: crisp Thin-Acrylic / Mica blur — preserves vivid wallpaper colors & soft recognizable shapes.
                val radiusPx = (radiusDp * 0.34f * view.resources.displayMetrics.density * scale)
                    .toInt().coerceIn(3, 22)
                val blurred = stackBlur(bmp, radiusPx)
                if (blurred !== bmp) bmp.recycle()
                val old = drawable.blurredBackdrop
                drawable.blurredBackdrop = blurred
                if (old != null && old !== blurred && !old.isRecycled) old.recycle()
                view.postInvalidateOnAnimation()
            } finally {
                busy = false
            }
        }

        private fun isMostlyEmpty(bmp: Bitmap): Boolean {
            val w = bmp.width
            val h = bmp.height
            var opaque = 0
            val pts = arrayOf(
                intArrayOf(0, 0), intArrayOf(w / 2, h / 2), intArrayOf(w - 1, h - 1),
                intArrayOf(w / 4, h / 4), intArrayOf(3 * w / 4, 3 * h / 4),
            )
            for (pt in pts) {
                if ((bmp.getPixel(pt[0], pt[1]) ushr 24) > 8) opaque++
            }
            return opaque == 0
        }
    }
}
