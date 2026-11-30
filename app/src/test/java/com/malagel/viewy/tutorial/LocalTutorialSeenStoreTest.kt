package com.malagel.viewy.tutorial

import android.content.SharedPreferences
import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.measurement.MeasurementSelection
import com.malagel.viewy.ui.methodTutorials
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class LocalTutorialSeenStoreTest {
    @Test fun completionIsNamespacedByStableIdAndSurvivesStoreReconstruction() {
        val file = PreferenceFile()
        val store = LocalTutorialSeenStore(file.preferences)
        assertFalse(store.hasSeen("known_object_height"))
        store.markSeen("another_method")
        assertFalse(store.hasSeen("known_object_height"))
        store.markSeen("known_object_height")
        val restored = LocalTutorialSeenStore(file.preferences)
        assertTrue(restored.hasSeen("known_object_height"))
        assertTrue(restored.hasSeen("another_method"))
        assertFalse(restored.hasSeen("a_future_method"))
        assertEquals(setOf("seen.known_object_height", "seen.another_method"), file.values.keys)
    }

    @Test fun newCoordinatorUsesPersistedCompletionWithoutPersistingSelectionOrPage() {
        val file = PreferenceFile()
        val method = MeasurementMethod.KNOWN_OBJECT_HEIGHT
        val browsing = MeasurementSelection().browse(method.mode)
        fun activate(coordinator: TutorialCoordinator) {
            coordinator.selectionChanged(browsing)
            coordinator.selectionChanged(browsing.activate(method), method)
            coordinator.methodEntered(coordinator.state.navigationToken)
        }
        val first = TutorialCoordinator(LocalTutorialSeenStore(file.preferences), setOf(method))
        activate(first)
        assertTrue(file.values.isEmpty())
        first.dismiss(first.state.card!!.id)
        val nextLaunch = TutorialCoordinator(LocalTutorialSeenStore(file.preferences), setOf(method))
        assertNull(nextLaunch.state.card)
        activate(nextLaunch)
        assertNull(nextLaunch.state.card)
        nextLaunch.openManually()
        assertEquals(TutorialPage.INSTRUCTIONS, nextLaunch.state.card!!.page)
        assertEquals(mapOf("seen.known_object_height" to true), file.values)
    }

    @Test fun knownDistanceAndKnownHeightCompleteIndependentlyAcrossTutorialNavigationAndReconstruction() {
        val file = PreferenceFile()
        val height = MeasurementMethod.KNOWN_OBJECT_HEIGHT
        val distance = MeasurementMethod.KNOWN_DISTANCE
        fun newCoordinator() = TutorialCoordinator(LocalTutorialSeenStore(file.preferences), methodTutorials.keys)
        fun TutorialCoordinator.activate(method: MeasurementMethod) {
            val browsing = MeasurementSelection().browse(method.mode)
            selectionChanged(browsing)
            selectionChanged(browsing.activate(method), method)
            assertNull(state.card)
            methodEntered(state.navigationToken)
        }

        val firstLaunch = newCoordinator()
        firstLaunch.activate(height)
        firstLaunch.dismiss(firstLaunch.state.card!!.id)
        val onlyHeightSeen = mapOf("seen.known_object_height" to true)
        assertEquals(onlyHeightSeen, file.values)

        val distanceLaunch = newCoordinator()
        distanceLaunch.activate(distance)
        val instructions = distanceLaunch.state.card!!
        assertEquals(distance, instructions.method)
        assertEquals(TutorialPage.INSTRUCTIONS, instructions.page)
        distanceLaunch.openDocumentation(instructions.id)
        assertEquals(instructions, distanceLaunch.state.card)
        distanceLaunch.changePage(instructions.id, TutorialPage.IMPORTANT)
        val important = instructions.copy(page = TutorialPage.IMPORTANT)
        distanceLaunch.openDocumentation(instructions.id)
        assertEquals(important.copy(documentationOpen = true), distanceLaunch.state.card)
        distanceLaunch.back(instructions.id)
        assertEquals(important, distanceLaunch.state.card)
        assertEquals(onlyHeightSeen, file.values)

        val afterUndismissedHelp = newCoordinator()
        afterUndismissedHelp.activate(distance)
        val replay = afterUndismissedHelp.state.card!!
        assertEquals(distance, replay.method)
        assertEquals(TutorialPage.INSTRUCTIONS, replay.page)
        afterUndismissedHelp.dismiss(replay.id)
        val bothSeen = onlyHeightSeen + ("seen.known_distance" to true)
        assertEquals(bothSeen, file.values)

        val afterCompletion = newCoordinator()
        for (method in listOf(height, distance)) {
            afterCompletion.activate(method)
            assertNull(afterCompletion.state.card)
        }
        afterCompletion.openManually()
        val manual = afterCompletion.state.card!!
        assertEquals(distance, manual.method)
        assertEquals(TutorialPage.INSTRUCTIONS, manual.page)
        assertFalse(manual.documentationOpen)
        assertEquals(bothSeen, file.values)
    }

    /** Exercises the Android preference adapter API without an Android runtime or new test dependency. */
    private class PreferenceFile {
        val values = mutableMapOf<String, Boolean>()
        val preferences: SharedPreferences = proxy(SharedPreferences::class.java) { name, args ->
            when (name) {
                "getBoolean" -> values[args[0]] ?: args[1]
                "edit" -> editor()
                else -> error("Unexpected preference call: $name")
            }
        }

        private fun editor(): SharedPreferences.Editor {
            val pending = mutableMapOf<String, Boolean>()
            lateinit var editor: SharedPreferences.Editor
            editor = proxy(SharedPreferences.Editor::class.java) { name, args ->
                when (name) {
                    "putBoolean" -> { pending[args[0] as String] = args[1] as Boolean; editor }
                    "apply" -> { values.putAll(pending); null }
                    else -> error("Unexpected editor call: $name")
                }
            }
            return editor
        }

        private fun <T : Any> proxy(type: Class<T>, action: (String, Array<out Any?>) -> Any?): T =
            checkNotNull(type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
                action(method.name, args ?: emptyArray())
            }))
    }
}
