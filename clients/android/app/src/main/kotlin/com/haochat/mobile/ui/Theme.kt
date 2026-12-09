package com.haochat.mobile.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

private val BrandBlue = Color(0xFF3267E3)
private val LightColors = lightColorScheme(
    primary = BrandBlue, onPrimary = Color.White, secondary = Color(0xFF5371A8),
    background = Color(0xFFF5F7FB), surface = Color.White, surfaceVariant = Color(0xFFEDF1F8),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF9AB6FF), secondary = Color(0xFFB3C5EA),
    background = Color(0xFF111318), surface = Color(0xFF191C22), surfaceVariant = Color(0xFF252A33),
)

@Composable
fun HaoChatTheme(preference: ThemePreference = ThemePreference.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (preference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    val colors = if (dark) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? ComponentActivity ?: return@SideEffect
            activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(
                    lightScrim = colors.background.toArgb(), darkScrim = colors.background.toArgb(),
                    detectDarkMode = { dark },
                ),
                navigationBarStyle = SystemBarStyle.auto(
                    lightScrim = colors.surface.toArgb(), darkScrim = colors.surface.toArgb(),
                    detectDarkMode = { dark },
                ),
            )
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}
