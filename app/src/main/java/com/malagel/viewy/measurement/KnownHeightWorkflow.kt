package com.malagel.viewy.measurement

import com.malagel.viewy.domain.DistanceFailureReason
import com.malagel.viewy.domain.KnownHeightDistance
import com.malagel.viewy.domain.KnownHeightResult
import com.malagel.viewy.orientation.AcquisitionPolicy

data class KnownHeightState(
    val heightMeters: Double? = null,
    override val endpoints: EndpointCaptureState = EndpointCaptureState(),
    override val result: KnownHeightResult.Estimate? = null,
    override val completion: MeasurementCompletion? = null,
) : VerticalLengthSnapshot<KnownHeightResult.Estimate> {
    override val inputMeters: Double? get() = heightMeters
}

internal class KnownHeightWorkflow(policy: AcquisitionPolicy = AcquisitionPolicy()) :
    VerticalLengthWorkflow<KnownHeightState, KnownHeightResult.Estimate>(policy, ::KnownHeightState, { height, top, bottom ->
        when (val estimate = KnownHeightDistance.estimate(height, top, bottom)) {
            is KnownHeightResult.Failure -> rejectedVerticalEstimate(estimate.reason == DistanceFailureReason.REVERSED_ENDPOINTS)
            is KnownHeightResult.Estimate -> assessVerticalEstimate(estimate, estimate.diagnostics.elevationSeparationRadians)
        }
    }) {
    fun setHeight(meters: Double) = setLength(meters)
    fun correctCompletedHeight(meters: Double): Boolean = correctCompletedLength(meters)
}
