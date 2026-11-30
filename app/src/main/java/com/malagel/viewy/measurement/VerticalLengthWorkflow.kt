package com.malagel.viewy.measurement

import com.malagel.viewy.domain.ViewingDirection
import com.malagel.viewy.orientation.AcquisitionPolicy
import com.malagel.viewy.orientation.CaptureResult
import com.malagel.viewy.orientation.OrientationObservation

/** Common state for the two reciprocal, fixed-camera vertical endpoint methods. */
interface VerticalLengthSnapshot<out R : Any> : EndpointMeasurementSnapshot {
    val inputMeters: Double?
    val result: R?
    val completion: MeasurementCompletion?
    override val completed: Boolean get() = result != null
    override val cameraUse: CameraUse get() = CameraUse(inputMeters != null && !completed, true, endpoints.top != null || completed)
    override val lengthInput: LengthInput get() = LengthInput(inputMeters)
    override val canCapture: Boolean get() = inputMeters != null && !completed && endpoints.canCapture
    override val back: MeasurementBack get() = when {
        completed -> MeasurementBack.RESTART
        inputMeters != null -> MeasurementBack.RETURN_TO_INPUT
        else -> MeasurementBack.LEAVE
    }
}

/** Owns the input and atomic correction; EndpointCapture still owns the capture rules and evidence. */
internal open class VerticalLengthWorkflow<S : VerticalLengthSnapshot<R>, R : Any>(
    policy: AcquisitionPolicy,
    private val snapshot: (Double?, EndpointCaptureState, R?, MeasurementCompletion?) -> S,
    private val assess: (Double, ViewingDirection, ViewingDirection) -> EndpointAssessment<R>,
) : MappedOrientationMeasurementSession {
    private val endpoints = EndpointCapture(policy)
    final override var state = snapshot(null, endpoints.state, null, null)
        private set

    override fun returnToInput() = clear()

    fun clear() {
        endpoints.clear()
        state = snapshot(null, endpoints.state, null, null)
    }

    protected fun setLength(meters: Double, notice: MeasurementNotice? = null) {
        require(isSupportedLength(meters))
        endpoints.restart(notice)
        state = snapshot(meters, endpoints.state, null, null)
    }

    override fun beginLengthEdit(): (Double) -> Boolean {
        val hadPendingCapture = state.endpoints.top != null && !state.completed
        return { meters ->
            if (state.completed) correctCompletedLength(meters)
            else if (!isSupportedLength(meters)) false
            else {
                if (meters != state.inputMeters) setLength(meters, MeasurementNotice.ACQUISITION_SUSPENDED.takeIf {
                    hadPendingCapture && state.endpoints.notice == MeasurementNotice.ACQUISITION_SUSPENDED
                })
                true
            }
        }
    }

    /** Recompute before publishing anything, keeping the original evidence and completion identity. */
    protected fun correctCompletedLength(meters: Double): Boolean {
        if (!isSupportedLength(meters) || !state.completed) return false
        if (meters == state.inputMeters) return true
        val (top, bottom) = endpoints.compatiblePair() ?: return false
        val result = assess(meters, top.direction, bottom.direction) as? EndpointAssessment.Accepted ?: return false
        state = snapshot(meters, state.endpoints, result.result, state.completion)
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
        state = snapshot(state.inputMeters, endpoints.state, null, null)
    }

    override fun restartOrientation() {
        endpoints.restartOrientation()
        state = snapshot(state.inputMeters, endpoints.state, null, null)
    }

    fun recaptureBottom() {
        if (state.endpoints.top == null) return
        endpoints.recaptureBottom()
        state = snapshot(state.inputMeters, endpoints.state, null, null)
    }

    override fun capture(reading: CaptureResult, nowNanos: Long) {
        val meters = state.inputMeters ?: return
        val result = endpoints.capture(reading, nowNanos) { top, bottom -> assess(meters, top.direction, bottom.direction) }
        if (result == null) syncEndpoints()
        else state = snapshot(meters, endpoints.state, result, MeasurementCompletion())
    }

    private fun syncEndpoints() {
        if (state.endpoints !== endpoints.state) {
            state = snapshot(state.inputMeters, endpoints.state, state.result, state.completion)
        }
    }
}

internal fun <R : Any> assessVerticalEstimate(estimate: R, separationRadians: Double): EndpointAssessment<R> =
    if (separationRadians < MeasurementPolicy.minimumSeparationRadians) {
        EndpointAssessment.Rejected(MeasurementNotice.SMALL_SEPARATION)
    } else EndpointAssessment.Accepted(estimate)

internal fun rejectedVerticalEstimate(reversedEndpoints: Boolean) = EndpointAssessment.Rejected(
    if (reversedEndpoints) MeasurementNotice.AIM_BELOW_TOP else MeasurementNotice.UNUSABLE_ENDPOINTS,
)
