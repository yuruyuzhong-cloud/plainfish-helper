package io.github.plainfish.common

/**
 * Color / layout detectors for main-story battle UI.
 * All rectangles are in 720×1280 reference space; [coords] maps them to device pixels.
 */
class MainStoryVision(private val coords: MainStoryCoords) {

    enum class Screen { UNKNOWN, IN_BATTLE, BOSS_PICKER, BATTLE_END, MYTHIC_PANEL, LOBBY }

    fun mapRect(x1: Int, y1: Int, x2: Int, y2: Int): IntArray {
        return intArrayOf(coords.x(x1), coords.y(y1), coords.x(x2), coords.y(y2))
    }

    fun hasPauseBtn(frame: FrameRgb): Boolean {
        if (coords.pauseX >= 0) return true
        // Fallback for callers that have not calibrated yet: sample the mapped pause icon.
        val r = mapRect(38, 60, 68, 90)
        val m = frame.meanRect(r[0], r[1], r[2], r[3])
        return m[2] > 130f && m[0] < 120f
    }

    fun hasBattleControls(): Boolean {
        val bottom = (if (coords.speedX >= 0) 1 else 0) +
            (if (coords.enhanceX >= 0) 1 else 0) +
            (if (coords.wishX >= 0) 1 else 0)
        return coords.pauseX >= 0 || bottom >= 2
    }

    /** Detect the 「快速开始」 orange/gold button at (465, 1020) on the main-story battle lobby. */
    fun isLobbyQuickStart(frame: FrameRgb): Boolean {
        if (hasPauseBtn(frame) || isBossPicker(frame) || isBattleEnd(frame)) return false
        val btn = mapRect(370, 990, 560, 1050)
        val orange = frame.ratio(btn[0], btn[1], btn[2], btn[3]) { rr, g, b ->
            rr > 190 && g > 110 && g < 210 && b < 110
        }
        return orange > 0.35f
    }

    fun isBossPicker(frame: FrameRgb): Boolean {
        val sel = mapRect(265, 865, 455, 930)
        val ban = mapRect(230, 185, 490, 235)
        val orange = frame.ratio(sel[0], sel[1], sel[2], sel[3]) { rr, g, b -> rr > 195 && g > 115 && b < 145 }
        val cream = frame.ratio(ban[0], ban[1], ban[2], ban[3]) { rr, g, b -> rr > 230 && g > 220 && b > 200 }
        return orange > 0.45f && cream > 0.35f
    }

    fun isBattleEnd(frame: FrameRgb): Boolean {
        if (hasPauseBtn(frame) || isBossPicker(frame)) return false
        val mid = mapRect(120, 500, 600, 650)
        val ok = mapRect(265, 1155, 455, 1215)
        val m = frame.meanRect(mid[0], mid[1], mid[2], mid[3])
        val orange = frame.ratio(ok[0], ok[1], ok[2], ok[3]) { rr, g, b -> rr > 195 && g > 115 && b < 130 }
        return m[0] > 165f && m[1] > 175f && m[2] > 200f && orange > 0.25f
    }

    fun isMythicPanelOpen(frame: FrameRgb): Boolean {
        val left = mapRect(40, 360, 220, 920)
        val cream = frame.ratio(left[0], left[1], left[2], left[3]) { rr, g, b -> rr > 210 && g > 200 && b > 180 }
        val accent = frame.ratio(left[0], left[1], left[2], left[3]) { rr, g, b -> rr > 160 && g < 120 && b < 120 }
        return cream > 0.18f && accent > 0.02f
    }

    fun hasMythicBadge(frame: FrameRgb): Boolean {
        val cx = coords.x(153); val cy = coords.y(1107)
        val rad = (16 * coords.sx).toInt().coerceAtLeast(8)
        var red = 0; var white = 0
        for (y in (cy - rad)..(cy + rad)) {
            for (x in (cx - rad)..(cx + rad)) {
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) > rad * rad) continue
                val p = frame.rgb(x, y)
                if (p[0] > 170 && p[0] - p[1] > 55 && p[0] - p[2] > 45) red++
                if (p[0] > 200 && p[1] > 200 && p[2] > 200) white++
            }
        }
        return red >= 40 && white >= 8
    }

    fun hasShortcutSlot(frame: FrameRgb, slot: Int): Pair<Boolean, Float> {
        val box = if (slot == 1) mapRect(18, 185, 128, 305) else mapRect(18, 305, 128, 425)
        val gold = frame.ratio(box[0], box[1], box[2], box[3]) { rr, g, b -> rr > 200 && g > 155 && b < 115 }
        return (gold > 0.075f) to gold
    }

    fun hasGreenLordBtn(frame: FrameRgb): Boolean {
        val box = mapRect(45, 568, 185, 630)
        val green = frame.ratio(box[0], box[1], box[2], box[3]) { rr, g, b -> g > 145 && rr < 120 && b < 120 }
        return green > 0.20f
    }

    /** Detect the brown/gold 「合成」 button centred ~63px below a tapped hero tile. */
    fun hasMergeBtn(frame: FrameRgb, cx: Int, cy: Int): Boolean {
        val by = (cy + 63 * coords.sy).toInt().coerceAtMost(frame.height - 1)
        val x1 = (cx - 46 * coords.sx).toInt().coerceAtLeast(0)
        val x2 = (cx + 46 * coords.sx).toInt().coerceAtMost(frame.width)
        val y1 = (by - 18 * coords.sy).toInt().coerceAtLeast(0)
        val y2 = (by + 18 * coords.sy).toInt().coerceAtMost(frame.height)
        val warm = frame.ratio(x1, y1, x2, y2) { rr, g, b ->
            (rr > 150 && g > 85 && b < 85 && rr - b > 65)
        }
        val white = frame.ratio(x1, y1, x2, y2) { rr, g, b -> rr > 200 && g > 200 && b > 200 }
        return warm > 0.28f && white > 0.03f
    }

    fun findSellBtn(frame: FrameRgb, cx: Int, cy: Int): Pair<IntArray?, Float> {
        var bestScore = -1f
        var best: IntArray? = null
        var dy = (-112 * coords.sy).toInt()
        val dyEnd = (-52 * coords.sy).toInt()
        val dyStep = (3 * coords.sy).toInt().coerceAtLeast(2)
        while (dy <= dyEnd) {
            var dx = (-18 * coords.sx).toInt()
            val dxEnd = (18 * coords.sx).toInt()
            val dxStep = (3 * coords.sx).toInt().coerceAtLeast(2)
            while (dx <= dxEnd) {
                val x1 = cx - (57 * coords.sx).toInt() + dx
                val y1 = cy + dy
                val x2 = x1 + (115 * coords.sx).toInt()
                val y2 = y1 + (65 * coords.sy).toInt()
                if (x1 >= 0 && y1 >= 0 && x2 <= frame.width && y2 <= frame.height) {
                    val red = frame.ratio(x1, y1, x2, y2) { rr, g, b -> rr > 150 && rr - g > 70 && rr - b > 55 }
                    val white = frame.ratio(x1, y1, x2, y2) { rr, g, b -> rr > 195 && g > 195 && b > 195 }
                    val sc = red + white
                    if (sc > bestScore) {
                        bestScore = sc
                        if (red >= 0.40f && white >= 0.035f) {
                            best = intArrayOf(x1 + (57 * coords.sx).toInt(), y1 + (32 * coords.sy).toInt())
                        } else best = null
                    }
                }
                dx += dxStep
            }
            dy += dyStep
        }
        return best to bestScore
    }

    fun monsterBarRatio(frame: FrameRgb): Float {
        val bar = mapRect(240, 156, 515, 172)
        return frame.ratio(bar[0], bar[1], bar[2], bar[3]) { rr, g, b -> rr > 165 && g < 95 && b < 95 }
    }

    fun classify(frame: FrameRgb): Screen {
        if (hasBattleControls() || hasPauseBtn(frame)) return Screen.IN_BATTLE
        if (isBossPicker(frame)) return Screen.BOSS_PICKER
        if (isBattleEnd(frame)) return Screen.BATTLE_END
        if (isMythicPanelOpen(frame)) return Screen.MYTHIC_PANEL
        if (isLobbyQuickStart(frame)) return Screen.LOBBY
        return Screen.UNKNOWN
    }

    fun endConfirmPoint(): Pair<Int, Int> = coords.x(360) to coords.y(1185)

    fun bossCardPoint(card: Int): Pair<Int, Int> {
        val x = when (card) {
            1 -> 135; 2 -> 360; else -> 585
        }
        return coords.x(x) to coords.y(470)
    }

    fun bossSelectPoint(): Pair<Int, Int> = coords.x(360) to coords.y(895)
}
