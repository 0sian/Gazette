package dev.osianj.gazette.ui.paper

import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.osianj.gazette.ui.theme.PaperThemeProvider
import dev.osianj.gazette.ui.theme.PaperThemes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pages mid-fold. A class of its own: Robolectric caches variable-font weights for the whole
 * JVM, so drawing through a graphics layer first would change how other screenshots render.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class FoldScreenshotTest {

    @get:Rule val compose = createComposeRule()

    private val edition = SampleEdition.build()

    private fun shoot(name: String, grab: Offset, finger: Offset) {
        compose.setContent {
            PaperThemeProvider(PaperThemes.Classic) {
                EditionScreen(
                    edition = edition,
                    now = SampleEdition.NOW,
                    onOpenArticle = {},
                    menu = PaperMenuActions({}, {}),
                    pagerState = rememberPagerState { edition.layout.pages.size },
                    reduceMotion = false,
                    fold = PageFoldState().apply { show(page = 0, base = 0, grab = grab, finger = finger) },
                )
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    /** The bottom corner pulled up and across: the corner lifts first, the fold runs diagonally. */
    @Test fun foldFromTheCorner() = shoot("05_turning", grab = Offset(1f, 0.93f), finger = Offset(0.28f, 0.6f))

    /** Pulled from halfway down the edge: the page folds straight down its length. */
    @Test fun foldFromTheMiddle() = shoot("09_fold_middle", grab = Offset(1f, 0.5f), finger = Offset(0.1f, 0.5f))
}
