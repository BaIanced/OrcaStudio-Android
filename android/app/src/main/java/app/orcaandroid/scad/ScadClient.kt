package app.orcaandroid.scad

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Outcome of one render: [stl] is set for a non-empty 3D result. */
data class ScadRender(val ok: Boolean, val dimension: Int, val triangles: Int, val log: String, val stl: File?, val millis: Long)

/** OpenSCAD can't answer. [notInBuild]: the APK has no libopenscad.so, so no request will ever work. */
class ScadUnavailable(message: String, val notInBuild: Boolean = false) : Exception(message)

/**
 * The app side of [ScadService]: binds the ":scad" process on first use and sends it one request at
 * a time. Cancelling a render ends that process (OpenSCAD has no way to interrupt a render); the
 * binding brings up a fresh one for the next request. A crash there fails the request instead of
 * the app.
 */
class ScadClient(private val context: Context) {

    private val mutex = Mutex()
    private var service: CompletableDeferred<Messenger> = CompletableDeferred()
    private var bound = false
    private var pending: CancellableContinuation<String>? = null
    private var nextId = 0

    private val replies = Messenger(Handler(Looper.getMainLooper()) { msg ->
        val result = msg.data.getString(ScadService.KEY_RESULT).orEmpty()
        // Clear before resuming: the resumed caller may run inline and already send the next
        // request, whose continuation must not be wiped here.
        val cont = pending?.takeIf { msg.arg1 == nextId }
        if (cont != null) {
            pending = null
            if (cont.isActive) cont.resume(result)
        }
        true
    })

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder) {
            if (service.isCompleted) service = CompletableDeferred()
            service.complete(Messenger(binder))
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // The process died (crash or [cancel]); Android restarts it while we stay bound.
            if (service.isCompleted) service = CompletableDeferred()
            val cont = pending
            pending = null
            cont?.takeIf { it.isActive }?.resumeWithException(ScadUnavailable("OpenSCAD stopped"))
        }
    }

    private fun bind() {
        if (bound) return
        bound = context.bindService(Intent(context, ScadService::class.java), connection, Context.BIND_AUTO_CREATE)
        if (!bound) throw ScadUnavailable("OpenSCAD could not be started")
    }

    /** Ends the OpenSCAD process when it is no longer needed (the editor closed). */
    fun release() {
        if (!bound) return
        runCatching { context.unbindService(connection) }
        bound = false
        // A request still waiting for the connection would wait for ever, and every later one behind it.
        service.completeExceptionally(ScadUnavailable("OpenSCAD stopped"))
        service = CompletableDeferred()
    }

    /**
     * Ends the OpenSCAD process: the only way to stop a render. The old connection is dropped at once, so the next
     * request waits for the restarted process instead of sending to the dead one ("OpenSCAD stopped").
     */
    private fun kill() {
        val name = context.packageName + ":scad"
        val proc = context.getSystemService(ActivityManager::class.java).runningAppProcesses
            ?.firstOrNull { it.processName == name } ?: return
        android.os.Process.killProcess(proc.pid)
        if (service.isCompleted) service = CompletableDeferred()
    }

    private suspend fun request(what: Int, data: Bundle): String = mutex.withLock {
        bind()
        val target = service.await()
        suspendCancellableCoroutine { cont ->
            val id = ++nextId
            pending = cont
            val msg = Message.obtain(null, what, id, 0).apply { this.data = data; replyTo = replies }
            runCatching { target.send(msg) }.onFailure { cont.resumeWithException(ScadUnavailable("OpenSCAD stopped")) }
            // A superseded parameter parse is quick: it runs out and its reply is dropped (stale id), so the process
            // and a render queued behind it live on. Only a render is stopped by ending the process.
            if (what != ScadService.MSG_PARAMETERS) cont.invokeOnCancellation { kill() }
        }
    }

    private fun checkError(json: String): JSONObject? {
        if (!json.startsWith("{")) return null
        val o = JSONObject(json)
        val error = o.optString("error")
        if (error == ScadService.NOT_IN_BUILD) throw ScadUnavailable("This build does not include OpenSCAD.", notInBuild = true)
        if (error.isNotEmpty()) throw ScadUnavailable(error)
        return o
    }

    /** Customizer parameters (OpenSCAD's parameter JSON), or null when the source doesn't parse. */
    suspend fun parameters(source: String, file: String): JSONObject? {
        val json = request(ScadService.MSG_PARAMETERS, Bundle().apply {
            putString(ScadService.KEY_SOURCE, source); putString(ScadService.KEY_FILE, file)
        })
        if (json.isEmpty()) return null
        return checkError(json)
    }

    /** Renders [source] with Customizer [params] (a flat JSON object) to [out]. */
    suspend fun render(source: String, file: String, params: String?, out: File): ScadRender {
        out.parentFile?.mkdirs()
        out.delete()
        val start = System.currentTimeMillis()
        val json = request(ScadService.MSG_RENDER, Bundle().apply {
            putString(ScadService.KEY_SOURCE, source); putString(ScadService.KEY_FILE, file)
            putString(ScadService.KEY_PARAMS, params); putString(ScadService.KEY_OUT, out.path)
        })
        val o = checkError(json) ?: throw ScadUnavailable("No answer from OpenSCAD")
        // After its recursion limit fired, OpenSCAD's stack guard rejects every later function
        // call in that process (seen on WSA): start the next request in a fresh one.
        if (o.optString("log").contains("Recursion detected")) kill()
        val triangles = o.optInt("triangles")
        return ScadRender(o.optBoolean("ok"), o.optInt("dimension"), triangles, o.optString("log"),
            out.takeIf { triangles > 0 && it.isFile }, System.currentTimeMillis() - start)
    }

    suspend fun version(): String = request(ScadService.MSG_VERSION, Bundle()).also { checkError(it) }
}
