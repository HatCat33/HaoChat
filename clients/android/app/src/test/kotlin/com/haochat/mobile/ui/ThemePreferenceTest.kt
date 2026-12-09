package com.haochat.mobile.ui

import kotlin.test.assertEquals
import org.junit.Test

class ThemePreferenceTest {
    @Test
    fun `unknown or missing stored theme safely follows system`() {
        assertEquals(ThemePreference.SYSTEM, ThemePreference.fromStorage(null))
        assertEquals(ThemePreference.SYSTEM, ThemePreference.fromStorage("UNKNOWN"))
    }

    @Test
    fun `known stored themes retain their explicit choice`() {
        assertEquals(ThemePreference.LIGHT, ThemePreference.fromStorage("LIGHT"))
        assertEquals(ThemePreference.DARK, ThemePreference.fromStorage("DARK"))
    }

    @Test
    fun `theme descriptions distinguish automatic and explicit modes`() {
        assertEquals(true, themePreferenceDescription(ThemePreference.SYSTEM).contains("自动切换"))
        assertEquals("始终使用浅色界面", themePreferenceDescription(ThemePreference.LIGHT))
        assertEquals("始终使用深色界面", themePreferenceDescription(ThemePreference.DARK))
    }
}
