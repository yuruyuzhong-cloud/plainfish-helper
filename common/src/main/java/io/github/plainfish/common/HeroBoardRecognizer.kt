package io.github.plainfish.common

import android.content.Context
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

data class BoardHero(
    val name: String,
    val rarity: String,
    val col: Int,
    val row: Int,
    val score: Float,
)

data class BossCard(
    val card: Int,
    val name: String?,
    val score: Float,
)

/**
 * Lightweight hero card matcher + boss label matcher for main-story.
 * Uses precomputed 32×30×3 zero-mean unit vectors from portrait templates.
 */
class HeroBoardRecognizer(ctx: Context, private val coords: MainStoryCoords) {
    private data class HeroVec(val name: String, val rarity: String, val vec: FloatArray)

    private val heroes: List<HeroVec>
    private val bossMasks: List<Pair<String, BooleanArray>>
    private val bossWh: MutableMap<String, IntArray> = mutableMapOf()

    init {
        val root = JSONObject(ctx.assets.open("mainstory/hero_card_vecs.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        val arr = root.getJSONArray("heroes")
        val list = ArrayList<HeroVec>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val vArr = o.getJSONArray("vec")
            val vec = FloatArray(vArr.length()) { idx -> vArr.getDouble(idx).toFloat() }
            list.add(HeroVec(o.getString("name"), o.getString("rarity"), vec))
        }
        heroes = list

        val masks = ArrayList<Pair<String, BooleanArray>>()
        val meta = JSONObject(ctx.assets.open("mainstory/boss_labels.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        val keys = meta.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val path = meta.getString(name)
            val bytes = ctx.assets.open("mainstory/$path").readBytes()
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val h = bb.int
            val w = bb.int
            val data = BooleanArray(h * w)
            for (i in data.indices) data[i] = (bb.get().toInt() and 0xff) != 0
            masks.add(name to data)
            bossWh[name] = intArrayOf(w, h)
        }
        bossMasks = masks
    }

    fun scanBoard(frame: FrameRgb, minScore: Float = 0.42f): List<BoardHero> {
        val out = ArrayList<BoardHero>(18)
        for (row in 0 until 3) {
            for (col in 0 until 6) {
                val cx = coords.boardX(col)
                val cy = coords.boardY(row)
                val halfW = (46 * coords.sx).toInt()
                val x1 = (cx - halfW).coerceAtLeast(0)
                val y1 = (cy - 44 * coords.sy).toInt().coerceAtLeast(0)
                val x2 = (cx + halfW).coerceAtMost(frame.width - 1)
                val y2 = (cy + 40 * coords.sy).toInt().coerceAtMost(frame.height - 1)
                val matched = matchCrop(frame, x1, y1, x2, y2)
                val name = matched.first
                val rarity = matched.second
                val score = matched.third
                if (name != null && score >= minScore) {
                    out.add(BoardHero(name, rarity ?: "", col, row, score))
                }
            }
        }
        return out
    }

    fun matchCrop(frame: FrameRgb, x1: Int, y1: Int, x2: Int, y2: Int): Triple<String?, String?, Float> {
        val w = (x2 - x1).coerceAtLeast(8)
        val h = (y2 - y1).coerceAtLeast(8)
        val tw = 32
        val th = 30
        val vec = FloatArray(tw * th * 3)
        var i = 0
        var mean = 0.0
        for (yy in 0 until th) {
            val sy = y1 + (yy * h) / th
            for (xx in 0 until tw) {
                val sx = x1 + (xx * w) / tw
                val p = frame.rgb(sx, sy)
                vec[i] = p[0].toFloat()
                vec[i + 1] = p[1].toFloat()
                vec[i + 2] = p[2].toFloat()
                mean += p[0] + p[1] + p[2]
                i += 3
            }
        }
        mean /= vec.size
        var norm = 0.0
        for (k in vec.indices) {
            vec[k] = (vec[k] - mean).toFloat()
            norm += vec[k] * vec[k]
        }
        norm = sqrt(norm) + 1e-8
        for (k in vec.indices) vec[k] = (vec[k] / norm).toFloat()

        var best = -1f
        var bestName: String? = null
        var bestR: String? = null
        var second = -1f
        for (hero in heroes) {
            var dot = 0f
            val hv = hero.vec
            val n = minOf(hv.size, vec.size)
            for (k in 0 until n) dot += hv[k] * vec[k]
            if (dot > best) {
                second = best
                best = dot
                bestName = hero.name
                bestR = hero.rarity
            } else if (dot > second) {
                second = dot
            }
        }
        if (best < 0.35f || (best - second) < 0.02f) return Triple(null, null, best)
        return Triple(bestName, bestR, best)
    }

    fun recognizeBossCards(frame: FrameRgb): List<BossCard> {
        val xs = intArrayOf(15, 240, 480)
        val out = ArrayList<BossCard>(3)
        for (i in 0 until 3) {
            val x1 = coords.x(xs[i] - 6)
            val x2 = coords.x(xs[i] + 231)
            val y1 = coords.y(549)
            val y2 = coords.y(651)
            val matched = matchBossLabel(frame, x1, y1, x2, y2)
            out.add(BossCard(i + 1, matched.first, matched.second))
        }
        return out
    }

    private fun matchBossLabel(frame: FrameRgb, x1: Int, y1: Int, x2: Int, y2: Int): Pair<String?, Float> {
        val cw = (x2 - x1).coerceAtLeast(8)
        val ch = (y2 - y1).coerceAtLeast(8)
        val mask = FloatArray(cw * ch)
        var i = 0
        for (y in y1 until y2) {
            for (x in x1 until x2) {
                val p = frame.rgb(x, y)
                mask[i++] = if (p[0] > 190 && p[1] > 190 && p[2] > 190) 1f else 0f
            }
        }
        var bestName: String? = null
        var best = -1f
        var second = -1f
        for ((name, data) in bossMasks) {
            val wh = bossWh[name] ?: continue
            val tw = wh[0]
            val th = wh[1]
            if (th > ch || tw > cw) continue
            var localBest = -1f
            var dy = 0
            while (dy <= ch - th) {
                var dx = 0
                while (dx <= cw - tw) {
                    val sc = maskNcc(mask, cw, dx, dy, data, tw, th)
                    if (sc > localBest) localBest = sc
                    dx += 2
                }
                dy += 2
            }
            if (localBest > best) {
                second = best
                best = localBest
                bestName = name
            } else if (localBest > second) {
                second = localBest
            }
        }
        if (best >= 0.60f && (best - second) >= 0.06f) return bestName to best
        return null to best
    }

    private fun maskNcc(
        mask: FloatArray, cw: Int, dx: Int, dy: Int,
        tpl: BooleanArray, tw: Int, th: Int,
    ): Float {
        var sumA = 0.0
        var sumB = 0.0
        var n = 0
        for (y in 0 until th) {
            val row = (dy + y) * cw + dx
            val trow = y * tw
            for (x in 0 until tw) {
                sumA += mask[row + x]
                sumB += if (tpl[trow + x]) 1.0 else 0.0
                n++
            }
        }
        if (n == 0) return -1f
        val meanA = sumA / n
        val meanB = sumB / n
        var num = 0.0
        var dA = 0.0
        var dB = 0.0
        for (y in 0 until th) {
            val row = (dy + y) * cw + dx
            val trow = y * tw
            for (x in 0 until tw) {
                val a = mask[row + x] - meanA
                val b = (if (tpl[trow + x]) 1.0 else 0.0) - meanB
                num += a * b
                dA += a * a
                dB += b * b
            }
        }
        return (num / (kotlin.math.sqrt(dA * dB) + 1e-6)).toFloat()
    }

    fun chooseBossCard(cards: List<BossCard>, policy: MainStoryPolicy): Pair<Int, String> {
        val recipeCards = cards.filter {
            it.name != null && it.score >= 0.60f && it.name in policy.protectedIngredients
        }
        if (recipeCards.isNotEmpty()) {
            return recipeCards[0].card to ("recipe " + recipeCards[0].name)
        }
        val fallbackCards = cards.filter {
            val n = it.name ?: return@filter false
            it.score >= 0.55f && (n.startsWith("祈愿") || n !in policy.sellBlacklist)
        }
        if (fallbackCards.isNotEmpty()) {
            return fallbackCards[0].card to ("fallback " + fallbackCards[0].name)
        }
        return 3 to "Card 3 default"
    }
}
