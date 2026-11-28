package com.malagel.viewy.measurement

import com.malagel.viewy.domain.DistanceFailureReason
import com.malagel.viewy.domain.KnownHeightDistance
import com.malagel.viewy.domain.KnownHeightResult
import com.malagel.viewy.orientation.AcquisitionPolicy
import com.malagel.viewy.orientation.CaptureResult
import com.malagel.viewy.orientation.OrientationObservation

data class KnownHeightState(
    val heightMeters: Double? = null,
    override val endpoints: EndpointCaptureState = EndpointCaptureState(),
    val result: KnownHeightResult.Estimate? = null,
    val completion: MeasurementCompletion? = null,
) : EndpointMeasurementSnapshot {
    override val completed: Boolean get() = result != null
    override val cameraUse: CameraUse get() = CameraUse(heightMeters != null && !completed, true, endpoints.top != null || completed)
    override val lengthInput: LengthInput get() = LengthInput(heightMeters)
    override val canCapture: Boolean get() = heightMeters != null && !completed && endpoints.canCapture
    override val back: MeasurementBack get() = when {
        completed -> MeasurementBack.RESTART
        heightMeters != null -> MeasurementBack.RETURN_TO_INPUT
        else -> MeasurementBack.LEAVE
    }
}

/** Owns the known height and its estimate; the endpoint protocol owns capture evidence. */
internal class KnownHeightWorkflow(policy: AcquisitionPolicy = AcquisitionPolicy()) : MappedOrientationMeasurementSession {
    private val endpoints = EndpointCapture(policy)
    override var state = KnownHeightState()
        private set

    override fun returnToInput() = clear()

    fun clear() {
        endpoints.clear()
        state = KnownHeightState(endpoints = endpoints.state)
    }

    fun setHeight(meters: Double, notice: MeasurementNotice? = null) {
        require(isSupportedLength(meters))
        restart(notice)
        state = state.copy(heightMeters = meters)
    }

    override fun beginLengthEdit(): (Double) -> Boolean {
        val hadPendingCapture = state.endpoints.top != null && !state.completed
        return { meters ->
            if (state.completed) correctCompletedHeight(meters)
            else if (!isSupportedLength(meters)) false
            else {
                if (meters != state.heightMeters) setHeight(meters, MeasurementNotice.ACQUISITION_SUSPENDED.takeIf {
                    hadPendingCapture && state.endpoints.notice == MeasurementNotice.ACQUISITION_SUSPENDED
                })
                true
            }
        }
    }

    /** Atomic correction of completed evidence. Failure leaves the entire measurement untouched. */
    fun correctCompletedHeight(meters: Double): Boolean {
        if (!isSupportedLength(meters) || !state.completed) return false
        if (meters == state.heightMeters) return true
        val (top, bottom) = endpoints.compatiblePair() ?: return false
        val result = estimate(meters, top, bottom) as? KnownHeightResult.Estimate ?: return false
        if (result.separationTooSmall()) return false
        state = state.copy(heightMeters = meters, result = result)
        return true
    }

    fun cameraReady(ready: Boolean) = cameraReady(ready, intentionalSuspension = false)

    override fun cameraReady(ready: Boolean, intentionalSuspension: Boolean) {
        endpoints.cameraReady(ready, intentionalSuspension)
        syncEndpoints()
    }

    override fun update(observation: OrientationObservation?, frameId: String?, running: Boolean, nowNanos: Long) {
        endpoints.update(observation, frameId, running, nowNanos)
        syncEndpoints()
    }

    override fun restart() = restart(null)
    fun restart(notice: MeasurementNotice?) {
        endpoints.restart(notice)
        state = state.copy(endpoints = endpoints.state, result = null, completion = null)
    }

    override fun restartOrientation() {
        endpoints.restartOrientation()
        state = state.copy(endpoints = endpoints.state, result = null, completion = null)
    }

    fun recaptureBottom() {
        if (endpoints.state.top == null) return
        endpoints.recaptureBottom()
        state = state.copy(endpoints = endpoints.state, result = null, completion = null)
    }

    override fun capture(reading: CaptureResult, nowNanos: Long) {
        val meters = state.heightMeters ?: return
        val result = endpoints.capture(reading, nowNanos) { top, bottom ->
            when (val estimate = estimate(meters, top, bottom)) {
                is KnownHeightResult.Failure -> EndpointAssessment.Rejected(when (estimate.reason) {
                    DistanceFailureReason.REVERSED_ENDPOINTS -> MeasurementNotice.AIM_BELOW_TOP
                    else -> MeasurementNotice.UNUSABLE_ENDPOINTS
                })
                is KnownHeightResult.Estimate -> if (estimate.separationTooSmall()) {
                    EndpointAssessment.Rejected(MeasurementNotice.SMALL_SEPARATION)
                } else EndpointAssessment.Accepted(estimate)
            }
        }
        if (result == null) syncEndpoints()
        else state = state.copy(endpoints = endpoints.state, result = result, completion = MeasurementCompletion())
    }

    private fun syncEndpoints() {
        if (state.endpoints !== endpoints.state) state = state.copy(endpoints = endpoints.state)
    }

    private fun estimate(meters: Double, top: OrientationObservation, bottom: OrientationObservation) =
        KnownHeightDistance.estimate(meters, top.direction, bottom.direction)

    private fun KnownHeightResult.Estimate.separationTooSmall() =
        diagnostics.elevationSeparationRadians < MeasurementPolicy.minimumSeparationRadians
}
