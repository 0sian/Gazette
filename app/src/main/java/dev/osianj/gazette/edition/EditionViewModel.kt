package dev.osianj.gazette.edition

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.osianj.gazette.GazetteApp
import dev.osianj.gazette.ui.paper.EditionUi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

sealed interface EditionState {
    data object Loading : EditionState
    data object NoFeeds : EditionState
    data object NothingNew : EditionState
    data class Ready(val edition: EditionUi) : EditionState
}

/** The paper on screen: always the latest stored edition, built on the spot if today's is missing. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditionViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as GazetteApp).container
    private val db = container.database

    private val generating = MutableStateFlow(false)
    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    val state: StateFlow<EditionState> = combine(
        db.editionDao().observeLatest().mapLatest { it?.let { e -> container.editionStore.load(e) } },
        db.feedDao().observeAll().map { it.isNotEmpty() }.distinctUntilChanged(),
        generating,
    ) { edition, hasFeeds, busy ->
        when {
            edition != null && !edition.layout.isEmpty -> EditionState.Ready(edition)
            !hasFeeds -> EditionState.NoFeeds
            busy -> EditionState.Loading
            else -> EditionState.NothingNew
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, EditionState.Loading)

    /** The newest stored edition's id; null until it has loaded, or when there's none. */
    val latestEditionId: StateFlow<Long?> = db.editionDao().observeLatest().map { it?.id }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The day an edition was last attempted without printing one, so we don't refetch on every visit. */
    private var triedEmptyOn: LocalDate? = null

    /**
     * Called whenever the paper comes into view, including each return to the app. Like a real paper, each day's edition is set
     * once and never changes. One is set here only when today's is missing and the delivery time
     * has passed (the overnight job couldn't run), or on first run, when there's no paper at all.
     */
    fun onShown() {
        if (generating.value) return
        viewModelScope.launch {
            val now = ZonedDateTime.now()
            val today = now.toLocalDate()
            val dao = db.editionDao()
            if (dao.getByDate(today.toString()) != null) return@launch
            if (db.feedDao().getEnabled().isEmpty()) return@launch
            val firstRun = dao.latest() == null
            val delivered = !now.toLocalTime().isBefore(container.prefs.editionTime.value)
            when {
                firstRun -> generate()
                delivered && triedEmptyOn != today -> generate()
            }
        }
    }

    private suspend fun generate() {
        if (generating.value) return
        generating.value = true
        try {
            val config = PageCapacity.layoutConfig(getApplication<Application>().resources.configuration)
            val result = container.editionBuilder.generate(Instant.now(), config) { _status.value = it }
            _status.value = null
            when (result) {
                GenerateResult.NothingNew -> {
                    triedEmptyOn = LocalDate.now()
                    flash("Nothing new since the last edition")
                }
                is GenerateResult.AlreadyPrinted -> Unit
                is GenerateResult.Printed -> container.appScope.launch {
                    // Best effort: a story without a clean copy is fetched when it's opened instead.
                    val _ = runCatching { container.reader.prefetch(result.editionId) }
                }
                GenerateResult.NoFeeds -> Unit
            }
        } catch (e: Exception) {
            flash("Couldn't set the edition. Check your connection.")
        } finally {
            generating.value = false
            if (_status.value?.endsWith("…") == true) _status.value = null
        }
    }

    private fun flash(message: String) {
        _status.value = message
        viewModelScope.launch {
            delay(FLASH_MS)
            if (_status.value == message) _status.value = null
        }
    }

    private companion object {
        const val FLASH_MS = 3_500L
    }
}
