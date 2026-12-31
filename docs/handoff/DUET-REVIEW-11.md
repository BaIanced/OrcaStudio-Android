# Review 11: security of web pages, local servers, plugins, updates, accounts and backup (task 11)

Base: the work branch at 220825fd. All owned files were read line by line, with their callers (`MainActivity`, `AppViewModel`,
`FileController`, `PresetController`, `McpTools`' gate, `OrcaCloudSection`, `ObnCredentials`, `android/core/plugin/`) and, for
plugins, upstream's own sources at the pinned commit. Paths are under `android/app/src/main/java/app/orcaandroid/` unless
they start with `core/`. Line numbers are in this branch. The worst case is described by its effect only.

## 1. What was run, and what was not
- **Nothing ran on a device, in a real WebView or against a server, and no Gradle build was made** (no Android SDK here).
- The Kotlin of the app, without `ui/MainActivity.kt`, was compiled on a plain JVM against the Android 15 classes, desktop
  Compose and small stand-ins for AndroidX: 0 errors (one dialog parameter the desktop Compose lacks was left out in the copy
  that was compiled). All unit tests in `app/src/test` ran that way: 1276 pass, 13 of them new.
- Old against new: with the old code put back, the new tests for 4 to 7 fail, and 9 throws the memory error. For 2 and 3 the
  tests need new functions, so there the old code was judged by reading. 1 and 8 have no unit test: they need a WebView.
- Two framework facts were checked on the real Android 15 classes: `Uri.getQueryParameter` throws for about:blank, and
  `WebViewClient.onRenderProcessGone` answers false by default (documented: the app is then ended).
- Not compiled: `ui/MainActivity.kt`, `src/debug`, `androidTest`, and all C++ (none was changed).
- There was no second reader to hand the claims to. Each finding was read again from the opposite side; two were dropped
  that way (section 5).

## 2. The attackers
| Attacker | What it can reach | What stops it |
|---|---|---|
| Web page in the Models tab | Its own page and its cookies. It can ask for a download, which the app then opens | No bridge for frames; commands only from https pages of MakerWorld's own hosts; one download per tap, else a question; presets always ask. Was open: 1, 2, 9 |
| Frame inside a page (an ad) | Nothing of the app. A tap anywhere on the page also lets it start one download | The port goes to the main frame only, with a random key |
| Another app on the phone | Share or open a file (imported in sight), start "slice" or "open last project" (which asks when work is unsaved), connect to the local ports | Only `MainActivity` is exported; only content:// files; the AI tools need the 192-bit token and refuse browsers; their adb socket takes adb only. Was open: 3 |
| Device on the same Wi-Fi | Nothing, unless "local network" is on for the AI tools: then the port, and the token if it listens in while a client talks (plain HTTP, the switch says so) | Off by default; token checked before the body is read; size, time and connection limits. DNS rebinding fails on the token |
| Harmful plugin | **Everything the app has**: files, logins, printers, network. By design for now, see section 4 | Only plugins of the signed-in account, installed by a tap; its pages can't pass on data to a site. Was open: 8 |
| Changed backup file | Without the passphrase nothing: any changed byte is refused (tested). A file made by someone else, with a passphrase they tell, sets everything a backup holds | Entries stay in their two folders; all is unpacked before anything is replaced. Was open: 5, 6 |
| Changed update | Nothing | GitHub hosts over https at every hop, published SHA-256, same package and signing key; Android refuses an older build |

## 3. Findings, all fixed here, one commit each
| # | Severity | Finding, with what the user notices | Status | File:line | Commit |
|---|---|---|---|---|---|
| 1 | crash or data loss | A page that crashes its page process or uses up its memory closed the whole app, with a running slice or upload. Also when Android takes memory back from that process, for example during a big slice after the Models tab was open | confirmed (reading, default checked) | net/AdBlock.kt:137, ui/models/ModelsScreen.kt:294 | eec23b96 |
| 2 | crash | An address without a query, such as about:blank, in the Models tab threw on the main thread. Links to such addresses are blocked, so only an unusual page gets there. The same check took evil-makerworld.com for MakerWorld, without effect | the throw is confirmed, the way there suspected | ui/models/ModelsScreen.kt:909 | a1778c6f |
| 3 | annoyance | Orca Cloud sign-in through the browser: any page or app that called the callback address with a code closed the sign-in with "state mismatch". A browser's idle spare connection held the answer up for 10 s, and a request without an end filled the memory | confirmed (reading; new behaviour tested) | net/OrcaCloudLoopback.kt:62, :83 | dcf79fbc |
| 4 | private data shown | Crash reports, which the user is asked to paste into a public issue, kept values labelled dev_access_code, printhost_password, printhost_apikey, or any label in escaped JSON. `log_tail` kept a sign-in ticket | confirmed (test) | CrashReport.kt:161, ai/LogMask.kt:6 | a6b6d732 |
| 5 | **serious** | A backup made by someone else could, in some conditions, get code of theirs to run inside the app at a later start. The account id in it was used as a folder name unchecked | confirmed (reading), not tried | net/OrcaCloud.kt:463, core/AppBackup.kt:155 | 94f9fa61 |
| 6 | serious | Backups from before the token moved could bring the AI tools' token along. A file from someone else, with "local network" on, left the app open to them | confirmed (test) | core/AppBackup.kt:159 | e754a6c4 |
| 7 | annoyance | Restore backup with a large wrong file (a video): read whole into memory, then "out of memory" instead of "Not an OrcaStudio backup" | confirmed (test) | core/AppBackup.kt:116 | 9716a368 |
| 8 | private data shown | A link in a plugin's page opens in the same view. The plugin's messages, and settings saved just before, were then handed to that web page if it asked for them | confirmed (reading) | ui/settings/PluginPage.kt:69, PluginConfigDialog.kt:74 | 12627056 |
| 9 | crash | Any web page could have a command of up to 85 MB kept and parsed, although only MakerWorld may send any. Running out of memory while a page's file was put together ended the app (devices with little memory) | confirmed (test for the error, reading for the rest) | ui/models/PageChannel.kt:76, :107 | db5a1589 |

What changes for the user besides the fixes: after restoring a backup from before November 2026 on a new device, AI clients
need the new token. After a page process ended, the Models tab opens the site's home page, not the page that was open; if it
ends again within a minute it stays empty until Home is tapped.

### One device step per fix
1. Models tab open, on a rooted device end the WebView's `sandboxed_process` (`kill -9`): the app stays and the tab opens the
   site again. The same with another tab in front: the app stays, and Models loads when it is opened.
2. MakerWorld home, tap a model card: the model's page opens, Back returns to the list.
3. Orca Cloud sign-in with Google: it completes. During another one, open `http://localhost:41172/callback?code=x` in the
   browser: it says "failed", the app's dialog stays.
4. None needed (tested as text).
5. Back up and restore while signed in to Orca Cloud: still signed in.
6. Restore a current backup with AI tools on: the client's token still works on the same device.
7. Restore backup, pick a large video: "Not an OrcaStudio backup" at once.
8. A plugin with a page and one with settings: messages and saved values still arrive.
9. MakerLab export to the app: the file opens.

## 4. Found, not fixed
Decisions:
- **Plugins run with the app's full access.** Upstream's permission questions are not installed on Android
  (core/plugin/AndroidPluginAudit.cpp:70), and Install (ui/settings/OrcaCloudSection.kt:183) says nothing about it. One
  sentence before the first install would tell the user.
- "Also accept connections from the local network" listens on every network, mobile data and VPN too (ai/McpServer.kt:43).
  Only the token protects there. Limiting it to Wi-Fi would cut off people who use a VPN on purpose.
- The backup's texts still promise printer connections and access codes (strings.xml:906-910), which are not in it since they
  moved to the secure settings (known open decision). Until it is decided, a user who moves to a new phone finds them missing.

Problems in other files:
- net/ModelDownloads.kt:55: the site's cookies are set by hand, and Android keeps such a header when the download is sent on to
  another host. A file server of someone else then gets the sign-in cookies. Suspected (from Android's source, not run).
  Following redirects by hand, as `UpdateManager` does, would close it.
- ui/settings/MoreScreen.kt:494: the copied setup command holds the AI token, and the clip is not marked as sensitive, so
  Android's clipboard preview shows it. Confirmed by reading.
- ui/components/NewWindowLinks.kt:27: the hidden window for sign-in links has a client of its own that does not handle 1.
  Confirmed by reading, short-lived.
- The printer's page, plugin pages and sign-in dialogs survive 1 now but stay empty until they are closed and opened again
  (ui/device/DeviceScreen.kt:484).
- Sign out of Orca Cloud, sign in with another account, install a plugin: it goes to the first account's folder and is gone
  after a restart, because the runtime keeps the account it was started with (ui/settings/OrcaCloudSection.kt:183).
  Confirmed by reading; the fix needs a run with two accounts that share a plugin.

## 5. Checked and fine, or dropped
- Dropped: emoji in plugin messages (Android's JNI hands them over as normal UTF-8), and certificates in a crafted backup (the
  app writes both CA files again at every start).
- Host checks: MakerWorld, sign-in, GitHub and plugin page origins against look-alikes, user names in the address, ports and
  backslashes. MCP: empty token, Origin "null", chunked and negative lengths, unknown sessions.
- Zip paths in a backup, replacing and rolling back; the Python runtime is pinned by SHA-256; upstream checks plugin ids and
  package paths. The FileProvider shows `cache/out` only. System backups leave out the secure settings, WebView data, plugin
  settings and everything in no-backup storage (logins, certificates).
- Plugin packages are taken from whatever address the Orca Cloud API gives, as on the desktop: no check of its own.
