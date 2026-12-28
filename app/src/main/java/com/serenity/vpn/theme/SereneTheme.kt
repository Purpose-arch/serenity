package com.serenity.vpn.theme

import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.serenity.vpn.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.serenity.vpn.core.model.ThemeMode
import com.serenity.vpn.core.model.ThemePreset

/**
 * Unified Design Law for Serenity — combines Apple HIG (iOS 26 Liquid Glass)
 * concentric geometry and Material 3 Expressive 4.dp spatial grid.
 *
 * Every screen, card, header, row, modal, and bottom-bar clearance reads from here
 * so zero arbitrary magic numbers drift across the app.
 */
object SereneTokens {
    // 4.dp spatial grid
    val Space4 = 4.dp
    val Space8 = 8.dp
    val Space12 = 12.dp
    val Space16 = 16.dp
    val Space20 = 20.dp
    val Space24 = 24.dp

    // Screen layout law (identical on every tab)
    val ScreenPaddingH = 16.dp
    val ScreenPaddingTop = 16.dp
    val HeaderHeight = 50.dp
    val HeaderTitleInset = 4.dp
    val SectionGap = 16.dp
    val ItemGap = 12.dp
    val GroupGap = 3.dp

    // Floating Liquid Glass bottom bar geometry tokens (matches ScreenPaddingH width)
    val BottomBarHeight = 62.dp
    val BottomBarMarginH = ScreenPaddingH
    val BottomBarMarginV = 12.dp
    val BottomBarPadding = 4.dp
    val BottomBarClearance = BottomBarHeight + BottomBarMarginV * 2 + Space12

    // Matte content card / row law
    val CardPadding = 14.dp
    val CardInnerGap = 10.dp
    val RowPaddingH = 14.dp
    val RowPaddingV = 12.dp
    val RowMinHeight = 48.dp
    val ProgressBarHeight = 6.dp

    // Modal / dialog law — unified v3 Liquid Glass density (28dp outer / 20dp pad / 14dp gap)
    val DialogMarginH = 14.dp
    val DialogPadding = 20.dp
    val DialogGap = 14.dp
    val DialogRadius = 28.dp

    // Controls & icons (Apple HIG 44.dp minimum touch target)
    val IconButtonSize = 44.dp
    val SegmentedHeight = 44.dp
    val SegmentedCompactHeight = 40.dp
    val IconNav = 28.dp
    val IconRow = 23.dp
    val IconInline = 19.dp
    val PillPaddingH = 14.dp
    val PillPaddingV = 8.dp
    val BadgePaddingH = 10.dp
    val BadgePaddingV = 4.dp

    // Home power orb law
    val OrbStageSize = 264.dp
    val OrbGlowSize = 208.dp
    val OrbButtonSize = 176.dp
    val OrbIconSize = 64.dp

    /** Concentric inner radius law: R_inner = max(minRadius, R_outer - padding). */
    fun concentric(outer: Dp, padding: Dp, minRadius: Dp = 8.dp): Dp =
        (outer - padding).coerceAtLeast(minRadius)
}

/**
 * Serene Design Code — concentric radii ported directly from SereneType:
 * 24.dp outer, 16.dp inner, 10.dp small, 6.dp inner group corners, 3.dp gap.
 */
object SereneShapes {
    val OuterRadius = 24.dp
    val InnerRadius = 16.dp
    val SmallRadius = 10.dp
    val GroupInnerRadius = 6.dp
    val GroupGap = SereneTokens.GroupGap

    val Modal = RoundedCornerShape(SereneTokens.DialogRadius)
    val Outer = RoundedCornerShape(OuterRadius)
    val Inner = RoundedCornerShape(InnerRadius)
    val Small = RoundedCornerShape(SmallRadius)
    val Capsule = CircleShape

    private val DefaultGroupSingle: Shape = RoundedCornerShape(OuterRadius)
    private val DefaultGroupFirst: Shape = RoundedCornerShape(
        topStart = OuterRadius,
        topEnd = OuterRadius,
        bottomStart = GroupInnerRadius,
        bottomEnd = GroupInnerRadius,
    )
    private val DefaultGroupLast: Shape = RoundedCornerShape(
        topStart = GroupInnerRadius,
        topEnd = GroupInnerRadius,
        bottomStart = OuterRadius,
        bottomEnd = OuterRadius,
    )
    private val DefaultGroupMiddle: Shape = RoundedCornerShape(GroupInnerRadius)

    fun expressiveGroupShape(
        index: Int,
        count: Int,
        outer: Dp = OuterRadius,
        inner: Dp = GroupInnerRadius,
    ): Shape {
        if (outer == OuterRadius && inner == GroupInnerRadius) {
            return when {
                count <= 1 -> DefaultGroupSingle
                index == 0 -> DefaultGroupFirst
                index == count - 1 -> DefaultGroupLast
                else -> DefaultGroupMiddle
            }
        }
        return when {
            count <= 1 -> RoundedCornerShape(outer)
            index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
            index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
            else -> RoundedCornerShape(inner)
        }
    }
}

@Immutable
data class SerenePalette(
    val isDark: Boolean,
    val background: Color,
    val surfaceGlass: Color,
    val surfaceRow: Color,
    val surfaceSubtle: Color,
    val surfaceElevated: Color,
    val rimTop: Color,
    val rimBottom: Color,
    val specularLine: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSoft: Color,
    val connected: Color,
    val warning: Color,
    val danger: Color,
    val glow: Color,
)

/**
 * Resolves exact SereneType color palettes for every [ThemePreset] and brightness.
 */
fun resolveSerenePalette(
    context: Context,
    preset: ThemePreset,
    dark: Boolean,
): SerenePalette = when (preset) {
    ThemePreset.IOS_CLASSIC -> iosClassicPalette(dark)
    ThemePreset.IOS_26_GLASS -> ios26GlassPalette(dark)
    ThemePreset.GRAPHITE -> graphitePalette()
    ThemePreset.MATERIAL_YOU -> materialYouPalette(context, dark)
    ThemePreset.OLED_PURE -> oledPurePalette()
}

private fun iosClassicPalette(dark: Boolean): SerenePalette = if (dark) {
    SerenePalette(
        isDark = true,
        background = Color(0xFF1C1C1E),
        surfaceGlass = Color(0xD92C2C2E),
        surfaceRow = Color(0xFF2C2C2E),
        surfaceSubtle = Color(0xFF3A3A3C),
        surfaceElevated = Color(0xFF2C2C2E),
        rimTop = Color(0x21FFFFFF),
        rimBottom = Color(0x08FFFFFF),
        specularLine = Color(0x28FFFFFF),
        textPrimary = Color(0xFFE5E7EB),
        textSecondary = Color(0xFFEBEBF5).copy(alpha = 0.65f),
        accent = Color(0xFF409CFF),
        accentSoft = Color(0x28409CFF),
        connected = Color(0xFF30D158),
        warning = Color(0xFFFFD60A),
        danger = Color(0xFFFF453A),
        glow = Color.White,
    )
} else {
    SerenePalette(
        isDark = false,
        background = Color(0xFFF2F2F7),
        surfaceGlass = Color(0xE6FFFFFF),
        surfaceRow = Color(0xFFFFFFFF),
        surfaceSubtle = Color(0xFFE5E5EA),
        surfaceElevated = Color(0xFFFFFFFF),
        rimTop = Color(0x14000000),
        rimBottom = Color(0x0A000000),
        specularLine = Color(0xAAFFFFFF),
        textPrimary = Color(0xFF000000),
        textSecondary = Color(0xFF3C3C43).copy(alpha = 0.66f),
        accent = Color(0xFF007AFF),
        accentSoft = Color(0x1F007AFF),
        connected = Color(0xFF34C759),
        warning = Color(0xFFFF9500),
        danger = Color(0xFFFF3B30),
        glow = Color(0xFF007AFF),
    )
}

private fun ios26GlassPalette(dark: Boolean): SerenePalette = if (dark) {
    SerenePalette(
        isDark = true,
        background = Color(0xFF121114),
        surfaceGlass = Color(0xEA1D1C22),
        surfaceRow = Color(0xFF1D1C22),
        surfaceSubtle = Color(0xFF26242D),
        surfaceElevated = Color(0xFC1D1C22),
        rimTop = Color(0x1CFFFFFF),
        rimBottom = Color(0x08FFFFFF),
        specularLine = Color(0x30CFC4FF),
        textPrimary = Color(0xFFF4F3F7),
        textSecondary = Color(0xFFB7B3C2),
        accent = Color(0xFFCFC4FF),
        accentSoft = Color(0x26CFC4FF),
        connected = Color(0xFF71E39B),
        warning = Color(0xFFF8C66E),
        danger = Color(0xFFFF7E75),
        glow = Color(0xFFCFC4FF),
    )
} else {
    SerenePalette(
        isDark = false,
        background = Color(0xFFEAECEF),
        surfaceGlass = Color(0xDEFFFFFF),
        surfaceRow = Color(0xFFFFFFFF),
        surfaceSubtle = Color(0xFFE0E3EB),
        surfaceElevated = Color(0xF5FFFFFF),
        rimTop = Color(0xCCFFFFFF),
        rimBottom = Color(0x140F172A),
        specularLine = Color(0xE6FFFFFF),
        textPrimary = Color(0xFF0D0F14),
        textSecondary = Color(0xFF3C3C43).copy(alpha = 0.72f),
        accent = Color(0xFF007AFF),
        accentSoft = Color(0x1F007AFF),
        connected = Color(0xFF16A36A),
        warning = Color(0xFFD97706),
        danger = Color(0xFFE5484D),
        glow = Color(0xFF007AFF),
    )
}

private fun graphitePalette(): SerenePalette = SerenePalette(
    isDark = true,
    background = Color(0xFF18191C),
    surfaceGlass = Color(0xDC2C2C2E),
    surfaceRow = Color(0xFF262629),
    surfaceSubtle = Color(0xFF343438),
    surfaceElevated = Color(0xFF2C2C2E),
    rimTop = Color(0x21FFFFFF),
    rimBottom = Color(0x08FFFFFF),
    specularLine = Color(0x33FFFFFF),
    textPrimary = Color(0xFFE5E7EB),
    textSecondary = Color(0xFFD1D1D6).copy(alpha = 0.74f),
    accent = Color(0xFF409CFF),
    accentSoft = Color(0x28409CFF),
    connected = Color(0xFF30D158),
    warning = Color(0xFFFFD60A),
    danger = Color(0xFFFF453A),
    glow = Color.White,
)

private fun oledPurePalette(): SerenePalette = SerenePalette(
    isDark = true,
    background = Color(0xFF000000),
    surfaceGlass = Color(0xF0141317),
    surfaceRow = Color(0xFF141317),
    surfaceSubtle = Color(0xFF1D1C22),
    surfaceElevated = Color(0xFC141317),
    rimTop = Color(0x24FFFFFF),
    rimBottom = Color(0x0DFFFFFF),
    specularLine = Color(0x30CFC4FF),
    textPrimary = Color(0xFFF4F3F7),
    textSecondary = Color(0xFFB7B3C2),
    accent = Color(0xFFCFC4FF),
    accentSoft = Color(0x26CFC4FF),
    connected = Color(0xFF71E39B),
    warning = Color(0xFFF8C66E),
    danger = Color(0xFFFF7E75),
    glow = Color(0xFFCFC4FF),
)

private fun materialYouPalette(context: Context, dark: Boolean): SerenePalette {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return iosClassicPalette(dark)
    val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val bg = if (dark) {
        lerp(scheme.surfaceContainerLow, scheme.primaryContainer, 0.16f)
    } else {
        lerp(scheme.surfaceContainer, scheme.primaryContainer, 0.10f)
    }
    val row = if (dark) {
        lerp(scheme.surfaceContainerHigh, scheme.secondaryContainer, 0.22f)
    } else {
        lerp(scheme.surfaceContainerLowest, scheme.primaryContainer, 0.04f)
    }
    val subtle = if (dark) {
        lerp(scheme.surfaceContainerHighest, scheme.primaryContainer, 0.20f)
    } else {
        lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.08f)
    }
    return SerenePalette(
        isDark = dark,
        background = bg,
        surfaceGlass = row.copy(alpha = if (dark) 0.88f else 0.92f),
        surfaceRow = row,
        surfaceSubtle = subtle,
        surfaceElevated = if (dark) lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.18f) else scheme.surfaceContainerLowest,
        rimTop = scheme.outlineVariant.copy(alpha = if (dark) 0.34f else 0.38f),
        rimBottom = scheme.outlineVariant.copy(alpha = 0.10f),
        specularLine = scheme.outlineVariant.copy(alpha = 0.55f),
        textPrimary = scheme.onSurface,
        textSecondary = scheme.onSurfaceVariant,
        accent = scheme.primary,
        accentSoft = scheme.primary.copy(alpha = 0.20f),
        connected = if (dark) Color(0xFF34D399) else Color(0xFF16A36A),
        warning = if (dark) Color(0xFFFBBF24) else Color(0xFFD97706),
        danger = scheme.error,
        glow = scheme.primary,
    )
}

val LocalSerenePalette = staticCompositionLocalOf { ios26GlassPalette(dark = true) }

val SereneUiFontFamily: FontFamily = FontFamily(
    Font(R.font.geologica_regular, FontWeight.Normal),
    Font(R.font.geologica_medium, FontWeight.Medium),
    Font(R.font.geologica_semibold, FontWeight.SemiBold),
)

val SereneMonoFontFamily: FontFamily = FontFamily(
    Font(R.font.geist_mono_regular, FontWeight.Normal),
    Font(R.font.geist_mono_medium, FontWeight.Medium),
    Font(R.font.geist_mono_medium, FontWeight.SemiBold),
    Font(R.font.geist_mono_medium, FontWeight.Bold),
)

private val SereneTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 27.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.55).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 20.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 16.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 13.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.14.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.14.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = SereneUiFontFamily,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.16.sp,
        fontFeatureSettings = "tnum",
    ),
)

@Composable
fun SerenityTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    themePreset: ThemePreset = ThemePreset.IOS_26_GLASS,
    liquidGlassEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    com.serenity.vpn.ui.components.SereneGlassState.enabled = liquidGlassEnabled
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themePreset) {
        ThemePreset.GRAPHITE, ThemePreset.OLED_PURE -> true
        else -> when (themeMode) {
            ThemeMode.AUTO -> systemDark
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
        }
    }
    androidx.compose.runtime.LaunchedEffect(useDark, view, context) {
        if (!view.isInEditMode) {
            val window = (context as? android.app.Activity)?.window
            if (window != null) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }
    val targetPalette = remember(context, themePreset, useDark) {
        resolveSerenePalette(context, themePreset, useDark)
    }
    val reducedMotion = com.serenity.vpn.ui.components.rememberPrefersReducedMotion()
    val palette = if (reducedMotion) {
        targetPalette
    } else {
        val paletteSpring = remember { spring<Color>(dampingRatio = 0.88f, stiffness = 280f) }
        val animBg = animateColorAsState(targetPalette.background, paletteSpring, label = "PaletteBg").value
        val animGlass = animateColorAsState(targetPalette.surfaceGlass, paletteSpring, label = "PaletteGlass").value
        val animRow = animateColorAsState(targetPalette.surfaceRow, paletteSpring, label = "PaletteRow").value
        val animSubtle = animateColorAsState(targetPalette.surfaceSubtle, paletteSpring, label = "PaletteSubtle").value
        val animElevated = animateColorAsState(targetPalette.surfaceElevated, paletteSpring, label = "PaletteElevated").value
        val animRimTop = animateColorAsState(targetPalette.rimTop, paletteSpring, label = "PaletteRimTop").value
        val animRimBottom = animateColorAsState(targetPalette.rimBottom, paletteSpring, label = "PaletteRimBottom").value
        val animSpecular = animateColorAsState(targetPalette.specularLine, paletteSpring, label = "PaletteSpecular").value
        val animTextPrimary = animateColorAsState(targetPalette.textPrimary, paletteSpring, label = "PaletteTextPrimary").value
        val animTextSecondary = animateColorAsState(targetPalette.textSecondary, paletteSpring, label = "PaletteTextSecondary").value
        val animAccent = animateColorAsState(targetPalette.accent, paletteSpring, label = "PaletteAccent").value
        val animAccentSoft = animateColorAsState(targetPalette.accentSoft, paletteSpring, label = "PaletteAccentSoft").value
        val animConnected = animateColorAsState(targetPalette.connected, paletteSpring, label = "PaletteConnected").value
        val animWarning = animateColorAsState(targetPalette.warning, paletteSpring, label = "PaletteWarning").value
        val animDanger = animateColorAsState(targetPalette.danger, paletteSpring, label = "PaletteDanger").value
        val animGlow = animateColorAsState(targetPalette.glow, paletteSpring, label = "PaletteGlow").value
        SerenePalette(
            isDark = targetPalette.isDark,
            background = animBg,
            surfaceGlass = animGlass,
            surfaceRow = animRow,
            surfaceSubtle = animSubtle,
            surfaceElevated = animElevated,
            rimTop = animRimTop,
            rimBottom = animRimBottom,
            specularLine = animSpecular,
            textPrimary = animTextPrimary,
            textSecondary = animTextSecondary,
            accent = animAccent,
            accentSoft = animAccentSoft,
            connected = animConnected,
            warning = animWarning,
            danger = animDanger,
            glow = animGlow,
        )
    }
    val colorScheme = remember(palette, useDark) {
        if (useDark) {
            darkColorScheme(
                background = palette.background,
                surface = palette.surfaceRow,
                primary = palette.accent,
                onPrimary = Color.White,
                onBackground = palette.textPrimary,
                onSurface = palette.textPrimary,
            )
        } else {
            lightColorScheme(
                background = palette.background,
                surface = palette.surfaceRow,
                primary = palette.accent,
                onPrimary = Color.White,
                onBackground = palette.textPrimary,
                onSurface = palette.textPrimary,
            )
        }
    }

    CompositionLocalProvider(LocalSerenePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SereneTypography,
            content = content,
        )
    }
}
