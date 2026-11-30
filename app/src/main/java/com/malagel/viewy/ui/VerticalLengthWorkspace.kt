package com.malagel.viewy.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import com.malagel.viewy.R
import com.malagel.viewy.measurement.KnownDistanceState
import com.malagel.viewy.measurement.KnownHeightState
import com.malagel.viewy.measurement.LengthUnit
import com.malagel.viewy.measurement.VerticalLengthSnapshot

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

internal val knownDistancePromptSpec = LengthPromptSpec(
    icon = R.drawable.ic_horizontal_distance,
    title = R.string.result_horizontal_distance,
    description = R.string.distance_prompt_description,
    action = R.string.enter_distance,
)

internal val knownDistanceEditorLabels = LengthEditorLabels(
    title = R.string.result_horizontal_distance,
    valueDescription = R.string.distance_display,
    applyRejected = R.string.distance_correction_failed,
)

internal data class VerticalLengthLabels(
    val method: Int,
    val subtitle: Int,
    val prompt: LengthPromptSpec,
    val editor: LengthEditorLabels,
    val editAction: Int,
    val inputSymbol: String,
    val resultTitle: Int,
    val resultDescription: Int,
)

internal val knownHeightLabels = VerticalLengthLabels(
    R.string.known_height_method, R.string.measurement_method_subtitle,
    knownHeightPromptSpec, knownHeightEditorLabels, R.string.height_edit, "↕",
    R.string.result_horizontal_distance, R.string.horizontal_result,
)

internal val knownDistanceLabels = VerticalLengthLabels(
    R.string.known_distance_method, R.string.known_distance_subtitle,
    knownDistancePromptSpec, knownDistanceEditorLabels, R.string.horizontal_distance_edit, "↔",
    R.string.result_estimated_height, R.string.height_result,
)

@Composable
internal fun verticalLengthWorkspace(
    measurement: VerticalLengthSnapshot<*>, labels: VerticalLengthLabels,
    state: MeasurementUiState, model: MeasurementViewModel,
    unit: LengthUnit, motion: WorkspacePresentation, onEditLength: () -> Unit,
): MethodWorkspace {
    val meters = measurement.inputMeters
    val configured = meters != null
    var retainedMeters by remember { mutableStateOf(meters) }
    SideEffect { if (meters != null || !motion.retainCamera) retainedMeters = meters }
    val displayMeters = meters ?: retainedMeters.takeIf { motion.retainCamera }
    val locale = LocalLocale.current.platformLocale
    val result = verticalLengthResult(measurement, labels, unit, onEditLength)
    val instruction = stageInstruction(measurement, editing = false)
    return MethodWorkspace(
        subtitle = labels.subtitle,
        instructionLabels = endpointInstructionLabels,
        instruction = instruction,
        capture = endpointCaptureAction(measurement.endpoints,
            activationAction(model, state.methodActivationId, model::captureOrientation)),
        autoOpenWorkspace = configured,
        openWorkspaceLabel = R.string.open_viewfinder,
        statusLabel = when {
            !configured -> labels.method
            measurement.completed -> labels.resultTitle
            else -> instruction
        },
        lengthPrompt = labels.prompt,
        editorLabels = labels.editor,
        result = result,
    ) { host ->
        EndpointViewfinder(state, model, host, configured, displayMeters != null, measurement.completed,
            measurement.cameraUse.zoomLocked) { modifier ->
            if (displayMeters != null) {
                val number = lengthLabelText(unit.fromMeters(displayMeters), locale)
                val description = stringResource(labels.editAction, number, unit.label)
                PreviewLengthControl(state.previewLengthEditVisible, number, unit.label, description, labels.editor.title,
                    labels.inputSymbol, host.compact, onEditLength, modifier)
            }
        }
    }
}

@Composable
internal fun verticalLengthResult(
    measurement: VerticalLengthSnapshot<*>, labels: VerticalLengthLabels, unit: LengthUnit, onEditLength: () -> Unit,
): ResultContent? {
    val meters = measurement.inputMeters ?: return null
    val completion = measurement.completion ?: return null
    val revision = measurement.result ?: return null
    val locale = LocalLocale.current.platformLocale
    val (formatter, separationRadians) = when (measurement) {
        is KnownHeightState -> {
            val estimate = measurement.result ?: return null
            remember(estimate.horizontalDistanceMeters, unit, locale) {
                ResultNumberFormatter.forDistance(estimate.horizontalDistanceMeters, unit, locale)
            } to estimate.diagnostics.elevationSeparationRadians
        }
        is KnownDistanceState -> {
            val estimate = measurement.result ?: return null
            remember(estimate.heightMeters, unit, locale) {
                ResultNumberFormatter.forLength(estimate.heightMeters, unit, locale)
            } to estimate.diagnostics.elevationSeparationRadians
        }
        else -> return null
    }
    val input = lengthNumberText(meters, unit, locale)
    val separation = measurementNumberText(Math.toDegrees(separationRadians), locale)
    return ResultContent(
        identity = ResultIdentity(completion, revision),
        primary = ResultPrimary(
            stringResource(labels.resultTitle),
            stringResource(labels.resultDescription, "${formatter.finalText} ${formatter.unitLabel}"),
            formatter.layoutText, formatter.unitLabel, formatter::frameText,
        ),
        supportingRows = listOf(
            ResultSupportingRow.Action(stringResource(labels.editAction, input, unit.label), onEditLength),
            ResultSupportingRow.Text(stringResource(R.string.result_elevation_difference, separation)),
        ),
        footer = stringResource(R.string.result_disclaimer),
    )
}
