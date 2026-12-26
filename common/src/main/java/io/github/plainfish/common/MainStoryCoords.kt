package io.github.plainfish.common

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Main-story UI calibrated on 720×1280.
 *
 * Horizontal positions follow content width (s = vpWidth / 720).
 * Vertical positions use three anchors measured on the 1220×2712 phone and the 720×1280 reference:
 * - Top HUD follows the pause button. On the tall phone the pause center is (93, 389),
 *   which is neither screen-top linear scaling nor content-top (black bar ≈ 138) plus refY * s.
 * - Bottom controls follow speed / enhance / wish. Their mutual spacing matches width scale,
 *   but the cluster sits about 53px above a stick-to-screen-bottom mapping.
 * - The 6×3 board is vertically centered in the content below the top black bar.
 *   With vpTop = 0 that centering lands too high and crosses the monster lane.
 *
 * At runtime the pause, speed, enhance and wish buttons are located on the frame and used
 * to set the top and bottom origins, so the offsets are not hard-coded to 1220×2712.
 * Board taps use the located 6×3 cell centers (refined toward a hero centroid when it stays
 * inside the cell).
 */
class MainStoryCoords {
    var sw = 0; private set
    var sh = 0; private set
    var vpLeft = 0; private set
    var vpTop = 0; private set
    var vpWidth = 0; private set
    var vpHeight = 0; private set
    var sx = 1f; private set
    var sy = 1f; private set

    var topOrigin = 0f; private set
    var bottomOrigin = 0f; private set
    var anchorsReady = false; private set

    var pauseX = -1; private set
    var pauseY = -1; private set
    var speedX = -1; private set
    var speedY = -1; private set
    var enhanceX = -1; private set
    var enhanceY = -1; private set
    var wishX = -1; private set
    var wishY = -1; private set

    var boardLeft = 0; private set
    var boardTop = 0; private set
    var boardRight = 0; private set
    var boardBottom = 0; private set
    var boardLocated = false; private set

    private val cellXs = Array(6) { IntArray(3) }
    private val cellYs = Array(6) { IntArray(3) }
    private val tapXs = Array(6) { IntArray(3) }
    private val tapYs = Array(6) { IntArray(3) }

    private var anchorW = -1
    private var anchorH = -1
    private var haveTopAnchor = false
    private var haveBottomAnchor = false

    companion object {
        const val REF_W = 720f
        const val REF_H = 1280f
        const val REF_CENTER_Y = 640f
        const val TOP_ANCHOR_Y = 260
        const val BOTTOM_ANCHOR_Y = 980
        val BOARD_COLS_X = intArrayOf(142, 229, 316, 403, 490, 577)
        val BOARD_ROWS_Y = intArrayOf(538, 622, 706)
        const val CELL_W = 82
        const val CELL_H = 78

        const val PAUSE_REF_X = 55f
        const val PAUSE_REF_Y = 98f
        const val SPEED_REF_X = 56f
        const val SPEED_REF_Y = 1042f
        const val ENHANCE_REF_X = 360f
        const val ENHANCE_REF_Y = 1229f
        const val WISH_REF_X = 625f
        const val WISH_REF_Y = 1185f

        // Placement-board outer frame in 720×1280 reference space.
        const val BOARD_REF_LEFT = 101f
        const val BOARD_REF_TOP = 499f
        const val BOARD_REF_RIGHT = 618f
        const val BOARD_REF_BOTTOM = 745f
    }

    fun ensure(w: Int, h: Int) {
        if (w == sw && h == sh && vpWidth > 0) return
        sw = w; sh = h
        if (h >= w) {
            vpLeft = 0; vpTop = 0; vpWidth = w; vpHeight = h
        } else {
            val targetW = (h * REF_W / REF_H).toInt().coerceAtMost(w)
            vpLeft = (w - targetW) / 2
            vpTop = 0
            vpWidth = targetW
            vpHeight = h
        }
        sx = if (vpWidth > 0) vpWidth / REF_W else 1f
        sy = sx
        resetAnchorsForSize()
        fallbackOrigins()
        layoutBoardFromGeometry()
    }

    fun updateFromFishingMapper(m: CoordMapper) {
        if (m.vpWidth > 0 && m.vpHeight >= m.vpWidth) {
            val changed = m.sw != sw || m.sh != sh
            sw = m.sw; sh = m.sh
            vpLeft = m.vpLeft; vpTop = m.vpTop
            vpWidth = m.vpWidth; vpHeight = m.vpHeight
            sx = vpWidth / REF_W
            sy = sx
            if (changed || anchorW != sw || anchorH != sh) {
                resetAnchorsForSize()
            }
            if (!haveTopAnchor || !haveBottomAnchor) fallbackOrigins()
            if (!boardLocated) layoutBoardFromGeometry()
        } else {
            ensure(m.sw, m.sh)
        }
    }

    private fun resetAnchorsForSize() {
        anchorW = sw
        anchorH = sh
        haveTopAnchor = false
        haveBottomAnchor = false
        anchorsReady = false
        pauseX = -1; pauseY = -1
        speedX = -1; speedY = -1
        enhanceX = -1; enhanceY = -1
        wishX = -1; wishY = -1
        boardLocated = false
    }

    private fun contentBottom(): Int = vpTop + vpHeight

    private fun fallbackOrigins() {
        val s = sx
        // Top fallback stays at the content top. Pause detection replaces it when the button is visible.
        if (!haveTopAnchor) topOrigin = vpTop.toFloat()
        if (!haveBottomAnchor) {
            val contentH = vpHeight.toFloat()
            val scaledRefH = REF_H * s
            val extra = contentH - scaledRefH
            // Tall phones lift the bottom cluster above the content bottom.
            // 53px was measured on 1220-wide content; scale that lift by width.
            val lift = if (extra > 80f * s) 53f * (vpWidth / 1220f) else 0f
            bottomOrigin = contentBottom() - lift
        }
    }

    fun x(refX: Int): Int {
        if (sw == 0) return refX
        return (vpLeft + refX * sx).roundToInt().coerceIn(0, sw - 1)
    }

    fun y(refY: Int): Int {
        if (sh == 0) return refY
        val s = sx
        val py = when {
            refY < TOP_ANCHOR_Y -> topOrigin + refY * s
            refY > BOTTOM_ANCHOR_Y -> bottomOrigin - (REF_H - refY) * s
            else -> vpTop + vpHeight / 2f + (refY - REF_CENTER_Y) * s
        }
        return py.roundToInt().coerceIn(0, sh - 1)
    }

    fun boardX(col: Int): Int = cellXs[col.coerceIn(0, 5)][0]

    fun boardY(row: Int): Int = cellYs[0][row.coerceIn(0, 2)]

    fun cellCenter(col: Int, row: Int): Pair<Int, Int> {
        val c = col.coerceIn(0, 5)
        val r = row.coerceIn(0, 2)
        return cellXs[c][r] to cellYs[c][r]
    }

    fun cellTap(col: Int, row: Int): Pair<Int, Int> {
        val c = col.coerceIn(0, 5)
        val r = row.coerceIn(0, 2)
        return tapXs[c][r] to tapYs[c][r]
    }

    fun speedTap(): Pair<Int, Int> {
        if (speedX >= 0) return speedX to speedY
        return x(62) to y(1042)
    }

    fun enhanceTap(): Pair<Int, Int> {
        if (enhanceX >= 0) {
            val dy = ((ENHANCE_REF_Y - 1215f) * sx).roundToInt()
            return enhanceX to (enhanceY - dy).coerceIn(0, sh - 1)
        }
        return x(360) to y(1215)
    }

    fun wishTap(): Pair<Int, Int> {
        if (wishX >= 0) {
            // Open-wish tap (615, 1140) relative to wish center (625, 1185).
            val dx = ((615f - WISH_REF_X) * sx).roundToInt()
            val dy = ((1140f - WISH_REF_Y) * sx).roundToInt()
            return (wishX + dx).coerceIn(0, sw - 1) to (wishY + dy).coerceIn(0, sh - 1)
        }
        return x(615) to y(1140)
    }

    fun summonTap(): Pair<Int, Int> {
        if (enhanceX >= 0) {
            val dy = ((ENHANCE_REF_Y - 1125f) * sx).roundToInt()
            return enhanceX to (enhanceY - dy).coerceIn(0, sh - 1)
        }
        if (wishX >= 0) {
            val dy = ((WISH_REF_Y - 1125f) * sx).roundToInt()
            return x(360) to (wishY - dy).coerceIn(0, sh - 1)
        }
        return x(360) to y(1125)
    }

    fun calibrate(frame: FrameRgb) {
        if (sw != frame.width || sh != frame.height || vpWidth <= 0) ensure(frame.width, frame.height)
        detectContent(frame)
        sx = vpWidth / REF_W
        sy = sx

        val pause = findBlueHex(frame, top = true)
        if (pause != null) {
            pauseX = pause[0]
            pauseY = pause[1]
            topOrigin = pauseY - PAUSE_REF_Y * sx
            haveTopAnchor = true
        }

        val speed = findBlueHex(frame, top = false)
        if (speed != null) {
            speedX = speed[0]
            speedY = speed[1]
        }
        val enhance = findEnhance(frame)
        if (enhance != null) {
            enhanceX = enhance[0]
            enhanceY = enhance[1]
        }
        val wish = findWish(frame)
        if (wish != null) {
            wishX = wish[0]
            wishY = wish[1]
        }

        val bottoms = ArrayList<Float>(3)
        if (speed != null) bottoms.add(speed[1] + (REF_H - SPEED_REF_Y) * sx)
        if (enhance != null) bottoms.add(enhance[1] + (REF_H - ENHANCE_REF_Y) * sx)
        if (wish != null) bottoms.add(wish[1] + (REF_H - WISH_REF_Y) * sx)
        if (bottoms.isNotEmpty()) {
            bottoms.sort()
            bottomOrigin = bottoms[bottoms.size / 2]
            haveBottomAnchor = true
        }
        if (!haveTopAnchor || !haveBottomAnchor) fallbackOrigins()
        anchorsReady = haveTopAnchor || haveBottomAnchor

        locateBoard(frame)
    }

    private fun detectContent(frame: FrameRgb) {
        val w = frame.width
        val h = frame.height
        if (w < 8 || h < 8) return
        val stepX = max(1, w / 180)
        fun rowBlack(y: Int): Boolean {
            var black = 0
            var n = 0
            var x = 0
            while (x < w) {
                val p = frame.rgb(x, y)
                if (max(p[0], max(p[1], p[2])) <= 22) black++
                n++
                x += stepX
            }
            return n > 0 && black.toFloat() / n >= 0.90f
        }
        var top = 0
        while (top < h - 1 && rowBlack(top)) top++
        var bot = h - 1
        while (bot > top && rowBlack(bot)) bot--
        // Keep full width unless side bars exist. Side bars are uncommon in portrait captures.
        vpLeft = 0
        vpWidth = w
        vpTop = top
        vpHeight = (bot - top + 1).coerceAtLeast(1)
        if (vpTop + vpHeight > h) vpHeight = h - vpTop
    }

    private fun findBlueHex(frame: FrameRgb, top: Boolean): IntArray? {
        val s = sx
        val x0 = vpLeft
        val x1 = (vpLeft + vpWidth * 0.30f).toInt().coerceAtMost(frame.width)
        val y0: Int
        val y1: Int
        if (top) {
            y0 = vpTop
            y1 = (vpTop + vpHeight * 0.32f).toInt().coerceAtMost(frame.height)
        } else {
            y0 = (vpTop + vpHeight * 0.62f).toInt().coerceAtLeast(0)
            y1 = (vpTop + vpHeight * 0.94f).toInt().coerceAtMost(frame.height)
        }
        val comps = components(frame, x0, y0, x1, y1, 24) { r, g, b ->
            b > 150 && b > r + 40 && b > g + 15 && r < 150 && g < 200
        }
        var best: IntArray? = null
        var bestScore = -1f
        val expectW = 44f * s
        val expectH = 50f * s
        for (c in comps) {
            val bw = c[3] - c[1] + 1
            val bh = c[4] - c[2] + 1
            if (bw < expectW * 0.72f || bw > expectW * 1.35f) continue
            if (bh < expectH * 0.70f || bh > expectH * 1.40f) continue
            val white = whiteRatio(frame, c[1], c[2], c[3] + 1, c[4] + 1)
            if (white < 0.06f) continue
            val score = c[0].toFloat() - abs(bw - expectW) - abs(bh - expectH)
            if (score > bestScore) {
                bestScore = score
                best = intArrayOf(c[5], c[6])
            }
        }
        return best
    }

    private fun findEnhance(frame: FrameRgb): IntArray? {
        val s = sx
        val x0 = (vpLeft + vpWidth * 0.20f).toInt()
        val x1 = (vpLeft + vpWidth * 0.80f).toInt().coerceAtMost(frame.width)
        val y0 = (vpTop + vpHeight * 0.82f).toInt().coerceAtLeast(0)
        val y1 = frame.height
        val comps = components(frame, x0, y0, x1, y1, 80) { r, g, b ->
            g > 150 && b > 160 && r < 150 && b > r + 40 && g > r + 30
        }
        var best: IntArray? = null
        var bestArea = 0
        val expectW = 250f * s
        for (c in comps) {
            val bw = c[3] - c[1] + 1
            val bh = c[4] - c[2] + 1
            if (bw < expectW * 0.55f || bw > expectW * 1.45f) continue
            if (bh < 28f * s || bh > 90f * s) continue
            if (c[0] > bestArea) {
                bestArea = c[0]
                best = intArrayOf(c[5], c[6])
            }
        }
        return best
    }

    private fun findWish(frame: FrameRgb): IntArray? {
        val s = sx
        val x0 = (vpLeft + vpWidth * 0.66f).toInt()
        val x1 = frame.width
        val y0 = (vpTop + vpHeight * 0.76f).toInt().coerceAtLeast(0)
        val y1 = frame.height
        val comps = components(frame, x0, y0, x1, y1, 40) { r, g, b ->
            r > 190 && g > 170 && g < 230 && b > 120 && b < 200 && r > b + 30 && g > b + 15 && r >= g - 8
        }
        var best: IntArray? = null
        var bestArea = 0
        for (c in comps) {
            val bw = c[3] - c[1] + 1
            val bh = c[4] - c[2] + 1
            if (bw < 70f * s || bh > 55f * s || bh < 10f * s) continue
            if (bw < bh * 1.6f) continue
            if (c[0] > bestArea) {
                bestArea = c[0]
                // Label sits slightly left of the card center. Shift toward the measured card center.
                val cx = c[5] + (12.3f * s).roundToInt()
                best = intArrayOf(cx.coerceIn(0, frame.width - 1), c[6])
            }
        }
        return best
    }

    private fun layoutBoardFromGeometry() {
        val left = x(BOARD_REF_LEFT.roundToInt())
        val right = x(BOARD_REF_RIGHT.roundToInt())
        val top = y(BOARD_REF_TOP.roundToInt())
        val bottom = y(BOARD_REF_BOTTOM.roundToInt())
        setBoard(left, top, right, bottom, located = false)
    }

    private fun locateBoard(frame: FrameRgb) {
        layoutBoardFromGeometry()
        boardLocated = true
        refineHeroTaps(frame)
    }

    private fun setBoard(left: Int, top: Int, right: Int, bottom: Int, located: Boolean) {
        boardLeft = left
        boardTop = top
        boardRight = right
        boardBottom = bottom
        boardLocated = located
        val bw = (right - left).toFloat().coerceAtLeast(1f)
        val bh = (bottom - top).toFloat().coerceAtLeast(1f)
        for (c in 0 until 6) {
            val fx = (BOARD_COLS_X[c] - BOARD_REF_LEFT) / (BOARD_REF_RIGHT - BOARD_REF_LEFT)
            for (r in 0 until 3) {
                val fy = (BOARD_ROWS_Y[r] - BOARD_REF_TOP) / (BOARD_REF_BOTTOM - BOARD_REF_TOP)
                val cx = (left + fx * bw).roundToInt().coerceIn(0, max(0, sw - 1))
                val cy = (top + fy * bh).roundToInt().coerceIn(0, max(0, sh - 1))
                cellXs[c][r] = cx
                cellYs[c][r] = cy
                tapXs[c][r] = cx
                tapYs[c][r] = cy
            }
        }
    }

    private fun refineHeroTaps(frame: FrameRgb) {
        val halfW = (CELL_W * 0.48f * sx).roundToInt().coerceAtLeast(8)
        val halfH = (CELL_H * 0.48f * sx).roundToInt().coerceAtLeast(8)
        for (c in 0 until 6) {
            for (r in 0 until 3) {
                val cx = cellXs[c][r]
                val cy = cellYs[c][r]
                var sxSum = 0L
                var sySum = 0L
                var n = 0
                var total = 0
                val x1 = (cx - halfW).coerceAtLeast(0)
                val x2 = (cx + halfW).coerceAtMost(frame.width - 1)
                val y1 = (cy - halfH).coerceAtLeast(0)
                val y2 = (cy + halfH).coerceAtMost(frame.height - 1)
                var y = y1
                while (y <= y2) {
                    var x = x1
                    while (x <= x2) {
                        val p = frame.rgb(x, y)
                        total++
                        if (!isBoardGrass(p[0], p[1], p[2])) {
                            sxSum += x
                            sySum += y
                            n++
                        }
                        x += 2
                    }
                    y += 2
                }
                if (total == 0 || n < total * 0.12f) continue
                val hx = (sxSum / n).toInt()
                val hy = (sySum / n).toInt()
                // Monster sprites on the lane above the top row pull the centroid upward.
                // Only accept a hero centroid that stays near the located cell center.
                if (abs(hx - cx) <= halfW * 0.28f && abs(hy - cy) <= halfH * 0.28f) {
                    tapXs[c][r] = hx
                    tapYs[c][r] = hy
                }
            }
        }
    }

    private fun isBoardGrass(r: Int, g: Int, b: Int): Boolean {
        return r in 90..145 && g in 95..150 && b in 55..110 && abs(g - r) <= 28 && g > b + 10 && r > b + 6
    }

    private fun whiteRatio(frame: FrameRgb, x1: Int, y1: Int, x2: Int, y2: Int): Float {
        var white = 0
        var n = 0
        var y = y1.coerceAtLeast(0)
        val yb = y2.coerceAtMost(frame.height)
        val xa = x1.coerceAtLeast(0)
        val xb = x2.coerceAtMost(frame.width)
        while (y < yb) {
            var x = xa
            while (x < xb) {
                val p = frame.rgb(x, y)
                if (p[0] > 200 && p[1] > 200 && p[2] > 200) white++
                n++
                x++
            }
            y++
        }
        return if (n == 0) 0f else white.toFloat() / n
    }

    /** Connected components. Each item: area, x1, y1, x2, y2, cx, cy. */
    private fun components(
        frame: FrameRgb,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        minArea: Int,
        pred: (Int, Int, Int) -> Boolean,
    ): List<IntArray> {
        val xa = x0.coerceIn(0, frame.width - 1)
        val ya = y0.coerceIn(0, frame.height - 1)
        val xb = x1.coerceIn(xa + 1, frame.width)
        val yb = y1.coerceIn(ya + 1, frame.height)
        val w = xb - xa
        val h = yb - ya
        val mask = BooleanArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val p = frame.rgb(xa + x, ya + y)
                mask[y * w + x] = pred(p[0], p[1], p[2])
            }
        }
        val seen = BooleanArray(w * h)
        val out = ArrayList<IntArray>()
        val stack = IntArray(w * h)
        for (i in mask.indices) {
            if (!mask[i] || seen[i]) continue
            var sp = 0
            stack[sp++] = i
            seen[i] = true
            var area = 0
            var minX = w
            var minY = h
            var maxX = 0
            var maxY = 0
            var sumX = 0L
            var sumY = 0L
            while (sp > 0) {
                val cur = stack[--sp]
                val cy = cur / w
                val cx = cur - cy * w
                area++
                if (cx < minX) minX = cx
                if (cy < minY) minY = cy
                if (cx > maxX) maxX = cx
                if (cy > maxY) maxY = cy
                sumX += cx
                sumY += cy
                for (ny in cy - 1..cy + 1) {
                    for (nx in cx - 1..cx + 1) {
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                        val ni = ny * w + nx
                        if (seen[ni] || !mask[ni]) continue
                        seen[ni] = true
                        stack[sp++] = ni
                    }
                }
            }
            if (area < minArea) continue
            out.add(
                intArrayOf(
                    area,
                    minX + xa,
                    minY + ya,
                    maxX + xa,
                    maxY + ya,
                    (sumX / area).toInt() + xa,
                    (sumY / area).toInt() + ya,
                )
            )
        }
        return out
    }
}
