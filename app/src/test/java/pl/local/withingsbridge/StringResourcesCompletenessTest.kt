package pl.local.withingsbridge

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every UI string must exist in English (default) and Polish, with the same format placeholders. */
class StringResourcesCompletenessTest {
    private fun resDir(): File = listOf("src/main/res", "app/src/main/res").map(::File).first { it.isDirectory }

    private fun load(dir: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(resDir(), "$dir/strings.xml"))
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val n = nodes.item(i)
            n.attributes.getNamedItem("name").nodeValue to n.textContent
        }
    }

    private val placeholder = Regex("%(\\d+\\$)?[sd]")

    @Test fun bothLanguagesHaveTheSameKeys() {
        val en = load("values"); val pl = load("values-pl")
        assertEquals("missing in pl", emptySet<String>(), en.keys - pl.keys)
        assertEquals("missing in en", emptySet<String>(), pl.keys - en.keys)
    }

    @Test fun placeholdersMatchAndValuesAreNotBlank() {
        val en = load("values"); val pl = load("values-pl")
        for ((k, v) in en) {
            assertTrue("blank en: $k", v.isNotBlank())
            assertTrue("blank pl: $k", pl.getValue(k).isNotBlank())
            assertEquals("placeholders differ: $k", placeholder.findAll(v).map { it.value }.sorted().toList(), placeholder.findAll(pl.getValue(k)).map { it.value }.sorted().toList())
        }
    }

    @Test fun defaultResourcesContainNoPolishDiacritics() {
        val polish = Regex("[ąćęłńóśźżĄĆĘŁŃÓŚŹŻ]")
        // The bilingual first-run title intentionally names both languages.
        load("values").filterKeys { it != "lang_screen_title" }.filterValues { polish.containsMatchIn(it) }.let { assertEquals("Polish text in default values: ${it.keys}", emptyMap<String, String>(), it) }
    }

    @Test fun localeConfigListsPolishAndEnglish() {
        val text = File(resDir(), "xml/locales_config.xml").readText()
        assertTrue(text.contains("\"en\"") && text.contains("\"pl\""))
    }
}
