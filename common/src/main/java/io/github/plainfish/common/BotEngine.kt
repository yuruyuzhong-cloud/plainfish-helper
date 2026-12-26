package io.github.plainfish.common

import kotlin.math.roundToLong
import kotlin.random.Random

data class BotConfig(
    val holdGain: Float = 8f,
    val leadFactor: Float = 0.12f,
    val deadzone: Float = 3f,
    val minHoldMs: Long = 55,
    val maxHoldMs: Long = 260,
    /** Longer press cap while the fish is still far to the right, so the slider catches up sooner. */
    val catchUpHoldMs: Long = 380,
    val catchUpGap: Float = 15f,
    val minReleaseMs: Long = 35,
    val maxReleaseMs: Long = 90,
    val touchJitter: Float = 8f,
    val castTimeoutMs: Long = 7000,
    val tapCooldownMs: Long = 900,
    val loopIdleMs: Long = 180,
    val maxUnknownMs: Long = 45000,
    val targetRounds: Int = 0,
    /** Max 「出海钓鱼」 taps per session before giving up on entering the fishery. */
    val maxHarborTaps: Int = 4,
    /** After tapping 「出海钓鱼」, ignore further harbor detections while the screen transitions. */
    val harborCooldownMs: Long = 2500,
)

enum class BotAction { NONE, TAP_CAST, TAP_CONTINUE, TAP_HARBOR, PRESS_HOLD, SLEEP }

data class BotStep(
    val action: BotAction,
    val durationMs: Long = 0,
    val status: String = "",
    val stopReason: String? = null,
)

/** Touch sink used by the engine; coordinates are device pixels. */
interface TouchSink {
    fun tap(x: Int, y: Int)
    /** Discrete press at (x, y) for durationMs, then lift. */
    fun press(x: Int, y: Int, durationMs: Long) {}
}

/**
 * Stateful fishing loop core — mirrors ordinary_fishing_accessibility.js main loop.
 * Reeling uses the v1.2.0 discrete algorithm: each reeling frame either presses the reel
 * button for a computed duration (PRESS_HOLD) or releases and waits (SLEEP).
 * The caller sleeps step.durationMs after a SLEEP step.
 */
class BotEngine(
    private val mapper: CoordMapper,
    private val vision: FishingVision,
    private val config: BotConfig = BotConfig(),
) {
    private val harborDetector = HarborDetector(mapper)
    @Volatile var running = false
    @Volatile var paused = false
    @Volatile var stopped = false

    var castAt = 0L
        private set
    var lastTapAt = 0L
        private set
    /** Completed catches: counted once when the result/continue screen (「继续钓鱼」) first appears. */
    var rounds = 0
        private set
    /**
     * True once a cast was tapped or reeling was seen, until the matching result screen is counted.
     * A cast that ends on the bait popup (or times out) never reaches the result screen, so it is not counted.
     */
    private var catchPending = false
    /** Set after a result was counted; cleared when the idle (待抛竿) screen returns, so a result frame
     *  misread as reeling in between cannot make the same catch count twice. */
    private var awaitingIdleAfterResult = false
    var stopReason: String? = null
        private set
    var stoppedManually: Boolean = false
        private set
    @Volatile var targetRounds: Int = config.targetRounds

    /** Number of 「出海钓鱼」 taps this session. */
    var harborTaps = 0
        private set
    private var lastHarborTapAt = 0L
    /** Session start (first running frame), for the catch-rate stat. */
    var sessionStartAt = 0L
        private set
    /** Last observed fish speed along the arc (degrees/second), for the compact stats line. */
    var lastFishSpeed = 0f
        private set
    /** Last observed blue slider width (degrees), for the compact stats line. */
    var lastSliderWidth = 0f
        private set

    fun progressLabel(): String {
        val n = rounds
        return if (targetRounds > 0) n.toString() + "/" + targetRounds else "已钓 " + n + " 次"
    }

    private var unknownSince = 0L
    private var prevFish: Float? = null
    private var prevFishAt = 0L
    private var fishVel = 0f

    fun resetSession() {
        castAt = 0; lastTapAt = 0; rounds = 0
        unknownSince = 0; prevFish = null; prevFishAt = 0; fishVel = 0f
        stopReason = null; stopped = false; stoppedManually = false
        harborTaps = 0; lastHarborTapAt = 0L; sessionStartAt = 0L
        catchPending = false; awaitingIdleAfterResult = false
        lastFishSpeed = 0f; lastSliderWidth = 0f
    }

    /** Concise second-line stats: 「已钓 X」 (or 「X/目标」) plus catch rate once a few fish are caught. */
    fun statsLabel(now: Long): String {
        val base = if (targetRounds > 0) rounds.toString() + "/" + targetRounds else "已钓 " + rounds
        val start = sessionStartAt
        if (start == 0L || rounds < 2) return base
        val mins = (now - start) / 60000f
        if (mins < 0.2f) return base
        val rate = rounds / mins
        val r = (rate * 10f).roundToLong() / 10.0
        return base + " · " + r + "/分"
    }

    fun requestStop(reason: String, manual: Boolean = false) {
        stopped = true
        running = false
        stopReason = reason
        stoppedManually = manual
    }

    private fun jitter(v: Float, scale: Float): Float =
        v + (Random.nextFloat() * 2f - 1f) * config.touchJitter * scale

    private fun tapRef(sink: TouchSink, btn: FloatArray) {
        val x = jitter(mapper.mapX(btn[0]), mapper.sx).toInt()
        val y = jitter(mapper.mapY(btn[1]), mapper.sy).toInt()
        sink.tap(x, y)
    }

    private fun pressRef(sink: TouchSink, btn: FloatArray, dur: Long) {
        val x = jitter(mapper.mapX(btn[0]), mapper.sx).toInt()
        val y = jitter(mapper.mapY(btn[1]), mapper.sy).toInt()
        sink.press(x, y, dur)
    }

    private fun clamp(v: Long, lo: Long, hi: Long) = maxOf(lo, minOf(hi, v))

    /** Process one frame. May call sink for taps/presses; reeling returns PRESS_HOLD or SLEEP with a duration. */
    fun onFrame(src: PixelSource, now: Long, sink: TouchSink): BotStep {
        if (stopped) {
            return BotStep(BotAction.NONE, status = "已停止", stopReason = stopReason)
        }
        if (!running || paused) {
            return BotStep(BotAction.NONE, status = if (paused) "已暂停" else "待开始")
        }
        if (sessionStartAt == 0L) sessionStartAt = now
        mapper.updateViewport(src)
        if (!mapper.contentIsPortrait()) {
            requestStop("游戏内容区不是竖屏，已停止")
            return BotStep(BotAction.NONE, status = "已停止", stopReason = stopReason)
        }

        val res = vision.classify(src)
        val st = res.state

        if (st == FishState.BAIT_POPUP) {
            catchPending = false
            requestStop("出现选择鱼饵，已停止")
            return BotStep(BotAction.NONE, status = "已停止", stopReason = stopReason)
        }

        // Fishery harbor (晴野岸渔场 etc.) with the 「出海钓鱼」 button: enter automatically.
        // Only considered when the frame is not one of the fishing states, and never on the bait popup
        // (handled above, which stops without tapping anything).
        if (st == FishState.TRANSITION || st == FishState.RESULT_CONTINUE) {
            val harbor = harborDetector.detect(src)
            if (harbor.isHarbor) {
                unknownSince = 0
                if (lastHarborTapAt != 0L && now - lastHarborTapAt < config.harborCooldownMs) {
                    return BotStep(BotAction.NONE, status = "进渔场")
                }
                if (harborTaps >= config.maxHarborTaps) {
                    requestStop("多次点击出海钓鱼仍未进入钓鱼，已停止")
                    return BotStep(BotAction.NONE, status = "已停止", stopReason = stopReason)
                }
                val hx = jitter(harbor.tapX, mapper.sx).toInt()
                val hy = jitter(harbor.tapY, mapper.sy).toInt()
                sink.tap(hx, hy)
                harborTaps++
                lastHarborTapAt = now
                lastTapAt = now
                return BotStep(BotAction.TAP_HARBOR, status = "进渔场")
            }
        }

        if (st != FishState.TRANSITION) unknownSince = 0
        else if (unknownSince == 0L) unknownSince = now
        else if (now - unknownSince > config.maxUnknownMs && castAt == 0L) {
            requestStop("长时间没有识别到钓鱼画面，已停止")
            return BotStep(BotAction.NONE, status = "已停止", stopReason = stopReason)
        }

        if (castAt != 0L && st != FishState.REELING && st != FishState.IDLE_CAST && st != FishState.TRANSITION) {
            castAt = 0
        }
        if (castAt != 0L && now - castAt > config.castTimeoutMs && st != FishState.REELING) {
            requestStop("抛竿后没有进入收线，可能鱼饵用完，已停止")
            return BotStep(BotAction.NONE, status = "已停止", stopReason = stopReason)
        }

        when (st) {
            FishState.IDLE_CAST -> {
                awaitingIdleAfterResult = false
                if (targetRounds > 0 && rounds >= targetRounds) {
                    requestStop("已达到目标次数（" + rounds + " 次），已停止")
                    return BotStep(BotAction.NONE, status = "已停止", stopReason = stopReason)
                }
                if (castAt == 0L && now - lastTapAt > config.tapCooldownMs) {
                    tapRef(sink, VisionConsts.CAST_BTN)
                    lastTapAt = now
                    castAt = now
                    // Not counted here: 「已钓」 only increases when the catch result appears.
                    catchPending = true
                    return BotStep(BotAction.TAP_CAST, status = "待抛竿")
                }
                return BotStep(BotAction.NONE, status = "待抛竿")
            }
            FishState.REELING -> {
                castAt = 0
                if (!awaitingIdleAfterResult) catchPending = true
                return reelControl(res.arc, now, sink)
            }
            FishState.RESULT_CONTINUE -> {
                castAt = 0
                // First frame of this catch's result screen: count it once. Later frames of the same
                // result screen find catchPending == false and do not count again.
                if (catchPending) {
                    rounds++
                    catchPending = false
                    awaitingIdleAfterResult = true
                }
                prevFish = null; fishVel = 0f
                if (now - lastTapAt > config.tapCooldownMs) {
                    tapRef(sink, VisionConsts.CONT_BTN)
                    lastTapAt = now
                    return BotStep(BotAction.TAP_CONTINUE, status = "结算")
                }
                return BotStep(BotAction.NONE, status = "结算")
            }
            else -> {
                return BotStep(BotAction.NONE, status = "等待画面")
            }
        }
    }

    /** v1.2.0 discrete reel control (ordinary_fishing_accessibility.js reelControl). */
    private fun reelControl(arc: ArcResult, now: Long, sink: TouchSink): BotStep {
        val center = arc.center
        val fish = arc.fish
        if (center == null || fish == null) {
            return BotStep(BotAction.SLEEP, durationMs = 50, status = "收线中")
        }
        arc.slider?.let { lastSliderWidth = kotlin.math.abs(it.second - it.first) }
        val prev = prevFish
        if (prev != null && now > prevFishAt) {
            val dt = (now - prevFishAt) / 1000f
            if (dt < 0.6f) {
                val v = (fish - prev) / dt
                fishVel = fishVel * 0.5f + v * 0.5f
            } else {
                fishVel = 0f
            }
        }
        prevFish = fish
        prevFishAt = now
        lastFishSpeed = fishVel

        val predicted = fish + fishVel * config.leadFactor
        val err = predicted - center // > 0: fish is right of the slider center, press to move right
        if (err > config.deadzone) {
            val cap = if (fish - center > config.catchUpGap) maxOf(config.maxHoldMs, config.catchUpHoldMs) else config.maxHoldMs
            val dur = clamp((config.minHoldMs + config.holdGain * err).roundToLong(), config.minHoldMs, cap)
            pressRef(sink, VisionConsts.HOLD_BTN, dur)
            return BotStep(BotAction.PRESS_HOLD, durationMs = dur, status = "收线中")
        }
        val relDur = when {
            err < -config.deadzone ->
                clamp((config.minReleaseMs + 2.5f * (-err)).roundToLong(), config.minReleaseMs, config.maxReleaseMs)
            fishVel > 12f -> {
                // Inside the deadzone but the fish is moving right quickly: short nudge press.
                pressRef(sink, VisionConsts.HOLD_BTN, config.minHoldMs)
                return BotStep(BotAction.PRESS_HOLD, durationMs = config.minHoldMs, status = "收线中")
            }
            fishVel < -12f -> config.minReleaseMs
            else -> 40L
        }
        return BotStep(BotAction.SLEEP, durationMs = relDur, status = "收线中")
    }
}
