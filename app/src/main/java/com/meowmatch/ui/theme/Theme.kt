package com.meowmatch.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.meowmatch.data.Appearance
import com.meowmatch.data.TextSize

private val LightColors = lightColorScheme(
    primary = EspressoPlum,
    onPrimary = Color.White,
    primaryContainer = PastelPink,
    onPrimaryContainer = EspressoPlum,
    secondary = BerryMaroon,
    onSecondary = Color.White,
    secondaryContainer = PastelPink,
    onSecondaryContainer = EspressoPlum,
    tertiary = BerryMaroon,
    background = AlabasterWhite,
    onBackground = EspressoPlum,
    surface = AlabasterWhite,
    onSurface = EspressoPlum,
    surfaceVariant = SoftBlush,
    onSurfaceVariant = CharcoalTaupe,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = SoftBlush,
    surfaceContainer = SoftBlush,
    surfaceContainerHigh = PastelPink,
    surfaceContainerHighest = PastelPink,
    outline = ChipBorder,
    outlineVariant = ChipBorder,
)

private val DarkColors = darkColorScheme(
    primary = NightBlush,
    onPrimary = NightPlum,
    primaryContainer = NightContainer,
    onPrimaryContainer = NightBlush,
    secondary = NightBlush,
    onSecondary = NightPlum,
    secondaryContainer = NightContainer,
    onSecondaryContainer = NightBlush,
    tertiary = NightBlush,
    background = NightPlum,
    onBackground = Color(0xFFF8ECF1),
    surface = NightPlum,
    onSurface = Color(0xFFF8ECF1),
    surfaceVariant = NightSurface,
    onSurfaceVariant = NightMuted,
    surfaceContainerLowest = NightSurface,
    surfaceContainerLow = NightSurface,
    surfaceContainer = NightSurface,
    surfaceContainerHigh = NightContainer,
    surfaceContainerHighest = NightContainer,
    outline = NightBorder,
    outlineVariant = NightBorder,
)

/**
 * App theme. Dynamic colour is intentionally off so the WCAG-verified palette is always used.
 * [textSize] multiplies the system font scale (Phase 3 fix #3: accessibility text size setting).
 */
@Composable
fun MeowMatchTheme(
    appearance: Appearance = Appearance.SYSTEM,
    textSize: TextSize = TextSize.MEDIUM,
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale * textSize.scale),
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = Typography,
            content = content,
        )
    }
}
