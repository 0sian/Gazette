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
        db.editionDao().observeLatestReady().mapLatest { it?.let { e -> container.editionStore.load(e) } },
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

    /**
     * Called whenever the paper comes into view. If there's no edition for today yet (first run,
     * feeds just added, or the overnight job couldn't run), set one now.
     */
    fun onShown() {
        if (generating.value) return
        viewModelScope.launch {
            val today = LocalDate.now().toString()
            val hasToday = db.editionDao().getByDate(today) != null
            val hasFeeds = db.feedDao().getEnabled().isNotEmpty()
            if (!hasToday && hasFeeds) generate()
        }
    }

    fun refresh() {
        if (!generating.value) viewModelScope.launch { generate() }
    }

    private suspend fun generate() {
        if (generating.value) return
        generating.value = true
        try {
            val config = PageCapacity.layoutConfig(getApplication<Application>().resources.configuration)
            val result = container.editionBuilder.generate(Instant.now(), config) { _status.value = it }
            _status.value = null
            when (result) {
                GenerateResult.NothingNew -> flash("Nothing new since the last edition")
                is GenerateResult.Printed -> container.appScope.launch { runCatching { container.reader.prefetch(result.editionId) } }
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
