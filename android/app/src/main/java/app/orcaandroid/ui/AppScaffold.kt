package app.orcaandroid.ui

import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import app.orcaandroid.ui.prepare.isPlainDown
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.material3.SnackbarData
import androidx.compose.foundation.focusGroup
import app.orcaandroid.ui.settings.engineErrorText
import app.orcaandroid.ui.theme.LocalAppColors
import app.orcaandroid.ui.theme.NAV_BAR
import app.orcaandroid.ui.theme.NAV_ICONS
import app.orcaandroid.ui.theme.NAV_PILL
import app.orcaandroid.ui.theme.NAV_SELECTED
import app.orcaandroid.ui.theme.Region
import app.orcaandroid.ui.theme.ThemeDesignPanel
import app.orcaandroid.ui.theme.Themed
import app.orcaandroid.ui.theme.contrast
import app.orcaandroid.ui.theme.onColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import app.orcaandroid.ui.scad.ScadPanel
import app.orcaandroid.ui.scad.ScadPreviewPane
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import app.orcaandroid.ui.scad.ScadPlateToggle
import app.orcaandroid.ui.scad.ScadReopenButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.orcaandroid.R
import app.orcaandroid.render.PlateView
import app.orcaandroid.ui.components.CollapsibleTitle
import app.orcaandroid.ui.components.Viewport
import app.orcaandroid.ui.components.verticalFocusScroll
import app.orcaandroid.ui.components.verticalTextScroll
import app.orcaandroid.ui.device.DeviceScreen
import app.orcaandroid.ui.prepare.PlateSwitcherBar
import app.orcaandroid.ui.prepare.PrepareOverlay
import app.orcaandroid.ui.prepare.inPaintShop
import app.orcaandroid.ui.prepare.room
import app.orcaandroid.ui.prepare.toggleRow
import app.orcaandroid.ui.theme.TouchTarget
import app.orcaandroid.ui.prepare.ProblemFocus
import app.orcaandroid.ui.prepare.PreparePanel
import app.orcaandroid.ui.preview.PreviewOverlay
import app.orcaandroid.ui.preview.PreviewPanel
import app.orcaandroid.ui.models.ModelBrowser
import app.orcaandroid.ui.models.ModelsScreen
import app.orcaandroid.ui.settings.MoreScreen
import androidx.compose.ui.graphics.graphicsLayer
import app.orcaandroid.ui.settings.PrinterSetupScreen
import app.orcaandroid.ui.settings.SettingsEditor

private data class Destination(val screen: Screen, val label: Int, val icon: ImageVector)

private val DESTINATIONS = listOf(
    Destination(Screen.PREPARE, R.string.tab_prepare, Icons.Outlined.ViewInAr),
    Destination(Screen.PREVIEW, R.string.tab_preview, Icons.Outlined.Layers),
    Destination(Screen.DEVICE, R.string.tab_device, Icons.Outlined.Print),
    Destination(Screen.MODELS, R.string.tab_models, Icons.Outlined.Public),
    Destination(Screen.MORE, R.string.tab_more, Icons.Outlined.MoreHoriz),
)

/** Width from which the app uses the side-by-side tablet layout. */
val WIDE_LAYOUT = 840.dp

@Composable
internal fun AppScaffold(state: UiState, vm: AppViewModel, bar: MessageBar, fileDragOver: Boolean = false) {
    // Design panel: docked as a right sidebar by default, detachable to a floating panel (user, 2026-10-30).
    val narrowScreen = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600
    var designFloating by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(narrowScreen) }
    // Interface and text size (More > Appearance), on top of the system's display and font size.
    val base = androidx.compose.ui.platform.LocalDensity.current
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.CompositionLocalProvider(LocalSliceSavers provides rememberSliceSavers(vm.files), androidx.compose.ui.platform.LocalDensity provides
        androidx.compose.ui.unit.Density(base.density * state.chrome.interfaceSize, base.fontScale * state.chrome.textScale)) {
      // Above everything that can hold focus, the 3D view included: Tab is otherwise its screen switch.
      Box(Modifier.fillMaxSize().onPreviewKeyEvent { bar.onKey(it, view) }) {
        when {
            state.chrome.phase == Phase.LOADING -> Busy(state.chrome.busy ?: stringResource(R.string.starting))
            state.chrome.phase == Phase.SETUP || state.chrome.showPrinterSetup -> Themed(Region.EDITOR, Modifier.fillMaxSize(), fill = true) { PrinterSetupScreen(state, vm) }
            state.chrome.editor != null -> Themed(Region.EDITOR, Modifier.fillMaxSize(), fill = true) { SettingsEditor(state, vm) }
            else -> Box(Modifier.fillMaxSize().padding(end = if (state.chrome.designMode && !designFloating) app.orcaandroid.ui.theme.DESIGN_DOCK_WIDTH else 0.dp)) { MainLayout(state, vm) }
        }
        // The design panel under the dialogs: the message bar sits at the panel's height (it hid it, phone r189).
        if (state.chrome.designMode) ThemeDesignPanel(state, vm, designFloating) { designFloating = it }
        Themed(Region.DIALOGS) { GlobalDialogs(state, vm, bar) }
        if (fileDragOver) FileDropHighlight()
      }
    }
}

/** Whether a Tab key press goes to the message bar's action: once per message, so Tab can leave it again. */
internal fun tabReachesMessage(plainTabDown: Boolean, hasAction: Boolean, offered: Boolean, editingText: Boolean): Boolean =
    plainTabDown && hasAction && !offered && !editingText

/** Where focus goes once the bar is gone: the 3D view if Tab took it from there, or if nothing had focus. */
internal fun <T> tabReturnTarget(focusedPlate: T?, nothingFocused: Boolean, plate: T?): T? = focusedPlate ?: plate.takeIf { nothingFocused }

/**
 * The message bar's state: its action is reached with Tab, and it stays while that has focus. The activity owns it,
 * as Tab reaches the activity, not Compose, while nothing has focus.
 */
internal class MessageBar {
    val host = SnackbarHostState()
    val action = FocusRequester()
    var focused by mutableStateOf(false)
    /** The message Tab already went to. */
    private var offered: SnackbarData? = null
    /** The 3D view, if Tab took focus from it: its shortcuts (Undo) work again once the bar is gone. */
    var returnTo: android.view.View? = null

    fun onKey(e: androidx.compose.ui.input.key.KeyEvent, view: android.view.View): Boolean {
        val plainTab = e.type == KeyEventType.KeyDown && e.key == Key.Tab && !e.isShiftPressed && !e.isCtrlPressed && !e.isAltPressed && !e.isMetaPressed
        return plainTab && focusAction(view, nothingFocused = false)
    }

    /** A plain Tab press: true when the message's action took focus, else the key keeps its other meaning. */
    fun focusAction(view: android.view.View, nothingFocused: Boolean): Boolean {
        val data = host.currentSnackbarData ?: return false
        val from = view.rootView.findFocus()
        if (!tabReachesMessage(true, data.visuals.actionLabel != null, offered === data, from?.onCheckIsTextEditor() == true)) return false
        val back = tabReturnTarget(from as? app.orcaandroid.render.PlateView, nothingFocused,
            app.orcaandroid.render.PlateView.active?.get()?.takeIf { it.isAttachedToWindow })
        // Fails before the bar is laid out (and in touch mode): then Tab is not swallowed, and the next one tries again.
        if (!action.requestFocus(androidx.compose.ui.focus.FocusDirection.Enter)) return false
        offered = data
        returnTo = back
        return true
    }

    /** Tab on the action with nothing after it: back to the 3D view, instead of switching the screen under the bar. */
    fun leaveAction(): Boolean = focused &&
        (returnTo ?: app.orcaandroid.render.PlateView.active?.get())?.takeIf { it.isAttachedToWindow }?.requestFocus() == true
}

@Composable
private fun MainLayout(state: UiState, vm: AppViewModel) {
    // The Models tab's browser outlives the tab, so switching tabs keeps the page and its history.
    val context = androidx.compose.ui.platform.LocalContext.current
    // A theme change makes a new browser: the WebView takes light / dark from the context it is made with.
    val dark = app.orcaandroid.ui.components.appIsDark()
    val pageFiles = app.orcaandroid.ui.components.rememberPageFiles(vm::toast)
    val browser = remember(dark) { lazy { ModelBrowser(context, vm, dark, pageFiles) } }
    DisposableEffect(browser) { onDispose { if (browser.isInitialized()) browser.value.destroy() } }
    LaunchedEffect(browser, state.chrome.modelsUrl) {
        state.chrome.modelsUrl?.let { browser.value.openUrl(it); vm.modelsUrlOpened() }
    }
    // Back leads home: other tabs return to Prepare, and Prepare drops the tool and selection
    // first (as Esc does). Screens composed below (the Models browser) take back before this.
    // With nothing left to go back to, Back asks before quitting (or, as chosen under More, needs
    // a second press within 2 s), instead of Android's default of sending the app to the background.
    val clearable = state.chrome.screen == Screen.PREPARE && (state.workspace.tool != Tool.None || state.workspace.selectedItems.isNotEmpty() || state.workspace.selectMode)
    var askQuit by remember { mutableStateOf(false) }
    var lastBack by remember { mutableLongStateOf(0L) }
    androidx.activity.compose.BackHandler {
        when {
            // The focus room's one exit is Done; Back does the same (the sketch editor takes Back first, in its own handler).
            state.workspace.focus != null && state.chrome.screen == Screen.PREPARE -> vm.closeRoom()
            state.design.scad != null && state.chrome.screen == Screen.PREPARE -> if (state.design.scadOnPlate && state.design.scad.shapes == null) vm.setScadOnPlate(false) else vm.scad.close()
            state.chrome.screen != Screen.PREPARE -> vm.setScreen(Screen.PREPARE)
            state.inPaintShop -> vm.scene.setTool(Tool.None)
            clearable -> { vm.scene.setTool(Tool.None); vm.scene.select(null); vm.scene.setSelectMode(false) }
            !state.chrome.doubleBackToQuit -> askQuit = true
            android.os.SystemClock.uptimeMillis() - lastBack < 2000 -> (context as? android.app.Activity)?.finish()
            else -> {
                lastBack = android.os.SystemClock.uptimeMillis()
                android.widget.Toast.makeText(context, R.string.back_again_quit, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    if (askQuit) QuitDialog(onQuit = { askQuit = false; (context as? android.app.Activity)?.finish() }, onDismiss = { askQuit = false })
    // First run (a new install, after the printer setup): how many tools to show. Migrated installs have it answered already.
    if (state.chrome.phase == Phase.READY && !state.chrome.featureLevelAsked) app.orcaandroid.ui.settings.FeatureLevelDialog(state.chrome.featureLevel, vm::chooseFeatureLevel)
    // Tab bar / rail colours (design mode); the rail keeps its own default background unless changed.
    val colors = LocalAppColors.current
    val navBar = colors.color(Region.NAV, NAV_BAR)
    val navPill = colors.color(Region.NAV, NAV_PILL)
    val navSelected = colors.color(Region.NAV, NAV_SELECTED)
    val navIcons = colors.color(Region.NAV, NAV_ICONS)
    // The selected label sits on the bar under the pill: the pill's text colour may not read there.
    val navLabel = if (contrast(navSelected, navBar) >= 3f) navSelected else onColor(navBar)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE_LAYOUT
        val content: @Composable (Modifier) -> Unit = { m ->
            Box(m.clipToBounds()) {
                // Fullscreen portrait leaves the camera strip at the top to the 3D view only; the rest keeps clear.
                val belowHole = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                when (state.chrome.screen) {
                    Screen.PREPARE, Screen.PREVIEW -> Workspace(state, vm, wide)
                    Screen.DEVICE -> Themed(Region.DEVICE, Modifier.fillMaxSize(), fill = true) { Box(belowHole) { DeviceScreen(state, vm) } }
                    // The Models toolbar uses the camera strip itself (SplitAroundCutout), so no belowHole here.
                    Screen.MODELS -> Themed(Region.MODELS, Modifier.fillMaxSize(), fill = true) { ModelsScreen(browser.value) }
                    Screen.MORE -> Themed(Region.MORE, Modifier.fillMaxSize(), fill = true) { Box(belowHole) { MoreScreen(state, vm) } }
                }
            }
        }
        // The paint shop takes the whole screen: no tab bar or rail.
        val shop = state.inPaintShop
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                // No insets of its own: MainActivity pads the bars, and in landscape the rail may use the cutout strip.
                if (!shop) NavigationRail(windowInsets = WindowInsets(0),
                    containerColor = if (colors.isCustom(Region.NAV, NAV_BAR)) navBar else androidx.compose.material3.NavigationRailDefaults.ContainerColor) {
                    CutoutAwareColumn {
                        DESTINATIONS.forEach { d ->
                            NavigationRailItem(
                                selected = state.chrome.screen == d.screen,
                                onClick = { vm.setScreen(d.screen) },
                                icon = { Icon(d.icon, null) },
                                label = { TabLabel(stringResource(d.label)) },
                                colors = androidx.compose.material3.NavigationRailItemDefaults.colors(selectedIconColor = navSelected,
                                    selectedTextColor = navLabel, indicatorColor = navPill, unselectedIconColor = navIcons, unselectedTextColor = navIcons),
                            )
                        }
                    }
                }
                // The rail may sit over the camera cutout (MainActivity); the content keeps clear of it.
                content(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End)))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                content(Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)))
                // The keyboard already takes half of the screen: the tabs give their room to the field being typed in.
                if (!shop && !app.orcaandroid.ui.components.keyboardOpen()) NavigationBar(containerColor = navBar) {
                    DESTINATIONS.forEach { d ->
                        NavigationBarItem(
                            selected = state.chrome.screen == d.screen,
                            onClick = { vm.setScreen(d.screen) },
                            icon = { Icon(d.icon, null) },
                            label = { TabLabel(stringResource(d.label)) },
                            colors = androidx.compose.material3.NavigationBarItemDefaults.colors(selectedIconColor = navSelected,
                                selectedTextColor = navLabel, indicatorColor = navPill, unselectedIconColor = navIcons, unselectedTextColor = navIcons),
                        )
                    }
                }
            }
        }
    }
}

/**
 * A tab's name. Five share a phone's width: with the largest system text the names broke in the middle of a word,
 * and a long one ("Vorbereiten") still lost its end. A name that doesn't fit gets smaller letters.
 */
@Composable
internal fun TabLabel(label: String) {
    val d = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
        androidx.compose.ui.unit.Density(d.density, d.fontScale.coerceAtMost(1.3f))) {
        val size = androidx.compose.material3.LocalTextStyle.current.fontSize
        Text(label, maxLines = 1, softWrap = false,
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = size, stepSize = 0.5.sp))
    }
}

/**
 * Rail items stacked from the top like NavigationRail's own column; an item that would overlap a
 * camera cutout under the rail moves below it (landscape lets the rail use the cutout strip).
 */
@Composable
private fun CutoutAwareColumn(content: @Composable () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    // Reading the inset recomposes on rotation; the hole rects come from the view.
    WindowInsets.displayCutout.getLeft(androidx.compose.ui.platform.LocalDensity.current, androidx.compose.ui.unit.LayoutDirection.Ltr)
    val holes = view.rootWindowInsets?.displayCutout?.boundingRects.orEmpty()
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    androidx.compose.ui.layout.Layout(content, Modifier.fillMaxHeight().onGloballyPositioned { origin = it.positionInWindow() }) { ms, c ->
        val gap = 4.dp.roundToPx()
        val ps = ms.map { it.measure(c.copy(minHeight = 0)) }
        val w = ps.maxOfOrNull { it.width } ?: 0
        val x0 = origin.x.toInt()
        // Holes under the rail, in this layout's coordinates (top to bottom).
        val blocked = holes.filter { it.left < x0 + w && it.right > x0 }
            .map { (it.top - origin.y.toInt()) to (it.bottom - origin.y.toInt()) }.sortedBy { it.first }
        val ys = IntArray(ps.size)
        var y = 0
        ps.forEachIndexed { i, p ->
            blocked.forEach { (top, bottom) -> if (y < bottom && y + p.height > top) y = bottom + gap }
            ys[i] = y
            y += p.height + gap
        }
        layout(w, c.maxHeight) { ps.forEachIndexed { i, p -> p.placeRelative((w - p.width) / 2, ys[i]) } }
    }
}

/**
 * Prepare and Preview share one 3D view. Tablets show the settings/preview panel beside it,
 * phones in a bottom sheet so the view keeps the full screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Workspace(state: UiState, vm: AppViewModel, wide: Boolean) {
    var plateView by remember { mutableStateOf<PlateView?>(null) }
    // An open tool's card needs the view: the portrait panel goes low meanwhile (PanelHeight.kt).
    val toolOpen = state.toolOpen
    LaunchedEffect(toolOpen) { if (!toolOpen) PanelSize.inTool = 0f }
    // The red problems badge on the 3D view asks for the panel: slide it up (portrait) or bring it back (wide).
    LaunchedEffect(ProblemFocus.tick) {
        if (ProblemFocus.tick == 0) return@LaunchedEffect
        if (panelHeight(PanelSize.height, PanelSize.inTool, toolOpen) < 360f) PanelSize.set(maxOf(PanelSize.height, 360f), toolOpen)
        if (state.chrome.panelTucked) vm.setPanelTucked(false)
    }
    // Details... in the 3D view's menu puts the object's page in the panel: same as above, slide it up or bring it back.
    LaunchedEffect(state.workspace.detailsOpen) {
        if (!state.workspace.detailsOpen) return@LaunchedEffect
        if (panelHeight(PanelSize.height, PanelSize.inTool, toolOpen) < 360f) PanelSize.set(maxOf(PanelSize.height, 360f), toolOpen)
        if (state.chrome.panelTucked) vm.setPanelTucked(false)
    }
    val room = state.room
    val fromPanel = remember { app.orcaandroid.ui.prepare.FocusWay() }
    val viewport: @Composable (Modifier) -> Unit = { m ->
        Box(m.then(app.orcaandroid.ui.components.roomFrame(room))) {
            Viewport(state, vm, onView = { plateView = it }, modifier = Modifier.fillMaxSize().steadyThroughGlide()
                .onGloballyPositioned { app.orcaandroid.ui.prepare.CanvasBounds.rect = it.boundsInWindow() })
            // Floating controls have their own size, on top of the interface size.
            val base = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(base.density * state.chrome.overlayScale, base.fontScale)) {
                if (state.chrome.screen == Screen.PREPARE) Themed(Region.PREPARE_TOOLS) { PrepareOverlay(state, vm, plateView, wide, fromPanel) }
                else Themed(Region.PREVIEW_TOOLS) { PreviewOverlay(state, vm, plateView, wide, fromPanel) }
            }
            // Below the top tool row, centered.
            app.orcaandroid.ui.components.Notices(state, vm, Modifier.align(Alignment.TopCenter).padding(top = 64.dp))
            // Gesture scrubber (held setting label): its list sits high, above the finger.
            app.orcaandroid.ui.components.ScrubHud(Modifier.align(Alignment.TopCenter).padding(top = 96.dp))
        }
    }
    // The paint shop keeps the 3D view where the plate view has it: moving it in the tree made a new GL view (a slow
    // entry, the shop's frame colour filling the screen until the first frame, user r459). Bar, frame and dock wrap it.
    val shop = state.inPaintShop
    Column(Modifier.fillMaxSize()) {
        if (room != null) app.orcaandroid.ui.prepare.RoomBar(room, state, vm, plateView)
        if (state.workspace.focus != null && state.chrome.screen == Screen.PREPARE) app.orcaandroid.ui.prepare.RoomToolbar(state, vm)
        app.orcaandroid.ui.prepare.FreezeDialog(state, vm)
        Box(Modifier.weight(1f).fillMaxWidth()) { WorkspaceBody(state, vm, wide, shop, viewport, plateView, fromPanel) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceBody(state: UiState, vm: AppViewModel, wide: Boolean, shop: Boolean, viewport: @Composable (Modifier) -> Unit, plateView: PlateView?,
                          fromPanel: app.orcaandroid.ui.prepare.FocusWay) {
    val panelRegion = if (state.chrome.screen == Screen.PREPARE) Region.PREPARE_PANEL else Region.PREVIEW_PANEL
    val panel: @Composable () -> Unit = {
        if (state.chrome.screen == Screen.PREPARE) PreparePanel(state, vm, wide) else PreviewPanel(state, vm, wide)
    }
    // The OpenSCAD editor takes the panel's place on Prepare. The design shows alone in the design view,
    // or (eye toggle, user 2026-10-13) as a ghost on the plate; the editor can be resized with the handle.
    val scad = state.design.scad?.takeIf { state.chrome.screen == Screen.PREPARE && !shop }
    // Fullscreen portrait: the 3D view uses the camera strip at the top, everything else keeps below it.
    val belowHole = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
    val scadView: @Composable (Modifier) -> Unit = { m ->
        if (scad != null && state.design.scadOnPlate) Box(m) {
            viewport(Modifier.fillMaxSize())
            // Code designs go back to their preview pane; shape designs have only this view.
            if (scad.shapes == null) ScadPlateToggle(onPlate = true, { vm.setScadOnPlate(false) }, Modifier.align(Alignment.TopEnd).then(belowHole).padding(top = 76.dp, end = 12.dp))
            // A shape design with no solid shape yet isn't on the plate: say how to start. One with solid shapes that is not
            // on the plate failed to render (OpenSCAD missing, a shape's error): say why instead of "add a shape".
            else if (state.buildObject == null && !scad.rendering) {
                val noSolid = remember(scad.shapes) { scad.shapes.pieces().none { !it.hole } }
                val error = scad.status?.takeIf { !noSolid && scad.statusError }
                // On its own ground over the plate, clear of the tools at the left edge and low enough to fit between the plate bar and Slice.
                // (No Surface: that would keep touches from the view below it.)
                Text(error ?: stringResource(R.string.shape_start), Modifier.align(Alignment.Center).padding(start = 60.dp, end = 8.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            // The Build workspace: the design's object alone, its shapes picked and dragged in this view.
            if (state.buildObject != null) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                // On its own ground: over the plate's grid lines the small letters were hard to read.
                // No Surface: that would keep touches from a shape's handles below it.
                Text(stringResource(R.string.shape_preview_help), Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        } else if (scad != null) Themed(Region.OPENSCAD) { Surface(m) { ScadPreviewPane(scad, vm, Modifier.fillMaxSize().then(belowHole)) } } else viewport(m)
    }
    if (wide) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val total = maxWidth
            val width = (if (ScadEditorSize.width > 0f) ScadEditorSize.width.dp else (total * 0.45f).coerceIn(420.dp, 640.dp))
                .coerceIn(300.dp, (total - 240.dp).coerceAtLeast(300.dp))
            Row(Modifier.fillMaxSize()) {
                if (scad != null && !state.design.scadHidden) {
                    scadView(Modifier.weight(1f).fillMaxHeight())
                    Themed(Region.OPENSCAD) { DragHandle(vertical = true) { d -> ScadEditorSize.width = (width - d).value } }
                    Themed(Region.OPENSCAD) { Surface(Modifier.width(width).fillMaxHeight(), tonalElevation = 1.dp) { Box(belowHole) { ScadPanel(scad, vm, embeddedPreview = false) } } }
                } else {
                    // A tucked-away design editor (design placed on the plate, or an MCP view tool) comes back with its button.
                    if (scad != null) Box(Modifier.weight(1f).fillMaxHeight()) {
                        viewport(Modifier.fillMaxSize())
                        ScadReopenButton({ vm.setScadHidden(false) }, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 76.dp))
                    } else viewport(Modifier.weight(1f).fillMaxHeight())
                    if (shop) { app.orcaandroid.ui.prepare.PaintShopDock(state, vm, side = true, Modifier.width(360.dp).fillMaxHeight()); return@Row }
                    // The edge drags to resize the panel (like the OpenSCAD editor's); let go below the snap
                    // width and it tucks away. A tap tucks it away or brings it back.
                    val tuckedNow = state.chrome.panelTucked
                    val panelWidth = state.chrome.panelWidth
                    val maxPanel = (total - 240.dp).coerceAtLeast(PANEL_MIN)
                    val stored = (if (panelWidth > 0f) panelWidth.dp else PANEL_DEFAULT).coerceIn(PANEL_MIN, maxPanel)
                    var live by remember { mutableStateOf<androidx.compose.ui.unit.Dp?>(null) }
                    val shown = live ?: if (tuckedNow) 0.dp else stored
                    PanelEdge(
                        tucked = shown < PANEL_SNAP,
                        onLeft = { fromPanel.enter() },
                        onClick = { vm.setPanelTucked(!tuckedNow) },
                        onDrag = { d -> live = ((live ?: shown) - d).coerceIn(0.dp, maxPanel) },
                        onDragEnd = { flick ->
                            if (flick != null) vm.setPanelTucked(flick)
                            else live?.let { w ->
                                if (w < PANEL_SNAP) vm.setPanelTucked(true)
                                else { vm.setPanelWidth(w.coerceAtLeast(PANEL_MIN).value); vm.setPanelTucked(false) }
                            }
                            live = null
                        },
                    )
                    if (shown > 0.dp) Themed(panelRegion) { Surface(Modifier.width(shown).fillMaxHeight(), tonalElevation = 1.dp) {
                        // While dragging narrower than the panel can be, it keeps its layout and is clipped.
                        Box(Modifier.fillMaxHeight().clipToBounds()) {
                            Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(shown.coerceAtLeast(PANEL_MIN)).fillMaxHeight().then(belowHole)) { panel() }
                        }
                    } }
                }
            }
        }
    } else if (scad != null) {
        if (state.design.scadHidden) Box(Modifier.fillMaxSize()) {
            viewport(Modifier.fillMaxSize())
            // Above the Slice button (same corner; it covered it, phone r189).
            ScadReopenButton({ vm.setScadHidden(false) }, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 76.dp))
        } else BoxWithConstraints(Modifier.fillMaxSize()) {
            val total = maxHeight
            // Typing code (the keyboard is open): the editor gets all the room. The view stays, one dp high, so it isn't made anew.
            // A shape design keeps its view: its numbers are typed while looking at the shape.
            val typing = scad.shapes == null && app.orcaandroid.ui.components.keyboardOpen()
            val height = if (typing) (total - 1.dp).coerceAtLeast(0.dp)
                else (if (ScadEditorSize.height > 0f) ScadEditorSize.height.dp else total * 0.55f).coerceIn(200.dp, (total - 120.dp).coerceAtLeast(200.dp))
            Column(Modifier.fillMaxSize()) {
                scadView(Modifier.weight(1f).fillMaxWidth().clipToBounds())
                val tallest = (total - 120.dp).coerceAtLeast(200.dp)
                if (!typing) Themed(Region.OPENSCAD) {
                    DragHandle(vertical = false, onFling = { down -> settle(if (down) 200f else tallest.value, height.value) { ScadEditorSize.height = it } }) { d ->
                        ScadEditorSize.height = (height - d).value
                    }
                }
                Themed(Region.OPENSCAD) { Surface(Modifier.height(height).fillMaxWidth()) { ScadPanel(scad, vm, onHide = { vm.setScadHidden(true) }, embeddedPreview = false) } }
            }
        }
    } else {
        // A panel the grip resizes to any height (user 2026-10-15: the sheet snapped to 75 % to reach nested options).
        val sheetColors = LocalAppColors.current.scheme(panelRegion)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val total = maxHeight
            val height = panelHeight(PanelSize.height, PanelSize.inTool, state.toolOpen).dp.coerceIn(56.dp, (total * 0.85f).coerceAtLeast(56.dp))
            // A landscape phone docks the shop's options beside the view (a new GL view on entry there, as before).
            if (shop && maxWidth > maxHeight && maxWidth >= 600.dp) Row(Modifier.fillMaxSize()) {
                viewport(Modifier.weight(1f).fillMaxHeight())
                app.orcaandroid.ui.prepare.PaintShopDock(state, vm, side = true, Modifier.width(360.dp).fillMaxHeight())
            } else Column(Modifier.fillMaxSize()) {
                viewport(Modifier.weight(1f).fillMaxWidth())
                if (shop) { app.orcaandroid.ui.prepare.PaintShopDock(state, vm, side = false, Modifier.fillMaxWidth().heightIn(max = total * 0.45f)); return@Column }
                val onHandle = state.chrome.platesOnHandle && state.chrome.screen == Screen.PREPARE
                val slice = state.chrome.screen == Screen.PREPARE && app.orcaandroid.ui.prepare.sliceOnGrip(state, wide)
                val handlePlates = onHandle && state.chrome.showPlates
                val header: (@Composable () -> Unit)? = if (handlePlates || slice) ({
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (handlePlates) PlateSwitcherBar(state, vm, plateView, Modifier.weight(1f)) else Box(Modifier.weight(1f))
                        if (slice) app.orcaandroid.ui.prepare.GripSliceButton(state, vm, Modifier.padding(start = 8.dp))
                    }
                }) else null
                val tallest = (total * 0.85f).coerceAtLeast(56.dp)
                Themed(panelRegion) {
                    DragHandle(vertical = false, header = header, paneMargin = PANEL_MARGIN,
                        onFling = { down -> settle(if (down) 56f else tallest.value, height.value) { PanelSize.set(it, state.toolOpen) } },
                    ) { d -> PanelSize.set((height - d).value, state.toolOpen) }
                }
                Surface(Modifier.height(height).fillMaxWidth(), color = sheetColors.surfaceContainerLow, contentColor = sheetColors.onSurface) {
                    Themed(panelRegion) { Box(Modifier.fillMaxSize()) { panel() } }
                }
            }
        }
    }
}

/**
 * A grip between two panes; dragging it reports the move ([vertical] grip: sideways, else up/down). Let go of a quick
 * flick and [onFling] gets its direction (true = down / right); a slow release stays where the finger left it.
 * [paneMargin]: what the pane after it keeps free at that edge.
 */
@Composable
private fun DragHandle(vertical: Boolean, header: (@Composable () -> Unit)? = null, paneMargin: androidx.compose.ui.unit.Dp = 0.dp, onFling: ((Boolean) -> Unit)? = null,
                       onDrag: (androidx.compose.ui.unit.Dp) -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val drag = androidx.compose.foundation.gestures.rememberDraggableState { px -> onDrag(with(density) { px.toDp() }) }
    val speed = remember { FingerSpeed() }
    val stopped: suspend kotlinx.coroutines.CoroutineScope.(Float) -> Unit = {
        val dps = with(density) { speed.release(vertical = !vertical).toDp() }
        if (onFling != null && kotlin.math.abs(dps.value) >= FLING_DP_PER_S) onFling(dps.value > 0)
    }
    // A screen reader can't drag: it gets the two sizes a flick goes to.
    val label = stringResource(R.string.panel_size)
    val sizes = if (onFling == null) Modifier else Modifier.semantics {
        contentDescription = label
        expand { onFling(false); true }
        collapse { onFling(true); true }
    }
    // What takes the finger is wider than the strip that shows: it lies over the margins of the panes beside it.
    val hit = sizes.trackFinger(speed)
        .draggable(drag, if (vertical) Orientation.Horizontal else Orientation.Vertical, onDragStarted = { GripGlide.job?.cancel() }, onDragStopped = stopped)
    // Something nested on the grip (the plate switcher): it rides on top of the grip row and keeps its own touches.
    if (header != null && !vertical) {
        Box(Modifier.zIndex(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)) {
            Box(Modifier.matchParentSize().reach(vertical, before = 0.dp, after = paneMargin).then(hit))
            Column(Modifier.fillMaxWidth()) {
                header()
                Box(Modifier.height(20.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(40.dp, 4.dp).background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)))
                }
            }
        }
        return
    }
    Box(
        (if (vertical) Modifier.zIndex(1f).width(16.dp).fillMaxHeight() else Modifier.zIndex(1f).height(20.dp).fillMaxWidth())
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.matchParentSize().reach(vertical, VIEW_MARGIN, paneMargin).then(hit))
        Box(Modifier.size(if (vertical) 4.dp else 40.dp, if (vertical) 40.dp else 4.dp)
            .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)))
    }
}

/** The margins the 3D view's buttons and the settings panels keep free: a grip takes the finger there too. */
private val VIEW_MARGIN = 8.dp
private val PANEL_MARGIN = 12.dp

/** Larger than its place by [before] (left / top) and [after] (right / bottom), without moving anything. */
private fun Modifier.reach(vertical: Boolean, before: androidx.compose.ui.unit.Dp, after: androidx.compose.ui.unit.Dp) = layout { m, c ->
    val start = before.roundToPx()
    val more = start + after.roundToPx()
    val w = c.maxWidth
    val h = c.maxHeight
    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(if (vertical) w + more else w, if (vertical) h else h + more))
    layout(w, h) { p.place(if (vertical) -start else 0, if (vertical) 0 else -start) }
}

/** Release speed (dp/s) from which a grip flick collapses or expands its pane. */
private const val FLING_DP_PER_S = 800f

/**
 * The finger's speed over a grip, in window pixels. A grip follows the finger, so the speed relative to it (what
 * draggable's onDragStopped reports) stays near 0 and flicks never fired (r281).
 */
private class FingerSpeed {
    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
    var coords: androidx.compose.ui.layout.LayoutCoordinates? = null

    /** Speed at release (px/s) along y ([vertical]) or x; 0 when the finger rested before letting go. */
    fun release(vertical: Boolean): Float = tracker.calculateVelocity().let { if (vertical) it.y else it.x }
}

private fun Modifier.trackFinger(s: FingerSpeed) = onGloballyPositioned { s.coords = it }.pointerInput(s) {
    awaitPointerEventScope {
        while (true) {
            // Initial pass, nothing consumed: the draggable below still gets every event.
            val change = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull() ?: continue
            val coords = s.coords ?: continue
            if (change.pressed && !change.previousPressed) s.tracker.resetTracking()
            // Event positions are local to the layout as it is now: map them to the root before the grip moves again.
            change.historical.forEach { s.tracker.addPosition(it.uptimeMillis, coords.localToRoot(it.position)) }
            s.tracker.addPosition(change.uptimeMillis, coords.localToRoot(change.position))
        }
    }
}

/** Glides a pane size (dp) from [from] to [to] after a flick. */
private fun settle(to: Float, from: Float, set: (Float) -> Unit) {
    GripGlide.job?.cancel()
    val low = minOf(from, to)
    GripGlide.job = GripGlide.scope.launch {
        val me = coroutineContext[kotlinx.coroutines.Job]
        try {
            androidx.compose.animation.core.animate(from, to) { v, _ -> GripGlide.extra = v - low; set(v) }
        } finally {
            if (GripGlide.job === me) GripGlide.extra = 0f
        }
    }
}

private object GripGlide {
    // animate() needs a MonotonicFrameClock: plain MainScope() has none and crashed every fling (r283).
    val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + androidx.compose.ui.platform.AndroidUiDispatcher.Main)
    var job: kotlinx.coroutines.Job? = null
    /** How far (dp) the gliding pane is above its smallest size on this glide; 0 when no glide runs. */
    var extra by mutableFloatStateOf(0f)
}

/**
 * During a grip glide the 3D view keeps the largest size it reaches (the rest hides under the panel), so its GL surface
 * resizes once instead of on every frame: the stretched stale frames made the plate jiggle "jello" (user, r294).
 */
private fun Modifier.steadyThroughGlide() = layout { m, c ->
    val extra = GripGlide.extra.dp.roundToPx()
    val tall = if (extra > 0 && c.hasBoundedHeight) c.maxHeight + extra else -1
    val p = m.measure(if (tall > 0) c.copy(minHeight = tall, maxHeight = tall) else c)
    layout(c.constrainWidth(p.width), c.constrainHeight(p.height)) { p.place(0, 0) }
}

private val PANEL_DEFAULT = 380.dp
private val PANEL_MIN = 300.dp
/** Let go narrower than this and the panel tucks away. */
private val PANEL_SNAP = 200.dp

/** A tool's card is on the 3D view. */
private val UiState.toolOpen get() = chrome.screen == Screen.PREPARE && workspace.tool != Tool.None

/** Height of the portrait panel (dp, 0 = default), kept while the app runs. */
private object PanelSize {
    var height by mutableFloatStateOf(0f)
    /** The height given to it since a tool was opened, 0 = none. */
    var inTool by mutableFloatStateOf(0f)

    /** A height the user drags to stays, also after the tool. */
    fun set(to: Float, tool: Boolean) { height = to; if (tool) inTool = to }
}

/** The OpenSCAD editor's dragged size in dp (0 = default); kept for the session, so leaving Prepare doesn't reset it. */
private object ScadEditorSize {
    var width by mutableFloatStateOf(0f)
    var height by mutableFloatStateOf(0f)
}

/**
 * The settings panel's edge on wide layouts: drag to resize, tap to tuck the panel away or bring it back. [onLeft] takes the
 * D-pad's Left (false: not handled); the default search ends on the 3D view, which shows no focus.
 */
@Composable
private fun PanelEdge(tucked: Boolean, onLeft: () -> Boolean, onClick: () -> Unit, onDrag: (androidx.compose.ui.unit.Dp) -> Unit, onDragEnd: (flick: Boolean?) -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val drag = androidx.compose.foundation.gestures.rememberDraggableState { px -> onDrag(with(density) { px.toDp() }) }
    val label = stringResource(if (tucked) R.string.show_panel else R.string.tuck_panel)
    val speed = remember { FingerSpeed() }
    // On top of the panel, so that it takes the finger on its margin too: Compose widens a narrow button to 48 dp.
    Surface(onClick = onClick, tonalElevation = 2.dp, modifier = Modifier.zIndex(1f).width(if (tucked) 32.dp else 20.dp).fillMaxHeight()
        .onKeyEvent { it.isPlainDown(Key.DirectionLeft) && onLeft() }
        .trackFinger(speed)
        .draggable(drag, Orientation.Horizontal, onDragStopped = {
            val dps = with(density) { speed.release(vertical = false).toDp() }.value
            onDragEnd(if (kotlin.math.abs(dps) >= FLING_DP_PER_S) dps > 0 else null)
        })) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(4.dp, 32.dp).background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)))
            app.orcaandroid.ui.prepare.Tip(label) {
                Icon(if (tucked) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight, label)
            }
            Box(Modifier.size(4.dp, 32.dp).background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun GlobalDialogs(state: UiState, vm: AppViewModel, bar: MessageBar) {
    // The filament question comes up while a project opens: it replaces the busy dialog, which would cover it.
    state.chrome.filamentChoice?.let { FilamentChoiceDialog(it) { mode, remember -> vm.files.answerFilaments(mode, remember) } }
    state.chrome.projectOrImport?.let { name ->
        AlertDialog(
            onDismissRequest = { vm.files.answerOpenAsProject(null) },
            title = { Text(stringResource(R.string.open_or_import_title)) },
            text = {
                val unsaved = if (state.workspace.projectDirty) "\n\n" + stringResource(R.string.open_or_import_unsaved) else ""
                Text(stringResource(R.string.open_or_import_text, name) + unsaved)
            },
            confirmButton = { androidx.compose.material3.TextButton({ vm.files.answerOpenAsProject(true) }) { Text(stringResource(R.string.open_as_project)) } },
            dismissButton = { androidx.compose.material3.TextButton({ vm.files.answerOpenAsProject(false) }) { Text(stringResource(R.string.import_models_only)) } },
        )
    }
    state.chrome.discardConfirm?.let { title ->
        AlertDialog(
            onDismissRequest = { vm.files.answerDiscard(false) },
            title = { Text(stringResource(title)) },
            text = { Text(stringResource(R.string.discard_changes)) },
            confirmButton = { TextButton({ vm.files.answerDiscard(true) }) { Text(stringResource(R.string.discard)) } },
            dismissButton = { TextButton({ vm.files.answerDiscard(false) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    state.chrome.presetImport?.let { name ->
        AlertDialog(
            onDismissRequest = { vm.files.answerPresetImport(false) },
            title = { Text(stringResource(R.string.preset_download_title)) },
            text = { Text(stringResource(R.string.preset_download_text, name)) },
            confirmButton = { TextButton({ vm.files.answerPresetImport(true) }) { Text(stringResource(R.string.import_presets)) } },
            dismissButton = { TextButton({ vm.files.answerPresetImport(false) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (state.chrome.busy != null && state.chrome.phase != Phase.LOADING && state.chrome.filamentChoice == null && state.chrome.projectOrImport == null && state.chrome.presetImport == null && state.chrome.discardConfirm == null) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = { state.chrome.busyCancel?.let { TextButton(onClick = it) { Text(stringResource(R.string.cancel)) } } },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text(state.chrome.busy)
                }
            },
        )
    }
    state.chrome.error?.let { message ->
        AlertDialog(
            onDismissRequest = vm::dismissError,
            title = { Text(stringResource(R.string.error)) },
            // Engine errors are OrcaSlicer's (translatable) messages; show them in the app's language.
            text = {
                Column(if (state.chrome.errorDetails != null) Modifier.verticalFocusScroll() else Modifier.verticalTextScroll(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(engineErrorText(message, vm.translator))
                    state.chrome.errorHint?.let { Text(it) }
                    state.chrome.errorDetails?.let { details ->
                        var open by remember(details) { mutableStateOf(false) }
                        CollapsibleTitle(stringResource(R.string.error_details), open, { open = !open })
                        if (open) Text(details, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::dismissError) { Text(stringResource(R.string.ok)) } },
        )
    }
    state.chrome.aiConfirm?.let { text ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.ai_confirm_title)) },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { vm.answerAi(true) }) { Text(stringResource(R.string.ai_allow)) } },
            dismissButton = { TextButton(onClick = { vm.answerAi(false) }) { Text(stringResource(R.string.ai_deny)) } },
        )
    }
    state.chrome.crashReport?.let { report ->
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = vm::dismissCrashReport,
            title = { Text(stringResource(R.string.crash_title)) },
            text = {
                Column(Modifier.verticalTextScroll(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.crash_text))
                    Text(report, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = {
                val copy = {
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Orca-Android crash", report))
                }
                TextButton(onClick = copy) { Text(stringResource(R.string.copy)) }
                TextButton(onClick = {
                    copy()
                    // No browser: the report stays on the clipboard and the dialog stays open.
                    runCatching {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(app.orcaandroid.CrashReport.issueUrl())))
                    }
                }) { Text(stringResource(R.string.crash_report_github)) }
            },
            dismissButton = { TextButton(onClick = vm::dismissCrashReport) { Text(stringResource(R.string.close)) } },
        )
    }
    LaunchedEffect(state.chrome.message) {
        state.chrome.message?.let {
            val action = state.chrome.messageAction
            // A message with an action is timed below, where the timer can wait while the action has focus.
            val result = bar.host.showSnackbar(it, actionLabel = action?.label,
                duration = if (action != null) SnackbarDuration.Indefinite else SnackbarDuration.Short)
            val back = bar.returnTo.takeIf { bar.focused }
            bar.returnTo = null
            vm.dismissMessage()
            if (result == SnackbarResult.ActionPerformed) action?.run?.invoke()
            back?.requestFocus()
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        SnackbarHost(bar.host, Modifier.padding(bottom = 72.dp)) { data ->
            var focused by remember(data) { mutableStateOf(false) }
            // The one fading out must not share the focus requester with the new one.
            val current = bar.host.currentSnackbarData === data
            if (current) androidx.compose.runtime.SideEffect { bar.focused = focused }
            if (data.visuals.actionLabel != null) {
                val accessibility = androidx.compose.ui.platform.LocalAccessibilityManager.current
                LaunchedEffect(data, focused) {
                    if (focused) return@LaunchedEffect
                    // SnackbarDuration.Long's 10 s, stretched by the system's time-to-act setting.
                    kotlinx.coroutines.delay(accessibility?.calculateRecommendedTimeoutMillis(10_000L, true, true, true) ?: 10_000L)
                    data.dismiss()
                }
            }
            androidx.compose.material3.Snackbar(data, (if (current) Modifier.focusRequester(bar.action) else Modifier)
                .onFocusChanged { focused = it.hasFocus }.focusGroup())
        }
    }
}

@Composable
fun Busy(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text(message, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** "Quit?" with a short note and two equal buttons; Back or a tap outside keeps the app open. */
@Composable
private fun QuitDialog(onQuit: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp, modifier = Modifier.width(320.dp)) {
            Column(Modifier.padding(24.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalFocusScroll().fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.quit_title), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(R.string.quit_text), Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = onDismiss, Modifier.weight(1f)) { Text(stringResource(R.string.no)) }
                    androidx.compose.material3.Button(onClick = onQuit, Modifier.weight(1f)) { Text(stringResource(R.string.yes)) }
                }
            }
        }
    }
}

/** Opened project with other filaments: current (app) circles above, the project's below; keep mine or use the project's. */
@Composable
private fun FilamentChoiceDialog(choice: FilamentChoice, onAnswer: (mode: String, remember: Boolean) -> Unit) {
    var remember by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onDismissRequest = { onAnswer("mine", false) }) {
        androidx.compose.material3.Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp, modifier = Modifier.width(340.dp)) {
            Column(Modifier.padding(24.dp)) {
                // Scrolls above the buttons: a landscape phone or large text has no room for all of it.
                Column(Modifier.weight(1f, fill = false).verticalFocusScroll()) {
                    Text(stringResource(R.string.filament_choice_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.filament_choice_text), Modifier.padding(top = 8.dp, bottom = 16.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    @Composable fun row(label: Int, slots: List<app.orcaandroid.core.FilamentSlot>) {
                        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            slots.take(8).forEach { app.orcaandroid.ui.prepare.ColorDot(it.color, 26) }
                        }
                    }
                    row(R.string.filament_current, choice.current)
                    row(R.string.filament_project, choice.project)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).toggleRow(remember, Role.Checkbox) { remember = it }, verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(remember, null, Modifier.size(TouchTarget.MIN))
                        Text(stringResource(R.string.filament_remember), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val tight = androidx.compose.foundation.layout.PaddingValues(8.dp)
                    androidx.compose.material3.OutlinedButton(onClick = { onAnswer("project", remember) }, Modifier.weight(1f), contentPadding = tight) { Text(stringResource(R.string.filament_use_project)) }
                    androidx.compose.material3.Button(onClick = { onAnswer("mine", remember) }, Modifier.weight(1f), contentPadding = tight) { Text(stringResource(R.string.filament_keep_mine)) }
                }
                // Additive: the project's slots first (its objects use them), then mine that it lacks.
                androidx.compose.material3.OutlinedButton(onClick = { onAnswer("both", remember) }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(R.string.filament_use_both)) }
            }
        }
    }
}
