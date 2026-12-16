package com.lanmanager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF4F46E5),        // Modern Electric Indigo (Tailwind indigo-600)
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEEF2FF), // Indigo-50
    onPrimaryContainer = Color(0xFF3730A3), // Indigo-800
    secondary = Color(0xFF0284C7),      // Deep Tech Cyan (Sky-600)
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0369A1),
    background = Color(0xFFF8FAFC),     // Tailwind slate-50
    onBackground = Color(0xFF0F172A),   // Tailwind slate-900
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9), // Tailwind slate-100
    onSurfaceVariant = Color(0xFF64748B),
    outline = Color(0xFFCBD5E1),        // Tailwind slate-300
    outlineVariant = Color(0xFFE2E8F0), // Tailwind slate-200
    error = Color(0xFFDC2626)           // Tailwind red-600
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF818CF8),        // Glowing Electric Indigo (Indigo-400)
    onPrimary = Color(0xFF0F172A),
    primaryContainer = Color(0xFF312E81), // Deep Indigo
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF38BDF8),      // Vibrant Cyan (Sky-400)
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF075985),
    onSecondaryContainer = Color(0xFFE0F2FE),
    background = Color(0xFF0B0F19),     // Deep Obsidian Navy
    onBackground = Color(0xFFF8FAFC),   // Tailwind slate-50
    surface = Color(0xFF111827),        // Tailwind slate-900
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E293B), // Tailwind slate-800
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF475569),        // Tailwind slate-600
    outlineVariant = Color(0xFF334155), // Tailwind slate-700
    error = Color(0xFFF87171)           // Tailwind red-400
)

object BrandTheme {
    val GradientStart = Color(0xFF4F46E5)
    val GradientEnd = Color(0xFF06B6D4)
    val DarkBottomBar = Color(0xFF0B0F19)
    val LightBottomBar = Color(0xFFFFFFFF)
}

@Composable
fun LanManagerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
