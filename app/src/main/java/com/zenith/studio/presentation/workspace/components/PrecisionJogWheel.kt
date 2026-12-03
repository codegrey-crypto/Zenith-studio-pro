package com.zenith.studio.presentation.workspace.components

import android.graphics.Paint
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.StudioTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Conflated High-Frequency Slider/Wheel State to guarantee locked 60/120 FPS scrubbing
 * without spawning coroutines on individual pointer move events.
 */
@Stable
class SlidersHighFreqState(initialValue: Float) {
    var currentValue by mutableFloatStateOf(initialValue)
        private set

    private val isScrubbingFlag = AtomicBoolean(false)
    val isScrubbing: Boolean get() = isScrubbingFlag.get()

    fun syncExternal(externalValue: Float) {
        if (!isScrubbingFlag.get()) {
            currentValue = externalValue
        }
    }

    fun beginScrub(startValue: Float) {
        isScrubbingFlag.set(true)
        currentValue = startValue
    }

    fun updateScrub(nextValue: Float) {
        currentValue = nextValue
    }

    fun endScrub(finalValue: Float) {
        currentValue = finalValue
        isScrubbingFlag.set(false)
    }
}

/**
 * 3D Cylindrical Scrolling Tick-Wheel & Editable Value Component (`PrecisionJogWheel`).
 *
 * Layout structure:
 * - Optional Header Label (`11.sp`, `TextSecondary`) above the control.
 * - Horizontal Control Row (`height = 56.dp`):
 *   - Left (`Modifier.weight(1f)`): 3D Scrolling Tick-Wheel Canvas inside a recessed capsule (`RoundedCornerShape(12.dp)`).
 *   - Right (`width = 74.dp`): Dual-mode Tappable Editable Value Box (`563 px`, `94°`, `100%`) with tabular numerals (`tnum`)
 *     that switches into a focused `BasicTextField` with pre-selected numeric text and opens the Android soft keyboard on tap.
 */
@Composable
fun PrecisionJogWheel(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..100f,
    step: Float = 0f,
    unitSuffix: String = "",
    valueFormatter: ((Float) -> String)? = null,
    accentColor: Color? = null,
    testTag: String = "",
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val palette = StudioTheme.colors
    val resolvedAccent = accentColor ?: palette.primaryAccent
    val trackBackground = palette.surfaceRecessed
    val borderW = com.example.ui.theme.StudioThemeManager.effectiveBorderWidthDp.dp
    val trackRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
    val borderOutline = if (com.example.ui.theme.StudioThemeManager.showUiBorders && borderW > 0.dp) {
        palette.outlineSubtle
    } else {
        Color.Transparent
    }
    val majorTickBaseColor = palette.textPrimary
    val minorTickBaseColor = palette.textSecondary

    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val flingScope = rememberCoroutineScope()

    val onValueChangeState by rememberUpdatedState(onValueChange)
    val onFinishedState by rememberUpdatedState(onValueChangeFinished)

    // Determine minor tick step and major tick multiple automatically from valueRange & step
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val visualMinorStep = remember(valueRange.start, valueRange.endInclusive, step) {
        computeVisualMinorTickStep(span, step)
    }
    val majorStepMultiple = remember(visualMinorStep, span) {
        if (span >= 100f) 10 else 5
    }

    val highFreqState = remember { SlidersHighFreqState(value.coerceIn(valueRange)) }
    highFreqState.syncExternal(value.coerceIn(valueRange))
    LaunchedEffect(value, valueRange.start, valueRange.endInclusive) {
        highFreqState.syncExternal(value.coerceIn(valueRange))
    }

    var isEditingText by remember { mutableStateOf(false) }
    var hasGainedFocus by remember { mutableStateOf(false) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    val focusRequester = remember { FocusRequester() }
    var activeFlingJob by remember { mutableStateOf<Job?>(null) }

    val tickSpacingPx = with(density) { 10.dp.toPx().coerceAtLeast(6f) }
    var lastHapticTickIndex by remember {
        mutableIntStateOf((value / visualMinorStep).roundToInt())
    }

    val tickLabelPaint = remember(palette.textSecondary, density.density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.textSecondary.copy(alpha = 0.72f).toArgb()
            textSize = 9f * density.density
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    fun snapValueToStep(raw: Float): Float {
        return snapWheelValueToStep(raw, valueRange, span, step, visualMinorStep)
    }

    fun triggerTickHapticIfCrossed(newVal: Float) {
        val currentTickIdx = (newVal / visualMinorStep).roundToInt()
        if (currentTickIdx != lastHapticTickIndex) {
            lastHapticTickIndex = currentTickIdx
            runCatching {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }.onFailure {
                runCatching {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
    }

    fun commitTypedValue() {
        if (!isEditingText) return
        val rawInput = textFieldValue.text
        isEditingText = false
        hasGainedFocus = false
        val target = parseAndClampWheelInput(
            rawText = rawInput,
            valueRange = valueRange,
            step = step,
            unitSuffix = unitSuffix
        )
        if (target != null) {
            activeFlingJob?.cancel()
            // Immediately sync target value so the canvas layer updates without delay,
            // and animate the tick-wheel visual readout smoothly into position.
            val startVal = highFreqState.currentValue
            highFreqState.endScrub(target)
            triggerTickHapticIfCrossed(target)
            onValueChangeState(target)
            onFinishedState?.invoke()
            if (abs(target - startVal) > visualMinorStep * 0.5f) {
                activeFlingJob = flingScope.launch {
                    val anim = Animatable(startVal)
                    highFreqState.beginScrub(startVal)
                    runCatching {
                        anim.animateTo(
                            targetValue = target,
                            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)
                        ) {
                            val v = this.value.coerceIn(valueRange.start, valueRange.endInclusive)
                            highFreqState.updateScrub(v)
                        }
                    }
                    highFreqState.endScrub(target)
                }
            }
        }
    }

    val isIntegerMode = remember(span, step, unitSuffix) {
        (step >= 1f || (step == 0f && span >= 20f)) && !(span <= 1.001f && unitSuffix.trim() != "%")
    }
    val vignetteCache = remember { JogWheelVignetteCache() }

    val rootMod = if (testTag.isNotEmpty()) {
        modifier.fillMaxWidth().testTag(testTag)
    } else {
        modifier.fillMaxWidth()
    }

    Column(
        modifier = rootMod,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = palette.textSecondary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // LEFT: Taller 3D Cylindrical Scrolling Tick-Wheel Canvas inside recessed capsule
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(trackRadius))
                    .background(trackBackground)
                    .border(
                        width = borderW,
                        color = if (borderW <= 0.dp) Color.Transparent else borderOutline,
                        shape = RoundedCornerShape(trackRadius)
                    )
                    .pointerInput(enabled, valueRange.start, valueRange.endInclusive, visualMinorStep, step) {
                        if (!enabled) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (isEditingText) {
                                commitTypedValue()
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }
                            // Immediately catch and halt any ongoing fling momentum on touch-down
                            activeFlingJob?.cancel()
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)

                            var workingValue = highFreqState.currentValue.coerceIn(valueRange.start, valueRange.endInclusive)
                            highFreqState.beginScrub(workingValue)
                            lastHapticTickIndex = (workingValue / visualMinorStep).roundToInt()

                            var dragged = false
                            horizontalDrag(down.id) { change ->
                                val dx = change.positionChange().x
                                if (dx != 0f) {
                                    dragged = true
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    val absVelocity = abs(velocityTracker.calculateVelocity().x)
                                    // Dynamic velocity multiplier: slow movement = 1x precision, fast swipe = up to 5.5x sweep
                                    val velocityMultiplier = 1.0f + (absVelocity / 1800f).coerceAtMost(4.5f)
                                    // Moving-ruler physics: dragging LEFT (dx < 0) pulls higher ticks under center needle -> INCREASES value;
                                    // dragging RIGHT (dx > 0) pulls lower ticks under center needle -> DECREASES value.
                                    val deltaUnits = computeJogWheelDragDelta(
                                        dxPx = dx,
                                        tickSpacingPx = tickSpacingPx,
                                        minorStep = visualMinorStep,
                                        velocityMultiplier = velocityMultiplier
                                    )
                                    workingValue = (workingValue + deltaUnits).coerceIn(valueRange.start, valueRange.endInclusive)
                                    val emitted = if (step > 0f) snapValueToStep(workingValue) else workingValue
                                    highFreqState.updateScrub(emitted)
                                    triggerTickHapticIfCrossed(emitted)
                                    onValueChangeState(emitted)
                                }
                            }

                            if (dragged) {
                                val velocityPxPerSec = velocityTracker.calculateVelocity().x
                                val absVelPx = abs(velocityPxPerSec)
                                val flingBoost = 1.0f + (absVelPx / 1800f).coerceAtMost(4.5f)
                                val initialVelocityUnitsPerSec =
                                    -(velocityPxPerSec / tickSpacingPx) * visualMinorStep * (0.65f + 0.35f * flingBoost)
                                if (abs(initialVelocityUnitsPerSec) > visualMinorStep * 1.5f) {
                                    activeFlingJob = flingScope.launch {
                                        val anim = Animatable(workingValue)
                                        anim.updateBounds(valueRange.start, valueRange.endInclusive)
                                        val decay = exponentialDecay<Float>(frictionMultiplier = 1.4f)
                                        runCatching {
                                            anim.animateDecay(initialVelocityUnitsPerSec, decay) {
                                                val clamped = this.value.coerceIn(valueRange.start, valueRange.endInclusive)
                                                val emitted = if (step > 0f) snapValueToStep(clamped) else clamped
                                                highFreqState.updateScrub(emitted)
                                                triggerTickHapticIfCrossed(emitted)
                                                onValueChangeState(emitted)
                                            }
                                        }
                                        val snappedFinal = snapValueToStep(highFreqState.currentValue)
                                        highFreqState.endScrub(snappedFinal)
                                        triggerTickHapticIfCrossed(snappedFinal)
                                        onValueChangeState(snappedFinal)
                                        onFinishedState?.invoke()
                                    }
                                } else {
                                    val snappedFinal = snapValueToStep(workingValue)
                                    highFreqState.endScrub(snappedFinal)
                                    onValueChangeState(snappedFinal)
                                    onFinishedState?.invoke()
                                }
                            } else {
                                highFreqState.endScrub(workingValue)
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val liveDisplayVal = highFreqState.currentValue.coerceIn(valueRange.start, valueRange.endInclusive)
                    drawCylindricalTickWheel(
                        currentValue = liveDisplayVal,
                        valueRange = valueRange,
                        minorStep = visualMinorStep,
                        majorMultiple = majorStepMultiple,
                        tickSpacingPx = tickSpacingPx,
                        majorTickColor = majorTickBaseColor,
                        minorTickColor = minorTickBaseColor,
                        needleColor = palette.primaryAccent,
                        trackBgColor = trackBackground,
                        labelPaint = tickLabelPaint,
                        vignetteCache = vignetteCache
                    )
                }
            }

            // RIGHT: Dual-Mode Interactive Editable Value Box (isolated micro-subscription leaf)
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(btnRadius))
                    .background(trackBackground)
                    .border(
                        width = borderW,
                        color = if (borderW <= 0.dp) Color.Transparent else if (isEditingText) resolvedAccent else borderOutline,
                        shape = RoundedCornerShape(btnRadius)
                    )
                    .clickable(enabled = enabled && !isEditingText) {
                        activeFlingJob?.cancel()
                        val curVal = highFreqState.currentValue.coerceIn(valueRange.start, valueRange.endInclusive)
                        val curFormatted = valueFormatter?.invoke(curVal) ?: formatWheelReadout(curVal, span, step, unitSuffix)
                        val rawNumeric = extractRawNumericString(curFormatted)
                        textFieldValue = TextFieldValue(
                            text = rawNumeric,
                            selection = TextRange(0, rawNumeric.length)
                        )
                        hasGainedFocus = false
                        isEditingText = true
                    }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isEditingText) {
                    LaunchedEffect(isEditingText) {
                        if (isEditingText) {
                            withFrameNanos { }
                            runCatching { focusRequester.requestFocus() }
                            keyboardController?.show()
                        }
                    }
                    BasicTextField(
                        value = textFieldValue,
                        onValueChange = { next ->
                            val filtered = filterNumericTextFieldInput(next.text)
                            if (filtered.length <= 9) {
                                textFieldValue = if (filtered == next.text) {
                                    next
                                } else {
                                    next.copy(
                                        text = filtered,
                                        selection = TextRange(filtered.length)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        textStyle = androidx.compose.material3.MaterialTheme.typography.labelMedium.copy(
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            fontFeatureSettings = "tnum"
                        ),
                        cursorBrush = SolidColor(resolvedAccent),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (isIntegerMode) KeyboardType.Number else KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                commitTypedValue()
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    hasGainedFocus = true
                                    keyboardController?.show()
                                } else if (hasGainedFocus && isEditingText) {
                                    commitTypedValue()
                                    keyboardController?.hide()
                                }
                            }
                    )
                } else {
                    JogWheelLeafReadoutText(
                        highFreqState = highFreqState,
                        valueRange = valueRange,
                        span = span,
                        step = step,
                        unitSuffix = unitSuffix,
                        valueFormatter = valueFormatter,
                        resolvedAccent = resolvedAccent,
                        textPrimary = palette.textPrimary
                    )
                }
            }
        }
    }
}

/**
 * Isolated micro-subscription leaf for the numeric readout box so scrubbing the jog wheel
 * updates only this single Text node without recomposing [PrecisionJogWheel] or parent panels.
 */
@Composable
private fun JogWheelLeafReadoutText(
    highFreqState: SlidersHighFreqState,
    valueRange: ClosedFloatingPointRange<Float>,
    span: Float,
    step: Float,
    unitSuffix: String,
    valueFormatter: ((Float) -> String)?,
    resolvedAccent: Color,
    textPrimary: Color
) {
    val liveVal = highFreqState.currentValue.coerceIn(valueRange.start, valueRange.endInclusive)
    val formatted = valueFormatter?.invoke(liveVal) ?: formatWheelReadout(liveVal, span, step, unitSuffix)
    Text(
        text = formatted,
        style = androidx.compose.material3.MaterialTheme.typography.labelMedium.copy(
            color = if (highFreqState.isScrubbing) resolvedAccent else textPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            fontFeatureSettings = "tnum"
        ),
        maxLines = 1,
        overflow = TextOverflow.Clip
    )
}

/** Cached vignette brushes so DrawScope never allocates `listOf(...)` or `Brush` per frame. */
private class JogWheelVignetteCache {
    var cachedWidth: Float = -1f
    var cachedBgArgb: Int = 0
    var leftBrush: Brush? = null
    var rightBrush: Brush? = null

    fun ensure(w: Float, vignetteWidth: Float, trackBgColor: Color) {
        val bgArgb = trackBgColor.toArgb()
        if (leftBrush != null && cachedWidth == w && cachedBgArgb == bgArgb) return
        cachedWidth = w
        cachedBgArgb = bgArgb
        val vignetteEdgeColor = trackBgColor.copy(alpha = 0.86f)
        leftBrush = Brush.horizontalGradient(
            colors = listOf(vignetteEdgeColor, Color.Transparent),
            startX = 0f,
            endX = vignetteWidth
        )
        rightBrush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, vignetteEdgeColor),
            startX = w - vignetteWidth,
            endX = w
        )
    }
}

/**
 * Zero-allocation 3D Cylindrical Tick-Wheel renderer inside a single [DrawScope].
 * All loop-invariant geometry, vignette brushes, and color constants are hoisted outside the tick loop.
 */
private fun DrawScope.drawCylindricalTickWheel(
    currentValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    minorStep: Float,
    majorMultiple: Int,
    tickSpacingPx: Float,
    majorTickColor: Color,
    minorTickColor: Color,
    needleColor: Color,
    trackBgColor: Color,
    labelPaint: Paint,
    vignetteCache: JogWheelVignetteCache
) {
    val w = size.width
    val h = size.height
    if (w <= 4f || h <= 4f || minorStep <= 0f) return

    val centerX = w * 0.5f
    val centerY = h * 0.44f
    val radius = (w * 0.52f).coerceAtLeast(24f)
    val invRadius = 1f / radius
    val invMinorStep = 1f / minorStep
    val maxTheta = PI.toFloat() * 0.49f
    val maxArcLength = radius * (PI.toFloat() * 0.48f)
    val visibleStepsHalf = ceil(maxArcLength / tickSpacingPx).toInt() + 1

    val currentStepExact = currentValue * invMinorStep
    val centerStepIndex = currentStepExact.roundToInt()
    val minStepIndex = ceil(valueRange.start * invMinorStep - 0.0001f).toInt()
    val maxStepIndex = floor(valueRange.endInclusive * invMinorStep + 0.0001f).toInt()

    val startIdx = (centerStepIndex - visibleStepsHalf).coerceAtLeast(minStepIndex)
    val endIdx = (centerStepIndex + visibleStepsHalf).coerceAtMost(maxStepIndex)

    // Hoisted loop-invariant pixel dimensions
    val majorBaseHalfH = 13.dp.toPx()
    val minorBaseHalfH = 7.dp.toPx()
    val majorStrokePx = 1.8.dp.toPx()
    val minorStrokePx = 1.2.dp.toPx()
    val labelBaselineY = h - 4.5.dp.toPx()
    val nativeCanvas = drawContext.canvas.nativeCanvas

    for (idx in startIdx..endIdx) {
        val tickValue = idx * minorStep
        val deltaSteps = (tickValue - currentValue) * invMinorStep
        val dxLinear = deltaSteps * tickSpacingPx
        val theta = dxLinear * invRadius
        if (abs(theta) >= maxTheta) continue

        val sinTheta = sin(theta)
        val edgeFactor = cos(theta).coerceIn(0f, 1f)
        val xProj = centerX + radius * sinTheta

        val isMajor = (idx % majorMultiple == 0)

        // Smooth 3D cylindrical cosine curve for height, thickness, and opacity
        val tickHalfH = (if (isMajor) majorBaseHalfH else minorBaseHalfH) * (0.32f + 0.68f * edgeFactor)
        val tickColor = if (isMajor) {
            majorTickColor.copy(alpha = (0.70f * edgeFactor).coerceIn(0f, 1f))
        } else {
            minorTickColor.copy(alpha = (0.38f * edgeFactor).coerceIn(0f, 1f))
        }

        val strokeW = (if (isMajor) majorStrokePx else minorStrokePx) * (0.60f + 0.40f * edgeFactor)
        drawLine(
            color = tickColor,
            start = Offset(xProj, centerY - tickHalfH),
            end = Offset(xProj, centerY + tickHalfH),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )

        // Small scale label under major ticks
        if (isMajor && edgeFactor > 0.40f) {
            val labelAlpha = (0.68f * (edgeFactor - 0.35f) / 0.65f).coerceIn(0f, 0.75f)
            labelPaint.color = minorTickColor.copy(alpha = labelAlpha).toArgb()
            val labelText = formatMajorTickScaleLabel(tickValue, minorStep)
            nativeCanvas.drawText(
                labelText,
                xProj,
                labelBaselineY,
                labelPaint
            )
        }
    }

    // Subtle 3D cylindrical edge vignette shadow on left and right (cached brushes, zero allocs)
    val vignetteWidth = (w * 0.16f).coerceAtLeast(16f)
    vignetteCache.ensure(w, vignetteWidth, trackBgColor)
    vignetteCache.leftBrush?.let { lb ->
        drawRect(
            brush = lb,
            topLeft = Offset.Zero,
            size = Size(vignetteWidth, h)
        )
    }
    vignetteCache.rightBrush?.let { rb ->
        drawRect(
            brush = rb,
            topLeft = Offset(w - vignetteWidth, 0f),
            size = Size(vignetteWidth, h)
        )
    }

    // Center indicator needle: 36.dp tall, 2.5.dp thick, colored with active theme's PrimaryAccent
    val needleHalfH = 18.dp.toPx().coerceAtMost(h * 0.44f)
    val needleWidth = 2.5.dp.toPx()
    drawLine(
        color = needleColor,
        start = Offset(centerX, centerY - needleHalfH),
        end = Offset(centerX, centerY + needleHalfH),
        strokeWidth = needleWidth,
        cap = StrokeCap.Round
    )
    // Subtle top cap pill on center indicator needle
    val capRadius = 2.dp.toPx()
    drawRoundRect(
        color = needleColor,
        topLeft = Offset(centerX - 3.5.dp.toPx(), (centerY - needleHalfH - capRadius).coerceAtLeast(capRadius)),
        size = Size(7.dp.toPx(), 4.dp.toPx()),
        cornerRadius = CornerRadius(capRadius, capRadius)
    )
}

internal fun computeJogWheelDragDelta(
    dxPx: Float,
    tickSpacingPx: Float,
    minorStep: Float,
    velocityMultiplier: Float = 1f
): Float {
    // Moving-ruler physics: center needle is fixed, higher values sit to the right.
    // Swiping LEFT (dxPx < 0) pulls higher ticks under the needle -> INCREASES value.
    // Swiping RIGHT (dxPx > 0) pulls lower ticks under the needle -> DECREASES value.
    return -(dxPx / tickSpacingPx.coerceAtLeast(1f)) * minorStep * velocityMultiplier
}

internal fun extractRawNumericString(formattedReadout: String): String {
    return filterNumericTextFieldInput(formattedReadout)
}

internal fun filterNumericTextFieldInput(raw: String): String {
    val sb = StringBuilder(raw.length)
    var hasDecimal = false
    for (i in raw.indices) {
        val ch = raw[i]
        when {
            ch in '0'..'9' -> sb.append(ch)
            (ch == '-' || ch == '+') && sb.isEmpty() -> sb.append(ch)
            ch == '.' && !hasDecimal -> {
                hasDecimal = true
                sb.append(ch)
            }
        }
    }
    return sb.toString()
}

internal fun snapWheelValueToStep(
    raw: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    span: Float = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f),
    step: Float = 0f,
    visualMinorStep: Float = computeVisualMinorTickStep(span, step)
): Float {
    val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
    val snapUnit = if (step > 0f) step else if (span >= 20f) 1f else visualMinorStep
    if (snapUnit <= 0f) return clamped
    val stepsFromMin = ((clamped - valueRange.start) / snapUnit).roundToInt()
    return (valueRange.start + stepsFromMin * snapUnit).coerceIn(valueRange.start, valueRange.endInclusive)
}

internal fun parseAndClampWheelInput(
    rawText: String,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float = 0f,
    unitSuffix: String = ""
): Float? {
    val cleaned = filterNumericTextFieldInput(rawText.trim())
    val parsed = cleaned.toFloatOrNull() ?: return null
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    // If the underlying range is normalized (0..1) and displayed as a percentage (0..100%), convert seamlessly
    val normalizedParsed = if (span <= 1.001f && unitSuffix.contains("%") && abs(parsed) > 1.0f) {
        parsed / 100f
    } else {
        parsed
    }
    val visualMinorStep = computeVisualMinorTickStep(span, step)
    return snapWheelValueToStep(
        raw = normalizedParsed.coerceIn(valueRange.start, valueRange.endInclusive),
        valueRange = valueRange,
        span = span,
        step = step,
        visualMinorStep = visualMinorStep
    )
}

internal fun computeVisualMinorTickStep(span: Float, explicitStep: Float): Float {
    if (explicitStep > 0f) {
        val totalExplicitTicks = span / explicitStep
        if (totalExplicitTicks in 6f..600f) return explicitStep
    }
    return when {
        span <= 0.5f -> 0.01f
        span <= 2.0f -> 0.02f
        span <= 6.0f -> 0.05f
        span <= 10.0f -> 0.1f
        span <= 50.0f -> 0.5f
        span <= 400.0f -> 1.0f
        span <= 1200.0f -> 5.0f
        span <= 3000.0f -> 10.0f
        else -> 25.0f
    }
}

private fun formatMajorTickScaleLabel(value: Float, minorStep: Float): String {
    return when {
        minorStep >= 1f -> value.roundToInt().toString()
        minorStep >= 0.1f -> String.format(Locale.US, "%.1f", value)
        else -> String.format(Locale.US, "%.2f", value)
    }
}

internal fun formatWheelReadout(
    value: Float,
    span: Float,
    step: Float,
    unitSuffix: String
): String {
    val cleanSuffix = unitSuffix.trim()
    val spacedSuffix = when {
        cleanSuffix.isEmpty() -> ""
        cleanSuffix == "%" || cleanSuffix == "°" || cleanSuffix == "x" -> cleanSuffix
        else -> " $cleanSuffix"
    }
    if (span <= 1.001f && cleanSuffix == "%") {
        return "${(value * 100f).roundToInt()}%"
    }
    return when {
        step >= 1f || (step == 0f && span >= 20f) -> "${value.roundToInt()}$spacedSuffix"
        step >= 0.1f || span >= 4f -> "${String.format(Locale.US, "%.1f", value)}$spacedSuffix"
        else -> "${String.format(Locale.US, "%.2f", value)}$spacedSuffix"
    }
}
