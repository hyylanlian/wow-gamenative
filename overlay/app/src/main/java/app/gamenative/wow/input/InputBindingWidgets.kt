package app.gamenative.wow.input

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
internal fun actionLabel(action: InputAction): String = when (action) {
    is InputAction.Native -> action.target?.let { "Controller: ${it.label}" } ?: "Controller"
    InputAction.Disabled -> "Disabled"
    is InputAction.Keys -> action.codes.joinToString(" + ") { pcKeyLabel(it) }
    is InputAction.MouseButton -> when (action.code) {
        272 -> "Left click"
        273 -> "Right click"
        else -> "Middle click"
    }
    is InputAction.Command -> commandLabel(action.command)
    is InputAction.Directions -> listOf(action.up, action.right, action.down, action.left).joinToString(" / ") { pcKeyLabel(it) }
    is InputAction.Pointer -> "Mouse look"
    is InputAction.Scroll -> if (action.horizontal) "Scroll horizontal" else "Scroll vertical"
}

@Composable
internal fun commandLabel(command: InputCommand): String = when (command) {
    InputCommand.MENU -> "Menu"
    InputCommand.KEYBOARD -> "Keyboard"
    InputCommand.QUICK_ACCESS -> "Quick access"
}

/** Multi-select evdev key picker used by the action and direction editors. */
@Composable
internal fun KeyPickerDialog(
    initial: List<Int>,
    title: String = "Keys",
    limit: Int = 8,
    allowEmpty: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (List<Int>) -> Unit,
) {
    val selected = remember { mutableStateListOf<Int>().apply { addAll(initial.distinct()) } }
    Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(shape = MaterialTheme.shapes.large, tonalElevation = 6.dp) {
            Column(Modifier.padding(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(selected.joinToString(" + ") { pcKeyLabel(it) }.ifEmpty { "No key selected" },
                    Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
                LazyColumn(Modifier.heightIn(max = 420.dp).fillMaxWidth()) {
                    items(PC_KEY_CHOICES, key = { it }) { code ->
                        Row(
                            Modifier.fillMaxWidth().testTag("key-$code")
                                .clickable {
                                    if (code in selected) selected.remove(code)
                                    else if (selected.size < limit) selected.add(code)
                                }.padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(code in selected, null)
                            Text(pcKeyLabel(code), Modifier.padding(start = 8.dp))
                        }
                    }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(enabled = allowEmpty || selected.isNotEmpty(), onClick = { onConfirm(selected.toList()) }) { Text("OK") }
                }
            }
        }
    }
}

/** Single-key picker for direction slots; 0 means "unassigned". */
@Composable
internal fun DirectionKeyDialog(
    title: String,
    initial: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var picked by remember { mutableIntStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(shape = MaterialTheme.shapes.large, tonalElevation = 6.dp) {
            Column(Modifier.padding(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                LazyColumn(Modifier.heightIn(max = 420.dp).fillMaxWidth()) {
                    items(listOf(0) + PC_KEY_CHOICES, key = { it }) { code ->
                        Row(
                            Modifier.fillMaxWidth().clickable { picked = code }.padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(if (code == 0) "Unassigned" else pcKeyLabel(code))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = { onConfirm(picked) }) { Text("OK") }
                }
            }
        }
    }
}
