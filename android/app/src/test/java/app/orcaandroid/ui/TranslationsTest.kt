package app.orcaandroid.ui

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** A translated text that asks for a value the app does not pass, or for one of another type, ends the app where it is shown. */
class TranslationsTest {
    private val res = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "core/jni/EngineCalls.cpp").isFile }.let { File(it, "app/src/main/res") }

    /** Name (and quantity) -> text. */
    private fun texts(folder: File): Map<String, String> = folder.listFiles { f -> f.extension == "xml" }!!.flatMap { f ->
        val children = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement.childNodes
        (0 until children.length).mapNotNull { children.item(it) as? Element }.flatMap { e ->
            val name = e.getAttribute("name")
            when (e.tagName) {
                "string" -> listOf(name to e.textContent)
                "plurals" -> e.getElementsByTagName("item").let { items -> List(items.length) { items.item(it) as Element } }.map { "$name/${it.getAttribute("quantity")}" to it.textContent }
                else -> emptyList()
            }
        }
    }.toMap()

    /** "%1$s of %d %%" -> 1s, 1d: which value it takes, and how. */
    private fun values(text: String): Set<String> {
        var next = 0
        return Regex("""%(?:(\d+)\$)?[-#+0,(]*\d*(?:\.\d+)?([a-zA-Z%])""").findAll(text).mapNotNull { m ->
            val (place, type) = m.destructured
            if (type == "%") null else (place.ifEmpty { (++next).toString() }) + type
        }.toSet()
    }

    private val english = texts(File(res, "values"))
    private val folders = res.listFiles { f -> f.name.startsWith("values-") }!!

    /** Every "%…" of the text as it is written, sorted: a value left out is a sentence without its number or name. */
    private fun placeholders(text: String) = Regex("""%(?:\d+\$)?[-#+0,(]*\d*(?:\.\d+)?[a-zA-Z%]""").findAll(text).map { it.value }.sorted().toList()

    @Test fun aTranslationKeepsThePlaceholdersOfItsOriginal() {
        val wrong = folders.flatMap { folder ->
            texts(folder).mapNotNull { (name, text) ->
                // "1 file" may do without the number where English does.
                val original = english[name] ?: english[name.substringBefore('/') + "/other"] ?: return@mapNotNull null
                "${folder.name}: $name has ${placeholders(text)}, not ${placeholders(original)}".takeIf { placeholders(text) != placeholders(original) }
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun aTranslationAsksForNoOtherValuesThanTheEnglishText() {
        assertTrue(folders.isNotEmpty() && english.size > 1000)
        val wrong = folders.flatMap { folder ->
            texts(folder).mapNotNull { (name, text) ->
                val original = english[name] ?: english[name.substringBefore('/') + "/other"] ?: return@mapNotNull "${folder.name}: $name has no English text"
                (values(text) - values(original)).takeIf { it.isNotEmpty() }?.let { "${folder.name}: $name takes $it" }
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }
}
