package app.pieplayer.phone.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pieplayer.phone.R
import app.pieplayer.phone.data.MediaEntry
import app.pieplayer.phone.data.MediaFolder
import app.pieplayer.phone.data.MediaRepository
import app.pieplayer.phone.data.Prefs
import app.pieplayer.phone.data.Progress
import app.pieplayer.phone.data.ProgressStore
import app.pieplayer.phone.data.SortKey
import app.pieplayer.phone.data.Thumbs
import app.pieplayer.phone.data.formatSize
import app.pieplayer.phone.data.formatTime
import app.pieplayer.phone.data.sortedBy
import app.pieplayer.phone.playback.PlayerEngine

private const val LONG_AUDIO_MS = 10 * 60 * 1000L

@Composable
fun LibraryScreen(
    permissionTick: Int,
    onRequestPermission: () -> Unit,
    onPlay: (List<MediaEntry>, Int) -> Unit,
) {
    val context = LocalContext.current
    // Opening a file from the search results puts the keyboard away, so it is not left over the video.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val play: (List<MediaEntry>, Int) -> Unit = { list, index ->
        focusManager.clearFocus()
        keyboardController?.hide()
        onPlay(list, index)
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var videoFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var audioFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val videos by MediaRepository.videos.collectAsState()
    val audio by MediaRepository.audio.collectAsState()
    val loaded by MediaRepository.loadedOnce.collectAsState()
    val sortKey by Prefs.sortKey.collectAsState()
    val sortAsc by Prefs.sortAscending.collectAsState()
    val progress by ProgressStore.all.collectAsState()
    val playerState by PlayerEngine.state.collectAsState()

    val isAudioTab = tab == 1
    val items = if (isAudioTab) audio else videos
    val openFolder = if (isAudioTab) audioFolder else videoFolder
    val hasPermission = remember(permissionTick, tab) {
        if (isAudioTab) MediaRepository.canReadAudio(context) else MediaRepository.canReadVideo(context)
    }

    val folders = remember(items) { MediaRepository.folders(items) }
    val folder = folders.firstOrNull { it.path == openFolder }
    val folderItems = remember(folder, sortKey, sortAsc) { folder?.items?.sortedBy(sortKey, sortAsc) ?: emptyList() }
    val searchResults = remember(items, query, sortKey, sortAsc) {
        if (query.isBlank()) emptyList()
        else items.filter { it.name.contains(query.trim(), ignoreCase = true) }.sortedBy(sortKey, sortAsc)
    }
    val continueWatching = remember(videos, progress) {
        val byKey = videos.associateBy { it.key }
        progress.values.asSequence()
            .filter { !it.finished && it.positionMs > 0 }
            .sortedByDescending { it.updated }
            .mapNotNull { byKey[it.key] }
            .take(10)
            .toList()
    }

    fun closeSearch() {
        searching = false
        query = ""
    }
    fun closeFolder() {
        if (isAudioTab) audioFolder = null else videoFolder = null
    }
    BackHandler(enabled = searching || folder != null) {
        if (searching) closeSearch() else closeFolder()
    }

    // Room at the end of every list for the phone's navigation bar and for the small player.
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listEnd = navBottom + if (playerState.entry != null) 136.dp else 16.dp

    // Same small gap on both sides. Only on a phone whose camera sits where the top bar is (a corner
    // camera, a wide notch) does the page move in, equally on both sides.
    val headerBottom = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this) + 104.dp.roundToPx() }
    val cameraGap = with(LocalDensity.current) { rememberSideCameras().gapFor(0, headerBottom).toDp() }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = cameraGap)
    ) {
        when {
            searching -> SearchBar(
                query = query,
                hint = if (isAudioTab) "Search audio" else "Search videos",
                onQuery = { query = it },
                onClose = ::closeSearch,
            )
            folder != null -> TopBar(onBack = ::closeFolder, onSearch = { searching = true }, sortKey = sortKey, sortAsc = sortAsc)
            else -> {
                TopBar(onBack = null, onSearch = { searching = true }, sortKey = sortKey, sortAsc = sortAsc)
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 6.dp)) {
                    TabPill("Video", tab == 0) { tab = 0 }
                    TabPill("Audio", tab == 1) { tab = 1 }
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            when {
                !hasPermission -> PermissionPrompt(isAudioTab, onRequestPermission)
                !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurfaceVariant, strokeWidth = 3.dp)
                }
                searching -> {
                    if (query.isBlank()) {
                        EmptyMessage("Type part of a file name")
                    } else if (searchResults.isEmpty()) {
                        EmptyMessage("Nothing found for \"${query.trim()}\"")
                    } else {
                        MediaList(searchResults, progress, listEnd, header = null, onPlay = play)
                    }
                }
                folder != null -> key(folder.path, sortKey, sortAsc) {
                    MediaList(folderItems, progress, listEnd, header = folder, onPlay = play)
                }
                items.isEmpty() -> EmptyMessage(
                    if (isAudioTab) "No audio files found on this phone" else "No videos found on this phone"
                )
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = listEnd)) {
                    if (!isAudioTab && continueWatching.isNotEmpty()) {
                        item(key = "continue") {
                            SectionTitle("Continue watching")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(continueWatching, key = { it.key }) { entry ->
                                    ContinueCard(entry, progress[entry.key]) { play(listOf(entry), 0) }
                                }
                            }
                            SectionTitle("Folders")
                        }
                    }
                    items(folders, key = { it.path }) { f ->
                        FolderRow(f, isAudioTab) { if (isAudioTab) audioFolder = f.path else videoFolder = f.path }
                    }
                }
            }
        }
    }
    }
}

// ====================================================================== top of the screen

@Composable
private fun TopBar(onBack: (() -> Unit)?, onSearch: () -> Unit, sortKey: SortKey, sortAsc: Boolean) {
    var sortMenu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.weight(1f))
        } else {
            Spacer(Modifier.width(16.dp))
            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(27.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "PiePlayer",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
        }
        IconButton(onClick = onSearch) {
            Icon(Icons.Outlined.Search, contentDescription = "Search")
        }
        Box {
            IconButton(onClick = { sortMenu = true }) {
                Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort")
            }
            DropdownMenu(
                expanded = sortMenu,
                onDismissRequest = { sortMenu = false },
                shape = RoundedCornerShape(12.dp),
            ) {
                SortKey.entries.forEach { key ->
                    DropdownMenuItem(
                        text = { Text(key.label) },
                        leadingIcon = {
                            if (key == sortKey) Icon(Icons.Rounded.Check, contentDescription = null)
                            else Spacer(Modifier.size(24.dp))
                        },
                        onClick = { Prefs.setSort(key, sortAsc); sortMenu = false },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DropdownMenuItem(
                    text = { Text(if (sortAsc) "Ascending" else "Descending") },
                    leadingIcon = { Spacer(Modifier.size(24.dp)) },
                    onClick = { Prefs.setSort(sortKey, !sortAsc) },
                )
            }
        }
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun TabPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text,
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun SearchBar(query: String, hint: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close search")
        }
        Row(
            Modifier
                .weight(1f)
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(hint, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onBackground),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Outlined.Close, contentDescription = "Clear") }
            } else {
                Spacer(Modifier.width(16.dp))
            }
        }
    }
}

// ====================================================================== pieces

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 10.dp),
    )
}

@Composable
private fun EmptyMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The filled, rounded button used for the main action on a page. */
@Composable
private fun PillButton(text: String, modifier: Modifier = Modifier, icon: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.inverseSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.inverseOnSurface)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.inverseOnSurface)
    }
}

@Composable
private fun PermissionPrompt(isAudio: Boolean, onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            if (isAudio) Icons.Rounded.MusicNote else Icons.Outlined.Movie,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            if (isAudio) "PiePlayer needs permission to see the audio files on this phone."
            else "PiePlayer needs permission to see the videos on this phone.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(20.dp))
        PillButton("Allow access", onClick = onRequest)
    }
}

@Composable
private fun DurationBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .padding(4.dp)
            .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

/** The thin line along the bottom of a thumbnail that shows how far the file was played. */
@Composable
private fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Color.White.copy(alpha = 0.35f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height).background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
fun Thumb(entry: MediaEntry, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(entry.key) { mutableStateOf(Thumbs.cached(entry)) }
    LaunchedEffect(entry.key) {
        if (bitmap == null) bitmap = Thumbs.load(context, entry)
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                if (entry.isAudio) Icons.Rounded.MusicNote else Icons.Outlined.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ====================================================================== folders

@Composable
private fun FolderRow(folder: MediaFolder, isAudio: Boolean, onClick: () -> Unit) {
    val count = folder.items.size
    val first = folder.items.firstOrNull()
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isAudio) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                if (first != null) Thumb(first, Modifier.fillMaxSize())
                else Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            // A stack of cards: the folder's first video on top.
            Column(Modifier.width(160.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.fillMaxWidth(0.84f).height(3.dp)
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.18f), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                )
                Spacer(Modifier.height(1.dp))
                Box(
                    Modifier.fillMaxWidth(0.92f).height(3.dp)
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.32f), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                )
                Spacer(Modifier.height(1.dp))
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))) {
                    if (first != null) Thumb(first, Modifier.fillMaxSize())
                    Row(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.PlaylistPlay, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("$count", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                folder.name,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            val noun = if (isAudio) "audio file" else "video"
            Text(
                "$count $noun${if (count == 1) "" else "s"}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The top of an opened folder: picture, name, how much is in it, and "Play all". */
@Composable
private fun FolderHeader(folder: MediaFolder, items: List<MediaEntry>, onPlayAll: () -> Unit) {
    val first = items.firstOrNull() ?: return
    val isAudio = first.isAudio
    val total = items.sumOf { it.durationMs.coerceAtLeast(0) }
    val info: @Composable () -> Unit = {
        Text(
            folder.name,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        val noun = if (isAudio) "audio file" else "video"
        val parts = buildList {
            add("Folder")
            add("${items.size} $noun${if (items.size == 1) "" else "s"}")
            if (total > 0) add(formatLength(total))
        }
        Text(parts.joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        PillButton("Play all", Modifier.fillMaxWidth(), icon = true, onClick = onPlayAll)
    }
    val sideways = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val edges = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
    if (sideways && !isAudio) {
        // On a sideways screen the picture sits beside the name, so the list starts without scrolling.
        Row(edges, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(240.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
                Thumb(first, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.widthIn(max = 420.dp)) { info() }
        }
    } else {
        Column(edges) {
            if (!isAudio) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
                    Thumb(first, Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(14.dp))
            }
            info()
        }
    }
}

private fun formatLength(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes >= 60 -> "${minutes / 60} h ${minutes % 60} min"
        minutes >= 1 -> "$minutes min"
        else -> "${ms / 1000} s"
    }
}

// ====================================================================== files

@Composable
private fun MediaList(
    list: List<MediaEntry>,
    progress: Map<String, Progress>,
    listEnd: Dp,
    header: MediaFolder?,
    onPlay: (List<MediaEntry>, Int) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = listEnd)) {
        if (header != null) {
            item(key = "header") { FolderHeader(header, list) { onPlay(list, 0) } }
        }
        itemsIndexed(list, key = { _, e -> e.uri.toString() }) { i, entry ->
            MediaRow(entry, progress[entry.key]) { onPlay(list, i) }
        }
    }
}

@Composable
private fun MediaRow(entry: MediaEntry, progress: Progress?, onClick: () -> Unit) {
    val duration = entry.durationMs.takeIf { it > 0 } ?: progress?.durationMs ?: 0L
    val showProgress = progress != null && (progress.finished || progress.positionMs > 0) &&
        (!entry.isAudio || duration >= LONG_AUDIO_MS)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = if (entry.isAudio) 6.dp else 8.dp),
        verticalAlignment = if (entry.isAudio) Alignment.CenterVertically else Alignment.Top,
    ) {
        if (entry.isAudio) {
            Thumb(entry, Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)))
        } else {
            Box(Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))) {
                Thumb(entry, Modifier.fillMaxSize())
                if (duration > 0) DurationBadge(formatTime(duration), Modifier.align(Alignment.BottomEnd))
                if (showProgress) ProgressLine(progress!!.fraction, Modifier.align(Alignment.BottomCenter))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = if (entry.isAudio) 1 else 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            val details = buildList {
                if (entry.isAudio) {
                    entry.artist?.let { add(it) }
                    if (duration > 0) add(formatTime(duration))
                }
                add(formatSize(entry.sizeBytes))
                if (progress?.finished == true && !entry.isAudio) add("Watched")
            }.joinToString(" · ")
            Text(
                details,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showProgress && entry.isAudio) {
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.outlineVariant)) {
                    Box(Modifier.fillMaxWidth(progress!!.fraction).height(2.dp).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}

@Composable
private fun ContinueCard(entry: MediaEntry, progress: Progress?, onClick: () -> Unit) {
    Column(Modifier.width(220.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            Thumb(entry, Modifier.fillMaxSize())
            val duration = entry.durationMs.takeIf { it > 0 } ?: progress?.durationMs ?: 0L
            if (duration > 0) DurationBadge(formatTime(duration), Modifier.align(Alignment.BottomEnd).padding(bottom = 3.dp))
            if (progress != null) ProgressLine(progress.fraction, Modifier.align(Alignment.BottomCenter), height = 4.dp)
        }
        Text(
            entry.title,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
        )
        if (progress != null) {
            Text(
                "${formatTime(progress.positionMs)} / ${formatTime(progress.durationMs)}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, top = 2.dp, bottom = 2.dp),
            )
        }
    }
}
