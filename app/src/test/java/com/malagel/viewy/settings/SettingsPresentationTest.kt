package com.malagel.viewy.settings

import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.domain.ViewingDirection
import com.malagel.viewy.measurement.*
import com.malagel.viewy.orientation.*
import com.malagel.viewy.ui.MeasurementUiState
import com.malagel.viewy.ui.knownHeight
import com.malagel.viewy.tutorial.TutorialCard
import com.malagel.viewy.tutorial.TutorialState
import org.junit.Assert.*
import org.junit.Test

class SettingsPresentationTest {
    @Test fun onlyEnglishAndSpanishAreSelectable() {
        assertEquals(listOf("en", "es"), AppLanguage.entries.map { it.tags })
        for (choice in AppLanguage.entries) assertEquals(choice, AppLanguage.resolve(choice.tags, ""))
    }

    @Test fun automaticLanguageUsesTheFirstSupportedDevicePreferenceOrEnglish() {
        for ((tags, expected) in listOf(
            "es-CL" to AppLanguage.SPANISH,
            "en-US" to AppLanguage.ENGLISH,
            "fr-FR" to AppLanguage.ENGLISH,
            "fr-FR,es-CL,en-US" to AppLanguage.SPANISH,
            "fr-FR,en-US,es-CL" to AppLanguage.ENGLISH,
            "es-CL,en-US" to AppLanguage.SPANISH,
            "en-US,es-CL" to AppLanguage.ENGLISH,
            "ja-JP,de-DE" to AppLanguage.ENGLISH,
            "" to AppLanguage.ENGLISH,
        )) assertEquals(tags, expected, AppLanguage.resolve("", tags))
    }

    @Test fun androidOwnedOverridesWinOverDeviceChanges() {
        for (choice in AppLanguage.entries) {
            // Both in-app and system per-app selections are represented by Android's locale tags.
            val androidTags = choice.tags
            for (deviceTags in listOf("en-US", "es-CL", "fr-FR,es-ES")) {
                assertEquals(choice, AppLanguage.resolve(androidTags, deviceTags))
            }
        }
    }

    @Test fun emptyLegacyOverrideContinuesFollowingDeviceChanges() {
        // Existing automatic installations and a system-level reset both have an empty override.
        val androidTags = ""
        assertEquals(AppLanguage.ENGLISH, AppLanguage.resolve(androidTags, "en-US"))
        assertEquals(AppLanguage.SPANISH, AppLanguage.resolve(androidTags, "fr-FR,es-CL"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.resolve(androidTags, "de-DE"))
    }

    @Test fun settingsBackReturnsThroughTheParentAndFreshSessionsStartClosed() {
        val fresh = SettingsUiState()
        assertSame(fresh, fresh.developer())
        assertSame(fresh, fresh.languages())
        val saved = AppPreferences(MeasurementUnits.IMPERIAL, true)
        val settings = fresh.copy(preferences = saved).open()
        assertEquals(SettingsDestination.MAIN, settings.destination)
        assertEquals(SettingsDestination.DEVELOPER, settings.developer().destination)
        assertEquals(SettingsDestination.LANGUAGE, settings.languages().destination)
        for (child in listOf(settings.developer(), settings.languages())) {
            assertEquals(settings, child.back())
            assertSame(saved, child.preferences)
            assertEquals(SettingsDestination.CLOSED, child.back().back().destination)
        }
        assertEquals(SettingsDestination.CLOSED, SettingsUiState().destination)
        assertNull(SettingsUiState().preferences)
        assertFalse(SettingsUiState().canEdit)
        for (status in listOf(ResetStatus.REQUESTING, ResetStatus.ACCEPTED)) {
            val locked = settings.copy(reset = status)
            assertFalse(locked.canEdit)
            assertSame(locked, locked.back())
            assertSame(locked, locked.developer())
            assertSame(locked, locked.languages())
            assertSame(locked, locked.open())
        }
        assertFalse(SettingsUiState(preferences = AppPreferences(), writing = true).canEdit)
        assertFalse(SettingsUiState(preferences = AppPreferences(), storageError = true).canEdit)
    }

    @Test fun selectionAndPendingOrVisibleTutorialsExcludeSettings() {
        val method = MeasurementMethod.KNOWN_OBJECT_HEIGHT
        val inactive = MeasurementUiState(selection = MeasurementSelection().openModes())
        assertTrue(inactive.canOpenSettings)
        assertTrue(MeasurementUiState().canOpenSettings)
        val active = inactive.copy(selection = inactive.selection.openModes().browse(method.mode).activate(method))
        assertTrue(active.canOpenSettings)
        assertFalse(active.copy(tutorial = TutorialState(pendingMethod = method)).canOpenSettings)
        assertFalse(active.copy(tutorial = TutorialState(card = TutorialCard(1, method))).canOpenSettings)
        assertTrue(active.copy(selection = active.selection.openModes()).canOpenSettings)
    }

    @Test fun languageApplicationKeepsTheSelectorVisibleUntilExplicitBack() {
        val settings = SettingsUiState(preferences = AppPreferences()).open().languages()
        val requests = mutableListOf<AppLanguage>()
        for (language in listOf(AppLanguage.SPANISH, AppLanguage.ENGLISH, AppLanguage.ENGLISH)) {
            settings.selectLanguage(language) { choice ->
                // Locale application must keep the language selector active.
                assertEquals(SettingsDestination.LANGUAGE, settings.destination)
                requests += choice
            }
            assertEquals(SettingsDestination.LANGUAGE, settings.destination)
        }
        assertEquals(listOf(AppLanguage.SPANISH, AppLanguage.ENGLISH, AppLanguage.ENGLISH), requests)
        assertEquals(SettingsDestination.MAIN, settings.back().destination)
        for (blocked in listOf(settings.back(), settings.back().back(),
            settings.copy(reset = ResetStatus.REQUESTING), settings.copy(reset = ResetStatus.ACCEPTED))) {
            blocked.selectLanguage(AppLanguage.SPANISH) { fail("Locale change outside an unlocked language selector") }
        }
    }

    @Test fun globalUnitChangesAndSettingsBrowsingLeaveCapturesAndCalculatedResultUntouched() {
        val workflow = KnownHeightWorkflow()
        workflow.setHeight(lengthInMeters("6,125", MeasurementUnits.IMPERIAL.lengthUnit)!!)
        workflow.cameraReady(true)
        val quality = OrientationQuality(13, 480_000_000L, 0, 0.0, 0.0, 0.0, 3, CaptureStatus.READY)
        fun observation(z: Double, time: Long) = OrientationObservation(
            ViewingDirection(1.0, 0.0, z), time, "frame", OrientationSource.GAME_ROTATION_VECTOR, quality, "camera")
        val top = observation(0.5, 2_000_000_000L)
        val bottom = observation(0.0, 3_000_000_000L)
        workflow.update(top, "frame", true, top.timestampNanos)
        workflow.capture(CaptureResult.Captured(top), top.timestampNanos)
        workflow.update(bottom, "frame", true, bottom.timestampNanos)
        workflow.capture(CaptureResult.Captured(bottom), bottom.timestampNanos)
        val before = workflow.state
        assertNotNull(before.result)
        val method = MeasurementMethod.KNOWN_OBJECT_HEIGHT
        val screen = MeasurementUiState(selection = MeasurementSelection().browse(method.mode).activate(method),
            measurement = before)
        for (destination in SettingsDestination.entries) {
            for (units in MeasurementUnits.entries) {
                val settings = SettingsUiState(AppPreferences(units), destination)
                assertEquals(6.125, MeasurementUnits.IMPERIAL.lengthUnit.fromMeters(before.heightMeters!!), 1e-12)
                assertTrue(settings.preferences!!.units.lengthUnit.fromMeters(before.result!!.horizontalDistanceMeters) > 0)
                assertSame(before, workflow.state)
                assertSame(before.result, screen.knownHeight.result)
                assertSame(top, screen.knownHeight.endpoints.top)
                assertSame(bottom, screen.knownHeight.endpoints.bottom)
                assertTrue(screen.requiresCamera)
                assertFalse(screen.acquisitionEligible)
            }
        }
        // Resource interruption preserves the completed immutable measurement.
        workflow.cameraReady(false)
        assertEquals(before.heightMeters, workflow.state.heightMeters)
        assertSame(before.endpoints.top, workflow.state.endpoints.top)
        assertSame(before.result, workflow.state.result)
        assertEquals(MeasurementUnits.METRIC, MeasurementUnits.IMPERIAL.switched())
        assertEquals(MeasurementUnits.IMPERIAL, MeasurementUnits.METRIC.switched())
    }
}
