package dev.osianj.gazette.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable

/** Screens of the app. The paper is the root; everything else sits on top of it. */
sealed interface Route {
    data object Edition : Route
    data object Settings : Route
    data object Pages : Route
    data class Page(val id: Long) : Route
    data object Archive : Route
    data class ArchivedEdition(val editionId: Long) : Route
    data class Reader(val editionId: Long, val articleId: Long) : Route

    fun encode(): String = when (this) {
        Edition -> "edition"
        Settings -> "settings"
        Pages -> "pages"
        is Page -> "page/$id"
        Archive -> "archive"
        is ArchivedEdition -> "archived/$editionId"
        is Reader -> "reader/$editionId/$articleId"
    }

    companion object {
        fun decode(s: String): Route = when {
            s == "settings" -> Settings
            s == "pages" -> Pages
            s == "archive" -> Archive
            s.startsWith("page/") -> Page(s.removePrefix("page/").toLong())
            s.startsWith("archived/") -> ArchivedEdition(s.removePrefix("archived/").toLong())
            s.startsWith("reader/") -> s.removePrefix("reader/").split('/').let { Reader(it[0].toLong(), it[1].toLong()) }
            else -> Edition
        }
    }
}

/** A tiny back stack; survives configuration changes and process death. */
class Navigator(initial: List<Route>) {
    private val stack = mutableStateListOf<Route>().apply { addAll(initial.ifEmpty { listOf(Route.Edition) }) }
    val current: Route get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    fun push(route: Route) {
        stack += route
    }

    fun pop() {
        if (canGoBack) stack.removeAt(stack.lastIndex)
    }

    /** Back to the paper, with everything that was on top of it closed. */
    fun reset() {
        if (stack.size == 1 && current == Route.Edition) return
        stack.clear()
        stack += Route.Edition
    }

    fun encode() = stack.map { it.encode() }

    /** Screens currently on the stack, for keeping their saved state (and dropping the rest). */
    val keys: List<String> get() = encode()
}

/**
 * Like a fresh paper on the doormat: when a new edition has come out since you last looked,
 * coming back to the app opens it, wherever you left off (the archive, the reader, settings).
 * It never moves you while you're using the app. Android restores the last screen even after
 * killing the app overnight, so without this an archived copy of yesterday's paper could greet
 * you looking just like today's.
 */
class NewEditionReturn(seen: Long? = null) {
    /** The newest edition the app has brought you to. */
    var seen: Long? = seen
        private set
    private var pending = false

    /** The app came back to the front. True when it should go back to the paper. */
    fun onResume(latest: Long?): Boolean {
        pending = true
        return onLatest(latest)
    }

    /** The newest edition, as soon as it's known (it may load after the app resumes). */
    fun onLatest(latest: Long?): Boolean {
        if (!pending || latest == null) return false
        pending = false
        val before = seen
        seen = latest
        return before != null && before != latest
    }

    companion object {
        val Saver: Saver<NewEditionReturn, Long> = Saver(
            save = { it.seen ?: NONE },
            restore = { NewEditionReturn(it.takeIf { id -> id != NONE }) },
        )
        private const val NONE = -1L
    }
}

@Composable
fun rememberNavigator(): Navigator = rememberSaveable(
    saver = listSaver(save = { it.encode() }, restore = { saved -> Navigator(saved.map(Route::decode)) }),
) { Navigator(listOf(Route.Edition)) }
