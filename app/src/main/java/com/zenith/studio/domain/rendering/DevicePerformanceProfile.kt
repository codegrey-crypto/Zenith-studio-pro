package com.zenith.studio.domain.rendering

import android.app.ActivityManager
import android.content.Context
import android.view.Choreographer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Classification of mobile hardware capability based on physical RAM, JVM heap limits,
 * CPU core count, and observed frame rendering duration.
 */
enum class HardwareTier(val label: String, val badge: String) {
    LOW_END("Entry / Budget Tier (Lite Mode)", "2GB–4GB RAM • LITE"),
    MID_RANGE("Balanced Studio Tier", "6GB RAM • STANDARD"),
    FLAGSHIP("Pro Flagship Tier", "8GB+ RAM • ULTRA")
}

@Immutable
data class PerformanceSnapshot(
    val tier: HardwareTier = HardwareTier.MID_RANGE,
    val totalDeviceRamMb: Long = 4096L,
    val availableDeviceRamMb: Long = 2048L,
    val usedHeapMb: Long = 32L,
    val maxHeapMb: Long = 256L,
    val cpuCores: Int = 4,
    val isLowEndAutoDetected: Boolean = false,
    val isLowEndDevice: Boolean = isLowEndAutoDetected,
    val isLowRamModeActive: Boolean = isLowEndAutoDetected,
    val recommendedUndoLimit: Int = 30,
    val maxWorkingTextureDimPx: Int = 2048,
    val shadowPreviewScale: Float = 0.25f,
    val avgFrameTimeMs: Float = 14.2f,
    val estimatedFps: Int = 60
) {
    val totalRamMb: Int
        get() = totalDeviceRamMb.toInt()

    val emaFrameDurationMs: Float
        get() = avgFrameTimeMs

    val tierBadge: String
        get() = tier.badge

    val maxWorkingTextureDimensionPx: Int
        get() = maxWorkingTextureDimPx
}

/**
 * Hardware Tier Auto-Detection & Frame Telemetry Engine ("Performance / Lite Mode").
 *
 * ### Memory Lifecycle & Auto-Detection Rules:
 * 1. **Startup Hardware Probe (`detectProfile`)**:
 *    - Queries `ActivityManager.MemoryInfo` for physical RAM (`totalMem`, `availMem`, `lowMemory`)
 *      and `ActivityManager.isLowRamDevice`.
 *    - Queries `Runtime.getRuntime().availableProcessors()` for CPU core count and `maxMemory()`
 *      for the per-app Dalvik/ART heap ceiling.
 *    - Automatically classifies the device as [HardwareTier.LOW_END] and enables **Low-End Optimization Mode**
 *      when physical RAM <= 4 GB (4200 MB), CPU cores <= 4, JVM max heap <= 192 MB, or `isLowRamDevice == true`.
 * 2. **Runtime Frame Duration Telemetry (`recordFrameRenderDurationNs`)**:
 *    - Tracks an exponential moving average (EMA) of canvas draw pass durations.
 *    - If sustained frame times exceed `18.5 ms` (< 54 FPS), recommends stepping down to proxy resolution (`0.5x`)
 *      and enabling Lite Mode surface optimizations.
 * 3. **Lite Mode Surface & Shader Overrides**:
 *    - Replaces expensive translucent/blurred modal surfaces with high-contrast semi-opaque dark slate
 *      (`#141619` at 96% opacity = `0xF5141619`).
 *    - Caps Undo/Redo Command Pattern history depth to `20` steps on low-end devices (`30` on standard).
 *    - Caps real-time shadow preview buffers to `0.25x` resolution with bilinear hardware upscaling.
 */
object DevicePerformanceProfile {

    const val LOW_END_MAX_UNDO_STEPS = 20
    const val STANDARD_MAX_UNDO_STEPS = 30
    const val INTERACTION_DEBOUNCE_MS = 120L

    // Performance Governor ("Calculator Mode") thresholds & caps
    const val SHADER_SCRUB_CAP_360P = 360
    const val SHADER_IDLE_CAP_720P = 720
    const val PROXY_BACKDROP_MAX_DIM_PX = 540
    const val LOW_END_PROXY_BACKDROP_MAX_DIM_PX = 420
    const val LIVE_DRAG_BLUR_PASSES = 2
    const val IDLE_HIGH_QUALITY_BLUR_PASSES = 4

    /**
     * Reactive solid/semi-opaque surface used to replace expensive backdrop blurs on modals
     * and drawers in Lite Mode while adapting 100% to Dark and Light studio themes.
     */
    val LiteModeModalSurface: Color
        get() = com.example.ui.theme.StudioThemeManager.currentPalette.elevatedSlate.copy(alpha = 0.98f)
    val LiteModeDrawerSurface: Color
        get() = com.example.ui.theme.StudioThemeManager.currentPalette.elevatedSlate.copy(alpha = 0.98f)

    @Volatile
    var isLiteModeActive: Boolean = true

    private val _currentSnapshot = MutableStateFlow(
        PerformanceSnapshot(
            tier = HardwareTier.LOW_END,
            isLowEndAutoDetected = true,
            isLowEndDevice = true,
            isLowRamModeActive = true,
            recommendedUndoLimit = LOW_END_MAX_UNDO_STEPS
        )
    )
    val currentSnapshot: StateFlow<PerformanceSnapshot> = _currentSnapshot.asStateFlow()

    val currentProfile: PerformanceSnapshot
        get() = _currentSnapshot.value

    @Volatile
    var cachedSnapshot: PerformanceSnapshot = _currentSnapshot.value
        private set

    private val emaFrameDurationNs = AtomicLong(12_500_000L) // ~12.5ms initial baseline (60 FPS)

    /**
     * Dynamic Performance Governor: forces Dual-Kawase / Gaussian backdrop blur passes
     * from 4 passes down to 2 passes during live dragging or when Low-End Device Mode is active.
     */
    fun activeBlurPasses(
        isInteracting: Boolean,
        isLowRamMode: Boolean = isLiteModeActive
    ): Int {
        return if (isInteracting || isLowRamMode || cachedSnapshot.isLowEndDevice) {
            LIVE_DRAG_BLUR_PASSES
        } else {
            IDLE_HIGH_QUALITY_BLUR_PASSES
        }
    }

    /**
     * Dynamic Performance Governor: caps custom XML shaders (e.g. 3D CRT / Raymarching) to 360p
     * during active gesture/slider scrubbing, restoring 720p / full resolution when idle.
     */
    fun activeShaderResolutionCapPx(
        isPreview: Boolean,
        isLowRamMode: Boolean = isLiteModeActive
    ): Int {
        return when {
            isPreview -> SHADER_SCRUB_CAP_360P
            isLowRamMode -> 540
            else -> SHADER_IDLE_CAP_720P
        }
    }

    /**
     * Dynamic Performance Governor: returns the proxy downscale multiplier (`0.35x` or `0.5x`)
     * and max pixel dimension (`540px` / `420px`) for static glass backdrop snapshots during drag.
     */
    fun activeBackdropProxyScale(
        isInteracting: Boolean,
        isLowRamMode: Boolean = isLiteModeActive
    ): Float {
        return when {
            isInteracting && isLowRamMode -> 0.35f
            isInteracting -> 0.42f
            isLowRamMode -> 0.45f
            else -> 0.5f
        }
    }

    fun activeBackdropMaxDimPx(
        isInteracting: Boolean,
        isLowRamMode: Boolean = isLiteModeActive
    ): Int {
        return when {
            isInteracting && isLowRamMode -> LOW_END_PROXY_BACKDROP_MAX_DIM_PX
            isInteracting -> PROXY_BACKDROP_MAX_DIM_PX
            isLowRamMode -> PROXY_BACKDROP_MAX_DIM_PX
            else -> 768
        }
    }

    private fun isBudgetOrHelioChipset(): Boolean = runCatching {
        val hw = listOfNotNull(
            android.os.Build.HARDWARE,
            android.os.Build.BOARD,
            android.os.Build.MODEL,
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) android.os.Build.SOC_MODEL else null
        ).joinToString(" ").lowercase()
        hw.contains("helio") ||
            hw.contains("mt67") ||
            hw.contains("mt68") ||
            hw.contains("g81") ||
            hw.contains("g85") ||
            hw.contains("g88") ||
            hw.contains("g99") ||
            hw.contains("g35") ||
            hw.contains("g37") ||
            hw.contains("unisoc") ||
            hw.contains("sc98")
    }.getOrDefault(false)

    /**
     * Manually toggles or overrides Low-RAM / Lite Mode in the active profile snapshot.
     */
    fun setLowRamModeManual(enabled: Boolean) {
        isLiteModeActive = enabled
        val updated = _currentSnapshot.value.copy(
            isLowRamModeActive = enabled,
            recommendedUndoLimit = if (enabled || _currentSnapshot.value.isLowEndDevice) {
                LOW_END_MAX_UNDO_STEPS
            } else {
                STANDARD_MAX_UNDO_STEPS
            }
        )
        cachedSnapshot = updated
        _currentSnapshot.value = updated
    }

    /**
     * Inspects device RAM (< 6GB RAM auto-enables Low-End Device Mode), chipset (MediaTek Helio G81, etc.),
     * CPU cores, and heap constraints to build a [PerformanceSnapshot].
     */
    fun detectProfile(context: Context?): PerformanceSnapshot {
        val runtime = Runtime.getRuntime()
        val cores = runtime.availableProcessors().coerceAtLeast(1)
        val usedHeapMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).coerceAtLeast(8L)
        val maxHeapMb = (runtime.maxMemory() / (1024L * 1024L)).coerceAtLeast(64L)

        var totalRamMb = 4096L
        var availRamMb = 1536L
        var isSystemLowRam = false

        if (context != null) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                if (am != null) {
                    isSystemLowRam = am.isLowRamDevice
                    val memInfo = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(memInfo)
                    if (memInfo.totalMem > 0L) {
                        totalRamMb = memInfo.totalMem / (1024L * 1024L)
                        availRamMb = memInfo.availMem / (1024L * 1024L)
                    }
                }
            }
        }

        val deviceTier = com.zenith.studio.engine.DeviceTierProfiler.detectDeviceTier(context)
        val tierBudget = com.zenith.studio.engine.DeviceTierProfiler.getBudget(deviceTier)

        val frameMs = (emaFrameDurationNs.get() / 1_000_000f).coerceIn(4.0f, 33.3f)
        val fps = (1000f / max(16.66f, frameMs)).roundToInt().coerceIn(30, 60)

        // Auto-enable Low-End Device Mode on LOW tier, < 6GB RAM, or Helio / budget chipsets
        val isLowEnd = deviceTier == com.zenith.studio.engine.DeviceTier.LOW ||
            isSystemLowRam ||
            totalRamMb < 6000L ||
            isBudgetOrHelioChipset() ||
            cores <= 4 ||
            maxHeapMb <= 256L ||
            frameMs > 19.0f

        val tier = when (deviceTier) {
            com.zenith.studio.engine.DeviceTier.LOW -> HardwareTier.LOW_END
            com.zenith.studio.engine.DeviceTier.MID -> if (isLowEnd) HardwareTier.LOW_END else HardwareTier.MID_RANGE
            com.zenith.studio.engine.DeviceTier.HIGH -> HardwareTier.FLAGSHIP
        }

        val effectiveLiteMode = isLowEnd || isLiteModeActive
        isLiteModeActive = effectiveLiteMode

        val snapshot = PerformanceSnapshot(
            tier = tier,
            totalDeviceRamMb = totalRamMb,
            availableDeviceRamMb = availRamMb,
            usedHeapMb = usedHeapMb,
            maxHeapMb = maxHeapMb,
            cpuCores = cores,
            isLowEndAutoDetected = isLowEnd,
            isLowEndDevice = isLowEnd,
            isLowRamModeActive = effectiveLiteMode,
            recommendedUndoLimit = if (effectiveLiteMode) LOW_END_MAX_UNDO_STEPS else STANDARD_MAX_UNDO_STEPS,
            maxWorkingTextureDimPx = tierBudget.maxPreviewTexturePx,
            shadowPreviewScale = if (tierBudget.halfResBlurShadowPreview) 0.25f else 0.5f,
            avgFrameTimeMs = frameMs,
            estimatedFps = fps
        )
        cachedSnapshot = snapshot
        _currentSnapshot.value = snapshot
        return snapshot
    }

    /**
     * Records the duration of a single Canvas draw pass in nanoseconds to update the live EMA frame time.
     */
    fun recordFrameRenderDurationNs(durationNs: Long) {
        val clamped = durationNs.coerceIn(1_000_000L, 50_000_000L)
        val prev = emaFrameDurationNs.get()
        // 85% historical weight + 15% instantaneous sample
        val next = ((prev * 85L) + (clamped * 15L)) / 100L
        emaFrameDurationNs.set(next)

        val frameMs = (next / 1_000_000f).coerceIn(4.0f, 33.3f)
        val fps = (1000f / max(16.66f, frameMs)).roundToInt().coerceIn(30, 60)
        val cur = _currentSnapshot.value
        if (kotlin.math.abs(cur.avgFrameTimeMs - frameMs) >= 0.4f) {
            val updated = cur.copy(avgFrameTimeMs = frameMs, estimatedFps = fps)
            cachedSnapshot = updated
            _currentSnapshot.value = updated
        }
    }

    /**
     * Returns true if allocating an uncompressed ARGB_8888 bitmap of [width] x [height]
     * would risk exceeding safe JVM heap headroom (requiring Tiled Strip Rendering).
     */
    fun shouldUseTiledExport(
        width: Int,
        height: Int,
        scaleMultiplier: Float = 1.0f,
        isLowRamMode: Boolean = currentProfile.isLowRamModeActive
    ): Boolean {
        val bytesRequired = width.toLong() * height.toLong() * 4L
        val runtime = Runtime.getRuntime()
        val usedBytes = runtime.totalMemory() - runtime.freeMemory()
        val freeHeapBytes = (runtime.maxMemory() - usedBytes).coerceAtLeast(16L * 1024L * 1024L)

        // Trigger tiled export whenever exporting at 2x or 4x on low-end / Lite mode,
        // or when a single full-resolution buffer exceeds 35% of remaining heap or 16 MB.
        return isLowRamMode ||
            cachedSnapshot.tier == HardwareTier.LOW_END ||
            scaleMultiplier >= 2.0f ||
            bytesRequired > 16L * 1024L * 1024L ||
            bytesRequired > (freeHeapBytes * 35L) / 100L
    }

    /**
     * Hardware VSYNC (`requestAnimationFrame`) Slider Scrubbing State Helper:
     *
     * Decouples UI slider `onValueChange` events from synchronous canvas draw calls.
     * Queues slider parameter updates (Grid density, Shadow Distance/Blur, Perspective Repeat X/Y)
     * through Android's `Choreographer` (`postFrameCallback` / `requestAnimationFrame`) loop so
     * the canvas never attempts to render more than once per `16.6ms` display refresh cycle.
     *
     * @return Triple of `(displayValue, onScrubChange, onScrubFinished)`
     */
    @Composable
    fun rememberFrameThrottledFloatState(
        committedValue: Float,
        onCommitFrameValue: (Float) -> Unit,
        onScrubbingChanged: (Boolean) -> Unit = {}
    ): Triple<Float, (Float) -> Unit, () -> Unit> {
        var localPreview by remember(committedValue) { mutableFloatStateOf(committedValue) }
        val currentCommit by rememberUpdatedState(onCommitFrameValue)
        val currentScrubCallback by rememberUpdatedState(onScrubbingChanged)

        val holder = remember {
            object {
                @Volatile
                var latestValue: Float = committedValue
                val isScheduled = AtomicBoolean(false)
                val isScrubbing = AtomicBoolean(false)
                val frameCallback = Choreographer.FrameCallback {
                    isScheduled.set(false)
                    currentCommit(latestValue)
                }
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                runCatching {
                    Choreographer.getInstance().removeFrameCallback(holder.frameCallback)
                }
                if (holder.isScrubbing.getAndSet(false)) {
                    currentScrubCallback(false)
                }
                holder.isScheduled.set(false)
            }
        }

        val onScrub: (Float) -> Unit = remember {
            { nextVal: Float ->
                localPreview = nextVal
                holder.latestValue = nextVal
                if (!holder.isScrubbing.getAndSet(true)) {
                    currentScrubCallback(true)
                }
                if (holder.isScheduled.compareAndSet(false, true)) {
                    runCatching {
                        Choreographer.getInstance().postFrameCallback(holder.frameCallback)
                    }.onFailure {
                        holder.isScheduled.set(false)
                        currentCommit(nextVal)
                    }
                }
            }
        }

        val onFinish: () -> Unit = remember {
            {
                runCatching {
                    Choreographer.getInstance().removeFrameCallback(holder.frameCallback)
                }
                if (holder.isScheduled.getAndSet(false)) {
                    currentCommit(holder.latestValue)
                }
                if (holder.isScrubbing.getAndSet(false)) {
                    currentScrubCallback(false)
                }
            }
        }

        return Triple(localPreview, onScrub, onFinish)
    }
}

/**
 * Generic `requestAnimationFrame` callback wrapper for non-Float slider/scrubbing parameters.
 */
@Composable
fun <T> rememberFrameThrottledCallback(
    onInteractionSignal: (() -> Unit)? = null,
    onCommitValue: (T) -> Unit
): (T) -> Unit {
    val currentCommit by rememberUpdatedState(onCommitValue)
    val currentSignal by rememberUpdatedState(onInteractionSignal)

    val pendingHolder = remember {
        object {
            @Volatile
            var latestValue: T? = null
            val isFrameScheduled = AtomicBoolean(false)
            val frameCallback = Choreographer.FrameCallback {
                isFrameScheduled.set(false)
                val valueToDispatch = latestValue
                if (valueToDispatch != null) {
                    currentCommit(valueToDispatch)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                Choreographer.getInstance().removeFrameCallback(pendingHolder.frameCallback)
            }
            pendingHolder.isFrameScheduled.set(false)
        }
    }

    return remember {
        { newValue: T ->
            pendingHolder.latestValue = newValue
            currentSignal?.invoke()
            if (pendingHolder.isFrameScheduled.compareAndSet(false, true)) {
                runCatching {
                    Choreographer.getInstance().postFrameCallback(pendingHolder.frameCallback)
                }.onFailure {
                    pendingHolder.isFrameScheduled.set(false)
                    currentCommit(newValue)
                }
            }
        }
    }
}
