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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val BrandBlue = Color(0xFF3267E3)
private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5ECFF),
    onPrimaryContainer = Color(0xFF17366F),
    secondary = Color(0xFF5371A8),
    secondaryContainer = Color(0xFFE3EBFB),
    background = Color(0xFFF4F6FA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEDF1F7),
    outlineVariant = Color(0xFFDCE2EC),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFABC3FF),
    onPrimary = Color(0xFF082E73),
    primaryContainer = Color(0xFF23457E),
    onPrimaryContainer = Color(0xFFDCE5FF),
    secondary = Color(0xFFB3C5EA),
    secondaryContainer = Color(0xFF33445F),
    background = Color(0xFF101318),
    surface = Color(0xFF191C22),
    surfaceVariant = Color(0xFF252A33),
    outlineVariant = Color(0xFF3C424D),
)

private val HaoChatTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
)

private val HaoChatShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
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
    MaterialTheme(
        colorScheme = colors,
        typography = HaoChatTypography,
        shapes = HaoChatShapes,
        content = content,
    )
}
