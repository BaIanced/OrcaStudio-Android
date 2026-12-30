package app.orcaandroid.service

import android.app.ActivityManager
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
import app.orcaandroid.container
import app.orcaandroid.net.HmsCatalog
import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrinterAlert
import app.orcaandroid.net.PrinterStatus
import app.orcaandroid.ui.MainActivity
import app.orcaandroid.ui.UploadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Follows a print on the connected printer and shows its progress as a notification until the job
 * ends. Polls the printer host every few seconds; also offers pause/resume/cancel. Before that it keeps the send to the
 * printer going while the app is closed or the screen is off: one service for both, as Android starts none for a closed app.
 */
class PrintMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var host: PrintHost? = null
    private var lastStart = 0

    /** What the notification last showed, and why the last pause / resume / cancel did not work. */
    private var shownPrinter = ""
    private var shown = PrinterStatus(PrinterStatus.State.PRINTING)
    private var failure: String? = null
    private var failureUntil = 0L

    /** Shows the send; the monitor of an earlier print ([job]) goes on meanwhile. */
    private var sendJob: Job? = null
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OrcaStudio:sending").apply { setReferenceCounted(false) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val printer = intent?.getStringExtra(EXTRA_PRINTER)
        when (intent?.action) {
            ACTION_SEND -> {
                startSending(printer.orEmpty())
                return START_NOT_STICKY
            }
            ACTION_CANCEL_SEND -> {
                application.container.cancelSend()
                if (sendPrinter == null && job?.isActive != true) stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_PAUSE, ACTION_RESUME, ACTION_CANCEL -> {
                val action = when (intent.action) {
                    ACTION_PAUSE -> PrintHost.JobAction.PAUSE
                    ACTION_RESUME -> PrintHost.JobAction.RESUME
                    else -> PrintHost.JobAction.CANCEL
                }
                scope.launch {
                    val used = host
                    val result = withContext(Dispatchers.IO) { runCatching { used?.control(action) } }
                    // Not for a monitor that has ended or moved to another print meanwhile.
                    if (job?.isActive == true && host === used) showControlResult(action, result)
                    // No monitor runs: only this intent started the service, or the print ended after the tap, and this
                    // start, still on its way then, kept finish() from stopping the service.
                    if (job?.isActive != true && sendPrinter == null) stopSelf(startId)
                }
                return START_NOT_STICKY
            }
        }
        val connection = printer?.let { application.container.settings.connection(it) }
        if (connection == null) {
            if (sendJob?.isActive != true) {
                sendEnded()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        try {
            toForeground(NOTIFICATION_ID, notification(printer, PrinterStatus(PrinterStatus.State.PRINTING)))
        } catch (e: IllegalStateException) {
            // Android 12+ may refuse this to a service it restarts while the app is in the background.
            if (flags and START_FLAG_REDELIVERY == 0) throw e
            PrintWidget.publish(this, printer, null)
            stopSelf()
            return START_NOT_STICKY
        }
        if (sendJob?.isActive != true) sendEnded()
        job?.cancel()
        host?.close()
        // The result of the print before this one.
        getSystemService(android.app.NotificationManager::class.java).cancel(DONE_ID)
        running = true
        shownPrinter = printer
        shown = PrinterStatus(PrinterStatus.State.PRINTING)
        failure = null
        // Android ends the process and redelivers the start: the print may have ended meanwhile.
        val watched = getSharedPreferences(PREFS, MODE_PRIVATE)
        val seenBefore = flags and START_FLAG_REDELIVERY != 0 && watched.getString(KEY_RUNNING, null) == printer
        if (!seenBefore) watched.edit().remove(KEY_RUNNING).apply()
        val awaitStart = intent.getBooleanExtra(EXTRA_AWAIT_START, true)
        val h = PrintHost.create(connection).also { host = it }
        job = scope.launch {
            val rules = PrintMonitorRules(awaitStart, seenBefore)
            var lastPrompt: String? = null
            while (true) {
                val answer = withContext(Dispatchers.IO) {
                    runCatching { h.status()?.let { HmsCatalog.describe(this@PrintMonitorService, connection.serial, it) } }
                }
                // A host type that cannot report its job at all.
                if (answer.isSuccess && answer.getOrNull() == null) break
                val status = answer.getOrNull()
                if (status != null) {
                    // The Device tab may show another printer by now: its state and its job buttons must not come from this one.
                    val settings = application.container.settings
                    if (PrintMonitorRules.showsInDeviceTab(connection, settings.lastPrinter?.let(settings::connection)))
                        application.container.printerStatus.value = status
                    val manager = getSystemService(android.app.NotificationManager::class.java)
                    if (status.state != PrinterStatus.State.OFFLINE) {
                        shown = status
                        manager.notify(NOTIFICATION_ID, notification(printer, status, currentFailure()))
                    }
                    PrintWidget.publish(this@PrintMonitorService, printer, status)
                    // A new prompt (the printer waits for an answer) gets its own, audible notification.
                    val prompt = status.alerts.firstOrNull { it.isPrintError }
                    if (prompt != null && prompt.code != lastPrompt) manager.notify(ALERT_ID, alertNotification(printer, prompt))
                    if (prompt == null) manager.cancel(ALERT_ID)
                    lastPrompt = prompt?.code
                }
                val more = rules.next(status)
                if (rules.seenActive) watched.edit().putString(KEY_RUNNING, printer).apply()
                if (!more) break
                if (rules.lost) getSystemService(android.app.NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, notification(printer, shown, currentFailure() ?: getString(R.string.monitor_no_connection)))
                delay(rules.delayMs)
            }
            finish(printer, rules.result)
        }
        // With the printer again when Android ends the process: a restart without the intent could not go on.
        return START_REDELIVER_INTENT
    }

    private fun toForeground(id: Int, notification: Notification) = ServiceCompat.startForeground(this, id, notification,
        if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0)

    private fun startSending(printer: String) {
        val manager = getSystemService(android.app.NotificationManager::class.java)
        manager.cancel(SEND_RESULT_ID)
        if (job?.isActive == true) toForeground(NOTIFICATION_ID, notification(shownPrinter, shown, currentFailure()))
        else toForeground(SEND_ID, sendNotification(printer, 0f))
        sendPrinter = printer
        sendJob?.cancel()
        sendJob = scope.launch {
            application.container.upload.takeWhile { it is UploadState.Running }.conflate().collect {
                wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
                manager.notify(SEND_ID, sendNotification(printer, (it as UploadState.Running).progress))
                delay(SEND_UPDATE_MS)
            }
            val next = watchNext
            watchNext = null
            // Stays in the foreground until that start arrives: Android would refuse it to a closed app.
            if (next != null && runCatching { startService(monitorIntent(this@PrintMonitorService, next, true)) }.isSuccess) return@launch
            sendEnded()
            if (job?.isActive != true) {
                ServiceCompat.stopForeground(this@PrintMonitorService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf(lastStart)
            }
        }
    }

    private fun sendEnded() {
        sendPrinter = null
        if (wakeLock.isHeld) wakeLock.release()
        getSystemService(android.app.NotificationManager::class.java).cancel(SEND_ID)
    }

    private fun sendNotification(printer: String, progress: Float): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getService(this, 5, Intent(this, PrintMonitorService::class.java).setAction(ACTION_CANCEL_SEND), PendingIntent.FLAG_IMMUTABLE)
        val percent = (progress * 100).toInt()
        return NotificationCompat.Builder(this, OrcaApp.CHANNEL_PRINT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.sending_to, printer))
            .setContentText("$percent %")
            // The file is still being written, or the trays read.
            .setProgress(100, percent, percent == 0)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.cancel), cancel)
            .build()
    }

    private fun showControlResult(action: PrintHost.JobAction, result: Result<Boolean?>) {
        val name = getString(when (action) {
            PrintHost.JobAction.PAUSE -> R.string.pause
            PrintHost.JobAction.RESUME -> R.string.resume
            PrintHost.JobAction.CANCEL -> R.string.cancel_print
        })
        failure = result.fold(
            { if (it == false) getString(R.string.monitor_action_unsupported, name) else null },
            { getString(R.string.monitor_action_failed, name, it.message ?: it.javaClass.simpleName) },
        )
        failureUntil = SystemClock.elapsedRealtime() + FAILURE_MS
        getSystemService(android.app.NotificationManager::class.java).notify(NOTIFICATION_ID, notification(shownPrinter, shown, failure))
    }

    private fun currentFailure() = failure?.takeIf { SystemClock.elapsedRealtime() < failureUntil }

    /** [last]: how this monitor's job ended, not the shared status, which the Device tab writes for the printer it shows. */
    private fun finish(printer: String, last: PrinterStatus?) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(KEY_RUNNING).apply()
        val sendingTo = sendPrinter
        if (sendingTo == null) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        else toForeground(SEND_ID, sendNotification(sendingTo, (application.container.upload.value as? UploadState.Running)?.progress ?: 1f))
        // Keep a finished / stopped / failed result on the widget; anything else (monitor lost the printer) clears it.
        PrintWidget.publish(this, printer, last)
        val done = when (last?.state) {
            PrinterStatus.State.FINISHED -> R.string.print_finished
            PrinterStatus.State.STOPPED -> R.string.print_stopped
            PrinterStatus.State.ERROR -> R.string.print_failed
            else -> null
        }
        if (done != null) {
            val text = getString(done)
            // Without a content intent a tap neither opens the app nor clears it (setAutoCancel).
            val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            getSystemService(android.app.NotificationManager::class.java).notify(DONE_ID,
                NotificationCompat.Builder(this, OrcaApp.CHANNEL_PRINT).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(printer).setContentText(text).setContentIntent(open).setAutoCancel(true).build())
        }
        // Not when the next print has already asked for the service (startForegroundService): its start is still to come.
        // Nor during a send, whose end stops it.
        if (sendingTo == null) stopSelf(lastStart)
    }

    private fun alertText(a: PrinterAlert) = a.text ?: getString(R.string.printer_error_code, a.display)

    private fun alertNotification(printer: String, a: PrinterAlert): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, OrcaApp.CHANNEL_PRINT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.printer_message) + " · " + printer)
            .setContentText(alertText(a))
            .setStyle(NotificationCompat.BigTextStyle().bigText(alertText(a) + "\n[" + a.display + "]"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
    }

    /** [problem] takes the place of the message or progress line. */
    private fun notification(printer: String, s: PrinterStatus, problem: String? = null): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun action(a: String, code: Int) = PendingIntent.getService(this, code,
            Intent(this, PrintMonitorService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val percent = ((s.progress ?: 0f) * 100).toInt()
        val remaining = s.remainingSeconds?.let { " · " + getString(R.string.remaining_fmt, formatDuration(it.toDouble())) }.orEmpty()
        return NotificationCompat.Builder(this, OrcaApp.CHANNEL_PRINT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(s.file ?: printer)
            .setContentText(problem?.let { "$it · $percent %" } ?: s.alerts.firstOrNull()?.let(::alertText) ?: "$percent %$remaining")
            .setProgress(100, percent, s.progress == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            // Android 16 Live Update: promoted to the status-bar chip (and lock screen) while the print runs.
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(if (s.progress != null) "$percent%" else getString(R.string.state_printing))
            .apply {
                if (s.state == PrinterStatus.State.PAUSED) addAction(0, getString(R.string.resume), action(ACTION_RESUME, 2))
                else addAction(0, getString(R.string.pause), action(ACTION_PAUSE, 3))
                addAction(0, getString(R.string.cancel_print), action(ACTION_CANCEL, 4))
            }
            .build()
    }

    override fun onDestroy() {
        running = false
        sendEnded()
        scope.cancel()
        host?.close()
        super.onDestroy()
    }

    companion object {
        /** A monitor runs in this process, so the widget's saved status is current. */
        @Volatile var running = false
            private set

        private const val NOTIFICATION_ID = 2
        private const val DONE_ID = 3
        private const val ALERT_ID = 4
        private const val SEND_ID = 5
        private const val SEND_RESULT_ID = 6
        private const val SEND_UPDATE_MS = 1_000L
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L
        private const val FAILURE_MS = 30_000L
        private const val EXTRA_PRINTER = "printer"
        private const val EXTRA_AWAIT_START = "await_start"
        private const val PREFS = "print_monitor"
        /** The printer whose job the monitor has seen running, until it has ended. */
        private const val KEY_RUNNING = "running"
        private const val ACTION_PAUSE = "pause"
        private const val ACTION_RESUME = "resume"
        private const val ACTION_CANCEL = "cancel"
        private const val ACTION_SEND = "send"
        private const val ACTION_CANCEL_SEND = "cancel_send"

        /** The printer a send runs to while this service keeps it going; main thread only, as [watchNext]. */
        private var sendPrinter: String? = null
        /** The printer whose print the service follows once the send has ended. */
        private var watchNext: String? = null

        /** Keeps the app running for the send that [app.orcaandroid.AppContainer.upload] shows. The send goes on without it if Android refuses. */
        fun startSend(context: Context, printer: String) {
            sendPrinter = printer
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, PrintMonitorService::class.java).setAction(ACTION_SEND).putExtra(EXTRA_PRINTER, printer))
            }.onFailure { sendPrinter = null }
        }

        /** The send has started a print on [printer]: follows it. Call before the send's state changes. */
        fun startAfterSend(context: Context, printer: String) {
            if (sendPrinter != null) watchNext = printer
            else runCatching { start(context, printer) }
        }

        /** Tells the user [text] about a send to [printer], unless the app is on the screen and shows it itself. */
        fun notifyIfHidden(context: Context, printer: String, text: String) {
            val me = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
            if (me.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) return
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            context.getSystemService(android.app.NotificationManager::class.java).notify(SEND_RESULT_ID,
                NotificationCompat.Builder(context, OrcaApp.CHANNEL_PRINT).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(printer).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(open).setAutoCancel(true).build())
        }

        /** [awaitStart]: a print was just sent, so wait minutes for it to show; false ends soon on an idle printer. */
        fun start(context: Context, printer: String, awaitStart: Boolean = true) = ContextCompat.startForegroundService(context, monitorIntent(context, printer, awaitStart))

        private fun monitorIntent(context: Context, printer: String, awaitStart: Boolean) =
            Intent(context, PrintMonitorService::class.java).putExtra(EXTRA_PRINTER, printer).putExtra(EXTRA_AWAIT_START, awaitStart)

        fun formatDuration(seconds: Double): String {
            val s = seconds.toLong()
            val h = s / 3600
            val m = (s % 3600) / 60
            return if (h > 0) "${h} h ${m} min" else "${m} min"
        }
    }
}
