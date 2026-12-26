package io.github.plainfish.common

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.view.ViewOutlineProvider
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView

/**
 * v1.6.5 Soft-Glow frosted glass (BlurView-style backdrop blur · 通透柔光) appearance themes.
 * Stored in the same SharedPreferences as the fishing settings ("fishing_prefs"),
 * so MainActivity and the floating overlay service stay in sync.
 * Only affects looks; fishing / recognition logic does not read this.
 */
object UiTheme {
    const val JINGXUAN = "theme_jingxuan"
    const val LONG = "theme_long"
    const val DARK = "theme_dark"
    const val KEY_THEME = "ui_theme"
    val ALL = listOf(JINGXUAN, LONG, DARK)

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(FishingPrefs.NAME, Context.MODE_PRIVATE)

    /** Default: 青绿 · 镜玄 on the accessibility build, 粉紫 · 珑 on the Shizuku build. */
    fun defaultTheme(ctx: Context): String =
        if (ctx.packageName.endsWith(".shizuku")) LONG else JINGXUAN

    fun current(ctx: Context): String {
        val v = prefs(ctx).getString(KEY_THEME, null)
        return if (v != null && v in ALL) v else defaultTheme(ctx)
    }

    fun set(ctx: Context, theme: String) {
        if (theme in ALL) prefs(ctx).edit().putString(KEY_THEME, theme).apply()
    }

    fun prefsOf(ctx: Context): SharedPreferences = prefs(ctx)

    data class Palette(
        val id: String,
        val dark: Boolean,
        val bg: Int,
        val orb1: Int,
        val orb2: Int,
        val orb3: Int,
        val railTop: Int,
        val railBottom: Int,
        val railBorder: Int,
        val cardTop: Int,
        val cardBottom: Int,
        val cardRimTL: Int,
        val cardRimMid: Int,
        val cardRimBR: Int,
        val cardSheen: Int,
        val glow: Int,
        val tipsTop: Int,
        val tipsBottom: Int,
        val tipsRimTL: Int,
        val tipsRimBR: Int,
        val primary: Int,
        val primaryGlassTop: Int,
        val primaryGlassBottom: Int,
        val pressed: Int,
        val onPrimary: Int,
        val soft: Int,
        val softText: Int,
        val accent: Int,
        val accentSoft: Int,
        val text: Int,
        val text2: Int,
        val ready: Int,
        val readyBg: Int,
        val readyGlassTop: Int,
        val readyGlassBottom: Int,
        val pend: Int,
        val pendBg: Int,
        val pendGlassTop: Int,
        val pendGlassBottom: Int,
        val divider: Int,
        val inputBg: Int,
        val inputBorder: Int,
        val navActiveTop: Int,
        val navActiveBottom: Int,
        val navActiveRimTL: Int,
        val navActiveRimBR: Int,
        val navActiveText: Int,
        val heroScrim: Int,
        // overlay
        val ovFillTop: Int,
        val ovFillBottom: Int,
        val ovRimTL: Int,
        val ovRimMid: Int,
        val ovRimBR: Int,
        val ovGlow: Int,
        val ovText: Int,
        val ovStats: Int,
        val ovBtnTop: Int,
        val ovBtnBottom: Int,
        val ovBtnRimTL: Int,
        val ovBtnRimBR: Int,
        val ovBtnText: Int,
        val ballHaloOuter: Int,
        val ballHalo: Int,
        val ballRingTop: Int,
        val ballRingBottom: Int,
        val ballRingRimTL: Int,
        val ballRingRimBR: Int,
    )

    private fun c(s: String) = Color.parseColor(s)

    val jingxuan = Palette(
        id = JINGXUAN, dark = false,
        bg = c("#C8E4E0"), orb1 = c("#FF1A9A90"), orb2 = c("#FFD4A020"), orb3 = c("#FF3090D0"),
        railTop = c("#18FFFFFF"), railBottom = c("#0DFFFFFF"), railBorder = c("#80FFFFFF"),
        cardTop = c("#06FFFFFF"), cardBottom = c("#03FFFFFF"),
        cardRimTL = c("#FCFFFFFF"), cardRimMid = c("#66FFFFFF"), cardRimBR = c("#C4FFFFFF"),
        cardSheen = c("#1EFFFFFF"), glow = c("#00000000"),
        tipsTop = c("#08FFFFFF"), tipsBottom = c("#04FFFFFF"),
        tipsRimTL = c("#FAFFFFFF"), tipsRimBR = c("#B8FFFFFF"),
        primary = c("#4B7A7C"), primaryGlassTop = c("#994F8284"), primaryGlassBottom = c("#80396365"),
        pressed = c("#365B5D"), onPrimary = Color.WHITE,
        soft = c("#B8E2EFEF"), softText = c("#294F51"), accent = c("#B99E6B"), accentSoft = c("#CCF8F2E4"),
        text = c("#0C1F21"), text2 = c("#3A5557"),
        ready = c("#266B58"), readyBg = c("#99E0F2EB"),
        readyGlassTop = c("#2EDDF3EB"), readyGlassBottom = c("#1CCBEAD8"),
        pend = c("#986532"), pendBg = c("#99F8EFE3"),
        pendGlassTop = c("#2EFAF0E2"), pendGlassBottom = c("#1CF2E2CC"),
        divider = c("#404B7A7C"), inputBg = c("#14FFFFFF"), inputBorder = c("#CCFFFFFF"),
        navActiveTop = c("#30FFFFFF"), navActiveBottom = c("#1CEBF5F4"),
        navActiveRimTL = c("#FFFFFFFF"), navActiveRimBR = c("#B04B7A7C"), navActiveText = c("#294F51"),
        heroScrim = c("#EAF2F1"),
        ovFillTop = c("#16FFFFFF"), ovFillBottom = c("#0AFFFFFF"),
        ovRimTL = c("#FCFFFFFF"), ovRimMid = c("#70FFFFFF"), ovRimBR = c("#C0FFFFFF"), ovGlow = c("#00000000"),
        ovText = c("#192B2D"), ovStats = c("#31595B"),
        ovBtnTop = c("#26FFFFFF"), ovBtnBottom = c("#14FFFFFF"),
        ovBtnRimTL = c("#FAFFFFFF"), ovBtnRimBR = c("#B0FFFFFF"), ovBtnText = c("#294F51"),
        ballHaloOuter = c("#284B7A7C"), ballHalo = c("#1AFFFFFF"),
        ballRingTop = c("#1FFFFFFF"), ballRingBottom = c("#14E4F0EF"),
        ballRingRimTL = c("#FFFFFFFF"), ballRingRimBR = c("#B84B7A7C"),
    )

    val long = Palette(
        id = LONG, dark = false,
        bg = c("#EBD6E8"), orb1 = c("#FFA04080"), orb2 = c("#FFE060A0"), orb3 = c("#FFA060F0"),
        railTop = c("#18FFFFFF"), railBottom = c("#0DFFFFFF"), railBorder = c("#80FFFFFF"),
        cardTop = c("#06FFFFFF"), cardBottom = c("#03FFFFFF"),
        cardRimTL = c("#FCFFFFFF"), cardRimMid = c("#66FFFFFF"), cardRimBR = c("#C4FFFFFF"),
        cardSheen = c("#1EFFFFFF"), glow = c("#00000000"),
        tipsTop = c("#08FFFFFF"), tipsBottom = c("#04FFFFFF"),
        tipsRimTL = c("#FAFFFFFF"), tipsRimBR = c("#B8FFFFFF"),
        primary = c("#8E6385"), primaryGlassTop = c("#99866A8E"), primaryGlassBottom = c("#80764E6E"),
        pressed = c("#6E4866"), onPrimary = Color.WHITE,
        soft = c("#B8F0E4EE"), softText = c("#5F3B58"), accent = c("#C4849A"), accentSoft = c("#CCFAF0F4"),
        text = c("#1A0F18"), text2 = c("#4E3C4C"),
        ready = c("#376B59"), readyBg = c("#99E2F2EC"),
        readyGlassTop = c("#2EDFF3EB"), readyGlassBottom = c("#1CCCE9DC"),
        pend = c("#9E5E68"), pendBg = c("#99F8EAEE"),
        pendGlassTop = c("#2EFAECF0"), pendGlassBottom = c("#1CF2DCE2"),
        divider = c("#3D8E6385"), inputBg = c("#14FFFFFF"), inputBorder = c("#CCFFFFFF"),
        navActiveTop = c("#40FFFFFF"), navActiveBottom = c("#1CF5EBF4"),
        navActiveRimTL = c("#FFFFFFFF"), navActiveRimBR = c("#A68E6385"), navActiveText = c("#5F3B58"),
        heroScrim = c("#F4EDF5"),
        ovFillTop = c("#16FFFFFF"), ovFillBottom = c("#0AFFFFFF"),
        ovRimTL = c("#FCFFFFFF"), ovRimMid = c("#70FFFFFF"), ovRimBR = c("#C0FFFFFF"), ovGlow = c("#00000000"),
        ovText = c("#2A1D29"), ovStats = c("#6B4564"),
        ovBtnTop = c("#26FFFFFF"), ovBtnBottom = c("#14FFFFFF"),
        ovBtnRimTL = c("#FAFFFFFF"), ovBtnRimBR = c("#B0FFFFFF"), ovBtnText = c("#5F3B58"),
        ballHaloOuter = c("#288E6385"), ballHalo = c("#1AFFFFFF"),
        ballRingTop = c("#1FFFFFFF"), ballRingBottom = c("#14F2E4F0"),
        ballRingRimTL = c("#FFFFFFFF"), ballRingRimBR = c("#B88E6385"),
    )

    val dark = Palette(
        id = DARK, dark = true,
        bg = c("#050810"), orb1 = c("#FF3B82F6"), orb2 = c("#E038BDF8"), orb3 = c("#D06366F1"),
        railTop = c("#22000000"), railBottom = c("#14000000"), railBorder = c("#2EFFFFFF"),
        cardTop = c("#22000000"), cardBottom = c("#14000000"),
        cardRimTL = c("#85FFFFFF"), cardRimMid = c("#22FFFFFF"), cardRimBR = c("#4593C5FD"),
        cardSheen = c("#18FFFFFF"), glow = c("#00000000"),
        tipsTop = c("#22000000"), tipsBottom = c("#14000000"),
        tipsRimTL = c("#8CB8DCFF"), tipsRimBR = c("#4A93C5FD"),
        primary = c("#3B78D8"), primaryGlassTop = c("#994585E6"), primaryGlassBottom = c("#80275BB5"),
        pressed = c("#2756A3"), onPrimary = Color.WHITE,
        soft = c("#8024314A"), softText = c("#CFE0FA"), accent = c("#72B4FF"), accentSoft = c("#661E345A"),
        text = c("#FFFFFF"), text2 = c("#C5D0E6"),
        ready = c("#6EE7B7"), readyBg = c("#4D10B981"),
        readyGlassTop = c("#5510B981"), readyGlassBottom = c("#40059669"),
        pend = c("#FCD38D"), pendBg = c("#4DD97706"),
        pendGlassTop = c("#55D97706"), pendGlassBottom = c("#40B45309"),
        divider = c("#2BFFFFFF"), inputBg = c("#22000000"), inputBorder = c("#5593C5FD"),
        navActiveTop = c("#553B82F6"), navActiveBottom = c("#332563EB"),
        navActiveRimTL = c("#A6B8DCFF"), navActiveRimBR = c("#5260A5FA"), navActiveText = c("#EAF3FF"),
        heroScrim = c("#0E1422"),
        ovFillTop = c("#2E0E1524"), ovFillBottom = c("#1E090E1A"),
        ovRimTL = c("#8CFFFFFF"), ovRimMid = c("#26FFFFFF"), ovRimBR = c("#5293C5FD"), ovGlow = c("#00000000"),
        ovText = c("#F2F6FC"), ovStats = c("#93C5FD"),
        ovBtnTop = c("#402A364F"), ovBtnBottom = c("#2E1F293D"),
        ovBtnRimTL = c("#75FFFFFF"), ovBtnRimBR = c("#3D93C5FD"), ovBtnText = c("#E4EEFC"),
        ballHaloOuter = c("#3060A5FA"), ballHalo = c("#55FFFFFF"),
        ballRingTop = c("#5523304A"), ballRingBottom = c("#40151D2E"),
        ballRingRimTL = c("#B8FFFFFF"), ballRingRimBR = c("#7060A5FA"),
    )

    fun palette(id: String): Palette = when (id) {
        LONG -> long
        DARK -> dark
        else -> jingxuan
    }

    fun paletteOf(ctx: Context) = palette(current(ctx))

    // ---------------------------------------------------------------- glass drawables

    private fun softGlassOf(d: android.graphics.drawable.Drawable?): SoftGlassDrawable? {
        when (d) {
            is SoftGlassDrawable -> return d
            is RippleDrawable -> {
                // Only probe layer 0 (content). Mask layers throw / mutate SoftGlass badly.
                return try {
                    if (d.numberOfLayers > 0) softGlassOf(d.getDrawable(0)) else null
                } catch (_: Throwable) {
                    null
                }
            }
            is LayerDrawable -> {
                for (i in 0 until d.numberOfLayers) {
                    try {
                        softGlassOf(d.getDrawable(i))?.let { return it }
                    } catch (_: Throwable) {
                    }
                }
            }
        }
        return null
    }

    private fun dp(ctx: Context, v: Float) = v * ctx.resources.displayMetrics.density
    private fun px(ctx: Context, v: Float) = (dp(ctx, v) + 0.5f).toInt()

    private fun shape(ctx: Context, fill: Int, radiusDp: Float, stroke: Int? = null, strokeDp: Float = 1f) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = dp(ctx, radiusDp)
            if (stroke != null) setStroke(px(ctx, strokeDp).coerceAtLeast(1), stroke)
        }

    private fun oval(fill: Int, stroke: Int? = null, strokePx: Int = 1) =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (stroke != null) setStroke(strokePx.coerceAtLeast(1), stroke)
        }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

    private fun lighten(color: Int, towardWhite: Float): Int {
        fun ch(shift: Int): Int {
            val v = (color shr shift) and 0xFF
            return (v + ((255 - v) * towardWhite)).toInt().coerceIn(0, 255)
        }
        return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** v1.6.13 simple Mica: translucent tinted fill, no backdrop bitmap. */
    fun glassCard(ctx: Context, p: Palette, tips: Boolean = false): SoftGlassDrawable {
        val fillTop: Int
        val fillBottom: Int
        if (p.dark) {
            fillTop = withAlpha(c("#1C2433"), 0xC2)
            fillBottom = withAlpha(c("#141A26"), 0xB0)
        } else {
            fillTop = withAlpha(lighten(p.bg, 0.78f), 0xB8)
            fillBottom = withAlpha(lighten(p.bg, 0.62f), 0xA8)
        }
        return SoftGlassDrawable(
            ctx = ctx,
            fillTop = fillTop,
            fillBottom = fillBottom,
            rimTopLeft = if (tips) p.tipsRimTL else p.cardRimTL,
            rimMid = p.cardRimMid,
            rimBottomRight = if (tips) p.tipsRimBR else p.cardRimBR,
            sheenTop = p.cardSheen,
            glowColor = Color.TRANSPARENT,
            radiusDp = 22f,
            strokeDp = 1.25f,
            glowPadDp = 0f,
            luminosityColor = Color.TRANSPARENT,
            acrylicNoiseAlpha = 0,
        )
    }

    /** Global Soft-Glow Glass pill (badges, status pills, action buttons, nav pills). */
    fun glassPill(
        ctx: Context,
        fillTop: Int,
        fillBottom: Int,
        rimTL: Int,
        rimMid: Int,
        rimBR: Int,
        sheen: Int,
        radiusDp: Float = 999f,
        strokeDp: Float = 1.05f,
        glowColor: Int = Color.TRANSPARENT,
        glowPadDp: Float = 0f,
    ): Drawable = SoftGlassDrawable(
        ctx = ctx,
        fillTop = fillTop,
        fillBottom = fillBottom,
        rimTopLeft = rimTL,
        rimMid = rimMid,
        rimBottomRight = rimBR,
        sheenTop = sheen,
        glowColor = glowColor,
        radiusDp = radiusDp,
        strokeDp = strokeDp,
        glowPadDp = glowPadDp,
    )

    /** Translucent frosted primary glass button (e.g. 去开启, 启动悬浮球, 开始). */
    fun glassPrimaryButton(ctx: Context, p: Palette, radiusDp: Float = 999f): Drawable {
        val rimTL = if (p.dark) c("#CCFFFFFF") else c("#E0FFFFFF")
        val rimMid = if (p.dark) c("#4593C5FD") else c("#55FFFFFF")
        val rimBR = if (p.dark) c("#7893C5FD") else c("#99FFFFFF")
        val sheen = if (p.dark) c("#3BFFFFFF") else c("#4DFFFFFF")
        val glass = glassPill(
            ctx, p.primaryGlassTop, p.primaryGlassBottom,
            rimTL, rimMid, rimBR, sheen, radiusDp = radiusDp, strokeDp = 1.1f,
        )
        return ripple(ctx, glass, radiusDp, 0x45FFFFFF)
    }

    /** Translucent frosted ready glass pill (e.g. 已开启). */
    fun glassReadyButton(ctx: Context, p: Palette, radiusDp: Float = 999f): Drawable {
        val rimTL = if (p.dark) c("#996EE7B7") else c("#F0FFFFFF")
        val rimMid = if (p.dark) c("#2E34D399") else c("#55FFFFFF")
        val rimBR = if (p.dark) c("#5C6EE7B7") else c("#903E7C6B")
        val sheen = if (p.dark) c("#24FFFFFF") else c("#55FFFFFF")
        val glass = glassPill(
            ctx,
            if (p.dark) c("#B810B981") else c("#C8E5F6EF"),
            if (p.dark) c("#A0059669") else c("#B4D7EFE4"),
            rimTL, rimMid, rimBR, sheen, radiusDp = radiusDp, strokeDp = 1.05f,
        )
        return ripple(ctx, glass, radiusDp, (p.ready and 0x00FFFFFF) or 0x33000000)
    }

    /** Translucent frosted secondary/outline glass button (e.g. 停止录屏, 打开 Shizuku). */
    fun glassSoftButton(ctx: Context, p: Palette, radiusDp: Float = 14f): Drawable {
        // v1.6.6: was #B8FFFFFF/#8CEAF2F2 — an opaque white pill. Thin tint now.
        val top = if (p.dark) c("#C224314A") else c("#C8FFFFFF")
        val bot = if (p.dark) c("#B01A2438") else c("#B4FFFFFF")
        val rimTL = if (p.dark) c("#7A93C5FD") else c("#F0FFFFFF")
        val rimMid = if (p.dark) c("#24FFFFFF") else c("#50FFFFFF")
        val rimBR = if (p.dark) c("#4593C5FD") else c("#90FFFFFF")
        val sheen = if (p.dark) c("#10FFFFFF") else c("#14FFFFFF")
        val glass = glassPill(ctx, top, bot, rimTL, rimMid, rimBR, sheen, radiusDp = radiusDp, strokeDp = 1.05f)
        return ripple(ctx, glass, radiusDp, (p.primary and 0x00FFFFFF) or 0x2B000000)
    }

    /** Frosted glass version badge (v1.6.3 · 无障碍版 / Shizuku 版). */
    fun glassVersionBadge(ctx: Context, p: Palette): Drawable =
        if (p.dark) {
            glassPill(
                ctx, c("#332563EB"), c("#221D4ED8"),
                c("#9993C5FD"), c("#2BFFFFFF"), c("#5C93C5FD"),
                c("#18FFFFFF"), radiusDp = 999f, strokeDp = 1.05f,
            )
        } else {
            val softTint = (p.accentSoft and 0x00FFFFFF) or 0x40000000
            val softBot = (p.accentSoft and 0x00FFFFFF) or 0x28000000
            glassPill(
                ctx, softTint, softBot,
                c("#FAFFFFFF"), c("#70FFFFFF"), (p.accent and 0x00FFFFFF) or 0x80000000.toInt(),
                c("#55FFFFFF"), radiusDp = 999f, strokeDp = 1.05f,
            )
        }

    /** Frosted glass status pill (还差 2 项权限 / 全部就绪). */
    fun glassStatusPill(ctx: Context, p: Palette, ready: Boolean): Drawable {
        val top = if (ready) {
            if (p.dark) c("#B810B981") else c("#D6E5F6EF")
        } else {
            if (p.dark) c("#B8D97706") else c("#D6FBF1E4")
        }
        val bot = if (ready) {
            if (p.dark) c("#A0059669") else c("#C4D7EFE4")
        } else {
            if (p.dark) c("#A0B45309") else c("#C4F6E6D2")
        }
        val col = if (ready) p.ready else p.pend
        val rimTL = if (p.dark) ((col and 0x00FFFFFF) or 0x99000000.toInt()) else c("#F5FFFFFF")
        val rimMid = if (p.dark) c("#26FFFFFF") else c("#60FFFFFF")
        val rimBR = (col and 0x00FFFFFF) or (if (p.dark) 0x55000000 else 0x66000000)
        val sheen = if (p.dark) c("#24FFFFFF") else c("#55FFFFFF")
        return glassPill(ctx, top, bot, rimTL, rimMid, rimBR, sheen, radiusDp = 999f, strokeDp = 1.05f)
    }

    /** Luminous specular glass frame overlaid on the hero banner. */
    fun glassHeroFrame(ctx: Context, p: Palette): Drawable =
        SoftGlassDrawable(
            ctx = ctx,
            fillTop = Color.TRANSPARENT,
            fillBottom = Color.TRANSPARENT,
            rimTopLeft = if (p.dark) c("#8CFFFFFF") else c("#FAFFFFFF"),
            rimMid = if (p.dark) c("#24FFFFFF") else c("#60FFFFFF"),
            rimBottomRight = if (p.dark) c("#4D93C5FD") else c("#B8FFFFFF"),
            sheenTop = if (p.dark) c("#1AFFFFFF") else c("#38FFFFFF"),
            radiusDp = 22f,
            strokeDp = 1.15f,
        )

    fun ripple(ctx: Context, content: Drawable, maskRadiusDp: Float, rippleColor: Int): Drawable {
        // SoftGlassDrawable has no ConstantState — wrapping it in RippleDrawable makes
        // MaterialButton.setBackground mutate() throw and leaves opaque defaults.
        if (content is SoftGlassDrawable) return content
        val mask = shape(ctx, Color.WHITE, maskRadiusDp)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    /** v1.6.9 Two-layer Thin Acrylic base (Window.setBackgroundBlurRadius + low tint + grain) + Glass top layer. */
    fun overlayPanel(ctx: Context, p: Palette): SoftGlassDrawable =
        SoftGlassDrawable(
            ctx = ctx,
            fillTop = if (p.dark) withAlpha(c("#1C2433"), 0xD6) else withAlpha(lighten(p.bg, 0.82f), 0xD1),
            fillBottom = if (p.dark) withAlpha(c("#141A26"), 0xC7) else withAlpha(lighten(p.bg, 0.68f), 0xC2),
            rimTopLeft = p.ovRimTL,
            rimMid = p.ovRimMid,
            rimBottomRight = p.ovRimBR,
            sheenTop = if (p.dark) c("#1CFFFFFF") else c("#26FFFFFF"),
            glowColor = Color.TRANSPARENT,
            radiusDp = 22f,
            strokeDp = 1.30f,
            glowPadDp = 0f,
            luminosityColor = Color.TRANSPARENT,
            acrylicNoiseAlpha = 0,
        )

    fun ballRing(ctx: Context, p: Palette): Drawable {
        val layers = arrayOf<Drawable>(
            oval(p.ballHaloOuter),
            oval(p.ballHalo),
            SoftGlassDrawable(
                ctx = ctx,
                fillTop = p.ballRingTop,
                fillBottom = p.ballRingBottom,
                rimTopLeft = p.ballRingRimTL,
                rimMid = if (p.dark) c("#38FFFFFF") else c("#80FFFFFF"),
                rimBottomRight = p.ballRingRimBR,
                sheenTop = if (p.dark) c("#14FFFFFF") else c("#1AFFFFFF"),
                radiusDp = 999f,
                strokeDp = 1.25f,
                isOval = true,
            ),
        )
        return LayerDrawable(layers).apply {
            setLayerInset(1, px(ctx, 1f), px(ctx, 1f), px(ctx, 1f), px(ctx, 1f))
            setLayerInset(2, px(ctx, 2f), px(ctx, 2f), px(ctx, 2f), px(ctx, 2f))
        }
    }

    fun heroScrim(p: Palette): Drawable {
        val s = p.heroScrim
        val a = { alpha: Int -> (s and 0x00FFFFFF) or (alpha shl 24) }
        // v1.6.6: the hero is artwork, not a frosted panel. Only a soft legibility gradient
        // behind the title: light themes need very little, dark theme needs a darker veil
        // because its title is white and the banner's left side is pale.
        val stops = if (p.dark) intArrayOf(a(0xB8), a(0x80), a(0x00)) else intArrayOf(a(0x40), a(0x1C), a(0x00))
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            stops,
        ).apply { gradientType = GradientDrawable.LINEAR_GRADIENT }
    }

    // ---------------------------------------------------------------- main screen

    private fun id(ctx: Context, name: String) = ctx.resources.getIdentifier(name, "id", ctx.packageName)
    private fun drawableId(ctx: Context, name: String) = ctx.resources.getIdentifier(name, "drawable", ctx.packageName)

    private const val TAG_TEXT = 0x7f0e1621

    /**
     * Apply the current theme globally to the main screen. Safe to call repeatedly.
     * Uses explicit XML android:tag roles ("glass_card", "glass_tips", etc.) instead of
     * fragile Drawable.ConstantState reference equality so dark/light cards never break.
     */
    fun applyMain(activity: Activity, chipReady: Map<Int, Boolean>, overallReady: Boolean?) {
        val ctx: Context = activity
        val p = paletteOf(ctx)
        val root = activity.findViewById<View>(android.R.id.content) ?: return

        activity.window.navigationBarColor = p.bg
        activity.window.statusBarColor = Color.TRANSPARENT
        // v1.6.12: do not blur the activity window; the fixed wallpaper stays crisp.
        androidx.core.view.WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !p.dark
            isAppearanceLightNavigationBars = !p.dark
        }

        // Original colour roles from the XML (variant defaults), used to recolour text.
        val origText = HashSet<Int>()
        val origText2 = HashSet<Int>()
        val origSoft = HashSet<Int>()
        fun col(n: String): Int? {
            val i = ctx.resources.getIdentifier(n, "color", ctx.packageName)
            return if (i != 0) ctx.getColor(i) else null
        }
        col("ui_text")?.let { origText.add(it) }
        col("ui_text2")?.let { origText2.add(it) }
        col("ui_softtext")?.let { origSoft.add(it) }

        fun walk(v: View) {
            when (v.tag as? String) {
                "glass_card" -> {
                    val d = glassCard(ctx, p, tips = false)
                    v.background = d
                    v.elevation = 0f
                    v.stateListAnimator = null
                    SoftGlassBlur.bind(v, d, root, radiusDp = 10f)
                }
                "glass_tips" -> {
                    val d = glassCard(ctx, p, tips = true)
                    v.background = d
                    v.elevation = 0f
                    v.stateListAnimator = null
                    SoftGlassBlur.bind(v, d, root, radiusDp = 10f)
                }
                "glass_divider" -> v.setBackgroundColor(p.divider)
                "glass_mark" -> v.background = shape(ctx, p.accent, 2f)
                "glass_step" -> v.background = SoftGlassDrawable(
                    ctx = ctx,
                    fillTop = p.primaryGlassTop,
                    fillBottom = p.primaryGlassBottom,
                    rimTopLeft = c("#CCFFFFFF"),
                    rimMid = c("#40FFFFFF"),
                    rimBottomRight = c("#70FFFFFF"),
                    sheenTop = c("#40FFFFFF"),
                    radiusDp = 999f,
                    strokeDp = 0.9f,
                    isOval = true,
                )
                "glass_input" -> {
                    val d = SoftGlassDrawable(
                        ctx = ctx,
                        fillTop = if (p.dark) withAlpha(c("#243044"), 0xCC) else withAlpha(c("#FFFFFF"), 0xD6),
                        fillBottom = if (p.dark) withAlpha(c("#1A2436"), 0xBE) else withAlpha(lighten(p.bg, 0.85f), 0xC4),
                        rimTopLeft = p.inputBorder,
                        rimMid = if (p.dark) c("#24FFFFFF") else c("#60FFFFFF"),
                        rimBottomRight = p.inputBorder,
                        sheenTop = if (p.dark) c("#14FFFFFF") else c("#38FFFFFF"),
                        radiusDp = 14f,
                        strokeDp = 1.05f,
                    )
                    v.background = d
                    SoftGlassBlur.bind(v, d, root, radiusDp = 10f)
                }
                "glass_badge" -> {
                    val d = glassVersionBadge(ctx, p)
                    v.background = d
                    softGlassOf(d)?.let { SoftGlassBlur.bind(v, it, root, radiusDp = 10f) }
                }
                "glass_hero_border" -> v.background = glassHeroFrame(ctx, p)
            }
            if (v is TextView && v !is Button) {
                var orig = v.getTag(TAG_TEXT) as? Int
                if (orig == null) {
                    orig = v.currentTextColor
                    v.setTag(TAG_TEXT, orig)
                }
                when (orig) {
                    in origText -> v.setTextColor(p.text)
                    in origText2 -> v.setTextColor(p.text2)
                    in origSoft -> v.setTextColor(p.softText)
                }
                if (v is EditText) {
                    v.setTextColor(p.text)
                    v.setHintTextColor(p.text2)
                }
            }
            if (v is Switch) {
                v.setTextColor(p.text)
                val on = if (p.dark) p.accent else p.primary
                v.thumbTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(on, c("#FFF7F7F7")),
                )
                v.trackTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf((on and 0x00FFFFFF) or 0x80000000.toInt(), c("#55909A9A")),
                )
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)

        // Gaussian-blurred ambient backdrop so translucent glass reads as frosted, not plastic
        val density = ctx.resources.displayMetrics.density
        fun heroWallpaper(): Bitmap? {
            val name = when (p.id) {
                LONG -> "bg_hero_long"
                JINGXUAN -> "bg_hero_jingxuan"
                else -> "bg_hero_banner"
            }
            val rid = drawableId(ctx, name).takeIf { it != 0 }
                ?: drawableId(ctx, "bg_hero_banner").takeIf { it != 0 }
                ?: drawableId(ctx, "bg_hero_jingxuan")
            if (rid == 0) return null
            return try {
                val opts = android.graphics.BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inSampleSize = 1
                    inScaled = false
                }
                // Decode from resource — works for bitmap drawables; vector falls back null.
                android.graphics.BitmapFactory.decodeResource(ctx.resources, rid, opts)
            } catch (_: Throwable) {
                null
            }
        }
        val wall = heroWallpaper()
        val backdrop = AmbientGlassBackdrop(p.bg, p.orb1, p.orb2, p.orb3, blurRadiusDp = 0f).also {
            it.setDensity(density)
            it.wallpaper = wall
        }
        root.background = backdrop
        // v1.6.13: no pre-rendered backdrop bitmap for main-screen glass.
        activity.findViewById<View>(id(ctx, "mainScroll"))?.background =
            AmbientGlassBackdrop(p.bg, p.orb1, p.orb2, p.orb3, blurRadiusDp = 0f).also {
                it.setDensity(density)
                it.wallpaper = wall
            }
        activity.findViewById<View>(id(ctx, "tabletRoot"))?.setBackgroundColor(Color.TRANSPARENT)
        activity.findViewById<View>(id(ctx, "navRail"))?.let { rail ->
            val railGlass = SoftGlassDrawable(
                ctx = ctx,
                fillTop = if (p.dark) withAlpha(c("#1C2433"), 0xC2) else withAlpha(lighten(p.bg, 0.78f), 0xB8),
                fillBottom = if (p.dark) withAlpha(c("#141A26"), 0xB0) else withAlpha(lighten(p.bg, 0.62f), 0xA8),
                rimTopLeft = p.railBorder,
                rimMid = if (p.dark) c("#18FFFFFF") else c("#40FFFFFF"),
                rimBottomRight = p.railBorder,
                sheenTop = if (p.dark) c("#14FFFFFF") else c("#22FFFFFF"),
                radiusDp = 0f,
                strokeDp = 0f,
            )
            rail.background = railGlass
            SoftGlassBlur.bind(rail, railGlass, root, radiusDp = 12f)
        }

        // v1.6.5: bind frosted blur on tinted buttons / pills after their backgrounds are set below

        // Hero
        val hero = activity.findViewById<ImageView>(id(ctx, "heroImage"))
        if (hero != null) {
            val name = when (p.id) {
                JINGXUAN -> "bg_hero_jingxuan"
                LONG -> "bg_hero_long"
                else -> "bg_hero_banner"
            }
            val d = drawableId(ctx, name)
            if (d != 0) hero.setImageResource(d)
        }
        activity.findViewById<View>(id(ctx, "heroScrim"))?.background = heroScrim(p)
        activity.findViewById<TextView>(id(ctx, "heroTitle"))?.setTextColor(p.text)
        for (n in listOf("versionPill", "railVersionPill")) {
            activity.findViewById<TextView>(id(ctx, n))?.apply {
                setTextColor(if (p.dark) c("#D6E8FF") else p.text)
                background = glassVersionBadge(ctx, p)
            }
        }
        activity.findViewById<TextView>(id(ctx, "railTitle"))?.setTextColor(p.text)
        activity.findViewById<TextView>(id(ctx, "railFooter"))?.setTextColor(p.text2)

        // Global Soft-Glow Glass Buttons
        fun btn(name: String): Button? = activity.findViewById(id(ctx, name))
        btn("btnStopCapture")?.apply {
            backgroundTintList = null
            background = glassSoftButton(ctx, p, 14f)
            setTextColor(if (p.dark) p.accent else p.primary)
            for (d in compoundDrawablesRelative) d?.mutate()?.setTint(if (p.dark) p.accent else p.primary)
        }
        btn("btnOpenShizuku")?.apply {
            backgroundTintList = null
            background = glassSoftButton(ctx, p, 14f)
            setTextColor(if (p.dark) p.softText else p.primary)
            for (d in compoundDrawablesRelative) d?.mutate()?.setTint(if (p.dark) p.softText else p.primary)
        }
        btn("btnStartSvc")?.apply {
            backgroundTintList = null
            background = glassPrimaryButton(ctx, p, 16f)
            setTextColor(Color.WHITE)
        }
        for ((bid, ready) in chipReady) {
            activity.findViewById<Button>(bid)?.apply {
                backgroundTintList = null
                background = if (ready) glassReadyButton(ctx, p, 999f) else glassPrimaryButton(ctx, p, 999f)
                setTextColor(if (ready) p.ready else Color.WHITE)
            }
        }

        // Overall status glass pill
        if (overallReady != null) {
            val ok = overallReady
            activity.findViewById<TextView>(id(ctx, "statusOverall"))?.setTextColor(if (ok) p.ready else p.pend)
            activity.findViewById<View>(id(ctx, "pillOverall"))?.background = glassStatusPill(ctx, p, ok)
            activity.findViewById<View>(id(ctx, "dotOverall"))?.background = oval(if (ok) p.ready else p.pend)
        }

        // Overall status glass pill
        // (pill already set above)

        // v1.6.5 bind all SoftGlass drawables under root (cards, badges, buttons, rail)
        fun bindTree(v: View) {
            val tag = v.tag as? String
            // Rim-only hero frame must not frost the banner artwork into fog.
            if (tag != "glass_hero_border") {
                softGlassOf(v.background)?.let { SoftGlassBlur.bind(v, it, root, radiusDp = 10f) }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) bindTree(v.getChildAt(i))
        }
        bindTree(root)
        softGlassOf(activity.findViewById<View>(id(ctx, "pillOverall"))?.background)
            ?.let { d ->
                activity.findViewById<View>(id(ctx, "pillOverall"))?.let { SoftGlassBlur.bind(it, d, root, radiusDp = 18f) }
            }

        applyThemeOptions(activity, p)
        // Re-bind theme option pills after they get glass backgrounds
        bindTree(root)
    }

    private val themeKeys = listOf(JINGXUAN to "jingxuan", LONG to "long", DARK to "dark")

    fun applyThemeOptions(activity: Activity, p: Palette) {
        val ctx: Context = activity
        val cur = current(ctx)
        for ((tid, key) in themeKeys) {
            val opt = activity.findViewById<View>(id(ctx, "themeOpt_$key")) ?: continue
            val sel = tid == cur
            opt.background = if (sel) {
                glassPill(
                    ctx,
                    if (p.dark) c("#CC2A3E63") else c("#E6FFFFFF"),
                    if (p.dark) c("#B8223454") else withAlpha(lighten(p.bg, 0.70f), 0xD0),
                    p.navActiveRimTL,
                    if (p.dark) c("#3860A5FA") else c("#80FFFFFF"),
                    p.navActiveRimBR,
                    if (p.dark) c("#28FFFFFF") else c("#5CFFFFFF"),
                    radiusDp = 16f, strokeDp = 1.4f,
                )
            } else {
                glassPill(
                    ctx,
                    if (p.dark) c("#B81C2638") else c("#B8FFFFFF"),
                    if (p.dark) c("#A8141C2C") else c("#A0FFFFFF"),
                    if (p.dark) c("#4DFFFFFF") else c("#CCFFFFFF"),
                    if (p.dark) c("#18FFFFFF") else c("#40FFFFFF"),
                    if (p.dark) c("#2E93C5FD") else c("#88FFFFFF"),
                    if (p.dark) c("#14FFFFFF") else c("#38FFFFFF"),
                    radiusDp = 16f, strokeDp = 1.0f,
                )
            }
            activity.findViewById<TextView>(id(ctx, "themeName_$key"))?.setTextColor(
                if (sel) (if (p.dark) p.navActiveText else p.primary) else p.text,
            )
            activity.findViewById<TextView>(id(ctx, "themeDesc_$key"))?.setTextColor(p.text2)
            activity.findViewById<TextView>(id(ctx, "themeCheck_$key"))?.apply {
                visibility = if (sel) View.VISIBLE else View.INVISIBLE
                background = oval(if (p.dark) p.accent else p.primary)
                setTextColor(if (p.dark) c("#0A0E17") else Color.WHITE)
            }
        }
    }

    /** Wire the four theme option views (present in phone settings and tablet appearance section). */
    fun bindThemeOptions(activity: Activity, onChanged: () -> Unit) {
        val ctx: Context = activity
        for ((tid, key) in themeKeys) {
            activity.findViewById<View>(id(ctx, "themeOpt_$key"))?.setOnClickListener {
                if (current(ctx) != tid) {
                    set(ctx, tid)
                    onChanged()
                }
            }
        }
    }

    /** Tablet rail: highlight the active nav item with a luminous frosted glass pill. */
    fun styleNav(activity: Activity, active: String) {
        val ctx: Context = activity
        val p = paletteOf(ctx)
        for (key in listOf("prep", "settings", "appearance", "guide")) {
            val item = activity.findViewById<View>(id(ctx, "nav_$key")) ?: continue
            val on = key == active
            item.background = if (on) {
                glassPill(
                    ctx,
                    p.navActiveTop, p.navActiveBottom,
                    p.navActiveRimTL,
                    if (p.dark) c("#3360A5FA") else c("#75FFFFFF"),
                    p.navActiveRimBR,
                    if (p.dark) c("#28FFFFFF") else c("#60FFFFFF"),
                    radiusDp = 16f, strokeDp = 1.15f,
                )
            } else {
                shape(ctx, Color.TRANSPARENT, 16f)
            }
            val col = if (on) p.navActiveText else p.text2
            activity.findViewById<TextView>(id(ctx, "navText_$key"))?.setTextColor(col)
            activity.findViewById<ImageView>(id(ctx, "navIcon_$key"))?.setColorFilter(col)
        }
    }

    /** Style the round icon wells as frosted glass wells and tint their icons for the current theme. */
    fun styleWell(activity: Activity, wellId: Int, iconId: Int, ready: Boolean) {
        val p = paletteOf(activity)
        val fillTop = if (ready) p.readyGlassTop else if (p.dark) c("#85273552") else c("#40E6F0F0")
        val fillBot = if (ready) p.readyGlassBottom else if (p.dark) c("#601C273D") else c("#28D9E8E8")
        val rimTL = if (p.dark) c("#70FFFFFF") else c("#FAFFFFFF")
        val rimBR = if (ready) ((p.ready and 0x00FFFFFF) or 0x66000000) else if (p.dark) c("#4093C5FD") else c("#88FFFFFF")
        activity.findViewById<View>(wellId)?.background = SoftGlassDrawable(
            ctx = activity,
            fillTop = fillTop,
            fillBottom = fillBot,
            rimTopLeft = rimTL,
            rimMid = if (p.dark) c("#20FFFFFF") else c("#55FFFFFF"),
            rimBottomRight = rimBR,
            sheenTop = if (p.dark) c("#24FFFFFF") else c("#55FFFFFF"),
            radiusDp = 999f,
            strokeDp = 1.0f,
            isOval = true,
        )
        activity.findViewById<ImageView>(iconId)?.setColorFilter(if (ready) p.ready else p.softText)
    }

    // ---------------------------------------------------------------- overlay

    /** Style the floating ball + expanded soft-glow glass menu to the current theme. */
    fun applyOverlay(root: View) {
        val ctx = root.context
        val p = paletteOf(ctx)
        fun v(name: String): View? {
            val i = id(ctx, name)
            return if (i != 0) root.findViewById(i) else null
        }
        val panel = overlayPanel(ctx, p)
        v("expandedBar")?.let { bar ->
            bar.background = panel
            bar.elevation = 0f
            val radius = 22f * ctx.resources.displayMetrics.density
            bar.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
            bar.clipToOutline = true
            // v1.6.15: expanded panel is simple Mica; no system window blur.
            SoftGlassBlur.unbind(bar)
        }
        val ovalClip = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        v("collapsedPill")?.apply {
            // v2.0.0: icon is full-bleed and fills the circle. Do not put a white ring
            // behind it; draw only a thin stroke on the same circular edge.
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            val stroke = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke((1.2f * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1), if (p.dark) c("#99FFFFFF") else c("#CCFFFFFF"))
            }
            foreground = stroke
            elevation = 0f
            outlineProvider = ovalClip
            clipToOutline = true
            (this as? ViewGroup)?.clipChildren = true
            setPadding(0, 0, 0, 0)
        }
        (v("ballIcon") as? ImageView)?.apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = ovalClip
            clipToOutline = true
        }
        (v("overlayStatus") as? TextView)?.apply {
            setTextColor(p.ovText)
            // v1.6.7: halo keeps labels readable over busy game art without an opaque fill.
            setShadowLayer(5.5f * resources.displayMetrics.density, 0f, 0f, if (p.dark) 0xE6000000.toInt() else 0xFFFFFFFF.toInt())
            paint.isFakeBoldText = true
        }
        (v("overlayStats") as? TextView)?.apply {
            setTextColor(if (p.dark) c("#FFFFFF") else c("#071416"))
            paint.isFakeBoldText = true
            setShadowLayer(2.2f * resources.displayMetrics.density, 0f, 0f, if (p.dark) 0xF2000000.toInt() else 0xFFFFFFFF.toInt())
        }
        val buttons = listOf(
            "btnCollapse", "btnTarget", "btnStart", "btnPause", "btnStop",
            "btnTUnlimited", "btnT10", "btnT30", "btnT50", "btnT100", "btnTClose",
            "btnTMinus10", "btnTPlus10", "btnTMinus1", "btnTPlus1",
        )
        val btnSheen = if (p.dark) c("#14FFFFFF") else c("#1AFFFFFF")
        val btnMid = if (p.dark) c("#20FFFFFF") else c("#55FFFFFF")
        for (n in buttons) {
            val b = v(n) as? Button ?: continue
            b.backgroundTintList = null
            val glass = glassPill(
                ctx,
                if (p.dark) c("#E62A364F") else c("#E6FFFFFF"),
                if (p.dark) c("#D61F293D") else withAlpha(lighten(p.bg, 0.75f), 0xD6),
                p.ovBtnRimTL, btnMid, p.ovBtnRimBR, btnSheen,
                radiusDp = 14f, strokeDp = 1.05f,
            )
            b.background = ripple(ctx, glass, 14f, (p.ovBtnText and 0x00FFFFFF) or 0x33000000)
            b.setTextColor(p.ovBtnText)
            b.setShadowLayer(4.5f * ctx.resources.displayMetrics.density, 0f, 0f, if (p.dark) 0xE6000000.toInt() else 0xFFFFFFFF.toInt())
            b.paint.isFakeBoldText = true
            b.isAllCaps = false
            b.stateListAnimator = null
            b.elevation = 0f
        }
        (v("btnStart") as? Button)?.apply {
            background = glassPrimaryButton(ctx, p, 14f)
            setTextColor(Color.WHITE)
        }
        (v("btnStop") as? Button)?.apply {
            if (p.dark) setTextColor(c("#FCA5A5"))
        }
    }
}
