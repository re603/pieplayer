package app.pieplayer.phone.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val PieOrange = Color(0xFFE8590C)

private val LightColors = lightColorScheme(
    primary = PieOrange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBC9),
    onPrimaryContainer = Color(0xFF331200),
    secondary = Color(0xFF765848),
    secondaryContainer = Color(0xFFFFDBC9),
    onSecondaryContainer = Color(0xFF2B160A),
    background = Color(0xFFFBF8F4),
    surface = Color(0xFFFBF8F4),
    surfaceVariant = Color(0xFFF0E6DF),
    surfaceContainer = Color(0xFFF3ECE6),
    surfaceContainerHigh = Color(0xFFEDE5DE),
    surfaceContainerLow = Color(0xFFF7F1EC),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF8A4C),
    onPrimary = Color(0xFF341100),
    primaryContainer = Color(0xFF7A2E00),
    onPrimaryContainer = Color(0xFFFFDBC9),
    secondary = Color(0xFFE6BEAA),
    secondaryContainer = Color(0xFF5C4132),
    onSecondaryContainer = Color(0xFFFFDBC9),
    background = Color(0xFF141210),
    surface = Color(0xFF141210),
    surfaceVariant = Color(0xFF2B2622),
    surfaceContainer = Color(0xFF201C19),
    surfaceContainerHigh = Color(0xFF2B2622),
    surfaceContainerLow = Color(0xFF1A1714),
)

@Composable
fun PieTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
