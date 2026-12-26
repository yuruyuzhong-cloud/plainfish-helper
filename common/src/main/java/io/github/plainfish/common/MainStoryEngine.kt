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
 * Frame-driven main-story automation ported from the MuMu Python bot.
 *
 * Experimental: recognition (especially boss 3-choice labels) can misread;
 * end-screen confirm is attempted but not guaranteed on every layout.
 * Never taps purchase / pay walls. Designed for higher-spec devices.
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
    private var cycle = 0
    private var lordUpgrades = 0
    private val lordTarget = 7
    private var probUpgrades = 0
    private var mythicEnhance = 0
    private var mergesDone = 0
    private var sellsDone = 0
    private var lastMergeCycle = -10
    private var whitelistedCrafted = ArrayList<String>()
    private var mainCarryActive = false
    private var carryActive = false
    private var speed3Done = false
    private var speedSynced = false
    private var wave = 1
    private var bossHandled = 0
    private var endConfirmTaps = 0
    private var enterTaps = 0
    private var sessionStart = 0L
    private var lastStatus = "主线待命"
    private var pendingSleepMs: Long = 0
    private var subStep = 0
    private var sellTarget: BoardHero? = null
    private var lastBoard: List<BoardHero> = emptyList()
    private var afterTapSelectBoss = false

    private enum class Phase {
        BOOT, ENTER_BATTLE, SUMMON_LORD, IN_BATTLE, HANDLE_BOSS, HANDLE_END, DONE
    }

    private val innerCells = setOf(1 to 1, 2 to 1, 3 to 1, 4 to 1)
    private val outerCells = listOf(
        0 to 0, 5 to 0, 0 to 1, 5 to 1, 0 to 2, 1 to 2, 2 to 2, 3 to 2, 4 to 2, 5 to 2,
        1 to 0, 2 to 0, 3 to 0, 4 to 0,
    )

    fun resetSession() {
        phase = Phase.BOOT
        cycle = 0
        lordUpgrades = 0
        probUpgrades = 0
        mythicEnhance = 0
        mergesDone = 0
        sellsDone = 0
        lastMergeCycle = -10
        whitelistedCrafted.clear()
        mainCarryActive = false
        carryActive = false
        speed3Done = false
        speedSynced = false
        wave = 1
        bossHandled = 0
        endConfirmTaps = 0
        enterTaps = 0
        sessionStart = 0L
        lastStatus = "主线待命"
        pendingSleepMs = 0
        subStep = 0
        sellTarget = null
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
        return "W" + wave + " C" + cycle + " " + carry + " sell" + sellsDone
    }

    fun onFrame(src: PixelSource, now: Long, sink: TouchSink): MainStoryStep {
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

        val frame = FrameRgb.from(src)

        if (pendingSleepMs > 0) {
            val ms = pendingSleepMs
            pendingSleepMs = 0
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = ms, status = lastStatus)
        }

        val screen = vision.classify(frame)
        when (screen) {
            MainStoryVision.Screen.BOSS_PICKER -> phase = Phase.HANDLE_BOSS
            MainStoryVision.Screen.BATTLE_END -> phase = Phase.HANDLE_END
            MainStoryVision.Screen.MYTHIC_PANEL -> {
                return tapRef(662, 282, 280, "关闭神话面板")
            }
            MainStoryVision.Screen.IN_BATTLE -> {
                if (phase == Phase.BOOT || phase == Phase.ENTER_BATTLE) {
                    phase = Phase.SUMMON_LORD
                    subStep = 0
                } else if (phase != Phase.HANDLE_BOSS && phase != Phase.HANDLE_END) {
                    if (phase == Phase.SUMMON_LORD && subStep > 3) phase = Phase.IN_BATTLE
                    if (phase != Phase.SUMMON_LORD) phase = Phase.IN_BATTLE
                }
            }
            else -> {
                if (phase == Phase.IN_BATTLE || phase == Phase.SUMMON_LORD) {
                    return tapRef(662, 282, 250, "点掉遮挡")
                }
            }
        }

        return when (phase) {
            Phase.BOOT, Phase.ENTER_BATTLE -> enterBattle(frame)
            Phase.SUMMON_LORD -> summonLord(frame)
            Phase.IN_BATTLE -> battleTick(frame, sink)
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
            subStep = 0
            lastStatus = "已进入战斗"
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 400, status = lastStatus)
        }
        if (enterTaps >= 6) {
            requestStop("未能进入主线战斗（请先停在可开战的大厅）")
            return MainStoryStep(status = lastStatus, stopReason = stopReason)
        }
        enterTaps++
        lastStatus = "进入战斗…(" + enterTaps + ")"
        return tapRef(360, 1100, 900, lastStatus)
    }

    private fun summonLord(frame: FrameRgb): MainStoryStep {
        if (!vision.hasPauseBtn(frame)) {
            phase = Phase.ENTER_BATTLE
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 300, status = "等待战斗")
        }
        if (!speedSynced) {
            speedSynced = true
            lastStatus = "切到2倍速"
            return tapRef(62, 1042, 500, lastStatus)
        }
        val slot = vision.hasShortcutSlot(frame, 1)
        if (slot.first && subStep < 3) {
            subStep++
            lastStatus = "召唤领主"
            return tapRef(72, 245, 700, lastStatus)
        }
        phase = Phase.IN_BATTLE
        subStep = 0
        lastStatus = "主线战斗中"
        return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 200, status = lastStatus)
    }

    private fun handleBoss(frame: FrameRgb): MainStoryStep {
        if (!vision.isBossPicker(frame)) {
            phase = Phase.IN_BATTLE
            afterTapSelectBoss = false
            subStep = 0
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 200, status = "Boss三选一已关闭")
        }
        if (!afterTapSelectBoss) {
            bossHandled++
            val cards = recog.recognizeBossCards(frame)
            val choice = recog.chooseBossCard(cards, policy)
            val pt = vision.bossCardPoint(choice.first)
            lastStatus = "Boss三选一 → " + choice.second
            afterTapSelectBoss = true
            return tap(pt.first, pt.second, 320, lastStatus)
        } else {
            afterTapSelectBoss = false
            phase = Phase.IN_BATTLE
            val pt = vision.bossSelectPoint()
            return tap(pt.first, pt.second, 700, "确认Boss奖励")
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
        return tap(pt.first, pt.second, 900, lastStatus)
    }

    private fun battleTick(frame: FrameRgb, sink: TouchSink): MainStoryStep {
        if (!vision.hasPauseBtn(frame)) {
            if (vision.isBossPicker(frame)) {
                phase = Phase.HANDLE_BOSS
                afterTapSelectBoss = false
                return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 50, status = "Boss三选一")
            }
            if (vision.isBattleEnd(frame)) {
                phase = Phase.HANDLE_END
                return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 50, status = "结算")
            }
            return tapRef(662, 282, 280, "战斗中断·点掉遮挡")
        }

        cycle++
        val mob = vision.monsterBarRatio(frame)
        if (mob > 0.55f && wave < 50) wave = (wave + 1).coerceAtMost(50)

        lastBoard = recog.scanBoard(frame)
        for (h in lastBoard) {
            if (h.name in policy.mainCarries && h.score >= 0.45f) {
                mainCarryActive = true
                carryActive = true
            }
            if (h.name in policy.mythicWhitelist && h.score >= 0.45f) {
                carryActive = true
            }
        }

        if (mainCarryActive && !speed3Done) {
            speed3Done = true
            lastStatus = "主力成型·3倍速"
            return tapRef(62, 1042, 450, lastStatus)
        }

        if (lordUpgrades < lordTarget && vision.hasGreenLordBtn(frame)) {
            lordUpgrades++
            lastStatus = "升级领主 " + lordUpgrades + "/" + lordTarget
            return tapRef(115, 600, 380, lastStatus)
        }

        if (probUpgrades < 4 && cycle % 3 == 1) {
            probUpgrades++
            lastStatus = "提升银抽概率 " + probUpgrades
            return tapRef(115, 700, 350, lastStatus)
        }

        val canWish = !(policy.stopWishWhenMainCarry && mainCarryActive)
        if (canWish && cycle % 2 == 0) {
            if (wave <= policy.epicUntilWave) {
                lastStatus = "祈愿史诗"
                return tapRef(250, 1140, 420, lastStatus)
            } else {
                lastStatus = "祈愿传说"
                return tapRef(430, 1140, 420, lastStatus)
            }
        }

        if (vision.hasMythicBadge(frame) && cycle % 2 == 1) {
            lastStatus = "打开神话面板"
            return tapRef(105, 1140, 400, lastStatus)
        }

        if (cycle - lastMergeCycle >= 2 || lastBoard.size >= 12) {
            var mergeHero: BoardHero? = null
            for (h in lastBoard) {
                val cx = MainStoryCoords.BOARD_COLS_X[h.col]
                val cy = MainStoryCoords.BOARD_ROWS_Y[h.row]
                if (vision.hasYellowMergeBtn(frame, cx, cy)) {
                    mergeHero = h
                    break
                }
            }
            val mh = mergeHero
            if (mh != null) {
                lastMergeCycle = cycle
                mergesDone++
                val cx = coords.boardX(mh.col)
                val cy = coords.boardY(mh.row)
                sink.tap(cx, cy)
                lastStatus = "合成 " + mh.name
                val mx = cx
                val my = (cy + 72 * coords.sy).toInt()
                return tap(mx, my, 450, lastStatus)
            }
        }

        // sell blacklist
        if (subStep == 1 && sellTarget != null) {
            val t = sellTarget!!
            subStep = 0
            sellTarget = null
            val found = vision.findSellBtn(frame, MainStoryCoords.BOARD_COLS_X[t.col], MainStoryCoords.BOARD_ROWS_Y[t.row])
            val btn = found.first
            if (btn != null) {
                sellsDone++
                lastStatus = "贩售 " + t.name
                return tap(btn[0], btn[1], 400, lastStatus)
            }
            lastStatus = "未找到贩售按钮"
            return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 200, status = lastStatus)
        }

        var victim: BoardHero? = null
        for (h in lastBoard) {
            if (h.name in policy.sellBlacklist &&
                h.name !in policy.protectedIngredients &&
                h.name !in policy.mythicWhitelist &&
                h.score >= policy.sellMinScore
            ) {
                victim = h
                break
            }
        }
        if (victim != null) {
            subStep = 1
            sellTarget = victim
            lastStatus = "准备贩售 " + victim.name
            return tap(coords.boardX(victim.col), coords.boardY(victim.row), 280, lastStatus)
        }

        var innerMelee: BoardHero? = null
        for (h in lastBoard) {
            if ((h.col to h.row) in innerCells && h.name in policy.meleeHeroes && h.score >= 0.45f) {
                innerMelee = h
                break
            }
        }
        if (innerMelee != null) {
            val occupied = lastBoard.map { it.col to it.row }.toSet()
            val target = outerCells.firstOrNull { it !in occupied }
            if (target != null) {
                lastStatus = "近战外移 " + innerMelee.name
                return MainStoryStep(
                    action = MainStoryAction.SWIPE,
                    x = coords.boardX(innerMelee.col),
                    y = coords.boardY(innerMelee.row),
                    x2 = coords.boardX(target.first),
                    y2 = coords.boardY(target.second),
                    durationMs = 750,
                    status = lastStatus,
                )
            }
        }

        if (mainCarryActive && mythicEnhance < 12 && cycle % 3 == 2) {
            mythicEnhance++
            lastStatus = "强化神话 " + mythicEnhance
            return tapRef(105, 1140, 350, lastStatus)
        }

        lastStatus = "主线循环 C" + cycle + " 格" + lastBoard.size
        return MainStoryStep(action = MainStoryAction.SLEEP, durationMs = 350, status = lastStatus)
    }

    private fun tapRef(rx: Int, ry: Int, waitMs: Long, status: String): MainStoryStep {
        return tap(coords.x(rx), coords.y(ry), waitMs, status)
    }

    private fun tap(x: Int, y: Int, waitMs: Long, status: String): MainStoryStep {
        lastStatus = status
        pendingSleepMs = waitMs
        return MainStoryStep(action = MainStoryAction.TAP, x = x, y = y, durationMs = 50, status = status)
    }
}
