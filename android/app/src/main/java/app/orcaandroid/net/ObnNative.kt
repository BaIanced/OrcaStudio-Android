package app.orcaandroid.net

/**
 * JNI entry points of open-bamboo-networking, linked into liborca_jni.so
 * (android/core/jni/ObnBridge.cpp). All calls block; use them off the main thread.
 */
internal object ObnNative {
    init {
        System.loadLibrary("orca_jni")
    }

    /** Progress of [print]: stage is obn's BBL::PrintingStage (1 upload, 6 finished, 7 error). */
    fun interface PrintListener {
        fun onProgress(stage: Int, code: Int, message: String)
    }

    const val STAGE_UPLOAD = 1
    const val STAGE_FINISHED = 6
    const val STAGE_ERROR = 7

    /** Creates the agent (once) with [dir] as config/log directory; returns obn's version or "". */
    external fun init(dir: String): String
    external fun connect(devId: String, ip: String, accessCode: String): Int
    external fun disconnect()
    /** To the printer over the LAN session, else through the cloud when obn.conf allows it. */
    external fun send(devId: String, json: String): Int
    /** Certificate exchange with the printer; true once the printer has answered with its own. */
    external fun installCert(devId: String, timeoutMs: Int): Boolean
    /** Queued events as a JSON array of {kind: "connect"|"server"|"message", dev, status, text}; "server": the cloud channel is up (again). */
    external fun poll(): String
    external fun cancelPrint()
    external fun print(
        devId: String, ip: String, accessCode: String, file: String, projectName: String,
        plateIndex: Int, useAms: Boolean, amsMapping: String, amsMapping2: String, cloud: Boolean, listener: PrintListener,
    ): Int
    /** Re-reads obn.conf (see ObnCredentials.setCloudSettings). */
    external fun reloadConfig(): Int
    /** Connects obn's cloud channel and subscribes to [devId]'s reports; 0 once connected within [timeoutMs]. */
    external fun cloudConnect(devId: String, timeoutMs: Int): Int

    // Bambu account. The HTTP-style calls return {"rc": Int, "http": Int, "body": String}.
    /** Base URL of the Bambu sign-in site, e.g. https://bambulab.com. */
    external fun loginHost(): String
    external fun getMyToken(ticket: String): String
    external fun getMyProfile(token: String): String
    /** Hands the user_login JSON (tokens + profile) to obn, which keeps the session in obn.auth.json. */
    external fun changeUser(userInfo: String): Int
    /** Signed-in user name, or "" when signed out. */
    external fun userName(): String
    external fun logout()
    /** The account's printers ("devices": dev_id, dev_name, dev_access_code, dev_online, ...). */
    external fun userPrintInfo(): String
    /** The account's cloud presets for a profile bundle version: {"rc": Int, "presets": {name: {key: value}}}. */
    external fun cloudPresets(bundleVersion: String): String
    /** A one-time web sign-in ticket for the signed-in account (MakerWorld's api/sign-in/ticket), or "". */
    external fun webTicket(): String
}
