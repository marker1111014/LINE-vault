package com.personal.linevault.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LineGreen = Color(0xFF06C755)
val LineGreenDark = Color(0xFF04A948)
val LineGreenContainerLight = Color(0xFFD8F8E4)
val LineGreenContainerDark = Color(0xFF0F3B22)

val SquareShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp)
)

private val LightColors = lightColorScheme(
    primary = LineGreen,
    onPrimary = Color.White,
    primaryContainer = LineGreenContainerLight,
    onPrimaryContainer = Color(0xFF00210B),
    secondary = Color(0xFF3E6373),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC2E8FA),
    onSecondaryContainer = Color(0xFF001F29),
    background = Color(0xFFF7FAF8),
    onBackground = Color(0xFF171D1A),
    surface = Color.White,
    onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFE7EFEA),
    onSurfaceVariant = Color(0xFF424944)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF3CE27D),
    onPrimary = Color(0xFF003917),
    primaryContainer = LineGreenContainerDark,
    onPrimaryContainer = Color(0xFFA6F5C0),
    secondary = Color(0xFFA6CCE0),
    onSecondary = Color(0xFF083544),
    background = Color(0xFF101412),
    onBackground = Color(0xFFE1E3E0),
    surface = Color(0xFF161B18),
    onSurface = Color(0xFFE1E3E0),
    surfaceVariant = Color(0xFF232A26),
    onSurfaceVariant = Color(0xFFC0C9C2)
)

@Composable
fun LineFileVaultTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = SquareShapes,
        content = content
    )
}
