package com.zenith.studio.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.Vec2
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Immutable
data class WebCuratedAsset(
    val id: String,
    val title: String,
    val category: String,
    val kind: LayerKind = LayerKind.IMAGE,
    val shapeKind: ShapeKind = ShapeKind.ROUNDED_RECT,
    val colorArgb: Long = 0xFF00E676,
    val secondaryColorArgb: Long = 0xFF00E5FF,
    val defaultText: String = "",
    val resolutionLabel: String = "1024×1024 • ALPHA PNG",
    val svgNodes: List<Vec2> = emptyList()
)

@Immutable
data class PersistedImageAssetPair(
    val originalSourceUri: String,
    val previewProxyUri: String
)

/**
 * Result of decode-time downsampled image import:
 * - [previewBitmap] is strictly capped to [com.zenith.studio.engine.TierBudgetConfig.maxPreviewTexturePx].
 * - [assetPair.originalSourceUri] points to the untouched compressed original stored on disk
 *   so final export decodes 100% full resolution on demand (Sacred Export Parity).
 */
data class DownsampledImageImportResult(
    val previewBitmap: Bitmap,
    val assetPair: PersistedImageAssetPair,
    val originalWidthPx: Int,
    val originalHeightPx: Int,
    val previewWidthPx: Int,
    val previewHeightPx: Int,
    val registryId: String
)

sealed class AssetHydrationResult {
    data class Success(
        val bitmaps: Map<String, Bitmap>,
        val ownedBitmaps: List<Bitmap>
    ) : AssetHydrationResult()

    data class MissingAssets(
        val missing: List<com.zenith.studio.domain.rendering.MissingExportAsset>
    ) : AssetHydrationResult()
}

/**
 * 100% Offline & Local-First Asset Import & Texture Pool Engine.
 *
 * Strictly separates immutable full-resolution original sources (`orig_media_blob_<hash>.png` /
 * `originalSourceUri`) from downscaled Tier-2/Tier-3 viewport proxies (`media_blob_<hash>.webp` /
 * `imageUri`) so live editing stays fast while export ALWAYS hydrates 100% full-resolution pixels.
 */
object AssetImportEngine {
    private const val MAX_WORKING_TEXTURE_DIM_PX = 1024
    private const val MAX_NATIVE_HD_DIM_PX = 4096

    /**
     * Pyramidal Proxy Tiers for Dynamic Resolution Management:
     * - [TIER_1_ORIGINAL]: 1.0x full resolution (up to 4096px) for export, final render, and focused selected layer idle view.
     * - [TIER_2_WORKING]: 0.5x working resolution (capped at max 1024px) for standard unselected editing.
     * - [TIER_3_GESTURE]: 0.25x gesture resolution (capped at max 512px) for instant zero-lag gesture/drag feedback.
     */
    enum class ProxyTier(val maxDimPx: Int, val scaleRatio: Float) {
        TIER_1_ORIGINAL(4096, 1.0f),
        TIER_2_WORKING(1024, 0.5f),
        TIER_3_GESTURE(512, 0.25f)
    }

    private val proxyGeneratorScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    private val originalHighResSourceMap = ConcurrentHashMap<String, String>()
    private val localPersistedFileMap = ConcurrentHashMap<String, String>()
    private val localOriginalBlobFileMap = ConcurrentHashMap<String, String>()
    private val localTier3BlobFileMap = ConcurrentHashMap<String, String>()
    private val registryHandleByUri = ConcurrentHashMap<String, String>()
    private val hdFocusedUris: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val exportFullResTempMap = ConcurrentHashMap<String, Bitmap>()
    private val fullResExportDepth = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile
    private var backgroundProxySizePx: Int = 512

    @Volatile
    private var appFilesDir: File? = null

    @Volatile
    private var isUserDraggingState: Boolean = false

    @Volatile
    private var isScalingState: Boolean = false

    @Volatile
    private var isScrubbingSliderState: Boolean = false

    @Volatile
    private var activeSelectedLayerIds: Set<String> = emptySet()

    private val interactionProxyGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    fun updateCanvasInteractionState(
        isUserDragging: Boolean,
        isScaling: Boolean,
        isScrubbingSlider: Boolean,
        selectedLayerIds: Set<String> = activeSelectedLayerIds
    ) {
        val wasActive = isGestureProxyActive()
        val prevSelected = activeSelectedLayerIds
        isUserDraggingState = isUserDragging
        isScalingState = isScaling
        isScrubbingSliderState = isScrubbingSlider
        activeSelectedLayerIds = selectedLayerIds
        val nowActive = isGestureProxyActive()
        if (wasActive != nowActive || prevSelected != selectedLayerIds) {
            interactionProxyGeneration.incrementAndGet()
        }
    }

    fun isUserDragging(): Boolean = isUserDraggingState
    fun isScaling(): Boolean = isScalingState
    fun isScrubbingSlider(): Boolean = isScrubbingSliderState

    fun isGestureProxyActive(): Boolean =
        isUserDraggingState || isScalingState || isScrubbingSliderState

    fun isLayerCurrentlySelected(layerId: String?): Boolean =
        !layerId.isNullOrBlank() && layerId in activeSelectedLayerIds

    fun resolveTargetProxyTier(
        layerId: String? = null,
        isSelected: Boolean = isLayerCurrentlySelected(layerId),
        preferHdOriginal: Boolean = false,
        forceGestureProxy: Boolean = isGestureProxyActive()
    ): ProxyTier {
        return when {
            isFullResolutionExportActive() -> ProxyTier.TIER_1_ORIGINAL
            forceGestureProxy -> ProxyTier.TIER_3_GESTURE
            preferHdOriginal || isSelected -> ProxyTier.TIER_1_ORIGINAL
            else -> ProxyTier.TIER_2_WORKING
        }
    }

    fun setBackgroundProxySizePx(sizePx: Int) {
        val clamped = when {
            sizePx <= 160 -> 128
            sizePx <= 320 -> 256
            else -> 512
        }
        if (backgroundProxySizePx != clamped) {
            backgroundProxySizePx = clamped
            synchronized(proxyBitmapLruCache) {
                proxyBitmapLruCache.evictAll()
            }
            interactionProxyGeneration.incrementAndGet()
        }
    }

    fun getBackgroundProxySizePx(): Int = backgroundProxySizePx

    fun getActiveProxyGeneration(): Long =
        (backgroundProxySizePx.toLong() shl 16) xor
            hdFocusedUris.hashCode().toLong() xor
            (interactionProxyGeneration.get() shl 24) xor
            (if (isGestureProxyActive()) 0x5A5AL else 0x0L)

    fun isFullResolutionExportActive(): Boolean = fullResExportDepth.get() > 0

    /**
     * Synchronizes which image / texture URIs are currently marked with `ImageQualityMode.HD_ORIGINAL`
     * so unselected `AUTO_LOW_PROXY` images step down to a compact proxy texture while HD Focus layers
     * render at 100% crystal-clear native resolution.
     */
    fun syncActiveArtboardImageQualityModes(
        layers: List<LayerModel>,
        selectedLayerIds: Set<String> = activeSelectedLayerIds
    ) {
        if (selectedLayerIds != activeSelectedLayerIds) {
            activeSelectedLayerIds = selectedLayerIds
            interactionProxyGeneration.incrementAndGet()
        }
        val nextHdUris = HashSet<String>()
        for (layer in layers) {
            if (!layer.visible) continue
            // Only promote layers explicitly marked HD_ORIGINAL; selecting an AUTO_LOW_PROXY
            // image or merged layer stays on crisp Tier-2 proxy in RAM (4x export still hydrates Tier-1 from disk).
            if (layer.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL) {
                layer.imageUri?.takeIf { it.isNotBlank() }?.let { nextHdUris.add(it) }
                layer.shapeTexture.assetUri.takeIf { it.isNotBlank() }?.let { nextHdUris.add(it) }
            }
        }
        val removed = hdFocusedUris.filter { it !in nextHdUris }
        if (removed.isNotEmpty()) {
            hdFocusedUris.removeAll(removed.toSet())
        }
        val added = nextHdUris.filter { it !in hdFocusedUris }
        if (added.isNotEmpty()) {
            hdFocusedUris.addAll(added)
            if (backgroundProxySizePx > 384) {
                synchronized(proxyBitmapLruCache) {
                    proxyBitmapLruCache.trimToSize((proxyBitmapLruCache.maxSize() * 2) / 3)
                }
            }
        }
    }

    /**
     * Executes [block] inside a mandatory 100% Full-Resolution Export Pass:
     * - Bypasses all `lowResProxyBitmap` textures.
     * - Hydrates full-resolution bitmaps from `originalBlob` for every visible image layer and `shapeTexture`.
     * - Clears cached low-res layer bitmaps before and after export, releasing temporary full-res export bitmaps
     *   immediately when export completes.
     */
    fun <T> withFullResolutionExportPass(
        artboard: ArtboardModel? = null,
        block: () -> T
    ): T {
        fullResExportDepth.incrementAndGet()
        com.zenith.studio.domain.rendering.LayerBitmapCacheManager.clearAllCaches()
        try {
            if (artboard != null) {
                for (layer in artboard.layers) {
                    if (!layer.visible) continue
                    if (!layer.imageUri.isNullOrBlank() || layer.backupDataUrl.isNotBlank()) {
                        getCachedBitmap(
                            uriString = layer.imageUri,
                            backupDataUrl = layer.backupDataUrl,
                            preferHdOriginal = true,
                            forceTier = ProxyTier.TIER_1_ORIGINAL
                        )
                    }
                    if (layer.shapeTexture.enabled && (layer.shapeTexture.assetUri.isNotBlank() || layer.shapeTexture.backupDataUrl.isNotBlank())) {
                        getCachedBitmap(
                            uriString = layer.shapeTexture.assetUri,
                            backupDataUrl = layer.shapeTexture.backupDataUrl,
                            preferHdOriginal = true,
                            forceTier = ProxyTier.TIER_1_ORIGINAL
                        )
                    }
                }
            }
            return block()
        } finally {
            if (fullResExportDepth.decrementAndGet() <= 0) {
                fullResExportDepth.set(0)
                val tempBitmaps = exportFullResTempMap.values.toList()
                exportFullResTempMap.clear()
                for (bmp in tempBitmaps) {
                    val isStillHdCached = synchronized(hdFocusedBitmapCache) {
                        hdFocusedBitmapCache.snapshot().values.any { it === bmp }
                    }
                    val isStillMainCached = synchronized(bitmapLruCache) {
                        bitmapLruCache.snapshot().values.any { it === bmp }
                    }
                    if (!isStillHdCached && !isStillMainCached && !bmp.isRecycled) {
                        bmp.recycle()
                    }
                }
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.clearAllCaches()
            }
        }
    }

    @Volatile
    private var appContextRef: Context? = null

    fun getApplicationContextOrNull(): Context? = appContextRef

    fun initializeMediaBlobStore(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        val fDir = appCtx.filesDir
        appFilesDir = fDir
        File(fDir, "zenith_media_blobs").mkdirs()
        File(fDir, "imported_assets").mkdirs()
    }

    fun getMediaBlobDir(context: Context? = null): File? {
        val base = context?.applicationContext?.filesDir ?: appFilesDir ?: return null
        if (appFilesDir == null) appFilesDir = base
        return File(base, "zenith_media_blobs").apply { mkdirs() }
    }

    private fun deterministicBlobFileName(key: String, ext: String = "webp"): String {
        val digest = runCatching {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(key.toByteArray(Charsets.UTF_8))
            bytes.take(12).joinToString("") { "%02x".format(it) }
        }.getOrElse { kotlin.math.abs(key.hashCode()).toString() }
        return "media_blob_$digest.$ext"
    }

    private fun deterministicOriginalBlobFileName(key: String, ext: String = "webp"): String {
        val digest = runCatching {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(key.toByteArray(Charsets.UTF_8))
            bytes.take(12).joinToString("") { "%02x".format(it) }
        }.getOrElse { kotlin.math.abs(key.hashCode()).toString() }
        return "orig_media_blob_$digest.$ext"
    }

    private fun deterministicTier3BlobFileName(key: String, ext: String = "webp"): String {
        val digest = runCatching {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(key.toByteArray(Charsets.UTF_8))
            bytes.take(12).joinToString("") { "%02x".format(it) }
        }.getOrElse { kotlin.math.abs(key.hashCode()).toString() }
        return "tier3_media_blob_$digest.$ext"
    }

    fun compressBitmapWebp90(bitmap: Bitmap, out: java.io.OutputStream, quality: Int = 92) {
        val format = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            if (quality >= 99) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        bitmap.compress(format, quality.coerceIn(50, 100), out)
    }

    /**
     * Encodes an ARGB_8888 Bitmap into a compact, 100% alpha-preserving `data:image/webp;base64,...`
     * backup string so transparent PNGs and logos never turn into solid white boxes even if local
     * cache files are cleared.
     */
    fun encodeBitmapToTransparentWebpDataUrl(bitmap: Bitmap?, maxDim: Int = 768): String {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return ""
        return runCatching {
            val w = bitmap.width
            val h = bitmap.height
            val largest = max(w, h)
            val targetBmp = if (largest > maxDim) {
                val scale = maxDim.toFloat() / largest.toFloat()
                val nw = (w * scale).toInt().coerceAtLeast(1)
                val nh = (h * scale).toInt().coerceAtLeast(1)
                val outBmp = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
                outBmp.eraseColor(android.graphics.Color.TRANSPARENT)
                val c = Canvas(outBmp)
                val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                c.drawBitmap(bitmap, null, RectF(0f, 0f, nw.toFloat(), nh.toFloat()), p)
                outBmp
            } else if (bitmap.config != Bitmap.Config.ARGB_8888) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
            } else {
                bitmap
            }
            val baos = java.io.ByteArrayOutputStream()
            compressBitmapWebp90(targetBmp, baos, quality = 90)
            if (targetBmp !== bitmap && !targetBmp.isRecycled) {
                targetBmp.recycle()
            }
            val b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
            "data:image/webp;base64,$b64"
        }.getOrDefault("")
    }

    fun decodeDataUrlToBitmap(dataUrl: String?): Bitmap? {
        if (dataUrl.isNullOrBlank()) return null
        return runCatching {
            val cleanB64 = if (dataUrl.contains(",")) dataUrl.substringAfter(",") else dataUrl.trim()
            if (cleanB64.length < 16) return null
            val bytes = android.util.Base64.decode(cleanB64, android.util.Base64.DEFAULT)
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }

    /**
     * Scans `zenith_media_blobs`, `imported_assets`, `imported_images`, and `cacheDir`
     * against all actively referenced URIs/JSON payloads across saved projects, saved elements,
     * and the active workspace document, deleting orphaned blobs to keep storage < 80 MB.
     */
    fun collectOrphanedBlobsGarbage(
        context: Context,
        activeJsonPayloads: List<String>,
        forceAggressiveCacheTrim: Boolean = false
    ): Pair<Int, Long> {
        initializeMediaBlobStore(context)
        val now = System.currentTimeMillis()
        val gracePeriodMs = if (forceAggressiveCacheTrim) 60_000L else 600_000L
        var deletedCount = 0
        var freedBytes = 0L

        if (activeJsonPayloads.isEmpty()) {
            return 0 to 0L
        }

        val referencedFileNames = HashSet<String>()
        val fileRegex = Regex("([A-Za-z0-9_\\-.]+\\.(?:webp|png|jpg|jpeg|glb|svg))", RegexOption.IGNORE_CASE)
        val uriRegex = Regex("(?:imageUri|originalSourceUri|assetUri|url)\"\\s*:\\s*\"([^\"]+)\"")
        for (payload in activeJsonPayloads) {
            if (payload.isBlank()) continue
            fileRegex.findAll(payload).forEach { m ->
                referencedFileNames.add(m.value)
                referencedFileNames.add("orig_${m.value}")
                referencedFileNames.add("tier3_${m.value}")
            }
            uriRegex.findAll(payload).forEach { m ->
                val rawUri = m.groupValues.getOrNull(1).orEmpty()
                if (rawUri.isNotBlank()) {
                    val leaf = rawUri.substringAfterLast('/')
                    referencedFileNames.add(leaf)
                    referencedFileNames.add("orig_$leaf")
                    referencedFileNames.add("tier3_$leaf")
                    referencedFileNames.add(deterministicBlobFileName(rawUri, "webp"))
                    referencedFileNames.add(deterministicBlobFileName(rawUri, "png"))
                    referencedFileNames.add(deterministicOriginalBlobFileName(rawUri, "webp"))
                    referencedFileNames.add(deterministicOriginalBlobFileName(rawUri, "png"))
                    referencedFileNames.add(deterministicTier3BlobFileName(rawUri, "webp"))
                }
            }
        }
        for ((uriKey, filePath) in localPersistedFileMap) {
            val leaf = File(filePath).name
            referencedFileNames.add(leaf)
            referencedFileNames.add("orig_$leaf")
            referencedFileNames.add("tier3_$leaf")
            referencedFileNames.add(deterministicBlobFileName(uriKey, "webp"))
            referencedFileNames.add(deterministicOriginalBlobFileName(uriKey, "webp"))
            referencedFileNames.add(deterministicTier3BlobFileName(uriKey, "webp"))
        }
        for ((uriKey, filePath) in localOriginalBlobFileMap) {
            referencedFileNames.add(File(filePath).name)
            referencedFileNames.add(deterministicOriginalBlobFileName(uriKey, "webp"))
        }
        for ((uriKey, filePath) in localTier3BlobFileMap) {
            referencedFileNames.add(File(filePath).name)
            referencedFileNames.add(deterministicTier3BlobFileName(uriKey, "webp"))
        }

        val managedDirs = listOf(
            File(context.filesDir, "zenith_media_blobs"),
            File(context.filesDir, "imported_assets"),
            File(context.filesDir, "imported_images")
        )
        for (dir in managedDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            val files = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (f in files) {
                if (!f.isFile) continue
                val isRecent = (now - f.lastModified()) < gracePeriodMs
                if (!isRecent && f.name !in referencedFileNames) {
                    val len = f.length()
                    if (runCatching { f.delete() }.getOrDefault(false)) {
                        deletedCount++
                        freedBytes += len
                    }
                }
            }
        }

        val cacheFiles = runCatching { context.cacheDir.listFiles() }.getOrNull()
        if (cacheFiles != null) {
            for (cf in cacheFiles) {
                if (cf.isFile && (forceAggressiveCacheTrim || (now - cf.lastModified()) > gracePeriodMs)) {
                    val len = cf.length()
                    if (runCatching { cf.delete() }.getOrDefault(false)) {
                        deletedCount++
                        freedBytes += len
                    }
                }
            }
        }
        return deletedCount to freedBytes
    }

    /**
     * Tier 2 (Working / 0.5x, capped at max 1024px) LruCache for standard editing.
     */
    private val bitmapLruCache = object : android.util.LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024L / 10L).toInt().coerceIn(8 * 1024, 28 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: Bitmap,
            newValue: Bitmap?
        ) {
            if (evicted && !oldValue.isRecycled) {
                val sharedWithHd = synchronized(hdFocusedBitmapCache) {
                    hdFocusedBitmapCache.get(key) === oldValue
                }
                val sharedWithTier3 = synchronized(proxyBitmapLruCache) {
                    proxyBitmapLruCache.snapshot().values.any { it === oldValue }
                }
                if (!sharedWithHd && !sharedWithTier3) {
                    com.zenith.studio.domain.rendering.LayerBitmapCacheManager.offerToTexturePool(oldValue)
                }
            }
        }
    }

    /**
     * Tier 3 (Gesture / 0.25x, capped at max 512px) LruCache for instant gesture feedback.
     */
    private val proxyBitmapLruCache = object : android.util.LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024L / 16L).toInt().coerceIn(4 * 1024, 16 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    /**
     * Tier 1 (Original / 1.0x, up to 4096px) LruCache for export and selected-layer final render.
     */
    private val hdFocusedBitmapCache = object : android.util.LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(12 * 1024, 40 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    /**
     * Ultra-lightweight 64×64 ARGB_8888 thumbnail LRU cache dedicated to the Layers drawer
     * and texture picker previews so UI lists never retain full-res or 1024px bitmaps.
     */
    private const val MAX_THUMBNAIL_DIM_PX = 64

    private val thumbnailLruCache = object : android.util.LruCache<String, Bitmap>(2 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    fun isInHdFocusedMemoryCache(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        return synchronized(hdFocusedBitmapCache) {
            hdFocusedBitmapCache.get(uriString)?.let { !it.isRecycled } == true
        }
    }

    fun buildThumbnailBitmap(source: Bitmap): Bitmap {
        if (source.isRecycled) return source
        return buildDownscaledProxyBitmap(source, MAX_THUMBNAIL_DIM_PX)
    }

    /**
     * Returns a strictly <=64x64 cached thumbnail for UI list rows (Layers drawer, texture badge),
     * generating it on demand from Tier-3/Tier-2 cache without touching 4096px Tier-1 memory.
     */
    fun getThumbnailBitmap(uriString: String?, backupDataUrl: String = ""): Bitmap? {
        if (uriString.isNullOrBlank() && backupDataUrl.isBlank()) return null
        val effectiveKey = uriString?.takeIf { it.isNotBlank() } ?: "dataurl_${kotlin.math.abs(backupDataUrl.hashCode())}"
        synchronized(thumbnailLruCache) {
            thumbnailLruCache.get(effectiveKey)?.let { if (!it.isRecycled) return it }
        }
        val source = getCachedBitmap(
            uriString = uriString,
            backupDataUrl = backupDataUrl,
            preferHdOriginal = false,
            forceTier = ProxyTier.TIER_3_GESTURE
        ) ?: return null
        val thumb = buildThumbnailBitmap(source)
        synchronized(thumbnailLruCache) {
            thumbnailLruCache.put(effectiveKey, thumb)
        }
        return thumb
    }

    private fun currentMaxWorkingDim(): Int {
        val tierCap = com.zenith.studio.engine.DeviceTierProfiler.activeBudget.value.maxPreviewTexturePx
        val profileMax = com.zenith.studio.domain.rendering.DevicePerformanceProfile
            .currentSnapshot.value.maxWorkingTextureDimensionPx
        return kotlin.math.min(tierCap, kotlin.math.min(profileMax, MAX_WORKING_TEXTURE_DIM_PX))
            .coerceIn(512, tierCap.coerceAtLeast(512))
    }

    private fun effectiveProxyMaxDimPx(): Int {
        val baseProxy = backgroundProxySizePx.coerceIn(128, ProxyTier.TIER_3_GESTURE.maxDimPx)
        return if (hdFocusedUris.size > 3) {
            kotlin.math.min(baseProxy, 384)
        } else {
            baseProxy
        }
    }

    /**
     * Builds the downscaled bitmap for a specific [ProxyTier]:
     * - [ProxyTier.TIER_1_ORIGINAL]: 1.0x full resolution (capped at 4096px).
     * - [ProxyTier.TIER_2_WORKING]: 0.5x resolution (capped at max 1024px).
     * - [ProxyTier.TIER_3_GESTURE]: 0.25x resolution (capped at max 512px).
     */
    fun buildPyramidalTierBitmap(source: Bitmap, tier: ProxyTier): Bitmap {
        if (source.isRecycled) return source
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val largest = max(w, h)
        val targetMaxDim = when (tier) {
            ProxyTier.TIER_1_ORIGINAL -> MAX_NATIVE_HD_DIM_PX
            ProxyTier.TIER_2_WORKING -> {
                val halfLargest = (largest * ProxyTier.TIER_2_WORKING.scaleRatio).toInt().coerceAtLeast(1)
                kotlin.math.min(currentMaxWorkingDim(), halfLargest.coerceAtLeast(kotlin.math.min(largest, 256)))
            }
            ProxyTier.TIER_3_GESTURE -> {
                val quarterLargest = (largest * ProxyTier.TIER_3_GESTURE.scaleRatio).toInt().coerceAtLeast(1)
                kotlin.math.min(effectiveProxyMaxDimPx(), quarterLargest.coerceAtLeast(kotlin.math.min(largest, 128)))
            }
        }
        return buildDownscaledProxyBitmap(source, targetMaxDim)
    }

    private fun buildDownscaledProxyBitmap(source: Bitmap, maxProxyDim: Int): Bitmap {
        if (source.isRecycled) return source
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val largest = max(w, h)
        if (largest <= maxProxyDim) return source
        val scale = maxProxyDim.toFloat() / largest.toFloat()
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return runCatching {
            Bitmap.createScaledBitmap(source, nw, nh, true)
        }.getOrDefault(source)
    }

    private fun calculateInSampleSize(outWidth: Int, outHeight: Int, maxDim: Int): Int {
        val largest = max(outWidth, outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (largest / sampleSize > maxDim) {
            sampleSize *= 2
        }
        return sampleSize
    }

    fun getOriginalHighResSourceUri(workingUri: String?): String? {
        if (workingUri.isNullOrBlank()) return null
        return localOriginalBlobFileMap[workingUri] ?: originalHighResSourceMap[workingUri] ?: workingUri
    }

    fun evictLayerAsset(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        registryHandleByUri.remove(uriString)?.let { regId ->
            com.zenith.studio.engine.ResourceDisposalRegistry.unregister(regId)
        }
        synchronized(bitmapLruCache) {
            bitmapLruCache.remove(uriString)
        }
        synchronized(proxyBitmapLruCache) {
            proxyBitmapLruCache.remove(uriString)
            proxyBitmapLruCache.remove("${uriString}@tier3")
            proxyBitmapLruCache.remove("${uriString}@proxy_${effectiveProxyMaxDimPx()}")
        }
        synchronized(hdFocusedBitmapCache) {
            hdFocusedBitmapCache.remove(uriString)
        }
        synchronized(thumbnailLruCache) {
            thumbnailLruCache.remove(uriString)
        }
        hdFocusedUris.remove(uriString)
        originalHighResSourceMap.remove(uriString)
    }

    fun trimMemoryOnModalClose(isLowRamMode: Boolean = false) {
        synchronized(bitmapLruCache) {
            val targetSize = if (isLowRamMode) bitmapLruCache.maxSize() / 3 else (bitmapLruCache.maxSize() * 3) / 4
            bitmapLruCache.trimToSize(targetSize.coerceAtLeast(1024))
        }
        synchronized(proxyBitmapLruCache) {
            val targetSize = if (isLowRamMode) proxyBitmapLruCache.maxSize() / 2 else (proxyBitmapLruCache.maxSize() * 3) / 4
            proxyBitmapLruCache.trimToSize(targetSize.coerceAtLeast(512))
        }
    }

    fun cachedRamKilobytes(): Int {
        val mainKb = synchronized(bitmapLruCache) { bitmapLruCache.size() }
        val proxyKb = synchronized(proxyBitmapLruCache) { proxyBitmapLruCache.size() }
        val hdKb = synchronized(hdFocusedBitmapCache) { hdFocusedBitmapCache.size() }
        val thumbKb = synchronized(thumbnailLruCache) { thumbnailLruCache.size() }
        return mainKb + proxyKb + hdKb + thumbKb
    }

    /**
     * Memory-pressure shedding hook invoked by Android `onTrimMemory(level)` / `onLowMemory()`.
     * Sheds interactive preview RAM caches while NEVER deleting or overwriting untouched
     * full-resolution original source files on disk (Sacred Export Parity).
     */
    fun trimMemoryOnPressure(
        level: com.zenith.studio.engine.MemoryPressureLevel,
        visibleUris: Set<String> = emptySet()
    ): Int {
        return when (level) {
            com.zenith.studio.engine.MemoryPressureLevel.NORMAL -> 0
            com.zenith.studio.engine.MemoryPressureLevel.UI_HIDDEN,
            com.zenith.studio.engine.MemoryPressureLevel.MODERATE -> {
                var evicted = 0
                synchronized(hdFocusedBitmapCache) {
                    evicted += hdFocusedBitmapCache.snapshot().size
                    hdFocusedBitmapCache.evictAll()
                }
                if (visibleUris.isNotEmpty()) {
                    val keysToDrop = synchronized(bitmapLruCache) {
                        bitmapLruCache.snapshot().keys.filter { it !in visibleUris }
                    }
                    keysToDrop.forEach { uri ->
                        synchronized(bitmapLruCache) { bitmapLruCache.remove(uri) }
                        synchronized(proxyBitmapLruCache) {
                            proxyBitmapLruCache.remove(uri)
                            proxyBitmapLruCache.remove("${uri}@tier3")
                            proxyBitmapLruCache.remove("${uri}@proxy_${effectiveProxyMaxDimPx()}")
                        }
                        registryHandleByUri.remove(uri)?.let { regId ->
                            com.zenith.studio.engine.ResourceDisposalRegistry.unregister(regId)
                        }
                        evicted++
                    }
                } else {
                    synchronized(bitmapLruCache) {
                        val before = bitmapLruCache.snapshot().size
                        bitmapLruCache.trimToSize((bitmapLruCache.maxSize() / 4).coerceAtLeast(1024))
                        evicted += (before - bitmapLruCache.snapshot().size).coerceAtLeast(0)
                    }
                    synchronized(proxyBitmapLruCache) {
                        val before = proxyBitmapLruCache.snapshot().size
                        proxyBitmapLruCache.trimToSize((proxyBitmapLruCache.maxSize() / 4).coerceAtLeast(512))
                        evicted += (before - proxyBitmapLruCache.snapshot().size).coerceAtLeast(0)
                    }
                }
                evicted
            }
            com.zenith.studio.engine.MemoryPressureLevel.CRITICAL -> {
                val totalBefore = synchronized(bitmapLruCache) { bitmapLruCache.snapshot().size } +
                    synchronized(proxyBitmapLruCache) { proxyBitmapLruCache.snapshot().size } +
                    synchronized(hdFocusedBitmapCache) { hdFocusedBitmapCache.snapshot().size }
                clearAllMemoryCaches()
                totalBefore
            }
        }
    }

    fun clearAllMemoryCaches() {
        val regIds = registryHandleByUri.values.toList()
        registryHandleByUri.clear()
        regIds.forEach { com.zenith.studio.engine.ResourceDisposalRegistry.unregister(it) }
        synchronized(bitmapLruCache) {
            bitmapLruCache.evictAll()
        }
        synchronized(proxyBitmapLruCache) {
            proxyBitmapLruCache.evictAll()
        }
        synchronized(hdFocusedBitmapCache) {
            hdFocusedBitmapCache.evictAll()
        }
        synchronized(thumbnailLruCache) {
            thumbnailLruCache.evictAll()
        }
    }

    /**
     * Clears both in-memory LruCaches and runtime URI->File path maps.
     * Used during deep cleanup and to simulate a cold app restart / session restore in tests.
     */
    fun clearAllInMemoryCachesAndMaps() {
        clearAllMemoryCaches()
        originalHighResSourceMap.clear()
        localPersistedFileMap.clear()
        localOriginalBlobFileMap.clear()
        localTier3BlobFileMap.clear()
        hdFocusedUris.clear()
        exportFullResTempMap.clear()
    }

    /**
     * Warms ONLY the Tier-2 preview cache from a compact `backupDataUrl` if no bitmap is cached yet.
     * Strictly NEVER pollutes Tier-1 original caches or overwrites full-resolution disk blobs.
     */
    fun warmPreviewProxyCacheOnly(uriString: String?, backupDataUrl: String?) {
        if (uriString.isNullOrBlank() || backupDataUrl.isNullOrBlank()) return
        val alreadyInTier2 = synchronized(bitmapLruCache) {
            bitmapLruCache.get(uriString)?.let { !it.isRecycled } == true
        }
        if (alreadyInTier2) return
        val decoded = decodeDataUrlToBitmap(backupDataUrl) ?: return
        val tier2 = buildPyramidalTierBitmap(decoded, ProxyTier.TIER_2_WORKING)
        synchronized(bitmapLruCache) {
            bitmapLruCache.put(uriString, tier2)
        }
        if (tier2 !== decoded && !decoded.isRecycled) {
            decoded.recycle()
        }
    }

    /**
     * Stores all 3 pyramidal tiers in memory (`LruCache`) for the specified [keys].
     */
    private fun storePyramidalTiersInMemory(
        keys: List<String>,
        tier1Bmp: Bitmap,
        tier2Bmp: Bitmap,
        tier3Bmp: Bitmap
    ) {
        val proxyDim = effectiveProxyMaxDimPx()
        val thumbBmp = buildThumbnailBitmap(tier3Bmp)
        synchronized(hdFocusedBitmapCache) {
            for (k in keys) {
                if (k.isNotBlank()) hdFocusedBitmapCache.put(k, tier1Bmp)
            }
        }
        synchronized(bitmapLruCache) {
            for (k in keys) {
                if (k.isNotBlank()) bitmapLruCache.put(k, tier2Bmp)
            }
        }
        synchronized(proxyBitmapLruCache) {
            for (k in keys) {
                if (k.isNotBlank()) {
                    proxyBitmapLruCache.put("${k}@tier3", tier3Bmp)
                    proxyBitmapLruCache.put("${k}@proxy_$proxyDim", tier3Bmp)
                }
            }
        }
        synchronized(thumbnailLruCache) {
            for (k in keys) {
                if (k.isNotBlank()) thumbnailLruCache.put(k, thumbBmp)
            }
        }
    }

    /**
     * Generates and caches the 3 pyramidal proxy tiers (`1.0x` lossless PNG original,
     * `0.5x <= 1024px` Tier-2 working WebP proxy, `0.25x <= 512px` Tier-3 gesture WebP proxy)
     * using the exact same deterministic SHA-256 stem so cold restarts always resolve the original.
     */
    private fun persistPyramidalTiersToDisk(
        blobDir: File,
        primaryKey: String,
        aliasKeys: List<String>,
        tier1Bmp: Bitmap,
        tier2Bmp: Bitmap,
        tier3Bmp: Bitmap
    ): Pair<File, File> {
        val origBlobFile = File(blobDir, deterministicOriginalBlobFileName(primaryKey, "png"))
        val tier2BlobFile = File(blobDir, deterministicBlobFileName(primaryKey, "webp"))
        val tier3BlobFile = File(blobDir, deterministicTier3BlobFileName(primaryKey, "webp"))
        runCatching {
            if (!origBlobFile.exists() || origBlobFile.length() == 0L) {
                FileOutputStream(origBlobFile).use { out ->
                    tier1Bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
            FileOutputStream(tier2BlobFile).use { out ->
                compressBitmapWebp90(tier2Bmp, out, quality = 94)
            }
            FileOutputStream(tier3BlobFile).use { out ->
                compressBitmapWebp90(tier3Bmp, out, quality = 88)
            }
        }
        val origUri = Uri.fromFile(origBlobFile).toString()
        val tier2Uri = Uri.fromFile(tier2BlobFile).toString()
        val allKeys = (aliasKeys + primaryKey + origUri + tier2Uri).distinct()
        for (k in allKeys) {
            if (k.isNotBlank()) {
                localOriginalBlobFileMap[k] = origBlobFile.absolutePath
                localPersistedFileMap[k] = tier2BlobFile.absolutePath
                localTier3BlobFileMap[k] = tier3BlobFile.absolutePath
                originalHighResSourceMap[k] = origBlobFile.absolutePath
            }
        }
        return origBlobFile to tier2BlobFile
    }

    /**
     * Strictly persists BOTH the full-resolution lossless original asset (`orig_media_blob_<hash>.png`)
     * AND the downscaled viewport working proxy (`media_blob_<hash>.webp`) synchronously on disk,
     * returning both immutable references cleanly separated in [PersistedImageAssetPair].
     */
    fun persistOriginalAndProxyAssets(
        context: Context?,
        sourceKey: String,
        fullResBitmap: Bitmap
    ): PersistedImageAssetPair {
        if (context != null) {
            initializeMediaBlobStore(context)
        }
        val blobDir = getMediaBlobDir(context)
            ?: File(System.getProperty("java.io.tmpdir") ?: ".", "zenith_media_blobs").apply { mkdirs() }
        val effectiveKey = sourceKey.ifBlank { "blob_${System.currentTimeMillis()}" }
        val tier1Bmp = buildPyramidalTierBitmap(fullResBitmap, ProxyTier.TIER_1_ORIGINAL)
        val tier2Bmp = buildPyramidalTierBitmap(tier1Bmp, ProxyTier.TIER_2_WORKING)
        val tier3Bmp = buildPyramidalTierBitmap(tier2Bmp, ProxyTier.TIER_3_GESTURE)

        val origBlobFile = File(blobDir, deterministicOriginalBlobFileName(effectiveKey, "png"))
        val tier2BlobFile = File(blobDir, deterministicBlobFileName(effectiveKey, "webp"))
        val origUri = Uri.fromFile(origBlobFile).toString()
        val proxyUri = Uri.fromFile(tier2BlobFile).toString()
        val keys = listOfNotNull(origUri, proxyUri, sourceKey.takeIf { it.isNotBlank() }).distinct()

        storePyramidalTiersInMemory(keys, tier1Bmp, tier2Bmp, tier3Bmp)
        persistPyramidalTiersToDisk(
            blobDir = blobDir,
            primaryKey = effectiveKey,
            aliasKeys = keys,
            tier1Bmp = tier1Bmp,
            tier2Bmp = tier2Bmp,
            tier3Bmp = tier3Bmp
        )
        return PersistedImageAssetPair(
            originalSourceUri = origUri,
            previewProxyUri = proxyUri
        )
    }

    /**
     * Persists a self-contained merged/rasterized full-resolution bitmap (lossless original on disk
     * + Tier-2/Tier-3 viewport proxies + 64×64 thumbnail in RAM) so 4x export resolves 100% lossless
     * pixels from disk while interactive editing never pins a 4096px bitmap in `hdFocusedBitmapCache`.
     */
    fun persistFullResMergedAssetPair(
        context: Context?,
        keyHint: String,
        fullResBitmap: Bitmap
    ): PersistedImageAssetPair {
        val pair = persistOriginalAndProxyAssets(
            context = context,
            sourceKey = keyHint,
            fullResBitmap = fullResBitmap
        )
        val origFile = resolveOriginalFileForUri(context, pair.originalSourceUri)
        if (origFile != null && origFile.exists() && origFile.length() > 0L) {
            // Release full-res master from live RAM cache; Tier-2 working proxy, Tier-3 gesture proxy,
            // and 64x64 thumbnail stay hot in RAM while export hydrates full-res straight from origFile.
            synchronized(hdFocusedBitmapCache) {
                hdFocusedBitmapCache.remove(pair.originalSourceUri)
                hdFocusedBitmapCache.remove(pair.previewProxyUri)
                if (keyHint.isNotBlank()) hdFocusedBitmapCache.remove(keyHint)
            }
        }
        return pair
    }

    /**
     * Evaluates the explicit [com.zenith.studio.domain.rendering.AssetResolutionState] of [layer].
     */
    fun resolveLayerAssetState(
        context: Context?,
        layer: LayerModel
    ): com.zenith.studio.domain.rendering.AssetResolutionState {
        val orig = layer.originalSourceUri?.takeIf { it.isNotBlank() }
        val proxy = layer.imageUri?.takeIf { it.isNotBlank() }
        val resolvedFile = orig?.let { resolveOriginalFileForUri(context, it) }
            ?: proxy?.let { resolveOriginalFileForUri(context, it) }
        if (resolvedFile != null && resolvedFile.exists() && resolvedFile.length() > 0L) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(resolvedFile.absolutePath, opts)
            return com.zenith.studio.domain.rendering.AssetResolutionState.FullResAvailable(
                resolvedUri = Uri.fromFile(resolvedFile).toString(),
                widthPx = opts.outWidth.coerceAtLeast(1),
                heightPx = opts.outHeight.coerceAtLeast(1),
                isSelfContainedMerged = layer.isSelfContainedFullRes
            )
        }
        if (layer.isSelfContainedFullRes) {
            val cached = getCachedBitmap(
                uriString = orig ?: proxy,
                backupDataUrl = layer.backupDataUrl,
                preferHdOriginal = true,
                forceTier = ProxyTier.TIER_1_ORIGINAL
            )
            if (cached != null && !cached.isRecycled) {
                return com.zenith.studio.domain.rendering.AssetResolutionState.FullResAvailable(
                    resolvedUri = orig ?: proxy.orEmpty(),
                    widthPx = cached.width,
                    heightPx = cached.height,
                    isSelfContainedMerged = true
                )
            }
        }
        val proxyBmp = getCachedBitmap(
            uriString = proxy ?: orig,
            backupDataUrl = layer.backupDataUrl,
            preferHdOriginal = false,
            forceTier = ProxyTier.TIER_2_WORKING
        )
        if (proxyBmp != null && !proxyBmp.isRecycled) {
            return com.zenith.studio.domain.rendering.AssetResolutionState.ProxyFallback(
                proxyUri = proxy ?: orig.orEmpty(),
                widthPx = proxyBmp.width,
                heightPx = proxyBmp.height
            )
        }
        return com.zenith.studio.domain.rendering.AssetResolutionState.Missing(
            expectedUri = orig ?: proxy.orEmpty()
        )
    }

    fun cacheBitmapDirectly(uriString: String, bitmap: Bitmap, context: Context? = null) {
        if (uriString.isBlank() || bitmap.isRecycled) return
        val tier1Bmp = buildPyramidalTierBitmap(bitmap, ProxyTier.TIER_1_ORIGINAL)
        val tier2Bmp = buildPyramidalTierBitmap(tier1Bmp, ProxyTier.TIER_2_WORKING)
        val tier3Bmp = buildPyramidalTierBitmap(tier2Bmp, ProxyTier.TIER_3_GESTURE)
        storePyramidalTiersInMemory(listOf(uriString), tier1Bmp, tier2Bmp, tier3Bmp)
        originalHighResSourceMap[uriString] = uriString

        val isMainThread = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
        if (isMainThread) {
            proxyGeneratorScope.launch {
                val blobDir = getMediaBlobDir(context)
                if (blobDir != null && !tier1Bmp.isRecycled) {
                    persistPyramidalTiersToDisk(
                        blobDir = blobDir,
                        primaryKey = uriString,
                        aliasKeys = listOf(uriString),
                        tier1Bmp = tier1Bmp,
                        tier2Bmp = tier2Bmp,
                        tier3Bmp = tier3Bmp
                    )
                }
            }
        } else {
            runCatching {
                val blobDir = getMediaBlobDir(context)
                if (blobDir != null) {
                    persistPyramidalTiersToDisk(
                        blobDir = blobDir,
                        primaryKey = uriString,
                        aliasKeys = listOf(uriString),
                        tier1Bmp = tier1Bmp,
                        tier2Bmp = tier2Bmp,
                        tier3Bmp = tier3Bmp
                    )
                }
            }
        }
    }

    fun persistBitmapAndReturnStableUri(context: Context?, keyHint: String, bitmap: Bitmap): String {
        val pair = persistOriginalAndProxyAssets(
            context = context,
            sourceKey = keyHint,
            fullResBitmap = bitmap
        )
        return pair.previewProxyUri
    }

    /**
     * Resolves the full-resolution original file on disk for [uriString].
     * Strictly NEVER returns a downscaled `media_blob_*` or `tier3_media_blob_*` proxy file
     * as an original — if given a proxy URI from a legacy project, maps its deterministic stem
     * to its sibling `orig_media_blob_<hash>.png` (or `.webp`) file.
     */
    fun resolveOriginalFileForUri(context: Context?, uriString: String?): File? {
        if (uriString.isNullOrBlank()) return null
        if (context != null) initializeMediaBlobStore(context)
        val blobDir = getMediaBlobDir(context)

        fun isProxyFileName(name: String): Boolean =
            name.startsWith("media_blob_") || name.startsWith("tier3_media_blob_")

        fun findSiblingOriginalForProxy(proxyFileName: String, preferredParent: File?): File? {
            val stem = proxyFileName
                .removePrefix("tier3_")
                .substringBeforeLast('.')
            val dirs = listOfNotNull(preferredParent, blobDir).distinct()
            val candidateNames = listOf(
                "orig_$stem.png",
                "orig_$stem.webp",
                "orig_$stem.jpg",
                "orig_$stem.jpeg",
                "orig_$proxyFileName"
            ).distinct()
            for (dir in dirs) {
                for (name in candidateNames) {
                    val f = File(dir, name)
                    if (f.exists() && f.length() > 0L) return f
                }
            }
            return null
        }

        // 1. Direct file:// or absolute path
        val directPath = when {
            uriString.startsWith("file://") -> runCatching { Uri.parse(uriString).path }.getOrNull()
            uriString.startsWith("/") -> uriString
            else -> null
        }
        if (!directPath.isNullOrBlank()) {
            val directFile = File(directPath)
            if (isProxyFileName(directFile.name)) {
                findSiblingOriginalForProxy(directFile.name, directFile.parentFile)?.let { return it }
            } else if (directFile.exists() && directFile.length() > 0L) {
                return directFile
            }
        }

        // 2. Runtime original path map (populated during import)
        localOriginalBlobFileMap[uriString]?.let { mapped ->
            val mf = File(mapped)
            if (mf.exists() && mf.length() > 0L && !isProxyFileName(mf.name)) return mf
        }

        // 3. Deterministic hash lookup in zenith_media_blobs (survives cold app restarts)
        if (blobDir != null) {
            for (ext in listOf("png", "webp", "jpg", "jpeg")) {
                val candidate = File(blobDir, deterministicOriginalBlobFileName(uriString, ext))
                if (candidate.exists() && candidate.length() > 0L) return candidate
            }
            if (!directPath.isNullOrBlank()) {
                val leaf = File(directPath).name
                if (leaf.isNotBlank() && !isProxyFileName(leaf)) {
                    val f = File(blobDir, leaf)
                    if (f.exists() && f.length() > 0L) return f
                }
            }
        }
        return null
    }

    /**
     * Decodes the true full-resolution original bitmap for [uriString] at native resolution
     * (`inSampleSize = 1`, `inScaled = false`, `ARGB_8888`) with EXIF orientation applied.
     * Strictly returns `null` if the original source cannot be resolved (NEVER silently falls back
     * to a viewport proxy or low-res `backupDataUrl`).
     */
    fun decodeFullResolutionOriginal(context: Context, uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        if (uriString.startsWith("data:image/")) {
            return decodeDataUrlToBitmap(uriString)
        }
        val origFile = resolveOriginalFileForUri(context, uriString)
        if (origFile != null && origFile.exists() && origFile.length() > 0L) {
            return runCatching {
                val exifOrientation = runCatching {
                    android.media.ExifInterface(origFile.absolutePath).getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL
                    )
                }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = 1
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val raw = BitmapFactory.decodeFile(origFile.absolutePath, opts)
                if (raw != null) applyExifOrientation(raw, exifOrientation) else null
            }.getOrNull()
        }
        if (uriString.startsWith("content://")) {
            return runCatching {
                val uri = Uri.parse(uriString)
                val exifOrientation = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        android.media.ExifInterface(stream).getAttributeInt(
                            android.media.ExifInterface.TAG_ORIENTATION,
                            android.media.ExifInterface.ORIENTATION_NORMAL
                        )
                    } ?: android.media.ExifInterface.ORIENTATION_NORMAL
                }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = 1
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val raw = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
                if (raw != null) applyExifOrientation(raw, exifOrientation) else null
            }.getOrNull()
        }
        return null
    }

    /**
     * Strictly hydrates every visible image layer and enabled shape texture across [artboards]
     * from its full-resolution original source BEFORE any export rendering begins.
     *
     * - When [allowProxyFallback] is `false` (default), any missing original file returns
     *   [AssetHydrationResult.MissingAssets] (and recycles any already-decoded bitmaps) so the
     *   export state machine surfaces an explicit error banner instead of silently degrading quality.
     * - When [allowProxyFallback] is `true`, missing originals fall back explicitly to the cached
     *   proxy / backup data URL at the user's request.
     */
    fun hydrateFullResAssetsForExport(
        context: Context,
        artboards: List<ArtboardModel>,
        allowProxyFallback: Boolean = false,
        onProgress: (loaded: Int, total: Int) -> Unit = { _, _ -> }
    ): AssetHydrationResult {
        initializeMediaBlobStore(context)

        data class AssetRequirement(
            val layerId: String,
            val layerName: String,
            val originalUri: String?,
            val proxyUri: String?,
            val backupDataUrl: String,
            val isShapeTexture: Boolean,
            val isSelfContainedFullRes: Boolean = false
        )

        val requirements = mutableListOf<AssetRequirement>()
        for (ab in artboards) {
            for (layer in ab.layers) {
                if (!layer.visible || layer.opacity <= 0.002f) continue
                if (layer.kind == LayerKind.IMAGE) {
                    val orig = layer.originalSourceUri?.takeIf { it.isNotBlank() }
                    val proxy = layer.imageUri?.takeIf { it.isNotBlank() }
                    if (orig != null || proxy != null || layer.backupDataUrl.isNotBlank()) {
                        requirements.add(
                            AssetRequirement(
                                layerId = layer.id,
                                layerName = layer.name.ifBlank { "Image Layer" },
                                originalUri = orig,
                                proxyUri = proxy,
                                backupDataUrl = layer.backupDataUrl,
                                isShapeTexture = false,
                                isSelfContainedFullRes = layer.isSelfContainedFullRes
                            )
                        )
                    }
                }
                if (layer.shapeTexture.enabled) {
                    val stOrig = layer.shapeTexture.originalSourceUri.takeIf { it.isNotBlank() }
                    val stProxy = layer.shapeTexture.assetUri.takeIf { it.isNotBlank() }
                    if (stOrig != null || stProxy != null || layer.shapeTexture.backupDataUrl.isNotBlank()) {
                        requirements.add(
                            AssetRequirement(
                                layerId = layer.id,
                                layerName = "${layer.name.ifBlank { "Shape" }} (Texture)",
                                originalUri = stOrig,
                                proxyUri = stProxy,
                                backupDataUrl = layer.shapeTexture.backupDataUrl,
                                isShapeTexture = true,
                                isSelfContainedFullRes = false
                            )
                        )
                    }
                }
            }
        }

        val total = requirements.size
        onProgress(0, total)
        if (total == 0) {
            return AssetHydrationResult.Success(emptyMap(), emptyList())
        }

        val hydratedMap = HashMap<String, Bitmap>()
        val ownedBitmaps = ArrayList<Bitmap>(total)
        val missingAssets = ArrayList<com.zenith.studio.domain.rendering.MissingExportAsset>()
        var loaded = 0

        for (req in requirements) {
            val layerKey = if (req.isShapeTexture) "tex:${req.layerId}" else "layer:${req.layerId}"
            val lookupKeys = listOfNotNull(req.originalUri, req.proxyUri).distinct()
            val alreadyDecoded = lookupKeys.firstNotNullOfOrNull { hydratedMap[it] }
            if (alreadyDecoded != null && !alreadyDecoded.isRecycled) {
                hydratedMap[layerKey] = alreadyDecoded
                for (k in lookupKeys) hydratedMap[k] = alreadyDecoded
                loaded++
                onProgress(loaded, total)
                continue
            }

            // Try originalSourceUri first, then derive original from proxyUri (legacy sessions)
            var fullResBmp = req.originalUri?.let { decodeFullResolutionOriginal(context, it) }
                ?: req.proxyUri?.let { decodeFullResolutionOriginal(context, it) }

            // Self-contained merged/rasterized layers persist their own full-res pixels internally and
            // must NEVER emit a false "Full-Resolution Source Missing" error during 4x export.
            if ((fullResBmp == null || fullResBmp.isRecycled) && req.isSelfContainedFullRes) {
                fullResBmp = getCachedBitmap(
                    uriString = req.originalUri ?: req.proxyUri,
                    backupDataUrl = req.backupDataUrl,
                    preferHdOriginal = true,
                    forceTier = ProxyTier.TIER_1_ORIGINAL
                ) ?: decodeDataUrlToBitmap(req.backupDataUrl)?.also { ownedBitmaps.add(it) }
            }

            if (fullResBmp != null && !fullResBmp.isRecycled) {
                if (!req.isSelfContainedFullRes) {
                    ownedBitmaps.add(fullResBmp)
                }
                hydratedMap[layerKey] = fullResBmp
                for (k in lookupKeys) hydratedMap[k] = fullResBmp
                loaded++
                onProgress(loaded, total)
            } else if (allowProxyFallback) {
                val proxyBmp = getCachedBitmap(
                    uriString = req.proxyUri ?: req.originalUri,
                    backupDataUrl = req.backupDataUrl,
                    preferHdOriginal = false,
                    forceTier = ProxyTier.TIER_2_WORKING
                ) ?: decodeDataUrlToBitmap(req.backupDataUrl)?.also { ownedBitmaps.add(it) }
                if (proxyBmp != null && !proxyBmp.isRecycled) {
                    hydratedMap[layerKey] = proxyBmp
                    for (k in lookupKeys) hydratedMap[k] = proxyBmp
                }
                loaded++
                onProgress(loaded, total)
            } else {
                missingAssets.add(
                    com.zenith.studio.domain.rendering.MissingExportAsset(
                        layerId = req.layerId,
                        layerName = req.layerName,
                        expectedUri = req.originalUri ?: req.proxyUri.orEmpty(),
                        isShapeTexture = req.isShapeTexture
                    )
                )
            }
        }

        if (missingAssets.isNotEmpty() && !allowProxyFallback) {
            releaseHydratedExportBitmaps(ownedBitmaps)
            return AssetHydrationResult.MissingAssets(missingAssets)
        }
        return AssetHydrationResult.Success(hydratedMap, ownedBitmaps)
    }

    /**
     * Deterministically recycles all temporary full-resolution bitmaps decoded exclusively for export.
     */
    fun releaseHydratedExportBitmaps(ownedBitmaps: List<Bitmap>) {
        if (ownedBitmaps.isEmpty()) return
        for (bmp in ownedBitmaps) {
            if (bmp.isRecycled) continue
            val sharedWithPreview = synchronized(bitmapLruCache) {
                bitmapLruCache.snapshot().values.any { it === bmp }
            } || synchronized(hdFocusedBitmapCache) {
                hdFocusedBitmapCache.snapshot().values.any { it === bmp }
            } || synchronized(proxyBitmapLruCache) {
                proxyBitmapLruCache.snapshot().values.any { it === bmp }
            }
            if (!sharedWithPreview) {
                bmp.recycle()
            }
        }
    }

    fun persistBitmapToMediaBlobStore(context: Context?, bitmap: Bitmap, hintName: String = "media"): String {
        return persistBitmapAndReturnStableUri(
            context = context,
            keyHint = "${hintName}_${System.currentTimeMillis()}",
            bitmap = bitmap
        )
    }

    /**
     * Retrieves a cached bitmap for [tier] without blocking if an alternative pyramidal tier is already in RAM.
     */
    fun getCachedBitmapForTier(
        uriString: String?,
        tier: ProxyTier,
        backupDataUrl: String? = null
    ): Bitmap? {
        return getCachedBitmap(
            uriString = uriString,
            backupDataUrl = backupDataUrl,
            preferHdOriginal = (tier == ProxyTier.TIER_1_ORIGINAL),
            forceTier = tier
        )
    }

    fun getCachedBitmap(
        uriString: String?,
        backupDataUrl: String? = null,
        preferHdOriginal: Boolean = false,
        forceTier: ProxyTier? = null
    ): Bitmap? {
        if (uriString.isNullOrBlank() && backupDataUrl.isNullOrBlank()) return null
        val effectiveKey = uriString?.takeIf { it.isNotBlank() } ?: "dataurl_${kotlin.math.abs(backupDataUrl.hashCode())}"
        val isExportPass = isFullResolutionExportActive()

        val targetTier: ProxyTier = when {
            isExportPass -> ProxyTier.TIER_1_ORIGINAL
            forceTier != null -> forceTier
            isGestureProxyActive() -> ProxyTier.TIER_3_GESTURE
            preferHdOriginal || (uriString != null && uriString in hdFocusedUris) -> ProxyTier.TIER_1_ORIGINAL
            else -> ProxyTier.TIER_2_WORKING
        }

        // 1. Check exact requested tier in LruCache
        when (targetTier) {
            ProxyTier.TIER_1_ORIGINAL -> {
                if (isExportPass) {
                    exportFullResTempMap[effectiveKey]?.let { if (!it.isRecycled) return it }
                }
                synchronized(hdFocusedBitmapCache) {
                    hdFocusedBitmapCache.get(effectiveKey)?.let { if (!it.isRecycled) return it }
                }
            }
            ProxyTier.TIER_2_WORKING -> {
                synchronized(bitmapLruCache) {
                    bitmapLruCache.get(effectiveKey)?.let { if (!it.isRecycled) return it }
                }
                synchronized(hdFocusedBitmapCache) {
                    hdFocusedBitmapCache.get(effectiveKey)?.let { hd ->
                        if (!hd.isRecycled) {
                            val tier2 = buildPyramidalTierBitmap(hd, ProxyTier.TIER_2_WORKING)
                            synchronized(bitmapLruCache) {
                                bitmapLruCache.put(effectiveKey, tier2)
                            }
                            return tier2
                        }
                    }
                }
            }
            ProxyTier.TIER_3_GESTURE -> {
                val proxyDim = effectiveProxyMaxDimPx()
                val proxyCacheKey = "${effectiveKey}@proxy_$proxyDim"
                val tier3Key = "${effectiveKey}@tier3"
                synchronized(proxyBitmapLruCache) {
                    proxyBitmapLruCache.get(tier3Key)?.let { if (!it.isRecycled) return it }
                    proxyBitmapLruCache.get(proxyCacheKey)?.let { if (!it.isRecycled) return it }
                }
                // Build Tier 3 immediately from Tier 2 (0.5x) or Tier 1 (1.0x) if present in RAM
                val inRamSource = synchronized(bitmapLruCache) {
                    bitmapLruCache.get(effectiveKey)?.takeIf { !it.isRecycled }
                } ?: synchronized(hdFocusedBitmapCache) {
                    hdFocusedBitmapCache.get(effectiveKey)?.takeIf { !it.isRecycled }
                }
                if (inRamSource != null) {
                    val tier3 = buildPyramidalTierBitmap(inRamSource, ProxyTier.TIER_3_GESTURE)
                    synchronized(proxyBitmapLruCache) {
                        proxyBitmapLruCache.put(tier3Key, tier3)
                        proxyBitmapLruCache.put(proxyCacheKey, tier3)
                    }
                    return tier3
                }
            }
        }

        // 2. Data URL hydration
        if (effectiveKey.startsWith("data:image/")) {
            val decoded = decodeDataUrlToBitmap(effectiveKey)
            if (decoded != null) {
                val tier1 = buildPyramidalTierBitmap(decoded, ProxyTier.TIER_1_ORIGINAL)
                val tier2 = buildPyramidalTierBitmap(tier1, ProxyTier.TIER_2_WORKING)
                val tier3 = buildPyramidalTierBitmap(tier2, ProxyTier.TIER_3_GESTURE)
                storePyramidalTiersInMemory(listOf(effectiveKey), tier1, tier2, tier3)
                return when (targetTier) {
                    ProxyTier.TIER_1_ORIGINAL -> tier1
                    ProxyTier.TIER_2_WORKING -> tier2
                    ProxyTier.TIER_3_GESTURE -> tier3
                }
            }
        }

        // 3. Disk cache hydration across tier-specific blobs
        val candidatePaths = mutableListOf<String>()
        if (!uriString.isNullOrBlank()) {
            val baseFilesDir = appFilesDir
            val blobDir = baseFilesDir?.let { File(it, "zenith_media_blobs") }
            if (targetTier == ProxyTier.TIER_3_GESTURE) {
                localTier3BlobFileMap[uriString]?.let { candidatePaths.add(it) }
                if (blobDir != null) {
                    candidatePaths.add(File(blobDir, deterministicTier3BlobFileName(uriString, "webp")).absolutePath)
                }
            }
            if (targetTier == ProxyTier.TIER_2_WORKING || targetTier == ProxyTier.TIER_3_GESTURE) {
                localPersistedFileMap[uriString]?.let { candidatePaths.add(it) }
                if (blobDir != null) {
                    candidatePaths.add(File(blobDir, deterministicBlobFileName(uriString, "webp")).absolutePath)
                    candidatePaths.add(File(blobDir, deterministicBlobFileName(uriString, "png")).absolutePath)
                }
            }
            localOriginalBlobFileMap[uriString]?.let { candidatePaths.add(it) }
            if (blobDir != null) {
                candidatePaths.add(File(blobDir, deterministicOriginalBlobFileName(uriString, "webp")).absolutePath)
                candidatePaths.add(File(blobDir, deterministicOriginalBlobFileName(uriString, "png")).absolutePath)
                if (uriString.startsWith("file://") || uriString.startsWith("/")) {
                    val leafName = uriString.substringAfterLast('/')
                    if (leafName.isNotBlank()) {
                        candidatePaths.add(File(blobDir, "orig_$leafName").absolutePath)
                    }
                }
            }
            if (uriString.startsWith("file://")) {
                Uri.parse(uriString).path?.let { candidatePaths.add(it) }
            } else if (uriString.startsWith("/")) {
                candidatePaths.add(uriString)
            }
            localPersistedFileMap[uriString]?.let { candidatePaths.add(it) }
            if (baseFilesDir != null && blobDir != null) {
                candidatePaths.add(File(blobDir, deterministicBlobFileName(uriString, "webp")).absolutePath)
                candidatePaths.add(File(blobDir, deterministicBlobFileName(uriString, "png")).absolutePath)
                val legacyDir = File(baseFilesDir, "imported_assets")
                candidatePaths.add(File(legacyDir, "img_${kotlin.math.abs(uriString.hashCode())}.webp").absolutePath)
                candidatePaths.add(File(legacyDir, "img_${kotlin.math.abs(uriString.hashCode())}.png").absolutePath)
                if (uriString.startsWith("file://") || uriString.startsWith("/")) {
                    val leafName = uriString.substringAfterLast('/')
                    if (leafName.isNotBlank()) {
                        candidatePaths.add(File(blobDir, leafName).absolutePath)
                        candidatePaths.add(File(legacyDir, leafName).absolutePath)
                    }
                }
            }
        }

        for (fallbackFilePath in candidatePaths.distinct()) {
            val f = File(fallbackFilePath)
            if (f.exists() && f.length() > 0L) {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(fallbackFilePath, boundsOpts)
                val targetDecodeMaxDim = when (targetTier) {
                    ProxyTier.TIER_1_ORIGINAL -> MAX_NATIVE_HD_DIM_PX
                    ProxyTier.TIER_2_WORKING -> currentMaxWorkingDim()
                    ProxyTier.TIER_3_GESTURE -> effectiveProxyMaxDimPx()
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, targetDecodeMaxDim)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = BitmapFactory.decodeFile(fallbackFilePath, decodeOpts)
                if (bmp != null) {
                    localPersistedFileMap.putIfAbsent(effectiveKey, fallbackFilePath)
                    originalHighResSourceMap.putIfAbsent(effectiveKey, fallbackFilePath)
                    when (targetTier) {
                        ProxyTier.TIER_1_ORIGINAL -> {
                            if (isExportPass) {
                                exportFullResTempMap[effectiveKey] = bmp
                            } else {
                                val tier1 = buildPyramidalTierBitmap(bmp, ProxyTier.TIER_1_ORIGINAL)
                                val tier2 = buildPyramidalTierBitmap(tier1, ProxyTier.TIER_2_WORKING)
                                val tier3 = buildPyramidalTierBitmap(tier2, ProxyTier.TIER_3_GESTURE)
                                storePyramidalTiersInMemory(listOf(effectiveKey), tier1, tier2, tier3)
                                return tier1
                            }
                            return bmp
                        }
                        ProxyTier.TIER_2_WORKING -> {
                            val tier2 = buildPyramidalTierBitmap(bmp, ProxyTier.TIER_2_WORKING)
                            val tier3 = buildPyramidalTierBitmap(tier2, ProxyTier.TIER_3_GESTURE)
                            synchronized(bitmapLruCache) {
                                bitmapLruCache.put(effectiveKey, tier2)
                            }
                            val proxyDim = effectiveProxyMaxDimPx()
                            synchronized(proxyBitmapLruCache) {
                                proxyBitmapLruCache.put("${effectiveKey}@tier3", tier3)
                                proxyBitmapLruCache.put("${effectiveKey}@proxy_$proxyDim", tier3)
                            }
                            return tier2
                        }
                        ProxyTier.TIER_3_GESTURE -> {
                            val tier3 = buildPyramidalTierBitmap(bmp, ProxyTier.TIER_3_GESTURE)
                            val proxyDim = effectiveProxyMaxDimPx()
                            synchronized(proxyBitmapLruCache) {
                                proxyBitmapLruCache.put("${effectiveKey}@tier3", tier3)
                                proxyBitmapLruCache.put("${effectiveKey}@proxy_$proxyDim", tier3)
                            }
                            return tier3
                        }
                    }
                }
            }
        }

        // Preview-Only Dual-Safety Fallback: Hydrate from transparent WebP backupDataUrl if disk blob was evicted.
        // Strictly NEVER writes backupDataUrl into Tier-1 original caches or onto disk!
        if (!backupDataUrl.isNullOrBlank()) {
            val fallbackBmp = decodeDataUrlToBitmap(backupDataUrl)
            if (fallbackBmp != null) {
                val tier2 = buildPyramidalTierBitmap(fallbackBmp, ProxyTier.TIER_2_WORKING)
                val tier3 = buildPyramidalTierBitmap(tier2, ProxyTier.TIER_3_GESTURE)
                synchronized(bitmapLruCache) {
                    bitmapLruCache.put(effectiveKey, tier2)
                }
                val proxyDim = effectiveProxyMaxDimPx()
                synchronized(proxyBitmapLruCache) {
                    proxyBitmapLruCache.put("${effectiveKey}@tier3", tier3)
                    proxyBitmapLruCache.put("${effectiveKey}@proxy_$proxyDim", tier3)
                }
                return when (targetTier) {
                    ProxyTier.TIER_1_ORIGINAL -> fallbackBmp
                    ProxyTier.TIER_2_WORKING -> tier2
                    ProxyTier.TIER_3_GESTURE -> tier3
                }
            }
        }
        return null
    }

    /**
     * Decode-Time Downsampling Import (Sacred Export Parity):
     * 1. Streams the compressed source bytes untouched directly to `orig_media_blob_<hash>.<ext>`
     *    on disk without decoding the full-resolution image into RAM.
     * 2. Reads bounds (`inJustDecodeBounds = true`) and decodes the interactive preview directly
     *    at downsampled resolution via `BitmapFactory.Options.inSampleSize` capped to
     *    [com.zenith.studio.engine.TierBudgetConfig.maxPreviewTexturePx].
     * 3. Registers the preview handle in [com.zenith.studio.engine.ResourceDisposalRegistry]
     *    under [ownerLayerId] for deterministic cleanup on layer deletion or project close.
     */
    fun importImageWithDownsampledPreview(
        context: Context,
        uriString: String,
        ownerLayerId: String = "imported_${kotlin.math.abs(uriString.hashCode())}"
    ): DownsampledImageImportResult? {
        initializeMediaBlobStore(context)
        val blobDir = getMediaBlobDir(context)
            ?: File(System.getProperty("java.io.tmpdir") ?: ".", "zenith_media_blobs").apply { mkdirs() }

        return runCatching {
            val uri = Uri.parse(uriString)
            val directFile = when {
                uriString.startsWith("file://") -> uri.path?.let { File(it) }
                uriString.startsWith("/") -> File(uriString)
                else -> null
            }

            fun openSourceStream(): java.io.InputStream? {
                return if (directFile != null && directFile.exists()) {
                    directFile.inputStream()
                } else {
                    context.contentResolver.openInputStream(uri)
                }
            }

            // Detect extension for untouched compressed original storage
            val lowerUri = uriString.lowercase(Locale.ROOT)
            val mimeType = runCatching { context.contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT) }
                .getOrDefault("")
            val origExt = when {
                mimeType.contains("jpeg") || mimeType.contains("jpg") || lowerUri.endsWith(".jpg") || lowerUri.endsWith(".jpeg") -> "jpg"
                mimeType.contains("webp") || lowerUri.endsWith(".webp") -> "webp"
                else -> "png"
            }

            val origBlobFile = File(blobDir, deterministicOriginalBlobFileName(uriString, origExt))
            if (!origBlobFile.exists() || origBlobFile.length() == 0L) {
                openSourceStream()?.use { input ->
                    FileOutputStream(origBlobFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
            }
            if (!origBlobFile.exists() || origBlobFile.length() == 0L) return@runCatching null

            val exifOrientation = runCatching {
                android.media.ExifInterface(origBlobFile.absolutePath).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)

            // Decode-time bounds probe (zero pixel allocation)
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(origBlobFile.absolutePath, boundsOpts)
            val rawW = boundsOpts.outWidth.coerceAtLeast(1)
            val rawH = boundsOpts.outHeight.coerceAtLeast(1)

            // Cap interactive preview strictly to active DeviceTier.maxPreviewTexturePx
            val maxPreviewPx = com.zenith.studio.engine.DeviceTierProfiler.activeBudget.value
                .maxPreviewTexturePx
                .coerceAtLeast(256)
            val sampleSize = calculateInSampleSize(rawW, rawH, maxPreviewPx)
            val previewOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawPreview = BitmapFactory.decodeFile(origBlobFile.absolutePath, previewOpts)
                ?: return@runCatching null
            val orientedPreview = applyExifOrientation(rawPreview, exifOrientation)
            val clampedPreview = if (max(orientedPreview.width, orientedPreview.height) > maxPreviewPx) {
                val scaled = buildDownscaledProxyBitmap(orientedPreview, maxPreviewPx)
                if (scaled !== orientedPreview && !orientedPreview.isRecycled) {
                    orientedPreview.recycle()
                }
                scaled
            } else {
                orientedPreview
            }

            val tier3Bmp = buildPyramidalTierBitmap(clampedPreview, ProxyTier.TIER_3_GESTURE)
            val thumbBmp = buildThumbnailBitmap(tier3Bmp)

            val tier2BlobFile = File(blobDir, deterministicBlobFileName(uriString, "webp"))
            val tier3BlobFile = File(blobDir, deterministicTier3BlobFileName(uriString, "webp"))
            runCatching {
                FileOutputStream(tier2BlobFile).use { out ->
                    compressBitmapWebp90(clampedPreview, out, quality = 92)
                }
                FileOutputStream(tier3BlobFile).use { out ->
                    compressBitmapWebp90(tier3Bmp, out, quality = 86)
                }
            }

            val origUri = Uri.fromFile(origBlobFile).toString()
            val proxyUri = Uri.fromFile(tier2BlobFile).toString()
            val allKeys = listOf(uriString, origUri, proxyUri).distinct()
            val proxyDim = effectiveProxyMaxDimPx()

            for (k in allKeys) {
                localOriginalBlobFileMap[k] = origBlobFile.absolutePath
                localPersistedFileMap[k] = tier2BlobFile.absolutePath
                localTier3BlobFileMap[k] = tier3BlobFile.absolutePath
                originalHighResSourceMap[k] = origBlobFile.absolutePath
            }
            // Populate ONLY interactive preview caches (Tier-2 + Tier-3 + 64px thumb), NEVER Tier-1 full-res RAM
            synchronized(bitmapLruCache) {
                for (k in allKeys) bitmapLruCache.put(k, clampedPreview)
            }
            synchronized(proxyBitmapLruCache) {
                for (k in allKeys) {
                    proxyBitmapLruCache.put("${k}@tier3", tier3Bmp)
                    proxyBitmapLruCache.put("${k}@proxy_$proxyDim", tier3Bmp)
                }
            }
            synchronized(thumbnailLruCache) {
                for (k in allKeys) thumbnailLruCache.put(k, thumbBmp)
            }

            val regId = com.zenith.studio.engine.ResourceDisposalRegistry.register(
                ownerId = ownerLayerId,
                kind = com.zenith.studio.engine.ResourceKind.IMAGE_BITMAP,
                byteEstimate = clampedPreview.allocationByteCount.toLong() + tier3Bmp.allocationByteCount.toLong(),
                label = "PreviewImage:$ownerLayerId(${clampedPreview.width}x${clampedPreview.height})"
            ) {
                allKeys.forEach { key -> evictLayerAsset(key) }
            }
            for (k in allKeys) {
                registryHandleByUri[k] = regId
            }

            DownsampledImageImportResult(
                previewBitmap = clampedPreview,
                assetPair = PersistedImageAssetPair(
                    originalSourceUri = origUri,
                    previewProxyUri = proxyUri
                ),
                originalWidthPx = rawW,
                originalHeightPx = rawH,
                previewWidthPx = clampedPreview.width,
                previewHeightPx = clampedPreview.height,
                registryId = regId
            )
        }.getOrNull()
    }

    /**
     * Import-Time Multi-Resolution Pyramidal Proxy Generator:
     * Intercepts image imports and immediately downsamples interactive preview textures
     * via `inSampleSize` capped to `DeviceTierProfiler.activeBudget.maxPreviewTexturePx`,
     * storing the untouched compressed original on disk for full-resolution export.
     */
    fun decodeAndCacheUri(
        context: Context,
        uriString: String,
        ownerLayerId: String = "imported_${kotlin.math.abs(uriString.hashCode())}"
    ): Bitmap? {
        initializeMediaBlobStore(context)
        if (uriString.startsWith("http://") || uriString.startsWith("https://")) {
            return fetchRemoteUrlBitmap(context, uriString).second
        }
        return importImageWithDownsampledPreview(
            context = context,
            uriString = uriString,
            ownerLayerId = ownerLayerId
        )?.previewBitmap
    }

    private fun applyExifOrientation(src: Bitmap, orientation: Int): Bitmap {
        val matrix = android.graphics.Matrix()
        when (orientation) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            android.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            android.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return src
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
            if (rotated != src && !src.isRecycled) {
                src.recycle()
            }
            rotated
        }.getOrDefault(src)
    }

    /**
     * 100% Offline Local Asset Resolver: checks local cache or synthesizes an alpha-transparent
     * local PNG/WebP asset on-device with zero network calls.
     */
    fun fetchRemoteUrlBitmap(context: Context, urlString: String): Pair<String, Bitmap> {
        initializeMediaBlobStore(context)
        synchronized(bitmapLruCache) {
            bitmapLruCache.get(urlString)?.let { if (!it.isRecycled) return urlString to it }
        }
        getCachedBitmap(urlString)?.let { return urlString to it }
        val fallbackAsset = WebCuratedAsset(
            id = "local_synth_${kotlin.math.abs(urlString.hashCode())}",
            title = urlString.substringAfterLast('/').substringBefore('?').ifBlank { "Local Studio Asset" },
            category = "Studio Asset",
            kind = LayerKind.IMAGE,
            shapeKind = ShapeKind.STAR,
            colorArgb = 0xFF22C55E,
            secondaryColorArgb = 0xFF00E5FF
        )
        return renderAndCacheTransparentPng(context, fallbackAsset)
    }

    fun renderAndCacheTransparentPng(context: Context, asset: WebCuratedAsset): Pair<String, Bitmap> {
        initializeMediaBlobStore(context)
        val cacheKey = "file_transparent_${asset.id}"
        val blobDir = getMediaBlobDir(context) ?: File(context.filesDir, "zenith_media_blobs").apply { mkdirs() }
        synchronized(bitmapLruCache) {
            bitmapLruCache.get(cacheKey)?.let { existing ->
                if (!existing.isRecycled) {
                    val existingFile = File(blobDir, "${asset.id}.webp").takeIf { it.exists() }
                        ?: File(blobDir, "${asset.id}.png")
                    if (existingFile.exists()) {
                        val uriStr = Uri.fromFile(existingFile).toString()
                        bitmapLruCache.put(uriStr, existing)
                        return uriStr to existing
                    }
                }
            }
        }

        val size = 640
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f
        val radius = size * 0.38f

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, radius * 1.25f,
                intArrayOf(
                    ((asset.colorArgb.toInt() and 0x00FFFFFF) or (0x66 shl 24)),
                    ((asset.secondaryColorArgb.toInt() and 0x00FFFFFF) or (0x22 shl 24)),
                    0x00000000
                ),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, radius * 1.2f, glowPaint)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                cx - radius, cy - radius, cx + radius, cy + radius,
                asset.colorArgb.toInt(),
                asset.secondaryColorArgb.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 8f
            color = 0xDDFFFFFF.toInt()
        }

        when (asset.shapeKind) {
            ShapeKind.STAR, ShapeKind.CROSSHAIR -> {
                val path = Path()
                val spikes = if (asset.shapeKind == ShapeKind.CROSSHAIR) 4 else 5
                val innerR = if (asset.shapeKind == ShapeKind.CROSSHAIR) radius * 0.28f else radius * 0.46f
                for (i in 0 until spikes * 2) {
                    val r = if (i % 2 == 0) radius else innerR
                    val ang = Math.toRadians((i * 180.0 / spikes) - 90.0)
                    val px = cx + (cos(ang) * r).toFloat()
                    val py = cy + (sin(ang) * r).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, rimPaint)
            }
            ShapeKind.POLYGON, ShapeKind.HEXAGON, ShapeKind.DIAMOND -> {
                val sides = if (asset.shapeKind == ShapeKind.DIAMOND) 4 else 6
                val path = Path()
                for (i in 0 until sides) {
                    val ang = Math.toRadians((i * 360.0 / sides) - 90.0)
                    val px = cx + (cos(ang) * radius).toFloat()
                    val py = cy + (sin(ang) * radius).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, rimPaint)
            }
            ShapeKind.HEART -> {
                val path = Path()
                path.moveTo(cx, cy + radius * 0.82f)
                path.cubicTo(cx - radius * 1.25f, cy + radius * 0.1f, cx - radius * 0.95f, cy - radius * 0.9f, cx, cy - radius * 0.32f)
                path.cubicTo(cx + radius * 0.95f, cy - radius * 0.9f, cx + radius * 1.25f, cy + radius * 0.1f, cx, cy + radius * 0.82f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, rimPaint)
            }
            ShapeKind.CIRCLE, ShapeKind.OVAL, ShapeKind.RING -> {
                canvas.drawCircle(cx, cy, radius * 0.92f, fillPaint)
                canvas.drawCircle(cx, cy, radius * 0.92f, rimPaint)
                if (asset.shapeKind == ShapeKind.RING) {
                    val innerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 14f
                        color = asset.secondaryColorArgb.toInt()
                    }
                    canvas.drawCircle(cx, cy, radius * 0.56f, innerRing)
                }
            }
            else -> {
                val rect = RectF(cx - radius * 0.9f, cy - radius * 0.68f, cx + radius * 0.9f, cy + radius * 0.68f)
                canvas.drawRoundRect(rect, 44f, 44f, fillPaint)
                canvas.drawRoundRect(rect, 44f, 44f, rimPaint)
            }
        }

        val badgeText = asset.defaultText.ifBlank {
            asset.title.split(" ").take(2).joinToString(" ").uppercase(Locale.US)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(8f, 0f, 4f, 0x88000000.toInt())
        }
        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(badgeText, cx, textY, textPaint)

        val trimmedBmp = OnDeviceBackgroundStripper.trimTransparentMargins(bmp)
        val outFile = File(blobDir, "${asset.id}.webp")
        FileOutputStream(outFile).use { compressBitmapWebp90(trimmedBmp, it) }
        val uriStr = Uri.fromFile(outFile).toString()
        synchronized(bitmapLruCache) {
            bitmapLruCache.put(cacheKey, trimmedBmp)
            bitmapLruCache.put(uriStr, trimmedBmp)
        }
        localPersistedFileMap[uriStr] = outFile.absolutePath
        originalHighResSourceMap[uriStr] = uriStr
        return uriStr to trimmedBmp
    }

    val WEB_ASSET_CATEGORIES: List<String> get() = AssetImportCatalogAndParsers.WEB_ASSET_CATEGORIES
    val CURATED_WEB_ASSETS: List<WebCuratedAsset> get() = AssetImportCatalogAndParsers.CURATED_WEB_ASSETS
    val BUILT_IN_STUDIO_ELEMENTS: List<WebCuratedAsset> get() = AssetImportCatalogAndParsers.BUILT_IN_STUDIO_ELEMENTS

    fun searchTransparentWebPngs(query: String, category: String): List<WebCuratedAsset> =
        AssetImportCatalogAndParsers.searchTransparentWebPngs(query, category)

    fun createTransparentPngLayerFromWebAsset(
        context: Context,
        asset: WebCuratedAsset,
        artboardWidth: Int = 1080,
        artboardHeight: Int = 1350
    ): LayerModel {
        val (cachedUri, _) = renderAndCacheTransparentPng(context, asset)
        return createLayerFromWebAsset(asset, artboardWidth, artboardHeight, cachedUri)
    }

    fun createLayerFromWebAsset(
        asset: WebCuratedAsset,
        artboardWidth: Int = 1080,
        artboardHeight: Int = 1350,
        cachedUri: String? = null
    ): LayerModel = AssetImportCatalogAndParsers.createLayerFromWebAsset(asset, artboardWidth, artboardHeight, cachedUri)

    fun parseAlightMotionXml(xmlContent: String): Pair<Pair<Int, Int>, List<LayerModel>> =
        AssetImportCatalogAndParsers.parseAlightMotionXml(xmlContent)

    fun importPdfPagesAsArtboards(
        context: Context,
        uri: Uri,
        editableLayersMode: Boolean = true
    ): List<ArtboardModel> =
        AssetImportCatalogAndParsers.importPdfPagesAsArtboards(
            context = context,
            uri = uri,
            maxDim = currentMaxWorkingDim(),
            editableLayersMode = editableLayersMode
        ) { fileUri, bmp ->
            cacheBitmapDirectly(fileUri, bmp, context)
        }
}
