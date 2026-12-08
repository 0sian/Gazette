package dev.osianj.gazette.ui.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.osianj.gazette.GazetteApp
import dev.osianj.gazette.data.AddFeedResult
import dev.osianj.gazette.data.Appearance
import dev.osianj.gazette.data.db.EditionEntity
import dev.osianj.gazette.data.db.FeedEntity
import dev.osianj.gazette.data.db.PageEntity
import dev.osianj.gazette.opml.OpmlException
import dev.osianj.gazette.ui.plural
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

data class PageWithFeeds(val page: PageEntity, val feeds: List<FeedEntity>)

/** Everything behind Settings: pages, feeds and their ranking, OPML, preferences, archive. */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as GazetteApp).container
    private val repo = container.feedRepository
    val prefs = container.prefs

    val pages: StateFlow<List<PageWithFeeds>?> =
        combine(repo.observePages(), repo.observeFeeds()) { pages, feeds ->
            val byPage = feeds.groupBy { it.pageId }
            pages.map { PageWithFeeds(it, byPage[it.id].orEmpty().sortedBy { f -> f.rank }) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val editions: StateFlow<List<EditionEntity>?> = container.database.editionDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** One-off confirmations and errors, shown as snackbars. */
    val messages: SharedFlow<String> = _messages

    private val _busy = MutableStateFlow<String?>(null)
    /** Set while a slow operation (adding a feed, importing) is running. */
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private fun say(message: String) {
        _messages.tryEmit(message)
    }

    // region Pages

    fun createPage(name: String, then: (Long) -> Unit = {}) = viewModelScope.launch {
        val id = repo.createPage(name)
        if (id == null) say("There's already a page called \"${name.trim()}\"") else then(id)
    }

    fun renamePage(pageId: Long, name: String) = viewModelScope.launch {
        if (!repo.renamePage(pageId, name)) say("There's already a page called \"${name.trim()}\"")
    }

    fun setBreaking(pageId: Long, enabled: Boolean) = viewModelScope.launch { repo.setBreakingEnabled(pageId, enabled) }

    fun reorderPages(ids: List<Long>) = viewModelScope.launch { repo.reorderPages(ids) }

    fun deletePage(pageId: Long, moveFeedsTo: Long?) = viewModelScope.launch {
        repo.deletePage(pageId, moveFeedsTo)
        say("Page deleted")
    }

    // endregion

    // region Feeds

    /** [onFailed] gets the reason; by default it's shown as a snackbar. */
    fun addFeed(input: String, pageId: Long, onFailed: (String) -> Unit = ::say, onAdded: () -> Unit) = viewModelScope.launch {
        _busy.value = "Finding the feed…"
        try {
            when (val result = repo.addFeed(input, pageId)) {
                is AddFeedResult.Added -> {
                    say("Added ${result.feed.title}")
                    onAdded()
                }
                is AddFeedResult.AlreadySubscribed -> onFailed("You already follow ${result.feed.title.ifBlank { result.feed.url }}")
                is AddFeedResult.Failed -> onFailed(result.message)
            }
        } finally {
            _busy.value = null
        }
    }

    fun removeFeed(feed: FeedEntity) = viewModelScope.launch {
        repo.removeFeed(feed.id)
        say("Removed ${feed.title.ifBlank { feed.url }}")
    }

    fun renameFeed(feedId: Long, title: String) = viewModelScope.launch { repo.renameFeed(feedId, title) }
    fun setCap(feedId: Long, cap: Int?) = viewModelScope.launch { repo.setArticleCap(feedId, cap) }
    fun setEnabled(feedId: Long, enabled: Boolean) = viewModelScope.launch { repo.setFeedEnabled(feedId, enabled) }
    fun moveFeed(feedId: Long, toPageId: Long) = viewModelScope.launch { repo.moveFeed(feedId, toPageId) }
    fun reorderFeeds(pageId: Long, ids: List<Long>) = viewModelScope.launch { repo.reorderFeeds(pageId, ids) }

    // endregion

    // region OPML

    fun importOpml(uri: Uri) = viewModelScope.launch {
        _busy.value = "Importing…"
        try {
            val summary = withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openInputStream(uri)?.use { repo.importOpml(it) }
            } ?: return@launch say("Couldn't open that file")
            say(
                buildString {
                    append("Imported ${summary.added} ${plural(summary.added, "feed")}")
                    if (summary.pagesCreated > 0) append(" into ${summary.pagesCreated} new ${plural(summary.pagesCreated, "page")}")
                    if (summary.skipped > 0) append(" (${summary.skipped} already followed)")
                },
            )
            if (summary.added > 0) {
                _busy.value = "Fetching new feeds…"
                repo.refreshAll()
            }
        } catch (e: OpmlException) {
            say(e.message ?: "That file isn't valid OPML")
        } finally {
            _busy.value = null
        }
    }

    fun exportOpml(uri: Uri) = viewModelScope.launch {
        val text = repo.exportOpml()
        val ok = withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
        }
        say(if (ok) "Subscriptions exported" else "Couldn't write that file")
    }

    // endregion

    fun setEditionTime(time: LocalTime) {
        prefs.setEditionTime(time)
        container.editionScheduler.schedule(time, reset = true)
    }
    fun setAppearance(appearance: Appearance) = prefs.setAppearance(appearance)
}
