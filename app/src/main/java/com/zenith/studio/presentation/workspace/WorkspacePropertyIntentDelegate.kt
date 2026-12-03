package com.zenith.studio.presentation.workspace

import com.zenith.studio.data.models.BezierNode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.Vec2
import com.zenith.studio.domain.geometry.BezierUtils
import com.zenith.studio.domain.geometry.MatrixMath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

object WorkspacePropertyIntentDelegate {

    fun handlePropertyIntent(
        intent: WorkspaceIntent,
        stateFlow: MutableStateFlow<WorkspaceUiState>,
        commitDoc: (StudioDocument, Boolean) -> Unit
    ) {
        val s = stateFlow.value
        val doc = s.document
        when (intent) {
            is WorkspaceIntent.UpdateActiveLayerOpacity -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { it.copy(opacity = intent.opacity.coerceIn(0f, 1f)) }, false
            )
            is WorkspaceIntent.UpdateActiveLayerFillOpacity -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { it.copy(fillOpacity = intent.fillOpacity.coerceIn(0f, 1f)) }, false
            )
            is WorkspaceIntent.UpdateActiveLayerBlendMode -> {
                stateFlow.update {
                    it.copy(blendPickerState = com.zenith.studio.effects.blending.BlendPickerState.Closed)
                }
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { it.copy(blendMode = intent.mode) }, true
                )
            }
            is WorkspaceIntent.PreviewActiveLayerBlendMode -> {
                val active = doc.activeLayer ?: return
                val existingBrowsing = s.blendPickerState as? com.zenith.studio.effects.blending.BlendPickerState.Browsing
                val committed = existingBrowsing?.committedMode ?: active.blendMode
                val cat = com.zenith.studio.effects.blending.BlendModeCatalog.specOf(intent.mode).category
                stateFlow.update {
                    it.copy(
                        blendPickerState = com.zenith.studio.effects.blending.BlendPickerState.Browsing(
                            committedMode = committed,
                            previewMode = intent.mode,
                            activeCategory = cat
                        )
                    )
                }
                // Live preview mutates canvas immediately without polluting the undo stack
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { it.copy(blendMode = intent.mode) }, false
                )
            }
            is WorkspaceIntent.CommitActiveLayerBlendMode -> {
                val browsing = s.blendPickerState as? com.zenith.studio.effects.blending.BlendPickerState.Browsing
                // Restore committed baseline momentarily so commitDoc records a single clean undo delta
                if (browsing != null && browsing.committedMode != doc.activeLayer?.blendMode) {
                    val baselineDoc = WorkspaceReducer.updateActiveLayer(doc) {
                        it.copy(blendMode = browsing.committedMode)
                    }
                    stateFlow.update { it.copy(document = baselineDoc) }
                }
                stateFlow.update {
                    it.copy(blendPickerState = com.zenith.studio.effects.blending.BlendPickerState.Closed)
                }
                val baseDoc = stateFlow.value.document
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(baseDoc) { it.copy(blendMode = intent.mode) }, true
                )
            }
            is WorkspaceIntent.CancelBlendModePreview -> {
                val browsing = s.blendPickerState as? com.zenith.studio.effects.blending.BlendPickerState.Browsing
                stateFlow.update {
                    it.copy(blendPickerState = com.zenith.studio.effects.blending.BlendPickerState.Closed)
                }
                if (browsing != null) {
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(doc) { it.copy(blendMode = browsing.committedMode) }, false
                    )
                }
            }
            is WorkspaceIntent.UpdateActiveGroupCompositingMode -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { it.copy(groupCompositing = intent.mode) }, true
            )
            is WorkspaceIntent.ToggleActiveLayerAlphaLock -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { it.copy(alphaLock = intent.enabled) }, true
            )
            is WorkspaceIntent.ToggleActiveLayerClipMask -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) {
                    val nextMode = if (intent.enabled) {
                        com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT
                    } else {
                        com.zenith.studio.data.models.LayerMaskMode.NONE
                    }
                    it.copy(clipMask = intent.enabled, maskMode = nextMode)
                },
                true
            )
            is WorkspaceIntent.DragActiveLayerBy -> {
                if (s.activeTool == StudioTool.HAND) {
                    stateFlow.update { it.copy(viewport = it.viewport.copy(panX = it.viewport.panX + intent.dx, panY = it.viewport.panY + intent.dy)) }
                    return
                }
                val active = doc.activeLayer
                val multiIds = s.multiSelectedLayerIds
                val nextDoc = if ((active != null && active.kind == LayerKind.GROUP) || multiIds.size > 1) {
                    WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                        ab.copy(
                            layers = ab.layers.map { layer ->
                                val isGroupMember = active != null && (layer.id == active.id || (active.kind == LayerKind.GROUP && layer.parentGroupId == active.id))
                                val isMultiMember = layer.id in multiIds || (layer.parentGroupId != null && layer.parentGroupId in multiIds)
                                if (isGroupMember || isMultiMember) {
                                    layer.copy(
                                        transform = layer.transform.copy(
                                            posX = layer.transform.posX + intent.dx,
                                            posY = layer.transform.posY + intent.dy
                                        )
                                    )
                                } else layer
                            }
                        )
                    }
                } else {
                    val cfg = doc.config
                    val constrainTo3D = cfg.gridEnabled &&
                        cfg.gridDimensionMode == com.zenith.studio.data.models.GridDimensionMode.THREE_D &&
                        cfg.threeDGrid.constrainDragTo3DGrid
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val nextPosX = layer.transform.posX + intent.dx
                        val nextPosY = layer.transform.posY + intent.dy
                        if (constrainTo3D) {
                            com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(layer.id)
                            layer.copy(
                                transform = com.zenith.studio.domain.geometry.PerspectiveCageEngine.projectDraggedLayerOnto3DPlane(
                                    currentTransform = layer.transform,
                                    newPosX = nextPosX,
                                    newPosY = nextPosY,
                                    threeDGrid = cfg.threeDGrid,
                                    abW = doc.activeArtboard.widthPx.toFloat(),
                                    abH = doc.activeArtboard.heightPx.toFloat()
                                )
                            )
                        } else {
                            layer.copy(
                                transform = layer.transform.copy(
                                    posX = nextPosX,
                                    posY = nextPosY
                                )
                            )
                        }
                    }
                }
                commitDoc(nextDoc, false)
            }
            is WorkspaceIntent.ResizeActiveLayerHandle -> commitDoc(
                WorkspaceReducer.handleResizeHandle(doc, intent.handleIndex, intent.artboardX, intent.artboardY, s.multiSelectedLayerIds), false
            )
            is WorkspaceIntent.ResizeActiveLayerFromSnapshot -> commitDoc(
                WorkspaceReducer.handleResizeHandleFromSnapshot(
                    doc = doc,
                    handleIndex = intent.handleIndex,
                    startTransform = intent.startTransform,
                    startTouch = intent.startTouch,
                    currentTouch = intent.currentTouch,
                    multiSelectedIds = s.multiSelectedLayerIds
                ),
                false
            )
            is WorkspaceIntent.UpdateLayerTextAndSpans -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { layer ->
                    val sanitizedSpans = intent.spans
                        .filter { it.end > it.start && it.start < intent.textContent.length }
                        .map { s ->
                            s.copy(
                                start = s.start.coerceIn(0, intent.textContent.length),
                                end = s.end.coerceIn(0, intent.textContent.length)
                            )
                        }
                        .filter { it.end > it.start }
                    val updatedLayer = layer.copy(
                        textContent = intent.textContent,
                        spans = sanitizedSpans
                    )
                    val reqHeight = com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeWrappedTextHeight(
                        updatedLayer,
                        updatedLayer.transform.width
                    )
                    updatedLayer.copy(
                        transform = updatedLayer.transform.copy(
                            height = maxOf(updatedLayer.transform.height, reqHeight)
                        )
                    )
                },
                true
            )
            is WorkspaceIntent.RotateActiveLayerTo -> {
                val active = doc.activeLayer
                val multiIds = s.multiSelectedLayerIds
                if (active != null && (active.kind == LayerKind.GROUP || multiIds.size > 1)) {
                    val deltaDeg = intent.angleDegrees - active.transform.rotation
                    val pivot = androidx.compose.ui.geometry.Offset(
                        active.transform.posX + active.transform.width * 0.5f,
                        active.transform.posY + active.transform.height * 0.5f
                    )
                    val isGroup = active.kind == LayerKind.GROUP
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                            ab.copy(
                                layers = ab.layers.map { l ->
                                    when {
                                        l.id == active.id -> l.copy(transform = l.transform.copy(rotation = intent.angleDegrees))
                                        (isGroup && l.parentGroupId == active.id) || (l.id in multiIds) -> {
                                            WorkspaceReducer.rotateMemberLayerAroundCenter(l, pivot, deltaDeg)
                                        }
                                        else -> l
                                    }
                                }
                            )
                        },
                        false
                    )
                } else {
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(doc) { it.copy(transform = it.transform.copy(rotation = intent.angleDegrees)) }, false
                    )
                }
            }
            is WorkspaceIntent.UpdateTransformFields -> {
                val activeBefore = doc.activeLayer
                val oldT = activeBefore?.transform
                val singleUpdatedDoc = WorkspaceReducer.updateActiveLayer(doc) { layer ->
                    val t = layer.transform
                    val nextW = (intent.width ?: t.width).coerceIn(1f, 10000f)
                    val rawNextH = if (!intent.ignoreAspectLock && t.lockAspectRatio && intent.width != null && intent.height == null && t.width > 1f) {
                        (t.height * (intent.width / t.width)).coerceAtLeast(1f)
                    } else (intent.height ?: t.height).coerceIn(1f, 10000f)
                    val nextH = if (layer.kind == LayerKind.TEXT && intent.width != null && intent.height == null) {
                        maxOf(
                            rawNextH,
                            com.zenith.studio.presentation.workspace.canvas.CanvasLayerPrimitiveDrawer.computeWrappedTextHeight(layer, nextW)
                        )
                    } else rawNextH
                    layer.copy(
                        transform = t.copy(
                            posX = intent.posX ?: t.posX, posY = intent.posY ?: t.posY,
                            width = nextW, height = nextH.coerceIn(1f, 10000f),
                            rotation = intent.rotation ?: t.rotation, scaleX = intent.scaleX ?: t.scaleX, scaleY = intent.scaleY ?: t.scaleY,
                            lockAspectRatio = intent.lockAspect ?: t.lockAspectRatio,
                            skewX = intent.skewX ?: t.skewX, skewY = intent.skewY ?: t.skewY,
                            perspX = intent.perspX ?: t.perspX, perspY = intent.perspY ?: t.perspY,
                            pivotX = intent.pivotX ?: t.pivotX, pivotY = intent.pivotY ?: t.pivotY,
                            splitWarpEnabled = intent.splitWarpEnabled ?: t.splitWarpEnabled,
                            splitYAxis = intent.splitYAxis ?: t.splitYAxis,
                            warpWidth = intent.warpWidth ?: t.warpWidth, warpHeight = intent.warpHeight ?: t.warpHeight
                        )
                    )
                }
                val activeAfter = singleUpdatedDoc.activeLayer
                val multiIds = s.multiSelectedLayerIds
                val isGroup = activeBefore?.kind == LayerKind.GROUP
                val finalDoc = if (activeBefore != null && oldT != null && activeAfter != null && (isGroup || multiIds.size > 1)) {
                    val newT = activeAfter.transform
                    val deltaRot = newT.rotation - oldT.rotation
                    val pivot = androidx.compose.ui.geometry.Offset(newT.posX + newT.width * 0.5f, newT.posY + newT.height * 0.5f)
                    WorkspaceReducer.updateActiveArtboard(singleUpdatedDoc) { ab ->
                        ab.copy(
                            layers = ab.layers.map { l ->
                                if (l.id != activeBefore.id && ((isGroup && l.parentGroupId == activeBefore.id) || (l.id in multiIds))) {
                                    val scaled = WorkspaceReducer.scaleMemberLayerProportionally(l, oldT, newT)
                                    WorkspaceReducer.rotateMemberLayerAroundCenter(scaled, pivot, deltaRot)
                                } else l
                            }
                        )
                    }
                } else singleUpdatedDoc
                commitDoc(finalDoc, false)
            }
            is WorkspaceIntent.FlipActiveLayerHorizontal -> {
                val active = doc.activeLayer
                val multiIds = s.multiSelectedLayerIds
                if (active != null && (active.kind == LayerKind.GROUP || multiIds.size > 1)) {
                    val centerX = active.transform.posX + active.transform.width * 0.5f
                    val isGroup = active.kind == LayerKind.GROUP
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                            ab.copy(
                                layers = ab.layers.map { l ->
                                    when {
                                        l.id == active.id -> l.copy(transform = l.transform.copy(scaleX = l.transform.scaleX * -1f))
                                        (isGroup && l.parentGroupId == active.id) || (l.id in multiIds) -> {
                                            val cx = l.transform.posX + l.transform.width * 0.5f
                                            val mirroredPosX = (2f * centerX - cx) - l.transform.width * 0.5f
                                            l.copy(transform = l.transform.copy(posX = mirroredPosX, scaleX = l.transform.scaleX * -1f))
                                        }
                                        else -> l
                                    }
                                }
                            )
                        },
                        true
                    )
                } else {
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(doc) { it.copy(transform = it.transform.copy(scaleX = it.transform.scaleX * -1f)) }, true
                    )
                }
            }
            is WorkspaceIntent.FlipActiveLayerVertical -> {
                val active = doc.activeLayer
                val multiIds = s.multiSelectedLayerIds
                if (active != null && (active.kind == LayerKind.GROUP || multiIds.size > 1)) {
                    val centerY = active.transform.posY + active.transform.height * 0.5f
                    val isGroup = active.kind == LayerKind.GROUP
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                            ab.copy(
                                layers = ab.layers.map { l ->
                                    when {
                                        l.id == active.id -> l.copy(transform = l.transform.copy(scaleY = l.transform.scaleY * -1f))
                                        (isGroup && l.parentGroupId == active.id) || (l.id in multiIds) -> {
                                            val cy = l.transform.posY + l.transform.height * 0.5f
                                            val mirroredPosY = (2f * centerY - cy) - l.transform.height * 0.5f
                                            l.copy(transform = l.transform.copy(posY = mirroredPosY, scaleY = l.transform.scaleY * -1f))
                                        }
                                        else -> l
                                    }
                                }
                            )
                        },
                        true
                    )
                } else {
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(doc) { it.copy(transform = it.transform.copy(scaleY = it.transform.scaleY * -1f)) }, true
                    )
                }
            }
            is WorkspaceIntent.FitActiveLayerToCanvas -> {
                commitDoc(WorkspaceReducer.fitLayerToCanvas(doc), true)
            }
            is WorkspaceIntent.FillActiveLayerToCanvas -> {
                commitDoc(WorkspaceReducer.fillLayerToCanvas(doc), true)
            }
            is WorkspaceIntent.StretchActiveLayerToCanvas -> {
                commitDoc(WorkspaceReducer.stretchLayerToCanvas(doc), true)
            }
            is WorkspaceIntent.StretchActiveLayerWidth -> {
                commitDoc(WorkspaceReducer.stretchLayerWidthToCanvas(doc), true)
            }
            is WorkspaceIntent.StretchActiveLayerHeight -> {
                commitDoc(WorkspaceReducer.stretchLayerHeightToCanvas(doc), true)
            }
            is WorkspaceIntent.NudgeActiveLayer -> {
                val active = doc.activeLayer
                val multiIds = s.multiSelectedLayerIds
                val nextDoc = if ((active != null && active.kind == LayerKind.GROUP) || multiIds.size > 1) {
                    WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                        ab.copy(
                            layers = ab.layers.map { l ->
                                val isGroupMember = active != null && (l.id == active.id || (active.kind == LayerKind.GROUP && l.parentGroupId == active.id))
                                val isMultiMember = l.id in multiIds || (l.parentGroupId != null && l.parentGroupId in multiIds)
                                if (isGroupMember || isMultiMember) {
                                    l.copy(transform = l.transform.copy(posX = l.transform.posX + intent.dx, posY = l.transform.posY + intent.dy))
                                } else l
                            }
                        )
                    }
                } else {
                    WorkspaceReducer.updateActiveLayer(doc) { it.copy(transform = it.transform.copy(posX = it.transform.posX + intent.dx, posY = it.transform.posY + intent.dy)) }
                }
                commitDoc(nextDoc, true)
            }
            is WorkspaceIntent.QuickAlignActiveLayer -> commitDoc(WorkspaceReducer.applyQuickAlign(doc, intent.row, intent.col), true)
            is WorkspaceIntent.ResetSkewAndPerspective -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) {
                    it.copy(
                        transform = it.transform.copy(
                            rotation = 0f, scaleX = 1f, scaleY = 1f, skewX = 0f, skewY = 0f, perspX = 0f, perspY = 0f,
                            splitWarpEnabled = false, warpWidth = 0f, warpHeight = 0f,
                            perspective = it.transform.perspective.copy(enabled = false, topLeftOffset = Vec2(), topRightOffset = Vec2(), bottomRightOffset = Vec2(), bottomLeftOffset = Vec2()),
                            mesh = it.transform.mesh.copy(enabled = false, nodeOffsets = emptyMap())
                        )
                    )
                }, true
            )
            is WorkspaceIntent.SetPerspectiveTarget -> stateFlow.update { it.copy(perspectiveTarget = intent.target) }
            is WorkspaceIntent.SetPerspectiveRepeatMode -> {
                val activeTarget = s.perspectiveTarget
                val nextDoc = if (activeTarget == com.zenith.studio.data.models.WarpTarget.CANVAS) {
                    WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                        ab.copy(
                            perspective = ab.perspective.copy(
                                enabled = true,
                                repeatMode = intent.mode,
                                repeatX = intent.rx.coerceIn(1, 100),
                                repeatY = intent.ry.coerceIn(1, 100),
                                repeatXFloat = intent.rx.toFloat().coerceIn(0.01f, 100f),
                                repeatYFloat = intent.ry.toFloat().coerceIn(0.01f, 100f),
                                phaseX = intent.phaseX,
                                phaseY = intent.phaseY,
                                smoothInterpolation = intent.smooth
                            )
                        )
                    }
                } else {
                    WorkspaceReducer.updateActiveLayer(doc) {
                        it.copy(
                            transform = it.transform.copy(
                                perspective = it.transform.perspective.copy(
                                    enabled = true,
                                    repeatMode = intent.mode,
                                    repeatX = intent.rx.coerceIn(1, 100),
                                    repeatY = intent.ry.coerceIn(1, 100),
                                    repeatXFloat = intent.rx.toFloat().coerceIn(0.01f, 100f),
                                    repeatYFloat = intent.ry.toFloat().coerceIn(0.01f, 100f),
                                    phaseX = intent.phaseX,
                                    phaseY = intent.phaseY,
                                    smoothInterpolation = intent.smooth
                                )
                            )
                        )
                    }
                }
                commitDoc(nextDoc, false)
            }
            is WorkspaceIntent.UpdatePerspectiveSettings -> {
                intent.target?.let { target -> stateFlow.update { it.copy(perspectiveTarget = target) } }
                val activeTarget = intent.target ?: s.perspectiveTarget
                fun updatePersp(p: com.zenith.studio.data.models.PerspectiveState): com.zenith.studio.data.models.PerspectiveState {
                    val nextRxF = (intent.repeatXFloat ?: p.effectiveRepeatX()).coerceIn(0.01f, 100f)
                    val nextRyF = (intent.repeatYFloat ?: p.effectiveRepeatY()).coerceIn(0.01f, 100f)
                    return p.copy(
                        enabled = true,
                        target = activeTarget,
                        perspectiveProjection = intent.perspectiveProjection ?: p.perspectiveProjection,
                        repeatMode = intent.repeatMode ?: p.repeatMode,
                        repeatX = nextRxF.toInt().coerceIn(1, 100),
                        repeatY = nextRyF.toInt().coerceIn(1, 100),
                        repeatXFloat = nextRxF,
                        repeatYFloat = nextRyF,
                        phaseX = (intent.phaseX ?: p.phaseX).coerceIn(0f, 100f),
                        phaseY = (intent.phaseY ?: p.phaseY).coerceIn(0f, 100f),
                        smoothInterpolation = intent.smoothInterpolation ?: p.smoothInterpolation
                    )
                }
                val nextDoc = if (activeTarget == com.zenith.studio.data.models.WarpTarget.CANVAS) {
                    WorkspaceReducer.updateActiveArtboard(doc) { ab -> ab.copy(perspective = updatePersp(ab.perspective)) }
                } else {
                    WorkspaceReducer.updateActiveLayer(doc) { l -> l.copy(transform = l.transform.copy(perspective = updatePersp(l.transform.perspective))) }
                }
                commitDoc(nextDoc, false)
            }
            is WorkspaceIntent.DragPerspectiveCorner -> commitDoc(WorkspaceReducer.applyPerspectiveDrag(doc, intent.cornerIndex, intent.target, intent.normOffset), false)
            is WorkspaceIntent.DragPerspectiveEdgeMidpoint -> commitDoc(WorkspaceReducer.applyPerspectiveEdgeMidpointDrag(doc, intent.edgeIndex, intent.target, intent.normDelta), false)
            is WorkspaceIntent.ResetPerspectiveCorners -> commitDoc(
                if (intent.target == com.zenith.studio.data.models.WarpTarget.CANVAS) {
                    WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                        ab.copy(perspective = ab.perspective.copy(enabled = false, topLeftOffset = Vec2(), topRightOffset = Vec2(), bottomRightOffset = Vec2(), bottomLeftOffset = Vec2()))
                    }
                } else {
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(transform = l.transform.copy(perspective = l.transform.perspective.copy(enabled = false, topLeftOffset = Vec2(), topRightOffset = Vec2(), bottomRightOffset = Vec2(), bottomLeftOffset = Vec2())))
                    }
                },
                true
            )
            is WorkspaceIntent.SetMeshConfig -> {
                stateFlow.update { it.copy(meshTarget = intent.target) }
                val nextDoc = if (intent.target == com.zenith.studio.data.models.WarpTarget.CANVAS) {
                    WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                        val resampled = ab.mesh.resampleDivisions(intent.cols.coerceIn(1, 16), intent.rows.coerceIn(1, 16))
                        ab.copy(mesh = resampled.copy(enabled = true, target = intent.target, smoothInterpolation = intent.smooth))
                    }
                } else {
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        val resampled = l.transform.mesh.resampleDivisions(intent.cols.coerceIn(1, 16), intent.rows.coerceIn(1, 16))
                        l.copy(transform = l.transform.copy(mesh = resampled.copy(enabled = true, target = intent.target, smoothInterpolation = intent.smooth)))
                    }
                }
                commitDoc(nextDoc, false)
            }
            is WorkspaceIntent.UpdateMeshSettings -> {
                intent.target?.let { target -> stateFlow.update { it.copy(meshTarget = target) } }
                val activeTarget = intent.target ?: s.meshTarget
                fun updateMesh(m: com.zenith.studio.data.models.MeshState): com.zenith.studio.data.models.MeshState {
                    val resampled = if (intent.cols != null || intent.rows != null) {
                        m.resampleDivisions(
                            newCols = (intent.cols ?: m.cols).coerceIn(1, 16),
                            newRows = (intent.rows ?: m.rows).coerceIn(1, 16)
                        )
                    } else {
                        m
                    }
                    return resampled.copy(
                        enabled = true,
                        target = activeTarget,
                        drawOrder = (intent.drawOrder ?: resampled.drawOrder).coerceIn(1, 8),
                        smoothness = (intent.smoothness ?: resampled.smoothness).coerceIn(0f, 400f),
                        repeatEnabled = intent.repeatEnabled ?: resampled.repeatEnabled,
                        repeatX = (intent.repeatX ?: resampled.repeatX).coerceIn(1f, 20f),
                        repeatY = (intent.repeatY ?: resampled.repeatY).coerceIn(1f, 20f),
                        phaseX = (intent.phaseX ?: resampled.phaseX).coerceIn(0f, 100f),
                        phaseY = (intent.phaseY ?: resampled.phaseY).coerceIn(0f, 100f),
                        smoothInterpolation = intent.smoothInterpolation ?: resampled.smoothInterpolation
                    )
                }
                val nextDoc = if (activeTarget == com.zenith.studio.data.models.WarpTarget.CANVAS) {
                    WorkspaceReducer.updateActiveArtboard(doc) { ab -> ab.copy(mesh = updateMesh(ab.mesh)) }
                } else {
                    WorkspaceReducer.updateActiveLayer(doc) { l -> l.copy(transform = l.transform.copy(mesh = updateMesh(l.transform.mesh))) }
                }
                commitDoc(nextDoc, false)
            }
            is WorkspaceIntent.DragMeshNode -> commitDoc(WorkspaceReducer.applyMeshDrag(doc, intent.col, intent.row, intent.target, intent.normOffset), false)
            is WorkspaceIntent.PanMeshUniformly -> commitDoc(WorkspaceReducer.applyMeshUniformPan(doc, intent.target, intent.normDelta), false)
            is WorkspaceIntent.ResetMeshNodes -> commitDoc(
                if (intent.target == com.zenith.studio.data.models.WarpTarget.CANVAS) {
                    WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                        ab.copy(mesh = ab.mesh.copy(enabled = false, nodeOffsets = emptyMap()))
                    }
                } else {
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(transform = l.transform.copy(mesh = l.transform.mesh.copy(enabled = false, nodeOffsets = emptyMap())))
                    }
                },
                true
            )
            is WorkspaceIntent.SelectPenSubTool -> stateFlow.update { it.copy(penSubTool = intent.subTool) }
            is WorkspaceIntent.SelectBezierNodeIndex -> {
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = intent.index,
                        activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                    )
                }
                val active = doc.activeLayer
                if (active != null && active.kind == com.zenith.studio.data.models.LayerKind.BEZIER && intent.index in active.bezierNodes.indices) {
                    val (amt, ang) = BezierUtils.computeCurveAmountAndAngleFromNode(active.bezierNodes, intent.index, true)
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(doc) { l ->
                            l.copy(bezierCurveAmount = amt, bezierCurveAngle = ang)
                        },
                        false
                    )
                }
            }
            is WorkspaceIntent.SelectBezierSubTarget -> {
                val active = doc.activeLayer
                val isBezier = active?.kind == com.zenith.studio.data.models.LayerKind.BEZIER
                val nodes = if (isBezier) active?.bezierNodes.orEmpty() else emptyList()
                val clampedIdx = if (nodes.isNotEmpty()) intent.index.coerceIn(0, nodes.lastIndex) else 0
                val ab = doc.activeArtboard
                val nextCrosshair = when (intent.subTarget) {
                    com.zenith.studio.data.models.BezierSubTarget.ADD_START -> {
                        if (isBezier && active != null && nodes.isNotEmpty()) {
                            val first = nodes.first().point
                            Vec2(active.transform.posX + first.x - 32f, active.transform.posY + first.y)
                        } else if (isBezier && active != null) {
                            Vec2(active.transform.posX + active.transform.width * 0.5f, active.transform.posY + active.transform.height * 0.5f)
                        } else {
                            s.bezierTouchpadCrosshairPt ?: Vec2(ab.widthPx * 0.5f, ab.heightPx * 0.5f)
                        }
                    }
                    com.zenith.studio.data.models.BezierSubTarget.ADD_END -> {
                        if (isBezier && active != null && nodes.isNotEmpty()) {
                            val last = nodes.last().point
                            Vec2(active.transform.posX + last.x + 32f, active.transform.posY + last.y)
                        } else if (isBezier && active != null) {
                            Vec2(active.transform.posX + active.transform.width * 0.5f, active.transform.posY + active.transform.height * 0.5f)
                        } else {
                            s.bezierTouchpadCrosshairPt ?: Vec2(ab.widthPx * 0.5f, ab.heightPx * 0.5f)
                        }
                    }
                    else -> s.bezierTouchpadCrosshairPt
                }
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = clampedIdx,
                        activeBezierSubTarget = intent.subTarget,
                        bezierTouchpadCrosshairPt = nextCrosshair
                    )
                }
                if (active != null && active.kind == com.zenith.studio.data.models.LayerKind.BEZIER && clampedIdx in nodes.indices) {
                    val useOut = intent.subTarget != com.zenith.studio.data.models.BezierSubTarget.HANDLE_IN
                    val (amt, ang) = BezierUtils.computeCurveAmountAndAngleFromNode(nodes, clampedIdx, useOut)
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(doc) { l ->
                            l.copy(bezierCurveAmount = amt, bezierCurveAngle = ang)
                        },
                        false
                    )
                }
            }
            is WorkspaceIntent.TouchpadMoveBezierDelta -> {
                if (s.isBezierNodesLocked) return
                val active = doc.activeLayer
                val isBezier = active != null && active.kind == com.zenith.studio.data.models.LayerKind.BEZIER
                val ab = doc.activeArtboard

                if (!isBezier ||
                    active.bezierNodes.isEmpty() ||
                    s.activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_START ||
                    s.activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_END
                ) {
                    val basePt = s.bezierTouchpadCrosshairPt ?: run {
                        if (isBezier && active != null) {
                            val nodes = active.bezierNodes
                            if (nodes.isNotEmpty()) {
                                val ref = if (s.activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_START) nodes.first().point else nodes.last().point
                                Vec2(active.transform.posX + ref.x, active.transform.posY + ref.y)
                            } else {
                                Vec2(active.transform.posX + active.transform.width * 0.5f, active.transform.posY + active.transform.height * 0.5f)
                            }
                        } else {
                            Vec2(ab.widthPx * 0.5f, ab.heightPx * 0.5f)
                        }
                    }
                    stateFlow.update {
                        it.copy(
                            activeBezierSubTarget = if (!isBezier || active?.bezierNodes.isNullOrEmpty()) {
                                com.zenith.studio.data.models.BezierSubTarget.ADD_END
                            } else {
                                it.activeBezierSubTarget
                            },
                            bezierTouchpadCrosshairPt = Vec2(
                                basePt.x + intent.dxArtboard,
                                basePt.y + intent.dyArtboard
                            )
                        )
                    }
                    return
                }

                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val list = layer.bezierNodes.toMutableList()
                        if (list.isEmpty()) return@updateActiveLayer layer
                        val idx = s.selectedBezierNodeIndex.coerceIn(0, list.lastIndex)
                        val n = list[idx]
                        if (n.isContourBreakSentinel()) return@updateActiveLayer layer
                        val mode = n.effectiveHandleMode()

                        if (s.activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.SEGMENT && list.size >= 2) {
                            val nextIdx = (idx + 1) % list.size
                            val nStart = list[idx]
                            val nEnd = list[nextIdx]
                            if (!nStart.isContourBreakSentinel() && !nEnd.isContourBreakSentinel()) {
                                val delta = Vec2(intent.dxArtboard, intent.dyArtboard)
                                val chordX = nEnd.point.x - nStart.point.x
                                val chordY = nEnd.point.y - nStart.point.y
                                val startOutZero = kotlin.math.hypot(nStart.controlOut.x - nStart.point.x, nStart.controlOut.y - nStart.point.y) <= 0.5f
                                val endInZero = kotlin.math.hypot(nEnd.controlIn.x - nEnd.point.x, nEnd.controlIn.y - nEnd.point.y) <= 0.5f
                                val baseOut = if (startOutZero) {
                                    Vec2(nStart.point.x + chordX * 0.33f, nStart.point.y + chordY * 0.33f)
                                } else {
                                    nStart.controlOut
                                }
                                val baseIn = if (endInZero) {
                                    Vec2(nEnd.point.x - chordX * 0.33f, nEnd.point.y - chordY * 0.33f)
                                } else {
                                    nEnd.controlIn
                                }
                                list[idx] = nStart.copy(
                                    controlOut = baseOut + delta,
                                    isSmooth = true,
                                    nodeType = "UNLINKED",
                                    handleMode = "unlinked"
                                )
                                list[nextIdx] = nEnd.copy(
                                    controlIn = baseIn + delta,
                                    isSmooth = true,
                                    nodeType = "UNLINKED",
                                    handleMode = "unlinked"
                                )
                            }
                        } else {
                            list[idx] = when (s.activeBezierSubTarget) {
                                com.zenith.studio.data.models.BezierSubTarget.HANDLE_IN -> {
                                    val nextIn = Vec2(n.controlIn.x + intent.dxArtboard, n.controlIn.y + intent.dyArtboard)
                                    if (mode == "smooth") {
                                        val dx = nextIn.x - n.point.x
                                        val dy = nextIn.y - n.point.y
                                        n.copy(
                                            controlIn = nextIn,
                                            controlOut = Vec2(n.point.x - dx, n.point.y - dy),
                                            isSmooth = true,
                                            nodeType = "SMOOTH",
                                            handleMode = "smooth"
                                        )
                                    } else {
                                        n.copy(
                                            controlIn = nextIn,
                                            isSmooth = true,
                                            nodeType = "UNLINKED",
                                            handleMode = "unlinked"
                                        )
                                    }
                                }
                                com.zenith.studio.data.models.BezierSubTarget.HANDLE_OUT -> {
                                    val nextOut = Vec2(n.controlOut.x + intent.dxArtboard, n.controlOut.y + intent.dyArtboard)
                                    if (mode == "smooth") {
                                        val dx = nextOut.x - n.point.x
                                        val dy = nextOut.y - n.point.y
                                        n.copy(
                                            controlOut = nextOut,
                                            controlIn = Vec2(n.point.x - dx, n.point.y - dy),
                                            isSmooth = true,
                                            nodeType = "SMOOTH",
                                            handleMode = "smooth"
                                        )
                                    } else {
                                        n.copy(
                                            controlOut = nextOut,
                                            isSmooth = true,
                                            nodeType = "UNLINKED",
                                            handleMode = "unlinked"
                                        )
                                    }
                                }
                                else -> {
                                    val delta = Vec2(intent.dxArtboard, intent.dyArtboard)
                                    n.copy(
                                        point = n.point + delta,
                                        controlIn = n.controlIn + delta,
                                        controlOut = n.controlOut + delta
                                    )
                                }
                            }
                        }
                        val (amt, ang) = BezierUtils.computeCurveAmountAndAngleFromNode(
                            nodes = list,
                            nodeIndex = idx,
                            draggedControlOut = s.activeBezierSubTarget != com.zenith.studio.data.models.BezierSubTarget.HANDLE_IN
                        )
                        val updated = layer.copy(
                            bezierNodes = list,
                            bezierCurveAmount = amt,
                            bezierCurveAngle = ang
                        )
                        if (layer.bezierContours.isNotEmpty()) {
                            updated.copy(bezierContours = updated.effectiveContours())
                        } else {
                            updated
                        }
                    },
                    false
                )
            }
            is WorkspaceIntent.TouchpadTapPlaceBezierPoint -> {
                if (s.isBezierNodesLocked) return
                val active = doc.activeLayer
                val isBezier = active != null && active.kind == com.zenith.studio.data.models.LayerKind.BEZIER
                val ab = doc.activeArtboard
                val uid = "node_${java.util.UUID.randomUUID().toString().take(5)}"

                // If no active Bezier layer exists yet (blank canvas or non-bezier layer selected),
                // create a new BEZIER layer and place Point #1 at the crosshair!
                if (!isBezier || active == null) {
                    val targetArtPt = s.bezierTouchpadCrosshairPt ?: Vec2(ab.widthPx * 0.5f, ab.heightPx * 0.5f)
                    val layerId = "bez_${java.util.UUID.randomUUID().toString().take(6)}"
                    val localPt = Vec2(100f, 100f)
                    val firstNode = com.zenith.studio.data.models.BezierNode(
                        id = uid,
                        point = localPt,
                        controlIn = localPt,
                        controlOut = localPt,
                        isSmooth = false,
                        nodeType = "CORNER",
                        handleMode = "corner"
                    )
                    val newLayer = com.zenith.studio.data.models.LayerModel(
                        id = layerId,
                        name = "Bezier Path ${ab.layers.count { it.kind == com.zenith.studio.data.models.LayerKind.BEZIER } + 1}",
                        kind = com.zenith.studio.data.models.LayerKind.BEZIER,
                        transform = com.zenith.studio.data.models.TransformState(
                            posX = targetArtPt.x - 100f,
                            posY = targetArtPt.y - 100f,
                            width = 200f,
                            height = 200f
                        ),
                        fill = active?.fill ?: com.zenith.studio.data.models.FillStyle(
                            mode = com.zenith.studio.data.models.FillMode.SOLID,
                            solidColorArgb = with(androidx.compose.ui.graphics.Color) {
                                com.example.ui.theme.StudioThemeManager.currentPalette.primaryAccent.let { c ->
                                    val a = (c.alpha * 255f + 0.5f).toLong().coerceIn(0L, 255L)
                                    val r = (c.red * 255f + 0.5f).toLong().coerceIn(0L, 255L)
                                    val g = (c.green * 255f + 0.5f).toLong().coerceIn(0L, 255L)
                                    val b = (c.blue * 255f + 0.5f).toLong().coerceIn(0L, 255L)
                                    (a shl 24) or (r shl 16) or (g shl 8) or b
                                }
                            }
                        ),
                        strokeThickness = 4f,
                        isPathClosed = true,
                        isPathFilled = true,
                        bezierNodes = listOf(firstNode),
                        bezierContours = listOf(
                            com.zenith.studio.data.models.BezierContour(
                                id = "${layerId}_c1",
                                name = "Contour 1",
                                closed = true,
                                booleanMode = com.zenith.studio.data.models.BezierBooleanMode.UNION,
                                nodes = listOf(firstNode)
                            )
                        )
                    )
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(doc) { a -> a.copy(layers = a.layers + newLayer) }
                            .copy(selectedLayerId = layerId),
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            selectedBezierNodeIndex = 0,
                            activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ADD_END,
                            bezierTouchpadCrosshairPt = Vec2(targetArtPt.x + 36f, targetArtPt.y)
                        )
                    }
                    return
                }

                if (s.activeBezierSubTarget != com.zenith.studio.data.models.BezierSubTarget.ADD_START &&
                    s.activeBezierSubTarget != com.zenith.studio.data.models.BezierSubTarget.ADD_END &&
                    active.bezierNodes.isNotEmpty()
                ) {
                    return
                }
                val targetArtPt = s.bezierTouchpadCrosshairPt ?: Vec2(
                    active.transform.posX + active.transform.width * 0.5f,
                    active.transform.posY + active.transform.height * 0.5f
                )
                var placedIdx = 0
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val localPt = Vec2(targetArtPt.x - layer.transform.posX, targetArtPt.y - layer.transform.posY)
                        val nodes = layer.bezierNodes.toMutableList()
                        val newNode = com.zenith.studio.data.models.BezierNode(
                            id = uid,
                            point = localPt,
                            controlIn = localPt,
                            controlOut = localPt,
                            isSmooth = false,
                            nodeType = "CORNER",
                            handleMode = "corner"
                        )
                        if (s.activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_START && nodes.isNotEmpty()) {
                            nodes.add(0, newNode)
                            placedIdx = 0
                        } else {
                            nodes.add(newNode)
                            placedIdx = nodes.lastIndex
                        }
                        val withNewNode = layer.copy(bezierNodes = nodes)
                        BezierUtils.recomputeTightBezierLayerBounds(
                            if (withNewNode.bezierContours.isNotEmpty()) {
                                withNewNode.copy(bezierContours = withNewNode.effectiveContours())
                            } else {
                                withNewNode
                            }
                        )
                    },
                    true
                )
                val stepOffset = if (s.activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_START) -28f else 28f
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = placedIdx,
                        activeBezierSubTarget = if (it.activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.ADD_START) {
                            com.zenith.studio.data.models.BezierSubTarget.ADD_START
                        } else {
                            com.zenith.studio.data.models.BezierSubTarget.ADD_END
                        },
                        bezierTouchpadCrosshairPt = Vec2(targetArtPt.x + stepOffset, targetArtPt.y)
                    )
                }
            }
            is WorkspaceIntent.CycleActiveBezierNodeHandleMode -> {
                if (s.isBezierNodesLocked) return
                var nextSubTarget = s.activeBezierSubTarget
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val list = layer.bezierNodes.toMutableList()
                        if (list.isEmpty()) return@updateActiveLayer layer
                        val idx = s.selectedBezierNodeIndex.coerceIn(0, list.lastIndex)
                        val node = list[idx]
                        if (node.isContourBreakSentinel()) return@updateActiveLayer layer

                        val currentMode = node.effectiveHandleMode()
                        val nextMode = when (currentMode) {
                            "corner" -> "unlinked"
                            "unlinked" -> "smooth"
                            else -> "corner"
                        }
                        list[idx] = when (nextMode) {
                            "corner" -> {
                                nextSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                                node.copy(
                                    controlIn = node.point,
                                    controlOut = node.point,
                                    isSmooth = false,
                                    nodeType = "CORNER",
                                    handleMode = "corner"
                                )
                            }
                            "unlinked" -> {
                                val hasIn = kotlin.math.hypot(node.controlIn.x - node.point.x, node.controlIn.y - node.point.y) > 1f
                                val hasOut = kotlin.math.hypot(node.controlOut.x - node.point.x, node.controlOut.y - node.point.y) > 1f
                                val prevPt = if (idx > 0) list[idx - 1].point else if (layer.isPathClosed && list.size > 1) list.last().point else Vec2(node.point.x - 48f, node.point.y)
                                val nextPt = if (idx < list.lastIndex) list[idx + 1].point else if (layer.isPathClosed && list.size > 1) list.first().point else Vec2(node.point.x + 48f, node.point.y)
                                val defaultIn = Vec2(
                                    node.point.x + (prevPt.x - node.point.x) * 0.33f,
                                    node.point.y + (prevPt.y - node.point.y) * 0.33f
                                )
                                val defaultOut = Vec2(
                                    node.point.x + (nextPt.x - node.point.x) * 0.33f,
                                    node.point.y + (nextPt.y - node.point.y) * 0.33f
                                )
                                node.copy(
                                    controlIn = if (hasIn) node.controlIn else defaultIn,
                                    controlOut = if (hasOut) node.controlOut else defaultOut,
                                    isSmooth = true,
                                    nodeType = "UNLINKED",
                                    handleMode = "unlinked"
                                )
                            }
                            else -> {
                                val dxOut = node.controlOut.x - node.point.x
                                val dyOut = node.controlOut.y - node.point.y
                                val lenOut = kotlin.math.hypot(dxOut, dyOut)
                                val effDx = if (lenOut > 2f) dxOut else 42f
                                val effDy = if (lenOut > 2f) dyOut else 0f
                                node.copy(
                                    controlIn = Vec2(node.point.x - effDx, node.point.y - effDy),
                                    controlOut = Vec2(node.point.x + effDx, node.point.y + effDy),
                                    isSmooth = true,
                                    nodeType = "SMOOTH",
                                    handleMode = "smooth"
                                )
                            }
                        }
                        val (amt, ang) = BezierUtils.computeCurveAmountAndAngleFromNode(list, idx, true)
                        val updated = layer.copy(
                            bezierNodes = list,
                            bezierHandlesLinked = nextMode == "smooth",
                            bezierCurveAmount = amt,
                            bezierCurveAngle = ang
                        )
                        BezierUtils.recomputeTightBezierLayerBounds(
                            if (updated.bezierContours.isNotEmpty()) {
                                updated.copy(bezierContours = updated.effectiveContours())
                            } else {
                                updated
                            }
                        )
                    },
                    true
                )
                stateFlow.update { it.copy(activeBezierSubTarget = nextSubTarget) }
            }
            is WorkspaceIntent.InsertBezierPointOnActiveSegment -> {
                if (s.isBezierNodesLocked) return
                var newSelectedIdx = s.selectedBezierNodeIndex
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val list = layer.bezierNodes.toMutableList()
                        val uid = "node_${java.util.UUID.randomUUID().toString().take(5)}"
                        if (list.isEmpty()) {
                            val pt = Vec2(layer.transform.width * 0.5f, layer.transform.height * 0.5f)
                            list.add(
                                com.zenith.studio.data.models.BezierNode(
                                    id = uid,
                                    point = pt,
                                    controlIn = pt,
                                    controlOut = pt,
                                    isSmooth = false,
                                    nodeType = "CORNER",
                                    handleMode = "corner"
                                )
                            )
                            newSelectedIdx = 0
                        } else if (list.size == 1) {
                            val first = list[0].point
                            val pt = Vec2(first.x + 48f, first.y)
                            list.add(
                                com.zenith.studio.data.models.BezierNode(
                                    id = uid,
                                    point = pt,
                                    controlIn = pt,
                                    controlOut = pt,
                                    isSmooth = false,
                                    nodeType = "CORNER",
                                    handleMode = "corner"
                                )
                            )
                            newSelectedIdx = 1
                        } else {
                            val curIdx = s.selectedBezierNodeIndex.coerceIn(0, list.lastIndex)
                            val nextIdx = (curIdx + 1) % list.size
                            val n0 = list[curIdx]
                            val n1 = list[nextIdx]
                            val p0 = n0.point
                            val c1 = n0.controlOut
                            val c2 = n1.controlIn
                            val p3 = n1.point
                            val isStraightSeg = kotlin.math.hypot(c1.x - p0.x, c1.y - p0.y) <= 0.5f &&
                                kotlin.math.hypot(c2.x - p3.x, c2.y - p3.y) <= 0.5f
                            val insertAt = (curIdx + 1).coerceAtMost(list.size)
                            if (isStraightSeg) {
                                val mid = Vec2((p0.x + p3.x) * 0.5f, (p0.y + p3.y) * 0.5f)
                                list.add(
                                    insertAt,
                                    com.zenith.studio.data.models.BezierNode(
                                        id = uid,
                                        point = mid,
                                        controlIn = mid,
                                        controlOut = mid,
                                        isSmooth = false,
                                        nodeType = "CORNER",
                                        handleMode = "corner"
                                    )
                                )
                            } else {
                                // De Casteljau subdivision at t = 0.5 to preserve exact cubic curve geometry
                                val q0 = Vec2((p0.x + c1.x) * 0.5f, (p0.y + c1.y) * 0.5f)
                                val q1 = Vec2((c1.x + c2.x) * 0.5f, (c1.y + c2.y) * 0.5f)
                                val q2 = Vec2((c2.x + p3.x) * 0.5f, (c2.y + p3.y) * 0.5f)
                                val r0 = Vec2((q0.x + q1.x) * 0.5f, (q0.y + q1.y) * 0.5f)
                                val r1 = Vec2((q1.x + q2.x) * 0.5f, (q1.y + q2.y) * 0.5f)
                                val midPt = Vec2((r0.x + r1.x) * 0.5f, (r0.y + r1.y) * 0.5f)
                                list[curIdx] = n0.copy(controlOut = q0)
                                list[nextIdx] = n1.copy(controlIn = q2)
                                list.add(
                                    insertAt,
                                    com.zenith.studio.data.models.BezierNode(
                                        id = uid,
                                        point = midPt,
                                        controlIn = r0,
                                        controlOut = r1,
                                        isSmooth = true,
                                        nodeType = "SMOOTH",
                                        handleMode = "smooth"
                                    )
                                )
                            }
                            newSelectedIdx = insertAt
                        }
                        val updated = layer.copy(bezierNodes = list)
                        BezierUtils.recomputeTightBezierLayerBounds(
                            if (updated.bezierContours.isNotEmpty()) {
                                updated.copy(bezierContours = updated.effectiveContours())
                            } else {
                                updated
                            }
                        )
                    },
                    true
                )
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = newSelectedIdx,
                        activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                    )
                }
            }
            is WorkspaceIntent.DeleteActiveBezierPoint -> {
                if (s.isBezierNodesLocked) return
                var nextIdx = s.selectedBezierNodeIndex
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val list = layer.bezierNodes.toMutableList()
                        if (list.size > 1) {
                            val remIdx = s.selectedBezierNodeIndex.coerceIn(0, list.lastIndex)
                            list.removeAt(remIdx)
                            nextIdx = remIdx.coerceAtMost(list.lastIndex)
                        }
                        val updated = layer.copy(bezierNodes = list)
                        BezierUtils.recomputeTightBezierLayerBounds(
                            if (updated.bezierContours.isNotEmpty()) {
                                updated.copy(bezierContours = updated.effectiveContours())
                            } else {
                                updated
                            }
                        )
                    },
                    true
                )
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = nextIdx,
                        activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                    )
                }
            }
            is WorkspaceIntent.SetBezierDirectCanvasDrag -> {
                stateFlow.update { it.copy(bezierDirectCanvasDragEnabled = intent.enabled) }
            }
            is WorkspaceIntent.SetBezierContoursPopoverOpen -> {
                stateFlow.update { it.copy(isBezierContoursPopoverOpen = intent.open) }
            }
            is WorkspaceIntent.SelectBezierContour -> {
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val contours = layer.effectiveContours()
                        layer.withContours(contours, intent.contourIndex)
                    },
                    false
                )
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = 0,
                        activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                    )
                }
            }
            is WorkspaceIntent.AddBezierContour -> {
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val currentContours = layer.effectiveContours().toMutableList()
                        val newIdx = currentContours.size + 1
                        val w = layer.transform.width.coerceAtLeast(80f)
                        val h = layer.transform.height.coerceAtLeast(80f)
                        val left = w * 0.28f
                        val right = w * 0.72f
                        val top = h * 0.28f
                        val bottom = h * 0.72f
                        val prefix = "c${newIdx}_${java.util.UUID.randomUUID().toString().take(4)}"
                        val cutoutNodes = listOf(
                            com.zenith.studio.data.models.BezierNode(
                                id = "${prefix}_0",
                                point = Vec2(left, top),
                                controlIn = Vec2(left, top),
                                controlOut = Vec2(left, top),
                                isSmooth = false,
                                nodeType = "CORNER",
                                handleMode = "corner"
                            ),
                            com.zenith.studio.data.models.BezierNode(
                                id = "${prefix}_1",
                                point = Vec2(right, top),
                                controlIn = Vec2(right, top),
                                controlOut = Vec2(right, top),
                                isSmooth = false,
                                nodeType = "CORNER",
                                handleMode = "corner"
                            ),
                            com.zenith.studio.data.models.BezierNode(
                                id = "${prefix}_2",
                                point = Vec2(right, bottom),
                                controlIn = Vec2(right, bottom),
                                controlOut = Vec2(right, bottom),
                                isSmooth = false,
                                nodeType = "CORNER",
                                handleMode = "corner"
                            ),
                            com.zenith.studio.data.models.BezierNode(
                                id = "${prefix}_3",
                                point = Vec2(left, bottom),
                                controlIn = Vec2(left, bottom),
                                controlOut = Vec2(left, bottom),
                                isSmooth = false,
                                nodeType = "CORNER",
                                handleMode = "corner"
                            )
                        )
                        val newContour = com.zenith.studio.data.models.BezierContour(
                            id = "${layer.id}_c$newIdx",
                            name = "Contour $newIdx",
                            closed = true,
                            booleanMode = intent.booleanMode,
                            nodes = cutoutNodes
                        )
                        currentContours.add(newContour)
                        layer.withContours(currentContours, currentContours.lastIndex)
                    },
                    true
                )
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = 0,
                        activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                    )
                }
            }
            is WorkspaceIntent.DuplicateActiveBezierContour -> {
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val contours = layer.effectiveContours().toMutableList()
                        if (contours.isEmpty()) return@updateActiveLayer layer
                        val activeIdx = layer.activeBezierContourIndex.coerceIn(0, contours.lastIndex)
                        val src = contours[activeIdx]
                        val newIdx = contours.size + 1
                        val dupNodes = src.nodes.mapIndexed { idx, n ->
                            n.copy(
                                id = "c${newIdx}_n$idx",
                                point = Vec2(n.point.x + 18f, n.point.y + 18f),
                                controlIn = Vec2(n.controlIn.x + 18f, n.controlIn.y + 18f),
                                controlOut = Vec2(n.controlOut.x + 18f, n.controlOut.y + 18f)
                            )
                        }
                        contours.add(
                            src.copy(
                                id = "${layer.id}_c$newIdx",
                                name = "Contour $newIdx",
                                nodes = dupNodes
                            )
                        )
                        BezierUtils.recomputeTightBezierLayerBounds(
                            layer.withContours(contours, contours.lastIndex)
                        )
                    },
                    true
                )
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = 0,
                        activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                    )
                }
            }
            is WorkspaceIntent.DeleteActiveBezierContour -> {
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val contours = layer.effectiveContours().toMutableList()
                        if (contours.size <= 1) {
                            return@updateActiveLayer layer.copy(
                                bezierNodes = emptyList(),
                                bezierContours = emptyList(),
                                activeBezierContourIndex = 0
                            )
                        }
                        val activeIdx = layer.activeBezierContourIndex.coerceIn(0, contours.lastIndex)
                        contours.removeAt(activeIdx)
                        val reindexed = contours.mapIndexed { i, c ->
                            c.copy(name = "Contour ${i + 1}")
                        }
                        val nextIdx = (activeIdx - 1).coerceAtLeast(0)
                        BezierUtils.recomputeTightBezierLayerBounds(
                            layer.withContours(reindexed, nextIdx)
                        )
                    },
                    true
                )
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = 0,
                        activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                    )
                }
            }
            is WorkspaceIntent.SetActiveBezierContourBooleanMode -> {
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val contours = layer.effectiveContours().toMutableList()
                        if (contours.isEmpty()) return@updateActiveLayer layer
                        val activeIdx = layer.activeBezierContourIndex.coerceIn(0, contours.lastIndex)
                        contours[activeIdx] = contours[activeIdx].copy(booleanMode = intent.booleanMode)
                        layer.withContours(contours, activeIdx)
                    },
                    true
                )
            }
            is WorkspaceIntent.StraightenAllBezierNodes -> {
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        fun straightenList(nodes: List<com.zenith.studio.data.models.BezierNode>) = nodes.map { n ->
                            if (n.isContourBreakSentinel()) n
                            else n.copy(
                                controlIn = n.point,
                                controlOut = n.point,
                                isSmooth = false,
                                nodeType = "CORNER",
                                handleMode = "corner"
                            )
                        }
                        val nextNodes = straightenList(layer.bezierNodes)
                        val nextContours = if (layer.bezierContours.isNotEmpty()) {
                            layer.effectiveContours().map { c -> c.copy(nodes = straightenList(c.nodes)) }
                        } else {
                            emptyList()
                        }
                        BezierUtils.recomputeTightBezierLayerBounds(
                            layer.copy(
                                bezierNodes = nextNodes,
                                bezierContours = nextContours,
                                bezierCurveAmount = 0f,
                                bezierCurveAngle = 0f
                            )
                        )
                    },
                    true
                )
                stateFlow.update {
                    it.copy(
                        activeBezierSubTarget = com.zenith.studio.data.models.BezierSubTarget.ANCHOR,
                        statusBannerMessage = "Converted all contour nodes to sharp corners (0% curvature)"
                    )
                }
            }
            is WorkspaceIntent.CanvasTapInPenMode -> stateFlow.update { WorkspaceReducer.handlePenTap(it, intent.artboardPt) }
            is WorkspaceIntent.DragBezierNodeOrHandle -> {
                stateFlow.update {
                    it.copy(
                        selectedBezierNodeIndex = intent.nodeIndex,
                        activeBezierSubTarget = when {
                            intent.isControlIn -> com.zenith.studio.data.models.BezierSubTarget.HANDLE_IN
                            intent.isControlOut -> com.zenith.studio.data.models.BezierSubTarget.HANDLE_OUT
                            else -> com.zenith.studio.data.models.BezierSubTarget.ANCHOR
                        }
                    )
                }
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val localPt = Vec2(intent.artboardPt.x - layer.transform.posX, intent.artboardPt.y - layer.transform.posY)
                        val list = layer.bezierNodes.toMutableList()
                        var nextAmount = layer.bezierCurveAmount
                        var nextAngle = layer.bezierCurveAngle
                        if (intent.nodeIndex in list.indices) {
                            val n = list[intent.nodeIndex]
                            val effectiveLinked = layer.bezierHandlesLinked && n.effectiveHandleMode() != "unlinked"
                            list[intent.nodeIndex] = when {
                                intent.isControlOut -> {
                                    val dx = localPt.x - n.point.x; val dy = localPt.y - n.point.y
                                    if (effectiveLinked) {
                                        n.copy(
                                            controlOut = localPt,
                                            controlIn = Vec2(n.point.x - dx, n.point.y - dy),
                                            isSmooth = true,
                                            nodeType = "SMOOTH",
                                            handleMode = "smooth"
                                        )
                                    } else {
                                        n.copy(
                                            controlOut = localPt,
                                            isSmooth = true,
                                            nodeType = "UNLINKED",
                                            handleMode = "unlinked"
                                        )
                                    }
                                }
                                intent.isControlIn -> {
                                    val dx = localPt.x - n.point.x; val dy = localPt.y - n.point.y
                                    if (effectiveLinked) {
                                        n.copy(
                                            controlIn = localPt,
                                            controlOut = Vec2(n.point.x - dx, n.point.y - dy),
                                            isSmooth = true,
                                            nodeType = "SMOOTH",
                                            handleMode = "smooth"
                                        )
                                    } else {
                                        n.copy(
                                            controlIn = localPt,
                                            isSmooth = true,
                                            nodeType = "UNLINKED",
                                            handleMode = "unlinked"
                                        )
                                    }
                                }
                                else -> {
                                    val delta = localPt - n.point
                                    n.copy(point = localPt, controlIn = n.controlIn + delta, controlOut = n.controlOut + delta)
                                }
                            }
                            if (intent.isControlOut || intent.isControlIn) {
                                val (amt, ang) = BezierUtils.computeCurveAmountAndAngleFromNode(
                                    nodes = list,
                                    nodeIndex = intent.nodeIndex,
                                    draggedControlOut = intent.isControlOut
                                )
                                nextAmount = amt
                                nextAngle = ang
                            }
                        }
                        val updated = layer.copy(
                            bezierNodes = list,
                            bezierCurveAmount = nextAmount,
                            bezierCurveAngle = nextAngle
                        )
                        if (updated.bezierContours.isNotEmpty()) {
                            updated.copy(bezierContours = updated.effectiveContours())
                        } else {
                            updated
                        }
                    }, false
                )
            }
            is WorkspaceIntent.SetSelectedBezierNodeHandleMode -> {
                val modeUpper = intent.handleMode.uppercase()
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val list = layer.bezierNodes.toMutableList()
                        val idx = s.selectedBezierNodeIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
                        if (idx in list.indices && !list[idx].isContourBreakSentinel()) {
                            val node = list[idx]
                            list[idx] = when (modeUpper) {
                                "CORNER" -> node.copy(
                                    controlIn = node.point,
                                    controlOut = node.point,
                                    isSmooth = false,
                                    nodeType = "CORNER",
                                    handleMode = "corner"
                                )
                                "UNLINKED" -> {
                                    val hasHandles = kotlin.math.hypot(node.controlOut.x - node.point.x, node.controlOut.y - node.point.y) > 1f ||
                                        kotlin.math.hypot(node.controlIn.x - node.point.x, node.controlIn.y - node.point.y) > 1f
                                    node.copy(
                                        controlIn = if (hasHandles) node.controlIn else Vec2(node.point.x - 42f, node.point.y - 18f),
                                        controlOut = if (hasHandles) node.controlOut else Vec2(node.point.x + 42f, node.point.y - 18f),
                                        isSmooth = true,
                                        nodeType = "UNLINKED",
                                        handleMode = "unlinked"
                                    )
                                }
                                else -> {
                                    val dx = node.controlOut.x - node.point.x
                                    val dy = node.controlOut.y - node.point.y
                                    val len = kotlin.math.hypot(dx, dy)
                                    val effDx = if (len > 2f) dx else 45f
                                    val effDy = if (len > 2f) dy else 0f
                                    node.copy(
                                        controlIn = Vec2(node.point.x - effDx, node.point.y - effDy),
                                        controlOut = Vec2(node.point.x + effDx, node.point.y + effDy),
                                        isSmooth = true,
                                        nodeType = "SMOOTH",
                                        handleMode = "smooth"
                                    )
                                }
                            }
                        }
                        val updated = layer.copy(
                            bezierNodes = list,
                            bezierHandlesLinked = modeUpper != "UNLINKED",
                            bezierCurveAmount = if (modeUpper == "CORNER") 0f else layer.bezierCurveAmount
                        )
                        if (updated.bezierContours.isNotEmpty()) {
                            updated.copy(bezierContours = updated.effectiveContours())
                        } else {
                            updated
                        }
                    },
                    true
                )
            }
            is WorkspaceIntent.StraightenSelectedBezierSegment -> {
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        val list = layer.bezierNodes.toMutableList()
                        val realIndices = list.indices.filter { !list[it].isContourBreakSentinel() }
                        if (realIndices.size >= 2) {
                            val selIdx = s.selectedBezierNodeIndex.coerceIn(0, list.lastIndex)
                            val posInReal = realIndices.indexOf(selIdx).takeIf { it >= 0 } ?: 0
                            val curIdx = realIndices[posInReal]
                            val nextIdx = realIndices[(posInReal + 1) % realIndices.size]
                            val curNode = list[curIdx]
                            val nextNode = list[nextIdx]
                            list[curIdx] = curNode.copy(
                                controlOut = curNode.point,
                                handleMode = if (kotlin.math.hypot(curNode.controlIn.x - curNode.point.x, curNode.controlIn.y - curNode.point.y) <= 1f) "corner" else "unlinked",
                                isSmooth = kotlin.math.hypot(curNode.controlIn.x - curNode.point.x, curNode.controlIn.y - curNode.point.y) > 1f
                            )
                            list[nextIdx] = nextNode.copy(
                                controlIn = nextNode.point,
                                handleMode = if (kotlin.math.hypot(nextNode.controlOut.x - nextNode.point.x, nextNode.controlOut.y - nextNode.point.y) <= 1f) "corner" else "unlinked",
                                isSmooth = kotlin.math.hypot(nextNode.controlOut.x - nextNode.point.x, nextNode.controlOut.y - nextNode.point.y) > 1f
                            )
                        }
                        val updated = layer.copy(bezierNodes = list)
                        BezierUtils.recomputeTightBezierLayerBounds(
                            if (updated.bezierContours.isNotEmpty()) {
                                updated.copy(bezierContours = updated.effectiveContours())
                            } else {
                                updated
                            }
                        )
                    },
                    true
                )
                stateFlow.update { it.copy(statusBannerMessage = "Straightened active Bezier segment") }
            }
            is WorkspaceIntent.UpdateShapeTexture -> {
                val active = doc.activeLayer ?: return
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(active.id)
                active.parentGroupId?.let { com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(it) }
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        val st = l.shapeTexture
                        l.copy(
                            shapeTexture = st.copy(
                                enabled = intent.enabled ?: st.enabled,
                                assetUri = intent.assetUri ?: st.assetUri,
                                maintainRatio = intent.maintainRatio ?: st.maintainRatio,
                                scalePct = (intent.scalePct ?: st.scalePct).coerceIn(10f, 300f),
                                offsetXPct = (intent.offsetXPct ?: st.offsetXPct).coerceIn(-100f, 100f),
                                offsetYPct = (intent.offsetYPct ?: st.offsetYPct).coerceIn(-100f, 100f),
                                opacityPct = (intent.opacityPct ?: st.opacityPct).coerceIn(0f, 100f)
                            )
                        )
                    },
                    false
                )
            }
            is WorkspaceIntent.RequestPickShapeTexture -> {
                val targetId = intent.layerId ?: doc.selectedLayerId
                stateFlow.update {
                    it.copy(pickingShapeTextureForLayerId = targetId)
                }
            }
            is WorkspaceIntent.RemoveShapeTexture -> {
                val active = doc.activeLayer ?: return
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(active.id)
                active.parentGroupId?.let { com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(it) }
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            shapeTexture = l.shapeTexture.copy(
                                enabled = false,
                                assetUri = ""
                            )
                        )
                    },
                    true
                )
                stateFlow.update { it.copy(statusBannerMessage = "Removed texture fill from '${active.name}'") }
            }
            is WorkspaceIntent.SetLayerMaskMode -> {
                val targetId = intent.layerId ?: doc.selectedLayerId ?: return
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.clearAllCaches()
                val targetMaskBelow = com.zenith.studio.domain.rendering.PopOutMaskEngine.findTargetMaskLayerBelow(
                    layers = doc.activeArtboard.layers,
                    activeLayerId = targetId
                )
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                        ab.copy(
                            layers = ab.layers.map { l ->
                                if (l.id == targetId) {
                                    l.copy(
                                        maskMode = intent.maskMode,
                                        clipMask = intent.maskMode == com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT,
                                        selectiveMask = if (intent.maskMode == com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT) {
                                            l.selectiveMask.copy(
                                                targetMaskLayerId = targetMaskBelow?.id ?: l.selectiveMask.targetMaskLayerId,
                                                revision = l.selectiveMask.revision + 1
                                            )
                                        } else l.selectiveMask
                                    )
                                } else l
                            }
                        )
                    },
                    true
                )
                val isPopOut = intent.maskMode == com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT
                val label = when (intent.maskMode) {
                    com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT -> "Clip inside layer below"
                    com.zenith.studio.data.models.LayerMaskMode.SUBTRACT_CUTOUT -> "Exclude / punch-out from layer below"
                    com.zenith.studio.data.models.LayerMaskMode.REVERSE_CLIP -> "Reverse clip inside layer"
                    com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT -> "Pop-Out Mask (4-Side Clip)"
                    com.zenith.studio.data.models.LayerMaskMode.NONE -> "Unmasked (normal)"
                }
                com.zenith.studio.domain.rendering.SelectiveMaskEngine.invalidateLayer(targetId)
                stateFlow.update {
                    it.copy(
                        isSelectiveMaskWindowOpen = if (isPopOut) true else if (intent.maskMode == com.zenith.studio.data.models.LayerMaskMode.NONE) false else it.isSelectiveMaskWindowOpen,
                        statusBannerMessage = "Mask mode: $label"
                    )
                }
            }
            is WorkspaceIntent.SetSelectiveMaskWindowOpen -> {
                stateFlow.update { it.copy(isSelectiveMaskWindowOpen = intent.open) }
            }
            is WorkspaceIntent.ToggleSelectiveMaskEdge -> {
                val active = doc.activeLayer ?: return
                val below = com.zenith.studio.domain.rendering.PopOutMaskEngine.findTargetMaskLayerBelow(
                    layers = doc.activeArtboard.layers,
                    activeLayerId = active.id
                )
                com.zenith.studio.domain.rendering.SelectiveMaskEngine.invalidateLayer(active.id)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        val nextEdges = l.selectiveMask.toPopOutMaskEdges().toggled(intent.edge)
                        l.copy(
                            maskMode = com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT,
                            selectiveMask = l.selectiveMask.withEdges(nextEdges).copy(
                                targetMaskLayerId = below?.id ?: l.selectiveMask.targetMaskLayerId
                            )
                        )
                    },
                    true
                )
            }
            is WorkspaceIntent.ApplyPopOutMaskEdges -> {
                val active = doc.activeLayer ?: return
                val below = com.zenith.studio.domain.rendering.PopOutMaskEngine.findTargetMaskLayerBelow(
                    layers = doc.activeArtboard.layers,
                    activeLayerId = active.id
                )
                com.zenith.studio.domain.rendering.SelectiveMaskEngine.invalidateLayer(active.id)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            maskMode = com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT,
                            selectiveMask = l.selectiveMask.withEdges(intent.edges).copy(
                                targetMaskLayerId = below?.id ?: l.selectiveMask.targetMaskLayerId
                            )
                        )
                    },
                    true
                )
            }
            is WorkspaceIntent.SetSelectiveMaskClipAll -> {
                val active = doc.activeLayer ?: return
                val below = com.zenith.studio.domain.rendering.PopOutMaskEngine.findTargetMaskLayerBelow(
                    layers = doc.activeArtboard.layers,
                    activeLayerId = active.id
                )
                val targetEdges = if (intent.clipAll) {
                    com.zenith.studio.data.models.PopOutMaskEdges.ALL_FOUR
                } else {
                    com.zenith.studio.data.models.PopOutMaskEdges.NONE
                }
                com.zenith.studio.domain.rendering.SelectiveMaskEngine.invalidateLayer(active.id)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            maskMode = com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT,
                            selectiveMask = l.selectiveMask.withEdges(targetEdges).copy(
                                targetMaskLayerId = below?.id ?: l.selectiveMask.targetMaskLayerId
                            )
                        )
                    },
                    true
                )
            }
            is WorkspaceIntent.ResetSelectiveMask -> {
                val active = doc.activeLayer ?: return
                com.zenith.studio.domain.rendering.SelectiveMaskEngine.invalidateLayer(active.id)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            maskMode = com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT,
                            selectiveMask = l.selectiveMask.withEdges(com.zenith.studio.data.models.PopOutMaskEdges.NONE)
                                .copy(defaultFeatherPx = 0f, edgeOffsetPx = 0f)
                        )
                    },
                    true
                )
                stateFlow.update { it.copy(statusBannerMessage = "Cleared Pop-Out Mask edges on '${active.name}'") }
            }
            is WorkspaceIntent.UpdatePopOutMaskParams -> {
                val active = doc.activeLayer ?: return
                com.zenith.studio.domain.rendering.SelectiveMaskEngine.invalidateLayer(active.id)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        val sm = l.selectiveMask
                        l.copy(
                            maskMode = com.zenith.studio.data.models.LayerMaskMode.SELECTIVE_POP_OUT,
                            selectiveMask = sm.copy(
                                defaultFeatherPx = intent.featherPx?.coerceIn(0f, 32f) ?: sm.defaultFeatherPx,
                                edgeOffsetPx = intent.edgeOffsetPx?.coerceIn(-40f, 40f) ?: sm.edgeOffsetPx,
                                revision = sm.revision + 1
                            )
                        )
                    },
                    intent.commitUndo
                )
            }
            is WorkspaceIntent.ApplyMultiSelectMaskGroup -> {
                val ids = s.multiSelectedLayerIds
                val ab = doc.activeArtboard
                val selectedLayersInOrder = ab.layers.filter { it.id in ids }
                if (selectedLayersInOrder.size < 2) return
                // The bottom-most selected layer in the stack acts as the base silhouette,
                // and the upper selected layer(s) receive the requested maskMode!
                val baseLayerId = selectedLayersInOrder.first().id
                val upperIds = selectedLayersInOrder.drop(1).map { it.id }.toSet()
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.clearAllCaches()
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(doc) { a ->
                        a.copy(
                            layers = a.layers.map { l ->
                                when (l.id) {
                                    baseLayerId -> l.copy(
                                        maskMode = com.zenith.studio.data.models.LayerMaskMode.NONE,
                                        clipMask = false
                                    )
                                    in upperIds -> l.copy(
                                        maskMode = intent.maskMode,
                                        clipMask = intent.maskMode == com.zenith.studio.data.models.LayerMaskMode.CLIP_INTERSECT
                                    )
                                    else -> l
                                }
                            }
                        )
                    },
                    true
                )
                val actionLabel = if (intent.maskMode == com.zenith.studio.data.models.LayerMaskMode.EXCLUDE_SUBTRACT) {
                    "Applied Exclude / Subtract Mask to ${upperIds.size} upper layer(s)"
                } else {
                    "Clipped ${upperIds.size} upper layer(s) inside '${selectedLayersInOrder.first().name}'"
                }
                stateFlow.update {
                    it.copy(
                        multiSelectedLayerIds = emptySet(),
                        statusBannerMessage = actionLabel
                    )
                }
            }
            is WorkspaceIntent.UpdateBezierCurvature -> {
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { layer ->
                        if (intent.simplifyAll || intent.simplifyPart) {
                            val simplified = BezierUtils.simplifyBezierNodes(layer.bezierNodes, intent.simplifyPart, s.selectedBezierNodeIndex)
                            return@updateActiveLayer BezierUtils.recomputeTightBezierLayerBounds(
                                layer.copy(bezierNodes = simplified)
                            )
                        }
                        val nextAmount = intent.curveAmount ?: layer.bezierCurveAmount
                        val nextAngle = intent.curveAngle ?: layer.bezierCurveAngle
                        val nextLinked = intent.handlesLinked ?: layer.bezierHandlesLinked
                        val nextVisible = intent.handlesVisible ?: layer.bezierHandlesVisible
                        val list = layer.bezierNodes.toMutableList()
                        val idx = s.selectedBezierNodeIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
                        if (list.isNotEmpty()) {
                            val node = list[idx]
                            val smooth = intent.isSmooth ?: node.isSmooth
                            if (!smooth) {
                                list[idx] = node.copy(isSmooth = false, controlIn = node.point, controlOut = node.point, nodeType = "CORNER")
                            } else {
                                val realIndices = list.indices.filter { !list[it].isContourBreakSentinel() }
                                val posInReal = realIndices.indexOf(idx).coerceAtLeast(0)
                                val refChord = if (realIndices.size >= 2) {
                                    val prevN = list[realIndices[(posInReal - 1 + realIndices.size) % realIndices.size]]
                                    val nextN = list[realIndices[(posInReal + 1) % realIndices.size]]
                                    val c1 = kotlin.math.hypot(node.point.x - prevN.point.x, node.point.y - prevN.point.y)
                                    val c2 = kotlin.math.hypot(nextN.point.x - node.point.x, nextN.point.y - node.point.y)
                                    ((c1 + c2) * 0.5f).coerceAtLeast(64f)
                                } else {
                                    116f
                                }
                                val dist = (refChord * 0.55f) * nextAmount.coerceIn(0f, 2.5f)
                                val rad = Math.toRadians(nextAngle.toDouble())
                                val dx = (cos(rad) * dist).toFloat()
                                val dy = (sin(rad) * dist).toFloat()
                                list[idx] = if (nextLinked) {
                                    node.copy(
                                        isSmooth = true,
                                        nodeType = "SMOOTH",
                                        handleMode = "smooth",
                                        controlIn = Vec2(node.point.x - dx, node.point.y - dy),
                                        controlOut = Vec2(node.point.x + dx, node.point.y + dy)
                                    )
                                } else if (s.activeBezierSubTarget == com.zenith.studio.data.models.BezierSubTarget.HANDLE_IN) {
                                    node.copy(
                                        isSmooth = true,
                                        nodeType = "UNLINKED",
                                        handleMode = "unlinked",
                                        controlIn = Vec2(node.point.x + dx, node.point.y + dy)
                                    )
                                } else {
                                    node.copy(
                                        isSmooth = true,
                                        nodeType = "UNLINKED",
                                        handleMode = "unlinked",
                                        controlOut = Vec2(node.point.x + dx, node.point.y + dy)
                                    )
                                }
                            }
                        }
                        val updatedLayer = layer.copy(
                            bezierNodes = list,
                            bezierCurveAmount = nextAmount,
                            bezierCurveAngle = nextAngle,
                            bezierHandlesLinked = nextLinked,
                            bezierHandlesVisible = nextVisible
                        )
                        BezierUtils.recomputeTightBezierLayerBounds(
                            if (updatedLayer.bezierContours.isNotEmpty()) {
                                updatedLayer.copy(bezierContours = updatedLayer.effectiveContours())
                            } else {
                                updatedLayer
                            }
                        )
                    },
                    intent.simplifyAll || intent.simplifyPart || intent.isSmooth != null
                )
            }
            is WorkspaceIntent.ToggleBezierPathClosed -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { l ->
                    val updated = l.copy(isPathClosed = intent.closed)
                    if (updated.bezierContours.isNotEmpty()) {
                        updated.copy(bezierContours = updated.effectiveContours())
                    } else {
                        updated
                    }
                },
                true
            )
            is WorkspaceIntent.ToggleBezierPathFilled -> commitDoc(WorkspaceReducer.updateActiveLayer(doc) { it.copy(isPathFilled = intent.filled) }, true)
            is WorkspaceIntent.SetBezierNodesLocked -> stateFlow.update { it.copy(isBezierNodesLocked = intent.locked) }
            is WorkspaceIntent.ToggleBezierNodesLocked -> stateFlow.update { it.copy(isBezierNodesLocked = !it.isBezierNodesLocked) }
            is WorkspaceIntent.ClearBezierPath -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { l ->
                    val updated = l.copy(bezierNodes = emptyList())
                    if (updated.bezierContours.isNotEmpty()) {
                        updated.copy(bezierContours = updated.effectiveContours())
                    } else {
                        updated
                    }
                },
                true
            )
            is WorkspaceIntent.UpdateBrushSettings -> {
                stateFlow.update {
                    it.copy(
                        activeBrushPresetId = intent.presetId ?: it.activeBrushPresetId,
                        activeBrushSize = intent.size?.coerceIn(1f, 1000f) ?: it.activeBrushSize,
                        activeBrushHardness = intent.hardness?.coerceIn(0f, 1f) ?: it.activeBrushHardness,
                        activeBrushOpacity = intent.opacity?.coerceIn(0.01f, 1f) ?: it.activeBrushOpacity,
                        activeBrushFlow = intent.flow?.coerceIn(0.01f, 1f) ?: it.activeBrushFlow,
                        activeBrushSpacing = intent.spacing?.coerceIn(0.05f, 0.50f) ?: it.activeBrushSpacing,
                        activeBrushStabilizer = intent.stabilizer?.coerceIn(0, 10) ?: it.activeBrushStabilizer,
                        activeBrushSmoothness = intent.smoothness ?: it.activeBrushSmoothness,
                        activeBrushSmoothing = intent.smoothing ?: it.activeBrushSmoothing
                    )
                }
                commitDoc(WorkspaceReducer.updateActiveLayer(doc) { l -> l.copy(brushPresetId = intent.presetId ?: l.brushPresetId, brushStrokeWidth = intent.size ?: l.brushStrokeWidth, brushHardness = intent.hardness ?: l.brushHardness, brushSmoothing = intent.smoothing ?: l.brushSmoothing) }, false)
            }
            is WorkspaceIntent.UpdateShapeParameters -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { l ->
                    val nextMap = l.resolvedShapeParams().toMutableMap()
                    intent.cornerRadius?.let { nextMap["cornerRadius"] = it }
                    intent.polygonEdges?.let {
                        if (nextMap.containsKey("sides")) nextMap["sides"] = it.toFloat()
                        if (nextMap.containsKey("points")) nextMap["points"] = it.toFloat()
                        if (nextMap.containsKey("teeth")) nextMap["teeth"] = it.toFloat()
                    }
                    intent.innerRatio?.let {
                        if (nextMap.containsKey("innerRadius")) nextMap["innerRadius"] = (it * 100f).coerceIn(10f, 90f)
                    }
                    l.copy(
                        shapeParams = nextMap,
                        cornerRadius = intent.cornerRadius ?: l.cornerRadius,
                        polygonEdges = (intent.polygonEdges ?: l.polygonEdges).coerceIn(3, 36),
                        starInnerRadiusRatio = (intent.innerRatio ?: l.starInnerRadiusRatio).coerceIn(0.05f, 0.95f),
                        strokeThickness = (intent.strokeThickness ?: l.strokeThickness).coerceIn(0f, 100f)
                    )
                }, false
            )
            is WorkspaceIntent.UpdateShapeParamValue -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { l ->
                    val nextMap = l.resolvedShapeParams().toMutableMap()
                    val prevLinked = (nextMap["cornersLinked"] ?: 1f) >= 0.5f
                    nextMap[intent.key] = intent.value
                    // Keep unlinked per-corner styles strictly synchronized with global cornerStyle so
                    // Round / Chamfer / Scoop work identically whether corners are linked or unlinked!
                    if (intent.key == "cornerStyle") {
                        nextMap["tlStyle"] = intent.value
                        nextMap["trStyle"] = intent.value
                        nextMap["brStyle"] = intent.value
                        nextMap["blStyle"] = intent.value
                    } else if (intent.key == "cornersLinked" && prevLinked && intent.value < 0.5f) {
                        val linkedR = nextMap["cornerRadius"] ?: l.cornerRadius
                        val linkedStyle = nextMap["cornerStyle"] ?: 0f
                        nextMap["tlRadius"] = linkedR
                        nextMap["trRadius"] = linkedR
                        nextMap["brRadius"] = linkedR
                        nextMap["blRadius"] = linkedR
                        nextMap["tlStyle"] = linkedStyle
                        nextMap["trStyle"] = linkedStyle
                        nextMap["brStyle"] = linkedStyle
                        nextMap["blStyle"] = linkedStyle
                    }
                    val nextCorner = if (intent.key == "cornerRadius") intent.value else l.cornerRadius
                    val nextSides = if (intent.key == "sides" || intent.key == "points" || intent.key == "teeth") {
                        intent.value.toInt().coerceIn(3, 36)
                    } else l.polygonEdges
                    val nextInner = if (intent.key == "innerRadius") {
                        (intent.value / 100f).coerceIn(0.05f, 0.95f)
                    } else l.starInnerRadiusRatio
                    l.copy(
                        shapeId = l.effectiveShapeId(),
                        shapeParams = nextMap,
                        cornerRadius = nextCorner,
                        polygonEdges = nextSides,
                        starInnerRadiusRatio = nextInner
                    )
                }, false
            )
            is WorkspaceIntent.ResetShapeParameters -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { l ->
                    val defaults = com.zenith.studio.data.models.ProceduralShapeSchemas.defaultParamsFor(l.shapeKind)
                    l.copy(
                        shapeId = l.shapeKind.canonicalShapeId,
                        shapeParams = defaults,
                        cornerRadius = defaults["cornerRadius"] ?: 16f,
                        polygonEdges = (defaults["sides"] ?: defaults["points"] ?: defaults["teeth"] ?: 6f).toInt(),
                        starInnerRadiusRatio = ((defaults["innerRadius"] ?: 50f) / 100f).coerceIn(0.05f, 0.95f)
                    )
                }, true
            )
            is WorkspaceIntent.ChangeActiveLayerShape -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { l ->
                    val defaults = com.zenith.studio.data.models.ProceduralShapeSchemas.defaultParamsFor(intent.kind)
                    l.copy(
                        name = intent.kind.label,
                        kind = LayerKind.SHAPE,
                        shapeKind = intent.kind,
                        shapeId = intent.kind.canonicalShapeId,
                        shapeParams = defaults,
                        cornerRadius = defaults["cornerRadius"] ?: 16f,
                        polygonEdges = (defaults["sides"] ?: defaults["points"] ?: defaults["teeth"] ?: 6f).toInt(),
                        starInnerRadiusRatio = ((defaults["innerRadius"] ?: 50f) / 100f).coerceIn(0.05f, 0.95f)
                    )
                }, true
            )
            is WorkspaceIntent.ConvertActiveShapeToBezier -> {
                val active = doc.activeLayer
                if (active != null && active.kind == LayerKind.SHAPE) {
                    val nodes = BezierUtils.convertShapeLayerToBezierNodes(active)
                    val editableNodeCount = nodes.count { !it.isContourBreakSentinel() }
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(doc) { l ->
                            l.copy(
                                kind = LayerKind.BEZIER,
                                name = "${l.name} Path",
                                bezierNodes = nodes,
                                polygonEdges = 1,
                                isPathClosed = true,
                                isPathFilled = true
                            )
                        },
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.PEN,
                            activeBottomSheet = BottomInspectorSheet.PEN_STUDIO,
                            statusBannerMessage = "Converted ${active.name} into $editableNodeCount editable Bezier nodes"
                        )
                    }
                }
            }
            is WorkspaceIntent.UpdateThreeDState -> {
                doc.activeLayer?.let { active ->
                    com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(active.id)
                    active.parentGroupId?.let { com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(it) }
                }
                commitDoc(WorkspaceReducer.updateActiveLayer(doc) { it.copy(threeD = intent.state) }, true)
            }
            is WorkspaceIntent.UpdateImageAdjustState -> commitDoc(WorkspaceReducer.updateActiveLayer(doc) { it.copy(imageAdjust = intent.state) }, false)
            is WorkspaceIntent.TraceActiveLayerToVector -> {
                val src = doc.activeLayer
                if (src == null || (src.kind != LayerKind.IMAGE && src.kind != LayerKind.BRUSH)) {
                    stateFlow.update { it.copy(statusBannerMessage = "Select an image or PNG layer to vectorize") }
                    return
                }
                val srcBmp = com.zenith.studio.domain.geometry.ImageToVectorTracer.extractLayerSourceBitmap(src)
                if (srcBmp == null) {
                    stateFlow.update { it.copy(statusBannerMessage = "Select an image or PNG layer to vectorize") }
                    return
                }
                val nodes = com.zenith.studio.domain.geometry.ImageToVectorTracer.traceBitmapToBezierNodes(
                    sourceBitmap = srcBmp,
                    targetWidthPx = src.transform.width,
                    targetHeightPx = src.transform.height,
                    mode = intent.traceMode,
                    threshold = intent.threshold,
                    epsilon = intent.epsilon,
                    invert = intent.invert
                )
                if (nodes.isEmpty()) {
                    stateFlow.update { it.copy(statusBannerMessage = "No contours detected at threshold ${intent.threshold}") }
                    return
                }
                val editableCount = nodes.count { !it.isContourBreakSentinel() }
                val traced = LayerModel(
                    id = "vec_trace_${UUID.randomUUID().toString().take(5)}",
                    name = "${src.name} Vector Trace",
                    kind = LayerKind.BEZIER,
                    bezierNodes = nodes,
                    polygonEdges = 1,
                    isPathClosed = true,
                    isPathFilled = true,
                    fill = src.fill,
                    transform = src.transform.copy()
                )
                commitDoc(WorkspaceReducer.updateActiveArtboard(doc) { it.copy(layers = it.layers + traced) }.copy(selectedLayerId = traced.id), true)
                stateFlow.update {
                    it.copy(
                        activeTool = StudioTool.PEN,
                        activeBottomSheet = BottomInspectorSheet.PEN_STUDIO,
                        statusBannerMessage = "Vectorized '${src.name}' into $editableCount Bezier nodes"
                    )
                }
            }
            is WorkspaceIntent.UpdateGridConfig -> {
                val c = doc.config
                val updatedConfig = c.copy(
                    gridEnabled = intent.enabled,
                    gridColumns = intent.cols.coerceIn(1, 100),
                    gridRows = intent.rows.coerceIn(1, 100),
                    rulerEnabled = intent.rulerEnabled,
                    activeGridType = intent.gridType ?: c.activeGridType,
                    polarCenterX = intent.polarX ?: c.polarCenterX,
                    polarCenterY = intent.polarY ?: c.polarCenterY,
                    magneticSnapThresholdPx = (intent.snapThreshold ?: c.magneticSnapThresholdPx).coerceIn(2f, 20f),
                    angleSnapStepDegrees = intent.angleSnap ?: c.angleSnapStepDegrees,
                    snappingEnabled = intent.snappingEnabled ?: c.snappingEnabled
                )
                commitDoc(doc.copy(config = updatedConfig), false)
                stateFlow.update { cur ->
                    cur.copy(
                        studioPrefs = cur.studioPrefs.copy(
                            defaultGridColumns = updatedConfig.gridColumns.coerceIn(1, 24),
                            defaultGridRows = updatedConfig.gridRows.coerceIn(1, 24),
                            smartGuidesSnapping = updatedConfig.snappingEnabled,
                            snapTolerancePx = updatedConfig.magneticSnapThresholdPx.toInt().coerceIn(2, 20),
                            showCanvasRulersAndBleed = updatedConfig.rulerEnabled
                        )
                    )
                }
            }
            is WorkspaceIntent.UpdateFillStyle -> commitDoc(WorkspaceReducer.applyFillStyleUpdate(doc, intent), false)
            is WorkspaceIntent.UpdateAdjustmentParams -> {
                val updated = WorkspaceReducer.updateActiveLayer(doc) { l ->
                    val nextName = if (l.name.startsWith("Adjustment") || l.name.startsWith("Global Adjustment")) {
                        "Adjustment (${intent.params.kind.label})"
                    } else l.name
                    l.copy(name = nextName, adjustmentParams = intent.params)
                }
                commitDoc(updated, intent.recordUndo)
            }
            is WorkspaceIntent.DistributeLayers -> {
                val ab = doc.activeArtboard
                val multiIds = stateFlow.value.multiSelectedLayerIds
                val candidates = if (multiIds.size >= 3) {
                    ab.layers.filter { it.id in multiIds && it.kind != LayerKind.GROUP && it.kind != LayerKind.ADJUSTMENT }
                } else {
                    ab.layers.filter { it.visible && it.kind != LayerKind.GROUP && it.kind != LayerKind.ADJUSTMENT }
                }
                if (candidates.size < 3) {
                    stateFlow.update { it.copy(statusBannerMessage = "Need at least 3 layers to distribute evenly") }
                } else {
                    val sorted = if (intent.horizontal) {
                        candidates.sortedBy { it.transform.posX + it.transform.width * 0.5f }
                    } else {
                        candidates.sortedBy { it.transform.posY + it.transform.height * 0.5f }
                    }
                    val firstCenter = if (intent.horizontal) {
                        sorted.first().transform.posX + sorted.first().transform.width * 0.5f
                    } else {
                        sorted.first().transform.posY + sorted.first().transform.height * 0.5f
                    }
                    val lastCenter = if (intent.horizontal) {
                        sorted.last().transform.posX + sorted.last().transform.width * 0.5f
                    } else {
                        sorted.last().transform.posY + sorted.last().transform.height * 0.5f
                    }
                    val step = (lastCenter - firstCenter) / (sorted.size - 1).toFloat()
                    val posById = HashMap<String, Pair<Float, Float>>(sorted.size)
                    sorted.forEachIndexed { idx, layer ->
                        val targetCenter = firstCenter + step * idx
                        val nx = if (intent.horizontal) targetCenter - layer.transform.width * 0.5f else layer.transform.posX
                        val ny = if (!intent.horizontal) targetCenter - layer.transform.height * 0.5f else layer.transform.posY
                        posById[layer.id] = nx to ny
                    }
                    val updated = WorkspaceReducer.updateActiveArtboard(doc) { board ->
                        board.copy(
                            layers = board.layers.map { l ->
                                val nextPos = posById[l.id]
                                if (nextPos != null) {
                                    l.copy(transform = l.transform.copy(posX = nextPos.first, posY = nextPos.second))
                                } else l
                            }
                        )
                    }
                    commitDoc(updated, true)
                    stateFlow.update {
                        it.copy(
                            statusBannerMessage = if (intent.horizontal) {
                                "Distributed ${sorted.size} layers horizontally"
                            } else {
                                "Distributed ${sorted.size} layers vertically"
                            }
                        )
                    }
                }
            }
            is WorkspaceIntent.AddBorderShadowFx -> commitDoc(WorkspaceReducer.addBorderShadow(doc), true)
            is WorkspaceIntent.AddBorderItem -> commitDoc(WorkspaceReducer.addBorderItem(doc), true)
            is WorkspaceIntent.AddStrokeItem -> commitDoc(WorkspaceReducer.addStrokeItem(doc), true)
            is WorkspaceIntent.AddShadowItem -> commitDoc(WorkspaceReducer.addShadowItem(doc), true)
            is WorkspaceIntent.ToggleBorderShadowCardExpanded -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { l ->
                    val target = l.borderShadows.firstOrNull { it.id == intent.id } ?: return@updateActiveLayer l
                    val willExpand = !target.isExpanded
                    l.copy(
                        borderShadows = l.borderShadows.map { item ->
                            if (item.id == intent.id) {
                                item.copy(isExpanded = willExpand)
                            } else if (willExpand) {
                                item.copy(isExpanded = false)
                            } else {
                                item
                            }
                        }
                    )
                },
                false
            )
            is WorkspaceIntent.UpdateBorderShadowFx -> commitDoc(WorkspaceReducer.updateActiveLayer(doc) { l -> l.copy(borderShadows = l.borderShadows.map { if (it.id == intent.item.id) intent.item else it }) }, false)
            is WorkspaceIntent.DuplicateBorderShadowFx -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { l ->
                    val target = l.borderShadows.firstOrNull { it.id == intent.id } ?: return@updateActiveLayer l
                    val sameKindCount = l.borderShadows.count { it.effectiveKind() == target.effectiveKind() } + 1
                    val dupName = when (target.effectiveKind()) {
                        com.zenith.studio.data.models.BorderShadowKind.STROKE -> "Stroke #$sameKindCount"
                        com.zenith.studio.data.models.BorderShadowKind.BORDER -> "Border #$sameKindCount"
                        else -> "Shadow #$sameKindCount"
                    }
                    val dup = target.copy(
                        id = "bs_${UUID.randomUUID().toString().take(5)}",
                        name = dupName,
                        isExpanded = true
                    )
                    l.copy(borderShadows = l.borderShadows.map { it.copy(isExpanded = false) } + dup)
                },
                true
            )
            is WorkspaceIntent.RemoveBorderShadowFx -> commitDoc(WorkspaceReducer.updateActiveLayer(doc) { l -> l.copy(borderShadows = l.borderShadows.filterNot { it.id == intent.id }) }, true)
            is WorkspaceIntent.UpdateTextProperties -> commitDoc(WorkspaceReducer.applyTextPropertiesUpdate(doc, intent), false)
            is WorkspaceIntent.ApplyRichTextSpan -> commitDoc(WorkspaceReducer.applyRichSpan(doc, intent), true)
            is WorkspaceIntent.AddFxFromCatalog -> {
                com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(
                    layerId = doc.selectedLayerId,
                    effectTypeId = intent.item.typeId
                )
                commitDoc(WorkspaceReducer.addFxEffect(doc, intent.item), true)
                stateFlow.update { it.copy(recentFxIds = (listOf(intent.item.typeId) + it.recentFxIds).distinct().take(12), statusBannerMessage = "Applied '${intent.item.title}'") }
            }
            is WorkspaceIntent.ApplyEffectPresetBundle -> {
                com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(layerId = doc.selectedLayerId)
                commitDoc(WorkspaceReducer.updateActiveLayer(doc) { l -> l.copy(fxStack = l.fxStack + intent.preset.effects) }, true)
                stateFlow.update { it.copy(isEffectPresetModalOpen = false, statusBannerMessage = "Applied preset '${intent.preset.name}'") }
            }
            is WorkspaceIntent.ToggleFxFavorite -> stateFlow.update {
                val favs = it.favoriteFxIds.toMutableSet()
                if (!favs.add(intent.typeId)) favs.remove(intent.typeId)
                it.copy(favoriteFxIds = favs)
            }
            is WorkspaceIntent.ToggleFxCardExpanded -> commitDoc(
                WorkspaceReducer.updateActiveLayer(doc) { l ->
                    l.copy(
                        fxStack = l.fxStack.map { fx ->
                            if (fx.id == intent.effectId) {
                                fx.copy(isExpanded = !fx.isExpanded)
                            } else fx
                        }
                    )
                },
                false
            )
            is WorkspaceIntent.UpdateFxInstance -> {
                com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(layerId = doc.selectedLayerId)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            fxStack = l.fxStack.map { fx ->
                                if (fx.id == intent.effectId) {
                                    fx.copy(
                                        enabled = intent.enabled,
                                        intensity = intent.intensity,
                                        secondaryParam = intent.secondaryParam ?: fx.secondaryParam,
                                        tertiaryParam = intent.tertiaryParam ?: fx.tertiaryParam,
                                        blendMode = intent.blendMode ?: fx.blendMode,
                                        isExpanded = intent.isExpanded ?: fx.isExpanded
                                    )
                                } else fx
                            }
                        )
                    },
                    false
                )
            }
            is WorkspaceIntent.UpdateFxParameter -> {
                com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(layerId = doc.selectedLayerId)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            fxStack = l.fxStack.map { fx ->
                                if (fx.id == intent.effectId) {
                                    fx.withParam(intent.key, intent.value)
                                } else fx
                            }
                        )
                    },
                    false
                )
            }
            is WorkspaceIntent.UpdateFxColorParameter -> {
                com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(layerId = doc.selectedLayerId)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            fxStack = l.fxStack.map { fx ->
                                if (fx.id == intent.effectId) {
                                    fx.withColorAndOpacity(
                                        keyR = intent.keyR,
                                        keyG = intent.keyG,
                                        keyB = intent.keyB,
                                        keyOpacity = intent.keyOpacity,
                                        colorArgb = intent.colorArgb,
                                        opacity = intent.opacity
                                    )
                                } else fx
                            }
                        )
                    },
                    false
                )
            }
            is WorkspaceIntent.ResetFxParameters -> {
                com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(layerId = doc.selectedLayerId)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            fxStack = l.fxStack.map { fx ->
                                if (fx.id == intent.effectId) {
                                    val def = com.zenith.studio.effects.packs.SharedEffectRenderEngine.createDefaultEffectInstance(
                                        typeId = fx.typeId,
                                        title = fx.title,
                                        category = fx.category,
                                        defaultIntensity = 0.65f
                                    )
                                    def.copy(id = fx.id, enabled = fx.enabled, isExpanded = fx.isExpanded)
                                } else fx
                            }
                        )
                    },
                    true
                )
            }
            is WorkspaceIntent.DuplicateFxInstance -> {
                com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(layerId = doc.selectedLayerId)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        val target = l.fxStack.firstOrNull { it.id == intent.effectId } ?: return@updateActiveLayer l
                        val copyFx = target.copy(id = "fx_${UUID.randomUUID().toString().take(6)}", isExpanded = true)
                        l.copy(fxStack = l.fxStack.map { it.copy(isExpanded = false) } + copyFx)
                    },
                    true
                )
            }
            is WorkspaceIntent.RemoveFxInstance -> {
                com.zenith.studio.customfx.FxCacheInvalidator.invalidateForLayer(layerId = doc.selectedLayerId)
                commitDoc(WorkspaceReducer.updateActiveLayer(doc) { l -> l.copy(fxStack = l.fxStack.filterNot { it.id == intent.effectId }) }, true)
            }
            is WorkspaceIntent.ApplyTextStylePreset -> {
                val p = intent.preset
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l -> p.applyToLayer(l) },
                    true
                )
                stateFlow.update {
                    it.copy(
                        isTextPresetsModalOpen = false,
                        statusBannerMessage = "Applied Text Style Preset '${p.title}' (${p.totalActiveEffectsCount} FX styles)"
                    )
                }
            }
            is WorkspaceIntent.SaveCustomTextStylePreset -> {
                stateFlow.update {
                    val nextList = listOf(intent.preset) + it.customTextPresets.filterNot { c -> c.id == intent.preset.id }
                    it.copy(
                        customTextPresets = nextList,
                        statusBannerMessage = "Saved '${intent.preset.title}' (${intent.preset.totalActiveEffectsCount} FX styles) to Custom Saved"
                    )
                }
            }
            is WorkspaceIntent.DeleteCustomTextStylePreset -> {
                stateFlow.update {
                    val nextList = it.customTextPresets.filterNot { c -> c.id == intent.presetId }
                    it.copy(
                        customTextPresets = nextList,
                        statusBannerMessage = "Removed custom text preset"
                    )
                }
            }
            is WorkspaceIntent.ImportCustomTextStylePresets -> {
                val imported = intent.presets
                if (imported.isEmpty()) return
                val first = imported.first()
                if (intent.applyFirst && doc.activeLayer != null) {
                    commitDoc(
                        WorkspaceReducer.updateActiveLayer(doc) { l -> first.applyToLayer(l) },
                        true
                    )
                }
                stateFlow.update {
                    val importedIds = imported.map { p -> p.id }.toSet()
                    val nextList = imported + it.customTextPresets.filterNot { c -> c.id in importedIds }
                    it.copy(
                        customTextPresets = nextList,
                        isTextPresetsModalOpen = !intent.applyFirst,
                        statusBannerMessage = if (intent.applyFirst) {
                            "Imported & applied '${first.title}' (${first.totalActiveEffectsCount} FX styles)"
                        } else {
                            "Imported ${imported.size} text style preset(s) to Custom Saved"
                        }
                    )
                }
            }
            is WorkspaceIntent.ReplaceActiveImageLayerUri -> {
                val active = doc.activeLayer ?: return
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(active.id)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            kind = LayerKind.IMAGE,
                            imageUri = intent.newUriString
                        )
                    },
                    true
                )
                stateFlow.update { it.copy(statusBannerMessage = "Background removed cleanly for '${active.name}'") }
            }
            is WorkspaceIntent.InsertOverlayTextureLayer -> {
                val ab = doc.activeArtboard
                val layerId = "ovl_${UUID.randomUUID().toString().take(6)}"
                val newLayer = LayerModel(
                    id = layerId,
                    name = intent.name,
                    kind = LayerKind.IMAGE,
                    imageUri = intent.uriString,
                    opacity = intent.opacity.coerceIn(0.05f, 1f),
                    blendMode = intent.blendMode,
                    fill = FillStyle(mode = com.zenith.studio.data.models.FillMode.SOLID, solidColorArgb = 0xFFFFFFFFL),
                    transform = com.zenith.studio.data.models.TransformState(
                        posX = 0f,
                        posY = 0f,
                        width = ab.widthPx.toFloat(),
                        height = ab.heightPx.toFloat()
                    )
                )
                commitDoc(
                    WorkspaceReducer.updateActiveArtboard(doc) { it.copy(layers = it.layers + newLayer) }
                        .copy(selectedLayerId = layerId),
                    true
                )
                stateFlow.update {
                    it.copy(
                        isInWorkspace = true,
                        activeTool = StudioTool.MOVE,
                        isWebHubDialogOpen = false,
                        isImportDialogOpen = false,
                        statusBannerMessage = "Added '${intent.name}' (${intent.blendMode.label} blend mode)"
                    )
                }
            }
            is WorkspaceIntent.ResetActiveLayerErasedStrokes -> {
                val active = doc.activeLayer ?: return
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(active.id)
                com.zenith.studio.domain.rendering.RasterTileBrushEngine.invalidateLayer(active.id)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            rasterStrokes = l.rasterStrokes.filterNot { it.isEraser },
                            eraserMaskStrokes = emptyList()
                        )
                    },
                    true
                )
                stateFlow.update {
                    it.copy(statusBannerMessage = "Restored erased areas on '${active.name}'")
                }
            }
            is WorkspaceIntent.UpdateGridDimensionMode -> {
                val nextConfig = doc.config.copy(
                    gridEnabled = true,
                    gridDimensionMode = intent.mode
                )
                commitDoc(doc.copy(config = nextConfig), false)
            }
            is WorkspaceIntent.Update3DGridState -> {
                val nextThreeD = intent.transform(doc.config.threeDGrid)
                val nextConfig = doc.config.copy(
                    gridEnabled = true,
                    gridDimensionMode = com.zenith.studio.data.models.GridDimensionMode.THREE_D,
                    threeDGrid = nextThreeD
                )
                commitDoc(doc.copy(config = nextConfig), false)
            }
            is WorkspaceIntent.Bake3DGridAsEditableLayer -> {
                val ab = doc.activeArtboard
                val threeD = doc.config.threeDGrid
                if (threeD.bakeAsSeparatePlaneShapes) {
                    val planeLayers = com.zenith.studio.domain.geometry.PerspectiveCageEngine.buildEditablePlaneShapeLayers(
                        state = threeD,
                        abW = ab.widthPx.toFloat(),
                        abH = ab.heightPx.toFloat()
                    )
                    if (planeLayers.isEmpty()) {
                        stateFlow.update {
                            it.copy(statusBannerMessage = "Enable at least one 3D plane toggle before baking shape layers")
                        }
                        return
                    }
                    // Also bake the perspective grid wireframe overlay layer on top of the 5 editable planes
                    // so disabling the live 3D Grid overlay leaves both the filled planes AND perspective grid lines visible!
                    val wireframeBmp = com.zenith.studio.domain.geometry.PerspectiveCageEngine.render3DGridToBitmap(
                        state = threeD.copy(planeFillEnabled = false),
                        widthPx = ab.widthPx,
                        heightPx = ab.heightPx
                    )
                    val wireUriKey = "baked_3d_grid_${UUID.randomUUID().toString().take(8)}"
                    com.zenith.studio.data.repository.AssetImportEngine.cacheBitmapDirectly(wireUriKey, wireframeBmp)
                    val wireframeLayer = LayerModel(
                        id = "grid3d_${UUID.randomUUID().toString().take(5)}",
                        name = "3D Perspective Grid Lines",
                        kind = LayerKind.IMAGE,
                        imageUri = wireUriKey,
                        opacity = 1f,
                        blendMode = com.zenith.studio.data.models.LayerBlendMode.NORMAL,
                        fill = FillStyle(mode = com.zenith.studio.data.models.FillMode.SOLID, solidColorArgb = threeD.gridColorArgb),
                        transform = com.zenith.studio.data.models.TransformState(
                            posX = 0f,
                            posY = 0f,
                            width = ab.widthPx.toFloat(),
                            height = ab.heightPx.toFloat()
                        )
                    )
                    val allBaked = planeLayers + wireframeLayer
                    val lastId = planeLayers.last().id
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(doc) { it.copy(layers = it.layers + allBaked) }
                            .copy(selectedLayerId = lastId),
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.MOVE,
                            statusBannerMessage = "Baked ${planeLayers.size} editable 3D Room Plane layers + Grid Lines"
                        )
                    }
                } else {
                    val bakedBmp = com.zenith.studio.domain.geometry.PerspectiveCageEngine.render3DGridToBitmap(
                        state = threeD,
                        widthPx = ab.widthPx,
                        heightPx = ab.heightPx
                    )
                    val uriKey = "baked_3d_grid_${UUID.randomUUID().toString().take(8)}"
                    com.zenith.studio.data.repository.AssetImportEngine.cacheBitmapDirectly(uriKey, bakedBmp)
                    val layerId = "grid3d_${UUID.randomUUID().toString().take(5)}"
                    val newLayer = LayerModel(
                        id = layerId,
                        name = "3D Grid (${threeD.archetype.label})",
                        kind = LayerKind.IMAGE,
                        imageUri = uriKey,
                        opacity = 1f,
                        blendMode = com.zenith.studio.data.models.LayerBlendMode.NORMAL,
                        fill = FillStyle(mode = com.zenith.studio.data.models.FillMode.SOLID, solidColorArgb = threeD.gridColorArgb),
                        transform = com.zenith.studio.data.models.TransformState(
                            posX = 0f,
                            posY = 0f,
                            width = ab.widthPx.toFloat(),
                            height = ab.heightPx.toFloat()
                        )
                    )
                    commitDoc(
                        WorkspaceReducer.updateActiveArtboard(doc) { it.copy(layers = it.layers + newLayer) }
                            .copy(selectedLayerId = layerId),
                        true
                    )
                    stateFlow.update {
                        it.copy(
                            activeTool = StudioTool.MOVE,
                            statusBannerMessage = "Baked 3D Perspective Grid as editable layer '${newLayer.name}'"
                        )
                    }
                }
            }
            is WorkspaceIntent.SnapActiveLayerTo3DPlane -> {
                val active = doc.activeLayer ?: run {
                    stateFlow.update { it.copy(statusBannerMessage = "Select a layer first to snap onto a 3D plane") }
                    return
                }
                val ab = doc.activeArtboard
                val threeD = doc.config.threeDGrid
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(active.id)
                commitDoc(
                    WorkspaceReducer.updateActiveLayer(doc) { l ->
                        l.copy(
                            transform = com.zenith.studio.domain.geometry.PerspectiveCageEngine.snapTransformTo3DPlane(
                                currentTransform = l.transform,
                                planeId = intent.planeId,
                                threeDGrid = threeD,
                                abW = ab.widthPx.toFloat().coerceAtLeast(1f),
                                abH = ab.heightPx.toFloat().coerceAtLeast(1f)
                            )
                        )
                    },
                    true
                )
                val planeName = intent.planeId.replace("_", " ")
                stateFlow.update {
                    it.copy(
                        statusBannerMessage = if (intent.planeId == "RESET_2D") {
                            "Reset '${active.name}' to flat 2D plane"
                        } else {
                            "Snapped '${active.name}' to 3D $planeName"
                        }
                    )
                }
            }
            is WorkspaceIntent.SetLayerImageQualityMode -> {
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.invalidateLayer(intent.layerId)
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                val nextDoc = WorkspaceReducer.updateActiveArtboard(doc) { ab ->
                    ab.copy(
                        layers = ab.layers.map { l ->
                            if (l.id == intent.layerId) {
                                l.copy(qualityMode = intent.mode)
                            } else if (intent.mode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL &&
                                l.kind == LayerKind.IMAGE &&
                                l.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL
                            ) {
                                // Step down other unselected HD layers when focusing HD on a single layer to keep VRAM low
                                l.copy(qualityMode = com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY)
                            } else {
                                l
                            }
                        }
                    )
                }
                com.zenith.studio.data.repository.AssetImportEngine.syncActiveArtboardImageQualityModes(
                    nextDoc.activeArtboard.layers
                )
                commitDoc(nextDoc, true)
                val targetName = nextDoc.activeArtboard.layers.firstOrNull { it.id == intent.layerId }?.name ?: "Image"
                stateFlow.update {
                    it.copy(
                        statusBannerMessage = if (intent.mode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL) {
                            "HD Focus (100% Original Quality) enabled on '$targetName'"
                        } else {
                            "Proxy Mode (Fast) enabled on '$targetName'"
                        }
                    )
                }
            }
            is WorkspaceIntent.SetBackgroundProxySizePx -> {
                val clamped = when {
                    intent.sizePx <= 160 -> 128
                    intent.sizePx <= 320 -> 256
                    else -> 512
                }
                com.zenith.studio.data.repository.AssetImportEngine.setBackgroundProxySizePx(clamped)
                com.zenith.studio.domain.rendering.LayerBitmapCacheManager.clearAllCaches()
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                stateFlow.update { cur ->
                    val nextPrefs = cur.studioPrefs.copy(backgroundProxySizePx = clamped)
                    cur.copy(
                        studioPrefs = nextPrefs,
                        sliderChangeCounter = cur.sliderChangeCounter + 1,
                        statusBannerMessage = "Background Proxy Compression set to ${clamped}px"
                    )
                }
            }
            is WorkspaceIntent.InsertRendered3DLayer -> {
                val ab = doc.activeArtboard
                val layerId = "3d_${UUID.randomUUID().toString().take(6)}"
                val newLayer = LayerModel(
                    id = layerId,
                    name = intent.name.ifBlank { "3D Staged Render" },
                    kind = LayerKind.IMAGE,
                    imageUri = intent.uriString,
                    qualityMode = com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL,
                    opacity = 1f,
                    fill = FillStyle(mode = com.zenith.studio.data.models.FillMode.SOLID, solidColorArgb = 0xFFFFFFFFL),
                    transform = com.zenith.studio.data.models.TransformState(
                        posX = intent.posX,
                        posY = intent.posY,
                        width = intent.width.coerceAtLeast(16f),
                        height = intent.height.coerceAtLeast(16f)
                    )
                )
                val nextDoc = WorkspaceReducer.updateActiveArtboard(doc) { a ->
                    a.copy(
                        layers = a.layers.map { existing ->
                            if (existing.kind == LayerKind.IMAGE && existing.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL) {
                                existing.copy(qualityMode = com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY)
                            } else existing
                        } + newLayer
                    )
                }.copy(selectedLayerId = layerId)
                com.zenith.studio.data.repository.AssetImportEngine.syncActiveArtboardImageQualityModes(
                    nextDoc.activeArtboard.layers
                )
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                commitDoc(nextDoc, true)
                stateFlow.update {
                    it.copy(
                        isInWorkspace = true,
                        activeTool = StudioTool.MOVE,
                        statusBannerMessage = "Inserted 2K Supersampled 3D Render '${newLayer.name}' (HD Focus Active)"
                    )
                }
            }
            is WorkspaceIntent.CommitRendered3DTextLayer -> {
                val replaceId = intent.replaceLayerId
                val existingLayer = replaceId?.let { id ->
                    doc.activeArtboard.layers.firstOrNull { it.id == id }
                }
                val safeWidth = intent.width.coerceAtLeast(16f)
                val safeHeight = intent.height.coerceAtLeast(16f)
                val targetName = intent.displayName.ifBlank { "3D Text" }

                val (targetLayerId, nextDoc, bannerMsg) = if (existingLayer != null) {
                    val prevCenterX = existingLayer.transform.posX + existingLayer.transform.width * 0.5f
                    val prevCenterY = existingLayer.transform.posY + existingLayer.transform.height * 0.5f
                    val updatedLayer = existingLayer.copy(
                        name = targetName,
                        imageUri = intent.uriString,
                        originalSourceUri = intent.uriString,
                        text3DStateJson = intent.text3DStateJson,
                        qualityMode = com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL,
                        transform = existingLayer.transform.copy(
                            posX = prevCenterX - safeWidth * 0.5f,
                            posY = prevCenterY - safeHeight * 0.5f,
                            width = safeWidth,
                            height = safeHeight
                        )
                    )
                    val updatedDoc = WorkspaceReducer.updateActiveArtboard(doc) { a ->
                        a.copy(
                            layers = a.layers.map { layer ->
                                when {
                                    layer.id == existingLayer.id -> updatedLayer
                                    layer.kind == LayerKind.IMAGE && layer.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL ->
                                        layer.copy(qualityMode = com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY)
                                    else -> layer
                                }
                            }
                        )
                    }.copy(selectedLayerId = existingLayer.id)
                    Triple(existingLayer.id, updatedDoc, "Updated 3D Text layer '$targetName' in place")
                } else {
                    val layerId = "text3d_${UUID.randomUUID().toString().take(6)}"
                    val newLayer = LayerModel(
                        id = layerId,
                        name = targetName,
                        kind = LayerKind.IMAGE,
                        imageUri = intent.uriString,
                        originalSourceUri = intent.uriString,
                        text3DStateJson = intent.text3DStateJson,
                        qualityMode = com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL,
                        opacity = 1f,
                        fill = FillStyle(mode = com.zenith.studio.data.models.FillMode.SOLID, solidColorArgb = 0xFFFFFFFFL),
                        transform = com.zenith.studio.data.models.TransformState(
                            posX = intent.posX,
                            posY = intent.posY,
                            width = safeWidth,
                            height = safeHeight
                        )
                    )
                    val insertedDoc = WorkspaceReducer.updateActiveArtboard(doc) { a ->
                        a.copy(
                            layers = a.layers.map { existing ->
                                if (existing.kind == LayerKind.IMAGE && existing.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL) {
                                    existing.copy(qualityMode = com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY)
                                } else existing
                            } + newLayer
                        )
                    }.copy(selectedLayerId = layerId)
                    Triple(layerId, insertedDoc, "Added 3D Text '$targetName' to artboard")
                }

                com.zenith.studio.data.repository.AssetImportEngine.syncActiveArtboardImageQualityModes(
                    nextDoc.activeArtboard.layers
                )
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                com.zenith.studio.text3d.Text3DProceduralAssets.disposeCaches()
                commitDoc(nextDoc, true)
                stateFlow.update {
                    it.copy(
                        isInWorkspace = true,
                        activeTool = StudioTool.MOVE,
                        isText3DModalOpen = false,
                        editingText3DLayerId = null,
                        editingText3DInitialStateJson = null,
                        statusBannerMessage = bannerMsg
                    )
                }
            }
            is WorkspaceIntent.CommitProcedural3DLayer -> {
                val replaceId = intent.replaceLayerId
                val existingLayer = replaceId?.let { id ->
                    doc.activeArtboard.layers.firstOrNull { it.id == id }
                }
                val safeWidth = intent.width.coerceAtLeast(16f)
                val safeHeight = intent.height.coerceAtLeast(16f)
                val targetName = intent.displayName.ifBlank { "3D Model" }

                val (nextDoc, bannerMsg) = if (existingLayer != null) {
                    val prevCenterX = existingLayer.transform.posX + existingLayer.transform.width * 0.5f
                    val prevCenterY = existingLayer.transform.posY + existingLayer.transform.height * 0.5f
                    val updatedLayer = existingLayer.copy(
                        name = targetName,
                        imageUri = intent.uriString,
                        originalSourceUri = intent.originalSourceUri,
                        procedural3DStateJson = intent.procedural3DStateJson,
                        isSelfContainedFullRes = true,
                        qualityMode = com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL,
                        transform = existingLayer.transform.copy(
                            posX = prevCenterX - safeWidth * 0.5f,
                            posY = prevCenterY - safeHeight * 0.5f,
                            width = safeWidth,
                            height = safeHeight
                        )
                    )
                    val updatedDoc = WorkspaceReducer.updateActiveArtboard(doc) { a ->
                        a.copy(
                            layers = a.layers.map { layer ->
                                when {
                                    layer.id == existingLayer.id -> updatedLayer
                                    layer.kind == LayerKind.IMAGE && layer.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL ->
                                        layer.copy(qualityMode = com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY)
                                    else -> layer
                                }
                            }
                        )
                    }.copy(selectedLayerId = existingLayer.id)
                    updatedDoc to "Updated 3D Model '$targetName' in place (Non-Destructive)"
                } else {
                    val layerId = "proc3d_${UUID.randomUUID().toString().take(6)}"
                    val newLayer = LayerModel(
                        id = layerId,
                        name = targetName,
                        kind = LayerKind.IMAGE,
                        imageUri = intent.uriString,
                        originalSourceUri = intent.originalSourceUri,
                        procedural3DStateJson = intent.procedural3DStateJson,
                        isSelfContainedFullRes = true,
                        qualityMode = com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL,
                        opacity = 1f,
                        fill = FillStyle(mode = com.zenith.studio.data.models.FillMode.SOLID, solidColorArgb = 0xFFFFFFFFL),
                        transform = com.zenith.studio.data.models.TransformState(
                            posX = intent.posX,
                            posY = intent.posY,
                            width = safeWidth,
                            height = safeHeight
                        )
                    )
                    val insertedDoc = WorkspaceReducer.updateActiveArtboard(doc) { a ->
                        a.copy(
                            layers = a.layers.map { existing ->
                                if (existing.kind == LayerKind.IMAGE && existing.qualityMode == com.zenith.studio.data.models.ImageQualityMode.HD_ORIGINAL) {
                                    existing.copy(qualityMode = com.zenith.studio.data.models.ImageQualityMode.AUTO_LOW_PROXY)
                                } else existing
                            } + newLayer
                        )
                    }.copy(selectedLayerId = layerId)
                    insertedDoc to "Committed Transparent 3D Model '$targetName' to Artboard"
                }

                com.zenith.studio.data.repository.AssetImportEngine.syncActiveArtboardImageQualityModes(
                    nextDoc.activeArtboard.layers
                )
                com.zenith.studio.presentation.workspace.canvas.CanvasRenderer.clearArtboardCompositeCache()
                commitDoc(nextDoc, true)
                stateFlow.update {
                    it.copy(
                        isInWorkspace = true,
                        activeTool = StudioTool.MOVE,
                        isProcedural3DModalOpen = false,
                        editingProcedural3DLayerId = null,
                        editingProcedural3DInitialStateJson = null,
                        procedural3DInitialCodeMode = false,
                        statusBannerMessage = bannerMsg
                    )
                }
            }
            else -> Unit
        }
    }
}

