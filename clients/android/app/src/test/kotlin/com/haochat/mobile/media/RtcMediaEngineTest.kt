package com.haochat.mobile.media

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RtcMediaEngineTest {
    @Test fun disabledEngineFailsClosed() {
        val engine = DisabledRtcMediaEngine()
        assertFalse(engine.availability().available)
        assertFalse(engine.connected("call"))
        assertFalse(engine.prepare(RtcMediaSessionConfig("call", RtcMediaMode.AUDIO, "ref")).success)
        assertEquals("RTC_MEDIA_ENGINE_UNAVAILABLE", engine.sampleQuality().failureCode)
    }

    @Test fun callPreflightFailsBeforeSignaling() {
        assertTrue(mediaBlocker(RtcMediaMode.VIDEO, false, true, true, RtcNetworkType.WIFI) != null)
        assertTrue(mediaBlocker(RtcMediaMode.VIDEO, true, true, false, RtcNetworkType.WIFI) != null)
        assertTrue(mediaBlocker(RtcMediaMode.AUDIO, true, false, true, RtcNetworkType.WIFI) != null)
        assertTrue(mediaBlocker(RtcMediaMode.AUDIO, true, true, false, RtcNetworkType.OFFLINE) != null)
        assertEquals(null, mediaBlocker(RtcMediaMode.AUDIO, true, true, false, RtcNetworkType.VPN))
    }

    @Test fun poorVideoNetworkDegradesToAudioFirst() {
        val decision = decideRtcDegradation(RtcMediaMode.VIDEO, RtcQualityLevel.POOR, audioFirst = true)
        assertTrue(decision.disableVideo)
        assertEquals("网络较弱，已优先保障语音", decision.message)
        assertFalse(decideRtcDegradation(RtcMediaMode.AUDIO, RtcQualityLevel.CRITICAL, true).disableVideo)
    }
}
