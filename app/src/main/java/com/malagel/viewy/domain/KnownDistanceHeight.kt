package com.malagel.viewy.domain

import kotlin.math.abs
import kotlin.math.hypot

data class HeightDiagnostics(
    val topElevationRadians: Double,
    val bottomElevationRadians: Double,
    val elevationSeparationRadians: Double,
    /** Signed top minus bottom bearing, wrapped to [-PI, PI]; antipodal sign is ambiguous. */
    val signedBearingDifferenceRadians: Double,
    /** Signed first-order derivatives; null means the derivative overflowed. */
    val topSensitivityMetersPerRadian: Double?,
    val bottomSensitivityMetersPerRadian: Double?,
    /** Derivative of height with respect to horizontal distance, in meters per meter. */
    val distanceSensitivity: Double,
) {
    val alignmentErrorRadians: Double get() = abs(signedBearingDifferenceRadians)
}

enum class HeightFailureReason {
    INVALID_HORIZONTAL_DISTANCE,
    INVALID_DIRECTION,
    UNDEFINED_HORIZONTAL_BEARING,
    REVERSED_ENDPOINTS,
    DEGENERATE_ELEVATIONS,
    UNUSABLE_HEIGHT,
}

sealed interface KnownDistanceResult {
    data class Estimate(val heightMeters: Double, val diagnostics: HeightDiagnostics) : KnownDistanceResult
    data class Failure(val reason: HeightFailureReason) : KnownDistanceResult
}

/**
 * Estimates vertical separation from a stationary camera to two endpoints on one vertical line.
 * The input is horizontal distance to that line, not the slant range to either endpoint.
 * Bearing mismatch is diagnostic only here; the capture workflow enforces alignment.
 */
object KnownDistanceHeight {
    fun estimate(horizontalDistanceMeters: Double, top: ViewingDirection, bottom: ViewingDirection): KnownDistanceResult {
        if (!horizontalDistanceMeters.isFinite() || horizontalDistanceMeters <= 0.0) {
            return KnownDistanceResult.Failure(HeightFailureReason.INVALID_HORIZONTAL_DISTANCE)
        }
        val geometry = when (val resolved = VerticalEndpointGeometry.resolve(top, bottom)) {
            is VerticalEndpointGeometry.Resolved -> resolved
            is VerticalEndpointGeometry.Failure -> return KnownDistanceResult.Failure(when (resolved) {
                VerticalEndpointGeometry.Failure.INVALID_DIRECTION -> HeightFailureReason.INVALID_DIRECTION
                VerticalEndpointGeometry.Failure.UNDEFINED_HORIZONTAL_BEARING -> HeightFailureReason.UNDEFINED_HORIZONTAL_BEARING
                VerticalEndpointGeometry.Failure.NON_FINITE_SLOPE_DIFFERENCE -> HeightFailureReason.UNUSABLE_HEIGHT
                VerticalEndpointGeometry.Failure.DEGENERATE_ELEVATIONS -> HeightFailureReason.DEGENERATE_ELEVATIONS
                VerticalEndpointGeometry.Failure.REVERSED_ENDPOINTS -> HeightFailureReason.REVERSED_ENDPOINTS
            })
        }
        val height = horizontalDistanceMeters * geometry.slopeDifference
        if (!height.isFinite() || height <= 0.0) return KnownDistanceResult.Failure(HeightFailureReason.UNUSABLE_HEIGHT)
        return KnownDistanceResult.Estimate(height, HeightDiagnostics(
            geometry.topElevationRadians,
            geometry.bottomElevationRadians,
            geometry.elevationSeparationRadians,
            geometry.signedBearingDifferenceRadians,
            angularSensitivity(horizontalDistanceMeters, geometry.topSlope),
            angularSensitivity(-horizontalDistanceMeters, geometry.bottomSlope),
            geometry.slopeDifference,
        ))
    }

    private fun angularSensitivity(signedDistance: Double, slope: Double): Double? {
        val secant = hypot(1.0, slope)
        // Multiply by distance before the second secant factor: secant² can overflow on its own.
        return ((signedDistance * secant) * secant).takeIf { it.isFinite() }
    }
}
