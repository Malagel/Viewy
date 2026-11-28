package com.malagel.viewy.measurement

import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.domain.ViewingDirection
import com.malagel.viewy.orientation.*
import org.junit.Assert.*
import org.junit.Test

class ActiveMeasurementTest {
    @Test fun detachingClearsTheEditAndIsolatesEvidenceBeforeSynchronousCleanup() {
        val active = ActiveMeasurement()
        val method = MeasurementMethod.KNOWN_OBJECT_HEIGHT
        active.select(method)
        active.openEdit(LengthUnit.METERS)
        active.key('2')
        active.confirmEdit()
        val session = active.session as KnownHeightWorkflow
        val first = readyObservation(2_000_000_000L, 0.5)
        session.cameraReady(true)
        session.update(first, first.referenceFrameId, true, first.timestampNanos)
        session.capture(CaptureResult.Captured(first), first.timestampNanos)
        active.openEdit(LengthUnit.METERS)
        active.key('9')
        val draft = active.draft
        assertNotNull(draft)
        active.select(method) { fail("Unchanged selection must not release the active session") }
        assertSame(draft, active.draft)
        val outgoing = session.state

        active.select(null) {
            assertNull(active.session)
            assertNull(active.state)
            assertNull(active.draft)
            active.confirmEdit()
        }
        active.select(method)
        active.confirmEdit()
        assertNotSame(session, active.session)
        assertEquals(KnownHeightState(), active.state)
        assertNull(active.draft)
        assertSame(first, outgoing.endpoints.top)
        assertEquals(2.0, outgoing.heightMeters!!, 0.0)
    }

    @Test fun endpointProtocolOnlyAsksTheMethodToAssessACompatibleSecondObservation() {
        val capture = EndpointCapture()
        val top = readyObservation(2_000_000_000L, 0.5)
        val bottom = readyObservation(3_000_000_000L, 0.0)
        val token = Any()
        var attempts = 0
        val assess: (OrientationObservation, OrientationObservation) -> EndpointAssessment<Any> = { a, b ->
            assertSame(top, a)
            assertSame(bottom, b)
            if (++attempts == 1) EndpointAssessment.Rejected(MeasurementNotice.UNUSABLE_ENDPOINTS)
            else EndpointAssessment.Accepted(token)
        }
        capture.cameraReady(true)
        capture.update(top, top.referenceFrameId, true, top.timestampNanos)
        assertNull(capture.capture(CaptureResult.Captured(top), top.timestampNanos, assess))
        val duplicate = bottom.copy(timestampNanos = top.timestampNanos + 100_000_000L)
        assertNull(capture.capture(CaptureResult.Captured(duplicate), duplicate.timestampNanos, assess))
        assertEquals(0, attempts)
        assertNull(capture.capture(CaptureResult.Captured(bottom), bottom.timestampNanos, assess))
        assertEquals(MeasurementStage.CORRECTION, capture.state.stage)
        assertSame(top, capture.state.top)
        assertNull(capture.state.bottom)
        capture.recaptureBottom()
        assertSame(token, capture.capture(CaptureResult.Captured(bottom), bottom.timestampNanos, assess))
        assertEquals(MeasurementStage.RESULT, capture.state.stage)
        capture.cameraReady(false)
        assertEquals(top to bottom, capture.compatiblePair())
    }

    private fun readyObservation(time: Long, z: Double) = OrientationObservation(
        ViewingDirection(1.0, 0.0, z), time, "frame", OrientationSource.GAME_ROTATION_VECTOR,
        OrientationQuality(13, 480_000_000L, 0, 0.0, 0.0, 0.0, 3, CaptureStatus.READY), "camera",
    )
}
