package com.malagel.viewy.ui

import com.malagel.viewy.R
import com.malagel.viewy.measurement.KnownDistanceState
import com.malagel.viewy.orientation.elevationRadians

internal fun knownDistanceDiagnostics(state: MeasurementUiState, m: KnownDistanceState, f: DiagnosticFormatting): DiagnosticSection {
    val evidence = DiagnosticEndpoints(state, m.endpoints)
    val result = m.result.takeIf { evidence.comparable }
    val d = result?.diagnostics
    fun row(label: Int, value: DiagnosticText) = DiagnosticRow(label, value)
    val rows = buildList {
        add(row(R.string.diag_entered_distance, f.length(m.horizontalDistanceMeters)))
        addAll(evidence.captureRows(f))
        add(row(R.string.diag_top_elevation, f.degrees(d?.topElevationRadians ?: evidence.top?.direction?.elevationRadians())))
        add(row(R.string.diag_bottom_elevation, f.degrees(d?.bottomElevationRadians ?: evidence.bottom?.direction?.elevationRadians())))
        add(row(R.string.diag_separation, f.degrees(d?.elevationSeparationRadians)))
        add(row(R.string.diag_bearing_difference, f.degrees(d?.signedBearingDifferenceRadians)))
        add(row(R.string.diag_alignment_error, f.degrees(d?.alignmentErrorRadians)))
        addAll(evidence.qualityRows(f))
        add(row(R.string.result_estimated_height, f.length(result?.heightMeters)))
        add(row(R.string.diag_height_top_sensitivity, f.sensitivity(d?.topSensitivityMetersPerRadian)))
        add(row(R.string.diag_height_bottom_sensitivity, f.sensitivity(d?.bottomSensitivityMetersPerRadian)))
        add(row(R.string.diag_height_distance_sensitivity, f.lengthRatio(d?.distanceSensitivity)))
        add(row(R.string.diag_uncertainty, f.text(R.string.diag_unquantified)))
    }
    return DiagnosticSection(R.string.known_distance_method, rows, R.string.diag_height_method_limits)
}
