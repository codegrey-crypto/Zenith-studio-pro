package com.zenith.studio.presentation.tools.fx

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class ThreeDMaterialOverride(val label: String) {
    ORIGINAL_PBR("Original PBR"),
    MATTE_CLAY("Matte Clay"),
    SILVER_CHROME("Silver Chrome"),
    GOLD_METALLIC("Gold Metallic"),
    GLOSSY_CERAMIC("Glossy Ceramic")
}

data class ThreeDLightSwatch(
    val label: String,
    val colorArgb: Long
)

val STUDIO_3D_LIGHT_SWATCHES = listOf(
    ThreeDLightSwatch("Warm White", 0xFFFFF4E0L),
    ThreeDLightSwatch("Cool Cyber Cyan", 0xFF00E5FFL),
    ThreeDLightSwatch("Sunset Gold", 0xFFFFB300L),
    ThreeDLightSwatch("Neon Magenta", 0xFFFF2E93L),
    ThreeDLightSwatch("Emerald Neon", 0xFF00E676L),
    ThreeDLightSwatch("Electric Violet", 0xFFB388FFL),
    ThreeDLightSwatch("Pure White", 0xFFFFFFFFL)
)

data class ThreeDLightSource(
    val id: String,
    val name: String,
    val shortCode: String,
    val enabled: Boolean = true,
    val posXNorm: Float, // 0f..1f on viewport (0.5f = center)
    val posYNorm: Float, // 0f..1f on viewport (0.5f = center)
    val posZ: Float = 100f, // -200f (back/rim) .. +200f (front/key)
    val colorArgb: Long = 0xFFFFF4E0L,
    val intensityPct: Float = 135f
)

val DEFAULT_STUDIO_3D_LIGHTS = listOf(
    ThreeDLightSource(
        id = "light_1",
        name = "Light 1 (Key)",
        shortCode = "L1",
        enabled = true,
        posXNorm = 0.24f,
        posYNorm = 0.22f,
        posZ = 115f,
        colorArgb = 0xFFFFF4E0L,
        intensityPct = 140f
    ),
    ThreeDLightSource(
        id = "light_2",
        name = "Light 2 (Rim)",
        shortCode = "L2",
        enabled = true,
        posXNorm = 0.78f,
        posYNorm = 0.28f,
        posZ = 75f,
        colorArgb = 0xFF00E5FFL,
        intensityPct = 95f
    )
)

data class ThreeDModelCatalogEntry(
    val id: String,
    val title: String,
    val category: String,
    val glbUrl: String? = null,
    val proceduralPresetId: String = "torus_knot"
)

val BUILTIN_AND_ONLINE_3D_MODELS = listOf(
    ThreeDModelCatalogEntry(
        id = "primitive_sphere",
        title = "Sphere / Globe",
        category = "3D Primitive",
        proceduralPresetId = "primitive_sphere"
    ),
    ThreeDModelCatalogEntry(
        id = "primitive_cylinder",
        title = "Cylinder / Can",
        category = "3D Primitive",
        proceduralPresetId = "primitive_cylinder"
    ),
    ThreeDModelCatalogEntry(
        id = "primitive_square_cylinder",
        title = "Square Cylinder / Tube",
        category = "3D Primitive",
        proceduralPresetId = "primitive_square_cylinder"
    ),
    ThreeDModelCatalogEntry(
        id = "primitive_cube",
        title = "Cube / Box",
        category = "3D Primitive",
        proceduralPresetId = "chamfer_cube"
    ),
    ThreeDModelCatalogEntry(
        id = "primitive_torus",
        title = "Torus / Ring",
        category = "3D Primitive",
        proceduralPresetId = "studio_ring"
    ),
    ThreeDModelCatalogEntry(
        id = "primitive_plane",
        title = "Curved Plane / Card",
        category = "3D Primitive",
        proceduralPresetId = "primitive_plane"
    ),
    ThreeDModelCatalogEntry(
        id = "torus_knot",
        title = "Cyber Torus Knot",
        category = "Studio Procedural",
        proceduralPresetId = "torus_knot"
    ),
    ThreeDModelCatalogEntry(
        id = "faceted_crystal",
        title = "Faceted Gem Crystal",
        category = "Studio Procedural",
        proceduralPresetId = "faceted_crystal"
    ),
    ThreeDModelCatalogEntry(
        id = "khronos_duck",
        title = "Khronos Duck (.GLB)",
        category = "Khronos glTF CDN",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/Duck/glTF-Binary/Duck.glb",
        proceduralPresetId = "primitive_sphere"
    ),
    ThreeDModelCatalogEntry(
        id = "khronos_avocado",
        title = "Khronos Avocado (.GLB)",
        category = "Khronos glTF CDN",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/Avocado/glTF-Binary/Avocado.glb",
        proceduralPresetId = "primitive_sphere"
    ),
    ThreeDModelCatalogEntry(
        id = "khronos_damaged_helmet",
        title = "Damaged Helmet (.GLB)",
        category = "Khronos glTF CDN",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/DamagedHelmet/glTF-Binary/DamagedHelmet.glb",
        proceduralPresetId = "primitive_sphere"
    ),
    ThreeDModelCatalogEntry(
        id = "khronos_boombox",
        title = "Retro BoomBox (.GLB)",
        category = "Khronos glTF CDN",
        glbUrl = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/BoomBox/glTF-Binary/BoomBox.glb",
        proceduralPresetId = "chamfer_cube"
    )
)

class ThreeDTriangleMesh(
    val name: String,
    val positions: FloatArray, // [x0, y0, z0, x1, y1, z1, ...] normalized to [-1..1]
    val normals: FloatArray,   // [nx0, ny0, nz0, ...]
    val indices: IntArray,     // Triangle vertex indices [i0, i1, i2, ...]
    val baseColors: IntArray,  // Per-triangle ARGB color
    val uvs: FloatArray = computeDefaultSphericalUvs(positions), // Per-vertex [u0, v0, u1, v1, ...]
    val embeddedTexture: Bitmap? = null,
    val proceduralPresetId: String? = null
) {
    val triangleCount: Int
        get() = indices.size / 3

    companion object {
        fun computeDefaultSphericalUvs(positions: FloatArray): FloatArray {
            val vCount = positions.size / 3
            val out = FloatArray(vCount * 2)
            for (i in 0 until vCount) {
                val x = positions[i * 3]
                val y = positions[i * 3 + 1]
                val z = positions[i * 3 + 2]
                val len = sqrt(x * x + y * y + z * z).coerceAtLeast(0.0001f)
                val nx = (x / len).coerceIn(-1f, 1f)
                val ny = (y / len).coerceIn(-1f, 1f)
                val nz = (z / len).coerceIn(-1f, 1f)
                val u = (0.5f + (kotlin.math.atan2(nx.toDouble(), nz.toDouble()) / (2.0 * Math.PI)).toFloat()).coerceIn(0f, 1f)
                val v = (0.5f - (kotlin.math.asin(ny.toDouble()) / Math.PI).toFloat()).coerceIn(0f, 1f)
                out[i * 2] = u
                out[i * 2 + 1] = v
            }
            return out
        }
    }
}

/**
 * Binary `.GLB` (glTF 2.0 `0x46546C67`) & `.GLTF` Mesh Parser + Procedural 3D Mesh Generator
 * and PBR Z-Buffer Offscreen Transparent PNG Renderer.
 */
object ThreeDGlbStagingEngine {

    private const val GLTF_MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val CHUNK_BIN = 0x004E4942  // "BIN\0"

    // Singleton reusable preview buffers to eliminate VRAM/Heap OOM churn during interactive 3D staging
    private val previewBufferLock = Any()
    private var sharedPreviewColorBuffer = IntArray(0)
    private var sharedPreviewZBuffer = FloatArray(0)
    @Volatile
    private var sharedPreviewBitmap: Bitmap? = null

    fun releaseSharedPreviewResources() {
        synchronized(previewBufferLock) {
            sharedPreviewColorBuffer = IntArray(0)
            sharedPreviewZBuffer = FloatArray(0)
            sharedPreviewBitmap = null
        }
    }

    fun isDeviceOnline(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                ?: return@runCatching true
            val net = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    /**
     * Opens an [HttpURLConnection] following up to 8 HTTP 301/302/303/307/308 redirects
     * across hosts/protocols (required for HuggingFace LFS & GitHub raw CDN redirects).
     */
    fun openFollowingRedirects(
        initialUrl: String,
        connectTimeoutMs: Int = 15000,
        readTimeoutMs: Int = 30000
    ): HttpURLConnection {
        var currentUrl = initialUrl
        var redirects = 0
        while (redirects < 8) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) ZenithStudio/2.0")
                setRequestProperty("Accept", "*/*")
            }
            val code = conn.responseCode
            if (code in listOf(
                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    307,
                    308
                )
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect ($code) missing Location header")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                redirects++
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many HTTP redirects ($redirects) for $initialUrl")
    }

    fun loadFromUriOrFallback(context: Context, uriString: String, displayName: String): ThreeDTriangleMesh {
        val uri = Uri.parse(uriString)
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (bytes != null && bytes.size >= 20) {
            return parseGlbOrGltfBytes(bytes, displayName)
        }
        throw IllegalArgumentException("Could not read valid 3D model bytes from $displayName")
    }

    /**
     * Loads a 3D catalog entry. If [entry.glbUrl] is non-null, downloads (or reads from disk cache)
     * the real `.GLB` binary and parses its real geometry & embedded PBR textures.
     * NEVER substitutes a procedural mesh when a remote `.GLB` download fails!
     */
    fun loadCatalogEntry(
        entry: ThreeDModelCatalogEntry,
        context: Context? = null,
        smoothnessSegments: Int = 128,
        cornerBevelPct: Float = 12f
    ): ThreeDTriangleMesh {
        val url = entry.glbUrl
        if (!url.isNullOrBlank()) {
            val cacheDir = context?.let { File(it.filesDir, "glb_model_cache").apply { mkdirs() } }
            val cacheFile = cacheDir?.let { File(it, "${entry.id}.glb") }
            if (cacheFile != null && cacheFile.exists() && cacheFile.length() > 256L) {
                runCatching {
                    return parseGlbOrGltfBytes(cacheFile.readBytes(), entry.title)
                }
            }
            if (context != null && !isDeviceOnline(context)) {
                throw IllegalStateException("Offline: Connect to the internet to download '${entry.title}' (.GLB)")
            }
            val candidateUrls = buildList {
                add(url)
                if (url.contains("/KhronosGroup/glTF-Sample-Models/master/2.0/")) {
                    add(url.replace("/KhronosGroup/glTF-Sample-Models/master/2.0/", "/KhronosGroup/glTF-Sample-Assets/main/Models/"))
                } else if (url.contains("/KhronosGroup/glTF-Sample-Assets/main/Models/")) {
                    add(url.replace("/KhronosGroup/glTF-Sample-Assets/main/Models/", "/KhronosGroup/glTF-Sample-Models/master/2.0/"))
                }
            }
            var downloaded: ByteArray? = null
            for (candidate in candidateUrls) {
                downloaded = runCatching {
                    val conn = openFollowingRedirects(candidate, connectTimeoutMs = 12000, readTimeoutMs = 25000)
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { it.readBytes() }
                    } else null
                }.getOrNull()
                if (downloaded != null && downloaded.size >= 64) break
            }
            if (downloaded != null && downloaded.size >= 64) {
                cacheFile?.let { runCatching { it.writeBytes(downloaded) } }
                return parseGlbOrGltfBytes(downloaded, entry.title)
            }
            throw IllegalStateException("Network error: Could not download '${entry.title}' (.GLB). Check your internet connection.")
        }
        return buildProceduralMesh(
            presetId = entry.proceduralPresetId,
            title = entry.title,
            smoothnessSegments = smoothnessSegments,
            cornerBevelPct = cornerBevelPct
        )
    }

    /**
     * Parses `.glb`, `.gltf`, `.obj` (Wavefront), `.stl` (Binary/ASCII), `.dae`, or `.fbx` bytes
     * into a normalized [ThreeDTriangleMesh] with UV coordinates and embedded PBR baseColor texture.
     */
    fun parseGlbOrGltfBytes(bytes: ByteArray, modelName: String): ThreeDTriangleMesh {
        if (bytes.size < 12) throw IllegalArgumentException("Invalid 3D file ($modelName)")
        val lowerName = modelName.lowercase()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int

        if (magic != GLTF_MAGIC) {
            if (lowerName.endsWith(".stl") || isLikelyStlBytes(bytes)) {
                parseStlBytes(bytes, modelName)?.let { return it }
            }
            if (lowerName.endsWith(".obj") || isLikelyObjBytes(bytes)) {
                parseObjBytes(bytes, modelName)?.let { return it }
            }
            if (lowerName.endsWith(".dae")) {
                parseColladaDaeBytes(bytes, modelName)?.let { return it }
            }
            if (lowerName.endsWith(".fbx")) {
                parseAsciiFbxOrFallback(bytes, modelName)?.let { return it }
            }
        }

        val jsonString: String
        var binChunk: ByteArray? = null

        if (magic == GLTF_MAGIC) {
            buf.int // version (2)
            val totalLength = buf.int
            var jsonStr = ""
            while (buf.position() + 8 <= min(totalLength, bytes.size)) {
                val chunkLength = buf.int
                val chunkType = buf.int
                if (chunkLength < 0 || buf.position() + chunkLength > bytes.size) break
                val chunkBytes = ByteArray(chunkLength)
                buf.get(chunkBytes)
                if (chunkType == CHUNK_JSON) {
                    jsonStr = chunkBytes.toString(Charsets.UTF_8).trimEnd('\u0000', ' ')
                } else if (chunkType == CHUNK_BIN) {
                    binChunk = chunkBytes
                }
            }
            jsonString = jsonStr
        } else {
            val headStr = bytes.toString(Charsets.UTF_8)
            if (!headStr.trimStart().startsWith("{")) {
                parseObjBytes(bytes, modelName)?.let { return it }
                parseStlBytes(bytes, modelName)?.let { return it }
            }
            jsonString = headStr
        }

        if (jsonString.isBlank()) {
            throw IllegalArgumentException("Empty glTF JSON chunk in $modelName")
        }

        val root = JSONObject(jsonString)
        val buffersJson = root.optJSONArray("buffers")
        if (binChunk == null && buffersJson != null && buffersJson.length() > 0) {
            val uriStr = buffersJson.getJSONObject(0).optString("uri", "")
            if (uriStr.startsWith("data:") && uriStr.contains(";base64,")) {
                val b64 = uriStr.substringAfter(";base64,")
                binChunk = Base64.decode(b64, Base64.DEFAULT)
            }
        }
        val binaryData = binChunk ?: throw IllegalArgumentException("Missing binary buffer in $modelName")

        val accessors = root.optJSONArray("accessors") ?: throw IllegalArgumentException("Missing accessors in $modelName")
        val bufferViews = root.optJSONArray("bufferViews") ?: throw IllegalArgumentException("Missing bufferViews in $modelName")
        val meshes = root.optJSONArray("meshes") ?: throw IllegalArgumentException("Missing meshes in $modelName")
        val materials = root.optJSONArray("materials")
        val textures = root.optJSONArray("textures")
        val images = root.optJSONArray("images")

        // Decode embedded glTF images (PNG/JPEG stored in bufferViews)
        val decodedImages = HashMap<Int, Bitmap>()
        if (images != null) {
            for (imgIdx in 0 until images.length()) {
                val imgObj = images.getJSONObject(imgIdx)
                if (imgObj.has("bufferView")) {
                    val bvIdx = imgObj.getInt("bufferView")
                    if (bvIdx in 0 until bufferViews.length()) {
                        val bv = bufferViews.getJSONObject(bvIdx)
                        val offset = bv.optInt("byteOffset", 0)
                        val length = bv.optInt("byteLength", 0)
                        if (offset >= 0 && length > 16 && offset + length <= binaryData.size) {
                            runCatching {
                                val opts = android.graphics.BitmapFactory.Options().apply {
                                    inPreferredConfig = Bitmap.Config.ARGB_8888
                                }
                                android.graphics.BitmapFactory.decodeByteArray(binaryData, offset, length, opts)?.let { bmp ->
                                    decodedImages[imgIdx] = bmp
                                }
                            }
                        }
                    }
                }
            }
        }

        var primaryTextureBitmap: Bitmap? = decodedImages.values.firstOrNull()
        val allPositions = ArrayList<Float>(4096)
        val allUvs = ArrayList<Float>(2730)
        val allIndices = ArrayList<Int>(4096)
        val allTriColors = ArrayList<Int>(1024)

        for (mIdx in 0 until meshes.length()) {
            val meshObj = meshes.getJSONObject(mIdx)
            val primitives = meshObj.optJSONArray("primitives") ?: continue
            for (pIdx in 0 until primitives.length()) {
                val prim = primitives.getJSONObject(pIdx)
                val attrs = prim.optJSONObject("attributes") ?: continue
                if (!attrs.has("POSITION")) continue
                val posAccIdx = attrs.getInt("POSITION")
                val posFloats = readFloatVec3Accessor(posAccIdx, accessors, bufferViews, binaryData)
                if (posFloats.isEmpty()) continue
                val vCount = posFloats.size / 3

                val uvFloats = if (attrs.has("TEXCOORD_0")) {
                    readFloatVec2Accessor(attrs.getInt("TEXCOORD_0"), accessors, bufferViews, binaryData, vCount)
                } else {
                    FloatArray(vCount * 2)
                }

                val vertColors = if (attrs.has("COLOR_0")) {
                    readVertexColorsAccessor(attrs.getInt("COLOR_0"), accessors, bufferViews, binaryData, vCount)
                } else null

                val vertOffset = allPositions.size / 3
                for (f in posFloats) allPositions.add(f)
                for (u in uvFloats) allUvs.add(u)

                // Extract material baseColorFactor and/or baseColorTexture
                var triColor = android.graphics.Color.rgb(218, 226, 238)
                var primTexture: Bitmap? = primaryTextureBitmap
                if (prim.has("material") && materials != null) {
                    val matIdx = prim.getInt("material")
                    if (matIdx in 0 until materials.length()) {
                        val matObj = materials.getJSONObject(matIdx)
                        val pbr = matObj.optJSONObject("pbrMetallicRoughness")
                        val bcf = pbr?.optJSONArray("baseColorFactor")
                        if (bcf != null && bcf.length() >= 3) {
                            val r = (bcf.optDouble(0, 0.85) * 255.0).roundToInt().coerceIn(0, 255)
                            val g = (bcf.optDouble(1, 0.88) * 255.0).roundToInt().coerceIn(0, 255)
                            val b = (bcf.optDouble(2, 0.92) * 255.0).roundToInt().coerceIn(0, 255)
                            triColor = android.graphics.Color.rgb(r, g, b)
                        }
                        val bct = pbr?.optJSONObject("baseColorTexture")
                        if (bct != null && bct.has("index") && textures != null) {
                            val texIdx = bct.getInt("index")
                            if (texIdx in 0 until textures.length()) {
                                val srcImgIdx = textures.getJSONObject(texIdx).optInt("source", -1)
                                decodedImages[srcImgIdx]?.let { bmp ->
                                    primTexture = bmp
                                    if (primaryTextureBitmap == null) primaryTextureBitmap = bmp
                                }
                            }
                        }
                    }
                }

                fun resolveTriangleColor(localI0: Int, localI1: Int, localI2: Int): Int {
                    if (vertColors != null && localI0 < vertColors.size && localI1 < vertColors.size && localI2 < vertColors.size) {
                        return vertColors[localI0]
                    }
                    val tex = primTexture
                    if (tex != null && localI0 * 2 + 1 < uvFloats.size && localI1 * 2 + 1 < uvFloats.size && localI2 * 2 + 1 < uvFloats.size) {
                        val u = ((uvFloats[localI0 * 2] + uvFloats[localI1 * 2] + uvFloats[localI2 * 2]) / 3f)
                        val v = ((uvFloats[localI0 * 2 + 1] + uvFloats[localI1 * 2 + 1] + uvFloats[localI2 * 2 + 1]) / 3f)
                        val wrappedU = ((u % 1f) + 1f) % 1f
                        val wrappedV = ((v % 1f) + 1f) % 1f
                        val tx = (wrappedU * (tex.width - 1)).roundToInt().coerceIn(0, tex.width - 1)
                        val ty = (wrappedV * (tex.height - 1)).roundToInt().coerceIn(0, tex.height - 1)
                        return tex.getPixel(tx, ty) or (0xFF shl 24)
                    }
                    return triColor
                }

                if (prim.has("indices")) {
                    val idxAcc = prim.getInt("indices")
                    val primIndices = readIndicesAccessor(idxAcc, accessors, bufferViews, binaryData)
                    var k = 0
                    while (k + 2 < primIndices.size) {
                        val li0 = primIndices[k]
                        val li1 = primIndices[k + 1]
                        val li2 = primIndices[k + 2]
                        allIndices.add(vertOffset + li0)
                        allIndices.add(vertOffset + li1)
                        allIndices.add(vertOffset + li2)
                        allTriColors.add(resolveTriangleColor(li0, li1, li2))
                        k += 3
                    }
                } else {
                    var k = 0
                    while (k + 2 < vCount) {
                        allIndices.add(vertOffset + k)
                        allIndices.add(vertOffset + k + 1)
                        allIndices.add(vertOffset + k + 2)
                        allTriColors.add(resolveTriangleColor(k, k + 1, k + 2))
                        k += 3
                    }
                }
            }
        }

        if (allPositions.size < 9 || allIndices.size < 3) {
            throw IllegalArgumentException("No valid 3D mesh geometry found in $modelName")
        }

        val posArray = allPositions.toFloatArray()
        normalizePositionsInPlace(posArray)
        val idxArray = allIndices.toIntArray()
        val normals = computeSmoothVertexNormals(posArray, idxArray)
        val finalUvs = if (allUvs.size == (posArray.size / 3) * 2 && allUvs.any { it != 0f }) {
            allUvs.toFloatArray()
        } else {
            ThreeDTriangleMesh.computeDefaultSphericalUvs(posArray)
        }
        return ThreeDTriangleMesh(
            name = modelName,
            positions = posArray,
            normals = normals,
            indices = idxArray,
            baseColors = allTriColors.toIntArray(),
            uvs = finalUvs,
            embeddedTexture = primaryTextureBitmap
        )
    }

    private fun readFloatVec2Accessor(
        accIdx: Int,
        accessors: org.json.JSONArray,
        bufferViews: org.json.JSONArray,
        bin: ByteArray,
        expectedVerts: Int
    ): FloatArray {
        val out = FloatArray(expectedVerts * 2)
        if (accIdx !in 0 until accessors.length()) return out
        val acc = accessors.getJSONObject(accIdx)
        val count = min(acc.optInt("count", 0), expectedVerts)
        if (count <= 0 || !acc.has("bufferView")) return out
        val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
        val byteOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val byteStride = bv.optInt("byteStride", 8).coerceAtLeast(8)
        val bb = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            val pos = byteOffset + i * byteStride
            if (pos + 8 > bin.size) break
            out[i * 2] = bb.getFloat(pos)
            out[i * 2 + 1] = bb.getFloat(pos + 4)
        }
        return out
    }

    private fun readVertexColorsAccessor(
        accIdx: Int,
        accessors: org.json.JSONArray,
        bufferViews: org.json.JSONArray,
        bin: ByteArray,
        expectedVerts: Int
    ): IntArray? {
        if (accIdx !in 0 until accessors.length()) return null
        val acc = accessors.getJSONObject(accIdx)
        val count = min(acc.optInt("count", 0), expectedVerts)
        if (count <= 0 || !acc.has("bufferView")) return null
        val componentType = acc.optInt("componentType", 5126) // 5126=FLOAT, 5121=UBYTE, 5123=USHORT
        val typeStr = acc.optString("type", "VEC3")
        val comps = if (typeStr == "VEC4") 4 else 3
        val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
        val byteOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val elemSize = when (componentType) {
            5121 -> comps
            5123 -> comps * 2
            else -> comps * 4
        }
        val stride = bv.optInt("byteStride", elemSize).coerceAtLeast(elemSize)
        val bb = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
        val out = IntArray(expectedVerts) { android.graphics.Color.WHITE }
        for (i in 0 until count) {
            val pos = byteOffset + i * stride
            if (pos + elemSize > bin.size) break
            val (r, g, b) = when (componentType) {
                5121 -> Triple(
                    bin[pos].toInt() and 0xFF,
                    bin[pos + 1].toInt() and 0xFF,
                    bin[pos + 2].toInt() and 0xFF
                )
                5123 -> Triple(
                    ((bb.getShort(pos).toInt() and 0xFFFF) / 257).coerceIn(0, 255),
                    ((bb.getShort(pos + 2).toInt() and 0xFFFF) / 257).coerceIn(0, 255),
                    ((bb.getShort(pos + 4).toInt() and 0xFFFF) / 257).coerceIn(0, 255)
                )
                else -> Triple(
                    (bb.getFloat(pos) * 255f).roundToInt().coerceIn(0, 255),
                    (bb.getFloat(pos + 4) * 255f).roundToInt().coerceIn(0, 255),
                    (bb.getFloat(pos + 8) * 255f).roundToInt().coerceIn(0, 255)
                )
            }
            out[i] = android.graphics.Color.rgb(r, g, b)
        }
        return out
    }

    private fun readFloatVec3Accessor(
        accIdx: Int,
        accessors: org.json.JSONArray,
        bufferViews: org.json.JSONArray,
        bin: ByteArray
    ): FloatArray {
        val acc = accessors.getJSONObject(accIdx)
        val count = acc.optInt("count", 0)
        if (count <= 0 || !acc.has("bufferView")) return FloatArray(0)
        val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
        val byteOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val byteStride = bv.optInt("byteStride", 12).coerceAtLeast(12)
        val out = FloatArray(count * 3)
        val bb = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            val pos = byteOffset + i * byteStride
            if (pos + 12 > bin.size) break
            out[i * 3] = bb.getFloat(pos)
            out[i * 3 + 1] = bb.getFloat(pos + 4)
            out[i * 3 + 2] = bb.getFloat(pos + 8)
        }
        return out
    }

    private fun readIndicesAccessor(
        accIdx: Int,
        accessors: org.json.JSONArray,
        bufferViews: org.json.JSONArray,
        bin: ByteArray
    ): IntArray {
        val acc = accessors.getJSONObject(accIdx)
        val count = acc.optInt("count", 0)
        val componentType = acc.optInt("componentType", 5123) // 5121=UBYTE, 5123=USHORT, 5125=UINT
        if (count <= 0 || !acc.has("bufferView")) return IntArray(0)
        val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
        val byteOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val elemBytes = when (componentType) {
            5121 -> 1
            5123 -> 2
            else -> 4
        }
        val stride = bv.optInt("byteStride", elemBytes).coerceAtLeast(elemBytes)
        val out = IntArray(count)
        val bb = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            val pos = byteOffset + i * stride
            if (pos + elemBytes > bin.size) break
            out[i] = when (componentType) {
                5121 -> bin[pos].toInt() and 0xFF
                5123 -> bb.getShort(pos).toInt() and 0xFFFF
                else -> bb.getInt(pos)
            }
        }
        return out
    }

    private fun isLikelyObjBytes(bytes: ByteArray): Boolean {
        val sample = bytes.copyOfRange(0, min(bytes.size, 512)).toString(Charsets.UTF_8)
        return sample.lineSequence().any { line ->
            val t = line.trimStart()
            t.startsWith("v ") || t.startsWith("vn ") || t.startsWith("f ") || t.startsWith("mtllib ")
        }
    }

    private fun isLikelyStlBytes(bytes: ByteArray): Boolean {
        if (bytes.size >= 84) {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val triCount = bb.getInt(80)
            if (triCount in 1..2_000_000 && bytes.size == 84 + triCount * 50) return true
        }
        val sample = bytes.copyOfRange(0, min(bytes.size, 256)).toString(Charsets.UTF_8).trimStart()
        return sample.startsWith("solid", ignoreCase = true) && sample.contains("facet", ignoreCase = true)
    }

    /**
     * Parses Wavefront `.OBJ` ASCII mesh files (`v`, `vn`, `vt`, `f` with polygon fan triangulation).
     */
    fun parseObjBytes(bytes: ByteArray, modelName: String): ThreeDTriangleMesh? {
        val text = runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull() ?: return null
        val rawVerts = ArrayList<Float>()
        val outPositions = ArrayList<Float>()
        val outIndices = ArrayList<Int>()
        val outColors = ArrayList<Int>()
        val defaultColor = android.graphics.Color.rgb(215, 225, 238)

        fun resolveVertIdx(token: String, totalVerts: Int): Int {
            val slash = token.indexOf('/')
            val idxStr = if (slash >= 0) token.substring(0, slash) else token
            val raw = idxStr.toIntOrNull() ?: return -1
            return if (raw > 0) raw - 1 else totalVerts + raw
        }

        val faceVerts = ArrayList<Int>(8)
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            when {
                line.startsWith("v ") || line.startsWith("v\t") -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 4) {
                        val x = parts[1].toFloatOrNull() ?: 0f
                        val y = parts[2].toFloatOrNull() ?: 0f
                        val z = parts[3].toFloatOrNull() ?: 0f
                        rawVerts.add(x); rawVerts.add(y); rawVerts.add(z)
                    }
                }
                line.startsWith("f ") || line.startsWith("f\t") -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 4) {
                        faceVerts.clear()
                        val totalV = rawVerts.size / 3
                        for (i in 1 until parts.size) {
                            val vIdx = resolveVertIdx(parts[i], totalV)
                            if (vIdx in 0 until totalV) {
                                faceVerts.add(vIdx)
                            }
                        }
                        if (faceVerts.size >= 3) {
                            val v0 = faceVerts[0]
                            for (k in 1 until faceVerts.size - 1) {
                                outIndices.add(v0)
                                outIndices.add(faceVerts[k])
                                outIndices.add(faceVerts[k + 1])
                                outColors.add(defaultColor)
                            }
                        }
                    }
                }
            }
        }

        if (rawVerts.size < 9 || outIndices.size < 3) return null
        outPositions.addAll(rawVerts)
        val posArray = outPositions.toFloatArray()
        normalizePositionsInPlace(posArray)
        val idxArray = outIndices.toIntArray()
        val normals = computeSmoothVertexNormals(posArray, idxArray)
        return ThreeDTriangleMesh(
            name = modelName,
            positions = posArray,
            normals = normals,
            indices = idxArray,
            baseColors = outColors.toIntArray()
        )
    }

    /**
     * Parses both Binary `.STL` (80-byte header + uint32 count + 50-byte triangles)
     * and ASCII `.STL` (`solid ... facet normal ... vertex ...`) files.
     */
    fun parseStlBytes(bytes: ByteArray, modelName: String): ThreeDTriangleMesh? {
        if (bytes.size < 16) return null
        val defaultColor = android.graphics.Color.rgb(212, 224, 240)

        // Check Binary STL first
        if (bytes.size >= 84) {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val triCount = bb.getInt(80)
            val expectedSize = 84L + triCount.toLong() * 50L
            val headAscii = bytes.copyOfRange(0, min(bytes.size, 64)).toString(Charsets.UTF_8)
            val isAscii = headAscii.trimStart().startsWith("solid", ignoreCase = true) &&
                bytes.copyOfRange(0, min(bytes.size, 256)).toString(Charsets.UTF_8).contains("facet", ignoreCase = true)

            if (!isAscii && triCount in 1..500_000 && bytes.size.toLong() >= expectedSize) {
                val positions = FloatArray(triCount * 9)
                val indices = IntArray(triCount * 3)
                val colors = IntArray(triCount) { defaultColor }
                var offset = 84
                for (t in 0 until triCount) {
                    if (offset + 50 > bytes.size) break
                    // Skip normal (12 bytes) -> read 3 vertices (36 bytes)
                    val vOff = offset + 12
                    val pBase = t * 9
                    for (j in 0 until 9) {
                        positions[pBase + j] = bb.getFloat(vOff + j * 4)
                    }
                    indices[t * 3] = t * 3
                    indices[t * 3 + 1] = t * 3 + 1
                    indices[t * 3 + 2] = t * 3 + 2
                    offset += 50
                }
                normalizePositionsInPlace(positions)
                val normals = computeSmoothVertexNormals(positions, indices)
                return ThreeDTriangleMesh(
                    name = modelName,
                    positions = positions,
                    normals = normals,
                    indices = indices,
                    baseColors = colors
                )
            }
        }

        // ASCII STL fallback
        val text = runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull() ?: return null
        val positions = ArrayList<Float>()
        val indices = ArrayList<Int>()
        val colors = ArrayList<Int>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("vertex ", ignoreCase = true) || line.startsWith("vertex\t", ignoreCase = true)) {
                val parts = line.split(Regex("\\s+"))
                if (parts.size >= 4) {
                    val x = parts[1].toFloatOrNull() ?: 0f
                    val y = parts[2].toFloatOrNull() ?: 0f
                    val z = parts[3].toFloatOrNull() ?: 0f
                    val vIdx = positions.size / 3
                    positions.add(x); positions.add(y); positions.add(z)
                    indices.add(vIdx)
                    if (indices.size % 3 == 0) {
                        colors.add(defaultColor)
                    }
                }
            }
        }
        if (positions.size < 9 || indices.size < 3) return null
        val posArray = positions.toFloatArray()
        normalizePositionsInPlace(posArray)
        val idxArray = indices.toIntArray()
        val normals = computeSmoothVertexNormals(posArray, idxArray)
        return ThreeDTriangleMesh(
            name = modelName,
            positions = posArray,
            normals = normals,
            indices = idxArray,
            baseColors = colors.toIntArray()
        )
    }

    private fun parseColladaDaeBytes(bytes: ByteArray, modelName: String): ThreeDTriangleMesh? {
        val xml = runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull() ?: return null
        val floatRegex = Regex("<float_array[^>]*>([\\s\\S]*?)</float_array>")
        val pRegex = Regex("<p>([\\s\\S]*?)</p>")
        val floatMatch = floatRegex.find(xml)?.groupValues?.getOrNull(1) ?: return null
        val pMatch = pRegex.find(xml)?.groupValues?.getOrNull(1) ?: return null
        val posList = floatMatch.trim().split(Regex("\\s+")).mapNotNull { it.toFloatOrNull() }
        val idxList = pMatch.trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
        if (posList.size < 9 || idxList.size < 3) return null
        val posArray = posList.toFloatArray()
        normalizePositionsInPlace(posArray)
        val maxV = posArray.size / 3
        val cleanIndices = ArrayList<Int>()
        val colors = ArrayList<Int>()
        val col = android.graphics.Color.rgb(212, 224, 240)
        var i = 0
        while (i + 2 < idxList.size) {
            val i0 = idxList[i].coerceIn(0, maxV - 1)
            val i1 = idxList[i + 1].coerceIn(0, maxV - 1)
            val i2 = idxList[i + 2].coerceIn(0, maxV - 1)
            cleanIndices.add(i0); cleanIndices.add(i1); cleanIndices.add(i2)
            colors.add(col)
            i += 3
        }
        val idxArray = cleanIndices.toIntArray()
        val normals = computeSmoothVertexNormals(posArray, idxArray)
        return ThreeDTriangleMesh(modelName, posArray, normals, idxArray, colors.toIntArray())
    }

    private fun parseAsciiFbxOrFallback(bytes: ByteArray, modelName: String): ThreeDTriangleMesh? {
        val text = runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull() ?: return null
        val vertMatch = Regex("Vertices:\\s*\\*\\d+\\s*\\{\\s*a:\\s*([0-9.,eE+\\-\\s]+)\\}").find(text)
        val idxMatch = Regex("PolygonVertexIndex:\\s*\\*\\d+\\s*\\{\\s*a:\\s*([0-9,eE+\\-\\s]+)\\}").find(text)
        if (vertMatch != null && idxMatch != null) {
            val posList = vertMatch.groupValues[1].split(',').mapNotNull { it.trim().toFloatOrNull() }
            val rawPolyIdx = idxMatch.groupValues[1].split(',').mapNotNull { it.trim().toIntOrNull() }
            if (posList.size >= 9 && rawPolyIdx.size >= 3) {
                val outIndices = ArrayList<Int>()
                val colors = ArrayList<Int>()
                val col = android.graphics.Color.rgb(212, 224, 240)
                val poly = ArrayList<Int>()
                val maxV = posList.size / 3
                for (rawIdx in rawPolyIdx) {
                    if (rawIdx < 0) {
                        val actual = (-rawIdx - 1).coerceIn(0, maxV - 1)
                        poly.add(actual)
                        if (poly.size >= 3) {
                            val v0 = poly[0]
                            for (k in 1 until poly.size - 1) {
                                outIndices.add(v0)
                                outIndices.add(poly[k])
                                outIndices.add(poly[k + 1])
                                colors.add(col)
                            }
                        }
                        poly.clear()
                    } else {
                        poly.add(rawIdx.coerceIn(0, maxV - 1))
                    }
                }
                if (outIndices.size >= 3) {
                    val posArray = posList.toFloatArray()
                    normalizePositionsInPlace(posArray)
                    val idxArray = outIndices.toIntArray()
                    val normals = computeSmoothVertexNormals(posArray, idxArray)
                    return ThreeDTriangleMesh(modelName, posArray, normals, idxArray, colors.toIntArray())
                }
            }
        }
        return null
    }

    private fun normalizePositionsInPlace(pos: FloatArray) {
        if (pos.size < 3) return
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        var i = 0
        while (i + 2 < pos.size) {
            val x = pos[i]
            val y = pos[i + 1]
            val z = pos[i + 2]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
            i += 3
        }
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val maxSpan = maxOf(maxX - minX, maxY - minY, maxZ - minZ).coerceAtLeast(0.0001f)
        val scale = 1.75f / maxSpan

        i = 0
        while (i + 2 < pos.size) {
            pos[i] = (pos[i] - cx) * scale
            pos[i + 1] = (pos[i + 1] - cy) * scale
            pos[i + 2] = (pos[i + 2] - cz) * scale
            i += 3
        }
    }

    private fun computeSmoothVertexNormals(positions: FloatArray, indices: IntArray): FloatArray {
        val normals = FloatArray(positions.size)
        var i = 0
        while (i + 2 < indices.size) {
            val i0 = indices[i] * 3
            val i1 = indices[i + 1] * 3
            val i2 = indices[i + 2] * 3
            if (i0 + 2 < positions.size && i1 + 2 < positions.size && i2 + 2 < positions.size) {
                val ax = positions[i1] - positions[i0]
                val ay = positions[i1 + 1] - positions[i0 + 1]
                val az = positions[i1 + 2] - positions[i0 + 2]
                val bx = positions[i2] - positions[i0]
                val by = positions[i2 + 1] - positions[i0 + 1]
                val bz = positions[i2 + 2] - positions[i0 + 2]
                val nx = ay * bz - az * by
                val ny = az * bx - ax * bz
                val nz = ax * by - ay * bx
                normals[i0] += nx; normals[i0 + 1] += ny; normals[i0 + 2] += nz
                normals[i1] += nx; normals[i1 + 1] += ny; normals[i1 + 2] += nz
                normals[i2] += nx; normals[i2 + 1] += ny; normals[i2 + 2] += nz
            }
            i += 3
        }
        var v = 0
        while (v + 2 < normals.size) {
            val len = sqrt(normals[v] * normals[v] + normals[v + 1] * normals[v + 1] + normals[v + 2] * normals[v + 2])
            if (len > 0.0001f) {
                normals[v] /= len
                normals[v + 1] /= len
                normals[v + 2] /= len
            } else {
                normals[v + 2] = 1f
            }
            v += 3
        }
        return normals
    }

    /**
     * Generates procedural 3D studio meshes (`primitive_sphere`, `primitive_cylinder`,
     * `primitive_square_cylinder`, `primitive_plane`, `torus_knot`, `faceted_crystal`,
     * `mech_core`, `chamfer_cube`, `studio_ring`) with clean UV coordinates for 3D Surface Wrap
     * and dynamic subdivision density (`smoothnessSegments` from 16 to 256).
     */
    fun buildProceduralMesh(
        presetId: String,
        title: String,
        smoothnessSegments: Int = 128,
        cornerBevelPct: Float = 12f
    ): ThreeDTriangleMesh {
        val positions = ArrayList<Float>()
        val customNormals = ArrayList<Float>()
        val uvs = ArrayList<Float>()
        val indices = ArrayList<Int>()
        val colors = ArrayList<Int>()
        val segScale = (smoothnessSegments.coerceIn(16, 256).toFloat() / 64f).coerceIn(0.25f, 3.0f)

        fun addQuad(v0: Int, v1: Int, v2: Int, v3: Int, col: Int) {
            indices.add(v0); indices.add(v1); indices.add(v2); colors.add(col)
            indices.add(v0); indices.add(v2); indices.add(v3); colors.add(col)
        }

        when (presetId) {
            "primitive_sphere", "mech_core", "chamfer_cube" -> {
                val baseLat = if (presetId == "primitive_sphere") 36 else if (presetId == "mech_core") 24 else 20
                val baseLon = if (presetId == "primitive_sphere") 48 else if (presetId == "mech_core") 32 else 26
                val latBands = (baseLat * segScale).roundToInt().coerceIn(8, 96)
                val lonBands = (baseLon * segScale).roundToInt().coerceIn(12, 128)
                for (lat in 0..latBands) {
                    val vCoord = lat.toFloat() / latBands.toFloat()
                    val theta = vCoord * Math.PI
                    val sinT = sin(theta).toFloat()
                    val cosT = cos(theta).toFloat()
                    for (lon in 0..lonBands) {
                        val uCoord = lon.toFloat() / lonBands.toFloat()
                        val phi = uCoord * 2.0 * Math.PI
                        var x = (cos(phi) * sinT).toFloat()
                        var y = cosT
                        var z = (sin(phi) * sinT).toFloat()
                        if (presetId == "chamfer_cube") {
                            val p = 0.38f
                            x = kotlin.math.sign(x) * abs(x).pow(p)
                            y = kotlin.math.sign(y) * abs(y).pow(p)
                            z = kotlin.math.sign(z) * abs(z).pow(p)
                        }
                        positions.add(x * 0.85f)
                        positions.add(y * 0.85f)
                        positions.add(z * 0.85f)
                        uvs.add(uCoord)
                        uvs.add(vCoord)
                    }
                }
                val stride = lonBands + 1
                val baseCol = when (presetId) {
                    "primitive_sphere" -> android.graphics.Color.rgb(218, 228, 242)
                    "chamfer_cube" -> android.graphics.Color.rgb(205, 220, 238)
                    else -> android.graphics.Color.rgb(190, 215, 240)
                }
                for (lat in 0 until latBands) {
                    for (lon in 0 until lonBands) {
                        val first = lat * stride + lon
                        val second = first + stride
                        addQuad(first, second, second + 1, first + 1, baseCol)
                    }
                }
            }
            "primitive_cylinder" -> {
                val radialSteps = (48 * segScale).roundToInt().coerceIn(12, 160)
                val heightSteps = (20 * segScale).roundToInt().coerceIn(8, 64)
                val radius = 0.62f
                val halfH = 0.82f
                for (hStep in 0..heightSteps) {
                    val vCoord = hStep.toFloat() / heightSteps.toFloat()
                    val y = halfH - vCoord * (2f * halfH)
                    for (rStep in 0..radialSteps) {
                        val uCoord = rStep.toFloat() / radialSteps.toFloat()
                        val ang = uCoord * 2.0 * Math.PI
                        val sx = sin(ang).toFloat()
                        val cz = cos(ang).toFloat()
                        positions.add(radius * sx)
                        positions.add(y)
                        positions.add(radius * cz)
                        customNormals.add(sx)
                        customNormals.add(0f)
                        customNormals.add(cz)
                        uvs.add(uCoord)
                        uvs.add(vCoord)
                    }
                }
                val stride = radialSteps + 1
                val cylCol = android.graphics.Color.rgb(220, 230, 242)
                for (hStep in 0 until heightSteps) {
                    for (rStep in 0 until radialSteps) {
                        val a = hStep * stride + rStep
                        val b = (hStep + 1) * stride + rStep
                        addQuad(a, b, b + 1, a + 1, cylCol)
                    }
                }
            }
            "primitive_square_cylinder" -> {
                // Hollow 4-sided Square Cylinder / Tube (open-ended top & bottom)
                // Supports Corner Bevel Radius (0% Sharp Square to 50% Round Cylinder)
                val halfW = 0.64f
                val halfH = 0.84f
                val bevelFrac = (cornerBevelPct.coerceIn(0f, 50f) / 50f).coerceIn(0.002f, 0.995f)
                val cornerR = halfW * bevelFrac
                val flatHalf = (halfW - cornerR).coerceAtLeast(0f)

                val wallSegs = (10 * segScale).roundToInt().coerceIn(4, 28)
                val cornerSegs = (8 * segScale).roundToInt().coerceIn(3, 24)
                val heightSteps = (20 * segScale).roundToInt().coerceIn(8, 64)

                data class PerimeterSample(val x: Float, val z: Float, val nx: Float, val nz: Float, val arcLen: Float)
                val ringSamples = ArrayList<PerimeterSample>()
                var cumulativeLen = 0f
                var prevX = 0f
                var prevZ = 0f
                var hasPrev = false

                fun pushSample(x: Float, z: Float, nx: Float, nz: Float) {
                    if (hasPrev) {
                        val dx = x - prevX
                        val dz = z - prevZ
                        cumulativeLen += sqrt(dx * dx + dz * dz)
                    }
                    prevX = x
                    prevZ = z
                    hasPrev = true
                    val nLen = sqrt(nx * nx + nz * nz).coerceAtLeast(0.0001f)
                    ringSamples.add(PerimeterSample(x, z, nx / nLen, nz / nLen, cumulativeLen))
                }

                // 4 sides around Y axis: Front (+Z), Right (+X), Back (-Z), Left (-X)
                for (side in 0 until 4) {
                    val baseAng = side * (Math.PI * 0.5)
                    val sCos = cos(baseAng).toFloat()
                    val sSin = sin(baseAng).toFloat()
                    fun rotX(lx: Float, lz: Float) = lx * sCos + lz * sSin
                    fun rotZ(lx: Float, lz: Float) = -lx * sSin + lz * sCos

                    // Flat wall segment from x = -flatHalf to +flatHalf at z = halfW
                    for (s in 0 until wallSegs) {
                        val t = s.toFloat() / wallSegs.toFloat()
                        val lx = -flatHalf + t * (2f * flatHalf)
                        val lz = halfW
                        pushSample(rotX(lx, lz), rotZ(lx, lz), rotX(0f, 1f), rotZ(0f, 1f))
                    }
                    // Corner fillet arc from angle 0 to PI/2 around (flatHalf, flatHalf)
                    for (c in 0 until cornerSegs) {
                        val t = c.toFloat() / cornerSegs.toFloat()
                        val a = t * (Math.PI * 0.5)
                        val ca = cos(a).toFloat()
                        val sa = sin(a).toFloat()
                        val lx = flatHalf + cornerR * sa
                        val lz = flatHalf + cornerR * ca
                        pushSample(rotX(lx, lz), rotZ(lx, lz), rotX(sa, ca), rotZ(sa, ca))
                    }
                }
                // Closing seam vertex matching index 0
                val firstSample = ringSamples.first()
                pushSample(firstSample.x, firstSample.z, firstSample.nx, firstSample.nz)
                val totalPerim = cumulativeLen.coerceAtLeast(0.001f)
                val ringCount = ringSamples.size

                for (hStep in 0..heightSteps) {
                    val vCoord = hStep.toFloat() / heightSteps.toFloat()
                    val y = halfH - vCoord * (2f * halfH)
                    for (rIdx in 0 until ringCount) {
                        val samp = ringSamples[rIdx]
                        val uCoord = (samp.arcLen / totalPerim).coerceIn(0f, 1f)
                        positions.add(samp.x)
                        positions.add(y)
                        positions.add(samp.z)
                        customNormals.add(samp.nx)
                        customNormals.add(0f)
                        customNormals.add(samp.nz)
                        uvs.add(uCoord)
                        uvs.add(vCoord)
                    }
                }

                val sqCol = android.graphics.Color.rgb(220, 232, 246)
                for (hStep in 0 until heightSteps) {
                    for (rIdx in 0 until (ringCount - 1)) {
                        val a = hStep * ringCount + rIdx
                        val b = (hStep + 1) * ringCount + rIdx
                        addQuad(a, b, b + 1, a + 1, sqCol)
                    }
                }
            }
            "primitive_plane" -> {
                val cols = (28 * segScale).roundToInt().coerceIn(8, 80)
                val rows = (28 * segScale).roundToInt().coerceIn(8, 80)
                for (r in 0..rows) {
                    val vCoord = r.toFloat() / rows.toFloat()
                    val y = 0.82f - vCoord * 1.64f
                    for (c in 0..cols) {
                        val uCoord = c.toFloat() / cols.toFloat()
                        val x = -0.82f + uCoord * 1.64f
                        val z = 0.14f * cos((uCoord - 0.5f) * Math.PI).toFloat()
                        positions.add(x)
                        positions.add(y)
                        positions.add(z)
                        uvs.add(uCoord)
                        uvs.add(vCoord)
                    }
                }
                val stride = cols + 1
                val planeCol = android.graphics.Color.rgb(226, 234, 245)
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val a = r * stride + c
                        val b = (r + 1) * stride + c
                        addQuad(a, b, b + 1, a + 1, planeCol)
                    }
                }
            }
            "faceted_crystal" -> {
                val segs = (10 * segScale.coerceIn(0.6f, 2.0f)).roundToInt().coerceIn(6, 24)
                positions.addAll(listOf(0f, 1.0f, 0f, 0f, -1.0f, 0f))
                uvs.addAll(listOf(0.5f, 0f, 0.5f, 1f))
                for (ring in 0..1) {
                    val y = if (ring == 0) 0.35f else -0.35f
                    val r = if (ring == 0) 0.68f else 0.62f
                    val vCoord = if (ring == 0) 0.32f else 0.68f
                    for (s in 0 until segs) {
                        val uCoord = s.toFloat() / segs.toFloat()
                        val a = (s + ring * 0.5) * 2.0 * Math.PI / segs
                        positions.add((r * cos(a)).toFloat())
                        positions.add(y)
                        positions.add((r * sin(a)).toFloat())
                        uvs.add(uCoord)
                        uvs.add(vCoord)
                    }
                }
                val topRingStart = 2
                val botRingStart = 2 + segs
                val colTop = android.graphics.Color.rgb(0, 229, 255)
                val colMid = android.graphics.Color.rgb(0, 200, 175)
                val colBot = android.graphics.Color.rgb(20, 140, 220)
                for (s in 0 until segs) {
                    val next = (s + 1) % segs
                    indices.add(0); indices.add(topRingStart + s); indices.add(topRingStart + next); colors.add(colTop)
                    indices.add(topRingStart + s); indices.add(botRingStart + s); indices.add(topRingStart + next); colors.add(colMid)
                    indices.add(topRingStart + next); indices.add(botRingStart + s); indices.add(botRingStart + next); colors.add(colMid)
                    indices.add(1); indices.add(botRingStart + next); indices.add(botRingStart + s); colors.add(colBot)
                }
            }
            "studio_ring" -> {
                val uSteps = (56 * segScale).roundToInt().coerceIn(16, 160)
                val vSteps = (24 * segScale).roundToInt().coerceIn(10, 72)
                val majorR = 0.68f
                val minorR = 0.24f
                for (i in 0..uSteps) {
                    val uCoord = i.toFloat() / uSteps.toFloat()
                    val u = uCoord * 2.0 * Math.PI
                    val cu = cos(u).toFloat()
                    val su = sin(u).toFloat()
                    for (j in 0..vSteps) {
                        val vCoord = j.toFloat() / vSteps.toFloat()
                        val v = vCoord * 2.0 * Math.PI
                        val cv = cos(v).toFloat()
                        val sv = sin(v).toFloat()
                        val r = majorR + minorR * cv
                        positions.add(r * cu)
                        positions.add(r * su)
                        positions.add(minorR * sv)
                        uvs.add(uCoord)
                        uvs.add(vCoord)
                    }
                }
                val stride = vSteps + 1
                for (i in 0 until uSteps) {
                    for (j in 0 until vSteps) {
                        val a = i * stride + j
                        val b = (i + 1) * stride + j
                        val col = android.graphics.Color.rgb(0, 230, 118)
                        addQuad(a, b, b + 1, a + 1, col)
                    }
                }
            }
            else -> {
                // Default: Cyber Torus Knot (p = 2, q = 3)
                val uSteps = (90 * segScale).roundToInt().coerceIn(28, 220)
                val vSteps = (20 * segScale).roundToInt().coerceIn(8, 56)
                val tubeR = 0.16f
                for (i in 0..uSteps) {
                    val uCoord = i.toFloat() / uSteps.toFloat()
                    val t = uCoord * 2.0 * Math.PI
                    val nextT = (i + 1) * 2.0 * Math.PI / uSteps

                    fun knotCenter(ang: Double): FloatArray {
                        val r = 0.52 + 0.22 * cos(3.0 * ang)
                        return floatArrayOf(
                            (r * cos(2.0 * ang)).toFloat(),
                            (r * sin(2.0 * ang)).toFloat(),
                            (0.28 * sin(3.0 * ang)).toFloat()
                        )
                    }

                    val c0 = knotCenter(t)
                    val c1 = knotCenter(nextT)
                    var tx = c1[0] - c0[0]
                    var ty = c1[1] - c0[1]
                    var tz = c1[2] - c0[2]
                    val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(0.0001f)
                    tx /= tLen; ty /= tLen; tz /= tLen

                    var nx = -ty
                    var ny = tx
                    var nz = 0f
                    val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
                    nx /= nLen; ny /= nLen; nz /= nLen
                    val bx = ty * nz - tz * ny
                    val by = tz * nx - tx * nz
                    val bz = tx * ny - ty * nx

                    for (j in 0..vSteps) {
                        val vCoord = j.toFloat() / vSteps.toFloat()
                        val v = vCoord * 2.0 * Math.PI
                        val cv = cos(v).toFloat()
                        val sv = sin(v).toFloat()
                        positions.add(c0[0] + tubeR * (cv * nx + sv * bx))
                        positions.add(c0[1] + tubeR * (cv * ny + sv * by))
                        positions.add(c0[2] + tubeR * (cv * nz + sv * bz))
                        uvs.add(uCoord)
                        uvs.add(vCoord)
                    }
                }
                val stride = vSteps + 1
                for (i in 0 until uSteps) {
                    for (j in 0 until vSteps) {
                        val a = i * stride + j
                        val b = (i + 1) * stride + j
                        val col = android.graphics.Color.rgb(180, 225, 255)
                        addQuad(a, b, b + 1, a + 1, col)
                    }
                }
            }
        }

        val posArray = positions.toFloatArray()
        normalizePositionsInPlace(posArray)
        val idxArray = indices.toIntArray()
        val normals = if (customNormals.size == posArray.size) {
            customNormals.toFloatArray()
        } else {
            computeSmoothVertexNormals(posArray, idxArray)
        }
        val uvArray = if (uvs.size == (posArray.size / 3) * 2) {
            uvs.toFloatArray()
        } else {
            ThreeDTriangleMesh.computeDefaultSphericalUvs(posArray)
        }
        return ThreeDTriangleMesh(
            name = title,
            positions = posArray,
            normals = normals,
            indices = idxArray,
            baseColors = colors.toIntArray(),
            uvs = uvArray,
            proceduralPresetId = presetId
        )
    }

    /**
     * Renders the staged [mesh] with full 3D rotation `(rotX, rotY, rotZ)`, 10%..1000% camera zoom,
     * Fisheye / Wide-Angle Lens Distortion (`fisheyeDistortionPct`), per-pixel Phong smooth shading
     * with 3-Point Studio Lighting + PMREM HDRI Environment Reflections, 2D decal/texture UV surface
     * wrapping, and `hideBaseMeshObject` (Invisible 3D Form Mode) into a transparent `ARGB_8888` [Bitmap].
     */
    fun renderMeshToTransparentBitmap(
        mesh: ThreeDTriangleMesh,
        widthPx: Int = 1024,
        heightPx: Int = 1024,
        rotXDeg: Float,
        rotYDeg: Float,
        rotZDeg: Float,
        cameraZoom: Float,
        panXNorm: Float,
        panYNorm: Float,
        lightAngleDeg: Float = 45f,
        lightElevationDeg: Float = 52f,
        lightIntensityPct: Float = 140f,
        ambientFillPct: Float,
        lightColorArgb: Long = 0xFFFFF4E0L,
        materialOverride: ThreeDMaterialOverride,
        wrappedDecalBitmap: Bitmap? = null,
        wrapScaleX: Float = 1f,
        wrapScaleY: Float = 1f,
        wrapOffsetX: Float = 0f,
        wrapOffsetY: Float = 0f,
        wrapRepeat: Boolean = false,
        hideBaseMeshObject: Boolean = false,
        fisheyeDistortionPct: Float = 0f,
        smoothShading: Boolean = true,
        reuseSharedPreviewBuffer: Boolean = false,
        lights: List<ThreeDLightSource> = emptyList()
    ): Bitmap {
        val w = widthPx.coerceIn(128, 2560)
        val h = heightPx.coerceIn(128, 2560)
        val size = w * h

        val colorBuffer: IntArray
        val zBuffer: FloatArray
        if (reuseSharedPreviewBuffer) {
            synchronized(previewBufferLock) {
                if (sharedPreviewColorBuffer.size < size) {
                    sharedPreviewColorBuffer = IntArray(size)
                }
                if (sharedPreviewZBuffer.size < size) {
                    sharedPreviewZBuffer = FloatArray(size)
                }
                colorBuffer = sharedPreviewColorBuffer
                zBuffer = sharedPreviewZBuffer
                java.util.Arrays.fill(colorBuffer, 0, size, 0)
                java.util.Arrays.fill(zBuffer, 0, size, Float.POSITIVE_INFINITY)
            }
        } else {
            colorBuffer = IntArray(size)
            zBuffer = FloatArray(size) { Float.POSITIVE_INFINITY }
        }

        val activeTexture = wrappedDecalBitmap ?: mesh.embeddedTexture
        val texW = activeTexture?.width ?: 0
        val texH = activeTexture?.height ?: 0
        val texPixels = if (activeTexture != null && !activeTexture.isRecycled && texW > 0 && texH > 0) {
            IntArray(texW * texH).also { activeTexture.getPixels(it, 0, texW, 0, 0, texW, texH) }
        } else null
        val isCustomDecal = wrappedDecalBitmap != null

        val rx = Math.toRadians(rotXDeg.toDouble())
        val ry = Math.toRadians(rotYDeg.toDouble())
        val rz = Math.toRadians(rotZDeg.toDouble())
        val cx = cos(rx).toFloat(); val sx = sin(rx).toFloat()
        val cy = cos(ry).toFloat(); val sy = sin(ry).toFloat()
        val cz = cos(rz).toFloat(); val sz = sin(rz).toFloat()

        // Combined 3x3 rotation matrix R = Rz * Ry * Rx
        val m00 = cz * cy
        val m01 = cz * sy * sx - sz * cx
        val m02 = cz * sy * cx + sz * sx
        val m10 = sz * cy
        val m11 = sz * sy * sx + cz * cx
        val m12 = sz * sy * cx - cz * sx
        val m20 = -sy
        val m21 = cy * sx
        val m22 = cy * cx

        // Prepare multi-light flat arrays (zero per-pixel allocations)
        val enabledLights = lights.filter { it.enabled && it.intensityPct > 0.5f }
        val lightCount: Int
        val lDirX: FloatArray
        val lDirY: FloatArray
        val lDirZ: FloatArray
        val lHalfX: FloatArray
        val lHalfY: FloatArray
        val lHalfZ: FloatArray
        val lColR: FloatArray
        val lColG: FloatArray
        val lColB: FloatArray
        val lGains: FloatArray

        if (enabledLights.isNotEmpty()) {
            lightCount = enabledLights.size
            lDirX = FloatArray(lightCount)
            lDirY = FloatArray(lightCount)
            lDirZ = FloatArray(lightCount)
            lHalfX = FloatArray(lightCount)
            lHalfY = FloatArray(lightCount)
            lHalfZ = FloatArray(lightCount)
            lColR = FloatArray(lightCount)
            lColG = FloatArray(lightCount)
            lColB = FloatArray(lightCount)
            lGains = FloatArray(lightCount)
            for (i in 0 until lightCount) {
                val src = enabledLights[i]
                // Map normalized viewport (0..1) relative to model center (0.5 + panXNorm*0.35, 0.5 + panYNorm*0.35)
                val relX = (src.posXNorm - (0.5f + panXNorm * 0.35f)) * 2.4f
                val relY = ((0.5f + panYNorm * 0.35f) - src.posYNorm) * 2.4f
                val relZ = (src.posZ / 100f).coerceIn(-2.0f, 2.0f)
                val len = sqrt(relX * relX + relY * relY + relZ * relZ).coerceAtLeast(0.001f)
                val dx = relX / len
                val dy = relY / len
                val dz = relZ / len
                lDirX[i] = dx
                lDirY[i] = dy
                lDirZ[i] = dz
                var hx = dx
                var hy = dy
                var hz = dz + 1f
                val hLen = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(0.001f)
                lHalfX[i] = hx / hLen
                lHalfY[i] = hy / hLen
                lHalfZ[i] = hz / hLen
                lColR[i] = ((src.colorArgb shr 16) and 0xFFL).toFloat() / 255f
                lColG[i] = ((src.colorArgb shr 8) and 0xFFL).toFloat() / 255f
                lColB[i] = (src.colorArgb and 0xFFL).toFloat() / 255f
                lGains[i] = (src.intensityPct / 100f).coerceIn(0f, 3f)
            }
        } else if (lights.isEmpty()) {
            // Legacy fallback when no lights list is supplied
            lightCount = 1
            val lAz = Math.toRadians(lightAngleDeg.toDouble())
            val lEl = Math.toRadians(lightElevationDeg.toDouble())
            val lx = (cos(lEl) * cos(lAz)).toFloat()
            val ly = -(cos(lEl) * sin(lAz)).toFloat()
            val lz = sin(lEl).toFloat().coerceAtLeast(0.12f)
            val lLen = sqrt(lx * lx + ly * ly + lz * lz).coerceAtLeast(0.001f)
            val dx = lx / lLen
            val dy = ly / lLen
            val dz = lz / lLen
            var hx = dx
            var hy = dy
            var hz = dz + 1f
            val hLen = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(0.001f)
            hx /= hLen; hy /= hLen; hz /= hLen
            lDirX = floatArrayOf(dx)
            lDirY = floatArrayOf(dy)
            lDirZ = floatArrayOf(dz)
            lHalfX = floatArrayOf(hx)
            lHalfY = floatArrayOf(hy)
            lHalfZ = floatArrayOf(hz)
            lColR = floatArrayOf(((lightColorArgb shr 16) and 0xFFL).toFloat() / 255f)
            lColG = floatArrayOf(((lightColorArgb shr 8) and 0xFFL).toFloat() / 255f)
            lColB = floatArrayOf((lightColorArgb and 0xFFL).toFloat() / 255f)
            lGains = floatArrayOf((lightIntensityPct / 100f).coerceIn(0f, 3f))
        } else {
            // All lights explicitly disabled by user -> ambient only
            lightCount = 0
            lDirX = FloatArray(0)
            lDirY = FloatArray(0)
            lDirZ = FloatArray(0)
            lHalfX = FloatArray(0)
            lHalfY = FloatArray(0)
            lHalfZ = FloatArray(0)
            lColR = FloatArray(0)
            lColG = FloatArray(0)
            lColB = FloatArray(0)
            lGains = FloatArray(0)
        }

        val ambient = (ambientFillPct / 100f).coerceIn(0f, 1f)

        val vCount = mesh.positions.size / 3
        val projX = FloatArray(vCount)
        val projY = FloatArray(vCount)
        val projZ = FloatArray(vCount)
        val rotNx = FloatArray(vCount)
        val rotNy = FloatArray(vCount)
        val rotNz = FloatArray(vCount)

        val halfW = w * 0.5f + panXNorm * w * 0.35f
        val halfH = h * 0.5f + panYNorm * h * 0.35f

        // 10%..1000% Camera Zoom + Fisheye / Wide-Angle Dolly Zoom Compensation
        val clampedZoom = cameraZoom.coerceIn(0.10f, 10.0f)
        val fisheyeNorm = (fisheyeDistortionPct / 100f).coerceIn(0f, 1f)
        val dollyPush = (fisheyeNorm * 1.35f) + ((clampedZoom - 1.0f).coerceAtLeast(0f) * 0.14f).coerceAtMost(1.1f)
        val camDist = (3.2f - dollyPush).coerceAtLeast(0.72f)
        val fovScale = 1f - fisheyeNorm * 0.38f
        val focal = min(w, h) * 0.44f * clampedZoom * (camDist / 3.2f) * fovScale
        val barrelK = fisheyeNorm * 1.65f

        for (v in 0 until vCount) {
            val idx = v * 3
            val px = mesh.positions[idx]
            val py = mesh.positions[idx + 1]
            val pz = mesh.positions[idx + 2]

            val wx = m00 * px + m01 * py + m02 * pz
            val wy = m10 * px + m11 * py + m12 * pz
            val wz = m20 * px + m21 * py + m22 * pz

            val depth = (camDist - wz).coerceAtLeast(0.12f)
            var ndcX = wx / depth
            var ndcY = wy / depth
            if (barrelK > 0.001f) {
                val r = sqrt(ndcX * ndcX + ndcY * ndcY)
                if (r > 0.0001f) {
                    val theta = kotlin.math.atan((r * barrelK).toDouble()).toFloat()
                    val scale = (theta / (r * barrelK)) * (1f + barrelK * 0.32f)
                    ndcX *= scale
                    ndcY *= scale
                }
            }
            projX[v] = halfW + ndcX * focal
            projY[v] = halfH - ndcY * focal
            projZ[v] = depth

            val nx = mesh.normals[idx]
            val ny = mesh.normals[idx + 1]
            val nz = mesh.normals[idx + 2]
            rotNx[v] = m00 * nx + m01 * ny + m02 * nz
            rotNy[v] = m10 * nx + m11 * ny + m12 * nz
            rotNz[v] = m20 * nx + m21 * ny + m22 * nz
        }

        val sX = wrapScaleX.coerceIn(0.1f, 6f)
        val sY = wrapScaleY.coerceIn(0.1f, 6f)
        val hasUvs = mesh.uvs.size >= vCount * 2

        val triCount = mesh.triangleCount
        for (t in 0 until triCount) {
            val i0 = mesh.indices[t * 3]
            val i1 = mesh.indices[t * 3 + 1]
            val i2 = mesh.indices[t * 3 + 2]
            if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue

            val x0 = projX[i0]; val y0 = projY[i0]; val z0 = projZ[i0]
            val x1 = projX[i1]; val y1 = projY[i1]; val z1 = projZ[i1]
            val x2 = projX[i2]; val y2 = projY[i2]; val z2 = projZ[i2]

            // Geometric face normal from screen/camera space to detect back-facing inner tube walls
            val ux = mesh.positions[i1 * 3] - mesh.positions[i0 * 3]
            val uy = mesh.positions[i1 * 3 + 1] - mesh.positions[i0 * 3 + 1]
            val uz = mesh.positions[i1 * 3 + 2] - mesh.positions[i0 * 3 + 2]
            val vx = mesh.positions[i2 * 3] - mesh.positions[i0 * 3]
            val vy = mesh.positions[i2 * 3 + 1] - mesh.positions[i0 * 3 + 1]
            val vz = mesh.positions[i2 * 3 + 2] - mesh.positions[i0 * 3 + 2]
            val rawFNx = uy * vz - uz * vy
            val rawFNy = uz * vx - ux * vz
            val rawFNz = ux * vy - uy * vx
            var fNx = m00 * rawFNx + m01 * rawFNy + m02 * rawFNz
            var fNy = m10 * rawFNx + m11 * rawFNy + m12 * rawFNz
            var fNz = m20 * rawFNx + m21 * rawFNy + m22 * rawFNz
            val fLen = sqrt(fNx * fNx + fNy * fNy + fNz * fNz).coerceAtLeast(0.0001f)
            fNx /= fLen; fNy /= fLen; fNz /= fLen

            val vNx0 = rotNx[i0]; val vNy0 = rotNy[i0]; val vNz0 = rotNz[i0]
            val vNx1 = rotNx[i1]; val vNy1 = rotNy[i1]; val vNz1 = rotNz[i1]
            val vNx2 = rotNx[i2]; val vNy2 = rotNy[i2]; val vNz2 = rotNz[i2]
            val avgNz = (vNz0 + vNz1 + vNz2) / 3f
            val flipSign = if ((if (smoothShading) avgNz else fNz) < 0f) -1f else 1f
            if (fNz < 0f) {
                fNx = -fNx; fNy = -fNy; fNz = -fNz
            }

            val baseTriColor = mesh.baseColors.getOrElse(t) { android.graphics.Color.WHITE }
            val flatShadedArgb = if (!smoothShading) {
                computeMultiLightPbrColor(
                    baseArgb = baseTriColor,
                    nx = fNx, ny = fNy, nz = fNz,
                    lightCount = lightCount,
                    lDirX = lDirX, lDirY = lDirY, lDirZ = lDirZ,
                    lHalfX = lHalfX, lHalfY = lHalfY, lHalfZ = lHalfZ,
                    lColR = lColR, lColG = lColG, lColB = lColB,
                    lGains = lGains,
                    ambient = ambient,
                    materialOverride = materialOverride
                )
            } else 0

            val u0 = if (hasUvs) mesh.uvs[i0 * 2] else 0.5f
            val v0 = if (hasUvs) mesh.uvs[i0 * 2 + 1] else 0.5f
            val u1 = if (hasUvs) mesh.uvs[i1 * 2] else 0.5f
            val v1 = if (hasUvs) mesh.uvs[i1 * 2 + 1] else 0.5f
            val u2 = if (hasUvs) mesh.uvs[i2 * 2] else 0.5f
            val v2 = if (hasUvs) mesh.uvs[i2 * 2 + 1] else 0.5f

            val minX = max(0, minOf(x0, x1, x2).toInt())
            val maxX = min(w - 1, maxOf(x0, x1, x2).toInt() + 1)
            val minY = max(0, minOf(y0, y1, y2).toInt())
            val maxY = min(h - 1, maxOf(y0, y1, y2).toInt() + 1)
            if (minX > maxX || minY > maxY) continue

            val denom = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
            if (abs(denom) < 0.0001f) continue
            val invDenom = 1f / denom

            for (py in minY..maxY) {
                val fy = py + 0.5f
                val rowOffset = py * w
                for (px in minX..maxX) {
                    val fx = px + 0.5f
                    val w0 = ((y1 - y2) * (fx - x2) + (x2 - x1) * (fy - y2)) * invDenom
                    val w1 = ((y2 - y0) * (fx - x2) + (x0 - x2) * (fy - y2)) * invDenom
                    val w2 = 1f - w0 - w1
                    if (w0 >= -0.002f && w1 >= -0.002f && w2 >= -0.002f) {
                        val z = w0 * z0 + w1 * z1 + w2 * z2
                        val bufIdx = rowOffset + px
                        if (z < zBuffer[bufIdx]) {
                            val pNx: Float
                            val pNy: Float
                            val pNz: Float
                            if (smoothShading) {
                                var inx = (w0 * vNx0 + w1 * vNx1 + w2 * vNx2) * flipSign
                                var iny = (w0 * vNy0 + w1 * vNy1 + w2 * vNy2) * flipSign
                                var inz = (w0 * vNz0 + w1 * vNz1 + w2 * vNz2) * flipSign
                                val ilen = sqrt(inx * inx + iny * iny + inz * inz).coerceAtLeast(0.0001f)
                                inx /= ilen; iny /= ilen; inz /= ilen
                                if (inz < 0f) {
                                    inx = -inx; iny = -iny; inz = -inz
                                }
                                pNx = inx; pNy = iny; pNz = inz
                            } else {
                                pNx = fNx; pNy = fNy; pNz = fNz
                            }

                            if (texPixels != null) {
                                val rawU = w0 * u0 + w1 * u1 + w2 * u2
                                val rawV = w0 * v0 + w1 * v1 + w2 * v2
                                val mappedU = if (isCustomDecal) {
                                    (rawU - 0.5f - wrapOffsetX) / sX + 0.5f
                                } else rawU
                                val mappedV = if (isCustomDecal) {
                                    (rawV - 0.5f - wrapOffsetY) / sY + 0.5f
                                } else rawV

                                val inBounds = wrapRepeat || !isCustomDecal || (mappedU in 0f..1f && mappedV in 0f..1f)
                                if (inBounds) {
                                    val tu = ((mappedU % 1f) + 1f) % 1f
                                    val tv = ((mappedV % 1f) + 1f) % 1f
                                    val texPixel = if (!reuseSharedPreviewBuffer && texW > 1 && texH > 1) {
                                        val fxTex = (tu * (texW - 1)).coerceIn(0f, (texW - 1).toFloat())
                                        val fyTex = (tv * (texH - 1)).coerceIn(0f, (texH - 1).toFloat())
                                        val x0Tex = fxTex.toInt().coerceIn(0, texW - 1)
                                        val y0Tex = fyTex.toInt().coerceIn(0, texH - 1)
                                        val x1Tex = (x0Tex + 1).coerceAtMost(texW - 1)
                                        val y1Tex = (y0Tex + 1).coerceAtMost(texH - 1)
                                        val dxTex = fxTex - x0Tex
                                        val dyTex = fyTex - y0Tex
                                        val c00 = texPixels[y0Tex * texW + x0Tex]
                                        val c10 = texPixels[y0Tex * texW + x1Tex]
                                        val c01 = texPixels[y1Tex * texW + x0Tex]
                                        val c11 = texPixels[y1Tex * texW + x1Tex]
                                        val w00 = (1f - dxTex) * (1f - dyTex)
                                        val w10 = dxTex * (1f - dyTex)
                                        val w01 = (1f - dxTex) * dyTex
                                        val w11 = dxTex * dyTex
                                        val aCh = (((c00 ushr 24) and 0xFF) * w00 + ((c10 ushr 24) and 0xFF) * w10 + ((c01 ushr 24) and 0xFF) * w01 + ((c11 ushr 24) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
                                        val rCh = (((c00 ushr 16) and 0xFF) * w00 + ((c10 ushr 16) and 0xFF) * w10 + ((c01 ushr 16) and 0xFF) * w01 + ((c11 ushr 16) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
                                        val gCh = (((c00 ushr 8) and 0xFF) * w00 + ((c10 ushr 8) and 0xFF) * w10 + ((c01 ushr 8) and 0xFF) * w01 + ((c11 ushr 8) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
                                        val bCh = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 + (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
                                        (aCh shl 24) or (rCh shl 16) or (gCh shl 8) or bCh
                                    } else {
                                        val tx = (tu * (texW - 1)).toInt().coerceIn(0, texW - 1)
                                        val ty = (tv * (texH - 1)).toInt().coerceIn(0, texH - 1)
                                        texPixels[ty * texW + tx]
                                    }
                                    val texAlpha = (texPixel ushr 24) and 0xFF
                                    if (texAlpha > 8) {
                                        val shadedTex = computeMultiLightPbrColor(
                                            baseArgb = texPixel,
                                            nx = pNx, ny = pNy, nz = pNz,
                                            lightCount = lightCount,
                                            lDirX = lDirX, lDirY = lDirY, lDirZ = lDirZ,
                                            lHalfX = lHalfX, lHalfY = lHalfY, lHalfZ = lHalfZ,
                                            lColR = lColR, lColG = lColG, lColB = lColB,
                                            lGains = lGains,
                                            ambient = ambient,
                                            materialOverride = if (isCustomDecal) ThreeDMaterialOverride.ORIGINAL_PBR else materialOverride
                                        )
                                        zBuffer[bufIdx] = z
                                        colorBuffer[bufIdx] = if (texAlpha >= 250 || !hideBaseMeshObject) {
                                            shadedTex
                                        } else {
                                            (texAlpha shl 24) or (shadedTex and 0x00FFFFFF)
                                        }
                                    } else if (!hideBaseMeshObject) {
                                        zBuffer[bufIdx] = z
                                        colorBuffer[bufIdx] = if (smoothShading) {
                                            computeMultiLightPbrColor(
                                                baseArgb = baseTriColor,
                                                nx = pNx, ny = pNy, nz = pNz,
                                                lightCount = lightCount,
                                                lDirX = lDirX, lDirY = lDirY, lDirZ = lDirZ,
                                                lHalfX = lHalfX, lHalfY = lHalfY, lHalfZ = lHalfZ,
                                                lColR = lColR, lColG = lColG, lColB = lColB,
                                                lGains = lGains,
                                                ambient = ambient,
                                                materialOverride = materialOverride
                                            )
                                        } else flatShadedArgb
                                    }
                                } else if (!hideBaseMeshObject) {
                                    zBuffer[bufIdx] = z
                                    colorBuffer[bufIdx] = if (smoothShading) {
                                        computeMultiLightPbrColor(
                                            baseArgb = baseTriColor,
                                            nx = pNx, ny = pNy, nz = pNz,
                                            lightCount = lightCount,
                                            lDirX = lDirX, lDirY = lDirY, lDirZ = lDirZ,
                                            lHalfX = lHalfX, lHalfY = lHalfY, lHalfZ = lHalfZ,
                                            lColR = lColR, lColG = lColG, lColB = lColB,
                                            lGains = lGains,
                                            ambient = ambient,
                                            materialOverride = materialOverride
                                        )
                                    } else flatShadedArgb
                                }
                            } else if (!hideBaseMeshObject) {
                                zBuffer[bufIdx] = z
                                colorBuffer[bufIdx] = if (smoothShading) {
                                    computeMultiLightPbrColor(
                                        baseArgb = baseTriColor,
                                        nx = pNx, ny = pNy, nz = pNz,
                                        lightCount = lightCount,
                                        lDirX = lDirX, lDirY = lDirY, lDirZ = lDirZ,
                                        lHalfX = lHalfX, lHalfY = lHalfY, lHalfZ = lHalfZ,
                                        lColR = lColR, lColG = lColG, lColB = lColB,
                                        lGains = lGains,
                                        ambient = ambient,
                                        materialOverride = materialOverride
                                    )
                                } else flatShadedArgb
                            }
                        }
                    }
                }
            }
        }

        if (reuseSharedPreviewBuffer) {
            synchronized(previewBufferLock) {
                var bmp = sharedPreviewBitmap
                if (bmp == null || bmp.isRecycled || bmp.width != w || bmp.height != h) {
                    bmp?.recycle()
                    bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    sharedPreviewBitmap = bmp
                }
                bmp.setPixels(colorBuffer, 0, w, 0, 0, w, h)
                return bmp
            }
        }

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(colorBuffer, 0, w, 0, 0, w, h)
        return outBitmap
    }

    /**
     * Multi-Light Studio PBR & PMREM HDRI Environment Shader:
     * Accumulates diffuse + Blinn-Phong specular + Rim/Fresnel contribution across all enabled
     * [ThreeDLightSource] gizmos (`L1`, `L2`, `L3`...) with an analytical Studio Softbox HDRI Environment Map.
     */
    internal fun computeMultiLightPbrColor(
        baseArgb: Int,
        nx: Float,
        ny: Float,
        nz: Float,
        lightCount: Int,
        lDirX: FloatArray,
        lDirY: FloatArray,
        lDirZ: FloatArray,
        lHalfX: FloatArray,
        lHalfY: FloatArray,
        lHalfZ: FloatArray,
        lColR: FloatArray,
        lColG: FloatArray,
        lColB: FloatArray,
        lGains: FloatArray,
        ambient: Float,
        materialOverride: ThreeDMaterialOverride
    ): Int {
        val albedoR: Float
        val albedoG: Float
        val albedoB: Float
        val metalness: Float
        val roughness: Float
        val clearcoat: Float

        when (materialOverride) {
            ThreeDMaterialOverride.ORIGINAL_PBR -> {
                albedoR = ((baseArgb ushr 16) and 0xFF) / 255f
                albedoG = ((baseArgb ushr 8) and 0xFF) / 255f
                albedoB = (baseArgb and 0xFF) / 255f
                metalness = 0.15f
                roughness = 0.35f
                clearcoat = 0.25f
            }
            ThreeDMaterialOverride.MATTE_CLAY -> {
                albedoR = 0.85f
                albedoG = 0.80f
                albedoB = 0.76f
                metalness = 0.0f
                roughness = 0.88f
                clearcoat = 0.0f
            }
            ThreeDMaterialOverride.SILVER_CHROME -> {
                albedoR = 0.94f
                albedoG = 0.96f
                albedoB = 0.99f
                metalness = 1.0f
                roughness = 0.05f
                clearcoat = 0.65f
            }
            ThreeDMaterialOverride.GOLD_METALLIC -> {
                albedoR = 1.00f
                albedoG = 0.78f
                albedoB = 0.24f
                metalness = 1.0f
                roughness = 0.12f
                clearcoat = 0.50f
            }
            ThreeDMaterialOverride.GLOSSY_CERAMIC -> {
                albedoR = 0.94f
                albedoG = 0.97f
                albedoB = 1.00f
                metalness = 0.0f
                roughness = 0.08f
                clearcoat = 1.0f
            }
        }

        val specPower = ((1f - roughness).coerceAtLeast(0.05f).pow(2f) * 140f).coerceAtLeast(4f)
        val specStrength = (1f - roughness * 0.85f) * (0.45f + metalness * 0.95f + clearcoat * 0.55f)
        val fresnelRim = (1f - max(0f, nz)).pow(2.6f)

        var accumDiffR = 0f
        var accumDiffG = 0f
        var accumDiffB = 0f
        var accumSpecR = 0f
        var accumSpecG = 0f
        var accumSpecB = 0f
        var avgLightR = 0.92f
        var avgLightG = 0.95f
        var avgLightB = 1.00f
        var maxGain = 0.5f

        if (lightCount > 0) {
            var sumR = 0f
            var sumG = 0f
            var sumB = 0f
            for (i in 0 until lightCount) {
                val dx = lDirX[i]
                val dy = lDirY[i]
                val dz = lDirZ[i]
                val gain = lGains[i]
                val lr = lColR[i]
                val lg = lColG[i]
                val lb = lColB[i]

                if (gain > maxGain) maxGain = gain
                sumR += lr; sumG += lg; sumB += lb

                // Direct Lambertian + wrap-around rim contribution when light is behind model (dz < 0)
                val rawDot = nx * dx + ny * dy + nz * dz
                val nDotL = if (dz >= 0f) {
                    max(0f, rawDot)
                } else {
                    val backRim = max(0f, nx * dx + ny * dy) * fresnelRim * 1.45f
                    max(0f, rawDot * 0.45f) + backRim
                }

                accumDiffR += nDotL * gain * lr
                accumDiffG += nDotL * gain * lg
                accumDiffB += nDotL * gain * lb

                val nDotH = max(0f, nx * lHalfX[i] + ny * lHalfY[i] + nz * lHalfZ[i])
                val spec = nDotH.pow(specPower) * specStrength * gain
                accumSpecR += spec * lr
                accumSpecG += spec * lg
                accumSpecB += spec * lb
            }
            avgLightR = (sumR / lightCount).coerceIn(0.2f, 1f)
            avgLightG = (sumG / lightCount).coerceIn(0.2f, 1f)
            avgLightB = (sumB / lightCount).coerceIn(0.2f, 1f)
        }

        // Hemisphere Sky / Ground Ambient Fill
        val skyFactor = (-ny * 0.5f + 0.5f).coerceIn(0f, 1f)
        val hemiR = 0.24f + skyFactor * 0.68f
        val hemiG = 0.26f + skyFactor * 0.72f
        val hemiB = 0.32f + skyFactor * 0.78f

        // Procedural Studio Softbox PMREM HDRI Reflection along R = 2(N·V)N - V, where V = (0, 0, 1)
        val rx = 2f * nz * nx
        val ry = 2f * nz * ny
        val rz = 2f * nz * nz - 1f

        val sb1 = max(0f, rx * (-0.52f) + ry * (-0.62f) + rz * 0.58f).pow(if (roughness < 0.2f) 14f else 4f)
        val sb2 = max(0f, rx * 0.74f + ry * (-0.18f) + rz * 0.65f).pow(if (roughness < 0.2f) 18f else 5f)
        val horizonBand = (1f - abs(ry + 0.08f * rx).coerceIn(0f, 1f)).pow(if (roughness < 0.2f) 8f else 2.5f)
        val studioDome = (-ry * 0.5f + 0.5f).coerceIn(0f, 1f)

        val envIntensity = (studioDome * 0.42f + horizonBand * 0.68f + sb1 * 1.35f + sb2 * 0.95f) * (0.35f + maxGain * 0.55f)
        val envR = envIntensity * (0.72f + 0.28f * avgLightR)
        val envG = envIntensity * (0.76f + 0.24f * avgLightG)
        val envB = envIntensity * (0.84f + 0.16f * avgLightB)

        val kD = 1f - metalness * 0.82f
        val diffR = albedoR * kD * (ambient * hemiR + accumDiffR)
        val diffG = albedoG * kD * (ambient * hemiG + accumDiffG)
        val diffB = albedoB * kD * (ambient * hemiB + accumDiffB)

        val specTintR = if (metalness > 0.5f) albedoR else 1f
        val specTintG = if (metalness > 0.5f) albedoG else 1f
        val specTintB = if (metalness > 0.5f) albedoB else 1f

        val envReflectivity = (metalness * 0.88f + clearcoat * (0.28f + fresnelRim * 0.55f)) * (1f - roughness * 0.75f)
        val reflR = (envR * envReflectivity + accumSpecR) * specTintR + clearcoat * accumSpecR * 0.42f + fresnelRim * 0.22f * avgLightR * specTintR
        val reflG = (envG * envReflectivity + accumSpecG) * specTintG + clearcoat * accumSpecG * 0.42f + fresnelRim * 0.24f * avgLightG * specTintG
        val reflB = (envB * envReflectivity + accumSpecB) * specTintB + clearcoat * accumSpecB * 0.42f + fresnelRim * 0.28f * avgLightB * specTintB

        val finalR = ((diffR + reflR) * 255f).roundToInt().coerceIn(0, 255)
        val finalG = ((diffG + reflG) * 255f).roundToInt().coerceIn(0, 255)
        val finalB = ((diffB + reflB) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (finalR shl 16) or (finalG shl 8) or finalB
    }

    data class Rendered3DInsertBounds(
        val bitmap: Bitmap,
        val posX: Float,
        val posY: Float,
        val width: Float,
        val height: Float
    )

    /**
     * Computes exact artboard placement for a rendered 3D frame:
     * - If the 3D object touches or crosses the frustum boundary (e.g. zoomed in), preserves the
     *   full artboard frame (`0f, 0f, artboardWidthPx, artboardHeightPx`) so it is NEVER cropped into a small square.
     * - If the 3D object sits inside the frustum with transparent margin around it, trims empty border pixels
     *   and maps its exact projected position & dimensions onto the Artboard.
     */
    fun extractInsertBoundsAndBitmap(
        renderedBmp: Bitmap,
        artboardWidthPx: Int,
        artboardHeightPx: Int
    ): Rendered3DInsertBounds {
        val w = renderedBmp.width.coerceAtLeast(1)
        val h = renderedBmp.height.coerceAtLeast(1)
        val abW = artboardWidthPx.coerceAtLeast(1).toFloat()
        val abH = artboardHeightPx.coerceAtLeast(1).toFloat()
        val pixels = IntArray(w * h)
        renderedBmp.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val a = (pixels[rowOff + x] ushr 24) and 0xFF
                if (a > 4) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) {
            return Rendered3DInsertBounds(renderedBmp, 0f, 0f, abW, abH)
        }

        val touchesFrustumEdge = minX <= 4 || minY <= 4 || maxX >= w - 5 || maxY >= h - 5
        if (touchesFrustumEdge) {
            return Rendered3DInsertBounds(
                bitmap = renderedBmp,
                posX = 0f,
                posY = 0f,
                width = abW,
                height = abH
            )
        }

        val pad = 8
        val cropLeft = (minX - pad).coerceAtLeast(0)
        val cropTop = (minY - pad).coerceAtLeast(0)
        val cropRight = (maxX + pad).coerceAtMost(w - 1)
        val cropBottom = (maxY + pad).coerceAtMost(h - 1)
        val cropW = (cropRight - cropLeft + 1).coerceAtLeast(1)
        val cropH = (cropBottom - cropTop + 1).coerceAtLeast(1)

        if (cropW >= w * 0.94f && cropH >= h * 0.94f) {
            return Rendered3DInsertBounds(
                bitmap = renderedBmp,
                posX = 0f,
                posY = 0f,
                width = abW,
                height = abH
            )
        }

        val croppedBmp = com.zenith.studio.domain.rendering.BitmapBoundsGuard.safeCreateSubBitmap(
            renderedBmp, cropLeft, cropTop, cropW, cropH
        )
        val scaleX = abW / w.toFloat()
        val scaleY = abH / h.toFloat()
        return Rendered3DInsertBounds(
            bitmap = croppedBmp,
            posX = cropLeft * scaleX,
            posY = cropTop * scaleY,
            width = cropW * scaleX,
            height = cropH * scaleY
        )
    }
}

@Composable
fun ThreeDStagingStudioModal(
    initialMesh: ThreeDTriangleMesh,
    activeLayerBitmap: Bitmap? = null,
    artboardWidthPx: Int = 1080,
    artboardHeightPx: Int = 1350,
    onCommitRenderedPng: (uriString: String, modelName: String, posX: Float, posY: Float, width: Float, height: Float) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeMesh by remember(initialMesh) { mutableStateOf(initialMesh) }
    var rotX by remember { mutableFloatStateOf(18f) }
    var rotY by remember { mutableFloatStateOf(-28f) }
    var rotZ by remember { mutableFloatStateOf(0f) }
    var cameraZoom by remember { mutableFloatStateOf(1.0f) }
    var fisheyeDistortion by remember { mutableFloatStateOf(0f) }
    var meshSmoothness by remember { mutableFloatStateOf(128f) }
    var cornerBevelPct by remember { mutableFloatStateOf(12f) }
    var panXNorm by remember { mutableFloatStateOf(0f) }
    var panYNorm by remember { mutableFloatStateOf(0f) }

    // Module 7: Multi-Light Studio Scene Rig (Light 1, Light 2, + Add Light up to 5)
    var lights by remember { mutableStateOf(DEFAULT_STUDIO_3D_LIGHTS) }
    var selectedLightId by remember { mutableStateOf(DEFAULT_STUDIO_3D_LIGHTS.first().id) }
    var ambientFill by remember { mutableFloatStateOf(32f) }
    var materialOverride by remember { mutableStateOf(ThreeDMaterialOverride.ORIGINAL_PBR) }
    var showCustomLightColorSliders by remember { mutableStateOf(false) }

    // Surface Wrap & Invisible 3D Form state (Module 5.2 & 5.3)
    var wrappedDecalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var hideBaseMeshObject by remember { mutableStateOf(false) }
    var wrapScaleX by remember { mutableFloatStateOf(1.0f) }
    var wrapScaleY by remember { mutableFloatStateOf(1.0f) }
    var wrapOffsetX by remember { mutableFloatStateOf(0f) }
    var wrapOffsetY by remember { mutableFloatStateOf(0f) }
    var wrapRepeat by remember { mutableStateOf(false) }
    var modelLoadError by remember { mutableStateOf<String?>(null) }

    // 0 = Camera & Pose, 1 = Lighting, 2 = Surface Wrap, 3 = 3D Models
    var controlTab by remember { mutableIntStateOf(0) }
    var isRenderingCommit by remember { mutableStateOf(false) }

    val activeLight = lights.firstOrNull { it.id == selectedLightId } ?: lights.first()

    fun updateActiveLight(transform: (ThreeDLightSource) -> ThreeDLightSource) {
        lights = lights.map { if (it.id == activeLight.id) transform(it) else it }
    }

    // Dynamically rebuild procedural geometry when Mesh Smoothness or Corner Bevel changes
    LaunchedEffect(meshSmoothness.roundToInt(), cornerBevelPct.roundToInt()) {
        val presetId = activeMesh.proceduralPresetId
        if (presetId != null) {
            val rebuilt = withContext(Dispatchers.Default) {
                ThreeDGlbStagingEngine.buildProceduralMesh(
                    presetId = presetId,
                    title = activeMesh.name,
                    smoothnessSegments = meshSmoothness.roundToInt(),
                    cornerBevelPct = cornerBevelPct
                )
            }
            activeMesh = rebuilt
        }
    }

    val decalPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bmp = com.zenith.studio.data.repository.AssetImportEngine.decodeAndCacheUri(
                    context = context,
                    uriString = uri.toString()
                )
                withContext(Dispatchers.Main) {
                    if (bmp != null) {
                        wrappedDecalBitmap = bmp
                        modelLoadError = null
                    }
                }
            }
        }
    }

    // Live per-pixel Z-buffer & PMREM HDRI preview matched to the active Artboard aspect ratio
    val smoothShadingEnabled = meshSmoothness >= 24f
    val safeAbW = artboardWidthPx.coerceAtLeast(64)
    val safeAbH = artboardHeightPx.coerceAtLeast(64)
    val previewMaxEdge = 384f
    val previewScale = previewMaxEdge / max(safeAbW, safeAbH).toFloat()
    val previewW = (safeAbW * previewScale).roundToInt().coerceIn(160, 480)
    val previewH = (safeAbH * previewScale).roundToInt().coerceIn(160, 480)

    val previewRasterBitmap = remember(
        activeMesh,
        previewW, previewH,
        rotX, rotY, rotZ,
        cameraZoom, fisheyeDistortion, smoothShadingEnabled, panXNorm, panYNorm,
        lights, ambientFill,
        materialOverride,
        wrappedDecalBitmap, hideBaseMeshObject, wrapScaleX, wrapScaleY, wrapOffsetX, wrapOffsetY, wrapRepeat
    ) {
        ThreeDGlbStagingEngine.renderMeshToTransparentBitmap(
            mesh = activeMesh,
            widthPx = previewW,
            heightPx = previewH,
            rotXDeg = rotX,
            rotYDeg = rotY,
            rotZDeg = rotZ,
            cameraZoom = cameraZoom,
            panXNorm = panXNorm,
            panYNorm = panYNorm,
            ambientFillPct = ambientFill,
            materialOverride = materialOverride,
            wrappedDecalBitmap = wrappedDecalBitmap,
            wrapScaleX = wrapScaleX,
            wrapScaleY = wrapScaleY,
            wrapOffsetX = wrapOffsetX,
            wrapOffsetY = wrapOffsetY,
            wrapRepeat = wrapRepeat,
            hideBaseMeshObject = hideBaseMeshObject,
            fisheyeDistortionPct = fisheyeDistortion,
            smoothShading = smoothShadingEnabled,
            reuseSharedPreviewBuffer = true,
            lights = lights
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            ThreeDGlbStagingEngine.releaseSharedPreviewResources()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .clip(RoundedCornerShape(22.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(22.dp))
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ViewInAr, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "3D Studio Staging (${activeMesh.name})",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (controlTab == 1) {
                                "${lights.count { it.enabled }} active lights • Drag L1/L2 orbs on canvas to aim"
                            } else {
                                "${activeMesh.triangleCount} triangles • Orbit (1-finger), Zoom & Pan (2-finger)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (controlTab == 1) ZenithEmerald else TextSecondary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = {
                            rotX = 18f; rotY = -28f; rotZ = 0f
                            cameraZoom = 1.0f; fisheyeDistortion = 0f
                            panXNorm = 0f; panYNorm = 0f
                            lights = DEFAULT_STUDIO_3D_LIGHTS
                            selectedLightId = DEFAULT_STUDIO_3D_LIGHTS.first().id
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset Pose & Lights", tint = ElectricCyan, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (modelLoadError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF3A1820))
                        .border(1.dp, Color(0xFFFF5252), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = modelLoadError!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFF8A80),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Interactive 3D Viewport with Transparent Skybox Checkerboard + Draggable Multi-Light Gizmo Orbs
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(255.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, if (controlTab == 1) ZenithEmerald.copy(alpha = 0.7f) else HairlineBorder, RoundedCornerShape(16.dp))
                    .pointerInput(controlTab) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val vw = size.width.coerceAtLeast(1).toFloat()
                            val vh = size.height.coerceAtLeast(1).toFloat()

                            // When Lighting tab is active, hit-test Light Gizmo Orbs (L1, L2, ...) first!
                            var draggedLightId: String? = null
                            if (controlTab == 1) {
                                val hitRadiusPx = 30.dp.toPx()
                                var bestDist = hitRadiusPx
                                for (l in lights) {
                                    val lx = l.posXNorm * vw
                                    val ly = l.posYNorm * vh
                                    val d = kotlin.math.hypot(down.position.x - lx, down.position.y - ly)
                                    if (d <= bestDist) {
                                        bestDist = d
                                        draggedLightId = l.id
                                    }
                                }
                                if (draggedLightId != null) {
                                    selectedLightId = draggedLightId
                                }
                            }

                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (draggedLightId != null && pressed.size == 1) {
                                    val c = pressed.first()
                                    val nx = (c.position.x / vw).coerceIn(0.05f, 0.95f)
                                    val ny = (c.position.y / vh).coerceIn(0.06f, 0.94f)
                                    lights = lights.map { l ->
                                        if (l.id == draggedLightId) l.copy(posXNorm = nx, posYNorm = ny, enabled = true) else l
                                    }
                                    c.consume()
                                } else if (pressed.size >= 2) {
                                    val zoomChange = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    cameraZoom = (cameraZoom * zoomChange).coerceIn(0.10f, 10.0f)
                                    panXNorm = (panXNorm + pan.x / vw).coerceIn(-0.8f, 0.8f)
                                    panYNorm = (panYNorm + pan.y / vh).coerceIn(-0.8f, 0.8f)
                                    pressed.forEach { it.consume() }
                                } else {
                                    val c = pressed.first()
                                    val dx = c.position.x - c.previousPosition.x
                                    val dy = c.position.y - c.previousPosition.y
                                    if (abs(dx) > 0.1f || abs(dy) > 0.1f) {
                                        rotY = ((rotY + dx * 0.65f + 180f) % 360f) - 180f
                                        rotX = (rotX + dy * 0.65f).coerceIn(-180f, 180f)
                                        c.consume()
                                    }
                                }
                            } while (true)
                        }
                    }
                    .testTag("viewport_3d_staging"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawTransparentCheckerboard()
                }
                if (!previewRasterBitmap.isRecycled) {
                    Image(
                        bitmap = previewRasterBitmap.asImageBitmap(),
                        contentDescription = "3D Studio Live Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // On-Canvas Interactive Multi-Light Point Gizmos (when Lighting tab is active)
                if (controlTab == 1) {
                    val labelPaint = remember {
                        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            textAlign = android.graphics.Paint.Align.CENTER
                            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
                        }
                    }
                    Canvas(modifier = Modifier.fillMaxSize().testTag("canvas_3d_light_gizmos")) {
                        val centerObj = Offset(
                            size.width * (0.5f + panXNorm * 0.35f),
                            size.height * (0.5f + panYNorm * 0.35f)
                        )
                        val dashEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        labelPaint.textSize = 10.dp.toPx()

                        lights.forEach { light ->
                            val orbCenter = Offset(
                                light.posXNorm.coerceIn(0.05f, 0.95f) * size.width,
                                light.posYNorm.coerceIn(0.06f, 0.94f) * size.height
                            )
                            val isSelected = light.id == activeLight.id
                            val baseColor = Color(light.colorArgb.toInt())
                            val orbRadius = if (isSelected) 16.dp.toPx() else 13.dp.toPx()

                            // Directional ray from Light Orb to 3D Object Center
                            drawLine(
                                color = if (light.enabled) baseColor.copy(alpha = if (isSelected) 0.78f else 0.42f) else Color.Gray.copy(alpha = 0.25f),
                                start = orbCenter,
                                end = centerObj,
                                strokeWidth = if (isSelected) 2.2.dp.toPx() else 1.2.dp.toPx(),
                                pathEffect = dashEffect
                            )

                            // Target impact dot on 3D object center
                            drawCircle(
                                color = baseColor.copy(alpha = 0.45f),
                                radius = 4.dp.toPx(),
                                center = centerObj
                            )

                            // Glowing halo around active light gizmo
                            if (light.enabled) {
                                drawCircle(
                                    color = baseColor.copy(alpha = if (isSelected) 0.35f else 0.18f),
                                    radius = orbRadius * (if (isSelected) 1.75f else 1.35f),
                                    center = orbCenter
                                )
                            }

                            // Core light sphere
                            drawCircle(
                                color = if (light.enabled) baseColor else Color(0xFF374151),
                                radius = orbRadius,
                                center = orbCenter
                            )

                            // Selection ring border
                            drawCircle(
                                color = if (isSelected) ZenithEmerald else Color.White.copy(alpha = 0.85f),
                                radius = orbRadius,
                                center = orbCenter,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(
                                    width = if (isSelected) 2.6.dp.toPx() else 1.4.dp.toPx()
                                )
                            )

                            // Crisp L1 / L2 / L3 label centered inside the orb
                            labelPaint.color = if (light.enabled) android.graphics.Color.rgb(12, 16, 24) else android.graphics.Color.LTGRAY
                            drawContext.canvas.nativeCanvas.drawText(
                                light.shortCode,
                                orbCenter.x,
                                orbCenter.y + 3.5.dp.toPx(),
                                labelPaint
                            )
                        }
                    }

                    // Render crisp L1 / L2 badge labels inside each gizmo orb + top hint pill
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(ObsidianBackground.copy(alpha = 0.82f))
                                .border(1.dp, ZenithEmerald.copy(alpha = 0.55f), RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "Drag ${lights.joinToString("/") { it.shortCode }} orbs to aim light • Drag space to orbit",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = ZenithEmerald,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Sub-tabs: Camera & Pose | Lighting | Surface Wrap | 3D Models
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("Camera & Pose", "Lighting", "Surface Wrap", "3D Models").forEachIndexed { idx, label ->
                    val isSel = controlTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) ActiveBorderWhite else CardSurface)
                            .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable { controlTab = idx }
                            .testTag("tab_3d_staging_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (isSel) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            when (controlTab) {
                0 -> {
                    PrecisionJogWheel(
                        label = "Rotate X",
                        value = rotX,
                        onValueChange = { rotX = it.coerceIn(-180f, 180f) },
                        valueRange = -180f..180f,
                        step = 1f,
                        unitSuffix = "°",
                        accentColor = ZenithEmerald
                    )
                    PrecisionJogWheel(
                        label = "Rotate Y",
                        value = rotY,
                        onValueChange = { rotY = it.coerceIn(-180f, 180f) },
                        valueRange = -180f..180f,
                        step = 1f,
                        unitSuffix = "°",
                        accentColor = ElectricCyan
                    )
                    PrecisionJogWheel(
                        label = "Rotate Z",
                        value = rotZ,
                        onValueChange = { rotZ = it.coerceIn(-180f, 180f) },
                        valueRange = -180f..180f,
                        step = 1f,
                        unitSuffix = "°",
                        accentColor = ZenithEmerald
                    )
                    PrecisionJogWheel(
                        label = "Camera Zoom / FOV",
                        value = cameraZoom * 100f,
                        onValueChange = { cameraZoom = (it / 100f).coerceIn(0.10f, 10.0f) },
                        valueRange = 10f..1000f,
                        step = 5f,
                        unitSuffix = "%",
                        accentColor = ElectricCyan
                    )
                    PrecisionJogWheel(
                        label = "Fisheye / Lens Distortion",
                        value = fisheyeDistortion,
                        onValueChange = { fisheyeDistortion = it.coerceIn(0f, 100f) },
                        valueRange = 0f..100f,
                        step = 1f,
                        unitSuffix = "%",
                        accentColor = ZenithEmerald
                    )
                    PrecisionJogWheel(
                        label = "Mesh Smoothness (Subdivisions)",
                        value = meshSmoothness,
                        onValueChange = { meshSmoothness = it.coerceIn(16f, 256f) },
                        valueRange = 16f..256f,
                        step = 4f,
                        unitSuffix = " segs",
                        accentColor = ElectricCyan
                    )
                    if (activeMesh.proceduralPresetId == "primitive_square_cylinder") {
                        PrecisionJogWheel(
                            label = "Corner Bevel Radius (Square Tube)",
                            value = cornerBevelPct,
                            onValueChange = { cornerBevelPct = it.coerceIn(0f, 50f) },
                            valueRange = 0f..50f,
                            step = 1f,
                            unitSuffix = "%",
                            accentColor = ZenithEmerald
                        )
                    }
                }
                1 -> {
                    // Module 7: Multi-Light Selector Strip ([ Light 1 ], [ Light 2 ], [ + Add Light ])
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SCENE POINT LIGHTS (${lights.size}/5)",
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenithEmerald,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (activeLight.enabled) ZenithEmerald.copy(alpha = 0.18f) else CardSurface)
                                        .border(1.dp, if (activeLight.enabled) ZenithEmerald else HairlineBorder, RoundedCornerShape(6.dp))
                                        .clickable { updateActiveLight { it.copy(enabled = !it.enabled) } }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                        .testTag("btn_toggle_active_3d_light")
                                ) {
                                    Text(
                                        text = if (activeLight.enabled) "${activeLight.shortCode}: ON" else "${activeLight.shortCode}: OFF",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        color = if (activeLight.enabled) ZenithEmerald else TextMuted,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                if (lights.size > 1) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF3A1820))
                                            .border(1.dp, Color(0xFFFF5252), RoundedCornerShape(6.dp))
                                            .clickable {
                                                val remaining = lights.filterNot { it.id == activeLight.id }
                                                lights = remaining
                                                selectedLightId = remaining.first().id
                                            }
                                            .padding(horizontal = 7.dp, vertical = 3.dp)
                                            .testTag("btn_delete_active_3d_light")
                                    ) {
                                        Text(
                                            text = "Delete ${activeLight.shortCode}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            color = Color(0xFFFF8A80),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            lights.forEach { light ->
                                val isSel = light.id == activeLight.id
                                Row(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSel) CardSurfaceElevated else CardSurface)
                                        .border(
                                            width = if (isSel) 1.5.dp else 1.dp,
                                            color = if (isSel) ZenithEmerald else HairlineBorder,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { selectedLightId = light.id }
                                        .padding(horizontal = 10.dp)
                                        .testTag("pill_select_3d_${light.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (light.enabled) Color(light.colorArgb.toInt()) else Color.Gray
                                            )
                                            .border(1.dp, ActiveBorderWhite, CircleShape)
                                    )
                                    Text(
                                        text = "${light.shortCode} • ${light.name}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = if (isSel) ZenithEmerald else TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            if (lights.size < 5) {
                                val presetPositions = listOf(
                                    Triple(0.50f, 0.82f, 90f),
                                    Triple(0.18f, 0.72f, -95f),
                                    Triple(0.84f, 0.72f, 110f)
                                )
                                val presetColors = listOf(0xFFFF2E93L, 0xFFFFB300L, 0xFF00E676L)
                                Row(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ZenithEmerald.copy(alpha = 0.16f))
                                        .border(1.dp, ZenithEmerald, RoundedCornerShape(8.dp))
                                        .clickable {
                                            val nextNum = lights.size + 1
                                            val posIdx = (lights.size - 2).coerceIn(0, presetPositions.lastIndex)
                                            val (px, py, pz) = presetPositions[posIdx]
                                            val col = presetColors[posIdx % presetColors.size]
                                            val newLight = ThreeDLightSource(
                                                id = "light_${System.currentTimeMillis()}_$nextNum",
                                                name = "Light $nextNum",
                                                shortCode = "L$nextNum",
                                                enabled = true,
                                                posXNorm = px,
                                                posYNorm = py,
                                                posZ = pz,
                                                colorArgb = col,
                                                intensityPct = 110f
                                            )
                                            lights = lights + newLight
                                            selectedLightId = newLight.id
                                        }
                                        .padding(horizontal = 10.dp)
                                        .testTag("btn_add_3d_light"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "+ Add Light",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = ZenithEmerald,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }

                        // Active Light Color Swatches + Custom HSV Slider Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${activeLight.name.uppercase()} COLOR",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (showCustomLightColorSliders) "Hide Custom RGB" else "+ Custom Color",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { showCustomLightColorSliders = !showCustomLightColorSliders }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            STUDIO_3D_LIGHT_SWATCHES.forEach { swatch ->
                                val isSel = activeLight.colorArgb == swatch.colorArgb
                                Row(
                                    modifier = Modifier
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSel) CardSurfaceElevated else CardSurface)
                                        .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                        .clickable { updateActiveLight { it.copy(colorArgb = swatch.colorArgb) } }
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(Color(swatch.colorArgb.toInt()))
                                            .border(1.dp, ActiveBorderWhite, CircleShape)
                                    )
                                    Text(
                                        text = swatch.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = if (isSel) ZenithEmerald else TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (showCustomLightColorSliders) {
                            val hsv = remember(activeLight.colorArgb) {
                                FloatArray(3).also { android.graphics.Color.colorToHSV(activeLight.colorArgb.toInt(), it) }
                            }
                            PrecisionJogWheel(
                                label = "${activeLight.shortCode} Color Hue",
                                value = hsv[0],
                                onValueChange = { newHue ->
                                    val cInt = android.graphics.Color.HSVToColor(floatArrayOf(newHue.coerceIn(0f, 360f), hsv[1].coerceAtLeast(0.65f), hsv[2].coerceAtLeast(0.85f)))
                                    updateActiveLight { it.copy(colorArgb = 0xFF000000L or (cInt.toLong() and 0xFFFFFFL)) }
                                },
                                valueRange = 0f..360f,
                                step = 2f,
                                unitSuffix = "°",
                                accentColor = Color(activeLight.colorArgb.toInt())
                            )
                        }

                        PrecisionJogWheel(
                            label = "${activeLight.shortCode} Intensity",
                            value = activeLight.intensityPct,
                            onValueChange = { v -> updateActiveLight { it.copy(intensityPct = v.coerceIn(0f, 300f)) } },
                            valueRange = 0f..300f,
                            step = 2f,
                            unitSuffix = "%",
                            accentColor = ZenithEmerald
                        )

                        PrecisionJogWheel(
                            label = "${activeLight.shortCode} Depth / Distance (Z)",
                            value = activeLight.posZ,
                            onValueChange = { v -> updateActiveLight { it.copy(posZ = v.coerceIn(-200f, 200f)) } },
                            valueRange = -200f..200f,
                            step = 5f,
                            unitSuffix = "%",
                            accentColor = ElectricCyan
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.weight(1f)) {
                                PrecisionJogWheel(
                                    label = "${activeLight.shortCode} X Pos",
                                    value = activeLight.posXNorm * 100f,
                                    onValueChange = { v -> updateActiveLight { it.copy(posXNorm = (v / 100f).coerceIn(0.05f, 0.95f)) } },
                                    valueRange = 5f..95f,
                                    step = 1f,
                                    unitSuffix = "%",
                                    accentColor = ZenithEmerald
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                PrecisionJogWheel(
                                    label = "${activeLight.shortCode} Y Pos",
                                    value = activeLight.posYNorm * 100f,
                                    onValueChange = { v -> updateActiveLight { it.copy(posYNorm = (v / 100f).coerceIn(0.06f, 0.94f)) } },
                                    valueRange = 6f..94f,
                                    step = 1f,
                                    unitSuffix = "%",
                                    accentColor = ElectricCyan
                                )
                            }
                        }

                        PrecisionJogWheel(
                            label = "Global Ambient Fill",
                            value = ambientFill,
                            onValueChange = { ambientFill = it.coerceIn(0f, 100f) },
                            valueRange = 0f..100f,
                            step = 1f,
                            unitSuffix = "%",
                            accentColor = ElectricCyan
                        )

                        Text(
                            text = "MATERIAL OVERRIDE (STUDIO HDRI REFLECTIONS)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ThreeDMaterialOverride.entries.forEach { mat ->
                                val isSel = materialOverride == mat
                                Box(
                                    modifier = Modifier
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSel) ActiveBorderWhite else CardSurface)
                                        .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                                        .clickable { materialOverride = mat }
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mat.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = if (isSel) ObsidianBackground else TextSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
                2 -> {
                    // Module 5.2 & 5.3: 3D Surface Wrap & Invisible 3D Form Mode
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { decalPickerLauncher.launch("image/*") },
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBackground),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(36.dp).testTag("btn_wrap_image_from_gallery")
                            ) {
                                Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("+ Wrap Image from Gallery", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                            }
                            if (activeLayerBitmap != null) {
                                Button(
                                    onClick = { wrappedDecalBitmap = activeLayerBitmap },
                                    colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).height(36.dp).testTag("btn_wrap_selected_layer")
                                ) {
                                    Text("Wrap Selected Layer", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }

                        if (wrappedDecalBitmap != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Wrapped Decal Active (${wrappedDecalBitmap!!.width}×${wrappedDecalBitmap!!.height})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ZenithEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Clear Wrap",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFF5252),
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.clickable {
                                        wrappedDecalBitmap = null
                                        hideBaseMeshObject = false
                                    }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CardSurface)
                                .border(1.dp, if (hideBaseMeshObject) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Hide Base 3D Object (Invisible Form Mode)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Renders only the 3D-warped image floating in space with 3D lighting",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    color = TextSecondary
                                )
                            }
                            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                                checked = hideBaseMeshObject,
                                onCheckedChange = { hideBaseMeshObject = it },
                                modifier = Modifier.testTag("switch_hide_base_3d_object")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Wrap Tiling Mode",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(false to "Single Decal (Clamp)", true to "Repeat Tile").forEach { (rep, label) ->
                                    val active = wrapRepeat == rep
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (active) ActiveBorderWhite else CardSurface)
                                            .border(1.dp, if (active) ZenithEmerald else HairlineBorder, RoundedCornerShape(6.dp))
                                            .clickable { wrapRepeat = rep }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            color = if (active) ObsidianBackground else TextSecondary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        PrecisionJogWheel(
                            label = "Wrap Scale X",
                            value = wrapScaleX * 100f,
                            onValueChange = { wrapScaleX = (it / 100f).coerceIn(0.1f, 4.0f) },
                            valueRange = 10f..400f,
                            step = 5f,
                            unitSuffix = "%",
                            accentColor = ZenithEmerald
                        )
                        PrecisionJogWheel(
                            label = "Wrap Scale Y",
                            value = wrapScaleY * 100f,
                            onValueChange = { wrapScaleY = (it / 100f).coerceIn(0.1f, 4.0f) },
                            valueRange = 10f..400f,
                            step = 5f,
                            unitSuffix = "%",
                            accentColor = ElectricCyan
                        )
                        PrecisionJogWheel(
                            label = "Wrap Offset X",
                            value = wrapOffsetX * 100f,
                            onValueChange = { wrapOffsetX = (it / 100f).coerceIn(-1.0f, 1.0f) },
                            valueRange = -100f..100f,
                            step = 1f,
                            unitSuffix = "%",
                            accentColor = ZenithEmerald
                        )
                        PrecisionJogWheel(
                            label = "Wrap Offset Y",
                            value = wrapOffsetY * 100f,
                            onValueChange = { wrapOffsetY = (it / 100f).coerceIn(-1.0f, 1.0f) },
                            valueRange = -100f..100f,
                            step = 1f,
                            unitSuffix = "%",
                            accentColor = ElectricCyan
                        )
                    }
                }
                3 -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        BUILTIN_AND_ONLINE_3D_MODELS.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                pair.forEach { entry ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(CardSurface)
                                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                            .clickable {
                                                scope.launch(Dispatchers.IO) {
                                                    runCatching {
                                                        ThreeDGlbStagingEngine.loadCatalogEntry(
                                                            entry = entry,
                                                            context = context,
                                                            smoothnessSegments = meshSmoothness.roundToInt(),
                                                            cornerBevelPct = cornerBevelPct
                                                        )
                                                    }.onSuccess { loaded ->
                                                        withContext(Dispatchers.Main) {
                                                            activeMesh = loaded
                                                            modelLoadError = null
                                                        }
                                                    }.onFailure { err ->
                                                        withContext(Dispatchers.Main) {
                                                            modelLoadError = err.message ?: "Offline: Connect to the internet to download 3D model"
                                                        }
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Column {
                                            Text(entry.title, style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                                            Text(entry.category, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = ElectricCyan)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Zero-Lag "Render & Insert to Artboard" Supersampled 2K Commit Button
            Button(
                onClick = {
                    if (isRenderingCommit) return@Button
                    isRenderingCommit = true
                    scope.launch(Dispatchers.Default) {
                        val commitMesh = activeMesh.proceduralPresetId?.let { presetId ->
                            ThreeDGlbStagingEngine.buildProceduralMesh(
                                presetId = presetId,
                                title = activeMesh.name,
                                smoothnessSegments = max(meshSmoothness.roundToInt(), 160),
                                cornerBevelPct = cornerBevelPct
                            )
                        } ?: activeMesh

                        val targetMaxEdge = 2048f
                        val commitScale = targetMaxEdge / max(safeAbW, safeAbH).toFloat()
                        val renderW = (safeAbW * commitScale).roundToInt().coerceIn(512, 2048)
                        val renderH = (safeAbH * commitScale).roundToInt().coerceIn(512, 2048)

                        val renderedBmp = ThreeDGlbStagingEngine.renderMeshToTransparentBitmap(
                            mesh = commitMesh,
                            widthPx = renderW,
                            heightPx = renderH,
                            rotXDeg = rotX,
                            rotYDeg = rotY,
                            rotZDeg = rotZ,
                            cameraZoom = cameraZoom,
                            panXNorm = panXNorm,
                            panYNorm = panYNorm,
                            ambientFillPct = ambientFill,
                            materialOverride = materialOverride,
                            wrappedDecalBitmap = wrappedDecalBitmap,
                            wrapScaleX = wrapScaleX,
                            wrapScaleY = wrapScaleY,
                            wrapOffsetX = wrapOffsetX,
                            wrapOffsetY = wrapOffsetY,
                            wrapRepeat = wrapRepeat,
                            hideBaseMeshObject = hideBaseMeshObject,
                            fisheyeDistortionPct = fisheyeDistortion,
                            smoothShading = smoothShadingEnabled,
                            reuseSharedPreviewBuffer = false,
                            lights = lights
                        )
                        val insertBounds = ThreeDGlbStagingEngine.extractInsertBoundsAndBitmap(
                            renderedBmp = renderedBmp,
                            artboardWidthPx = safeAbW,
                            artboardHeightPx = safeAbH
                        )
                        val finalBmp = insertBounds.bitmap
                        val uriStr = withContext(Dispatchers.IO) {
                            com.zenith.studio.data.repository.AssetImportEngine.persistBitmapToMediaBlobStore(
                                context = context,
                                bitmap = finalBmp,
                                hintName = "3d_render_2k"
                            )
                        }
                        if (finalBmp !== renderedBmp && !renderedBmp.isRecycled) {
                            renderedBmp.recycle()
                        }
                        withContext(Dispatchers.Main) {
                            isRenderingCommit = false
                            onCommitRenderedPng(
                                uriStr,
                                "${activeMesh.name} (3D Render)",
                                insertBounds.posX,
                                insertBounds.posY,
                                insertBounds.width,
                                insertBounds.height
                            )
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp).testTag("btn_3d_render_and_insert")
            ) {
                if (isRenderingCommit) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ObsidianBackground)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Rendering Supersampled 2K Transparent 3D Layer...", fontWeight = FontWeight.ExtraBold)
                } else {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Render & Insert to Artboard (2K HD Transparent)", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

private fun DrawScope.drawTransparentCheckerboard() {
    val tile = 20.dp.toPx().coerceAtLeast(12f)
    val cols = (size.width / tile).toInt() + 1
    val rows = (size.height / tile).toInt() + 1
    val dark = Color(0xFF10141E)
    val light = Color(0xFF181E2C)
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            drawRect(
                color = if ((r + c) % 2 == 0) dark else light,
                topLeft = Offset(c * tile, r * tile),
                size = Size(tile, tile)
            )
        }
    }
}


