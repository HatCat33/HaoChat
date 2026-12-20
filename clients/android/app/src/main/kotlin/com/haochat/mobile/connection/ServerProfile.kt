package com.haochat.mobile.connection

import java.net.URI
import java.security.MessageDigest
import java.util.Locale

/** Custom endpoints are HTTPS origins, never arbitrary request URLs. */
internal fun testServerOrigin(raw: String): String? {
    val text = raw.trim()
    if (text.length !in 1..300 || text.any { it.code !in 33..126 }) return null
    val uri = runCatching { URI(text) }.getOrNull() ?: return null
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    if (!uri.scheme.equals("https", true) || uri.rawUserInfo != null || uri.rawQuery != null ||
        uri.rawFragment != null || uri.rawPath !in setOf("", "/") || host.length > 253) return null
    val labels = host.split('.')
    if (labels.size < 2 || !labels.last().matches(Regex("[a-z]{2,63}")) || labels.any {
            it.isEmpty() || it.length > 63 || it.startsWith("xn--") || it.startsWith('-') || it.endsWith('-')
        }) return null
    val port = uri.port
    if (port != -1 && port !in 1..65535) return null
    val authority = if (port == -1) host else "$host:$port"
    if (!uri.rawAuthority.equals(authority, true)) return null
    return "https://" + (if (port == 443) host else authority) + "/"
}

internal data class ServerProfile(val url: String, val revision: String, val custom: Boolean) {
    // Keep legacy device identifiers and workspace names for the original build endpoint only.
    val suffix: String by lazy { if (!custom && url == LEGACY) "" else MessageDigest.getInstance("SHA-256")
        .digest(url.toByteArray()).joinToString("", prefix = "-") { "%02x".format(it) } }

    fun permitsSwitch(active: ServerProfile, debug: Boolean, signedIn: Boolean, checked: CheckedServer?, now: Long) =
        debug && !signedIn && this == active && if (checked == null) custom
        else checked.origin != url && checked.current(checked.origin, now)

    fun matches(storedUrl: String?, storedRevision: String?): Boolean =
        if (storedUrl == null) suffix.isEmpty() && revision.isEmpty() && storedRevision == null
        else url == storedUrl && revision == storedRevision

    companion object {
        private const val LEGACY = "http://10.45.66.63:8080/"

        fun resolve(debug: Boolean, builtIn: String, override: String?, revision: String?): ServerProfile {
            if (!debug) return ServerProfile(builtIn, "", false)
            if (override == null) return ServerProfile(builtIn, revision.orEmpty(), false)
            val safe = testServerOrigin(override) ?: "https://invalid.local/"
            return ServerProfile(safe, revision.orEmpty(), true)
        }
    }
}

internal data class CheckedServer(val origin: String, val checkedAt: Long) {
    fun current(input: String, now: Long): Boolean =
        testServerOrigin(input) == origin && now - checkedAt in 0L..60_000L
}
