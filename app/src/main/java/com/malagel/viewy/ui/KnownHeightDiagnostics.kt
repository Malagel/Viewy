package com.malagel.viewy.ui

import com.malagel.viewy.R
import com.malagel.viewy.domain.DistanceUncertainty
import com.malagel.viewy.measurement.KnownDistanceState
import com.malagel.viewy.measurement.KnownHeightState
import com.malagel.viewy.orientation.elevationRadians

internal data class MethodDiagnostics(val inputStatus: DiagnosticRow?, val details: DiagnosticSection)

internal fun methodDiagnostics(state: MeasurementUiState, f: DiagnosticFormatting): MethodDiagnostics? =
    when (val method = state.measurement) {
        is KnownHeightState -> MethodDiagnostics(
            DiagnosticRow(R.string.diag_valid_height, f.text(if (method.heightMeters?.let { it.isFinite() && it > 0 } == true)
                R.string.diag_yes else R.string.diag_no)),
            knownHeightDiagnostics(state, method, f),
        )
        is KnownDistanceState -> MethodDiagnostics(
            DiagnosticRow(R.string.diag_valid_distance, f.text(if (method.horizontalDistanceMeters?.let { it.isFinite() && it > 0 } == true)
                R.string.diag_yes else R.string.diag_no)),
            knownDistanceDiagnostics(state, method, f),
        )
        else -> null
    }

internal fun inactiveReason(state: MeasurementUiState): Int = when (state.measurement) {
    is KnownHeightState -> R.string.diag_inactive_height
    is KnownDistanceState -> R.string.diag_inactive_distance
    else -> R.string.diag_inactive
}

/** Method content stays independent of generic acquisition/camera sections; never reruns geometry. */
private fun knownHeightDiagnostics(state: MeasurementUiState, m: KnownHeightState, f: DiagnosticFormatting): DiagnosticSection {
    val evidence = DiagnosticEndpoints(state, m.endpoints)
    val result = m.result.takeIf { evidence.comparable }
    val d = result?.diagnostics
    fun row(label: Int, value: DiagnosticText) = DiagnosticRow(label, value)
    val rows = buildList {
        add(row(R.string.object_height, f.length(m.heightMeters)))
        addAll(evidence.captureRows(f))
        add(row(R.string.diag_top_elevation, f.degrees(d?.topElevationRadians ?: evidence.top?.direction?.elevationRadians())))
        add(row(R.string.diag_bottom_elevation, f.degrees(d?.bottomElevationRadians ?: evidence.bottom?.direction?.elevationRadians())))
        add(row(R.string.diag_separation, f.degrees(d?.elevationSeparationRadians)))
        add(row(R.string.diag_bearing_difference, f.degrees(d?.signedBearingDifferenceRadians)))
        add(row(R.string.diag_alignment_error, f.degrees(d?.alignmentErrorRadians)))
        addAll(evidence.qualityRows(f))
        add(row(R.string.diag_horizontal_distance, f.length(result?.horizontalDistanceMeters)))
        add(row(R.string.diag_top_sensitivity, f.sensitivity(d?.topSensitivityMetersPerRadian)))
        add(row(R.string.diag_bottom_sensitivity, f.sensitivity(d?.bottomSensitivityMetersPerRadian)))
        add(row(R.string.diag_uncertainty, f.text(when (result?.uncertainty) {
            is DistanceUncertainty.Bounded -> R.string.diag_conditional_bounds
            is DistanceUncertainty.Unbounded -> R.string.diag_unbounded
            DistanceUncertainty.NumericallyIndeterminate -> R.string.diag_indeterminate
            else -> R.string.diag_unquantified
        })))
    }
    return DiagnosticSection(R.string.known_height_method, rows, R.string.diag_method_limits)
}
