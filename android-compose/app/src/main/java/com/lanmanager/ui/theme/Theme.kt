package com.lanmanager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF4338CA),            // Deep Royal Indigo
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEEF2FF),   // Soft Indigo Tint
    onPrimaryContainer = Color(0xFF312E81), // High-contrast Indigo Ink
    secondary = Color(0xFF0284C7),          // Telecom Sky Blue
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFF0891B2),           // Cyan Accent
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCFFAFE),
    onTertiaryContainer = Color(0xFF164E63),
    background = Color(0xFFF3F5FA),         // Crisp Cool Alabaster Canvas
    onBackground = Color(0xFF0F172A),       // Obsidian Slate Ink
    surface = Color(0xFFFFFFFF),            // Pure Elevated Card Surface
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFECEFF6),     // Subtle Structural Surface
    onSurfaceVariant = Color(0xFF475569),   // Balanced Secondary Ink
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),     // Crisp Hairline Border
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF818CF8),            // Luminous Indigo
    onPrimary = Color(0xFF0B0F1A),
    primaryContainer = Color(0xFF28265E),   // Rich Deep Indigo Container
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF38BDF8),          // Vibrant Sky Cyan
    onSecondary = Color(0xFF071928),
    secondaryContainer = Color(0xFF0C3A57),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = Color(0xFF22D3EE),           // Crisp Fiber Cyan
    onTertiary = Color(0xFF05232B),
    tertiaryContainer = Color(0xFF0F3D4A),
    onTertiaryContainer = Color(0xFFCFFAFE),
    background = Color(0xFF070C17),         // Deep Midnight Obsidian
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF101829),            // Elevated Night Slate
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1A243A),     // Secondary Structural Slate
    onSurfaceVariant = Color(0xFF94A3B8),   // Readable Muted Ink
    outline = Color(0xFF3B4B66),
    outlineVariant = Color(0xFF22304A),     // Crisp Dark Hairline
    error = Color(0xFFF87171),
    onError = Color(0xFF2A0A0A),
    errorContainer = Color(0xFF45161B),
    onErrorContainer = Color(0xFFFECACA)
)

/**
 * Refined Arabic-friendly typography scale with generous line heights
 * to prevent vertical clipping of Arabic glyphs and diacritics.
 */
private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 27.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 15.5.sp,
        lineHeight = 23.sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 15.sp
    )
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

/**
 * Semantic dark/light-aware token set shared across all screens of «شبكتي».
 */
data class SemanticColors(
    val isDark: Boolean,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningBorder: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val accentPurple: Color,
    val navBarContainer: Color,
    val navBarBorder: Color,
    val navBarSelectedContent: Color,
    val navBarUnselectedContent: Color,
    val navBarIndicator: Color,
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color
)

private val LightSemanticColors = SemanticColors(
    isDark = false,
    success = Color(0xFF059669),
    successContainer = Color(0xFFECFDF5),
    onSuccessContainer = Color(0xFF065F46),
    warning = Color(0xFFD97706),
    warningContainer = Color(0xFFFFFBEB),
    onWarningContainer = Color(0xFF92400E),
    warningBorder = Color(0xFFFDE68A),
    danger = Color(0xFFDC2626),
    dangerContainer = Color(0xFFFEF2F2),
    onDangerContainer = Color(0xFF991B1B),
    info = Color(0xFF0284C7),
    infoContainer = Color(0xFFF0F9FF),
    onInfoContainer = Color(0xFF075985),
    accentPurple = Color(0xFF7C3AED),
    navBarContainer = Color(0xFFFFFFFF),
    navBarBorder = Color(0xFFE2E8F0),
    navBarSelectedContent = Color(0xFF4338CA),
    navBarUnselectedContent = Color(0xFF64748B),
    navBarIndicator = Color(0xFFEEF2FF),
    heroStart = Color(0xFF1E1B4B),
    heroMid = Color(0xFF3730A3),
    heroEnd = Color(0xFF0369A1)
)

private val DarkSemanticColors = SemanticColors(
    isDark = true,
    success = Color(0xFF34D399),
    successContainer = Color(0xFF0A2E22),
    onSuccessContainer = Color(0xFFA7F3D0),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF2D2109),
    onWarningContainer = Color(0xFFFDE68A),
    warningBorder = Color(0xFF78350F),
    danger = Color(0xFFF87171),
    dangerContainer = Color(0xFF331418),
    onDangerContainer = Color(0xFFFECACA),
    info = Color(0xFF38BDF8),
    infoContainer = Color(0xFF0A2538),
    onInfoContainer = Color(0xFFBAE6FD),
    accentPurple = Color(0xFFA78BFA),
    navBarContainer = Color(0xFF0B1120),
    navBarBorder = Color(0xFF1E2B42),
    navBarSelectedContent = Color(0xFF818CF8),
    navBarUnselectedContent = Color(0xFF7E8FA8),
    navBarIndicator = Color(0xFF1E2952),
    heroStart = Color(0xFF0F172A),
    heroMid = Color(0xFF1E1B4B),
    heroEnd = Color(0xFF0C3A57)
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

object BrandTheme {
    val GradientStart = Color(0xFF4338CA)
    val GradientMid = Color(0xFF2563EB)
    val GradientEnd = Color(0xFF06B6D4)
    val DarkBottomBar = Color(0xFF0B1120)
    val LightBottomBar = Color(0xFFFFFFFF)

    val brandGradient: Brush
        get() = Brush.linearGradient(listOf(GradientStart, GradientEnd))

    val colors: SemanticColors
        @Composable get() = LocalSemanticColors.current
}

@Composable
fun LanManagerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val semantic = if (darkTheme) DarkSemanticColors else LightSemanticColors
    CompositionLocalProvider(LocalSemanticColors provides semantic) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
