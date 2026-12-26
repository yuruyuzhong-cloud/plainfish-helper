package io.github.plainfish.common

import android.content.Context
import android.view.View
import android.widget.Button

object TargetOverlay {
    fun label(target: Int): String = if (target <= 0) "目标:不限" else "目标:" + target

    fun bind(root: View, context: Context, engine: BotEngine, ids: Ids) {
        val btn = root.findViewById<Button>(ids.target)
        val panel = root.findViewById<View>(ids.panel)
        fun refresh() {
            val n = FishingPrefs.targetRounds(context)
            engine.targetRounds = n
            btn.text = label(n)
        }
        fun apply(n: Int) {
            val v = n.coerceAtLeast(0)
            FishingPrefs.setTargetRounds(context, v)
            engine.targetRounds = v
            btn.text = label(v)
        }
        refresh()
        btn.setOnClickListener {
            panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            refresh()
        }
        root.findViewById<Button>(ids.unlimited).setOnClickListener { apply(0) }
        root.findViewById<Button>(ids.t10).setOnClickListener { apply(10) }
        root.findViewById<Button>(ids.t30).setOnClickListener { apply(30) }
        root.findViewById<Button>(ids.t50).setOnClickListener { apply(50) }
        root.findViewById<Button>(ids.t100).setOnClickListener { apply(100) }
        root.findViewById<Button>(ids.minus10).setOnClickListener { apply(engine.targetRounds - 10) }
        root.findViewById<Button>(ids.plus10).setOnClickListener {
            apply(if (engine.targetRounds <= 0) 10 else engine.targetRounds + 10)
        }
        root.findViewById<Button>(ids.minus1).setOnClickListener { apply(engine.targetRounds - 1) }
        root.findViewById<Button>(ids.plus1).setOnClickListener { apply(engine.targetRounds + 1) }
        root.findViewById<Button>(ids.close).setOnClickListener { panel.visibility = View.GONE }
    }

    data class Ids(
        val target: Int,
        val panel: Int,
        val unlimited: Int,
        val t10: Int,
        val t30: Int,
        val t50: Int,
        val t100: Int,
        val minus10: Int,
        val plus10: Int,
        val minus1: Int,
        val plus1: Int,
        val close: Int,
    )
}
