package com.haochat.mobile.security

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import java.util.UUID

class DeviceIdentity(context: Context, serverSuffix: String = "") {
    private val preferences = context.getSharedPreferences("haochat_device$serverSuffix", Context.MODE_PRIVATE)

    val id: String by lazy {
        preferences.getString(KEY_ID, null) ?: UUID.randomUUID().toString().also {
            preferences.edit { putString(KEY_ID, it) }
        }
    }

    val name: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(120)

    companion object { private const val KEY_ID = "device_id" }
}
