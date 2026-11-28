package com.malagel.viewy.ui

import com.malagel.viewy.R
import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.domain.ViewingDirection
import com.malagel.viewy.measurement.*
import com.malagel.viewy.orientation.*
import com.malagel.viewy.tutorial.TutorialCoordinator
import com.malagel.viewy.tutorial.TutorialPage
import com.malagel.viewy.tutorial.TutorialSeenStore
import org.junit.Assert.*
import org.junit.Test

class MeasurementPresentationTest {
    private val quality = OrientationQuality(13, 480_000_000L, 0, 0.0, 0.0, 0.0, 3, CaptureStatus.READY)
    private val observation = OrientationObservation(ViewingDirection(1.0, 0.0, 0.0), 2_000_000_000L, "frame", OrientationSource.GAME_ROTATION_VECTOR, quality, "camera")
    private val selected = MeasurementSelection().browse(MeasurementMethod.KNOWN_OBJECT_HEIGHT.mode).activate(MeasurementMethod.KNOWN_OBJECT_HEIGHT)
    private val ready = MeasurementUiState(
        selection = selected, resumed = true,
        visibility = MeasurementVisibility(surfaceVisible = true, windowFocused = true, permissionGranted = true),
        measurement = KnownHeightState(endpoints = EndpointCaptureState(cameraReady = true, latest = observation), heightMeters = 2.0),
        camera = com.malagel.viewy.camera.CameraPreviewState(ready = true),
        acquisition = AcquisitionState(running = true),
    )

    @Test fun cameraPermissionAndLengthEntryAreOnlyGatesForMethodsThatRequestThem() {
        val nonCamera = ready.copy(
            measurement = object : MeasurementSnapshot {
                override val completed = false
                override val canCapture = true
            },
            visibility = ready.visibility.copy(permissionGranted = false),
        )
        assertTrue(nonCamera.canCapture)
        assertFalse(nonCamera.inputPromptRequired)
        assertFalse(nonCamera.requiresCamera)
        assertFalse(nonCamera.recoveryVisible)
        assertFalse(nonCamera.acquisitionEligible)
        assertFalse(nonCamera.copy(visibility = nonCamera.visibility.copy(covered = true)).canCapture)

        val cameraOnly = nonCamera.copy(measurement = object : MeasurementSnapshot {
            override val completed = false
            override val cameraUse = CameraUse(requested = true, mappedOrientation = false, zoomLocked = false)
        })
        assertFalse(cameraOnly.requiresOrientation)
        assertFalse(cameraOnly.inputPromptRequired)
        assertTrue(cameraOnly.recoveryVisible)
        assertFalse(cameraOnly.acquisitionEligible)
        assertTrue(cameraOnly.copy(visibility = ready.visibility).acquisitionEligible)
    }

    @Test fun previewAndHeightControlsShareVisibilityThroughStartupAndSuspension() {
        assertTrue(ready.previewVisible)
        assertTrue(ready.previewLengthEditVisible)
        val starting = ready.copy(camera = ready.camera.copy(ready = false), acquisition = AcquisitionState())
        assertFalse(starting.previewVisible)
        assertFalse(starting.previewLengthEditVisible)
        val suspended = listOf(
            ready.copy(resumed = false),
            ready.copy(visibility = ready.visibility.copy(windowFocused = false)),
            ready.copy(visibility = ready.visibility.copy(surfaceVisible = false)),
            ready.copy(visibility = ready.visibility.copy(covered = true)),
            ready.copy(visibility = ready.visibility.copy(inputEditing = true)),
            ready.copy(selection = selected.openModes()),
            ready.copy(diagnosticsOpen = true),
            ready.copy(tutorial = com.malagel.viewy.tutorial.TutorialState(pendingMethod = selected.activeMethod)),
        )
        suspended.forEach {
            assertFalse(it.previewVisible)
            assertFalse(it.previewLengthEditVisible)
        }
        assertTrue(starting.copy(camera = ready.camera, acquisition = ready.acquisition).previewLengthEditVisible)
    }

    @Test fun previewHeightEditorIsForAcquisitionAndRecoveryOnly() {
        val permission = ready.copy(visibility = ready.visibility.copy(permissionGranted = false))
        val failure = ready.copy(camera = ready.camera.copy(ready = false), cameraFailureVisible = true)
        val result = com.malagel.viewy.domain.KnownHeightDistance.estimate(2.0,
            ViewingDirection(1.0, 0.0, 0.5), observation.direction) as com.malagel.viewy.domain.KnownHeightResult.Estimate
        val completed = ready.copy(measurement = ready.knownHeight.copy(result = result))
        assertFalse(completed.previewLengthEditVisible) // Completed height editing belongs to the result panel.
        assertFalse(permission.previewVisible)
        assertFalse(permission.previewLengthEditVisible)
        assertFalse(failure.previewVisible)
        assertTrue(failure.previewLengthEditVisible)
        assertFalse(failure.copy(visibility = failure.visibility.copy(covered = true)).previewLengthEditVisible)
        assertFalse(failure.copy(visibility = failure.visibility.copy(windowFocused = false)).previewLengthEditVisible)
        assertFalse(ready.copy(selection = MeasurementSelection()).previewLengthEditVisible)
    }

    @Test fun capabilityIsIndependentOfHeightForegroundAndCompletion() {
        val workflow = KnownHeightWorkflow()
        assertTrue(MeasurementUiState(selection = selected, measurement = workflow.state).requiresCamera)
        assertFalse(ready.copy(measurement = workflow.state).acquisitionEligible)
        workflow.setHeight(2.0)
        assertTrue(ready.copy(measurement = workflow.state).acquisitionEligible)
        workflow.restart()
        assertTrue(ready.copy(measurement = workflow.state).acquisitionEligible)
        assertEquals(2.0, workflow.state.heightMeters!!, 0.0)
    }

    @Test fun systemBackRestartsOnlyAnActiveCompletedMeasurement() {
        val result = com.malagel.viewy.domain.KnownHeightDistance.estimate(2.0,
            ViewingDirection(1.0, 0.0, 0.5), observation.direction) as com.malagel.viewy.domain.KnownHeightResult.Estimate
        val completed = ready.copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(stage = MeasurementStage.RESULT), result = result, completion = MeasurementCompletion()))
        assertTrue(completed.backRestartsMeasurement)
        for (stage in listOf(MeasurementStage.TOP, MeasurementStage.BOTTOM, MeasurementStage.CORRECTION)) {
            assertFalse(ready.copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(stage = stage))).backRestartsMeasurement)
        }
        assertFalse(completed.copy(selection = selected.back()).backRestartsMeasurement)
        assertFalse(completed.copy(selection = selected.openModes()).backRestartsMeasurement)
        // Once Restart clears completion, Back returns directly to the initial height prompt.
        val workflow = KnownHeightWorkflow().apply { setHeight(2.0); restart() }
        val restarted = completed.copy(measurement = workflow.state)
        assertFalse(restarted.backRestartsMeasurement)
        assertTrue(restarted.backReturnsToInput)
        assertTrue(restarted.acquisitionEligible)
        assertEquals(selected, restarted.selection)
        assertEquals(2.0, restarted.knownHeight.heightMeters!!, 0.0)
    }

    @Test fun systemBackReturnsConfiguredCameraStagesDirectlyToTheInitialHeightPrompt() {
        for (stage in listOf(MeasurementStage.TOP, MeasurementStage.BOTTOM, MeasurementStage.CORRECTION)) {
            val camera = ready.copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(stage = stage)))
            assertTrue(camera.backReturnsToInput)
            assertFalse(camera.copy(selection = selected.back()).backReturnsToInput)
            assertFalse(camera.copy(selection = selected.openModes()).backReturnsToInput)
        }
        assertFalse(ready.copy(measurement = KnownHeightState()).backReturnsToInput)
        val result = com.malagel.viewy.domain.KnownHeightDistance.estimate(2.0,
            ViewingDirection(1.0, 0.0, 0.5), observation.direction) as com.malagel.viewy.domain.KnownHeightResult.Estimate
        assertFalse(ready.copy(measurement = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(stage = MeasurementStage.RESULT), result = result)).backReturnsToInput)
    }

    @Test fun inactiveOrCoveredMeasurementCannotAcquireEvenWithResidualReadyHardware() {
        val hidden = listOf(
            ready.copy(selection = MeasurementSelection()), ready.copy(selection = MeasurementSelection().openModes()),
            ready.copy(selection = selected.openModes()),
            ready.copy(tutorial = com.malagel.viewy.tutorial.TutorialState(methodEntering = true)),
            ready.copy(tutorial = com.malagel.viewy.tutorial.TutorialState(pendingMethod = selected.activeMethod)),
            ready.copy(diagnosticsOpen = true), ready.copy(resumed = false),
            ready.copy(visibility = ready.visibility.copy(surfaceVisible = false)),
            ready.copy(visibility = ready.visibility.copy(windowFocused = false)),
            ready.copy(visibility = ready.visibility.copy(permissionGranted = false)),
            ready.copy(visibility = ready.visibility.copy(covered = true)),
            ready.copy(visibility = ready.visibility.copy(inputEditing = true)),
        )
        assertTrue(ready.acquisitionEligible)
        hidden.forEach { assertFalse(it.toString(), it.acquisitionEligible) }
        // Camera readiness gates orientation in the resource owner, not preview startup eligibility.
        assertTrue(ready.copy(camera = ready.camera.copy(ready = false)).acquisitionEligible)
    }

    @Test fun homeAndMethodsSuspendAcquisitionUntilMeasurementEntry() {
        val method = MeasurementMethod.KNOWN_OBJECT_HEIGHT
        val browsing = selected.openModes().browse(method.mode)
        for (navigation in listOf(selected.openModes(), browsing, browsing.back())) {
            assertFalse(ready.copy(selection = navigation).acquisitionEligible)
        }
        assertFalse(ready.copy(selection = browsing.openModes()).acquisitionEligible)
        assertTrue(ready.copy(selection = browsing.activate(method)).acquisitionEligible)
    }

    @Test fun tutorialPagesAndReopeningSuspendUntilDismissal() {
        val method = MeasurementMethod.KNOWN_OBJECT_HEIGHT
        val tutorials = TutorialCoordinator(object : TutorialSeenStore {
            override fun hasSeen(methodId: String) = true
            override fun markSeen(methodId: String) = Unit
        }, methodTutorials.keys)
        tutorials.selectionChanged(MeasurementSelection().browse(method.mode))
        tutorials.selectionChanged(selected, method)
        assertFalse(ready.copy(tutorial = tutorials.state).acquisitionEligible)
        tutorials.methodEntered(tutorials.state.navigationToken)
        repeat(3) {
            assertTrue(ready.copy(tutorial = tutorials.state).acquisitionEligible)
            tutorials.openManually()
            val id = tutorials.state.card!!.id
            for (page in TutorialPage.entries) {
                tutorials.changePage(id, page)
                assertFalse(ready.copy(tutorial = tutorials.state).acquisitionEligible)
            }
            tutorials.dismiss(id)
        }
        assertTrue(ready.copy(tutorial = tutorials.state).acquisitionEligible)
    }

    @Test fun startupWaitingAndAutomaticRecoveryRemainQuietUntilUserActionIsRequired() {
        val starting = ready.copy(camera = com.malagel.viewy.camera.CameraPreviewState(),
            acquisition = AcquisitionState(running = false))
        assertTrue(starting.acquisitionEligible)
        assertFalse(starting.recoveryVisible)
        assertFalse(starting.copy(camera = starting.camera.copy(messageRes = R.string.camera_waiting)).recoveryVisible)
        val failed = starting.copy(camera = starting.camera.copy(failed = true))
        assertFalse(failed.recoveryVisible) // Automatic recovery is silent.
        assertTrue(failed.copy(cameraFailureVisible = true).recoveryVisible)
        assertTrue(starting.copy(visibility = starting.visibility.copy(permissionGranted = false)).recoveryVisible)
        assertFalse(starting.copy(selection = MeasurementSelection(),
            visibility = starting.visibility.copy(permissionGranted = false)).recoveryVisible)
        assertTrue(starting.copy(visibility = starting.visibility.copy(permissionGranted = false, windowFocused = false)).recoveryVisible)
        assertFalse(ready.copy(acquisition = AcquisitionState(running = false)).recoveryVisible)
    }

    @Test fun suspendedFailureSnapshotsNeverShowRecoveryControlsOnTheMeasurementSurface() {
        val failed = ready.copy(cameraFailureVisible = true)
        assertTrue(failed.recoveryVisible)
        listOf(
            failed.copy(resumed = false),
            failed.copy(visibility = failed.visibility.copy(covered = true)),
            failed.copy(visibility = failed.visibility.copy(inputEditing = true)),
            failed.copy(selection = selected.openModes()),
            failed.copy(tutorial = com.malagel.viewy.tutorial.TutorialState(
                card = com.malagel.viewy.tutorial.TutorialCard(1, selected.activeMethod!!))),
            failed.copy(diagnosticsOpen = true),
        ).forEach { assertFalse(it.recoveryVisible) }
    }

    @Test fun editorAllowsNavigationWhileItsAcquisitionAndInputGatesRemainIndependent() {
        val draft = LengthDraft.open(2.0, LengthUnit.METERS)
        val editing = ready.copy(lengthDraft = draft, visibility = ready.visibility.copy(inputEditing = true))
        assertTrue(editing.canOpenSettings)
        assertTrue(editing.canOpenHelp)
        assertTrue(editing.canEditLength)
        assertEquals(HelpAction.TUTORIAL, helpAction(editing, false, false))
        assertFalse(editing.canCapture)
        assertFalse(editing.acquisitionEligible)
        val covered = listOf(
            editing.copy(visibility = editing.visibility.copy(covered = true)),
            editing.copy(resumed = false),
            editing.copy(tutorial = com.malagel.viewy.tutorial.TutorialState(
                card = com.malagel.viewy.tutorial.TutorialCard(1, selected.activeMethod!!))),
            editing.withDiagnostics(true, true),
        )
        covered.forEach {
            assertSame(draft, it.lengthDraft)
            assertFalse(it.canEditLength)
            assertFalse(it.acquisitionEligible)
        }
        val home = editing.copy(selection = selected.openModes(), lengthDraft = null, measurement = null)
        assertFalse(home.acquisitionEligible)
        assertNull(home.measurement?.lengthInput?.meters)
        assertNull(home.lengthDraft)
    }

    @Test fun instructionsDisappearDuringEditingAndReturnAccordingToCurrentCaptureStage() {
        assertEquals(R.string.measurement_stage_top, stageInstruction(ready.knownHeight, false))
        val bottom = ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(stage = MeasurementStage.BOTTOM, top = observation))
        assertEquals(R.string.measurement_stage_bottom, stageInstruction(bottom, false))
        assertNull(stageInstruction(ready.knownHeight, true))
        assertNull(stageInstruction(bottom, true))
        assertNull(stageInstruction(KnownHeightState(), false))
        val result = com.malagel.viewy.domain.KnownHeightDistance.estimate(2.0,
            ViewingDirection(1.0, 0.0, 0.5), observation.direction) as com.malagel.viewy.domain.KnownHeightResult.Estimate
        assertNull(stageInstruction(ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(stage = MeasurementStage.RESULT), result = result), false))
    }
    @Test fun workspaceIdentityChangesOnlyWhenEnteringANewMethodActivation() {
        val tutorial = com.malagel.viewy.tutorial.TutorialState()
        val fresh = KnownHeightState()
        val home = MeasurementUiState()
        val methods = home.navigateTo(home.selection.browse(selected.activeMethod!!.mode), tutorial, fresh)
        assertEquals(home.methodActivationId, methods.methodActivationId)
        val entered = methods.navigateTo(selected, tutorial, fresh)
        assertTrue(entered.methodActivationId > methods.methodActivationId)
        assertEquals(entered.methodActivationId, entered.navigateTo(selected, tutorial, fresh).methodActivationId)
        val edited = entered.copy(measurement = ready.measurement, lengthDraft = LengthDraft.open(2.0, LengthUnit.METERS))
        val settings = edited.copy(visibility = edited.visibility.copy(covered = true))
        val help = edited.copy(tutorial = tutorial.copy(card = com.malagel.viewy.tutorial.TutorialCard(1, selected.activeMethod!!)))
        for (covered in listOf(settings, help, edited.copy())) {
            assertEquals(entered.methodActivationId, covered.methodActivationId)
            assertSame(edited.lengthDraft, covered.lengthDraft)
        }
        val exiting = edited.navigateTo(selected.openModes(), tutorial, fresh)
        assertEquals(entered.methodActivationId, exiting.methodActivationId) // Outgoing content can finish its fade.
        val browsed = exiting.navigateTo(exiting.selection.browse(selected.activeMethod!!.mode), tutorial, fresh)
        val reentered = browsed.navigateTo(selected, tutorial, fresh)
        assertTrue(reentered.methodActivationId > entered.methodActivationId)
        assertNull(reentered.knownHeight.heightMeters)
        assertNull(reentered.knownHeight.result)
        assertNull(reentered.lengthDraft)
    }

    @Test fun homeAndBackClearLiveHeightWhileOutgoingCameraOrResultSnapshotsStayConsistent() {
        val tutorial = com.malagel.viewy.tutorial.TutorialState()
        val result = com.malagel.viewy.domain.KnownHeightDistance.estimate(2.0,
            ViewingDirection(1.0, 0.0, 0.5), observation.direction) as com.malagel.viewy.domain.KnownHeightResult.Estimate
        for (completed in listOf(false, true)) for (goHome in listOf(false, true)) {
            val methods = MeasurementUiState().navigateTo(selected.openModes().browse(selected.activeMethod!!.mode), tutorial, KnownHeightState())
            val active = methods.navigateTo(selected, tutorial, ready.knownHeight.copy(endpoints = ready.knownHeight.endpoints.copy(stage = if (completed) MeasurementStage.RESULT else MeasurementStage.TOP), result = result.takeIf { completed }, completion = MeasurementCompletion().takeIf { completed }))
            val outgoing = active.knownHeight
            val destination = if (goHome) active.selection.openModes() else active.selection.back()
            val exited = active.navigateTo(destination, tutorial, null)
            assertNull(exited.measurement)
            assertFalse(exited.acquisitionEligible)
            assertEquals(2.0, outgoing.heightMeters!!, 0.0) // Displayed camera labels read this snapshot's height.
            if (completed) assertSame(result, outgoing.result)
            val methodsAgain = if (goHome) exited.navigateTo(exited.selection.browse(selected.activeMethod!!.mode), tutorial, KnownHeightState()) else exited
            val incoming = methodsAgain.navigateTo(selected, tutorial, KnownHeightState())
            assertNotEquals(active.methodActivationId, incoming.methodActivationId)
            assertNull(incoming.knownHeight.result)
            assertNull(incoming.measurement?.lengthInput?.meters)
        }
    }
}
