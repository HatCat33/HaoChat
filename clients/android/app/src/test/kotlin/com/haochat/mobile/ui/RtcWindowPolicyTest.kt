package com.haochat.mobile.ui

import com.haochat.mobile.MainUiState
import com.haochat.mobile.RtcCallPhase
import com.haochat.mobile.RtcCallUiState
import com.haochat.mobile.model.RtcCall
import com.haochat.mobile.model.Session
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class RtcWindowPolicyTest {
    private val user = Session("team", "me", "测试", "MEMBER", "", "", "", "")
    private val call = RtcCall("one", "chat", "me", "peer", "CONNECTED", null, 2, 2, "", "VIDEO")
    private val screen = RtcCallUiState(call, RtcCallPhase.CONNECTED, "对方")
    private val active = MainUiState(session = user, restoringSession = false, rtcCall = screen)

    @Test fun onlyAConnectedVideoParticipantWithLiveMediaCanLeaveInASmallWindow() {
        assertTrue(active.allowsCallWindow(true))
        assertTrue(active.copy(session = user.copy(userId = "peer")).allowsCallWindow(true))
        assertFalse(active.allowsCallWindow(false))
        assertFalse(active.copy(session = user.copy(userId = "someone")).allowsCallWindow(true))
        assertFalse(active.copy(rtcCall = screen.copy(call = call.copy(mediaKind = "AUDIO"))).allowsCallWindow(true))
        RtcCallPhase.entries.filterNot { it == RtcCallPhase.CONNECTED }.forEach { phase ->
            assertFalse(active.copy(rtcCall = screen.copy(phase = phase)).allowsCallWindow(true))
        }
    }

    @Test fun leavingSessionOrOpeningAProtectedWorkspaceDisablesTheWindow() {
        assertFalse(active.copy(session = null).allowsCallWindow(true))
        assertFalse(active.copy(restoringSession = true).allowsCallWindow(true))
        assertFalse(active.copy(rtcCall = null).allowsCallWindow(true))
        assertFalse(active.copy(adminWorkspaceOpen = true).allowsCallWindow(true))
        assertFalse(active.copy(messageDiscoveryOpen = true).allowsCallWindow(true))
        assertFalse(active.copy(error = "错误提示").allowsCallWindow(true))
    }
}
