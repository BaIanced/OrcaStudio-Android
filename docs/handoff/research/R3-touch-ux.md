# R3: Touch / pen / large-screen UX research (2026-12-15, ~9 min sweep)

(U) = unverified: from a forum post, a third-party article or memory, not official docs. Check before building on it.

## Nomad Sculpt (closest analogue for our sculpt mode)
- Pressure: a 2.8 changelog changed the default brush pressure curve to respond to light pressure and allows pressure above 100%, with an option to turn that off. https://apps.apple.com/app/id1519508653
- The desktop beta lists Apple Pencil and S Pen pressure, so S Pen is treated as a first-class input. https://digitalproduction.com/2025/06/02/nomad-sculpting-on-desktop.md
- Voxel remesh does uniform remeshing and subtractive booleans, can remesh "by groups" (each face group on its own), and has a relax pass. Later releases fixed crashes at high resolution (~1200) and sped up high resolutions. https://apps.apple.com/app/id1519508653
- Dyntopo refines the mesh locally and removes tiny tangled pieces. https://80.lv/articles/nomad-sculpt-1-91-released/
- Holding the lower-left quick-mask button turns the canvas into gesture mode: tap the background to invert the mask, drag the background to clear it, tap the masked area to blur it. https://nomadsculpt.com/manual/tools
- (U) Two-finger tap = undo, three-finger tap = redo. This comes from a forum post, and another post says double/triple tap. https://forum.nomadsculpt.com/t/undo-button-bottom-ui-customizable-ui/2061
- Users ask for a customizable quick menu (4-finger tap or hold) and turntable controls in the main UI, so neither seems to exist yet. https://forum.nomadsculpt.com/t/custom-palette-quick-menu/5759
- (U) Performance advice: lower the voxel resolution or decimate when the device slows down. https://www.tripo3d.ai/uk/blog/explore/nomad-sculpting

## Shapr3D (touch + pencil CAD)
- Undo/redo moved from two- and three-finger taps to three-finger swipes (left = undo, right = redo) after iPadOS changes. https://discourse.shapr3d.com/t/undo-redo-gestures-on-ipad/39643
- Lesson: a palm on the glass was read as a two-finger tap and caused an accidental undo. Tap gestures need palm and stylus-active guards. https://discourse.shapr3d.com/t/double-tapping-with-fingers-causing-undo/4208
- Removing pencil double-tap undo caused complaints ("hunting for the undo button with the pencil"). Pen-side shortcuts are valued. https://discourse.shapr3d.com/t/why-was-double-tap-to-undo-redo-removed/5483
- Users want pen squeeze and barrel gestures and a way to turn off two-finger select, so gestures should be configurable. https://discourse.shapr3d.com/t/how-to-disable-two-fingers-select-objects/37058
- (U) The official help only says "touch + pen activates basic gestures". The full gesture list was not checked. https://support.shapr3d.com/hc/en-us/articles/7873906073884

## Feather (3D sketch; uMake not checked)
- Strict role split: the pen draws and touch moves the view. A "Finger-pen" mode gives finger-only users a drawing input. https://80.lv/articles/feather-free-app-for-drawing-in-3d-with-pen-and-touch/
- An on-screen navigation "joystick" moves, rotates and scales the view. Pressure maps to stroke width or opacity. https://www.cgchannel.com/2024/11/sketchsoft-releases-feather-1-0
- Workflow: draw 3D guide surfaces first, then stroke onto them. This is like our sketch-on-plane / work-plane idea. https://digitalproduction.com/2024/11/06/sketchsoft-releases-feather-1-0-streamlined-3d-drawing.md

## Mobile slicer / printer-app landscape
- Bambu Handy: remote control, MakerWorld browsing and one-tap print, but no slicing on the phone. It prints pre-sliced G-code to account-bound printers. Reviews ask for built-in slicing and complain that the iPad version is a scaled-up phone UI. https://apps.apple.com/us/app/bambu-handy/id1625671285 , https://tech.yahoo.com/computing/articles/prusa-mobile-slicer-now-works-120415240.html
- Prusa app: Connect companion with live camera (a phone can serve as the camera), NFC Wi-Fi sharing, QR printer add, notifications, and Printables browsing. EasyPrint slices in the cloud with PrusaSlicer on Prusa's servers and works with 22 printer brands. https://help.prusa3d.com/article/prusa-mobile-app_735711 , https://www.tomshardware.com/3d-printing/prusas-mobile-slicer-now-works-with-competitors-3d-printers-new-easyprint-tool-works-with-bambu-creality-and-more
- Pandy (third-party Android app; direct competitor): LAN-only Bambu control (status, temperatures, fans, AMS, HMS, skip objects, timelapses), alerts while the screen is off, and manual IP/serial entry if discovery fails. Its "Studio" tab slices STL/3MF on the phone with a Bambu Studio/Orca engine plugin and browses MakerWorld, Thingiverse and Printables. https://github.com/gccammelli/pandy/wiki
- Takeaway: nobody else ships local slicing plus touch modeling plus printing in one app. Our gap to match is the companion parity in the Prusa and Pandy bullets above (camera, notifications, model browsing).

## Android large screen / desktop windowing / DeX / ChromeOS
- Android 16 desktop windowing and connected displays: minimum window size is 386x352 dp, and the app must work at any size. Don't cache display metrics, because the Display can change when the window moves to an external monitor. https://android-developers.googleblog.com/2025/06/developer-preview-enhanced-android-desktop-experiences-connected-displays.html
- Same source: support standard shortcuts (Ctrl+C, Ctrl+V, Ctrl+Z) and app-specific ones, keyboard navigation, mouse hover, right-click and precise scrolling.
- (U) Expected 3D-app mouse map (from desktop Orca/Blender convention): wheel = zoom, middle-drag = orbit/pan, right-click = context menu, hover highlight on plate objects. DeX and ChromeOS users will assume desktop Orca shortcuts.
- Palm rejection: Android flags palm contacts with ACTION_CANCEL, and on API 33+ with FLAG_CANCELED on ACTION_CANCEL/ACTION_POINTER_UP. The cancel can arrive after the stroke has started, so a sculpt stroke must be fully revertible. https://developer.android.com/develop/adaptive-apps/cookbook/stylus-palm-rejection
- (U) Not checked this round: stylus hover (ACTION_HOVER_*) brush-cursor preview, androidx.graphics low-latency front-buffered rendering, and the S Pen barrel-button mapping (BUTTON_STYLUS_PRIMARY). Worth a dedicated pass.

## Ranked UX ideas to copy (ideas only, no assets)
1. Pen does the work, finger moves the view by default, plus a finger-pen toggle: removes mode confusion in sculpt and design (Feather).
2. Palm-safe undo: three-finger swipe or a pen-button for undo, and ignore multi-touch taps while the pen is near or a palm is flagged: avoids Shapr3D's accidental undo.
3. Make every stroke revertible when FLAG_CANCELED arrives late: the Android docs say palm cancels can come after drawing has started.
4. Hold-a-button gesture modes (hold mask, then tap or drag the background to invert or clear): one-thumb power without extra toolbars (Nomad).
5. Pressure-curve editor with a light-touch default and an optional over-100% boost: S Pen pressure feels right out of the box (Nomad 2.8).
6. Show the stylus hover cursor as a brush-radius ring and hover-highlight plate objects: free precision on S Pen and mouse (U, Android hover API).
7. Desktop-mode parity: Orca's desktop shortcuts, wheel zoom, right-click context menus, layout that adapts down to 386x352 dp: DeX and ChromeOS users expect it.
8. Companion parity in the plate view: printer camera tile, screen-off print alerts, manual IP fallback: Handy, Prusa and Pandy set this baseline, and we add local slicing.
