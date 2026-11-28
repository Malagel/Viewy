package com.malagel.viewy.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.malagel.viewy.R
import com.malagel.viewy.measurement.LengthUnit

@Composable
fun ViewyScreen(
    state: MeasurementUiState, model: MeasurementViewModel, unit: LengthUnit, onSettings: () -> Unit,
    diagnosticsEnabled: Boolean, settingsOpen: Boolean, settingsContent: @Composable (backdropOnly: Boolean, interactive: Boolean) -> Unit,
    animateHomeEntry: Boolean = false,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val owner = LocalLifecycleOwner.current
    val permissionSaver = remember(context) {
        listSaver<CameraPermissionRecovery, Boolean>(
            save = { listOf(it.requesting, it.needsSettings) },
            restore = { CameraPermissionRecovery(
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
                requesting = it[0], needsSettings = it[1],
            ) },
        )
    }
    var permissionRecovery by rememberSaveable(stateSaver = permissionSaver) {
        mutableStateOf(CameraPermissionRecovery(
            granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED))
    }
    val activation = state.methodActivationId
    val permission = permissionRecovery.granted
    val editing = state.lengthDraft != null
    val requestedCover = workspaceCover(state.inputPromptRequired, editing)
    var outgoingCover by remember(model, state.methodActivationId) { mutableStateOf(requestedCover) }
    SideEffect { if (state.selection.activeMethod != null) outgoingCover = requestedCover }
    // Method exit has its own whole-screen transition; do not also navigate its workspace.
    val coverTarget = if (state.selection.activeMethod != null) requestedCover else outgoingCover
    val coverTransition = key(state.methodActivationId) { updateTransition(coverTarget, label = "Workspace cover") }
    val workspaceMotion = workspacePresentation(coverTransition.currentState, coverTransition.targetState, coverTransition.isRunning)
    val editorBlocks = workspaceMotion.editorBlocks
    var retainedDraft by remember(model, state.methodActivationId) { mutableStateOf(state.lengthDraft) }
    SideEffect { state.lengthDraft?.let { retainedDraft = it } }
    var showWorkspace by rememberSaveable(activation) { mutableStateOf(false) }
    var showStatus by rememberSaveable(activation) { mutableStateOf(false) }
    var statusSnapshot by remember(activation) { mutableStateOf<MeasurementUiState?>(null) }
    val diagnosticsOpen = state.diagnosticsOpen && diagnosticsEnabled && !settingsOpen
    val overlayTarget = screenOverlay(settingsOpen, diagnosticsOpen)
    val overlayTransition = updateTransition(overlayTarget, label = "Full-screen destination")
    var retainedOverlay by remember { mutableStateOf(overlayTarget) }
    SideEffect { if (overlayTarget != ScreenOverlay.NONE) retainedOverlay = overlayTarget }
    val overlay = overlayPresentation(overlayTransition.currentState, overlayTransition.targetState, overlayTransition.isRunning, retainedOverlay)
    LaunchedEffect(diagnosticsEnabled, settingsOpen) {
        if (!diagnosticsEnabled || settingsOpen) model.dismissDiagnostics()
    }
    val editorInteractive = workspaceMotion.editorInteractive && state.canEditLength && !overlay.blocksMeasurement && !showStatus
    val editorHandlesBack = !overlay.blocksMeasurement && !showStatus && state.tutorial.card == null
    LaunchedEffect(unit) { model.lengthPreferenceChanged(unit) }
    val openHelp: (Boolean) -> Unit = { longPress ->
        if (!overlay.blocksMeasurement && !showStatus) model.help(longPress, diagnosticsEnabled)
    }
    LaunchedEffect(state.selection.activeMethod) {
        if (state.selection.activeMethod == null) {
            showStatus = false
            statusSnapshot = null
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionRecovery = permissionRecovery.result(granted,
            canRequestAgain = activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA) } ?: true)
    }
    DisposableEffect(owner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionRecovery = permissionRecovery.refresh(
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(model) {
        onDispose { model.visibilityChanged(MeasurementVisibility()) }
    }
    val openAppSettings = {
        if (!overlay.blocksMeasurement && model.prepareSettings()) onSettings()
    }
    // Retention for outgoing motion never participates in resource eligibility.
    var outgoingMeasurement by remember(model, activation) { mutableStateOf(state.measurement) }
    SideEffect { state.measurement?.let { outgoingMeasurement = it } }
    val measurement = if (state.selection.activeMethod != null) state.measurement else outgoingMeasurement
    val openInput = activationAction(model, activation) { model.openLengthEditor(unit) }
    val cancelEditor = activationAction(model, activation, model::cancelLengthEditor)
    val restart = activationAction(model, activation, model::restart)
    val presentation = methodWorkspace(measurement, state, model, unit, workspaceMotion, openInput)
    val resultEntryMemory = remember(model, activation) { ResultEntryMemory(presentation?.result?.identity?.completion) }
    val textMeasurer = rememberTextMeasurer()
    val requestPermission = activationAction(model, activation) {
        when (permissionRecovery.action) {
            CameraPermissionAction.REQUEST -> {
                permissionRecovery = permissionRecovery.request()
                launcher.launch(Manifest.permission.CAMERA)
            }
            CameraPermissionAction.OPEN_SETTINGS ->
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
            CameraPermissionAction.NONE -> Unit
        }
    }
    val measurementDestination = state.selection.activeMethod != null
    // Owned by the screen host so returning Home cannot replay the launch fade.
    // Recreated Activities opt out and render their retained destination settled.
    val homeEntryAlpha = remember { Animatable(if (animateHomeEntry && !measurementDestination && !settingsOpen) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (homeEntryAlpha.value < 1f) homeEntryAlpha.animateTo(1f, tween(300, easing = LinearEasing))
    }
    val homeEntering by remember(homeEntryAlpha) { derivedStateOf { homeEntryAlpha.value < 1f } }
    val destinationTransition = updateTransition(state.selection.destination, label = "Home and measurement")
    val navigating = homeEntering || destinationTransition.currentState != destinationTransition.targetState || destinationTransition.isRunning
    val navigationToken = state.tutorial.navigationToken
    LaunchedEffect(measurementDestination, navigating, navigationToken) {
        if (measurementDestination && !navigating) model.methodEntered(navigationToken)
    }
    BackHandler(enabled = !settingsOpen && !diagnosticsOpen && (!measurementDestination || !editorBlocks) && !showStatus && state.tutorial.card == null &&
        (measurementDestination || state.selection.browsingMode != null || navigating)) {
        if (!navigating && !workspaceMotion.moving) model.systemBack()
    }
    LaunchedEffect(measurementDestination, navigating) {
        if (!measurementDestination && !navigating) {
            showWorkspace = false
            outgoingMeasurement = null
            retainedDraft = null
            outgoingCover = WorkspaceCover.NONE
        }
    }
    Scaffold(contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.TopCenter) {
            val layout = rememberMainLayout(maxWidth, maxHeight, presentation?.instructionLabels ?: endpointInstructionLabels,
                if (presentation == null) R.string.measurement_method_subtitle else presentation.subtitle)
            val compact = layout != MainLayout.STANDARD
            val exceptional = layout == MainLayout.CONSTRAINED
            var wasConstrained by rememberSaveable { mutableStateOf(exceptional) }
            val workspaceRequested = keepWorkspaceOpen(showWorkspace, wasConstrained, exceptional, presentation?.autoOpenWorkspace == true)
            SideEffect {
                wasConstrained = exceptional
                if (workspaceRequested) showWorkspace = true
            }
            val workspace: @Composable (Boolean) -> Unit = { overflow ->
                key(state.methodActivationId) {
                    MeasurementVisibilityEffect(model, activation, permission, overlay.blocksMeasurement || showStatus || navigating, editorBlocks)

                    val scrollWorkspace = overflow && !editorBlocks && measurement?.completed != true
                    Column(
                        Modifier.widthIn(max = 600.dp).fillMaxSize().padding(start = if (compact) 12.dp else 20.dp, end = if (compact) 12.dp else 20.dp, top = 8.dp, bottom = if (compact) 16.dp else 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            Modifier.weight(1f).then(if (scrollWorkspace) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ViewyHeader(compact, overflow, true, { openHelp(false) }, {
                                cancelEditor()
                                showWorkspace = false
                            }, openAppSettings, diagnosticsEnabled, { openHelp(true) }, subtitle = presentation?.subtitle)
                            key(Unit) {
                                BoxWithConstraints(
                                    Modifier.fillMaxWidth().then(if (scrollWorkspace) Modifier.height(320.dp) else Modifier.weight(1f)).clip(RoundedCornerShape(28.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    NavigationInputGuard(editorBlocks || workspaceMotion.moving, Modifier.fillMaxSize()) {
                                        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            val resultId = presentation?.result?.identity
                                            var coveredResult by remember { mutableStateOf(resultId) }
                                            LaunchedEffect(resultId) { if (coveredResult != resultId) coveredResult = null }
                                            presentation?.viewfinder?.invoke(this, ViewfinderHost(
                                                compact, permissionRecovery, requestPermission,
                                                activationAction(model, activation) { statusSnapshot = state; showStatus = true }, workspaceMotion,
                                                resultId != null && coveredResult == resultId,
                                            ))
                                            MeasurementResultOverlay(presentation?.result, resultEntryMemory,
                                                state.viewfinderInteractive, editorBlocks) { coveredResult = it }
                                        }
                                    }
                                    coverTransition.AnimatedContent(
                                        modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center,
                                        transitionSpec = {
                                            fadeIn(tween(CAMERA_FADE_MILLIS)) togetherWith fadeOut(tween(CAMERA_FADE_MILLIS)) using
                                                SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> tween(0) })
                                        },
                                    ) { cover ->
                                        when (cover) {
                                            WorkspaceCover.NONE -> Box(Modifier.fillMaxSize())
                                            WorkspaceCover.INPUT_PROMPT -> Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.secondaryContainer) {
                                                NavigationInputGuard(workspaceMotion.moving || coverTarget != cover || editorBlocks,
                                                    Modifier.fillMaxSize()) {
                                                    presentation?.lengthPrompt?.let { LengthPrompt(it, openInput) }
                                                }
                                            }
                                            WorkspaceCover.LENGTH_EDITOR -> {
                                                val draft = state.lengthDraft ?: retainedDraft
                                                val labels = presentation?.editorLabels
                                                if (draft != null && labels != null) {
                                                    EmbeddedLengthEditor(draft, labels, editorInteractive && coverTarget == cover, editorHandlesBack,
                                                        { if (model.isCurrentActivation(activation)) model.lengthKey(it) },
                                                        activationAction(model, activation, model::lengthBackspace),
                                                        activationAction(model, activation, model::switchLengthUnit), cancelEditor,
                                                        activationAction(model, activation, model::confirmLengthEditor))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (presentation != null && (!overflow || (!editorBlocks && measurement?.completed != true))) MeasurementStageArea(
                                presentation.instruction.takeUnless { editorBlocks }, presentation.instructionLabels, textMeasurer,
                                if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            )
                        }
                        MeasurementControls(
                            capture = presentation?.capture, canCapture = state.canCapture,
                            compact = compact, onRestart = restart,
                            homeControl = { HomeControl(activationAction(model, activation, model::openModes)) },
                        )
                    }
                }
            }
            // An exceptional window gets a readable, scrollable workspace dialog. Its
            // capture/navigation row stays fixed; the regular portrait screen never scrolls.
            if (exceptional && editing && !showWorkspace) SideEffect { showWorkspace = true }
            val workspaceDialogOpen = (workspaceRequested || (exceptional && editorBlocks)) && (measurementDestination || navigating)
            val home: @Composable (Boolean) -> Unit = { interactive ->
                NavigationInputGuard(homeEntering, Modifier.fillMaxSize().graphicsLayer { alpha = homeEntryAlpha.value }) {
                    HomeScreen(homePresentationDestination(state.selection.destination),
                        openAppSettings, model::backSelection, model::browseMode, model::selectMethod, interactive)
                }
            }
            // Match the dialog's backdrop while it animates back to Home, avoiding a window-removal flash.
            ScreenOverlayHost(overlayTransition, overlay, backdropOnly = workspaceDialogOpen, overlay = { destination, interactive ->
                when (destination) {
                    ScreenOverlay.SETTINGS -> settingsContent(workspaceDialogOpen, interactive)
                    ScreenOverlay.DIAGNOSTICS -> DiagnosticsScreen(state, unit, permission, model::dismissDiagnostics, workspaceDialogOpen, interactive)
                    ScreenOverlay.NONE -> Unit
                }
            }) {
                MeasurementDestinationHost(destinationTransition, blocked = overlay.blocksMeasurement || workspaceDialogOpen) { measuring ->
                    if (!measuring) {
                        SideEffect { model.visibilityChanged(MeasurementVisibility()) }
                        home(!navigating && !measurementDestination && !overlay.blocksMeasurement && !workspaceDialogOpen)
                    } else if (exceptional || workspaceDialogOpen) {
                        if (!workspaceRequested) SideEffect { model.visibilityChanged(MeasurementVisibility()) }
                        Column(Modifier.widthIn(max = 600.dp).fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            ViewyHeader(compact, false, true, { openHelp(false) }, {}, openAppSettings, diagnosticsEnabled, { openHelp(true) }, subtitle = presentation?.subtitle)
                            TextButton(onClick = { showWorkspace = true }, modifier = Modifier.weight(1f)) {
                                Text(stringResource(presentation?.openWorkspaceLabel ?: R.string.open_viewfinder))
                            }
                            MeasurementControls(presentation?.capture, state.canCapture, true, restart) { HomeControl(activationAction(model, activation, model::openModes)) }
                        }
                    } else workspace(false)
                }
            }
            if (workspaceDialogOpen) Dialog(
                onDismissRequest = {
                    if (editing) cancelEditor()
                    else if (!editorBlocks && !overlay.blocksMeasurement && !navigating) showWorkspace = false
                },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = false),
            ) {
                val window = (LocalView.current.parent as? DialogWindowProvider)?.window
                @Suppress("DEPRECATION") // Match the Activity's edge-to-edge bars on older Android too.
                SideEffect {
                    window?.apply {
                        addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                        statusBarColor = android.graphics.Color.TRANSPARENT
                        navigationBarColor = android.graphics.Color.TRANSPARENT
                        isStatusBarContrastEnforced = false
                        isNavigationBarContrastEnforced = false
                        WindowCompat.getInsetsController(this, decorView).apply {
                            isAppearanceLightStatusBars = false
                            isAppearanceLightNavigationBars = false
                        }
                    }
                }
                BackHandler(enabled = !overlay.blocksMeasurement && !editorBlocks && !showStatus && state.tutorial.card == null) {
                    if (!navigating && !workspaceMotion.moving) model.systemBack()
                }
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
                        ScreenOverlayHost(overlayTransition, overlay, backdropOnly = false, overlay = { destination, interactive ->
                            when (destination) {
                                ScreenOverlay.SETTINGS -> settingsContent(false, interactive)
                                ScreenOverlay.DIAGNOSTICS -> DiagnosticsScreen(state, unit, permission, model::dismissDiagnostics, interactive = interactive)
                                ScreenOverlay.NONE -> Unit
                            }
                        }) {
                            MeasurementDestinationHost(destinationTransition, blocked = overlay.blocksMeasurement) { measuring ->
                                if (measuring) workspace(true) else home(false)
                            }
                        }
                    }
                }
            }
        }
    }
    if (showStatus && state.selection.activeMethod != null) AlertDialog(
        onDismissRequest = { showStatus = false }, title = { Text(stringResource(R.string.preview_status)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                presentation?.subtitle?.let { Text(stringResource(it)) }
                presentation?.statusLabel?.let { Text(stringResource(it)) }
                val inputAction = presentation?.lengthPrompt?.action
                if (state.inputPromptRequired && inputAction != null) {
                    TextButton(onClick = { showStatus = false; openInput() }) { Text(stringResource(inputAction)) }
                } else {
                    // The dialog suspends hardware; retain the failure that prompted it.
                    RecoveryControls(statusSnapshot ?: state, permissionRecovery, requestPermission,
                        { showStatus = false }, { showStatus = false })
                    statusSnapshot?.guidance?.let { Text(stringResource(it)) }
                }
            }
        }, confirmButton = { TextButton(onClick = { showStatus = false }) { Text(stringResource(R.string.close)) } },
    )
    state.tutorial.card?.let { MethodTutorialDialog(it, model::dismissTutorial, model::changeTutorialPage, model::backTutorial, model::openTutorialDocumentation) }
}

/** Report the window containing the actual viewfinder, including the exceptional dialog. */
@Composable
private fun MeasurementVisibilityEffect(model: MeasurementViewModel, activation: Long, permission: Boolean, covered: Boolean, editing: Boolean) {
    val focused = LocalWindowInfo.current.isWindowFocused
    SideEffect {
        if (model.isCurrentActivation(activation)) model.visibilityChanged(MeasurementVisibility(
            surfaceVisible = true, windowFocused = focused, covered = covered,
            inputEditing = editing, permissionGranted = permission,
        ))
    }
}

/** Reserve the tallest instruction, including wrapping at large text sizes. */
@Composable
private fun MeasurementStageArea(
    instruction: Int?,
    instructionLabels: List<Int>,
    textMeasurer: TextMeasurer,
    style: TextStyle,
) {
    val labels = instructionLabels.map { stringResource(it) }
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val reservedHeight = remember(labels, style, width, density, textMeasurer) {
            labels.maxOfOrNull { textMeasurer.measure(it, style, constraints = Constraints(maxWidth = width)).size.height } ?: 0
        }
        Box(Modifier.fillMaxWidth().heightIn(min = with(density) { reservedHeight.toDp() }), contentAlignment = Alignment.Center) {
            Crossfade(targetState = instruction, animationSpec = tween(150), label = "Capture instruction") { displayed ->
                if (displayed != null) Text(stringResource(displayed),
                    Modifier.fillMaxWidth().then(if (displayed == instruction) Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    } else Modifier.clearAndSetSemantics {}), textAlign = TextAlign.Center, style = style)
            }
        }
    }
}

@Composable
internal fun LabeledIconButton(@StringRes label: Int, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier, description: String = stringResource(label)) {
    FilledTonalIconButton(onClick = onClick, modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = description }) {
        Text(symbol, fontSize = with(LocalDensity.current) { 24.dp.toSp() }, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun MeasurementControls(
    capture: CaptureAction?, canCapture: Boolean, compact: Boolean,
    onRestart: () -> Unit, homeControl: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.widthIn(max = 320.dp).fillMaxWidth()) {
        val rowModifier = if (maxWidth < 208.dp) Modifier.horizontalScroll(rememberScrollState()).width(208.dp)
            else Modifier.fillMaxWidth()
        Row(rowModifier, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                MeasurementActionButton(label = stringResource(R.string.restart_measurement), onClick = onRestart) {
                    Icon(painterResource(R.drawable.ic_restart), contentDescription = null)
                }
            }
            if (capture != null) {
                val description = stringResource(capture.label)
                val captureColor by animateColorAsState(
                    if (canCapture) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    tween(150), label = "Capture availability")
                Button(
                    onClick = capture.invoke, enabled = canCapture,
                    modifier = Modifier.size(if (compact) 72.dp else 88.dp).semantics {
                        contentDescription = description
                        capture.restriction?.let { stateDescription = it }
                    },
                    shape = CircleShape, contentPadding = PaddingValues(0.dp),
                    border = BorderStroke(2.dp, captureColor),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = captureColor,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        disabledContentColor = captureColor,
                    ),
                ) {
                    val color = LocalContentColor.current
                    Canvas(Modifier.fillMaxSize().padding(6.dp)) { drawCircle(color) }
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { homeControl() }
        }
    }
}

internal fun activationAction(model: MeasurementViewModel, id: Long, action: () -> Unit): () -> Unit =
    { if (model.isCurrentActivation(id)) action() }
