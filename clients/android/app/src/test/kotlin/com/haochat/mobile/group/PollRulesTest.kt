package com.haochat.mobile.group

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Test
import kotlin.test.*

class PollRulesTest {
    private val now = Instant.parse("2026-12-18T12:00:00Z")

    @Test fun deadlineMustBeMoreThanOneMinuteAwayAndAtMostNinetyDays() {
        assertNotNull(pollDeadlineProblem(now.plusSeconds(60), now))
        assertNull(pollDeadlineProblem(now.plusSeconds(61), now))
        assertNull(pollDeadlineProblem(now.plus(Duration.ofDays(90)), now))
        assertNotNull(pollDeadlineProblem(now.plus(Duration.ofDays(90)).plusSeconds(1), now))
    }

    @Test fun localDateAndTimeAreConvertedUsingTheSelectedZone() {
        assertEquals(Instant.parse("2026-12-18T01:30:00Z"),
            localPollDeadline(LocalDate.of(2026, 12, 18), LocalTime.of(9, 30), ZoneId.of("Asia/Shanghai")))
    }

    @Test fun nonexistentDstTimesAreRejectedAndRepeatedTimesHaveAnExplicitFirstOffset() {
        val zone = ZoneId.of("America/New_York")
        assertNull(localPollDeadline(LocalDate.of(2026, 3, 8), LocalTime.of(2, 30), zone))
        val repeated = localPollDeadline(LocalDate.of(2026, 11, 1), LocalTime.of(1, 30), zone)
        assertEquals(Instant.parse("2026-11-01T05:30:00Z"), repeated)
    }
}
