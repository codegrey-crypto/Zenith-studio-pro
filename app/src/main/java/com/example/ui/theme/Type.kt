package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R
import com.zenith.studio.data.models.UiFontPreset
import com.zenith.studio.data.models.UiFontScale
import com.zenith.studio.domain.rendering.LazyFontTypefaceCache

val SpaceGroteskFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

val PlayfairSerifFamily = FontFamily(
    Font(R.font.playfair_display, FontWeight.Normal),
    Font(R.font.playfair_display, FontWeight.Bold)
)

val PacificoScriptFamily = FontFamily(
    Font(R.font.pacifico, FontWeight.Normal)
)

val MontserratFamily = FontFamily(
    Font(R.font.montserrat, FontWeight.Normal),
    Font(R.font.montserrat, FontWeight.Medium),
    Font(R.font.montserrat, FontWeight.Bold)
)

val OswaldFamily = FontFamily(
    Font(R.font.oswald, FontWeight.Normal),
    Font(R.font.oswald, FontWeight.Bold)
)

val RobotoMonoFamily = FontFamily(
    Font(R.font.roboto_mono, FontWeight.Normal),
    Font(R.font.roboto_mono, FontWeight.Bold)
)

val NotoSerifFamily = FontFamily(
    Font(R.font.noto_serif, FontWeight.Normal),
    Font(R.font.noto_serif, FontWeight.Bold)
)

fun buildStudioTypography(
    uiFamily: FontFamily = SpaceGroteskFamily,
    monoFamily: FontFamily = JetBrainsMonoFamily,
    scaleFactor: Float = 1.0f
): Typography {
    val s = scaleFactor.coerceIn(0.85f, 1.25f)
    return Typography(
        displayMedium = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (19f * s).sp,
            lineHeight = (23f * s).sp,
            letterSpacing = 3.5.sp
        ),
        titleLarge = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (14f * s).sp,
            lineHeight = (18f * s).sp,
            letterSpacing = 0.3.sp
        ),
        titleMedium = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (11.5f * s).sp,
            lineHeight = (15f * s).sp,
            letterSpacing = 0.25.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (11.5f * s).sp,
            lineHeight = (15f * s).sp
        ),
        bodyMedium = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (10f * s).sp,
            lineHeight = (14f * s).sp
        ),
        labelMedium = TextStyle(
            fontFamily = monoFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (9.5f * s).sp,
            lineHeight = (12f * s).sp,
            letterSpacing = 0.3.sp
        ),
        labelSmall = TextStyle(
            fontFamily = monoFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (8.5f * s).sp,
            lineHeight = (11f * s).sp,
            letterSpacing = 0.2.sp
        )
    )
}

object StudioTypographyManager {
    var activeUiFontFamily by mutableStateOf<FontFamily>(SpaceGroteskFamily)
        private set

    var activeScaleFactor by mutableStateOf(1.0f)
        private set

    var currentTypography by mutableStateOf(buildStudioTypography())
        private set

    fun resolveFontFamilyForPreset(
        preset: UiFontPreset,
        customFontPath: String? = null
    ): FontFamily {
        return when (preset) {
            UiFontPreset.SYSTEM_DEFAULT -> FontFamily.SansSerif
            UiFontPreset.INTER_SANS -> MontserratFamily
            UiFontPreset.JETBRAINS_MONO -> JetBrainsMonoFamily
            UiFontPreset.SPACE_GROTESK -> SpaceGroteskFamily
            UiFontPreset.CUSTOM -> {
                LazyFontTypefaceCache.getComposeFontFamilyImmediate(customFontPath)
                    ?: SpaceGroteskFamily
            }
        }
    }

    fun applyTypography(
        preset: UiFontPreset,
        scale: UiFontScale,
        customFontPath: String? = null
    ) {
        val resolvedFamily = resolveFontFamilyForPreset(preset, customFontPath)
        activeUiFontFamily = resolvedFamily
        activeScaleFactor = scale.scaleFactor
        currentTypography = buildStudioTypography(
            uiFamily = resolvedFamily,
            monoFamily = if (preset == UiFontPreset.CUSTOM) resolvedFamily else JetBrainsMonoFamily,
            scaleFactor = scale.scaleFactor
        )
    }
}

// Default fallback reference
val Typography: Typography
    get() = StudioTypographyManager.currentTypography
