package com.ziadzero.hyperedge.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.unit.sp

@Immutable
data class HyperExtraColors(
    val isDark: Boolean,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val cardBorder: Color,
    val subtleFill: Color,
    val sliderTrack: Color,
    val inactiveSwitch: Color,
)

private val LightExtraColors = HyperExtraColors(
    isDark = false,
    success = Color(0xFF1A9E52),
    successContainer = Color(0xFFE3F7EC),
    warning = Color(0xFFD97706),
    warningContainer = Color(0xFFFFF3E0),
    cardBorder = Color(0xFFE6E9F0),
    subtleFill = Color(0xFFF0F2F7),
    sliderTrack = Color(0x14000000),
    inactiveSwitch = Color(0xFFD5D9E2),
)

private val DarkExtraColors = HyperExtraColors(
    isDark = true,
    success = Color(0xFF34D37B),
    successContainer = Color(0xFF103321),
    warning = Color(0xFFFFB020),
    warningContainer = Color(0xFF33250D),
    cardBorder = Color(0xFF28282E),
    subtleFill = Color(0xFF222227),
    sliderTrack = Color(0x1AFFFFFF),
    inactiveSwitch = Color(0xFF383842),
)

val LocalHyperColors = staticCompositionLocalOf { LightExtraColors }

private val HyperLightColors = lightColorScheme(
    primary = Color(0xFF0D84FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3F0FF),
    onPrimaryContainer = Color(0xFF00326B),
    secondary = Color(0xFF54657E),
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF14161A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14161A),
    surfaceVariant = Color(0xFFEEF0F4),
    onSurfaceVariant = Color(0xFF6E7480),
    outline = Color(0xFFE4E7EE),
    error = Color(0xFFE53935),
    errorContainer = Color(0xFFFFECEB),
    onErrorContainer = Color(0xFF7F1D1D),
)

private val HyperDarkColors = darkColorScheme(
    primary = Color(0xFF3482FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF132C52),
    onPrimaryContainer = Color(0xFFD4E5FF),
    secondary = Color(0xFF96A5BC),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF19191C),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF242429),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFF2C2C32),
    error = Color(0xFFFF5A5F),
    errorContainer = Color(0xFF361416),
    onErrorContainer = Color(0xFFFFD6D6),
)

private val HyperTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
    ),
)

@Composable
fun HyperEdgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) HyperDarkColors else HyperLightColors
    val extraColors = if (darkTheme) DarkExtraColors else LightExtraColors

    CompositionLocalProvider(LocalHyperColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HyperTypography,
            content = content,
        )
    }
}
