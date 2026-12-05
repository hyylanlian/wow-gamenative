package app.gamenative.wow.input

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun InputSettingsDialog(onBack: () -> Unit, onChanged: () -> Unit) {
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            InputSettingsPage(onBack, onChanged, embedded = true)
        }
    }
}

@Composable
fun InputSettingsPage(
    onBack: () -> Unit,
    onChanged: () -> Unit = {},
    embedded: Boolean = false,
    onSurfaceEditing: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    var library by remember { mutableStateOf(InputLibraries.read(context)) }
    var profileId by remember { mutableStateOf(InputProfile.GAME) }
    var role by remember { mutableStateOf(InputRole.PRIMARY) }
    var editingSurface by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<NameRequest?>(null) }
    var confirming by remember { mutableStateOf<(() -> Unit)?>(null) }
    var exporting by remember { mutableStateOf<Pair<String, String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedLayout by remember { mutableStateOf<String?>(null) }
    var editingElement by remember { mutableStateOf<InputSurfaceElement?>(null) }
    var editingControl by remember { mutableStateOf<InputControl?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffectCompat(editingSurface, onSurfaceEditing) { onSurfaceEditing(editingSurface) }
    DisposableEffect(Unit) { onDispose { onSurfaceEditing(false) } }
    fun update(change: (InputLibrary) -> InputLibrary): Boolean =
        runCatching { InputLibraries.update(context, change) }
            .onSuccess { library = it; onChanged() }
            .onFailure { error = it.message ?: "Could not save input settings" }
            .isSuccess

    val profile = library.profile(profileId)
    val preset = library.preset(profile.binding(role))
    val layout = library.layout(profileId, role)
    val currentLayoutValue = layout
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) { readLayoutFile(context, uri) }
            val metrics = inputDisplayMetrics(context)
            val imported = raw?.let {
                InputLayoutFile.import(
                    context, it, layoutFileName(context, uri) ?: "Imported layout",
                    if (role == InputRole.PRIMARY) InputLayoutScreen.MAIN else InputLayoutScreen.SECONDARY,
                    layout?.style ?: InputSurfaceStyle(), metrics.widthPixels, metrics.heightPixels, metrics.density,
                )
            }
            if (imported == null) error = "Could not import this layout file"
            else if (update { it.withLayout(imported.first).withPreset(imported.second).chooseLayout(profileId, role, imported.first.id) }) {
                selectedLayout = imported.first.id
            }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val pending = exporting
        exporting = null
        if (uri != null && pending != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(pending.first.toByteArray()) } != null }.getOrDefault(false)
            }
            if (!ok) error = "Could not export this layout"
        }
    }
    BackHandler(onBack = onBack)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Input", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack) { Text(if (embedded) "Close" else "Back") }
            }
            HorizontalDivider()
            val currentLayout = currentLayoutValue
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Profiles", style = MaterialTheme.typography.titleMedium)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (p in library.profiles) {
                        val detail = when (p.id) {
                            library.steam -> "Default game"
                            library.desktop -> "Default desktop"
                            else -> null
                        }
                        NavigationRow(p.name, detail, Modifier.testTag("input-profile-${p.id}")) { profileId = p.id }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            naming = NameRequest("New profile", "") { name ->
                                val id = newInputId()
                                if (update { it.duplicateProfile(profileId, name, id) }) profileId = id
                            }
                        }) { Text("New profile") }
                        OutlinedButton(onClick = {
                            naming = NameRequest("Rename profile", profile.name) { name ->
                                update { it.withProfile(profile.copy(name = name)) }
                            }
                        }) { Text("Rename") }
                        if (profileId != InputProfile.GAME && profileId != InputProfile.DESKTOP) OutlinedButton(onClick = {
                            confirming = { if (update { it.removeProfile(profileId) }) profileId = InputProfile.GAME }
                        }) { Text("Delete") }
                    }
                }
                HorizontalDivider()
                Text("Controls", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in InputRole.entries) FilterChip(role == r, { role = r }, label = { Text(roleLabel(r)) })
                }
                if (currentLayout != null) {
                    NavigationRow("Layout: ${currentLayout.name}", "${currentLayout.elements.size} elements",
                        Modifier.testTag("input-surface-${role.name.lowercase()}")) {
                        editingSurface = true
                    }
                    if (currentLayout.editable) {
                        Text("Opacity ${currentLayout.style.opacity}%", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = currentLayout.style.opacity / 100f,
                            onValueChange = { value ->
                                update { it.withLayout(currentLayout.copy(style = currentLayout.style.copy(opacity = (value * 100).toInt().coerceIn(1, 100)))) }
                            },
                            valueRange = .01f..1f,
                        )
                        Text("Layout scale ${(currentLayout.scale * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = currentLayout.scale.coerceIn(.5f, 2f),
                            onValueChange = { value -> update { it.withLayout(currentLayout.copy(scale = value)) } },
                            valueRange = .5f..2f,
                        )
                    }
                } else {
                    Text("No layout is assigned to this role.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
                    }, modifier = Modifier.testTag("input-layout-import")) { Text("Import .icp") }
                    val exportingLayout = currentLayout
                    val exportingPreset = library.bindings.firstOrNull { it.id == preset.id && it.layoutId == exportingLayout?.id }
                        ?: library.bindings.firstOrNull { it.layoutId == exportingLayout?.id }
                    OutlinedButton(enabled = exportingLayout != null && exportingPreset != null, onClick = {
                        val l = exportingLayout ?: return@OutlinedButton
                        val p = exportingPreset ?: return@OutlinedButton
                        val metrics = inputDisplayMetrics(context)
                        val text = InputLayoutFile.export(l, p, metrics.widthPixels, metrics.heightPixels)
                        if (text == null) error = "This layout has no keyboard actions to export"
                        else {
                            exporting = text to InputLayoutFile.fileName(l)
                            exporter.launch(InputLayoutFile.fileName(l))
                        }
                    }) { Text("Export .icp") }
                }
                HorizontalDivider()
                Text("Bindings", style = MaterialTheme.typography.titleMedium)
                val elements = currentLayout?.takeIf { it.editable }?.elements
                if (elements.isNullOrEmpty()) {
                    for (control in InputControl.padControls) {
                        NavigationRow(control.label, actionLabel(preset.controls[control] ?: InputAction.Native())) {
                            editingControl = control
                        }
                    }
                } else {
                    for (element in elements) {
                        NavigationRow(element.name, actionLabel(preset.action(element))) {
                            editingElement = element
                        }
                    }
                }
                HorizontalDivider()
                Text("Library", style = MaterialTheme.typography.titleMedium)
                for (saved in library.layouts.filter { it.supports(role) }) {
                    InputLayoutRow(saved, role,
                        if (saved.id == currentLayout?.id) "Current layout" else null,
                        onManage = { selectedLayout = saved.id },
                        onPick = { update { it.chooseLayout(profileId, role, saved.id) } })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        naming = NameRequest("New layout", "") { name ->
                            val created = SavedInputLayout(newInputId(), name,
                                screen = if (role == InputRole.PRIMARY) InputLayoutScreen.MAIN else InputLayoutScreen.SECONDARY)
                            if (update { it.withLayout(created).useLayout(profileId, role, created.id, shared = true) }) editingSurface = true
                        }
                    }) { Text("New layout") }
                    OutlinedButton(onClick = {
                        confirming = {
                            if (update { it.resetProfile(profileId) }) error = null
                        }
                    }) { Text("Reset profile") }
                    OutlinedButton(onClick = {
                        confirming = {
                            InputProfiles.resetAll(context)
                            library = InputLibraries.read(context)
                            onChanged()
                        }
                    }) { Text("Reset all") }
                }
                HorizontalDivider()
                Text("Editor", style = MaterialTheme.typography.titleMedium)
                CheckRow("Low latency touch dispatch", WoWInputPrefs.lowLatency(context)) {
                    WoWInputPrefs.setLowLatency(context, it)
                }
                CheckRow("Snap to guides", WoWInputPrefs.snap(context)) {
                    WoWInputPrefs.setSnap(context, it)
                }
                CheckRow("Adaptive sticks", WoWInputPrefs.adaptiveSticks(context)) {
                    WoWInputPrefs.setAdaptiveSticks(context, it)
                    currentLayout?.let { l -> InputLibraries.setAdaptiveSticks(context, l.id, it) }
                }
            }
        }
    }

    naming?.let { request ->
        NameDialog(request) { naming = null }
    }
    confirming?.let { action ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text("Confirm") },
            text = { Text("This cannot be undone.") },
            confirmButton = { TextButton(onClick = { confirming = null; action() }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text("Cancel") } },
        )
    }
    selectedLayout?.let { id ->
        val saved = library.layouts.firstOrNull { it.id == id }
        if (saved != null) AlertDialog(
            onDismissRequest = { selectedLayout = null },
            title = { Text(saved.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${saved.elements.size} elements")
                    OutlinedButton(onClick = {
                        selectedLayout = null
                        naming = NameRequest("Rename layout", saved.name) { name -> update { it.withLayout(saved.copy(name = name)) } }
                    }) { Text("Rename") }
                    if (saved.editable && library.usersOfLayout(saved.id).isEmpty()) OutlinedButton(onClick = {
                        selectedLayout = null
                        confirming = { update { it.removeLayout(saved.id) } }
                    }) { Text("Delete") }
                }
            },
            confirmButton = { TextButton(onClick = { selectedLayout = null }) { Text("Close") } },
        )
    }
    editingElement?.let { element ->
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            InputActionEditor(
                control = element.control,
                current = preset.action(element),
                title = element.name,
                onBack = { editingElement = null },
                onSave = { action ->
                    update { it.withPreset(preset.copy(elements = preset.elements + (element.id to action))) }
                    editingElement = null
                },
                element = element,
                detail = "${profile.name} · ${roleLabel(role)}",
                properties = { action -> InputElementProperties(element, action) { updated ->
                    update { lib -> currentLayoutValue?.let { l -> lib.withLayout(l.copy(elements = l.elements.map { e -> if (e.id == updated.id) updated else e })) } ?: lib }
                } },
            )
        }
    }
    editingControl?.let { control ->
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            InputActionEditor(
                control = control,
                current = preset.controls[control] ?: InputAction.Native(),
                title = control.label,
                onBack = { editingControl = null },
                onSave = { action ->
                    update { it.withPreset(preset.copy(controls = preset.controls + (control to action))) }
                    editingControl = null
                },
                detail = profile.name,
            )
        }
    }
    error?.let {
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("Input settings") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
    if (editingSurface && layout != null) {
        InputSurfaceDialog(profileId, onDismiss = {
            editingSurface = false
            library = InputLibraries.read(context)
        }, onChanged = {
            library = InputLibraries.read(context); onChanged()
        }, role = role, layoutId = layout.id, bindingsId = preset.id)
    }
}

private class NameRequest(val title: String, val initial: String, val onConfirm: (String) -> Unit)

@Composable
private fun NameDialog(request: NameRequest, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(request.initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(request.title) },
        text = { OutlinedTextField(name, { name = it.take(80) }, singleLine = true, label = { Text("Name") }) },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { request.onConfirm(name.trim()); onDismiss() }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NavigationRow(title: String, detail: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.fillMaxWidth().focusRow(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CheckRow(title: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChecked)
        Text(title, Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun LaunchedEffectCompat(key1: Any?, key2: Any?, block: suspend () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(key1, key2) { block() }
}

@Suppress("DEPRECATION")
private fun inputDisplayMetrics(context: Context) = android.util.DisplayMetrics().also {
    it.setTo(context.resources.displayMetrics)
}

private fun readLayoutFile(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > 1_000_000) return@use null
        }
        out.toString(Charsets.UTF_8.name())
    }
}.getOrNull()

private fun layoutFileName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0)?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotEmpty() } else null
    }
}.getOrNull()
