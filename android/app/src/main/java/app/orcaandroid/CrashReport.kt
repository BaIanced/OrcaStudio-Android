package app.orcaandroid

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.InputStream
import java.net.URLEncoder

/**
 * Keeps a report of the last crash, so a crash that closed the app without a message can be shown,
 * copied and filed on the next start. Kotlin crashes are written by an uncaught-exception handler; for
 * a native crash or an "app not responding", Android's exit record (API 30+) says that it happened and
 * carries the trace (native: API 31+, see [Tombstone]). The app's log lines are the fallback.
 * Every report starts with the app build, the device and the Android version, and goes through [redact].
 *
 * Low-memory kills are not reported: Android ends cached apps that way all the time, there is no trace
 * a developer could use, and a slice lost to it has its own message (SliceMarker).
 */
object CrashReport {
    private const val FILE = "crash_report.txt"
    private const val PREFS = "crash_report"
    private const val SEEN = "seen_exit"
    private const val HEADER_START = "Orca-Android "
    private const val MAX_NATIVE_TRACE = 8 * 1024 * 1024
    private const val MAX_ANR_TRACE = 4 * 1024 * 1024
    private const val MAX_REPORT = 16_000

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                File(app.filesDir, FILE).writeText(header() + redact("Crash in thread ${thread.name}\n${e.stackTraceToString()}").take(MAX_REPORT))
            }
            previous?.uncaughtException(thread, e)
        }
    }

    /** The report of a crash since the last [clear], or null. Reads the log and traces, so call it off the main thread. */
    @SuppressLint("NewApi") // exit is non-null only on API 30+ (unseenExit checks SDK_INT)
    fun pending(context: Context): String? {
        val file = File(context.filesDir, FILE)
        val exit = runCatching { unseenExit(context) }.getOrNull()
        val saved = if (file.isFile) file.readText() else null
        // The file may hold only notes (a failed session save): the exit's report still belongs to it.
        val added = exit?.takeUnless { saved != null && it.reason == ApplicationExitInfo.REASON_CRASH }?.let(::describe)
        if (saved == null && added == null) return null
        val body = listOfNotNull(saved, added).joinToString("\n")
        val report = if (body.startsWith(HEADER_START)) body else header() + body
        val result = redact(report).take(MAX_REPORT)
        if (result != saved) runCatching { file.writeText(result) }
        return result
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }

    fun header(
        version: String = BuildConfig.VERSION_NAME,
        code: Int = BuildConfig.VERSION_CODE,
        device: String = device(),
        android: String = androidVersion(),
    ): String = "$HEADER_START$version (build $code)\nDevice: $device\nAndroid: $android\n\n"

    /** The repo's bug form with build and device filled in; the report itself is pasted by the user. */
    fun issueUrl(
        repo: String = BuildConfig.SOURCE_URL,
        version: String = BuildConfig.VERSION_NAME,
        device: String = device(),
        android: String = androidVersion(),
    ): String {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return "${repo.trimEnd('/')}/issues/new?template=bug_report.yml&build=${enc(version)}&device=${enc("$device, Android $android")}"
    }

    private fun device(): String {
        val maker = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        return if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
    }

    private fun androidVersion(): String = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    /** Android's record of the last exit if it was a crash or ANR not reported yet (API 30+); marks it reported. */
    private fun unseenExit(context: Context): ApplicationExitInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val am = context.getSystemService(ActivityManager::class.java) ?: return null
        // The records cover the helper processes (:scad, :restart) as well: theirs must neither be reported as a crash of the app nor hide one.
        val exit = am.getHistoricalProcessExitReasons(context.packageName, 0, 0)
            .firstOrNull { it.processName == context.applicationInfo.processName } ?: return null
        if (exit.reason != ApplicationExitInfo.REASON_CRASH_NATIVE && exit.reason != ApplicationExitInfo.REASON_CRASH &&
            exit.reason != ApplicationExitInfo.REASON_ANR
        ) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getLong(SEEN, 0L) >= exit.timestamp) return null
        prefs.edit().putLong(SEEN, exit.timestamp).apply()
        return exit
    }

    @SuppressLint("NewApi")
    private fun describe(exit: ApplicationExitInfo): String {
        val title = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
            ApplicationExitInfo.REASON_ANR -> "App not responding"
            else -> "Crash"
        } + exit.description?.let { ": $it" }.orEmpty()
        // A trace that is missing, broken or too big must not stop the start: the log is the fallback.
        val trace = runCatching {
            when (exit.reason) {
                ApplicationExitInfo.REASON_CRASH_NATIVE ->
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) null
                    else exit.traceInputStream?.use { Tombstone.summary(readCapped(it, MAX_NATIVE_TRACE)) }
                ApplicationExitInfo.REASON_ANR ->
                    exit.traceInputStream?.use { AnrTrace.mainThread(String(readCapped(it, MAX_ANR_TRACE))) }
                else -> null
            }
        }.getOrNull()
        return "$title\n${trace ?: crashLog()}"
    }

    internal fun readCapped(input: InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() < max) {
            val n = input.read(buffer, 0, minOf(buffer.size, max - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** The crash lines of this app's log: Kotlin's FATAL EXCEPTION block and the native crash dump. */
    private fun crashLog(): String = runCatching {
        val lines = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "-t", "3000"))
            .inputStream.bufferedReader().readLines()
        val start = lines.indexOfLast { "FATAL EXCEPTION" in it || "Fatal signal" in it }
        if (start < 0) return@runCatching "(no crash lines in the log)"
        lines.drop(start).filter { l ->
            ("AndroidRuntime" in l || "/DEBUG" in l || "/libc" in l || "crash_dump" in l || "Fatal signal" in l) && !DUMP.containsMatchIn(l)
        }.take(150).joinToString("\n")
    }.getOrElse { "(log not readable: ${it.message})" }

    /** Memory, register and open-file dump lines of a native crash in the log: raw app data. */
    private val DUMP = Regex("""memory near|memory map|open files|\bfd \d+:|\bx\d{1,2} +[0-9a-f]{16}|: {3,}[0-9a-f]{16} [0-9a-f]{16}""")

    private val FRAME = Regex("""(^|\): )\s*(at |#\d+ |native: |\.\.\. \d)""")
    private val URL = Regex("""\b[a-zA-Z][a-zA-Z0-9+.-]*://[^\s"'<>)]+|\b(content|file):[^\s"'<>)]+""")
    private val USER_PATH = Regex("""(/storage|/sdcard|/mnt|/data/user|/data/data|/data/media)/.*?(?=: |["')\]]|$)""")
    private val MODEL_FILE = Regex("""[^\s"'/\\=:(\[<>]+\.(stl|3mf|step|stp|obj|amf|gcode|bgcode|scad|svg|fbx|dae|3ds|glb|gltf|ply|drc|zip|json|ini)(?![\w(.])""", RegexOption.IGNORE_CASE)
    private val EMAIL = Regex("""[\w.+-]+@[\w-]+(\.[\w-]+)+""")
    private val IPV4 = Regex("""\b(\d{1,3}\.){3}\d{1,3}\b""")
    private val IPV6 = Regex("""(?i)\b([0-9a-f]{1,4}:){4,7}[0-9a-f]{1,4}\b|\b(fe80|f[cd][0-9a-f]{2}|2[0-9a-f]{3}):[0-9a-f:]*:[0-9a-f]{1,4}\b""")
    private val MAC = Regex("""(?i)\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\b""")
    private val LOCAL_HOST = Regex("""(?i)\b[\w-]+(\.[\w-]+)*\.(local|lan|home|internal|fritz\.box)\b""")
    private val RESOLVE = Regex("""(resolve host |UnknownHostException: )("[^"]*"|\S+)""")
    // The label may be the end of a longer name (dev_access_code, printhost_password) and stand in JSON inside a string (\").
    private val LABELLED = Regex("""(?i)(?<![a-z0-9])(access[ _-]?code|password|passwd|token|ticket|api[ _-]?key|authorization|bearer|serial|user(name)?|account|secret|cookie)\b(\\?["']?\s*[:=]\s*|\s+is\s+|\s+(?=\S*\d))(\\?"[^"]*"|'[^']*'|(Bearer |Basic )?[^\s,;"']+)""")
    private val SERIAL = Regex("""\b0[0-9A-Z]{14}\b""")
    private val CODE = Regex("""(?<![\w.+-])\d{8}(?![\w.])""")
    private val LONG_TOKEN = Regex("""\b(?=[A-Za-z0-9_+=-]*\d)(?=[A-Za-z0-9_+=-]*[A-Za-z])[A-Za-z0-9_+=-]{24,}""")

    /**
     * Takes addresses, account data, codes and the names of the user's files out of a report. Stack
     * frames keep their names and numbers: they are code, not data.
     */
    fun redact(text: String): String = text.lines().joinToString("\n") { line ->
        var s = URL.replace(line, "<url>")
        s = USER_PATH.replace(s, "<path>")
        if (FRAME.containsMatchIn(s)) return@joinToString s
        s = MODEL_FILE.replace(s, "<file>")
        s = EMAIL.replace(s, "<email>")
        s = MAC.replace(s, "<mac>")
        s = IPV6.replace(s, "<ip>")
        s = IPV4.replace(s, "<ip>")
        s = RESOLVE.replace(s) { it.groupValues[1] + "<host>" }
        s = LOCAL_HOST.replace(s, "<host>")
        s = LABELLED.replace(s) { it.groupValues[1] + it.groupValues[3] + "<removed>" }
        s = SERIAL.replace(s, "<serial>")
        s = CODE.replace(s, "<number>")
        LONG_TOKEN.replace(s, "<token>")
    }
}

/**
 * Reads the parts of a native crash trace a developer needs, without a protobuf library: signal, abort
 * message, cause and the crashing thread's backtrace. Field numbers are those of AOSP's
 * debuggerd/proto/tombstone.proto. Everything else (memory, logs, open files) is skipped on purpose.
 */
internal object Tombstone {
    private const val MAX_FRAMES = 64

    /** A field: [value] for varints, [from] until [to] for length-delimited ones (shorter if the trace is cut off). */
    private class Field(val number: Int, val value: Long, val from: Int, val to: Int)

    private fun fields(data: ByteArray, from: Int, to: Int): Sequence<Field> = sequence {
        var pos = from
        fun varint(): Long? {
            var result = 0L
            var shift = 0
            while (pos < to && shift < 64) {
                val b = data[pos++].toInt()
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            return null
        }
        while (pos < to) {
            val key = varint() ?: break
            val number = (key ushr 3).toInt()
            if (number <= 0) break
            when ((key and 7).toInt()) {
                0 -> yield(Field(number, varint() ?: break, 0, 0))
                1 -> pos += 8
                5 -> pos += 4
                2 -> {
                    val length = varint() ?: break
                    if (length < 0) break
                    val end = if (length > to - pos) to else pos + length.toInt()
                    yield(Field(number, 0, pos, end))
                    pos = end
                }
                else -> break
            }
        }
    }

    private fun ByteArray.text(f: Field, max: Int = 300): String = String(this, f.from, minOf(f.to - f.from, max))

    fun summary(data: ByteArray): String? {
        var tid = 0L
        var signal: String? = null
        var abort: String? = null
        val causes = mutableListOf<String>()
        val threads = mutableMapOf<Long, Field>()
        for (f in fields(data, 0, data.size)) when (f.number) {
            6 -> tid = f.value
            10 -> signal = signal(data, f)
            14 -> abort = data.text(f, 1000)
            15 -> fields(data, f.from, f.to).firstOrNull { it.number == 1 }?.let { if (causes.size < 3) causes += data.text(it) }
            16 -> { // map entry: thread id, thread
                var id = 0L
                for (e in fields(data, f.from, f.to)) if (e.number == 1) id = e.value else if (e.number == 2) threads[id] = e
            }
        }
        if (signal == null) return null
        return buildString {
            appendLine(signal)
            abort?.takeIf { it.isNotBlank() }?.let { appendLine("Abort message: $it") }
            causes.forEach { appendLine("Cause: $it") }
            val thread = threads[tid]
            if (thread == null) {
                append("(backtrace not in the trace)")
                return@buildString
            }
            val parts = fields(data, thread.from, thread.to).toList()
            parts.firstOrNull { it.number == 2 }?.let { appendLine("Thread: ${data.text(it, 64)}") }
            appendLine("Backtrace:")
            val named = mutableSetOf<String>()
            parts.filter { it.number == 4 }.take(MAX_FRAMES).forEachIndexed { i, f -> appendLine(frame(data, f, i, named)) }
        }.trimEnd()
    }

    private fun signal(data: ByteArray, field: Field): String? {
        var number = 0L
        var name = ""
        var code = ""
        var fault: Long? = null
        var hasFault = false
        for (f in fields(data, field.from, field.to)) when (f.number) {
            1 -> number = f.value
            2 -> name = data.text(f, 32)
            4 -> code = data.text(f, 32)
            8 -> hasFault = f.value != 0L
            9 -> fault = f.value
        }
        if (!name.startsWith("SIG")) return null
        return "Signal $number ($name)" + (if (code.isNotEmpty()) ", code $code" else "") +
            (if (hasFault) ", fault address 0x" + java.lang.Long.toHexString(fault ?: 0) else "")
    }

    /** "#00 pc 0000000000012abc  libfoo.so (function+12) (BuildId: ...)", as Android prints it. */
    private fun frame(data: ByteArray, field: Field, index: Int, named: MutableSet<String>): String {
        var pc = 0L
        var function = ""
        var offset = 0L
        var path = ""
        var buildId = ""
        for (f in fields(data, field.from, field.to)) when (f.number) {
            1 -> pc = f.value
            4 -> function = data.text(f)
            5 -> offset = f.value
            6 -> path = data.text(f, 1000)
            8 -> buildId = data.text(f, 64)
        }
        // Only the library's name. A mapping that is not code could be one of the user's files.
        val name = path.substringAfterLast('/')
        val library = if (CODE_FILE.containsMatchIn(name)) name else "<other>"
        return buildString {
            append("#%02d pc %016x  %s".format(index, pc, library))
            if (function.isNotEmpty()) append(" ($function+$offset)")
            if (buildId.isNotEmpty() && named.add(library)) append(" (BuildId: $buildId)")
        }
    }

    private val CODE_FILE = Regex("""\.(so|apk|oat|odex|vdex|jar|art)\b|^\[|^app_process|^linker|^<anonymous""")
}

/** The main thread's stack out of an "app not responding" trace (text, all threads). */
internal object AnrTrace {
    private val HELD_BY = Regex("""held by thread (\d+)""")
    private val LIBRARY_DIR = Regex("""/(?:[^/\s()]+/)+""")

    fun mainThread(trace: String): String? {
        val lines = trace.lines()
        val main = block(lines) { it.startsWith("\"main\" ") } ?: return null
        // A main thread waiting for a lock is explained by the thread that holds it.
        val holder = main.firstNotNullOfOrNull { HELD_BY.find(it) }?.groupValues?.get(1)
        val other = holder?.let { id -> block(lines) { it.startsWith("\"") && " tid=$id " in "$it " } }
        return (main + other?.let { listOf("") + it }.orEmpty()).joinToString("\n")
    }

    private fun block(lines: List<String>, isHeader: (String) -> Boolean): List<String>? {
        val start = lines.indexOfFirst(isHeader)
        if (start < 0) return null
        val frames = lines.drop(start + 1).takeWhile { it.isNotBlank() }.map { it.trim() }
            .filter { it.startsWith("at ") || it.startsWith("- ") || it.startsWith("native: ") || it.startsWith("#") }
            .take(60)
            .map { "  " + if (it.startsWith("at ") || it.startsWith("- ")) it else LIBRARY_DIR.replace(it, "") }
        return listOf(lines[start]) + frames
    }
}
