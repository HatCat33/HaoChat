package com.haochat.mobile.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import com.haochat.mobile.BuildConfig
import com.haochat.mobile.connection.ServerProfile
import com.haochat.mobile.connection.CheckedServer
import com.haochat.mobile.model.Session
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SessionStore {
    /** Stores over one encrypted record share coordination; independent test stores keep their own key. */
    val coordinationKey: Any get() = this
    fun save(session: Session)
    fun load(): Session?
    fun clear()
    fun isCurrent(expected: Session): Boolean = expected.sameCredentials(load())

    /** Implementations sharing backing storage must use the same lock for read/write/conditional operations. */
    fun replaceIfCurrent(expected: Session?, replacement: Session): Boolean = synchronized(coordinationKey) {
        if (!expected.matchesStoredSession(load())) return@synchronized false
        save(replacement)
        true
    }

    fun clearIfCurrent(expected: Session): Boolean = synchronized(coordinationKey) {
        if (!expected.sameCredentials(load())) return@synchronized false
        clear()
        true
    }
}

internal fun Session.sameCredentials(other: Session?): Boolean = other != null && tenantId == other.tenantId &&
    userId == other.userId && accessToken == other.accessToken && refreshToken == other.refreshToken

internal fun Session?.matchesStoredSession(other: Session?): Boolean =
    if (this == null) other == null else sameCredentials(other)

class SecureSessionStore(context: Context) : SessionStore {
    override val coordinationKey: Any get() = STORAGE_LOCK
    private val preferences = context.getSharedPreferences("haochat_secure_session", Context.MODE_PRIVATE)
    internal val server = synchronized(STORAGE_LOCK) { readProfile() }

    private fun readProfile() = ServerProfile.resolve(BuildConfig.DEBUG, BuildConfig.API_BASE_URL,
        preferences.getString(SERVER, null), preferences.getString(REVISION, null))

    private fun active() = server == readProfile()

    /** Change origin and generation in one durable write while both UI and worker are signed out. */
    internal fun switchServer(checked: CheckedServer?, now: Long): Boolean = synchronized(STORAGE_LOCK) {
        if (!server.permitsSwitch(readProfile(), BuildConfig.DEBUG, preferences.contains(KEY_CIPHERTEXT),
                checked, now)) return@synchronized false
        val revision = java.util.UUID.randomUUID().toString()
        val saved = preferences.edit().putString(SERVER, checked?.origin).putString(REVISION, revision).commit()
        // Failed commits may have changed SharedPreferences' in-memory map.
        if (!saved) preferences.edit(commit = true) {
            putString(SERVER, server.url.takeIf { server.custom })
            putString(REVISION, server.revision)
        }
        saved
    }

    private class Version(val ciphertext: String, val iv: String, val session: Session)
    private var lastRead: Version? = null

    override fun save(session: Session): Unit = synchronized(STORAGE_LOCK) {
        check(active())
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val json = JSONObject()
            .put("origin", server.url).put("revision", server.revision)
            .put("tenantId", session.tenantId).put("userId", session.userId)
            .put("displayName", session.displayName).put("role", session.role)
            .put("accessToken", session.accessToken).put("refreshToken", session.refreshToken)
            .put("accessExpiresAt", session.accessExpiresAt).put("refreshExpiresAt", session.refreshExpiresAt)
            .toString().toByteArray(Charsets.UTF_8)
        val ciphertext = Base64.encodeToString(cipher.doFinal(json), Base64.NO_WRAP)
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        preferences.edit {
            putString(KEY_CIPHERTEXT, ciphertext)
            putString(KEY_IV, iv)
        }
        lastRead = Version(ciphertext, iv, session)
    }

    override fun load(): Session? = synchronized(STORAGE_LOCK) {
        if (!active()) return@synchronized null
        runCatching {
            val ciphertext = preferences.getString(KEY_CIPHERTEXT, null) ?: return null
            val iv = preferences.getString(KEY_IV, null) ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            val json = JSONObject(String(cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)), Charsets.UTF_8))
            check(server.matches(json.optString("origin").takeIf { json.has("origin") },
                json.optString("revision").takeIf { json.has("revision") }))
            Session(
                json.getString("tenantId"), json.getString("userId"), json.getString("displayName"),
                json.getString("role"), json.getString("accessToken"), json.getString("refreshToken"),
                json.getString("accessExpiresAt"), json.getString("refreshExpiresAt"),
            ).also { lastRead = Version(ciphertext, iv, it) }
        }.getOrElse { clear(); null }
    }

    override fun clear(): Unit = synchronized(STORAGE_LOCK) {
        if (!active()) return@synchronized
        lastRead = null
        preferences.edit { remove(KEY_CIPHERTEXT); remove(KEY_IV) }
    }

    // Streaming checks compare the encrypted record, avoiding one Keystore decrypt per buffer.
    // Every new request still calls load(), which validates the key and decrypts the session.
    override fun isCurrent(expected: Session): Boolean = synchronized(STORAGE_LOCK) {
        if (!active()) return@synchronized false
        val read = lastRead
        if (read != null && expected.sameCredentials(read.session) &&
            preferences.getString(KEY_CIPHERTEXT, null) == read.ciphertext &&
            preferences.getString(KEY_IV, null) == read.iv) return@synchronized true
        expected.sameCredentials(load())
    }

    override fun replaceIfCurrent(expected: Session?, replacement: Session): Boolean = synchronized(STORAGE_LOCK) {
        if (!active() || !expected.matchesStoredSession(load())) return@synchronized false
        save(replacement)
        true
    }

    override fun clearIfCurrent(expected: Session): Boolean = synchronized(STORAGE_LOCK) {
        if (!expected.sameCredentials(load())) return@synchronized false
        clear()
        true
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build())
            generateKey()
        }
    }

    companion object {
        // UI and background workers construct separate stores in the same application process.
        private val STORAGE_LOCK = Any()
        private const val SERVER = "debug_origin"
        private const val REVISION = "debug_revision"
        private const val KEY_ALIAS = "haochat_session_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_CIPHERTEXT = "ciphertext"
        private const val KEY_IV = "iv"
    }
}
