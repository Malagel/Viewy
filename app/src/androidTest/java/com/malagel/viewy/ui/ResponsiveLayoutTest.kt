package com.malagel.viewy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.malagel.viewy.R
import com.malagel.viewy.domain.KnownDistanceHeight
import com.malagel.viewy.domain.KnownDistanceResult
import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.domain.ViewingDirection
import com.malagel.viewy.measurement.KnownDistanceState
import com.malagel.viewy.measurement.LengthDraft
import com.malagel.viewy.measurement.LengthEditor
import com.malagel.viewy.measurement.LengthUnit
import com.malagel.viewy.measurement.MeasurementCompletion
import com.malagel.viewy.onboarding.OnboardingPage
import com.malagel.viewy.onboarding.OnboardingState
import com.malagel.viewy.settings.AppPreferences
import com.malagel.viewy.settings.SettingsUiState
import com.malagel.viewy.tutorial.TutorialPage
import com.malagel.viewy.ui.theme.ViewyTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Component tests deliberately never mount a ViewModel, camera or sensor adapter. */
@RunWith(Parameterized::class)
class ResponsiveLayoutTest(private val width: Int, private val height: Int, private val font: Float, private val language: String) {
    @get:Rule val compose = createComposeRule()

    private fun content(body: @Composable () -> Unit) {
        compose.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(width.dp, height.dp)) then
                    DeviceConfigurationOverride.FontScale(font) then
                    DeviceConfigurationOverride.Locales(LocaleList(language)),
            ) { ViewyTheme { body() } }
        }
    }

    @Test fun mainPolicyUsesMeasuredTextAndKeepsNormalPortraitsStandard() {
        var layout: MainLayout? = null
        content {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val policy = rememberMainLayout(maxWidth, maxHeight)
                SideEffect { layout = policy }
            }
        }
        compose.runOnIdle {
            if (font == 1f && height >= 800) assertEquals(MainLayout.STANDARD, layout)
            if (width == 280 && height == 360) assertEquals(MainLayout.CONSTRAINED, layout)
            assertNotNull(layout)
        }
    }

    @Test fun keypadKeepsUsableTargetsAndDraftAcrossResizing() {
        var draft by mutableStateOf(LengthDraft.open(null, LengthUnit.METERS))
        var resized by mutableStateOf(false)
        var enter = ""
        var cancel = ""
        var centimeters = ""
        var pixelsPerDp = 1f
        var confirmed: Double? = null
        var cancelled = false
        content {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(
                if (resized) DpSize(280.dp, 360.dp) else DpSize(width.dp, height.dp))) {
                enter = stringResource(R.string.height_enter)
                cancel = stringResource(R.string.cancel)
                centimeters = stringResource(R.string.height_unit_centimeters)
                pixelsPerDp = LocalDensity.current.density
                EmbeddedLengthEditor(draft, knownHeightEditorLabels, true, false, { draft = draft.key(it) },
                    { draft = draft.backspace() }, { draft = draft.switchUnit() },
                    { cancelled = true }, { confirmed = draft.meters })
            }
        }
        compose.onNodeWithText("1").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1.0, draft.meters!!, 0.0) }
        compose.onNodeWithContentDescription(centimeters).performScrollTo().performClick()
        compose.runOnIdle { resized = true }
        compose.onNodeWithText("2").performScrollTo().assertIsDisplayed().also { key ->
            assertTrue(key.fetchSemanticsNode().boundsInRoot.height / pixelsPerDp >= 48f)
            assertTrue(key.fetchSemanticsNode().boundsInRoot.width / pixelsPerDp >= 48f)
        }
        compose.onNodeWithText(enter).performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1.0, confirmed!!, 0.0) }
        compose.onNodeWithContentDescription(cancel).performScrollTo().performClick()
        compose.runOnIdle { assertTrue(cancelled) }
    }

    @Test fun veryNarrowKeypadScrollsRatherThanCompressingTargets() {
        var density = 1f
        var entered = false
        var enter = ""
        content {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(160.dp, 360.dp))) {
                density = LocalDensity.current.density
                enter = stringResource(R.string.height_enter)
                EmbeddedLengthEditor(LengthDraft.open(1.0, LengthUnit.METERS), knownHeightEditorLabels, true, false,
                    {}, {}, {}, {}, { entered = true })
            }
        }
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))[0]
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(10_000f, 0f) }
        val key = compose.onNodeWithText("3").performScrollTo().assertIsDisplayed()
        assertTrue(key.fetchSemanticsNode().boundsInRoot.width / density >= 48f)
        compose.onNodeWithText(enter).performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertTrue(entered) }
    }

    @Test fun lengthPromptAndKeypadUseSuppliedLocalizedCopy() {
        val prompt = LengthPromptSpec(R.drawable.ic_height, R.string.long_distance,
            R.string.long_distance_description, R.string.onboarding_continue)
        val labels = LengthEditorLabels(R.string.result_horizontal_distance, R.string.diag_length, R.string.diag_unavailable)
        val editor = LengthEditor().apply { open(1.0, LengthUnit.METERS) }
        var draft by mutableStateOf<LengthDraft?>(null)
        var promptTitle = ""
        var promptAction = ""
        var editorTitle = ""
        var valueDescription = ""
        var enter = ""
        var rejected = ""
        content {
            promptTitle = stringResource(prompt.title)
            promptAction = stringResource(prompt.action)
            editorTitle = stringResource(labels.title)
            valueDescription = stringResource(labels.valueDescription, "1", "m")
            enter = stringResource(R.string.height_enter)
            rejected = stringResource(labels.applyRejected)
            val current = draft
            if (current == null) {
                LengthPrompt(prompt) { draft = editor.draft }
            } else {
                EmbeddedLengthEditor(current, labels, interactive = true, handleBack = false,
                    onKey = {}, onBackspace = {}, onSwitchUnit = {}, onCancel = { draft = null },
                    onConfirm = { editor.confirm { false }; draft = editor.draft })
            }
        }
        compose.onNodeWithText(promptTitle).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(promptAction).performScrollTo().performClick()
        compose.onNodeWithText(editorTitle).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(valueDescription).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(enter).performScrollTo().performClick()
        compose.onNodeWithText(rejected).performScrollTo().assertIsDisplayed()
    }

    @Test fun knownDistanceShowsLocalizedHeightAndAccessibleDistanceEditing() {
        val estimate = KnownDistanceHeight.estimate(25.0, ViewingDirection(1.0, 0.0, 0.5),
            ViewingDirection(1.0, 0.0, 0.0)) as KnownDistanceResult.Estimate
        val measurement = KnownDistanceState(horizontalDistanceMeters = 25.0, result = estimate,
            completion = MeasurementCompletion())
        var title = ""
        var heightDescription = ""
        var distanceDescription = ""
        var separation = ""
        var disclaimer = ""
        var editClicks = 0
        content {
            title = stringResource(R.string.result_estimated_height)
            heightDescription = stringResource(R.string.height_result, if (language == "es") "12,50 m" else "12.50 m")
            distanceDescription = stringResource(R.string.horizontal_distance_edit, "25", "m")
            separation = stringResource(R.string.result_elevation_difference, if (language == "es") "26,57" else "26.57")
            disclaimer = stringResource(R.string.result_disclaimer)
            val result = verticalLengthResult(measurement, knownDistanceLabels, LengthUnit.METERS) { editClicks++ }
            MeasurementResultOverlay(result, remember { ResultEntryMemory(null) }, interactive = true,
                settleReveal = true, onSurfaceCovered = {})
        }
        compose.onNodeWithText(title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(heightDescription).performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithContentDescription(distanceDescription).performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText(separation).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(disclaimer).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, editClicks) }
    }

    @Test fun permissionAndFooterActionsRemainReachable() {
        var allow = ""
        var next = ""
        var requested = false
        var continued = false
        content {
            allow = stringResource(R.string.camera_permission_allow)
            next = stringResource(R.string.onboarding_not_now)
            OnboardingPageContent(OnboardingPage.PERMISSIONS, OnboardingState(page = OnboardingPage.PERMISSIONS),
                SettingsUiState(preferences = AppPreferences()), {}, { continued = true }, { requested = true })
        }
        compose.onNodeWithText(allow).performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText(next).performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(requested); assertTrue(continued) }
    }

    @Test fun tutorialDocumentationBackAndCloseRemainReachable() {
        var documentation = ""
        var back = ""
        var close = ""
        val actions = mutableSetOf<String>()
        content {
            documentation = stringResource(R.string.tutorial_how_it_works)
            back = stringResource(R.string.tutorial_go_back)
            close = stringResource(R.string.close)
            TutorialPageContent(methodTutorials.getValue(MeasurementMethod.KNOWN_OBJECT_HEIGHT), TutorialPage.IMPORTANT,
                covered = false, animateIllustration = false, onNext = {}, onBack = { actions += "back" },
                onDismiss = { actions += "close" }, onDocumentation = { actions += "documentation" })
        }
        compose.onNodeWithText(documentation).performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(back).performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(close).performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(setOf("documentation", "back", "close"), actions) }
    }

    @Test fun completeDocumentationScrollsWithFixedHeaderAccessibleMathAndBack() {
        var light by mutableStateOf(false)
        var back = ""
        var title = ""
        var lastParagraph = ""
        var pixelsPerDp = 1f
        var returned = false
        val descriptions = mutableListOf<String>()
        content {
            back = stringResource(R.string.back)
            title = stringResource(R.string.tutorial_how_it_works)
            lastParagraph = stringResource(R.string.documentation_p_done)
            pixelsPerDp = LocalDensity.current.density
            val equations = methodDocumentation(MeasurementMethod.KNOWN_OBJECT_HEIGHT)!!.blocks
                .filterIsInstance<DocumentationBlock.Equation>()
            val labels = equations.map { stringResource(it.description) } + listOf(
                stringResource(R.string.documentation_geometry_between),
                stringResource(R.string.documentation_geometry_above),
                stringResource(R.string.documentation_geometry_below),
                stringResource(R.string.documentation_elevation_triangle),
            )
            SideEffect { descriptions.clear(); descriptions.addAll(labels) }
            MaterialTheme(colorScheme = if (light) lightColorScheme() else darkColorScheme()) {
                MethodDocumentationScreen(MeasurementMethod.KNOWN_OBJECT_HEIGHT) { returned = true }
            }
        }
        val initialHeader = compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot
        for (useLight in listOf(false, true)) {
            compose.runOnIdle { light = useLight }
            for (description in descriptions.toList()) {
                val node = compose.onNodeWithContentDescription(description).performScrollTo().assertIsDisplayed()
                val bounds = node.fetchSemanticsNode().boundsInRoot
                assertTrue("Illustration/equation exceeds the window", bounds.width / pixelsPerDp <= width + 1)
                assertTrue("Illustration/equation clipped at the left", bounds.left >= 0)
            }
            compose.onNodeWithText(lastParagraph).performScrollTo().assertIsDisplayed()
            assertEquals(initialHeader, compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot)
            compose.onNodeWithContentDescription(back).assertIsDisplayed()
        }
        compose.onNodeWithContentDescription(back).performClick()
        compose.runOnIdle { assertTrue(returned) }
    }

    @Test fun longResultsKeepReadableTextAndScrollableUnitsInSmallContainers() {
        var unit by mutableStateOf("km")
        val number = if (language == "es") "123.456.789.012.345,67" else "123,456,789,012,345.67"
        content { Box(Modifier.width(200.dp).height(160.dp)) { ResultValue(number, number, unit) } }
        for (label in listOf("m", "ft", "km", "mi")) {
            compose.runOnIdle { unit = label }
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(number).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue(layouts.single().layoutInput.style.fontSize.value >= 28f)
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
    }

    @Test fun backButtonOwnsTheFullTargetAndHonorsDisabledState() {
        var enabled by mutableStateOf(true)
        var clicks = 0
        var density = 1f
        content {
            density = LocalDensity.current.density
            NavigationBackButton({ clicks++ }, label = "Back target", enabled = enabled)
        }
        val back = compose.onNodeWithContentDescription("Back target")
        assertEquals(48f, back.fetchSemanticsNode().boundsInRoot.width / density, 0.5f)
        assertEquals(48f, back.fetchSemanticsNode().boundsInRoot.height / density, 0.5f)
        back.performTouchInput { click(topLeft + androidx.compose.ui.geometry.Offset(2f, 2f)) }
        compose.runOnIdle { assertEquals(1, clicks); enabled = false }
        back.assertIsNotEnabled()
    }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}x{1}, font={2}, {3}")
        fun configurations(): List<Array<Any>> = listOf(
            Triple(393, 852, 1f), Triple(360, 800, 1f), Triple(320, 568, 1.5f), Triple(280, 360, 2f),
            Triple(412, 915, 2f), Triple(800, 1280, 1f), Triple(1280, 800, 1f), Triple(600, 500, 1f),
        ).flatMap { (width, height, font) -> listOf("en", "es").map { arrayOf<Any>(width, height, font, it) } }
    }
}
