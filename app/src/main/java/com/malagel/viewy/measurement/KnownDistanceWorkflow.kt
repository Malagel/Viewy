package com.malagel.viewy.measurement

import com.malagel.viewy.domain.HeightFailureReason
import com.malagel.viewy.domain.KnownDistanceHeight
import com.malagel.viewy.domain.KnownDistanceResult
import com.malagel.viewy.orientation.AcquisitionPolicy

data class KnownDistanceState(
    val horizontalDistanceMeters: Double? = null,
    override val endpoints: EndpointCaptureState = EndpointCaptureState(),
    override val result: KnownDistanceResult.Estimate? = null,
    override val completion: MeasurementCompletion? = null,
) : VerticalLengthSnapshot<KnownDistanceResult.Estimate> {
    override val inputMeters: Double? get() = horizontalDistanceMeters
}

internal class KnownDistanceWorkflow(policy: AcquisitionPolicy = AcquisitionPolicy()) :
    VerticalLengthWorkflow<KnownDistanceState, KnownDistanceResult.Estimate>(policy, ::KnownDistanceState, { distance, top, bottom ->
        when (val estimate = KnownDistanceHeight.estimate(distance, top, bottom)) {
            is KnownDistanceResult.Failure -> rejectedVerticalEstimate(estimate.reason == HeightFailureReason.REVERSED_ENDPOINTS)
            is KnownDistanceResult.Estimate -> assessVerticalEstimate(estimate, estimate.diagnostics.elevationSeparationRadians)
        }
    })
