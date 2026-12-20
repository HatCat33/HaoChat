package com.haochat.mobile.connection

import org.junit.Test
import kotlin.test.*

class ServerProfileTest {
    private val legacy = "http://10.45.66.63:8080/"
    private val tunnel = "https://test-team.ngrok-free.app/"

    @Test fun acceptsOnlyCanonicalHttpsOrigins() {
        assertEquals(tunnel, testServerOrigin(" HTTPS://TEST-team.ngrok-free.app:443 "))
        assertEquals("https://chat.example.com:8443/", testServerOrigin("https://chat.example.com:8443"))
        assertEquals(tunnel, testServerOrigin(tunnel))
    }

    @Test fun rejectsCredentialAndPathAmbiguity() {
        listOf("", "http://a.test", "https://a.test/a", "https://a.test/?", "https://a.test#part",
            "https://login@a.test", "https://a.test:", "https://a.test:00080", "https://a.test:65536",
            "https://a.test:0", "https://a.test.", "https://localhost", "https://127.0.0.1",
            "https://[::1]", "https://xn--test.example", "https://例.test", "https://a.test/%2f",
            "https://a.test\\x", "https://a.test//", "https://a.test\n.invalid", "https://a..test"
        ).forEach { assertNull(testServerOrigin(it), it) }
    }

    @Test fun releaseIgnoresTestSettings() {
        val production = ServerProfile.resolve(false, "https://prod.test/", tunnel, "stale")
        assertEquals("https://prod.test/", production.url)
        assertFalse(production.custom)
        assertFalse(production.matches(tunnel, "stale"))
    }

    @Test fun onlyUnchangedOriginalBuildCanReadLegacyRecord() {
        val original = ServerProfile.resolve(true, legacy, null, null)
        assertTrue(original.matches(null, null))
        assertEquals("", original.suffix)
        assertFalse(ServerProfile.resolve(true, tunnel, null, null).matches(null, null))
        assertFalse(ServerProfile.resolve(true, legacy, null, "changed").matches(null, null))
    }

    @Test fun profilesPartitionDataAndRejectStaleReturnAfterRoundTrip() {
        val first = ServerProfile.resolve(true, legacy, tunnel, "a")
        val other = ServerProfile.resolve(true, legacy, "https://other.test/", "b")
        val latest = ServerProfile.resolve(true, legacy, tunnel, "c")
        assertTrue(first.matches(tunnel, "a"))
        assertFalse(other.matches(tunnel, "a"))
        assertFalse(latest.matches(tunnel, "a"))
        assertNotEquals(first.suffix, other.suffix)
        assertEquals(first.suffix, latest.suffix)
        assertTrue(first.suffix.matches(Regex("-[0-9a-f]{64}")))
    }

    @Test fun brokenOverrideNeverFallsBackToInsecureBuildAddress() {
        val invalid = ServerProfile.resolve(true, legacy, "bad", "a")
        assertEquals("https://invalid.local/", invalid.url)
        assertFalse(invalid.matches(legacy, "a"))
    }

    @Test fun switchRequiresActiveGenerationAndSignedOutDebugBuild() {
        val current = ServerProfile.resolve(true, legacy, null, null)
        val checked = CheckedServer(tunnel, 10)
        assertTrue(current.permitsSwitch(current, true, false, checked, 11))
        assertFalse(current.permitsSwitch(current, false, false, checked, 11))
        assertFalse(current.permitsSwitch(current, true, true, checked, 11))
        assertFalse(current.permitsSwitch(current, true, false, checked, 60011))
        assertFalse(current.permitsSwitch(current.copy(revision = "new"), true, false, checked, 11))
        assertFalse(current.permitsSwitch(current.copy(url = tunnel), true, false, checked, 11))
        assertFalse(current.permitsSwitch(current, true, false, null, 11))
        val active = ServerProfile.resolve(true, legacy, tunnel, "active")
        assertTrue(active.permitsSwitch(active, true, false, null, 11))
        assertFalse(active.permitsSwitch(active, true, false, checked, 11))
    }

    @Test fun freshCheckIsBoundToOneAddressAndOneMinute() {
        val checked = CheckedServer(tunnel, 50)
        assertTrue(checked.current(tunnel, 60050))
        assertFalse(checked.current(tunnel, 60051))
        assertFalse(checked.current(tunnel, 49))
        assertFalse(checked.current("https://another.test", 51))
    }
}
