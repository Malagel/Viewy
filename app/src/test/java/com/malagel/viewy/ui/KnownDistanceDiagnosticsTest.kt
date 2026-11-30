package com.malagel.viewy.ui

import com.malagel.viewy.R
import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.domain.ViewingDirection
import com.malagel.viewy.measurement.KnownDistanceWorkflow
import com.malagel.viewy.measurement.LengthUnit
import com.malagel.viewy.measurement.MeasurementSelection
import com.malagel.viewy.orientation.*
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class KnownDistanceDiagnosticsTest {
    private val method = MeasurementMethod.KNOWN_DISTANCE
    private val selection = MeasurementSelection().browse(method.mode).activate(method)
    private val format = DiagnosticFormatting(LengthUnit.FEET, Locale.forLanguageTag("es-ES"))

    @Test fun diagnosticsUseRetainedEvidenceAndSignedHeightSpecificDerivatives() {
        val workflow = KnownDistanceWorkflow()
        assertTrue(workflow.beginLengthEdit()(30.48))
        workflow.cameraReady(true)
        val a = ViewingDirection(1.0, 0.0, 0.75)
        val b = ViewingDirection(1.0, 0.005, -0.25)
        for ((i, direction) in listOf(a, b).withIndex()) {
            val t = (2 + i) * 1_000_000_000L
            val observation = OrientationObservation(direction, t, "frame", OrientationSource.GAME_ROTATION_VECTOR,
                OrientationQuality(13, 480_000_000L, 0, 0.0, 0.0, 0.0, 3, CaptureStatus.READY), "camera")
            workflow.update(observation, observation.referenceFrameId, true, t)
            workflow.capture(CaptureResult.Captured(observation), t)
        }
        val state = MeasurementUiState(selection = selection, measurement = workflow.state, diagnosticsOpen = true)
        val methodRows = methodDiagnostics(state, format)!!
        val estimate = workflow.state.result!!
        val d = estimate.diagnostics
        val rows = methodRows.details.rows.associate { it.label to it.value }
        assertEquals(R.string.known_distance_method, methodRows.details.title)
        assertEquals(R.string.diag_height_method_limits, methodRows.details.explanation)
        assertEquals(format.text(R.string.diag_yes), methodRows.inputStatus!!.value)
        assertEquals(format.length(30.48), rows[R.string.diag_entered_distance])
        assertEquals(format.length(estimate.heightMeters), rows[R.string.result_estimated_height])
        assertEquals(format.degrees(d.topElevationRadians), rows[R.string.diag_top_elevation])
        assertEquals(format.degrees(d.bottomElevationRadians), rows[R.string.diag_bottom_elevation])
        assertEquals(format.degrees(d.elevationSeparationRadians), rows[R.string.diag_separation])
        assertEquals(format.degrees(d.signedBearingDifferenceRadians), rows[R.string.diag_bearing_difference])
        assertEquals(format.degrees(d.alignmentErrorRadians), rows[R.string.diag_alignment_error])
        assertEquals(DiagnosticText(R.string.diag_sensitivity, listOf("2,72708", "ft")), rows[R.string.diag_height_top_sensitivity])
        assertEquals(DiagnosticText(R.string.diag_sensitivity, listOf("-1,85441", "ft")), rows[R.string.diag_height_bottom_sensitivity])
        assertEquals(DiagnosticText(R.string.diag_length_ratio, listOf("0,999997", "ft")), rows[R.string.diag_height_distance_sensitivity])
        assertEquals(format.text(R.string.diag_unquantified), rows[R.string.diag_uncertainty])
        assertNull(rows[R.string.diag_horizontal_distance])
        assertNull(rows[R.string.diag_top_sensitivity])
        assertFalse(state.acquisitionEligible)

        val incomplete = state.copy(measurement = workflow.state.copy(endpoints = workflow.state.endpoints.copy(bottom = null)))
        val hiddenRows = methodDiagnostics(incomplete, format)!!.details.rows.associate { it.label to it.value }
        assertEquals(format.text(R.string.diag_unavailable), hiddenRows[R.string.result_estimated_height])
        assertEquals(format.text(R.string.diag_unavailable), hiddenRows[R.string.diag_height_distance_sensitivity])
    }

    @Test fun missingDistanceReportsTheCorrectAcquisitionPrerequisite() {
        val state = MeasurementUiState(selection = selection, measurement = KnownDistanceWorkflow().state)
        assertEquals(R.string.diag_inactive_distance, orientationReadiness(state))
        assertEquals(R.string.diag_inactive_distance, captureBlockReason(state, cameraPermission = true))
    }
}
