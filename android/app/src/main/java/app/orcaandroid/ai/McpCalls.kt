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
