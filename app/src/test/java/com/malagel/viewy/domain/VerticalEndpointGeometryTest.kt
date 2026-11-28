package com.malagel.viewy.domain

import com.malagel.viewy.domain.VerticalEndpointGeometry.Failure
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Test

class VerticalEndpointGeometryTest {
    private val level = ViewingDirection(1.0, 0.0, 0.0)

    @Test fun independentlyScaledRaysYieldSlopesAndAngles() {
        val largest = Double.MAX_VALUE
        val smallest = Double.MIN_VALUE
        val result = resolve(
            ViewingDirection(largest, largest, largest),
            ViewingDirection(0.0, smallest, -smallest),
        )
        val topSlope = 1.0 / sqrt(2.0)
        assertEquals(topSlope, result.topSlope, 1e-15)
        assertEquals(-1.0, result.bottomSlope, 0.0)
        assertEquals(topSlope + 1.0, result.slopeDifference, 1e-15)
        assertEquals(atan(topSlope), result.topElevationRadians, 1e-15)
        assertEquals(-PI / 4.0, result.bottomElevationRadians, 1e-15)
        assertEquals(atan(topSlope) + PI / 4.0, result.elevationSeparationRadians, 1e-15)
        assertEquals(-PI / 4.0, result.signedBearingDifferenceRadians, 1e-15)
    }

    @Test fun signedBearingWrapsAcrossTheBranchCutInBothDirections() {
        val degree = PI / 180.0
        for (sign in listOf(-1.0, 1.0)) {
            val topBearing = -sign * 179.0 * degree
            val bottomBearing = sign * 179.0 * degree
            val result = resolve(
                ViewingDirection(cos(topBearing), sin(topBearing), 0.2),
                ViewingDirection(cos(bottomBearing), sin(bottomBearing), 0.0),
            )
            assertEquals(sign * 2.0 * degree, result.signedBearingDifferenceRadians, 1e-14)
        }
    }

    @Test fun nearVerticalSeparationSurvivesBothElevationsRoundingToThePole() {
        val result = resolve(ViewingDirection(0.0, 1e-160, 2.0), ViewingDirection(2e-160, 0.0, 2.0))
        assertEquals(PI / 2.0, result.topElevationRadians, 0.0)
        assertEquals(PI / 2.0, result.bottomElevationRadians, 0.0)
        assertEquals(5e-161, result.elevationSeparationRadians, 1e-174)
        assertEquals(PI / 2.0, result.signedBearingDifferenceRadians, 0.0)
    }

    @Test fun bearingUsesOriginalComponentsEvenWhenScalingLosesOne() {
        val top = ViewingDirection(2e-308, Double.MIN_VALUE, 2.0)
        val result = resolve(top, level)
        // Here atan(y/x) is indistinguishable from y/x, but the scaled y rounds to zero.
        assertEquals(top.y / top.x, result.signedBearingDifferenceRadians, 1e-30)
    }

    @Test fun invalidDirectionsTakePrecedenceOverUndefinedBearing() {
        val vertical = ViewingDirection(-0.0, 0.0, 1.0)
        for (invalid in listOf(ViewingDirection(0.0, 0.0, 0.0), ViewingDirection(Double.NaN, 0.0, 1.0))) {
            assertEquals(Failure.INVALID_DIRECTION, VerticalEndpointGeometry.resolve(invalid, vertical))
            assertEquals(Failure.INVALID_DIRECTION, VerticalEndpointGeometry.resolve(vertical, invalid))
        }
        assertEquals(Failure.UNDEFINED_HORIZONTAL_BEARING, VerticalEndpointGeometry.resolve(vertical, level))
        assertEquals(Failure.UNDEFINED_HORIZONTAL_BEARING, VerticalEndpointGeometry.resolve(level, vertical))
    }

    @Test fun nonVerticalRaysWithUnrepresentableSlopeDifferenceHaveANumericFailure() {
        val scaledHorizontalUnderflows = ViewingDirection(Double.MIN_VALUE, 0.0, Double.MAX_VALUE)
        assertEquals(
            Failure.NON_FINITE_SLOPE_DIFFERENCE,
            VerticalEndpointGeometry.resolve(scaledHorizontalUnderflows, level),
        )
        assertEquals(
            Failure.NON_FINITE_SLOPE_DIFFERENCE,
            VerticalEndpointGeometry.resolve(ViewingDirection(1e-308, 0.0, 1.0), ViewingDirection(1e-308, 0.0, -1.0)),
        )
    }

    @Test fun slopeResolutionBoundaryIsInclusiveAndCheckedBeforeOrdering() {
        val limit = 32.0 * Math.ulp(1.0)
        for (slope in listOf(-limit, 0.0, limit)) {
            assertEquals(
                Failure.DEGENERATE_ELEVATIONS,
                VerticalEndpointGeometry.resolve(ViewingDirection(1.0, 0.0, slope), level),
            )
        }
        val aboveLimit = Math.nextUp(limit)
        assertEquals(aboveLimit, resolve(ViewingDirection(1.0, 0.0, aboveLimit), level).slopeDifference, 0.0)
        assertEquals(
            Failure.REVERSED_ENDPOINTS,
            VerticalEndpointGeometry.resolve(ViewingDirection(1.0, 0.0, -aboveLimit), level),
        )
    }

    private fun resolve(top: ViewingDirection, bottom: ViewingDirection) =
        VerticalEndpointGeometry.resolve(top, bottom) as VerticalEndpointGeometry.Resolved
}
