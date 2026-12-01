package app.pieplayer.phone.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.media.AudioManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.pieplayer.phone.data.Prefs
import app.pieplayer.phone.data.formatTime
import app.pieplayer.phone.playback.PlayerEngine
import app.pieplayer.phone.playback.PlayerState
import app.pieplayer.phone.playback.ScaleMode
import kotlinx.coroutines.delay
import org.videolan.libvlc.util.VLCVideoLayout
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class Panel { NONE, TRACKS, SPEED }

private data class GestureInfo(val icon: ImageVector, val text: String)

/** The file load for which the "Resumed from" notice was already shown. */
private var resumeNoticeShownFor = -1

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f, 4f)

private fun speedLabel(speed: Float): String =
    (if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString().trimEnd('0')) + "x"

@Composable
fun PlayerScreen(
    inPip: Boolean,
    createVideoLayout: (Context) -> VLCVideoLayout,
    onClose: () -> Unit,
    onRotate: () -> Unit,
    onPip: () -> Unit,
    onPickSubtitle: () -> Unit,
) {
    val st by PlayerEngine.state.collectAsState()

    // A video with nothing after it closes when it finishes.
    LaunchedEffect(st.ended, st.audioOnly) {
        if (st.ended && !st.audioOnly) onClose()
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = createVideoLayout, modifier = Modifier.fillMaxSize())

        when {
            st.entry == null -> {}
            st.audioOnly -> AudioPlayer(st, onClose)
            !inPip -> VideoOverlay(st, onClose, onRotate, onPip, onPickSubtitle)
        }

        if (st.buffering && !st.audioOnly && st.error == null && st.entry != null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(44.dp), color = Color.White)
        }
        if (st.preparing && st.error == null) {
            Text(
                "Getting ready for first use…",
                color = if (st.audioOnly) MaterialTheme.colorScheme.onBackground else Color.White,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center).padding(top = 120.dp),
            )
        }

        val error = st.error
        if (error != null && !inPip) {
            ErrorBox(error, hasNext = st.hasNext, onClose = onClose)
        }
    }
}

// ====================================================================== video

@Composable
private fun VideoOverlay(
    st: PlayerState,
    onClose: () -> Unit,
    onRotate: () -> Unit,
    onPip: () -> Unit,
    onPickSubtitle: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var unlockHint by remember { mutableIntStateOf(0) }
    var panel by remember { mutableStateOf(Panel.NONE) }
    var interaction by remember { mutableIntStateOf(0) }
    var gestureInfo by remember { mutableStateOf<GestureInfo?>(null) }
    var skipFlash by remember { mutableStateOf<Pair<Int, Int>?>(null) }   // direction, counter
    var resumeNotice by remember { mutableStateOf(0L) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(controlsVisible, st.playing, interaction, panel) {
        if (controlsVisible && st.playing && panel == Panel.NONE) {
            delay(3500)
            controlsVisible = false
        }
    }
    // A paused video always shows its controls, so it is obvious why nothing is moving.
    LaunchedEffect(st.playing, panel) {
        if (!st.playing && panel == Panel.NONE) controlsVisible = true
    }
    LaunchedEffect(st.entry?.key) {
        panel = Panel.NONE
    }
    LaunchedEffect(st.loadId) {
        if (panel == Panel.NONE) controlsVisible = true
        if (st.resumedFromMs > 0 && resumeNoticeShownFor != st.loadId) {
            resumeNoticeShownFor = st.loadId
            resumeNotice = st.resumedFromMs
            delay(5000)
            resumeNotice = 0
        }
    }
    LaunchedEffect(skipFlash) {
        if (skipFlash != null) {
            delay(650)
            skipFlash = null
        }
    }
    LaunchedEffect(unlockHint) {
        if (unlockHint > 0) {
            delay(4000)
            unlockHint = 0
        }
    }
    LaunchedEffect(message) {
        if (message != null) {
            delay(1500)
            message = null
        }
    }

    BackHandler {
        when {
            panel != Panel.NONE -> panel = Panel.NONE
            locked -> unlockHint++
            else -> onClose()
        }
    }

    Box(Modifier.fillMaxSize()) {
        // ---- touch layer: tap, double-tap, swipes
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(locked) {
                    detectTapGestures(
                        onTap = {
                            if (locked) unlockHint++ else controlsVisible = !controlsVisible
                        },
                        onDoubleTap = { offset ->
                            if (locked) {
                                unlockHint++
                            } else {
                                val w = size.width
                                when {
                                    offset.x < w * 0.35f -> {
                                        PlayerEngine.seekBy(-10_000)
                                        skipFlash = -1 to ((skipFlash?.second ?: 0) + 1)
                                    }
                                    offset.x > w * 0.65f -> {
                                        PlayerEngine.seekBy(10_000)
                                        skipFlash = 1 to ((skipFlash?.second ?: 0) + 1)
                                    }
                                    else -> PlayerEngine.togglePlay()
                                }
                            }
                        },
                    )
                }
                .pointerInput(locked) {
                    if (locked) return@pointerInput
                    var mode = 0            // 0 undecided, 1 seek, 2 volume, 3 brightness, -1 ignore
                    var total = Offset.Zero
                    var startX = 0f
                    var startPosition = 0L
                    var startValue = 0f
                    var seekTarget = -1L
                    detectDragGestures(
                        onDragStart = { o ->
                            total = Offset.Zero
                            startX = o.x
                            seekTarget = -1L
                            val edge = 28.dp.toPx()
                            val band = 56.dp.toPx()
                            // Leave the screen edges to Android's own gestures.
                            mode = if (o.y < band || o.y > size.height - band || o.x < edge || o.x > size.width - edge) -1 else 0
                        },
                        onDrag = { change, amount ->
                            if (mode == -1) return@detectDragGestures
                            total += amount
                            if (mode == 0) {
                                if (abs(total.x) > abs(total.y)) {
                                    mode = 1
                                    startPosition = PlayerEngine.position.value
                                } else if (startX > size.width / 2f) {
                                    mode = 2
                                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    startValue = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                                } else {
                                    mode = 3
                                    startValue = currentBrightness(activity)
                                }
                            }
                            when (mode) {
                                1 -> {
                                    val duration = PlayerEngine.state.value.durationMs
                                    val delta = (total.x / size.width * 120_000f).toLong()
                                    val target = (startPosition + delta).coerceIn(0, duration.coerceAtLeast(0))
                                    seekTarget = target
                                    val diff = target - startPosition
                                    val sign = if (diff >= 0) "+" else "−"
                                    gestureInfo = GestureInfo(
                                        if (diff >= 0) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                                        "${formatTime(target)}  ($sign${formatTime(abs(diff))})",
                                    )
                                }
                                2 -> {
                                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val v = (startValue - total.y / (size.height * 0.7f)).coerceIn(0f, 1f)
                                    runCatching {
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).roundToInt(), 0)
                                    }
                                    gestureInfo = GestureInfo(Icons.AutoMirrored.Rounded.VolumeUp, "${(v * 100).roundToInt()}%")
                                }
                                3 -> {
                                    val v = (startValue - total.y / (size.height * 0.7f)).coerceIn(0.01f, 1f)
                                    activity?.window?.let { w ->
                                        w.attributes = w.attributes.apply { screenBrightness = v }
                                    }
                                    gestureInfo = GestureInfo(Icons.Rounded.BrightnessMedium, "${(v * 100).roundToInt()}%")
                                }
                            }
                            change.consume()
                        },
                        onDragEnd = {
                            if (mode == 1 && seekTarget >= 0) PlayerEngine.seekTo(seekTarget)
                            gestureInfo = null
                        },
                        onDragCancel = { gestureInfo = null },
                    )
                }
        )

        // ---- double-tap feedback
        skipFlash?.let { (direction, _) ->
            Box(
                Modifier
                    .align(if (direction < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 48.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (direction < 0) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
                        contentDescription = null, tint = Color.White,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (direction < 0) "−10 s" else "+10 s", color = Color.White)
                }
            }
        }

        // ---- swipe feedback
        gestureInfo?.let { info ->
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 72.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(info.icon, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(10.dp))
                Text(info.text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
        }

        message?.let { text ->
            Text(
                text,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 72.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }

        // ---- controls
        AnimatedVisibility(
            visible = controlsVisible && !locked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            VideoControls(
                st = st,
                onInteraction = { interaction++ },
                onClose = onClose,
                onRotate = onRotate,
                onPip = onPip,
                onTracks = {
                    panel = Panel.TRACKS
                    controlsVisible = false
                },
                onSpeed = {
                    panel = Panel.SPEED
                    controlsVisible = false
                },
                onLock = {
                    locked = true
                    unlockHint++
                },
                onMessage = { message = it },
            )
        }

        // ---- "resumed" notice
        if (resumeNotice > 0 && !locked) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Resumed from ${formatTime(resumeNotice)}", color = Color.White, fontSize = 14.sp)
                TextButton(onClick = {
                    resumeNotice = 0
                    PlayerEngine.seekTo(0)
                }) { Text("Start over") }
            }
        }

        // ---- lock
        if (locked && unlockHint > 0) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconButton(
                    onClick = {
                        locked = false
                        controlsVisible = true
                    },
                    modifier = Modifier.size(64.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape),
                ) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = "Unlock", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text("Screen locked · tap to unlock", color = Color.White, fontSize = 13.sp)
            }
        }

        // ---- side panels
        if (panel != Panel.NONE) {
            SidePanel(onDismiss = { panel = Panel.NONE }) {
                when (panel) {
                    Panel.TRACKS -> TracksPanel(st, showSubtitles = true, onPickSubtitle = {
                        panel = Panel.NONE
                        onPickSubtitle()
                    })
                    Panel.SPEED -> SpeedPanel(st)
                    Panel.NONE -> {}
                }
            }
        }
    }
}

private fun currentBrightness(activity: Activity?): Float {
    val window = activity?.window ?: return 0.5f
    val own = window.attributes.screenBrightness
    if (own >= 0f) return own
    return runCatching {
        Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
    }.getOrDefault(0.5f).coerceIn(0.01f, 1f)
}

@Composable
private fun VideoControls(
    st: PlayerState,
    onInteraction: () -> Unit,
    onClose: () -> Unit,
    onRotate: () -> Unit,
    onPip: () -> Unit,
    onTracks: () -> Unit,
    onSpeed: () -> Unit,
    onLock: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val backgroundPlay by Prefs.backgroundPlay.collectAsState()
    val white = IconButtonDefaults.iconButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.3f))

    Box(Modifier.fillMaxSize()) {
        // top bar
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose, colors = white) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                st.entry?.title ?: "",
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            IconButton(onClick = { onInteraction(); onTracks() }, colors = white) {
                Icon(Icons.Rounded.Subtitles, contentDescription = "Audio and subtitles")
            }
            IconButton(
                onClick = {
                    onInteraction()
                    PlayerEngine.setBackgroundPlay(!backgroundPlay)
                    onMessage(if (!backgroundPlay) "Keeps playing in the background" else "Background play off")
                },
                colors = white,
            ) {
                Icon(
                    Icons.Rounded.Headphones,
                    contentDescription = "Keep playing in background",
                    tint = if (backgroundPlay) MaterialTheme.colorScheme.primary else Color.White,
                )
            }
            IconButton(onClick = onPip, colors = white) {
                Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture-in-picture")
            }
        }

        // centre transport
        Row(
            Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconButton(onClick = { onInteraction(); PlayerEngine.previous() }, enabled = st.hasPrevious, colors = white) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = { onInteraction(); PlayerEngine.seekBy(-10_000) }, colors = white) {
                Icon(Icons.Rounded.Replay10, contentDescription = "Back 10 seconds", modifier = Modifier.size(32.dp))
            }
            IconButton(
                onClick = { onInteraction(); PlayerEngine.togglePlay() },
                modifier = Modifier.size(72.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape),
                colors = white,
            ) {
                Icon(
                    if (st.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (st.playing) "Pause" else "Play",
                    modifier = Modifier.size(44.dp),
                )
            }
            IconButton(onClick = { onInteraction(); PlayerEngine.seekBy(10_000) }, colors = white) {
                Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = { onInteraction(); PlayerEngine.next() }, enabled = st.hasNext, colors = white) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(32.dp))
            }
        }

        // bottom bar
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 10.dp),
        ) {
            SeekRow(st.durationMs, Color.White, onInteraction)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onLock, colors = white) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Lock screen")
                }
                IconButton(onClick = { onInteraction(); onRotate() }, colors = white) {
                    Icon(Icons.Rounded.ScreenRotation, contentDescription = "Rotate")
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    onInteraction()
                    val next = ScaleMode.entries[(st.scale.ordinal + 1) % ScaleMode.entries.size]
                    PlayerEngine.setScale(next)
                    onMessage(next.label)
                }) {
                    Icon(Icons.Rounded.AspectRatio, contentDescription = "Picture size", tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(st.scale.label, color = Color.White)
                }
                TextButton(onClick = { onInteraction(); onSpeed() }) {
                    Icon(Icons.Rounded.Speed, contentDescription = "Speed", tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(speedLabel(st.speed), color = Color.White)
                }
            }
        }
    }
}

/** Time, seek bar, total length. Reads the position itself so only this row redraws as time passes. */
@Composable
private fun SeekRow(durationMs: Long, textColor: Color, onInteraction: () -> Unit) {
    val position by PlayerEngine.position.collectAsState()
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(1)
    val shown = dragValue?.let { (it * duration).toLong() } ?: position

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(formatTime(shown), color = textColor, fontSize = 13.sp, modifier = Modifier.widthIn(min = 44.dp), textAlign = TextAlign.Center)
        Slider(
            value = dragValue ?: (position.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = {
                dragValue = it
                onInteraction()
            },
            onValueChangeFinished = {
                dragValue?.let { PlayerEngine.seekTo((it * duration).toLong()) }
                dragValue = null
            },
            enabled = durationMs > 0,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            colors = SliderDefaults.colors(
                inactiveTrackColor = textColor.copy(alpha = 0.3f),
            ),
        )
        Text(formatTime(durationMs), color = textColor, fontSize = 13.sp, modifier = Modifier.widthIn(min = 44.dp), textAlign = TextAlign.Center)
    }
}

// ====================================================================== panels

@Composable
private fun SidePanel(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
    ) {
        Surface(
            color = Color(0xF21E1A17),
            contentColor = Color.White,
            shape = if (landscape) RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
            else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = (if (landscape) Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(360.dp)
            else Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = screenHeight * 0.62f))
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Column(
                Modifier
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun PanelTitle(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 6.dp),
    )
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp)) {
            if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StepperRow(label: String, valueMs: Long, onChange: (Long) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange(valueMs - 100) }) { Icon(Icons.Rounded.Remove, contentDescription = "Earlier") }
        Text(
            (if (valueMs > 0) "+" else "") + "%.1f s".format(valueMs / 1000f),
            modifier = Modifier.width(64.dp).clickable { onChange(0) },
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = { onChange(valueMs + 100) }) { Icon(Icons.Rounded.Add, contentDescription = "Later") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TracksPanel(st: PlayerState, showSubtitles: Boolean, onPickSubtitle: () -> Unit) {
    val subtitleSize by Prefs.subtitleSize.collectAsState()

    PanelTitle("Audio")
    if (st.audioTracks.isEmpty()) {
        Text("No audio in this file", modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Color.White.copy(alpha = 0.7f))
    }
    st.audioTracks.forEach { track ->
        ChoiceRow(track.name, track.id == st.audioTrack) { PlayerEngine.setAudioTrack(track.id) }
    }
    if (showSubtitles) {
        StepperRow("Audio timing", st.audioDelayMs) { PlayerEngine.setAudioDelay(it) }

        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.12f))
        PanelTitle("Subtitles")
        ChoiceRow("Off", st.subTrack == -1) { PlayerEngine.setSubTrack(-1) }
        st.subTracks.forEach { track ->
            ChoiceRow(track.name, track.id == st.subTrack) { PlayerEngine.setSubTrack(track.id) }
        }
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onPickSubtitle).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text("Open subtitle file…")
        }
        StepperRow("Subtitle timing", st.subDelayMs) { PlayerEngine.setSubDelay(it) }
        Text("Subtitle size", modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 4.dp))
        FlowRow(
            Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Small", "Normal", "Large", "Extra large").forEachIndexed { i, label ->
                FilterChip(
                    selected = subtitleSize == i,
                    onClick = { PlayerEngine.setSubtitleSize(i) },
                    label = { Text(label) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedPanel(st: PlayerState) {
    PanelTitle("Playback speed")
    FlowRow(
        Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SPEEDS.forEach { speed ->
            FilterChip(
                selected = st.speed == speed,
                onClick = { PlayerEngine.setSpeed(speed) },
                label = { Text(speedLabel(speed)) },
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

// ====================================================================== audio

@Composable
private fun AudioPlayer(st: PlayerState, onClose: () -> Unit) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var panel by remember { mutableStateOf(Panel.NONE) }

    BackHandler {
        if (panel != Panel.NONE) panel = Panel.NONE else onClose()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().systemBarsPadding()) {
            if (landscape) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverArt(st, Modifier.fillMaxHeight(0.8f).aspectRatio(1f))
                    Spacer(Modifier.width(24.dp))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        AudioDetails(st, onSpeed = { panel = Panel.SPEED }, onTracks = { panel = Panel.TRACKS })
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(56.dp))
                    Spacer(Modifier.weight(0.5f))
                    CoverArt(st, Modifier.fillMaxWidth(0.82f).aspectRatio(1f))
                    Spacer(Modifier.weight(0.5f))
                    AudioDetails(st, onSpeed = { panel = Panel.SPEED }, onTracks = { panel = Panel.TRACKS })
                    Spacer(Modifier.height(24.dp))
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Back to list", modifier = Modifier.size(32.dp))
            }
        }
        if (panel != Panel.NONE) {
            SidePanel(onDismiss = { panel = Panel.NONE }) {
                when (panel) {
                    Panel.SPEED -> SpeedPanel(st)
                    Panel.TRACKS -> TracksPanel(st, showSubtitles = false, onPickSubtitle = {})
                    Panel.NONE -> {}
                }
            }
        }
    }
}

@Composable
private fun CoverArt(st: PlayerState, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        val art = st.art
        if (art != null) {
            Image(art.asImageBitmap(), contentDescription = "Cover", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.4f),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun AudioDetails(st: PlayerState, onSpeed: () -> Unit, onTracks: () -> Unit) {
    val entry = st.entry ?: return
    Text(
        entry.title,
        style = MaterialTheme.typography.titleLarge,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
    Text(
        entry.artist ?: entry.folderName,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 4.dp),
    )
    Spacer(Modifier.height(12.dp))
    SeekRow(st.durationMs, MaterialTheme.colorScheme.onBackground) {}
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        IconButton(onClick = { PlayerEngine.previous() }) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
        }
        IconButton(onClick = { PlayerEngine.seekBy(-10_000) }) {
            Icon(Icons.Rounded.Replay10, contentDescription = "Back 10 seconds", modifier = Modifier.size(30.dp))
        }
        IconButton(
            onClick = { PlayerEngine.togglePlay() },
            modifier = Modifier.size(72.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
        ) {
            Icon(
                when {
                    st.ended -> Icons.Rounded.Replay
                    st.playing -> Icons.Rounded.Pause
                    else -> Icons.Rounded.PlayArrow
                },
                contentDescription = if (st.playing) "Pause" else "Play",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(42.dp),
            )
        }
        IconButton(onClick = { PlayerEngine.seekBy(10_000) }) {
            Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", modifier = Modifier.size(30.dp))
        }
        IconButton(onClick = { PlayerEngine.next() }, enabled = st.hasNext) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onSpeed) {
            Icon(Icons.Rounded.Speed, contentDescription = "Speed")
            Spacer(Modifier.width(6.dp))
            Text(speedLabel(st.speed))
        }
        if (st.audioTracks.size > 1) {
            TextButton(onClick = onTracks) { Text("Audio tracks") }
        }
    }
}

// ====================================================================== error

@Composable
private fun ErrorBox(text: String, hasNext: Boolean, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Surface(
            color = Color(0xFF2B2622),
            contentColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.padding(32.dp).widthIn(max = 380.dp),
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Can't play this file", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(text, textAlign = TextAlign.Center, color = Color.White.copy(alpha = 0.8f))
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (hasNext) {
                        TextButton(onClick = { PlayerEngine.next() }) { Text("Play next") }
                    }
                    Button(onClick = onClose) { Text("Close") }
                }
            }
        }
    }
}
