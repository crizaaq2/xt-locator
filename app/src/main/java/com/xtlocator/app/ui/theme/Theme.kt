package com.xtlocator.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColors = darkColorScheme(
    primary = XtBlue,
    onPrimary = Color(0xFF06132E),
    primaryContainer = Color(0xFF1B3566),
    onPrimaryContainer = Color(0xFFD9E5FF),
    secondary = XtMint,
    onSecondary = Color(0xFF04231B),
    secondaryContainer = Color(0xFF123D33),
    onSecondaryContainer = Color(0xFFC9F7EA),
    tertiary = XtAmber,
    onTertiary = Color(0xFF2A1B00),
    error = XtRed,
    onError = Color(0xFF2B0505),
    background = XtInk,
    onBackground = Color(0xFFE8EDF9),
    surface = XtSurface,
    onSurface = Color(0xFFE8EDF9),
    surfaceVariant = XtSurfaceHigh,
    onSurfaceVariant = XtTextDim,
    outline = XtOutline,
    outlineVariant = Color(0xFF25314D),
    // Semantic status roles (spec Phase 1 tokens)
    tertiaryContainer = Color(0xFF3A2A00),
    onTertiaryContainer = Color(0xFFFFE2B0),
    errorContainer = Color(0xFF4A1515),
    onErrorContainer = Color(0xFFFFD9D9),
    surfaceContainerLowest = Color(0xFF090E1C),
    surfaceContainerLow = Color(0xFF101730),
    surfaceContainer = XtSurface,
    surfaceContainerHigh = XtSurfaceHigh,
    surfaceContainerHighest = Color(0xFF243052),
    scrim = Color(0xFF000000)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF2456B3),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E5FF),
    onPrimaryContainer = Color(0xFF06132E),
    secondary = Color(0xFF116B58),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC9F7EA),
    onSecondaryContainer = Color(0xFF04231B),
    tertiary = Color(0xFF7A5200),
    onTertiary = Color.White,
    error = Color(0xFFB3261E),
    onError = Color.White,
    background = Color(0xFFF7F9FE),
    onBackground = Color(0xFF141A26),
    surface = Color.White,
    onSurface = Color(0xFF141A26),
    surfaceVariant = Color(0xFFE7ECF7),
    onSurfaceVariant = Color(0xFF4A5570),
    outline = Color(0xFF9AA6C0),
    outlineVariant = Color(0xFFD5DCF0),
    // Semantic status roles (spec Phase 1 tokens)
    tertiaryContainer = Color(0xFFFFE7B8),
    onTertiaryContainer = Color(0xFF2A1B00),
    errorContainer = Color(0xFFFDDCDA),
    onErrorContainer = Color(0xFF410002),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F4FC),
    surfaceContainer = Color(0xFFF7F9FE),
    surfaceContainerHigh = Color(0xFFE7ECF7),
    surfaceContainerHighest = Color(0xFFDDE3F5),
    scrim = Color(0xFF000000)
)

@Composable
fun XTTheme(themeMode: String, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= 31 && themeMode == "system" && dark -> dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= 31 && themeMode == "system" && !dark -> dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(
        colorScheme = colors,
        typography = XtTypography,
        content = content
    )
}
