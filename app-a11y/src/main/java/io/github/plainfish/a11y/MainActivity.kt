package io.github.plainfish.a11y

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var statusA11y: TextView
    private lateinit var statusCapture: TextView

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val svc = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_DATA, result.data)
            }
            startForegroundService(svc)
            Toast.makeText(this, "高速截屏已开启，可切到游戏点「开始」", Toast.LENGTH_LONG).show()
            window.decorView.postDelayed({ refresh() }, 400)
        } else {
            Toast.makeText(this, "未授予截屏权限", Toast.LENGTH_SHORT).show()
            refresh()
        }
    }

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        launchMediaProjection()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applyMainScreenChrome()

        val inputTarget = findViewById<android.widget.EditText>(R.id.inputTargetRounds)
        val switchAlert = findViewById<android.widget.Switch>(R.id.switchAlert)
        inputTarget.setText(io.github.plainfish.common.FishingPrefs.targetRounds(this).toString())
        switchAlert.isChecked = io.github.plainfish.common.FishingPrefs.alertEnabled(this)
        inputTarget.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val n = s?.toString()?.trim()?.toIntOrNull() ?: 0
                io.github.plainfish.common.FishingPrefs.setTargetRounds(this@MainActivity, n)
            }
        })
        switchAlert.setOnCheckedChangeListener { _, checked ->
            io.github.plainfish.common.FishingPrefs.setAlertEnabled(this, checked)
        }

        val btnMainModeFish = findViewById<Button>(R.id.btnMainModeFish)
        val btnMainModeStory = findViewById<Button>(R.id.btnMainModeStory)
        fun refreshMainMode() {
            val isMain = io.github.plainfish.common.FishingPrefs.isMainStory(this)
            btnMainModeFish?.alpha = if (isMain) 0.5f else 1f
            btnMainModeStory?.alpha = if (isMain) 1f else 0.5f
        }
        refreshMainMode()
        btnMainModeFish?.setOnClickListener {
            io.github.plainfish.common.FishingPrefs.setBotMode(this, "fishing")
            refreshMainMode()
        }
        btnMainModeStory?.setOnClickListener {
            io.github.plainfish.common.FishingPrefs.setBotMode(this, "mainstory")
            refreshMainMode()
            android.widget.Toast.makeText(this, "已切到主线(试验)，悬浮窗点「开始」运行", android.widget.Toast.LENGTH_SHORT).show()
        }

        statusA11y = findViewById(R.id.statusA11y)
        statusCapture = findViewById(R.id.statusCapture)

        // 点整行等同于点该行右侧按钮（沿用原按钮的点击逻辑）
        findViewById<android.view.View>(R.id.rowA11y).setOnClickListener {
            findViewById<Button>(R.id.btnA11y).performClick()
        }
        findViewById<android.view.View>(R.id.rowCapture).setOnClickListener {
            findViewById<Button>(R.id.btnCapture).performClick()
        }

        setupAppearance()

        findViewById<Button>(R.id.btnA11y).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnCapture).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                launchMediaProjection()
            }
        }
        findViewById<Button>(R.id.btnStopCapture).setOnClickListener {
            startService(Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_STOP
            })
            window.decorView.postDelayed({ refresh() }, 300)
        }
    }

    private fun launchMediaProjection() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureLauncher.launch(mpm.createScreenCaptureIntent())
    }

    override fun onResume() {
        super.onResume()
        val inputTarget = findViewById<android.widget.EditText>(R.id.inputTargetRounds)
        val shown = io.github.plainfish.common.FishingPrefs.targetRounds(this).toString()
        if (inputTarget.text?.toString() != shown) inputTarget.setText(shown)
        refresh()
    }

    private fun refresh() {
        val a11yOk = isServiceEnabled()
        statusA11y.text = if (a11yOk) "已开启 · 屏幕边缘显示悬浮球" else "未开启 · 开启后显示悬浮球"
        val captureOk = ScreenCaptureHub.isRunning
        statusCapture.text = when {
            captureOk -> "运行中 · 可去游戏点开始"
            ScreenCaptureHub.lastError != null -> "未运行 · " + ScreenCaptureHub.lastError
            else -> "未开启 · 需录屏授权才能识别"
        }

        // v1.6.0 外观刷新：状态胶囊、图标底色、就绪计数
        styleChip(R.id.btnA11y, a11yOk, "已开启", "去开启")
        styleChip(R.id.btnCapture, captureOk, "已开启", "去开启")
        styleRow(R.id.wellA11y, R.id.iconA11y, a11yOk, R.drawable.ic_ui_accessibility, R.drawable.ic_ui_accessibility_ready)
        styleRow(R.id.wellCapture, R.id.iconCapture, captureOk, R.drawable.ic_ui_capture, R.drawable.ic_ui_capture_ready)
        val readyCount = (if (a11yOk) 1 else 0) + (if (captureOk) 1 else 0)
        chipReadyState = mapOf(R.id.btnA11y to a11yOk, R.id.btnCapture to captureOk)
        overallReadyState = readyCount == 2
        findViewById<TextView>(R.id.prepCount).text = "$readyCount / 2 已就绪"
        styleOverall(2 - readyCount, "已就绪 · 可切到游戏开始")
        applyAppearance()
    }

    private fun isServiceEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        return enabled.any { it.id.contains("FishingAccessibilityService") }
    }

    /** v1.6.0 主界面外观：浅色状态栏 + 沉浸式边距（仅影响本页面外观） */
    private fun applyMainScreenChrome() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = ContextCompat.getColor(this, R.color.ui_bg)
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        val scroll = findViewById<android.view.View>(R.id.mainScroll)
        val baseTop = scroll.paddingTop
        val baseBottom = scroll.paddingBottom
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(v.paddingLeft, baseTop + bars.top, v.paddingRight, baseBottom + bars.bottom)
            insets
        }
    }

    private fun styleChip(id: Int, ready: Boolean, readyText: String, actionText: String) {
        val b = findViewById<Button>(id)
        b.text = if (ready) readyText else actionText
        b.setBackgroundResource(if (ready) R.drawable.ripple_chip_ready else R.drawable.ripple_chip_action)
        b.setTextColor(ContextCompat.getColor(this, if (ready) R.color.ui_ready else android.R.color.white))
    }

    private fun styleRow(wellId: Int, iconId: Int, ready: Boolean, icon: Int, iconReady: Int) {
        findViewById<android.widget.ImageView>(iconId).setImageResource(if (ready) iconReady else icon)
        // v1.6.2: well background and icon tint follow the selected appearance theme.
        io.github.plainfish.common.UiTheme.styleWell(this, wellId, iconId, ready)
    }

    private fun styleOverall(missing: Int, readyText: String) {
        val ok = missing == 0
        findViewById<TextView>(R.id.statusOverall).apply {
            text = if (ok) readyText else "还差 $missing 项权限"
            setTextColor(ContextCompat.getColor(this@MainActivity, if (ok) R.color.ui_ready else R.color.ui_pend))
        }
        findViewById<android.view.View>(R.id.pillOverall).setBackgroundResource(
            if (ok) R.drawable.bg_pill_ready else R.drawable.bg_pill_pending
        )
        findViewById<android.view.View>(R.id.dotOverall).setBackgroundResource(
            if (ok) R.drawable.dot_ready else R.drawable.dot_pending
        )
    }

    // ---------------- v1.6.2 appearance themes + tablet rail ----------------
    private var chipReadyState: Map<Int, Boolean> = emptyMap()
    private var overallReadyState: Boolean? = null
    private var navSection = "prep"

    private fun setupAppearance() {
        bindRepoLinks()
        io.github.plainfish.common.UiTheme.bindThemeOptions(this) {
            refresh()
        }
        val sections = listOf("prep", "settings", "appearance", "guide")
        for (key in sections) {
            val navId = resources.getIdentifier("nav_$key", "id", packageName)
            if (navId == 0) continue
            findViewById<android.view.View>(navId)?.setOnClickListener {
                navSection = key
                showSection()
            }
        }
        showSection()
    }

    private fun showSection() {
        for (key in listOf("prep", "settings", "appearance", "guide")) {
            val sid = resources.getIdentifier("section" + key.replaceFirstChar { it.uppercase() }, "id", packageName)
            if (sid == 0) continue
            findViewById<android.view.View>(sid)?.visibility =
                if (key == navSection) android.view.View.VISIBLE else android.view.View.GONE
        }
        io.github.plainfish.common.UiTheme.styleNav(this, navSection)
    }

    private fun applyAppearance() {
        io.github.plainfish.common.UiTheme.applyMain(this, chipReadyState, overallReadyState)
        showSection()
        styleRepoLinks()
    }

    // v1.6.11: clickable GitHub repository link (guide card bottom + tablet sidebar bottom)
    private val repoLinkIds = listOf("linkRepo", "linkRepoGuide", "linkRepoRail")

    private fun bindRepoLinks() {
        for (name in repoLinkIds) {
            val id = resources.getIdentifier(name, "id", packageName)
            if (id == 0) continue
            findViewById<android.view.View>(id)?.setOnClickListener { openRepoLink() }
        }
    }

    private fun openRepoLink() {
        val url = getString(R.string.repo_url)
        val opened = runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!opened) {
            runCatching {
                val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("GitHub", url))
            }
            Toast.makeText(this, "未找到可用的浏览器，仓库地址已复制：$url", Toast.LENGTH_LONG).show()
        }
    }

    private fun styleRepoLinks() {
        val p = io.github.plainfish.common.UiTheme.paletteOf(this)
        val color = if (p.dark) p.accent else p.primary
        for (name in repoLinkIds) {
            val id = resources.getIdentifier(name, "id", packageName)
            if (id == 0) continue
            findViewById<TextView>(id)?.apply {
                setTextColor(color)
                paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            }
        }
    }
}

