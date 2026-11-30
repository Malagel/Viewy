package com.malagel.viewy.ui

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.*
import com.malagel.viewy.measurement.*

/** Presentation supplied by the active method; the host owns layout, covers and transitions. */
internal data class MethodWorkspace(
    val subtitle: Int? = null,
    val instructionLabels: List<Int> = emptyList(),
    val instruction: Int? = null,
    val capture: CaptureAction? = null,
    val autoOpenWorkspace: Boolean = false,
    val openWorkspaceLabel: Int,
    val statusLabel: Int? = null,
    val lengthPrompt: LengthPromptSpec? = null,
    val editorLabels: LengthEditorLabels? = null,
    val result: ResultContent? = null,
    val viewfinder: @Composable BoxWithConstraintsScope.(ViewfinderHost) -> Unit,
)

internal data class CaptureAction(val label: Int, val restriction: String?, val invoke: () -> Unit)

internal data class ViewfinderHost(
    val compact: Boolean,
    val permission: CameraPermissionRecovery,
    val onPermission: () -> Unit,
    val onStatus: () -> Unit,
    val motion: WorkspacePresentation,
    val resultCovered: Boolean,
)

@Composable
internal fun methodWorkspace(
    measurement: MeasurementSnapshot?, state: MeasurementUiState, model: MeasurementViewModel,
    unit: LengthUnit, motion: WorkspacePresentation, onEditLength: () -> Unit,
): MethodWorkspace? = when (measurement) {
    is KnownHeightState -> key(state.methodActivationId) {
        verticalLengthWorkspace(measurement, knownHeightLabels, state, model, unit, motion, onEditLength)
    }
    is KnownDistanceState -> key(state.methodActivationId) {
        verticalLengthWorkspace(measurement, knownDistanceLabels, state, model, unit, motion, onEditLength)
    }
    else -> null
}
