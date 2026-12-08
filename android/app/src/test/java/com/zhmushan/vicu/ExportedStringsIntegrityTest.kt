package com.zhmushan.vicu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class ExportedStringsIntegrityTest {

    private data class ParsedResources(
        val strings: Map<String, Pair<String, Boolean>>,
        val plurals: Map<String, Map<String, String>>,
    )

    private val residualSwiftTokenRegex = Regex("""%(?:\d+\$)?(?:ll|l|hh|h|q)?@|%(?:\d+\$)?(?:ll|l)[diuoxX]""")
    private val positionalPlaceholderRegex = Regex("""%(\d+)\$(?:[-+# 0]*)(?:\d+)?(?:\.\d+)?([sSdfFeEgGaAcCoxX])""")

    private fun resolveResFile(relativePath: String): File {
        val candidates = listOf(
            File("src/main/res/$relativePath"),
            File("app/src/main/res/$relativePath"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativePath from working dir ${File(".").absolutePath}")
    }

    private fun parseStringsXml(file: File): ParsedResources {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        doc.documentElement.normalize()

        val strings = linkedMapOf<String, Pair<String, Boolean>>()
        val plurals = linkedMapOf<String, Map<String, String>>()

        val children = doc.documentElement.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            val name = node.getAttribute("name")
            assertTrue("Resource element missing name in ${file.path}", name.isNotBlank())

            when (node.tagName) {
                "string" -> {
                    val formattedFalse = node.getAttribute("formatted") == "false"
                    strings[name] = node.textContent to formattedFalse
                }
                "plurals" -> {
                    val items = linkedMapOf<String, String>()
                    val itemNodes = node.getElementsByTagName("item")
                    for (j in 0 until itemNodes.length) {
                        val item = itemNodes.item(j) as Element
                        val qty = item.getAttribute("quantity")
                        items[qty] = item.textContent
                    }
                    plurals[name] = items
                }
            }
        }
        return ParsedResources(strings, plurals)
    }

    private fun unescapeAndroidResourceText(raw: String): String =
        raw.replace("\\'", "'")
            .replace("\\\"", "\"")
            .replace("\\n", "\n")
            .replace("\\t", "\t")
            .replace("\\\\", "\\")

    private fun verifyStringFormatCompatibility(key: String, rawText: String, formattedFalse: Boolean) {
        assertFalse(
            "Residual Swift placeholder found in '$key': $rawText",
            residualSwiftTokenRegex.containsMatchIn(rawText),
        )
        if (formattedFalse) return

        val matches = positionalPlaceholderRegex.findAll(rawText).toList()
        if (matches.isEmpty()) return

        val maxArgIndex = matches.maxOf { it.groupValues[1].toInt() }
        val args = Array<Any>(maxArgIndex) { "TEST" }
        for (match in matches) {
            val idx = match.groupValues[1].toInt() - 1
            val conv = match.groupValues[2].lowercase(Locale.US)
            args[idx] = when (conv) {
                "d", "o", "x" -> 42
                "f", "e", "g", "a" -> 12.34
                "c" -> 'A'
                else -> "AAPL"
            }
        }
        val unescaped = unescapeAndroidResourceText(rawText)
        String.format(Locale.US, unescaped, *args)
    }

    @Test
    fun `exported English and Simplified Chinese resources are valid and symmetric`() {
        val enRes = parseStringsXml(resolveResFile("values/strings.xml"))
        val zhRes = parseStringsXml(resolveResFile("values-zh-rCN/strings.xml"))

        assertTrue("Expected at least 1200 exported strings", enRes.strings.size >= 1200)
        assertTrue("Expected at least 1 exported plurals entry", enRes.plurals.isNotEmpty())
        assertEquals("String key sets between en and zh-rCN must match", enRes.strings.keys, zhRes.strings.keys)
        assertEquals("Plurals key sets between en and zh-rCN must match", enRes.plurals.keys, zhRes.plurals.keys)

        enRes.strings.forEach { (key, value) ->
            verifyStringFormatCompatibility("en:$key", value.first, value.second)
        }
        zhRes.strings.forEach { (key, value) ->
            verifyStringFormatCompatibility("zh-rCN:$key", value.first, value.second)
        }
        enRes.plurals.forEach { (key, items) ->
            items.forEach { (qty, text) -> verifyStringFormatCompatibility("en:$key[$qty]", text, false) }
        }
        zhRes.plurals.forEach { (key, items) ->
            items.forEach { (qty, text) -> verifyStringFormatCompatibility("zh-rCN:$key[$qty]", text, false) }
        }
    }
}
