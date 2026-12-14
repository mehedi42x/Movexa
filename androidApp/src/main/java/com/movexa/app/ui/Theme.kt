package com.movexa.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class Accent(val name: String, val primary: Color, val secondary: Color)

val ACCENTS = listOf(
    Accent("Movexa", Color(0xFFB900FF), Color(0xFF00C8FF)),
    Accent("Crimson", Color(0xFFFF4D5E), Color(0xFFFFB020)),
    Accent("Ocean", Color(0xFF2196F3), Color(0xFF00E5FF)),
    Accent("Emerald", Color(0xFF00C853), Color(0xFFB2FF59)),
    Accent("Amber", Color(0xFFFF9800), Color(0xFFFFD740)),
    Accent("Rose", Color(0xFFEC407A), Color(0xFFAB47BC)),
)

val LocalAccent = staticCompositionLocalOf { ACCENTS[0] }

object NovaColors {
    val Background = Color(0xFF03040B)
    val Surface = Color(0xFF090A16)
    val SurfaceElevated = Color(0xFF111329)
    val CardBorder = Color(0xFF24224A)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFA7A7B8)
    val TextTertiary = Color(0xFF6E6E82)
}

@Composable
fun NovaTheme(accentIndex: Int, content: @Composable () -> Unit) {
    val accent = ACCENTS.getOrElse(accentIndex) { ACCENTS[0] }
    val scheme = darkColorScheme(
        primary = accent.primary,
        secondary = accent.secondary,
        background = NovaColors.Background,
        surface = NovaColors.Surface,
        surfaceVariant = NovaColors.SurfaceElevated,
        onPrimary = Color.White,
        onBackground = NovaColors.TextPrimary,
        onSurface = NovaColors.TextPrimary,
        onSurfaceVariant = NovaColors.TextSecondary,
        outline = NovaColors.CardBorder,
    )
    val typography = Typography(
        displaySmall = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.ExtraBold,
            fontSize = 34.sp, lineHeight = 38.sp,
        ),
        headlineMedium = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
            fontSize = 24.sp, lineHeight = 28.sp,
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
            fontSize = 20.sp, lineHeight = 24.sp,
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp, lineHeight = 20.sp,
        ),
        bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
        labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
        labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
        labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
    )
    CompositionLocalProvider(LocalAccent provides accent) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
