package com.malagel.viewy.ui

import com.malagel.viewy.R
import com.malagel.viewy.camera.CameraPreviewState
import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.domain.ViewingDirection
import com.malagel.viewy.measurement.*
import com.malagel.viewy.orientation.*
import org.junit.Assert.*
import org.junit.Test

class MeasurementGuidanceTest {
    private val quality = OrientationQuality(13, 480_000_000L, 0, 0.0, 0.0, 0.0, 3, CaptureStatus.READY)
    private val observation = OrientationObservation(ViewingDirection(1.0, 0.0, 0.0), 2_000_000_000L,
        "frame", OrientationSource.GAME_ROTATION_VECTOR, quality, "camera")
    private val ready = MeasurementUiState(
        selection = MeasurementSelection().browse(MeasurementMethod.KNOWN_OBJECT_HEIGHT.mode).activate(MeasurementMethod.KNOWN_OBJECT_HEIGHT),
        resumed = true,
        visibility = MeasurementVisibility(surfaceVisible = true, windowFocused = true, permissionGranted = true),
        measurement = KnownHeightState(endpoints = EndpointCaptureState(cameraReady = true, latest = observation), heightMeters = 2.0),
        camera = CameraPreviewState(ready = true, zoom = com.malagel.viewy.camera.PreviewZoom(settled = true)), acquisition = AcquisitionState(running = true),
    )
    private fun status(value: CaptureStatus) = ready.copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(latest = observation.copy(quality = quality.copy(status = value)))))
    private val vertical = ready.copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(latest = observation.copy(direction = ViewingDirection(0.0, 0.0, 1.0)))))
    private fun notice(reason: MeasurementNotice, id: Long = 1) = ready.copy(
        measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(notice = reason, noticeId = id)))

    @Test fun activationChangeDiscardsQueuedGuidanceAndResetsNoticeIdentity() {
        val hints = MeasurementGuidance()
        val old = notice(MeasurementNotice.ACQUISITION_SUSPENDED).copy(methodActivationId = 1)
        assertNull(hints.update(old.copy(resumed = false), 0))
        val replacement = ready.copy(methodActivationId = 2)
        assertNull(hints.update(replacement, 1))
        val freshNotice = notice(MeasurementNotice.WAIT_FOR_STABILITY).copy(methodActivationId = 2)
        assertEquals(R.string.notice_wait_stability, hints.update(freshNotice, 2))
        val nextActivation = freshNotice.copy(methodActivationId = 3)
        assertEquals(R.string.notice_wait_stability, hints.update(nextActivation, 6_000))
    }

    @Test fun sensorStatusesOtherThanMovementRemainSilentRegardlessOfDuration() {
        val hints = MeasurementGuidance()
        for (status in CaptureStatus.entries.filter { it != CaptureStatus.MOVING }) {
            val live = status(status)
            for (time in listOf(0L, 800L, 2_000L, 30_000L, 60_000L)) {
                assertNull("$status at $time", hints.update(live, time))
            }
        }
        val missing = ready.copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(latest = null)))
        assertNull(hints.update(missing, 60_001))
        assertNull(hints.update(missing, 120_000))
    }

    @Test fun sixContinuousSecondsOfMovementShowOneNormallyTimedHintPerEpisode() {
        val hints = MeasurementGuidance()
        val moving = status(CaptureStatus.MOVING)
        assertNull(hints.update(moving, 0))
        assertNull(hints.update(moving, 5_999))
        assertEquals(R.string.guidance_keep_steady, hints.update(moving, 6_000))
        assertEquals(R.string.guidance_keep_steady, hints.update(moving, 10_999))
        assertNull(hints.update(moving, 11_000))
        assertNull(hints.update(moving, 60_000)) // No repeated popup during the same motion episode.
        assertNull(hints.update(ready, 60_001))
        assertNull(hints.update(moving, 60_002))
        assertEquals(R.string.guidance_keep_steady, hints.update(moving, 66_002))
    }

    @Test fun movementMustBeContinuousEligibleAndInTheSameSensorFrame() {
        val moving = status(CaptureStatus.MOVING)
        val interruptions = CaptureStatus.entries.filter { it != CaptureStatus.MOVING }.map(::status) + listOf(
            moving.copy(resumed = false),
            moving.copy(visibility = moving.visibility.copy(covered = true)),
            moving.copy(lengthDraft = LengthDraft.open(2.0, LengthUnit.METERS)),
            moving.copy(measurement = moving.knownHeight.copy(endpoints = moving.knownHeight.endpoints.copy(latest = null))),
            moving.copy(cameraFailureVisible = true),
            moving.copy(camera = moving.camera.copy(ready = false)),
            moving.copy(camera = moving.camera.copy(zoom = moving.camera.zoom.copy(settled = false))),
            vertical.copy(measurement = vertical.knownHeight.copy(endpoints = vertical.knownHeight.endpoints.copy(latest = vertical.knownHeight.endpoints.latest!!.copy(
                quality = quality.copy(status = CaptureStatus.MOVING))))),
            moving.copy(measurement = moving.knownHeight.copy(endpoints = moving.knownHeight.endpoints.copy(latest = moving.knownHeight.endpoints.latest!!.copy(referenceFrameId = "new")))),
        )
        for (interrupted in interruptions) {
            val hints = MeasurementGuidance()
            assertNull(hints.update(moving, 0))
            assertNotEquals(R.string.guidance_keep_steady, hints.update(interrupted, 5_999))
            assertNull(hints.update(moving, 6_000))
            assertNull(hints.update(moving, 11_999))
            assertEquals(R.string.guidance_keep_steady, hints.update(moving, 12_000))
        }
    }

    @Test fun movementHintUsesAccessibilityTimeoutAndResetsOnRestartOrCaptureStageChange() {
        val moving = status(CaptureStatus.MOVING)
        for (reset in listOf(
            moving.copy(measurement = moving.knownHeight.copy(endpoints = moving.knownHeight.endpoints.copy(noticeId = 1))),
            moving.copy(measurement = moving.knownHeight.copy(endpoints = moving.knownHeight.endpoints.copy(stage = MeasurementStage.BOTTOM))),
        )) {
            val hints = MeasurementGuidance { 10_000L }
            assertNull(hints.update(moving, 0))
            assertEquals(R.string.guidance_keep_steady, hints.update(moving, 6_000))
            assertEquals(R.string.guidance_keep_steady, hints.update(moving, 15_999))
            assertNull(hints.update(moving, 16_000))
            assertNull(hints.update(reset, 16_001))
            assertNull(hints.update(reset, 22_000))
            assertEquals(R.string.guidance_keep_steady, hints.update(reset, 22_001))
        }
    }

    @Test fun movementHintDoesNotReplaceWorkflowCorrectionsOrNearVerticalRestriction() {
        val hints = MeasurementGuidance { 10_000L }
        val failed = status(CaptureStatus.MOVING).let { it.copy(measurement = it.knownHeight.copy(endpoints = it.knownHeight.endpoints.copy(notice = MeasurementNotice.AIM_BELOW_TOP, noticeId = 1))) }
        assertEquals(R.string.notice_below_top, hints.update(failed, 0))
        assertEquals(R.string.notice_below_top, hints.update(failed, 6_000))
        assertEquals(R.string.guidance_keep_steady, hints.update(failed, 10_000))
        assertEquals(R.string.guidance_near_vertical, hints.update(vertical, 10_001))
        assertNull(hints.update(status(CaptureStatus.MOVING), 10_002))
    }

    @Test fun nearVerticalMessagePersistsUntilLeavingTheRestrictedRangeAndCaptureRemainsBlocked() {
        val hints = MeasurementGuidance()
        assertTrue(ready.knownHeight.canCapture)
        assertFalse(vertical.knownHeight.canCapture)
        assertEquals(R.string.guidance_near_vertical, hints.update(vertical, 0))
        assertEquals(R.string.guidance_near_vertical, hints.update(vertical, 60_000))
        assertNull(hints.update(ready, 60_001))
        // Rejected captures do not replace the persistent angle restriction.
        val rejected = vertical.copy(measurement = vertical.knownHeight.copy(endpoints = vertical.knownHeight.endpoints.copy(notice = MeasurementNotice.NEAR_VERTICAL, noticeId = 1)))
        assertEquals(R.string.guidance_near_vertical, hints.update(rejected, 60_002))
    }

    @Test fun nearVerticalMessageIsHiddenDuringSuspensionAndHardwareRecovery() {
        val hints = MeasurementGuidance()
        assertEquals(R.string.guidance_near_vertical, hints.update(vertical, 0))
        assertNull(hints.update(vertical.copy(resumed = false), 1))
        assertNull(hints.update(vertical.copy(cameraFailureVisible = true), 2))
        assertEquals(R.string.guidance_near_vertical, hints.update(vertical, 3))
        assertNull(hints.update(ready, 4))
    }

    @Test fun restartStageChangesSuspensionAndHardwareRecoveryDiscardOldErrors() {
        for (changed in listOf(
            notice(MeasurementNotice.SMALL_SEPARATION).copy(resumed = false),
            notice(MeasurementNotice.SMALL_SEPARATION).copy(cameraFailureVisible = true),
            notice(MeasurementNotice.SMALL_SEPARATION).copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(notice = MeasurementNotice.SMALL_SEPARATION, noticeId = 1, stage = MeasurementStage.BOTTOM))),
            ready.copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(noticeId = 2))),
        )) {
            val hints = MeasurementGuidance()
            val failed = notice(MeasurementNotice.SMALL_SEPARATION)
            assertEquals(R.string.notice_small_separation, hints.update(failed, 0))
            assertNull(hints.update(changed, 1))
            val returned = failed.copy(measurement = failed.knownHeight.copy(endpoints = failed.knownHeight.endpoints.copy(noticeId = changed.knownHeight.endpoints.noticeId)))
            assertNull(hints.update(returned, 2))
            assertNull(hints.update(returned, 60_000))
        }
    }

    @Test fun eachWorkflowFailureHasAReadableLocalizedMessage() {
        for (reason in MeasurementNotice.entries) {
            assertEquals(noticeResource(reason), MeasurementGuidance().update(notice(reason), 0))
        }
    }

    @Test fun correctionExpiresOnceAndRepeatedReasonNeedsANewEvent() {
        val hints = MeasurementGuidance()
        val failed = notice(MeasurementNotice.AIM_BELOW_TOP).copy(acquisition = AcquisitionState(
            running = true, quality = quality.copy(status = CaptureStatus.MOVING)))
        assertEquals(R.string.notice_below_top, hints.update(failed, 0))
        assertEquals(R.string.notice_below_top, hints.update(failed, 800))
        assertEquals(R.string.notice_below_top, hints.update(failed, 4_999))
        assertNull(hints.update(failed, 5_000))
        assertNull(hints.update(failed, 10_000))
        assertEquals(R.string.notice_below_top, hints.update(failed.copy(
            measurement = failed.knownHeight.copy(endpoints = failed.knownHeight.endpoints.copy(noticeId = 2))), 10_001))
        assertEquals(R.string.notice_expired, hints.update(notice(MeasurementNotice.CAPTURE_EXPIRED, 3), 10_002))
    }

    @Test fun onlyNewLostProgressNoticeWaitsForResumptionAndCannotResurfaceAgain() {
        val hints = MeasurementGuidance()
        val reset = notice(MeasurementNotice.ACQUISITION_SUSPENDED)
        assertNull(hints.update(reset.copy(resumed = false), 0))
        assertNull(hints.update(reset.copy(resumed = false), 10_000))
        assertEquals(R.string.notice_acquisition_suspended, hints.update(reset, 10_001))
        assertNull(hints.update(reset, 15_001))
        assertNull(hints.update(reset.copy(resumed = false), 16_000))
        assertNull(hints.update(reset, 17_000))
    }

    @Test fun alignmentIsSilentWhileExistingCaptureGateStillBlocksIt() {
        val hints = MeasurementGuidance()
        for (bearing in listOf(-1.0, 1.0)) {
            val misaligned = ready.copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(top = observation.copy(
                direction = ViewingDirection(0.0, bearing, 0.2)), stage = MeasurementStage.BOTTOM)))
            assertFalse(misaligned.knownHeight.canCapture)
            assertNull(hints.update(misaligned, 0))
            assertNull(hints.update(misaligned, 10_000))
            assertEquals(R.string.notice_align, hints.update(misaligned.copy(measurement = misaligned.knownHeight.copy(endpoints = misaligned.knownHeight.endpoints.copy(notice = MeasurementNotice.ALIGN_WITH_TOP, noticeId = if (bearing < 0) 1 else 2))), 10_001))
            assertNull(hints.update(ready, 10_002))
        }
    }

    @Test fun accessibilityCanExtendCorrectionsAndCompletedResultsSuppressAllGuidance() {
        val hints = MeasurementGuidance { 10_000L }
        val correction = notice(MeasurementNotice.SMALL_SEPARATION)
        assertEquals(R.string.notice_small_separation, hints.update(correction, 0))
        assertEquals(R.string.notice_small_separation, hints.update(correction, 9_999))
        assertNull(hints.update(correction, 10_000))
        val result = com.malagel.viewy.domain.KnownHeightDistance.estimate(2.0,
            ViewingDirection(1.0, 0.0, 0.5), ViewingDirection(1.0, 0.0, 0.0)) as com.malagel.viewy.domain.KnownHeightResult.Estimate
        val completed = vertical.copy(measurement = vertical.knownHeight.copy(endpoints = vertical.knownHeight.endpoints.copy(stage = MeasurementStage.RESULT, notice = MeasurementNotice.CAMERA_INTERRUPTED, noticeId = 2), result = result))
        assertNull(hints.update(completed, 10_001))
        assertNull(hints.update(completed, 20_000))
    }
}
