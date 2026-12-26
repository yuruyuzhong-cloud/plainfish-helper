package io.github.plainfish.common

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager

/**
 * v1.6.8: hosts the floating overlay in a (non-modal) Dialog window so the PUBLIC
 * Window.setBackgroundBlurRadius can be used. That blurs only what is behind this
 * window, clipped to the window; it is not FLAG_BLUR_BEHIND (which blurs the whole screen).
 *
 * Why a Dialog: on this Android 15 framework WindowManager.LayoutParams has no
 * backgroundBlurRadius field at all (only mBlurBehindRadius). The per-window background
 * blur lives in DecorView, which only a Window (activity/dialog) owns. Overlay views added
 * with WindowManager.addView have no DecorView.
 *
 * Never changes overlay alpha or visibility, never captures the screen.
 */
class OverlayBlurHost(
    private val context: Context,
    private val windowType: Int,
    private val content: View,
    private val blurRadiusPx: Int,
) {
    companion object {
        const val TAG = "OverlayBlur"
    }

    private var dialog: Dialog? = null
    var params: WindowManager.LayoutParams? = null
        private set
    private var blurApplied = false
    private var lastCorner = -1f
    private val density = context.resources.displayMetrics.density

    private val shapeListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateCorners() }

    /** Returns the LayoutParams the chrome must drive, or null if the dialog could not be shown. */
    fun show(configure: (WindowManager.LayoutParams) -> Unit): WindowManager.LayoutParams? {
        logReflectionProbe()
        return try {
            val d = Dialog(context, android.R.style.Theme_Translucent_NoTitleBar)
            val w = d.window ?: return null
            w.setType(windowType)
            d.setCancelable(false)
            d.setCanceledOnTouchOutside(false)
            w.setBackgroundDrawable(roundedBackground(0f))
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0f)
            w.decorView.setPadding(0, 0, 0, 0)
            d.setContentView(
                content,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            val lp = w.attributes
            lp.width = WindowManager.LayoutParams.WRAP_CONTENT
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT
            lp.format = android.graphics.PixelFormat.TRANSLUCENT
            lp.flags = lp.flags or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            // Never FLAG_BLUR_BEHIND.
            SoftGlassBlur.disableOverlayBlur(lp)
            lp.gravity = Gravity.START or Gravity.TOP
            configure(lp)
            w.attributes = lp
            d.show()
            dialog = d
            params = lp
            w.decorView.setPadding(0, 0, 0, 0)
            applyBlur()
            content.addOnLayoutChangeListener(shapeListener)
            content.post { updateCorners() }
            lp
        } catch (t: Throwable) {
            Log.w(TAG, "dialog overlay failed: $t")
            try { dialog?.dismiss() } catch (_: Throwable) {}
            dialog = null
            null
        }
    }

    private fun applyBlur() {
        val w = dialog?.window ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            Log.i(TAG, "SDK " + Build.VERSION.SDK_INT + " < 31, no background blur")
            return
        }
        try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val cross = wm.isCrossWindowBlurEnabled
            // v1.6.15: simple Mica panel. Do not blur behind the floating window.
            w.setBackgroundBlurRadius(0)
            blurApplied = false
            Log.i(TAG, "Window.setBackgroundBlurRadius(" + blurRadiusPx + ") ok, crossWindowBlurEnabled=" + cross +
                " decor=" + w.decorView.javaClass.name + " win=" + w.attributes.width + "x" + w.attributes.height)
        } catch (t: Throwable) {
            Log.w(TAG, "Window.setBackgroundBlurRadius failed: $t")
        }
    }

    private fun roundedBackground(radiusPx: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(Color.TRANSPARENT)
        cornerRadius = radiusPx
    }

    /** Blur is clipped to the window background outline, so match the visible glass shape. */
    private fun updateCorners() {
        val d = dialog ?: return
        val w = d.window ?: return
        if (content.width <= 0 || content.height <= 0) return
        val expanded = content.findViewById<View?>(expandedId)
        val isExpanded = expanded != null && expanded.visibility == View.VISIBLE
        val corner = if (isExpanded) 22f * density else minOf(content.width, content.height) / 2f
        if (corner == lastCorner) return
        lastCorner = corner
        try {
            w.setBackgroundDrawable(roundedBackground(corner))
            // Re-apply so DecorView recomputes the blur corner radius from the new outline.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) w.setBackgroundBlurRadius(0)
            Log.i(TAG, "blur corner=" + corner + " expanded=" + isExpanded + " content=" + content.width + "x" + content.height +
                " decor=" + w.decorView.width + "x" + w.decorView.height)
        } catch (t: Throwable) {
            Log.w(TAG, "corner update failed: $t")
        }
    }

    var expandedId: Int = 0

    fun applyLayout(p: WindowManager.LayoutParams) {
        val w = dialog?.window ?: return
        try {
            w.attributes = p
        } catch (t: Throwable) {
            Log.w(TAG, "applyLayout failed: $t")
        }
    }

    fun dismiss() {
        content.removeOnLayoutChangeListener(shapeListener)
        try { dialog?.dismiss() } catch (_: Throwable) {}
        dialog = null
    }

    private fun logReflectionProbe() {
        try {
            val f = WindowManager.LayoutParams::class.java.getDeclaredField("backgroundBlurRadius")
            Log.i(TAG, "LayoutParams.backgroundBlurRadius field exists: " + f)
        } catch (t: Throwable) {
            Log.w(TAG, "LayoutParams.backgroundBlurRadius reflection failed: $t")
        }
        try {
            val m = WindowManager.LayoutParams::class.java.declaredFields.joinToString(",") { it.name }
            Log.i(TAG, "LayoutParams fields: " + m)
        } catch (t: Throwable) {
            Log.w(TAG, "field list failed: $t")
        }
    }
}
