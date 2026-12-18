package com.serenity.vpn.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.serenity.vpn.core.model.ThemeMode

/**
 * Serene Design Code — concentric radii: 24.dp outer, 16.dp inner, 10.dp small, CircleShape capsules.
 */
object SereneShapes {
    val Outer = RoundedCornerShape(24.dp)
    val Inner = RoundedCornerShape(16.dp)
    val Small = RoundedCornerShape(10.dp)
    val Capsule = CircleShape
}

@Immutable
data class SerenePalette(
    val isDark: Boolean,
    val background: Color,
    val surfaceGlass: Color,
    val surfaceElevated: Color,
    val rimTop: Color,
    val rimBottom: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSoft: Color,
    val connected: Color,
    val warning: Color,
    val glow: Color,
)

private val DarkPalette = SerenePalette(
    isDark = true,
    background = Color(0xFF0A0C10),
    surfaceGlass = Color(0xCC161A22),
    surfaceElevated = Color(0xE6202632),
    rimTop = Color(0x40FFFFFF),
    rimBottom = Color(0x0DFFFFFF),
    textPrimary = Color(0xFFF3F5F8),
    textSecondary = Color(0xFF939BA8),
    accent = Color(0xFF6EA8FF),
    accentSoft = Color(0x286EA8FF),
    connected = Color(0xFF4CD495),
    warning = Color(0xFFFFB454),
    glow = Color.White,
)

private val LightPalette = SerenePalette(
    isDark = false,
    background = Color(0xFFF2F4F8),
    surfaceGlass = Color(0xD9FFFFFF),
    surfaceElevated = Color(0xF2FFFFFF),
    rimTop = Color(0xFFFFFFFF),
    rimBottom = Color(0x1F0F172A),
    textPrimary = Color(0xFF101318),
    textSecondary = Color(0xFF646E7E),
    accent = Color(0xFF2B75F5),
    accentSoft = Color(0x1E2B75F5),
    connected = Color(0xFF16A36A),
    warning = Color(0xFFD97706),
    glow = Color(0xFF2B75F5),
)

val LocalSerenePalette = staticCompositionLocalOf { DarkPalette }

private val SereneTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.2).sp,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.15).sp,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.2).sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.1).sp,
    ),
)

@Composable
fun SerenityTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.AUTO -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val palette = if (useDark) DarkPalette else LightPalette
    val colorScheme = if (useDark) {
        darkColorScheme(
            background = palette.background,
            surface = palette.surfaceGlass,
            primary = palette.accent,
            onPrimary = Color(0xFF061326),
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
        )
    } else {
        lightColorScheme(
            background = palette.background,
            surface = palette.surfaceGlass,
            primary = palette.accent,
            onPrimary = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
        )
    }

    CompositionLocalProvider(LocalSerenePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SereneTypography,
            content = content,
        )
    }
}
