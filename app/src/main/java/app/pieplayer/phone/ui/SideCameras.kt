package app.pieplayer.phone.ui

import android.os.Build
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView

/**
 * Where the phone's camera cut-outs sit on the left and right screen edges, in screen pixels.
 *
 * Side gaps are the same on the left and the right and normally small. Extra room is left only where a
 * camera really sits under something: a row of buttons asks [gapFor] with the strip of screen it uses,
 * and gets 0 unless a camera is in that strip.
 */
class SideCameras(
    private val leftDepth: Int,
    private val rightDepth: Int,
    private val leftSpans: List<IntRange>,
    private val rightSpans: List<IntRange>,
) {
    private fun hit(spans: List<IntRange>, top: Int, bottom: Int) = spans.any { it.first < bottom && it.last > top }

    /** Room to leave on BOTH sides so nothing between [top] and [bottom] sits under a camera. */
    fun gapFor(top: Int, bottom: Int): Int = maxOf(
        if (hit(leftSpans, top, bottom)) leftDepth else 0,
        if (hit(rightSpans, top, bottom)) rightDepth else 0,
    )

    /** Room to leave on the right edge alone, for something that only sits there. */
    fun rightGapFor(top: Int, bottom: Int): Int = if (hit(rightSpans, top, bottom)) rightDepth else 0

    companion object {
        val None = SideCameras(0, 0, emptyList(), emptyList())
    }
}

@Composable
fun rememberSideCameras(): SideCameras {
    val view = LocalView.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val config = LocalConfiguration.current
    val left = WindowInsets.displayCutout.getLeft(density, direction)
    val right = WindowInsets.displayCutout.getRight(density, direction)
    return remember(left, right, config.orientation, config.screenWidthDp, config.screenHeightDp) {
        if (left == 0 && right == 0) return@remember SideCameras.None
        val rects = if (Build.VERSION.SDK_INT >= 28) view.rootWindowInsets?.displayCutout?.boundingRects.orEmpty() else emptyList()
        val width = view.rootView.width
        // A phone that reports a camera on an edge but not where: treat the whole edge as taken.
        val whole = listOf(0..Int.MAX_VALUE)
        val leftSpans = rects.filter { left > 0 && it.left < left }.map { it.top..it.bottom }
        val rightSpans = rects.filter { right > 0 && width > 0 && it.right > width - right }.map { it.top..it.bottom }
        SideCameras(
            left, right,
            if (left > 0 && leftSpans.isEmpty()) whole else leftSpans,
            if (right > 0 && rightSpans.isEmpty()) whole else rightSpans,
        )
    }
}
