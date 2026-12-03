package com.zenithstudio.guidelines

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.RulerType
import com.zenith.studio.data.models.StudioRuler
import kotlin.math.cos
import kotlin.math.sin

/**
 * Custom View & Compose DrawScope Renderer for Interactive Guidelines & Coordinate Indicators (`<300 LOC`).
 * Renders Horizontal, Vertical, and Diagonal guidelines with position/angle markers and lock badges.
 * Coordinate text badges are ONLY rendered when the Ruler Guideline Calibration sheet is open
 * or when that specific guideline is actively being dragged.
 */
class RulerGuidelineOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var guidelines: List<GuidelineModel> = emptyList()
    private var activeGuidelineId: String? = null
    private var showAllCoordinateBadges: Boolean = false

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }

    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xE60F172A.toInt()
    }

    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00E5FF.toInt()
        textSize = 22f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    fun setGuidelines(
        items: List<GuidelineModel>,
        selectedId: String? = null,
        showAllBadges: Boolean = false
    ) {
        guidelines = items
        activeGuidelineId = selectedId
        showAllCoordinateBadges = showAllBadges
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        guidelines.forEach { guide ->
            val isSelected = guide.id == activeGuidelineId
            val shouldDrawBadge = showAllCoordinateBadges || isSelected
            linePaint.color = if (isSelected) 0xFF10B981.toInt() else guide.colorArgb.toInt()
            linePaint.strokeWidth = if (isSelected) 4.2f else 2.8f
            when (guide.orientation) {
                GuidelineOrientation.HORIZONTAL -> {
                    canvas.drawLine(0f, guide.positionPx, w, guide.positionPx, linePaint)
                    if (shouldDrawBadge) {
                        drawCoordinatePill(canvas, "Y: ${guide.positionPx.toInt()}px", 24f, (guide.positionPx - 16f).coerceAtLeast(24f))
                    }
                }
                GuidelineOrientation.VERTICAL -> {
                    canvas.drawLine(guide.positionPx, 0f, guide.positionPx, h, linePaint)
                    if (shouldDrawBadge) {
                        drawCoordinatePill(canvas, "X: ${guide.positionPx.toInt()}px", (guide.positionPx + 12f).coerceAtMost(w - 140f), 36f)
                    }
                }
                GuidelineOrientation.DIAGONAL -> {
                    val rad = Math.toRadians(guide.angleDegrees.toDouble())
                    val dx = cos(rad).toFloat() * 2000f
                    val dy = sin(rad).toFloat() * 2000f
                    canvas.drawLine(
                        guide.secondaryPositionPx - dx,
                        guide.positionPx - dy,
                        guide.secondaryPositionPx + dx,
                        guide.positionPx + dy,
                        linePaint
                    )
                    if (shouldDrawBadge) {
                        drawCoordinatePill(
                            canvas,
                            "${guide.positionPx.toInt()}px • ${guide.angleDegrees.toInt()}°",
                            guide.secondaryPositionPx + 14f,
                            guide.positionPx - 14f
                        )
                    }
                }
            }
        }
    }

    private fun drawCoordinatePill(canvas: Canvas, text: String, x: Float, y: Float) {
        val textW = badgeTextPaint.measureText(text)
        val rect = RectF(x, y - 22f, x + textW + 20f, y + 8f)
        canvas.drawRoundRect(rect, 8f, 8f, badgeBgPaint)
        canvas.drawText(text, x + 10f, y, badgeTextPaint)
    }

    companion object {
        private val badgeBgNativePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xD90F172A.toInt()
        }
        private val badgeBorderNativePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = 0xFF00E5FF.toInt()
        }
        private val badgeLabelNativePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 20f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        private val reusableBadgeRect = RectF()

        /**
         * Renders rotational guideline axes and (only when [showAllBadges] is true or
         * `ruler.id == activeDraggedRulerId`) coordinate text pills (`H1: Y=472px`, `V1: X=300px`).
         */
        fun DrawScope.drawGuidelineCoordinateBadges(
            abW: Float,
            abH: Float,
            rulers: List<StudioRuler>,
            showAllBadges: Boolean = false,
            activeDraggedRulerId: String? = null
        ) {
            if (rulers.isEmpty()) return
            val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
            rulers.forEachIndexed { idx, ruler ->
                val accent = when {
                    ruler.isLocked -> AmberHandleGold
                    ruler.isSymmetryEnabled -> ZenithEmerald
                    ruler.type == RulerType.VERTICAL -> ZenithEmerald
                    else -> ElectricCyan
                }

                // Draw rotational / diagonal axis if Horizontal or Vertical has a non-standard angle
                if ((ruler.type == RulerType.HORIZONTAL && ruler.angleDegrees != 0f) ||
                    (ruler.type == RulerType.VERTICAL && ruler.angleDegrees != 0f && ruler.angleDegrees != 90f)
                ) {
                    val rad = Math.toRadians(ruler.angleDegrees.toDouble())
                    val dx = cos(rad).toFloat() * 2000f
                    val dy = sin(rad).toFloat() * 2000f
                    drawLine(
                        color = accent,
                        start = Offset(ruler.positionX - dx, ruler.positionY - dy),
                        end = Offset(ruler.positionX + dx, ruler.positionY + dy),
                        strokeWidth = 2.8f,
                        pathEffect = dash
                    )
                }

                // Only render the text coordinate badge when the Ruler Guideline Calibration bottom sheet
                // is actively open OR while the user is actively dragging this specific guideline.
                if (!showAllBadges && ruler.id != activeDraggedRulerId) {
                    return@forEachIndexed
                }

                val labelText = when (ruler.type) {
                    RulerType.HORIZONTAL -> {
                        val angleSuffix = if (ruler.angleDegrees != 0f) " • ${ruler.angleDegrees.toInt()}°" else ""
                        val lockSuffix = if (ruler.isLocked) " [LOCKED]" else ""
                        "H${idx + 1}: Y=${ruler.positionY.toInt()}px$angleSuffix$lockSuffix"
                    }
                    RulerType.VERTICAL -> {
                        val angleSuffix = if (ruler.angleDegrees != 0f && ruler.angleDegrees != 90f) " • ${ruler.angleDegrees.toInt()}°" else ""
                        val lockSuffix = if (ruler.isLocked) " [LOCKED]" else ""
                        "V${idx + 1}: X=${ruler.positionX.toInt()}px$angleSuffix$lockSuffix"
                    }
                    RulerType.DIAGONAL -> {
                        val lockSuffix = if (ruler.isLocked) " [LOCKED]" else ""
                        "G${idx + 1}: ${ruler.positionY.toInt()}px • ${ruler.angleDegrees.toInt()}°$lockSuffix"
                    }
                    else -> "${ruler.type.label} (${ruler.positionX.toInt()}, ${ruler.positionY.toInt()})"
                }

                val badgeX = when (ruler.type) {
                    RulerType.VERTICAL -> (ruler.positionX + 12f).coerceIn(12f, (abW - 220f).coerceAtLeast(12f))
                    else -> 16f
                }
                val badgeY = when (ruler.type) {
                    RulerType.HORIZONTAL -> (ruler.positionY - 12f).coerceIn(28f, (abH - 16f).coerceAtLeast(28f))
                    RulerType.VERTICAL -> 34f + (idx % 4) * 34f
                    else -> (ruler.positionY - 14f).coerceIn(28f, (abH - 16f).coerceAtLeast(28f))
                }

                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    val textW = badgeLabelNativePaint.measureText(labelText)
                    reusableBadgeRect.set(badgeX, badgeY - 22f, badgeX + textW + 18f, badgeY + 7f)
                    badgeBorderNativePaint.color = if (ruler.isLocked) 0xFFFFB300.toInt() else 0xFF00E5FF.toInt()
                    native.drawRoundRect(reusableBadgeRect, 8f, 8f, badgeBgNativePaint)
                    native.drawRoundRect(reusableBadgeRect, 8f, 8f, badgeBorderNativePaint)
                    native.drawText(labelText, badgeX + 9f, badgeY - 1f, badgeLabelNativePaint)
                }
            }
        }
    }
}
