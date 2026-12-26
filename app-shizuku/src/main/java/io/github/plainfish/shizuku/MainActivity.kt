package io.github.plainfish.shizuku

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {
    private val REQ = 1001

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        runOnUiThread { refresh() }
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        runOnUiThread { refresh() }
    }
    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == REQ) runOnUiThread { refresh() }
    }

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        startOverlayService()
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


        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)

        // 点整行等同于点该行右侧按钮（沿用原按钮的点击逻辑）
        findViewById<android.view.View>(R.id.rowOverlay).setOnClickListener {
            findViewById<Button>(R.id.btnOverlay).performClick()
        }
        findViewById<android.view.View>(R.id.rowShizuku).setOnClickListener {
            findViewById<Button>(R.id.btnShizuku).performClick()
        }

        setupAppearance()

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + packageName),
                )
            )
        }
        findViewById<Button>(R.id.btnShizuku).setOnClickListener {
            if (!ShizukuGate.ping()) {
                Toast.makeText(
                    this,
                    "尚未收到 Shizuku 连接：请确认 Shizuku 正在运行，并【全屏】重开本应用",
                    Toast.LENGTH_LONG,
                ).show()
                refresh()
                return@setOnClickListener
            }
            if (ShizukuGate.isPreV11()) {
                Toast.makeText(this, "Shizuku 版本过旧（需 v11+）", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (ShizukuGate.permissionGranted()) {
                Toast.makeText(this, "已授权（" + ShizukuGate.serverSummary() + "）", Toast.LENGTH_SHORT).show()
            } else {
                Shizuku.requestPermission(REQ)
            }
        }
        findViewById<Button>(R.id.btnOpenShizuku).setOnClickListener {
            refresh()
            if (!ShizukuGate.ping()) {
                val launch = packageManager.getLaunchIntentForPackage(ShizukuGate.MANAGER_PKG)
                if (launch != null) {
                    startActivity(launch)
                } else {
                    Toast.makeText(this, "未检测到 Shizuku 应用，请先安装 Shizuku", Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(this, "Shizuku 已连接：" + ShizukuGate.serverSummary(), Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<Button>(R.id.btnStartSvc).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "请先开启悬浮窗权限", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!ShizukuGate.permissionGranted()) {
                Toast.makeText(this, "请先完成 Shizuku 授权", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startOverlayService()
            }
        }
    }

    private fun startOverlayService() {
        startForegroundService(Intent(this, FishingOverlayService::class.java))
        Toast.makeText(this, "悬浮球已启动，请切到游戏点悬浮球「开始」", Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        val inputTarget = findViewById<android.widget.EditText>(R.id.inputTargetRounds)
        val shown = io.github.plainfish.common.FishingPrefs.targetRounds(this).toString()
        if (inputTarget.text?.toString() != shown) inputTarget.setText(shown)
        refresh()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        super.onDestroy()
    }

    private fun refresh() {
        val overlayOk = Settings.canDrawOverlays(this)
        findViewById<TextView>(R.id.statusOverlay).text =
            if (overlayOk) "已开启 · 可显示悬浮球" else "未开启 · 显示悬浮球必需"

        val installed = ShizukuGate.isManagerInstalled(this)
        val alive = ShizukuGate.ping()
        val granted = ShizukuGate.permissionGranted()
        val shizukuText = when {
            !installed -> "未安装 Shizuku 应用"
            !alive -> "未连接 · 启动 Shizuku 后全屏重开"
            !granted -> "已连接（" + ShizukuGate.serverSummary() + "），未授权"
            else -> "已授权（" + ShizukuGate.serverSummary() + "）"
        }
        findViewById<TextView>(R.id.statusShizuku).text = shizukuText

        // v1.6.0 外观刷新：状态胶囊、图标底色、就绪计数
        styleChip(R.id.btnOverlay, overlayOk, "已开启", "去开启")
        styleChip(R.id.btnShizuku, granted, "已授权", if (alive) "去授权" else "去连接")
        styleRow(R.id.wellOverlay, R.id.iconOverlay, overlayOk, R.drawable.ic_ui_overlay, R.drawable.ic_ui_overlay_ready)
        styleRow(R.id.wellShizuku, R.id.iconShizuku, granted, R.drawable.ic_ui_shizuku, R.drawable.ic_ui_shizuku_ready)
        val readyCount = (if (overlayOk) 1 else 0) + (if (granted) 1 else 0)
        chipReadyState = mapOf(R.id.btnOverlay to overlayOk, R.id.btnShizuku to granted)
        overallReadyState = readyCount == 2
        findViewById<TextView>(R.id.prepCount).text = "$readyCount / 2 已就绪"
        styleOverall(2 - readyCount, "已就绪 · 可显示悬浮球")
        applyAppearance()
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

