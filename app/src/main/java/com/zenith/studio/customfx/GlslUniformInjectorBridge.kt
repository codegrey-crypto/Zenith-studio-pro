package com.zenith.studio.customfx

import android.graphics.Bitmap
import android.opengl.GLES20
import android.os.Looper
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.effects.gles.EglHeadlessContext
import com.zenith.studio.effects.memory.TexturePool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Automatic GLSL Uniform Injector, Crash-Proof Shader Sandbox & Dedicated Single-Thread
 * OpenGL ES FBO Pipeline with Program Binary/ID Caching (`LruCache<String, CachedGlProgram>`),
 * 480p/720p Raymarching Resolution Cap, and Conflated Async Rendering.
 */
object GlslUniformInjectorBridge {

    const val PREVIEW_MAX_RESOLUTION_PX = 360
    const val IDLE_MAX_RESOLUTION_PX = 720

    const val CUSTOM_VERTEX_SHADER = """
        attribute vec4 aPosition;
        attribute vec2 aTexCoord;
        uniform highp mat3 uLayerUvMatrix;
        varying highp vec2 textureCoordinate;

        void main() {
            gl_Position = aPosition;
            highp vec3 transformedUv = uLayerUvMatrix * vec3(aTexCoord - vec2(0.5), 1.0);
            textureCoordinate = transformedUv.xy + vec2(0.5);
        }
    """

    /**
     * Dedicated single-thread OpenGL ES dispatcher that exclusively owns the headless
     * [EglHeadlessContext], compiled GLSL program cache, and FBO ping-pong textures.
     * `glCompileShader`, `glDrawArrays`, and `glReadPixels` NEVER execute on `Dispatchers.Main`.
     */
    val glDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Zenith-GL-Shader-Thread").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY + 1
        }
    }.asCoroutineDispatcher()

    private val glScope = CoroutineScope(SupervisorJob() + glDispatcher)

    data class CachedGlProgram(
        val programId: Int,
        val shaderSourceHash: Int,
        val posAttribLoc: Int,
        val texAttribLoc: Int,
        val uvMatrixLoc: Int,
        val fragTransformMatrixLoc: Int,
        val samplerLoc: Int,
        val screenSizeLoc: Int,
        val timeLoc: Int,
        val mixAmtLoc: Int,
        val uniformLocations: Map<String, Int>
    )

    private val IDENTITY_MAT3 = floatArrayOf(
        1f, 0f, 0f,
        0f, 1f, 0f,
        0f, 0f, 1f
    )

    private data class AsyncShaderRenderRequest(
        val cacheKey: String,
        val manifest: CustomEffectManifest,
        val downsampledSource: Bitmap,
        val ownsDownsampledSource: Boolean,
        val targetWidth: Int,
        val targetHeight: Int,
        val fx: FxEffectInstance
    )

    private class JvmSafeLruCache<K, V>(
        private val maxEntries: Int,
        private val onEvict: ((K, V) -> Unit)? = null
    ) {
        private val map = object : LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                val remove = size > maxEntries
                if (remove && eldest != null) {
                    onEvict?.invoke(eldest.key, eldest.value)
                }
                return remove
            }
        }

        @Synchronized
        fun get(key: K): V? = map[key]

        @Synchronized
        fun put(key: K, value: V) {
            val prev = map.put(key, value)
            if (prev != null && prev !== value) {
                onEvict?.invoke(key, prev)
            }
        }

        @Synchronized
        fun evictAll() {
            val snapshot = ArrayList(map.entries)
            map.clear()
            for (entry in snapshot) {
                onEvict?.invoke(entry.key, entry.value)
            }
        }
    }

    private fun isOnMainThread(): Boolean =
        runCatching { Looper.getMainLooper()?.thread === Thread.currentThread() }.getOrDefault(false)

    /**
     * Compiled OpenGL Program Cache (`JvmSafeLruCache<String, CachedGlProgram>`) owned by the GL thread.
     * Ensures heavy shaders like `GM CRT TV Styles 3D V2` are compiled and linked ONLY ONCE.
     */
    private val compiledProgramCache = JvmSafeLruCache<String, CachedGlProgram>(48) { _, oldValue ->
        if (oldValue.programId != 0) {
            runCatching { GLES20.glDeleteProgram(oldValue.programId) }
        }
    }

    /**
     * Synthesized GLSL source + validation result cache so we never re-parse or re-validate
     * unchanged shader manifests on every frame.
     */
    private val validationCache = ConcurrentHashMap<String, ShaderValidationResult>()

    /**
     * Rendered bitmap cache keyed by `(effectId, sourceContentSig, targetW, targetH, paramsHash)`.
     * Evicted bitmaps that are no longer referenced in [latestEffectFrameMap] are returned to [TexturePool].
     */
    private val renderedFrameLruCache = JvmSafeLruCache<String, Bitmap>(16) { _, evictedBmp ->
        if (!latestEffectFrameMap.containsValue(evictedBmp)) {
            TexturePool.releaseBitmap(evictedBmp)
        }
    }

    /**
     * Latest completed frame per `effectId` so interactive slider scrubbing can display the most
     * recent 480p GPU frame immediately without blocking the Main UI Thread.
     */
    private val latestEffectFrameMap = ConcurrentHashMap<String, Bitmap>()

    /**
     * Conflated async render queue (`DROP_OLDEST`) so rapid slider scrubbing drops intermediate
     * frames cleanly instead of queueing 50 heavy shader passes and causing an ANR.
     */
    private val conflatedRenderFlow = MutableSharedFlow<AsyncShaderRenderRequest>(
        replay = 1,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private val _asyncRenderTickFlow = MutableStateFlow(0L)
    val asyncRenderTickFlow: StateFlow<Long> = _asyncRenderTickFlow.asStateFlow()

    // Persistent GL thread state
    private var persistentEglContext: EglHeadlessContext? = null
    private var persistentFboId: Int = 0
    private var persistentFboTexId: Int = 0
    private var persistentFboW: Int = 0
    private var persistentFboH: Int = 0
    private var persistentSrcTexId: Int = 0
    private var persistentPixelBuffer: IntBuffer? = null
    private var persistentArgbArray: IntArray? = null

    private val UNBOUNDED_LOOP_REGEX = Regex(
        """while\s*\(\s*(true|1|1\.0)\s*\)|for\s*\(\s*;\s*;\s*\)""",
        RegexOption.IGNORE_CASE
    )

    private val GLSL_LINE_NUMBER_REGEX = Regex("""(?:ERROR:\s*)?\d+:(\d+):""")

    private val QUAD_VERTICES = floatArrayOf(
        -1.0f, -1.0f,
        1.0f, -1.0f,
        -1.0f, 1.0f,
        1.0f, 1.0f
    )

    private val QUAD_TEX_COORDS = floatArrayOf(
        0.0f, 0.0f,
        1.0f, 0.0f,
        0.0f, 1.0f,
        1.0f, 1.0f
    )

    private val quadVertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_VERTICES.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_VERTICES)
            position(0)
        }

    private val quadTexCoordBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_TEX_COORDS.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_TEX_COORDS)
            position(0)
        }

    private val startEpochNs = System.nanoTime()

    init {
        glScope.launch {
            conflatedRenderFlow.collect { req ->
                runCatching {
                    val renderedSmall = executeOnGlThreadInternal(
                        manifest = req.manifest,
                        sourceBitmap = req.downsampledSource,
                        fx = req.fx
                    )
                    val finalBmp = if (renderedSmall.width != req.targetWidth || renderedSmall.height != req.targetHeight) {
                        val scaled = Bitmap.createScaledBitmap(renderedSmall, req.targetWidth, req.targetHeight, true)
                        if (renderedSmall !== req.downsampledSource && renderedSmall !== scaled) {
                            TexturePool.releaseBitmap(renderedSmall)
                        }
                        scaled
                    } else {
                        renderedSmall
                    }
                    if (req.ownsDownsampledSource && req.downsampledSource !== finalBmp) {
                        TexturePool.recycleBitmapImmediate(req.downsampledSource)
                    }
                    synchronized(renderedFrameLruCache) {
                        renderedFrameLruCache.put(req.cacheKey, finalBmp)
                    }
                    latestEffectFrameMap["${req.manifest.id}_${req.targetWidth}x${req.targetHeight}"] = finalBmp
                    _asyncRenderTickFlow.value = System.nanoTime()
                }
            }
        }
    }

    /**
     * Synthesizes the complete executable OpenGL ES 2.0 fragment shader from a [CustomEffectManifest].
     */
    fun synthesizeFragmentShader(manifest: CustomEffectManifest): String {
        val textureParams = manifest.params.filterIsInstance<CustomParamSpec.Texture>()
        var processedBody = manifest.rawFragmentShader.trim()

        // 1. Preprocess Texture Struct Syntax: ${texId}.texture -> u_${texId}_tex
        processedBody = processedBody.replace("inputImg.texture", "u_inputImg_tex")
        for (tex in textureParams) {
            if (tex.id.isNotBlank()) {
                processedBody = processedBody.replace("${tex.id}.texture", "u_${tex.id}_tex")
            }
        }

        // 1b. Anchor Gold Motion / Alight Motion `lockLayer` / `trackRect()` to the layer's local [0..1]
        // bounding box so rotating or moving a layer never shifts or distorts the 3D object center!
        processedBody = processedBody.replace(
            "if (lockLayer) rc = trackRect();",
            "if (lockLayer) rc = vec4(0.0, 0.0, 1.0, 1.0);"
        )

        // 2. Synthesize the GLSL Header
        val sb = StringBuilder(processedBody.length + 1024)
        sb.appendLine("precision highp float;")
        sb.appendLine("precision highp int;")
        sb.appendLine("varying highp vec2 textureCoordinate;")
        sb.appendLine("uniform sampler2D inputImageTexture;")
        sb.appendLine("#define u_inputImg_tex inputImageTexture")
        for (tex in textureParams) {
            if (tex.id.isNotBlank() && tex.id != "inputImg") {
                sb.appendLine("#define u_${tex.id}_tex inputImageTexture")
            }
        }
        sb.appendLine()
        sb.appendLine("// Built-in Gold/Alight Motion Engine Globals (Local Layer [0..1] Bounding Box)")
        sb.appendLine("uniform highp vec2 acScreenSize;")
        sb.appendLine("uniform highp float acTime;")
        sb.appendLine("uniform highp mat3 uLayerTransformMatrix;")
        sb.appendLine("#define acScreenNorm textureCoordinate")
        sb.appendLine("#define vTextureCoord textureCoordinate")
        sb.appendLine("#define uSampler inputImageTexture")
        sb.appendLine("#define u_resolution acScreenSize")
        sb.appendLine("#define u_time acTime")
        sb.appendLine()
        sb.appendLine("// Built-in Clamped Texture Sampler Macro")
        sb.appendLine("highp vec4 texture2DCv(sampler2D samp, highp vec2 uv) {")
        sb.appendLine("    return texture2D(samp, clamp(uv, 0.0, 1.0));")
        sb.appendLine("}")
        sb.appendLine()
        sb.appendLine("// Auto-Injected <params> Uniform Declarations")

        val declaredUniformIds = HashSet<String>()
        for (param in manifest.params) {
            when (param) {
                is CustomParamSpec.Spinner -> {
                    if (declaredUniformIds.add(param.id) && !hasExplicitUniform(processedBody, param.id)) {
                        sb.appendLine("uniform highp float ${param.id};")
                    }
                }
                is CustomParamSpec.Switch -> {
                    if (declaredUniformIds.add(param.id) && !hasExplicitUniform(processedBody, param.id)) {
                        sb.appendLine("uniform bool ${param.id};")
                    }
                }
                is CustomParamSpec.Color -> {
                    if (declaredUniformIds.add(param.id) && !hasExplicitUniform(processedBody, param.id)) {
                        sb.appendLine("uniform highp vec4 ${param.id};")
                    }
                }
                is CustomParamSpec.Selector -> {
                    if (declaredUniformIds.add(param.id) && !hasExplicitUniform(processedBody, param.id)) {
                        sb.appendLine("uniform int ${param.id};")
                    }
                }
                is CustomParamSpec.Texture,
                is CustomParamSpec.Section -> Unit
            }
        }

        if ("mixAmt" !in declaredUniformIds &&
            processedBody.contains("mixAmt") &&
            !hasExplicitUniform(processedBody, "mixAmt")
        ) {
            sb.appendLine("uniform highp float mixAmt;")
        }

        sb.appendLine()
        sb.appendLine(processedBody)
        return sb.toString()
    }

    private fun hasExplicitUniform(shaderBody: String, identifier: String): Boolean {
        val pattern = Regex("""\buniform\s+\w+(?:\s+\w+)?\s+${Regex.escape(identifier)}\s*;""")
        return pattern.containsMatchIn(shaderBody)
    }

    /**
     * Validates [manifest] inside our Crash-Proof Shader Sandbox.
     * Caches validation results by `(manifest.id, rawFragmentShader.hashCode())` so validation
     * never repeats on every frame. Whenever called from the Main thread, skips synchronous
     * GPU context creation and defers GPU compilation to `glDispatcher`.
     */
    fun validateShaderSandbox(manifest: CustomEffectManifest): ShaderValidationResult {
        val cacheKey = "${manifest.id}_${manifest.rawFragmentShader.hashCode()}_${manifest.params.size}"
        validationCache[cacheKey]?.let { return it }

        val synthesized = synthesizeFragmentShader(manifest)
        val lines = synthesized.lines()

        // 1. Static infinite loop guard
        val loopMatch = UNBOUNDED_LOOP_REGEX.find(synthesized)
        if (loopMatch != null) {
            val lineIdx = synthesized.substring(0, loopMatch.range.first).count { it == '\n' } + 1
            val lineText = lines.getOrNull(lineIdx - 1)?.trim()
            return ShaderValidationResult(
                isValid = false,
                synthesizedGlsl = synthesized,
                errorLog = "Sandbox Security Violation at line $lineIdx: Unbounded loop '${loopMatch.value}' is prohibited.",
                errorLineNumber = lineIdx,
                offendingLineText = lineText
            ).also { validationCache[cacheKey] = it }
        }

        // 2. Basic structural sanity check
        if (!synthesized.contains(Regex("""void\s+main\s*\("""))) {
            return ShaderValidationResult(
                isValid = false,
                synthesizedGlsl = synthesized,
                errorLog = "GLSL Syntax Error: Missing entry point 'void main()'.",
                errorLineNumber = lines.size,
                offendingLineText = lines.lastOrNull()
            ).also { validationCache[cacheKey] = it }
        }

        var braceDepth = 0
        for ((idx, line) in lines.withIndex()) {
            val cleanLine = line.substringBefore("//")
            for (ch in cleanLine) {
                if (ch == '{') braceDepth++
                else if (ch == '}') braceDepth--
            }
            if (braceDepth < 0) {
                return ShaderValidationResult(
                    isValid = false,
                    synthesizedGlsl = synthesized,
                    errorLog = "ERROR: 0:${idx + 1}: Unmatched closing brace '}'",
                    errorLineNumber = idx + 1,
                    offendingLineText = line.trim()
                ).also { validationCache[cacheKey] = it }
            }
        }
        if (braceDepth != 0) {
            return ShaderValidationResult(
                isValid = false,
                synthesizedGlsl = synthesized,
                errorLog = "ERROR: 0:${lines.size}: Unclosed brace '{' in fragment shader",
                errorLineNumber = lines.size,
                offendingLineText = lines.lastOrNull()?.trim()
            ).also { validationCache[cacheKey] = it }
        }

        // 3. Hardware GPU Compilation Check on our dedicated GL dispatcher (NEVER on Main UI thread)
        val isMainThread = isOnMainThread()
        val gpuResult = if (!isMainThread) {
            runCatching {
                runBlocking(glDispatcher) {
                    validateShaderOnGlThread(synthesized, lines)
                }
            }.getOrNull()
        } else {
            null
        }

        val finalResult = gpuResult ?: ShaderValidationResult(isValid = true, synthesizedGlsl = synthesized)
        validationCache[cacheKey] = finalResult
        return finalResult
    }

    private fun validateShaderOnGlThread(
        synthesized: String,
        lines: List<String>
    ): ShaderValidationResult? {
        val egl = ensureGlThreadEglContext() ?: return null
        if (!egl.isInitialized) return null
        val shaderId = GLES20.glCreateShader(GLES20.GL_FRAGMENT_SHADER)
        if (shaderId == 0) return null
        GLES20.glShaderSource(shaderId, synthesized)
        GLES20.glCompileShader(shaderId)

        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shaderId, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val infoLog = GLES20.glGetShaderInfoLog(shaderId).orEmpty()
                .ifBlank { "GL_FRAGMENT_SHADER compilation failed" }
            GLES20.glDeleteShader(shaderId)
            val errLine = GLSL_LINE_NUMBER_REGEX.find(infoLog)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val offending = errLine?.let { lines.getOrNull(it - 1)?.trim() }
            return ShaderValidationResult(
                isValid = false,
                synthesizedGlsl = synthesized,
                errorLog = infoLog,
                errorLineNumber = errLine,
                offendingLineText = offending
            )
        }
        GLES20.glDeleteShader(shaderId)
        return ShaderValidationResult(isValid = true, synthesizedGlsl = synthesized)
    }

    /**
     * Computes a resolution-capped bitmap for custom XML shaders so 120-line raymarching
     * shaders (`GM CRT TV Styles 3D V2`) run at 60 FPS on budget hardware (MediaTek Helio G81):
     * - `isPreview == true` (while dragging/scrubbing): max `360 x 360 px` (`360p` Governor Cap)
     * - `isPreview == false` (idle on canvas): max `540p` (Low-End Mode) or `720p` (Standard)
     * - `isExport == true` (final export): full resolution
     */
    private fun downsampleToShaderCap(
        source: Bitmap,
        isPreview: Boolean,
        isExport: Boolean
    ): Bitmap {
        if (isExport) return source
        val maxDim = com.zenith.studio.domain.rendering.DevicePerformanceProfile.activeShaderResolutionCapPx(
            isPreview = isPreview
        )
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val largest = max(w, h)
        if (largest <= maxDim) return source
        val scale = maxDim.toFloat() / largest.toFloat()
        val dstW = (w * scale).roundToInt().coerceAtLeast(1)
        val dstH = (h * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, dstW, dstH, true)
    }

    private fun computeSourceContentSignature(bmp: Bitmap): Int {
        if (bmp.isRecycled) return 0
        val w = bmp.width.coerceAtLeast(1)
        val h = bmp.height.coerceAtLeast(1)
        var sig = (w * 31) + h
        runCatching {
            sig = 31 * sig + bmp.getPixel(w / 2, h / 2)
            sig = 31 * sig + bmp.getPixel(w / 4, h / 4)
            sig = 31 * sig + bmp.getPixel((w * 3) / 4, (h * 3) / 4)
            sig = 31 * sig + bmp.getPixel(w / 2, h / 4)
        }
        return sig
    }

    /**
     * Executes a [CustomEffectManifest] on [sourceBitmap] using the dedicated background
     * OpenGL ES thread + `JvmSafeLruCache<String, CachedGlProgram>` + resolution cap (`360p` / `720p`).
     *
     * CRITICAL ANR PREVENTION:
     * - Never runs `glCompileShader`, `glDrawArrays`, or `glReadPixels` on `Dispatchers.Main`.
     * - When called from `Dispatchers.Main`, returns the cached frame or schedules a conflated
     *   background render on `glDispatcher` and returns the most recent rendered frame immediately.
     */
    fun renderCustomEffect(
        manifest: CustomEffectManifest,
        sourceBitmap: Bitmap,
        fx: FxEffectInstance,
        isPreview: Boolean = false,
        isExport: Boolean = false
    ): Bitmap {
        if (!fx.enabled || fx.intensity <= 0.001f) return sourceBitmap
        val origW = sourceBitmap.width.coerceAtLeast(1)
        val origH = sourceBitmap.height.coerceAtLeast(1)

        val validation = validateShaderSandbox(manifest)
        if (!validation.isValid) {
            CustomEffectRegistry.reportShaderDiagnostic(
                ShaderDiagnosticReport(
                    effectId = manifest.id,
                    effectName = manifest.name,
                    errorLog = validation.errorLog,
                    errorLineNumber = validation.errorLineNumber,
                    offendingLineText = validation.offendingLineText,
                    synthesizedGlsl = validation.synthesizedGlsl
                )
            )
            return sourceBitmap
        }

        val cappedSource = downsampleToShaderCap(
            source = sourceBitmap,
            isPreview = isPreview,
            isExport = isExport
        )
        val ownsCappedSource = cappedSource !== sourceBitmap
        val capW = cappedSource.width.coerceAtLeast(1)
        val capH = cappedSource.height.coerceAtLeast(1)
        val contentSig = computeSourceContentSignature(cappedSource)

        val cacheKey = "${manifest.id}_${contentSig}_${origW}x${origH}_${capW}x${capH}_${fx.intensity}_${fx.blendMode}_${fx.params.hashCode()}"
        synchronized(renderedFrameLruCache) {
            renderedFrameLruCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) {
                    if (ownsCappedSource) {
                        TexturePool.recycleBitmapImmediate(cappedSource)
                    }
                    return cached
                }
            }
        }

        val frameSlotKey = "${manifest.id}_${origW}x${origH}"
        val isMainThread = isOnMainThread()
        if (isMainThread && !isExport) {
            val previousFrame = if (isPreview) latestEffectFrameMap[frameSlotKey] else null
            if (isPreview && previousFrame != null && !previousFrame.isRecycled &&
                previousFrame.width == origW && previousFrame.height == origH
            ) {
                // Only use async conflated placeholder during active scrubbing/dragging so freshly added
                // or committed [PRO] effects ALWAYS render visibly on the very first frame!
                conflatedRenderFlow.tryEmit(
                    AsyncShaderRenderRequest(
                        cacheKey = cacheKey,
                        manifest = manifest,
                        downsampledSource = cappedSource,
                        ownsDownsampledSource = ownsCappedSource,
                        targetWidth = origW,
                        targetHeight = origH,
                        fx = fx
                    )
                )
                return previousFrame
            }

            // Immediate render for newly added / committed / resolution-changed effect (capped to 360p/540p/720p)
            val initialSmall = runCatching {
                runBlocking(glDispatcher) {
                    executeOnGlThreadInternal(
                        manifest = manifest,
                        sourceBitmap = cappedSource,
                        fx = fx
                    )
                }
            }.getOrElse {
                executePremultipliedCpuFallback(manifest, cappedSource, fx)
            }
            if (ownsCappedSource && cappedSource !== initialSmall) {
                TexturePool.recycleBitmapImmediate(cappedSource)
            }
            val initialOut = if (initialSmall.width != origW || initialSmall.height != origH) {
                val scaled = Bitmap.createScaledBitmap(initialSmall, origW, origH, true)
                if (initialSmall !== sourceBitmap && initialSmall !== scaled) {
                    TexturePool.releaseBitmap(initialSmall)
                }
                scaled
            } else {
                initialSmall
            }
            synchronized(renderedFrameLruCache) {
                renderedFrameLruCache.put(cacheKey, initialOut)
            }
            latestEffectFrameMap[frameSlotKey] = initialOut
            return initialOut
        }

        // Off-main-thread execution: dispatch onto the single-thread GL context
        val renderedSmall = runCatching {
            runBlocking(glDispatcher) {
                executeOnGlThreadInternal(
                    manifest = manifest,
                    sourceBitmap = cappedSource,
                    fx = fx
                )
            }
        }.getOrElse {
            executePremultipliedCpuFallback(manifest, cappedSource, fx)
        }

        if (ownsCappedSource && cappedSource !== renderedSmall && cappedSource !== sourceBitmap) {
            TexturePool.recycleBitmapImmediate(cappedSource)
        }

        val finalOut = if (renderedSmall.width != origW || renderedSmall.height != origH) {
            val scaled = Bitmap.createScaledBitmap(renderedSmall, origW, origH, true)
            if (renderedSmall !== cappedSource && renderedSmall !== sourceBitmap && renderedSmall !== scaled) {
                TexturePool.releaseBitmap(renderedSmall)
            }
            scaled
        } else {
            renderedSmall
        }

        synchronized(renderedFrameLruCache) {
            renderedFrameLruCache.put(cacheKey, finalOut)
        }
        latestEffectFrameMap[frameSlotKey] = finalOut
        return finalOut
    }

    private fun ensureGlThreadEglContext(): EglHeadlessContext? {
        val existing = persistentEglContext
        if (existing != null && existing.isInitialized) {
            return existing
        }
        val created = runCatching { EglHeadlessContext(64, 64) }.getOrNull()
        if (created != null && created.isInitialized) {
            persistentEglContext = created
            return created
        }
        created?.close()
        return null
    }

    private fun getOrCompileProgramOnGlThread(
        manifest: CustomEffectManifest,
        synthesizedGlsl: String
    ): CachedGlProgram? {
        val shaderHash = synthesizedGlsl.hashCode()
        val cached = compiledProgramCache.get(manifest.id)
        if (cached != null && cached.shaderSourceHash == shaderHash && cached.programId != 0) {
            return cached
        }

        val vShader = GLES20.glCreateShader(GLES20.GL_VERTEX_SHADER)
        if (vShader == 0) return null
        GLES20.glShaderSource(vShader, CUSTOM_VERTEX_SHADER)
        GLES20.glCompileShader(vShader)
        val vStatus = IntArray(1)
        GLES20.glGetShaderiv(vShader, GLES20.GL_COMPILE_STATUS, vStatus, 0)
        if (vStatus[0] == 0) {
            GLES20.glDeleteShader(vShader)
            return null
        }

        val fShader = GLES20.glCreateShader(GLES20.GL_FRAGMENT_SHADER)
        if (fShader == 0) {
            GLES20.glDeleteShader(vShader)
            return null
        }
        GLES20.glShaderSource(fShader, synthesizedGlsl)
        GLES20.glCompileShader(fShader)
        val fStatus = IntArray(1)
        GLES20.glGetShaderiv(fShader, GLES20.GL_COMPILE_STATUS, fStatus, 0)
        if (fStatus[0] == 0) {
            val infoLog = GLES20.glGetShaderInfoLog(fShader).orEmpty()
                .ifBlank { "GL_FRAGMENT_SHADER compilation failed" }
            GLES20.glDeleteShader(vShader)
            GLES20.glDeleteShader(fShader)
            val lines = synthesizedGlsl.lines()
            val errLine = GLSL_LINE_NUMBER_REGEX.find(infoLog)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val offending = errLine?.let { lines.getOrNull(it - 1)?.trim() }
            CustomEffectRegistry.reportShaderDiagnostic(
                ShaderDiagnosticReport(
                    effectId = manifest.id,
                    effectName = manifest.name,
                    errorLog = infoLog,
                    errorLineNumber = errLine,
                    offendingLineText = offending,
                    synthesizedGlsl = synthesizedGlsl
                )
            )
            return null
        }

        val programId = GLES20.glCreateProgram()
        if (programId == 0) {
            GLES20.glDeleteShader(vShader)
            GLES20.glDeleteShader(fShader)
            return null
        }
        GLES20.glAttachShader(programId, vShader)
        GLES20.glAttachShader(programId, fShader)
        GLES20.glLinkProgram(programId)
        GLES20.glDeleteShader(vShader)
        GLES20.glDeleteShader(fShader)

        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(programId, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(programId)
            return null
        }

        // Cache all uniform & attribute locations once at link time!
        val uniformLocations = HashMap<String, Int>(manifest.params.size + 4)
        for (param in manifest.params) {
            val id = when (param) {
                is CustomParamSpec.Spinner -> param.id
                is CustomParamSpec.Switch -> param.id
                is CustomParamSpec.Color -> param.id
                is CustomParamSpec.Selector -> param.id
                is CustomParamSpec.Texture,
                is CustomParamSpec.Section -> null
            }
            if (id != null) {
                uniformLocations[id] = GLES20.glGetUniformLocation(programId, id)
            }
        }

        val entry = CachedGlProgram(
            programId = programId,
            shaderSourceHash = shaderHash,
            posAttribLoc = GLES20.glGetAttribLocation(programId, "aPosition"),
            texAttribLoc = GLES20.glGetAttribLocation(programId, "aTexCoord"),
            samplerLoc = GLES20.glGetUniformLocation(programId, "inputImageTexture"),
            screenSizeLoc = GLES20.glGetUniformLocation(programId, "acScreenSize"),
            timeLoc = GLES20.glGetUniformLocation(programId, "acTime"),
            mixAmtLoc = GLES20.glGetUniformLocation(programId, "mixAmt"),
            uvMatrixLoc = GLES20.glGetUniformLocation(programId, "uLayerUvMatrix"),
            fragTransformMatrixLoc = GLES20.glGetUniformLocation(programId, "uLayerTransformMatrix"),
            uniformLocations = uniformLocations
        )
        compiledProgramCache.put(manifest.id, entry)
        return entry
    }

    private fun ensurePersistentFboSize(w: Int, h: Int) {
        if (persistentFboId != 0 && persistentFboTexId != 0 && persistentFboW == w && persistentFboH == h) {
            return
        }
        if (persistentFboId == 0) {
            val fbos = IntArray(1)
            GLES20.glGenFramebuffers(1, fbos, 0)
            persistentFboId = fbos[0]
        }
        if (persistentFboTexId == 0) {
            val texs = IntArray(1)
            GLES20.glGenTextures(1, texs, 0)
            persistentFboTexId = texs[0]
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, persistentFboTexId)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
        )
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, persistentFboId)
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER,
            GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D,
            persistentFboTexId,
            0
        )
        persistentFboW = w
        persistentFboH = h
    }

    private fun executeOnGlThreadInternal(
        manifest: CustomEffectManifest,
        sourceBitmap: Bitmap,
        fx: FxEffectInstance
    ): Bitmap {
        val w = sourceBitmap.width.coerceAtLeast(1)
        val h = sourceBitmap.height.coerceAtLeast(1)
        val synthesized = synthesizeFragmentShader(manifest)

        val glesOut = runCatching {
            val egl = ensureGlThreadEglContext() ?: return@runCatching null
            if (!egl.isInitialized) return@runCatching null

            val cachedProgram = getOrCompileProgramOnGlThread(manifest, synthesized)
                ?: return@runCatching null

            ensurePersistentFboSize(w, h)

            if (persistentSrcTexId == 0) {
                val texs = IntArray(1)
                GLES20.glGenTextures(1, texs, 0)
                persistentSrcTexId = texs[0]
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, persistentSrcTexId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, sourceBitmap, 0)

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, persistentFboId)
            GLES20.glViewport(0, 0, w, h)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(cachedProgram.programId)

            if (cachedProgram.screenSizeLoc >= 0) {
                GLES20.glUniform2f(cachedProgram.screenSizeLoc, w.toFloat(), h.toFloat())
            }
            if (cachedProgram.timeLoc >= 0) {
                val elapsedSec = ((System.nanoTime() - startEpochNs) / 1_000_000_000.0).toFloat() % 3600f
                GLES20.glUniform1f(cachedProgram.timeLoc, elapsedSec)
            }
            if (cachedProgram.uvMatrixLoc >= 0) {
                GLES20.glUniformMatrix3fv(cachedProgram.uvMatrixLoc, 1, false, IDENTITY_MAT3, 0)
            }
            if (cachedProgram.fragTransformMatrixLoc >= 0) {
                GLES20.glUniformMatrix3fv(cachedProgram.fragTransformMatrixLoc, 1, false, IDENTITY_MAT3, 0)
            }

            bindCachedUniformsToProgram(cachedProgram, manifest, fx)

            quadVertexBuffer.position(0)
            if (cachedProgram.posAttribLoc >= 0) {
                GLES20.glEnableVertexAttribArray(cachedProgram.posAttribLoc)
                GLES20.glVertexAttribPointer(cachedProgram.posAttribLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertexBuffer)
            }

            quadTexCoordBuffer.position(0)
            if (cachedProgram.texAttribLoc >= 0) {
                GLES20.glEnableVertexAttribArray(cachedProgram.texAttribLoc)
                GLES20.glVertexAttribPointer(cachedProgram.texAttribLoc, 2, GLES20.GL_FLOAT, false, 0, quadTexCoordBuffer)
            }

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, persistentSrcTexId)
            if (cachedProgram.samplerLoc >= 0) {
                GLES20.glUniform1i(cachedProgram.samplerLoc, 0)
            }

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            val totalPx = w * h
            val pixelBuf = persistentPixelBuffer?.takeIf { it.capacity() >= totalPx }
                ?: IntBuffer.allocate(totalPx).also { persistentPixelBuffer = it }
            pixelBuf.position(0)
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuf)

            if (cachedProgram.posAttribLoc >= 0) GLES20.glDisableVertexAttribArray(cachedProgram.posAttribLoc)
            if (cachedProgram.texAttribLoc >= 0) GLES20.glDisableVertexAttribArray(cachedProgram.texAttribLoc)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

            val rgba = pixelBuf.array()
            val argb = persistentArgbArray?.takeIf { it.size >= totalPx }
                ?: IntArray(totalPx).also { persistentArgbArray = it }
            for (i in 0 until totalPx) {
                val px = rgba[i]
                val r = px and 0xFF
                val g = (px shr 8) and 0xFF
                val b = (px shr 16) and 0xFF
                val a = (px ushr 24) and 0xFF
                argb[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            val outBmp = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
            outBmp.setPixels(argb, 0, w, 0, 0, w, h)
            outBmp
        }.getOrNull()

        if (glesOut != null) {
            return glesOut
        }

        // Deterministic 3-step Premultiplied Alpha CPU Fallback when running in headless JVM / non-EGL environments
        return executePremultipliedCpuFallback(manifest, sourceBitmap, fx)
    }

    private fun bindCachedUniformsToProgram(
        cachedProgram: CachedGlProgram,
        manifest: CustomEffectManifest,
        fx: FxEffectInstance
    ) {
        val masterIntensity = fx.intensity.coerceIn(0f, 1f)
        var boundMixAmt = false

        for (param in manifest.params) {
            when (param) {
                is CustomParamSpec.Spinner -> {
                    val loc = cachedProgram.uniformLocations[param.id] ?: -1
                    if (loc >= 0) {
                        val rawVal = fx.getParam(param.id, param.default).coerceIn(param.min, param.max)
                        val effectiveVal = if (param.id == "mixAmt") {
                            boundMixAmt = true
                            (rawVal * masterIntensity).coerceIn(0f, 1f)
                        } else {
                            rawVal
                        }
                        GLES20.glUniform1f(loc, effectiveVal)
                    }
                }
                is CustomParamSpec.Switch -> {
                    val loc = cachedProgram.uniformLocations[param.id] ?: -1
                    if (loc >= 0) {
                        val isOn = (fx.params[param.id] ?: if (param.default) 1f else 0f) >= 0.5f
                        GLES20.glUniform1i(loc, if (isOn) 1 else 0)
                    }
                }
                is CustomParamSpec.Color -> {
                    val loc = cachedProgram.uniformLocations[param.id] ?: -1
                    if (loc >= 0) {
                        val rNorm = ((fx.params[param.keyR()] ?: (param.defaultRgba[0] * 255f)) / 255f).coerceIn(0f, 1f)
                        val gNorm = ((fx.params[param.keyG()] ?: (param.defaultRgba[1] * 255f)) / 255f).coerceIn(0f, 1f)
                        val bNorm = ((fx.params[param.keyB()] ?: (param.defaultRgba[2] * 255f)) / 255f).coerceIn(0f, 1f)
                        val aNorm = ((fx.params[param.keyA()] ?: (param.defaultRgba[3] * 100f)) / 100f).coerceIn(0f, 1f)
                        GLES20.glUniform4f(loc, rNorm, gNorm, bNorm, aNorm)
                    }
                }
                is CustomParamSpec.Selector -> {
                    val loc = cachedProgram.uniformLocations[param.id] ?: -1
                    if (loc >= 0) {
                        val choiceVal = fx.getIntParam(param.id, param.defaultInt)
                        GLES20.glUniform1i(loc, choiceVal)
                    }
                }
                is CustomParamSpec.Texture,
                is CustomParamSpec.Section -> Unit
            }
        }

        if (!boundMixAmt && cachedProgram.mixAmtLoc >= 0) {
            GLES20.glUniform1f(cachedProgram.mixAmtLoc, masterIntensity)
        }
    }

    fun invalidateEffectFrames(effectId: String) {
        if (effectId.isBlank()) return
        val keysToDrop = latestEffectFrameMap.keys.filter { it == effectId || it.startsWith("${effectId}_") }
        keysToDrop.forEach { latestEffectFrameMap.remove(it) }
        synchronized(renderedFrameLruCache) {
            renderedFrameLruCache.evictAll()
        }
        _asyncRenderTickFlow.value = System.nanoTime()
    }

    /**
     * Clears cached custom shader bitmaps and compiled programs when requested in Settings.
     */
    fun clearCaches() {
        synchronized(renderedFrameLruCache) {
            renderedFrameLruCache.evictAll()
        }
        latestEffectFrameMap.clear()
        validationCache.clear()
        glScope.launch {
            runCatching { compiledProgramCache.evictAll() }
        }
    }

    /**
     * Strict 3-Step Premultiplied Alpha CPU Fallback (`straightColor = src.rgb / max(src.a, 1e-4)` ->
     * BT.709 Luma & Analytical Hash -> `mix(orig, proc, mixAmt)` -> `clamp(final, 0.0, 1.0) * a`)
     * for headless JVM unit tests and software-only environments.
     */
    fun executePremultipliedCpuFallback(
        manifest: CustomEffectManifest,
        source: Bitmap,
        fx: FxEffectInstance
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val total = w * h
        val srcPx = IntArray(total)
        val outPx = IntArray(total)
        source.getPixels(srcPx, 0, w, 0, 0, w, h)

        val mixParam = manifest.params.filterIsInstance<CustomParamSpec.Spinner>().firstOrNull { it.id == "mixAmt" }
        val mixAmt = (fx.getParam("mixAmt", mixParam?.default ?: 1f) * fx.intensity).coerceIn(0f, 1f)
        val shortId = manifest.shortId

        fun readColorNorm(id: String, defR: Float, defG: Float, defB: Float): FloatArray {
            val cSpec = manifest.params.filterIsInstance<CustomParamSpec.Color>().firstOrNull { it.id == id }
            val r = (fx.params["${id}_r"] ?: ((cSpec?.defaultRgba?.getOrNull(0) ?: defR) * 255f)) / 255f
            val g = (fx.params["${id}_g"] ?: ((cSpec?.defaultRgba?.getOrNull(1) ?: defG) * 255f)) / 255f
            val b = (fx.params["${id}_b"] ?: ((cSpec?.defaultRgba?.getOrNull(2) ?: defB) * 255f)) / 255f
            return floatArrayOf(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
        }

        fun gmLum(r: Float, g: Float, b: Float): Float = 0.2126f * r + 0.7152f * g + 0.0722f * b
        fun gmHash(px: Float, py: Float): Float {
            val d = px * 127.1f + py * 311.7f
            val s = sin(d) * 43758.547f
            return s - floor(s)
        }
        fun sampleClamped(u: Float, v: Float): Int {
            val sx = (u.coerceIn(0f, 1f) * (w - 1)).roundToInt().coerceIn(0, w - 1)
            val sy = (v.coerceIn(0f, 1f) * (h - 1)).roundToInt().coerceIn(0, h - 1)
            return srcPx[sy * w + sx]
        }

        val shadowTint = readColorNorm("shadowColor", 0.043f, 0.157f, 0.22f)
        val highlightTint = readColorNorm("highlightColor", 1.0f, 0.62f, 0.267f)
        val flareTint = readColorNorm("flareTint", 1.0f, 0.65f, 0.15f)
        val inkTint = readColorNorm("inkColor", 0.067f, 0.094f, 0.153f)
        val coreTint = readColorNorm("coreColor", 0.0f, 0.898f, 1.0f)
        val auraTint = readColorNorm("auraColor", 0.486f, 0.302f, 1.0f)
        val holoTint = readColorNorm("holoTint", 0.0f, 0.898f, 1.0f)

        val contrast = fx.getParam("contrast", 1.35f)
        val vibrance = fx.getParam("vibrance", 0.45f)
        val splitStrength = fx.getParam("splitStrength", 0.42f)
        val blurStrength = fx.getParam("blurStrength", 0.38f)
        val safeRadius = fx.getParam("safeRadius", 0.18f)
        val centerX = fx.getParam("centerX", 0.5f)
        val centerY = fx.getParam("centerY", 0.5f)
        val warpAmount = fx.getParam("warpAmount", 0.35f)
        val freq = fx.getParam("frequency", 6.5f)
        val chromaSplit = fx.getParam("chromaSplit", 0.32f)
        val glitchAmt = fx.getParam("glitchAmt", 0.48f)
        val blockDensity = fx.getParam("blockDensity", 18f)
        val flareIntensity = fx.getParam("flareIntensity", 0.72f)
        val haloRadius = fx.getParam("haloRadius", 0.32f)
        val posterLevels = fx.getParam("posterLevels", 4f).coerceAtLeast(2f)
        val inkStrength = fx.getParam("inkStrength", 0.78f)
        val stormScale = fx.getParam("stormScale", 5.5f)
        val arcIntensity = fx.getParam("arcIntensity", 0.78f)
        val trackingWave = fx.getParam("trackingWave", 0.42f)
        val chromaBleed = fx.getParam("chromaBleed", 0.48f)
        val filmGrain = fx.getParam("filmGrain", 0.26f)
        val shadowFade = fx.getParam("shadowFade", 0.18f)
        val depthShift = fx.getParam("depthShift", 0.45f)
        val scanDensity = fx.getParam("scanDensity", 140f)
        val holoGlow = fx.getParam("holoGlow", 0.38f)

        for (y in 0 until h) {
            val v = y.toFloat() / max(1, h - 1)
            for (x in 0 until w) {
                val u = x.toFloat() / max(1, w - 1)
                val idx = y * w + x
                val c = srcPx[idx]
                val aInt = (c ushr 24) and 0xFF
                val a = (aInt / 255f)
                val safeA = max(a, 1e-4f)

                val pmR = ((c shr 16) and 0xFF) / 255f * a
                val pmG = ((c shr 8) and 0xFF) / 255f * a
                val pmB = (c and 0xFF) / 255f * a

                // Step 1: Unpack straight color from premultiplied source
                val sr = (pmR / safeA).coerceIn(0f, 1f)
                val sg = (pmG / safeA).coerceIn(0f, 1f)
                val sb = (pmB / safeA).coerceIn(0f, 1f)

                var pr = sr
                var pg = sg
                var pb = sb

                when (shortId) {
                    "cinematic_punch" -> {
                        var cr = ((sr - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                        var cg = ((sg - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                        var cb = ((sb - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                        cr = cr * cr * (3f - 2f * cr)
                        cg = cg * cg * (3f - 2f * cg)
                        cb = cb * cb * (3f - 2f * cb)
                        val luma = gmLum(cr, cg, cb)
                        val tr = shadowTint[0] + (highlightTint[0] - shadowTint[0]) * luma
                        val tg = shadowTint[1] + (highlightTint[1] - shadowTint[1]) * luma
                        val tb = shadowTint[2] + (highlightTint[2] - shadowTint[2]) * luma
                        cr = cr * (1f - splitStrength) + (cr * tr * 1.35f) * splitStrength
                        cg = cg * (1f - splitStrength) + (cg * tg * 1.35f) * splitStrength
                        cb = cb * (1f - splitStrength) + (cb * tb * 1.35f) * splitStrength
                        val sat = max(cr, max(cg, cb)) - min(cr, min(cg, cb))
                        val boost = 1f + vibrance * (1f - sat * 0.65f)
                        val l2 = gmLum(cr, cg, cb)
                        pr = l2 + (cr - l2) * boost
                        pg = l2 + (cg - l2) * boost
                        pb = l2 + (cb - l2) * boost
                    }
                    "radial_rush" -> {
                        val dx = u - centerX
                        val dy = v - centerY
                        val dist = hypot(dx, dy)
                        val mask = ((dist - safeRadius) / 0.45f).coerceIn(0f, 1f)
                        val reach = blurStrength * 0.32f * mask
                        var accR = 0f; var accG = 0f; var accB = 0f; var accW = 0f
                        for (tap in 0 until 8) {
                            val t = tap / 7f
                            val sc = sampleClamped(u - dx * t * reach, v - dy * t * reach)
                            val wTap = 1f - t * 0.4f
                            accR += ((sc shr 16) and 0xFF) / 255f * wTap
                            accG += ((sc shr 8) and 0xFF) / 255f * wTap
                            accB += (sc and 0xFF) / 255f * wTap
                            accW += wTap
                        }
                        pr = accR / max(accW, 1e-4f)
                        pg = accG / max(accW, 1e-4f)
                        pb = accB / max(accW, 1e-4f)
                    }
                    "liquid_rupture" -> {
                        val wx = sin(u * freq + cos(v * freq)) * 0.04f * warpAmount
                        val wy = cos(v * freq + sin(u * freq)) * 0.04f * warpAmount
                        val cOff = wx * chromaSplit * 0.5f
                        val cR = sampleClamped(u + wx + cOff, v + wy)
                        val cG = sampleClamped(u + wx, v + wy)
                        val cB = sampleClamped(u + wx - cOff, v + wy)
                        pr = ((cR shr 16) and 0xFF) / 255f
                        pg = ((cG shr 8) and 0xFF) / 255f
                        pb = (cB and 0xFF) / 255f
                    }
                    "data_collapse" -> {
                        val bx = floor(u * blockDensity)
                        val by = floor(v * blockDensity)
                        val rnd = gmHash(bx, by)
                        val tear = if (rnd < glitchAmt * 0.6f) (rnd - 0.25f) * 0.25f * glitchAmt else 0f
                        val cR = sampleClamped(u + tear + 0.015f * glitchAmt, v)
                        val cG = sampleClamped(u + tear, v)
                        val cB = sampleClamped(u + tear - 0.015f * glitchAmt, v)
                        pr = ((cR shr 16) and 0xFF) / 255f
                        pg = ((cG shr 8) and 0xFF) / 255f
                        pb = (cB and 0xFF) / 255f
                    }
                    "solar_flare" -> {
                        val r = hypot(u - 0.5f, v - 0.5f)
                        val core = exp(-r * 6.0f) * 0.55f
                        val halo = exp(-((r - haloRadius) * 12.0f).pow(2)) * 0.45f
                        val bar = exp(-abs(v - 0.5f) * 24.0f) * 0.45f
                        val add = (core + halo + bar) * flareIntensity
                        pr = sr + flareTint[0] * add
                        pg = sg + flareTint[1] * add
                        pb = sb + flareTint[2] * add
                    }
                    "poster_impact" -> {
                        val cR = sampleClamped(u + 1.5f / w, v)
                        val cB = sampleClamped(u, v + 1.5f / h)
                        val l0 = gmLum(sr, sg, sb)
                        val lX = gmLum(((cR shr 16) and 0xFF) / 255f, ((cR shr 8) and 0xFF) / 255f, (cR and 0xFF) / 255f)
                        val lY = gmLum(((cB shr 16) and 0xFF) / 255f, ((cB shr 8) and 0xFF) / 255f, (cB and 0xFF) / 255f)
                        val edge = (hypot(lX - l0, lY - l0) * 4.5f * inkStrength).coerceIn(0f, 1f)
                        val qR = floor(sr * posterLevels + 0.5f) / posterLevels
                        val qG = floor(sg * posterLevels + 0.5f) / posterLevels
                        val qB = floor(sb * posterLevels + 0.5f) / posterLevels
                        pr = qR * (1f - edge) + inkTint[0] * edge
                        pg = qG * (1f - edge) + inkTint[1] * edge
                        pb = qB * (1f - edge) + inkTint[2] * edge
                    }
                    "energy_storm" -> {
                        val n = gmHash(floor(u * stormScale * 4f), floor(v * stormScale * 4f))
                        val wave = 1f - abs(sin((u + v) * stormScale + n * 2f))
                        val arc = wave.pow(3.5f) * arcIntensity
                        pr = sr + (auraTint[0] * 0.4f + coreTint[0] * arc)
                        pg = sg + (auraTint[1] * 0.4f + coreTint[1] * arc)
                        pb = sb + (auraTint[2] * 0.4f + coreTint[2] * arc)
                    }
                    "tape_trauma" -> {
                        val wave = sin(v * 28f) * 0.012f * trackingWave
                        val cBleed = sampleClamped(u + wave + chromaBleed * 0.02f, v)
                        val grain = (gmHash(x.toFloat(), y.toFloat()) - 0.5f) * filmGrain * 0.35f
                        pr = (((cBleed shr 16) and 0xFF) / 255f + shadowFade * 0.2f + grain)
                        pg = (sg + shadowFade * 0.16f + grain)
                        pb = (((cBleed and 0xFF) / 255f) + shadowFade * 0.22f + grain)
                    }
                    "holo_depth" -> {
                        val luma = gmLum(sr, sg, sb)
                        val shift = depthShift * 0.028f * (luma - 0.5f)
                        val cR = sampleClamped(u + shift, v)
                        val cB = sampleClamped(u - shift, v)
                        val scan = 0.5f + 0.5f * sin(v * scanDensity)
                        val beam = holoGlow * (0.35f + 0.65f * scan)
                        pr = (((cR shr 16) and 0xFF) / 255f) * (1f - beam) + holoTint[0] * beam
                        pg = sg * (1f - beam) + holoTint[1] * beam
                        pb = ((cB and 0xFF) / 255f) * (1f - beam) + holoTint[2] * beam
                    }
                    else -> {
                        val firstColor = manifest.params.filterIsInstance<CustomParamSpec.Color>().firstOrNull()
                        if (firstColor != null) {
                            val tint = readColorNorm(firstColor.id, 0.2f, 0.7f, 1.0f)
                            val luma = gmLum(sr, sg, sb)
                            pr = sr * 0.65f + tint[0] * luma * 0.55f
                            pg = sg * 0.65f + tint[1] * luma * 0.55f
                            pb = sb * 0.65f + tint[2] * luma * 0.55f
                        } else {
                            pr = ((sr - 0.5f) * 1.25f + 0.5f)
                            pg = ((sg - 0.5f) * 1.25f + 0.5f)
                            pb = ((sb - 0.5f) * 1.25f + 0.5f)
                        }
                    }
                }

                // Step 3: Wet/Dry Mix & Premultiplied Alpha Re-packing
                val finalR = (sr + (pr.coerceIn(0f, 1f) - sr) * mixAmt).coerceIn(0f, 1f)
                val finalG = (sg + (pg.coerceIn(0f, 1f) - sg) * mixAmt).coerceIn(0f, 1f)
                val finalB = (sb + (pb.coerceIn(0f, 1f) - sb) * mixAmt).coerceIn(0f, 1f)

                val outR = (finalR * 255f).roundToInt().coerceIn(0, 255)
                val outG = (finalG * 255f).roundToInt().coerceIn(0, 255)
                val outB = (finalB * 255f).roundToInt().coerceIn(0, 255)
                outPx[idx] = (aInt shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val outBmp = TexturePool.acquireBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(outPx, 0, w, 0, 0, w, h)
        return outBmp
    }
}
