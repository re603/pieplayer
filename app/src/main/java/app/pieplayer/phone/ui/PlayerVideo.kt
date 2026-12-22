package app.pieplayer.phone.ui

import androidx.activity.compose.BackHandler
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pieplayer.phone.data.formatTime
import app.pieplayer.phone.playback.PlayerEngine
import app.pieplayer.phone.playback.PlayerState
import app.pieplayer.phone.playback.ScaleMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Which side was double-tapped, how many seconds were skipped in this run of taps, and a counter to restart the timer. */
private data class SkipFlash(val direction: Int, val seconds: Int, val counter: Int)

private val Shade = Color.Black.copy(alpha = 0.5f)

/**
 * Everything drawn over a full-screen video: the touch gestures, the controls and the menus.
 *
 * Gestures: tap shows or hides the controls; double tap on the left or right third skips 10 seconds and
 * in the middle third pauses or resumes without showing anything; holding a finger
 * down plays at 2x; pinching out fills the screen and pinching in goes back;
 * swiping down shrinks the video into the small player.
 */
@Composable
fun VideoOverlay(
    st: PlayerState,
    onMinimise: () -> Unit,
    onRotate: () -> Unit,
    onPip: () -> Unit,
    onPickSubtitle: () -> Unit,
    onPull: (Float) -> Unit,
    onPullEnd: (Boolean) -> Unit,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var unlockHint by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf<SheetPage?>(null) }
    var interaction by remember { mutableIntStateOf(0) }
    var skipFlash by remember { mutableStateOf<SkipFlash?>(null) }
    var quietPause by remember { mutableStateOf(false) }           // paused by double tap in the middle
    var message by remember { mutableStateOf<String?>(null) }
    var holdSpeed by remember { mutableStateOf<Float?>(null) }     // the speed to go back to after holding for 2x
    var scrubMs by remember { mutableStateOf<Long?>(null) }        // while a finger drags along the seek bar

    LaunchedEffect(controlsVisible, st.playing, interaction, sheet, scrubMs) {
        if (controlsVisible && st.playing && sheet == null && scrubMs == null) {
            delay(3000)
            controlsVisible = false
        }
    }
    // A paused video shows its controls, so it is obvious why nothing is moving. The exception is a pause
    // by double tap in the middle: that one leaves the picture clean until the screen is tapped.
    LaunchedEffect(st.playing, sheet) {
        if (st.playing) quietPause = false
        else if (sheet == null && !quietPause) controlsVisible = true
    }
    LaunchedEffect(st.entry?.key) { sheet = null }
    LaunchedEffect(st.loadId) {
        if (sheet == null && !st.looped) controlsVisible = true
    }
    LaunchedEffect(skipFlash) {
        if (skipFlash != null) {
            delay(750)
            skipFlash = null
        }
    }
    LaunchedEffect(unlockHint) {
        if (unlockHint > 0) {
            delay(3000)
            unlockHint = 0
        }
    }
    LaunchedEffect(message) {
        if (message != null) {
            delay(1400)
            message = null
        }
    }

    BackHandler(enabled = sheet != null || locked) {
        if (sheet != null) sheet = null else unlockHint++
    }

    fun skip(direction: Int) {
        PlayerEngine.seekBy(direction * 10_000L)
        val before = skipFlash
        skipFlash = SkipFlash(
            direction,
            if (before?.direction == direction) before.seconds + 10 else 10,
            (before?.counter ?: 0) + 1,
        )
    }

    Box(Modifier.fillMaxSize()) {
        // ---- touch layer
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(locked) {
                    // Taps are read by hand, not with the ready-made detector: that one holds every tap
                    // back to see whether a second follows, so "keep tapping to skip further" gave one
                    // skip for every two quick taps, and a slower tap counted a third of a second late.
                    // Here a tap that continues a skip counts the moment the finger lifts.
                    val doubleTapMs = viewConfiguration.doubleTapTimeoutMillis
                    val longPressMs = viewConfiguration.longPressTimeoutMillis
                    var lastTapUp = 0L          // when a tap that may still become a double tap was lifted
                    var single: Job? = null     // the waiting "it was only one tap" action
                    coroutineScope {
                        val scope = this
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            val second = lastTapUp != 0L && down.uptimeMillis - lastTapUp <= doubleTapMs
                            if (second) single?.cancel()
                            var up: PointerInputChange? = null
                            val held = try {
                                withTimeout(longPressMs) { up = waitForUpOrCancellation() }
                                false
                            } catch (_: PointerEventTimeoutCancellationException) {
                                true
                            }
                            if (held) {
                                // Hold: 2x for as long as the finger stays down.
                                lastTapUp = 0L
                                val now = PlayerEngine.state.value
                                if (!locked && now.playing && holdSpeed == null) {
                                    holdSpeed = now.speed
                                    PlayerEngine.setSpeed(2f)
                                    controlsVisible = false
                                }
                                do {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                                holdSpeed?.let { PlayerEngine.setSpeed(it) }
                                holdSpeed = null
                                return@awaitEachGesture
                            }
                            val lifted = up
                            if (lifted == null) {       // became a drag or a pinch
                                lastTapUp = 0L
                                return@awaitEachGesture
                            }
                            lifted.consume()
                            val w = size.width
                            val x = lifted.position.x
                            val side = if (x < w / 2f) -1 else 1
                            val flash = skipFlash
                            when {
                                locked -> {
                                    lastTapUp = 0L
                                    unlockHint++
                                }
                                // Keep tapping to skip further: every tap counts, at once.
                                flash != null && flash.direction == side -> {
                                    lastTapUp = 0L
                                    single?.cancel()
                                    skip(side)
                                }
                                second -> {
                                    lastTapUp = 0L
                                    when {
                                        x < w / 3f -> skip(-1)
                                        x > w * 2f / 3f -> skip(1)
                                        else -> {
                                            // Middle: pause or resume, with nothing appearing on the picture.
                                            if (PlayerEngine.state.value.playing) quietPause = true
                                            PlayerEngine.togglePlay()
                                        }
                                    }
                                }
                                else -> {
                                    lastTapUp = lifted.uptimeMillis
                                    single = scope.launch {
                                        delay(doubleTapMs)
                                        lastTapUp = 0L
                                        controlsVisible = !controlsVisible
                                    }
                                }
                            }
                        }
                    }
                }
                .pointerInput(locked) {
                    if (locked) return@pointerInput
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val edge = 24.dp.toPx()
                        // Leave the screen edges to Android's own gestures.
                        val atEdge = down.position.y < 40.dp.toPx() || down.position.y > size.height - 32.dp.toPx() ||
                            down.position.x < edge || down.position.x > size.width - edge
                        var mode = if (atEdge) -1 else 0     // 0 undecided, 2 pull down, 3 pinch, -1 ignore
                        var total = Offset.Zero
                        var zoom = 1f
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            // While holding for 2x, moving the finger does nothing else.
                            if (holdSpeed != null && mode == 0) mode = -1
                            if (pressed.size >= 2) {
                                if (mode == 2) onPullEnd(false)
                                mode = 3
                                zoom *= event.calculateZoom()
                                event.changes.forEach { it.consume() }
                            } else if (mode == 0 || mode == 2) {
                                val change = pressed.first()
                                total += change.positionChange()
                                if (mode == 0 && total.getDistance() > slop) {
                                    // Only a mostly-downward drag does something; sideways and upward drags are ignored.
                                    if (total.y > 0 && abs(total.y) >= abs(total.x)) {
                                        mode = 2
                                        controlsVisible = false
                                    } else {
                                        mode = -1
                                    }
                                }
                                if (mode == 2) {
                                    onPull((total.y / (size.height * 0.8f)).coerceIn(0f, 1f))
                                    change.consume()
                                }
                            }
                        }
                        when (mode) {
                            2 -> onPullEnd(total.y > size.height * 0.13f)
                            3 -> {
                                val current = PlayerEngine.state.value.scale
                                if (zoom > 1.12f && current != ScaleMode.FILL) {
                                    PlayerEngine.setScale(ScaleMode.FILL)
                                    message = "Zoomed to fill"
                                } else if (zoom < 0.9f && current != ScaleMode.FIT) {
                                    PlayerEngine.setScale(ScaleMode.FIT)
                                    message = "Original"
                                }
                            }
                        }
                    }
                }
        )

        // ---- double-tap feedback: arrows and the seconds on the side that was tapped. Nothing covers the
        // picture; a faint dark glow right behind the words keeps them readable on a bright scene.
        skipFlash?.let { flash ->
            val back = flash.direction < 0
            Box(
                Modifier
                    .align(if (back) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxWidth(1f / 3f),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .background(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent)))
                        .padding(horizontal = 36.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        if (back) Icons.Rounded.FastRewind else Icons.Rounded.FastForward,
                        contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp),
                    )
                    Text("${flash.seconds} seconds", color = Color.White, fontSize = 13.sp)
                }
            }
        }

        // ---- controls
        AnimatedVisibility(
            visible = controlsVisible && !locked && sheet == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            VideoControls(
                st = st,
                scrubbing = scrubMs != null,
                onInteraction = { interaction++ },
                onMinimise = onMinimise,
                onRotate = onRotate,
                onSubtitles = { sheet = SheetPage.SUBTITLES },
                onSettings = { sheet = SheetPage.MAIN },
                onScrub = { scrubMs = it },
            )
        }

        // ---- small notices near the top
        val pill = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 56.dp)
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
        when {
            holdSpeed != null -> Row(pill.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("2x", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.FastForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            scrubMs != null -> Text(
                formatTime(scrubMs ?: 0), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                modifier = pill.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            message != null -> Text(
                message ?: "", color = Color.White, fontSize = 14.sp,
                modifier = pill.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        // ---- lock: touches do nothing until the pill is tapped
        if (locked && unlockHint > 0) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 56.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .clickable {
                        locked = false
                        controlsVisible = true
                    }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Tap to unlock", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }

        // ---- menus
        sheet?.let { page ->
            PlayerSheet(
                st = st,
                page = page,
                onPage = { sheet = it },
                onLock = {
                    sheet = null
                    locked = true
                    unlockHint++
                },
                onPip = {
                    sheet = null
                    onPip()
                },
                onPickSubtitle = {
                    sheet = null
                    onPickSubtitle()
                },
            )
        }
    }
}

@Composable
private fun VideoControls(
    st: PlayerState,
    scrubbing: Boolean,
    onInteraction: () -> Unit,
    onMinimise: () -> Unit,
    onRotate: () -> Unit,
    onSubtitles: () -> Unit,
    onSettings: () -> Unit,
    onScrub: (Long?) -> Unit,
) {
    val white = IconButtonDefaults.iconButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.3f))

    // The controls keep clear of the camera wherever it is. Upright, the top row sits below it. Sideways, the
    // camera is on a side edge and both sides leave the same room for it. Either way the title never sits right
    // at the top edge of the screen: it keeps a little room, less sideways because the screen is much shorter.
    val upright = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    val topEdge = WindowInsets.displayCutout.only(WindowInsetsSides.Vertical)
        .union(WindowInsets(top = if (upright) 16.dp else 8.dp))
    val sides = cameraSides()

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))) {
        if (!scrubbing) {
            // top: shrink arrow, name, subtitles, settings
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(topEdge.union(sides))
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onMinimise, colors = white) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Shrink player", modifier = Modifier.size(30.dp))
                }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        st.entry?.title ?: "",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        st.entry?.folderName ?: "",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onInteraction(); onSubtitles() }, colors = white) {
                    Icon(Icons.Outlined.ClosedCaption, contentDescription = "Subtitles")
                }
                IconButton(onClick = { onInteraction(); onSettings() }, colors = white) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                }
            }

            // middle: previous, play or pause, next
            Row(
                Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(36.dp),
            ) {
                IconButton(
                    onClick = { onInteraction(); PlayerEngine.previous() },
                    enabled = st.hasPrevious,
                    modifier = Modifier.size(44.dp).background(Shade, CircleShape),
                    colors = white,
                ) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(28.dp))
                }
                IconButton(
                    onClick = { onInteraction(); PlayerEngine.togglePlay() },
                    modifier = Modifier.size(64.dp).background(Shade, CircleShape),
                    colors = white,
                ) {
                    Icon(
                        when {
                            st.ended -> Icons.Rounded.Replay
                            st.playing -> Icons.Rounded.Pause
                            else -> Icons.Rounded.PlayArrow
                        },
                        contentDescription = if (st.ended) "Replay" else if (st.playing) "Pause" else "Play",
                        modifier = Modifier.size(if (st.ended) 36.dp else 42.dp),
                    )
                }
                IconButton(
                    onClick = { onInteraction(); PlayerEngine.next() },
                    enabled = st.hasNext,
                    modifier = Modifier.size(44.dp).background(Shade, CircleShape),
                    colors = white,
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(28.dp))
                }
            }
        }

        // bottom: time, rotate, seek bar
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Vertical).union(sides))
                .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
        ) {
            if (!scrubbing) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TimePill(st.durationMs)
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { onInteraction(); onRotate() },
                        modifier = Modifier.size(36.dp).background(Shade, CircleShape),
                        colors = white,
                    ) {
                        Icon(Icons.Outlined.ScreenRotation, contentDescription = "Rotate", modifier = Modifier.size(20.dp))
                    }
                }
            }
            PlayerSeekBar(
                durationMs = st.durationMs,
                onScrub = {
                    onInteraction()
                    onScrub(it)
                },
            )
        }
    }
}

/** "1:19 / 10:35". Reads the position itself so only this text redraws as time passes. */
@Composable
private fun TimePill(durationMs: Long) {
    val position by PlayerEngine.position.collectAsState()
    Text(
        "${formatTime(position)} / ${formatTime(durationMs)}",
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.background(Shade, RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/**
 * The thin seek line with its dot. Touching anywhere on it jumps there and dragging scrubs;
 * [onScrub] gets the time under the finger while it is down and null when it lifts.
 */
@Composable
fun PlayerSeekBar(
    durationMs: Long,
    modifier: Modifier = Modifier,
    inactive: Color = Color.White.copy(alpha = 0.3f),
    onScrub: (Long?) -> Unit = {},
) {
    val position by PlayerEngine.position.collectAsState()
    var drag by remember { mutableStateOf<Float?>(null) }
    val fraction = drag ?: if (durationMs > 0) (position.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val accent = PlayerColors.accent

    Canvas(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(durationMs) {
                if (durationMs <= 0) return@pointerInput
                val pad = 8.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var f = ((down.position.x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)
                    drag = f
                    onScrub((f * durationMs).toLong())
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        f = ((change.position.x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)
                        drag = f
                        onScrub((f * durationMs).toLong())
                        change.consume()
                    }
                    PlayerEngine.seekTo((f * durationMs).toLong())
                    drag = null
                    onScrub(null)
                }
            }
    ) {
        val pad = 8.dp.toPx()
        val y = size.height / 2f
        val w = size.width - 2 * pad
        val stroke = (if (drag != null) 4.dp else 3.dp).toPx()
        drawLine(inactive, Offset(pad, y), Offset(pad + w, y), strokeWidth = stroke, cap = StrokeCap.Round)
        if (fraction > 0f) drawLine(accent, Offset(pad, y), Offset(pad + w * fraction, y), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(accent, radius = (if (drag != null) 9.dp else 6.dp).toPx(), center = Offset(pad + w * fraction, y))
    }
}
