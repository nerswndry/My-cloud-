package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val MyCloudDarkScheme = darkColorScheme(
    primary = EmeraldDark,
    onPrimary = Color(0xFF00291B),
    primaryContainer = EmeraldDarkContainer,
    onPrimaryContainer = EmeraldDarkOnContainer,
    secondary = SkyBlueDark,
    onSecondary = Color(0xFF002040),
    secondaryContainer = SkyBlueDarkContainer,
    onSecondaryContainer = SkyBlueDarkOnContainer,
    tertiary = AmberDark,
    onTertiary = Color(0xFF2B1800),
    tertiaryContainer = AmberDarkContainer,
    onTertiaryContainer = Color(0xFFFDE68A),
    background = ObsidianBg,
    onBackground = ObsidianText,
    surface = ObsidianSurface,
    onSurface = ObsidianText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianTextMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF24403A),
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1B302C),
    error = CoralDark,
    onError = Color(0xFF3E0A0A),
    errorContainer = CoralDarkContainer,
    onErrorContainer = Color(0xFFFECACA),
)

private val MyCloudLightScheme = lightColorScheme(
    primary = EmeraldLight,
    onPrimary = Color.White,
    primaryContainer = EmeraldLightContainer,
    onPrimaryContainer = EmeraldLightOnContainer,
    secondary = SkyBlueLight,
    onSecondary = Color.White,
    secondaryContainer = SkyBlueLightContainer,
    onSecondaryContainer = SkyBlueLightOnContainer,
    tertiary = AmberLight,
    onTertiary = Color.White,
    tertiaryContainer = AmberLightContainer,
    onTertiaryContainer = Color(0xFF451A03),
    background = AiryBg,
    onBackground = NavyText,
    surface = AirySurface,
    onSurface = NavyText,
    surfaceVariant = AirySurfaceHigh,
    onSurfaceVariant = SlateTextMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = AirySurface,
    surfaceContainer = AirySurface,
    surfaceContainerHigh = AirySurfaceHigh,
    surfaceContainerHighest = AirySurfaceHighest,
    outline = AiryBorder,
    outlineVariant = Color(0xFFE5F2ED),
    error = CoralLight,
    onError = Color.White,
    errorContainer = CoralLightContainer,
    onErrorContainer = Color(0xFF7F1D1D),
)

val MyCloudShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun MyCloudTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (isDark) MyCloudDarkScheme else MyCloudLightScheme,
        typography = MyCloudTypography,
        shapes = MyCloudShapes,
        content = content,
    )
}
