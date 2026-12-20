package com.haochat.mobile.media

import com.haochat.mobile.RtcCallPhase
import com.haochat.mobile.RtcCallUiState
import com.haochat.mobile.model.RtcCall
import com.haochat.mobile.model.Session
import com.haochat.mobile.network.parseMediaSession
import java.time.Instant
import org.json.JSONObject
import org.junit.Test
import kotlin.test.*

class MediaSessionPolicyTest {
    private val now = Instant.parse("2026-12-19T01:00:00Z")
    private val call = RtcCall("call", "chat", "alice", "bob", "CONNECTING", null, 3, 3, "later")
    private val account = Session("tenant", "bob", "Bob", "USER", "", "", "", "")
    private val ui = RtcCallUiState(call, RtcCallPhase.CONNECTING, "Alice")
    private fun response() = JSONObject("""
        {"callId":"call","participantUserId":"bob","kind":"AUDIO","adapterName":"webrtc-ice-v1",
         "connectionReference":"private-ref","expiresAt":"2026-12-19T01:10:00Z","iceServers":[
         {"urls":["stun:host.invalid:3478"],"expiresAt":"2026-12-19T01:10:00Z"},
         {"urls":["turns:host.invalid:5349?transport=tcp","turn:[::1]:3478?transport=udp"],
          "username":"temporary-user","credential":"temporary-value","expiresAt":"2026-12-19T01:10:00Z"}]}
    """)

    @Test fun mapsCurrentScopedCredentialsWithoutPrintingThem() {
        val session = parseMediaSession(response())
        val config = session.forCall(call, "bob", now)
        assertEquals(2, config.iceServers.size)
        assertEquals("temporary-value", config.iceServers.last().credential)
        assertEquals("private-ref", config.connectionReference)
        val diagnostic = "$session $config ${config.iceServers}"
        for (text in listOf("temporary", "private-ref", "host.invalid")) assertFalse(text in diagnostic)
    }

    @Test fun rejectsWrongParticipantCallModeAdapterAndLifetime() {
        for ((field, value) in mapOf("callId" to "other", "participantUserId" to "alice", "kind" to "VIDEO",
            "adapterName" to "unknown", "expiresAt" to "2026-12-19T02:01:00Z")) {
            assertFails { parseMediaSession(response().put(field, value)).forCall(call, "bob", now) }
        }
        assertFails { parseMediaSession(response()).forCall(call, "bob", now.plusSeconds(600)) }
        assertFails { parseMediaSession(response()).forCall(call.copy(calleeUserId = "other"), "bob", now) }
    }

    @Test fun rejectsMissingRelayCredentialsAndStaleServers() {
        for ((field, value) in mapOf("credential" to "", "username" to "", "expiresAt" to now.toString())) {
            val data = response()
            data.getJSONArray("iceServers").getJSONObject(1).put(field, value)
            assertFails { parseMediaSession(data).forCall(call, "bob", now) }
        }
        val data = response()
        data.getJSONArray("iceServers").remove(1)
        assertFails { parseMediaSession(data).forCall(call, "bob", now) }
    }

    @Test fun rejectsMalformedAddressesAndMixedServerRoles() {
        for (url in listOf("turns:host:0", "turns:host:70000", "turn:user@host", "turns:host?transport=udp",
            "https://host", "turn:host#fragment", "turn:host/path", "stun:host", "turn:host?key=value")) {
            val data = response()
            data.getJSONArray("iceServers").getJSONObject(1).getJSONArray("urls").put(0, url)
            assertFails { parseMediaSession(data).forCall(call, "bob", now) }
        }
    }

    @Test fun plainRelayAloneDoesNotSatisfyServerContract() {
        val data = response()
        data.getJSONArray("iceServers").getJSONObject(1).getJSONArray("urls").remove(0)
        assertFails { parseMediaSession(data).forCall(call, "bob", now) }
    }

    @Test fun parseErrorsContainNoResponseDataOrCause() {
        val error = assertFails { parseMediaSession(response().put("expiresAt", "private-value")) }
        assertEquals("媒体会话格式无效", error.message)
        assertNull(error.cause)
    }

    @Test fun rejectsStaleVersionsAccountSwitchAndTerminalUpdates() {
        val gate = RtcOperationGate()
        val attempt = requireNotNull(gate.begin(account, call.id))
        assertTrue(attempt.accepts(account, ui, call.copy(version = 4)))
        assertFalse(attempt.accepts(account.copy(), ui, call))
        assertFalse(attempt.accepts(account, null, call))
        assertFalse(attempt.accepts(account, ui, call.copy(version = 2)))
        assertFalse(attempt.accepts(account, ui, call.copy(calleeUserId = "other")))
        assertFalse(attempt.accepts(account, ui.copy(phase = RtcCallPhase.ENDED), call))
        gate.invalidate()
        assertFalse(attempt.owns(account, ui))
    }

    @Test fun endingSupersedesAcceptAndOldCompletionCannotCancelNewOwner() {
        val gate = RtcOperationGate()
        val accept = requireNotNull(gate.begin(account, call.id))
        assertNull(gate.begin(account, call.id))
        val ending = requireNotNull(gate.begin(account, call.id, true))
        assertNull(gate.begin(account, call.id, true))
        assertFalse(accept.owns(account, ui))
        accept.finish()
        assertTrue(ending.owns(account, ui))
        ending.finish()
        assertFalse(ending.owns(account, ui))
    }
}
