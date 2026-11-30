package com.malagel.viewy.domain

import kotlin.math.atan2
import org.junit.Assert.*
import org.junit.Test

class KnownDistanceHeightTest {
    private fun ray(slope: Double) = ViewingDirection(1.0, 0.0, slope)

    private fun estimate(distance: Double, top: Double, bottom: Double) =
        KnownDistanceHeight.estimate(distance, ray(top), ray(bottom)) as KnownDistanceResult.Estimate

    @Test fun endpointOffsetsDoNotRequireTheBaseOrCameraToBeAtAnyParticularElevation() {
        for ((top, bottom) in listOf(0.75 to 0.25, -0.25 to -0.75, 0.25 to -0.25, 0.5 to 0.0, 0.0 to -0.5)) {
            val result = estimate(40.0, top, bottom)
            assertEquals(20.0, result.heightMeters, 0.0)
            assertEquals(atan2(top, 1.0), result.diagnostics.topElevationRadians, 1e-15)
            assertEquals(atan2(bottom, 1.0), result.diagnostics.bottomElevationRadians, 1e-15)
            assertEquals(atan2(top, 1.0) - atan2(bottom, 1.0), result.diagnostics.elevationSeparationRadians, 1e-15)
        }
    }

    @Test fun directionsAreScaleIndependentAndBearingIsDiagnostic() {
        val result = KnownDistanceHeight.estimate(10.0,
            ViewingDirection(0.0, Double.MAX_VALUE, Double.MAX_VALUE),
            ViewingDirection(Double.MIN_VALUE, 0.0, 0.0)) as KnownDistanceResult.Estimate
        assertEquals(10.0, result.heightMeters, 0.0)
        assertEquals(Math.PI / 2.0, result.diagnostics.signedBearingDifferenceRadians, 1e-15)
        assertEquals(Math.PI / 2.0, result.diagnostics.alignmentErrorRadians, 1e-15)
    }

    @Test fun signedSensitivitiesUseTheHeightRelationship() {
        val d = estimate(40.0, 0.75, -0.25).diagnostics
        assertEquals(40.0 * (1.0 + 0.75 * 0.75), d.topSensitivityMetersPerRadian!!, 1e-12)
        assertEquals(-40.0 * (1.0 + 0.25 * 0.25), d.bottomSensitivityMetersPerRadian!!, 1e-12)
        assertEquals(1.0, d.distanceSensitivity, 1e-15)
        assertEquals(40.0 + 3.0 * d.distanceSensitivity, estimate(43.0, 0.75, -0.25).heightMeters, 1e-12)
    }

    @Test fun inversesAgreeForValidSharedGeometry() {
        for ((top, bottom) in listOf(0.75 to 0.25, -0.25 to -0.75, 0.3 to -0.7, 3.0 to 0.0)) {
            val distance = KnownHeightDistance.estimate(8.0, ray(top), ray(bottom)) as KnownHeightResult.Estimate
            val height = estimate(distance.horizontalDistanceMeters, top, bottom)
            assertEquals(8.0, height.heightMeters, 1e-13)
            assertEquals(distance.diagnostics.elevationSeparationRadians, height.diagnostics.elevationSeparationRadians, 0.0)
        }
    }

    @Test fun rejectsInvalidDistanceAndUnusableDirections() {
        fun fails(reason: HeightFailureReason, distance: Double = 1.0, top: ViewingDirection = ray(1.0), bottom: ViewingDirection = ray(0.0)) {
            assertEquals(KnownDistanceResult.Failure(reason), KnownDistanceHeight.estimate(distance, top, bottom))
        }
        for (invalid in listOf(0.0, -0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            fails(HeightFailureReason.INVALID_HORIZONTAL_DISTANCE, distance = invalid)
        }
        for (invalid in listOf(ViewingDirection(0.0, 0.0, 0.0), ViewingDirection(Double.NaN, 0.0, 1.0), ray(Double.POSITIVE_INFINITY))) {
            fails(HeightFailureReason.INVALID_DIRECTION, top = invalid)
            fails(HeightFailureReason.INVALID_DIRECTION, bottom = invalid)
        }
        fails(HeightFailureReason.UNDEFINED_HORIZONTAL_BEARING, top = ViewingDirection(0.0, 0.0, 1.0))
        fails(HeightFailureReason.UNDEFINED_HORIZONTAL_BEARING, bottom = ViewingDirection(0.0, 0.0, -1.0))
        fails(HeightFailureReason.REVERSED_ENDPOINTS, top = ray(-0.25))
        fails(HeightFailureReason.DEGENERATE_ELEVATIONS, top = ray(0.0))
        fails(HeightFailureReason.DEGENERATE_ELEVATIONS, top = ray(Math.ulp(1.0)))
        fails(HeightFailureReason.UNUSABLE_HEIGHT, distance = Double.MAX_VALUE, top = ray(2.0))
        fails(HeightFailureReason.UNUSABLE_HEIGHT, distance = Double.MIN_VALUE, top = ray(0.25))
        fails(HeightFailureReason.UNUSABLE_HEIGHT, top = ray(1e308), bottom = ray(-1e308))
    }

    @Test fun nearVerticalDirectionsUseSlopesEvenWhenTheElevationsRoundTogether() {
        val result = estimate(1e-200, 2e200, 1e200)
        assertEquals(result.diagnostics.topElevationRadians, result.diagnostics.bottomElevationRadians, 0.0)
        assertTrue(result.diagnostics.elevationSeparationRadians > 0.0)
        assertEquals(1.0, result.heightMeters, 1e-15)
        assertEquals(1.0, result.diagnostics.topSensitivityMetersPerRadian!! / 4e200, 1e-15)
        assertEquals(-1.0, result.diagnostics.bottomSensitivityMetersPerRadian!! / 1e200, 1e-15)
    }

    @Test fun overflowingSensitivityDoesNotInvalidateTheHeight() {
        val result = estimate(1.0, 1e200, 0.0)
        assertEquals(1e200, result.heightMeters, 1e185)
        assertNull(result.diagnostics.topSensitivityMetersPerRadian)
        assertEquals(-1.0, result.diagnostics.bottomSensitivityMetersPerRadian!!, 0.0)
    }
}
