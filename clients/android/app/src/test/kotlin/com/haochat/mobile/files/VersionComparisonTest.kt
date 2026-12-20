package com.haochat.mobile.files

import com.haochat.mobile.model.FileVersion
import com.haochat.mobile.model.SecureFile
import java.math.BigInteger
import org.junit.Test
import kotlin.test.*

class VersionComparisonTest {
    private val file = SecureFile("file", "test.pdf", "application/pdf", 10, true, setOf("VERSION_READ"), 3, "TEAM")
    private fun version(number: Int, hash: String = "a".repeat(64), size: Long = 10) =
        FileVersion(number, "application/pdf", size, hash, "creator", null, "2026-12-18T12:00:00Z")

    @Test fun defaultComparisonUsesAuthoritativeCurrentVersionAndPreviousVisibleVersion() {
        assertEquals(2 to 3, defaultVersionPair(file, listOf(version(1), version(3), version(2), version(3))))
        assertEquals(1 to 2, defaultVersionPair(file, listOf(version(2), version(1))))
        assertNull(defaultVersionPair(file, listOf(version(3), version(3))))
    }

    @Test fun comparisonRequiresVersionPermissionAndTwoDistinctVisibleRecords() {
        val versions = listOf(version(1), version(3))
        assertNull(defaultVersionPair(file.copy(permissions = setOf("VIEW_METADATA")), versions))
        assertNull(compareVersions(file.copy(permissions = emptySet()), versions, 1, 3))
        assertNull(compareVersions(file, versions, 1, 1))
        assertNull(compareVersions(file, versions, 1, 2))
        assertNotNull(compareVersions(file, versions, 1, 3))
    }

    @Test fun restoredContentCanMatchWithoutClaimingIdenticalVersions() {
        val first = version(1)
        val restored = version(3, "A".repeat(64)).copy(sourceVersion = 1)
        val comparison = VersionComparison(first, restored)
        assertEquals(VersionContentMatch.SAME, comparison.contentMatch)
        assertNotEquals(comparison.before.versionNo, comparison.after.versionNo)
        assertEquals(BigInteger.ZERO, comparison.byteDifference)
        assertEquals(VersionContentMatch.DIFFERENT, VersionComparison(first, version(2, "b".repeat(64))).contentMatch)
    }

    @Test fun missingOrMalformedHashesNeverMeanContentEquality() {
        listOf("", "unknown", "a".repeat(63), "z".repeat(64), " ").forEach { invalid ->
            assertEquals(VersionContentMatch.UNKNOWN, VersionComparison(version(1, invalid), version(2, invalid)).contentMatch)
        }
    }

    @Test fun sizeDeltaCannotOverflow() {
        val comparison = VersionComparison(version(1, size = Long.MIN_VALUE), version(2, size = Long.MAX_VALUE))
        assertEquals(BigInteger("18446744073709551615"), comparison.byteDifference)
        assertEquals(BigInteger.valueOf(-90), VersionComparison(version(1, size = 100), version(2, size = 10)).byteDifference)
    }
}
