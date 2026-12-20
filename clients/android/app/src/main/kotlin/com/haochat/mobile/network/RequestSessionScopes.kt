package com.haochat.mobile.network

import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.Session
import com.haochat.mobile.security.SessionStore
import com.haochat.mobile.security.sameCredentials
import com.haochat.mobile.security.matchesStoredSession
import com.haochat.sync.SingleFlightRefresh
import java.util.WeakHashMap
import kotlinx.coroutines.CancellationException

internal class SessionContextChanged : CancellationException("Session context changed")

/** In-memory request lineage. Only a verified refresh may advance an existing scope. */
internal class RequestSessionScopes(private val store: SessionStore) {
    internal class Lease internal constructor(internal var session: Session) {
        internal var cleared = false
        internal val refreshGate = SingleFlightRefresh()
    }
    internal class AuthenticationAttempt internal constructor(internal val initial: Session?)
    private class SharedState(var current: Lease? = null, var authentication: AuthenticationAttempt? = null)
    private val shared = synchronized(registry) { registry.getOrPut(store.coordinationKey) { SharedState() } }
    private var localAuthentication: AuthenticationAttempt? = null

    fun beginAuthentication(): AuthenticationAttempt = synchronized(shared) {
        AuthenticationAttempt(store.load()).also { shared.authentication = it; localAuthentication = it }
    }

    fun ensureAuthenticationCurrent(attempt: AuthenticationAttempt): Unit = synchronized(shared) {
        if (shared.authentication !== attempt || !attempt.initial.matchesStoredSession(store.load())) {
            throw SessionContextChanged()
        }
    }

    fun completeAuthentication(attempt: AuthenticationAttempt, replacement: Session?): Unit = synchronized(shared) {
        ensureAuthenticationCurrent(attempt)
        if (replacement != null) {
            if (replacement.tenantId.isBlank() || replacement.userId.isBlank() ||
                replacement.accessToken.isBlank() || replacement.refreshToken.isBlank()) {
                throw ApiException(502, "LOGIN_RESPONSE_INVALID", "登录响应无效，请稍后重试")
            }
            if (!store.replaceIfCurrent(attempt.initial, replacement)) throw SessionContextChanged()
            shared.current = null
        }
        shared.authentication = null
        if (localAuthentication === attempt) localAuthentication = null
    }

    fun cancelAuthentication(): Unit = synchronized(shared) {
        if (shared.authentication === localAuthentication) shared.authentication = null
        localAuthentication = null
    }

    fun capture(): Lease = synchronized(shared) {
        val stored = store.load() ?: throw ApiException(401, "SESSION_MISSING", "登录状态已失效")
        shared.current?.takeIf { it.session.sameCredentials(stored) }
            ?: Lease(stored).also { shared.current = it }
    }

    fun session(lease: Lease): Session = synchronized(shared) {
        if (shared.current !== lease || !store.isCurrent(lease.session)) throw SessionContextChanged()
        lease.session
    }

    fun ensureFailureOwned(lease: Lease, authenticationExpired: Boolean): Unit = synchronized(shared) {
        if (shared.current === lease && store.isCurrent(lease.session)) return@synchronized
        if (authenticationExpired && lease.cleared && shared.current == null && store.load() == null) return@synchronized
        throw SessionContextChanged()
    }

    fun refreshed(lease: Lease, expected: Session, replacement: Session): Unit = synchronized(shared) {
        session(lease)
        if (expected.tenantId != replacement.tenantId || expected.userId != replacement.userId ||
            replacement.accessToken.isBlank() || replacement.refreshToken.isBlank()) {
            throw ApiException(502, "REFRESH_IDENTITY_MISMATCH", "会话刷新响应无效，请稍后重试")
        }
        if (!expected.sameCredentials(lease.session) || !store.replaceIfCurrent(expected, replacement)) {
            throw SessionContextChanged()
        }
        lease.session = replacement
    }

    fun clear(lease: Lease, expected: Session): Boolean = synchronized(shared) {
        if (shared.current !== lease || !expected.sameCredentials(lease.session)) return@synchronized false
        if (!store.clearIfCurrent(expected)) return@synchronized false
        lease.cleared = true
        shared.current = null
        true
    }

    companion object {
        // Values never retain their store/key. Short-lived independent stores can be reclaimed.
        // SecureSessionStore uses one process-wide key for UI and background worker instances.
        private val registry = WeakHashMap<Any, SharedState>()
    }
}
