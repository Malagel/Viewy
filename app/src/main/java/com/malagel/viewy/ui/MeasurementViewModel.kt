package com.malagel.viewy.ui

import android.app.Application
import android.content.Context
import android.view.accessibility.AccessibilityManager
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import com.malagel.viewy.camera.CameraPreviewState
import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.domain.MeasurementMode
import com.malagel.viewy.measurement.*
import com.malagel.viewy.orientation.*
import com.malagel.viewy.tutorial.LocalTutorialSeenStore
import com.malagel.viewy.tutorial.TutorialCoordinator
import com.malagel.viewy.tutorial.TutorialPage
import com.malagel.viewy.tutorial.TutorialState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MeasurementUiState(
    val selection: MeasurementSelection = MeasurementSelection(),
    val measurement: MeasurementSnapshot? = null,
    val camera: CameraPreviewState = CameraPreviewState(),
    val acquisition: AcquisitionState = AcquisitionState(),
    val diagnosticsOpen: Boolean = false,
    val lengthDraft: LengthDraft? = null,
    val tutorial: TutorialState = TutorialState(),
    val visibility: MeasurementVisibility = MeasurementVisibility(),
    val resumed: Boolean = false,
    val previewEpoch: Long = 0,
    /** Changes only for a new method activation; scopes presentation retained by Compose. */
    val methodActivationId: Long = 0,
    val cameraFailureVisible: Boolean = false,
    val guidance: Int? = null,
    val alignmentCue: AlignmentCueState = AlignmentCueState(),
) {
    internal fun navigateTo(
        next: MeasurementSelection, nextTutorial: TutorialState, nextMeasurement: MeasurementSnapshot?,
    ): MeasurementUiState {
        val methodChanged = next.activeMethod != selection.activeMethod
        return copy(
            selection = next, tutorial = nextTutorial, measurement = nextMeasurement, lengthDraft = null,
            methodActivationId = methodActivationId + if (methodChanged && next.activeMethod != null) 1 else 0,
            guidance = guidance.takeUnless { methodChanged },
            alignmentCue = if (methodChanged) AlignmentCueState() else alignmentCue,
        )
    }

    val completed: Boolean get() = measurement?.completed == true
    val canCapture: Boolean get() = viewfinderInteractive && measurement?.canCapture == true &&
        (!requiresCamera || acquisitionEligible && camera.zoom.settled)
    internal val backRestartsMeasurement: Boolean get() = selection.activeMethod != null && measurement?.back == MeasurementBack.RESTART
    internal val backReturnsToInput: Boolean get() = selection.activeMethod != null && measurement?.back == MeasurementBack.RETURN_TO_INPUT
    val orientationFailureVisible: Boolean get() = acquisitionEligible && requiresOrientation && camera.ready &&
        !acquisition.running && acquisition.failure != null
    val recoveryVisible: Boolean get() = cameraRequested &&
        (if (!visibility.permissionGranted) viewfinderUncovered
        else acquisitionEligible && (cameraFailureVisible || orientationFailureVisible))
    val canOpenSettings: Boolean get() = !visibility.covered && !diagnosticsOpen && !tutorial.methodEntering && tutorial.card == null && tutorial.pendingMethod == null
    val canOpenHelp: Boolean get() = !visibility.covered && selection.activeMethod != null && !selection.isOpen && !tutorial.methodEntering && tutorial.card == null && tutorial.pendingMethod == null
    val canEditLength: Boolean get() = lengthDraft != null && resumed && visibility.surfaceVisible &&
        visibility.windowFocused && !visibility.covered && !diagnosticsOpen && !selection.isOpen &&
        !tutorial.methodEntering && tutorial.card == null && tutorial.pendingMethod == null
    val requiresCamera: Boolean get() = selection.activeMethod != null && measurement?.cameraUse != null
    val requiresOrientation: Boolean get() = requiresCamera && measurement?.cameraUse?.mappedOrientation == true
    val cameraRequested: Boolean get() = requiresCamera && measurement?.cameraUse?.requested == true
    val inputPromptRequired: Boolean get() = measurement?.lengthInput?.promptRequired == true
    // Android's permission dialog may pause/unfocus the Activity. Keep its underlying
    // explanation drawn, while interaction and acquisition retain their foreground gates.
    private val viewfinderUncovered: Boolean get() = visibility.surfaceVisible &&
        !visibility.covered && lengthDraft == null && !visibility.inputEditing && !diagnosticsOpen && !selection.isOpen &&
        !tutorial.methodEntering && tutorial.card == null && tutorial.pendingMethod == null
    val viewfinderInteractive: Boolean get() = resumed && visibility.windowFocused && viewfinderUncovered
    val acquisitionEligible: Boolean get() = cameraRequested && visibility.permissionGranted && viewfinderInteractive
    val previewVisible: Boolean get() = acquisitionEligible && camera.ready
    val previewLengthEditVisible: Boolean get() = measurement?.lengthInput != null && visibility.permissionGranted &&
        viewfinderInteractive && (previewVisible || recoveryVisible)
}

/** Owns ONE foreground acquisition; diagnostics only observes its snapshots. Everything runs on main. */
class MeasurementViewModel(application: Application) : AndroidViewModel(application) {
    private val active = ActiveMeasurement()
    private val cameraSession get() = active.session as? CameraMeasurementSession
    private val orientationSession get() = active.session as? MappedOrientationMeasurementSession
    private val alignmentGuidance = AlignmentGuidance()
    private val guidance = MeasurementGuidance {
        application.getSystemService(AccessibilityManager::class.java)
            ?.getRecommendedTimeoutMillis(5_000, AccessibilityManager.FLAG_CONTENT_TEXT)?.toLong() ?: 5_000L
    }
    private val tutorials = TutorialCoordinator(
        LocalTutorialSeenStore(application.getSharedPreferences(LocalTutorialSeenStore.FILE_NAME, Context.MODE_PRIVATE)),
        methodTutorials.keys,
    )
    private val mutableState = MutableStateFlow(MeasurementUiState())
    val state = mutableState.asStateFlow()
    private val acquisition = AndroidOrientationAcquisition(application) { value ->
        orientationSession?.update(value.observation, value.referenceFrameId, value.running, SystemClock.elapsedRealtimeNanos())
        val next = mutableState.value.copy(measurement = active.state, acquisition = value)
        publishGuidance(next)
    }

    private val recoveryHandler = Handler(Looper.getMainLooper())
    private val resources = MeasurementResources(
        onCameraReady = { ready, suspended -> cameraSession?.cameraReady(ready, suspended) },
        startOrientation = acquisition::start, stopOrientation = acquisition::stop,
        schedule = { delay, action ->
            val callback = Runnable { action() }
            recoveryHandler.postDelayed(callback, delay)
            val cancel: () -> Unit = { recoveryHandler.removeCallbacks(callback) }
            cancel
        }, zoomLocked = { active.state?.cameraUse?.zoomLocked != false }, onChanged = ::publish)

    fun resume() { mutableState.value = mutableState.value.copy(resumed = true); reconcile() }
    fun pause() { mutableState.value = mutableState.value.copy(resumed = false); reconcile() }

    fun visibilityChanged(visibility: MeasurementVisibility) {
        if (visibility == mutableState.value.visibility) return
        mutableState.value = mutableState.value.copy(visibility = visibility)
        reconcile()
    }

    fun isCurrentActivation(id: Long): Boolean = state.value.methodActivationId == id && active.session != null

    fun startPreview(activation: Long, requestZoom: (Float) -> Unit, release: (Boolean) -> Unit): Long? =
        if (isCurrentActivation(activation) && state.value.acquisitionEligible) resources.startPreview(requestZoom, release).also { publish() }
        else null

    fun previewChanged(token: Long, camera: CameraPreviewState) {
        if (resources.previewChanged(token, camera)) publish()
    }

    fun requestZoom(ratio: Float) = resources.requestZoom(ratio)
    fun scaleZoom(factor: Float) {
        if (factor.isFinite() && factor > 0f) requestZoom(resources.camera.zoom.ratio * factor)
    }

    fun stopPreview(token: Long) { resources.stopPreview(token); publish() }
    fun retryCamera() { resources.retryCamera(); publish() }

    private fun reconcile() {
        val state = mutableState.value
        resources.reconcile(state.acquisitionEligible, state.requiresOrientation,
            animateRelease = state.resumed && state.visibility.surfaceVisible && state.visibility.windowFocused && !state.completed)
        publish()
    }

    private fun updateSelection(next: MeasurementSelection, activated: MeasurementMethod? = null) {
        val previous = mutableState.value.selection
        if (next == previous) return
        tutorials.selectionChanged(next, activated)
        if (previous.activeMethod != next.activeMethod) {
            // Publish the navigation gate before release; callbacks see no session during cleanup.
            mutableState.value = mutableState.value.navigateTo(next, tutorials.state, null)
            active.select(next.activeMethod) {
                val state = mutableState.value
                resources.clear(animateRelease = state.resumed && state.visibility.surfaceVisible && state.visibility.windowFocused)
                acquisition.clear()
            }
            mutableState.value = mutableState.value.copy(measurement = active.state)
        } else {
            mutableState.value = mutableState.value.navigateTo(next, tutorials.state, active.state)
        }
        reconcile()
    }

    /** Cover acquisition atomically, preserving the editor and saved measurement until Settings returns. */
    fun prepareSettings(): Boolean {
        val state = mutableState.value
        if (!state.canOpenSettings) return false
        mutableState.value = state.copy(visibility = state.visibility.copy(covered = true))
        reconcile()
        return true
    }

    fun openModes() { if (mutableState.value.canOpenSettings) updateSelection(mutableState.value.selection.openModes()) }
    fun backSelection() = updateSelection(mutableState.value.selection.back())
    /** Called only by the uncovered destination's Android Back handlers. */
    fun systemBack() {
        val state = mutableState.value
        when {
            state.backRestartsMeasurement -> restart()
            state.backReturnsToInput -> returnToInput()
            else -> backSelection()
        }
    }
    fun browseMode(mode: MeasurementMode) = updateSelection(mutableState.value.selection.browse(mode))

    fun methodEntered(token: Long) { tutorials.methodEntered(token); publishTutorial() }
    fun help(longPress: Boolean, diagnosticsEnabled: Boolean) {
        when (helpAction(mutableState.value, longPress, diagnosticsEnabled)) {
            HelpAction.TUTORIAL -> {
                tutorials.openManually()
                publishTutorial()
            }
            HelpAction.DIAGNOSTICS -> {
                mutableState.value = mutableState.value.withDiagnostics(open = true, enabled = diagnosticsEnabled)
                reconcile()
            }
            HelpAction.NONE -> Unit
        }
    }
    fun dismissDiagnostics() { mutableState.value = mutableState.value.withDiagnostics(open = false); reconcile() }
    fun dismissTutorial(cardId: Long) { tutorials.dismiss(cardId); publishTutorial() }
    fun openTutorialDocumentation(cardId: Long) { tutorials.openDocumentation(cardId); publishTutorial() }
    fun backTutorial(cardId: Long) { tutorials.back(cardId); publishTutorial() }
    fun changeTutorialPage(cardId: Long, page: TutorialPage) { tutorials.changePage(cardId, page); publishTutorial() }
    private fun publishTutorial() { mutableState.value = mutableState.value.copy(tutorial = tutorials.state, lengthDraft = active.draft); reconcile() }

    fun selectMethod(method: MeasurementMethod) {
        if (mutableState.value.diagnosticsOpen) return
        val previous = mutableState.value.selection
        val next = previous.activate(method)
        if (next == previous) return
        updateSelection(next, activated = method)
    }

    fun openLengthEditor(unit: LengthUnit) {
        val state = mutableState.value
        if (!state.viewfinderInteractive || state.selection.activeMethod == null || active.draft != null) return
        active.openEdit(unit)
        val draft = active.draft ?: return
        // Publish the gate before synchronous resource release can call back.
        mutableState.value = state.copy(lengthDraft = draft, visibility = state.visibility.copy(inputEditing = true))
        reconcile()
    }

    fun lengthKey(character: Char) { if (mutableState.value.canEditLength) { active.key(character); publish() } }
    fun lengthBackspace() { if (mutableState.value.canEditLength) { active.backspace(); publish() } }
    fun switchLengthUnit() { if (mutableState.value.canEditLength) { active.switchUnit(); publish() } }
    fun lengthPreferenceChanged(unit: LengthUnit) { active.preferenceChanged(unit); publish() }
    fun cancelLengthEditor() { active.cancelEdit(); publish(); reconcile() }

    private fun returnToInput() {
        active.cancelEdit()
        active.session?.returnToInput()
        // Publish the method's new requirements before synchronous resource release.
        publish()
        val state = mutableState.value
        resources.clear(animateRelease = state.resumed && state.visibility.surfaceVisible && state.visibility.windowFocused)
        acquisition.clear()
        reconcile()
    }
    fun confirmLengthEditor() { if (mutableState.value.canEditLength) { active.confirmEdit(); publish(); reconcile() } }

    fun restart() {
        val session = active.session ?: return
        active.cancelEdit()
        session.restart()
        publish()
        reconcile()
    }

    fun captureOrientation() {
        // Freshness is recomputed NOW, not trusted from the last 100 ms UI snapshot.
        if (!mutableState.value.acquisitionEligible || !resources.camera.zoom.settled) return
        val session = orientationSession ?: return
        session.capture(acquisition.capture(), SystemClock.elapsedRealtimeNanos())
        publish()
        reconcile()
    }

    fun restartOrientation() {
        if (!mutableState.value.acquisitionEligible || !mutableState.value.requiresOrientation) return
        orientationSession?.restartOrientation()
        resources.restartOrientation()
        reconcile()
    }

    private fun publish() {
        val next = mutableState.value.copy(
            measurement = active.state, lengthDraft = active.draft, camera = resources.camera, previewEpoch = resources.previewEpoch,
            cameraFailureVisible = resources.cameraFailureVisible,
        )
        publishGuidance(next)
    }

    private fun publishGuidance(next: MeasurementUiState) {
        val now = SystemClock.elapsedRealtimeNanos()
        mutableState.value = next.copy(
            guidance = guidance.update(next, now / 1_000_000L),
            alignmentCue = alignmentGuidance.update(next, now),
        )
    }
    override fun onCleared() {
        active.select(null) {
            resources.clear()
            acquisition.clear()
        }
    }
}
