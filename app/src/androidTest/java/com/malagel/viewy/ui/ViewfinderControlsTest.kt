package com.malagel.viewy.ui

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.malagel.viewy.R
import com.malagel.viewy.camera.PreviewZoom
import com.malagel.viewy.ui.theme.ViewyTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import kotlin.math.ln

/** Tests the shared overlays without starting the camera or its sensors. */
class ViewfinderControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun zoomSitsBelowTheHeightEditorAndKeepsGuidanceCentered() {
        var zoomLabel = ""
        var hint = ""
        var density = 1f
        compose.setContent {
            ViewyTheme {
                zoomLabel = stringResource(R.string.camera_zoom)
                hint = stringResource(R.string.notice_near_vertical)
                density = LocalDensity.current.density
                Box(Modifier.size(320.dp, 320.dp).testTag("preview")) {
                    PreviewControls(R.string.notice_near_vertical, false, {},
                        inputControl = { Box(Modifier.size(112.dp, 48.dp).testTag("heightEditor")) }) {
                        CameraZoomControl(PreviewZoom(maximum = 100f, ratio = 100f, available = true),
                            true, true, {}, Modifier)
                    }
                }
            }
        }
        val previewBounds = compose.onNodeWithTag("preview").fetchSemanticsNode().boundsInRoot
        val guidanceBounds = compose.onNodeWithText(hint).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val sliderBounds = compose.onNodeWithContentDescription(zoomLabel).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val editorBounds = compose.onNodeWithTag("heightEditor").fetchSemanticsNode().boundsInRoot
        assertEquals(editorBounds.right, sliderBounds.right, 1f)
        assertEquals(8 * density, sliderBounds.top - editorBounds.bottom, 1f)
        assertEquals(56 * density, sliderBounds.width, 1f)
        assertEquals(96 * density, sliderBounds.height, 1f)
        assertEquals(previewBounds.center.x, guidanceBounds.center.x, 1f)
        assertTrue(sliderBounds.bottom < guidanceBounds.top)
    }

    @Test fun veryNarrowPreviewUsesAnAccessibleStatusActionInsteadOfOverlappingZoom() {
        var statusLabel = ""
        var zoomLabel = ""
        var hint = ""
        var opened = false
        compose.setContent {
            ViewyTheme {
                statusLabel = stringResource(R.string.preview_status)
                zoomLabel = stringResource(R.string.camera_zoom)
                hint = stringResource(R.string.notice_near_vertical)
                Box(Modifier.size(128.dp, 240.dp)) {
                    PreviewControls(R.string.notice_near_vertical, false, { opened = true },
                        inputControl = { Box(Modifier.size(48.dp)) }) {
                        CameraZoomControl(PreviewZoom(maximum = 10f, available = true), true, true, {}, Modifier)
                    }
                }
            }
        }
        compose.onNodeWithText(hint).assertDoesNotExist()
        val status = compose.onNodeWithContentDescription(statusLabel).assertIsDisplayed()
        val slider = compose.onNodeWithContentDescription(zoomLabel).assertIsDisplayed()
        assertTrue(slider.fetchSemanticsNode().boundsInRoot.bottom < status.fetchSemanticsNode().boundsInRoot.top)
        status.performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun zoomChangesWhileHeldAndStopsOnReleaseOrLock() {
        var zoom by mutableStateOf(PreviewZoom(maximum = 100f, available = true))
        var editable by mutableStateOf(true)
        var label = ""
        compose.setContent {
            ViewyTheme {
                label = stringResource(R.string.camera_zoom)
                CameraZoomControl(zoom, editable, true, { zoom = zoom.copy(ratio = it) }, Modifier)
            }
        }
        val slider = compose.onNodeWithContentDescription(label).assertIsEnabled()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(ln(100f))) }
        compose.runOnIdle {
            assertEquals(100f, zoom.ratio, 0f)
            zoom = zoom.copy(ratio = 10f) // A zoom request from outside the slider, e.g. pinch.
        }
        val progress = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(ln(10f), progress.current, 0.0001f)
        slider.performTouchInput {
            down(center)
            moveTo(Offset(center.x, top + 1f))
        }
        compose.mainClock.advanceTimeBy(250)
        compose.runOnIdle { assertTrue(zoom.ratio > 10f) }
        slider.performTouchInput { up() }
        val lockedRatio = compose.runOnIdle { zoom.ratio }
        compose.mainClock.advanceTimeBy(250)
        compose.runOnIdle {
            assertEquals(lockedRatio, zoom.ratio, 0f)
            editable = false
        }
        slider.assertIsNotEnabled().performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(lockedRatio, zoom.ratio, 0f) }
    }
}
