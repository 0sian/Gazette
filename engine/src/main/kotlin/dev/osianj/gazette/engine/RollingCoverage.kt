package dev.osianj.gazette.engine

/**
 * Recognises rolling coverage (live blogs, "as it happened", daily "news and traffic updates"
 * pages) by its title. Such pages are updated all day, so their summary rarely says anything
 * and their picture is a generic banner: fine further down a page, poor as the lead.
 */
object RollingCoverage {
    private val patterns = listOf(
        // "LIVE:", "… plans LIVE!", "LIVE updates" (shouted, so "live music" isn't caught).
        Regex("""\bLIVE\b"""),
        Regex("""(?i)\blive\s*(:|updates?\b|blog\b|coverage\b|reaction\b|text\b|stream\b|score)"""),
        Regex("""(?i)\bas it happened\b"""),
        // "… in Cardiff - live", "… | Live".
        Regex("""(?i)\s[-–—|]\s*live\s*$"""),
        Regex("""(?i)\b(latest|rolling) (news|updates)\b"""),
        Regex("""(?i)\bnews (plus|and)\b.{0,40}\bupdates\b"""),
        // A daily page titled with its own date: "… updates (Tuesday, December 8)".
        Regex("""(?i)\((mon|tues|wednes|thurs|fri|satur|sun)day\b[^)]{0,24}\)"""),
    )

    fun matches(title: String): Boolean = patterns.any { it.containsMatchIn(title) }
}
