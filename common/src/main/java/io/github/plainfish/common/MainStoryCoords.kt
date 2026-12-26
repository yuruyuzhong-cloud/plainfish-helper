package io.github.plainfish.common

/**
 * Main-story battle UI is calibrated on MuMu 720×1280 portrait.
 * Coordinates scale to the game content viewport (letterboxed black bars ignored).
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
        val BOARD_COLS_X = intArrayOf(142, 229, 316, 403, 490, 577)
        val BOARD_ROWS_Y = intArrayOf(538, 622, 706)
        const val CELL_W = 82
        const val CELL_H = 78
    }

    fun ensure(w: Int, h: Int) {
        if (w == sw && h == sh) return
        sw = w; sh = h
        // Prefer portrait content. If capture is landscape, assume centered 9:16 pillarbox.
        if (h >= w) {
            vpLeft = 0; vpTop = 0; vpWidth = w; vpHeight = h
        } else {
            val targetW = (h * REF_W / REF_H).toInt().coerceAtMost(w)
            vpLeft = (w - targetW) / 2
            vpTop = 0
            vpWidth = targetW
            vpHeight = h
        }
        sx = vpWidth / REF_W
        sy = vpHeight / REF_H
    }

    fun updateFromFishingMapper(m: CoordMapper) {
        // If fishing mapper already found a portrait content box, reuse it.
        if (m.vpWidth > 0 && m.vpHeight >= m.vpWidth) {
            sw = m.sw; sh = m.sh
            vpLeft = m.vpLeft; vpTop = m.vpTop
            vpWidth = m.vpWidth; vpHeight = m.vpHeight
            sx = vpWidth / REF_W
            sy = vpHeight / REF_H
        } else {
            ensure(m.sw, m.sh)
        }
    }

    fun x(refX: Int): Int = (vpLeft + refX * sx).toInt()
    fun y(refY: Int): Int = (vpTop + refY * sy).toInt()
    fun rx(deviceX: Int): Int = ((deviceX - vpLeft) / sx).toInt()
    fun ry(deviceY: Int): Int = ((deviceY - vpTop) / sy).toInt()

    fun boardX(col: Int): Int = x(BOARD_COLS_X[col])
    fun boardY(row: Int): Int = y(BOARD_ROWS_Y[row])
}
