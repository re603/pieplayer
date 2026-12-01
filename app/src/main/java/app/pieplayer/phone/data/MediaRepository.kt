package app.pieplayer.phone.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Finds the video and audio files on the phone, and makes sense of files handed over by other apps. */
object MediaRepository {
    val videos = MutableStateFlow<List<MediaEntry>>(emptyList())
    val audio = MutableStateFlow<List<MediaEntry>>(emptyList())
    val loadedOnce = MutableStateFlow(false)

    private val mutex = Mutex()

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "mka", "amr", "mid", "midi",
        "ape", "aif", "aiff", "ac3", "dts", "mp2", "m4b", "wv", "awb", "3ga",
    )
    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "m4v", "mkv", "webm", "avi", "mov", "wmv", "flv", "f4v", "mpg", "mpeg", "m2v", "ts", "m2ts", "mts",
        "3gp", "3g2", "vob", "ogv", "rm", "rmvb", "asf", "divx", "mxf",
    )
    val SUBTITLE_EXTENSIONS = setOf("srt", "ass", "ssa", "vtt", "sub", "smi", "ttml")

    fun videoPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun canReadVideo(context: Context) =
        context.checkSelfPermission(videoPermission()) == PackageManager.PERMISSION_GRANTED

    fun canReadAudio(context: Context) =
        context.checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED

    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            var v = if (canReadVideo(app)) query(app, audio = false) else emptyList()
            var a = if (canReadAudio(app)) query(app, audio = true) else emptyList()
            if (Build.VERSION.SDK_INT <= 29 && canReadVideo(app)) {
                // Up to Android 10 the phone's media index skips formats it does not know (AVI, FLV, WMV, WMA...),
                // so look through the folders ourselves and add what it missed.
                val known = HashSet<String>()
                v.forEach { e -> e.path?.let { known += it } }
                a.forEach { e -> e.path?.let { known += it } }
                val extra = runCatching { scanFolders(app, known) }.getOrDefault(emptyList())
                v = v + extra.filter { !it.isAudio }
                a = a + extra.filter { it.isAudio }
            }
            videos.value = v
            audio.value = a
            loadedOnce.value = true
        }
    }

    private fun query(context: Context, audio: Boolean): List<MediaEntry> {
        // The rotation column is only used to open videos in the right direction straight away.
        // If a phone's media index does not have it, ask again without it rather than show nothing.
        if (!audio && Build.VERSION.SDK_INT >= 29) {
            queryInternal(context, audio = false, withRotation = true)?.let { return it }
        }
        return queryInternal(context, audio, withRotation = false) ?: emptyList()
    }

    private fun queryInternal(context: Context, audio: Boolean, withRotation: Boolean): List<MediaEntry>? {
        val collection: Uri = when {
            audio && Build.VERSION.SDK_INT >= 29 -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            audio -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            Build.VERSION.SDK_INT >= 29 -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.DATA)
            add("duration")
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            if (audio) add(MediaStore.Audio.Media.ARTIST) else {
                add(MediaStore.MediaColumns.WIDTH)
                add(MediaStore.MediaColumns.HEIGHT)
                if (withRotation) add("orientation")
            }
        }.toTypedArray()

        val out = ArrayList<MediaEntry>()
        val ok = runCatching {
            context.contentResolver.query(collection, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val path = c.getString(2)
                    val name = c.getString(1) ?: path?.substringAfterLast('/') ?: continue
                    val size = c.getLong(4)
                    if (size <= 0L) continue
                    val artist = if (audio) c.getString(6)?.takeIf { it.isNotBlank() && it != "<unknown>" } else null
                    var w = if (audio) 0 else c.getInt(6)
                    var h = if (audio) 0 else c.getInt(7)
                    if (withRotation) {
                        val rotation = c.getInt(8)
                        if (rotation == 90 || rotation == 270) {
                            val t = w; w = h; h = t
                        }
                    }
                    out += MediaEntry(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        path = path,
                        name = name,
                        durationMs = c.getLong(3),
                        sizeBytes = size,
                        dateModified = c.getLong(5),
                        width = w,
                        height = h,
                        isAudio = audio,
                        artist = artist,
                    )
                }
            }
        }.isSuccess
        return if (ok) out else null
    }

    private fun storageRoots(context: Context): List<File> {
        val roots = LinkedHashSet<File>()
        @Suppress("DEPRECATION")
        roots += Environment.getExternalStorageDirectory()
        // Memory cards: their app folder is <card>/Android/data/<app>/files
        context.getExternalFilesDirs(null).forEach { dir ->
            val p = dir?.absolutePath ?: return@forEach
            val i = p.indexOf("/Android/data/")
            if (i > 0) roots += File(p.substring(0, i))
        }
        return roots.toList()
    }

    private fun scanFolders(context: Context, known: Set<String>): List<MediaEntry> {
        val out = ArrayList<MediaEntry>()
        fun walk(dir: File, depth: Int) {
            if (depth > 8 || out.size > 5000) return
            val children = dir.listFiles() ?: return
            if (children.any { it.name == ".nomedia" }) return
            for (f in children) {
                val name = f.name
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth == 0 && name == "Android") continue
                    walk(f, depth + 1)
                } else {
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val isVideo = ext in VIDEO_EXTENSIONS
                    val isAudio = !isVideo && ext in AUDIO_EXTENSIONS
                    if (!isVideo && !isAudio) continue
                    val path = f.absolutePath
                    if (path in known) continue
                    val size = f.length()
                    if (size <= 0) continue
                    out += MediaEntry(
                        id = -1,
                        uri = Uri.fromFile(f),
                        path = path,
                        name = name,
                        durationMs = 0,
                        sizeBytes = size,
                        dateModified = f.lastModified() / 1000,
                        isAudio = isAudio,
                    )
                }
            }
        }
        storageRoots(context).forEach { walk(it, 0) }
        return out
    }

    fun folders(items: List<MediaEntry>): List<MediaFolder> =
        items.groupBy { it.folderPath }
            .map { (path, list) -> MediaFolder(path, list.first().folderName, list) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    /** Other files of the same kind in the same folder, in the order the list shows them. */
    fun siblings(entry: MediaEntry): List<MediaEntry> {
        if (entry.path == null) return listOf(entry)
        val pool = if (entry.isAudio) audio.value else videos.value
        val same = pool.filter { it.folderPath == entry.folderPath }
            .sortedBy(Prefs.sortKey.value, Prefs.sortAscending.value)
        return if (same.any { it.path == entry.path }) same else listOf(entry)
    }

    /** Turns a link from another app ("open with") into something we can play. */
    suspend fun resolveExternal(context: Context, uri: Uri, mimeType: String?): MediaEntry = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        var name: String? = null
        var size = 0L
        var path: String? = null

        if (uri.scheme == "file") {
            path = uri.path
        } else {
            runCatching {
                app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        name = c.getString(0)
                        size = if (c.isNull(1)) 0L else c.getLong(1)
                    }
                }
            }
            path = runCatching { resolvePath(app, uri) }.getOrNull()
        }
        val file = path?.let { runCatching { File(it).canonicalFile }.getOrDefault(File(it)) }?.takeIf { it.canRead() }
        if (file == null) path = null else {
            path = file.absolutePath
            if (name == null) name = file.name
            if (size <= 0) size = file.length()
        }

        // If it is a file we already list, use that entry: it knows its length and its neighbours.
        if (path != null) {
            if (!loadedOnce.value) refresh(app)
            (videos.value + audio.value).firstOrNull { it.path == path }?.let { return@withContext it }
        }

        val finalName = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Media"
        val ext = finalName.substringAfterLast('.', "").lowercase()
        val isAudio = when {
            mimeType?.startsWith("audio/") == true -> true
            mimeType?.startsWith("video/") == true -> false
            else -> ext in AUDIO_EXTENSIONS
        }
        MediaEntry(
            id = -1,
            uri = uri,
            path = path,
            name = finalName,
            durationMs = 0,
            sizeBytes = size,
            dateModified = file?.lastModified()?.div(1000) ?: 0,
            isAudio = isAudio,
        )
    }

    private fun resolvePath(context: Context, uri: Uri): String? {
        val authority = uri.authority ?: return null
        if (DocumentsContract.isDocumentUri(context, uri)) {
            val docId = DocumentsContract.getDocumentId(uri)
            when (authority) {
                "com.android.externalstorage.documents" -> {
                    val parts = docId.split(":", limit = 2)
                    if (parts.size == 2) {
                        return if (parts[0].equals("primary", true)) {
                            "${Environment.getExternalStorageDirectory().absolutePath}/${parts[1]}"
                        } else "/storage/${parts[0]}/${parts[1]}"
                    }
                }
                "com.android.providers.media.documents" -> {
                    val parts = docId.split(":", limit = 2)
                    val id = parts.getOrNull(1)?.toLongOrNull()
                    if (id != null) return dataColumn(context, ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id))
                }
                "com.android.providers.downloads.documents" -> {
                    if (docId.startsWith("raw:")) return docId.removePrefix("raw:")
                    val id = docId.substringAfter(':', docId).toLongOrNull()
                    if (id != null) return dataColumn(context, ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id))
                }
            }
        }
        return dataColumn(context, uri)
    }

    private fun dataColumn(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** Subtitle files sitting next to a video with the same name, e.g. Movie.mkv and Movie.srt or Movie.en.srt. */
    fun findSubtitleFiles(context: Context, entry: MediaEntry): List<String> {
        val path = entry.path ?: return emptyList()
        val dir = File(path).parentFile ?: return emptyList()
        val base = entry.title.lowercase()
        val found = LinkedHashSet<String>()

        fun matches(fileName: String): Boolean {
            val lower = fileName.lowercase()
            val ext = lower.substringAfterLast('.', "")
            return ext in SUBTITLE_EXTENSIONS && (lower.substringBeforeLast('.') == base || lower.startsWith("$base."))
        }

        runCatching {
            dir.listFiles()?.forEach { f -> if (f.isFile && matches(f.name) && f.canRead()) found += f.absolutePath }
        }
        // The folder listing can hide non-media files on newer Android versions; ask the media index too.
        runCatching {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(MediaStore.MediaColumns.DATA),
                "${MediaStore.MediaColumns.DATA} LIKE ?",
                arrayOf("${dir.absolutePath}/%"),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val p = c.getString(0) ?: continue
                    val f = File(p)
                    if (f.parentFile == dir && matches(f.name) && f.canRead()) found += p
                }
            }
        }
        return found.sorted()
    }
}
