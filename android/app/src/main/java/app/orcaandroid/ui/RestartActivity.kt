package app.orcaandroid.ui

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.os.Bundle
import android.os.Process
import androidx.core.content.IntentCompat

/**
 * Restarts the app from its own process (":restart", see the manifest): the main process may be stuck in a native step that
 * nothing can interrupt, and a launch started from it would be handed to that dying process and lost. This one kills the
 * main process first, then launches the app anew, so the next start reopens the saved session.
 */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mainPid = intent.getIntExtra(EXTRA_PID, -1)
        val next = IntentCompat.getParcelableExtra(intent, EXTRA_NEXT, Intent::class.java)
        // Only our own main process is ever killed: the pid must differ from this one and the launch intent must be ours.
        if (mainPid > 0 && mainPid != Process.myPid()) Process.killProcess(mainPid)
        if (next != null && next.component?.packageName == packageName) {
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(intent.getIntExtra(EXTRA_DISPLAY, 0))
            startActivity(next, options.toBundle())
        }
        finish()
        // This helper process has nothing left to do.
        Process.killProcess(Process.myPid())
    }

    companion object {
        const val EXTRA_PID = "main_pid"
        const val EXTRA_DISPLAY = "display"
        const val EXTRA_NEXT = "next"
    }
}
