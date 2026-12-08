package dev.osianj.gazette.edition

import android.content.res.Configuration
import dev.osianj.gazette.engine.LayoutConfig
import kotlin.math.roundToInt

/**
 * How a screen is divided into layout units. Derived from [Configuration] alone so the
 * background worker computes the same layout as the UI.
 *
 * Up to [LARGE_TEXT_SCALE], one unit is a band of [UNIT_DP] dp grown by the font scale, so
 * larger text gets fewer stories per page rather than truncated ones. From [LARGE_TEXT_SCALE]
 * the page is set in a single column (see PageRows) and the stories themselves take more
 * units: a page then holds two or three stories in big type, like a large-print edition.
 */
object PageCapacity {
    const val UNIT_DP = 46f
    /** At and above this font scale the paper is set as a large-print edition. */
    const val LARGE_TEXT_SCALE = 1.5f
    /** Section header, folio and safe-area insets, which sit outside the unit grid. */
    private const val CHROME_DP = 30 + 26 + 48

    fun layoutConfig(screenHeightDp: Int, fontScale: Float): LayoutConfig {
        val usable = (screenHeightDp - CHROME_DP).coerceAtLeast(0)
        val scale = fontScale.coerceAtLeast(1f)
        if (scale < LARGE_TEXT_SCALE) {
            val base = LayoutConfig()
            return base.copy(pageUnits = fit(usable / (UNIT_DP * scale), base))
        }
        // Units keep their normal size; stories grow with the text instead.
        val grow = scale.coerceAtMost(2f) / LARGE_TEXT_SCALE
        val brief = (2 * grow).roundToInt().coerceAtLeast(2)
        val shape = LayoutConfig(
            pageUnits = 99,
            mastheadUnits = 3,
            leadUnits = (9 * grow).roundToInt(),
            secondaryUnits = brief * 2,
            briefUnits = brief,
        )
        return shape.copy(pageUnits = fit(usable / UNIT_DP, shape))
    }

    fun layoutConfig(configuration: Configuration) = layoutConfig(configuration.screenHeightDp, configuration.fontScale)

    /** Page units for a normal-size screen, for callers that only need the count. */
    fun units(screenHeightDp: Int, fontScale: Float): Int = layoutConfig(screenHeightDp, fontScale).pageUnits

    fun units(configuration: Configuration): Int = layoutConfig(configuration).pageUnits

    /** The front page must still hold the masthead, the lead and one more story. */
    private fun fit(units: Float, shape: LayoutConfig): Int {
        val min = shape.mastheadUnits + shape.leadUnits + shape.secondaryUnits + shape.briefUnits
        return units.toInt().coerceIn(min, maxOf(min, MAX_UNITS))
    }

    const val MAX_UNITS = 30
}
