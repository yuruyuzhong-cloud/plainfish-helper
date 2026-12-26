package io.github.plainfish.common

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class FishState {
    IDLE_CAST, REELING, RESULT_CONTINUE, BAIT_POPUP, TRANSITION
}

data class ArcResult(
    val trackFrac: Float = 0f,
    val slider: Pair<Float, Float>? = null,
    val center: Float? = null,
    val fish: Float? = null,
)

data class ClassifyResult(
    val state: FishState,
    val arc: ArcResult,
    val castFrac: Float = 0f,
    val contFrac: Float = 0f,
    val topLum: Float = 0f,
    val allLum: Float = 0f,
    val beigeFrac: Float = 0f,
)

/** Pixel source in device pixel space. */
interface PixelSource {
    val width: Int
    val height: Int
    /** Returns RGB at device pixel (x,y). */
    fun rgb(x: Int, y: Int): IntArray
}

class CoordMapper {
    var sw = 0
        private set
    var sh = 0
        private set
    var sx = 1f
        private set
    var sy = 1f
        private set

    var vpLeft = 0
        private set
    var vpTop = 0
        private set
    var vpWidth = 0
        private set
    var vpHeight = 0
        private set

    private var hasViewport = false
    private var pendingLeft = -1
    private var pendingTop = -1
    private var pendingW = -1
    private var pendingH = -1
    private var pendingHits = 0

    fun ensure(w: Int, h: Int) {
        if (w != sw || h != sh) {
            sw = w
            sh = h
            vpLeft = 0
            vpTop = 0
            vpWidth = w
            vpHeight = h
            hasViewport = false
            pendingHits = 0
            sx = if (vpWidth > 0) vpWidth / REF_W else 1f
            sy = sx
        }
    }

    /** Detect stable pure-black borders and update the game content viewport. */
    fun updateViewport(src: PixelSource) {
        ensure(src.width, src.height)
        val cand = detectContent(src) ?: return
        if (!hasViewport) {
            applyViewport(cand)
            return
        }
        // Same screen: do not shrink a previously valid viewport.
        // Bait popups darken the bottom and can look like a new black border.
        if (cand[2] < vpWidth * 0.97f || cand[3] < vpHeight * 0.97f) {
            return
        }
        val same = kotlin.math.abs(cand[0] - vpLeft) <= 4 &&
            kotlin.math.abs(cand[1] - vpTop) <= 4 &&
            kotlin.math.abs(cand[2] - vpWidth) <= 6 &&
            kotlin.math.abs(cand[3] - vpHeight) <= 6
        if (same) {
            applyViewport(cand)
            pendingHits = 0
            return
        }
        val samePending = kotlin.math.abs(cand[0] - pendingLeft) <= 4 &&
            kotlin.math.abs(cand[1] - pendingTop) <= 4 &&
            kotlin.math.abs(cand[2] - pendingW) <= 6 &&
            kotlin.math.abs(cand[3] - pendingH) <= 6
        if (samePending) pendingHits++ else {
            pendingLeft = cand[0]
            pendingTop = cand[1]
            pendingW = cand[2]
            pendingH = cand[3]
            pendingHits = 1
        }
        if (pendingHits >= 2) {
            applyViewport(cand)
            pendingHits = 0
        }
    }

    private fun applyViewport(c: IntArray) {
        vpLeft = c[0]
        vpTop = c[1]
        vpWidth = c[2]
        vpHeight = c[3]
        hasViewport = true
        sx = vpWidth / REF_W
        sy = sx
    }

    /**
     * Bottom-anchored Y mapping: y is a reference coordinate (1220x2712 space) and the result keeps
     * the same distance from the bottom of the game content, scaled by content width.
     * Used for harbor controls (「出海钓鱼」) that sit a fixed distance above the bottom nav bar.
     */
    fun mapYBottom(y: Float): Float {
        if (sh == 0) return y
        return vpTop + vpHeight - (REF_H - y) * sx
    }

    fun contentIsPortrait(): Boolean = vpHeight >= vpWidth && vpWidth > 0

    fun mapX(x: Float): Float = if (sw == 0) x else vpLeft + x * sx

    fun mapY(y: Float): Float {
        if (sh == 0) return y
        val s = sx
        return when {
            y < TOP_ANCHOR_Y -> vpTop + (y - REF_CONTENT_TOP) * s
            y > BOTTOM_ANCHOR_Y -> vpTop + vpHeight - (REF_H - y) * s
            else -> vpTop + vpHeight / 2f + (y - REF_CENTER_Y) * s
        }
    }

    private fun detectContent(src: PixelSource): IntArray? {
        val w = src.width
        val h = src.height
        if (w < 8 || h < 8) return null
        val stepX = maxOf(1, w / 180)
        val stepY = maxOf(1, h / 240)

        fun colBlack(x: Int): Boolean {
            var black = 0
            var n = 0
            var y = 0
            while (y < h) {
                val p = src.rgb(x, y)
                if (maxOf(p[0], maxOf(p[1], p[2])) <= 22) black++
                n++
                y += stepY
            }
            return n > 0 && black.toFloat() / n >= 0.90f
        }
        fun rowBlack(y: Int): Boolean {
            var black = 0
            var n = 0
            var x = 0
            while (x < w) {
                val p = src.rgb(x, y)
                if (maxOf(p[0], maxOf(p[1], p[2])) <= 22) black++
                n++
                x += stepX
            }
            return n > 0 && black.toFloat() / n >= 0.90f
        }

        var left = 0
        while (left < w - 1 && colBlack(left)) left++
        var right = w - 1
        while (right > left && colBlack(right)) right--
        var top = 0
        while (top < h - 1 && rowBlack(top)) top++
        var bot = h - 1
        while (bot > top && rowBlack(bot)) bot--

        val cw = right - left + 1
        val ch = bot - top + 1
        if (cw < w * 0.25f || ch < h * 0.25f) return null

        var sum = 0.0
        var n = 0
        var y = top
        val syStep = maxOf(1, ch / 36)
        val sxStep = maxOf(1, cw / 24)
        while (y <= bot) {
            var x = left
            while (x <= right) {
                val p = src.rgb(x, y)
                sum += (p[0] + p[1] + p[2]) / 3.0
                n++
                x += sxStep
            }
            y += syStep
        }
        val mean = if (n == 0) 0.0 else sum / n
        // Dark transition / bait popup: keep previous viewport.
        if (mean < 82.0) return null
        return intArrayOf(left, top, cw, ch)
    }

    companion object {
        const val REF_W = 1220f
        const val REF_H = 2712f
        const val REF_CONTENT_TOP = 138f
        const val REF_CENTER_Y = 1425f
        const val TOP_ANCHOR_Y = 500f
        const val BOTTOM_ANCHOR_Y = 2450f
    }
}

object VisionConsts {
    const val ARC_CX = 610.9f
    const val ARC_CY = 1781.4f
    val RADII = floatArrayOf(300f, 308f, 316f, 324f, 332f)
    const val TH0 = -91
    const val TH1 = 91
    const val TH_STEP = 1
    val CAST_BTN = floatArrayOf(609.5f, 1855.0f)
    val HOLD_BTN = floatArrayOf(610.8f, 1866.8f)
    val CONT_BTN = floatArrayOf(608.3f, 2056.0f)
    /** 「出海钓鱼」 on the fishery harbor (晴野岸渔场), measured on 720x1280 and converted with bottom anchoring. */
    val HARBOR_BTN = floatArrayOf(609.0f, 2290.0f)
    val N_TH: Int get() = ((TH1 - TH0) / TH_STEP) + 1
    fun thetaAt(i: Int): Float = (TH0 + i * TH_STEP).toFloat()
}

/** Exact color rules from ordinary_fishing_accessibility.js (matching offline Python). */
object ColorRules {
    fun isCyan(r: Int, g: Int, b: Int): Boolean =
        b > 170 && (b - r) > 55 && g > 150 && b >= g - 25

    fun isOlive(r: Int, g: Int, b: Int): Boolean {
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        return mx < 170 && g >= r - 10 && g > b + 6 && mn < 150 && !isCyan(r, g, b)
    }

    fun isCastRim(r: Int, g: Int, b: Int): Boolean {
        val m = (r + g + b) / 3f
        return r < 190 && g < 140 && b < 120 && r > g - 5 && m > 25f && m < 140f
    }

    fun isContinue(r: Int, g: Int, b: Int): Boolean =
        r > 175 && g > 100 && g < 200 && b > 40 && b < 130 && (r - b) > 80 && (r - g) > 35

    fun isBeige(r: Int, g: Int, b: Int): Boolean =
        r > 200 && g > 180 && b > 140 && r >= b && (r - b) < 90
}

class FishingVision(private val mapper: CoordMapper) {
    private val nTh = VisionConsts.N_TH
    private val nR = VisionConsts.RADII.size

    private val castRimPts: List<FloatArray>
    private val contPts: List<FloatArray>
    private val topPts: List<FloatArray>
    private val allPts: List<FloatArray>
    private val panelPts: List<FloatArray>

    init {
        val cast = ArrayList<FloatArray>()
        var ang = 0
        while (ang < 360) {
            val a = ang * Math.PI / 180.0
            for (rs in floatArrayOf(140f, 146f, 152f)) {
                cast.add(
                    floatArrayOf(
                        (VisionConsts.CAST_BTN[0] + rs * cos(a)).toFloat(),
                        (VisionConsts.CAST_BTN[1] + rs * sin(a)).toFloat(),
                    )
                )
            }
            ang += 10
        }
        castRimPts = cast

        val cont = ArrayList<FloatArray>()
        for (x in intArrayOf(500, 520, 540, 690, 710, 730)) {
            for (y in intArrayOf(2030, 2056, 2080)) {
                cont.add(floatArrayOf(x.toFloat(), y.toFloat()))
            }
        }
        contPts = cont

        val top = ArrayList<FloatArray>()
        var X = 100
        while (X < 1120) {
            var Y = 200
            while (Y < 420) {
                top.add(floatArrayOf(X.toFloat(), Y.toFloat()))
                Y += 40
            }
            X += 60
        }
        topPts = top

        val all = ArrayList<FloatArray>()
        X = 80
        while (X < 1160) {
            var Y = 200
            while (Y < 2600) {
                all.add(floatArrayOf(X.toFloat(), Y.toFloat()))
                Y += 120
            }
            X += 90
        }
        allPts = all

        val panel = ArrayList<FloatArray>()
        X = 400
        while (X < 830) {
            var Y = 1100
            while (Y < 1500) {
                panel.add(floatArrayOf(X.toFloat(), Y.toFloat()))
                Y += 50
            }
            X += 50
        }
        panelPts = panel
    }

    private fun pixelRGB(src: PixelSource, X: Float, Y: Float): IntArray {
        val x = mapper.mapX(X).roundToInt().coerceIn(0, src.width - 1)
        val y = mapper.mapY(Y).roundToInt().coerceIn(0, src.height - 1)
        return src.rgb(x, y)
    }

    private fun luma(p: IntArray): Float = (p[0] + p[1] + p[2]) / 3f

    private fun median(arr: List<Float>): Float {
        if (arr.isEmpty()) return 0f
        val s = arr.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 0) (s[m - 1] + s[m]) / 2f else s[m]
    }

    /** Exact JS runsOf(mask, gap): consecutive true indices with index diff > gap split runs. */
    private fun runsOf(mask: BooleanArray, gap: Int): List<IntArray> {
        val runs = ArrayList<IntArray>()
        var s = -1
        var prev = -1
        for (i in mask.indices) {
            if (!mask[i]) continue
            if (s < 0) {
                s = i; prev = i; continue
            }
            if (i - prev > gap) {
                runs.add(intArrayOf(s, prev))
                s = i
            }
            prev = i
        }
        if (s >= 0) runs.add(intArrayOf(s, prev))
        return runs
    }

    fun analyzeArc(src: PixelSource): ArcResult {
        val P = Array(nTh) { Array(nR) { IntArray(3) } }
        val lum = Array(nTh) { FloatArray(nR) }
        val cyan = Array(nTh) { BooleanArray(nR) }
        val olive = Array(nTh) { BooleanArray(nR) }
        val nc = IntArray(nTh)
        val no = IntArray(nTh)

        for (i in 0 until nTh) {
            val th = Math.toRadians(VisionConsts.thetaAt(i).toDouble())
            val s = sin(th); val c = cos(th)
            var cN = 0; var oN = 0
            for (j in 0 until nR) {
                val r = VisionConsts.RADII[j]
                val px = VisionConsts.ARC_CX + (r * s).toFloat()
                val py = VisionConsts.ARC_CY - (r * c).toFloat()
                val rgb = pixelRGB(src, px, py)
                P[i][j] = rgb
                val isC = ColorRules.isCyan(rgb[0], rgb[1], rgb[2])
                val isO = ColorRules.isOlive(rgb[0], rgb[1], rgb[2])
                cyan[i][j] = isC
                olive[i][j] = isO
                if (isC) cN++
                if (isO) oN++
                lum[i][j] = luma(rgb)
            }
            nc[i] = cN
            no[i] = oN
        }

        var trackHits = 0
        for (i in 0 until nTh) {
            if (nc[i] + no[i] >= 3) trackHits++
        }
        val trackFrac = trackHits.toFloat() / nTh
        val out = ArcResult(trackFrac = trackFrac)

        val mask = BooleanArray(nTh) { nc[it] >= 2 }
        val raw = runsOf(mask, 1)
        val merged = ArrayList<IntArray>()
        for (seg in raw) {
            if (merged.isNotEmpty() &&
                VisionConsts.thetaAt(seg[0]) - VisionConsts.thetaAt(merged.last()[1]) <= 12f
            ) {
                merged.last()[1] = seg[1]
            } else {
                merged.add(intArrayOf(seg[0], seg[1]))
            }
        }
        var best: Triple<Int, Int, Int>? = null
        for (seg in merged) {
            var s = 0
            for (k in seg[0]..seg[1]) s += nc[k]
            if (best == null || s > best.first) best = Triple(s, seg[0], seg[1])
        }
        if (best == null || best.first < 8) return out
        val a = best.second; val b = best.third

        val cs = ArrayList<Float>()
        for (i in a..b) for (j in 0 until nR) if (cyan[i][j]) cs.add(lum[i][j])
        val refC = median(cs)
        val ol = ArrayList<Float>()
        for (i in 0 until nTh) {
            if (i in (a - 2)..(b + 2)) continue
            var oc = 0
            for (j in 0 until nR) if (olive[i][j]) oc++
            if (oc < 3) continue
            for (j in 0 until nR) if (olive[i][j]) ol.add(lum[i][j])
        }
        val refO = if (ol.isNotEmpty()) median(ol) else 115f

        val darkScore = FloatArray(nTh)
        val brightN = IntArray(nTh)
        val darkOut = IntArray(nTh)
        for (i in 0 until nTh) {
            var ds = 0f; var bn = 0; var dout = 0
            for (j in 0 until nR) {
                ds += max(0f, refC - 35f - lum[i][j])
                if (lum[i][j] > refO + 45f && !cyan[i][j]) bn++
                val mx = max(P[i][j][0], max(P[i][j][1], P[i][j][2]))
                if (mx < 100 && !olive[i][j]) dout++
            }
            darkScore[i] = ds; brightN[i] = bn; darkOut[i] = dout
        }

        val ev = FloatArray(nTh)
        for (i in 0 until nTh) {
            ev[i] = if (i in a..b) {
                darkScore[i] / 20f + max(0, (nR - nc[i]) - 1) * 0.5f
            } else brightN[i].toFloat()
        }
        for (i in 0 until nTh) {
            if (i in a..b) continue
            if (darkOut[i] <= 0) continue
            var near = 0
            for (k in max(0, i - 3)..min(nTh - 1, i + 4)) near += brightN[k]
            if (near >= 2) ev[i] += 0.5f * darkOut[i]
        }

        val evMask = BooleanArray(nTh) { ev[it] >= 0.8f }
        val groups = runsOf(evMask, 2)
        var bestFish: Pair<Float, Float>? = null
        for (g in groups) {
            val g0 = g[0]; val g1 = g[1]
            var w = 0f
            for (k in g0..g1) w += ev[k]
            if (w < 3f || (g1 - g0) < 1) continue
            val lo = VisionConsts.thetaAt(g0); val hi = VisionConsts.thetaAt(g1)
            if (hi - lo <= 3f) {
                val insideCap = (VisionConsts.thetaAt(a) - 1f <= lo && hi <= VisionConsts.thetaAt(b) + 1f) &&
                    min(
                        abs(lo - VisionConsts.thetaAt(a)),
                        min(
                            abs(hi - VisionConsts.thetaAt(a)),
                            min(abs(lo - VisionConsts.thetaAt(b)), abs(hi - VisionConsts.thetaAt(b)))
                        )
                    ) <= 3f
                if (insideCap || lo <= -88f || hi >= 88f) continue
            }
            var sw = 0f; var sx = 0f
            for (k in g0..g1) { sw += ev[k]; sx += VisionConsts.thetaAt(k) * ev[k] }
            val c = sx / sw
            if (bestFish == null || w > bestFish.second) bestFish = c to w
        }
        return ArcResult(
            trackFrac = trackFrac,
            slider = VisionConsts.thetaAt(a) to VisionConsts.thetaAt(b),
            center = (VisionConsts.thetaAt(a) + VisionConsts.thetaAt(b)) / 2f,
            fish = bestFish?.first,
        )
    }

    private fun frac(src: PixelSource, pts: List<FloatArray>, fn: (Int, Int, Int) -> Boolean): Float {
        var hit = 0
        for (p in pts) {
            val rgb = pixelRGB(src, p[0], p[1])
            if (fn(rgb[0], rgb[1], rgb[2])) hit++
        }
        return hit.toFloat() / pts.size
    }

    private fun meanLum(src: PixelSource, pts: List<FloatArray>): Float {
        var s = 0f
        for (p in pts) s += luma(pixelRGB(src, p[0], p[1]))
        return s / pts.size
    }

    fun classify(src: PixelSource): ClassifyResult {
        val arc = analyzeArc(src)
        val cast = frac(src, castRimPts, ColorRules::isCastRim)
        val cont = frac(src, contPts, ColorRules::isContinue)
        val top = meanLum(src, topPts)
        val allm = meanLum(src, allPts)
        val beige = frac(src, panelPts, ColorRules::isBeige)
        val st = when {
            allm < 20f -> FishState.TRANSITION
            // Bait popup on this pad recording has top luminance about 76, above the old 70 cutoff.
            top < 85f && beige > 0.25f -> FishState.BAIT_POPUP
            // A visible reel arc or cast button is stronger evidence than the continue-color samples,
            // which sit near the bottom of the cast/reel button and can false-trigger RESULT_CONTINUE.
            arc.trackFrac >= 0.80f -> FishState.REELING
            cast >= 0.40f -> FishState.IDLE_CAST
            cont >= 0.35f -> FishState.RESULT_CONTINUE
            else -> FishState.TRANSITION
        }
        return ClassifyResult(st, arc, cast, cont, top, allm, beige)
    }
}

/** Harbor (渔场) detection result. tapX/tapY are device pixels of the 「出海钓鱼」 button center. */
data class HarborResult(
    val isHarbor: Boolean,
    val buttonFrac: Float,
    val waterFrac: Float,
    val tapX: Float,
    val tapY: Float,
)

/**
 * Detects the fishery harbor screen that shows the orange 「出海钓鱼」 button.
 * The button is bottom-anchored (fixed distance above the bottom navigation bar), so samples are
 * placed with CoordMapper.mapYBottom. The settlement 「继续钓鱼」 button is also orange and centered,
 * but sits on grass; the harbor button is surrounded by blue water, which separates the two.
 */
class HarborDetector(private val mapper: CoordMapper) {
    private fun px(src: PixelSource, xr: Float, yr: Float): IntArray {
        val x = mapper.mapX(xr).roundToInt().coerceIn(0, src.width - 1)
        val y = mapper.mapYBottom(yr).roundToInt().coerceIn(0, src.height - 1)
        return src.rgb(x, y)
    }

    private fun isOrange(p: IntArray): Boolean {
        val r = p[0]; val g = p[1]; val b = p[2]
        return r > 200 && g > 110 && g < 200 && b < 120 && r - b > 100
    }

    private fun isWater(p: IntArray): Boolean {
        val r = p[0]; val g = p[1]; val b = p[2]
        return b > 170 && b - r > 60 && g > 140
    }

    fun detect(src: PixelSource): HarborResult {
        var hit = 0
        var tot = 0
        var xr = 450
        while (xr <= 770) {
            var dy = -40
            while (dy <= 40) {
                tot++
                if (isOrange(px(src, xr.toFloat(), VisionConsts.HARBOR_BTN[1] + dy))) hit++
                dy += 10
            }
            xr += 12
        }
        val btn = if (tot == 0) 0f else hit.toFloat() / tot
        var wh = 0
        var wt = 0
        val sideXs = ArrayList<Int>()
        var x = 120
        while (x <= 400) { sideXs.add(x); x += 20 }
        x = 830
        while (x <= 1100) { sideXs.add(x); x += 20 }
        for (sxr in sideXs) {
            var dy = -30
            while (dy <= 30) {
                wt++
                if (isWater(px(src, sxr.toFloat(), VisionConsts.HARBOR_BTN[1] + dy))) wh++
                dy += 15
            }
        }
        val water = if (wt == 0) 0f else wh.toFloat() / wt
        val ok = btn >= 0.55f && water >= 0.60f && mapper.contentIsPortrait()
        return HarborResult(
            isHarbor = ok,
            buttonFrac = btn,
            waterFrac = water,
            tapX = mapper.mapX(VisionConsts.HARBOR_BTN[0]),
            tapY = mapper.mapYBottom(VisionConsts.HARBOR_BTN[1]),
        )
    }
}
