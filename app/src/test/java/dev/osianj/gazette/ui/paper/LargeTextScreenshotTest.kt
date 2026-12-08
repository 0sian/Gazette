package dev.osianj.gazette.ui.paper

import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.osianj.gazette.edition.PageCapacity
import dev.osianj.gazette.ui.theme.PaperThemeProvider
import dev.osianj.gazette.ui.theme.PaperThemes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The paper at large system font sizes: fewer, bigger stories per page; large print from 150%. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class LargeTextScreenshotTest {

    @get:Rule val compose = createComposeRule()

    private fun shoot(name: String, fontScale: Float, page: Int) {
        val edition = SampleEdition.build(config = PageCapacity.layoutConfig(891, fontScale))
        compose.setContent {
            // Only this composition sees the larger text; the device configuration (shared by
            // every test in the process) is left alone.
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                PaperThemeProvider(PaperThemes.Classic) { Paper(edition, page) }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Composable
    private fun Paper(edition: EditionUi, page: Int) {
        EditionScreen(
            edition = edition,
            now = SampleEdition.NOW,
            onOpenArticle = {},
            menu = PaperMenuActions({}, {}),
            pagerState = rememberPagerState(initialPage = page) { edition.layout.pages.size },
            reduceMotion = true,
        )
    }

    @Test fun frontAt130() = shoot("20_front_text130", 1.3f, 0)

    @Test fun frontAt200() = shoot("21_front_text200", 2.0f, 0)

    @Test fun secondPageAt200() = shoot("22_page2_text200", 2.0f, 1)
}
