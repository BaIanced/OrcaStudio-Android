package app.orcaandroid.ui.scad

import app.orcaandroid.ui.components.sliderNamed
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.AddToPhotos
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orcaandroid.R
import app.orcaandroid.scad.ScadHints
import app.orcaandroid.scad.ScadParam
import app.orcaandroid.scad.ScadSnippets
import app.orcaandroid.ui.AppViewModel
import app.orcaandroid.ui.CreateNamedDocument
import app.orcaandroid.ui.Feature
import app.orcaandroid.ui.ScadEditorState
import app.orcaandroid.ui.components.KeyboardOnOk
import app.orcaandroid.ui.components.NumberField
import app.orcaandroid.ui.components.PickerField
import app.orcaandroid.ui.components.PickerItem
import app.orcaandroid.ui.components.appIsDark
import app.orcaandroid.ui.components.keyboardOpen
import app.orcaandroid.ui.components.rowKeys
import app.orcaandroid.ui.components.verticalFocusScroll
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import app.orcaandroid.ui.prepare.Tip

private val CODE_STYLE = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)
private val LINE_REF = Regex("""line (\d+)""")

/**
 * The OpenSCAD editor panel: code and Customizer tabs, the console and the render actions. It sits
 * beside the 3D view (tablets) or over it (phones, [onHide] shows the plate), which shows the result.
 */
@Composable
fun ScadPanel(s: ScadEditorState, vm: AppViewModel, onHide: (() -> Unit)? = null, embeddedPreview: Boolean = true) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var jump by remember { mutableStateOf<Int?>(null) }
    var previewOpen by rememberSaveable { mutableStateOf(true) }
    var templates by remember { mutableStateOf(false) }
    var addSetting by remember { mutableStateOf(false) }
    // A change for the code editor to apply to its text and cursor (Insert, Add a slider).
    var codeEdit by remember { mutableStateOf<((TextFieldValue) -> TextFieldValue)?>(null) }
    val context = LocalContext.current
    // A design with sliders opens on the Customizer: changing it needs no code.
    var shownLoad by rememberSaveable { mutableIntStateOf(-1) }
    if (shownLoad != s.loadId) {
        shownLoad = s.loadId
        tab = if (s.shapes != null) 0 else if (s.source.contains(Regex("""//\s*\["""))) 1 else 0
    }
    // Shape designs get a Shapes tab first; the code is generated (read only).
    val builder = s.shapes != null
    val level by remember(vm) { vm.state.map { it.chrome.featureLevel }.distinctUntilChanged() }
        .collectAsState(vm.state.value.chrome.featureLevel)
    // A shape design's code and file actions follow the feature level; a code design was opened on purpose and keeps them.
    val codeTools = !builder || level >= Feature.SCAD_CODE.level
    val tabs = scadTabs(builder, code = level >= Feature.SCAD_CODE.level, customizer = level >= Feature.SCAD_CUSTOMIZER.level)
    val current = tabs.getOrElse(tab) { tabs[0] }
    val codeTab = tabs.indexOf("code")
    val save = rememberLauncherForActivityResult(CreateNamedDocument()) { it?.let(vm.scad::save) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm.scad::openUri) }
    // Android adds no extension for an OpenSCAD MIME type, so a shape design ("Shape design") gets one here.
    val saveName = if (s.name.endsWith(".scad", ignoreCase = true)) s.name else s.name + ".scad"
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // The preview gets a share of the panel, so the code / Customizer keep most of a short one.
    val previewHeight = minOf(maxWidth * 0.62f, maxHeight * 0.3f).coerceIn(110.dp, 300.dp)
    // While the keyboard is open the code keeps the room: only the tabs, Insert and the status line stay, and in a very
    // low panel (a phone held sideways) only Insert. Closing the keyboard brings the rest back.
    val typing = current == "code" && !builder && keyboardOpen()
    val low = typing && maxHeight < 300.dp
    Column(
        Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when {
                e.key == Key.F5 || (e.isCtrlPressed && e.key == Key.Enter) -> { vm.scad.preview(); true }
                e.key == Key.F6 -> { vm.scad.render(); true }
                e.isCtrlPressed && e.key == Key.S && codeTools -> { save.launch(saveName); true }
                else -> false
            }
        },
    ) {
        // The buttons are measured first: a notice or a long log takes the code's room, not theirs.
        Column(Modifier.weight(1f).fillMaxWidth()) {
        if (typing) Unit
        else if (codeTools) Header(s, onHide, onOpen = { open.launch(arrayOf("*/*")) }, onSave = { save.launch(saveName) }, onNew = { templates = true })
        else Header(s, onHide)
        if (!typing) s.previous?.let { PreviousNotice(it, onRestore = vm.scad::restorePrevious, onDiscard = vm.scad::discardPrevious) }
        // Without the embedded preview (the design is on the main canvas or the plate) only the auto-render switch stays.
        // Shape designs on the plate have no preview: every edit goes to the object (Build workspace).
        if (!typing && (embeddedPreview || s.shapes == null)) PreviewBar(s, vm, previewOpen, toggle = embeddedPreview) { previewOpen = !previewOpen }
        if (!typing && embeddedPreview && previewOpen) ScadPreviewPane(s, vm, Modifier.fillMaxWidth().height(previewHeight))
        // A single tab (a shape design below Everything) needs no tab row.
        // A new design can move the selection (a restored code design opens on Code): the row is built afresh then, as its
        // indicator was left under the old tab.
        if (tabs.size > 1 && !low) key(s.loadId) { PrimaryTabRow(selectedTabIndex = tabs.indexOf(current)) {
            tabs.forEachIndexed { i, t ->
                Tab(current == t, { tab = i }, text = {
                    app.orcaandroid.ui.TabLabel(when (t) {
                        "shapes" -> stringResource(R.string.shape_tab)
                        "code" -> stringResource(R.string.scad_code)
                        else -> stringResource(R.string.scad_customizer) + if (s.params.isNotEmpty()) " · ${s.params.size}" else ""
                    })
                })
            }
        } }
        val paneName = stringResource(when (current) {
            "shapes" -> R.string.shape_tab
            "code" -> R.string.scad_code
            else -> R.string.scad_customizer
        })
        Column(Modifier.weight(1f).fillMaxWidth().semantics { paneTitle = paneName }) {
            if (current == "shapes") ShapesTab(s, vm)
            else if (current == "code" && builder) {
                GeneratedNotice(onDetach = vm.scad::detachShapes)
                CodeEditor(s, vm, jump, onJumped = { jump = null }, edit = null, onEdited = {}, readOnly = true)
            } else if (current == "code") {
                InsertBar(
                    onInsert = { sn ->
                        codeEdit = { v ->
                            val (t, at) = ScadSnippets.insert(v.text, v.selection.start, v.selection.end, sn)
                            TextFieldValue(t, TextRange(at))
                        }
                    },
                    onAddSetting = { addSetting = true },
                )
                CodeEditor(s, vm, jump, onJumped = { jump = null }, edit = codeEdit, onEdited = { codeEdit = null })
            } else Customizer(s, vm, onAddSetting = { addSetting = true })
        }
        HorizontalDivider()
        // A shape design's log is a failed piece's own code: its line numbers don't point into the code shown.
        val toLine: ((Int) -> Unit)? = if (s.shapes != null) null else { line -> tab = codeTab; jump = line }
        if (!typing) HintCards(remember(s.log) { ScadHints.explain(s.log) }, onLine = toLine)
        if (!low) Console(s, onLine = toLine, lineOnly = typing)
        }
        if (!typing) Actions(s, vm)
    }
    }
    if (templates && codeTools) TemplateGallery(onDismiss = { templates = false }, onPick = { templates = false; vm.scad.loadExample(it) },
        onShapes = { templates = false; vm.scad.newShapes() })
    if (s.paintAsk) androidx.compose.material3.AlertDialog(
        onDismissRequest = { vm.scad.answerPaint(false) },
        title = { Text(stringResource(R.string.scad_paint_lost)) },
        text = { Text(stringResource(R.string.scad_paint_lost_desc)) },
        confirmButton = { TextButton(onClick = { vm.scad.answerPaint(true) }) { Text(stringResource(R.string.scad_update)) } },
        dismissButton = { TextButton(onClick = { vm.scad.answerPaint(false) }) { Text(stringResource(android.R.string.cancel)) } },
    )
    if (addSetting) AddSettingDialog(onDismiss = { addSetting = false }) { label, mm, value, min, max, step ->
        addSetting = false
        // Shape designs regenerate their code: the slider becomes a dimension of the design.
        if (builder) {
            vm.shapes.addDim(label, value, min, max, step)?.let { name ->
                android.widget.Toast.makeText(context, context.getString(R.string.shape_dim_added, name), android.widget.Toast.LENGTH_LONG).show()
            }
            return@AddSettingDialog
        }
        val apply = { text: String -> ScadSnippets.addParameter(text, label, mm, value, min, max, step) }
        // The name it really gets ("width_2" when the code has a width already).
        val name = apply(s.source).third
        if (current == "code" && !builder) codeEdit = { v -> apply(v.text).let { (t, at, _) -> TextFieldValue(t, TextRange(at)) } }
        else vm.scad.edit(apply(s.source).first)
        android.widget.Toast.makeText(context, context.getString(R.string.scad_setting_added, name), android.widget.Toast.LENGTH_LONG).show()
    }
}

/** "Preview" header: live preview switch and show / hide. */
@Composable
private fun PreviewBar(s: ScadEditorState, vm: AppViewModel, open: Boolean, toggle: Boolean = true, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().then(if (toggle) Modifier.clickable(onClick = onToggle) else Modifier).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (toggle) Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            stringResource(if (open) R.string.scad_preview_hide else R.string.scad_preview_show),
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(stringResource(R.string.scad_preview), style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 8.dp).weight(1f))
        Text(stringResource(R.string.scad_auto_render), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Switch(s.autoRender, vm.scad::setAutoRender, Modifier.padding(start = 8.dp).scale(0.8f))
    }
}

/**
 * The panel's tabs. A shape design ([builder]) has Shapes, then Code only when [code] shows and Customizer only when
 * [customizer] shows (its dims are in the Shapes tab). A code design keeps both: it was opened on purpose from a file,
 * and the list is never empty.
 */
internal fun scadTabs(builder: Boolean, code: Boolean, customizer: Boolean): List<String> =
    if (builder) listOfNotNull("shapes", "code".takeIf { code }, "custom".takeIf { customizer }) else listOf("code", "custom")

/** Title row; New / Open / Save show only when their callbacks are given (a shape design below Everything has none). */
@Composable
private fun Header(s: ScadEditorState, onHide: (() -> Unit)?, onOpen: (() -> Unit)? = null, onSave: (() -> Unit)? = null, onNew: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Code, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(if (s.shapes != null) stringResource(R.string.shape_builder) else "OpenSCAD", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onNew != null) Tip(stringResource(R.string.scad_new)) { IconButton(onClick = onNew) { Icon(Icons.Default.Add, stringResource(R.string.scad_new)) } }
        if (onOpen != null) Tip(stringResource(R.string.scad_open)) { IconButton(onClick = onOpen) { Icon(Icons.Default.FolderOpen, stringResource(R.string.scad_open)) } }
        if (onSave != null) Tip(stringResource(R.string.scad_save)) { IconButton(onClick = onSave) { Icon(Icons.Default.Save, stringResource(R.string.scad_save)) } }
        if (onHide != null) Tip(stringResource(R.string.scad_hide_editor)) { IconButton(onClick = onHide) { Icon(Icons.Default.VerticalAlignBottom, stringResource(R.string.scad_hide_editor)) } }
    }
}

/** Another design replaced one with unsaved changes: it is kept, here is the way back. */
@Composable
private fun PreviousNotice(name: String, onRestore: () -> Unit, onDiscard: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    if (asking) app.orcaandroid.ui.components.ConfirmDialog(stringResource(R.string.scad_previous_discard), stringResource(R.string.scad_previous_discard_text, name),
        stringResource(R.string.scad_previous_discard), onDiscard) { asking = false }
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.scad_previous_kept, name), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.weight(1f))
        TextButton(onClick = onRestore) { Text(stringResource(R.string.scad_previous_restore)) }
        TextButton(onClick = { asking = true }) { Text(stringResource(R.string.scad_previous_discard)) }
    }
}

// --- Code ----------------------------------------------------------------------------------------

/** Above generated code: where it comes from, and the way out to plain code. */
@Composable
private fun GeneratedNotice(onDetach: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.shape_generated), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
        TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.shape_edit_as_code)) }
    }
    if (confirm) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.shape_edit_as_code)) },
        text = { Text(stringResource(R.string.shape_edit_as_code_desc)) },
        confirmButton = { TextButton(onClick = { confirm = false; onDetach() }) { Text(stringResource(R.string.shape_edit_as_code)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun CodeEditor(
    s: ScadEditorState, vm: AppViewModel, jump: Int?, onJumped: () -> Unit,
    edit: ((TextFieldValue) -> TextFieldValue)?, onEdited: () -> Unit, readOnly: Boolean = false,
) {
    // Generated code follows the design; typed code only changes on a new load.
    var value by remember(s.loadId, if (readOnly) s.source else null) { mutableStateOf(TextFieldValue(s.source)) }
    val colors = scadColors()
    val highlight = remember(colors) { ScadHighlight(colors) }
    val vScroll = rememberScrollState()
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    // Scrolls to a line: not in the effects below, which end as soon as their request is reported as handled.
    val scope = rememberCoroutineScope()
    val lineHeight = with(LocalDensity.current) { CODE_STYLE.lineHeight.toPx() }
    val lines = remember(value.text) { value.text.count { it == '\n' } + 1 }
    val textColor = MaterialTheme.colorScheme.onSurface

    // The keyboard opening or closing changes the panel's height: keep the cursor's line in it.
    LaunchedEffect(s.loadId) {
        androidx.compose.runtime.snapshotFlow { vScroll.viewportSize }.collectLatest { room ->
            if (readOnly || !focused || room <= 0) return@collectLatest
            val top = value.text.take(value.selection.end).count { it == '\n' } * lineHeight
            if (top < vScroll.value || top + 3 * lineHeight > vScroll.value + room)
                vScroll.scrollTo((top - room / 2).roundToInt().coerceAtLeast(0))
        }
    }

    LaunchedEffect(jump) {
        val line = jump ?: return@LaunchedEffect
        var at = 0
        repeat(line - 1) { at = value.text.indexOf('\n', at).let { i -> if (i < 0) value.text.length else i + 1 } }
        value = value.copy(selection = TextRange(at.coerceAtMost(value.text.length)))
        vScroll.animateScrollTo(((line - 4) * lineHeight).roundToInt().coerceAtLeast(0))
        runCatching { focus.requestFocus() }
        onJumped()
    }

    fun change(next: TextFieldValue) {
        val v = autoIndent(value, next)
        value = v
        vm.scad.edit(v.text)
    }

    LaunchedEffect(edit) {
        val f = edit ?: return@LaunchedEffect
        val v = f(value)
        value = v
        vm.scad.edit(v.text)
        onEdited()
        // Show the inserted lines.
        val line = v.text.take(v.selection.start).count { it == '\n' }
        scope.launch {
            vScroll.animateScrollTo(((line - 6) * lineHeight).roundToInt().coerceAtLeast(0))
            runCatching { focus.requestFocus() }
        }
    }

    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest).verticalScroll(vScroll)) {
        // Line numbers: one Text with the same style, so the rows line up with the code.
        Text(
            (1..lines).joinToString("\n"),
            style = CODE_STYLE.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), textAlign = TextAlign.End),
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 48.dp)
                .width(with(LocalDensity.current) { (lines.toString().length * 8.5f).sp.toDp() }.coerceAtLeast(20.dp)),
        )
        BoxWithConstraints(Modifier.weight(1f)) {
            val room = maxWidth
            // No soft wrap: the horizontally scrolling box gives the field unbounded width. At least the panel's: a tap right of the text is in it.
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                KeyboardOnOk { tv, _ ->
                    BasicTextField(
                        value = value,
                        onValueChange = ::change,
                        readOnly = readOnly,
                        textStyle = CODE_STYLE.copy(color = textColor),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        visualTransformation = highlight,
                        modifier = Modifier.padding(start = 10.dp, end = 24.dp, top = 8.dp, bottom = 48.dp).heightIn(min = 200.dp)
                            .widthIn(min = (room - 34.dp).coerceAtLeast(0.dp))
                            .focusRequester(focus).onFocusChanged { focused = it.isFocused }.then(tv)
                            .onPreviewKeyEvent { e ->
                                // Tab indents (4 spaces) instead of moving the focus; Shift+Tab is left alone.
                                if (e.key == Key.Tab && !e.isShiftPressed && !e.isCtrlPressed) {
                                    if (e.type == KeyEventType.KeyDown) {
                                        val t = value.text.replaceRange(value.selection.min, value.selection.max, "    ")
                                        change(TextFieldValue(t, TextRange(value.selection.min + 4)))
                                    }
                                    true
                                } else false
                            },
                    )
                }
            }
        }
    }
}

/** Enter keeps the line's indentation, one level more after an opening bracket. */
private fun autoIndent(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    if (new.text.length != old.text.length + 1 || !new.selection.collapsed) return new
    val at = new.selection.start - 1
    if (at < 0 || new.text[at] != '\n' || new.text.removeRange(at, at + 1) != old.text) return new
    val lineStart = new.text.lastIndexOf('\n', at - 1) + 1
    val line = new.text.substring(lineStart, at)
    val indent = line.takeWhile { it == ' ' || it == '\t' } + if (line.trimEnd().lastOrNull() in OPENERS) "    " else ""
    if (indent.isEmpty()) return new
    return TextFieldValue(new.text.substring(0, at + 1) + indent + new.text.substring(at + 1), TextRange(at + 1 + indent.length))
}

private val OPENERS = setOf('{', '(', '[')

private data class ScadColors(
    val comment: SpanStyle, val string: SpanStyle, val number: SpanStyle,
    val keyword: SpanStyle, val builtin: SpanStyle, val special: SpanStyle,
)

@Composable
private fun scadColors(): ScadColors = if (appIsDark()) ScadColors(
    comment = SpanStyle(color = Color(0xFF8B95A3), fontStyle = FontStyle.Italic),
    string = SpanStyle(color = Color(0xFF8BD99B)),
    number = SpanStyle(color = Color(0xFFF5B971)),
    keyword = SpanStyle(color = Color(0xFFC4A7FF), fontWeight = FontWeight.SemiBold),
    builtin = SpanStyle(color = Color(0xFF7CC4FF)),
    special = SpanStyle(color = Color(0xFFF48FB1)),
) else ScadColors(
    comment = SpanStyle(color = Color(0xFF6B7280), fontStyle = FontStyle.Italic),
    string = SpanStyle(color = Color(0xFF15803D)),
    number = SpanStyle(color = Color(0xFFB45309)),
    keyword = SpanStyle(color = Color(0xFF7C3AED), fontWeight = FontWeight.SemiBold),
    builtin = SpanStyle(color = Color(0xFF0B6BCB)),
    special = SpanStyle(color = Color(0xFFBE185D)),
)

/** OpenSCAD syntax colours; the text itself is unchanged, so offsets map one to one. */
private class ScadHighlight(private val c: ScadColors) : VisualTransformation {
    private var lastText: AnnotatedString? = null
    private var lastResult: TransformedText? = null

    override fun filter(text: AnnotatedString): TransformedText {
        lastResult?.takeIf { lastText == text }?.let { return it }
        return TransformedText(highlight(text.text), OffsetMapping.Identity).also { lastText = text; lastResult = it }
    }

    private fun highlight(t: String): AnnotatedString = buildAnnotatedString {
        append(t)
        val n = t.length
        var i = 0
        var lastWord = ""
        while (i < n) {
            val ch = t[i]
            when {
                ch == '/' && i + 1 < n && t[i + 1] == '/' -> {
                    val e = t.indexOf('\n', i).let { if (it < 0) n else it }
                    addStyle(c.comment, i, e); i = e
                }
                ch == '/' && i + 1 < n && t[i + 1] == '*' -> {
                    val e = t.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                    addStyle(c.comment, i, e); i = e
                }
                ch == '"' -> {
                    var j = i + 1
                    while (j < n && t[j] != '"' && t[j] != '\n') { if (t[j] == '\\') j++; j++ }
                    val e = minOf(n, j + 1)
                    addStyle(c.string, i, e); i = e
                }
                ch == '<' && (lastWord == "include" || lastWord == "use") -> {
                    val e = t.indexOf('>', i).let { if (it < 0) n else it + 1 }
                    addStyle(c.string, i, e); i = e; lastWord = ""
                }
                ch.isDigit() || (ch == '.' && i + 1 < n && t[i + 1].isDigit()) -> {
                    var j = i + 1
                    while (j < n && (t[j].isDigit() || t[j] == '.' || t[j] == 'e' || t[j] == 'E' ||
                            ((t[j] == '-' || t[j] == '+') && (t[j - 1] == 'e' || t[j - 1] == 'E')))) j++
                    addStyle(c.number, i, j); i = j
                }
                ch.isLetter() || ch == '_' || ch == '$' -> {
                    var j = i + 1
                    while (j < n && (t[j].isLetterOrDigit() || t[j] == '_')) j++
                    val w = t.substring(i, j)
                    when {
                        w in KEYWORDS -> addStyle(c.keyword, i, j)
                        w in BUILTINS -> addStyle(c.builtin, i, j)
                        ch == '$' -> addStyle(c.special, i, j)
                    }
                    lastWord = w; i = j
                }
                else -> { if (!ch.isWhitespace()) lastWord = ""; i++ }
            }
        }
    }

    companion object {
        val KEYWORDS = setOf("module", "function", "if", "else", "for", "let", "each", "include", "use", "true", "false",
            "undef", "assert", "echo", "intersection_for", "assign", "PI")
        val BUILTINS = setOf("cube", "sphere", "cylinder", "polyhedron", "square", "circle", "polygon", "text", "import",
            "surface", "translate", "rotate", "scale", "mirror", "multmatrix", "color", "offset", "hull", "minkowski",
            "union", "difference", "intersection", "linear_extrude", "rotate_extrude", "projection", "render",
            "children", "resize", "roof", "abs", "sign", "sin", "cos", "tan", "asin", "acos", "atan", "atan2", "floor",
            "round", "ceil", "ln", "log", "pow", "sqrt", "exp", "min", "max", "norm", "cross", "len", "concat",
            "lookup", "str", "chr", "ord", "search", "rands", "is_undef", "is_num", "is_bool", "is_string", "is_list",
            "is_function", "version", "version_num", "parent_module")
    }
}

// --- Customizer ----------------------------------------------------------------------------------

@Composable
private fun Customizer(s: ScadEditorState, vm: AppViewModel, onAddSetting: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalFocusScroll().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (s.parseError) Notice(stringResource(R.string.scad_parse_error), error = true)
        if (s.params.isEmpty()) {
            // Shape designs get sliders from the Shapes tab, not from code annotations.
            Notice(stringResource(if (s.shapes != null) R.string.shape_dims_hint else R.string.scad_no_params), error = false)
            TextButton(onClick = onAddSetting) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.scad_add_setting))
            }
            return@Column
        }
        val general = stringResource(R.string.scad_parameters)
        s.params.groupBy { it.group }.forEach { (group, params) ->
            var open by rememberSaveable(group) { mutableStateOf(true) }
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(group.ifEmpty { general }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (open) params.forEach { p ->
                // A shape design's slider goes through the builder, so it is an undo step there (one per slide).
                fun dim(v: Any, sliding: Boolean) = v is Double && s.shapes?.dim(p.name) != null && vm.shapes.slideDim(p.name, v, sliding)
                Param(p, s.value(p), p.name in s.values,
                    onSlide = { if (!dim(it, sliding = true)) vm.scad.setValue(p, it, dragging = true) },
                    onSlideEnd = { if (s.shapes != null) vm.shapes.live(false); vm.scad.endDrag() }) {
                    if (!dim(it, sliding = false)) vm.scad.setValue(p, it)
                }
            }
        }
        Row {
            TextButton(onClick = onAddSetting) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.scad_add_setting))
            }
            if (s.values.isNotEmpty())
                TextButton(onClick = vm.scad::resetValues) {
                    Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.scad_reset_all))
                }
        }
    }
}

@Composable
private fun Notice(text: String, error: Boolean) {
    Surface(color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium) {
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp),
            color = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun Param(p: ScadParam, value: Any, modified: Boolean, onSlide: (Any) -> Unit = {}, onSlideEnd: () -> Unit = {}, onChange: (Any) -> Unit) {
    val label = p.caption.ifEmpty { p.name.replace('_', ' ') }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (p.kind != ScadParam.Kind.BOOLEAN && p.kind != ScadParam.Kind.CHOICE) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
            if (modified) ModifiedDot()
        }
        when (p.kind) {
            ScadParam.Kind.NUMBER -> {
                val v = (value as Double).toFloat()
                val min = p.min; val max = p.max
                if (min != null && max != null && max > min) Row(verticalAlignment = Alignment.CenterVertically) {
                    val step = (p.step ?: 1.0).takeIf { it > 0 } ?: 1.0
                    val count = ((max - min) / step).roundToInt()
                    Slider(
                        value = v.coerceIn(min.toFloat(), max.toFloat()),
                        onValueChange = { f -> onSlide(snap(f.toDouble(), min, max, step)) },
                        onValueChangeFinished = onSlideEnd,
                        valueRange = min.toFloat()..max.toFloat(),
                        steps = if (count in 2..200) count - 1 else 0,
                        // Many steps would draw a solid row of tick dots; show ticks only when they're few.
                        colors = if (count > 20) SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent)
                            else SliderDefaults.colors(),
                        modifier = Modifier.weight(1f).sliderNamed("$label: ${"%.${p.decimals(value)}f".format(v)}"),
                    )
                    Spacer(Modifier.width(12.dp))
                    NumberField(v, { onChange(it.typed().coerceIn(min, max)) }, Modifier.width(96.dp), decimals = p.decimals(value))
                } else NumberField(v, { onChange(it.typed()) }, Modifier.fillMaxWidth(), decimals = p.decimals(value))
            }
            ScadParam.Kind.VECTOR -> {
                @Suppress("UNCHECKED_CAST") val list = value as List<Double>
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.forEachIndexed { i, d ->
                        NumberField(d.toFloat(), { f ->
                            val x = f.typed().let { x -> p.min?.let { x.coerceAtLeast(it) } ?: x }.let { x -> p.max?.let { x.coerceAtMost(it) } ?: x }
                            onChange(list.toMutableList().also { it[i] = x })
                        }, Modifier.weight(1f), label = "${i + 1}", decimals = p.decimals(d))
                    }
                }
            }
            ScadParam.Kind.BOOLEAN -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
                if (modified) ModifiedDot()
                Spacer(Modifier.weight(1f))
                Switch(value as Boolean, { onChange(it) })
            }
            ScadParam.Kind.STRING -> KeyboardOnOk { tv, _ ->
                val typed = remember(p.name) { TypedText(value as String) }
                LaunchedEffect(typed, value, typed.text) { typed.follow(value as String) }
                OutlinedTextField(
                    value = typed.text,
                    onValueChange = { t -> (p.maxLength?.let { t.take(it) } ?: t).let { if (typed.type(it)) onChange(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().then(tv).rowKeys(),
                )
            }
            ScadParam.Kind.CHOICE -> PickerField(
                label = label,
                selected = value.toString(),
                items = p.options.map { (name, v) -> PickerItem(v.toString(), name) },
                onSelect = { id -> p.options.firstOrNull { it.second.toString() == id }?.let { onChange(it.second) } },
                modified = modified,
            )
        }
    }
}

/** A typed number as it was typed: 0.1f is 0.10000000149 as a double, which is neither the default 0.1 nor what the code should get. */
internal fun Float.typed(): Double = toString().toDouble()

/** [v] on the slider's steps from [min]; a range that is no whole number of steps still ends at [max]. */
internal fun snap(v: Double, min: Double, max: Double, step: Double): Double {
    val s = (min + ((v - min) / step).roundToInt() * step).coerceIn(min, max)
    // Round away float noise (0.30000000000000004).
    return java.math.BigDecimal.valueOf(s).setScale(8, java.math.RoundingMode.HALF_UP).toDouble()
}

@Composable
private fun ModifiedDot() {
    Box(Modifier.padding(start = 6.dp).size(6.dp).background(MaterialTheme.colorScheme.tertiary, CircleShape))
}

// --- Console and actions ---------------------------------------------------------------------------

@Composable
private fun Console(s: ScadEditorState, onLine: ((Int) -> Unit)?, lineOnly: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(false) }
    val hasLog = s.log.isNotBlank()
    val errorLog = s.log.lineSequence().any { it.startsWith("ERROR") }
    LaunchedEffect(s.log) { if (errorLog) open = true }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = hasLog && !lineOnly) { open = !open }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            s.rendering || s.previewing -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            s.statusError -> Icon(Icons.Default.ErrorOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
            s.status != null -> Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(
            s.status ?: stringResource(R.string.scad_console),
            style = MaterialTheme.typography.bodySmall,
            color = if (s.statusError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = if (s.rendering || s.previewing || s.status != null) 10.dp else 0.dp),
        )
        if (hasLog && !lineOnly) Icon(if (open) Icons.Default.ExpandMore else Icons.Default.ExpandLess, stringResource(R.string.scad_console),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open && hasLog && !lineOnly) {
        val error = MaterialTheme.colorScheme.error
        val warning = MaterialTheme.colorScheme.tertiary
        Column(
            Modifier.fillMaxWidth().heightIn(max = 160.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .verticalFocusScroll().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            SelectionContainer {
                Column {
                    s.log.trimEnd().lineSequence().forEach { line ->
                        val ref = LINE_REF.find(line)?.groupValues?.get(1)?.toIntOrNull()
                        Text(
                            line,
                            style = CODE_STYLE.copy(fontSize = 12.sp, lineHeight = 17.sp),
                            color = when {
                                line.startsWith("ERROR") -> error
                                line.startsWith("WARNING") -> warning
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            modifier = if (ref != null && onLine != null) Modifier.clickable { onLine(ref) } else Modifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Actions(s: ScadEditorState, vm: AppViewModel) = androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    // Where both don't fit "Add as new" is an icon: it squeezed the main button to an empty blob at large text.
    val narrow = maxWidth < 360.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (s.rendering || s.previewing) {
            OutlinedButton(onClick = vm.scad::stop, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.scad_stop))
            }
        } else {
            Button(onClick = { vm.scad.render() }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(if (s.onPlate != null) R.string.scad_update else R.string.scad_render), maxLines = 1)
            }
            if (s.onPlate != null && narrow) Tip(stringResource(R.string.scad_add_copy)) {
                androidx.compose.material3.OutlinedIconButton(onClick = { vm.scad.render(asNew = true) }, modifier = Modifier.size(48.dp)) {
                    Icon(androidx.compose.material.icons.Icons.Default.AddToPhotos, stringResource(R.string.scad_add_copy))
                }
            } else if (s.onPlate != null) OutlinedButton(onClick = { vm.scad.render(asNew = true) }) {
                Text(stringResource(R.string.scad_add_copy), maxLines = 1)
            }
        }
    }
}

/** Over the plate while the design shows on it: back to the design view (eye toggle). */
@Composable
fun ScadPlateToggle(onPlate: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.FilledTonalIconButton(onClick = onClick, modifier = modifier) {
        Icon(if (onPlate) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            stringResource(if (onPlate) R.string.scad_off_plate else R.string.scad_on_plate))
    }
}

/** Phones: brings the editor back over the 3D view. */
@Composable
fun ScadReopenButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, modifier = modifier) {
        Icon(Icons.Default.Code, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
        Text("OpenSCAD")
    }
}
