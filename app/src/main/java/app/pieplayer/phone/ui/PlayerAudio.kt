package app.pieplayer.phone.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pieplayer.phone.data.formatTime
import app.pieplayer.phone.playback.PlayerEngine
import app.pieplayer.phone.playback.PlayerState

private val AudioBackground = Color(0xFF0F0F0F)

/** The full-screen player for an audio file: cover, name, seek bar and buttons. */
@Composable
fun AudioPlayer(st: PlayerState, onMinimise: () -> Unit, onPull: (Float) -> Unit, onPullEnd: (Boolean) -> Unit) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var sheet by remember { mutableStateOf<SheetPage?>(null) }
    val white = IconButtonDefaults.iconButtonColors(contentColor = Color.White)

    BackHandler(enabled = sheet != null) { sheet = null }

    Box(
        Modifier
            .fillMaxSize()
            .background(AudioBackground)
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(Unit) {
                var pulled = 0f
                detectVerticalDragGestures(
                    onDragStart = { pulled = 0f },
                    onDragEnd = { onPullEnd(pulled > size.height * 0.1f) },
                    onDragCancel = { onPullEnd(false) },
                ) { change, amount ->
                    change.consume()
                    pulled = (pulled + amount).coerceAtLeast(0f)
                    onPull((pulled / (size.height * 0.8f)).coerceIn(0f, 1f))
                }
            }
    ) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(cameraSides()))) {
            if (landscape) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverArt(st, Modifier.fillMaxHeight(0.8f).aspectRatio(1f))
                    Spacer(Modifier.width(24.dp))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        AudioDetails(st)
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(56.dp))
                    Spacer(Modifier.weight(0.5f))
                    CoverArt(st, Modifier.fillMaxWidth(0.86f).aspectRatio(1f))
                    Spacer(Modifier.weight(0.5f))
                    AudioDetails(st)
                    Spacer(Modifier.height(28.dp))
                }
            }
            IconButton(onClick = onMinimise, colors = white, modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Shrink player", modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = { sheet = SheetPage.MAIN }, colors = white, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                Icon(Icons.Outlined.Settings, contentDescription = "Settings")
            }
        }
        sheet?.let { page ->
            PlayerSheet(st = st, page = page, onPage = { sheet = it }, onLock = {}, onPip = {}, onPickSubtitle = {})
        }
    }
}

@Composable
private fun CoverArt(st: PlayerState, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF272727)),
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
                tint = Color.White.copy(alpha = 0.5f),
            )
        }
    }
}

@Composable
private fun AudioTimes(durationMs: Long) {
    val position by PlayerEngine.position.collectAsState()
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Text(formatTime(position), color = PlayerColors.textDim, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        Text(formatTime(durationMs), color = PlayerColors.textDim, fontSize = 12.sp)
    }
}

@Composable
private fun AudioDetails(st: PlayerState) {
    val entry = st.entry ?: return
    val white = IconButtonDefaults.iconButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.3f))
    Text(
        entry.title,
        color = PlayerColors.text,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
    Text(
        entry.artist ?: entry.folderName,
        color = PlayerColors.textDim,
        fontSize = 15.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 4.dp),
    )
    Spacer(Modifier.height(14.dp))
    PlayerSeekBar(st.durationMs, inactive = Color.White.copy(alpha = 0.2f))
    AudioTimes(st.durationMs)
    Spacer(Modifier.height(6.dp))
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        IconButton(onClick = { PlayerEngine.previous() }, colors = white) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
        }
        IconButton(onClick = { PlayerEngine.seekBy(-10_000) }, colors = white) {
            Icon(Icons.Rounded.Replay10, contentDescription = "Back 10 seconds", modifier = Modifier.size(28.dp))
        }
        Box(
            Modifier.size(68.dp).clip(CircleShape).background(Color.White).clickable { PlayerEngine.togglePlay() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when {
                    st.ended -> Icons.Rounded.Replay
                    st.playing -> Icons.Rounded.Pause
                    else -> Icons.Rounded.PlayArrow
                },
                contentDescription = if (st.ended) "Replay" else if (st.playing) "Pause" else "Play",
                tint = Color.Black,
                modifier = Modifier.size(40.dp),
            )
        }
        IconButton(onClick = { PlayerEngine.seekBy(10_000) }, colors = white) {
            Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", modifier = Modifier.size(28.dp))
        }
        IconButton(onClick = { PlayerEngine.next() }, enabled = st.hasNext, colors = white) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
        }
    }
}

/** Shown over the player when a file cannot be played. */
@Composable
fun ErrorBox(text: String, hasNext: Boolean, onClose: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(32.dp)
                .widthIn(max = 380.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(PlayerColors.sheet)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Can't play this file", color = PlayerColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(text, textAlign = TextAlign.Center, color = PlayerColors.textDim, fontSize = 14.sp)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hasNext) {
                    Text(
                        "Play next",
                        color = PlayerColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(PlayerColors.sheetChip)
                            .clickable { PlayerEngine.next() }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
                Text(
                    "Close",
                    color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .clickable(onClick = onClose)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }
        }
    }
}
