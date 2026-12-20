package com.haochat.mobile.media

import com.haochat.mobile.model.RtcCall
import com.haochat.mobile.model.RtcMediaSession
import java.net.URI
import java.time.Instant

private fun validIceUrl(value: String, relay: Boolean): Boolean {
    if (value.length > 512) return false
    val scheme = value.substringBefore(':')
    if (relay && scheme != "turn" && scheme != "turns") return false
    if (!relay && scheme != "stun" && scheme != "stuns") return false
    val address = value.substringAfter(':', "")
    val uri = runCatching { URI("https://$address") }.getOrNull() ?: return false
    if (uri.host == null || uri.rawUserInfo != null || uri.rawFragment != null || uri.rawPath.isNotEmpty() ||
        uri.rawAuthority.endsWith(":") || uri.port != -1 && uri.port !in 1..65535) return false
    return when (uri.rawQuery) {
        null -> true
        "transport=tcp" -> relay
        "transport=udp" -> scheme == "turn"
        else -> false
    }
}

internal fun RtcMediaSession.forCall(call: RtcCall, userId: String, now: Instant): RtcMediaSessionConfig {
    require(callId == call.id && participantUserId == userId &&
        (userId == call.calleeUserId || userId == call.initiatorUserId))
    require(kind == call.mediaKind && adapterName == "webrtc-ice-v1" && connectionReference.isNotBlank())
    require(expiresAt > now && expiresAt <= now.plusSeconds(3600))
    var hasTlsRelay = false
    var hasStun = false
    for (server in iceServers) {
        require(server.expiresAt > now && server.expiresAt <= expiresAt)
        val relay = server.username != null || server.credential != null
        if (relay) {
            require(!server.username.isNullOrBlank() && !server.credential.isNullOrBlank())
            if (server.urls.any { it.startsWith("turns:") }) hasTlsRelay = true
        } else hasStun = true
        require(server.urls.isNotEmpty() && server.urls.all { validIceUrl(it, relay) })
    }
    require(hasTlsRelay && hasStun)
    return RtcMediaSessionConfig(callId, RtcMediaMode.valueOf(kind), connectionReference, iceServers, expiresAt)
}
