package com.klei.gallery.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = Cerulean,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E6F2),
    onPrimaryContainer = NavyInk,
    secondary = SteelBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCEAF3),
    onSecondaryContainer = NavyInk,
    tertiary = Color(0xFF4F7F9B),
    onTertiary = Color.White,
    background = IceBackground,
    onBackground = NavyInk,
    surface = IceBackground,
    onSurface = NavyInk,
    surfaceVariant = MistSurface,
    onSurfaceVariant = Color(0xFF3E5566),
    outline = Color(0xFF6E8798),
    outlineVariant = Hairline,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEFF6FA),
    surfaceContainer = MistSurface,
    surfaceContainerHigh = Color(0xFFE3EEF6),
    surfaceContainerHighest = Color(0xFFDCE9F2),
)

private val DarkColorScheme = darkColorScheme(
    primary = SkyAccent,
    onPrimary = Midnight,
    primaryContainer = Color(0xFF1E3A50),
    onPrimaryContainer = Color(0xFFD3E9F7),
    secondary = IceSecondary,
    onSecondary = Midnight,
    secondaryContainer = Color(0xFF1B3346),
    onSecondaryContainer = Color(0xFFD9ECF8),
    tertiary = Color(0xFF9CC7E3),
    onTertiary = Midnight,
    background = Midnight,
    onBackground = PaleIce,
    surface = Midnight,
    onSurface = PaleIce,
    surfaceVariant = SlateNavy,
    onSurfaceVariant = Color(0xFFA9BECC),
    outline = Color(0xFF4B6A82),
    outlineVariant = SteelBorder,
    surfaceContainerLowest = Color(0xFF070D13),
    surfaceContainerLow = Color(0xFF0E1822),
    surfaceContainer = SlateNavy,
    surfaceContainerHigh = Color(0xFF182838),
    surfaceContainerHighest = SteelBorder,
)

/** One UI style: 22dp rounded corners on cards, sheets and dialogs. */
private val KleiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

/** Tokens outside the Material scheme. The viewer keeps a pure black canvas with a frosted midnight HUD. */
@Immutable
data class KleiExtras(
    val lightbox: Color,
    val hudScrim: Color,
    val hairline: Color,
    val onHud: Color,
    val headerScrim: Color,
)

private val LightExtras = KleiExtras(
    lightbox = LightboxBlack,
    hudScrim = HudScrim,
    hairline = Hairline,
    onHud = PaleIce,
    headerScrim = Cerulean.copy(alpha = 0.08f),
)

private val DarkExtras = KleiExtras(
    lightbox = LightboxBlack,
    hudScrim = HudScrim,
    hairline = SteelBorder,
    onHud = PaleIce,
    headerScrim = SkyAccent.copy(alpha = 0.08f),
)

val LocalKleiExtras = staticCompositionLocalOf { LightExtras }

object KleiTokens {
    val extras: KleiExtras
        @Composable @ReadOnlyComposable get() = LocalKleiExtras.current
}

@Composable
fun KleiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalKleiExtras provides if (darkTheme) DarkExtras else LightExtras) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            shapes = KleiShapes,
            content = content,
        )
    }
}
