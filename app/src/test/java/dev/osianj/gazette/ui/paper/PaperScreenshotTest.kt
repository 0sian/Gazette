package dev.osianj.gazette.ui.paper

import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.osianj.gazette.ui.theme.PaperTheme
import dev.osianj.gazette.ui.theme.PaperThemeProvider
import dev.osianj.gazette.ui.theme.PaperThemes
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the paper on the JVM. `./gradlew recordRoborazziDebug` writes the reference images
 * to app/src/test/screenshots; `verifyRoborazziDebug` fails if a change alters them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class PaperScreenshotTest {

    @get:Rule val compose = createComposeRule()

    private val edition = SampleEdition.build()
    private val noMenu = PaperMenuActions({}, {}, {})

    private fun shoot(name: String, theme: PaperTheme = PaperThemes.Classic, content: @Composable () -> Unit) {
        compose.setContent { PaperThemeProvider(theme, content) }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Composable
    private fun Paper(page: Int, offset: Float = 0f, menu: Boolean = false, status: String? = null) {
        EditionScreen(
            edition = edition,
            now = SampleEdition.NOW,
            onOpenArticle = {},
            menu = noMenu,
            pagerState = rememberPagerState(initialPage = page, initialPageOffsetFraction = offset) { edition.layout.pages.size },
            reduceMotion = false,
            initialMenuVisible = menu,
            status = status,
        )
    }

    @Test fun sampleEditionHasSeveralPages() {
        assertTrue(edition.layout.pages.size >= 4)
    }

    @Test fun frontPage() = shoot("01_front") { Paper(0) }

    @Test fun secondPage() = shoot("02_page2") { Paper(1) }

    @Test fun thirdPage() = shoot("03_page3") { Paper(2) }

    @Test fun endPage() = shoot("04_end") { Paper(edition.layout.pages.lastIndex) }

    @Test fun midPageTurn() = shoot("05_turning") { Paper(0, offset = 0.35f) }

    @Test fun menuRevealed() = shoot("06_menu") { Paper(0, menu = true, status = "Setting today's edition…") }

    @Test fun nightTheme() = shoot("07_night", PaperThemes.Night) { Paper(0) }

    @Test fun emptyState() = shoot("08_no_feeds") {
        PaperMessage(
            "Your paper has no feeds yet",
            "Add feeds or import an OPML file in Settings, and your first edition will be set straight away.",
            noMenu,
        )
    }
}
