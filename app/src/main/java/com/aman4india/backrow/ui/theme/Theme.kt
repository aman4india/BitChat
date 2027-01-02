package com.aman4india.backrow.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = Ultramarine,
    onPrimary = Color.White,
    primaryContainer = Mist,
    onPrimaryContainer = UltramarineDeep,
    secondary = Slate,
    onSecondary = Color.White,
    secondaryContainer = Mist,
    onSecondaryContainer = Ink,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Mist,
    onSurfaceVariant = Slate,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Mist,
    outline = Color(0xFF7C81A6),
    outlineVariant = Color(0xFFD3D7EE),
    error = Coral,
    onError = Color.White,
    inverseSurface = Ink,
    inverseOnSurface = Moon,
    inversePrimary = Periwinkle
)

private val DarkColorScheme = darkColorScheme(
    primary = Periwinkle,
    onPrimary = Ink,
    primaryContainer = DuskRaised,
    onPrimaryContainer = Moon,
    secondary = Haze,
    onSecondary = Ink,
    secondaryContainer = DuskRaised,
    onSecondaryContainer = Moon,
    background = Midnight,
    onBackground = Moon,
    surface = Midnight,
    onSurface = Moon,
    surfaceVariant = DuskRaised,
    onSurfaceVariant = Haze,
    surfaceContainerLowest = Midnight,
    surfaceContainerLow = Dusk,
    surfaceContainer = Dusk,
    surfaceContainerHigh = Dusk,
    surfaceContainerHighest = DuskRaised,
    outline = Color(0xFF7F85B3),
    outlineVariant = Color(0xFF33386B),
    error = CoralLight,
    onError = Ink,
    inverseSurface = Moon,
    inverseOnSurface = Ink,
    inversePrimary = Ultramarine
)

/** Colours Material has no role for. */
@Immutable
data class BackRowColors(
    val field: Color,
    val onField: Color,
    val onFieldMuted: Color,
    val fieldLine: Color,
    val live: Color,
    val onLive: Color,
    val myBubble: Color,
    val onMyBubble: Color,
    val theirBubble: Color,
    val onTheirBubble: Color
)

private val LightExtras = BackRowColors(
    field = Ultramarine,
    onField = Color.White,
    onFieldMuted = Color(0xFFD5D8FF),
    fieldLine = Color.White.copy(alpha = 0.22f),
    live = Marigold,
    onLive = Ink,
    myBubble = Ultramarine,
    onMyBubble = Color.White,
    theirBubble = Mist,
    onTheirBubble = Ink
)

private val DarkExtras = LightExtras.copy(
    field = UltramarineNight,
    myBubble = Color(0xFF3540D9),
    theirBubble = DuskRaised,
    onTheirBubble = Moon
)

private val LocalBackRowColors = staticCompositionLocalOf { LightExtras }

val MaterialTheme.backRow: BackRowColors
    @Composable get() = LocalBackRowColors.current

@Composable
fun BackRowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalBackRowColors provides if (darkTheme) DarkExtras else LightExtras) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = Typography,
            content = content
        )
    }
}
