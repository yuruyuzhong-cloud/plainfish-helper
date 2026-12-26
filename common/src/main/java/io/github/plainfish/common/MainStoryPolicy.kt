package io.github.plainfish.common

import android.content.Context
import org.json.JSONObject

data class MainStoryPolicy(
    val mythicWhitelist: Set<String>,
    val sellBlacklist: Set<String>,
    val protectedIngredients: Set<String>,
    val meleeHeroes: Set<String>,
    val rangedHeroes: Set<String>,
    val ultraRangedHeroes: Set<String>,
    val mythicCaps: Map<String, Int>,
    val mainCarries: Set<String>,
    val sellMinScore: Float,
    val epicUntilWave: Int,
    val stopWishWhenMainCarry: Boolean,
    val earlySpeed: Int,
    val afterMainCarrySpeed: Int,
) {
    companion object {
        fun load(ctx: Context): MainStoryPolicy {
            val text = ctx.assets.open("mainstory/hero_policy.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val o = JSONObject(text)
            fun strSet(key: String): Set<String> {
                val arr = o.optJSONArray(key) ?: return emptySet()
                return buildSet { for (i in 0 until arr.length()) add(arr.getString(i)) }
            }
            fun intMap(key: String): Map<String, Int> {
                val obj = o.optJSONObject(key) ?: return emptyMap()
                return buildMap {
                    val it = obj.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        if (k.startsWith("_")) continue
                        put(k, obj.optInt(k, 99))
                    }
                }
            }
            val lucky = o.optJSONObject("lucky_coin_policy")
            val speed = o.optJSONObject("speed_policy")
            val whitelist = strSet("mythic_whitelist")
            val protectedSet = strSet("protected_ingredients")
            val rawBlack = strSet("sell_blacklist")
            val safeBlack = rawBlack.filter { it !in protectedSet && it !in whitelist }.toSet()
            return MainStoryPolicy(
                mythicWhitelist = whitelist,
                sellBlacklist = safeBlack,
                protectedIngredients = protectedSet,
                meleeHeroes = strSet("melee_heroes"),
                rangedHeroes = strSet("ranged_heroes"),
                ultraRangedHeroes = strSet("ultra_ranged_heroes"),
                mythicCaps = intMap("mythic_caps"),
                mainCarries = strSet("main_carries").ifEmpty { setOf("珑", "镜玄", "圣使", "温蒂妮") },
                sellMinScore = o.optDouble("sell_min_score", 0.55).toFloat(),
                epicUntilWave = lucky?.optInt("epic_until_wave", 20) ?: 20,
                stopWishWhenMainCarry = lucky?.optBoolean("stop_wish_when_main_carry", true) ?: true,
                earlySpeed = speed?.optInt("early_speed", 2) ?: 2,
                afterMainCarrySpeed = speed?.optInt("after_main_carry_speed", 3) ?: 3,
            )
        }
    }
}
