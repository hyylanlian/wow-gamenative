package app.gamenative.wow.input

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun InputQuickSettings(
    desktop: Boolean = false,
    onChanged: (InputRole?) -> Unit = {},
    onEdit: () -> Unit = {},
    track: (String) -> Modifier = { Modifier },
) {
    val context = LocalContext.current
    var library by remember { mutableStateOf(InputLibraries.read(context)) }
    var expanded by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    fun update(role: InputRole?, change: (InputLibrary) -> InputLibrary) {
        runCatching { InputLibraries.update(context, change) }
            .onSuccess { library = it; onChanged(role) }
            .onFailure { failure = it.message ?: "Could not save input settings" }
    }
    val selection = library.selection(desktop)
    val mixed = selection.parts.isNotEmpty()
    val active = library.profile(library.activeId(desktop))
    val profiles = listOf(InputProfiles.AUTO to "Auto (${if (desktop) library.profile(library.desktop).name else library.profile(library.steam).name})") +
        library.profiles.map { it.id to it.name } + if (mixed) listOf("mixed" to "Mixed (${active.name})") else emptyList()
    var profileMenu by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .25f)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.weight(1f).testTagCompat(track, "input-profile-expand")) {
                    Text("Profile: ${profiles.firstOrNull { it.first == if (mixed) "mixed" else selection.profile }?.second ?: selection.profile}")
                }
            }
            if (expanded) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column {
                        OutlinedButton(onClick = { profileMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("Choose profile") }
                        DropdownMenu(expanded = profileMenu, onDismissRequest = { profileMenu = false }) {
                            for ((id, name) in profiles) {
                                DropdownMenuItem(text = { Text(name) }, onClick = {
                                    profileMenu = false
                                    if (id != "mixed") update(null) { it.selectProfile(desktop, id) }
                                })
                            }
                        }
                    }
                    for (role in InputRole.entries) {
                        val options = library.bindings.filter { binding ->
                            if (role == InputRole.PHYSICAL) binding.physical
                            else !binding.physical && library.layouts.any { it.id == binding.layoutId && it.supports(role) }
                        }.map { it.id to it.name }
                        DropdownSetting(
                            label = roleLabel(role),
                            current = library.activePart(desktop, role).bindings,
                            options = options,
                            modifier = track("input-part-${role.name}"),
                        ) { id -> update(role) { it.selectPart(desktop, role, id) } }
                    }
                    if (mixed) OutlinedButton(onClick = { naming = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Save as new profile")
                    }
                    OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text("Input settings") }
                }
            }
        }
    }
    if (naming) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Save combination") },
            text = { OutlinedTextField(name, { name = it.take(80) }, singleLine = true, label = { Text("Name") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    update(null) { it.saveSelection(desktop, name) }
                    naming = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }
    failure?.let { message ->
        AlertDialog(
            onDismissRequest = { failure = null },
            title = { Text("Input settings") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { failure = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun DropdownSetting(label: String, current: String, options: List<Pair<String, String>>, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label: ${options.firstOrNull { it.first == current }?.second ?: current}")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((id, name) in options) DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onPick(id) })
        }
    }
}

@Composable
internal fun roleLabel(role: InputRole): String = when (role) {
    InputRole.PHYSICAL -> "Physical controller"
    InputRole.PRIMARY -> "On-screen"
    InputRole.SECONDARY -> "Panel"
}

private fun Modifier.testTagCompat(track: (String) -> Modifier, tag: String) = track(tag)
