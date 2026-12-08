package dev.osianj.gazette.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.osianj.gazette.GazetteApp
import dev.osianj.gazette.data.db.FeedEntity
import dev.osianj.gazette.data.db.PageEntity
import dev.osianj.gazette.ui.archive.ArchiveScreen
import dev.osianj.gazette.ui.theme.GazetteMaterialTheme
import dev.osianj.gazette.ui.theme.PaperThemeProvider
import dev.osianj.gazette.ui.theme.PaperThemes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = GazetteApp::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsScreensTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var app: GazetteApp
    private lateinit var vm: SettingsViewModel
    private var techId = 0L

    @Before fun seed() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        val db = app.container.database
        techId = db.pageDao().insert(PageEntity(name = "Technology", position = 1, breakingEnabled = true))
        val money = db.pageDao().insert(PageEntity(name = "Money", position = 2))
        db.pageDao().insert(PageEntity(name = "Science", position = 3))
        listOf(
            Triple("The Circuit", "https://circuit.example/feed", null),
            Triple("Byte Weekly", "https://byteweekly.example/rss", null),
            Triple("Open Source Digest", "https://osdigest.example/atom.xml", "HTTP 404"),
            Triple("Silicon Ledger", "https://siliconledger.example/feed", null),
        ).forEachIndexed { i, (title, url, error) ->
            db.feedDao().insert(
                FeedEntity(url = url, title = title, pageId = techId, rank = i + 1, addedAt = 0, lastError = error, articleCap = if (i == 3) 2 else null),
            )
        }
        db.feedDao().insert(FeedEntity(url = "https://market.example/rss", title = "Market Morning", pageId = money, rank = 1, addedAt = 0))
        vm = SettingsViewModel(app)
    }

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        PaperThemeProvider(PaperThemes.Classic) { GazetteMaterialTheme(PaperThemes.Classic, content) }
    }

    private fun waitForText(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    /**
     * Waits for a view-model write to land in Room. compose.waitUntil doesn't pump Robolectric's
     * main looper, so viewModelScope work would never run inside it.
     */
    private fun awaitDb(condition: suspend () -> Boolean) {
        repeat(50) {
            compose.waitForIdle()
            if (runBlocking { condition() }) return
            Thread.sleep(100)
        }
        throw AssertionError("database never reached the expected state")
    }

    @Test fun settingsHome() {
        show { SettingsScreen(vm, {}, {}, {}) }
        waitForText("3 pages")
        compose.onRoot().captureRoboImage("src/test/screenshots/10_settings.png")
    }

    @Test fun pagesList() {
        show { PagesScreen(vm, {}, {}) }
        waitForText("Science")
        compose.onRoot().captureRoboImage("src/test/screenshots/11_pages.png")
    }

    @Test fun pageWithRankedFeeds() {
        show { PageScreen(vm, techId, {}) }
        waitForText("Silicon Ledger")
        compose.onRoot().captureRoboImage("src/test/screenshots/12_page_feeds.png")
    }

    @Test fun emptyArchive() {
        show { ArchiveScreen(vm, {}, {}) }
        waitForText("seven days")
        compose.onRoot().captureRoboImage("src/test/screenshots/13_archive_empty.png")
    }

    @Test fun accessibleMoveDownReranksFeeds() {
        show { PageScreen(vm, techId, {}) }
        waitForText("The Circuit")
        val row = compose.onNode(hasText("The Circuit") and androidx.compose.ui.test.hasClickAction())
        val action = row.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Move down" }
        compose.runOnIdle { action.action() }
        awaitDb { app.container.database.feedDao().getForPage(techId).first().title == "Byte Weekly" }
        val ranked = runBlocking { app.container.database.feedDao().getForPage(techId) }
        assertEquals(listOf("Byte Weekly", "The Circuit", "Open Source Digest", "Silicon Ledger"), ranked.map { it.title })
        assertEquals(listOf(1, 2, 3, 4), ranked.map { it.rank })
    }

    @Test fun breakingToggleIsSaved() {
        show { PageScreen(vm, techId, {}) }
        waitForText("Breaking stories")
        compose.onNodeWithText("Breaking stories").performClick()
        awaitDb { !app.container.database.pageDao().get(techId)!!.breakingEnabled }
    }

    /** TalkBack lands on the merged node: it must carry both the label and the tap action. */
    @Test fun addFeedButtonIsLabelledForScreenReaders() {
        show { PageScreen(vm, techId, {}) }
        waitForText("Add feed")
        compose.onNode(hasText("Add feed") and androidx.compose.ui.test.hasClickAction()).assertExists()
    }

    @Test fun newPageButtonIsLabelledForScreenReaders() {
        show { PagesScreen(vm, {}, {}) }
        waitForText("New page")
        compose.onNode(hasText("New page") and androidx.compose.ui.test.hasClickAction()).assertExists()
    }
}
