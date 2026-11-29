package com.malagel.viewy.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout

import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints

import androidx.compose.ui.unit.dp
import com.malagel.viewy.R
import com.malagel.viewy.camera.PreviewZoom
import com.malagel.viewy.measurement.Alignment as EndpointAlignment
import com.malagel.viewy.measurement.EndpointCaptureState


internal val endpointInstructionLabels = listOf(R.string.measurement_stage_top, R.string.measurement_stage_bottom)

@Composable
internal fun endpointCaptureAction(endpoints: EndpointCaptureState, onCapture: () -> Unit) = CaptureAction(
    if (endpoints.top == null) R.string.capture_top else R.string.capture_bottom,
    when (endpoints.alignment) {
        EndpointAlignment.TURN_LEFT -> stringResource(R.string.diag_left)
        EndpointAlignment.TURN_RIGHT -> stringResource(R.string.diag_right)
        else -> null
    },
    onCapture,
)

@Composable
internal fun BoxWithConstraintsScope.EndpointViewfinder(
    state: MeasurementUiState, model: MeasurementViewModel, host: ViewfinderHost,
    configured: Boolean, retainCamera: Boolean, completed: Boolean, zoomLocked: Boolean,
    inputControl: @Composable (Modifier) -> Unit,
) {
    val compact = host.compact
    val permissionRecovery = host.permission
    val permission = permissionRecovery.granted
    val workspaceMotion = host.motion
    val requestPermission = host.onPermission
    val activation = state.methodActivationId
    val onZoom: (Float) -> Unit = remember(model, activation) {
        { if (model.isCurrentActivation(activation)) model.requestZoom(it) }
    }

    val recoveryNeeded = state.recoveryVisible
    val recoveryInDialog = compact && recoveryNeeded
    if (retainCamera) {
        LivePreview(model, state, MaterialTheme.colorScheme.surfaceContainer, workspaceMotion,
            resultCovered = host.resultCovered)
        if (!completed) {

            PreviewControlFade(state.previewVisible && state.acquisition.running, Modifier.align(Alignment.Center)) {
                Reticle(Modifier.size(40.dp))
            }
            AlignmentChevrons(state.alignmentCue)
        }
    }
    if (!completed && (configured || retainCamera)) {
        val zoom = state.camera.zoom
        val zoomEditable = zoom.editable(state.camera.ready, zoomLocked)
        val zoomVisible = state.previewVisible
        PreviewControls(
            message = state.guidance.takeIf { configured && !recoveryNeeded },
            showRecoveryStatus = configured && recoveryInDialog,
            onStatus = host.onStatus,
            inputControl = { if (retainCamera) inputControl(Modifier) },
            zoomControl = { if (retainCamera) CameraZoomControl(zoom, zoomEditable, zoomVisible, onZoom, Modifier) },
        )
        if (configured && recoveryNeeded && !recoveryInDialog && permission && state.visibility.permissionGranted) {
            Surface(Modifier.fillMaxWidth().align(Alignment.BottomCenter), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RecoveryControls(state, permissionRecovery, requestPermission,
                        activationAction(model, state.methodActivationId, model::retryCamera),
                        activationAction(model, state.methodActivationId, model::restartOrientation))
                }
            }
        }
    }
    // Keep permission content composed through exit; it must not
    // disappear as soon as the live grant changes to true.
    PreviewControlFade(configured && !completed && !recoveryInDialog &&
        !permission && recoveryNeeded, Modifier.align(Alignment.BottomCenter)) {
        Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CameraPermissionControls(permissionRecovery.requesting, requestPermission)
            }
        }
    }
}

@Composable
internal fun RecoveryControls(
    state: MeasurementUiState, permission: CameraPermissionRecovery,
    onPermission: () -> Unit, onCameraRetry: () -> Unit, onOrientationRetry: () -> Unit,
) {
    PreviewControlFade(!permission.granted && state.recoveryVisible, Modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CameraPermissionControls(permission.requesting, onPermission)
        }
    }
    when {
        permission.granted && state.cameraFailureVisible && state.acquisitionEligible -> {
            Text(stringResource(state.camera.messageRes))
            TextButton(onClick = onCameraRetry) { Text(stringResource(R.string.camera_retry)) }
        }
        permission.granted && state.orientationFailureVisible -> {
            Text(stringResource(R.string.guidance_orientation))
            TextButton(onClick = onOrientationRetry) { Text(stringResource(R.string.orientation_retry)) }
        }
    }
}

@Composable
private fun CameraPermissionControls(requesting: Boolean, onPermission: () -> Unit) {
    Text(stringResource(R.string.camera_permission_explanation))
    TextButton(onClick = onPermission, enabled = !requesting,
        colors = ButtonDefaults.textButtonColors(disabledContentColor = MaterialTheme.colorScheme.primary)) {
        Text(stringResource(R.string.camera_permission_allow))
    }
}

private val guidanceMargin = 12.dp
private val guidanceTextInset = 14.dp

/** Stack zoom below the editor without taking space from the full-width bottom guidance. */
@Composable
internal fun PreviewControls(
    @StringRes message: Int?, showRecoveryStatus: Boolean, onStatus: () -> Unit,
    inputControl: @Composable () -> Unit, zoomControl: @Composable () -> Unit,
) {
    val text = message?.let { stringResource(it) }
    val textStyle = MaterialTheme.typography.bodyMedium
    val textMeasurer = rememberTextMeasurer()
    val statusLabel = stringResource(R.string.preview_status)
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val textWidth = constraints.maxWidth - with(density) {
            2 * (guidanceMargin.roundToPx() + guidanceTextInset.roundToPx())
        }
        val maxHintHeight = with(density) { (maxHeight / 2 - 54.dp).toPx() }
        val showStatus = showRecoveryStatus || (text != null && (textWidth <= 0 ||
            textMeasurer.measure(text, textStyle, constraints = Constraints(maxWidth = textWidth)).size.height > maxHintHeight))
        val notice: @Composable () -> Unit = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                if (showStatus) {
                    FilledTonalIconButton(onClick = onStatus,
                        modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = statusLabel }) {
                        Text("!")
                    }
                } else {
                    PreviewGuidance(message)
                }
            }
        }
        val topControls: @Composable () -> Unit = {
            Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                inputControl()
                zoomControl()
            }
        }
        Layout(contents = listOf(notice, topControls)) { (notices, controls), constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val guidance = notices.single().measure(loose)
            val top = controls.single().measure(loose.copy(maxHeight = loose.maxHeight - guidance.height))
            layout(guidance.width, constraints.maxHeight) {
                top.placeRelative(guidance.width - top.width, 0)
                guidance.place(0, constraints.maxHeight - guidance.height)
            }
        }
    }
}

/** Fade only presentation; guidance events, expiry and capture gates remain unchanged. */
@Composable
private fun PreviewGuidance(@StringRes message: Int?) {
    var retainedMessage by remember { mutableStateOf(message) }
    SideEffect { if (message != null) retainedMessage = message }
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(150)), exit = fadeOut(tween(150)),
    ) {
        (message ?: retainedMessage)?.let { displayed ->
            Surface(
                Modifier.padding(guidanceMargin).then(if (message == null) Modifier.clearAndSetSemantics {} else Modifier),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(stringResource(displayed), Modifier.padding(horizontal = guidanceTextInset, vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Retain outgoing controls visually while revoking touch, focus and accessibility immediately. */
@Composable
private fun PreviewControlFade(visible: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    val transition = updateTransition(visible, label = "Preview control visibility")
    transition.AnimatedVisibility(
        visible = { it }, modifier = modifier,
        enter = fadeIn(tween(CAMERA_FADE_MILLIS)),
        exit = fadeOut(tween(CAMERA_FADE_MILLIS)),
    ) {
        val blocked = !visible || transition.isRunning || transition.currentState != transition.targetState
        Box(Modifier.focusProperties { canFocus = !blocked }
            .then(if (blocked) Modifier.clearAndSetSemantics {} else Modifier)) {
            content()
            if (blocked) Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            })
        }
    }
}

@Composable
internal fun CameraZoomControl(
    zoom: PreviewZoom, zoomEditable: Boolean, previewVisible: Boolean,
    onZoom: (Float) -> Unit, modifier: Modifier,
) {
    // Retain only rendered zoom data, so unrelated sensor snapshots cannot update these controls.
    var retainedZoom by remember { mutableStateOf(zoom) }
    var retainedZoomEditable by remember { mutableStateOf(zoomEditable) }
    SideEffect {
        if (previewVisible) {
            retainedZoom = zoom
            retainedZoomEditable = zoomEditable
        }
    }
    PreviewControlFade(previewVisible, modifier) {
        // Keep the outgoing ratio and enabled appearance until its fade completes.
        ViewfinderZoomControl(
            zoom = if (previewVisible) zoom else retainedZoom,
            enabled = previewVisible && zoomEditable,
            appearsEnabled = if (previewVisible) zoomEditable else retainedZoomEditable,
            onZoom = onZoom,
        )
    }
}

@Composable
internal fun PreviewLengthControl(
    visible: Boolean, number: String, unit: String, description: String, @StringRes label: Int,
    symbol: String, compact: Boolean, onEdit: () -> Unit, modifier: Modifier,
) {
    PreviewControlFade(visible, modifier) {
        if (compact) LabeledIconButton(label, symbol, onEdit, description = description)
        else CameraLengthButton(number, unit, symbol, description, onEdit)
    }
}

@Composable
private fun CameraLengthButton(number: String, unit: String, symbol: String, description: String, onClick: () -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.padding(4.dp), contentAlignment = Alignment.TopEnd) {
        val fullLabelFits = remember(description, style, constraints.maxWidth, density) {
            measurer.measure(description, style, softWrap = false).size.width <=
                (constraints.maxWidth - with(density) { 32.dp.roundToPx() })
        }
        FilledTonalButton(
            onClick = onClick, shape = CircleShape,
            modifier = Modifier.widthIn(max = maxWidth).semantics { contentDescription = description },
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)),
        ) {
            if (fullLabelFits) {
                Text(description, Modifier.clearAndSetSemantics {}, maxLines = 1)
            } else {
                // Keep the quantity cue and unit readable; only the visible number may be shortened.
                Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(symbol)
                    Text(number, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(unit, maxLines = 1)
                }
            }
        }
    }
}


@Composable
private fun Reticle(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.reticle_description)
    Canvas(modifier.semantics { contentDescription = label }) {
        // Slightly fuller arms keep their outer footprint and leave space around the aiming dot.
        val tipInset = 0.125.dp.toPx()
        val gap = 5.5.dp.toPx()
        listOf(Color.Black to 2.25.dp.toPx(), Color.White to 1.25.dp.toPx()).forEach { (color, stroke) ->
            drawLine(color, Offset(center.x, tipInset), Offset(center.x, center.y - gap), stroke, StrokeCap.Round)
            drawLine(color, Offset(center.x, center.y + gap), Offset(center.x, size.height - tipInset), stroke, StrokeCap.Round)
            drawLine(color, Offset(tipInset, center.y), Offset(center.x - gap, center.y), stroke, StrokeCap.Round)
            drawLine(color, Offset(center.x + gap, center.y), Offset(size.width - tipInset, center.y), stroke, StrokeCap.Round)
        }
        drawCircle(Color.Black, radius = 1.75.dp.toPx(), center = center)
        drawCircle(Color.White, radius = 1.dp.toPx(), center = center)
    }
}
