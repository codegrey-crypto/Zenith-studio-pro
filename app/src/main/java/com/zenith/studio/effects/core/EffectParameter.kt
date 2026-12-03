package com.zenith.studio.effects.core

import androidx.compose.runtime.Immutable
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.LayerBlendMode

/**
 * Strongly-typed parameter value holders for shader uniforms and CPU convolutions.
 */
sealed interface EffectParameter {
    val name: String

    @Immutable
    data class FloatParam(
        override val name: String,
        val value: Float,
        val minValue: Float = 0f,
        val maxValue: Float = 1f
    ) : EffectParameter

    @Immutable
    data class ColorParam(
        override val name: String,
        val argb: Long
    ) : EffectParameter {
        val r: Float get() = ((argb shr 16) and 0xFF) / 255f
        val g: Float get() = ((argb shr 8) and 0xFF) / 255f
        val b: Float get() = (argb and 0xFF) / 255f
        val a: Float get() = ((argb ushr 24) and 0xFF) / 255f
    }

    @Immutable
    data class PointParam(
        override val name: String,
        val x: Float,
        val y: Float
    ) : EffectParameter

    @Immutable
    data class AngleParam(
        override val name: String,
        val degrees: Float
    ) : EffectParameter {
        val radians: Float get() = Math.toRadians(degrees.toDouble()).toFloat()
    }
}

/**
 * Immutable runtime effect specification consumed by [EffectPipelineDispatcher],
 * [com.zenith.studio.effects.agsl.AgslShaderCompiler], and [com.zenith.studio.effects.gles.GlesFboPingPong].
 */
@Immutable
data class StudioEffect(
    val id: String,
    val type: EffectType,
    val enabled: Boolean = true,
    val intensity: Float = 0.5f,
    val secondary: Float = 0.35f,
    val tertiary: Float = 0.5f,
    val angleDegrees: Float = 135f,
    val centerNormX: Float = 0.5f,
    val centerNormY: Float = 0.5f,
    val primaryColorArgb: Long = 0xFF000000L,
    val secondaryColorArgb: Long = 0xFFFFFFFFL,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val customParameters: Map<String, EffectParameter> = emptyMap()
) {
    fun floatUniform(key: String, default: Float): Float {
        return (customParameters[key] as? EffectParameter.FloatParam)?.value ?: default
    }

    fun pointUniform(key: String, defaultX: Float, defaultY: Float): Pair<Float, Float> {
        val pt = customParameters[key] as? EffectParameter.PointParam
        return if (pt != null) pt.x to pt.y else defaultX to defaultY
    }

    companion object {
        fun fromFxInstance(instance: FxEffectInstance): StudioEffect {
            val resolvedType = EffectType.fromTypeId(instance.typeId)
            return StudioEffect(
                id = instance.id,
                type = resolvedType,
                enabled = instance.enabled,
                intensity = instance.intensity,
                secondary = instance.secondaryParam,
                tertiary = instance.tertiaryParam,
                primaryColorArgb = instance.accentColorArgb,
                blendMode = instance.blendMode
            )
        }
    }
}
