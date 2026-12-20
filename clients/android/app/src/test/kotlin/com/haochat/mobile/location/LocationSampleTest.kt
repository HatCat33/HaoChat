package com.haochat.mobile.location

import org.junit.Test
import kotlin.test.*

class LocationSampleTest {
    private val now = 100_000_000_000L
    private val sample = LocationSample(31.2, 121.5, 15.0, now - 1_000_000_000L)

    @Test fun freshAccurateCoordinatesAreUsable() { assertNull(sample.issue(now)) }
    @Test fun thirtySecondBoundaryIsInclusive() {
        assertNull(sample.copy(elapsedNanos = now - 30_000_000_000L).issue(now))
        assertEquals(LocationIssue.STALE, sample.copy(elapsedNanos = now - 30_000_000_001L).issue(now))
    }
    @Test fun FutureOrUnknownMonotonicTimesAreRejected() {
        listOf(0L, -1L, now + 1).forEach { assertEquals(LocationIssue.STALE, sample.copy(elapsedNanos = it).issue(now)) }
    }
    @Test fun missingCoarseOrInvalidAccuracyCannotBeSubmitted() {
        listOf(Double.NaN, Double.POSITIVE_INFINITY, -1.0, 100.01, 5000.0).forEach {
            assertEquals(LocationIssue.INACCURATE, sample.copy(accuracyMeters = it).issue(now))
        }
        assertNull(sample.copy(accuracyMeters = 100.0).issue(now))
    }
    @Test fun latitudeAndLongitudeMustBeFiniteAndInRange() {
        listOf(Double.NaN, Double.POSITIVE_INFINITY, -90.01, 90.01).forEach {
            assertEquals(LocationIssue.INVALID, sample.copy(latitude = it).issue(now))
        }
        listOf(Double.NaN, -180.01, 180.01).forEach {
            assertEquals(LocationIssue.INVALID, sample.copy(longitude = it).issue(now))
        }
    }
    @Test fun failureMessagesNeverContainCoordinates() {
        LocationIssue.entries.forEach { assertFalse(it.hint.contains(sample.latitude.toString())) }
    }
}
