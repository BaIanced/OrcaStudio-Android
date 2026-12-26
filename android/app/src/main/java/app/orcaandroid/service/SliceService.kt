package app.orcaandroid.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.orcaandroid.OrcaApp
import app.orcaandroid.R
import app.orcaandroid.SliceProgress
import app.orcaandroid.container
import app.orcaandroid.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps the process in the foreground while the engine slices, so switching apps does not get a
 * long slice killed. The slicing itself runs in the app's engine thread; this service only mirrors
 * [app.orcaandroid.AppContainer.sliceProgress] into a notification and stops when it clears.
 */
class SliceService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var lastStart = 0

    /** Keeps the CPU running with the screen off; every progress step re-arms the timeout. */
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OrcaStudio:slicing")
            .apply { setReferenceCounted(false) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        if (intent?.action == ACTION_CANCEL) {
            val c = application.container
            c.cancelSlice?.invoke() ?: c.engine.cancel()
            // No slice runs: either only this intent started the service, or the slice ended after the tap, and this
            // start, still on its way then, kept the collector below from stopping the service.
            if ((job == null || c.sliceProgress.value == null) && stopSelfResult(startId))
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(SliceProgress(0, "")),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
        job?.cancel()
        job = scope.launch {
            var posted = 0L
            // Latest: a newer step replaces one still waiting for its turn, and the end (null) never waits.
            application.container.sliceProgress.collectLatest { progress ->
                if (progress == null) {
                    // Not when the next slice has already asked for the service: stopping before that start arrives
                    // would crash the app (startForegroundService without startForeground).
                    if (stopSelfResult(lastStart)) ServiceCompat.stopForeground(this@SliceService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                } else {
                    delay(posted + NOTIFY_INTERVAL_MS - SystemClock.elapsedRealtime())
                    posted = SystemClock.elapsedRealtime()
                    wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
                    getSystemService(android.app.NotificationManager::class.java).notify(NOTIFICATION_ID, notification(progress))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(p: SliceProgress): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getService(this, 1, Intent(this, SliceService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, OrcaApp.CHANNEL_SLICING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.slicing))
            .setContentText(p.text)
            .setProgress(100, p.percent, p.percent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.cancel), cancel)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        if (wakeLock.isHeld) wakeLock.release()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 1
        private const val ACTION_CANCEL = "cancel"
        /** The pause between two updates of the notification: the status can change four times a second. */
        private const val NOTIFY_INTERVAL_MS = 1000L
        private const val WAKE_LOCK_TIMEOUT_MS = 30 * 60 * 1000L

        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, SliceService::class.java))
    }
}
