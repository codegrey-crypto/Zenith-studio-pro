package com.zenith.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.FillMode
import com.zenith.studio.data.models.FillStyle
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.data.models.TransformState
import com.zenith.studio.presentation.tools.inspector.TransformModularPanel
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.InspectorViewState
import com.zenith.studio.presentation.workspace.StudioTool
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.WorkspaceIntentDelegate
import com.zenith.studio.presentation.workspace.WorkspaceUiState
import com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState
import com.zenith.studio.presentation.workspace.canvas.TransientCanvasGestureState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TransformPanelComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun transformPanel_allSubTabsHaveDistinctNonOverlapping48dpBounds_andStayOnScaleDuringEdits() {
        val dispatched = mutableListOf<WorkspaceIntent>()
        val initialLayer = LayerModel(
            id = "layer_test_1",
            name = "Hero Shape",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.ROUNDED_RECT,
            fill = FillStyle(mode = FillMode.SOLID, solidColorArgb = 0xFF00E676L),
            transform = TransformState(posX = 100f, posY = 120f, width = 300f, height = 200f)
        )
        val transient = TransientCanvasGestureState()

        composeRule.setContent {
            var layer by remember { mutableStateOf(initialLayer) }
            MaterialTheme {
                CompositionLocalProvider(LocalTransientGestureState provides transient) {
                    TransformModularPanel(
                        activeLayer = layer,
                        initialSubTab = "move",
                        onIntent = { intent ->
                            dispatched.add(intent)
                            if (intent is WorkspaceIntent.UpdateTransformFields && intent.lockAspect != null) {
                                layer = layer.copy(
                                    transform = layer.transform.copy(lockAspectRatio = intent.lockAspect)
                                )
                            } else if (intent is WorkspaceIntent.StretchActiveLayerWidth) {
                                layer = layer.copy(
                                    transform = layer.transform.copy(posX = 0f, width = 1080f)
                                )
                            }
                        },
                        artboardWidthPx = 1080,
                        artboardHeightPx = 1350
                    )
                }
            }
        }

        // Move tab renders without infinite-height verticalScroll crash
        composeRule.onNodeWithTag("transform_modular_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("transform_coord_x_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("transform_nudge_up").assertExists()

        // Verify all 4 sub-tabs have >= 48dp height and strictly non-overlapping horizontal bounds
        val moveBounds = composeRule.onNodeWithTag("transform_tab_move").getBoundsInRoot()
        val rotateBounds = composeRule.onNodeWithTag("transform_tab_rotate").getBoundsInRoot()
        val scaleBounds = composeRule.onNodeWithTag("transform_tab_scale").getBoundsInRoot()
        val skewBounds = composeRule.onNodeWithTag("transform_tab_skew").getBoundsInRoot()

        val allTabs = listOf(moveBounds, rotateBounds, scaleBounds, skewBounds)
        allTabs.forEach { b ->
            assertTrue("Sub-tab height (${b.bottom - b.top}) must be >= 48dp", (b.bottom - b.top) >= 47.5.dp)
        }
        assertTrue("Move and Rotate must not overlap", moveBounds.right <= rotateBounds.left)
        assertTrue("Rotate and Scale must not overlap", rotateBounds.right <= scaleBounds.left)
        assertTrue("Scale and Skew must not overlap", scaleBounds.right <= skewBounds.left)

        // Switch Move input modes (Split -> Pad -> Nudge)
        composeRule.onNodeWithTag("transform_move_view_pad").performClick()
        composeRule.onNodeWithTag("transform_move_touchpad").assertExists()
        composeRule.onNodeWithTag("transform_move_view_nudge").performClick()
        composeRule.onNodeWithTag("transform_nudge_step_5").performScrollTo().performClick()

        // Trigger Stretch W, Stretch H, Stretch Full actions
        composeRule.onNodeWithTag("transform_stretch_width").performScrollTo().performClick()
        composeRule.onNodeWithTag("transform_stretch_height").performScrollTo().performClick()
        composeRule.onNodeWithTag("transform_stretch_full").performScrollTo().performClick()

        assertTrue(dispatched.contains(WorkspaceIntent.StretchActiveLayerWidth))
        assertTrue(dispatched.contains(WorkspaceIntent.StretchActiveLayerHeight))
        assertTrue(dispatched.contains(WorkspaceIntent.StretchActiveLayerToCanvas))

        // Switch across Rotate, Scale, and Skew tabs
        composeRule.onNodeWithTag("transform_tab_rotate").performClick()
        composeRule.onNodeWithTag("transform_rotate_ruler").assertExists()

        composeRule.onNodeWithTag("transform_tab_scale").performClick()
        composeRule.onNodeWithTag("transform_width_ruler").assertExists()

        // Mutating layer state inside Scale MUST NOT bounce back to Move or close panel
        composeRule.onNodeWithTag("transform_aspect_lock_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("transform_scale_stretch_width").performScrollTo().performClick()
        composeRule.onNodeWithTag("transform_width_ruler").assertExists()
        composeRule.onNodeWithTag("transform_height_ruler").assertExists()

        composeRule.onNodeWithTag("transform_tab_skew").performClick()
        composeRule.onNodeWithTag("transform_skew_x_ruler").assertExists()
    }

    @Test
    fun selectBottomSheetTransform_neverDesyncsOrBouncesClosedAfterToolSwitchOrHub() {
        val layer1 = LayerModel(
            id = "l1",
            name = "Card 1",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.ROUNDED_RECT
        )
        val layer2 = LayerModel(
            id = "l2",
            name = "Card 2",
            kind = LayerKind.SHAPE,
            shapeKind = ShapeKind.CIRCLE
        )
        val doc = StudioDocument(
            title = "Sync Test",
            artboards = listOf(ArtboardModel(id = "ab1", layers = listOf(layer1, layer2))),
            selectedLayerId = "l1"
        )
        val stateFlow = MutableStateFlow(
            WorkspaceUiState(
                document = doc,
                activeBottomSheet = BottomInspectorSheet.NONE,
                inspectorViewState = InspectorViewState.Collapsed
            )
        )
        val undoStack = ArrayDeque<StudioDocument>()
        val redoStack = ArrayDeque<StudioDocument>()
        val dispatch: (WorkspaceIntent) -> Unit = { intent ->
            WorkspaceIntentDelegate.handleWorkspaceToolIntent(
                intent = intent,
                stateFlow = stateFlow,
                undoStack = undoStack,
                redoStack = redoStack,
                commitDoc = { nextDoc, _ -> stateFlow.value = stateFlow.value.copy(document = nextDoc) },
                onExport = {}
            )
        }

        // 1. Open Transform from Collapsed -> opens cleanly
        dispatch(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.TRANSFORM))
        assertEquals(BottomInspectorSheet.TRANSFORM, stateFlow.value.activeBottomSheet)
        assertEquals(InspectorViewState.Panel(BottomInspectorSheet.TRANSFORM), stateFlow.value.inspectorViewState)

        // 2. Select another layer -> Transform stays open & in sync
        dispatch(WorkspaceIntent.SelectLayer("l2"))
        assertEquals("l2", stateFlow.value.document.selectedLayerId)
        assertEquals(BottomInspectorSheet.TRANSFORM, stateFlow.value.activeBottomSheet)
        assertEquals(InspectorViewState.Panel(BottomInspectorSheet.TRANSFORM), stateFlow.value.inspectorViewState)

        // 3. Switch tool to SELECT -> both activeBottomSheet and inspectorViewState collapse in sync
        dispatch(WorkspaceIntent.SelectTool(StudioTool.SELECT))
        assertEquals(BottomInspectorSheet.NONE, stateFlow.value.activeBottomSheet)
        assertEquals(InspectorViewState.Collapsed, stateFlow.value.inspectorViewState)

        // 4. Tap Transform once -> IMMEDIATELY opens on first tap (never ignored or bounced)
        dispatch(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.TRANSFORM))
        assertEquals(BottomInspectorSheet.TRANSFORM, stateFlow.value.activeBottomSheet)
        assertEquals(InspectorViewState.Panel(BottomInspectorSheet.TRANSFORM), stateFlow.value.inspectorViewState)

        // 5. Simulate desynced Hub state + stale activeBottomSheet=TRANSFORM -> tapping Transform opens it (does NOT close!)
        stateFlow.value = stateFlow.value.copy(
            activeBottomSheet = BottomInspectorSheet.TRANSFORM,
            inspectorViewState = InspectorViewState.Hub(0)
        )
        dispatch(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.TRANSFORM))
        assertEquals(BottomInspectorSheet.TRANSFORM, stateFlow.value.activeBottomSheet)
        assertEquals(InspectorViewState.Panel(BottomInspectorSheet.TRANSFORM), stateFlow.value.inspectorViewState)

        // 6. Tap Transform while actively visible -> toggles closed cleanly
        dispatch(WorkspaceIntent.SelectBottomSheet(BottomInspectorSheet.TRANSFORM))
        assertEquals(BottomInspectorSheet.NONE, stateFlow.value.activeBottomSheet)
        assertEquals(InspectorViewState.Collapsed, stateFlow.value.inspectorViewState)
    }
}
