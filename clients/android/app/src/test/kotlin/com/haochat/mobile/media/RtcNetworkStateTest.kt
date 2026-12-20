package com.haochat.mobile.media

import kotlin.test.*
import org.junit.Test

class RtcNetworkStateTest {
    @Test fun distinguishOfflineUnverifiedAndOnline() {
        val offline = RtcNetworkState(RtcNetworkType.OFFLINE, false, false)
        val pending = RtcNetworkState(RtcNetworkType.WIFI, false, false)
        val ready = pending.copy(validated = true)
        assertFalse(offline.connected)
        assertFalse(pending.connected)
        assertTrue(ready.connected)
        assertTrue(pending.label.contains("尚未验证"))
        assertNotEquals(offline.label, pending.label)
        assertEquals("Wi-Fi", ready.label)
    }

    @Test fun chargeWarningIsIndependentOfTransport() {
        for (type in RtcNetworkType.entries.filterNot { it == RtcNetworkType.OFFLINE }) {
            val network = RtcNetworkState(type, true, true)
            assertTrue(network.connected)
            assertTrue(network.label.contains("流量费用"))
            assertFalse(network.copy(metered = false).label.contains("流量费用"))
        }
    }
}
