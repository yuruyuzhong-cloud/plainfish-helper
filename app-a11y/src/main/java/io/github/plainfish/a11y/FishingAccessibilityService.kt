package io.github.plainfish.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.view.View
import android.widget.TextView
import android.widget.Toast
import io.github.plainfish.common.BotAction
import io.github.plainfish.common.BotEngine
import io.github.plainfish.common.FishingPrefs
import io.github.plainfish.common.MainStoryAction
import io.github.plainfish.common.MainStoryEngine
import io.github.plainfish.common.TouchSink
import io.github.plainfish.common.CoordMapper
import io.github.plainfish.common.FishingVision
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class FishingAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private lateinit var mapper: CoordMapper
    private lateinit var vision: FishingVision
    private lateinit var engine: BotEngine
    private lateinit var mainEngine: MainStoryEngine
    @Volatile private var useMainStory = false

    private var overlay: View? = null
    private var chrome: io.github.plainfish.common.OverlayChrome? = null
    private var overlayHost: io.github.plainfish.common.OverlayBlurHost? = null
    private var statusTv: TextView? = null
    private var loopStarted = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        mapper = CoordMapper()
        vision = FishingVision(mapper)
        engine = BotEngine(mapper, vision)
        mainEngine = MainStoryEngine(this, mapper)
        useMainStory = FishingPrefs.isMainStory(this)
        mainHandler.post { showOverlay() }
        if (!loopStarted) {
            loopStarted = true
            worker.execute { fishingLoop() }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private var themeListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null

    private fun watchTheme(view: android.view.View) {
        themeListener?.let {
            io.github.plainfish.common.UiTheme.prefsOf(this).unregisterOnSharedPreferenceChangeListener(it)
        }
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == io.github.plainfish.common.UiTheme.KEY_THEME) {
                view.post { io.github.plainfish.common.UiTheme.applyOverlay(view) }
            }
            if (key == null || key == FishingPrefs.KEY_MODE) {
                view.post { applyModeChrome(view) }
            }
        }
        themeListener = l
        io.github.plainfish.common.UiTheme.prefsOf(this).registerOnSharedPreferenceChangeListener(l)
    }

    override fun onDestroy() {
        themeListener?.let {
            io.github.plainfish.common.UiTheme.prefsOf(this).unregisterOnSharedPreferenceChangeListener(it)
        }
        themeListener = null
        if (::engine.isInitialized) engine.requestStop("服务已关闭", manual = true)
        if (::mainEngine.isInitialized) mainEngine.requestStop("服务已关闭", manual = true)
        removeOverlay()
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun showOverlay() {
        if (overlay != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_controls, null)
        // v1.6.2: glass overlay follows the appearance theme chosen in the app settings.
        io.github.plainfish.common.UiTheme.applyOverlay(view)
        watchTheme(view)
        statusTv = view.findViewById<TextView>(R.id.overlayStatus)
        io.github.plainfish.common.TargetOverlay.bind(
            view,
            this,
            engine,
            io.github.plainfish.common.TargetOverlay.Ids(
                R.id.btnTarget, R.id.targetPanel, R.id.btnTUnlimited,
                R.id.btnT10, R.id.btnT30, R.id.btnT50, R.id.btnT100,
                R.id.btnTMinus10, R.id.btnTPlus10, R.id.btnTMinus1, R.id.btnTPlus1, R.id.btnTClose,
            ),
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                // v1.6.1: lets the idle floating ball tuck partly past the screen edge.
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        params.gravity = Gravity.START or Gravity.TOP
        // v1.6.4: real system Gaussian backdrop blur behind the floating glass (Android 12+)
        // v1.6.6: no FLAG_BLUR_BEHIND — it blurred the whole game screen behind the overlay.
        // The frost is drawn only inside the ball / menu by the glass drawable itself.
        io.github.plainfish.common.SoftGlassBlur.disableOverlayBlur(params)
        // Placed safely between TOP_PTS (Y<=420) and PANEL_PTS (Y>=1100)
        // v1.6.1: starts as a floating ball at the top right edge (OverlayChrome docks it precisely).
        params.x = resources.displayMetrics.widthPixels
        params.y = (64 * resources.displayMetrics.density).toInt()

        // v1.6.8: host the overlay in a Dialog window so the public Window.setBackgroundBlurRadius
        // can frost only the area behind the ball / menu. Falls back to a plain addView window.
        val blurHost = io.github.plainfish.common.OverlayBlurHost(
            this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, view, (18 * resources.displayMetrics.density).toInt().coerceIn(22, 34),
        ).also { it.expandedId = R.id.expandedBar }
        val hosted = blurHost.show { }
        var chromeParams = params
        if (hosted != null) {
            overlayHost = blurHost
            chromeParams = hosted
        } else {
            wm.addView(view, params)
        }
        overlay = view
        val chromeRef = io.github.plainfish.common.OverlayChrome(
            wm, view, chromeParams,
            io.github.plainfish.common.OverlayChrome.Ids(
                expanded = R.id.expandedBar,
                pill = R.id.collapsedPill,
                collapse = R.id.btnCollapse,
                status = R.id.overlayStatus,
                stats = R.id.overlayStats,
                dragHandles = listOf(R.id.overlayStatus, R.id.overlayStats),
            ),
        )
        overlayHost?.let { host -> chromeRef.layoutApplier = { p -> host.applyLayout(p) } }
        chrome = chromeRef

        fun refreshModeButtons() {
            applyModeChrome(view)
        }
        refreshModeButtons()
        view.findViewById<Button>(R.id.btnModeFish).setOnClickListener {
            if (engine.running || mainEngine.running) {
                Toast.makeText(this, "请先停止再切换模式", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            FishingPrefs.setBotMode(this, "fishing")
            refreshModeButtons()
            setStatus("模式:钓鱼")
        }
        view.findViewById<Button>(R.id.btnModeMain).setOnClickListener {
            if (engine.running || mainEngine.running) {
                Toast.makeText(this, "请先停止再切换模式", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            FishingPrefs.setBotMode(this, "mainstory")
            refreshModeButtons()
            setStatus("模式:主线(试验)")
            Toast.makeText(this, "主线为试验性功能，建议配置较高时使用", Toast.LENGTH_LONG).show()
        }
        view.findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (!ScreenCaptureHub.isRunning) {
                idleText = "未开截屏"
                setStatus("未开截屏")
                Toast.makeText(this, "请先打开应用点②开启高速截屏权限", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            useMainStory = FishingPrefs.isMainStory(this)
            if (useMainStory) {
                chrome?.setCollapsed(true)
                mainEngine.resetSession()
                mainEngine.stopped = false
                mainEngine.running = true
                mainEngine.paused = false
                engine.running = false
                setStatus("主线运行中")
                setStats(mainEngine.statsLabel())
            } else {
                engine.targetRounds = FishingPrefs.targetRounds(this)
                engine.resetSession()
                engine.stopped = false
                engine.running = true
                engine.paused = false
                mainEngine.running = false
                setStatus("运行中")
                setStats("已钓 0")
            }
            updateKeepAwake()
        }
        view.findViewById<Button>(R.id.btnPause).setOnClickListener {
            if (useMainStory) {
                if (mainEngine.stopped) return@setOnClickListener
                mainEngine.paused = !mainEngine.paused
                setStatus(if (mainEngine.paused) "已暂停" else "主线运行中")
            } else {
                if (engine.stopped) return@setOnClickListener
                engine.paused = !engine.paused
                setStatus(if (engine.paused) "已暂停" else "运行中")
            }
            updateKeepAwake()
        }
        view.findViewById<Button>(R.id.btnStop).setOnClickListener {
            if (useMainStory) {
                mainEngine.requestStop("手动停止", manual = true)
            } else {
                engine.requestStop("手动停止", manual = true)
            }
            idleText = "已停止"
            setStatus("已停止")
            updateKeepAwake()
        }

        // Bug fix: refresh immediately on attach, and whenever capture starts/stops afterwards.
        ScreenCaptureHub.addStateListener(captureListener)
        refreshIdleStatus()
    }

    private val captureListener: (Boolean) -> Unit = { _ ->
        mainHandler.post { refreshIdleStatus() }
    }

    /** Idle status shown while the bot is not running: 「待开始」 once capture is ready, else 「待开截屏」. */
    private var idleText: String? = null

    private fun refreshIdleStatus() {
        if (!::engine.isInitialized) return
        val active = (engine.running && !engine.stopped) || (::mainEngine.isInitialized && mainEngine.running && !mainEngine.stopped)
        if (!active) {
            val ready = ScreenCaptureHub.isRunning
            val text = when {
                !ready -> "待开截屏"
                idleText == "已停止" -> "已停止"
                else -> "待开始"
            }
            idleText = text
            setStatus(text)
        }
        updateKeepAwake()
    }

    private fun updateKeepAwake() {
        val on = (::engine.isInitialized && engine.running && !engine.paused && !engine.stopped) || (::mainEngine.isInitialized && mainEngine.running && !mainEngine.paused && !mainEngine.stopped)
        mainHandler.post { chrome?.setKeepAwake(on) }
    }

    private fun removeOverlay() {
        ScreenCaptureHub.removeStateListener(captureListener)
        val v = overlay ?: return
        val host = overlayHost
        if (host != null) host.dismiss() else
            try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
        overlayHost = null
        overlay = null
        chrome = null
    }


    /** Keep mode chips and fishing-only overlay controls in sync with KEY_MODE. */
    private fun applyModeChrome(view: android.view.View) {
        val main = FishingPrefs.isMainStory(this)
        useMainStory = main
        view.findViewById<Button>(R.id.btnModeFish)?.alpha = if (main) 0.45f else 1f
        view.findViewById<Button>(R.id.btnModeMain)?.alpha = if (main) 1f else 0.45f
        val fishOnly = if (main) android.view.View.GONE else android.view.View.VISIBLE
        view.findViewById<android.view.View>(R.id.overlayStats)?.visibility = fishOnly
        view.findViewById<android.view.View>(R.id.btnTarget)?.visibility = fishOnly
        if (main) {
            view.findViewById<android.view.View>(R.id.targetPanel)?.visibility = android.view.View.GONE
        } else if (::engine.isInitialized) {
            val stats = view.findViewById<android.widget.TextView>(R.id.overlayStats)
            if (stats != null && (stats.text?.toString()?.startsWith("已钓") != true)) {
                stats.text = "已钓 " + engine.rounds
            }
            val targetBtn = view.findViewById<Button>(R.id.btnTarget)
            if (targetBtn != null) {
                targetBtn.text = io.github.plainfish.common.TargetOverlay.label(
                    io.github.plainfish.common.FishingPrefs.targetRounds(this)
                )
            }
        }
    }

    private fun setStatus(s: String) {
        mainHandler.post { chrome?.setStatus(s) ?: run { statusTv?.text = s } }
    }

    private fun setStats(s: String) {
        mainHandler.post { chrome?.setStats(s) }
    }

    private fun fishingLoop() {
        val sink = object : TouchSink {
            override fun tap(x: Int, y: Int) {
                dispatchTap(x, y, 50)
            }
            override fun press(x: Int, y: Int, durationMs: Long) {
                dispatchTap(x, y, durationMs)
            }
        }
        var emptyCount = 0
        var alertedStop: String? = null
        while (!Thread.currentThread().isInterrupted) {
            try {
                val mainActive = ::mainEngine.isInitialized && mainEngine.running && !mainEngine.paused && !mainEngine.stopped
                val fishActive = engine.running && !engine.paused && !engine.stopped
                if (!mainActive && !fishActive) {
                    Thread.sleep(80)
                    continue
                }
                if (!ScreenCaptureHub.isRunning) {
                    engine.requestStop("截屏服务已断开")
                    idleText = "已停止"
                    setStatus("截屏断开")
                    updateKeepAwake()
                    mainHandler.post {
                        Toast.makeText(this, "截屏服务已断开，请重新在应用内开启②截屏权限", Toast.LENGTH_LONG).show()
                    }
                    continue
                }
                // Drain the reader ourselves so a missed listener callback cannot leave a stale frame.
                ScreenCaptureHub.pullLatest()
                // Copy the frame and release the capture lock BEFORE running the engine:
                // engine.onFrame may block in dispatchTap until the gesture finishes, and holding
                // ScreenCaptureHub.lock across that would stall the ImageReader writer.
                val src = ScreenCaptureHub.latestFrame()
                if (src == null) {
                    emptyCount++
                    if (emptyCount >= 5) setStatus("等首帧")
                    Thread.sleep(40)
                    continue
                }
                emptyCount = 0
                mapper.ensure(src.width, src.height)
                if (mainActive) {
                    val step = mainEngine.onFrame(src, System.currentTimeMillis(), sink)
                    when (step.action) {
                        MainStoryAction.TAP -> dispatchTap(step.x, step.y, step.durationMs.coerceAtLeast(40))
                        MainStoryAction.SWIPE -> dispatchSwipe(step.x, step.y, step.x2, step.y2, step.durationMs.coerceAtLeast(200))
                        else -> {}
                    }
                    val stale = step.stopReason == null && ScreenCaptureHub.frameAgeMs() > 1500L
                    setStatus(when {
                        step.stopReason != null -> step.status
                        stale -> "截屏停更"
                        else -> step.status
                    })
                    setStats(mainEngine.statsLabel())
                    if (step.stopReason != null) {
                        idleText = "已停止"
                        updateKeepAwake()
                        val reason = step.stopReason
                        if (reason != alertedStop) {
                            alertedStop = reason
                            mainHandler.post {
                                Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
                                if (!mainEngine.stoppedManually) {
                                    io.github.plainfish.common.StopAlert.notifyAutoStop(this, reason ?: "")
                                }
                            }
                        }
                    } else {
                        alertedStop = null
                    }
                    val delay = when (step.action) {
                        MainStoryAction.SLEEP -> step.durationMs
                        MainStoryAction.SWIPE -> 80L
                        else -> 120L
                    }
                    if (delay > 0) Thread.sleep(delay)
                } else {
                    val step = engine.onFrame(src, System.currentTimeMillis(), sink)
                    val stale = step.stopReason == null && ScreenCaptureHub.frameAgeMs() > 1500L
                    setStatus(when {
                        step.stopReason != null -> step.status
                        stale -> "截屏停更"
                        else -> step.status
                    })
                    setStats(engine.statsLabel(System.currentTimeMillis()))
                    if (step.stopReason != null) {
                        idleText = "已停止"
                        updateKeepAwake()
                        val reason = step.stopReason
                        if (reason != alertedStop) {
                            alertedStop = reason
                            mainHandler.post {
                                Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
                                if (!engine.stoppedManually) {
                                    io.github.plainfish.common.StopAlert.notifyAutoStop(this, reason ?: "")
                                }
                            }
                        }
                    } else {
                        alertedStop = null
                    }
                    val delay = when (step.action) {
                        BotAction.SLEEP -> step.durationMs
                        BotAction.PRESS_HOLD -> 20L
                        else -> 150L
                    }
                    if (delay > 0) Thread.sleep(delay)
                }
            } catch (ie: InterruptedException) {
                break
            } catch (e: Exception) {
                setStatus("异常:" + (e.javaClass.simpleName))
                try { Thread.sleep(300) } catch (_: InterruptedException) { break }
            }
        }
    }

    private fun dispatchTap(x: Int, y: Int, durationMs: Long) {
        val path = Path()
        path.moveTo(x.toFloat(), y.toFloat())
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceAtLeast(1))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val latch = CountDownLatch(1)
        mainHandler.post {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    latch.countDown()
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    latch.countDown()
                }
            }, null)
        }
        latch.await(durationMs + 1500, TimeUnit.MILLISECONDS)
    }

    private fun dispatchSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) {
        val path = Path()
        path.moveTo(x1.toFloat(), y1.toFloat())
        path.lineTo(x2.toFloat(), y2.toFloat())
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceAtLeast(1))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val latch = CountDownLatch(1)
        mainHandler.post {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    latch.countDown()
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    latch.countDown()
                }
            }, null)
        }
        latch.await(durationMs + 1500, TimeUnit.MILLISECONDS)
    }
}
