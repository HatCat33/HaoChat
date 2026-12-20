package com.haochat.mobile.network

import com.haochat.mobile.model.RtcIceServer
import com.haochat.mobile.model.RtcMediaSession
import java.time.Instant
import org.json.JSONObject

internal fun parseMediaSession(json: JSONObject): RtcMediaSession {
    try {
        val servers = json.getJSONArray("iceServers")
        require(servers.length() in 1..16)
        return RtcMediaSession(
            json.requiredText("callId"), json.requiredText("participantUserId"), json.requiredText("kind"),
            json.requiredText("adapterName"), json.requiredText("connectionReference"),
            List(servers.length()) { index ->
                val server = servers.getJSONObject(index)
                val urls = server.getJSONArray("urls")
                require(urls.length() in 1..32)
                RtcIceServer(
                    List(urls.length()) { urls.get(it) as String },
                    if (server.isNull("username")) null else server.requiredText("username"),
                    if (server.isNull("credential")) null else server.requiredText("credential"),
                    Instant.parse(server.requiredText("expiresAt")),
                )
            }, Instant.parse(json.requiredText("expiresAt")),
        )
    } catch (_: Exception) {
        // Parser diagnostics may contain the original response.
        throw IllegalArgumentException("媒体会话格式无效")
    }
}

private fun JSONObject.requiredText(key: String): String = (get(key) as String).also { require(it.isNotBlank()) }
