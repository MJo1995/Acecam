package com.acecam.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object AceColors {
    val Background = Color(0xFF09090B)
    val Surface = Color(0xFF131317)
    val SurfaceElevated = Color(0xFF1B1B21)
    val Border = Color(0xFF272730)
    val TextPrimary = Color(0xFFF4F4F5)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF71717A)
    val RecordRed = Color(0xFFEF4444)
    val RecordRedSoft = Color(0x29EF4444)
    val SuccessGreen = Color(0xFF10B981)
    val AmberFlash = Color(0xFFF59E0B)
}

private val AceDarkColorScheme = darkColorScheme(
    primary = AceColors.TextPrimary,
    onPrimary = AceColors.Background,
    secondary = AceColors.RecordRed,
    onSecondary = Color.White,
    background = AceColors.Background,
    onBackground = AceColors.TextPrimary,
    surface = AceColors.Surface,
    onSurface = AceColors.TextPrimary,
    surfaceVariant = AceColors.SurfaceElevated,
    onSurfaceVariant = AceColors.TextSecondary,
    outline = AceColors.Border,
    error = AceColors.RecordRed
)

val AceTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    )
)

@Composable
fun AceCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AceDarkColorScheme,
        typography = AceTypography,
        content = content
    )
}
