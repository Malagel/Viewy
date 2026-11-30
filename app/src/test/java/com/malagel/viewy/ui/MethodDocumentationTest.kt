package com.malagel.viewy.ui

import com.malagel.viewy.domain.MeasurementMethod
import com.malagel.viewy.R
import java.io.File
import java.security.MessageDigest
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test

class MethodDocumentationTest {
    @Test fun coverageIncludesFirstEntranceFrameExitAndReversedEntrance() {
        assertFalse(documentationCoversTutorial(false, false, false))
        assertTrue(documentationCoversTutorial(false, true, false))
        assertTrue(documentationCoversTutorial(false, true, true))
        assertTrue(documentationCoversTutorial(true, true, false))
        assertTrue(documentationCoversTutorial(true, false, false))
        assertTrue(documentationCoversTutorial(true, false, true))
        // Back may reverse before the opening transition reaches its first settled state.
        assertTrue(documentationCoversTutorial(false, false, true))
    }

    @Test fun everyTutorialHasDocumentationSelectedByMethodIdentity() {
        assertEquals(methodTutorials.keys, MeasurementMethod.entries.filter { methodDocumentation(it) != null }.toSet())
        methodTutorials.forEach { (method, tutorial) ->
            val content = methodDocumentation(method)!!
            assertEquals(tutorial.title, content.title)
            assertTrue(content.blocks.first() is DocumentationBlock.Paragraph)
            assertTrue(content.blocks.filterIsInstance<DocumentationBlock.Paragraph>().size >= 2)
        }
    }

    private fun file(path: String) = File(path).takeIf { it.exists() } ?: File("../$path")
    private fun resources(locale: String, filename: String = "strings.xml") = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(file("app/src/main/res/$locale/$filename")).getElementsByTagName("string").let { nodes ->
            (0 until nodes.length).associate { index ->
                val node = nodes.item(index)
                node.attributes.getNamedItem("name").nodeValue to node.textContent.replace("\\'", "'")
            }
        }
    private fun stringName(id: Int) = R.string::class.java.fields.single { it.getInt(null) == id }.name
    private fun drawableName(id: Int) = R.drawable::class.java.fields.single { it.getInt(null) == id }.name

    /** Fingerprints retain every paragraph, list entry, heading, equation position and illustration.
     * English is the supplied article, with markup removed only for comparison; Spanish is its translation.
     */
    @Test fun knownObjectHeightRetainsItsWordingAndBlockOrderInBothLanguages() {
        val content = methodDocumentation(MeasurementMethod.KNOWN_OBJECT_HEIGHT)!!
        assertEquals(37, content.blocks.filterIsInstance<DocumentationBlock.Paragraph>().size)
        assertEquals(8, content.blocks.filterIsInstance<DocumentationBlock.Heading>().size)
        assertEquals(listOf(6, 3), content.blocks.filterIsInstance<DocumentationBlock.BulletList>().map { it.items.size })
        assertEquals(13, content.blocks.filterIsInstance<DocumentationBlock.Equation>().size)
        assertEquals(1, content.blocks.count { it == DocumentationBlock.KnownHeightGeometry })
        for ((locale, expected) in mapOf(
            "values" to "7ce1142d20fa1a93b417faed87bc577f723804f07a954b760f7461a5b28e4082",
            "values-es" to "130fae2e8285879e1aff45886eece43bca219e5a721965c7827019335fabaa27",
        )) {
            val strings = resources(locale)
            fun text(id: Int): String {
                val name = stringName(id).removePrefix("documentation_")
                return name.replaceFirst('_', ':') + "\n" + strings.getValue("documentation_$name")
            }
            val records = content.blocks.flatMap { block -> when (block) {
                is DocumentationBlock.Heading -> {
                    assertEquals(stringName(block.text).startsWith("documentation_s_"), block.subheading)
                    listOf(text(block.text))
                }
                is DocumentationBlock.Paragraph -> listOf(text(block.text))
                is DocumentationBlock.BulletList -> block.items.map(::text)
                is DocumentationBlock.Equation -> listOf("e:" + drawableName(block.drawable).removePrefix("documentation_eq_") + "\n")
                DocumentationBlock.KnownHeightGeometry -> listOf("i:geometry\n")
                DocumentationBlock.ElevationTriangle -> emptyList() // Added illustration leaves the supplied wording unchanged.
                is DocumentationBlock.Image -> error("Unexpected image in the supplied article")
            } }
            val hash = MessageDigest.getInstance("SHA-256").digest(records.joinToString("\n\n").toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            assertEquals("Article changed: $locale", expected, hash)
            assertEquals(if (locale == "values") "How does it work?" else "¿Cómo funciona?",
                strings.getValue("tutorial_how_it_works"))
        }
    }

    @Test fun equationsHaveOfflineVectorAssetsAndLocalizedSpokenDescriptions() {
        val equations = methodDocumentation(MeasurementMethod.KNOWN_OBJECT_HEIGHT)!!.blocks
            .filterIsInstance<DocumentationBlock.Equation>()
        val source = file("docs/assets/known-height-equations.json").readText()
        val expectedLatex = listOf(
            """\tan(\theta)=\frac{\text{opposite}}{\text{adjacent}}""",
            """y_t=D\tan(\alpha)""", """y_b=D\tan(\beta)""", """H=y_t-y_b""",
            """H=D\tan(\alpha)-D\tan(\beta)""", """H=D\left(\tan(\alpha)-\tan(\beta)\right)""",
            """\boxed{D=\frac{H}{\tan(\alpha)-\tan(\beta)}}""",
            """\vec v=(x,y,z)""", """\vec v=(-1,0,0)""", """r=\sqrt{x^2+y^2}""",
            """\tan(\theta)=\frac{z}{r}""", """\theta=\operatorname{atan2}(z,r)""",
            """\boxed{\theta=\operatorname{atan2}\left(z,\sqrt{x^2+y^2}\right)}""",
        )
        val actualLatex = Regex("\"latex\": \"([^\"]+)\"").findAll(source).map { it.groupValues[1] }.toList()
        assertEquals(expectedLatex.map { it.replace("\\", "\\\\") }, actualLatex)
        equations.forEach { equation ->
            val name = drawableName(equation.drawable)
            assertEquals(name, stringName(equation.description))
            listOf("values", "values-es").forEach { locale ->
                assertTrue(resources(locale).getValue(name).isNotBlank())
            }
            assertVectorEquation(name, boxed = name.endsWith("_distance") || name.endsWith("_elevation"))
        }
        assertTrue(file("app/src/main/res/drawable-es/documentation_eq_tangent.xml").isFile)
        assertNotEquals(file("app/src/main/res/drawable/documentation_eq_tangent.xml").readText(),
            file("app/src/main/res/drawable-es/documentation_eq_tangent.xml").readText())
    }

    @Test fun knownDistanceDerivesHeightAndReusesTheApplicableIllustrations() {
        val content = methodDocumentation(MeasurementMethod.KNOWN_DISTANCE)!!
        assertEquals(R.string.known_distance_method, content.title)
        val blocks = content.blocks
        assertEquals(DocumentationBlock.Paragraph(R.string.known_distance_documentation_intro), blocks.first())
        assertEquals(listOf(DocumentationBlock.KnownHeightGeometry, DocumentationBlock.ElevationTriangle),
            blocks.filter { it == DocumentationBlock.KnownHeightGeometry || it == DocumentationBlock.ElevationTriangle })
        val equations = blocks.filterIsInstance<DocumentationBlock.Equation>()
        assertEquals(listOf(
            R.drawable.documentation_eq_tangent,
            R.drawable.documentation_eq_top,
            R.drawable.documentation_eq_bottom,
            R.drawable.documentation_eq_height,
            R.drawable.documentation_eq_substitution,
            R.drawable.documentation_eq_height_result,
            R.drawable.documentation_eq_vector,
            R.drawable.documentation_eq_horizontal,
            R.drawable.documentation_eq_elevation,
            R.drawable.documentation_eq_slope,
        ), equations.map { it.drawable })
        equations.forEach { assertEquals(drawableName(it.drawable), stringName(it.description)) }

        val source = file("docs/assets/known-distance-equations.json").readText()
        val latex = """\boxed{H=D\left(\tan(\alpha)-\tan(\beta)\right)}"""
        assertTrue(source.contains(latex.replace("\\", "\\\\")))
        assertVectorEquation("documentation_eq_height_result", boxed = true)
    }

    @Test fun knownDistanceArticleHasCompleteEnglishAndSpanishResources() {
        val blocks = methodDocumentation(MeasurementMethod.KNOWN_DISTANCE)!!.blocks
        val referencedNames = blocks.flatMap { block -> when (block) {
            is DocumentationBlock.Heading -> listOf(block.text)
            is DocumentationBlock.Paragraph -> listOf(block.text)
            is DocumentationBlock.BulletList -> block.items
            is DocumentationBlock.Equation -> listOf(block.description)
            is DocumentationBlock.Image -> listOfNotNull(block.description, block.caption)
            DocumentationBlock.KnownHeightGeometry, DocumentationBlock.ElevationTriangle -> emptyList()
        } }.map(::stringName).toSet()
        val english = resources("values", "known_distance_documentation.xml")
        val spanish = resources("values-es", "known_distance_documentation.xml")
        assertEquals(english.keys, spanish.keys)
        assertEquals(referencedNames - resources("values").keys, english.keys)
        for ((locale, article) in mapOf("values" to english, "values-es" to spanish)) {
            val shared = resources(locale)
            assertTrue(article.keys.intersect(shared.keys).isEmpty())
            val strings = shared + article
            referencedNames.forEach { name -> assertTrue("$locale/$name", strings.getValue(name).isNotBlank()) }
        }
    }

    private fun assertVectorEquation(name: String, boxed: Boolean) {
        val android = "http://schemas.android.com/apk/res/android"
        val xml = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
            .parse(file("app/src/main/res/drawable/$name.xml"))
        val root = xml.documentElement
        assertEquals("vector", root.tagName)
        assertTrue(root.getAttributeNS(android, "viewportWidth").toFloat() > 0)
        assertTrue(root.getAttributeNS(android, "viewportHeight").toFloat() > 0)
        val paths = root.getElementsByTagName("path")
        assertTrue(paths.length > 0)
        val strokes = (0 until paths.length).count { index ->
            paths.item(index).attributes.getNamedItemNS(android, "strokeColor") != null
        }
        assertEquals(if (boxed) 1 else 0, strokes)
        for (index in 0 until paths.length) {
            val data = paths.item(index).attributes.getNamedItemNS(android, "pathData").nodeValue
            assertTrue(data.isNotBlank())
            assertTrue("Overly complex vector path", data.length < 3000)
        }
    }

    @Test fun allThreeGeometricCasesHaveLocalizedLabelsAndDescriptions() {
        for (locale in listOf("values", "values-es")) {
            val strings = resources(locale)
            for (case in listOf("between", "above", "below")) {
                assertTrue(strings.getValue("documentation_case_$case").isNotBlank())
                assertTrue(strings.getValue("documentation_geometry_$case").length > 100)
            }
            assertTrue(strings.values.none { it.contains("[Image showing the three cases]") })
        }
    }

    @Test fun elevationTriangleFollowsTheTrigonometryIntroductionAndHasBothLanguages() {
        val blocks = methodDocumentation(MeasurementMethod.KNOWN_OBJECT_HEIGHT)!!.blocks
        assertEquals(1, blocks.count { it == DocumentationBlock.ElevationTriangle })
        val index = blocks.indexOf(DocumentationBlock.ElevationTriangle)
        assertEquals(DocumentationBlock.Paragraph(R.string.documentation_p_quantities), blocks[index - 1])
        assertEquals(DocumentationBlock.Paragraph(R.string.documentation_p_relationship), blocks[index + 1])
        for (locale in listOf("values", "values-es")) {
            assertTrue(resources(locale).getValue("documentation_elevation_triangle").isNotBlank())
        }
    }

}
