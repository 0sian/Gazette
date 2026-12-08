package dev.osianj.gazette.fetch

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoField
import java.util.Locale

/**
 * Parses the date formats feeds use in practice: RFC 822/1123 (RSS) with named or numeric
 * zones, and ISO 8601 (Atom), including the common sloppy variants of both.
 */
object FeedDates {

    /** North-American and European zone abbreviations seen in RSS pubDates. */
    private val zoneAbbreviations = mapOf(
        "UT" to "+0000", "UTC" to "+0000", "GMT" to "+0000", "Z" to "+0000",
        "EST" to "-0500", "EDT" to "-0400", "CST" to "-0600", "CDT" to "-0500",
        "MST" to "-0700", "MDT" to "-0600", "PST" to "-0800", "PDT" to "-0700",
        "BST" to "+0100", "IST" to "+0100", "CET" to "+0100", "CEST" to "+0200",
        "EET" to "+0200", "EEST" to "+0300", "AEST" to "+1000", "AEDT" to "+1100",
        "JST" to "+0900",
    )

    private val rfc822Patterns = listOf(
        "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm Z",
        "d MMM yyyy HH:mm:ss Z",
        "d MMM yyyy HH:mm Z",
        "EEE, d MMM yy HH:mm:ss Z",
        "d MMM yy HH:mm:ss Z",
        "EEE, d MMMM yyyy HH:mm:ss Z",
    ).map { pattern ->
        DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern(pattern)
            .toFormatter(Locale.ENGLISH)
    }

    private val isoLocal = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .append(DateTimeFormatter.ISO_LOCAL_DATE)
        .optionalStart().appendLiteral('T').optionalEnd()
        .optionalStart().appendLiteral(' ').optionalEnd()
        .append(DateTimeFormatter.ISO_LOCAL_TIME)
        .toFormatter(Locale.ENGLISH)

    fun parse(raw: String?): Instant? {
        val text = raw?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() } ?: return null
        return parseIso(text) ?: parseRfc822(text)
    }

    private fun parseIso(text: String): Instant? {
        if (!text.first().isDigit() || text.length < 10 || text[4] != '-') return null
        tryParse { return OffsetDateTime.parse(text.replace(' ', 'T')).toInstant() }
        tryParse { return ZonedDateTime.parse(text.replace(' ', 'T')).toInstant() }
        // Offset written without a colon: 2026-12-08T09:30:00+0000
        Regex("^(.*[T ]\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d+)?)?)([+-]\\d{2})(\\d{2})$").find(text)?.let { m ->
            val (body, hours, minutes) = m.destructured
            tryParse { return OffsetDateTime.parse("${body.replace(' ', 'T')}$hours:$minutes").toInstant() }
        }
        // No offset at all: assume UTC rather than the device zone, so results are stable.
        tryParse { return LocalDateTime.parse(text, isoLocal).toInstant(ZoneOffset.UTC) }
        // Bare date.
        tryParse { return java.time.LocalDate.parse(text.take(10)).atStartOfDay().toInstant(ZoneOffset.UTC) }
        return null
    }

    private fun parseRfc822(text: String): Instant? {
        val normalised = normaliseZone(text)
        for (formatter in rfc822Patterns) {
            tryParse {
                val parsed = formatter.parse(normalised)
                val offset = ZoneOffset.ofTotalSeconds(parsed.get(ChronoField.OFFSET_SECONDS))
                return LocalDateTime.from(parsed).toInstant(offset)
            }
        }
        // Retry without the day name: feeds sometimes print the wrong weekday, which a
        // strict formatter rejects.
        val withoutDay = normalised.substringAfter(", ", missingDelimiterValue = "")
        if (withoutDay.isNotEmpty() && withoutDay != normalised) {
            for (formatter in rfc822Patterns.filterIndexed { i, _ -> i == 2 || i == 3 || i == 5 }) {
                tryParse {
                    val parsed = formatter.parse(withoutDay)
                    val offset = ZoneOffset.ofTotalSeconds(parsed.get(ChronoField.OFFSET_SECONDS))
                    return LocalDateTime.from(parsed).toInstant(offset)
                }
            }
        }
        return null
    }

    /** Replace a trailing zone name or "+01:00" with a numeric "+0100"; add one if missing. */
    private fun normaliseZone(text: String): String {
        val parts = text.split(' ').toMutableList()
        val last = parts.last()
        val upper = last.uppercase(Locale.ROOT)
        when {
            upper in zoneAbbreviations -> parts[parts.lastIndex] = zoneAbbreviations.getValue(upper)
            Regex("^[+-]\\d{2}:\\d{2}$").matches(last) -> parts[parts.lastIndex] = last.replace(":", "")
            Regex("^[+-]\\d{4}$").matches(last) -> Unit
            Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(last) -> parts += "+0000"
            else -> Unit
        }
        return parts.joinToString(" ")
    }

    private inline fun tryParse(block: () -> Unit) {
        try {
            block()
        } catch (_: DateTimeParseException) {
        } catch (_: java.time.DateTimeException) {
        }
    }
}
