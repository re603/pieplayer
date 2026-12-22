package app.pieplayer.phone.ui

import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.pieplayer.phone.playback.PlayerEngine
import app.pieplayer.phone.playback.PlayerState
import kotlinx.coroutines.launch
import org.videolan.libvlc.util.VLCVideoLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The player, drawn over the lists. It is one box that is either as large as the screen or a small
 * floating player in the bottom corner, and it slides between the two; the picture itself is never
 * taken down in between, so playback does not notice.
 */
@Composable
fun PlayerOverlay(
    full: Boolean,
    inPip: Boolean,
    createVideoLayout: (Context) -> VLCVideoLayout,
    releaseVideoLayout: (VLCVideoLayout) -> Unit,
    onMinimise: () -> Unit,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onRotate: () -> Unit,
    onPip: () -> Unit,
    onPickSubtitle: () -> Unit,
) {
    val st by PlayerEngine.state.collectAsState()
    if (st.entry == null) return

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val expanded = full || inPip

    /** 0 = full screen, 1 = small player. */
    val shrink = remember { Animatable(if (expanded) 0f else 1f) }
    LaunchedEffect(expanded, inPip) {
        if (inPip) shrink.snapTo(0f) else shrink.animateTo(if (expanded) 0f else 1f, tween(240))
    }
    var miniDragX by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(expanded, st.loadId) { miniDragX = 0f }

    // Shape of the small player: wide for normal videos and audio, tall for upright videos.
    val shapeW = if (st.videoWidth > 0) st.videoWidth else st.entry?.width ?: 0
    val shapeH = if (st.videoHeight > 0) st.videoHeight else st.entry?.height ?: 0
    val upright = !st.audioOnly && shapeW > 0 && shapeH > shapeW * 1.05f
    val miniW = with(density) { (if (upright) 122.dp else 192.dp).toPx() }
    val miniH = with(density) { (if (upright) 216.dp else 108.dp).toPx() }
    val margin = with(density) { 12.dp.toPx() }
    // Keep the small player clear of the phone's own buttons. The camera cut-out counts at the bottom, and
    // on the right only when the camera really sits where the small player goes (a corner camera).
    val cameras = rememberSideCameras()
    val edges = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val edgeBottom = edges.getBottom(density)
    val edgeRight = WindowInsets.systemBars.getRight(density, LocalLayoutDirection.current)

    BackHandler(enabled = full && !inPip) { onBack() }

    val portraitScreen = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    val onPull: (Float) -> Unit = { fraction -> scope.launch { shrink.snapTo(fraction.coerceIn(0f, 1f)) } }
    val onPullEnd: (Boolean) -> Unit = { commit ->
        if (commit) onMinimise() else scope.launch { shrink.animateTo(0f, tween(180)) }
    }

    // What shows around the player while it is being pulled down: on an upright screen the lists come
    // into view; on a turned screen it stays black, because the lists only appear once the phone
    // has turned back upright.
    if (full && !inPip) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = if (portraitScreen) (1f - shrink.value * 2.5f).coerceIn(0f, 1f) else 1f }
                .background(Color.Black)
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                val p = shrink.value
                val screenW = constraints.maxWidth.toFloat()
                val screenH = constraints.maxHeight.toFloat()
                val w = screenW + (miniW - screenW) * p
                val h = screenH + (miniH - screenH) * p
                val miniTop = screenH - miniH - margin - edgeBottom
                val cameraRight = cameras.rightGapFor(miniTop.roundToInt(), screenH.roundToInt())
                val left = (screenW - miniW - margin - edgeRight - cameraRight) * p + miniDragX * p
                val top = miniTop * p
                val placeable = measurable.measure(Constraints.fixed(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(left.roundToInt(), top.roundToInt())
                }
            }
            // Rounds the small player. The picture shows through a hole in the app's own drawing,
            // and that hole is clipped along with everything else in this box.
            .graphicsLayer {
                val r = 12.dp.toPx() * shrink.value
                clip = r > 0.5f
                shape = RoundedCornerShape(r)
            }
            .background(Color.Black)
    ) {
        // The playback library assumes its view has the same shape as the screen (tall on an upright
        // phone, wide on a turned one) and draws the picture too small when it does not. So the view is
        // quietly made a little taller or wider than the box where needed; the picture stays centred in
        // the box and the extra part is empty and clipped away.
        Box(Modifier.fillMaxSize().clipToBounds()) {
            AndroidView(
                factory = createVideoLayout,
                onRelease = releaseVideoLayout,
                modifier = Modifier.layout { measurable, constraints ->
                    val w = constraints.maxWidth
                    val h = constraints.maxHeight
                    val viewW = if (!portraitScreen && w <= h) h + 2 else w
                    val viewH = if (portraitScreen && h <= w) w + 2 else h
                    val placeable = measurable.measure(Constraints.fixed(viewW, viewH))
                    layout(w, h) { placeable.place((w - viewW) / 2, (h - viewH) / 2) }
                },
            )
        }

        when {
            inPip -> {}
            full -> Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - shrink.value * 5f).coerceIn(0f, 1f) }) {
                if (st.audioOnly) {
                    AudioPlayer(st, onMinimise, onPull, onPullEnd)
                } else {
                    VideoOverlay(
                        st = st,
                        onMinimise = onMinimise,
                        onRotate = onRotate,
                        onPip = onPip,
                        onPickSubtitle = onPickSubtitle,
                        onPull = onPull,
                        onPullEnd = onPullEnd,
                    )
                }
                val error = st.error
                if (error != null) ErrorBox(error, hasNext = st.hasNext, onClose = onMinimise)
            }
            else -> Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((shrink.value - 0.8f) * 5f).coerceIn(0f, 1f) }) {
                MiniPlayer(
                    st = st,
                    onExpand = onExpand,
                    onDrag = { miniDragX += it },
                    onDragEnd = {
                        if (abs(miniDragX) > miniW * 0.45f) PlayerEngine.stop() else miniDragX = 0f
                    },
                )
            }
        }

        if (st.buffering && !st.audioOnly && st.error == null) {
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).size(if (expanded) 44.dp else 28.dp),
                color = Color.White,
                strokeWidth = 3.dp,
            )
        }
        if (st.preparing && st.error == null && expanded) {
            Text(
                "Getting ready for first use…",
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center).graphicsLayer { translationY = 72.dp.toPx() },
            )
        }
    }
}

/** The small floating player: tap to open, play/pause and close on top, a progress line along the bottom. */
@Composable
private fun MiniPlayer(st: PlayerState, onExpand: () -> Unit, onDrag: (Float) -> Unit, onDragEnd: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                ) { change, amount ->
                    change.consume()
                    onDrag(amount)
                }
            }
            .clickable(onClick = onExpand)
    ) {
        if (st.audioOnly) {
            Box(Modifier.fillMaxSize().background(Color(0xFF272727)), contentAlignment = Alignment.Center) {
                val art = st.art
                if (art != null) {
                    Image(art.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(36.dp))
                }
            }
        }
        // A little shade behind the two buttons so they show on a bright picture.
        Box(
            Modifier.fillMaxWidth().height(52.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
        )
        if (st.error != null) {
            Icon(
                Icons.Outlined.ErrorOutline, contentDescription = "This file can't be played",
                tint = Color.White, modifier = Modifier.align(Alignment.Center).size(32.dp),
            )
        } else {
            IconButton(onClick = { PlayerEngine.togglePlay() }, modifier = Modifier.align(Alignment.TopStart)) {
                Icon(
                    when {
                        st.ended -> Icons.Rounded.Replay
                        st.playing -> Icons.Rounded.Pause
                        else -> Icons.Rounded.PlayArrow
                    },
                    contentDescription = if (st.ended) "Replay" else if (st.playing) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        IconButton(onClick = { PlayerEngine.stop() }, modifier = Modifier.align(Alignment.TopEnd)) {
            Icon(Icons.Outlined.Close, contentDescription = "Close player", tint = Color.White)
        }
        // Music has no picture to recognise it by, so the small player names the song.
        val entry = st.entry
        if (st.audioOnly && entry != null) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                    .padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 8.dp)
            ) {
                Text(
                    entry.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        MiniProgress(st.durationMs, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun MiniProgress(durationMs: Long, modifier: Modifier) {
    val position by PlayerEngine.position.collectAsState()
    val fraction = if (durationMs > 0) (position.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Box(modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.3f))) {
        Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(PlayerColors.accent))
    }
}
