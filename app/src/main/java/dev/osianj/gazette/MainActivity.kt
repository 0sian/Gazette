package dev.osianj.gazette

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.osianj.gazette.data.Appearance
import dev.osianj.gazette.edition.EditionState
import dev.osianj.gazette.edition.EditionViewModel
import dev.osianj.gazette.ui.Navigator
import dev.osianj.gazette.ui.Route
import dev.osianj.gazette.ui.archive.ArchiveScreen
import dev.osianj.gazette.ui.paper.EditionScreen
import dev.osianj.gazette.ui.paper.PaperMenuActions
import dev.osianj.gazette.ui.paper.PaperMessage
import dev.osianj.gazette.ui.rememberNavigator
import dev.osianj.gazette.ui.settings.PageScreen
import dev.osianj.gazette.ui.settings.PagesScreen
import dev.osianj.gazette.ui.settings.SettingsScreen
import dev.osianj.gazette.ui.settings.SettingsViewModel
import dev.osianj.gazette.ui.theme.GazetteMaterialTheme
import dev.osianj.gazette.ui.theme.PaperThemeProvider
import dev.osianj.gazette.ui.theme.PaperThemes

class MainActivity : ComponentActivity() {
    private val editionViewModel: EditionViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = (application as GazetteApp).container.prefs
        setContent {
            val appearance by prefs.appearance.collectAsStateWithLifecycle()
            val night = when (appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.DAY -> false
                Appearance.NIGHT -> true
            }
            val theme = if (night) PaperThemes.Night else PaperThemes.Classic
            PaperThemeProvider(theme) {
                GazetteMaterialTheme(theme) {
                    GazetteRoot(rememberNavigator())
                }
            }
        }
    }

    @Composable
    private fun GazetteRoot(nav: Navigator) {
        BackHandler(enabled = nav.canGoBack) { nav.pop() }
        when (val route = nav.current) {
            Route.Edition -> Paper(nav)
            Route.Settings -> SettingsScreen(
                settingsViewModel,
                onBack = nav::pop,
                onPages = { nav.push(Route.Pages) },
                onArchive = { nav.push(Route.Archive) },
            )
            Route.Pages -> PagesScreen(settingsViewModel, onBack = nav::pop, onOpenPage = { nav.push(Route.Page(it)) })
            is Route.Page -> PageScreen(settingsViewModel, route.id, onBack = nav::pop)
            Route.Archive -> ArchiveScreen(settingsViewModel, onBack = nav::pop, onOpen = { nav.push(Route.ArchivedEdition(it.id)) })
            // Archived editions are opened from their snapshots, which arrive with background generation (e).
            is Route.ArchivedEdition -> PaperMessage("Archived edition", "Not available yet.", menuFor(nav))
        }
    }

    private fun menuFor(nav: Navigator) = PaperMenuActions(
        onRefresh = editionViewModel::refresh,
        onArchive = { nav.push(Route.Archive) },
        onSettings = { nav.push(Route.Settings) },
    )

    @Composable
    private fun Paper(nav: Navigator) {
        val vm = editionViewModel
        LaunchedEffect(Unit) { vm.onShown() }
        val state by vm.state.collectAsStateWithLifecycle()
        val status by vm.status.collectAsStateWithLifecycle()
        val menu = menuFor(nav)
        when (val s = state) {
            EditionState.Loading -> PaperMessage("Fetching the news…", "", menu, status = status)
            EditionState.NoFeeds -> PaperMessage(
                "Your paper has no feeds yet",
                "Tap the page, open the menu and choose Settings to add feeds or import an OPML file.",
                menu,
                status = status,
            )
            EditionState.NothingNew -> PaperMessage(
                "No news is good news",
                "None of your feeds have published anything new since the last edition.",
                menu,
                status = status,
            )
            is EditionState.Ready -> EditionScreen(
                edition = s.edition,
                now = System.currentTimeMillis(),
                onOpenArticle = { article ->
                    // The in-app reader arrives in milestone (f).
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(article.url)))
                },
                menu = menu,
                status = status,
            )
        }
    }
}
