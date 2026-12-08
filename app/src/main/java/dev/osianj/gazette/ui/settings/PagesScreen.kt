package dev.osianj.gazette.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.osianj.gazette.ui.plural
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The paper's pages in order. Drag to reorder; tap to rank a page's feeds. */
@Composable
fun PagesScreen(vm: SettingsViewModel, onBack: () -> Unit, onOpenPage: (Long) -> Unit) {
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importOpml) }
    val onImport = { importer.launch(arrayOf("text/x-opml", "text/xml", "application/xml", "application/octet-stream", "*/*")) }
    val pages by vm.pages.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    CollectMessages(vm.messages, snackbar)
    var creating by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { SettingsTopBar("Pages and feeds", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            // The content overload, not icon/text: that one hides its label from TalkBack.
            ExtendedFloatingActionButton(onClick = { creating = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Text("New page")
            }
        },
    ) { padding ->
        val list = pages ?: return@Scaffold
        if (list.isEmpty()) {
            EmptyPages(Modifier.padding(padding), onCreate = { creating = true }, onImport = onImport)
            return@Scaffold
        }
        // Local copy so drags move instantly; committed to the database on drop.
        var order by remember(list) { mutableStateOf(list) }
        val listState = rememberLazyListState()
        val reorder = rememberReorderableLazyListState(listState) { from, to ->
            val fromIndex = order.indexOfFirst { it.page.id == from.key }
            val toIndex = order.indexOfFirst { it.page.id == to.key }
            if (fromIndex >= 0 && toIndex >= 0) order = order.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        }
        fun commit() = vm.reorderPages(order.map { it.page.id })
        fun move(from: Int, to: Int) {
            if (to !in order.indices) return
            order = order.toMutableList().apply { add(to, removeAt(from)) }
            commit()
        }

        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 96.dp), modifier = Modifier.padding(padding)) {
            item(key = "intro") {
                Text(
                    "Pages appear in your paper in this order. Drag to rearrange; tap one to rank its feeds.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
            items(order, key = { it.page.id }) { item ->
                val index = order.indexOf(item)
                ReorderableItem(reorder, key = item.page.id) { dragging ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (dragging) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
                            .clickable { onOpenPage(item.page.id) }
                            .semantics {
                                customActions = listOf(
                                    CustomAccessibilityAction("Move up") { move(index, index - 1); true },
                                    CustomAccessibilityAction("Move down") { move(index, index + 1); true },
                                )
                            }
                            .padding(start = 20.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(36.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(item.page.name, style = MaterialTheme.typography.titleMedium)
                            val n = item.feeds.size
                            Text(
                                buildString {
                                    append("$n ${plural(n, "feed")}")
                                    if (item.page.breakingEnabled) append(" · breaking stories on")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = {}, modifier = Modifier.draggableHandle(onDragStopped = { commit() })) {
                            Icon(DragHandleIcon, contentDescription = "Drag to reorder ${item.page.name}")
                        }
                    }
                }
                ThinDivider()
            }
        }
    }

    if (creating) {
        TextEntryDialog(
            title = "New page",
            label = "Name, e.g. Tech or Finance",
            confirmLabel = "Create",
            onConfirm = { name ->
                creating = false
                vm.createPage(name) { onOpenPage(it) }
            },
            onDismiss = { creating = false },
        )
    }
}

@Composable
private fun EmptyPages(modifier: Modifier, onCreate: () -> Unit, onImport: () -> Unit) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Start your paper", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Text(
                "Create a page such as Tech or Finance and add feeds to it, or import the subscriptions you already have.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onImport) { Text("Import OPML") }
                OutlinedButton(onClick = onCreate) { Text("Create a page") }
            }
        }
    }
}
