package com.zenith.studio.effects.packs

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.zenith.studio.data.models.FxCategory
import com.zenith.studio.data.models.FxEffectInstance

/**
 * Polymorphic Effect Control Schema for Zenith Studio's 6 Domain-Based Category Packs.
 *
 * Replaces generic Intensity/Detail placeholders with authentic multi-parameter UI schemas:
 * - [FloatSlider]: Continuous or stepped numerical range slider
 * - [DiscreteStepper]: Multi-option segmented pill & +/- stepper (e.g. Dither Type: FS, B4, B8, Rnd)
 * - [ColorWheelAndPalette]: Opacity slider + 16 quick-color swatches + interactive HSV Color Wheel + HEX input
 */
@Immutable
sealed interface EffectControlSpec {

    @Immutable
    data class FloatSlider(
        val key: String,
        val label: String,
        val min: Float,
        val max: Float,
        val defaultValue: Float,
        val step: Float = 0f,
        val unitSuffix: String = ""
    ) : EffectControlSpec

    @Immutable
    data class DiscreteStepper(
        val key: String,
        val label: String,
        val options: List<String>,
        val defaultIndex: Int = 0
    ) : EffectControlSpec

    @Immutable
    data class ColorWheelAndPalette(
        val keyR: String = "color_r",
        val keyG: String = "color_g",
        val keyB: String = "color_b",
        val keyOpacity: String = "color_opacity",
        val label: String = "Color & Opacity",
        val defaultColorArgb: Long = 0xFF00E676L,
        val defaultOpacity: Float = 75f
    ) : EffectControlSpec {
        constructor(
            keyR: String = "color_r",
            keyG: String = "color_g",
            keyB: String = "color_b",
            keyOpacity: String = "color_opacity",
            label: String = "Color & Opacity",
            defaultColorArgb: Int,
            defaultOpacity: Float = 75f
        ) : this(
            keyR = keyR,
            keyG = keyG,
            keyB = keyB,
            keyOpacity = keyOpacity,
            label = label,
            defaultColorArgb = defaultColorArgb.toLong() and 0xFFFFFFFFL,
            defaultOpacity = defaultOpacity
        )
    }
}

/**
 * Complete definition of an offline visual effect inside a Domain-Based Category Pack.
 */
data class EffectPackDefinition(
    val typeId: String,
    val title: String,
    val category: FxCategory,
    val controls: List<EffectControlSpec>,
    val agslShaderSource: String = "",
    val glslShaderSource: String = "",
    val processor: (source: Bitmap, fx: FxEffectInstance, isPreview: Boolean) -> Bitmap
) {
    constructor(
        typeId: String,
        displayName: String,
        category: String,
        controls: List<EffectControlSpec>,
        agslShaderSource: String = "",
        glslShaderSource: String = "",
        applyCpu: (Bitmap, FxEffectInstance) -> Bitmap
    ) : this(
        typeId = typeId,
        title = displayName,
        category = FxCategory.entries.firstOrNull {
            it.name.equals(category, ignoreCase = true) ||
                it.label.contains(category, ignoreCase = true)
        } ?: FxCategory.DISTORT_GLASS,
        controls = controls,
        agslShaderSource = agslShaderSource,
        glslShaderSource = glslShaderSource,
        processor = { src, fx, _ -> applyCpu(src, fx) }
    )

    val displayName: String
        get() = title

    fun applyCpu(source: Bitmap, fx: FxEffectInstance, isPreview: Boolean = false): Bitmap {
        return processor(source, fx, isPreview)
    }

    fun defaultParamsMap(): Map<String, Float> = buildDefaultParams()

    /**
     * Builds initial default parameter map when this effect is added to a layer's FX Stack.
     */
    fun buildDefaultParams(): Map<String, Float> {
        val map = LinkedHashMap<String, Float>()
        for (ctrl in controls) {
            when (ctrl) {
                is EffectControlSpec.FloatSlider -> map[ctrl.key] = ctrl.defaultValue
                is EffectControlSpec.DiscreteStepper -> map[ctrl.key] = ctrl.defaultIndex.toFloat()
                is EffectControlSpec.ColorWheelAndPalette -> {
                    val rInt = ((ctrl.defaultColorArgb shr 16) and 0xFFL).toInt().coerceIn(0, 255)
                    val gInt = ((ctrl.defaultColorArgb shr 8) and 0xFFL).toInt().coerceIn(0, 255)
                    val bInt = (ctrl.defaultColorArgb and 0xFFL).toInt().coerceIn(0, 255)
                    val hsv = FloatArray(3)
                    android.graphics.Color.RGBToHSV(rInt, gInt, bInt, hsv)
                    map[ctrl.keyR] = rInt.toFloat()
                    map[ctrl.keyG] = gInt.toFloat()
                    map[ctrl.keyB] = bInt.toFloat()
                    map[ctrl.keyOpacity] = ctrl.defaultOpacity
                    map["TintR"] = rInt.toFloat()
                    map["TintG"] = gInt.toFloat()
                    map["TintB"] = bInt.toFloat()
                    map["TintA"] = ctrl.defaultOpacity
                    map["color_h"] = hsv[0]
                    map["color_s"] = hsv[1]
                    map["color_v"] = hsv[2]
                }
            }
        }
        return map
    }
}
