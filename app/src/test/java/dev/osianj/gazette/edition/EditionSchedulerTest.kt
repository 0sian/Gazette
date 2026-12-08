package dev.osianj.gazette.edition

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class EditionSchedulerTest {
    private val london = ZoneId.of("Europe/London")

    @Test fun laterTodayOrTomorrow() {
        val evening = ZonedDateTime.of(2026, 12, 8, 22, 15, 0, 0, london)
        assertEquals(Duration.ofHours(7).plusMinutes(15), EditionScheduler.delayUntil(evening, LocalTime.of(5, 30)))
        val early = ZonedDateTime.of(2026, 12, 8, 4, 0, 0, 0, london)
        assertEquals(Duration.ofMinutes(90), EditionScheduler.delayUntil(early, LocalTime.of(5, 30)))
        val exactly = ZonedDateTime.of(2026, 12, 8, 5, 30, 0, 0, london)
        assertEquals(Duration.ofDays(1), EditionScheduler.delayUntil(exactly, LocalTime.of(5, 30)))
    }

    @Test fun acrossTheClockChange() {
        // Clocks go forward at 01:00 on 29 March 2026: that night is an hour shorter.
        val night = ZonedDateTime.of(2026, 3, 28, 23, 0, 0, 0, london)
        assertEquals(Duration.ofHours(5).plusMinutes(30), EditionScheduler.delayUntil(night, LocalTime.of(5, 30)))
    }
}
