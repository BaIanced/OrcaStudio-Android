package app.orcaandroid.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Kotlin side and core/jni name each other's functions, arguments and reply keys as plain text. No compiler checks that, and
 * most readers have a default, so a renamed key loses a value without an error (a missing "blockers" allows a print that must
 * not start). Compares the two sources; nothing native runs.
 */
class NativeContractTest {
    private val android = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "core/jni/EngineCalls.cpp").isFile }
    private val kotlin = File(android, "app/src/main/java/app/orcaandroid")
    private val native = File(android, "core/jni").listFiles { f -> f.extension in setOf("cpp", "hpp") }!!.associate { it.name to code(it) }
    private val engine = code(File(kotlin, "core/Engine.kt"))

    /** Without the lines that are only a comment. */
    private fun code(f: File) = f.readLines().filterNot { l -> l.trim().let { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") } }.joinToString("\n")

    private fun words(pattern: String, text: String) = Regex(pattern).findAll(text).map { it.groupValues[1] }.toSet()

    /** The text between the bracket at [open] and the one that closes it. */
    private fun inside(text: String, open: Int): String {
        var depth = 0
        var quoted = false
        for (i in open until text.length) {
            when (text[i]) {
                '"' -> if (text[i - 1] != '\\') quoted = !quoted
                '(', '{', '[' -> if (!quoted) depth++
                ')', '}', ']' -> if (!quoted && --depth == 0) return text.substring(open + 1, i)
            }
        }
        error("no end of the bracket at $open")
    }

    /** The keys of `args("a" to 1, "b" to mapOf("c" to 2))` itself: a, b. */
    private fun argKeys(call: String): Set<String> {
        val open = Regex("""\bargs\(""").find(call)?.range?.last ?: return emptySet()
        val body = inside(call, open)
        var depth = 0
        return Regex(""""((?:[^"\\]|\\.)*)"( to )?|[(\[{]|[)\]}]""").findAll(body).mapNotNull { m ->
            when (m.value) {
                "(", "[", "{" -> { depth++; null }
                ")", "]", "}" -> { depth--; null }
                else -> m.groupValues[1].takeIf { depth == 0 && m.groupValues[2].isNotEmpty() }
            }
        }.toSet()
    }

    /** Engine function -> its lambda in EngineCalls.cpp. */
    private val handlers = native.getValue("EngineCalls.cpp").let { text ->
        Regex("""\n {8}\{"(\w+)", \[]""").findAll(text).associate { m -> m.groupValues[1] to inside(text, m.range.first + 9) }
    }

    private val calls = Regex("""\bcall\("(\w+)"""").findAll(engine).map { m -> m.groupValues[1] to inside(engine, m.range.first + 4) }.toList()

    @Test fun theSourcesAreRead() {
        assertTrue("${handlers.size} handlers", handlers.size > 80)
        assertTrue("${calls.size} calls", calls.size > 80)
    }

    @Test fun everyEngineCallHasAHandlerThatReadsItsArguments() {
        val wrong = calls.flatMap { (name, call) ->
            val handler = handlers[name] ?: return@flatMap listOf("$name: not in EngineCalls.cpp")
            val read = words(""""(\w+)"""", handler) + if ("object_list(a)" in handler) setOf("object", "objects") else emptySet()
            (argKeys(call) - read).map { "$name: \"$it\" is sent but not read" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun everyArgumentAHandlerInsistsOnIsSent() {
        val wrong = calls.flatMap { (name, call) ->
            val handler = handlers[name].orEmpty()
            val optional = words("""\ba\.contains\("(\w+)"\)""", handler)
            val sent = argKeys(call)
            // `a.contains("plates") ? a["plates"] : a.at("plate")`: either of the two will do.
            if (optional.any { it in sent }) emptyList()
            else (words("""\ba\.at\("(\w+)"\)""", handler) - optional - sent).map { "$name: \"$it\" is not sent" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun everyReplyKeyIsWrittenByTheEngine() {
        val read = words("""\b(?:get\w*|opt\w*|has|isNull|vec3|stringMap|outline|floats)\("(\w+)"""", engine)
        assertTrue("${read.size} keys", read.size > 130)
        assertEquals(emptyList<String>(), read.filter { key -> native.values.none { "\"$key\"" in it } })
    }

    /** SliceController and Engine tell a cancelled slice from a failed one, and the end of a slice from its steps, by these texts. */
    @Test fun theTextsTheSliceStateDependsOn() {
        val slicing = code(File(kotlin, "ui/SliceController.kt"))
        val cancelled = Regex("""CANCELLED = "([^"]+)"""").find(slicing)!!.groupValues[1]
        val done = Regex("""text == "([^"]+)"""").find(slicing)!!.groupValues[1]
        for (file in listOf("OrcaEngine.cpp", "OrcaExtras.cpp", "Preview.cpp"))
            assertEquals(file, setOf(cancelled), words("""runtime_error\("(Slicing [^"]*)"\)""", native.getValue(file)))
        assertTrue(done, "progress(100, \"$done\")" in native.getValue("OrcaEngine.cpp"))
    }

    private val jniTypes = mapOf("String" to "jstring", "Int" to "jint", "Boolean" to "jboolean", "Long" to "jlong", "Float" to "jfloat", "" to "void")

    /** A missing or differently shaped function fails only when it is called. */
    @Test fun everyExternalFunctionIsImplementedWithTheSameParameters() {
        var seen = 0
        for ((file, cpp) in listOf("core/OrcaNative.kt" to "orca_jni.cpp", "net/ObnNative.kt" to "ObnBridge.cpp", "plugins/PluginNative.kt" to "OrcaPlugins.cpp")) {
            val text = code(File(kotlin, file))
            val owner = "app_orcaandroid_" + file.removeSuffix(".kt").replace('/', '_')
            val exported = native.getValue(cpp)
            val declared = Regex("""external fun (\w+)\(([^)]*)\)(?:: (\w+))?""").findAll(text).associate { m ->
                m.groupValues[1] to (listOf(m.groupValues[3]) + m.groupValues[2].split(',').map { it.substringAfter(':', "").trim() }.filter { it.isNotEmpty() })
                    .map { jniTypes[it.removeSuffix("?")] ?: "jobject" }
            }
            val defined = Regex("""JNIEXPORT (\w+) JNICALL Java_${owner}_(\w+)\(([^)]*)\)""").findAll(exported).associate { m ->
                m.groupValues[2] to listOf(m.groupValues[1]) + m.groupValues[3].split(',').drop(2).map { it.trim().substringBefore(' ') }
            }
            assertEquals(file, declared, defined)
            seen += declared.size
        }
        assertTrue("$seen functions", seen >= 30)
    }

    /** The native code finds these by name; the release build drops or merges what proguard-rules.pro does not keep. */
    @Test fun theCallbacksHaveTheSignatureTheNativeCodeLooksUp() {
        val letters = mapOf("String" to "Ljava/lang/String;", "Int" to "I")
        val rules = File(android, "app/proguard-rules.pro").readText()
        val lookups = native.flatMap { (file, text) ->
            Regex("""GetMethodID\(cls, "(\w+)",\s*"([^"]+)"\)""").findAll(text).map { Triple(file, it.groupValues[1], it.groupValues[2]) }
        }
        assertEquals(4, lookups.size)
        for ((file, name, signature) in lookups) {
            val (source, kept) = when (file) {
                "orca_jni.cpp" -> "core/OrcaNative.kt" to "core.ProgressListener"
                "ObnBridge.cpp" -> "net/ObnNative.kt" to "net.ObnNative\$PrintListener"
                else -> "plugins/PluginNative.kt" to "plugins.PluginNative\$Listener"
            }
            val parameters = Regex("""(?<!external )fun $name\(([^)]*)\)""").find(code(File(kotlin, source)))!!.groupValues[1]
            assertEquals(name, "(" + parameters.split(',').joinToString("") { letters.getValue(it.substringAfter(':').trim()) } + ")V", signature)
            assertTrue(kept, "-keep interface app.orcaandroid.$kept { *; }" in rules)
        }
    }
}
