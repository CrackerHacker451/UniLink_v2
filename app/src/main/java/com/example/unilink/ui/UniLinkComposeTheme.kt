package com.example.unilink.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Mirrors the classic XML themes; accent foregrounds use high-contrast colors.
private fun themedDark(background: Color, surface: Color, text: Color, secondaryText: Color,
    accent: Color, border: Color, variant: Color): ColorScheme = darkColorScheme(
    primary = accent, onPrimary = background,
    primaryContainer = variant, onPrimaryContainer = accent,
    secondary = secondaryText, onSecondary = background,
    secondaryContainer = variant, onSecondaryContainer = text,
    background = background, onBackground = text,
    surface = surface, onSurface = text,
    surfaceVariant = variant, onSurfaceVariant = secondaryText,
    outline = secondaryText, outlineVariant = border,
    inverseSurface = text, inverseOnSurface = background, inversePrimary = background
)

fun unilinkComposeColorScheme(selectedTheme: String): ColorScheme = when (selectedTheme) {
    "DarkOlive" -> themedDark(Color(0xFF000000), Color(0xFF08080A), Color(0xFFFFFFFF), Color(0xFF94A3B8), Color(0xFF90BD53), Color(0xFF1E1B4B), Color(0xFF121216))
    "Indigo" -> themedDark(Color(0xFF0B071E), Color(0xFF160F38), Color(0xFFFAF5FF), Color(0xFFD8B4FE), Color(0xFFC4B5FD), Color(0xFF2B1D59), Color(0xFF211944))
    "Teal" -> themedDark(Color(0xFF021A17), Color(0xFF0A2E2A), Color(0xFFF0FDF4), Color(0xFF86EFAC), Color(0xFF5EEAD4), Color(0xFF154843), Color(0xFF123F39))
    "Rose" -> themedDark(Color(0xFF180512), Color(0xFF2C0A22), Color(0xFFFDF2F8), Color(0xFFFBCFE8), Color(0xFFF9A8D4), Color(0xFF4A1239), Color(0xFF42132E))
    "Amber" -> themedDark(Color(0xFF170F03), Color(0xFF2A1B07), Color(0xFFFFFBEB), Color(0xFFFDE68A), Color(0xFFFBBF24), Color(0xFF4A310C), Color(0xFF39280E))
    "Winter" -> themedDark(Color(0xFF120D0B), Color(0xFF1C1411), Color(0xFFF2ECE8), Color(0xFFB8A59B), Color(0xFFD7C3B7), Color(0xFF5A4338), Color(0xFF261B17))
    "GlacierFrost" -> themedDark(Color(0xFF0A1420), Color(0xFF182939), Color(0xFFF2F8FC), Color(0xFFAFC5D3), Color(0xFF75E0CB), Color(0xFF658EAA), Color(0xFF203747))
    "Light" -> lightColorScheme(
        primary = Color(0xFF2563EB), onPrimary = Color.White,
        primaryContainer = Color(0xFFDBEAFE), onPrimaryContainer = Color(0xFF1E40AF),
        secondary = Color(0xFF475569), onSecondary = Color.White,
        secondaryContainer = Color(0xFFE2E8F0), onSecondaryContainer = Color(0xFF0F172A),
        background = Color(0xFFF8FAFC), onBackground = Color(0xFF0F172A),
        surface = Color.White, onSurface = Color(0xFF0F172A),
        surfaceVariant = Color(0xFFF1F5F9), onSurfaceVariant = Color(0xFF475569),
        outline = Color(0xFF64748B), outlineVariant = Color(0xFFE2E8F0)
    )
    else -> themedDark(Color(0xFF000000), Color(0xFF08080A), Color(0xFFFFFFFF), Color(0xFF94A3B8), Color(0xFF84CC16), Color(0xFF1E1B4B), Color(0xFF121216))
}
