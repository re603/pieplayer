package app.pieplayer.phone.data

import android.net.Uri

/** One playable file, either from the phone's media index or handed to us by another app. */
data class MediaEntry(
    val id: Long,              // media index id, or -1 when the file came from another app
    val uri: Uri,
    val path: String?,         // real file path when we know it
    val name: String,          // file name with extension
    val durationMs: Long,
    val sizeBytes: Long,
    val dateModified: Long,    // seconds
    val width: Int = 0,
    val height: Int = 0,
    val isAudio: Boolean = false,
    val artist: String? = null,
) {
    val title: String get() = name.substringBeforeLast('.', name)
    val folderPath: String get() = path?.substringBeforeLast('/', "") ?: ""
    val folderName: String get() = folderPath.substringAfterLast('/', folderPath).ifEmpty { "Other" }

    /** Identifies the file for "resume where I left off", however it was opened. */
    val key: String get() = "$name|$sizeBytes"
}

data class MediaFolder(
    val path: String,
    val name: String,
    val items: List<MediaEntry>,
)

data class Progress(
    val key: String,
    val positionMs: Long,
    val durationMs: Long,
    val updated: Long,
    val finished: Boolean,
    val audioTrack: Int = TRACK_UNSET,
    val subTrack: Int = TRACK_UNSET,
) {
    val fraction: Float
        get() = when {
            finished -> 1f
            durationMs <= 0 -> 0f
            else -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        }

    companion object {
        const val TRACK_UNSET = Int.MIN_VALUE
    }
}

enum class SortKey(val label: String) {
    NAME("Name"), DATE("Date"), SIZE("Size"), LENGTH("Length")
}

fun List<MediaEntry>.sortedBy(key: SortKey, ascending: Boolean): List<MediaEntry> {
    val sorted = when (key) {
        SortKey.NAME -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        SortKey.DATE -> sortedBy { it.dateModified }
        SortKey.SIZE -> sortedBy { it.sizeBytes }
        SortKey.LENGTH -> sortedBy { it.durationMs }
    }
    return if (ascending) sorted else sorted.reversed()
}

fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / (1L shl 10).toDouble())
    else -> "$bytes B"
}
