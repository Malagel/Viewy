package com.malagel.viewy.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import com.malagel.viewy.R
import com.malagel.viewy.measurement.KnownHeightState
import com.malagel.viewy.measurement.LengthUnit

internal val knownHeightPromptSpec = LengthPromptSpec(
    icon = R.drawable.ic_height,
    title = R.string.height_prompt_title,
    description = R.string.height_prompt_description,
    action = R.string.enter_height,
)

internal val knownHeightEditorLabels = LengthEditorLabels(
    title = R.string.object_height,
    valueDescription = R.string.height_display,
    applyRejected = R.string.height_correction_failed,
)

@Composable
internal fun knownHeightWorkspace(
    measurement: KnownHeightState, state: MeasurementUiState, model: MeasurementViewModel,
    unit: LengthUnit, motion: WorkspacePresentation, onEditHeight: () -> Unit,
): MethodWorkspace {
    val meters = measurement.heightMeters
    val configured = meters != null
    var retainedMeters by remember { mutableStateOf(meters) }
    SideEffect { if (meters != null || !motion.retainCamera) retainedMeters = meters }
    val displayMeters = meters ?: retainedMeters.takeIf { motion.retainCamera }
    val locale = LocalLocale.current.platformLocale
    val estimate = measurement.result
    val completion = measurement.completion
    val result = if (estimate != null && completion != null && meters != null) {
        val formatter = remember(estimate.horizontalDistanceMeters, unit, locale) {
            ResultNumberFormatter.forDistance(estimate.horizontalDistanceMeters, unit, locale)
        }
        val height = lengthNumberText(meters, unit, locale)
        val separation = measurementNumberText(Math.toDegrees(estimate.diagnostics.elevationSeparationRadians), locale)
        ResultContent(
            identity = ResultIdentity(completion, estimate),
            primary = ResultPrimary(
                stringResource(R.string.result_horizontal_distance),
                stringResource(R.string.horizontal_result, "${formatter.finalText} ${formatter.unitLabel}"),
                formatter.layoutText, formatter.unitLabel, formatter::frameText,
            ),
            supportingRows = listOf(
                ResultSupportingRow.Action(stringResource(R.string.height_edit, height, unit.label), onEditHeight),
                ResultSupportingRow.Text(stringResource(R.string.result_elevation_difference, separation)),
            ),
            footer = stringResource(R.string.result_disclaimer),
        )
    } else null
    val instruction = stageInstruction(measurement, editing = false)
    return MethodWorkspace(
        subtitle = R.string.measurement_method_subtitle,
        instructionLabels = endpointInstructionLabels,
        instruction = instruction,
        capture = endpointCaptureAction(measurement.endpoints,
            activationAction(model, state.methodActivationId, model::captureOrientation)),
        autoOpenWorkspace = configured,
        openWorkspaceLabel = R.string.open_viewfinder,
        statusLabel = when {
            !configured -> R.string.known_height_method
            measurement.completed -> R.string.result_horizontal_distance
            else -> instruction
        },
        lengthPrompt = knownHeightPromptSpec,
        editorLabels = knownHeightEditorLabels,
        result = result,
    ) { host ->
        EndpointViewfinder(state, model, host, configured, displayMeters != null, measurement.completed,
            measurement.cameraUse.zoomLocked) { modifier ->
            if (displayMeters != null) {
                val number = lengthLabelText(unit.fromMeters(displayMeters), locale)
                val description = stringResource(R.string.height_edit, number, unit.label)
                PreviewLengthControl(state.previewLengthEditVisible, number, unit.label, description, R.string.object_height,
                    "↕", host.compact, onEditHeight, modifier)
            }
        }
    }
}
