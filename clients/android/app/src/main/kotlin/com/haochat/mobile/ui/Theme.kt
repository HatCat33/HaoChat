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

// DingTalk / Feishu inspired crisp enterprise blue and cool neutral surfaces.
private val BrandBlue = Color(0xFF1677FF)
private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = Color(0xFF0E294D),
    secondary = Color(0xFF5C6F91),
    secondaryContainer = Color(0xFFE9EEF8),
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF191C21),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF191C21),
    surfaceVariant = Color(0xFFF2F3F5),
    onSurfaceVariant = Color(0xFF5B6370),
    outlineVariant = Color(0xFFE8EAEE),
    surfaceTint = Color(0xFF1677FF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F8FA),
    surfaceContainer = Color(0xFFF2F3F5),
    surfaceContainerHigh = Color(0xFFECEEF1),
    surfaceContainerHighest = Color(0xFFE4E8EE),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF8DC5FF),
    onPrimary = Color(0xFF082E73),
    primaryContainer = Color(0xFF23457E),
    onPrimaryContainer = Color(0xFFDCE5FF),
    secondary = Color(0xFFB3C5EA),
    secondaryContainer = Color(0xFF33445F),
    background = Color(0xFF151618),
    onBackground = Color(0xFFF1F2F4),
    surface = Color(0xFF202225),
    onSurface = Color(0xFFF1F2F4),
    surfaceVariant = Color(0xFF2C2F34),
    onSurfaceVariant = Color(0xFFBDC4CF),
    outlineVariant = Color(0xFF383D46),
    surfaceTint = Color(0xFF0088FE),
    surfaceContainerLowest = Color(0xFF101113),
    surfaceContainerLow = Color(0xFF1B1D20),
    surfaceContainer = Color(0xFF202225),
    surfaceContainerHigh = Color(0xFF27292E),
    surfaceContainerHighest = Color(0xFF2C2F34),
)

private val HaoChatTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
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
