package com.android.motionatlas.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

internal val DarkColorScheme = darkColorScheme(
    primary = InstrumentPrimaryDark,
    onPrimary = Color(0xFF001D6C),
    primaryContainer = Color(0xFF0F3A8A),
    onPrimaryContainer = Color(0xFFD0E2FF),
    secondary = Color(0xFFA6C8FF),
    onSecondary = Color(0xFF001D6C),
    secondaryContainer = Color(0xFF1F2B40),
    onSecondaryContainer = Color(0xFFD0E2FF),
    tertiary = SuccessDark,
    onTertiary = OnSuccessDark,
    tertiaryContainer = SuccessContainerDark,
    onTertiaryContainer = OnSuccessContainerDark,
    background = InstrumentBackgroundDark,
    onBackground = InstrumentTextDark,
    surface = InstrumentSurfaceDark,
    onSurface = InstrumentTextDark,
    surfaceVariant = Color(0xFF262626),
    onSurfaceVariant = InstrumentSecondaryDark,
    surfaceContainerLowest = Color(0xFF0B0B0B),
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF202020),
    surfaceContainerHigh = Color(0xFF292929),
    surfaceContainerHighest = Color(0xFF333333),
    surfaceTint = InstrumentPrimaryDark,
    outline = Color(0xFF6F6F6F),
    outlineVariant = InstrumentOutlineDark,
    inverseSurface = Color(0xFFF4F4F4),
    inverseOnSurface = Color(0xFF161616),
    inversePrimary = Color(0xFF0F62FE),
)

internal val LightColorScheme = lightColorScheme(
    primary = InstrumentPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4EFF0),
    onPrimaryContainer = Color(0xFF102F33),
    secondary = Color(0xFF476568),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0EBE9),
    onSecondaryContainer = Color(0xFF203735),
    tertiary = SuccessLight,
    onTertiary = OnSuccessLight,
    tertiaryContainer = SuccessContainerLight,
    onTertiaryContainer = OnSuccessContainerLight,
    background = InstrumentBackgroundLight,
    onBackground = InstrumentTextLight,
    surface = InstrumentSurfaceLight,
    onSurface = InstrumentTextLight,
    surfaceVariant = Color(0xFFE7EEEB),
    onSurfaceVariant = InstrumentSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F5F3),
    surfaceContainer = Color(0xFFEBF1EF),
    surfaceContainerHigh = Color(0xFFE4ECE9),
    surfaceContainerHighest = Color(0xFFDCE5E2),
    outline = Color(0xFF71817C),
    outlineVariant = InstrumentOutlineLight,
)

/**
 * Whether the app is drawn dark. It follows the Appearance setting, so UI code reads this
 * instead of isSystemInDarkTheme(), which reports only the device setting.
 */
internal val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun MotionAtlasTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}
