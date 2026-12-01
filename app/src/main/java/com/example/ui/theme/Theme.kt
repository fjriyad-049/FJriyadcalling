package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = SignalEmerald,
    onPrimary = Color(0xFF00241A),
    primaryContainer = SignalEmeraldContainer,
    onPrimaryContainer = SignalOnEmeraldContainer,
    secondary = AmberOffer,
    onSecondary = Color(0xFF281900),
    secondaryContainer = AmberOfferContainer,
    onSecondaryContainer = AmberOnOfferContainer,
    tertiary = CyanLink,
    onTertiary = Color(0xFF002233),
    tertiaryContainer = CyanLinkContainer,
    onTertiaryContainer = Color(0xFFBAE6FD),
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = Color(0xFFFFDADF),
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF1F2E47)
)

private val LightColorScheme = lightColorScheme(
    primary = SignalEmeraldDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD0FBE9),
    onPrimaryContainer = Color(0xFF003828),
    secondary = Color(0xFFB46900),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE7C2),
    onSecondaryContainer = Color(0xFF3A2000),
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0F2FE),
    onTertiaryContainer = Color(0xFF00324D),
    error = Color(0xFFD92D20),
    onError = Color.White,
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF7A271A),
    background = IceBg,
    onBackground = TextPrimaryLight,
    surface = IceSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = IceSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = IceOutline,
    outlineVariant = Color(0xFFDCE5F0)
)

val AloCallShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AloCallTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AloCallTypography,
        shapes = AloCallShapes,
        content = content
    )
}
