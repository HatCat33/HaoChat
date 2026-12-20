package com.haochat.mobile.media

import org.junit.Test
import kotlin.test.assertEquals

class VoiceCachePolicyTest {
    @Test
    fun `cache removes partial expired and oldest files until within limit`() {
        val entries = listOf(
            VoiceCacheEntry("partial.part", 1, 999),
            VoiceCacheEntry("expired.m4a", 4, 100),
            VoiceCacheEntry("old.m4a", 7, 800),
            VoiceCacheEntry("new.m4a", 6, 900),
        )

        assertEquals(
            listOf("partial.part", "expired.m4a", "old.m4a"),
            voiceCacheEvictionOrder(entries, now = 1000, maxAgeMillis = 500, maxBytes = 10),
        )
    }

    @Test
    fun `stale private recording drafts are removed after retention window`() {
        val entries = listOf(
            VoiceDraftEntry("recent.m4a", 900),
            VoiceDraftEntry("stale.m4a", 100),
        )

        assertEquals(
            listOf("stale.m4a"),
            staleVoiceDraftNames(entries, now = 1000, maxAgeMillis = 500),
        )
    }
}
