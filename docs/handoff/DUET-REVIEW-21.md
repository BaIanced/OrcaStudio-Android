# Review 21: file uploads from pages in the Models tab (task 21)

Base: the work branch at 20d3ef6a (task 11 is taken over there). Paths are under `android/app/src/main/java/app/orcaandroid/`.

## 1. What changed
- `ui/components/PageFiles.kt` (new) answers a page's file questions with the system's file picker. The Device tab's printer page
  and the Models tab share it. No permission is asked for: the app can read only what the user picks.
- Models tab: `onShowFileChooser` was missing, so WebView answered every `<input type=file>` with "nothing".
- `showOpenFilePicker` and `showDirectoryPicker` are taken out of the page, as `showSaveFilePicker` was: pages then use a file input,
  as in Firefox and Safari. Only the page itself, not a frame inside it (no script of the app runs there).

| Case | What happens | Where |
|---|---|---|
| Accept types | Pictures, sound and video are filtered; anything else shows all files, because an STL or ZIP is often labelled "unknown data" and would be greyed out. A type the device does not use (`image/jpg`) shows its whole kind | `pickerTypes` |
| Several files | Only when the page asks for several | `PageFiles.ask` |
| Cancel | The page is told "nothing", once | `FileQuestion` |
| Second question while the picker is open | It gets "nothing" at once; the first one still gets its files | `FileQuestion.ask` |
| Page left, page process ended, view destroyed, theme changed | The old page is answered at once. Files picked afterwards go to nobody, and a message says to choose again on the page | `PageFiles.leave` |
| Activity made again while the picker is open | The result comes to the new window, where no page waits: the same message | `rememberPageFiles` |
| Without a tap | Refused. A tap, Enter, OK or Space on the page allows one question within 10 s; the app's own tap on a human check does not count. With an accessibility service on, WebView's own rule decides (it needs a tap too), because a screen reader presses buttons without a touch the app sees | ui/models/ModelsScreen.kt:307 |
| No file picker (some TVs) | A message, no crash. Most TVs answer with a system notice and "cancelled" instead | `PageFiles.ask` |
| Folder, or a place to save | A message that the app can only give files. A single file handed over for "save" would be overwritten | `PageFiles.ask` |
| What the picker returns | Only `content:` addresses of other apps; `file:` and the app's own files are dropped | `fromPicker` |

## 2. Finding in the old code, fixed with it
| Severity | Finding | Status | Where |
|---|---|---|---|
| annoyance, a crash of the app is possible | Printer page, Device tab: a second file question while the picker was open answered the first one with "nothing" and opened a second picker. WebView keeps only one open question, so that answer closes the new one, and the files picked later meet none (Chromium's `FilesSelectedInChooser` uses it unchecked). Not reached by plain double taps, which WebView holds back itself as far as known | suspected: read in Chromium's source, not run | ui/device/DeviceScreen.kt:531 (old) |

The printer page now also filters pictures, and a folder upload there (Fluidd) gives the message instead of a picker for one file.

## 3. What was run, and what was not
- Compiled on a plain JVM (Android 15 classes, desktop Compose, stand-ins for AndroidX): 0 errors. `PageFilesTest` (10 tests) passes; four
  changes to the code, one at a time, each made it fail. One of the tests plays 2000 random orders of events.
- Not done: no Gradle build, no device, no real WebView or picker. No second reader was available; I read it again from the
  other side (which order of events leaves a page without an answer, or gives it two).
- Sources: Chromium [aw_web_contents_delegate.cc](https://chromium.googlesource.com/chromium/src/+/main/android_webview/browser/aw_web_contents_delegate.cc),
  [File System Access in WebView](https://groups.google.com/a/chromium.org/g/blink-dev/c/x3IcFv2jY6c).

## 4. Device steps
1. MakerLab image-to-model, tap the upload field: the picker shows pictures only. Pick one: its preview appears on the page.
2. The same, Back in the picker: nothing changes; tap again: the picker opens again.
3. A page with a field for several files (for example a Printables upload form, without sending): two files arrive.
4. Picker open, press Home, open the app from its icon: the page is still there and its button works again.
5. "Don't keep activities" on, pick a picture: no crash, the message says to choose again.
6. Phone in dark mode switched to light while the picker is open, then pick: no crash.
7. TV without a picker: a message, no crash; the page still works.
8. TalkBack on, double-tap the upload button: the picker opens.
9. Printer page (Mainsail, Fluidd or OctoPrint) in the Device tab: upload one G-code file, then several.
10. In `chrome://inspect` on MakerLab: `window.showOpenFilePicker` is undefined.
