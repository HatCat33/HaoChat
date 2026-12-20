package com.haochat.mobile.ui

import com.haochat.mobile.RtcCallPhase
import com.haochat.mobile.RtcCallUiState
import com.haochat.mobile.rtcEndReasonMessage
import com.haochat.mobile.media.RtcAudioRoute
import com.haochat.mobile.media.RtcQualityLevel
import com.haochat.mobile.model.RtcCall
import com.haochat.mobile.model.RtcCallHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RtcMobilePresentationTest {
    private val call = RtcCall("call", "conversation", "caller", "callee", "CONNECTING", null,
        2, 2, "2026-12-17T01:00:00Z", "VIDEO")

    @Test
    fun `call status distinguishes intent and never relabels error as connected`() {
        assertEquals("正在发起视频呼叫", rtcCallStatus(RtcCallUiState(call, RtcCallPhase.OUTGOING, "成员")))
        assertEquals("通话未连接", rtcCallStatus(RtcCallUiState(call, RtcCallPhase.ERROR, "成员")))
        assertFalse(rtcCallStatus(RtcCallUiState(call, RtcCallPhase.ERROR, "成员")).contains("媒体已连接"))
    }

    @Test
    fun `quality routes and user diagnostics are readable`() {
        assertEquals("网络很差，建议仅语音", rtcQualityLabel(RtcQualityLevel.CRITICAL))
        assertEquals("有线耳机", rtcAudioRouteLabel(RtcAudioRoute.WIRED))
        assertEquals("对方未接听", rtcEndReasonMessage("TIMED_OUT"))
        assertEquals("媒体引擎未配置，通话没有建立", rtcFailureMessage("RTC_MEDIA_ENGINE_UNAVAILABLE"))
    }

    @Test
    fun `missed incoming calls are explicit in history`() {
        val history = RtcCallHistory("call", "conversation", "caller", "callee", "TIMED_OUT", "NO_ANSWER",
            "2026-12-17T01:00:00Z", null, "2026-12-17T01:01:00Z")
        assertEquals("未接来电", rtcHistoryStateLabel(history, outgoing = false))
        assertEquals("对方未接听", rtcHistoryStateLabel(history, outgoing = true))
    }

    @Test
    fun `meeting lobby and weak network remain distinct`() {
        val lobby = RtcMeetingUiState("m", "会议", "ACTIVE", false, "MEMBER", emptyList(), inLobby = true)
        val weak = lobby.copy(inLobby = false, weakNetwork = true)
        assertEquals("加入前大厅", meetingStatusLabel(lobby))
        assertEquals("弱网模式", meetingStatusLabel(weak))
    }
}
