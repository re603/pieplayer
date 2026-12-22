package app.pieplayer.phone.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.SlowMotionVideo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pieplayer.phone.data.Prefs
import app.pieplayer.phone.playback.PlayerEngine
import app.pieplayer.phone.playback.PlayerState
import app.pieplayer.phone.playback.ScaleMode
import kotlin.math.roundToInt

enum class SheetPage { MAIN, SPEED, SUBTITLES, AUDIO, SIZE }

private val SPEED_CHIPS = listOf(0.5f, 1f, 1.25f, 1.5f, 2f, 3f)

fun speedLabel(speed: Float): String {
    val hundredths = (speed * 100).roundToInt()
    val text = when {
        hundredths % 100 == 0 -> (hundredths / 100).toString()
        hundredths % 10 == 0 -> "%.1f".format(hundredths / 100f)
        else -> "%.2f".format(hundredths / 100f)
    }
    return text + "x"
}

private fun setSpeedStepped(value: Float) {
    val stepped = ((value * 20).roundToInt() / 20f).coerceIn(0.25f, 4f)
    if (stepped != PlayerEngine.state.value.speed) PlayerEngine.setSpeed(stepped)
}

/**
 * The player's menu: a rounded sheet that comes up from the bottom over a dimmed picture.
 * The first page lists the options; each opens its own page.
 */
@Composable
fun PlayerSheet(
    st: PlayerState,
    page: SheetPage,
    onPage: (SheetPage?) -> Unit,
    onLock: () -> Unit,
    onPip: () -> Unit,
    onPickSubtitle: () -> Unit,
) {
    val backgroundPlay by Prefs.backgroundPlay.collectAsState()
    val autoplay by Prefs.autoplay.collectAsState()
    val loop by Prefs.loop.collectAsState()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onPage(null) } }
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Vertical)))
                .padding(8.dp)
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(PlayerColors.sheet)
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
                .padding(bottom = 8.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 8.dp, bottom = 6.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(2.dp))
            )
            when (page) {
                SheetPage.MAIN -> {
                    OptionRow(Icons.Outlined.SlowMotionVideo, "Playback speed", speedLabel(st.speed)) { onPage(SheetPage.SPEED) }
                    if (!st.audioOnly) {
                        val sub = st.subTracks.firstOrNull { it.id == st.subTrack }?.name ?: "Off"
                        OptionRow(Icons.Outlined.ClosedCaption, "Subtitles", sub) { onPage(SheetPage.SUBTITLES) }
                    }
                    val audio = st.audioTracks.firstOrNull { it.id == st.audioTrack }?.name ?: ""
                    OptionRow(Icons.Outlined.Audiotrack, "Audio track", audio) { onPage(SheetPage.AUDIO) }
                    OptionRow(Icons.AutoMirrored.Outlined.PlaylistPlay, "Autoplay", if (autoplay) "On" else "Off", chevron = false) {
                        PlayerEngine.setAutoplay(!autoplay)
                    }
                    OptionRow(Icons.Outlined.Repeat, "Loop", if (loop) "On" else "Off", chevron = false) {
                        PlayerEngine.setLoop(!loop)
                    }
                    if (!st.audioOnly) {
                        OptionRow(Icons.Outlined.AspectRatio, "Picture size", st.scale.label) { onPage(SheetPage.SIZE) }
                        OptionRow(Icons.Outlined.Lock, "Lock screen", null, chevron = false, onClick = onLock)
                        OptionRow(
                            Icons.Outlined.Headphones, "Play in background", if (backgroundPlay) "On" else "Off", chevron = false,
                        ) { PlayerEngine.setBackgroundPlay(!backgroundPlay) }
                        OptionRow(Icons.Outlined.PictureInPictureAlt, "Picture-in-picture", null, chevron = false, onClick = onPip)
                    }
                }
                SheetPage.SPEED -> {
                    PageTitle("Playback speed") { onPage(SheetPage.MAIN) }
                    SpeedPage(st)
                }
                SheetPage.SUBTITLES -> {
                    PageTitle("Subtitles") { onPage(SheetPage.MAIN) }
                    SubtitlesPage(st, onPickSubtitle)
                }
                SheetPage.AUDIO -> {
                    PageTitle("Audio track") { onPage(SheetPage.MAIN) }
                    if (st.audioTracks.isEmpty()) {
                        Text("No audio in this file", color = PlayerColors.textDim, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    }
                    st.audioTracks.forEach { track ->
                        ChoiceRow(track.name, track.id == st.audioTrack) { PlayerEngine.setAudioTrack(track.id) }
                    }
                    if (!st.audioOnly) StepperRow("Audio timing", st.audioDelayMs) { PlayerEngine.setAudioDelay(it) }
                }
                SheetPage.SIZE -> {
                    PageTitle("Picture size") { onPage(SheetPage.MAIN) }
                    ScaleMode.entries.forEach { mode ->
                        ChoiceRow(
                            when (mode) {
                                ScaleMode.FIT -> "Fit (whole picture)"
                                ScaleMode.FILL -> "Fill (no black bars)"
                                ScaleMode.STRETCH -> "Stretch"
                            },
                            st.scale == mode,
                        ) { PlayerEngine.setScale(mode) }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionRow(icon: ImageVector, label: String, value: String?, chevron: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).clickable(onClick = onClick).padding(start = 18.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = PlayerColors.text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, color = PlayerColors.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Text(
            value ?: "",
            color = PlayerColors.textDim,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
        if (chevron) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = PlayerColors.textDim)
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
private fun PageTitle(text: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).clickable(onClick = onBack).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to options", tint = PlayerColors.text, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(text, color = PlayerColors.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp)) {
            if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = PlayerColors.text)
        }
        Spacer(Modifier.width(18.dp))
        Text(
            text,
            color = PlayerColors.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(PlayerColors.sheetChip).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = PlayerColors.text)
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Color.Black else PlayerColors.text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color.White else PlayerColors.sheetChip)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@Composable
private fun StepperRow(label: String, valueMs: Long, onChange: (Long) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = PlayerColors.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        RoundButton(Icons.Rounded.Remove, "Earlier") { onChange(valueMs - 100) }
        Text(
            (if (valueMs > 0) "+" else "") + "%.1f s".format(valueMs / 1000f),
            color = PlayerColors.text,
            modifier = Modifier.width(68.dp).clickable { onChange(0) },
            textAlign = TextAlign.Center,
        )
        RoundButton(Icons.Rounded.Add, "Later") { onChange(valueMs + 100) }
    }
}

@Composable
private fun ColumnScope.SpeedPage(st: PlayerState) {
    Text(
        "%.2fx".format(st.speed),
        color = PlayerColors.text,
        fontSize = 18.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp, bottom = 4.dp),
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.Rounded.Remove, "Slower") { setSpeedStepped(st.speed - 0.05f) }
        ThinSlider(st.speed.coerceIn(0.25f, 4f), 0.25f, 4f, Modifier.weight(1f).padding(horizontal = 6.dp)) { setSpeedStepped(it) }
        RoundButton(Icons.Rounded.Add, "Faster") { setSpeedStepped(st.speed + 0.05f) }
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SPEED_CHIPS.forEach { speed ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Chip("%.2f".format(speed).trimEnd('0').let { if (it.endsWith('.')) it + "0" else it }, st.speed == speed) {
                    PlayerEngine.setSpeed(speed)
                }
                if (speed == 1f) Text("Normal", color = PlayerColors.textDim, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

@Composable
private fun SubtitlesPage(st: PlayerState, onPickSubtitle: () -> Unit) {
    val subtitleSize by Prefs.subtitleSize.collectAsState()
    if (st.preparing) {
        // Only in the first seconds after installing: the phone's fonts are still being read.
        Text(
            "First-time setup: subtitles appear in a few seconds.",
            color = PlayerColors.textDim, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }
    ChoiceRow("Off", st.subTrack == -1) { PlayerEngine.setSubTrack(-1) }
    st.subTracks.forEach { track ->
        ChoiceRow(track.name, track.id == st.subTrack) { PlayerEngine.setSubTrack(track.id) }
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPickSubtitle).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null, tint = PlayerColors.text)
        Spacer(Modifier.width(18.dp))
        Text("Open subtitle file…", color = PlayerColors.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color.White.copy(alpha = 0.1f))
    StepperRow("Subtitle timing", st.subDelayMs) { PlayerEngine.setSubDelay(it) }
    Text(
        "Subtitle size",
        color = PlayerColors.text, fontSize = 15.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 18.dp, top = 10.dp, bottom = 8.dp),
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("Small", "Normal", "Large", "Extra large").forEachIndexed { i, label ->
            Chip(label, subtitleSize == i) { PlayerEngine.setSubtitleSize(i) }
        }
    }
}

/** A thin line with a round handle, for picking a value between [from] and [to]. */
@Composable
private fun ThinSlider(value: Float, from: Float, to: Float, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    Canvas(
        modifier
            .height(36.dp)
            .pointerInput(from, to) {
                val pad = 8.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun at(x: Float) = from + ((x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f) * (to - from)
                    change(at(down.position.x))
                    while (true) {
                        val event = awaitPointerEvent()
                        val c = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        change(at(c.position.x))
                        c.consume()
                    }
                }
            }
    ) {
        val pad = 8.dp.toPx()
        val y = size.height / 2f
        val w = size.width - 2 * pad
        val x = pad + w * ((value - from) / (to - from)).coerceIn(0f, 1f)
        drawLine(Color.White.copy(alpha = 0.25f), Offset(pad, y), Offset(pad + w, y), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        drawLine(Color.White, Offset(pad, y), Offset(x, y), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(x, y))
    }
}
