package dev.osianj.gazette.ui.reader

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.osianj.gazette.TestResources
import dev.osianj.gazette.fetch.FeedFetcher
import dev.osianj.gazette.reader.ReaderContent
import dev.osianj.gazette.reader.ReaderExtractor
import dev.osianj.gazette.reader.ReaderState
import dev.osianj.gazette.reader.ReaderStory
import dev.osianj.gazette.ui.paper.SampleEdition
import dev.osianj.gazette.ui.theme.GazetteMaterialTheme
import dev.osianj.gazette.ui.theme.PaperTheme
import dev.osianj.gazette.ui.theme.PaperThemeProvider
import dev.osianj.gazette.ui.theme.PaperThemes
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ReaderScreenshotTest {

    @get:Rule val compose = createComposeRule()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    private val title = "Harbour bridge reopens after two years of repairs"
    private val extracted = checkNotNull(
        ReaderExtractor(FeedFetcher.defaultClient()).extractFrom("https://towncrier.example/news/bridge", TestResources.text("reader/sibling-blocks.html")),
    )
    private val story = ReaderStory(
        title = title,
        feedTitle = "Town Crier",
        summary = "The harbour bridge reopened to traffic on Monday, two years after cracks were found in its main span.",
        url = "https://towncrier.example/news/bridge",
        byline = extracted.byline,
        publishedAt = SampleEdition.NOW - 3 * 3_600_000L,
        image = SampleEdition.picture(7).asImageBitmap(),
        imageWidth = 800,
        imageHeight = 500,
    )

    private fun shoot(name: String, state: ReaderState, theme: PaperTheme = PaperThemes.Classic) {
        compose.setContent {
            PaperThemeProvider(theme) { GazetteMaterialTheme(theme) { ReaderScreen(state, {}, {}, {}) } }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test fun cleanCopy() = shoot("14_reader", ReaderState.Ready(story, ReaderContent.blocks(extracted.html, title, extracted.byline)))

    @Test fun cleanCopyAtNight() =
        shoot("15_reader_night", ReaderState.Ready(story, ReaderContent.blocks(extracted.html, title, extracted.byline)), PaperThemes.Night)

    @Test fun noCleanCopy() = shoot("16_reader_unavailable", ReaderState.Unavailable(story.copy(image = null, byline = null)))
}
