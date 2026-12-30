package app.orcaandroid.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/*
 * What every MCP call needs around the tool's own work, apart from McpTools so that it is tested on the JVM.
 */

/**
 * Runs [edit] to its end once it has begun. Switching the AI tools off, or to other addresses, cancels the calls under way,
 * but a step the engine has started goes on: without this the app never took over what it changed, and went on showing (and
 * slicing) something else than the engine held. Not for a call that waits for the user: that one has to end with the server.
 */
internal suspend fun <T> toTheEnd(edit: suspend () -> T): T = withContext(NonCancellable) { edit() }

/** The tools/call result for [text]; [error] marks it as a failure. */
internal fun textReply(text: String, error: Boolean = false): JSONObject = JSONObject()
    .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
    .apply { if (error) put("isError", true) }

/**
 * Runs a tool: its text or ready-made content becomes the reply, a failure an error reply. So does running out of
 * memory ([outOfMemory]: how the app says it): left to the server it only closed the connection, without any answer.
 */
internal suspend fun toolReply(outOfMemory: () -> String, log: (Throwable) -> Unit, run: suspend () -> Any): JSONObject = try {
    when (val out = run()) {
        is JSONArray -> JSONObject().put("content", out)
        else -> textReply(out.toString())
    }
} catch (e: McpTools.ToolError) {
    textReply(e.message.orEmpty(), error = true)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    log(e)
    textReply("Failed: ${e.message ?: e}", error = true)
} catch (e: OutOfMemoryError) {
    log(e)
    textReply("Failed: ${outOfMemory()}", error = true)
}

/**
 * The reply for [what], a button's job that did not do its work. Such a job shows its error in the app and ends like any
 * other: [after] is the app's error dialog now, [before] what it was when the job started (then it is about something else).
 */
internal fun failureText(what: String, before: String?, after: String?): String =
    "$what failed" + (after?.takeIf { it != before }?.let { ": $it" } ?: "; nothing was changed")

/**
 * Why shape_merge merged nothing, or null when it did. Only the design tells ([unchanged]): the editor's [error] may be left
 * over from something before, and a merge can also end with nothing but a [message] (the design was edited meanwhile).
 */
internal fun mergeFailure(unchanged: Boolean, error: String?, message: String?): String? =
    if (!unchanged) null else "Merge failed" + ((error ?: message)?.let { ": $it" } ?: "; the design is unchanged")

/** What object_fit_check adds after a fix that left some [copies] (counted from 1) not fitting; null when all fit. */
internal fun stillNotFitting(copies: List<Int>): String? =
    if (copies.isEmpty()) null
    else "But " + (if (copies.size == 1) "copy ${copies[0]} still does" else "copies ${copies.joinToString(", ")} still do") + " not fit the printer."

/**
 * design_to_plate's reply, null when nothing was placed. [name] is the object the render put on the plate, null without
 * one: a render stopped in the app ends without an [error], and one with an error has still placed the parts that rendered.
 */
internal fun placedReply(plate: Int, name: String?, status: String, error: Boolean): String? = name?.let {
    "Placed on plate $plate as \"$it\"" + if (error) ", but not all of it: $status" else ". $status"
}
