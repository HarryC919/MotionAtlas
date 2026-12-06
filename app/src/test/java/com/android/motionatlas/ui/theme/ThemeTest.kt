package com.android.motionatlas.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    @Test
    fun lightCoreColorsHaveReadableContrast() {
        assertContrast(LightColorScheme.primary, LightColorScheme.onPrimary)
        assertContrast(LightColorScheme.background, LightColorScheme.onBackground)
        assertContrast(LightColorScheme.surface, LightColorScheme.onSurface)
    }

    @Test
    fun darkCoreColorsHaveReadableContrast() {
        assertContrast(DarkColorScheme.primary, DarkColorScheme.onPrimary)
        assertContrast(DarkColorScheme.background, DarkColorScheme.onBackground)
        assertContrast(DarkColorScheme.surface, DarkColorScheme.onSurface)
    }

    private fun assertContrast(first: Color, second: Color) {
        val lighter = maxOf(first.luminance(), second.luminance())
        val darker = minOf(first.luminance(), second.luminance())
        val ratio = (lighter + 0.05f) / (darker + 0.05f)
        assertTrue("Expected contrast >= 4.5:1, was $ratio", ratio >= 4.5f)
    }
}
