package app.pieplayer.phone.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** PiePlayer's own accent. It sits where a video site would use its brand colour: progress lines, ticks, the logo. */
val PieOrange = Color(0xFFE8590C)
val PieOrangeBright = Color(0xFFFF6A1F)

/** Fixed colours of the player, which is always dark whatever the phone's theme. */
object PlayerColors {
    val sheet = Color(0xFF212121)
    val sheetChip = Color(0xFF3A3A3A)
    val text = Color(0xFFF1F1F1)
    val textDim = Color(0xFFAAAAAA)
    val accent = PieOrangeBright
}

private val LightColors = lightColorScheme(
    primary = PieOrange,
    onPrimary = Color.White,
    secondary = Color(0xFF0F0F0F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF2F2F2),
    onSecondaryContainer = Color(0xFF0F0F0F),
    background = Color.White,
    onBackground = Color(0xFF0F0F0F),
    surface = Color.White,
    onSurface = Color(0xFF0F0F0F),
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFF606060),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF2F2F2),
    surfaceContainerHighest = Color(0xFFE5E5E5),
    outline = Color(0xFF909090),
    outlineVariant = Color(0xFFE5E5E5),
    inverseSurface = Color(0xFF0F0F0F),
    inverseOnSurface = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = PieOrangeBright,
    onPrimary = Color.White,
    secondary = Color(0xFFF1F1F1),
    onSecondary = Color(0xFF0F0F0F),
    secondaryContainer = Color(0xFF272727),
    onSecondaryContainer = Color(0xFFF1F1F1),
    background = Color(0xFF0F0F0F),
    onBackground = Color(0xFFF1F1F1),
    surface = Color(0xFF0F0F0F),
    onSurface = Color(0xFFF1F1F1),
    surfaceVariant = Color(0xFF272727),
    onSurfaceVariant = Color(0xFFAAAAAA),
    surfaceContainerLowest = Color(0xFF0F0F0F),
    surfaceContainerLow = Color(0xFF181818),
    surfaceContainer = Color(0xFF282828),
    surfaceContainerHigh = Color(0xFF282828),
    surfaceContainerHighest = Color(0xFF3F3F3F),
    outline = Color(0xFF717171),
    outlineVariant = Color(0xFF3F3F3F),
    inverseSurface = Color(0xFFF1F1F1),
    inverseOnSurface = Color(0xFF0F0F0F),
)

@Composable
fun PieTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
