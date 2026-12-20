package com.haochat.mobile.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.haochat.mobile.model.Session
import java.security.KeyStore
import java.security.MessageDigest
import java.time.Instant
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Short-lived, replaceable local data. Tokens and media never belong here. */
internal class PrivateWorkspace(context: Context, private val current: () -> Session?, serverSuffix: String = "") :
    SQLiteOpenHelper(context, "workspace$serverSuffix.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE entries (slot TEXT PRIMARY KEY, expires INTEGER NOT NULL, data BLOB NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Unsupported workspace migration $oldVersion to $newVersion")
    }

    private val monitor = Any()
    @Volatile private var generation = 0L
    private val alias = "haochat_workspace_v1$serverSuffix"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    fun bind(session: Session): Partition = Partition(session, generation)

    suspend fun erase() {
        generation++
        withContext(Dispatchers.IO) {
            synchronized(monitor) {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
                writableDatabase.delete("entries", null, null)
            }
        }
    }

    inner class Partition(private val session: Session, private val epoch: Long) {
        private fun slot(name: String): String {
            val bytes = "${session.tenantId}:${session.userId}:$name".toByteArray()
            return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        }

        suspend fun read(name: String): String? = withContext(Dispatchers.IO) {
            synchronized(monitor) {
                val active = current() ?: return@synchronized null
                if (epoch != generation || active.userId != session.userId || active.tenantId != session.tenantId ||
                    Instant.now() >= Instant.parse(active.accessExpiresAt)) return@synchronized null
                val id = slot(name)
                readableDatabase.rawQuery("SELECT data, expires FROM entries WHERE slot=?", arrayOf(id)).use { c ->
                    if (!c.moveToFirst() || c.getLong(1) <= System.currentTimeMillis()) return@use null
                    val bytes = c.getBlob(0)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
                    cipher.updateAAD("$id:${c.getLong(1)}".toByteArray())
                    cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
                }
            }
        }

        suspend fun write(name: String, value: String?, ttlSeconds: Long = 3600) = withContext(Dispatchers.IO) {
            synchronized(monitor) {
                check(epoch == generation)
                require(value == null || value.length <= 350_000)
                val id = slot(name)
                val db = writableDatabase
                db.delete("entries", "expires <= ?", arrayOf(System.currentTimeMillis().toString()))
                if (value == null) {
                    db.delete("entries", "slot=?", arrayOf(id))
                    return@synchronized
                }
                val expires = System.currentTimeMillis() + ttlSeconds * 1000
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key())
                cipher.updateAAD("$id:$expires".toByteArray())
                val values = ContentValues().apply {
                    put("slot", id)
                    put("expires", expires)
                    put("data", cipher.iv + cipher.doFinal(value.toByteArray()))
                }
                check(db.insertWithOnConflict("entries", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
            }
        }
    }
}
