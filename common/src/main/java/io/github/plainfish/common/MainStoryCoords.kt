package io.github.plainfish.common

/**
 * Main-story battle UI is calibrated on 720×1280 portrait (9:16).
 * Uses 3-zone anchor mapping scaled by content width (s = vpWidth / 720f):
 * - Top HUD (refY < 260): top-anchored
 * - Bottom bar (refY > 980): bottom-anchored
 * - Middle board (260..980): vertical-center-anchored
 * On 720×1280 all three zones are identical to linear scaling; on tall phones (e.g. 1220×2712)
 * the top HUD, centered 6×3 board, and bottom controls stay aligned without vertical stretching.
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
    }

    fun updateFromFishingMapper(m: CoordMapper) {
        if (m.vpWidth > 0 && m.vpHeight >= m.vpWidth) {
            sw = m.sw; sh = m.sh
            vpLeft = m.vpLeft; vpTop = m.vpTop
            vpWidth = m.vpWidth; vpHeight = m.vpHeight
            sx = vpWidth / REF_W
            sy = sx
        } else {
            ensure(m.sw, m.sh)
        }
    }

    fun x(refX: Int): Int {
        if (sw == 0) return refX
        return (vpLeft + refX * sx).toInt().coerceIn(0, sw - 1)
    }

    fun y(refY: Int): Int {
        if (sh == 0) return refY
        val s = sx
        val py = when {
            refY < TOP_ANCHOR_Y -> vpTop + refY * s
            refY > BOTTOM_ANCHOR_Y -> vpTop + vpHeight - (REF_H - refY) * s
            else -> vpTop + vpHeight / 2f + (refY - REF_CENTER_Y) * s
        }
        return py.toInt().coerceIn(0, sh - 1)
    }

    fun boardX(col: Int): Int = x(BOARD_COLS_X[col])
    fun boardY(row: Int): Int = y(BOARD_ROWS_Y[row])
}
