package app.pieplayer.phone.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection

/**
 * Room for the camera when it sits on a side edge, which is when the phone is held sideways. The gap is the
 * same on the left and the right, as wide as the camera needs, so the screen stays even. With no camera on a
 * side edge it is nothing. The top edge is handled where it is used, the same way: content sits below the camera.
 */
@Composable
internal fun cameraSides(): WindowInsets {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val camera = WindowInsets.displayCutout
    val width = maxOf(camera.getLeft(density, direction), camera.getRight(density, direction))
    return WindowInsets(left = width, right = width)
}
