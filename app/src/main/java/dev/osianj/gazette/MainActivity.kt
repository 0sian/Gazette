package dev.osianj.gazette

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.osianj.gazette.edition.EditionState
import dev.osianj.gazette.edition.EditionViewModel
import dev.osianj.gazette.ui.paper.EditionScreen
import dev.osianj.gazette.ui.paper.PaperMenuActions
import dev.osianj.gazette.ui.paper.PaperMessage
import dev.osianj.gazette.ui.theme.Paper
import dev.osianj.gazette.ui.theme.PaperThemeProvider
import dev.osianj.gazette.ui.theme.PaperThemes

class MainActivity : ComponentActivity() {
    private val editionViewModel: EditionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val theme = if (isSystemInDarkTheme()) PaperThemes.Night else PaperThemes.Classic
            PaperThemeProvider(theme) {
                MaterialTheme(
                    colorScheme = if (theme == PaperThemes.Night) {
                        darkColorScheme(surface = Paper.colors.paper, onSurface = Paper.colors.ink)
                    } else {
                        lightColorScheme(surface = Paper.colors.paper, onSurface = Paper.colors.ink)
                    },
                ) {
                    GazetteRoot(editionViewModel)
                }
            }
        }
    }

    @Composable
    private fun GazetteRoot(vm: EditionViewModel) {
        // Settings and archive screens arrive in milestone (d).
        var screen by rememberSaveable { mutableStateOf("edition") }
        LaunchedEffect(Unit) { vm.start() }
        val state by vm.state.collectAsStateWithLifecycle()
        val status by vm.status.collectAsStateWithLifecycle()
        val menu = PaperMenuActions(
            onRefresh = vm::refresh,
            onArchive = { screen = "archive" },
            onSettings = { screen = "settings" },
        )
        when {
            screen != "edition" -> PaperMessage(
                title = if (screen == "settings") "Settings" else "Archive",
                body = "Coming in the next milestone. Tap to go back.",
                menu = menu.copy(onSettings = { screen = "edition" }, onArchive = { screen = "edition" }),
            )
            else -> when (val s = state) {
                EditionState.Loading -> PaperMessage("Fetching the news…", "", menu, status = status)
                EditionState.NoFeeds -> PaperMessage(
                    "Your paper has no feeds yet",
                    "Add feeds or import an OPML file in Settings, and your first edition will be set straight away.",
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
}
