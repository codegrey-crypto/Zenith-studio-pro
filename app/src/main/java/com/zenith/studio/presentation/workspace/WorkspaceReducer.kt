package com.zenith.studio.presentation.workspace

import androidx.compose.ui.geometry.Offset
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.BorderShadowItem
import com.zenith.studio.data.models.CanvasPreset
import com.zenith.studio.data.models.FxEffectInstance
import com.zenith.studio.data.models.GradientStop
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TextSpanStyleItem
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.data.models.WarpTarget
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.domain.geometry.MatrixMath
import java.util.UUID

object WorkspaceReducer {

    fun updateActiveArtboard(
        doc: StudioDocument,
        transform: (ArtboardModel) -> ArtboardModel
    ): StudioDocument {
        val idx = doc.activeArtboardIndex.coerceIn(0, (doc.artboards.size - 1).coerceAtLeast(0))
        val updatedList = doc.artboards.toMutableList()
        if (updatedList.isNotEmpty()) {
            updatedList[idx] = transform(updatedList[idx])
        }
        return doc.copy(artboards = updatedList)
    }

    fun updateActiveLayer(
        doc: StudioDocument,
        transform: (LayerModel) -> LayerModel
    ): StudioDocument {
        val targetId = doc.selectedLayerId ?: doc.activeArtboard.layers.firstOrNull()?.id ?: return doc
        return updateActiveArtboard(doc) { ab ->
            ab.copy(
                layers = ab.layers.map { layer ->
                    if (layer.id == targetId) transform(layer) else layer
                }
            )
        }
    }

    fun applyPresetSelection(state: WorkspaceUiState, presetId: String): WorkspaceUiState {
        val preset = CanvasPreset.DEFAULT_PRESETS.firstOrNull { it.id == presetId }
            ?: CanvasPreset.DEFAULT_PRESETS.first()
        val updatedConfig = state.dashboardConfig.copy(
            selectedPresetId = preset.id,
            widthPx = if (preset.isCustom) state.dashboardConfig.widthPx else preset.widthPx,
            heightPx = if (preset.isCustom) state.dashboardConfig.heightPx else preset.heightPx
        )
        return state.copy(dashboardConfig = updatedConfig)
    }

    fun scaleMemberLayerProportionally(
        member: LayerModel,
        oldBounds: TransformState,
        newBounds: TransformState
    ): LayerModel {
        val oldW = oldBounds.width.coerceAtLeast(1f)
        val oldH = oldBounds.height.coerceAtLeast(1f)
        val ratioX = (newBounds.width / oldW).coerceIn(0.05f, 50f)
        val ratioY = (newBounds.height / oldH).coerceIn(0.05f, 50f)
        if (kotlin.math.abs(ratioX - 1f) < 1e-4f &&
            kotlin.math.abs(ratioY - 1f) < 1e-4f &&
            kotlin.math.abs(newBounds.posX - oldBounds.posX) < 1e-3f &&
            kotlin.math.abs(newBounds.posY - oldBounds.posY) < 1e-3f
        ) {
            return member
        }
        val relX = member.transform.posX - oldBounds.posX
        val relY = member.transform.posY - oldBounds.posY
        val nextPosX = newBounds.posX + relX * ratioX
        val nextPosY = newBounds.posY + relY * ratioY
        val nextW = (member.transform.width * ratioX).coerceIn(8f, 10000f)
        val nextH = (member.transform.height * ratioY).coerceIn(8f, 10000f)

        fun scaleNodes(nodes: List<BezierNode>): List<BezierNode> = nodes.map { node ->
            if (node.isContourBreakSentinel()) node
            else node.copy(
                point = Vec2(node.point.x * ratioX, node.point.y * ratioY),
                controlIn = Vec2(node.controlIn.x * ratioX, node.controlIn.y * ratioY),
                controlOut = Vec2(node.controlOut.x * ratioX, node.controlOut.y * ratioY)
            )
        }

        val scaledBezierNodes = if (member.kind == LayerKind.BEZIER && member.bezierNodes.isNotEmpty()) {
            scaleNodes(member.bezierNodes)
        } else {
            member.bezierNodes
        }
        val scaledBezierContours = if (member.kind == LayerKind.BEZIER && member.bezierContours.isNotEmpty()) {
            member.effectiveContours().map { c -> c.copy(nodes = scaleNodes(c.nodes)) }
        } else {
            member.bezierContours
        }
        val nextFontSize = if (member.kind == LayerKind.TEXT) {
            (member.fontSize * ((ratioX + ratioY) * 0.5f)).coerceIn(8f, 600f)
        } else {
            member.fontSize
        }
        return member.copy(
            fontSize = nextFontSize,
            bezierNodes = scaledBezierNodes,
            bezierContours = scaledBezierContours,
            transform = member.transform.copy(
                posX = nextPosX,
                posY = nextPosY,
                width = nextW,
                height = nextH
            )
        )
    }

    fun rotateMemberLayerAroundCenter(
        member: LayerModel,
        pivotCenter: Offset,
        deltaDegrees: Float
    ): LayerModel {
        if (kotlin.math.abs(deltaDegrees) < 1e-4f) return member
        val t = member.transform
        val childCenter = Offset(t.posX + t.width * 0.5f, t.posY + t.height * 0.5f)
        val rotatedCenter = MatrixMath.rotatePointAround(childCenter, pivotCenter, deltaDegrees)
        return member.copy(
            transform = t.copy(
                posX = rotatedCenter.x - t.width * 0.5f,
                posY = rotatedCenter.y - t.height * 0.5f,
                rotation = t.rotation + deltaDegrees
            )
        )
    }

    /**
     * Rotation-aware, opposite-anchor-pinned handle resizing for shapes, text, groups, and imported images.
     */
    fun handleResizeHandle(
        doc: StudioDocument,
        handleIndex: Int,
        artX: Float,
        artY: Float,
        multiSelectedIds: Set<String> = emptySet()
    ): StudioDocument {
        val activeBefore = doc.activeLayer ?: return doc
        val oldTransform = activeBefore.transform
        val singleUpdatedDoc = updateActiveLayer(doc) { layer ->
            val t = layer.transform
            val oldCenter = Offset(t.posX + t.width / 2f, t.posY + t.height / 2f)
            val localPt = MatrixMath.rotatePointAround(Offset(artX, artY), oldCenter, -t.rotation)

            var left = t.posX
            var top = t.posY
            var right = t.posX + t.width
            var bottom = t.posY + t.height
            val minSize = 24f
            val startW = t.width.coerceAtLeast(minSize)
            val startH = t.height.coerceAtLeast(minSize)
            val isCornerHandle = (handleIndex == 0 || handleIndex == 2 || handleIndex == 4 || handleIndex == 6)
            val shouldLockCornerAspect = t.lockAspectRatio || (layer.kind == LayerKind.IMAGE && isCornerHandle)

            if (isCornerHandle && shouldLockCornerAspect) {
                val minScale = maxOf(minSize / startW, minSize / startH)
                val maxScale = minOf(10000f / startW, 10000f / startH).coerceAtLeast(minScale)
                when (handleIndex) {
                    0 -> { // Top-Left (anchored at Bottom-Right: right, bottom)
                        val rawW = (right - localPt.x).coerceAtLeast(minSize)
                        val rawH = (bottom - localPt.y).coerceAtLeast(minSize)
                        val scaleX = rawW / startW
                        val scaleY = rawH / startH
                        val scale = (if (kotlin.math.abs(scaleX - 1f) >= kotlin.math.abs(scaleY - 1f)) scaleX else scaleY)
                            .coerceIn(minScale, maxScale)
                        val scaledW = startW * scale
                        val scaledH = startH * scale
                        left = right - scaledW
                        top = bottom - scaledH
                    }
                    2 -> { // Top-Right (anchored at Bottom-Left: left, bottom)
                        val rawW = (localPt.x - left).coerceAtLeast(minSize)
                        val rawH = (bottom - localPt.y).coerceAtLeast(minSize)
                        val scaleX = rawW / startW
                        val scaleY = rawH / startH
                        val scale = (if (kotlin.math.abs(scaleX - 1f) >= kotlin.math.abs(scaleY - 1f)) scaleX else scaleY)
                            .coerceIn(minScale, maxScale)
                        val scaledW = startW * scale
                        val scaledH = startH * scale
                        right = left + scaledW
                        top = bottom - scaledH
                    }
                    4 -> { // Bottom-Right (anchored at Top-Left: left, top)
                        val rawW = (localPt.x - left).coerceAtLeast(minSize)
                        val rawH = (localPt.y - top).coerceAtLeast(minSize)
                        val scaleX = rawW / startW
                        val scaleY = rawH / startH
                        val scale = (if (kotlin.math.abs(scaleX - 1f) >= kotlin.math.abs(scaleY - 1f)) scaleX else scaleY)
                            .coerceIn(minScale, maxScale)
                        val scaledW = startW * scale
                        val scaledH = startH * scale
                        right = left + scaledW
                        bottom = top + scaledH
                    }
                    6 -> { // Bottom-Left (anchored at Top-Right: right, top)
                        val rawW = (right - localPt.x).coerceAtLeast(minSize)
                        val rawH = (localPt.y - top).coerceAtLeast(minSize)
                        val scaleX = rawW / startW
                        val scaleY = rawH / startH
                        val scale = (if (kotlin.math.abs(scaleX - 1f) >= kotlin.math.abs(scaleY - 1f)) scaleX else scaleY)
                            .coerceIn(minScale, maxScale)
                        val scaledW = startW * scale
                        val scaledH = startH * scale
                        left = right - scaledW
                        bottom = top + scaledH
                    }
                }
            } else {
                when (handleIndex) {
                    0 -> {
                        left = localPt.x.coerceAtMost(right - minSize)
                        top = localPt.y.coerceAtMost(bottom - minSize)
                    }
                    1 -> { top = localPt.y.coerceAtMost(bottom - minSize) }
                    2 -> {
                        right = localPt.x.coerceAtLeast(left + minSize)
                        top = localPt.y.coerceAtMost(bottom - minSize)
                    }
                    3 -> { right = localPt.x.coerceAtLeast(left + minSize) }
                    4 -> {
                        right = localPt.x.coerceAtLeast(left + minSize)
                        bottom = localPt.y.coerceAtLeast(top + minSize)
                    }
                    5 -> { bottom = localPt.y.coerceAtLeast(top + minSize) }
                    6 -> {
                        left = localPt.x.coerceAtMost(right - minSize)
                        bottom = localPt.y.coerceAtLeast(top + minSize)
                    }
                    7 -> { left = localPt.x.coerceAtMost(right - minSize) }
                }
            }

            val newW = (right - left).coerceIn(minSize, 10000f)
            val rawNewH = (bottom - top).coerceIn(minSize, 10000f)
            val isPureVerticalShrink = (handleIndex == 1 || handleIndex == 5) && rawNewH < layer.fontSize
            val newH = if (layer.kind == LayerKind.TEXT && !isPureVerticalShrink) {
                val wrappedH = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeWrappedTextHeight(layer, newW)
                maxOf(rawNewH, wrappedH)
            } else {
                rawNewH
            }
            if (newH > rawNewH) {
                bottom = top + newH
            }
            val newLocalCenter = Offset((left + right) / 2f, (top + bottom) / 2f)
            val newWorldCenter = MatrixMath.rotatePointAround(newLocalCenter, oldCenter, t.rotation)

            val resizedLayer = layer.copy(
                transform = t.copy(
                    posX = newWorldCenter.x - newW / 2f,
                    posY = newWorldCenter.y - newH / 2f,
                    width = newW,
                    height = newH
                )
            )
            if (layer.kind == LayerKind.BEZIER && layer.bezierNodes.isNotEmpty()) {
                scaleMemberLayerProportionally(layer, t, resizedLayer.transform)
            } else {
                resizedLayer
            }
        }
        val activeAfter = singleUpdatedDoc.activeLayer ?: return singleUpdatedDoc
        val newTransform = activeAfter.transform
        val isGroup = activeBefore.kind == LayerKind.GROUP
        if (!isGroup && multiSelectedIds.size <= 1) return singleUpdatedDoc

        return updateActiveArtboard(singleUpdatedDoc) { ab ->
            ab.copy(
                layers = ab.layers.map { l ->
                    if (l.id != activeBefore.id &&
                        ((isGroup && l.parentGroupId == activeBefore.id) || (l.id in multiSelectedIds))
                    ) {
                        scaleMemberLayerProportionally(l, oldTransform, newTransform)
                    } else l
                }
            )
        }
    }

    /**
     * Glitch-free, zero-oscillation corner & edge handle resizing from an immutable ACTION_DOWN snapshot.
     * Also proportionally scales all child layers when resizing a `GROUP` or multi-selection.
     */
    fun handleResizeHandleFromSnapshot(
        doc: StudioDocument,
        handleIndex: Int,
        startTransform: TransformState,
        startTouch: Vec2,
        currentTouch: Vec2,
        multiSelectedIds: Set<String> = emptySet()
    ): StudioDocument {
        val activeBefore = doc.activeLayer ?: return doc
        val oldTransform = activeBefore.transform
        val singleUpdatedDoc = updateActiveLayer(doc) { layer ->
            val minSize = 24f
            val startW = startTransform.width.coerceAtLeast(minSize)
            val startH = startTransform.height.coerceAtLeast(minSize)
            val aspect = (startW / startH).coerceAtLeast(0.05f)

            val startLeft = startTransform.posX
            val startTop = startTransform.posY
            val startRight = startLeft + startW
            val startBottom = startTop + startH
            val startCenter = Offset(startLeft + startW / 2f, startTop + startH / 2f)

            val deltaWorld = Offset(currentTouch.x - startTouch.x, currentTouch.y - startTouch.y)
            val localDelta = MatrixMath.rotatePointAround(deltaWorld, Offset.Zero, -startTransform.rotation)

            var left = startLeft
            var top = startTop
            var right = startRight
            var bottom = startBottom

            val isCornerHandle = (handleIndex == 0 || handleIndex == 2 || handleIndex == 4 || handleIndex == 6)
            val shouldLockCornerAspect = startTransform.lockAspectRatio || (layer.kind == LayerKind.IMAGE && isCornerHandle)

            if (isCornerHandle && shouldLockCornerAspect) {
                val diagSq = (startW * startW + startH * startH).coerceAtLeast(1f)
                val minScale = maxOf(minSize / startW, minSize / startH)
                val maxScale = minOf(10000f / startW, 10000f / startH).coerceAtLeast(minScale)

                when (handleIndex) {
                    0 -> { // Top-Left (anchored at Bottom-Right: startRight, startBottom)
                        val rawW = (startW - localDelta.x).coerceAtLeast(minSize)
                        val rawH = (startH - localDelta.y).coerceAtLeast(minSize)
                        val scale = ((rawW * startW + rawH * startH) / diagSq).coerceIn(minScale, maxScale)
                        val scaledW = (startW * scale).coerceAtLeast(minSize)
                        val scaledH = (scaledW / aspect).coerceAtLeast(minSize)
                        left = startRight - scaledW
                        top = startBottom - scaledH
                    }
                    2 -> { // Top-Right (anchored at Bottom-Left: startLeft, startBottom)
                        val rawW = (startW + localDelta.x).coerceAtLeast(minSize)
                        val rawH = (startH - localDelta.y).coerceAtLeast(minSize)
                        val scale = ((rawW * startW + rawH * startH) / diagSq).coerceIn(minScale, maxScale)
                        val scaledW = (startW * scale).coerceAtLeast(minSize)
                        val scaledH = (scaledW / aspect).coerceAtLeast(minSize)
                        right = startLeft + scaledW
                        top = startBottom - scaledH
                    }
                    4 -> { // Bottom-Right (anchored at Top-Left: startLeft, startTop)
                        val rawW = (startW + localDelta.x).coerceAtLeast(minSize)
                        val rawH = (startH + localDelta.y).coerceAtLeast(minSize)
                        val scale = ((rawW * startW + rawH * startH) / diagSq).coerceIn(minScale, maxScale)
                        val scaledW = (startW * scale).coerceAtLeast(minSize)
                        val scaledH = (scaledW / aspect).coerceAtLeast(minSize)
                        right = startLeft + scaledW
                        bottom = startTop + scaledH
                    }
                    6 -> { // Bottom-Left (anchored at Top-Right: startRight, startTop)
                        val rawW = (startW - localDelta.x).coerceAtLeast(minSize)
                        val rawH = (startH + localDelta.y).coerceAtLeast(minSize)
                        val scale = ((rawW * startW + rawH * startH) / diagSq).coerceIn(minScale, maxScale)
                        val scaledW = (startW * scale).coerceAtLeast(minSize)
                        val scaledH = (scaledW / aspect).coerceAtLeast(minSize)
                        left = startRight - scaledW
                        bottom = startTop + scaledH
                    }
                }
            } else {
                when (handleIndex) {
                    0 -> {
                        left = (startLeft + localDelta.x).coerceAtMost(startRight - minSize)
                        top = (startTop + localDelta.y).coerceAtMost(startBottom - minSize)
                    }
                    1 -> {
                        top = (startTop + localDelta.y).coerceAtMost(startBottom - minSize)
                    }
                    2 -> {
                        right = (startRight + localDelta.x).coerceAtLeast(startLeft + minSize)
                        top = (startTop + localDelta.y).coerceAtMost(startBottom - minSize)
                    }
                    3 -> {
                        right = (startRight + localDelta.x).coerceAtLeast(startLeft + minSize)
                    }
                    4 -> {
                        right = (startRight + localDelta.x).coerceAtLeast(startLeft + minSize)
                        bottom = (startBottom + localDelta.y).coerceAtLeast(startTop + minSize)
                    }
                    5 -> {
                        bottom = (startBottom + localDelta.y).coerceAtLeast(startTop + minSize)
                    }
                    6 -> {
                        left = (startLeft + localDelta.x).coerceAtMost(startRight - minSize)
                        bottom = (startBottom + localDelta.y).coerceAtLeast(startTop + minSize)
                    }
                    7 -> {
                        left = (startLeft + localDelta.x).coerceAtMost(startRight - minSize)
                    }
                }
            }

            val newW = (right - left).coerceIn(minSize, 10000f)
            val rawNewH = (bottom - top).coerceIn(minSize, 10000f)
            val isPureVerticalShrink = (handleIndex == 1 || handleIndex == 5) && rawNewH < layer.fontSize
            val newH = if (layer.kind == LayerKind.TEXT && !isPureVerticalShrink) {
                val wrappedH = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeWrappedTextHeight(layer, newW)
                maxOf(rawNewH, wrappedH)
            } else {
                rawNewH
            }
            if (newH > rawNewH) {
                if (handleIndex == 0 || handleIndex == 1 || handleIndex == 2) {
                    top = bottom - newH
                } else {
                    bottom = top + newH
                }
            }

            val newLocalCenter = Offset((left + right) / 2f, (top + bottom) / 2f)
            val newWorldCenter = MatrixMath.rotatePointAround(newLocalCenter, startCenter, startTransform.rotation)

            val resizedLayer = layer.copy(
                transform = layer.transform.copy(
                    posX = newWorldCenter.x - newW / 2f,
                    posY = newWorldCenter.y - newH / 2f,
                    width = newW,
                    height = newH
                )
            )
            if (layer.kind == LayerKind.BEZIER && layer.bezierNodes.isNotEmpty()) {
                scaleMemberLayerProportionally(layer, layer.transform, resizedLayer.transform)
            } else {
                resizedLayer
            }
        }
        val activeAfter = singleUpdatedDoc.activeLayer ?: return singleUpdatedDoc
        val newTransform = activeAfter.transform
        val isGroup = activeBefore.kind == LayerKind.GROUP
        if (!isGroup && multiSelectedIds.size <= 1) return singleUpdatedDoc

        return updateActiveArtboard(singleUpdatedDoc) { ab ->
            ab.copy(
                layers = ab.layers.map { l ->
                    if (l.id != activeBefore.id &&
                        ((isGroup && l.parentGroupId == activeBefore.id) || (l.id in multiSelectedIds))
                    ) {
                        scaleMemberLayerProportionally(l, oldTransform, newTransform)
                    } else l
                }
            )
        }
    }

    /**
     * Alight Motion Mode 1: Fit Canvas (Fit Composition Area — Preserves Aspect Ratio Inside)
     * Scales the layer uniformly so the entire layer fits inside the artboard bounds without cropping,
     * and centers it on the artboard.
     */
    fun fitLayerToCanvas(doc: StudioDocument): StudioDocument {
        val ab = doc.activeArtboard
        val abW = ab.widthPx.toFloat().coerceAtLeast(1f)
        val abH = ab.heightPx.toFloat().coerceAtLeast(1f)
        return updateActiveLayer(doc) { layer ->
            val curW = layer.transform.width.coerceAtLeast(1f)
            val curH = layer.transform.height.coerceAtLeast(1f)
            val scale = minOf(abW / curW, abH / curH)
            val newW = curW * scale
            val newH = curH * scale
            val newX = (abW - newW) / 2f
            val newY = (abH - newH) / 2f
            layer.copy(
                transform = layer.transform.copy(
                    posX = newX,
                    posY = newY,
                    width = newW,
                    height = newH,
                    rotation = 0f,
                    scaleX = 1f,
                    scaleY = 1f
                )
            )
        }
    }

    /**
     * Alight Motion Mode 2: Fill Canvas (Fill Composition Area — Covers Entire Artboard Without Distortion)
     * Scales the layer uniformly so it completely covers the artboard edge-to-edge while preserving aspect ratio,
     * centered on the artboard.
     */
    fun fillLayerToCanvas(doc: StudioDocument): StudioDocument {
        val ab = doc.activeArtboard
        val abW = ab.widthPx.toFloat().coerceAtLeast(1f)
        val abH = ab.heightPx.toFloat().coerceAtLeast(1f)
        return updateActiveLayer(doc) { layer ->
            val curW = layer.transform.width.coerceAtLeast(1f)
            val curH = layer.transform.height.coerceAtLeast(1f)
            val scale = maxOf(abW / curW, abH / curH)
            val newW = curW * scale
            val newH = curH * scale
            val newX = (abW - newW) / 2f
            val newY = (abH - newH) / 2f
            layer.copy(
                transform = layer.transform.copy(
                    posX = newX,
                    posY = newY,
                    width = newW,
                    height = newH,
                    rotation = 0f,
                    scaleX = 1f,
                    scaleY = 1f
                )
            )
        }
    }

    /**
     * Alight Motion Mode 3: Stretch Canvas (Stretch to Composition Area — Edge-to-Edge)
     * Sets the layer's exact dimensions to match the artboard width and height directly at (0, 0).
     */
    fun stretchLayerToCanvas(doc: StudioDocument): StudioDocument {
        val ab = doc.activeArtboard
        val abW = ab.widthPx.toFloat().coerceAtLeast(1f)
        val abH = ab.heightPx.toFloat().coerceAtLeast(1f)
        return updateActiveLayer(doc) { layer ->
            layer.copy(
                transform = com.zenith.studio.domain.geometry.TransformOperationsEngine
                    .stretchFullToCanvas(layer.transform, abW, abH)
                    .copy(rotation = 0f)
            )
        }
    }

    /**
     * Stretches the active layer horizontally edge-to-edge (`posX = 0f`, `width = artboardW`),
     * strictly preserving `posY`, `height`, and `rotation`.
     */
    fun stretchLayerWidthToCanvas(doc: StudioDocument): StudioDocument {
        val abW = doc.activeArtboard.widthPx.toFloat().coerceAtLeast(1f)
        return updateActiveLayer(doc) { layer ->
            layer.copy(
                transform = com.zenith.studio.domain.geometry.TransformOperationsEngine
                    .stretchWidthToCanvas(layer.transform, abW)
            )
        }
    }

    /**
     * Stretches the active layer vertically edge-to-edge (`posY = 0f`, `height = artboardH`),
     * strictly preserving `posX`, `width`, and `rotation`.
     */
    fun stretchLayerHeightToCanvas(doc: StudioDocument): StudioDocument {
        val abH = doc.activeArtboard.heightPx.toFloat().coerceAtLeast(1f)
        return updateActiveLayer(doc) { layer ->
            layer.copy(
                transform = com.zenith.studio.domain.geometry.TransformOperationsEngine
                    .stretchHeightToCanvas(layer.transform, abH)
            )
        }
    }

    fun handlePenTap(
        state: WorkspaceUiState,
        artPt: Vec2
    ): WorkspaceUiState {
        if (state.isBezierNodesLocked) return state
        val doc = state.document
        val active = doc.activeLayer
        val uid = "node_${UUID.randomUUID().toString().take(5)}"

        if (active == null || active.kind != LayerKind.BEZIER) {
            val newLayerId = "bezier_${UUID.randomUUID().toString().take(5)}"
            val firstNode = BezierNode(
                id = uid,
                point = Vec2(60f, 60f),
                controlIn = Vec2(60f, 60f),
                controlOut = Vec2(60f, 60f),
                isSmooth = false,
                nodeType = "CORNER",
                handleMode = "corner"
            )
            val firstContour = com.zenith.studio.data.models.BezierContour(
                id = "${newLayerId}_c1",
                name = "Contour 1",
                closed = false,
                booleanMode = com.zenith.studio.data.models.BezierBooleanMode.UNION,
                nodes = listOf(firstNode)
            )
            val newLayer = LayerModel(
                id = newLayerId,
                name = "Bezier Path ${doc.activeArtboard.layers.size + 1}",
                kind = LayerKind.BEZIER,
                bezierNodes = listOf(firstNode),
                bezierContours = listOf(firstContour),
                activeBezierContourIndex = 0,
                isPathClosed = false,
                isPathFilled = false,
                bezierCurveAmount = 0f,
                transform = TransformState(
                    posX = artPt.x - 60f,
                    posY = artPt.y - 60f,
                    width = 340f,
                    height = 220f
                )
            )
            val nextDoc = updateActiveArtboard(doc) { ab -> ab.copy(layers = ab.layers + newLayer) }.copy(selectedLayerId = newLayerId)
            return state.copy(
                document = nextDoc,
                selectedBezierNodeIndex = 0,
                activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
            )
        }

        val localPt = Vec2(artPt.x - active.transform.posX, artPt.y - active.transform.posY)
        var nextSelectedIdx = state.selectedBezierNodeIndex
        val updatedDoc = updateActiveLayer(doc) { layer ->
            val nodes = layer.bezierNodes.toMutableList()
            when (state.penSubTool) {
                PenSubTool.PEN, PenSubTool.FREEFORM, PenSubTool.ADD_NODE -> {
                    val newNode = BezierNode(
                        id = uid,
                        point = localPt,
                        controlIn = localPt,
                        controlOut = localPt,
                        isSmooth = false,
                        nodeType = "CORNER",
                        handleMode = "corner"
                    )
                    if (state.activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_START && nodes.isNotEmpty()) {
                        nodes.add(0, newNode)
                        nextSelectedIdx = 0
                    } else {
                        nodes.add(newNode)
                        nextSelectedIdx = nodes.lastIndex
                    }
                }
                PenSubTool.REMOVE_NODE -> if (nodes.size > 2) {
                    nodes.removeAt(nodes.lastIndex)
                    nextSelectedIdx = nodes.lastIndex.coerceAtLeast(0)
                }
                PenSubTool.CONVERT -> {
                    val idx = state.selectedBezierNodeIndex.coerceIn(0, (nodes.size - 1).coerceAtLeast(0))
                    if (nodes.isNotEmpty()) nodes[idx] = BezierUtils.toggleNodeSmoothness(nodes[idx])
                }
            }
            BezierUtils.recomputeTightBezierLayerBounds(layer.copy(bezierNodes = nodes))
        }
        return state.copy(document = updatedDoc, selectedBezierNodeIndex = nextSelectedIdx)
    }

    fun buildDefaultGradientStops(count: Int): List<GradientStop> {
        val palette = listOf(0xFFFF3D57, 0xFFFFD600, 0xFF00E676, 0xFF00E5FF, 0xFF7C4DFF, 0xFFFF6D00)
        val n = count.coerceIn(2, 6)
        return (0 until n).map { i ->
            GradientStop(position = i.toFloat() / (n - 1).toFloat(), colorArgb = palette[i % palette.size])
        }
    }

    fun applyFillStyleUpdate(doc: StudioDocument, intent: WorkspaceIntent.UpdateFillStyle): StudioDocument {
        return updateActiveLayer(doc) { layer ->
            val f = layer.fill
            val activeStopIdx = (intent.selectedStopIdx ?: f.selectedStopIndex).coerceIn(0, (f.stops.size - 1).coerceAtLeast(0))
            val nextStops = when {
                intent.reverseStops -> com.zenith.studio.domain.color.PerceptualGradientEngine.reverseStops(f.stops)
                intent.randomizeStops -> com.zenith.studio.domain.color.PerceptualGradientEngine.randomizeStops(f.stops)
                intent.stopCount != null -> buildDefaultGradientStops(intent.stopCount)
                intent.stopColorArgb != null || intent.stopPosition != null || intent.stopOpacity != null -> f.stops.mapIndexed { idx, st ->
                    if (idx == activeStopIdx) {
                        val nextOp = when {
                            intent.stopOpacity != null -> intent.stopOpacity.coerceIn(0f, 1f)
                            intent.stopColorArgb != null -> {
                                val passedA = ((intent.stopColorArgb ushr 24) and 0xFFL).toInt()
                                if (passedA in 0..254) passedA / 255f else st.resolvedAlpha()
                            }
                            else -> st.resolvedAlpha()
                        }
                        val alphaByte = (nextOp * 255f).toInt().coerceIn(0, 255).toLong()
                        val rgb = (intent.stopColorArgb ?: st.colorArgb) and 0x00FFFFFFL
                        st.copy(
                            colorArgb = (alphaByte shl 24) or rgb,
                            opacity = nextOp,
                            position = (intent.stopPosition ?: st.position).coerceIn(0f, 1f)
                        )
                    } else st
                }
                else -> f.stops
            }

            val nextPattern = intent.pattern ?: f.gradientPattern
            var nextStartX = (intent.gradientStartX ?: f.gradientStartX).coerceIn(-10.0f, 10.0f)
            var nextStartY = (intent.gradientStartY ?: f.gradientStartY).coerceIn(-10.0f, 10.0f)
            var nextEndX = (intent.gradientEndX ?: f.gradientEndX).coerceIn(-10.0f, 10.0f)
            var nextEndY = (intent.gradientEndY ?: f.gradientEndY).coerceIn(-10.0f, 10.0f)

            // When switching to RADIAL, SWEEP, or CONCENTRIC (Conic) for the first time, center Handle 1 (Start Pivot) at (0.5, 0.5) if still at default (0.15, 0.15)
            if (intent.pattern != null && intent.pattern != f.gradientPattern &&
                (intent.pattern == com.zenith.studio.data.models.GradientPattern.RADIAL ||
                    intent.pattern == com.zenith.studio.data.models.GradientPattern.SWEEP ||
                    intent.pattern == com.zenith.studio.data.models.GradientPattern.CONCENTRIC ||
                    intent.pattern == com.zenith.studio.data.models.GradientPattern.DIAMOND ||
                    intent.pattern == com.zenith.studio.data.models.GradientPattern.SPIRAL) &&
                kotlin.math.abs(nextStartX - 0.15f) < 0.01f && kotlin.math.abs(nextStartY - 0.15f) < 0.01f
            ) {
                nextStartX = 0.5f
                nextStartY = 0.5f
                nextEndX = 0.85f
                nextEndY = 0.5f
            }

            var nextAngle = intent.angle ?: f.gradientAngle
            var nextSweepStartAngle = intent.sweepStartAngleDeg ?: f.sweepStartAngleDeg

            if (intent.angle != null && intent.gradientStartX == null && intent.gradientEndX == null) {
                val rad = Math.toRadians(intent.angle.toDouble())
                if (nextPattern == com.zenith.studio.data.models.GradientPattern.SWEEP ||
                    nextPattern == com.zenith.studio.data.models.GradientPattern.CONCENTRIC ||
                    nextPattern == com.zenith.studio.data.models.GradientPattern.RADIAL ||
                    nextPattern == com.zenith.studio.data.models.GradientPattern.SPIRAL
                ) {
                    val dist = kotlin.math.hypot(nextEndX - nextStartX, nextEndY - nextStartY).coerceAtLeast(0.25f)
                    nextEndX = (nextStartX + kotlin.math.cos(rad).toFloat() * dist).coerceIn(-10.0f, 10.0f)
                    nextEndY = (nextStartY + kotlin.math.sin(rad).toFloat() * dist).coerceIn(-10.0f, 10.0f)
                } else {
                    val dx = (kotlin.math.cos(rad) * 0.35).toFloat()
                    val dy = (kotlin.math.sin(rad) * 0.35).toFloat()
                    nextStartX = (0.5f - dx).coerceIn(-10.0f, 10.0f)
                    nextStartY = (0.5f - dy).coerceIn(-10.0f, 10.0f)
                    nextEndX = (0.5f + dx).coerceIn(-10.0f, 10.0f)
                    nextEndY = (0.5f + dy).coerceIn(-10.0f, 10.0f)
                }
            } else if (intent.sweepStartAngleDeg != null && intent.gradientStartX == null && intent.gradientEndX == null) {
                val rad = Math.toRadians(intent.sweepStartAngleDeg.toDouble())
                val dist = kotlin.math.hypot(nextEndX - nextStartX, nextEndY - nextStartY).coerceAtLeast(0.25f)
                nextEndX = (nextStartX + kotlin.math.cos(rad).toFloat() * dist).coerceIn(-10.0f, 10.0f)
                nextEndY = (nextStartY + kotlin.math.sin(rad).toFloat() * dist).coerceIn(-10.0f, 10.0f)
                nextAngle = ((intent.sweepStartAngleDeg % 360f) + 360f) % 360f
            } else if (intent.gradientStartX != null || intent.gradientStartY != null || intent.gradientEndX != null || intent.gradientEndY != null) {
                val deg = Math.toDegrees(kotlin.math.atan2((nextEndY - nextStartY).toDouble(), (nextEndX - nextStartX).toDouble())).toFloat()
                nextAngle = ((deg % 360f) + 360f) % 360f
                val signedDeg = if (nextAngle > 180f) nextAngle - 360f else nextAngle
                nextSweepStartAngle = signedDeg.coerceIn(-180f, 180f)
            }

            layer.copy(
                fill = f.copy(
                    mode = intent.mode ?: f.mode,
                    solidColorArgb = intent.solidColorArgb ?: f.solidColorArgb,
                    opacity = (intent.opacity ?: f.opacity).coerceIn(0f, 1f),
                    gradientPattern = nextPattern,
                    gradientAngle = nextAngle,
                    gradientScale = intent.scale ?: f.gradientScale,
                    gradientStartX = nextStartX,
                    gradientStartY = nextStartY,
                    gradientEndX = nextEndX,
                    gradientEndY = nextEndY,
                    radialOuterRadiusRatio = (intent.radialOuterRadiusRatio ?: f.radialOuterRadiusRatio).coerceIn(0.05f, 3.00f),
                    radialInnerCoreRatio = (intent.radialInnerCoreRatio ?: f.radialInnerCoreRatio).coerceIn(0.00f, 0.95f),
                    radialAspectRatio = (intent.radialAspectRatio ?: f.radialAspectRatio).coerceIn(0.20f, 3.00f),
                    sweepStartAngleDeg = nextSweepStartAngle.coerceIn(-180f, 180f),
                    sweepArcSpanDeg = (intent.sweepArcSpanDeg ?: f.sweepArcSpanDeg).coerceIn(15f, 360f),
                    sweepSmoothSeam = intent.sweepSmoothSeam ?: f.sweepSmoothSeam,
                    reflectedRepeatCount = (intent.reflectedRepeatCount ?: f.reflectedRepeatCount).coerceIn(1.0f, 5.0f),
                    stops = nextStops,
                    selectedStopIndex = (intent.selectedStopIdx ?: f.selectedStopIndex).coerceIn(0, (nextStops.size - 1).coerceAtLeast(0)),
                    gradientInterpolationSpace = intent.interpolationSpace ?: f.gradientInterpolationSpace
                )
            )
        }
    }

    fun applyTextPropertiesUpdate(doc: StudioDocument, intent: WorkspaceIntent.UpdateTextProperties): StudioDocument {
        val abLayers = doc.activeArtboard.layers
        return updateActiveLayer(doc) { l ->
            val resolvedPathMode = when {
                intent.textPathMode != null -> intent.textPathMode
                intent.textCurveAngle != null && kotlin.math.abs(intent.textCurveAngle) >= 0.5f &&
                    l.textPathMode == com.zenith.studio.data.models.TextPathMode.NONE ->
                    com.zenith.studio.data.models.TextPathMode.CIRCLE_ARC
                intent.textCurveAngle != null && kotlin.math.abs(intent.textCurveAngle) < 0.5f &&
                    l.textPathMode == com.zenith.studio.data.models.TextPathMode.CIRCLE_ARC ->
                    com.zenith.studio.data.models.TextPathMode.NONE
                else -> l.textPathMode
            }
            val nextCurveAngle = when {
                intent.textCurveAngle != null -> intent.textCurveAngle.coerceIn(-360f, 360f)
                intent.textPathMode == com.zenith.studio.data.models.TextPathMode.NONE -> 0f
                intent.textPathMode == com.zenith.studio.data.models.TextPathMode.CIRCLE_ARC &&
                    kotlin.math.abs(l.textCurveAngle) < 0.5f -> 180f
                else -> l.textCurveAngle
            }
            val updated = l.copy(
                textContent = intent.text ?: l.textContent,
                fontSize = (intent.fontSize ?: l.fontSize).coerceIn(4f, 500f),
                fontStep = intent.fontStep ?: l.fontStep,
                fontFamily = intent.fontFamily ?: l.fontFamily,
                fontAssetId = intent.fontAssetId ?: l.fontAssetId,
                customFontPath = intent.customFontPath ?: l.customFontPath,
                textAlign = intent.textAlign ?: l.textAlign,
                isBold = intent.isBold ?: l.isBold,
                isItalic = intent.isItalic ?: l.isItalic,
                isUnderlined = intent.isUnderlined ?: l.isUnderlined,
                letterSpacing = (intent.letterSpacing ?: l.letterSpacing).coerceIn(-0.50f, 5.00f),
                lineSpacing = (intent.lineSpacing ?: l.lineSpacing).coerceIn(0.50f, 3.50f),
                textCurveAngle = nextCurveAngle,
                textPathMode = resolvedPathMode,
                targetPathLayerId = intent.targetPathLayerId ?: l.targetPathLayerId,
                textPathProgressPct = ((intent.textPathProgressPct ?: l.textPathProgressPct) % 100f + 100f) % 100f,
                textPathRadiusPx = (intent.textPathRadiusPx ?: l.textPathRadiusPx).coerceIn(0f, 2000f),
                textPathEdgeOffsetPx = (intent.textPathEdgeOffsetPx ?: l.textPathEdgeOffsetPx).coerceIn(-300f, 300f),
                textPathAutoFitSpacing = intent.textPathAutoFitSpacing ?: l.textPathAutoFitSpacing,
                textPathFlipSide = intent.textPathFlipSide ?: l.textPathFlipSide,
                textPathShapeKind = intent.textPathShapeKind ?: l.textPathShapeKind,
                glowRadius = intent.glowRadius ?: l.glowRadius,
                glowColorArgb = intent.glowColorArgb ?: l.glowColorArgb
            )
            if (updated.effectiveTextPathMode() != com.zenith.studio.data.models.TextPathMode.NONE) {
                val (reqW, reqH) = com.zenith.studio.domain.rendering.TextPathEngine.withArtboardLayers(abLayers) {
                    com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeCurvedTextBoundingSize(updated)
                }
                val switchedToCustomLayer = (intent.targetPathLayerId != null ||
                    (intent.textPathMode == com.zenith.studio.data.models.TextPathMode.FOLLOW_CUSTOM_LAYER &&
                        l.textPathMode != com.zenith.studio.data.models.TextPathMode.FOLLOW_CUSTOM_LAYER))
                val targetLayerForSnap = if (switchedToCustomLayer &&
                    updated.effectiveTextPathMode() == com.zenith.studio.data.models.TextPathMode.FOLLOW_CUSTOM_LAYER
                ) {
                    val myIdx = abLayers.indexOfFirst { it.id == updated.id }
                    if (updated.targetPathLayerId.isNotBlank()) {
                        abLayers.firstOrNull { it.id == updated.targetPathLayerId }
                    } else {
                        val below = if (myIdx > 0) abLayers.subList(0, myIdx).asReversed() else emptyList()
                        below.firstOrNull { it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER }
                            ?: abLayers.firstOrNull { it.id != updated.id && (it.kind == LayerKind.SHAPE || it.kind == LayerKind.BEZIER) }
                    }
                } else null

                val oldCx = if (targetLayerForSnap != null) {
                    targetLayerForSnap.transform.posX + targetLayerForSnap.transform.width * 0.5f
                } else {
                    updated.transform.posX + updated.transform.width * 0.5f
                }
                val oldCy = if (targetLayerForSnap != null) {
                    targetLayerForSnap.transform.posY + targetLayerForSnap.transform.height * 0.5f
                } else {
                    updated.transform.posY + updated.transform.height * 0.5f
                }
                val nextW = kotlin.math.max(updated.transform.width, reqW)
                val nextH = kotlin.math.max(updated.transform.height, reqH)
                updated.copy(
                    transform = updated.transform.copy(
                        posX = oldCx - nextW * 0.5f,
                        posY = oldCy - nextH * 0.5f,
                        width = nextW,
                        height = nextH
                    )
                )
            } else {
                val requiredHeight = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeWrappedTextHeight(
                    updated,
                    updated.transform.width
                )
                if (requiredHeight > updated.transform.height) {
                    updated.copy(transform = updated.transform.copy(height = requiredHeight))
                } else {
                    updated
                }
            }
        }
    }

    fun applyPerspectiveDrag(doc: StudioDocument, cornerIndex: Int, target: WarpTarget, normOffset: Vec2): StudioDocument {
        val clamped = Vec2(normOffset.x.coerceIn(-3.0f, 3.0f), normOffset.y.coerceIn(-3.0f, 3.0f))
        return if (target == WarpTarget.CANVAS) {
            updateActiveArtboard(doc) { ab -> ab.copy(perspective = ab.perspective.withCornerOffset(cornerIndex, clamped)) }
        } else {
            updateActiveLayer(doc) { l -> l.copy(transform = l.transform.copy(perspective = l.transform.perspective.withCornerOffset(cornerIndex, clamped))) }
        }
    }

    fun applyPerspectiveEdgeMidpointDrag(doc: StudioDocument, edgeIndex: Int, target: WarpTarget, normDelta: Vec2): StudioDocument {
        return if (target == WarpTarget.CANVAS) {
            updateActiveArtboard(doc) { ab -> ab.copy(perspective = ab.perspective.withEdgeMidpointDelta(edgeIndex, normDelta)) }
        } else {
            updateActiveLayer(doc) { l -> l.copy(transform = l.transform.copy(perspective = l.transform.perspective.withEdgeMidpointDelta(edgeIndex, normDelta))) }
        }
    }

    fun applyMeshDrag(doc: StudioDocument, col: Int, row: Int, target: WarpTarget, normOffset: Vec2): StudioDocument {
        val clamped = Vec2(normOffset.x.coerceIn(-2.5f, 2.5f), normOffset.y.coerceIn(-2.5f, 2.5f))
        return if (target == WarpTarget.CANVAS) {
            updateActiveArtboard(doc) { ab -> ab.copy(mesh = ab.mesh.withNodeOffset(col, row, clamped)) }
        } else {
            updateActiveLayer(doc) { l -> l.copy(transform = l.transform.copy(mesh = l.transform.mesh.withNodeOffset(col, row, clamped))) }
        }
    }

    fun applyMeshUniformPan(doc: StudioDocument, target: WarpTarget, normDelta: Vec2): StudioDocument {
        return if (target == WarpTarget.CANVAS) {
            updateActiveArtboard(doc) { ab -> ab.copy(mesh = ab.mesh.withUniformPanDelta(normDelta)) }
        } else {
            updateActiveLayer(doc) { l -> l.copy(transform = l.transform.copy(mesh = l.transform.mesh.withUniformPanDelta(normDelta))) }
        }
    }

    fun applyQuickAlign(doc: StudioDocument, row: Int, col: Int): StudioDocument {
        val ab = doc.activeArtboard
        return updateActiveLayer(doc) { l ->
            l.copy(transform = MatrixMath.alignTransformInArtboard(l.transform, row, col, ab.widthPx, ab.heightPx))
        }
    }

    fun addFxEffect(doc: StudioDocument, item: com.zenith.studio.data.models.FxCatalogItem): StudioDocument {
        val instance = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance(
            typeId = item.typeId,
            title = item.title,
            category = item.category,
            defaultIntensity = item.defaultIntensity
        ).copy(isExpanded = true)
        return updateActiveLayer(doc) { l ->
            val collapsedPrevious = l.fxStack.map { it.copy(isExpanded = false) }
            l.copy(fxStack = collapsedPrevious + instance)
        }
    }

    fun addBorderShadow(doc: StudioDocument): StudioDocument = addShadowItem(doc)

    fun addBorderItem(doc: StudioDocument): StudioDocument {
        return updateActiveLayer(doc) { l ->
            val borderIdx = l.borderShadows.count { it.effectiveKind() == com.zenith.studio.data.models.BorderShadowKind.BORDER } + 1
            val item = BorderShadowItem(
                id = "bs_b_${UUID.randomUUID().toString().take(5)}",
                name = "Border #$borderIdx",
                enabled = true,
                isExpanded = true,
                itemKind = com.zenith.studio.data.models.BorderShadowKind.BORDER,
                dropShadowEnabled = false,
                innerShadowEnabled = false,
                strokeEnabled = true,
                borderType = com.zenith.studio.data.models.BorderStrokeType.OUTSIDE,
                strokePosition = 0,
                strokeWidth = 12f,
                borderCornerRadius = 16f,
                strokeOpacity = 1.0f,
                strokeColorArgb = 0xFF22C55EL
            )
            val collapsedPrev = l.borderShadows.map { it.copy(isExpanded = false) }
            l.copy(borderShadows = collapsedPrev + item)
        }
    }

    fun addStrokeItem(doc: StudioDocument): StudioDocument {
        return updateActiveLayer(doc) { l ->
            val strokeIdx = l.borderShadows.count { it.effectiveKind() == com.zenith.studio.data.models.BorderShadowKind.STROKE } + 1
            val item = BorderShadowItem(
                id = "bs_st_${UUID.randomUUID().toString().take(5)}",
                name = "Stroke #$strokeIdx",
                enabled = true,
                isExpanded = true,
                itemKind = com.zenith.studio.data.models.BorderShadowKind.STROKE,
                dropShadowEnabled = false,
                innerShadowEnabled = false,
                strokeEnabled = true,
                borderType = com.zenith.studio.data.models.BorderStrokeType.CENTER,
                strokePosition = 1,
                strokeWidth = 6f,
                borderCornerRadius = 0f,
                strokeOpacity = 1.0f,
                strokeColorArgb = 0xFF00E5FFL,
                strokeEndColorArgb = 0xFF22C55EL,
                strokeTrimStart = 0f,
                strokeTrimEnd = 1f,
                strokeTrimOffset = 0f,
                strokeCapStyle = 1,
                strokeJoinStyle = 1
            )
            val collapsedPrev = l.borderShadows.map { it.copy(isExpanded = false) }
            l.copy(borderShadows = collapsedPrev + item)
        }
    }

    fun addShadowItem(doc: StudioDocument): StudioDocument {
        return updateActiveLayer(doc) { l ->
            val shadowIdx = l.borderShadows.count { it.effectiveKind() == com.zenith.studio.data.models.BorderShadowKind.SHADOW } + 1
            val item = BorderShadowItem(
                id = "bs_s_${UUID.randomUUID().toString().take(5)}",
                name = "Shadow #$shadowIdx",
                enabled = true,
                isExpanded = true,
                itemKind = com.zenith.studio.data.models.BorderShadowKind.SHADOW,
                shadowType = com.zenith.studio.data.models.ShadowTypeMode.DROP_SHADOW,
                shadowZOrder = com.zenith.studio.data.models.ShadowZOrderMode.BEHIND_BORDER,
                dropShadowEnabled = true,
                innerShadowEnabled = false,
                strokeEnabled = false,
                shadowDistancePx = 10f,
                shadowRadius = 14f,
                shadowAngleDegrees = 45f,
                shadowOffsetX = 7f,
                shadowOffsetY = 7f,
                shadowEdgeHardness = 0f,
                shadowSpread = 0f,
                shadowOpacity = 0.75f,
                shadowColorArgb = 0xFF000000L
            )
            val collapsedPrev = l.borderShadows.map { it.copy(isExpanded = false) }
            l.copy(borderShadows = collapsedPrev + item)
        }
    }

    fun applyRichSpan(doc: StudioDocument, intent: WorkspaceIntent.ApplyRichTextSpan): StudioDocument {
        return updateActiveLayer(doc) { layer ->
            val span = TextSpanStyleItem(
                id = "span_${UUID.randomUUID().toString().take(5)}",
                start = intent.start.coerceAtLeast(0), end = intent.end.coerceAtLeast(intent.start + 1),
                fontSizeSp = intent.fontSize, fontFamily = intent.fontFamily, colorArgb = intent.colorArgb,
                isBold = intent.isBold, glowRadius = intent.glowRadius, rotationZ = intent.rotationZ,
                skewX = intent.skewX, depth3d = intent.depth3d, strokeWidth = intent.strokeWidth
            )
            layer.copy(
                fontSize = intent.fontSize, fontFamily = intent.fontFamily, isBold = intent.isBold,
                glowRadius = intent.glowRadius, fill = layer.fill.copy(solidColorArgb = intent.colorArgb),
                spans = (layer.spans + span).takeLast(16)
            )
        }
    }
}
