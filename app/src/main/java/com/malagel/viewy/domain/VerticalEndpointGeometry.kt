package com.malagel.viewy.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

/** A direction in a shared gravity-aligned frame: Z is up, X/Y are horizontal.
 * Magnitude is irrelevant. Sensor/camera frame conversion belongs to the caller.
 */
data class ViewingDirection(val x: Double, val y: Double, val z: Double)

/** Geometry shared by calculations for two ordered endpoints on a vertical line. */
internal sealed interface VerticalEndpointGeometry {
    data class Resolved(
        val topSlope: Double,
        val bottomSlope: Double,
        val slopeDifference: Double,
        val topElevationRadians: Double,
        val bottomElevationRadians: Double,
        val elevationSeparationRadians: Double,
        /** Signed top minus bottom bearing, wrapped to [-PI, PI]; antipodal sign is ambiguous. */
        val signedBearingDifferenceRadians: Double,
    ) : VerticalEndpointGeometry

    enum class Failure : VerticalEndpointGeometry {
        INVALID_DIRECTION,
        UNDEFINED_HORIZONTAL_BEARING,
        NON_FINITE_SLOPE_DIFFERENCE,
        DEGENERATE_ELEVATIONS,
        REVERSED_ENDPOINTS,
    }

    companion object {
        // Floating-point resolution guard, not a calibrated measurement quality threshold.
        private val resolution = 32.0 * Math.ulp(1.0)

        fun resolve(top: ViewingDirection, bottom: ViewingDirection): VerticalEndpointGeometry {
            val topRay = normalize(top) ?: return Failure.INVALID_DIRECTION
            val bottomRay = normalize(bottom) ?: return Failure.INVALID_DIRECTION
            if ((top.x == 0.0 && top.y == 0.0) || (bottom.x == 0.0 && bottom.y == 0.0)) {
                return Failure.UNDEFINED_HORIZONTAL_BEARING
            }
            val topHorizontal = topRay.horizontal
            val bottomHorizontal = bottomRay.horizontal
            val topSlope = topRay.z / topHorizontal
            val bottomSlope = bottomRay.z / bottomHorizontal
            val difference = topSlope - bottomSlope
            if (!difference.isFinite()) return Failure.NON_FINITE_SLOPE_DIFFERENCE
            if (abs(difference) <= resolution * max(1.0, max(abs(topSlope), abs(bottomSlope)))) {
                return Failure.DEGENERATE_ELEVATIONS
            }
            if (difference < 0.0) return Failure.REVERSED_ENDPOINTS

            // Bearing depends only on the original horizontal components, however small.
            val bearingDelta = atan2(top.y, top.x) - atan2(bottom.y, bottom.x)
            val wrappedDelta = when {
                bearingDelta > PI -> bearingDelta - 2.0 * PI
                bearingDelta < -PI -> bearingDelta + 2.0 * PI
                else -> bearingDelta
            }
            return Resolved(
                topSlope,
                bottomSlope,
                difference,
                atan2(topRay.z, topHorizontal),
                atan2(bottomRay.z, bottomHorizontal),
                // Avoid subtracting elevations that may both round to +/-PI/2.
                atan2(
                    topRay.z * bottomHorizontal - topHorizontal * bottomRay.z,
                    topHorizontal * bottomHorizontal + topRay.z * bottomRay.z,
                ),
                wrappedDelta,
            )
        }

        private data class Ray(val x: Double, val y: Double, val z: Double) {
            val horizontal: Double get() = hypot(x, y)
        }

        private fun normalize(direction: ViewingDirection): Ray? {
            val (x, y, z) = direction
            if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return null
            val scale = max(abs(x), max(abs(y), abs(z)))
            if (scale == 0.0) return null
            // Scaling by the largest component avoids norm overflow/underflow; unit length is unnecessary.
            return Ray(x / scale, y / scale, z / scale)
        }
    }
}
