package com.zenith.studio.data.repository

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import java.util.Locale

data class ThreeDStudioIconItem(
    val slug: String,
    val displayName: String,
    val category: String
) {
    fun buildCdnUrl(angle: String = "dynamic", style: String = "color"): String {
        val cleanSlug = slug.trim()
        return "https://cdn.jsdelivr.net/gh/realvjy/3dicons@main/png/$angle/$cleanSlug-$angle-$style.png"
    }

    fun buildFallbackLowerUrl(angle: String = "dynamic", style: String = "color"): String {
        val cleanSlug = slug.trim().lowercase(Locale.US)
        return "https://cdn.jsdelivr.net/gh/realvjy/3dicons@main/png/$angle/$cleanSlug-$angle-$style.png"
    }
}

typealias ThreeDIconEntry = ThreeDStudioIconItem

/**
 * Real-time GPU/Bitmap Metallic & Chrome Finish presets for 3D Studio Icons.
 * Allows any 3D render (Clay, Color, Gradient, Premium, or Live 3D Web Search PNG)
 * to be previewed and inserted on the canvas with a Silver Chrome, Gold Luxe,
 * Platinum Ice, Rose Gold, or Obsidian Chrome specular finish while preserving alpha.
 */
enum class ThreeDMetallicFinish(
    val id: String,
    val label: String,
    val badgeColorArgb: Long,
    val matrixValues: FloatArray
) {
    ORIGINAL(
        id = "original",
        label = "Original",
        badgeColorArgb = 0xFF00E676,
        matrixValues = floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    SILVER_CHROME(
        id = "silver_chrome",
        label = "Silver Chrome",
        badgeColorArgb = 0xFFE2E8F0,
        matrixValues = floatArrayOf(
            0.48f, 0.92f, 0.20f, 0f, 18f,
            0.48f, 0.94f, 0.22f, 0f, 20f,
            0.52f, 0.98f, 0.28f, 0f, 26f,
            0f,    0f,    0f,    1f, 0f
        )
    ),
    GOLD_LUXE(
        id = "gold_luxe",
        label = "Gold Luxe",
        badgeColorArgb = 0xFFFFD54F,
        matrixValues = floatArrayOf(
            0.62f, 1.05f, 0.18f, 0f, 24f,
            0.48f, 0.86f, 0.14f, 0f, 12f,
            0.16f, 0.32f, 0.08f, 0f, -10f,
            0f,    0f,    0f,    1f, 0f
        )
    ),
    PLATINUM_ICE(
        id = "platinum_ice",
        label = "Platinum Ice",
        badgeColorArgb = 0xFF80D8FF,
        matrixValues = floatArrayOf(
            0.42f, 0.82f, 0.24f, 0f, 14f,
            0.46f, 0.92f, 0.28f, 0f, 22f,
            0.56f, 1.08f, 0.36f, 0f, 36f,
            0f,    0f,    0f,    1f, 0f
        )
    ),
    ROSE_GOLD(
        id = "rose_gold",
        label = "Rose Gold",
        badgeColorArgb = 0xFFFF8A80,
        matrixValues = floatArrayOf(
            0.64f, 1.02f, 0.20f, 0f, 26f,
            0.40f, 0.74f, 0.16f, 0f, 8f,
            0.38f, 0.68f, 0.18f, 0f, 10f,
            0f,    0f,    0f,    1f, 0f
        )
    ),
    OBSIDIAN_CHROME(
        id = "obsidian_chrome",
        label = "Obsidian Chrome",
        badgeColorArgb = 0xFF90A4AE,
        matrixValues = floatArrayOf(
            0.38f, 0.72f, 0.16f, 0f, -18f,
            0.40f, 0.75f, 0.18f, 0f, -14f,
            0.45f, 0.82f, 0.22f, 0f, -6f,
            0f,    0f,    0f,    1f, 0f
        )
    );

    companion object {
        fun fromId(id: String?): ThreeDMetallicFinish {
            if (id.isNullOrBlank()) return ORIGINAL
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ORIGINAL
        }
    }
}

data class VectorIconSearchResult(
    val id: String, // e.g., "lucide:sparkles"
    val prefix: String,
    val name: String,
    val svgUrl: String = "https://api.iconify.design/$prefix/$name.svg",
    val previewPathData: String = ""
)

data class ParsedSvgDocument(
    val combinedPathData: String,
    val viewBoxWidth: Float,
    val viewBoxHeight: Float
)

data class IconifyPackFilter(
    val prefixQuery: String,
    val label: String
)

data class IconifyCategoryChip(
    val id: String,
    val label: String,
    val searchQuery: String
)

object SvgAnd3DIconCatalogs {

    enum class ThreeDAngle(val slug: String, val label: String) {
        DYNAMIC("dynamic", "Dynamic"),
        FRONT("front", "Front"),
        ISO("iso", "Isometric")
    }

    enum class ThreeDStyle(val slug: String, val label: String) {
        COLOR("color", "Color"),
        CLAY("clay", "Clay"),
        GRADIENT("gradient", "Gradient"),
        PREMIUM("premium", "Premium Metallic")
    }

    val THREE_D_ANGLES = listOf(
        "dynamic" to "Dynamic",
        "iso" to "Isometric",
        "front" to "Front"
    )

    val THREE_D_STYLES = listOf(
        "color" to "Color",
        "clay" to "Clay",
        "gradient" to "Gradient",
        "premium" to "Premium"
    )

    val THREE_D_METALLIC_FINISHES: List<ThreeDMetallicFinish> = ThreeDMetallicFinish.entries

    fun build3DIconCdnUrl(slug: String, angle: String = "dynamic", style: String = "color"): String {
        val cleanSlug = slug.trim()
        return "https://3dicons.sgp1.cdn.digitaloceanspaces.com/v1/$angle/$style/$cleanSlug-$angle-$style.png"
    }

    fun buildJsDelivr3DIconCdnUrl(slug: String, angle: String = "dynamic", style: String = "color"): String {
        val cleanSlug = slug.trim()
        return "https://cdn.jsdelivr.net/gh/realvjy/3dicons@main/png/$angle/$cleanSlug-$angle-$style.png"
    }

    fun filter3DIcons(query: String): List<ThreeDStudioIconItem> {
        val q = query.trim()
        if (q.isEmpty()) return ALL_3D_ICONS
        return ALL_3D_ICONS.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.slug.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true)
        }
    }

    /**
     * Bakes the selected [ThreeDMetallicFinish] into a transparent ARGB_8888 [Bitmap]
     * when inserting a 3D icon onto the canvas.
     */
    fun applyMetallicFinishToBitmap(source: Bitmap, finish: ThreeDMetallicFinish): Bitmap {
        if (finish == ThreeDMetallicFinish.ORIGINAL) return source
        val width = source.width.coerceAtLeast(1)
        val height = source.height.coerceAtLeast(1)
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix(finish.matrixValues))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }

    val ICONIFY_PACK_FILTERS = listOf(
        IconifyPackFilter("", "All Packs"),
        IconifyPackFilter("lucide", "Lucide"),
        IconifyPackFilter("mdi", "Material"),
        IconifyPackFilter("feather", "Feather"),
        IconifyPackFilter("ph", "Phosphor"),
        IconifyPackFilter("solar", "Solar"),
        IconifyPackFilter("tabler", "Tabler"),
        IconifyPackFilter("ri", "Remix"),
        IconifyPackFilter("simple-icons", "Brand Logos")
    )

    val ICONIFY_CATEGORY_CHIPS = listOf(
        IconifyCategoryChip("popular", "Popular Mix", ""),
        IconifyCategoryChip("ui_arrows", "UI & Arrows", "arrow chevron check menu home search settings filter"),
        IconifyCategoryChip("social_brands", "Social & Brands", "apple google youtube instagram discord spotify github tiktok"),
        IconifyCategoryChip("weather_nature", "Weather & Nature", "sun moon cloud rain leaf tree flame water flower"),
        IconifyCategoryChip("gaming_scifi", "Gaming & Sci-Fi", "gamepad sword shield robot rocket planet alien skull trophy"),
        IconifyCategoryChip("media_creator", "Media & Creator", "camera video mic music headphones brush palette wand"),
        IconifyCategoryChip("commerce", "Commerce", "shopping bag cart wallet card gift tag truck dollar"),
        IconifyCategoryChip("shapes_badges", "Shapes & Badges", "crown award medal hexagon diamond shield badge")
    )

    /**
     * Verified working 3dicons V1 CDN slugs + extended 3D studio icon slugs (140+ items).
     */
    private val RAW_3D_ICON_SLUGS: List<Pair<String, String>> = listOf(
        "rocket" to "Tech & Space",
        "crown" to "Badges & Awards",
        "fire" to "Nature & Elements",
        "heart" to "Badges & Awards",
        "star" to "Badges & Awards",
        "shield" to "Security & Objects",
        "trophy" to "Badges & Awards",
        "medal" to "Badges & Awards",
        "award" to "Badges & Awards",
        "diamond" to "Commerce & Finance",
        "gift" to "Commerce & Finance",
        "magic" to "Creative & Design",
        "flash" to "Nature & Elements",
        "bulb" to "Creative & Design",
        "camera" to "Media & Audio",
        "video" to "Media & Audio",
        "headphone" to "Media & Audio",
        "mic" to "Media & Audio",
        "music" to "Media & Audio",
        "megaphone" to "Media & Audio",
        "play" to "Media & Audio",
        "forward" to "Media & Audio",
        "next" to "Media & Audio",
        "brush" to "Creative & Design",
        "paint" to "Creative & Design",
        "color" to "Creative & Design",
        "eyedropper" to "Creative & Design",
        "pencil" to "Creative & Design",
        "ruler" to "Creative & Design",
        "scissors" to "Creative & Design",
        "roll" to "Creative & Design",
        "bucket" to "Creative & Design",
        "blender" to "Creative & Design",
        "picture" to "Creative & Design",
        "cube" to "3D Primitives",
        "sphere" to "3D Primitives",
        "cone" to "3D Primitives",
        "cylinder" to "3D Primitives",
        "computer" to "Tech & Space",
        "desktop" to "Tech & Space",
        "laptop" to "Tech & Space",
        "mobile" to "Tech & Space",
        "phone" to "Tech & Space",
        "watch" to "Tech & Space",
        "battery" to "Tech & Space",
        "wifi" to "Tech & Space",
        "usb" to "Tech & Space",
        "printer" to "Tech & Space",
        "calculator" to "Tech & Space",
        "explorer" to "Tech & Space",
        "lab" to "Tech & Space",
        "power" to "Tech & Space",
        "setting" to "UI & Controls",
        "toggle" to "UI & Controls",
        "knob" to "UI & Controls",
        "search" to "UI & Controls",
        "zoom" to "UI & Controls",
        "bell" to "UI & Controls",
        "notify" to "UI & Controls",
        "chat" to "UI & Controls",
        "mail" to "UI & Controls",
        "link" to "UI & Controls",
        "copy" to "UI & Controls",
        "plus" to "UI & Controls",
        "tick" to "UI & Controls",
        "hash" to "UI & Controls",
        "number" to "UI & Controls",
        "trash" to "UI & Controls",
        "folder" to "Files & Office",
        "file" to "Files & Office",
        "book" to "Files & Office",
        "notebook" to "Files & Office",
        "bookmark" to "Files & Office",
        "calendar" to "Files & Office",
        "clock" to "Files & Office",
        "chart" to "Commerce & Finance",
        "pie" to "Commerce & Finance",
        "wallet" to "Commerce & Finance",
        "money" to "Commerce & Finance",
        "card" to "Commerce & Finance",
        "dollar" to "Commerce & Finance",
        "euro" to "Commerce & Finance",
        "pound" to "Commerce & Finance",
        "yuan" to "Commerce & Finance",
        "eth" to "Commerce & Finance",
        "shopping" to "Commerce & Finance",
        "bag" to "Commerce & Finance",
        "backpack" to "Lifestyle & Gear",
        "lock" to "Security & Objects",
        "locker" to "Security & Objects",
        "key" to "Security & Objects",
        "pin" to "Navigation & World",
        "location" to "Navigation & World",
        "map" to "Navigation & World",
        "compass" to "Navigation & World",
        "globe" to "Navigation & World",
        "flag" to "Navigation & World",
        "travel" to "Navigation & World",
        "sun" to "Nature & Elements",
        "moon" to "Nature & Elements",
        "cloud" to "Nature & Elements",
        "water" to "Nature & Elements",
        "leaf" to "Nature & Elements",
        "umbrella" to "Nature & Elements",
        "Boy" to "Characters & Avatars",
        "girl" to "Characters & Avatars",
        "hand" to "Characters & Avatars",
        "thumb" to "Characters & Avatars",
        "glasses" to "Characters & Avatars",
        "cup" to "Food & Lifestyle",
        "tea" to "Food & Lifestyle",
        "milk" to "Food & Lifestyle",
        "can" to "Food & Lifestyle",
        "pizza" to "Food & Lifestyle",
        "hamburger" to "Food & Lifestyle",
        "takeaway" to "Food & Lifestyle",
        "gym" to "Gaming & Sports",
        "chess" to "Gaming & Sports",
        "puzzle" to "Gaming & Sports",
        "target" to "Gaming & Sports",
        "drum" to "Gaming & Sports",
        "bomb" to "Gaming & Sports",
        "axes" to "Gaming & Sports",
        "bone" to "Gaming & Sports",
        "tool" to "Security & Objects",
        "injection" to "Security & Objects",
        "bitcoin" to "Commerce & Finance",
        "coin" to "Commerce & Finance",
        "safe" to "Commerce & Finance",
        "cart" to "Commerce & Finance",
        "tag" to "Commerce & Finance",
        "store" to "Commerce & Finance",
        "gamepad" to "Gaming & Sports",
        "joystick" to "Gaming & Sports",
        "dice" to "Gaming & Sports",
        "sword" to "Gaming & Sports",
        "ghost" to "Gaming & Sports",
        "robot" to "Tech & Space",
        "planet" to "Tech & Space",
        "satellite" to "Tech & Space",
        "magnet" to "Tech & Space",
        "microscope" to "Tech & Space"
    )

    val ALL_3D_ICONS: List<ThreeDStudioIconItem> = RAW_3D_ICON_SLUGS
        .map { (rawSlug, category) ->
            val trimmed = rawSlug.trim()
            ThreeDStudioIconItem(
                slug = trimmed,
                displayName = trimmed.replace("-", " ").replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
                },
                category = category
            )
        }
        .distinctBy { it.slug.lowercase(Locale.US) }

    /**
     * 80 diverse starter icons across Lucide, Material Design Icons, Phosphor Duotone, and Brand Logos
     * so opening 2D Vector Icons immediately displays a rich variety of icons instead of repeating "star" icons.
     */
    val POPULAR_MIX_ICON_IDS: List<String> = listOf(
        // Lucide Core UI & Design (50)
        "lucide:sparkles", "lucide:rocket", "lucide:crown", "lucide:zap", "lucide:heart",
        "lucide:shield-check", "lucide:flame", "lucide:camera", "lucide:music", "lucide:palette",
        "lucide:compass", "lucide:award", "lucide:diamond", "lucide:bell", "lucide:globe",
        "lucide:layers", "lucide:cpu", "lucide:feather", "lucide:sun", "lucide:moon",
        "lucide:cloud-rain", "lucide:anchor", "lucide:coffee", "lucide:gift", "lucide:gamepad-2",
        "lucide:headphones", "lucide:key", "lucide:lock", "lucide:map-pin", "lucide:mic",
        "lucide:navigation", "lucide:package", "lucide:plane", "lucide:scissors", "lucide:send",
        "lucide:shopping-bag", "lucide:smile", "lucide:sword", "lucide:target", "lucide:terminal",
        "lucide:thumbs-up", "lucide:trophy", "lucide:truck", "lucide:umbrella", "lucide:video",
        "lucide:wallet", "lucide:wand-2", "lucide:watch", "lucide:wifi", "lucide:wrench",
        // Material Design Icons (10)
        "mdi:fire", "mdi:lightning-bolt", "mdi:crown", "mdi:sword-cross", "mdi:shield-star",
        "mdi:skull", "mdi:ghost", "mdi:robot", "mdi:alien", "mdi:rocket-launch",
        // Phosphor Icons (8)
        "ph:butterfly-duotone", "ph:planet-duotone", "ph:shooting-star-duotone", "ph:magic-wand-duotone",
        "ph:fire-duotone", "ph:lightning-duotone", "ph:grains-duotone", "ph:compass-duotone",
        // Simple Icons Brand Logos (12)
        "simple-icons:apple", "simple-icons:google", "simple-icons:youtube", "simple-icons:instagram",
        "simple-icons:x", "simple-icons:tiktok", "simple-icons:whatsapp", "simple-icons:discord",
        "simple-icons:spotify", "simple-icons:github", "simple-icons:figma", "simple-icons:dribbble"
    )

    private val INSTANT_PREVIEW_PATHS: Map<String, String> = mapOf(
        "lucide:sparkles" to "M12 3l1.9 5.8a2 2 0 0 0 1.3 1.3L21 12l-5.8 1.9a2 2 0 0 0-1.3 1.3L12 21l-1.9-5.8a2 2 0 0 0-1.3-1.3L3 12l5.8-1.9a2 2 0 0 0 1.3-1.3L12 3z",
        "lucide:rocket" to "M4.5 16.5c-1.5 1.26-2 5-2 5s3.74-.5 5-2c.71-.84.7-2.13-.09-2.91a2.18 2.18 0 0 0-2.91-.09z M12 15l-3-3a22 22 0 0 1 2-3.95A12.88 12.88 0 0 1 22 2c0 2.72-.78 7.5-6 11a22.35 22.35 0 0 1-4 2z",
        "lucide:crown" to "M2 4l3 12h14l3-12-6 7-4-7-4 7-6-7zm3 16h14",
        "lucide:zap" to "M13 2L3 14h9l-1 8 10-12h-9l1-8z",
        "lucide:heart" to "M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z",
        "lucide:shield-check" to "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z M9 12l2 2 4-4",
        "lucide:flame" to "M8.5 14.5A2.5 2.5 0 0 0 11 12c0-1.38-.5-2-1-3-1.072-2.143-.224-4.054 2-6 .5 2.5 2 4.9 4 6.5 2 1.6 3 3.5 3 5.5a7 7 0 1 1-14 0c0-1.153.433-2.294 1-3a2.5 2.5 0 0 0 2.5 2.5z",
        "lucide:camera" to "M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.5-3z M12 10a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
        "lucide:music" to "M9 18V5l12-2v13 M6 15a3 3 0 1 0 0 6 3 3 0 0 0 0-6z M18 13a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
        "lucide:palette" to "M12 2a10 10 0 0 0 0 20c1.38 0 2.5-1.12 2.5-2.5 0-.62-.23-1.2-.64-1.67-.28-.32-.43-.75-.43-1.18 0-.92.75-1.65 1.67-1.65H17a5 5 0 0 0 5-5c0-4.42-4.48-8-10-8z",
        "lucide:compass" to "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z M16.24 7.76l-2.12 6.36-6.36 2.12 2.12-6.36 6.36-2.12z",
        "lucide:award" to "M12 2a6 6 0 1 0 0 12 6 6 0 0 0 0-12z M8.21 13.89L7 23l5-3 5 3-1.21-9.12",
        "lucide:diamond" to "M2.7 10.3a2.41 2.41 0 0 0 0 3.41l7.59 7.59a2.41 2.41 0 0 0 3.41 0l7.59-7.59a2.41 2.41 0 0 0 0-3.41l-7.59-7.59a2.41 2.41 0 0 0-3.41 0Z",
        "lucide:bell" to "M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9 M13.73 21a2 2 0 0 1-3.46 0",
        "lucide:globe" to "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z M2 12h20 M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z",
        "lucide:layers" to "M12 2L2 7l10 5 10-5-10-5z M2 17l10 5 10-5 M2 12l10 5 10-5",
        "lucide:cpu" to "M4 4h16v16H4z M9 9h6v6H9z M9 1v3 M15 1v3 M9 20v3 M15 20v3 M20 9h3 M20 14h3 M1 9h3 M1 14h3",
        "lucide:feather" to "M20.24 12.24a6 6 0 0 0-8.49-8.49L5 10.5V19h8.5z M16 8L2 22 M17.5 15H9",
        "lucide:sun" to "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z M12 2v2 M12 20v2 M4.93 4.93l1.41 1.41 M17.66 17.66l1.41 1.41 M2 12h2 M20 12h2 M6.34 17.66l-1.41 1.41 M19.07 4.93l-1.41 1.41",
        "lucide:moon" to "M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"
    )

    val STARTER_ICONIFY_ICONS: List<VectorIconSearchResult> = POPULAR_MIX_ICON_IDS.mapNotNull { fullId ->
        val parts = fullId.split(":")
        if (parts.size == 2) {
            VectorIconSearchResult(
                id = fullId,
                prefix = parts[0],
                name = parts[1],
                previewPathData = INSTANT_PREVIEW_PATHS[fullId].orEmpty()
            )
        } else null
    }

    /**
     * Parses raw SVG XML text (from Iconify or local SVG files) into a unified SVG `<path d="..."/>` string
     * and extracts its `viewBox` width/height so it can be inserted as a true editable Vector Shape layer.
     */
    fun parseSvgXmlToVectorPath(svgXml: String): ParsedSvgDocument? {
        if (svgXml.isBlank()) return null

        var viewW = 24f
        var viewH = 24f

        val viewBoxMatch = Regex("""viewBox\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(svgXml)
        if (viewBoxMatch != null) {
            val nums = viewBoxMatch.groupValues[1]
                .trim()
                .split(Regex("""[\s,]+"""))
                .mapNotNull { it.toFloatOrNull() }
            if (nums.size >= 4) {
                viewW = nums[2].coerceAtLeast(1f)
                viewH = nums[3].coerceAtLeast(1f)
            }
        } else {
            val wMatch = Regex("""\bwidth\s*=\s*["']([0-9.]+)""", RegexOption.IGNORE_CASE).find(svgXml)
            val hMatch = Regex("""\bheight\s*=\s*["']([0-9.]+)""", RegexOption.IGNORE_CASE).find(svgXml)
            wMatch?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { if (it > 0f) viewW = it }
            hMatch?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { if (it > 0f) viewH = it }
        }

        val paths = mutableListOf<String>()

        // 1. Extract <path d="..." />
        val pathRegex = Regex("""<path\b[^>]*?\bd\s*=\s*["']([^"']+)["'][^>]*?>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        pathRegex.findAll(svgXml).forEach { match ->
            val d = match.groupValues[1].trim()
            if (d.isNotEmpty()) paths.add(d)
        }

        // 2. Convert <circle cx=".." cy=".." r=".." />
        val circleRegex = Regex("""<circle\b([^>]*?)>""", RegexOption.IGNORE_CASE)
        circleRegex.findAll(svgXml).forEach { match ->
            val attrs = match.groupValues[1]
            val cx = extractSvgFloatAttr(attrs, "cx") ?: 12f
            val cy = extractSvgFloatAttr(attrs, "cy") ?: 12f
            val r = extractSvgFloatAttr(attrs, "r") ?: 0f
            if (r > 0f) {
                val k = 0.55228475f * r
                paths.add(
                    "M $cx ${cy - r} " +
                        "C ${cx + k} ${cy - r} ${cx + r} ${cy - k} ${cx + r} $cy " +
                        "C ${cx + r} ${cy + k} ${cx + k} ${cy + r} $cx ${cy + r} " +
                        "C ${cx - k} ${cy + r} ${cx - r} ${cy + k} ${cx - r} $cy " +
                        "C ${cx - r} ${cy - k} ${cx - k} ${cy - r} $cx ${cy - r} Z"
                )
            }
        }

        // 2B. Convert <ellipse cx=".." cy=".." rx=".." ry=".." />
        val ellipseRegex = Regex("""<ellipse\b([^>]*?)>""", RegexOption.IGNORE_CASE)
        ellipseRegex.findAll(svgXml).forEach { match ->
            val attrs = match.groupValues[1]
            val cx = extractSvgFloatAttr(attrs, "cx") ?: 12f
            val cy = extractSvgFloatAttr(attrs, "cy") ?: 12f
            val rx = extractSvgFloatAttr(attrs, "rx") ?: 0f
            val ry = extractSvgFloatAttr(attrs, "ry") ?: 0f
            if (rx > 0f && ry > 0f) {
                val kx = 0.55228475f * rx
                val ky = 0.55228475f * ry
                paths.add(
                    "M $cx ${cy - ry} " +
                        "C ${cx + kx} ${cy - ry} ${cx + rx} ${cy - ky} ${cx + rx} $cy " +
                        "C ${cx + rx} ${cy + ky} ${cx + kx} ${cy + ry} $cx ${cy + ry} " +
                        "C ${cx - kx} ${cy + ry} ${cx - rx} ${cy + ky} ${cx - rx} $cy " +
                        "C ${cx - rx} ${cy - ky} ${cx - kx} ${cy - ry} $cx ${cy - ry} Z"
                )
            }
        }

        // 3. Convert <rect x=".." y=".." width=".." height=".." />
        val rectRegex = Regex("""<rect\b([^>]*?)>""", RegexOption.IGNORE_CASE)
        rectRegex.findAll(svgXml).forEach { match ->
            val attrs = match.groupValues[1]
            val x = extractSvgFloatAttr(attrs, "x") ?: 0f
            val y = extractSvgFloatAttr(attrs, "y") ?: 0f
            val w = extractSvgFloatAttr(attrs, "width") ?: 0f
            val h = extractSvgFloatAttr(attrs, "height") ?: 0f
            if (w > 0f && h > 0f) {
                paths.add("M $x $y L ${x + w} $y L ${x + w} ${y + h} L $x ${y + h} Z")
            }
        }

        // 4. Convert <line x1=".." y1=".." x2=".." y2=".." />
        val lineRegex = Regex("""<line\b([^>]*?)>""", RegexOption.IGNORE_CASE)
        lineRegex.findAll(svgXml).forEach { match ->
            val attrs = match.groupValues[1]
            val x1 = extractSvgFloatAttr(attrs, "x1") ?: 0f
            val y1 = extractSvgFloatAttr(attrs, "y1") ?: 0f
            val x2 = extractSvgFloatAttr(attrs, "x2") ?: 0f
            val y2 = extractSvgFloatAttr(attrs, "y2") ?: 0f
            paths.add("M $x1 $y1 L $x2 $y2")
        }

        // 5. Convert <polygon points=".." /> and <polyline points=".." />
        val polyRegex = Regex("""<(polygon|polyline)\b([^>]*?)>""", RegexOption.IGNORE_CASE)
        polyRegex.findAll(svgXml).forEach { match ->
            val isPolygon = match.groupValues[1].equals("polygon", ignoreCase = true)
            val attrs = match.groupValues[2]
            val ptsMatch = Regex("""points\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)
            if (ptsMatch != null) {
                val coords = ptsMatch.groupValues[1].trim().split(Regex("""[\s,]+""")).mapNotNull { it.toFloatOrNull() }
                if (coords.size >= 4) {
                    val sb = StringBuilder("M ${coords[0]} ${coords[1]}")
                    var idx = 2
                    while (idx + 1 < coords.size) {
                        sb.append(" L ${coords[idx]} ${coords[idx + 1]}")
                        idx += 2
                    }
                    if (isPolygon) sb.append(" Z")
                    paths.add(sb.toString())
                }
            }
        }

        if (paths.isEmpty()) return null
        return ParsedSvgDocument(
            combinedPathData = paths.joinToString(" "),
            viewBoxWidth = viewW,
            viewBoxHeight = viewH
        )
    }

    private fun extractSvgFloatAttr(attrs: String, name: String): Float? {
        val m = Regex("""\b$name\s*=\s*["']([0-9.+-]+)""", RegexOption.IGNORE_CASE).find(attrs)
        return m?.groupValues?.getOrNull(1)?.toFloatOrNull()
    }

    private fun extractSvgStringAttr(attrs: String, name: String): String? {
        val m = Regex("""\b$name\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)
        return m?.groupValues?.getOrNull(1)?.trim()
    }

    private fun extractStyleProperty(attrs: String, propName: String): String? {
        val styleAttr = extractSvgStringAttr(attrs, "style") ?: return null
        val m = Regex("""(?:^|;)\s*$propName\s*:\s*([^;]+)""", RegexOption.IGNORE_CASE).find(styleAttr)
        return m?.groupValues?.getOrNull(1)?.trim()
    }

    fun parseSvgColorToArgb(raw: String?, fallbackCurrentColor: Long = 0xFFFFFFFFL): Long? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim().lowercase(Locale.US)
        if (s == "none" || s == "transparent") return null
        if (s == "currentcolor") return fallbackCurrentColor
        if (s.startsWith("#")) {
            val hex = s.removePrefix("#")
            return when (hex.length) {
                3 -> {
                    val r = hex[0].digitToIntOrNull(16) ?: return null
                    val g = hex[1].digitToIntOrNull(16) ?: return null
                    val b = hex[2].digitToIntOrNull(16) ?: return null
                    (0xFFL shl 24) or ((r * 17).toLong() shl 16) or ((g * 17).toLong() shl 8) or (b * 17).toLong()
                }
                6 -> {
                    val rgb = hex.toLongOrNull(16) ?: return null
                    0xFF000000L or rgb
                }
                8 -> {
                    val rgba = hex.toLongOrNull(16) ?: return null
                    val r = (rgba shr 24) and 0xFF
                    val g = (rgba shr 16) and 0xFF
                    val b = (rgba shr 8) and 0xFF
                    val a = rgba and 0xFF
                    (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                else -> null
            }
        }
        if (s.startsWith("rgb")) {
            val nums = Regex("""[0-9.]+""").findAll(s).mapNotNull { it.value.toFloatOrNull() }.toList()
            if (nums.size >= 3) {
                val r = nums[0].toInt().coerceIn(0, 255).toLong()
                val g = nums[1].toInt().coerceIn(0, 255).toLong()
                val b = nums[2].toInt().coerceIn(0, 255).toLong()
                val a = if (nums.size >= 4) (nums[3].coerceIn(0f, 1f) * 255f).toInt().toLong() else 255L
                return (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return when (s) {
            "black" -> 0xFF000000L
            "white" -> 0xFFFFFFFFL
            "red" -> 0xFFEF4444L
            "green" -> 0xFF22C55EL
            "blue" -> 0xFF3B82F6L
            "yellow" -> 0xFFFACC15L
            "cyan", "aqua" -> 0xFF06B6D4L
            "magenta", "fuchsia" -> 0xFFD946EFL
            "orange" -> 0xFFF97316L
            "purple", "violet" -> 0xFFA855F7L
            "pink" -> 0xFFEC4899L
            "gray", "grey" -> 0xFF9CA3AFL
            "silver" -> 0xFFD1D5DBL
            "gold" -> 0xFFEAB308L
            else -> null
        }
    }

    /**
     * Parses raw SVG XML into one or more editable [com.zenith.studio.data.models.LayerModel] layers
     * with `kind = LayerKind.BEZIER`, preserving each element's true fill/stroke colors, opacity,
     * and cubic Bezier nodes & handles in artboard space.
     */
    fun parseSvgXmlToEditableBezierLayers(
        svgXml: String,
        baseName: String,
        artboardWidth: Int,
        artboardHeight: Int
    ): List<com.zenith.studio.data.models.LayerModel> {
        if (svgXml.isBlank()) return emptyList()

        var viewMinX = 0f
        var viewMinY = 0f
        var viewW = 24f
        var viewH = 24f

        val viewBoxMatch = Regex("""viewBox\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(svgXml)
        if (viewBoxMatch != null) {
            val nums = viewBoxMatch.groupValues[1]
                .trim()
                .split(Regex("""[\s,]+"""))
                .mapNotNull { it.toFloatOrNull() }
            if (nums.size >= 4) {
                viewMinX = nums[0]
                viewMinY = nums[1]
                viewW = nums[2].coerceAtLeast(1f)
                viewH = nums[3].coerceAtLeast(1f)
            }
        } else {
            val wMatch = Regex("""\bwidth\s*=\s*["']([0-9.]+)""", RegexOption.IGNORE_CASE).find(svgXml)
            val hMatch = Regex("""\bheight\s*=\s*["']([0-9.]+)""", RegexOption.IGNORE_CASE).find(svgXml)
            wMatch?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { if (it > 0f) viewW = it }
            hMatch?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { if (it > 0f) viewH = it }
        }

        val svgRootAttrs = Regex("""<svg\b([^>]*?)>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(svgXml)?.groupValues?.getOrNull(1).orEmpty()
        val rootFillRaw = extractStyleProperty(svgRootAttrs, "fill") ?: extractSvgStringAttr(svgRootAttrs, "fill")
        val rootStrokeRaw = extractStyleProperty(svgRootAttrs, "stroke") ?: extractSvgStringAttr(svgRootAttrs, "stroke")
        val rootStrokeWidth = extractStyleProperty(svgRootAttrs, "stroke-width")?.toFloatOrNull()
            ?: extractSvgFloatAttr(svgRootAttrs, "stroke-width")

        val minArtboardSide = minOf(artboardWidth, artboardHeight).toFloat().coerceAtLeast(256f)
        val targetFitSpan = (minArtboardSide * 0.52f).coerceIn(180f, 960f)
        val scale = targetFitSpan / maxOf(viewW, viewH).coerceAtLeast(1f)
        val scaledTotalW = viewW * scale
        val scaledTotalH = viewH * scale
        val artboardOriginX = (artboardWidth - scaledTotalW) * 0.5f
        val artboardOriginY = (artboardHeight - scaledTotalH) * 0.5f

        data class RawSvgShapeElement(
            val tag: String,
            val attrs: String,
            val pathD: String,
            val defaultClosed: Boolean
        )

        val elements = mutableListOf<RawSvgShapeElement>()
        val tagRegex = Regex(
            """<(path|rect|circle|ellipse|line|polygon|polyline)\b([^>]*?)>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        for (match in tagRegex.findAll(svgXml)) {
            val tag = match.groupValues[1].lowercase(Locale.US)
            val attrs = match.groupValues[2]
            when (tag) {
                "path" -> {
                    val d = extractSvgStringAttr(attrs, "d").orEmpty()
                    if (d.isNotBlank()) {
                        val closed = d.contains('z', ignoreCase = true)
                        elements.add(RawSvgShapeElement(tag, attrs, d, closed))
                    }
                }
                "circle" -> {
                    val cx = extractSvgFloatAttr(attrs, "cx") ?: 0f
                    val cy = extractSvgFloatAttr(attrs, "cy") ?: 0f
                    val r = extractSvgFloatAttr(attrs, "r") ?: 0f
                    if (r > 0f) {
                        val k = 0.55228475f * r
                        val d = "M $cx ${cy - r} " +
                            "C ${cx + k} ${cy - r} ${cx + r} ${cy - k} ${cx + r} $cy " +
                            "C ${cx + r} ${cy + k} ${cx + k} ${cy + r} $cx ${cy + r} " +
                            "C ${cx - k} ${cy + r} ${cx - r} ${cy + k} ${cx - r} $cy " +
                            "C ${cx - r} ${cy - k} ${cx - k} ${cy - r} $cx ${cy - r} Z"
                        elements.add(RawSvgShapeElement(tag, attrs, d, true))
                    }
                }
                "ellipse" -> {
                    val cx = extractSvgFloatAttr(attrs, "cx") ?: 0f
                    val cy = extractSvgFloatAttr(attrs, "cy") ?: 0f
                    val rx = extractSvgFloatAttr(attrs, "rx") ?: 0f
                    val ry = extractSvgFloatAttr(attrs, "ry") ?: 0f
                    if (rx > 0f && ry > 0f) {
                        val kx = 0.55228475f * rx
                        val ky = 0.55228475f * ry
                        val d = "M $cx ${cy - ry} " +
                            "C ${cx + kx} ${cy - ry} ${cx + rx} ${cy - ky} ${cx + rx} $cy " +
                            "C ${cx + rx} ${cy + ky} ${cx + kx} ${cy + ry} $cx ${cy + ry} " +
                            "C ${cx - kx} ${cy + ry} ${cx - rx} ${cy + ky} ${cx - rx} $cy " +
                            "C ${cx - rx} ${cy - ky} ${cx - kx} ${cy - ry} $cx ${cy - ry} Z"
                        elements.add(RawSvgShapeElement(tag, attrs, d, true))
                    }
                }
                "rect" -> {
                    val x = extractSvgFloatAttr(attrs, "x") ?: 0f
                    val y = extractSvgFloatAttr(attrs, "y") ?: 0f
                    val w = extractSvgFloatAttr(attrs, "width") ?: 0f
                    val h = extractSvgFloatAttr(attrs, "height") ?: 0f
                    if (w > 0f && h > 0f) {
                        val d = "M $x $y L ${x + w} $y L ${x + w} ${y + h} L $x ${y + h} Z"
                        elements.add(RawSvgShapeElement(tag, attrs, d, true))
                    }
                }
                "line" -> {
                    val x1 = extractSvgFloatAttr(attrs, "x1") ?: 0f
                    val y1 = extractSvgFloatAttr(attrs, "y1") ?: 0f
                    val x2 = extractSvgFloatAttr(attrs, "x2") ?: 0f
                    val y2 = extractSvgFloatAttr(attrs, "y2") ?: 0f
                    val d = "M $x1 $y1 L $x2 $y2"
                    elements.add(RawSvgShapeElement(tag, attrs, d, false))
                }
                "polygon", "polyline" -> {
                    val ptsRaw = extractSvgStringAttr(attrs, "points").orEmpty()
                    val coords = ptsRaw.trim().split(Regex("""[\s,]+""")).mapNotNull { it.toFloatOrNull() }
                    if (coords.size >= 4) {
                        val sb = StringBuilder("M ${coords[0]} ${coords[1]}")
                        var i = 2
                        while (i + 1 < coords.size) {
                            sb.append(" L ${coords[i]} ${coords[i + 1]}")
                            i += 2
                        }
                        val isPoly = tag == "polygon"
                        if (isPoly) sb.append(" Z")
                        elements.add(RawSvgShapeElement(tag, attrs, sb.toString(), isPoly))
                    }
                }
            }
        }

        if (elements.isEmpty()) return emptyList()

        val paletteFallbacks = listOf(
            0xFF38BDF8L, // Sky Cyan
            0xFFA855F7L, // Vivid Purple
            0xFFF43F5EL, // Rose Coral
            0xFFF59E0BL, // Amber Gold
            0xFF10B981L, // Emerald
            0xFF6366F1L  // Indigo
        )

        val createdLayers = mutableListOf<com.zenith.studio.data.models.LayerModel>()
        val totalElements = elements.size

        elements.forEachIndexed { idx, el ->
            val rawNodes = parseSvgPathDataToBezierNodes(
                pathData = el.pathD,
                viewMinX = viewMinX,
                viewMinY = viewMinY,
                scale = scale,
                idPrefix = "svg_${idx}"
            )
            if (rawNodes.count { !it.isContourBreakSentinel() } < 2) return@forEachIndexed

            val elemId = extractSvgStringAttr(el.attrs, "id")
                ?: extractSvgStringAttr(el.attrs, "inkscape:label")
            val layerName = when {
                !elemId.isNullOrBlank() -> "$baseName ($elemId)"
                totalElements == 1 -> baseName
                else -> "$baseName Path ${idx + 1}"
            }

            val fillAttr = extractStyleProperty(el.attrs, "fill")
                ?: extractSvgStringAttr(el.attrs, "fill")
                ?: rootFillRaw
            val strokeAttr = extractStyleProperty(el.attrs, "stroke")
                ?: extractSvgStringAttr(el.attrs, "stroke")
                ?: rootStrokeRaw
            val strokeWAttr = extractStyleProperty(el.attrs, "stroke-width")?.toFloatOrNull()
                ?: extractSvgFloatAttr(el.attrs, "stroke-width")
                ?: rootStrokeWidth

            val opacityAttr = (extractStyleProperty(el.attrs, "opacity")?.toFloatOrNull()
                ?: extractSvgFloatAttr(el.attrs, "opacity")
                ?: extractStyleProperty(el.attrs, "fill-opacity")?.toFloatOrNull()
                ?: extractSvgFloatAttr(el.attrs, "fill-opacity")
                ?: 1f).coerceIn(0.05f, 1f)

            val explicitFillNone = fillAttr?.trim()?.equals("none", ignoreCase = true) == true
            val fallbackColor = paletteFallbacks[idx % paletteFallbacks.size]
            val parsedFill = parseSvgColorToArgb(fillAttr, fallbackCurrentColor = fallbackColor)
            val parsedStroke = parseSvgColorToArgb(strokeAttr, fallbackCurrentColor = fallbackColor)

            val hasStroke = parsedStroke != null || (explicitFillNone && strokeWAttr != null)
            val resolvedFillArgb = when {
                explicitFillNone && hasStroke -> 0x00000000L
                parsedFill != null -> parsedFill
                hasStroke -> 0x00000000L
                else -> fallbackColor
            }
            val resolvedStrokeArgb = parsedStroke ?: fallbackColor
            val resolvedStrokeWidth = if (hasStroke) {
                ((strokeWAttr ?: 2f) * scale * 0.35f).coerceIn(2f, 36f)
            } else {
                0f
            }

            val isStrokeOnly = resolvedFillArgb == 0x00000000L && hasStroke
            val initialLayer = com.zenith.studio.data.models.LayerModel(
                id = "svg_bezier_${System.nanoTime()}_$idx",
                name = layerName,
                kind = com.zenith.studio.data.models.LayerKind.BEZIER,
                opacity = opacityAttr,
                transform = com.zenith.studio.data.models.TransformState(
                    posX = artboardOriginX,
                    posY = artboardOriginY,
                    width = scaledTotalW.coerceAtLeast(32f),
                    height = scaledTotalH.coerceAtLeast(32f)
                ),
                fill = com.zenith.studio.data.models.FillStyle(
                    mode = if (isStrokeOnly) com.zenith.studio.data.models.FillMode.NONE else com.zenith.studio.data.models.FillMode.SOLID,
                    solidColorArgb = if (resolvedFillArgb == 0x00000000L && !hasStroke) fallbackColor else resolvedFillArgb
                ),
                borderShadows = if (hasStroke) {
                    listOf(
                        com.zenith.studio.data.models.BorderShadowItem(
                            id = "svg_border_${System.nanoTime()}_$idx",
                            itemKind = com.zenith.studio.data.models.BorderShadowKind.BORDER,
                            enabled = true,
                            dropShadowEnabled = false,
                            strokeEnabled = true,
                            strokeWidth = resolvedStrokeWidth.coerceAtLeast(3f),
                            strokeColorArgb = resolvedStrokeArgb
                        )
                    )
                } else {
                    emptyList()
                },
                strokeThickness = if (hasStroke) resolvedStrokeWidth.coerceAtLeast(3f) else 0f,
                bezierNodes = rawNodes,
                isPathFilled = !isStrokeOnly,
                isPathClosed = el.defaultClosed && !isStrokeOnly,
                svgPathData = el.pathD
            )
            createdLayers.add(
                com.zenith.studio.domain.geometry.BezierUtils.recomputeTightBezierLayerBounds(initialLayer)
            )
        }

        return createdLayers
    }

    /**
     * Pure-Kotlin SVG `<path d="...">` command tokenizer & cubic Bezier converter (`M`, `L`, `H`, `V`, `C`, `S`, `Q`, `T`, `A`, `Z`).
     * Converts relative & absolute commands into local [com.zenith.studio.data.models.BezierNode] anchors and control handles.
     */
    fun parseSvgPathDataToBezierNodes(
        pathData: String,
        viewMinX: Float = 0f,
        viewMinY: Float = 0f,
        scale: Float = 1f,
        idPrefix: String = "svgnode"
    ): List<com.zenith.studio.data.models.BezierNode> {
        val tokens = Regex("""([MmLlHhVvCcSsQqTtAaZz])|([+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?)""")
            .findAll(pathData)
            .map { it.value }
            .toList()
        if (tokens.isEmpty()) return emptyList()

        val nodes = mutableListOf<com.zenith.studio.data.models.BezierNode>()
        var contourIdx = 0
        var contourStartIdx = -1
        var nodeSerial = 0

        var curX = 0f
        var curY = 0f
        var startX = 0f
        var startY = 0f
        var lastCmd = ' '
        var lastCtrlX = 0f
        var lastCtrlY = 0f

        fun toPt(svgX: Float, svgY: Float): com.zenith.studio.data.models.Vec2 {
            return com.zenith.studio.data.models.Vec2(
                x = (svgX - viewMinX) * scale,
                y = (svgY - viewMinY) * scale
            )
        }

        fun closeContourIfCoincident() {
            if (contourStartIdx >= 0 && nodes.size > contourStartIdx + 1) {
                val first = nodes[contourStartIdx]
                val last = nodes.last()
                if (kotlin.math.hypot(first.point.x - last.point.x, first.point.y - last.point.y) <= 0.5f) {
                    val curvedIn = kotlin.math.hypot(first.point.x - last.controlIn.x, first.point.y - last.controlIn.y) > 0.2f
                    val smooth = first.isSmooth || curvedIn
                    nodes[contourStartIdx] = first.copy(
                        controlIn = last.controlIn,
                        isSmooth = smooth,
                        nodeType = if (smooth) "SMOOTH" else "CORNER",
                        handleMode = if (smooth) "LINKED" else "CORNER"
                    )
                    nodes.removeAt(nodes.lastIndex)
                }
            }
        }

        fun ensureActiveContourAnchor() {
            if (contourStartIdx < 0 || nodes.isEmpty() || nodes.last().isContourBreakSentinel()) {
                val pt = toPt(curX, curY)
                contourStartIdx = nodes.size
                nodes.add(
                    com.zenith.studio.data.models.BezierNode(
                        id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                        point = pt,
                        controlIn = pt,
                        controlOut = pt,
                        isSmooth = false,
                        nodeType = "CORNER",
                        handleMode = "CORNER"
                    )
                )
            }
        }

        fun addLineTo(nx: Float, ny: Float) {
            ensureActiveContourAnchor()
            val endPt = toPt(nx, ny)
            val prev = nodes.last()
            if (kotlin.math.hypot(prev.point.x - endPt.x, prev.point.y - endPt.y) > 0.05f) {
                nodes.add(
                    com.zenith.studio.data.models.BezierNode(
                        id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                        point = endPt,
                        controlIn = endPt,
                        controlOut = endPt,
                        isSmooth = false,
                        nodeType = "CORNER",
                        handleMode = "CORNER"
                    )
                )
            }
            curX = nx
            curY = ny
            lastCtrlX = nx
            lastCtrlY = ny
        }

        fun addCubicTo(cp1X: Float, cp1Y: Float, cp2X: Float, cp2Y: Float, nx: Float, ny: Float) {
            ensureActiveContourAnchor()
            val prev = nodes.last()
            val p1 = toPt(cp1X, cp1Y)
            val p2 = toPt(cp2X, cp2Y)
            val endPt = toPt(nx, ny)
            val outCurved = kotlin.math.hypot(prev.point.x - p1.x, prev.point.y - p1.y) > 0.1f
            val inCurved = kotlin.math.hypot(endPt.x - p2.x, endPt.y - p2.y) > 0.1f
            val prevSmooth = prev.isSmooth || outCurved
            nodes[nodes.lastIndex] = prev.copy(
                controlOut = p1,
                isSmooth = prevSmooth,
                nodeType = if (prevSmooth) "SMOOTH" else "CORNER",
                handleMode = if (prevSmooth) "LINKED" else "CORNER"
            )
            nodes.add(
                com.zenith.studio.data.models.BezierNode(
                    id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                    point = endPt,
                    controlIn = p2,
                    controlOut = endPt,
                    isSmooth = inCurved,
                    nodeType = if (inCurved) "SMOOTH" else "CORNER",
                    handleMode = if (inCurved) "LINKED" else "CORNER"
                )
            )
            curX = nx
            curY = ny
            lastCtrlX = cp2X
            lastCtrlY = cp2Y
        }

        var i = 0
        var activeCmd = 'M'
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.length == 1 && t[0].isLetter()) {
                activeCmd = t[0]
                i++
                if (activeCmd == 'Z' || activeCmd == 'z') {
                    closeContourIfCoincident()
                    curX = startX
                    curY = startY
                    lastCtrlX = curX
                    lastCtrlY = curY
                    lastCmd = activeCmd
                    continue
                }
            }
            fun nextFloat(): Float = if (i < tokens.size) tokens[i++].toFloatOrNull() ?: 0f else 0f

            when (activeCmd) {
                'M', 'm' -> {
                    val rel = activeCmd == 'm'
                    val x = nextFloat() + if (rel) curX else 0f
                    val y = nextFloat() + if (rel) curY else 0f
                    closeContourIfCoincident()
                    if (nodes.isNotEmpty() && !nodes.last().isContourBreakSentinel()) {
                        contourIdx++
                        nodes.add(com.zenith.studio.data.models.BezierNode.contourBreakSentinel(contourIdx))
                    }
                    curX = x
                    curY = y
                    startX = x
                    startY = y
                    lastCtrlX = x
                    lastCtrlY = y
                    val pt = toPt(curX, curY)
                    contourStartIdx = nodes.size
                    nodes.add(
                        com.zenith.studio.data.models.BezierNode(
                            id = "${idPrefix}_${contourIdx}_${nodeSerial++}",
                            point = pt,
                            controlIn = pt,
                            controlOut = pt,
                            isSmooth = false,
                            nodeType = "CORNER",
                            handleMode = "CORNER"
                        )
                    )
                    // Subsequent coordinate pairs after M/m are implicit L/l
                    activeCmd = if (rel) 'l' else 'L'
                }
                'L', 'l' -> {
                    val rel = activeCmd == 'l'
                    val x = nextFloat() + if (rel) curX else 0f
                    val y = nextFloat() + if (rel) curY else 0f
                    addLineTo(x, y)
                }
                'H', 'h' -> {
                    val rel = activeCmd == 'h'
                    val x = nextFloat() + if (rel) curX else 0f
                    addLineTo(x, curY)
                }
                'V', 'v' -> {
                    val rel = activeCmd == 'v'
                    val y = nextFloat() + if (rel) curY else 0f
                    addLineTo(curX, y)
                }
                'C', 'c' -> {
                    val rel = activeCmd == 'c'
                    val ox = if (rel) curX else 0f
                    val oy = if (rel) curY else 0f
                    val x1 = nextFloat() + ox
                    val y1 = nextFloat() + oy
                    val x2 = nextFloat() + ox
                    val y2 = nextFloat() + oy
                    val x = nextFloat() + ox
                    val y = nextFloat() + oy
                    addCubicTo(x1, y1, x2, y2, x, y)
                }
                'S', 's' -> {
                    val rel = activeCmd == 's'
                    val ox = if (rel) curX else 0f
                    val oy = if (rel) curY else 0f
                    val x1 = if (lastCmd in "CcSs") 2f * curX - lastCtrlX else curX
                    val y1 = if (lastCmd in "CcSs") 2f * curY - lastCtrlY else curY
                    val x2 = nextFloat() + ox
                    val y2 = nextFloat() + oy
                    val x = nextFloat() + ox
                    val y = nextFloat() + oy
                    addCubicTo(x1, y1, x2, y2, x, y)
                }
                'Q', 'q' -> {
                    val rel = activeCmd == 'q'
                    val ox = if (rel) curX else 0f
                    val oy = if (rel) curY else 0f
                    val qx = nextFloat() + ox
                    val qy = nextFloat() + oy
                    val x = nextFloat() + ox
                    val y = nextFloat() + oy
                    val cp1X = curX + (2f / 3f) * (qx - curX)
                    val cp1Y = curY + (2f / 3f) * (qy - curY)
                    val cp2X = x + (2f / 3f) * (qx - x)
                    val cp2Y = y + (2f / 3f) * (qy - y)
                    addCubicTo(cp1X, cp1Y, cp2X, cp2Y, x, y)
                    lastCtrlX = qx
                    lastCtrlY = qy
                }
                'T', 't' -> {
                    val rel = activeCmd == 't'
                    val ox = if (rel) curX else 0f
                    val oy = if (rel) curY else 0f
                    val qx = if (lastCmd in "QqTt") 2f * curX - lastCtrlX else curX
                    val qy = if (lastCmd in "QqTt") 2f * curY - lastCtrlY else curY
                    val x = nextFloat() + ox
                    val y = nextFloat() + oy
                    val cp1X = curX + (2f / 3f) * (qx - curX)
                    val cp1Y = curY + (2f / 3f) * (qy - curY)
                    val cp2X = x + (2f / 3f) * (qx - x)
                    val cp2Y = y + (2f / 3f) * (qy - y)
                    addCubicTo(cp1X, cp1Y, cp2X, cp2Y, x, y)
                    lastCtrlX = qx
                    lastCtrlY = qy
                }
                'A', 'a' -> {
                    val rel = activeCmd == 'a'
                    val rx = kotlin.math.abs(nextFloat())
                    val ry = kotlin.math.abs(nextFloat())
                    val xAxisRot = nextFloat()
                    val largeArc = nextFloat() != 0f
                    val sweep = nextFloat() != 0f
                    val x = nextFloat() + if (rel) curX else 0f
                    val y = nextFloat() + if (rel) curY else 0f
                    if (rx <= 0.001f || ry <= 0.001f || (x == curX && y == curY)) {
                        addLineTo(x, y)
                    } else {
                        // Approximate SVG arc with smooth cubic tangent handles
                        val dx = x - curX
                        val dy = y - curY
                        val chord = kotlin.math.hypot(dx, dy)
                        val sagitta = (minOf(rx, ry) * 0.36f).coerceAtMost(chord * 0.55f) * if (sweep) 1f else -1f
                        val nx = -dy / chord
                        val ny = dx / chord
                        val cp1X = curX + dx * 0.33f + nx * sagitta
                        val cp1Y = curY + dy * 0.33f + ny * sagitta
                        val cp2X = curX + dx * 0.67f + nx * sagitta
                        val cp2Y = curY + dy * 0.67f + ny * sagitta
                        val _unused = xAxisRot != 0f || largeArc
                        addCubicTo(cp1X, cp1Y, cp2X, cp2Y, x, y)
                    }
                }
                else -> {
                    i++
                }
            }
            lastCmd = activeCmd
        }

        closeContourIfCoincident()
        while (nodes.isNotEmpty() && nodes.last().isContourBreakSentinel()) {
            nodes.removeAt(nodes.lastIndex)
        }
        return nodes
    }
}
