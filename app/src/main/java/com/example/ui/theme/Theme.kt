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
import com.example.data.preferences.AppThemeMode

private val PlayMeDarkColorScheme = darkColorScheme(
    primary = VsBluePrimary,
    onPrimary = Color(0xFF001733),
    primaryContainer = VsBlueContainer,
    onPrimaryContainer = VsBlueOnContainer,
    secondary = VsTealSecondary,
    onSecondary = Color(0xFF00201A),
    secondaryContainer = VsTealContainer,
    onSecondaryContainer = VsTealOnContainer,
    tertiary = VsAmberTertiary,
    onTertiary = Color(0xFF23230A),
    tertiaryContainer = VsRedContainer,
    onTertiaryContainer = VsRedOnContainer,
    background = TrueBlackBg,
    onBackground = TextPrimaryDark,
    surface = VsDarkSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = VsDarkSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLow = VsDarkSurface,
    surfaceContainer = VsDarkSurfaceElevated,
    surfaceContainerHigh = VsDarkSurfaceHighest,
    outline = VsDarkOutline,
    outlineVariant = VsDarkOutlineVariant,
    error = VsRedError,
    onError = Color(0xFF2B0004)
)

private val PlayMeLightColorScheme = lightColorScheme(
    primary = BlueLightPrimary,
    onPrimary = Color.White,
    primaryContainer = BlueLightContainer,
    onPrimaryContainer = Color(0xFF001D3D),
    secondary = TealLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = TealLightContainer,
    onSecondaryContainer = Color(0xFF00201A),
    tertiary = Color(0xFFC63636),
    onTertiary = Color.White,
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainer = LightSurfaceVariant,
    outline = LightOutline,
    outlineVariant = Color(0xFFE0E5EE)
)

val PlayMeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun PlayMeTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) PlayMeDarkColorScheme else PlayMeLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VeloTypography,
        shapes = PlayMeShapes,
        content = content
    )
}
