package com.zenith.studio.presentation.workspace.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import kotlin.math.roundToInt

/**
 * Deterministic tagged-union presentation state for all floating studio tool windows
 * (`REFERENCE`, `NOTE`, `COLOR HELPER`, `POP-OUT MASK`, and detached `SHAPE BUILDER`).
 * Eliminates ad-hoc boolean flags and circular bubble states; minimized windows always
 * collapse into a slim horizontal title bar clamped inside safe canvas bounds.
 */
@Immutable
sealed interface FloatingWindowPresentation {
    @Immutable
    data class Expanded(
        val xPx: Float,
        val yPx: Float,
        val widthDp: Float
    ) : FloatingWindowPresentation

    @Immutable
    data class MinimizedBar(
        val xPx: Float,
        val yPx: Float
    ) : FloatingWindowPresentation

    @Immutable
    data object Closed : FloatingWindowPresentation
}

data class ClampedWindowOffset(val xPx: Float, val yPx: Float)

/**
 * Pure deterministic viewport clamping helper keeping floating windows strictly inside safe
 * canvas bounds so neither the expanded card nor the minimized horizontal bar can ever be
 * dragged offscreen.
 */
fun clampFloatingWindowPosition(
    xPx: Float,
    yPx: Float,
    windowWidthPx: Float,
    windowHeightPx: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    marginPx: Float = 8f,
    safeTopMarginPx: Float = marginPx
): ClampedWindowOffset {
    val maxX = (viewportWidthPx - windowWidthPx - marginPx).coerceAtLeast(marginPx)
    val maxY = (viewportHeightPx - windowHeightPx - marginPx).coerceAtLeast(safeTopMarginPx)
    return ClampedWindowOffset(
        xPx = xPx.coerceIn(marginPx, maxX),
        yPx = yPx.coerceIn(safeTopMarginPx, maxY)
    )
}

/**
 * Deterministic transition: `Expanded -> MinimizedBar` (preserving top-left anchor, re-clamped
 * to the slim horizontal bar dimensions).
 */
fun minimizeFloatingWindow(
    current: FloatingWindowPresentation,
    minimizedWidthPx: Float,
    barHeightPx: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    marginPx: Float = 8f,
    safeTopMarginPx: Float = marginPx
): FloatingWindowPresentation = when (current) {
    is FloatingWindowPresentation.Expanded -> {
        val clamped = clampFloatingWindowPosition(
            xPx = current.xPx,
            yPx = current.yPx,
            windowWidthPx = minimizedWidthPx,
            windowHeightPx = barHeightPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            marginPx = marginPx,
            safeTopMarginPx = safeTopMarginPx
        )
        FloatingWindowPresentation.MinimizedBar(xPx = clamped.xPx, yPx = clamped.yPx)
    }
    is FloatingWindowPresentation.MinimizedBar -> current
    FloatingWindowPresentation.Closed -> FloatingWindowPresentation.Closed
}

/**
 * Deterministic transition: `MinimizedBar -> Expanded` (preserving top-left anchor, re-clamped
 * so the expanded card stays cleanly within canvas bounds).
 */
fun expandFloatingWindow(
    current: FloatingWindowPresentation,
    expandedWidthDp: Float,
    expandedWidthPx: Float,
    minVisibleHeightPx: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    marginPx: Float = 8f,
    safeTopMarginPx: Float = marginPx
): FloatingWindowPresentation = when (current) {
    is FloatingWindowPresentation.MinimizedBar -> {
        val clamped = clampFloatingWindowPosition(
            xPx = current.xPx,
            yPx = current.yPx,
            windowWidthPx = expandedWidthPx,
            windowHeightPx = minVisibleHeightPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            marginPx = marginPx,
            safeTopMarginPx = safeTopMarginPx
        )
        FloatingWindowPresentation.Expanded(
            xPx = clamped.xPx,
            yPx = clamped.yPx,
            widthDp = expandedWidthDp
        )
    }
    is FloatingWindowPresentation.Expanded -> current
    FloatingWindowPresentation.Closed -> FloatingWindowPresentation.Closed
}

/**
 * Single unified horizontal-bar floating tool window shell shared across ALL Zenith Studio
 * floating tools (`REFERENCE`, `NOTE 1/1`, `COLOR HELPER`, `POP-OUT MASK`, and detached
 * `SHAPE BUILDER`).
 *
 * - **Expanded Card:** Dark rounded rectangle (`12.dp` radius, `1.dp` border), `38.dp` draggable
 *   header bar with `[⋮⋮ grip] [tool icon] [UPPERCASE TITLE]` on left and
 *   `[optional quick actions] [— minimize] [× red close]` on right.
 * - **Minimized Bar (zero circular bubbles):** Collapses into a slim horizontal bar (`38.dp` tall,
 *   `10.dp` radius, `220–260.dp` wide) with `[⋮⋮ grip] [tool icon] [UPPERCASE TITLE]` on left and
 *   `[⤢ expand] [× red close]` on right.
 * - **Non-modal & Clamped:** Leaves the rest of the canvas 100% live for touch gestures and clamps
 *   all drag positions strictly within safe canvas bounds.
 */
@Composable
fun FloatingStudioWindow(
    title: String,
    icon: ImageVector,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = ZenithEmerald,
    borderColor: Color = HairlineBorder,
    panelWidth: Dp = 276.dp,
    panelHeight: Dp? = null,
    initialXFraction: Float = 0.04f,
    initialYFraction: Float = 0.14f,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    testTagPrefix: String = "floating_window",
    containerTestTag: String = "${testTagPrefix}_container",
    dragHeaderTestTag: String = "${testTagPrefix}_drag_header",
    titleTestTag: String = "${testTagPrefix}_title",
    minimizeButtonTestTag: String = "${testTagPrefix}_minimize_btn",
    closeButtonTestTag: String = "${testTagPrefix}_close_btn",
    headerActions: (@Composable RowScope.() -> Unit)? = null,
    onExpandRequest: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val headerHeightDp = 38.dp
    val minimizedBarWidthDp = panelWidth.coerceIn(220.dp, 260.dp)

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val density = LocalDensity.current
        val maxWpx = with(density) { maxWidth.toPx() }.coerceAtLeast(320f)
        val maxHpx = with(density) { maxHeight.toPx() }.coerceAtLeast(320f)
        val marginPx = with(density) { 8.dp.toPx() }
        val safeTopPx = with(density) { 44.dp.toPx() }.coerceAtMost(maxHpx * 0.25f)
        val expandedWpx = with(density) { panelWidth.toPx() }.coerceAtMost((maxWpx - marginPx * 2f).coerceAtLeast(220f))
        val minimizedWpx = with(density) { minimizedBarWidthDp.toPx() }.coerceAtMost((maxWpx - marginPx * 2f).coerceAtLeast(200f))
        val barHpx = with(density) { headerHeightDp.toPx() }
        val expandedClampHpx = with(density) { (panelHeight ?: 160.dp).toPx() }.coerceAtMost((maxHpx - safeTopPx - marginPx).coerceAtLeast(barHpx))

        var presentation by remember {
            val initPos = clampFloatingWindowPosition(
                xPx = maxWpx * initialXFraction,
                yPx = maxHpx * initialYFraction,
                windowWidthPx = expandedWpx,
                windowHeightPx = expandedClampHpx,
                viewportWidthPx = maxWpx,
                viewportHeightPx = maxHpx,
                marginPx = marginPx,
                safeTopMarginPx = safeTopPx
            )
            mutableStateOf<FloatingWindowPresentation>(
                FloatingWindowPresentation.Expanded(
                    xPx = initPos.xPx,
                    yPx = initPos.yPx,
                    widthDp = panelWidth.value
                )
            )
        }

        val currentState = presentation
        when (currentState) {
            FloatingWindowPresentation.Closed -> Unit

            is FloatingWindowPresentation.MinimizedBar -> {
                val clamped = clampFloatingWindowPosition(
                    xPx = currentState.xPx,
                    yPx = currentState.yPx,
                    windowWidthPx = minimizedWpx,
                    windowHeightPx = barHpx,
                    viewportWidthPx = maxWpx,
                    viewportHeightPx = maxHpx,
                    marginPx = marginPx,
                    safeTopMarginPx = safeTopPx
                )
                val barShape = RoundedCornerShape(10.dp)
                Row(
                    modifier = Modifier
                        .offset { IntOffset(clamped.xPx.roundToInt(), clamped.yPx.roundToInt()) }
                        .width(with(density) { minimizedWpx.toDp() })
                        .height(headerHeightDp)
                        .shadow(10.dp, barShape)
                        .clip(barShape)
                        .background(CardSurface.copy(alpha = 0.97f))
                        .border(1.dp, borderColor, barShape)
                        .pointerInput(maxWpx, maxHpx, minimizedWpx, barHpx) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val cur = presentation as? FloatingWindowPresentation.MinimizedBar ?: return@detectDragGestures
                                val next = clampFloatingWindowPosition(
                                    xPx = cur.xPx + dragAmount.x,
                                    yPx = cur.yPx + dragAmount.y,
                                    windowWidthPx = minimizedWpx,
                                    windowHeightPx = barHpx,
                                    viewportWidthPx = maxWpx,
                                    viewportHeightPx = maxHpx,
                                    marginPx = marginPx,
                                    safeTopMarginPx = safeTopPx
                                )
                                presentation = FloatingWindowPresentation.MinimizedBar(next.xPx, next.yPx)
                            }
                        }
                        .padding(start = 8.dp, end = 4.dp)
                        .testTag(containerTestTag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .testTag(dragHeaderTestTag),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragIndicator,
                            contentDescription = "Drag $title",
                            tint = TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = title.uppercase(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag(titleTestTag)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        FloatingStudioHeaderActionButton(
                            icon = Icons.Default.OpenInFull,
                            contentDescription = "Expand $title",
                            tint = TextSecondary,
                            testTag = minimizeButtonTestTag,
                            onClick = {
                                presentation = expandFloatingWindow(
                                    current = presentation,
                                    expandedWidthDp = panelWidth.value,
                                    expandedWidthPx = expandedWpx,
                                    minVisibleHeightPx = expandedClampHpx,
                                    viewportWidthPx = maxWpx,
                                    viewportHeightPx = maxHpx,
                                    marginPx = marginPx,
                                    safeTopMarginPx = safeTopPx
                                )
                                onExpandRequest?.invoke()
                            }
                        )
                        FloatingStudioHeaderActionButton(
                            icon = Icons.Default.Close,
                            contentDescription = "Close $title",
                            tint = CoralDanger,
                            testTag = closeButtonTestTag,
                            onClick = {
                                presentation = FloatingWindowPresentation.Closed
                                onClose()
                            }
                        )
                    }
                }
            }

            is FloatingWindowPresentation.Expanded -> {
                val clamped = clampFloatingWindowPosition(
                    xPx = currentState.xPx,
                    yPx = currentState.yPx,
                    windowWidthPx = expandedWpx,
                    windowHeightPx = expandedClampHpx,
                    viewportWidthPx = maxWpx,
                    viewportHeightPx = maxHpx,
                    marginPx = marginPx,
                    safeTopMarginPx = safeTopPx
                )
                val cardShape = RoundedCornerShape(12.dp)
                val maxAutoHeightDp = (maxHeight * 0.78f).coerceAtLeast(220.dp)

                Column(
                    modifier = Modifier
                        .offset { IntOffset(clamped.xPx.roundToInt(), clamped.yPx.roundToInt()) }
                        .width(with(density) { expandedWpx.toDp() })
                        .let { baseMod ->
                            if (panelHeight != null) {
                                baseMod.height(panelHeight.coerceAtMost(maxAutoHeightDp))
                            } else {
                                baseMod.heightIn(max = maxAutoHeightDp)
                            }
                        }
                        .shadow(14.dp, cardShape)
                        .clip(cardShape)
                        .background(ElevatedSlate.copy(alpha = 0.96f))
                        .border(1.dp, borderColor, cardShape)
                        .testTag(containerTestTag)
                ) {
                    // Unified 38dp Draggable Top Header Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(headerHeightDp)
                            .background(CardSurface)
                            .pointerInput(maxWpx, maxHpx, expandedWpx, expandedClampHpx) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val cur = presentation as? FloatingWindowPresentation.Expanded ?: return@detectDragGestures
                                    val next = clampFloatingWindowPosition(
                                        xPx = cur.xPx + dragAmount.x,
                                        yPx = cur.yPx + dragAmount.y,
                                        windowWidthPx = expandedWpx,
                                        windowHeightPx = expandedClampHpx,
                                        viewportWidthPx = maxWpx,
                                        viewportHeightPx = maxHpx,
                                        marginPx = marginPx,
                                        safeTopMarginPx = safeTopPx
                                    )
                                    presentation = cur.copy(xPx = next.xPx, yPx = next.yPx)
                                }
                            }
                            .padding(start = 8.dp, end = 4.dp)
                            .testTag(dragHeaderTestTag),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DragIndicator,
                                contentDescription = "Drag $title",
                                tint = TextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = title.uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag(titleTestTag)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (headerActions != null) {
                                headerActions()
                            }
                            FloatingStudioHeaderActionButton(
                                icon = Icons.Default.Remove,
                                contentDescription = "Minimize $title",
                                tint = TextSecondary,
                                testTag = minimizeButtonTestTag,
                                onClick = {
                                    presentation = minimizeFloatingWindow(
                                        current = presentation,
                                        minimizedWidthPx = minimizedWpx,
                                        barHeightPx = barHpx,
                                        viewportWidthPx = maxWpx,
                                        viewportHeightPx = maxHpx,
                                        marginPx = marginPx,
                                        safeTopMarginPx = safeTopPx
                                    )
                                }
                            )
                            FloatingStudioHeaderActionButton(
                                icon = Icons.Default.Close,
                                contentDescription = "Close $title",
                                tint = CoralDanger,
                                testTag = closeButtonTestTag,
                                onClick = {
                                    presentation = FloatingWindowPresentation.Closed
                                    onClose()
                                }
                            )
                        }
                    }

                    // Hairline divider
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(HairlineBorder)
                    )

                    // Expanded Tool Body
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .let { if (panelHeight != null) it.weight(1f) else it }
                            .padding(contentPadding),
                        verticalArrangement = if (panelHeight != null) Arrangement.Top else Arrangement.spacedBy(8.dp),
                        content = content
                    )
                }
            }
        }
    }
}

/**
 * Unified compact header action button with generous touch hit-area inside the 38dp header bar.
 */
@Composable
fun FloatingStudioHeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(width = 32.dp, height = 34.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(CardSurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
