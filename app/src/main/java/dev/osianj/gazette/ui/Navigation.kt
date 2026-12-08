package dev.osianj.gazette.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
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

    fun encode(): String = when (this) {
        Edition -> "edition"
        Settings -> "settings"
        Pages -> "pages"
        is Page -> "page/$id"
        Archive -> "archive"
        is ArchivedEdition -> "archived/$editionId"
    }

    companion object {
        fun decode(s: String): Route = when {
            s == "settings" -> Settings
            s == "pages" -> Pages
            s == "archive" -> Archive
            s.startsWith("page/") -> Page(s.removePrefix("page/").toLong())
            s.startsWith("archived/") -> ArchivedEdition(s.removePrefix("archived/").toLong())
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

    fun encode() = stack.map { it.encode() }
}

@Composable
fun rememberNavigator(): Navigator = rememberSaveable(
    saver = listSaver(save = { it.encode() }, restore = { saved -> Navigator(saved.map(Route::decode)) }),
) { Navigator(listOf(Route.Edition)) }
