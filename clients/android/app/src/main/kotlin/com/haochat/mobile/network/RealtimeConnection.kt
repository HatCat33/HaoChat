package com.haochat.mobile.network

import com.haochat.mobile.model.RealtimeEvent
import com.haochat.sync.ReconnectBackoff
import kotlinx.coroutines.*
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

class RealtimeConnection(
    private val api: HaoChatApi,
    private val scope: CoroutineScope,
    private val onConnection: (Boolean) -> Unit,
    private val onEvent: suspend (RealtimeEvent) -> Unit,
) {
    private val backoff = ReconnectBackoff()
    @Volatile private var socket: WebSocket? = null
    private var reconnectJob: Job? = null
    @Volatile private var stopped = true
    @Volatile private var generation = 0L

    fun start() {
        if (!stopped) return
        stopped = false
        generation++
        connect(generation)
    }

    fun stop() {
        stopped = true
        generation++
        reconnectJob?.cancel()
        reconnectJob = null
        socket?.close(1000, "client stopped")
        socket = null
        onConnection(false)
    }

    private fun connect(expectedGeneration: Long) {
        scope.launch {
            runCatching {
                val ticket = api.realtimeTicket()
                if (stopped || generation != expectedGeneration) return@runCatching
                val request = Request.Builder().url(api.webSocketUrl(ticket)).build()
                socket = api.httpClient().newWebSocket(request, listener(expectedGeneration))
            }.onFailure { scheduleReconnect(expectedGeneration) }
        }
    }

    private fun listener(expectedGeneration: Long) = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!isCurrent(webSocket, expectedGeneration)) {
                webSocket.close(1000, "stale connection")
                return
            }
            scope.launch {
                if (!isCurrent(webSocket, expectedGeneration)) return@launch
                backoff.reset()
                onConnection(true)
                onEvent(RealtimeEvent("connection.recovered", null))
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!isCurrent(webSocket, expectedGeneration)) return
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return
            val payload = json.optJSONObject("payload")
            val target = payload?.optString("conversationId")?.takeIf(String::isNotBlank)
                ?: payload?.optString("groupId")?.takeIf(String::isNotBlank)
            val callId = payload?.optString("callId")?.takeIf(String::isNotBlank)
            val sequence = payload?.optLong("sequence")?.takeIf { it > 0 }
            val event = RealtimeEvent(json.optString("type"), target, callId, sequence)
            scope.launch { if (isCurrent(webSocket, expectedGeneration)) onEvent(event) }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            disconnected(webSocket)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            disconnected(webSocket)
        }

        private fun disconnected(webSocket: WebSocket) {
            scope.launch {
                if (!isCurrent(webSocket, expectedGeneration)) return@launch
                socket = null
                onConnection(false)
                scheduleReconnect(expectedGeneration)
            }
        }
    }

    private fun isCurrent(webSocket: WebSocket, expectedGeneration: Long): Boolean =
        !stopped && generation == expectedGeneration && socket === webSocket

    private fun scheduleReconnect(expectedGeneration: Long) {
        if (stopped || generation != expectedGeneration || reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            delay(backoff.nextDelayMillis())
            reconnectJob = null
            if (!stopped && generation == expectedGeneration) connect(expectedGeneration)
        }
    }
}
