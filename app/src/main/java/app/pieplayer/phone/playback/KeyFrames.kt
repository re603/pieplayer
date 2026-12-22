package app.pieplayer.phone.playback

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import app.pieplayer.phone.data.MediaEntry
import java.io.File
import java.util.concurrent.Executors

/**
 * Knows where a video's full pictures ("key frames") are. Every other picture in a video only records what
 * changed since the one before, so showing an arbitrary spot means rebuilding everything from the last
 * full picture; in a film they can be 10 seconds apart, which makes a jump wait. A jump that lands on a
 * full picture shows at once. This reads only the file's index, never the pictures themselves.
 */
internal class KeyFrames private constructor(private val extractor: MediaExtractor) {

    /**
     * Calls [result] (on a worker thread) with the full pictures around [ms]: the last one at or before it
     * and the first one after it, in milliseconds, -1 where there is none; null if the file cannot tell.
     */
    fun around(ms: Long, result: (LongArray?) -> Unit) {
        worker.execute { result(runCatching { lookUp(ms) }.getOrNull()) }
    }

    private fun lookUp(ms: Long): LongArray {
        val us = ms * 1000
        extractor.seekTo(us, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val before = extractor.sampleTime
        extractor.seekTo(us + 1000, MediaExtractor.SEEK_TO_NEXT_SYNC)
        val after = extractor.sampleTime
        return longArrayOf(
            if (before in 0..us) before / 1000 else -1,
            if (after > us) after / 1000 else -1,
        )
    }

    fun close() {
        worker.execute { runCatching { extractor.release() } }
    }

    companion object {
        // One thread: the reader is not safe to use from two threads, and lookups stay in order.
        private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "key-frames").apply { isDaemon = true } }

        /** Opens [entry]'s index off the main thread; [ready] gets null for sound files and unknown formats. */
        fun open(context: Context, entry: MediaEntry, ready: (KeyFrames?) -> Unit) {
            worker.execute {
                val extractor = MediaExtractor()
                val ok = runCatching {
                    val path = entry.path ?: entry.uri.takeIf { it.scheme == "file" }?.path
                    if (path != null && File(path).canRead()) extractor.setDataSource(path)
                    else extractor.setDataSource(context, entry.uri, null)
                    val video = (0 until extractor.trackCount).firstOrNull {
                        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                    } ?: error("no video")
                    extractor.selectTrack(video)
                }.isSuccess
                if (ok) ready(KeyFrames(extractor)) else {
                    runCatching { extractor.release() }
                    ready(null)
                }
            }
        }
    }
}
