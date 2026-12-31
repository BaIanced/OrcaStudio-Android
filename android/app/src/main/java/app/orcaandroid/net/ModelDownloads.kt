package app.orcaandroid.net

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import app.orcaandroid.R
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A zip with more entries or more uncompressed bytes than [ModelDownloads] opens. */
class ArchiveTooLargeException : Exception("Archive too large")

/**
 * Model downloads from the model sites: the desktop's "open in slicer" links
 * (`bambustudio://open?file=<url>&name=<file>`, Downloader.cpp / Plater::import_model_id), plain
 * file downloads, and base64 files the MakerWorld page hands over. Files land in the cache and are
 * then opened like any imported model.
 */
object ModelDownloads {
    private val SLICER_LINK = Regex("^(orcaslicer|prusaslicer|bambustudio|cura)://open/?\\?file=", RegexOption.IGNORE_CASE)
    private val BAMBU_OPEN = Regex("^bambustudioopen://", RegexOption.IGNORE_CASE)
    val MODEL_EXTENSIONS = setOf("3mf", "stl", "obj", "step", "stp", "amf", "svg", "scad", "glb", "gltf", "ply", "off", "3ds", "fbx", "dae")
    /** Slicer preset files (filament profiles from 3D Filament Profiles and the like), imported as presets. */
    private val PRESET_EXTENSIONS = setOf("json", "orca_filament", "orca_bundle", "orca_printer")
    /** Opened in the G-code preview. */
    private val GCODE_EXTENSIONS = setOf("gcode", "gco")
    /** Extensions that say nothing about the content: WebView's name for an unknown type, or a server script's. */
    private val GENERIC_EXTENSIONS = setOf("bin", "dat", "tmp", "download", "file", "php", "asp", "aspx", "ashx", "cgi", "jsp")
    /** Content that shows its type plainly enough to overrule a name that says something else. */
    private val SURE_TYPES = setOf("3mf", "stl", "obj", "step", "glb", "ply", "fbx", "dae")
    // A letter somewhere: the ".2" of "Benchy v1.2" is no extension.
    private val EXTENSION = Regex("(?=[0-9]*[A-Za-z_])[A-Za-z0-9_]{1,16}")

    fun isSlicerLink(link: String) = SLICER_LINK.containsMatchIn(link) || BAMBU_OPEN.containsMatchIn(link)

    /** The file URL and name in a slicer link, or null. Like import_model_id, "&name=" ends the URL. */
    fun parseSlicerLink(link: String): Pair<String, String>? {
        val m = SLICER_LINK.find(link) ?: BAMBU_OPEN.find(link) ?: return null
        var rest = link.substring(m.range.last + 1)
        if (rest.startsWith("http%3A", true) || rest.startsWith("https%3A", true)) rest = Uri.decode(rest)
        val namePos = rest.indexOf("&name=")
        val url = if (namePos >= 0) rest.substring(0, namePos) else rest
        val name = if (namePos >= 0) Uri.decode(rest.substring(namePos + 6)) else Uri.parse(url).lastPathSegment.orEmpty()
        if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) return null
        return url to name
    }

    /** Downloads [url] with the WebView's cookies and user agent; returns the saved file. Throws for a type the app can't open. */
    fun download(context: Context, url: String, name: String, userAgent: String?): File {
        val c = connect(url, userAgent) { CookieManager.getInstance().getCookie(it) }
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            // The page's name, the server's or the URL's; a guessed one (WebView makes "x.bin" of
            // application/octet-stream) gets its type from the content.
            val file = target(context, pickName(listOf(name, fileNameOf(c), Uri.parse(url).lastPathSegment)))
            try {
                c.inputStream.use { input -> file.outputStream().use { copyCapped(input, it) } }
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            return openable(context, file)
        } finally {
            c.disconnect()
        }
    }

    /**
     * Opens [url] and follows its redirects here: HttpURLConnection sends the cookies it was given on to whatever site
     * the first one names. Each site gets its own [cookies]. As there, https is never left for http.
     */
    internal fun connect(url: String, userAgent: String?, cookies: (String) -> String?): HttpURLConnection {
        var at = URL(url)
        repeat(MAX_REDIRECTS) {
            val c = at.openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 20_000
                c.readTimeout = 60_000
                userAgent?.let { c.setRequestProperty("User-Agent", it) }
                cookies(at.toString())?.let { c.setRequestProperty("Cookie", it) }
                val next = if (c.responseCode in REDIRECTS) c.getHeaderField("Location")?.let { URL(at, it) } else null
                if (next == null || next.protocol != "https" && next.protocol != at.protocol) return c
                at = next
            } catch (e: Exception) {
                c.disconnect()
                throw e
            }
            c.disconnect()
        }
        throw IllegalStateException("Too many redirects")
    }

    private const val MAX_REDIRECTS = 20
    private val REDIRECTS = setOf(301, 302, 303, 307, 308)

    /** Saves a base64 file the page hands over (MakerWorld's generator tools). */
    fun saveBase64(context: Context, data: String, name: String): File {
        val file = target(context, name)
        try {
            file.outputStream().buffered().use { decodeBase64(data, it) }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        return openable(context, file)
    }

    /** [file] with the extension it opens by; a file of a type the app can't open is deleted and refused by name. */
    private fun openable(context: Context, file: File): File {
        val typed = typed(file)
        if (isOpenable(typed.name)) return typed
        val ext = extensionOf(typed.name)
        typed.delete()
        // The message of what is thrown here is what the user reads.
        throw IllegalStateException(
            if (ext.isEmpty() || ext in GENERIC_EXTENSIONS) context.getString(R.string.models_type_unknown)
            else context.getString(R.string.models_type_unsupported, ext),
        )
    }

    /** The extension in [name], lowercased; "" when there is none ("Benchy v1.2" has none). */
    internal fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").takeIf { EXTENSION.matches(it) }?.lowercase().orEmpty()

    internal fun isOpenable(name: String) = extensionOf(name).let {
        it in MODEL_EXTENSIONS || it in PRESET_EXTENSIONS || it in GCODE_EXTENSIONS || it == "zip"
    }

    /** Whether [name] can be loaded onto the plate, viewed as G-code or edited as a design; .drc has no entry in the pickers, but the engine reads it. */
    internal fun isModel(name: String) = extensionOf(name).let { it in MODEL_EXTENSIONS || it in GCODE_EXTENSIONS || it == "drc" }

    /** The first name that says what the file is: one the app opens, else one with a real extension, else the first. */
    internal fun pickName(candidates: List<String?>): String {
        val names = candidates.mapNotNull { it?.ifBlank { null } }
        return names.firstOrNull { isOpenable(it) }
            ?: names.firstOrNull { extensionOf(it).let { e -> e.isNotEmpty() && e !in GENERIC_EXTENSIONS } }
            ?: names.firstOrNull().orEmpty()
    }

    /**
     * [file] under the extension the app needs: its own when the app opens it, else the type its content shows.
     * A name with a real extension of another kind only gives way to content that can't be mistaken (a model
     * served as text); a file neither tells keeps its name, so the message can say what it is.
     */
    internal fun typed(file: File): File {
        val ext = extensionOf(file.name)
        // A 3MF is a zip too, and some servers say only that.
        if (ext != "zip" && isOpenable(file.name)) return file
        val vague = ext.isEmpty() || ext in GENERIC_EXTENSIONS
        val type = sniff(file, loose = vague) ?: return file
        val accept = when {
            ext == "zip" -> type == "3mf"
            vague -> true
            // Preset exports served as plain text.
            ext == "txt" -> type in SURE_TYPES || type == "json"
            else -> type in SURE_TYPES
        }
        if (!accept) return file
        val stem = if (ext.isEmpty()) file.name else file.name.substringBeforeLast('.')
        val renamed = unused(file.absoluteFile.parentFile!!, "$stem.$type")
        return if (file.renameTo(renamed)) renamed else file
    }

    /**
     * The largest file a page may hand over as text (base64 page messages, blob: and data: links). The text is a
     * third larger than the file and a page message exists twice while its JSON is read, so 64 MB needs about
     * 170 MB of the app's large heap (usually 512 MB). That is a binary STL of 1.3 million triangles; larger
     * files come as plain downloads, which go straight to disk ([MAX_DOWNLOAD_BYTES]).
     */
    const val MAX_INLINE_BYTES = 64L * 1024 * 1024

    /** Where the base64 text starts in [data]: after a data: URL's header (only the start is searched), or at 0. */
    private fun base64Start(data: String): Int =
        data.substring(0, minOf(data.length, 1024)).indexOf("base64,").let { if (it < 0) 0 else it + 7 }

    /** The size a base64 text or data: URL decodes to, from its length alone (line breaks count, so it can be a little high). */
    internal fun base64Size(data: String): Long = (data.length - base64Start(data)).toLong() * 3 / 4

    /** Decodes [data] in small steps, without further copies of it in memory; throws past [limit] bytes. */
    internal fun decodeBase64(data: String, output: java.io.OutputStream, limit: Long = MAX_INLINE_BYTES) {
        var i = base64Start(data)
        val text = object : java.io.InputStream() {
            override fun read(): Int {
                while (i < data.length && data[i].isWhitespace()) i++
                // A character outside Latin-1 becomes '?', which the decoder rejects.
                return if (i < data.length) data[i++].code.let { if (it > 255) '?'.code else it } else -1
            }
        }
        copyCapped(java.util.Base64.getDecoder().wrap(text), output, limit)
    }

    /** A preset file or a zip of presets (JSON files, no models), for the preset import. */
    fun isPresetFile(file: File): Boolean {
        val ext = file.extension.lowercase()
        if (ext in PRESET_EXTENSIONS) return true
        if (ext != "zip") return false
        return runCatching {
            java.util.zip.ZipFile(file).use { z ->
                val names = z.entries().asSequence().filter { !it.isDirectory }.map { it.name.substringAfterLast('.', "").lowercase() }.toList()
                names.any { it == "json" } && names.none { it in MODEL_EXTENSIONS }
            }
        }.getOrDefault(false)
    }

    /**
     * Model files to open: the file itself, or the model files inside a zip. A zip with OpenSCAD
     * sources or a .gltf is unpacked whole with its folders, so include <lib/x.scad>, import("part.stl")
     * and the .bin and textures of the glTF still resolve; model files a source names stay out of the list (they are the design's data).
     */
    fun modelFiles(file: File): List<File> {
        if (!file.name.endsWith(".zip", true)) return listOf(file)
        // Not the plain name: the import folder also holds folders of its own ("openscad", "presets").
        val dir = File(file.parentFile, file.nameWithoutExtension + "_files").apply { deleteRecursively(); mkdirs() }
        val root = dir.canonicalPath + File.separator
        var entryCount = 0
        var declared = 0L
        var hasScad = false
        var hasGltf = false
        LooseZip(file).use { z ->
            for (e in z.entries) {
                entryCount++
                if (e.size > 0) declared += e.size
                if (e.name.endsWith(".scad", true)) hasScad = true
                if (e.name.endsWith(".gltf", true)) hasGltf = true
                checkArchiveLimits(entryCount, declared)
            }
        }
        val whole = hasScad || hasGltf
        // The declared sizes can be wrong: the bytes actually written are counted too.
        var written = 0L
        val buf = ByteArray(64 * 1024)
        val out = mutableListOf<File>()
        val used = HashSet<String>()
        LooseZip(file).use { zip ->
            for (e in zip.entries) {
                val base = e.name.substringAfterLast('/')
                if (e.isDirectory || base.startsWith("._") || e.name.startsWith("__MACOSX/")) continue
                val model = base.substringAfterLast('.', "").lowercase() in MODEL_EXTENSIONS
                if (!model && !whole) continue
                var f = if (whole) File(dir, e.name).takeIf { it.canonicalPath.startsWith(root) } ?: continue
                    else File(dir, safeName(base))
                // Two files can have the same name: Printables cuts long ones.
                val first = f
                var n = 2
                while (!used.add(f.path.lowercase())) f = File(first.parentFile, "${first.nameWithoutExtension} (${n++}).${first.extension}")
                f.parentFile?.mkdirs()
                zip.open(e).use { input ->
                    f.outputStream().use { o ->
                        while (true) {
                            val count = input.read(buf)
                            if (count < 0) break
                            written += count
                            checkArchiveLimits(entryCount, written)
                            o.write(buf, 0, count)
                        }
                    }
                }
                if (model) out += f
            }
        }
        if (!hasScad) return out
        // Sources nearest the top first: the design is usually there, its libraries in folders.
        val sources = out.filter { it.extension.equals("scad", true) }.sortedBy { it.relativeTo(dir).path.count { c -> c == '/' } }
        val texts = sources.joinToString("\n") { runCatching { it.readText() }.getOrDefault("") }
        return sources + out.filter { !it.extension.equals("scad", true) && !texts.contains(it.name) }
    }

    const val MAX_ARCHIVE_ENTRIES = 10_000
    const val MAX_ARCHIVE_BYTES = 2L * 1024 * 1024 * 1024

    /** Throws [ArchiveTooLargeException] past 10,000 entries or 2 GB uncompressed. */
    internal fun checkArchiveLimits(entries: Int, uncompressedBytes: Long) {
        if (entries > MAX_ARCHIVE_ENTRIES || uncompressedBytes > MAX_ARCHIVE_BYTES) throw ArchiveTooLargeException()
    }

    /** The largest file a model site may hand over. */
    const val MAX_DOWNLOAD_BYTES = 1024L * 1024 * 1024

    /** Copies [input] to [output]; throws [ArchiveTooLargeException] instead of writing more than [limit] bytes. */
    internal fun copyCapped(input: java.io.InputStream, output: java.io.OutputStream, limit: Long = MAX_DOWNLOAD_BYTES) {
        val buf = ByteArray(64 * 1024)
        var written = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) return
            written += n
            if (written > limit) throw ArchiveTooLargeException()
            output.write(buf, 0, n)
        }
    }

    private val SCAD_TEXT = Regex("""\b(cube|cylinder|sphere|polygon|polyhedron|difference|union|intersection|translate|linear_extrude|rotate_extrude)\s*\(|\b(module|function)\s+\w+\s*\(|\b(include|use)\s*<|\${'$'}fn\s*=""")
    private val GCODE_TEXT = Regex("""(?m)^(; (HEADER_BLOCK_START|generated by|thumbnail begin)|(G0|G1|G28|G90|G92|M104|M109|M140|M190)\b)""")
    private val OBJ_VERTEX = Regex("""(?m)^\s*v[ \t]+-?[\d.]+([eE][+-]?\d+)?[ \t]+-?[\d.]+""")
    private val XML_COMMENT = Regex("(?s)<!--.*?-->")
    private val XML_ELEMENT = Regex("<([A-Za-z][\\w:-]*)")

    /**
     * The type [file]'s content shows (as an extension), or null: 3MF / zip, GLB, FBX, Collada, STEP, PLY, OFF, ASCII or binary
     * STL, AMF, SVG, glTF, preset JSON, G-code, OBJ, OpenSCAD, and binary G-code (which the app can't open).
     * [loose] also takes a binary STL whose triangle count is wrong (the loader goes by the size).
     */
    internal fun sniff(file: File, loose: Boolean): String? {
        // 16 KB: OpenSCAD files often open with a long comment header (change logs, credits).
        val head = file.inputStream().use { input ->
            val buf = ByteArray(16384)
            var n = 0
            while (n < buf.size) n += input.read(buf, n, buf.size - n).takeIf { it > 0 } ?: break
            buf.copyOf(n)
        }
        val text = String(head, Charsets.ISO_8859_1)
        val start = text.removePrefix("\u00EF\u00BB\u00BF").trimStart()
        return when {
            text.startsWith("PK\u0003\u0004") -> if (holds3dModel(file)) "3mf" else "zip"
            text.startsWith("glTF") -> "glb"
            text.startsWith("GCDE") -> "bgcode"
            text.startsWith("Kaydara FBX Binary") -> "fbx"
            start.startsWith("ISO-10303-21") -> "step"
            start.startsWith("ply\n") || start.startsWith("ply\r") -> "ply"
            start.startsWith("OFF\n") || start.startsWith("OFF\r") -> "off"
            start.startsWith("solid") && text.contains("facet") -> "stl"
            // Binary: an STL's triangle count alone puts a zero byte at offset 83.
            '\u0000' in text.take(512) -> if (isBinaryStl(head, file.length(), loose)) "stl" else null
            // XML by its root element: a web page with a drawing in it is not an SVG.
            start.startsWith("<") -> XML_ELEMENT.find(start.replace(XML_COMMENT, ""))?.groupValues?.get(1)?.let { if (it == "COLLADA") "dae" else it.takeIf { e -> e == "svg" || e == "amf" } }
            start.startsWith("{") -> if ("\"asset\"" in text && listOf("\"accessors\"", "\"meshes\"", "\"buffers\"").any { it in text }) "gltf" else "json"
            GCODE_TEXT.containsMatchIn(text) -> "gcode"
            OBJ_VERTEX.containsMatchIn(text) -> "obj"
            SCAD_TEXT.containsMatchIn(text) -> "scad"
            else -> null
        }
    }

    private fun holds3dModel(file: File) = runCatching {
        java.util.zip.ZipFile(file).use { z ->
            z.entries().asSequence().any { it.name.startsWith("3D/", true) && it.name.endsWith(".model", true) }
        }
    }.getOrDefault(false)

    /** 80-byte header, triangle count, 50 bytes per triangle. */
    private fun isBinaryStl(head: ByteArray, size: Long, loose: Boolean): Boolean {
        if (size < 134 || head.size < 84) return false
        val count = java.nio.ByteBuffer.wrap(head, 80, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
        val rest = size - (84 + 50 * count)
        return (count > 0 && rest == 0L) || (loose && ((size - 84) % 50 == 0L || (count > 0 && rest in 0..1023)))
    }

    private fun fileNameOf(c: HttpURLConnection): String? = dispositionName(c.getHeaderField("Content-Disposition"))

    /**
     * The file name in a Content-Disposition header: `filename*=utf-8''...` first, then `filename=`.
     * (`URLUtil.guessFileName` keeps everything after `filename=`, so a header with both gave
     * "x.3mf_filename__utf-8__x.3mf".)
     */
    fun dispositionName(header: String?): String? {
        if (header == null) return null
        Regex("filename\\*\\s*=\\s*[^';]*'[^';]*'([^;]+)", RegexOption.IGNORE_CASE).find(header)
            ?.let { return Uri.decode(it.groupValues[1].trim().trim('"')).ifBlank { null } }
        return Regex("filename\\s*=\\s*(?:\"([^\"]*)\"|([^;]+))", RegexOption.IGNORE_CASE).find(header)
            ?.let { m -> m.groupValues[1].ifEmpty { m.groupValues[2] }.trim().ifBlank { null } }
    }

    /** A new file in the download folder; the name is reduced to a plain, unused file name. */
    private fun target(context: Context, name: String): File {
        // Not "models": the import copies files there by name, and a copy onto itself truncates the file.
        val dir = File(context.cacheDir, "downloads").apply { mkdirs() }
        return unused(dir, safeName(name).ifEmpty { "model" })
    }

    /** [name] in [dir], numbered when taken; a name without an extension doesn't get one. */
    private fun unused(dir: File, name: String): File {
        val dot = if (extensionOf(name).isEmpty()) name.length else name.lastIndexOf('.')
        var file = File(dir, name)
        var i = 1
        while (file.exists()) file = File(dir, "${name.substring(0, dot)}-${i++}${name.substring(dot)}")
        return file
    }

    /** What Android's file systems take is 255 bytes; the rest is for "_files" and numbers added later. */
    private const val MAX_NAME_BYTES = 240

    /** A plain file name of up to 120 characters and [MAX_NAME_BYTES]; a long one is cut before its extension. */
    internal fun safeName(name: String): String {
        val clean = name.substringAfterLast('/').replace(Regex("[^\\p{L}\\p{N} ._()-]"), "_").trim('.', ' ')
        fun fits(s: String) = s.length <= 120 && s.toByteArray().size <= MAX_NAME_BYTES
        if (fits(clean)) return clean
        val tail = if (extensionOf(clean).isEmpty()) "" else clean.substring(clean.lastIndexOf('.'))
        var stem = clean.removeSuffix(tail).take(120 - tail.length)
        while (!fits(stem + tail)) stem = stem.dropLast(1)
        return stem + tail
    }
}
