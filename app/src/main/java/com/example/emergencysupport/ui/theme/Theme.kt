package com.example.emergencysupport.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.ui.unit.dp

private val EmergencyColors = darkColorScheme(
    primary = RescueBlue,
    secondary = SafeMint,
    tertiary = SafetyAmber,
    background = MidnightNavy,
    surface = CardDark,
    surfaceVariant = DeepOcean,
    surfaceContainer = CardDark,
    surfaceContainerHigh = Color(0xFF1A2D4F),
    surfaceContainerLow = DeepOcean,
    secondaryContainer = Color(0xFF16423A),
    onSurfaceVariant = Color(0xFFB7C4DA),
    primaryContainer = DeepOcean,
    tertiaryContainer = Color(0xFF3A2A10),
    onPrimary = MidnightNavy,
    onSecondary = MidnightNavy,
    onTertiary = MidnightNavy,
    onBackground = TextOnDark,
    onSurface = TextOnDark,
    onPrimaryContainer = TextOnDark,
    onSecondaryContainer = TextOnDark,
    error = EmergencyRed,
    onError = TextOnDark,
    outline = MutedSlate
)

/** Висока контрастність: чисто чорне тло, білий текст, світлі обведення. */
private val HighContrastColors = EmergencyColors.copy(
    background = Color.Black,
    surface = Color(0xFF0B0F17),
    surfaceContainer = Color(0xFF0B0F17),
    surfaceVariant = Color(0xFF111827),
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color.White,
    outline = Color(0xFFDDE6F5),
    primary = Color(0xFF7CC0FF),
    secondary = Color(0xFF6FF0C4)
)

@Composable
fun EmergencySupportTheme(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repo = androidx.compose.runtime.remember { com.example.emergencysupport.data.repository.SettingsRepository(context.applicationContext) }
    val highContrast by repo.highContrast.collectAsState(initial = false)
    EmergencySupportTheme(highContrast, content)
}

@Composable
fun EmergencySupportTheme(highContrast: Boolean, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        com.example.emergencysupport.ui.component.LocalHighContrast provides highContrast,
        androidx.compose.ui.platform.LocalDensity provides
            if (highContrast) androidx.compose.ui.unit.Density(density.density, density.fontScale * 1.15f) else density
    ) {
    MaterialTheme(
        colorScheme = if (highContrast) HighContrastColors else EmergencyColors,
        typography = AppTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(30.dp)
        )
    ) {
        // Surface задає світлий колір тексту за замовчуванням — жодного «темного на темному».
        Surface(color = if (highContrast) Color.Black else MidnightNavy, contentColor = if (highContrast) Color.White else TextOnDark, content = content)
    }
    }
}
