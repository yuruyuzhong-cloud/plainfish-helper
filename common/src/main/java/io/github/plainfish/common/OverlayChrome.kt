package io.github.plainfish.common

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import kotlin.math.abs

/**
 * Shared overlay behaviour for both variants.
 * v1.5.0:
 * - drag to move in expanded and collapsed states,
 * - collapse to a small pill that snaps to the nearest left/right screen edge, tap to expand,
 * - FLAG_KEEP_SCREEN_ON only while actively fishing,
 * - status + stats text on two compact rows.
 * v1.6.1 floating ball:
 * - starts as a round ball (the variant's launcher icon) docked at the top right edge,
 * - tap the ball to open the menu; 「收起」 turns the menu back into the ball,
 * - the ball smoothly snaps to the nearest left/right edge after a drag,
 * - after ~2.8 s idle while docked, the ball tucks partly into that edge and fades (alpha 0.55);
 *   any touch brings it back out fully opaque, a tap opens the menu,
 * - the menu opens next to the ball, aligned to the same edge, so it stays off the board centre.
 *
 * All methods must be called on the main thread.
 */
class OverlayChrome(
    private val wm: WindowManager,
    private val root: View,
    private val params: WindowManager.LayoutParams,
    ids: Ids,
) {
    data class Ids(
        val expanded: Int,
        val pill: Int,
        val collapse: Int,
        val status: Int,
        val stats: Int,
        val dragHandles: List<Int>,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val expanded: View = root.findViewById(ids.expanded)
    private val pill: View = root.findViewById(ids.pill)
    private val statusTv: TextView = root.findViewById(ids.status)
    private val statsTv: TextView = root.findViewById(ids.stats)
    private val slop = ViewConfiguration.get(root.context).scaledTouchSlop

    var collapsed = true
        private set

    /** True while the docked ball is partly tucked into the edge and faded. */
    var tucked = false
        private set

    private var keepAwake = false
    private var dockRight = true
    private var ballY = 0
    private var placed = false
    private var snapAnim: ValueAnimator? = null

    private val tuckRunnable = Runnable { tuck() }

    init {
        expanded.visibility = View.GONE
        pill.visibility = View.VISIBLE
        root.findViewById<View>(ids.collapse).setOnClickListener { setCollapsed(true) }
        for (id in ids.dragHandles) {
            root.findViewById<View>(id)?.setOnTouchListener(dragListener(isBall = false))
        }
        pill.setOnTouchListener(dragListener(isBall = true))
        root.post { placeInitially() }
    }

    fun setStatus(s: String) {
        if (statusTv.text?.toString() != s) statusTv.text = s
    }

    fun setStats(s: String) {
        if (statsTv.text?.toString() != s) statsTv.text = s
    }

    private fun placeInitially() {
        if (placed) return
        if (root.width == 0 || !root.isAttachedToWindow) {
            root.post { placeInitially() }
            return
        }
        placed = true
        if (!collapsed) return
        dockRight = true
        ballY = dp(64)
        params.x = dockedX()
        params.y = ballY
        clampY()
        applyLayout()
        scheduleTuck()
    }

    fun setCollapsed(c: Boolean) {
        if (c == collapsed) return
        cancelAnim()
        mainHandler.removeCallbacks(tuckRunnable)
        if (c) {
            // Menu -> ball: dock to the edge nearest the menu, keep the menu's vertical position.
            dockRight = params.x + root.width / 2 >= screenWidth() / 2
            ballY = params.y
            expanded.visibility = View.GONE
            pill.visibility = View.VISIBLE
            pill.alpha = 1f
            tucked = false
            collapsed = true
            params.y = ballY
            applyLayout()
            root.post {
                if (!collapsed) return@post
                clampY()
                ballY = params.y
                snapToEdge(animated = true)
            }
        } else {
            untuckNow()
            ballY = params.y
            pill.visibility = View.GONE
            expanded.visibility = View.VISIBLE
            collapsed = false
            applyLayout()
            root.post {
                if (collapsed) return@post
                // Open the menu beside the ball, aligned to the edge the ball was docked on.
                val w = root.width
                params.x = if (dockRight) (screenWidth() - w).coerceAtLeast(0) else 0
                params.y = ballY
                clampIntoScreen()
                applyLayout()
            }
        }
    }

    /** Keep the screen on only while the bot is actively fishing. */
    fun setKeepAwake(on: Boolean) {
        if (on == keepAwake) return
        keepAwake = on
        params.flags = if (on) {
            params.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        } else {
            params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
        }
        applyLayout()
    }

    private fun dp(v: Int): Int = (v * root.resources.displayMetrics.density + 0.5f).toInt()

    private fun screenWidth(): Int =
        if (android.os.Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.width()
        else root.resources.displayMetrics.widthPixels

    private fun screenHeight(): Int =
        if (android.os.Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.height()
        else root.resources.displayMetrics.heightPixels

    private fun dockedX(): Int =
        if (dockRight) (screenWidth() - root.width).coerceAtLeast(0) else 0

    /** Tucked: about 62% of the ball stays visible. Needs FLAG_LAYOUT_NO_LIMITS to go past the edge. */
    private fun tuckedX(): Int {
        val hidden = (root.width * (1f - TUCK_VISIBLE_FRACTION)).toInt()
        return if (dockRight) screenWidth() - root.width + hidden else -hidden
    }

    private fun clampY() {
        val maxY = (screenHeight() - root.height).coerceAtLeast(0)
        params.y = params.y.coerceIn(0, maxY)
    }

    private fun clampIntoScreen() {
        val maxX = (screenWidth() - root.width).coerceAtLeast(0)
        val nx = params.x.coerceIn(0, maxX)
        val maxY = (screenHeight() - root.height).coerceAtLeast(0)
        val ny = params.y.coerceIn(0, maxY)
        if (nx != params.x || ny != params.y) {
            params.x = nx
            params.y = ny
        }
        applyLayout()
    }

    /** v1.6.8: when the overlay lives in a Dialog window, the content view is not the window root. */
    var layoutApplier: ((WindowManager.LayoutParams) -> Unit)? = null

    private fun applyLayout() {
        if (!root.isAttachedToWindow) return
        val applier = layoutApplier
        if (applier != null) {
            try { applier(params) } catch (_: Exception) {}
            return
        }
        try { wm.updateViewLayout(root, params) } catch (_: Exception) {}
    }

    private fun cancelAnim() {
        snapAnim?.let { snapAnim = null; it.cancel() }
    }

    private fun animateX(target: Int, duration: Long, end: (() -> Unit)? = null) {
        cancelAnim()
        val from = params.x
        if (from == target) { end?.invoke(); return }
        val a = ValueAnimator.ofInt(from, target)
        a.duration = duration
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener {
            if (snapAnim === a) {
                params.x = it.animatedValue as Int
                applyLayout()
            }
        }
        a.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) { cancelled = true }
            override fun onAnimationEnd(animation: Animator) {
                if (snapAnim === a) snapAnim = null
                if (!cancelled) end?.invoke()
            }
        })
        snapAnim = a
        a.start()
    }

    private fun snapToEdge(animated: Boolean) {
        if (!collapsed) return
        dockRight = params.x + root.width / 2 >= screenWidth() / 2
        clampY()
        ballY = params.y
        val target = dockedX()
        if (animated) {
            animateX(target, SNAP_MS) { scheduleTuck() }
        } else {
            params.x = target
            applyLayout()
            scheduleTuck()
        }
    }

    private fun scheduleTuck() {
        mainHandler.removeCallbacks(tuckRunnable)
        if (collapsed && !tucked) mainHandler.postDelayed(tuckRunnable, IDLE_TUCK_MS)
    }

    private fun tuck() {
        if (!collapsed || tucked || !root.isAttachedToWindow || root.width == 0) return
        tucked = true
        pill.animate().alpha(TUCK_ALPHA).setDuration(TUCK_MS).start()
        animateX(tuckedX(), TUCK_MS)
    }

    /** Bring a tucked ball back out fully and opaque, immediately. */
    private fun untuckNow() {
        mainHandler.removeCallbacks(tuckRunnable)
        pill.animate().cancel()
        pill.alpha = 1f
        if (!tucked) return
        tucked = false
        cancelAnim()
        params.x = dockedX()
        applyLayout()
    }

    private fun dragListener(isBall: Boolean) = object : View.OnTouchListener {
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        override fun onTouch(v: View, ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelAnim()
                    mainHandler.removeCallbacks(tuckRunnable)
                    if (isBall && tucked) untuckNow()
                    startX = params.x; startY = params.y
                    touchX = ev.rawX; touchY = ev.rawY
                    moved = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - touchX
                    val dy = ev.rawY - touchY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) moved = true
                    if (moved) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        if (collapsed) clampY()
                        applyLayout()
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && isBall) {
                        setCollapsed(false)
                    } else if (moved) {
                        if (collapsed) {
                            snapToEdge(animated = true)
                        } else {
                            clampIntoScreen()
                        }
                    } else if (collapsed) {
                        // Touched the ball without moving (e.g. it was tucked): idle again later.
                        scheduleTuck()
                    }
                    if (!moved) v.performClick()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (collapsed) {
                        if (moved) snapToEdge(animated = true) else scheduleTuck()
                    }
                    return true
                }
            }
            return false
        }
    }

    fun post(r: () -> Unit) = mainHandler.post(r)

    companion object {
        private const val IDLE_TUCK_MS = 2800L
        private const val SNAP_MS = 220L
        private const val TUCK_MS = 260L
        private const val TUCK_ALPHA = 0.55f
        private const val TUCK_VISIBLE_FRACTION = 0.62f
    }
}
