package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

enum class StudioThemePreset(
    val id: String,
    val label: String,
    val dotPrimary: Color,
    val dotSecondary: Color
) {
    ZENITH_EMERALD("zenith_emerald", "Zenith Emerald", Color(0xFF0B0F17), Color(0xFF10B981)),
    CARBON_LIME_PRO("carbon_lime", "Carbon Lime Pro", Color(0xFF0E1012), Color(0xFFA3E635)),
    AMOLED_PITCH_BLACK("amoled", "AMOLED Pitch Black", Color(0xFF000000), Color(0xFF00E5FF)),
    TOKYO_NIGHT_STUDIO("tokyo_night", "Tokyo Night Studio", Color(0xFF1A1B26), Color(0xFF7AA2F7)),
    MONOKAI_PRO_CHARCOAL("monokai_pro", "Monokai Pro Charcoal", Color(0xFF19181A), Color(0xFFA9DC76)),
    NORDIC_FROST("nordic_frost", "Nordic Frost (Dark)", Color(0xFF2E3440), Color(0xFF88C0D0)),
    CATPUCCIN_MOCHA("catppuccin_mocha", "Catppuccin Mocha", Color(0xFF1E1E2E), Color(0xFFCBA6F7)),
    CYBERPUNK_MATRIX("cyberpunk_matrix", "Cyberpunk Matrix", Color(0xFF07090E), Color(0xFFFCEE0A)),
    ALABASTER_STUDIO("alabaster_light", "Alabaster Studio", Color(0xFFF8FAFC), Color(0xFF10B981)),
    WARM_PAPER_DAYLIGHT("warm_paper", "Warm Paper Daylight", Color(0xFFF4F1EA), Color(0xFF059669));

    companion object {
        val DARK_DEFAULT: StudioThemePreset get() = ZENITH_EMERALD
        val PURE_LIGHT: StudioThemePreset get() = ALABASTER_STUDIO
        val AMOLED_BLACK: StudioThemePreset get() = AMOLED_PITCH_BLACK

        fun fromId(id: String?): StudioThemePreset {
            if (id.isNullOrBlank()) return ZENITH_EMERALD
            return when (id) {
                "dark" -> ZENITH_EMERALD
                "light" -> ALABASTER_STUDIO
                else -> entries.firstOrNull { it.id == id } ?: ZENITH_EMERALD
            }
        }
    }
}

@Immutable
data class StudioPalette(
    val preset: StudioThemePreset = StudioThemePreset.ZENITH_EMERALD,
    val background: Color = Color(0xFF0B0F17),
    val surfaceRecessed: Color = Color(0xFF0D1017),
    val gridLine: Color = Color(0xFF141922),
    val elevatedSlate: Color = Color(0xFF141A24),
    val cardSurface: Color = Color(0xFF141A24),
    val cardSurfaceElevated: Color = Color(0xFF1E2634),
    val hairlineBorder: Color = Color(0xFF263142),
    val outlineSubtle: Color = Color(0xFF263142),
    val activeHighlight: Color = Color(0xFFF8FAFC),
    val primaryAccent: Color = Color(0xFF10B981),
    val secondaryAccent: Color = Color(0xFF00B8D4),
    val textPrimary: Color = Color(0xFFF8FAFC),
    val textSecondary: Color = Color(0xFF94A3B8),
    val textMuted: Color = Color(0xFF64748B),
    val isLight: Boolean = false
)

object StudioTheme {
    val colors: StudioPalette
        get() = StudioThemeManager.currentPalette
}

object StudioThemeManager {
    var currentPalette by mutableStateOf(paletteForPreset(StudioThemePreset.ZENITH_EMERALD))
        private set

    var showUiBorders by mutableStateOf(true)
        private set
    var uiBorderThicknessDp by mutableStateOf(1.0f)
        private set
    var uiBorderOpacityPct by mutableStateOf(100)
        private set
    var uiButtonCornerRadiusDp by mutableStateOf(8)
        private set
    var uiCardCornerRadiusDp by mutableStateOf(12)
        private set
    var uiSidebarWidthDp by mutableStateOf(44)
        private set
    var uiTopBarHeightDp by mutableStateOf(40)
        private set
    var uiBottomBarHeightDp by mutableStateOf(44)
        private set
    var uiToolbarIconSizeDp by mutableStateOf(16)
        private set
    var showSidebarToolLabels by mutableStateOf(true)
        private set
    var sidebarLabelFontScalePct by mutableStateOf(100)
        private set

    val effectiveBorderWidthDp: Float
        get() = if (!showUiBorders || uiBorderOpacityPct <= 0) 0f else uiBorderThicknessDp.coerceIn(0f, 3f)

    fun applyUiChromePreferences(prefs: com.zenith.studio.data.models.StudioPreferencesState) {
        showUiBorders = prefs.showUiBorders
        uiBorderThicknessDp = prefs.uiBorderThicknessPx.coerceIn(0f, 3f)
        uiBorderOpacityPct = prefs.uiBorderOpacityPct.coerceIn(0, 100)
        uiButtonCornerRadiusDp = prefs.uiButtonCornerRadiusPx.coerceIn(0, 24)
        uiCardCornerRadiusDp = prefs.uiCardCornerRadiusPx.coerceIn(0, 32)
        uiSidebarWidthDp = prefs.uiSidebarWidthPx.coerceIn(42, 84)
        uiTopBarHeightDp = prefs.uiTopBarHeightPx.coerceIn(38, 68)
        uiBottomBarHeightDp = prefs.uiBottomBarHeightPx.coerceIn(38, 72)
        uiToolbarIconSizeDp = prefs.uiToolbarIconSizePx.coerceIn(12, 26)
        showSidebarToolLabels = prefs.showSidebarToolLabels
        sidebarLabelFontScalePct = prefs.sidebarLabelFontScalePct.coerceIn(75, 120)
    }

    fun applyTheme(
        preset: StudioThemePreset,
        customPrimaryArgb: Long? = null,
        customSecondaryArgb: Long? = null,
        customSurfaceArgb: Long? = null
    ) {
        val base = paletteForPreset(preset)
        val primary = customPrimaryArgb?.let { Color(it.toInt()) } ?: base.primaryAccent
        val secondary = customSecondaryArgb?.let { Color(it.toInt()) }
            ?: customPrimaryArgb?.let { Color(it.toInt()) }
            ?: base.secondaryAccent
        val surface = customSurfaceArgb?.let { Color(it.toInt()) } ?: base.cardSurface
        val elevatedSurface = if (customSurfaceArgb != null) {
            lerp(surface, if (base.isLight) Color.Black else Color.White, 0.08f)
        } else {
            base.cardSurfaceElevated
        }
        val slateSurface = if (customSurfaceArgb != null) {
            lerp(surface, base.background, 0.35f)
        } else {
            base.elevatedSlate
        }
        val recessedSurface = if (customSurfaceArgb != null) {
            lerp(surface, if (base.isLight) Color(0xFFCBD5E1) else Color.Black, 0.32f)
        } else {
            base.surfaceRecessed
        }
        currentPalette = base.copy(
            primaryAccent = primary,
            secondaryAccent = secondary,
            cardSurface = surface,
            cardSurfaceElevated = elevatedSurface,
            elevatedSlate = slateSurface,
            surfaceRecessed = recessedSurface
        )
    }

    fun paletteForPreset(preset: StudioThemePreset): StudioPalette = when (preset) {
        StudioThemePreset.ZENITH_EMERALD -> StudioPalette(
            preset = preset,
            background = Color(0xFF0B0F17),
            surfaceRecessed = Color(0xFF0D1017),
            gridLine = Color(0xFF121824),
            elevatedSlate = Color(0xFF141A24),
            cardSurface = Color(0xFF141A24),
            cardSurfaceElevated = Color(0xFF1E2634),
            hairlineBorder = Color(0xFF263142),
            outlineSubtle = Color(0xFF263142),
            activeHighlight = Color(0xFFF8FAFC),
            primaryAccent = Color(0xFF10B981),
            secondaryAccent = Color(0xFF10B981),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF94A3B8),
            textMuted = Color(0xFF64748B),
            isLight = false
        )
        StudioThemePreset.CARBON_LIME_PRO -> StudioPalette(
            preset = preset,
            background = Color(0xFF0E1012),
            surfaceRecessed = Color(0xFF0A0C0E),
            gridLine = Color(0xFF16191D),
            elevatedSlate = Color(0xFF14171B),
            cardSurface = Color(0xFF181B20),
            cardSurfaceElevated = Color(0xFF22262D),
            hairlineBorder = Color(0xFF2A303A),
            outlineSubtle = Color(0xFF2A303A),
            activeHighlight = Color(0xFFA3E635),
            primaryAccent = Color(0xFFA3E635),
            secondaryAccent = Color(0xFFA3E635),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF9CA3AF),
            textMuted = Color(0xFF6B7280),
            isLight = false
        )
        StudioThemePreset.AMOLED_PITCH_BLACK -> StudioPalette(
            preset = preset,
            background = Color(0xFF000000),
            surfaceRecessed = Color(0xFF07090C),
            gridLine = Color(0xFF0A0C0E),
            elevatedSlate = Color(0xFF080A0C),
            cardSurface = Color(0xFF0D0F12),
            cardSurfaceElevated = Color(0xFF161A20),
            hairlineBorder = Color(0xFF1E242D),
            outlineSubtle = Color(0xFF1E242D),
            activeHighlight = Color(0xFF00E5FF),
            primaryAccent = Color(0xFF00E5FF),
            secondaryAccent = Color(0xFF38BDF8),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFF94A3B8),
            textMuted = Color(0xFF64748B),
            isLight = false
        )
        StudioThemePreset.TOKYO_NIGHT_STUDIO -> StudioPalette(
            preset = preset,
            background = Color(0xFF1A1B26),
            surfaceRecessed = Color(0xFF13141C),
            gridLine = Color(0xFF202332),
            elevatedSlate = Color(0xFF1F2335),
            cardSurface = Color(0xFF24283B),
            cardSurfaceElevated = Color(0xFF2F354D),
            hairlineBorder = Color(0xFF3B4261),
            outlineSubtle = Color(0xFF3B4261),
            activeHighlight = Color(0xFF7AA2F7),
            primaryAccent = Color(0xFF7AA2F7),
            secondaryAccent = Color(0xFFBB9AF7),
            textPrimary = Color(0xFFC0CAF5),
            textSecondary = Color(0xFF9AA5CE),
            textMuted = Color(0xFF565F89),
            isLight = false
        )
        StudioThemePreset.MONOKAI_PRO_CHARCOAL -> StudioPalette(
            preset = preset,
            background = Color(0xFF19181A),
            surfaceRecessed = Color(0xFF121113),
            gridLine = Color(0xFF211F21),
            elevatedSlate = Color(0xFF1E1D1F),
            cardSurface = Color(0xFF221F22),
            cardSurfaceElevated = Color(0xFF2D2A2E),
            hairlineBorder = Color(0xFF3A373B),
            outlineSubtle = Color(0xFF3A373B),
            activeHighlight = Color(0xFFA9DC76),
            primaryAccent = Color(0xFFA9DC76),
            secondaryAccent = Color(0xFFFFD866),
            textPrimary = Color(0xFFFCFCFA),
            textSecondary = Color(0xFFC1C0C0),
            textMuted = Color(0xFF727072),
            isLight = false
        )
        StudioThemePreset.NORDIC_FROST -> StudioPalette(
            preset = preset,
            background = Color(0xFF2E3440),
            surfaceRecessed = Color(0xFF242933),
            gridLine = Color(0xFF353C4A),
            elevatedSlate = Color(0xFF353C4A),
            cardSurface = Color(0xFF3B4252),
            cardSurfaceElevated = Color(0xFF434C5E),
            hairlineBorder = Color(0xFF4C566A),
            outlineSubtle = Color(0xFF4C566A),
            activeHighlight = Color(0xFF88C0D0),
            primaryAccent = Color(0xFF88C0D0),
            secondaryAccent = Color(0xFF81A1C1),
            textPrimary = Color(0xFFECEFF4),
            textSecondary = Color(0xFFD8DEE9),
            textMuted = Color(0xFF9099AB),
            isLight = false
        )
        StudioThemePreset.CATPUCCIN_MOCHA -> StudioPalette(
            preset = preset,
            background = Color(0xFF1E1E2E),
            surfaceRecessed = Color(0xFF151521),
            gridLine = Color(0xFF252538),
            elevatedSlate = Color(0xFF27273A),
            cardSurface = Color(0xFF313244),
            cardSurfaceElevated = Color(0xFF3D3F54),
            hairlineBorder = Color(0xFF45475A),
            outlineSubtle = Color(0xFF45475A),
            activeHighlight = Color(0xFFCBA6F7),
            primaryAccent = Color(0xFFCBA6F7),
            secondaryAccent = Color(0xFFF5C2E7),
            textPrimary = Color(0xFFCDD6F4),
            textSecondary = Color(0xFFBAC2DE),
            textMuted = Color(0xFF7F849C),
            isLight = false
        )
        StudioThemePreset.CYBERPUNK_MATRIX -> StudioPalette(
            preset = preset,
            background = Color(0xFF07090E),
            surfaceRecessed = Color(0xFF04060A),
            gridLine = Color(0xFF0D141F),
            elevatedSlate = Color(0xFF0C121B),
            cardSurface = Color(0xFF101824),
            cardSurfaceElevated = Color(0xFF172233),
            hairlineBorder = Color(0xFF263142),
            outlineSubtle = Color(0xFF263142),
            activeHighlight = Color(0xFFFCEE0A),
            primaryAccent = Color(0xFFFCEE0A),
            secondaryAccent = Color(0xFFFACC15),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF94A3B8),
            textMuted = Color(0xFF64748B),
            isLight = false
        )
        StudioThemePreset.ALABASTER_STUDIO -> StudioPalette(
            preset = preset,
            background = Color(0xFFF8FAFC),
            surfaceRecessed = Color(0xFFEEF2F6),
            gridLine = Color(0xFFE2E8F0),
            elevatedSlate = Color(0xFFFFFFFF),
            cardSurface = Color(0xFFFFFFFF),
            cardSurfaceElevated = Color(0xFFF1F5F9),
            hairlineBorder = Color(0xFFCBD5E1),
            outlineSubtle = Color(0xFFCBD5E1),
            activeHighlight = Color(0xFF0F172A),
            primaryAccent = Color(0xFF10B981),
            secondaryAccent = Color(0xFF0284C7),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569),
            textMuted = Color(0xFF64748B),
            isLight = true
        )
        StudioThemePreset.WARM_PAPER_DAYLIGHT -> StudioPalette(
            preset = preset,
            background = Color(0xFFF4F1EA),
            surfaceRecessed = Color(0xFFE6E1D6),
            gridLine = Color(0xFFE5E0D5),
            elevatedSlate = Color(0xFFEFECE4),
            cardSurface = Color(0xFFEBE6DC),
            cardSurfaceElevated = Color(0xFFE2DDD1),
            hairlineBorder = Color(0xFFD6CFC2),
            outlineSubtle = Color(0xFFC7BFB0),
            activeHighlight = Color(0xFF1C1917),
            primaryAccent = Color(0xFF059669),
            secondaryAccent = Color(0xFF0D9488),
            textPrimary = Color(0xFF1C1917),
            textSecondary = Color(0xFF57534E),
            textMuted = Color(0xFF78716C),
            isLight = true
        )
    }
}

val ObsidianBackground: Color get() = StudioThemeManager.currentPalette.background
val ObsidianGridLine: Color get() = StudioThemeManager.currentPalette.gridLine
val ElevatedSlate: Color get() = StudioThemeManager.currentPalette.elevatedSlate
val CardSurface: Color get() = StudioThemeManager.currentPalette.cardSurface
val CardSurfaceElevated: Color get() = StudioThemeManager.currentPalette.cardSurfaceElevated
val HairlineBorder: Color
    get() {
        val base = StudioThemeManager.currentPalette.hairlineBorder
        if (!StudioThemeManager.showUiBorders || StudioThemeManager.uiBorderThicknessDp <= 0.05f || StudioThemeManager.uiBorderOpacityPct <= 0) {
            return Color.Transparent
        }
        val op = (StudioThemeManager.uiBorderOpacityPct / 100f).coerceIn(0f, 1f)
        return if (op >= 0.99f) base else base.copy(alpha = (base.alpha * op).coerceIn(0f, 1f))
    }
val ActiveBorderWhite: Color get() = StudioThemeManager.currentPalette.activeHighlight

val ZenithEmerald: Color get() = StudioThemeManager.currentPalette.primaryAccent
val ZenithEmeraldDark: Color get() = StudioThemeManager.currentPalette.primaryAccent.copy(alpha = 0.75f)
val ZenithEmeraldGlow: Color get() = StudioThemeManager.currentPalette.primaryAccent.copy(alpha = 0.2f)

val ElectricCyan: Color get() = StudioThemeManager.currentPalette.secondaryAccent
val ElectricCyanSoft: Color get() = StudioThemeManager.currentPalette.secondaryAccent.copy(alpha = 0.2f)
val AmberHandleGold = Color(0xFFFFD600)
val CoralDanger = Color(0xFFFF5252)
val PdfOrangeAccent = Color(0xFFFF6D00)
val PurpleAccent = Color(0xFF7C4DFF)

val TextPrimary: Color get() = StudioThemeManager.currentPalette.textPrimary
val TextSecondary: Color get() = StudioThemeManager.currentPalette.textSecondary
val TextMuted: Color get() = StudioThemeManager.currentPalette.textMuted

