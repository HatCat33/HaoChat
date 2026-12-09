package com.haochat.mobile.ui

import android.content.Context
import androidx.core.content.edit
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

enum class ThemePreference(val storageValue: String, val label: String) {
    SYSTEM("SYSTEM", "跟随系统"),
    LIGHT("LIGHT", "浅色"),
    DARK("DARK", "深色");

    companion object {
        fun fromStorage(value: String?): ThemePreference = entries.firstOrNull {
            it.storageValue == value
        } ?: SYSTEM
    }
}

class ThemePreferenceStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    val current: MutableState<ThemePreference> = mutableStateOf(
        ThemePreference.fromStorage(preferences.getString(KEY_THEME, null)),
    )

    fun update(preference: ThemePreference) {
        if (current.value == preference) return
        preferences.edit { putString(KEY_THEME, preference.storageValue) }
        current.value = preference
    }

    private companion object {
        const val PREFERENCES_NAME = "haochat-display-preferences"
        const val KEY_THEME = "theme"
    }
}
