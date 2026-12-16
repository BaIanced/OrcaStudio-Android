# Blitz 8: in-app auto-updater framework (drafted 2026-12-15; user: "implement auto updater in app use blitz", "at least the framework for it")

Coordinator = the /next session (Opus): dispatch, merge, compile + JVM, commit, tick. Base = b1d98355
(branch `claude/handoff-continuation-rseql3`). 2 agents, sonnet/high. No main merge, no pushes by agents, English only.

## Facts (checked 2026-12-15)
- Releases: GitHub `BaIanced/OrcaStudio-Android`, tags `android-v<versionName-base>-r<run>` (e.g. `android-v0.1.2-r594`),
  all `--prerelease`, assets `OrcaStudio-Android-<ver>-r<run>.apk` + `SHA256SUMS.txt` (.github/workflows/android-apk.yml:340-453).
  Only main pushes publish.
- `versionCode = 3` fixed (android/app/build.gradle.kts:43): every release has the same code. versionName = "0.1.2-r<run>".
- Release-signed builds use the `release` environment key; signer digest check vs `vars.RELEASE_CERT_SHA256` (yml:426).

## Rules for every agent
- `PLAN-BLITZ-5.md` "Rules for every agent", with `b8-<id>` in place of `b5-<id>` and base b1d98355. No device work.
- Report under 20 lines: commit, files, compile/test result, what is untested.

## Contract (U1 implements, U2 consumes; do not change signatures without saying so in the report)
```kotlin
package app.orcaandroid.update
data class UpdateInfo(val tag: String, val versionName: String, val run: Int, val apkUrl: String, val apkName: String,
                      val sizeBytes: Long, val sumsUrl: String?, val notes: String, val htmlUrl: String, val prerelease: Boolean)
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAtMs: Long) : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState   // 0..1, -1 = unknown
    data class ReadyToInstall(val info: UpdateInfo, val apk: java.io.File) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String, val info: UpdateInfo? = null) : UpdateState
}
class UpdateManager /* singleton */ {
    companion object { fun get(context: android.content.Context): UpdateManager }
    val state: kotlinx.coroutines.flow.StateFlow<UpdateState>
    val currentRun: Int            // from BuildConfig.VERSION_NAME "-r<N>", 0 if none (local build)
    fun check(includePrereleases: Boolean = true)   // async, own scope; no-op while Checking/Downloading
    fun download(info: UpdateInfo)                   // async; SHA-256 vs SHA256SUMS.txt + signer == installed signer
    fun canRequestInstall(): Boolean                 // packageManager.canRequestPackageInstalls()
    fun installPermissionIntent(): android.content.Intent   // ACTION_MANAGE_UNKNOWN_APP_SOURCES for our package
    fun install()                                    // PackageInstaller session from ReadyToInstall; result -> state
    fun dismiss()                                    // back to Idle, remembers the skipped tag
    fun skippedTag(): String?
}
```

## Wave 1
- [ ] U1 sonnet/high: core. New package `android/app/src/main/java/app/orcaandroid/update/` implementing the contract:
      GitHub API `GET /repos/BaIanced/OrcaStudio-Android/releases?per_page=20` (HttpURLConnection, existing JSON lib in
      the app, User-Agent "OrcaStudio-Android-updater", no auth); pick newest by run parsed from the tag; skip drafts and,
      when includePrereleases=false, prereleases; newer only if run > currentRun (currentRun 0 = never offer, local build).
      Download to `cacheDir/updates/` (delete older files), progress; parse SHA256SUMS.txt (`<hex>  ./<name>`), verify;
      verify signer via `getPackageArchiveInfo(GET_SIGNING_CERTIFICATES)` vs the installed package; any mismatch = Failed,
      file deleted. Install: PackageInstaller session + a PendingIntent to a new exported=false BroadcastReceiver
      (STATUS_PENDING_USER_ACTION -> start the confirm intent; SUCCESS/FAILURE -> state). Manifest:
      `REQUEST_INSTALL_PACKAGES` + receiver. build.gradle.kts: `versionCode` = GITHUB_RUN_NUMBER when set, else 3 (comment
      why: updates need a rising code). Pure helpers (tag parse, pick newest, sums parse, version compare) in a plain-Kotlin
      file with a JVM test `UpdateLogicTest`. Do NOT touch ui/ or AppSettings.kt. Done when: compile OK + UpdateLogicTest green.
- [ ] U2 sonnet/high: UI + prefs. AppSettings keys `update_auto_check` (default true), `update_prereleases` (default true,
      all releases are prereleases today), `update_last_check_ms`. Settings: an "Updates" section in
      ui/settings/MoreScreen.kt (current version, Check now, state text, Download / Install / Allow installs buttons per
      state, two toggles). Launch hook (MainActivity or the top-level composable): if auto-check on and last check > 24 h,
      call `UpdateManager.get(ctx).check(prereleases)`; when state is Available and tag != skippedTag, show a small
      dismissible card/snackbar "Update rN available" -> opens the Settings section or starts download. Code against the
      contract; if U1's package is absent in your worktree, add a stub `update/UpdateManager.kt` with the exact contract
      (bodies TODO()) in a SEPARATE commit titled "stub: UpdateManager contract" so the coordinator can drop it. Strings in
      values/strings.xml (English only). Done when: compile OK (with stub) + say where the hook lives.

## Close-out (coordinator)
Merge U1, then U2 without its stub commit; one compile + JVM; privacy scan; push; dispatch `android-apk.yml`; handoff.
Device check later: install rN-1 on WSA, check() finds rN (needs a main release; branch builds do not publish).

## Run log
- 2026-12-15: user "wind down blitz" shortly after launch. U1 -> 50a1d320 on b8-u1 (WIP, NOT compiled/tested): UpdateLogic.kt
  (tag/versionName run parse, pickNewest, isNewer, parseSums) + UpdateLogicTest (one no-op assertion in pick(): delete) +
  versionCode = GITHUB_RUN_NUMBER ?: 3. Missing: UpdateManager/UpdateInfo/UpdateState, API fetch, download + SHA/signer
  verify, PackageInstaller + receiver + manifest. Reuse HttpURLConnection + org.json (ResourceStore.kt).
- U2 (b8-u2) still running at /clear: its report is lost; read `git -C <repo> log b8-u2 --not ebb65d11` instead (stub commit
  "stub: UpdateManager contract" = drop when merging with the real U1).
- 2026-12-15 U2 report arrived (late): b8-u2 = a42774f6 STUB (drop on merge) + 56d46fd0 "Updater UI: settings section, prefs, launch check card"; compileReleaseKotlin 0 against the stub; no JVM/device tests. Prefs update_auto_check / update_prereleases (default true) / update_last_check_ms; UI in ui/settings/UpdateSection.kt (UpdateSection + UpdateLaunchCard, hooked after AppScaffold in MainActivity, 24 h auto-check); "Updates" section above About. Open: not run against real U1, card doesn't open Settings, Check now stamps last-check, `vm` param unused.
