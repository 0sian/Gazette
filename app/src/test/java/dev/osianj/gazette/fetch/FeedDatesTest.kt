package dev.osianj.gazette.fetch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class FeedDatesTest {

    private fun check(raw: String, expected: String) =
        assertEquals(raw, Instant.parse(expected), FeedDates.parse(raw))

    @Test fun rfc1123WithGmt() = check("Tue, 08 Dec 2026 06:30:00 GMT", "2026-12-08T06:30:00Z")
    @Test fun rfc822SingleDigitDayNamedZone() = check("Tue, 8 Dec 2026 01:15:00 EST", "2026-12-08T06:15:00Z")
    @Test fun rfc822NumericOffset() = check("Tue, 08 Dec 2026 09:00:00 +0100", "2026-12-08T08:00:00Z")
    @Test fun rfc822ColonOffset() = check("Tue, 08 Dec 2026 09:00:00 +01:00", "2026-12-08T08:00:00Z")
    @Test fun rfc822NoSeconds() = check("Tue, 08 Dec 2026 09:00 PST", "2026-12-08T17:00:00Z")
    @Test fun rfc822NoDayName() = check("08 Dec 2026 09:00:00 GMT", "2026-12-08T09:00:00Z")
    @Test fun rfc822MissingZoneAssumesUtc() = check("Tue, 08 Dec 2026 09:00:00", "2026-12-08T09:00:00Z")
    @Test fun rfc822WrongWeekdayStillParses() = check("Mon, 08 Dec 2026 09:00:00 GMT", "2026-12-08T09:00:00Z")
    @Test fun rfc822LowercaseMonthAndExtraSpaces() = check("Tue,  08 dec 2026  09:00:00 gmt", "2026-12-08T09:00:00Z")
    @Test fun rfc822TwoDigitYear() = check("Tue, 08 Dec 26 09:00:00 GMT", "2026-12-08T09:00:00Z")

    @Test fun isoZulu() = check("2026-12-08T07:00:00Z", "2026-12-08T07:00:00Z")
    @Test fun isoOffset() = check("2026-12-08T07:00:00+01:00", "2026-12-08T06:00:00Z")
    @Test fun isoFractional() = check("2026-12-08T07:00:00.123456Z", "2026-12-08T07:00:00.123456Z")
    @Test fun isoOffsetWithoutColon() = check("2026-12-08T07:00:00+0100", "2026-12-08T06:00:00Z")
    @Test fun isoSpaceSeparator() = check("2026-12-08 07:00:00Z", "2026-12-08T07:00:00Z")
    @Test fun isoNoOffsetAssumesUtc() = check("2026-12-08T07:00:00", "2026-12-08T07:00:00Z")
    @Test fun isoBareDate() = check("2026-12-08", "2026-12-08T00:00:00Z")

    @Test fun garbageIsNull() {
        assertNull(FeedDates.parse("yesterday-ish"))
        assertNull(FeedDates.parse(""))
        assertNull(FeedDates.parse(null))
    }
}
