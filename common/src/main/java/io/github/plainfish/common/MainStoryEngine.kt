package io.github.plainfish.common

import android.content.Context

enum class MainStoryAction { NONE, TAP, SWIPE, SLEEP }

data class MainStoryStep(
    val action: MainStoryAction = MainStoryAction.NONE,
    val x: Int = 0,
    val y: Int = 0,
    val x2: Int = 0,
    val y2: Int = 0,
    val durationMs: Long = 0,
    val status: String = "",
    val stopReason: String? = null,
)

/**
 * Frame-driven main-story automation ported from run9_bot.py / mumu_main_bot.py.
 *
 * Safety guarantees:
 * - Never taps top currency/shop bar (refY < 140).
 * - Never blindly taps unknown screens in lobby (requires visible 「快速开始」 or in-battle pause icon).
 * - If an unexpected modal / purchase / ad popup persists for 4 frames during battle, auto-stops.
 * - Every tap/swipe is emitted via MainStoryStep so Accessibility and Shizuku behave identically.
 */
class MainStoryEngine(
    ctx: Context,
    private val fishingMapper: CoordMapper,
) {
    private val coords = MainStoryCoords()
    private val vision = MainStoryVision(coords)
    private val recog = HeroBoardRecognizer(ctx, coords)
    private val policy = MainStoryPolicy.load(ctx)

    @Volatile var running = false
    @Volatile var paused = false
    @Volatile var stopped = false
    var stopReason: String? = null; private set
    var stoppedManually: Boolean = false; private set

    private var phase = Phase.BOOT
    private var sub = SubOp.NONE
    private var cycle = 0
    private var lordUpgrades = 0
    private val lordTarget = 7
    private var probUpgrades = 0
    private var mythicEnhance = 0
    private var silverSummons = 0
    private var mergesDone = 0
    private var sellsDone = 0
    private var lastMergeCycle = -10
    private var mainCarryActive = false
    private var carryActive = false
    private var speed3Done = false
    private var speedSynced = false
    private var wave = 1
    private var bossHandled = 0
    private var endConfirmTaps = 0
    private var enterTaps = 0
    private var unknownFrames = 0
    private var sessionStart = 0L
    private var lastStatus = "主线待命"
    private var pendingSleepMs: Long = 0
    private var subCount = 0
    private var targetHero: BoardHero? = null
    private var lastBoard: List<BoardHero> = emptyList()
    private var afterTapSelectBoss = false

    private enum class Phase {
        BOOT, ENTER_BATTLE, SUMMON_LORD, IN_BATTLE, HANDLE_BOSS, HANDLE_END, DONE
    }

    private enum class SubOp {
        NONE,
        LORD_CHECK, LORD_DISMISS,
        ENHANCE_TAP, ENHANCE_CLOSE,
        WISH_TAP, WISH_CLOSE,
        MERGE_CONFIRM, MERGE_DISMISS,
        SELL_CONFIRM, SELL_DISMISS,
    }

    private val innerCells = setOf(1 to 1, 2 to 1, 3 to 1, 4 to 1)
    private val outerCells = listOf(
        0 to 0, 5 to 0, 0 to 1, 5 to 1, 0 to 2, 1 to 2, 2 to 2, 3 to 2, 4 to 2, 5 to 2,
        1 to 0, 2 to 0, 3 to 0, 4 to 0,
    )

    fun resetSession() {
        phase = Phase.BOOT
        sub = SubOp.NONE
        cycle = 0
        lordUpgrades = 0
        probUpgrades = 0
        mythicEnhance = 0
        silverSummons = 0
        mergesDone = 0
        sellsDone = 0
        lastMergeCycle = -10
        mainCarryActive = false
        carryActive = false
        speed3Done = false
        speedSynced = false
        wave = 1
        bossHandled = 0
        endConfirmTaps = 0
        enterTaps = 0
        unknownFrames = 0
        sessionStart = 0L
        lastStatus = "主线待命"
        pendingSleepMs = 0
        subCount = 0
        targetHero = null
        lastBoard = emptyList()
        afterTapSelectBoss = false
        stopReason = null
        stoppedManually = false
    }

    fun requestStop(reason: String, manual: Boolean = false) {
        stopped = true
        running = false
        stopReason = reason
        stoppedManually = manual
        lastStatus = reason
    }

    fun statsLabel(): String {
        val carry = if (mainCarryActive) "主力OK" else "主力.."
        return "W" + wave + " C" + cycle + " " + carry + " 售" + sellsDone
    }

    fun onFrame(src: PixelSource, now: Long, @Suppress("UNUSED_PARAMETER") sink: TouchSink): MainStoryStep {
        if (!running || paused || stopped) {
            return MainStoryStep(status = lastStatus, stopReason = stopReason)
        }
        if (sessionStart == 0L) sessionStart = now
        if (now - sessionStart > 15 * 60_000L) {
            requestStop("主线安全超时（15分钟）")
            return MainStoryStep(status = lastStatus, stopReason = stopReason)
        }

        fishingMapper.ensure(src.width, src.height)
        fishingMapper.updateViewport(src)
        coords.updateFromFishingMapper(fishingMapper)
        if (coords.vpWidth <= 0) coords.ensure(src.width, src.height)

        if (pendingSleepMs > 0) {
            val ms = pendingSleepMs
            pendingSleepMs = 0
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = ms, status = lastStatus)
        }

        val frame = FrameRgb.from(src)
        coords.calibrate(frame)
        val screen = vision.classify(frame)

        when (screen) {
            MainStoryVision.Screen.BOSS_PICKER -> {
                unknownFrames = 0
                sub = SubOp.NONE
                phase = Phase.HANDLE_BOSS
            }
            MainStoryVision.Screen.BATTLE_END -> {
                unknownFrames = 0
                sub = SubOp.NONE
                phase = Phase.HANDLE_END
            }
            MainStoryVision.Screen.MYTHIC_PANEL -> {
                unknownFrames = 0
                sub = SubOp.NONE
                return safeTapRef(662, 282, 280, "关闭神话面板")
            }
            MainStoryVision.Screen.IN_BATTLE -> {
                unknownFrames = 0
                if (phase == Phase.BOOT || phase == Phase.ENTER_BATTLE) {
                    phase = Phase.SUMMON_LORD
                    subCount = 0
                } else if (phase != Phase.SUMMON_LORD) {
                    phase = Phase.IN_BATTLE
                }
            }
            MainStoryVision.Screen.LOBBY -> {
                unknownFrames = 0
                if (phase == Phase.BOOT || phase == Phase.ENTER_BATTLE) {
                    phase = Phase.ENTER_BATTLE
                } else if (phase == Phase.HANDLE_END && endConfirmTaps > 0) {
                    phase = Phase.DONE
                    requestStop("主线结算完成")
                    return MainStoryStep(status = lastStatus, stopReason = stopReason)
                } else {
                    requestStop("已返回大厅，主线停止")
                    return MainStoryStep(status = lastStatus, stopReason = stopReason)
                }
            }
            MainStoryVision.Screen.UNKNOWN -> {
                unknownFrames++
                if (phase == Phase.BOOT || phase == Phase.ENTER_BATTLE) {
                    if (unknownFrames >= 5) {
                        requestStop("未检测到主线大厅或战斗画面（防误触已停）")
                        return MainStoryStep(status = lastStatus, stopReason = stopReason)
                    }
                    return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 450, status = "等待识别主线画面…")
                }
                // In battle: an unexpected modal / purchase / ad dialog appeared.
                // Try at most ONE safe neutral dismiss at (360, 355); if still unknown, STOP!
                if (unknownFrames == 1 && sub == SubOp.NONE) {
                    return safeTapRef(360, 355, 300, "轻点空白尝试关闭遮挡")
                }
                if (unknownFrames >= 4) {
                    requestStop("检测到未知弹窗，为防误触已自动停止")
                    return MainStoryStep(status = lastStatus, stopReason = stopReason)
                }
                return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 400, status = "等待画面恢复…")
            }
        }

        return when (phase) {
            Phase.BOOT, Phase.ENTER_BATTLE -> enterBattle(frame)
            Phase.SUMMON_LORD -> summonLord(frame)
            Phase.IN_BATTLE -> battleTick(frame)
            Phase.HANDLE_BOSS -> handleBoss(frame)
            Phase.HANDLE_END -> handleEnd(frame)
            Phase.DONE -> {
                requestStop(stopReason ?: "主线结束")
                MainStoryStep(status = lastStatus, stopReason = stopReason)
            }
        }
    }

    private fun enterBattle(frame: FrameRgb): MainStoryStep {
        if (vision.hasPauseBtn(frame)) {
            phase = Phase.SUMMON_LORD
            subCount = 0
            lastStatus = "已进入战斗"
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 400, status = lastStatus)
        }
        if (!vision.isLobbyQuickStart(frame)) {
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 450, status = "等待快速开始按钮")
        }
        if (enterTaps >= 3) {
            requestStop("点快速开始后未进入战斗，已停止")
            return MainStoryStep(status = lastStatus, stopReason = stopReason)
        }
        enterTaps++
        lastStatus = "点快速开始(" + enterTaps + ")"
        // Calibrated run9_bot.py L778: (465, 1020)
        return safeTapRef(465, 1020, 1400, lastStatus)
    }

    private fun summonLord(frame: FrameRgb): MainStoryStep {
        if (!vision.hasPauseBtn(frame)) {
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 300, status = "等待战斗就绪")
        }
        if (!speedSynced) {
            speedSynced = true
            lastStatus = "切到2倍速"
            val pt = coords.speedTap()
            return tapPx(pt.first, pt.second, 450, lastStatus)
        }
        val slot = vision.hasShortcutSlot(frame, 1)
        if (slot.first && subCount < 3) {
            subCount++
            lastStatus = "召唤领主"
            return safeTapRef(72, 245, 700, lastStatus)
        }
        phase = Phase.IN_BATTLE
        subCount = 0
        lastStatus = "主线战斗中"
        return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 200, status = lastStatus)
    }

    private fun handleBoss(frame: FrameRgb): MainStoryStep {
        if (!vision.isBossPicker(frame)) {
            phase = Phase.IN_BATTLE
            afterTapSelectBoss = false
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 200, status = "Boss三选一已关闭")
        }
        if (!afterTapSelectBoss) {
            bossHandled++
            val cards = recog.recognizeBossCards(frame)
            val choice = recog.chooseBossCard(cards, policy)
            val pt = vision.bossCardPoint(choice.first)
            lastStatus = "Boss三选一 → " + choice.second
            afterTapSelectBoss = true
            return tapPx(pt.first, pt.second, 320, lastStatus)
        } else {
            afterTapSelectBoss = false
            phase = Phase.IN_BATTLE
            val pt = vision.bossSelectPoint()
            return tapPx(pt.first, pt.second, 700, "确认Boss奖励")
        }
    }

    private fun handleEnd(frame: FrameRgb): MainStoryStep {
        if (!vision.isBattleEnd(frame)) {
            if (endConfirmTaps > 0) {
                phase = Phase.DONE
                requestStop("主线结算完成")
                return MainStoryStep(status = lastStatus, stopReason = stopReason)
            }
            phase = Phase.IN_BATTLE
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 200, status = "离开结算")
        }
        if (endConfirmTaps >= 5) {
            phase = Phase.DONE
            requestStop("结算确认点了多次仍在结算页（请手动点确认）")
            return MainStoryStep(status = lastStatus, stopReason = stopReason)
        }
        endConfirmTaps++
        val pt = vision.endConfirmPoint()
        lastStatus = "点结算确认(" + endConfirmTaps + ")"
        return tapPx(pt.first, pt.second, 900, lastStatus)
    }

    private fun battleTick(frame: FrameRgb): MainStoryStep {
        // Complete any in-flight multi-step panel/tile operation first
        when (sub) {
            SubOp.LORD_CHECK -> {
                sub = SubOp.LORD_DISMISS
                if (vision.hasGreenLordBtn(frame)) {
                    lordUpgrades++
                    lastStatus = "升级领主 " + lordUpgrades + "/" + lordTarget
                    return safeTapRef(115, 600, 300, lastStatus)
                }
                return safeTapRef(360, 355, 200, "关闭领主弹窗")
            }
            SubOp.LORD_DISMISS -> {
                sub = SubOp.NONE
                return safeTapRef(360, 355, 200, "收起领主弹窗")
            }
            SubOp.ENHANCE_TAP -> {
                sub = SubOp.ENHANCE_CLOSE
                return if (carryActive || mainCarryActive) {
                    mythicEnhance++
                    lastStatus = "神话强化 " + mythicEnhance
                    safeTapRef(440, 1165, 260, lastStatus)
                } else {
                    probUpgrades++
                    lastStatus = "银抽概率强化 " + probUpgrades
                    safeTapRef(602, 1165, 260, lastStatus)
                }
            }
            SubOp.ENHANCE_CLOSE -> {
                sub = SubOp.NONE
                return safeTapRef(676, 920, 260, "关闭强化面板")
            }
            SubOp.WISH_TAP -> {
                sub = SubOp.WISH_CLOSE
                return if (wave <= policy.epicUntilWave) {
                    lastStatus = "紫色史诗祈愿(W" + wave + ")"
                    safeTapRef(360, 1185, 300, lastStatus)
                } else {
                    lastStatus = "金色传说祈愿(W" + wave + ")"
                    safeTapRef(552, 1185, 300, lastStatus)
                }
            }
            SubOp.WISH_CLOSE -> {
                sub = SubOp.NONE
                return safeTapRef(677, 922, 260, "关闭祈愿面板")
            }
            SubOp.MERGE_CONFIRM -> {
                val mh = targetHero
                targetHero = null
                sub = SubOp.MERGE_DISMISS
                if (mh != null) {
                    val cell = coords.cellTap(mh.col, mh.row)
                    if (vision.hasMergeBtn(frame, cell.first, cell.second)) {
                        mergesDone++
                        lastMergeCycle = cycle
                        lastStatus = "合成 " + mh.name
                        val by = (cell.second + 63 * coords.sy).toInt().coerceAtMost(frame.height - 1)
                        return tapPx(cell.first, by, 400, lastStatus)
                    }
                }
                return safeTapRef(360, 355, 180, "取消合成")
            }
            SubOp.MERGE_DISMISS -> {
                sub = SubOp.NONE
                return safeTapRef(360, 355, 180, "收起合成")
            }
            SubOp.SELL_CONFIRM -> {
                val t = targetHero
                targetHero = null
                sub = SubOp.SELL_DISMISS
                if (t != null) {
                    val cell = coords.cellTap(t.col, t.row)
                    val found = vision.findSellBtn(frame, cell.first, cell.second)
                    val btn = found.first
                    if (btn != null) {
                        sellsDone++
                        lastStatus = "贩售 " + t.name
                        return tapPx(btn[0], btn[1], 400, lastStatus)
                    }
                }
                return safeTapRef(360, 355, 180, "未见贩售按钮")
            }
            SubOp.SELL_DISMISS -> {
                sub = SubOp.NONE
                return safeTapRef(360, 355, 180, "收起贩售")
            }
            SubOp.NONE -> {}
        }

        cycle++
        val mob = vision.monsterBarRatio(frame)
        if (mob > 0.55f && wave < 50) wave = (wave + 1).coerceAtMost(50)

        lastBoard = recog.scanBoard(frame)
        val counts = HashMap<String, Int>()
        for (h in lastBoard) {
            counts[h.name] = (counts[h.name] ?: 0) + 1
            if (h.name in policy.mainCarries && h.score >= 0.45f) {
                mainCarryActive = true
                carryActive = true
            }
            if (h.name in policy.mythicWhitelist && h.score >= 0.45f) {
                carryActive = true
            }
        }

        // 1. Speed up to 3x after main carry appears
        if (mainCarryActive && !speed3Done) {
            speed3Done = true
            lastStatus = "主力成型·3倍速"
            val pt = coords.speedTap()
            return tapPx(pt.first, pt.second, 400, lastStatus)
        }

        // 2. Lord upgrade (tap Lord at (142, 538) first, then check green btn)
        if (lordUpgrades < lordTarget && cycle % 2 == 1) {
            sub = SubOp.LORD_CHECK
            lastStatus = "点领主准备升级"
            val pt = coords.cellTap(0, 0)
            return tapPx(pt.first, pt.second, 300, lastStatus)
        }

        // 3. Enhance panel (360, 1215): prob upgrade (602, 1165) or mythic enhance (440, 1165)
        if ((probUpgrades < 22 || carryActive) && cycle % 3 == 0) {
            sub = SubOp.ENHANCE_TAP
            lastStatus = "打开强化面板"
            val pt = coords.enhanceTap()
            return tapPx(pt.first, pt.second, 350, lastStatus)
        }

        // 4. Lucky-coin wish (615, 1140): after Lord target & before main carry
        val canWish = lordUpgrades >= lordTarget && !(policy.stopWishWhenMainCarry && mainCarryActive)
        if (canWish && cycle % 3 == 1) {
            sub = SubOp.WISH_TAP
            lastStatus = "打开祈愿面板"
            val pt = coords.wishTap()
            return tapPx(pt.first, pt.second, 350, lastStatus)
        }

        // 5. Silver summon (360, 1125) when board < 16
        if ((cycle >= 2 || mob > 0.45f || carryActive) && lastBoard.size < 16 && cycle % 2 == 0) {
            silverSummons++
            lastStatus = "银币召唤(" + silverSummons + ")"
            val pt = coords.summonTap()
            return tapPx(pt.first, pt.second, 220, lastStatus)
        }

        // 6. Periodic merge (protect whitelist/mythics and keep >=1 copy of protected recipe ingredients)
        if ((cycle - lastMergeCycle >= 2 || lastBoard.size >= 12) && lastBoard.size >= 3) {
            val cand = lastBoard.firstOrNull { h ->
                h.name !in policy.mythicWhitelist &&
                    h.rarity != "神话" && h.rarity != "不朽" &&
                    (h.name !in policy.protectedIngredients || (counts[h.name] ?: 0) >= 2)
            }
            if (cand != null) {
                sub = SubOp.MERGE_CONFIRM
                targetHero = cand
                lastStatus = "检查合成 " + cand.name
                val pt = coords.cellTap(cand.col, cand.row)
                return tapPx(pt.first, pt.second, 280, lastStatus)
            }
        }

        // 7. Sell blacklisted heroes (never protected ingredients or whitelist)
        val victim = lastBoard.firstOrNull { h ->
            h.name in policy.sellBlacklist &&
                h.name !in policy.protectedIngredients &&
                h.name !in policy.mythicWhitelist &&
                h.score >= policy.sellMinScore
        }
        if (victim != null) {
            sub = SubOp.SELL_CONFIRM
            targetHero = victim
            lastStatus = "准备贩售 " + victim.name
            val pt = coords.cellTap(victim.col, victim.row)
            return tapPx(pt.first, pt.second, 280, lastStatus)
        }

        // 8. Reposition inner melee to outer edge
        val innerMelee = lastBoard.firstOrNull { h ->
            (h.col to h.row) in innerCells && h.name in policy.meleeHeroes && h.score >= 0.45f
        }
        if (innerMelee != null) {
            val occupied = lastBoard.map { it.col to it.row }.toSet()
            val target = outerCells.firstOrNull { it !in occupied }
            if (target != null) {
                lastStatus = "近战外移 " + innerMelee.name
                return MainStoryStep(
                    action = MainStoryAction.SWIPE,
                    x = coords.cellTap(innerMelee.col, innerMelee.row).first,
                    y = coords.cellTap(innerMelee.col, innerMelee.row).second,
                    x2 = coords.cellTap(target.first, target.second).first,
                    y2 = coords.cellTap(target.first, target.second).second,
                    durationMs = 750,
                    status = lastStatus,
                )
            }
        }

        lastStatus = "主线 C" + cycle + " W~" + wave + " 格" + lastBoard.size
        return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 320, status = lastStatus)
    }

    /** Hard safety guard: never emit a tap in the top currency/shop bar (refY < 140). */
    private fun safeTapRef(rx: Int, ry: Int, waitMs: Long, status: String): MainStoryStep {
        val safeY = ry.coerceAtLeast(145)
        return tapPx(coords.x(rx), coords.y(safeY), waitMs, status)
    }

    private fun tapPx(x: Int, y: Int, waitMs: Long, status: String): MainStoryStep {
        lastStatus = status
        pendingSleepMs = waitMs
        return MainStoryStep(action = MainStoryAction.TAP, x = x, y = y, durationMs = 50, status = status)
    }
}
