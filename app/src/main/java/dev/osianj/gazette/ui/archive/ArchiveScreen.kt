package dev.osianj.gazette.ui.archive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.osianj.gazette.data.db.EditionEntity
import dev.osianj.gazette.ui.settings.SettingRow
import dev.osianj.gazette.ui.settings.SettingsTopBar
import dev.osianj.gazette.ui.settings.SettingsViewModel
import dev.osianj.gazette.ui.settings.ThinDivider
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The last seven editions, newest first. Each opens from its offline snapshot. */
@Composable
fun ArchiveScreen(vm: SettingsViewModel, onBack: () -> Unit, onOpen: (EditionEntity) -> Unit) {
    val locale = LocalLocale.current.platformLocale
    val editions by vm.editions.collectAsStateWithLifecycle()
    Scaffold(topBar = { SettingsTopBar("Archive", onBack) }) { padding ->
        val list = editions ?: return@Scaffold
        if (list.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Your editions are kept here for seven days, and you can read them offline.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding)) {
            items(list, key = { it.id }) { edition ->
                Column {
                    SettingRow(
                        title = archiveTitle(edition, locale),
                        subtitle = "No. ${edition.number} · ${edition.storyCount} stories · set at " +
                            Instant.ofEpochMilli(edition.generatedAt).atZone(ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("HH:mm")),
                        onClick = { onOpen(edition) },
                    )
                    ThinDivider()
                }
            }
        }
    }
}

private fun archiveTitle(edition: EditionEntity, locale: Locale): String {
    val date = LocalDate.parse(edition.date)
    val today = LocalDate.now()
    val formatted = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale))
    return when (date) {
        today -> "Today · $formatted"
        today.minusDays(1) -> "Yesterday · $formatted"
        else -> formatted
    }
}
