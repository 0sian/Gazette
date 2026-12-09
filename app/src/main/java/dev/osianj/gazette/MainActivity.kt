package dev.osianj.gazette

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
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
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.osianj.gazette.data.Appearance
import dev.osianj.gazette.edition.EditionState
import dev.osianj.gazette.edition.EditionViewModel
import dev.osianj.gazette.ui.Navigator
import dev.osianj.gazette.ui.NewEditionReturn
import dev.osianj.gazette.ui.Route
import dev.osianj.gazette.ui.archive.ArchiveScreen
import dev.osianj.gazette.ui.paper.ArticleUi
import dev.osianj.gazette.ui.paper.EditionScreen
import dev.osianj.gazette.ui.paper.EditionUi
import dev.osianj.gazette.ui.paper.PaperMenuActions
import dev.osianj.gazette.ui.paper.PaperMessage
import dev.osianj.gazette.reader.ReaderState
import dev.osianj.gazette.ui.reader.ReaderScreen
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
        // Each screen keeps its state (the paper its page, lists their scroll) while it's on the stack.
        val saved = rememberSaveableStateHolder()
        val keys = nav.keys
        val seen = remember { mutableSetOf<String>() }
        LaunchedEffect(keys) {
            (seen - keys.toSet()).forEach(saved::removeState)
            seen.retainAll(keys.toSet())
        }
        // A new edition since you last looked: back to the paper to read it.
        val latest by editionViewModel.latestEditionId.collectAsStateWithLifecycle()
        val comeback = rememberSaveable(saver = NewEditionReturn.Saver) { NewEditionReturn() }
        LifecycleResumeEffect(Unit) {
            if (comeback.onResume(editionViewModel.latestEditionId.value)) nav.reset()
            onPauseOrDispose {}
        }
        LaunchedEffect(latest) {
            if (comeback.onLatest(latest)) nav.reset()
        }
        val route = nav.current
        seen += route.encode()
        saved.SaveableStateProvider(route.encode()) { Screen(route, nav) }
    }

    @Composable
    private fun Screen(route: Route, nav: Navigator) {
        when (route) {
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
            is Route.ArchivedEdition -> ArchivedPaper(route.editionId, nav)
            is Route.Reader -> Reader(route, nav)
        }
    }

    private fun menuFor(nav: Navigator) = PaperMenuActions(
        onArchive = { nav.push(Route.Archive) },
        onSettings = { nav.push(Route.Settings) },
    )

    private fun openArticle(nav: Navigator, edition: EditionUi, article: ArticleUi) {
        if (edition.editionId != 0L) nav.push(Route.Reader(edition.editionId, article.id)) else openInBrowser(article.url)
    }

    private fun openInBrowser(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            // No browser installed: nothing sensible to do.
        }
    }

    // Lint misreads these produceState lambdas under Kotlin 2 (each one assigns value).
    @SuppressLint("ProduceStateDoesNotAssignValue")
    @Composable
    private fun Reader(route: Route.Reader, nav: Navigator) {
        val reader = (application as GazetteApp).container.reader
        val state by produceState<ReaderState>(ReaderState.Loading, route) { value = reader.open(route.editionId, route.articleId) }
        ReaderScreen(
            state = state,
            onBack = nav::pop,
            onOpenOriginal = ::openInBrowser,
            onShare = { story ->
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, story.title)
                    .putExtra(Intent.EXTRA_TEXT, "${story.title}\n${story.url}")
                startActivity(Intent.createChooser(send, null))
            },
        )
    }

    // Lint misreads these produceState lambdas under Kotlin 2 (each one assigns value).
    @SuppressLint("ProduceStateDoesNotAssignValue")
    @Composable
    private fun ArchivedPaper(editionId: Long, nav: Navigator) {
        val store = (application as GazetteApp).container.editionStore
        val edition by produceState<EditionUi?>(null, editionId) { value = store.load(editionId) }
        val loaded = edition
        if (loaded == null) {
            PaperMessage("Opening the archive…", "", menuFor(nav))
        } else {
            EditionScreen(edition = loaded, now = loaded.generatedAt, onOpenArticle = { openArticle(nav, loaded, it) }, menu = menuFor(nav))
        }
    }

    @Composable
    private fun Paper(nav: Navigator) {
        val vm = editionViewModel
        LifecycleResumeEffect(Unit) {
            vm.onShown()
            onPauseOrDispose {}
        }
        val state by vm.state.collectAsStateWithLifecycle()
        val status by vm.status.collectAsStateWithLifecycle()
        val menu = menuFor(nav)
        when (val s = state) {
            EditionState.Loading -> PaperMessage("Setting today's edition", "", menu, status = status)
            EditionState.NoFeeds -> PaperMessage(
                "Your paper has no feeds yet",
                "Add the sites you read, or import the subscriptions you already have, and Gazette will set your first edition.",
                menu,
                status = status,
                action = "Add feeds" to {
                    nav.push(Route.Settings)
                    nav.push(Route.Pages)
                },
            )
            EditionState.NothingNew -> PaperMessage(
                "No news is good news",
                "None of your feeds have published anything new since the last edition.",
                menu,
                status = status,
            )
            // Keyed by edition, so a new paper opens at its front page rather than the old one's page.
            is EditionState.Ready -> key(s.edition.editionId) {
                EditionScreen(
                    edition = s.edition,
                    // Ages are as printed: "3h ago" at the time the paper was set.
                    now = s.edition.generatedAt,
                    onOpenArticle = { openArticle(nav, s.edition, it) },
                    menu = menu,
                    status = status,
                )
            }
        }
    }
}
