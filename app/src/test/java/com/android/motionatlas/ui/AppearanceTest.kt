package com.android.motionatlas.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AppearanceTest {
    @Test
    fun systemFollowsTheDeviceWhileLightAndDarkOverrideIt() {
        assertEquals(listOf(false, true), listOf(false, true).map(Appearance.SYSTEM::isDark))
        assertEquals(listOf(false, false), listOf(false, true).map(Appearance.LIGHT::isDark))
        assertEquals(listOf(true, true), listOf(false, true).map(Appearance.DARK::isDark))
    }
}
