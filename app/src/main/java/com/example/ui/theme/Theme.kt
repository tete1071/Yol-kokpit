package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val CockpitDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBackground,
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = WarmAmber,
    onSecondary = ObsidianBackground,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = WarmAmber,
    tertiary = EmeraldConnected,
    onTertiary = ObsidianBackground,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldConnected,
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonAlert,
    background = ObsidianBackground,
    onBackground = CockpitTextPrimary,
    surface = CarbonSurface,
    onSurface = CockpitTextPrimary,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = CockpitTextSecondary,
    outline = CockpitBorder,
    outlineVariant = Color(0xFF1F2A3A)
)

private val CockpitLightColorScheme = lightColorScheme(
    primary = DayPrimary,
    onPrimary = Color.White,
    primaryContainer = DayPrimaryContainer,
    onPrimaryContainer = DayPrimary,
    secondary = DaySecondary,
    onSecondary = Color.White,
    secondaryContainer = DaySecondaryContainer,
    onSecondaryContainer = DaySecondary,
    tertiary = Color(0xFF0A8754),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD2F5E5),
    onTertiaryContainer = Color(0xFF0A6640),
    error = Color(0xFFD32F2F),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    background = DayBackground,
    onBackground = DayTextPrimary,
    surface = DaySurface,
    onSurface = DayTextPrimary,
    surfaceVariant = DaySurfaceVariant,
    onSurfaceVariant = DayTextSecondary,
    outline = DayBorder,
    outlineVariant = Color(0xFFDCE6F2)
)

@Immutable
data class CockpitAccents(
    val connectedGreen: Color,
    val connectedContainer: Color,
    val warningAmber: Color,
    val warningContainer: Color,
    val alertRed: Color,
    val alertContainer: Color,
    val gaugeTrack: Color,
    val cardBorder: Color,
    val isDark: Boolean
)

val LocalCockpitAccents = staticCompositionLocalOf {
    CockpitAccents(
        connectedGreen = EmeraldConnected,
        connectedContainer = EmeraldContainer,
        warningAmber = WarmAmber,
        warningContainer = AmberContainer,
        alertRed = CrimsonAlert,
        alertContainer = CrimsonContainer,
        gaugeTrack = Color(0xFF1E293B),
        cardBorder = CockpitBorder,
        isDark = true
    )
}

private val CockpitShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun YolKokpitTheme(
    dayMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = !dayMode
    val colorScheme = if (isDark) CockpitDarkColorScheme else CockpitLightColorScheme
    val accents = if (isDark) {
        CockpitAccents(
            connectedGreen = EmeraldConnected,
            connectedContainer = EmeraldContainer,
            warningAmber = WarmAmber,
            warningContainer = AmberContainer,
            alertRed = CrimsonAlert,
            alertContainer = CrimsonContainer,
            gaugeTrack = Color(0xFF1D283A),
            cardBorder = CockpitBorder,
            isDark = true
        )
    } else {
        CockpitAccents(
            connectedGreen = Color(0xFF0A8754),
            connectedContainer = Color(0xFFD2F5E5),
            warningAmber = Color(0xFFB36B00),
            warningContainer = Color(0xFFFFF0D1),
            alertRed = Color(0xFFD32F2F),
            alertContainer = Color(0xFFFFDAD6),
            gaugeTrack = Color(0xFFD8E3F0),
            cardBorder = DayBorder,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalCockpitAccents provides accents) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = CockpitShapes,
            content = content
        )
    }
}
