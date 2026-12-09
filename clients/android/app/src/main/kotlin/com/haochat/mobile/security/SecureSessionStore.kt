package com.haochat.mobile.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import com.haochat.mobile.model.Session
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SessionStore {
    fun save(session: Session)
    fun load(): Session?
    fun clear()
}

class SecureSessionStore(context: Context) : SessionStore {
    private val preferences = context.getSharedPreferences("haochat_secure_session", Context.MODE_PRIVATE)

    @Synchronized
    override fun save(session: Session) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val json = JSONObject()
            .put("tenantId", session.tenantId).put("userId", session.userId)
            .put("displayName", session.displayName).put("role", session.role)
            .put("accessToken", session.accessToken).put("refreshToken", session.refreshToken)
            .put("accessExpiresAt", session.accessExpiresAt).put("refreshExpiresAt", session.refreshExpiresAt)
            .toString().toByteArray(Charsets.UTF_8)
        preferences.edit {
            putString(KEY_CIPHERTEXT, Base64.encodeToString(cipher.doFinal(json), Base64.NO_WRAP))
            putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
        }
    }

    @Synchronized
    override fun load(): Session? = runCatching {
        val ciphertext = preferences.getString(KEY_CIPHERTEXT, null) ?: return null
        val iv = preferences.getString(KEY_IV, null) ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        val json = JSONObject(String(cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)), Charsets.UTF_8))
        Session(
            json.getString("tenantId"), json.getString("userId"), json.getString("displayName"),
            json.getString("role"), json.getString("accessToken"), json.getString("refreshToken"),
            json.getString("accessExpiresAt"), json.getString("refreshExpiresAt"),
        )
    }.getOrElse { clear(); null }

    @Synchronized
    override fun clear() { preferences.edit { clear() } }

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
        private const val KEY_ALIAS = "haochat_session_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_CIPHERTEXT = "ciphertext"
        private const val KEY_IV = "iv"
    }
}
