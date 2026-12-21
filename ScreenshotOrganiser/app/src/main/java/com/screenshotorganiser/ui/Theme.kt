package com.screenshotorganiser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Exact light-mode monochromatic tokens from Stitch DESIGN.md ("Screenshot Organiser").
 */
object StitchColors {
    val Primary = Color(0xFF111113)
    val OnPrimary = Color(0xFFFFFFFF)
    val PrimaryContainer = Color(0xFF27272A)
    val OnPrimaryContainer = Color(0xFFF4F4F5)

    val Secondary = Color(0xFF52525B)
    val OnSecondary = Color(0xFFFFFFFF)
    val SecondaryContainer = Color(0xFFE4E4E7)
    val OnSecondaryContainer = Color(0xFF18181B)

    val Tertiary = Color(0xFF18181B)
    val Error = Color(0xFFBA1A1A)
    val Success = Color(0xFF15803D)

    val Surface = Color(0xFFF5F5F7)
    val SurfaceContainerLowest = Color(0xFFFFFFFF)
    val SurfaceContainerLow = Color(0xFFEFEFF2)
    val SurfaceContainer = Color(0xFFE5E5EA)
    val SurfaceContainerHigh = Color(0xFFDCDCE2)

    val OnSurface = Color(0xFF111113)
    val OnSurfaceVariant = Color(0xFF52525B)
    val Outline = Color(0xFF71717A)
    val OutlineVariant = Color(0xFFE4E4E7)

    val InverseSurface = Color(0xFF141416)
    val InverseOnSurface = Color(0xFFFFFFFF)

    val GhostBorder = BorderStroke(1.dp, OutlineVariant)
}

private val StitchLightColorScheme = lightColorScheme(
    primary = StitchColors.Primary,
    onPrimary = StitchColors.OnPrimary,
    primaryContainer = StitchColors.PrimaryContainer,
    onPrimaryContainer = StitchColors.OnPrimaryContainer,
    secondary = StitchColors.Secondary,
    onSecondary = StitchColors.OnSecondary,
    secondaryContainer = StitchColors.SecondaryContainer,
    onSecondaryContainer = StitchColors.OnSecondaryContainer,
    tertiary = StitchColors.Tertiary,
    onTertiary = Color.White,
    error = StitchColors.Error,
    onError = Color.White,
    background = StitchColors.Surface,
    onBackground = StitchColors.OnSurface,
    surface = StitchColors.Surface,
    onSurface = StitchColors.OnSurface,
    surfaceVariant = StitchColors.SurfaceContainerLow,
    onSurfaceVariant = StitchColors.OnSurfaceVariant,
    outline = StitchColors.Outline,
    outlineVariant = StitchColors.OutlineVariant,
    inverseSurface = StitchColors.InverseSurface,
    inverseOnSurface = StitchColors.InverseOnSurface,
    inversePrimary = Color.White
)

private val StitchTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
        color = StitchColors.OnSurface
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.1).sp,
        color = StitchColors.OnSurface
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = StitchColors.OnSurface
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = StitchColors.OnSurface
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = StitchColors.OnSurface
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
        color = StitchColors.OnSurfaceVariant
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    )
)

val StitchMonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    color = StitchColors.OnSurfaceVariant
)

@Composable
fun StitchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StitchLightColorScheme,
        typography = StitchTypography,
        content = content
    )
}

