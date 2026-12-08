package dev.osianj.gazette.edition

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.osianj.gazette.GazetteApp
import dev.osianj.gazette.ui.paper.EditionUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant

sealed interface EditionState {
    data object Loading : EditionState
    data object NoFeeds : EditionState
    data object NothingNew : EditionState
    data class Ready(val edition: EditionUi) : EditionState
}

class EditionViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as GazetteApp).container
    private val source = LiveEditionSource(container.database)

    private val _state = MutableStateFlow<EditionState>(EditionState.Loading)
    val state: StateFlow<EditionState> = _state.asStateFlow()

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private var loaded = false

    /** Reloads when the paper comes back into view, e.g. after changing feeds in Settings. */
    fun onShown() {
        if (!loaded) start() else viewModelScope.launch { load() }
    }

    private fun start() {
        loaded = true
        viewModelScope.launch {
            load()
            // Nothing stored yet (first run, or feeds just imported): fetch once.
            if (_state.value == EditionState.NothingNew) refresh()
        }
    }

    fun refresh() {
        if (_status.value != null) return
        viewModelScope.launch {
            _status.value = "Setting today's edition…"
            try {
                container.feedRepository.refreshAll()
                load()
            } finally {
                _status.value = null
            }
        }
    }

    private suspend fun load() {
        val config = PageCapacity.layoutConfig(getApplication<Application>().resources.configuration)
        val edition = source.build(Instant.now(), config)
        _state.value = when {
            edition == null -> EditionState.NoFeeds
            edition.layout.isEmpty -> EditionState.NothingNew
            else -> EditionState.Ready(edition)
        }
    }
}
