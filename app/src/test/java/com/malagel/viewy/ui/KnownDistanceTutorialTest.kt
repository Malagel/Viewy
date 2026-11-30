package com.malagel.viewy.ui

import com.malagel.viewy.R
import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.tutorial.TutorialPage
import com.malagel.viewy.ui.TutorialBlock.Paragraph
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KnownDistanceTutorialTest {
    @Test fun instructionsIntroduceKnownDistanceBeforeIllustrationAndCaptureSteps() {
        val tutorial = methodTutorials.getValue(MeasurementMethod.KNOWN_DISTANCE)
        assertEquals(R.string.known_distance_method, tutorial.title)
        assertEquals(listOf(
            TutorialSection(null, listOf(Paragraph(R.string.tutorial_known_distance_intro))),
            TutorialSection(null, listOf(TutorialBlock.KnownDistanceIllustration)),
            TutorialSection(R.string.tutorial_steps, listOf(
                Paragraph(R.string.tutorial_known_distance_step_1),
                Paragraph(R.string.tutorial_known_height_step_2),
                Paragraph(R.string.tutorial_known_height_step_3),
            )),
        ), tutorial.pages.getValue(TutorialPage.INSTRUCTIONS))
    }

    @Test fun importantReusesCaptureTipsAndAddsHorizontalDistanceAndVerticalAlignment() {
        val tutorial = methodTutorials.getValue(MeasurementMethod.KNOWN_DISTANCE)
        assertEquals(listOf(TutorialSection(R.string.tutorial_known_height_tips, listOf(
            TutorialBlock.BulletList(listOf(
                R.string.tutorial_known_height_tip_1,
                R.string.tutorial_known_height_tip_2,
                R.string.tutorial_known_height_tip_3,
                R.string.tutorial_known_distance_tip_horizontal,
                R.string.tutorial_known_distance_tip_vertical,
            )),
        ))), tutorial.pages.getValue(TutorialPage.IMPORTANT))
    }

    @Test fun separateTutorialResourcesCoverEnglishAndSpanishIncludingImageDescription() {
        val expected = setOf(
            "tutorial_known_distance_intro",
            "tutorial_known_distance_step_1",
            "tutorial_known_distance_tip_horizontal",
            "tutorial_known_distance_tip_vertical",
            "tutorial_known_distance_animation_description",
        )
        for (directory in listOf("values", "values-es")) {
            val path = "src/main/res/$directory/known_distance_tutorial.xml"
            val file = File(path).takeIf { it.isFile } ?: File("app/$path")
            val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                .getElementsByTagName("string")
            val names = (0 until strings.length).map { index ->
                val node = strings.item(index)
                val name = node.attributes.getNamedItem("name").nodeValue
                assertTrue("Empty string in $directory: $name", node.textContent.isNotBlank())
                name
            }
            assertEquals(directory, expected.size, names.size)
            assertEquals(directory, expected, names.toSet())
        }
    }
}
