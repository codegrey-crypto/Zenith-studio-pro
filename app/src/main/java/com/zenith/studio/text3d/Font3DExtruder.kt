package com.zenith.studio.text3d

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.core.content.res.ResourcesCompat
import androidx.graphics.path.PathIterator
import androidx.graphics.path.PathSegment
import com.zenithstudio.text.OpenTypeHeaderParser
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Centered 3D triangle mesh for extruded typography with:
 * - Upright Y-up orientation centered around (0, 0, 0)
 * - Dual-zone triangle groups: [0 until faceIndexCount] = Front & Back Faces (Group 0),
 *   [faceIndexCount until indices.size] = Extruded Sides & Bevels (Group 1)
 * - Per-vertex [innerRimFlags] (`1f` on stepped Inner Bevel / Inset Rim ledge, `0f` elsewhere)
 * - Exact bounding-box normalized `[0, 1]` UVs (`u=0..1` left-to-right, `v=0..1` top-to-bottom)
 *   so imported phone photos map cleanly across the text bounding box.
 */
class Text3DMesh(
    val positions: FloatArray,     // [x0, y0, z0, ...]
    val normals: FloatArray,       // [nx0, ny0, nz0, ...]
    val uvs: FloatArray,           // [u0, v0, ...] normalized [0, 1]
    val indices: IntArray,         // [faceIndices..., bevelIndices...]
    val faceIndexCount: Int = indices.size,
    val innerRimFlags: FloatArray = FloatArray(positions.size / 3)
) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3
    val bevelIndexCount: Int get() = (indices.size - faceIndexCount).coerceAtLeast(0)
    val isEmpty: Boolean get() = indices.size < 3
}

data class Point2D(val x: Float, val y: Float)

data class ImportedFontResult(
    val filePath: String,
    val displayName: String
)

/**
 * 100% Offline Font-to-3D Extrusion Engine optimized for budget Android GPUs.
 *
 * Key geometry hygiene guarantees:
 * - Strips redundant collinear vertices and tiny micro-segments so `ZENITH 3D` stays cleanly
 *   under 4,000 triangles at default `curveSegments = 4`, `bevelSegments = 3`.
 * - Dynamically clamps `bevelSize <= 0.025 * avgGlyphHeight` and `bevelThickness <= 0.040 * avgGlyphHeight`,
 *   plus per-vertex reflex-corner edge-length clamping so bold fonts (Montserrat, Oswald) NEVER
 *   self-intersect or produce dark overlapping cutouts on `H`, `N`, `M`, `A`, `E`, or `3`.
 * - Enforces canonical CCW outer contours / CW holes and verifies geometric face normal alignment
 *   so zero triangles render inverted or missing.
 */
object Font3DExtruder {

    private const val REFERENCE_FONT_PX = 160f

    fun importLocalFontFile(context: Context, uri: Uri): ImportedFontResult {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalArgumentException("Could not open selected font file.")
        if (rawBytes.size < 32) {
            throw IllegalArgumentException("Font file is empty or corrupted.")
        }
        val fontsDir = File(context.filesDir, "text3d_imported_fonts").apply { mkdirs() }
        val safeBase = (uri.lastPathSegment ?: "custom_font")
            .substringAfterLast('/')
            .substringAfterLast(':')
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { "custom_font.ttf" }
        val ext = if (safeBase.lowercase().endsWith(".otf")) ".otf" else ".ttf"
        val outFile = File(fontsDir, "font_${System.currentTimeMillis()}_${safeBase.substringBeforeLast('.')}$ext")
        outFile.writeBytes(rawBytes)

        if (!OpenTypeHeaderParser.isValidFontFile(outFile)) {
            outFile.delete()
            throw IllegalArgumentException("Unsupported or corrupted font file. Please select a valid .TTF or .OTF font.")
        }
        val loadedTypeface = runCatching { Typeface.createFromFile(outFile) }.getOrNull()
        if (loadedTypeface == null) {
            outFile.delete()
            throw IllegalArgumentException("Android font engine rejected this .TTF/.OTF file.")
        }
        val meta = OpenTypeHeaderParser.parseFontFile(outFile)
        return ImportedFontResult(
            filePath = outFile.absolutePath,
            displayName = meta.familyName.ifBlank { safeBase.substringBeforeLast('.') }
        )
    }

    fun resolveTypeface(context: Context, fontId: String, customFontPath: String?): Typeface {
        if (!customFontPath.isNullOrBlank()) {
            val file = File(customFontPath)
            if (file.exists() && OpenTypeHeaderParser.isValidFontFile(file)) {
                runCatching { Typeface.createFromFile(file) }.getOrNull()?.let { return it }
            }
        }
        val bundled = BUNDLED_3D_FONTS.firstOrNull { it.id == fontId } ?: BUNDLED_3D_FONTS.first()
        return runCatching {
            ResourcesCompat.getFont(context, bundled.fontResId)
        }.getOrNull() ?: Typeface.DEFAULT_BOLD
    }

    fun buildExtrudedTextMesh(
        context: Context,
        state: Text3DStudioState,
        isInteractiveDrag: Boolean = false,
        isExport: Boolean = false,
        isCancelled: () -> Boolean = { false }
    ): Text3DMesh {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("3D text extrusion superseded")
        val rawText = state.text
        if (rawText.isBlank()) {
            return Text3DMesh(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0), 0, FloatArray(0))
        }

        val effectiveExport = isExport || com.zenith.studio.engine.RenderPipelineController.isExporting()
        val typeface = resolveTypeface(context, state.fontId, state.customFontPath)
        val baseCurveSegments = when {
            effectiveExport -> state.curveSegments.coerceIn(3, 10)
            isInteractiveDrag -> min(state.curveSegments, 3).coerceAtLeast(3)
            state.performanceMode == Text3DPerformanceMode.ECO -> min(state.curveSegments, 5).coerceAtLeast(3)
            else -> state.curveSegments.coerceIn(3, 10)
        }
        val effectiveCurveSegments = com.zenith.studio.engine.DeviceTierProfiler.resolveThreeDSegments(
            baseSegments = baseCurveSegments,
            minSegments = 3,
            isExport = effectiveExport
        )
        val baseBevelSegments = when {
            !state.bevelEnabled || state.bevelThickness <= 0.0005f || state.bevelSize <= 0.0005f -> 0
            effectiveExport -> state.bevelSegments.coerceIn(1, 6)
            isInteractiveDrag -> min(state.bevelSegments, 2).coerceAtLeast(1)
            state.performanceMode == Text3DPerformanceMode.ECO -> {
                val ecoCap = if (state.shaderMode == Text3DShaderMode.LIQUID_CHROME) 5 else 3
                min(state.bevelSegments, ecoCap).coerceAtLeast(1)
            }
            else -> state.bevelSegments.coerceIn(1, 6)
        }
        val effectiveBevelSegments = if (baseBevelSegments == 0) {
            0
        } else {
            com.zenith.studio.engine.DeviceTierProfiler.resolveThreeDSegments(
                baseSegments = baseBevelSegments,
                minSegments = 1,
                isExport = effectiveExport
            )
        }

        val contours = extractTextContours2D(
            text = rawText,
            typeface = typeface,
            letterSpacingEm = state.letterSpacing,
            lineHeightMultiplier = state.lineHeight,
            alignment = state.alignment,
            curveSegments = effectiveCurveSegments,
            isCancelled = isCancelled
        )

        if (isCancelled()) throw kotlinx.coroutines.CancellationException("3D text extrusion superseded")
        if (contours.isEmpty()) {
            return Text3DMesh(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0), 0, FloatArray(0))
        }

        return extrudeContoursToMesh(
            rawContours = contours,
            extrusionDepth = state.extrusionDepth,
            bevelThickness = if (effectiveBevelSegments > 0) state.bevelThickness else 0f,
            bevelSize = if (effectiveBevelSegments > 0) state.bevelSize else 0f,
            bevelSegments = effectiveBevelSegments,
            innerBevelEnabled = state.innerBevel.enabled,
            innerBevelDepth = state.innerBevel.depth,
            isCancelled = isCancelled
        )
    }

    internal fun extractTextContours2D(
        text: String,
        typeface: Typeface,
        letterSpacingEm: Float,
        lineHeightMultiplier: Float,
        alignment: Text3DAlignment,
        curveSegments: Int,
        isCancelled: () -> Boolean = { false }
    ): List<List<Point2D>> {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = REFERENCE_FONT_PX
            letterSpacing = letterSpacingEm.coerceIn(-0.12f, 0.50f)
        }

        val lines = text.split("\n")
        val fm = paint.fontMetrics
        val baseLineAdvance = ((fm.descent - fm.ascent) * lineHeightMultiplier.coerceIn(0.75f, 2.2f))
            .coerceAtLeast(REFERENCE_FONT_PX * 0.75f)

        val lineWidths = FloatArray(lines.size) { idx ->
            val l = lines[idx]
            if (l.isEmpty()) 0f else paint.measureText(l)
        }
        val maxLineW = lineWidths.maxOrNull()?.coerceAtLeast(1f) ?: 1f

        val allRings = ArrayList<List<Point2D>>(32)
        val glyphPath = Path()
        val unifiedPath = Path()

        for (lineIdx in lines.indices) {
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("3D text extrusion superseded")
            val line = lines[lineIdx]
            if (line.isBlank()) continue

            val startX = when (alignment) {
                Text3DAlignment.LEFT -> 0f
                Text3DAlignment.CENTER -> (maxLineW - lineWidths[lineIdx]) * 0.5f
                Text3DAlignment.RIGHT -> maxLineW - lineWidths[lineIdx]
            }
            val baselineY = lineIdx * baseLineAdvance

            glyphPath.reset()
            paint.getTextPath(line, 0, line.length, startX, baselineY, glyphPath)
            // Variable Google Fonts (Montserrat, Space Grotesk, Oswald) often contain overlapping
            // internal stroke contours on N, H, M, E, Z. Skia Path.op(UNION) dissolves self-intersections
            // cleanly into manifold non-overlapping outer shells and holes before flattening.
            val pathToFlatten = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                unifiedPath.reset()
                val ok = runCatching {
                    unifiedPath.op(glyphPath, glyphPath, Path.Op.UNION) && !unifiedPath.isEmpty
                }.getOrDefault(false)
                if (ok) unifiedPath else glyphPath
            } else {
                glyphPath
            }
            val lineRings = flattenPathToContours(pathToFlatten, curveSegments, isCancelled)
            allRings.addAll(lineRings)
        }
        return allRings
    }

    private fun flattenPathToContours(
        path: Path,
        curveSegments: Int,
        isCancelled: () -> Boolean = { false }
    ): List<List<Point2D>> {
        val rings = ArrayList<List<Point2D>>()
        var current = ArrayList<Point2D>()
        val iter = PathIterator(path, PathIterator.ConicEvaluation.AsQuadratics, 1.0f)
        val pts = FloatArray(8)
        val segs = curveSegments.coerceIn(3, 10)
        // Minimum spacing in 160px font space prevents micro-edges that explode triangle count & miters
        val minStepPx = 2.4f

        fun pushPoint(px: Float, py: Float) {
            val yUp = -py
            val prev = current.lastOrNull()
            if (prev == null || hypot(px - prev.x, yUp - prev.y) >= minStepPx) {
                current.add(Point2D(px, yUp))
            }
        }

        fun finishRing() {
            if (current.size >= 3) {
                val first = current.first()
                val last = current.last()
                if (hypot(first.x - last.x, first.y - last.y) < minStepPx) {
                    current.removeAt(current.lastIndex)
                }
                if (current.size >= 3 && abs(signedArea(current)) > 4.0f) {
                    val cleaned = removeCollinearAndDuplicates(current, minDist = 1.8f, collinearSinTol = 0.018f)
                    if (cleaned.size >= 3 && abs(signedArea(cleaned)) > 4.0f) {
                        rings.add(cleaned)
                    }
                }
            }
            current = ArrayList()
        }

        while (iter.hasNext()) {
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("3D text extrusion superseded")
            when (iter.next(pts, 0)) {
                PathSegment.Type.Move -> {
                    finishRing()
                    pushPoint(pts[0], pts[1])
                }
                PathSegment.Type.Line -> {
                    pushPoint(pts[2], pts[3])
                }
                PathSegment.Type.Quadratic -> {
                    val x0 = pts[0]; val y0 = pts[1]
                    val cx = pts[2]; val cy = pts[3]
                    val x1 = pts[4]; val y1 = pts[5]
                    // Adaptive sub-count: short tiny curves don't need full segs
                    val chord = hypot(x1 - x0, y1 - y0)
                    val localSegs = when {
                        chord < 6f -> 1
                        chord < 16f -> min(segs, 2)
                        else -> segs
                    }
                    for (s in 1..localSegs) {
                        val t = s.toFloat() / localSegs
                        val inv = 1f - t
                        val qx = inv * inv * x0 + 2f * inv * t * cx + t * t * x1
                        val qy = inv * inv * y0 + 2f * inv * t * cy + t * t * y1
                        pushPoint(qx, qy)
                    }
                }
                PathSegment.Type.Cubic -> {
                    val x0 = pts[0]; val y0 = pts[1]
                    val c1x = pts[2]; val c1y = pts[3]
                    val c2x = pts[4]; val c2y = pts[5]
                    val x1 = pts[6]; val y1 = pts[7]
                    val chord = hypot(x1 - x0, y1 - y0)
                    val localSegs = when {
                        chord < 6f -> 1
                        chord < 16f -> min(segs, 2)
                        else -> segs
                    }
                    for (s in 1..localSegs) {
                        val t = s.toFloat() / localSegs
                        val inv = 1f - t
                        val bx = inv * inv * inv * x0 + 3f * inv * inv * t * c1x + 3f * inv * t * t * c2x + t * t * t * x1
                        val by = inv * inv * inv * y0 + 3f * inv * inv * t * c1y + 3f * inv * t * t * c2y + t * t * t * y1
                        pushPoint(bx, by)
                    }
                }
                PathSegment.Type.Close -> {
                    finishRing()
                }
                else -> Unit
            }
        }
        finishRing()
        return rings
    }

    /**
     * Pure-Kotlin 2D Contour-to-3D Beveled Dual-Zone Mesh Extruder (directly unit-testable on JVM).
     *
     * Dynamically clamps `bevelSize` to `<= 0.025 * avgGlyphHeight` and `bevelThickness` to
     * `<= 0.040 * avgGlyphHeight`, plus per-vertex reflex edge-length clamping, preventing
     * overlapping/self-intersecting cutouts on bold glyphs (`H`, `N`, `M`, `A`, `E`, `3`).
     */
    fun extrudeContoursToMesh(
        rawContours: List<List<Point2D>>,
        extrusionDepth: Float,
        bevelThickness: Float,
        bevelSize: Float,
        bevelSegments: Int,
        innerBevelEnabled: Boolean = false,
        innerBevelDepth: Float = 0.024f,
        isCancelled: () -> Boolean = { false }
    ): Text3DMesh {
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("3D text extrusion superseded")
        val valid = rawContours
            .map { removeCollinearAndDuplicates(it, minDist = 1e-4f, collinearSinTol = 0.012f) }
            .filter { it.size >= 3 && abs(signedArea(it)) > 1e-3f }
        if (valid.isEmpty()) {
            return Text3DMesh(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0), 0, FloatArray(0))
        }

        // Compute global 2D bounds to normalize into [-0.86, +0.86] width/height before extrusion
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (ring in valid) {
            for (p in ring) {
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }
        }
        val spanX = (maxX - minX).coerceAtLeast(1e-3f)
        val spanY = (maxY - minY).coerceAtLeast(1e-3f)
        val maxSpan = max(spanX, spanY)
        val normScale = 1.72f / maxSpan
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f

        val normalizedRings = valid.map { ring ->
            ring.map { Point2D((it.x - cx) * normScale, (it.y - cy) * normScale) }
        }

        // Classify outer shells vs inner holes via point-in-polygon nesting depth (even-odd rule)
        val ringAreas = normalizedRings.map { abs(signedArea(it)) }
        val parents = IntArray(normalizedRings.size) { -1 }
        val depths = IntArray(normalizedRings.size)

        for (i in normalizedRings.indices) {
            val testPt = normalizedRings[i].first()
            var depth = 0
            var bestParent = -1
            var bestParentArea = Float.POSITIVE_INFINITY
            for (j in normalizedRings.indices) {
                if (i == j) continue
                if (ringAreas[j] > ringAreas[i] && isPointInPolygon(testPt, normalizedRings[j])) {
                    depth++
                    if (ringAreas[j] < bestParentArea) {
                        bestParentArea = ringAreas[j]
                        bestParent = j
                    }
                }
            }
            depths[i] = depth
            parents[i] = bestParent
        }

        data class PolygonWithHoles(val outer: List<Point2D>, val holes: List<List<Point2D>>)
        val shapes = ArrayList<PolygonWithHoles>()
        val outerHeights = ArrayList<Float>()

        for (i in normalizedRings.indices) {
            if (depths[i] % 2 == 0) {
                val outerCcw = ensureWinding(normalizedRings[i], wantCcw = true)
                var rMinY = Float.POSITIVE_INFINITY
                var rMaxY = Float.NEGATIVE_INFINITY
                for (p in outerCcw) {
                    if (p.y < rMinY) rMinY = p.y
                    if (p.y > rMaxY) rMaxY = p.y
                }
                outerHeights.add((rMaxY - rMinY).coerceAtLeast(0.05f))

                val childHoles = ArrayList<List<Point2D>>()
                for (h in normalizedRings.indices) {
                    if (parents[h] == i && depths[h] % 2 == 1) {
                        childHoles.add(ensureWinding(normalizedRings[h], wantCcw = false))
                    }
                }
                shapes.add(PolygonWithHoles(outerCcw, childHoles))
            }
        }

        // Dynamic font-size-relative bevel clamping:
        // keeps narrow acute V-notches on N, M, A, H, E razor-sharp with zero wall crossover
        val avgGlyphHeight = if (outerHeights.isNotEmpty()) {
            val sorted = outerHeights.sorted()
            sorted[sorted.size / 2].coerceIn(0.15f, 1.72f)
        } else 0.65f

        val maxSafeBevelSize = 0.018f * avgGlyphHeight
        val maxSafeBevelThick = 0.036f * avgGlyphHeight

        val halfDepth = extrusionDepth.coerceIn(0.02f, 1.40f) * 0.5f
        val bSteps = bevelSegments.coerceIn(0, 6)
        val bThick = if (bSteps > 0) bevelThickness.coerceIn(0f, maxSafeBevelThick) else 0f
        val bSize = if (bSteps > 0) bevelSize.coerceIn(0f, maxSafeBevelSize) else 0f
        val safeInnerDepth = if (innerBevelEnabled) {
            innerBevelDepth.coerceIn(0.005f, maxSafeBevelThick * 0.85f)
        } else 0f

        val positions = ArrayList<Float>(3072)
        val normals = ArrayList<Float>(3072)
        val uvs = ArrayList<Float>(2048)
        val innerRimFlags = ArrayList<Float>(1024)
        val faceIndices = ArrayList<Int>(1536)
        val bevelIndices = ArrayList<Int>(3072)

        fun addVertex(
            x: Float,
            y: Float,
            z: Float,
            nx: Float,
            ny: Float,
            nz: Float,
            isInnerRim: Float = 0f
        ): Int {
            val idx = positions.size / 3
            positions.add(x); positions.add(y); positions.add(z)
            normals.add(nx); normals.add(ny); normals.add(nz)
            uvs.add(0f); uvs.add(0f)
            innerRimFlags.add(isInnerRim)
            return idx
        }

        for (shape in shapes) {
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("3D text extrusion superseded")
            // Battle-tested Mapbox Earcut triangulation (same algorithm as Three.js / 3daistudio.com):
            // zero exterior bridging across open air gaps on concave glyphs (N, H, M, E, Z).
            val (mergedPoly, capTris) = EarcutTriangulator.triangulate(shape.outer, shape.holes)

            val frontCapZ = halfDepth + bThick
            val backCapZ = -(halfDepth + bThick)

            // GROUP 0: Front Cap (+Z normal, CCW) & Back Cap (-Z normal, CW)
            if (capTris.size >= 3) {
                val frontBase = positions.size / 3
                for (p in mergedPoly) {
                    addVertex(p.x, p.y, frontCapZ, 0f, 0f, 1f, 0f)
                }
                var k = 0
                while (k + 2 < capTris.size) {
                    val a = frontBase + capTris[k]
                    val b = frontBase + capTris[k + 1]
                    val c = frontBase + capTris[k + 2]
                    // Verify +Z winding on every cap triangle so none render inverted
                    val ax = positions[a * 3]; val ay = positions[a * 3 + 1]
                    val bx = positions[b * 3]; val by = positions[b * 3 + 1]
                    val cxP = positions[c * 3]; val cyP = positions[c * 3 + 1]
                    if ((bx - ax) * (cyP - ay) - (by - ay) * (cxP - ax) >= 0f) {
                        faceIndices.add(a); faceIndices.add(b); faceIndices.add(c)
                    } else {
                        faceIndices.add(a); faceIndices.add(c); faceIndices.add(b)
                    }
                    k += 3
                }

                val backBase = positions.size / 3
                for (p in mergedPoly) {
                    addVertex(p.x, p.y, backCapZ, 0f, 0f, -1f, 0f)
                }
                k = 0
                while (k + 2 < capTris.size) {
                    val a = backBase + capTris[k]
                    val b = backBase + capTris[k + 1]
                    val c = backBase + capTris[k + 2]
                    val ax = positions[a * 3]; val ay = positions[a * 3 + 1]
                    val bx = positions[b * 3]; val by = positions[b * 3 + 1]
                    val cxP = positions[c * 3]; val cyP = positions[c * 3 + 1]
                    if ((bx - ax) * (cyP - ay) - (by - ay) * (cxP - ax) >= 0f) {
                        faceIndices.add(a); faceIndices.add(c); faceIndices.add(b)
                    } else {
                        faceIndices.add(a); faceIndices.add(b); faceIndices.add(c)
                    }
                    k += 3
                }
            }

            // GROUP 1: Safe Clamped Extrusion & Rounded Bevel around Outer Ring and Hole Rings
            val contourRings = buildList {
                add(shape.outer)
                addAll(shape.holes)
            }

            for (ring in contourRings) {
                val n = ring.size
                if (n < 3) continue
                val (vertNormals2D, maxSafeOffsetPerVert) = computeSafeOutwardNormalsAndLimits(ring)

                data class ProfileRingSpec(
                    val offset2D: Float,
                    val z: Float,
                    val normalZWeight: Float,
                    val normalXYWeight: Float,
                    val isInnerRim: Float = 0f
                )
                val profile = ArrayList<ProfileRingSpec>(bSteps * 2 + 5)

                if (innerBevelEnabled && safeInnerDepth > 0.001f) {
                    val lipWidth = (safeInnerDepth * 0.55f).coerceAtMost(maxSafeBevelSize * 0.85f)
                    val lipZ = frontCapZ + safeInnerDepth * 0.50f
                    profile.add(ProfileRingSpec(-lipWidth * 0.30f, frontCapZ, 0.30f, -0.95f, 1.0f))
                    profile.add(ProfileRingSpec(0f, lipZ, 0.92f, 0.38f, 1.0f))
                    profile.add(ProfileRingSpec(lipWidth * 0.40f, frontCapZ + safeInnerDepth * 0.18f, 0.58f, 0.81f, 1.0f))
                }

                if (bSteps > 0 && (bSize > 1e-4f || bThick > 1e-4f)) {
                    for (s in 0..bSteps) {
                        val angle = (s.toFloat() / bSteps) * (PI.toFloat() * 0.5f)
                        val offset = sin(angle) * bSize
                        val z = halfDepth + cos(angle) * bThick
                        profile.add(ProfileRingSpec(offset, z, cos(angle), sin(angle), 0f))
                    }
                    for (s in 0..bSteps) {
                        val angle = (s.toFloat() / bSteps) * (PI.toFloat() * 0.5f)
                        val offset = cos(angle) * bSize
                        val z = -halfDepth - sin(angle) * bThick
                        profile.add(ProfileRingSpec(offset, z, -sin(angle), cos(angle), 0f))
                    }
                } else {
                    profile.add(ProfileRingSpec(0f, halfDepth, 0f, 1f, 0f))
                    profile.add(ProfileRingSpec(0f, -halfDepth, 0f, 1f, 0f))
                }

                for (rIdx in 0 until profile.size - 1) {
                    if (isCancelled()) throw kotlinx.coroutines.CancellationException("3D text extrusion superseded")
                    val prA = profile[rIdx]
                    val prB = profile[rIdx + 1]

                    for (i in 0 until n) {
                        val next = (i + 1) % n
                        val p0 = ring[i]
                        val p1 = ring[next]
                        val n0 = vertNormals2D[i]
                        val n1 = vertNormals2D[next]

                        val ex = p1.x - p0.x
                        val ey = p1.y - p0.y
                        val elen = hypot(ex, ey).coerceAtLeast(1e-5f)
                        val edgeNx = ey / elen
                        val edgeNy = -ex / elen

                        // Smooth normals only on curves; crisp crease normals on sharp 90° letter corners
                        val dot0 = n0.x * edgeNx + n0.y * edgeNy
                        val dot1 = n1.x * edgeNx + n1.y * edgeNy
                        val useSmooth0 = dot0 > 0.72f
                        val useSmooth1 = dot1 > 0.72f

                        val s0x = if (useSmooth0) n0.x else edgeNx
                        val s0y = if (useSmooth0) n0.y else edgeNy
                        val s1x = if (useSmooth1) n1.x else edgeNx
                        val s1y = if (useSmooth1) n1.y else edgeNy

                        fun norm3(xyX: Float, xyY: Float, xyW: Float, zW: Float): Triple<Float, Float, Float> {
                            val vx = xyX * xyW
                            val vy = xyY * xyW
                            val vz = zW
                            val l = sqrt(vx * vx + vy * vy + vz * vz).coerceAtLeast(1e-5f)
                            return Triple(vx / l, vy / l, vz / l)
                        }

                        val (nA0x, nA0y, nA0z) = norm3(s0x, s0y, prA.normalXYWeight, prA.normalZWeight)
                        val (nA1x, nA1y, nA1z) = norm3(s1x, s1y, prA.normalXYWeight, prA.normalZWeight)
                        val (nB0x, nB0y, nB0z) = norm3(s0x, s0y, prB.normalXYWeight, prB.normalZWeight)
                        val (nB1x, nB1y, nB1z) = norm3(s1x, s1y, prB.normalXYWeight, prB.normalZWeight)

                        // Per-vertex safe offset clamp prevents reflex corners on H/N/M/A from crossing
                        val offA0 = prA.offset2D.coerceIn(-maxSafeOffsetPerVert[i], maxSafeOffsetPerVert[i])
                        val offA1 = prA.offset2D.coerceIn(-maxSafeOffsetPerVert[next], maxSafeOffsetPerVert[next])
                        val offB0 = prB.offset2D.coerceIn(-maxSafeOffsetPerVert[i], maxSafeOffsetPerVert[i])
                        val offB1 = prB.offset2D.coerceIn(-maxSafeOffsetPerVert[next], maxSafeOffsetPerVert[next])

                        val idxA0 = addVertex(p0.x + n0.x * offA0, p0.y + n0.y * offA0, prA.z, nA0x, nA0y, nA0z, prA.isInnerRim)
                        val idxA1 = addVertex(p1.x + n1.x * offA1, p1.y + n1.y * offA1, prA.z, nA1x, nA1y, nA1z, prA.isInnerRim)
                        val idxB0 = addVertex(p0.x + n0.x * offB0, p0.y + n0.y * offB0, prB.z, nB0x, nB0y, nB0z, prB.isInnerRim)
                        val idxB1 = addVertex(p1.x + n1.x * offB1, p1.y + n1.y * offB1, prB.z, nB1x, nB1y, nB1z, prB.isInnerRim)

                        // Emit outward CCW triangles, verifying alignment with outward vertex normal
                        emitAlignedTriangle(positions, normals, bevelIndices, idxA0, idxB0, idxB1)
                        emitAlignedTriangle(positions, normals, bevelIndices, idxA0, idxB1, idxA1)
                    }
                }
            }
        }

        val totalIndicesCount = faceIndices.size + bevelIndices.size
        if (positions.size < 9 || totalIndicesCount < 3) {
            return Text3DMesh(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0), 0, FloatArray(0))
        }

        val posArr = positions.toFloatArray()
        val uvArr = uvs.toFloatArray()
        centerBoundingBoxAndNormalizeUvsInPlace(posArr, uvArr)

        val combinedIndices = IntArray(totalIndicesCount)
        for (i in faceIndices.indices) combinedIndices[i] = faceIndices[i]
        val offset = faceIndices.size
        for (i in bevelIndices.indices) combinedIndices[offset + i] = bevelIndices[i]

        return Text3DMesh(
            positions = posArr,
            normals = normals.toFloatArray(),
            uvs = uvArr,
            indices = combinedIndices,
            faceIndexCount = faceIndices.size,
            innerRimFlags = innerRimFlags.toFloatArray()
        )
    }

    /**
     * Ensures every emitted side/bevel triangle's geometric winding matches its outward normal,
     * eliminating inverted faces when single-pass front-side culling is enabled.
     */
    private fun emitAlignedTriangle(
        positions: ArrayList<Float>,
        normals: ArrayList<Float>,
        outIndices: ArrayList<Int>,
        i0: Int,
        i1: Int,
        i2: Int
    ) {
        val ax = positions[i0 * 3]; val ay = positions[i0 * 3 + 1]; val az = positions[i0 * 3 + 2]
        val bx = positions[i1 * 3]; val by = positions[i1 * 3 + 1]; val bz = positions[i1 * 3 + 2]
        val cx = positions[i2 * 3]; val cy = positions[i2 * 3 + 1]; val cz = positions[i2 * 3 + 2]

        val ux = bx - ax; val uy = by - ay; val uz = bz - az
        val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        val gx = uy * vz - uz * vy
        val gy = uz * vx - ux * vz
        val gz = ux * vy - uy * vx
        val areaSq = gx * gx + gy * gy + gz * gz
        if (areaSq < 1e-12f) return

        val nx = normals[i0 * 3] + normals[i1 * 3] + normals[i2 * 3]
        val ny = normals[i0 * 3 + 1] + normals[i1 * 3 + 1] + normals[i2 * 3 + 1]
        val nz = normals[i0 * 3 + 2] + normals[i1 * 3 + 2] + normals[i2 * 3 + 2]

        if (gx * nx + gy * ny + gz * nz >= 0f) {
            outIndices.add(i0); outIndices.add(i1); outIndices.add(i2)
        } else {
            outIndices.add(i0); outIndices.add(i2); outIndices.add(i1)
        }
    }

    private fun centerBoundingBoxAndNormalizeUvsInPlace(pos: FloatArray, uvs: FloatArray) {
        var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY
        var i = 0
        while (i + 2 < pos.size) {
            val x = pos[i]; val y = pos[i + 1]; val z = pos[i + 2]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
            i += 3
        }
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val spanX = (maxX - minX).coerceAtLeast(1e-4f)
        val spanY = (maxY - minY).coerceAtLeast(1e-4f)

        val vertCount = pos.size / 3
        for (v in 0 until vertCount) {
            val pIdx = v * 3
            val rawX = pos[pIdx]
            val rawY = pos[pIdx + 1]
            val rawZ = pos[pIdx + 2]
            pos[pIdx] = rawX - cx
            pos[pIdx + 1] = rawY - cy
            pos[pIdx + 2] = rawZ - cz

            val uIdx = v * 2
            uvs[uIdx] = ((rawX - minX) / spanX).coerceIn(0f, 1f)
            uvs[uIdx + 1] = ((maxY - rawY) / spanY).coerceIn(0f, 1f)
        }
    }

    /**
     * Computes conservative mitered outward 2D normals AND per-vertex maximum safe bevel offsets.
     * On concave/reflex notches (like the inner crooks of `H`, `N`, `M`, `A`, `E`, `3`), limits
     * bevel displacement strictly below `0.30 * minAdjacentEdgeLen` so walls never cross or invert.
     */
    private fun computeSafeOutwardNormalsAndLimits(ring: List<Point2D>): Pair<List<Point2D>, FloatArray> {
        val n = ring.size
        val normalsOut = ArrayList<Point2D>(n)
        val limits = FloatArray(n)
        for (i in 0 until n) {
            val prev = ring[(i - 1 + n) % n]
            val curr = ring[i]
            val next = ring[(i + 1) % n]

            val e1x = curr.x - prev.x; val e1y = curr.y - prev.y
            val l1 = hypot(e1x, e1y).coerceAtLeast(1e-5f)
            val n1x = e1y / l1; val n1y = -e1x / l1

            val e2x = next.x - curr.x; val e2y = next.y - curr.y
            val l2 = hypot(e2x, e2y).coerceAtLeast(1e-5f)
            val n2x = e2y / l2; val n2y = -e2x / l2

            // Positive cross = convex left turn on CCW outer ring; negative cross = reflex/concave notch
            val turnCross = e1x * e2y - e1y * e2x
            val isConcave = turnCross < -1e-6f

            val bx = n1x + n2x
            val by = n1y + n2y
            val blen = hypot(bx, by)
            val miterVec = if (blen < 1e-4f) {
                Point2D(n2x, n2y)
            } else {
                val ux = bx / blen
                val uy = by / blen
                val dot = (ux * n2x + uy * n2y).coerceAtLeast(0.65f)
                val miter = (1f / dot).coerceAtMost(1.30f)
                Point2D(ux * miter, uy * miter)
            }
            normalsOut.add(miterVec)

            val minAdjEdge = min(l1, l2)
            limits[i] = if (isConcave) {
                // Tightly clamp inward/concave bevel offset so opposing walls in acute V-notches (N, M, H, E) never cross
                (minAdjEdge * 0.18f).coerceAtLeast(0.0015f)
            } else {
                (minAdjEdge * 0.36f).coerceAtLeast(0.003f)
            }
        }
        return normalsOut to limits
    }

    internal fun signedArea(ring: List<Point2D>): Float {
        var area = 0f
        val n = ring.size
        for (i in 0 until n) {
            val a = ring[i]
            val b = ring[(i + 1) % n]
            area += (a.x * b.y - b.x * a.y)
        }
        return area * 0.5f
    }

    private fun ensureWinding(ring: List<Point2D>, wantCcw: Boolean): List<Point2D> {
        val isCcw = signedArea(ring) >= 0f
        return if (isCcw == wantCcw) ring else ring.reversed()
    }

    /**
     * Deduplicates near-identical vertices AND strips collinear intermediate points along straight
     * letter stems (drastically cutting triangle count while improving bevel normal stability).
     */
    private fun removeCollinearAndDuplicates(
        pts: List<Point2D>,
        minDist: Float = 1e-4f,
        collinearSinTol: Float = 0.014f
    ): List<Point2D> {
        if (pts.size < 3) return pts
        val dedup = ArrayList<Point2D>(pts.size)
        for (p in pts) {
            val prev = dedup.lastOrNull()
            if (prev == null || hypot(p.x - prev.x, p.y - prev.y) > minDist) {
                dedup.add(p)
            }
        }
        while (dedup.size >= 3 && hypot(dedup.first().x - dedup.last().x, dedup.first().y - dedup.last().y) <= minDist) {
            dedup.removeAt(dedup.lastIndex)
        }
        if (dedup.size <= 3) return dedup

        val simplified = ArrayList<Point2D>(dedup.size)
        val n = dedup.size
        for (i in 0 until n) {
            val prev = dedup[(i - 1 + n) % n]
            val curr = dedup[i]
            val next = dedup[(i + 1) % n]
            val dx1 = curr.x - prev.x; val dy1 = curr.y - prev.y
            val dx2 = next.x - curr.x; val dy2 = next.y - curr.y
            val l1 = hypot(dx1, dy1)
            val l2 = hypot(dx2, dy2)
            if (l1 < 1e-5f || l2 < 1e-5f) continue
            val sinAngle = abs(dx1 * dy2 - dy1 * dx2) / (l1 * l2)
            val dot = (dx1 * dx2 + dy1 * dy2) / (l1 * l2)
            // Drop strictly collinear intermediate vertices along straight stems (dot > 0 and sinAngle tiny)
            if (dot > 0.99f && sinAngle < collinearSinTol) continue
            simplified.add(curr)
        }
        return if (simplified.size >= 3) simplified else dedup
    }

    internal fun isPointInPolygon(pt: Point2D, poly: List<Point2D>): Boolean {
        var inside = false
        val n = poly.size
        var j = n - 1
        for (i in 0 until n) {
            val xi = poly[i].x; val yi = poly[i].y
            val xj = poly[j].x; val yj = poly[j].y
            val intersect = ((yi > pt.y) != (yj > pt.y)) &&
                (pt.x < (xj - xi) * (pt.y - yi) / ((yj - yi).takeIf { abs(it) > 1e-7f } ?: 1e-7f) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    internal fun bridgeHolesIntoOuter(outer: List<Point2D>, holes: List<List<Point2D>>): List<Point2D> {
        if (holes.isEmpty()) return outer
        val sortedHoles = holes.sortedByDescending { h -> h.maxOf { it.x } }
        var poly = ArrayList(outer)

        for (hole in sortedHoles) {
            if (hole.size < 3) continue
            var holeRightIdx = 0
            for (i in 1 until hole.size) {
                if (hole[i].x > hole[holeRightIdx].x) holeRightIdx = i
            }
            val m = hole[holeRightIdx]

            val bridgeOuterIdx = findBridgeVertexIndex(poly, m)
            if (bridgeOuterIdx < 0) continue

            val merged = ArrayList<Point2D>(poly.size + hole.size + 2)
            for (i in 0..bridgeOuterIdx) merged.add(poly[i])
            for (k in 0 until hole.size) {
                merged.add(hole[(holeRightIdx + k) % hole.size])
            }
            merged.add(hole[holeRightIdx])
            merged.add(poly[bridgeOuterIdx])
            for (i in bridgeOuterIdx + 1 until poly.size) merged.add(poly[i])
            poly = merged
        }
        return poly
    }

    private fun findBridgeVertexIndex(poly: List<Point2D>, m: Point2D): Int {
        val n = poly.size
        var bestRayX = Float.POSITIVE_INFINITY
        var hitEdgeIdx = -1

        for (i in 0 until n) {
            val a = poly[i]
            val b = poly[(i + 1) % n]
            val crossesY = (a.y <= m.y && b.y > m.y) || (b.y <= m.y && a.y > m.y)
            if (!crossesY) continue
            val dy = b.y - a.y
            if (abs(dy) < 1e-7f) continue
            val t = (m.y - a.y) / dy
            val ix = a.x + t * (b.x - a.x)
            if (ix >= m.x - 1e-5f && ix < bestRayX) {
                bestRayX = ix
                hitEdgeIdx = i
            }
        }

        if (hitEdgeIdx < 0) {
            var bestIdx = 0
            var bestDist = Float.POSITIVE_INFINITY
            for (i in 0 until n) {
                val d = hypot(poly[i].x - m.x, poly[i].y - m.y)
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = i
                }
            }
            return bestIdx
        }

        val e0 = poly[hitEdgeIdx]
        val e1 = poly[(hitEdgeIdx + 1) % n]
        var candidateIdx = if (e0.x >= e1.x) hitEdgeIdx else (hitEdgeIdx + 1) % n
        val p = poly[candidateIdx]
        val iPt = Point2D(bestRayX, m.y)

        var bestReflexDist = Float.POSITIVE_INFINITY
        for (idx in 0 until n) {
            if (idx == candidateIdx) continue
            val v = poly[idx]
            if (v.x < m.x - 1e-5f) continue
            if (isPointInTriangle(v, m, iPt, p)) {
                val d = hypot(v.x - m.x, v.y - m.y)
                if (d < bestReflexDist) {
                    bestReflexDist = d
                    candidateIdx = idx
                }
            }
        }
        return candidateIdx
    }

    internal fun triangulateEarClipping(poly: List<Point2D>): IntArray {
        return EarcutTriangulator.triangulate(poly, emptyList()).second
    }

    private fun isPointInTriangle(p: Point2D, a: Point2D, b: Point2D, c: Point2D): Boolean {
        val d1 = (p.x - b.x) * (a.y - b.y) - (a.x - b.x) * (p.y - b.y)
        val d2 = (p.x - c.x) * (b.y - c.y) - (b.x - c.x) * (p.y - c.y)
        val d3 = (p.x - a.x) * (c.y - a.y) - (c.x - a.x) * (p.y - a.y)
        val hasNeg = (d1 < -1e-6f) || (d2 < -1e-6f) || (d3 < -1e-6f)
        val hasPos = (d1 > 1e-6f) || (d2 > 1e-6f) || (d3 > 1e-6f)
        return !(hasNeg && hasPos)
    }
}
