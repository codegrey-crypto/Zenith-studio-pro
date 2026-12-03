package com.zenith.studio.data.repository

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Half
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class OnnxCutoutResult(
    val bitmap: Bitmap,
    val usedOnnxModel: Boolean,
    val inferenceSummary: String
)

/**
 * On-Device ONNX Runtime (`OrtSession`) Neural Background Segmentation Engine (`RMBG-1.4`,
 * `BiRefNet-ONNX`, `RMBG-2.0`) + Alpha Verification, Perimeter Flood-Fill Chroma-Distance
 * Fallback, and Flush Alpha Bounding-Box Trimmer.
 */
object OnDeviceBackgroundStripper {

    private val sessionLock = Any()
    private var cachedModelPath: String? = null
    private var cachedOrtSession: OrtSession? = null

    /**
     * Runs real ONNX Runtime neural segmentation using the downloaded [modelFile] (`.onnx`),
     * applying [customThreshold] (`10..100%`) and [featherRadiusPx] (`0..10px`) to the predicted
     * foreground probability map.
     */
    fun stripBackgroundWithOnnxModel(
        source: Bitmap,
        modelFile: File?,
        customThreshold: Float = 44f,
        featherRadiusPx: Float = 2.5f,
        engineMode: String = "birefnet_fp16"
    ): OnnxCutoutResult {
        if (modelFile != null && modelFile.exists() && modelFile.length() >= 1_000_000L) {
            val startMs = System.currentTimeMillis()
            val onnxAttempt = runCatching {
                runOnnxSegmentationMask(
                    source = source,
                    modelFile = modelFile,
                    customThreshold = customThreshold,
                    featherRadiusPx = featherRadiusPx,
                    engineMode = engineMode
                )
            }
            val onnxBmp = onnxAttempt.getOrNull()
            if (onnxBmp != null) {
                val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                return OnnxCutoutResult(
                    bitmap = onnxBmp,
                    usedOnnxModel = true,
                    inferenceSummary = "ONNX Runtime (${modelFile.name}) neural cutout in ${elapsedMs}ms (${onnxBmp.width}×${onnxBmp.height})"
                )
            }
        }
        val fallbackBmp = stripBackgroundToTransparent(
            source = source,
            forceStrip = true,
            customThreshold = customThreshold,
            featherRadiusPx = featherRadiusPx,
            engineMode = engineMode
        )
        return OnnxCutoutResult(
            bitmap = fallbackBmp,
            usedOnnxModel = false,
            inferenceSummary = "Chroma-matting cutout (${fallbackBmp.width}×${fallbackBmp.height})"
        )
    }

    private fun getOrCreateOrtSession(modelFile: File): OrtSession {
        synchronized(sessionLock) {
            val absPath = modelFile.absolutePath
            val existing = cachedOrtSession
            if (existing != null && cachedModelPath == absPath) {
                return existing
            }
            runCatching { existing?.close() }
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            }
            val session = env.createSession(absPath, opts)
            cachedModelPath = absPath
            cachedOrtSession = session
            return session
        }
    }

    private fun runOnnxSegmentationMask(
        source: Bitmap,
        modelFile: File,
        customThreshold: Float,
        featherRadiusPx: Float,
        engineMode: String
    ): Bitmap {
        val env = OrtEnvironment.getEnvironment()
        val session = getOrCreateOrtSession(modelFile)
        val inputName = session.inputNames.firstOrNull()
            ?: throw IllegalStateException("ONNX model has no input nodes")
        val inputTensorInfo = session.inputInfo[inputName]?.info as? TensorInfo

        val rawShape = inputTensorInfo?.shape ?: longArrayOf(1L, 3L, 1024L, 1024L)
        val isNhwc = rawShape.size == 4 && rawShape[3] == 3L
        val modelH = when {
            rawShape.size == 4 && !isNhwc && rawShape[2] in 128L..2048L -> rawShape[2].toInt()
            rawShape.size == 4 && isNhwc && rawShape[1] in 128L..2048L -> rawShape[1].toInt()
            else -> 1024
        }
        val modelW = when {
            rawShape.size == 4 && !isNhwc && rawShape[3] in 128L..2048L -> rawShape[3].toInt()
            rawShape.size == 4 && isNhwc && rawShape[2] in 128L..2048L -> rawShape[2].toInt()
            else -> 1024
        }
        val inputType = inputTensorInfo?.type ?: OnnxJavaType.FLOAT

        // Scale source bitmap to (modelW, modelH) for neural network input
        val scaledInput = if (source.width == modelW && source.height == modelH) {
            source
        } else {
            Bitmap.createScaledBitmap(source, modelW, modelH, true)
        }
        val inPixels = IntArray(modelW * modelH)
        scaledInput.getPixels(inPixels, 0, modelW, 0, 0, modelW, modelH)
        if (scaledInput !== source) {
            scaledInput.recycle()
        }

        // RMBG-1.4 uses (x/255 - 0.5) / 1.0; BiRefNet uses ImageNet mean/std
        val useImageNetNorm = engineMode == "birefnet_fp16" || engineMode == "bria_rmbg_20_ultra"
        val meanR = if (useImageNetNorm) 0.485f else 0.5f
        val meanG = if (useImageNetNorm) 0.456f else 0.5f
        val meanB = if (useImageNetNorm) 0.406f else 0.5f
        val stdR = if (useImageNetNorm) 0.229f else 1.0f
        val stdG = if (useImageNetNorm) 0.224f else 1.0f
        val stdB = if (useImageNetNorm) 0.225f else 1.0f

        val planeSize = modelW * modelH
        val totalElements = 3 * planeSize
        val tensorShape = if (isNhwc) {
            longArrayOf(1L, modelH.toLong(), modelW.toLong(), 3L)
        } else {
            longArrayOf(1L, 3L, modelH.toLong(), modelW.toLong())
        }

        val inputTensor: OnnxTensor = if (inputType == OnnxJavaType.FLOAT16) {
            val byteBuf = ByteBuffer.allocateDirect(totalElements * 2).order(ByteOrder.nativeOrder())
            val shortBuf = byteBuf.asShortBuffer()
            if (isNhwc) {
                for (i in 0 until planeSize) {
                    val px = inPixels[i]
                    val r = (((px shr 16) and 0xFF) / 255f - meanR) / stdR
                    val g = (((px shr 8) and 0xFF) / 255f - meanG) / stdG
                    val b = ((px and 0xFF) / 255f - meanB) / stdB
                    shortBuf.put(Half.toHalf(r))
                    shortBuf.put(Half.toHalf(g))
                    shortBuf.put(Half.toHalf(b))
                }
            } else {
                for (i in 0 until planeSize) {
                    val r = (((inPixels[i] shr 16) and 0xFF) / 255f - meanR) / stdR
                    shortBuf.put(Half.toHalf(r))
                }
                for (i in 0 until planeSize) {
                    val g = (((inPixels[i] shr 8) and 0xFF) / 255f - meanG) / stdG
                    shortBuf.put(Half.toHalf(g))
                }
                for (i in 0 until planeSize) {
                    val b = ((inPixels[i] and 0xFF) / 255f - meanB) / stdB
                    shortBuf.put(Half.toHalf(b))
                }
            }
            shortBuf.rewind()
            OnnxTensor.createTensor(env, shortBuf, tensorShape, OnnxJavaType.FLOAT16)
        } else {
            val floatBuf = FloatBuffer.allocate(totalElements)
            if (isNhwc) {
                for (i in 0 until planeSize) {
                    val px = inPixels[i]
                    floatBuf.put((((px shr 16) and 0xFF) / 255f - meanR) / stdR)
                    floatBuf.put((((px shr 8) and 0xFF) / 255f - meanG) / stdG)
                    floatBuf.put(((px and 0xFF) / 255f - meanB) / stdB)
                }
            } else {
                for (i in 0 until planeSize) {
                    floatBuf.put((((inPixels[i] shr 16) and 0xFF) / 255f - meanR) / stdR)
                }
                for (i in 0 until planeSize) {
                    floatBuf.put((((inPixels[i] shr 8) and 0xFF) / 255f - meanG) / stdG)
                }
                for (i in 0 until planeSize) {
                    floatBuf.put(((inPixels[i] and 0xFF) / 255f - meanB) / stdB)
                }
            }
            floatBuf.rewind()
            OnnxTensor.createTensor(env, floatBuf, tensorShape)
        }

        val maskFloats: FloatArray
        val maskW: Int
        val maskH: Int

        inputTensor.use { tensor ->
            session.run(mapOf(inputName to tensor)).use { results ->
                // BiRefNet and RMBG-1.4 may return multiple refinement heads; the first or last is full-res [1, 1, H, W]
                var chosenTensor: OnnxTensor? = null
                for (entry in results) {
                    val t = entry.value as? OnnxTensor ?: continue
                    val info = t.info as? TensorInfo ?: continue
                    val dims = info.shape.filter { it > 1L }
                    if (dims.size >= 2) {
                        chosenTensor = t
                        break
                    }
                }
                val outTensor = chosenTensor ?: (results[0] as? OnnxTensor)
                    ?: throw IllegalStateException("No valid ONNX output tensor")
                val outInfo = outTensor.info as TensorInfo
                val spatialDims = outInfo.shape.filter { it > 1L }
                maskH = if (spatialDims.size >= 2) spatialDims[spatialDims.size - 2].toInt() else modelH
                maskW = if (spatialDims.size >= 2) spatialDims[spatialDims.size - 1].toInt() else modelW
                val count = maskW * maskH
                maskFloats = FloatArray(count)

                if (outInfo.type == OnnxJavaType.FLOAT16) {
                    val sb = outTensor.shortBuffer
                    val limit = min(count, sb.remaining())
                    for (i in 0 until limit) {
                        maskFloats[i] = Half.toFloat(sb.get(i))
                    }
                } else {
                    val fb = outTensor.floatBuffer
                    val limit = min(count, fb.remaining())
                    for (i in 0 until limit) {
                        maskFloats[i] = fb.get(i)
                    }
                }
            }
        }

        // Check if output is raw logits (outside [0..1]) and apply sigmoid + min-max normalization
        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in maskFloats) {
            if (v.isFinite()) {
                if (v < minVal) minVal = v
                if (v > maxVal) maxVal = v
            }
        }
        val needsSigmoid = minVal < -0.05f || maxVal > 1.05f
        if (needsSigmoid) {
            minVal = Float.POSITIVE_INFINITY
            maxVal = Float.NEGATIVE_INFINITY
            for (i in maskFloats.indices) {
                val x = maskFloats[i].coerceIn(-20f, 20f)
                val sig = 1f / (1f + exp(-x))
                maskFloats[i] = sig
                if (sig < minVal) minVal = sig
                if (sig > maxVal) maxVal = sig
            }
        }
        val range = (maxVal - minVal).coerceAtLeast(1e-5f)
        for (i in maskFloats.indices) {
            maskFloats[i] = ((maskFloats[i] - minVal) / range).coerceIn(0f, 1f)
        }

        // Optional spatial box blur on the mask for feathering
        val smoothedMask = if (featherRadiusPx >= 0.8f) {
            val radius = featherRadiusPx.roundToInt().coerceIn(1, 6)
            val temp = FloatArray(maskFloats.size)
            for (y in 0 until maskH) {
                val y0 = max(0, y - radius)
                val y1 = min(maskH - 1, y + radius)
                for (x in 0 until maskW) {
                    val x0 = max(0, x - radius)
                    val x1 = min(maskW - 1, x + radius)
                    var sum = 0f
                    var cnt = 0
                    for (yy in y0..y1) {
                        val rowOff = yy * maskW
                        for (xx in x0..x1) {
                            sum += maskFloats[rowOff + xx]
                            cnt++
                        }
                    }
                    temp[y * maskW + x] = sum / cnt
                }
            }
            temp
        } else {
            maskFloats
        }

        // Bilinearly upsample mask to (source.width, source.height) and apply threshold & edge decontamination
        val srcW = source.width
        val srcH = source.height
        val outPixels = IntArray(srcW * srcH)
        source.getPixels(outPixels, 0, srcW, 0, 0, srcW, srcH)

        // Map customThreshold (10..100, default 44) to probability cutoff (0.08..0.88)
        val cutoff = (customThreshold / 100f).coerceIn(0.08f, 0.88f)
        val softHalfSpan = (0.06f + featherRadiusPx * 0.025f).coerceIn(0.04f, 0.32f)
        val lowCut = (cutoff - softHalfSpan).coerceAtLeast(0.01f)
        val highCut = (cutoff + softHalfSpan).coerceAtMost(0.99f)
        val invSpan = 1f / (highCut - lowCut).coerceAtLeast(0.01f)

        for (y in 0 until srcH) {
            val gy = (y.toFloat() / max(1, srcH - 1)) * (maskH - 1)
            val y0 = gy.toInt().coerceIn(0, maskH - 1)
            val y1 = min(maskH - 1, y0 + 1)
            val fy = gy - y0
            val row0 = y0 * maskW
            val row1 = y1 * maskW
            val outRow = y * srcW

            for (x in 0 until srcW) {
                val gx = (x.toFloat() / max(1, srcW - 1)) * (maskW - 1)
                val x0 = gx.toInt().coerceIn(0, maskW - 1)
                val x1 = min(maskW - 1, x0 + 1)
                val fx = gx - x0

                val p00 = smoothedMask[row0 + x0]
                val p10 = smoothedMask[row0 + x1]
                val p01 = smoothedMask[row1 + x0]
                val p11 = smoothedMask[row1 + x1]
                val top = p00 + (p10 - p00) * fx
                val bot = p01 + (p11 - p01) * fx
                val prob = top + (bot - top) * fy

                val origPx = outPixels[outRow + x]
                val origAlpha = origPx ushr 24
                if (origAlpha == 0 || prob <= lowCut) {
                    outPixels[outRow + x] = Color.TRANSPARENT
                } else if (prob >= highCut) {
                    outPixels[outRow + x] = origPx
                } else {
                    val t = ((prob - lowCut) * invSpan).coerceIn(0f, 1f)
                    val smoothT = t * t * (3f - 2f * t)
                    val newAlpha = (origAlpha * smoothT).roundToInt().coerceIn(0, 255)
                    outPixels[outRow + x] = (origPx and 0x00FFFFFF) or (newAlpha shl 24)
                }
            }
        }

        val outBmp = Bitmap.createBitmap(srcW, srcH, Bitmap.Config.ARGB_8888)
        outBmp.setHasAlpha(true)
        outBmp.setPixels(outPixels, 0, srcW, 0, 0, srcW, srcH)
        return trimTransparentMargins(outBmp)
    }

    /**
     * Checks whether [bitmap] already has genuine alpha-channel transparency at its corners
     * (and is not a flat RGB image or an opaque baked checkerboard).
     */
    fun hasGenuineTransparency(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val w = bitmap.width
        val h = bitmap.height
        if (w < 4 || h < 4) return false

        val sampleCoords = arrayOf(
            0 to 0,
            (w - 1) to 0,
            0 to (h - 1),
            (w - 1) to (h - 1),
            (w / 2) to 0,
            (w / 2) to (h - 1),
            0 to (h / 2),
            (w - 1) to (h / 2)
        )
        var transparentCornerCount = 0
        for ((sx, sy) in sampleCoords) {
            val alpha = bitmap.getPixel(sx, sy) ushr 24
            if (alpha < 250) {
                transparentCornerCount++
            }
        }
        return transparentCornerCount >= 2
    }

    /**
     * Strips solid or checkerboard backgrounds into true `Color.TRANSPARENT` (`ARGB_8888`)
     * using perimeter-seeded flood-fill + Euclidean RGB chroma-distance feathering,
     * then trims transparent outer margins so bounding boxes sit flush.
     */
    fun stripBackgroundToTransparent(
        source: Bitmap,
        forceStrip: Boolean = false,
        customThreshold: Float = 42f,
        featherRadiusPx: Float = 2.0f,
        engineMode: String = "balanced_modnet"
    ): Bitmap {
        val argb = if (source.config != Bitmap.Config.ARGB_8888 || !source.isMutable) {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            source
        }
        argb.setHasAlpha(true)

        val w = argb.width
        val h = argb.height
        if (w < 4 || h < 4) return argb

        val alreadyTransparent = hasGenuineTransparency(argb)
        if (alreadyTransparent && !forceStrip) {
            return trimTransparentMargins(argb)
        }

        val total = w * h
        val pixels = IntArray(total)
        argb.getPixels(pixels, 0, w, 0, 0, w, h)

        // Sample corner & edge patches to detect primary & secondary background colors
        // (supports both solid backdrops, studio gradients, and 2-tone baked checkerboards)
        val cornerIndices = intArrayOf(
            0,
            w - 1,
            (h - 1) * w,
            (h - 1) * w + (w - 1),
            w / 2,
            (h - 1) * w + (w / 2),
            (h / 2) * w,
            (h / 2) * w + (w - 1),
            min(8, h - 1) * w + min(8, w - 1),
            min(16, h - 1) * w + min(16, w - 1)
        )

        val bgPalette = mutableListOf<Int>()
        for (idx in cornerIndices) {
            val c = pixels[idx]
            val a = c ushr 24
            if (a >= 180) {
                if (bgPalette.none { colorDistance(it, c) < 18f }) {
                    bgPalette.add(c)
                }
            }
        }

        if (bgPalette.isEmpty()) {
            return trimTransparentMargins(argb)
        }

        val modeMultiplier = when (engineMode) {
            "rmbg_14_fp16", "studio_rmbg14" -> 1.05f
            "birefnet_fp16" -> 1.18f
            "bria_rmbg_20_ultra" -> 1.28f
            "lite_u2netp" -> 0.92f
            else -> 1.0f
        }
        val isHeavyBirefnetOrUltra = engineMode == "birefnet_fp16" || engineMode == "bria_rmbg_20_ultra"
        val hardThreshold = (customThreshold * modeMultiplier).coerceIn(10f, 130f)
        val softBand = (24f + featherRadiusPx * (if (isHeavyBirefnetOrUltra) 8f else 6f)).coerceIn(8f, 108f)
        val softThreshold = hardThreshold + softBand

        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        fun tryEnqueue(x: Int, y: Int) {
            val idx = y * w + x
            if (visited[idx]) return
            val px = pixels[idx]
            val alpha = px ushr 24
            if (alpha < 16) {
                visited[idx] = true
                queue[tail++] = idx
                return
            }
            val minDist = minPaletteDistance(px, bgPalette)
            if (minDist <= softThreshold) {
                visited[idx] = true
                queue[tail++] = idx
            }
        }

        // Seed BFS from all 4 outer borders
        for (x in 0 until w) {
            tryEnqueue(x, 0)
            tryEnqueue(x, h - 1)
        }
        for (y in 1 until h - 1) {
            tryEnqueue(0, y)
            tryEnqueue(w - 1, y)
        }

        while (head < tail) {
            val idx = queue[head++]
            val px = pixels[idx]
            val origAlpha = px ushr 24
            if (origAlpha < 16) {
                pixels[idx] = Color.TRANSPARENT
            } else {
                val dist = minPaletteDistance(px, bgPalette)
                if (dist <= hardThreshold) {
                    pixels[idx] = Color.TRANSPARENT
                } else if (dist < softThreshold) {
                    // Feather alpha along the foreground boundary + color defringe for BiRefNet / RMBG-2.0
                    val ramp = ((dist - hardThreshold) / (softThreshold - hardThreshold)).coerceIn(0f, 1f)
                    val smoothRamp = ramp * ramp * (3f - 2f * ramp)
                    val newAlpha = (origAlpha * smoothRamp).roundToInt().coerceIn(0, 255)
                    if (isHeavyBirefnetOrUltra && bgPalette.isNotEmpty() && newAlpha in 8..240) {
                        val bgRef = bgPalette[0]
                        val bgR = (bgRef shr 16) and 0xFF
                        val bgG = (bgRef shr 8) and 0xFF
                        val bgB = bgRef and 0xFF
                        val fgWeight = smoothRamp.coerceIn(0.25f, 1f)
                        val rClean = (((px shr 16) and 0xFF) - bgR * (1f - fgWeight)) / fgWeight
                        val gClean = (((px shr 8) and 0xFF) - bgG * (1f - fgWeight)) / fgWeight
                        val bClean = ((px and 0xFF) - bgB * (1f - fgWeight)) / fgWeight
                        val rc = rClean.roundToInt().coerceIn(0, 255)
                        val gc = gClean.roundToInt().coerceIn(0, 255)
                        val bc = bClean.roundToInt().coerceIn(0, 255)
                        pixels[idx] = (newAlpha shl 24) or (rc shl 16) or (gc shl 8) or bc
                    } else {
                        pixels[idx] = (px and 0x00FFFFFF) or (newAlpha shl 24)
                    }
                }
            }

            // Expand flood fill only from pixels well within background tolerance
            val dist = minPaletteDistance(px, bgPalette)
            if (origAlpha < 16 || dist <= hardThreshold + (if (isHeavyBirefnetOrUltra) 16f else 10f)) {
                val x = idx % w
                val y = idx / w
                if (x > 0) tryEnqueue(x - 1, y)
                if (x < w - 1) tryEnqueue(x + 1, y)
                if (y > 0) tryEnqueue(x, y - 1)
                if (y < h - 1) tryEnqueue(x, y + 1)
            }
        }

        // Spatial alpha-channel matting pass when featherRadiusPx >= 1f
        val radiusInt = featherRadiusPx.roundToInt().coerceIn(0, 8)
        if (radiusInt >= 1) {
            val alphaCopy = IntArray(total) { pixels[it] ushr 24 }
            for (y in radiusInt until (h - radiusInt)) {
                val rowOff = y * w
                for (x in radiusInt until (w - radiusInt)) {
                    val idx = rowOff + x
                    val centerA = alphaCopy[idx]
                    if (centerA in 1..254) {
                        var sumA = 0
                        var count = 0
                        for (dy in -1..1) {
                            val rOff = (y + dy) * w
                            for (dx in -1..1) {
                                sumA += alphaCopy[rOff + x + dx]
                                count++
                            }
                        }
                        val avgA = (sumA / count).coerceIn(0, 255)
                        pixels[idx] = (pixels[idx] and 0x00FFFFFF) or (avgA shl 24)
                    }
                }
            }
        }

        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setHasAlpha(true)
        outBmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return trimTransparentMargins(outBmp)
    }

    /**
     * Crops empty transparent outer borders (`alpha <= 10`) so the non-transparent content
     * fills 100% of the returned Bitmap dimensions for flush selection handles.
     */
    fun trimTransparentMargins(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 4 || h <= 4 || !source.hasAlpha()) return source

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val alpha = pixels[rowOffset + x] ushr 24
                if (alpha > 10) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) return source
        val cropW = (maxX - minX + 1).coerceAtLeast(1)
        val cropH = (maxY - minY + 1).coerceAtLeast(1)
        if (minX == 0 && minY == 0 && cropW == w && cropH == h) {
            return source
        }

        return runCatching {
            com.zenith.studio.domain.rendering.BitmapBoundsGuard.safeCreateSubBitmap(source, minX, minY, cropW, cropH).also {
                it.setHasAlpha(true)
            }
        }.getOrDefault(source)
    }

    private fun minPaletteDistance(color: Int, palette: List<Int>): Float {
        var best = Float.MAX_VALUE
        for (i in palette.indices) {
            val d = colorDistance(color, palette[i])
            if (d < best) best = d
        }
        return best
    }

    private fun colorDistance(c1: Int, c2: Int): Float {
        val dr = ((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF)
        val dg = ((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF)
        val db = (c1 and 0xFF) - (c2 and 0xFF)
        return sqrt((dr * dr + dg * dg + db * db).toFloat())
    }
}
