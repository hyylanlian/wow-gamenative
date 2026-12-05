package app.gamenative.wow.input

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
internal fun InputElementProperties(element: InputSurfaceElement, action: InputAction? = null, onChange: (InputSurfaceElement) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = element.name,
            onValueChange = { onChange(element.copy(name = it.take(80))) },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (element.kind == InputElementKind.BUTTON || element.kind == InputElementKind.TRIGGER) {
            Toggle("Toggle button", "Tap once to hold, tap again to release", element.toggle) { onChange(element.copy(toggle = it)) }
            ShapePicker(element.buttonShape) { onChange(element.copy(buttonShape = it)) }
            IconPicker(element) { onChange(it) }
        }
        if (element.kind == InputElementKind.TRACKPAD) {
            Toggle("Mouse gestures", "Drag to look, tap to click, two-finger scroll", element.mouseGestures) { onChange(element.copy(mouseGestures = it)) }
        }
        if (element.kind == InputElementKind.STICK) {
            Toggle("Floating stick", "The stick centre follows the first touch", element.floating) { onChange(element.copy(floating = it)) }
            Toggle("Hide when idle", "Only draw the stick while it is touched", element.hideWhenIdle) { onChange(element.copy(hideWhenIdle = it)) }
        }
        val showLabel = (element.kind == InputElementKind.BUTTON || element.kind == InputElementKind.TRIGGER) &&
            element.icon == 0 && element.image.isEmpty() ||
            element.kind == InputElementKind.STICK ||
            (element.kind == InputElementKind.STICK || element.kind == InputElementKind.DPAD) && (action as? InputAction.Directions)
                ?.let { listOf(it.up, it.right, it.down, it.left).plus(it.diagonals.orEmpty()).any { code -> code != 0 } } == true
        if (showLabel) Toggle("Show label", null, element.showLabel) { onChange(element.copy(showLabel = it)) }
        Text("Opacity ${(element.opacity * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = element.opacity.coerceIn(.2f, 1f),
            onValueChange = { onChange(element.copy(opacity = it)) },
            valueRange = .2f..1f,
            steps = 15,
        )
    }
}

@Composable
private fun Toggle(title: String, detail: String?, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChecked)
        Column(Modifier.padding(start = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ShapePicker(shape: InputButtonShape, onPick: (InputButtonShape) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("Shape: ${shape.name.lowercase()}") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (value in InputButtonShape.entries) {
                DropdownMenuItem(text = { Text(value.name.lowercase()) }, onClick = { open = false; onPick(value) })
            }
        }
    }
}

@Composable
private fun IconPicker(element: InputSurfaceElement, onChange: (InputSurfaceElement) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            withContext(Dispatchers.IO) { InputButtonImages.import(context.applicationContext, uri) }
                ?.let { onChange(element.copy(icon = 0, image = it)) }
        }
    }
    Column {
        Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(when {
                element.image.isNotEmpty() -> "Symbol: imported image"
                element.icon == 0 -> "Symbol: text"
                else -> "Symbol: ${InputButtonIcons.label(context, element.icon)}"
            })
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Text label") }, onClick = { open = false; onChange(element.copy(icon = 0, image = "")) })
            DropdownMenuItem(text = { Text("Import image…") }, onClick = { open = false; pickImage.launch("image/*") })
            for (code in InputButtonIcons.codes) {
                DropdownMenuItem(
                    text = { Text(InputButtonIcons.label(context, code)) },
                    onClick = { open = false; onChange(element.copy(icon = code, image = "")) },
                )
            }
        }
    }
}
