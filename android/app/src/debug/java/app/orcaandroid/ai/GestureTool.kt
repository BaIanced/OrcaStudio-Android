package app.orcaandroid.ai

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import app.orcaandroid.ai.McpTools.Companion.obj
import app.orcaandroid.ai.McpTools.Companion.p
import app.orcaandroid.render.PlateView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Debug builds only (src/debug): the `debug_gesture` MCP tool. The release source set has an empty stub with the same name. */
internal object GestureTool {
    private const val MAX_STEPS = 200
    private const val MAX_MS = 10_000L

    fun tools(): List<McpTools.Tool> = listOf(
        McpTools.Tool("debug_gesture", "Debug: injects a two-finger touch gesture (adb can't): builds multi-pointer MotionEvents " +
            "(DOWN, POINTER_DOWN, MOVEs, POINTER_UP, UP; pointer ids 0 and 1) and dispatches them through the activity, as the " +
            "touchscreen would, and replies when the fingers are up. kind pinch: the span between the fingers goes from_span to " +
            "to_span px; pan2: the fingers keep from_span apart and their centre moves by dx, dy px; twist: they keep from_span " +
            "apart and turn degrees about the centre (positive = clockwise on screen). x, y: the centre in px, default the middle " +
            "of the 3D view (space view = relative to the 3D view, window = the app window). angle: start direction of the " +
            "finger line, 0 = horizontal (default). Defaults: from_span 240 (pinch needs both spans), steps 12, duration_ms 400 " +
            "(max 10000). Needs the 3D view on screen. Example: debug_gesture:{\"kind\":\"pinch\",\"from_span\":200,\"to_span\":400}.",
            obj(listOf("kind"),
                "kind" to p("string", "pinch, pan2 or twist"),
                "x" to p("number", "Centre x px; default the 3D view's middle"),
                "y" to p("number", "Centre y px; default the 3D view's middle"),
                "space" to p("string", "view (default) or window: what x, y are relative to"),
                "from_span" to p("number", "Distance between the fingers at the start, px; default 240"),
                "to_span" to p("number", "pinch: the distance at the end, px"),
                "dx" to p("number", "pan2: centre move in x, px"),
                "dy" to p("number", "pan2: centre move in y, px"),
                "degrees" to p("number", "twist: turn in degrees, positive = clockwise"),
                "angle" to p("number", "Start direction of the finger line in degrees; default 0 (horizontal)"),
                "steps" to p("integer", "Number of MOVE events, 1..$MAX_STEPS; default 12"),
                "duration_ms" to p("integer", "Time from the first to the last MOVE, 0..$MAX_MS; default 400"))) { run(it) },
    )

    private suspend fun run(args: JSONObject): String {
        val kind = args.optString("kind")
        val fromSpan = args.optDouble("from_span", 240.0).toFloat()
        val toSpan = if (kind == "pinch") {
            if (!args.has("to_span")) throw McpTools.ToolError("pinch needs to_span")
            args.getDouble("to_span").toFloat()
        } else fromSpan
        val degrees = if (kind == "twist") {
            if (!args.has("degrees")) throw McpTools.ToolError("twist needs degrees")
            args.getDouble("degrees").toFloat()
        } else 0f
        val steps = args.optInt("steps", 12)
        val duration = args.optLong("duration_ms", 400)
        if (steps !in 1..MAX_STEPS) throw McpTools.ToolError("steps must be 1..$MAX_STEPS")
        if (duration !in 0..MAX_MS) throw McpTools.ToolError("duration_ms must be 0..$MAX_MS")
        val space = args.optString("space", "view")
        if (space != "view" && space != "window") throw McpTools.ToolError("space must be view or window")
        return withContext(Dispatchers.Main.immediate) {
            val view = PlateView.active?.get()?.takeIf { it.isShown && it.width > 0 }
                ?: throw McpTools.ToolError("No 3D view is on screen: is the app in the foreground?")
            val origin = IntArray(2).also { view.getLocationInWindow(it) }
            val cx = args.optDouble("x", view.width / 2.0).toFloat() + if (space == "view") origin[0] else 0
            val cy = args.optDouble("y", view.height / 2.0).toFloat() + if (space == "view") origin[1] else 0
            val frames = try {
                GesturePlan.plan(kind, cx, cy, fromSpan, toSpan, args.optDouble("dx", 0.0).toFloat(), args.optDouble("dy", 0.0).toFloat(),
                    degrees, args.optDouble("angle", 0.0).toFloat(), steps, duration)
            } catch (e: IllegalArgumentException) { throw McpTools.ToolError(e.message.orEmpty()) }
            val target = activityOf(view.context)
            fun send(ev: MotionEvent) = try { target?.dispatchTouchEvent(ev) ?: view.rootView.dispatchTouchEvent(ev) } finally { ev.recycle() }
            val downTime = SystemClock.uptimeMillis()
            var last: GesturePlan.Frame? = null
            try {
                for (f in frames) {
                    val wait = downTime + f.timeMs - SystemClock.uptimeMillis()
                    if (wait > 0) delay(wait)
                    send(event(downTime, downTime + f.timeMs, f))
                    last = f
                }
                last = null
            } finally {
                // A failure or cancellation mid-gesture must not leave the view with fingers down.
                last?.let { send(MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, it.pts.size, props(it), coords(it), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)) }
            }
            "Sent $kind: ${frames.size} events over ${frames.last().timeMs} ms, fingers ${frames[1].pts.joinToString()} to ${frames[frames.size - 2].pts.joinToString()}."
        }
    }

    private fun activityOf(c: Context): Activity? {
        var x: Context? = c
        while (x is ContextWrapper) { if (x is Activity) return x; x = x.baseContext }
        return null
    }

    private fun props(f: GesturePlan.Frame) = Array(f.pts.size) { i ->
        MotionEvent.PointerProperties().apply { id = f.pts[i].id; toolType = MotionEvent.TOOL_TYPE_FINGER }
    }

    private fun coords(f: GesturePlan.Frame) = Array(f.pts.size) { i ->
        MotionEvent.PointerCoords().apply { x = f.pts[i].x; y = f.pts[i].y; pressure = 1f; size = 1f }
    }

    private fun event(downTime: Long, eventTime: Long, f: GesturePlan.Frame): MotionEvent {
        val action = when (f.phase) {
            GesturePlan.Phase.DOWN -> MotionEvent.ACTION_DOWN
            GesturePlan.Phase.MOVE -> MotionEvent.ACTION_MOVE
            GesturePlan.Phase.UP -> MotionEvent.ACTION_UP
            GesturePlan.Phase.POINTER_DOWN -> MotionEvent.ACTION_POINTER_DOWN or (f.index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            GesturePlan.Phase.POINTER_UP -> MotionEvent.ACTION_POINTER_UP or (f.index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        }
        return MotionEvent.obtain(downTime, eventTime, action, f.pts.size, props(f), coords(f), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
    }
}
