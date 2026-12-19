package com.pablojacobi.jarvislive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Guards the format strings against the arguments the code passes. The first
 * failure this catches is a `%f` specifier being formatted with a String,
 * which throws IllegalFormatConversionException at runtime.
 */
class StringResourcesTest {
    @Test
    fun `format specifiers match the arguments used by the activity and service`() {
        val strings = loadStrings("src/main/res/values/strings.xml")

        val lastDetection = String.format(
            Locale.US,
            strings.getValue("last_detection"),
            "0.98",
        )
        assertTrue("last_detection lost the score: $lastDetection", lastDetection.contains("0.98"))

        assertEquals("7", String.format(Locale.US, strings.getValue("count_label"), 7))
        assertTrue(
            String.format(Locale.US, strings.getValue("notification_detections"), 3)
                .contains("3"),
        )
        assertTrue(
            String.format(Locale.US, strings.getValue("threshold_label"), "0.97")
                .contains("0.97"),
        )
    }

    @Test
    fun `every locale defines the same strings`() {
        val english = loadStrings("src/main/res/values/strings.xml")
        val spanish = loadStrings("src/main/res/values-es/strings.xml")
        assertEquals(english.keys, spanish.keys)
    }

    private fun loadStrings(relativePath: String): Map<String, String> {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../app/$relativePath"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("strings.xml not found from ${File(".").absolutePath}")
        val document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(file)
        val nodes = document.getElementsByTagName("string")
        val strings = mutableMapOf<String, String>()
        for (index in 0 until nodes.length) {
            val element = nodes.item(index)
            val name = element.attributes.getNamedItem("name").nodeValue
            strings[name] = element.textContent
        }
        return strings
    }
}
