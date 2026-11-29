package com.malagel.viewy.ui

import com.malagel.viewy.camera.PreviewZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomRateControlTest {
    private val zoom = PreviewZoom(minimum = 1.5f, maximum = 30f, ratio = 5f, available = true)

    @Test fun neutralAndItsSmallDeadZoneLeaveZoomUnchanged() {
        for (offset in listOf(-0.05f, 0f, 0.05f)) {
            assertEquals(zoom.ratio, zoomRatioAtRate(zoom, offset, 1f), 0f)
        }
    }

    @Test fun fartherDeflectionAndLongerHoldsChangeZoomMore() {
        val slow = zoomRatioAtRate(zoom, 0.25f, 0.25f)
        val fast = zoomRatioAtRate(zoom, 1f, 0.25f)
        assertTrue(slow > zoom.ratio)
        assertTrue(fast > slow)
        assertTrue(zoomRatioAtRate(zoom, 1f, 0.5f) > fast)
        assertTrue(zoomRatioAtRate(zoom, -1f, 0.25f) < zoomRatioAtRate(zoom, -0.25f, 0.25f))
        assertEquals(zoom.ratio, zoomRatioAtRate(zoom.copy(ratio = fast), -1f, 0.25f), 0.0001f)
    }

    @Test fun holdsStopAtTheEffectiveCameraBounds() {
        assertEquals(zoom.minimum, zoomRatioAtRate(zoom, -1f, 10f), 0f)
        assertEquals(zoom.maximum, zoomRatioAtRate(zoom, 1f, 10f), 0f)
        val fixed = PreviewZoom(available = true)
        assertEquals(fixed.ratio, zoomRatioAtRate(fixed, 1f, 10f), 0f)
    }
}
