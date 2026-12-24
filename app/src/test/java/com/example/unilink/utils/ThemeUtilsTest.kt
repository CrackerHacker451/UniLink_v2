package com.example.unilink.utils

import androidx.compose.ui.graphics.Color
import com.example.unilink.R
import com.example.unilink.ui.unilinkComposeColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeUtilsTest {
    @Test
    fun glacierIsSeparateAndUsesMatchingPalette() {
        assertEquals(R.style.Theme_UniLink_GlacierFrost, ThemeUtils.resolveThemeStyleRes(ThemeUtils.THEME_GLACIER))
        assertTrue(ThemeUtils.isDarkThemeName(ThemeUtils.THEME_GLACIER))
        val scheme = unilinkComposeColorScheme(ThemeUtils.THEME_GLACIER)
        assertEquals(Color(0xFF0A1420), scheme.background)
        assertEquals(Color(0xFF182939), scheme.surface)
        assertEquals(Color(0xFF75E0CB), scheme.primary)
    }

    @Test
    fun winterThemeResolvesWinterStyle() {
        assertEquals(R.style.Theme_UniLink_IceWinter, ThemeUtils.resolveThemeStyleRes("IceWinter"))
        assertEquals("Winter", ThemeUtils.THEME_WINTER)
        assertEquals(R.style.Theme_UniLink_Winter, ThemeUtils.resolveThemeStyleRes(ThemeUtils.THEME_WINTER))
        assertEquals(R.style.Theme_UniLink_DarkzMidnight, ThemeUtils.resolveThemeStyleRes("Unknown"))
    }

    @Test
    fun winterThemeUsesDarkSystemBars() {
        assertTrue(ThemeUtils.isDarkThemeName(ThemeUtils.THEME_WINTER))
        assertFalse(ThemeUtils.isDarkThemeName("Light"))
    }

    @Test
    fun composeColorSchemeUsesRustedIronWinterPalette() {
        val scheme = unilinkComposeColorScheme(ThemeUtils.THEME_WINTER)
        assertEquals(Color(0xFF120D0B), scheme.background)
        assertEquals(Color(0xFF1C1411), scheme.surface)
        assertEquals(Color(0xFFD7C3B7), scheme.primary)
    }
}
