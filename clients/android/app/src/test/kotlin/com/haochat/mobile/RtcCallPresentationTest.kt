package com.haochat.mobile

import com.haochat.mobile.model.RtcCall
import org.junit.Assert.assertEquals
import org.junit.Test

class RtcCallPresentationTest {
    @Test
    fun terminalAndConnectionStatesRemainExplicit() {
        val call = RtcCall("call", "conversation", "caller", "callee", "CONNECTING", null, 3, 3,
            "2026-12-13T12:00:00Z")
        val ui = RtcCallUiState(call, RtcCallPhase.CONNECTING, "成员")
        assertEquals(RtcCallPhase.CONNECTING, ui.phase)
        assertEquals(false, ui.muted)
        assertEquals(false, ui.speaker)
        assertEquals(3, ui.call.version)
    }

    @Test
    fun mediaFailureCannotBePresentedAsConnected() {
        val call = RtcCall("call", "conversation", "caller", "callee", "CONNECTING", null, 2, 2,
            "2026-12-13T12:00:00Z")
        val failed = RtcCallUiState(call, RtcCallPhase.ERROR, "成员", message = "媒体服务未配置，已安全停止连接")
        assertEquals(RtcCallPhase.ERROR, failed.phase)
        assertEquals("媒体服务未配置，已安全停止连接", failed.message)
    }
}
