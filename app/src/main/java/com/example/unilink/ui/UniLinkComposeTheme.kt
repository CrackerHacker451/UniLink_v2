package com.example.unilink.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.example.unilink.utils.ThemeUtils

fun unilinkComposeColorScheme(selectedTheme: String): ColorScheme = when (selectedTheme) {
    ThemeUtils.THEME_WINTER -> darkColorScheme(
        primary = Color(0xFFD7C3B7),
        onPrimary = Color(0xFF1A1310),
        primaryContainer = Color(0xFF4A2C24),
        onPrimaryContainer = Color(0xFFF2ECE8),
        secondary = Color(0xFF9DB8B4),
        secondaryContainer = Color(0xFF261B17),
        onSecondaryContainer = Color(0xFFD8EDF3),
        background = Color(0xFF120D0B),
        surface = Color(0xFF1C1411),
        onSurface = Color(0xFFF2ECE8),
        surfaceVariant = Color(0xFF261B17),
        onSurfaceVariant = Color(0xFFB8A59B),
        outline = Color(0xFF5A4338),
        outlineVariant = Color(0xFF3A2822)
    )
    "Light" -> lightColorScheme(
        primary = Color(0xFF087B90),
        secondary = Color(0xFF6552A8),
        background = Color(0xFFF5F7FC),
        surface = Color.White,
        surfaceVariant = Color(0xFFE7EEF7)
    )
    else -> darkColorScheme(
        primary = Color(0xFF67E8F9),
        onPrimary = Color(0xFF073344),
        primaryContainer = Color(0xFF113A4B),
        onPrimaryContainer = Color(0xFFA5F3FC),
        secondary = Color(0xFFC4B5FD),
        secondaryContainer = Color(0xFF312650),
        onSecondaryContainer = Color(0xFFE9D5FF),
        background = Color(0xFF080F1E),
        surface = Color(0xFF101B2C),
        onSurface = Color(0xFFEAF1FC),
        surfaceVariant = Color(0xFF1B2A40),
        onSurfaceVariant = Color(0xFFB6C6DB),
        outline = Color(0xFF53647B),
        outlineVariant = Color(0xFF293A50)
    )
}
