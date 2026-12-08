package dev.osianj.gazette.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.osianj.gazette.BuildConfig
import dev.osianj.gazette.data.Appearance
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit,
    onPages: () -> Unit,
    onArchive: () -> Unit,
) {
    val pages by vm.pages.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val editionTime by vm.prefs.editionTime.collectAsStateWithLifecycle()
    val appearance by vm.prefs.appearance.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    CollectMessages(vm.messages, snackbar)

    var pickTime by remember { mutableStateOf(false) }
    var pickAppearance by remember { mutableStateOf(false) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importOpml)
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
        uri?.let(vm::exportOpml)
    }

    Scaffold(
        topBar = { SettingsTopBar("Settings", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            }

            SectionTitle("Your paper")
            val pageCount = pages?.size ?: 0
            val feedCount = pages?.sumOf { it.feeds.size } ?: 0
            SettingRow(
                "Pages and feeds",
                if (pageCount == 0) "Add your first feed" else "$pageCount ${plural(pageCount, "page")} · $feedCount ${plural(feedCount, "feed")}",
                onClick = onPages,
            )
            ThinDivider()
            SettingRow("Import subscriptions", "From an OPML file exported by another reader", onClick = {
                importer.launch(arrayOf("text/x-opml", "text/xml", "application/xml", "application/octet-stream", "*/*"))
            })
            ThinDivider()
            SettingRow("Export subscriptions", "Save your pages and feeds as OPML", onClick = {
                exporter.launch("gazette-subscriptions.opml")
            })

            SectionTitle("Edition")
            SettingRow(
                "Delivery time",
                "Your paper is set around ${editionTime.format(TIME)} each morning",
                onClick = { pickTime = true },
            )
            ThinDivider()
            SettingRow("Archive", "The last seven editions, readable offline", onClick = onArchive)

            SectionTitle("Appearance")
            SettingRow("Paper", appearance.label, onClick = { pickAppearance = true })

            SectionTitle("About")
            SettingRow(
                "Gazette ${BuildConfig.VERSION_NAME}",
                "Free software under the GNU GPL v3. No accounts, no tracking: Gazette only talks to the feeds you follow.",
            )
        }
    }

    if (pickTime) EditionTimeDialog(editionTime, onPick = { vm.setEditionTime(it); pickTime = false }, onDismiss = { pickTime = false })
    if (pickAppearance) AppearanceDialog(appearance, onPick = { vm.setAppearance(it); pickAppearance = false }, onDismiss = { pickAppearance = false })
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

val Appearance.label
    get() = when (this) {
        Appearance.SYSTEM -> "Match the system"
        Appearance.DAY -> "Day (cream newsprint)"
        Appearance.NIGHT -> "Night (dark)"
    }

fun plural(n: Int, word: String, plural: String = word + "s") = if (n == 1) word else plural

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditionTimeDialog(initial: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delivery time") },
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text("Set") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AppearanceDialog(current: Appearance, onPick: (Appearance) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paper") },
        text = {
            Column {
                Appearance.entries.forEach { option ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = option == current, role = Role.RadioButton, onClick = { onPick(option) })
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == current, onClick = null)
                        Text(option.label, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
