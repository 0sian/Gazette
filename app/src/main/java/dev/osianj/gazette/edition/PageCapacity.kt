package dev.osianj.gazette.edition

import android.content.res.Configuration
import dev.osianj.gazette.engine.LayoutConfig
import kotlin.math.pow

/**
 * How many layout units fit on one screen. One unit is a band of roughly [UNIT_DP] dp at normal
 * font size, growing with the font scale so larger text gets fewer stories per page rather
 * than truncated ones. Derived from [Configuration] alone so the background worker computes the
 * same value as the UI.
 */
object PageCapacity {
    const val UNIT_DP = 46f
    /** Section header, folio and safe-area insets, which sit outside the unit grid. */
    private const val CHROME_DP = 30 + 26 + 48

    fun units(screenHeightDp: Int, fontScale: Float): Int {
        val usable = (screenHeightDp - CHROME_DP).coerceAtLeast(0)
        val unit = UNIT_DP * fontScale.coerceAtLeast(1f).pow(0.8f)
        return (usable / unit).toInt().coerceIn(MIN_UNITS, MAX_UNITS)
    }

    fun units(configuration: Configuration): Int = units(configuration.screenHeightDp, configuration.fontScale)

    fun layoutConfig(configuration: Configuration) = LayoutConfig(pageUnits = units(configuration))

    /** The engine needs room for masthead + lead + one secondary on the front page. */
    val MIN_UNITS = LayoutConfig().let { it.mastheadUnits + it.leadUnits + it.secondaryUnits + 1 }
    const val MAX_UNITS = 30
}
