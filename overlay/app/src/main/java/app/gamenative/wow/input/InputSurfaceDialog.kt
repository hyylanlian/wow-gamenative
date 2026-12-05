package app.gamenative.wow.input

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

private data class SurfaceSnapshot(
    val elements: List<InputSurfaceElement>,
    val actions: Map<String, InputAction>,
    val clicks: Map<String, InputAction>,
    val scale: Float,
    val aspect: Float,
)

private class SurfaceDraft(
    val layout: SavedInputLayout,
    val preset: SavedInputBindings,
    snap: Boolean,
) {
    var elements by mutableStateOf(layout.elements)
    var actions by mutableStateOf(preset.elements)
    var clicks by mutableStateOf(preset.clicks)
    var selected by mutableStateOf<String?>(null)
    var snap by mutableStateOf(snap)
    var adding by mutableStateOf(false)
    var properties by mutableStateOf(false)
    var clickProperties by mutableStateOf(false)
    var history by mutableStateOf<List<SurfaceSnapshot>>(emptyList())
    var canvas by mutableStateOf(IntSize.Zero)
    var layoutScale by mutableFloatStateOf(layout.scale)
    var aspect by mutableFloatStateOf(layout.aspect)
    var shown by mutableStateOf<List<InputSurfaceElement>>(emptyList())
    var toolsExpanded by mutableStateOf(true)

    val element get() = elements.firstOrNull { it.id == selected } ?: shown.firstOrNull { it.id == selected }
    val dirty get() = elements != layout.elements || actions != preset.elements || clicks != preset.clicks ||
        layoutScale != layout.scale || aspect != layout.aspect

    fun checkpoint() { history = (history + SurfaceSnapshot(elements, actions, clicks, layoutScale, aspect)).takeLast(40) }

    fun undo() {
        history.lastOrNull()?.let {
            elements = it.elements; actions = it.actions; clicks = it.clicks; layoutScale = it.scale; aspect = it.aspect
            history = history.dropLast(1)
        }
    }

    fun beginEdit(displayed: List<InputSurfaceElement>, newAspect: Float) {
        checkpoint()
        elements = OnScreenLayout.editorFrame(layout.copy(elements = elements), displayed)
        // Do not rewrite the stored aspect on a mere drag: doing so rescaled the whole layout
        // every time an element was touched in the editor.

    }

    fun update(value: InputSurfaceElement) {
        if (elements.none { it.id == value.id } && shown.any { it.id == value.id }) beginEdit(shown, 0f)
        elements = elements.map { if (it.id == value.id) value else it }
    }

    fun remove(id: String) {
        checkpoint()
        elements = elements.filterNot { it.id == id }
        actions = actions - id
        clicks = clicks - id
        selected = null
    }

    fun add(kind: InputElementKind) {
        if (elements.size >= 64) return
        checkpoint()
        val width = if (kind.control.dimensions == 2) .4f else .2f
        val height = .3f
        val name = kind.name.lowercase().replaceFirstChar { it.uppercase() } + " " + (elements.count { it.kind == kind } + 1)
        val element = InputSurfaceElement(kind.control, (1f - width) / 2, (1f - height) / 2, width, height, newInputId(), kind, name)
        elements = elements + element
        selected = element.id
        adding = false
    }

    fun scaleAll(percent: Int) {
        checkpoint()
        val factor = percent / 100f
        elements = elements.scaled(factor)
        layoutScale = factor
    }

    fun scaleSelected(percent: Int) {
        val id = selected ?: return run { scaleAll(percent) }
        checkpoint()
        val start = elements.firstOrNull { it.id == id } ?: return
        val resized = elements.groupOf(start).resizedAroundCentre(percent / 100f).associateBy { it.id }
        elements = elements.map { resized[it.id] ?: it }
    }

    fun resetPositions(context: android.content.Context) {
        val defaults = InputLibraries.defaultPositions(context, InputLibraries.read(context), layout) ?: return
        checkpoint()
        elements = elements.withPositionsOf(defaults.first)
        layoutScale = 1f
    }
}

@Composable
fun InputSurfaceDialog(
    profile: String,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
    role: InputRole = InputRole.SECONDARY,
    layoutId: String? = null,
    bindingsId: String? = null,
    onDebugExport: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var library by remember { mutableStateOf(InputLibraries.read(context)) }
    var activeLayoutId by remember {
        mutableStateOf(layoutId ?: library.profile(profile).parts.getValue(role).layout ?: library.layouts.first().id)
    }
    var activeBindingsId by remember {
        mutableStateOf(bindingsId ?: library.profile(profile).binding(role))
    }
    val activeLayout = remember(library, activeLayoutId) { library.layouts.firstOrNull { it.id == activeLayoutId } ?: library.layouts.first() }
    val activeBindings = remember(library, activeBindingsId) { library.bindings.firstOrNull { it.id == activeBindingsId } ?: library.bindings.first() }
    val draft = remember(activeLayoutId) { SurfaceDraft(activeLayout, activeBindings, WoWInputPrefs.snap(context)) }
    var discard by remember { mutableStateOf(false) }
    var switchingTo by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }

    fun save() {
        runCatching {
            InputLibraries.update(context) { latest ->
                val l = latest.layouts.first { it.id == activeLayoutId }
                val p = latest.preset(activeBindingsId)
                val framed = if (l.editable)
                    latest.withLayout(OnScreenLayout.withFrame(context, l, draft.elements, draft.aspect, draft.layoutScale))
                else latest
                framed.withPreset(p.copy(
                    elements = draft.actions.filterKeys { id -> draft.elements.any { it.id == id } },
                    clicks = draft.clicks.filterKeys { id -> draft.elements.any { it.id == id && it.hasClick } },
                ))
            }
        }.onSuccess { onChanged(); onDismiss() }.onFailure { failure = it.message ?: "Could not save layout" }
    }

    fun applyPick(id: String) {
        runCatching {
            library = InputLibraries.update(context) { latest ->
                val target = latest.layouts.first { it.id == id }
                if (target.editable) latest.chooseLayout(profile, role, id)
                else latest.usePreset(profile, role, id)
            }
            val part = library.profile(profile).parts.getValue(role)
            activeLayoutId = part.layout ?: library.layouts.first().id
            activeBindingsId = part.bindings
            onChanged()
        }.onFailure { failure = it.message ?: "Could not switch layout" }
    }

    fun pickLayout(id: String) {
        if (id == activeLayoutId) return
        if (draft.dirty) switchingTo = id else applyPick(id)
    }

    Dialog(onDismissRequest = { if (draft.dirty) discard = true else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize()) {
                SurfaceCanvas(draft, Modifier.fillMaxSize())
                BackHandler { if (draft.properties) draft.properties = false else if (draft.dirty) discard = true else onDismiss() }
                when {
                    draft.properties && draft.element != null -> {
                        val element = draft.element!!
                        var properties by remember(element.id) { mutableStateOf(element) }
                        InputActionEditor(
                            control = if (draft.clickProperties) InputControl.A else element.control,
                            current = if (draft.clickProperties) draft.preset.copy(elements = draft.actions, clicks = draft.clicks).clickAction(element)
                                else draft.preset.copy(elements = draft.actions).action(element),
                            title = if (draft.clickProperties) "${element.name} (click)" else element.name,
                            onBack = { draft.properties = false },
                            onSave = { action ->
                                draft.checkpoint()
                                if (draft.clickProperties) draft.clicks = draft.clicks + (element.id to action)
                                else draft.actions = draft.actions + (element.id to action)
                                draft.update(properties.copy(name = properties.name.trim().ifBlank { element.name }))
                                draft.properties = false
                            },
                            element = element,
                            click = draft.clickProperties,
                            detail = "${library.profile(profile).name} · ${roleLabel(role)}",
                            properties = { action -> if (!draft.clickProperties) InputElementProperties(properties, action) { properties = it } },
                        )
                    }
                    else -> EditorPanel(
                        draft = draft,
                        layouts = library.layouts.filter { it.supports(role) },
                        activeLayoutId = activeLayoutId,
                        onPickLayout = ::pickLayout,
                        onDebugExport = onDebugExport,
                        onSave = ::save,
                        onLeave = { if (draft.dirty) discard = true else onDismiss() },
                    )
                }
            }
        }
    }
    if (draft.adding) {
        AlertDialog(
            onDismissRequest = { draft.adding = false },
            title = { Text("Add element") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (kind in InputElementKind.entries) {
                        TextButton(onClick = { draft.add(kind) }, modifier = Modifier.fillMaxWidth()) {
                            Text(kind.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { draft.adding = false }) { Text("Cancel") } },
        )
    }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text("Discard changes?") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } },
        )
    }
    switchingTo?.let { target ->
        AlertDialog(
            onDismissRequest = { switchingTo = null },
            title = { Text("Switch layout?") },
            text = { Text("Unsaved edits will be lost.") },
            confirmButton = { TextButton(onClick = { switchingTo = null; applyPick(target) }) { Text("Switch") } },
            dismissButton = { TextButton(onClick = { switchingTo = null }) { Text("Cancel") } },
        )
    }
    failure?.let {
        AlertDialog(
            onDismissRequest = { failure = null },
            title = { Text("Could not save layout") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { failure = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun SurfaceCanvas(draft: SurfaceDraft, modifier: Modifier) {
    AndroidView(
        factory = { InputSurfaceEditorView(it) },
        modifier = modifier.testTag("input-layout-canvas"),
        update = { view ->
            view.style = draft.layout.style.copy(hidden = emptySet())
            view.sourceLayout = draft.layout.copy(scale = draft.layoutScale)
            view.aspect = draft.aspect
            view.elements = draft.elements
            view.selected = draft.selected
            view.snap = draft.snap
            view.isEnabled = !draft.properties && !draft.adding
            view.onSelect = { if (!draft.properties) draft.selected = it }
            view.onBeginEdit = { shown, _, _ -> draft.beginEdit(shown, 0f) }
            view.onResize = { w, h -> draft.canvas = IntSize(w, h) }
            view.onDisplayed = { draft.shown = it }
            view.onChange = { changed ->
                if (!draft.properties) changed.associateBy { it.id }.let { byId ->
                    draft.elements = draft.elements.map { byId[it.id] ?: it }
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorPanel(
    draft: SurfaceDraft,
    layouts: List<SavedInputLayout>,
    activeLayoutId: String,
    onPickLayout: (String) -> Unit,
    onDebugExport: (() -> Unit)?,
    onSave: () -> Unit,
    onLeave: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        Surface(
            Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().heightIn(max = 380.dp),
            tonalElevation = 8.dp, shadowElevation = 12.dp,
            shape = MaterialTheme.shapes.large,
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (draft.toolsExpanded) "Editor" else "Editor", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { draft.toolsExpanded = !draft.toolsExpanded }) { Text(if (draft.toolsExpanded) "Hide" else "Show") }
                }
                if (draft.toolsExpanded) {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onLeave) { Text("Cancel") }
                            OutlinedButton(onClick = { draft.adding = true }) { Text("Add") }
                            OutlinedButton(enabled = draft.history.isNotEmpty(), onClick = { draft.undo() }) { Text("Undo") }
                            OutlinedButton(enabled = draft.elements.isNotEmpty(), onClick = { draft.resetPositions(context) }) { Text("Reset positions") }
                            OutlinedButton(onClick = onSave) { Text("Save") }
                        }
                        HorizontalDivider()
                        Text("Layout", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (saved in layouts) {
                                FilterChip(
                                    selected = saved.id == activeLayoutId,
                                    onClick = { onPickLayout(saved.id) },
                                    label = { Text(saved.name) },
                                )
                            }
                        }
                        if (onDebugExport != null) {
                            OutlinedButton(onClick = onDebugExport) { Text("Debug: export layout") }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(draft.snap, {
                                draft.snap = it
                                WoWInputPrefs.setSnap(context, it)
                            })
                            Text("Snap to guides")
                        }
                        if (draft.elements.isNotEmpty()) {
                            Text("Size ${(if (draft.element != null) 100f else draft.layoutScale * 100f).roundToInt()}%")
                            Slider(
                                value = if (draft.element != null) 1f else draft.layoutScale.coerceIn(.5f, 2f),
                                onValueChange = { if (draft.element != null) draft.scaleSelected((it * 100).roundToInt()) else draft.scaleAll((it * 100).roundToInt()) },
                                valueRange = if (draft.element != null) .5f..2f else .5f..1.25f,
                            )
                        }
                        draft.element?.let { e ->
                            HorizontalDivider()
                            Text(e.name, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { draft.clickProperties = false; draft.properties = true }) { Text("Properties") }
                                if (e.hasClick) OutlinedButton(onClick = { draft.clickProperties = true; draft.properties = true }) { Text("Click") }
                                OutlinedButton(onClick = { draft.remove(e.id) }) { Text("Remove") }
                            }
                        } ?: Text("Tap an element to select it, drag to move, drag a corner to resize.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FilterChip(false, {}, label = { Text("${draft.elements.size} elements") })
                    }
                }
            }
        }
    }
}
