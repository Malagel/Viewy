package com.malagel.viewy.measurement

import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.orientation.CaptureResult
import com.malagel.viewy.orientation.OrientationObservation

/** Camera requests are independent of the method's inputs and completion presentation. */
data class CameraUse(val requested: Boolean, val mappedOrientation: Boolean, val zoomLocked: Boolean)

data class LengthInput(val meters: Double?, val promptRequired: Boolean = meters == null)

enum class MeasurementBack { LEAVE, RESTART, RETURN_TO_INPUT }

interface MeasurementSnapshot {
    val completed: Boolean
    val cameraUse: CameraUse? get() = null
    val lengthInput: LengthInput? get() = null
    val canCapture: Boolean get() = false
    val back: MeasurementBack get() = MeasurementBack.LEAVE
}

internal interface MeasurementSession {
    val state: MeasurementSnapshot
    fun restart()
    fun returnToInput() = Unit
    fun beginLengthEdit(): ((Double) -> Boolean)? = null
}

internal interface CameraMeasurementSession : MeasurementSession {
    fun cameraReady(ready: Boolean, intentionalSuspension: Boolean)
}

/** Orientation mapped through the active camera; capture progression belongs to the method. */
internal interface MappedOrientationMeasurementSession : CameraMeasurementSession {
    fun update(observation: OrientationObservation?, frameId: String?, running: Boolean, nowNanos: Long)
    fun capture(reading: CaptureResult, nowNanos: Long)
    fun restartOrientation()
}

internal fun createMeasurementSession(method: MeasurementMethod): MeasurementSession = when (method) {
    MeasurementMethod.KNOWN_OBJECT_HEIGHT -> KnownHeightWorkflow()
    MeasurementMethod.KNOWN_DISTANCE -> KnownDistanceWorkflow()
}

/** Owns the active method and its one temporary length edit. Retained UI only sees snapshots. */
internal class ActiveMeasurement {
    var session: MeasurementSession? = null
        private set
    private var method: MeasurementMethod? = null
    private val editor = LengthEditor()
    private var applyEdit: ((Double) -> Boolean)? = null
    val draft: LengthDraft? get() = editor.draft
    val state: MeasurementSnapshot? get() = session?.state

    /** Detach before running cleanup: synchronous release callbacks must not reach either session. */
    fun select(next: MeasurementMethod?, onExit: () -> Unit = {}) {
        if (next == method) return
        cancelEdit()
        val leaving = session != null
        session = null
        method = null
        if (leaving) onExit()
        session = next?.let(::createMeasurementSession)
        method = next
    }

    fun openEdit(preference: LengthUnit) {
        if (draft != null) return
        val input = state?.lengthInput ?: return
        applyEdit = session?.beginLengthEdit() ?: return
        editor.open(input.meters, preference)
    }

    fun key(character: Char) = editor.key(character)
    fun backspace() = editor.backspace()
    fun switchUnit() = editor.switchUnit()
    fun preferenceChanged(unit: LengthUnit) = editor.preferenceChanged(unit)
    fun confirmEdit() {
        val apply = applyEdit ?: return
        if (editor.confirm(apply)) applyEdit = null
    }
    fun cancelEdit() { editor.cancel(); applyEdit = null }
}
