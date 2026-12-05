package app.gamenative.wow.input

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InputActionEditor(
    control: InputControl,
    current: InputAction,
    title: String,
    onBack: () -> Unit,
    onSave: (InputAction) -> Unit,
    element: InputSurfaceElement? = null,
    nativeTargets: Boolean = true,
    detail: String? = null,
    properties: (@Composable ColumnScope.(InputAction) -> Unit)? = null,
    click: Boolean = false,
) {
    var draft by remember(current, title) { mutableStateOf(current) }
    fun valid(action: InputAction): Boolean =
        if (click) action.validForClick() else if (element != null) action.validFor(element) else action.validFor(control)
    val nativeOptions = remember(control, element, nativeTargets, click) {
        (listOf(InputAction.Native()) + if (nativeTargets) InputControl.entries.map { InputAction.Native(it) } else emptyList()).filter { valid(it) }
    }
    var showKeys by remember { mutableStateOf(false) }
    var directionSlot by remember { mutableStateOf(-1) }
    var diagonals by remember(draft) { mutableStateOf((draft as? InputAction.Directions)?.diagonals != null) }
    BackHandler(onBack = onBack)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(draft is InputAction.Native, { draft = nativeOptions.firstOrNull() ?: InputAction.Disabled }, label = { Text("Controller") })
                    FilterChip(draft !is InputAction.Native && draft != InputAction.Disabled, { draft = InputAction.Keys(listOf(28)) }, label = { Text("Local") })
                    FilterChip(draft == InputAction.Disabled, { draft = InputAction.Disabled }, label = { Text("Disabled") })
                }
                when {
                    draft is InputAction.Native -> {
                        Text("Target", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (option in nativeOptions) {
                                val target = option as InputAction.Native
                                FilterChip(draft == option, { draft = option }, label = { Text(target.target?.label ?: "Normal binding") })
                            }
                        }
                    }
                    draft == InputAction.Disabled -> Text("This control does nothing.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> LocalActionEditor(
                        control = control,
                        draft = draft,
                        element = element,
                        click = click,
                        diagonals = diagonals,
                        onDiagonals = { enabled ->
                            diagonals = enabled
                            val d = draft as? InputAction.Directions
                            if (d != null) draft = d.copy(diagonals = if (enabled) d.diagonals ?: listOf(0, 0, 0, 0) else null)
                        },
                        onChange = { draft = it },
                        onPickKeys = { showKeys = true },
                        onPickDirection = { directionSlot = it },
                    )
                }
                properties?.let { it(draft) }
                HorizontalDivider()
                Text("Result: ${actionLabel(draft)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onBack) { Text("Cancel") }
                TextButton(enabled = valid(draft), onClick = { onSave(draft) }) { Text("Save") }
            }
        }
    }
    if (showKeys) {
        KeyPickerDialog(
            initial = (draft as? InputAction.Keys)?.codes.orEmpty(),
            title = "Keys",
            onDismiss = { showKeys = false },
            onConfirm = { codes ->
                if (codes.isNotEmpty()) draft = InputAction.Keys(codes.sortedBy { if (it in PC_MODIFIERS) 0 else 1 })
                showKeys = false
            },
        )
    }
    if (directionSlot >= 0) {
        val action = draft as? InputAction.Directions
        if (action != null) {
            val codes = listOf(action.up, action.right, action.down, action.left) + action.diagonals.orEmpty()
            DirectionKeyDialog(
                title = listOf("Up", "Right", "Down", "Left", "Up-right", "Down-right", "Down-left", "Up-left")
                    .getOrElse(directionSlot) { "Direction" },
                initial = codes.getOrElse(directionSlot) { 0 },
                onDismiss = { directionSlot = -1 },
                onConfirm = { code ->
                    val next = codes.toMutableList().also { it[directionSlot] = code }
                    draft = InputAction.Directions(next[0], next[1], next[2], next[3],
                        if (action.diagonals != null) next.drop(4) else null)
                    directionSlot = -1
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalActionEditor(
    control: InputControl,
    draft: InputAction,
    element: InputSurfaceElement?,
    click: Boolean,
    diagonals: Boolean,
    onDiagonals: (Boolean) -> Unit,
    onChange: (InputAction) -> Unit,
    onPickKeys: () -> Unit,
    onPickDirection: (Int) -> Unit,
) {
    val types = remember(control, click) {
        buildList {
            add("keys" to "Keys")
            add("mouse" to "Mouse click")
            add("command" to "Command")
            if (!click && control.dimensions == 2) {
                add("pointer" to "Mouse look")
                add("scroll" to "Scroll")
                add("directions" to "Direction keys")
            }
        }
    }
    val currentType = when (draft) {
        is InputAction.MouseButton -> "mouse"
        is InputAction.Command -> "command"
        is InputAction.Pointer -> "pointer"
        is InputAction.Scroll -> "scroll"
        is InputAction.Directions -> "directions"
        else -> "keys"
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((id, label) in types) {
            FilterChip(currentType == id, {
                onChange(when (id) {
                    "mouse" -> InputAction.MouseButton(272)
                    "command" -> InputAction.Command(InputCommand.MENU)
                    "pointer" -> InputAction.Pointer()
                    "scroll" -> InputAction.Scroll()
                    "directions" -> InputAction.Directions(103, 106, 108, 105)
                    else -> InputAction.Keys(listOf(28))
                })
            }, label = { Text(label) })
        }
    }
    when (val action = draft) {
        is InputAction.Keys -> OutlinedButton(onClick = onPickKeys, modifier = Modifier.fillMaxWidth()) {
            Text(action.codes.joinToString(" + ") { pcKeyLabel(it) }.ifEmpty { "Pick keys" })
        }
        is InputAction.MouseButton -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((code, label) in listOf(272 to "Left", 273 to "Right", 274 to "Middle")) {
                FilterChip(action.code == code, { onChange(InputAction.MouseButton(code)) }, label = { Text(label) })
            }
        }
        is InputAction.Command -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (command in InputCommand.entries) {
                FilterChip(action.command == command, { onChange(InputAction.Command(command)) }, label = { Text(commandLabel(command)) })
            }
        }
        is InputAction.Pointer -> {
            Text("Speed ${action.speed.roundToInt()}", style = MaterialTheme.typography.bodyMedium)
            Slider(action.speed, { onChange(action.copy(speed = it)) }, valueRange = 100f..3000f)
        }
        is InputAction.Scroll -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(action.horizontal, { onChange(action.copy(horizontal = it)) })
                Text("Horizontal")
            }
            Text("Speed ${action.speed.roundToInt()}", style = MaterialTheme.typography.bodyMedium)
            Slider(action.speed, { onChange(action.copy(speed = it)) }, valueRange = 1f..60f)
        }
        is InputAction.Directions -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(diagonals, { onDiagonals(it) })
                Text("Diagonal keys")
            }
            val codes = listOf(action.up, action.right, action.down, action.left) + action.diagonals.orEmpty()
            val labels = listOf("Up", "Right", "Down", "Left", "Up-right", "Down-right", "Down-left", "Up-left")
            codes.forEachIndexed { index, code ->
                OutlinedButton(onClick = { onPickDirection(index) }, modifier = Modifier.fillMaxWidth()) {
                    Text("${labels[index]}: ${if (code == 0) "Unassigned" else pcKeyLabel(code)}")
                }
            }
        }
        else -> Unit
    }
}
