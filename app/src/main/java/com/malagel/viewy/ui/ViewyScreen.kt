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
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.malagel.viewy.camera.PreviewZoom
import com.malagel.viewy.measurement.*

@Composable
fun ViewyScreen(
    state: MeasurementUiState, model: MeasurementViewModel, unit: HeightUnit, onSettings: () -> Unit,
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
    val permission = permissionRecovery.granted
    val editHeight = state.heightEditor != null
    val requestedCover = workspaceCover(state.heightConfigured, editHeight)
    var outgoingCover by remember(model, state.methodActivationId) { mutableStateOf(requestedCover) }
    SideEffect { if (state.selection.activeMethod != null) outgoingCover = requestedCover }
    // Method exit has its own whole-screen transition; do not also navigate its workspace.
    val coverTarget = if (state.selection.activeMethod != null) requestedCover else outgoingCover
    val coverTransition = key(state.methodActivationId) { updateTransition(coverTarget, label = "Workspace cover") }
    val workspaceMotion = workspacePresentation(coverTransition.currentState, coverTransition.targetState, coverTransition.isRunning)
    val editorBlocks = workspaceMotion.editorBlocks
    var retainedDraft by remember(model, state.methodActivationId) { mutableStateOf(state.heightEditor) }
    SideEffect { state.heightEditor?.let { retainedDraft = it } }
    var showWorkspace by rememberSaveable { mutableStateOf(false) }
    var showStatus by rememberSaveable { mutableStateOf(false) }
    var statusSnapshot by remember { mutableStateOf<MeasurementUiState?>(null) }
    val diagnosticsOpen = state.diagnosticsOpen && diagnosticsEnabled && !settingsOpen
    val overlayTarget = screenOverlay(settingsOpen, diagnosticsOpen)
    val overlayTransition = updateTransition(overlayTarget, label = "Full-screen destination")
    var retainedOverlay by remember { mutableStateOf(overlayTarget) }
    SideEffect { if (overlayTarget != ScreenOverlay.NONE) retainedOverlay = overlayTarget }
    val overlay = overlayPresentation(overlayTransition.currentState, overlayTransition.targetState, overlayTransition.isRunning, retainedOverlay)
    LaunchedEffect(diagnosticsEnabled, settingsOpen) {
        if (!diagnosticsEnabled || settingsOpen) model.dismissDiagnostics()
    }
    val editorInteractive = workspaceMotion.editorInteractive && state.canEditHeight && !overlay.blocksMeasurement && !showStatus
    val editorHandlesBack = !overlay.blocksMeasurement && !showStatus && state.tutorial.card == null
    LaunchedEffect(unit) { model.heightPreferenceChanged(unit) }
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
    val openHeight = { model.openHeightEditor(unit) }
    // Keep only outgoing presentation through navigation; the ViewModel has already cleared the method.
    var outgoingMeasurement by remember(model, state.methodActivationId) { mutableStateOf(state.measurement) }
    SideEffect { if (state.selection.activeMethod != null) outgoingMeasurement = state.measurement }
    val measurement = if (state.selection.activeMethod != null) state.measurement else outgoingMeasurement
    val heightMeters = measurement.heightMeters
    val heightConfigured = heightMeters != null
    var retainedHeight by remember(model, state.methodActivationId) { mutableStateOf(heightMeters) }
    SideEffect {
        if (heightMeters != null || !workspaceMotion.retainCamera) retainedHeight = heightMeters
    }
    val displayedCameraHeight = heightMeters ?: retainedHeight.takeIf { workspaceMotion.retainCamera }
    val resultEntryMemory = remember(model, state.methodActivationId) { ResultEntryMemory(measurement.resultOrigin ?: measurement.result) }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val previewStatusLabel = stringResource(R.string.preview_status)
    val requestPermission = {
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
    val hint = state.guidance
    val captureRestriction = when (measurement.alignment) {
        com.malagel.viewy.measurement.Alignment.TURN_LEFT -> stringResource(R.string.diag_left)
        com.malagel.viewy.measurement.Alignment.TURN_RIGHT -> stringResource(R.string.diag_right)
        else -> null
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
    BackHandler(enabled = !settingsOpen && !diagnosticsOpen && !editorBlocks && !showStatus && state.tutorial.card == null &&
        (measurementDestination || state.selection.browsingMode != null || navigating)) {
        if (!navigating && !workspaceMotion.moving) model.systemBack()
    }
    LaunchedEffect(measurementDestination, navigating) {
        if (!measurementDestination && !navigating) showWorkspace = false
    }
    Scaffold(contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.TopCenter) {
            val layout = rememberMainLayout(maxWidth, maxHeight)
            val compact = layout != MainLayout.STANDARD
            val exceptional = layout == MainLayout.CONSTRAINED
            var wasConstrained by rememberSaveable { mutableStateOf(exceptional) }
            val workspaceRequested = keepWorkspaceOpen(showWorkspace, wasConstrained, exceptional, heightConfigured)
            SideEffect {
                wasConstrained = exceptional
                if (workspaceRequested) showWorkspace = true
            }
            val workspace: @Composable (Boolean) -> Unit = { overflow ->
                key(state.methodActivationId) {
                    MeasurementVisibilityEffect(model, permission, overlay.blocksMeasurement || showStatus || navigating, editorBlocks)

                    val scrollWorkspace = overflow && !editorBlocks && !measurement.completed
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
                                model.cancelHeightEditor()
                                showWorkspace = false
                            }, openAppSettings, diagnosticsEnabled, { openHelp(true) })
                            key(Unit) {
                                BoxWithConstraints(
                                    Modifier.fillMaxWidth().then(if (scrollWorkspace) Modifier.height(320.dp) else Modifier.weight(1f)).clip(RoundedCornerShape(28.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    NavigationInputGuard(editorBlocks || workspaceMotion.moving, Modifier.fillMaxSize()) {
                                        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            var coveredResult by remember { mutableStateOf(measurement.result) }
                                            LaunchedEffect(measurement.result?.let(::ResultIdentity)) {
                                                if (coveredResult !== measurement.result) coveredResult = null
                                            }
                                            val recoveryNeeded = state.recoveryVisible
                                            val recoveryInDialog = compact && recoveryNeeded
                                            if (displayedCameraHeight != null) {
                                                LivePreview(model, state, MaterialTheme.colorScheme.surfaceContainer, workspaceMotion,
                                                    resultCovered = measurement.result != null && coveredResult === measurement.result)
                                                if (!measurement.completed) {
                                                    PreviewHeightControl(state.previewHeightEditVisible, displayedCameraHeight,
                                                        unit, compact, openHeight, Modifier.align(Alignment.TopEnd).padding(8.dp))
                                                    PreviewControlFade(state.previewVisible && state.acquisition.running, Modifier.align(Alignment.Center)) {
                                                        Reticle(Modifier.size(40.dp))
                                                    }
                                                    AlignmentChevrons(state.alignmentCue)
                                                }
                                            }
                                            if (!measurement.completed && (heightConfigured || displayedCameraHeight != null)) {
                                                val maxHintHeight = with(density) { (maxHeight / 2 - 54.dp).toPx() }
                                                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                                                    BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                                                        if (heightConfigured) {
                                                            val hintText = hint?.let { stringResource(it) }
                                                            val hintStyle = MaterialTheme.typography.bodyMedium
                                                            val hintHeight = remember(hintText, hintStyle, maxWidth, density) {
                                                                hintText?.let {
                                                                    textMeasurer.measure(it, hintStyle, constraints = Constraints(maxWidth = with(density) { (maxWidth - 52.dp).roundToPx().coerceAtLeast(1) })).size.height
                                                                } ?: 0
                                                            }
                                                            // Keep long guidance and compact recovery readable without covering zoom.
                                                            if (recoveryInDialog || hintHeight > maxHintHeight) {
                                                                FilledTonalIconButton(onClick = { statusSnapshot = state; showStatus = true }, modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                                                    .semantics { contentDescription = previewStatusLabel }) {
                                                                    Text("!")
                                                                }
                                                            } else if (!recoveryNeeded) {
                                                                PreviewGuidance(hint, Modifier)
                                                            }
                                                        }
                                                    }
                                                    if (displayedCameraHeight != null) {
                                                        CameraZoomControls(state.camera.zoom,
                                                            state.camera.zoom.editable(state.camera.ready, measurement.top != null, measurement.completed),
                                                            state.previewVisible, model::requestZoom, Modifier.padding(8.dp))
                                                    }
                                                }
                                                if (heightConfigured && recoveryNeeded && !recoveryInDialog && permission && state.visibility.permissionGranted) {
                                                    Surface(Modifier.fillMaxWidth().align(Alignment.BottomCenter), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)) {
                                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                            RecoveryControls(state, permissionRecovery, requestPermission, model::retryCamera, model::restartOrientation)
                                                        }
                                                    }
                                                }
                                            }
                                            // Keep permission content composed through exit; it must not
                                            // disappear as soon as the live grant changes to true.
                                            PreviewControlFade(heightConfigured && !measurement.completed && !recoveryInDialog &&
                                                !permission && recoveryNeeded, Modifier.align(Alignment.BottomCenter)) {
                                                Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)) {
                                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                        CameraPermissionControls(permissionRecovery.requesting, requestPermission)
                                                    }
                                                }
                                            }
                                            MeasurementResultOverlay(measurement, unit, resultEntryMemory, state.viewfinderInteractive, editorBlocks, openHeight) { estimate ->
                                                coveredResult = estimate
                                            }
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
                                            WorkspaceCover.HEIGHT_PROMPT -> Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.secondaryContainer) {
                                                NavigationInputGuard(workspaceMotion.moving || coverTarget != cover || editorBlocks,
                                                    Modifier.fillMaxSize()) {
                                                    HeightPrompt(onEnterHeight = openHeight)
                                                }
                                            }
                                            WorkspaceCover.HEIGHT_EDITOR -> (state.heightEditor ?: retainedDraft)?.let { draft ->
                                                EmbeddedHeightEditor(draft, editorInteractive && coverTarget == cover, editorHandlesBack,
                                                    model::heightKey, model::heightBackspace, model::switchHeightUnit,
                                                    model::cancelHeightEditor, model::confirmHeightEditor)
                                            }
                                        }
                                    }
                                }
                            }
                            if (!overflow || (!editorBlocks && !measurement.completed)) MeasurementStageArea(
                                stageInstruction(measurement, editorBlocks), textMeasurer,
                                if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            )
                        }
                        MeasurementControls(
                            captureTop = measurement.top == null, canCapture = state.canCapture,
                            compact = compact, onRestart = model::restart, onCapture = model::capture,
                            captureRestriction = captureRestriction,
                            homeControl = { HomeControl(model::openModes) },
                        )
                    }
                }
            }
            // An exceptional window gets a readable, scrollable workspace dialog. Its
            // capture/navigation row stays fixed; the regular portrait screen never scrolls.
            if (exceptional && editHeight && !showWorkspace) SideEffect { showWorkspace = true }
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
                            ViewyHeader(compact, false, true, { openHelp(false) }, {}, openAppSettings, diagnosticsEnabled, { openHelp(true) })
                            TextButton(onClick = { showWorkspace = true }, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.open_viewfinder))
                            }
                            MeasurementControls(measurement.top == null, state.canCapture, true, model::restart, model::capture,
                                captureRestriction) { HomeControl(model::openModes) }
                        }
                    } else workspace(false)
                }
            }
            if (workspaceDialogOpen) Dialog(
                onDismissRequest = {
                    if (editHeight) model.cancelHeightEditor()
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
                Text(stringResource(R.string.measurement_method_subtitle))
                Text(stageText(measurement))
                if (!heightConfigured) TextButton(onClick = { showStatus = false; openHeight() }) { Text(stringResource(R.string.enter_height)) }
                else {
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

@Composable
private fun RecoveryControls(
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

/** Report the window containing the actual viewfinder, including the exceptional dialog. */
@Composable
private fun MeasurementVisibilityEffect(model: MeasurementViewModel, permission: Boolean, covered: Boolean, editing: Boolean) {
    val focused = LocalWindowInfo.current.isWindowFocused
    SideEffect {
        model.visibilityChanged(MeasurementVisibility(
            surfaceVisible = true, windowFocused = focused, covered = covered,
            heightEditing = editing, permissionGranted = permission,
        ))
    }
}

/** Fade only presentation; guidance events, expiry and capture gates remain unchanged. */
@Composable
private fun PreviewGuidance(@StringRes message: Int?, modifier: Modifier) {
    var retainedMessage by remember { mutableStateOf(message) }
    SideEffect { if (message != null) retainedMessage = message }
    AnimatedVisibility(
        visible = message != null, modifier = modifier,
        enter = fadeIn(tween(150)), exit = fadeOut(tween(150)),
    ) {
        (message ?: retainedMessage)?.let { displayed ->
            Surface(
                Modifier.padding(12.dp).then(if (message == null) Modifier.clearAndSetSemantics {} else Modifier),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(stringResource(displayed), Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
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
private fun CameraZoomControls(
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
        ZoomControls(if (previewVisible) zoom else retainedZoom,
            if (previewVisible) zoomEditable else retainedZoomEditable, onZoom)
    }
}

@Composable
private fun PreviewHeightControl(
    visible: Boolean, heightMeters: Double, unit: HeightUnit, compact: Boolean,
    onEditHeight: () -> Unit, modifier: Modifier,
) {
    val number = heightLabelText(unit.fromMeters(heightMeters), LocalLocale.current.platformLocale)
    val description = stringResource(R.string.height_edit, number, unit.label)
    PreviewControlFade(visible, modifier) {
        if (compact) {
            LabeledIconButton(R.string.object_height, "↕", onEditHeight, description = description)
        } else {
            CameraHeightButton(number, unit.label, description, onEditHeight)
        }
    }
}

@Composable
private fun CameraHeightButton(number: String, unit: String, description: String, onClick: () -> Unit) {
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
                // Keep the height cue and unit readable; only the visible number may be shortened.
                Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("↕")
                    Text(number, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(unit, maxLines = 1)
                }
            }
        }
    }
}

/** One snapshot drives gestures, button bounds and the persistent ratio label. */
@Composable
private fun ZoomControls(zoom: PreviewZoom, editable: Boolean, onZoom: (Float) -> Unit, modifier: Modifier = Modifier) {
    val zoomIn = stringResource(R.string.zoom_in)
    val zoomOut = stringResource(R.string.zoom_out)
    val ratioLabel = String.format(LocalLocale.current.platformLocale, "%.1f×", zoom.ratio)
    val description = stringResource(R.string.zoom_ratio, ratioLabel)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)) {
            Column {
                IconButton(onClick = { onZoom(zoom.ratio + 0.5f) }, enabled = editable && zoom.ratio < zoom.maximum,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = zoomIn; stateDescription = description }) {
                    Text("+", style = MaterialTheme.typography.titleLarge)
                }
                IconButton(onClick = { onZoom(zoom.ratio - 0.5f) }, enabled = editable && zoom.ratio > zoom.minimum,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = zoomOut; stateDescription = description }) {
                    Text("−", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        Surface(Modifier.padding(top = 4.dp), shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)) {
            Text(ratioLabel, Modifier.padding(horizontal = 8.dp, vertical = 4.dp).semantics { contentDescription = description },
                style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Reserve both caption layouts even before height entry, including wrapping at large text sizes. */
@Composable
private fun MeasurementStageArea(
    instruction: Int?,
    textMeasurer: TextMeasurer,
    style: TextStyle,
) {
    val top = stringResource(R.string.measurement_stage_top)
    val bottom = stringResource(R.string.measurement_stage_bottom)
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val reservedHeight = remember(top, bottom, style, width, density, textMeasurer) {
            maxOf(
                textMeasurer.measure(top, style, constraints = Constraints(maxWidth = width)).size.height,
                textMeasurer.measure(bottom, style, constraints = Constraints(maxWidth = width)).size.height,
            )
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
private fun stageText(state: MeasurementState): String = stringResource(when {
    state.heightMeters == null -> R.string.known_height_method
    state.completed -> R.string.result_horizontal_distance
    state.stage == MeasurementStage.TOP -> R.string.measurement_stage_top
    else -> R.string.measurement_stage_bottom
})

@Composable
internal fun LabeledIconButton(@StringRes label: Int, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier, description: String = stringResource(label)) {
    FilledTonalIconButton(onClick = onClick, modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = description }) {
        Text(symbol, fontSize = with(LocalDensity.current) { 24.dp.toSp() }, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun MeasurementControls(
    captureTop: Boolean, canCapture: Boolean, compact: Boolean,
    onRestart: () -> Unit, onCapture: () -> Unit, captureRestriction: String? = null, homeControl: @Composable () -> Unit,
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
            val captureLabel = stringResource(if (captureTop) R.string.capture_top else R.string.capture_bottom)
            val captureColor by animateColorAsState(
                if (canCapture) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                tween(150), label = "Capture availability")
            Button(
                onClick = onCapture, enabled = canCapture,
                modifier = Modifier.size(if (compact) 72.dp else 88.dp).semantics {
                    contentDescription = captureLabel
                    captureRestriction?.let { stateDescription = it }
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
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { homeControl() }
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
