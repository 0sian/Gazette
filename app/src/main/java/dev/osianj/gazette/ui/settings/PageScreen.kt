package dev.osianj.gazette.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.osianj.gazette.data.db.FeedEntity
import dev.osianj.gazette.fetch.UrlNormalizer
import dev.osianj.gazette.engine.LayoutConfig
import dev.osianj.gazette.ui.plural
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** One page: its options and its feeds, ranked by drag. Rank decides how much space a feed gets. */
@Composable
fun PageScreen(vm: SettingsViewModel, pageId: Long, onBack: () -> Unit) {
    val pages by vm.pages.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    CollectMessages(vm.messages, snackbar)

    var adding by remember { mutableStateOf(false) }
    var addError by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Long?>(null) }

    val all = pages ?: return
    val entry = all.firstOrNull { it.page.id == pageId }
    if (entry == null) {
        // Deleted from under us.
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val page = entry.page

    Scaffold(
        topBar = {
            SettingsTopBar(page.name, onBack) {
                IconButton(onClick = { renaming = true }) { Icon(Icons.Rounded.Edit, contentDescription = "Rename page") }
                IconButton(onClick = { deleting = true }) { Icon(Icons.Rounded.Delete, contentDescription = "Delete page") }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            // The content overload, not icon/text: that one hides its label from TalkBack.
            ExtendedFloatingActionButton(onClick = { adding = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Text("Add feed")
            }
        },
    ) { padding ->
        var order by remember(entry.feeds) { mutableStateOf(entry.feeds) }
        val listState = rememberLazyListState()
        val reorder = rememberReorderableLazyListState(listState) { from, to ->
            val fromIndex = order.indexOfFirst { it.id == from.key }
            val toIndex = order.indexOfFirst { it.id == to.key }
            if (fromIndex >= 0 && toIndex >= 0) order = order.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        }
        fun commit() = vm.reorderFeeds(pageId, order.map { it.id })
        fun move(from: Int, to: Int) {
            if (to !in order.indices) return
            order = order.toMutableList().apply { add(to, removeAt(from)) }
            commit()
        }

        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 96.dp), modifier = Modifier.padding(padding)) {
            item(key = "options") {
                SettingRow(
                    "Breaking stories",
                    "A story under four hours old that two or more of these feeds are carrying can take the lead",
                    onClick = { vm.setBreaking(pageId, !page.breakingEnabled) },
                ) {
                    Switch(checked = page.breakingEnabled, onCheckedChange = { vm.setBreaking(pageId, it) })
                }
                ThinDivider()
                SectionTitle("Ranking")
                Text(
                    if (order.isEmpty()) {
                        "No feeds on this page yet. Add one with the button below."
                    } else {
                        "Drag to rank. The top feed gets the lead story; the next two get feature slots; the rest share briefs."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                )
            }
            items(order, key = { it.id }) { feed ->
                val index = order.indexOf(feed)
                ReorderableItem(reorder, key = feed.id) { dragging ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (dragging) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
                            .clickable { editing = feed.id }
                            .semantics {
                                customActions = listOf(
                                    CustomAccessibilityAction("Move up") { move(index, index - 1); true },
                                    CustomAccessibilityAction("Move down") { move(index, index + 1); true },
                                )
                            }
                            .padding(start = 20.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(36.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                feed.title.ifBlank { UrlNormalizer.displayHost(feed.url) },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (feed.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                feedSubtitle(feed, index + 1),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (feed.lastError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = {}, modifier = Modifier.draggableHandle(onDragStopped = { commit() })) {
                            Icon(DragHandleIcon, contentDescription = "Drag to rank ${feed.title}")
                        }
                    }
                }
                ThinDivider()
            }
        }
    }

    if (adding) {
        TextEntryDialog(
            title = "Add a feed",
            label = "Feed or website address",
            confirmLabel = "Add",
            url = true,
            busy = busy,
            supporting = "A site's home page works too: Gazette will find its feed.",
            error = addError,
            onConfirm = { url ->
                addError = null
                vm.addFeed(url, pageId, onFailed = { addError = it }) { adding = false }
            },
            onDismiss = {
                adding = false
                addError = null
            },
        )
    }
    if (renaming) {
        TextEntryDialog(
            title = "Rename page",
            label = "Name",
            confirmLabel = "Rename",
            initial = page.name,
            onConfirm = { vm.renamePage(pageId, it); renaming = false },
            onDismiss = { renaming = false },
        )
    }
    if (deleting) {
        DeletePageDialog(
            pageName = page.name,
            feedCount = entry.feeds.size,
            otherPages = all.filter { it.page.id != pageId }.map { it.page.id to it.page.name },
            onDelete = { moveTo ->
                deleting = false
                vm.deletePage(pageId, moveTo)
                onBack()
            },
            onDismiss = { deleting = false },
        )
    }
    editing?.let { id ->
        val feed = entry.feeds.firstOrNull { it.id == id }
        if (feed == null) {
            editing = null
        } else {
            FeedSheet(
                feed = feed,
                pages = all.map { it.page.id to it.page.name },
                vm = vm,
                onDismiss = { editing = null },
            )
        }
    }
}

private fun feedSubtitle(feed: FeedEntity, rank: Int): String = buildString {
    if (feed.lastError != null) {
        append("Couldn't update: ${feed.lastError}")
        return@buildString
    }
    if (!feed.enabled) {
        append("Paused")
        return@buildString
    }
    val tier = when {
        rank == 1 -> "Lead story"
        rank <= LayoutConfig().lastSecondaryRank -> "Feature slots"
        else -> "Briefs"
    }
    append(tier)
    feed.articleCap?.let { append(" · at most $it ${plural(it, "story", "stories")}") }
    append(" · ${UrlNormalizer.displayHost(feed.url)}")
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedSheet(feed: FeedEntity, pages: List<Pair<Long, String>>, vm: SettingsViewModel, onDismiss: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(feed.title.ifBlank { UrlNormalizer.displayHost(feed.url) }, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
            Text(feed.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            feed.lastError?.let {
                Text("Last update failed: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 20.dp))
            }

            SectionTitle("Stories per edition")
            val default = LayoutConfig().defaultFeedCap
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = feed.articleCap == null, onClick = { vm.setCap(feed.id, null) }, label = { Text("Default ($default)") })
                (1..8).forEach { n ->
                    FilterChip(selected = feed.articleCap == n, onClick = { vm.setCap(feed.id, n) }, label = { Text("$n") })
                }
            }
            Text(
                "A cap stops a busy feed crowding out the others.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )

            if (pages.size > 1) {
                SectionTitle("Page")
                pages.forEach { (id, name) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = id == feed.pageId, role = Role.RadioButton, onClick = { vm.moveFeed(feed.id, id) })
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = id == feed.pageId, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(name)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            SettingRow("Include in the paper", if (feed.enabled) "On" else "Paused: kept, but not fetched or printed", onClick = { vm.setEnabled(feed.id, !feed.enabled) }) {
                Switch(checked = feed.enabled, onCheckedChange = { vm.setEnabled(feed.id, it) })
            }
            SettingRow("Rename", onClick = { renaming = true })
            SettingRow("Remove feed", onClick = { confirmRemove = true })
        }
    }
    if (renaming) {
        TextEntryDialog(
            title = "Rename feed",
            label = "Name",
            confirmLabel = "Rename",
            initial = feed.title,
            onConfirm = { vm.renameFeed(feed.id, it); renaming = false },
            onDismiss = { renaming = false },
        )
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove ${feed.title.ifBlank { UrlNormalizer.displayHost(feed.url) }}?") },
            text = { Text("Its stories stay in past editions in the archive.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onDismiss()
                    vm.removeFeed(feed)
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DeletePageDialog(
    pageName: String,
    feedCount: Int,
    otherPages: List<Pair<Long, String>>,
    onDelete: (moveTo: Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    // Default to keeping the feeds if there's anywhere to keep them.
    var target by remember { mutableStateOf(otherPages.firstOrNull()?.first) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $pageName?") },
        text = {
            Column {
                if (feedCount == 0) {
                    Text("This page has no feeds.")
                } else {
                    Text("What should happen to its $feedCount ${plural(feedCount, "feed")}?")
                    Spacer(Modifier.height(8.dp))
                    (otherPages.map { (id, name) -> id to "Move to $name" } + (null to "Delete them too")).forEach { (id, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(selected = target == id, role = Role.RadioButton, onClick = { target = id })
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = target == id, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Text(label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDelete(target) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
