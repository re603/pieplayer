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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pieplayer.phone.data.MediaEntry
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    permissionTick: Int,
    onRequestPermission: () -> Unit,
    onPlay: (List<MediaEntry>, Int) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var videoFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var audioFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sortMenu by remember { mutableStateOf(false) }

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
    BackHandler(enabled = searching || folder != null) {
        when {
            searching -> closeSearch()
            isAudioTab -> audioFolder = null
            else -> videoFolder = null
        }
    }

    Scaffold(
        topBar = {
            if (searching) {
                SearchBar(
                    query = query,
                    hint = if (isAudioTab) "Search audio" else "Search videos",
                    onQuery = { query = it },
                    onClose = ::closeSearch,
                )
            } else {
                TopAppBar(
                    title = { Text(folder?.name ?: "PiePlayer", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        if (folder != null) {
                            IconButton(onClick = { if (isAudioTab) audioFolder = null else videoFolder = null }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { searching = true }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search")
                        }
                        Box {
                            IconButton(onClick = { sortMenu = true }) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
                            }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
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
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (sortAsc) "Ascending" else "Descending") },
                                    leadingIcon = { Spacer(Modifier.size(24.dp)) },
                                    onClick = { Prefs.setSort(sortKey, !sortAsc) },
                                )
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (playerState.entry != null) MiniPlayer(onOpen = onOpenPlayer)
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!searching && folder == null) {
                PrimaryTabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Video") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Audio") })
                }
            }
            when {
                !hasPermission -> PermissionPrompt(isAudioTab, onRequestPermission)
                !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                searching -> {
                    if (query.isBlank()) {
                        EmptyMessage("Type part of a file name")
                    } else if (searchResults.isEmpty()) {
                        EmptyMessage("Nothing found for \"${query.trim()}\"")
                    } else {
                        MediaList(searchResults, progress, onPlay)
                    }
                }
                folder != null -> key(folder.path, sortKey, sortAsc) { MediaList(folderItems, progress, onPlay) }
                items.isEmpty() -> EmptyMessage(
                    if (isAudioTab) "No audio files found on this phone" else "No videos found on this phone"
                )
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (!isAudioTab && continueWatching.isNotEmpty()) {
                        item(key = "continue") {
                            SectionTitle("Continue watching")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(continueWatching, key = { it.key }) { entry ->
                                    ContinueCard(entry, progress[entry.key]) { onPlay(listOf(entry), 0) }
                                }
                            }
                            SectionTitle("Folders")
                        }
                    }
                    items(folders, key = { it.path }) { f ->
                        FolderRow(
                            name = f.name,
                            count = f.items.size,
                            isAudio = isAudioTab,
                            onClick = { if (isAudioTab) audioFolder = f.path else videoFolder = f.path },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, hint: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(64.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close search")
            }
            TextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text(hint) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, contentDescription = "Clear") }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun EmptyMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            if (isAudio) Icons.Rounded.MusicNote else Icons.Rounded.Movie,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            if (isAudio) "PiePlayer needs permission to see the audio files on this phone."
            else "PiePlayer needs permission to see the videos on this phone.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onRequest) { Text("Allow access") }
    }
}

@Composable
private fun FolderRow(name: String, count: Int, isAudio: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val noun = if (isAudio) "audio file" else "video"
            Text(
                "$count $noun${if (count == 1) "" else "s"}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MediaList(list: List<MediaEntry>, progress: Map<String, Progress>, onPlay: (List<MediaEntry>, Int) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
        itemsIndexed(list, key = { _, e -> e.uri.toString() }) { i, entry ->
            MediaRow(entry, progress[entry.key]) { onPlay(list, i) }
        }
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
                if (entry.isAudio) Icons.Rounded.MusicNote else Icons.Rounded.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MediaRow(entry: MediaEntry, progress: Progress?, onClick: () -> Unit) {
    val duration = entry.durationMs.takeIf { it > 0 } ?: progress?.durationMs ?: 0L
    val showProgress = progress != null && (progress.finished || progress.positionMs > 0) &&
        (!entry.isAudio || duration >= LONG_AUDIO_MS)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (entry.isAudio) {
            Thumb(entry, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
        } else {
            Box(Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))) {
                Thumb(entry, Modifier.fillMaxSize())
                if (duration > 0) {
                    Text(
                        formatTime(duration),
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
                if (showProgress) {
                    LinearProgressIndicator(
                        progress = { progress!!.fraction },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                        trackColor = Color.Black.copy(alpha = 0.4f),
                        drawStopIndicator = {},
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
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
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showProgress && entry.isAudio) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { progress!!.fraction },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    drawStopIndicator = {},
                )
            }
        }
    }
}

@Composable
private fun ContinueCard(entry: MediaEntry, progress: Progress?, onClick: () -> Unit) {
    Column(Modifier.width(168.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
            Thumb(entry, Modifier.fillMaxSize())
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                    trackColor = Color.Black.copy(alpha = 0.4f),
                    drawStopIndicator = {},
                )
            }
        }
        Text(
            entry.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
        if (progress != null) {
            Text(
                "${formatTime(progress.positionMs)} / ${formatTime(progress.durationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
            )
        }
    }
}

/** Bar at the bottom of the lists while something is loaded in the player. */
@Composable
private fun MiniPlayer(onOpen: () -> Unit) {
    val st by PlayerEngine.state.collectAsState()
    val position by PlayerEngine.position.collectAsState()
    val entry = st.entry ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        Column(Modifier.navigationBarsPadding()) {
            LinearProgressIndicator(
                progress = { if (st.durationMs > 0) (position.toFloat() / st.durationMs).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                drawStopIndicator = {},
            )
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val art = st.art
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (art != null) {
                        Image(art.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(if (st.audioOnly) Icons.Rounded.MusicNote else Icons.Rounded.Movie, contentDescription = null)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${formatTime(position)} / ${formatTime(st.durationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { PlayerEngine.togglePlay() }) {
                    Icon(
                        if (st.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (st.playing) "Pause" else "Play",
                    )
                }
                IconButton(onClick = { PlayerEngine.stop() }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }
        }
    }
}
