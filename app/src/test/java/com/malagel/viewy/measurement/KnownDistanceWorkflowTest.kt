package com.malagel.viewy.measurement

import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.domain.ViewingDirection
import com.malagel.viewy.orientation.*
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class KnownDistanceWorkflowTest {
    private val top = observation(30.0, 2)
    private val bottom = observation(0.0, 3)

    private fun observation(elevation: Double, second: Long, bearing: Double = 0.0): OrientationObservation {
        val angle = Math.toRadians(elevation)
        val azimuth = Math.toRadians(bearing)
        return OrientationObservation(ViewingDirection(cos(angle) * cos(azimuth), cos(angle) * sin(azimuth), sin(angle)),
            second * 1_000_000_000L, "frame", OrientationSource.GAME_ROTATION_VECTOR,
            OrientationQuality(13, 480_000_000L, 0, 0.0, 0.0, 0.0, 3, CaptureStatus.READY), "camera")
    }

    private fun KnownDistanceWorkflow.aimAndCapture(observation: OrientationObservation) {
        update(observation, observation.referenceFrameId, true, observation.timestampNanos)
        capture(CaptureResult.Captured(observation), observation.timestampNanos)
    }

    private fun workflow(meters: Double = 20.0) = KnownDistanceWorkflow().also {
        assertTrue(it.beginLengthEdit()(meters))
        it.cameraReady(true)
    }

    @Test fun inputUsesSharedLengthValidationAndCaptureRequiresReadiness() {
        val active = ActiveMeasurement()
        active.select(MeasurementMethod.KNOWN_DISTANCE)
        val session = active.session as KnownDistanceWorkflow
        session.cameraReady(true)
        session.aimAndCapture(top)
        assertNull(session.state.endpoints.top)
        assertEquals(MeasurementBack.LEAVE, session.state.back)
        assertFalse(session.state.cameraUse.requested)
        for (invalid in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.MAX_VALUE)) {
            assertFalse(session.beginLengthEdit()(invalid))
            assertNull(session.state.inputMeters)
        }
        session.cameraReady(false)
        active.openEdit(LengthUnit.FEET)
        active.key('0')
        active.confirmEdit()
        assertNotNull(active.draft)
        assertNull(session.state.inputMeters)
        active.key('5')
        active.key('0')
        active.confirmEdit()
        assertNull(active.draft)
        assertEquals(15.24, session.state.horizontalDistanceMeters!!, 1e-12)
        assertTrue(session.state.cameraUse.requested)
        assertEquals(MeasurementBack.RETURN_TO_INPUT, session.state.back)
        session.aimAndCapture(top)
        assertNull(session.state.endpoints.top)
    }

    @Test fun topThenBottomUseTheExistingCaptureGates() {
        val session = workflow()
        session.aimAndCapture(observation(86.0, 2))
        assertEquals(MeasurementNotice.NEAR_VERTICAL, session.state.endpoints.notice)
        session.aimAndCapture(top.copy(quality = top.quality.copy(status = CaptureStatus.MOVING)))
        assertEquals(MeasurementNotice.WAIT_FOR_STABILITY, session.state.endpoints.notice)
        assertNull(session.state.endpoints.top)
        session.aimAndCapture(top)
        assertTrue(session.state.cameraUse.zoomLocked)
        assertEquals(MeasurementStage.BOTTOM, session.state.endpoints.stage)
        for ((candidate, notice) in listOf(
            observation(0.0, 3, bearing = 1.0) to MeasurementNotice.ALIGN_WITH_TOP,
            observation(40.0, 4) to MeasurementNotice.AIM_BELOW_TOP,
            observation(29.8, 5) to MeasurementNotice.SMALL_SEPARATION,
        )) {
            session.aimAndCapture(candidate)
            assertSame(top, session.state.endpoints.top)
            assertNull(session.state.result)
            assertEquals(MeasurementStage.CORRECTION, session.state.endpoints.stage)
            assertEquals(notice, session.state.endpoints.notice)
        }
        session.aimAndCapture(observation(0.0, 6))
        assertTrue(session.state.completed)
        assertFalse(session.state.cameraUse.requested)
        assertFalse(session.state.canCapture)
        assertEquals(20.0 / sqrt(3.0), session.state.result!!.heightMeters, 1e-12)
        assertEquals(MeasurementBack.RESTART, session.state.back)
    }

    @Test fun incompleteCapturesClearOnSuspensionOrSessionChangeThenCanBeRetried() {
        val session = workflow()
        session.aimAndCapture(top)
        val apply = session.beginLengthEdit()
        session.cameraReady(false, intentionalSuspension = true)
        assertNull(session.state.endpoints.top)
        assertTrue(apply(25.0))
        assertEquals(MeasurementNotice.ACQUISITION_SUSPENDED, session.state.endpoints.notice)
        assertFalse(session.state.cameraUse.zoomLocked)
        session.cameraReady(true)
        session.aimAndCapture(top)
        val changed = bottom.copy(referenceFrameId = "after suspension")
        session.update(changed, changed.referenceFrameId, true, changed.timestampNanos)
        assertNull(session.state.endpoints.top)
        assertNull(session.state.result)
        assertEquals(MeasurementNotice.SESSION_CHANGED, session.state.endpoints.notice)
        session.aimAndCapture(top)
        session.aimAndCapture(bottom)
        assertTrue(session.state.completed)
    }

    @Test fun completedCorrectionIsAtomicAndRestartKeepsOnlyTheInput() {
        val session = workflow()
        session.aimAndCapture(observation(Math.toDegrees(atan(4.0)), 2))
        session.aimAndCapture(observation(-Math.toDegrees(atan(4.0)), 3))
        session.cameraReady(false, intentionalSuspension = true)
        session.update(null, null, false, 4_000_000_000L)
        val before = session.state
        assertNotNull(before.result)
        val apply = session.beginLengthEdit()
        assertTrue(apply(20.0))
        assertSame(before, session.state)
        // This input fits both unit systems, but its product with the slope difference overflows.
        assertTrue(isSupportedLength(Double.MAX_VALUE / 4.0))
        assertFalse(apply(Double.MAX_VALUE / 4.0))
        assertSame(before, session.state)
        assertTrue(apply(50.0))
        assertEquals(400.0, session.state.result!!.heightMeters, 1e-12)
        assertSame(before.endpoints, session.state.endpoints)
        assertSame(before.completion, session.state.completion)
        assertNotSame(before.result, session.state.result)
        session.restart()
        assertEquals(50.0, session.state.inputMeters!!, 0.0)
        assertNull(session.state.result)
        assertNull(session.state.completion)
        assertNull(session.state.endpoints.top)
        assertNull(session.state.endpoints.bottom)
        assertFalse(session.state.cameraUse.zoomLocked)
        session.returnToInput()
        assertNull(session.state.inputMeters)
        assertFalse(session.state.cameraUse.requested)
    }

    @Test fun switchingMethodsDiscardsInputDraftAndEvidenceWithoutTransferringDistance() {
        val active = ActiveMeasurement()
        active.select(MeasurementMethod.KNOWN_DISTANCE)
        val session = active.session as KnownDistanceWorkflow
        session.beginLengthEdit()(20.0)
        session.cameraReady(true)
        session.aimAndCapture(top)
        session.aimAndCapture(bottom)
        assertTrue(session.state.completed)
        active.openEdit(LengthUnit.METERS)
        active.key('5')
        active.select(MeasurementMethod.KNOWN_OBJECT_HEIGHT) {
            assertNull(active.session)
            assertNull(active.draft)
            active.confirmEdit()
        }
        assertEquals(KnownHeightState(), active.state)
        active.select(null)
        active.select(MeasurementMethod.KNOWN_DISTANCE)
        assertEquals(KnownDistanceState(), active.state)
        assertNull(active.draft)
        assertNotSame(session, active.session)
    }
}
