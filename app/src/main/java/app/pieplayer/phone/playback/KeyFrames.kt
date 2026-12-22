package app.pieplayer.phone.playback

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import app.pieplayer.phone.data.MediaEntry
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

/**
 * Knows where a video's full pictures ("key frames") are. Every other picture in a video only records what
 * changed since the one before, so showing an arbitrary spot means rebuilding everything from the last
 * full picture; in a film they can be 10 seconds apart, which makes a jump wait. A jump that lands on a
 * full picture shows at once. This reads only the file's index, never the pictures themselves.
 *
 * It also knows what kind of picture the file holds ([mime], size, pictures per second), which decides how
 * the picture is decoded: see [lightToDecode].
 */
internal class KeyFrames private constructor(
    private val extractor: MediaExtractor,
    private val mime: String, private val width: Int, private val height: Int,
    private val framesPerSecond: Int, private val durationMs: Long,
) {

    /**
     * True for the everyday kind of video (H.264, up to 1080p, up to 30 pictures a second, not a huge
     * file for its length) that the phone's processor decodes without effort. For those the engine's own
     * decoder is used instead of the phone's video chip: measured on a mid-range phone with a 1080p film it
     * uses about the same power, and an exact jump shows in 0.1 to 0.25 s instead of 0.3 to 2 s, because
     * it can race through the pictures between the last full one and the spot asked for, and the chip
     * cannot. Anything heavier (4K, HEVC, 60 pictures a second, very high quality) stays on the chip.
     */
    fun lightToDecode(sizeBytes: Long, knownDurationMs: Long): Boolean {
        val length = if (durationMs > 0) durationMs else knownDurationMs
        if (mime != MediaFormat.MIMETYPE_VIDEO_AVC || length <= 0 || sizeBytes <= 0) return false
        val bitsPerSecond = sizeBytes * 8_000 / length
        return maxOf(width, height) <= 1920 && minOf(width, height) <= 1088 &&
            framesPerSecond <= 30 && bitsPerSecond <= 12_000_000
    }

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

        /** Opens [entry]'s index off the main thread; the result is null for sound files and unknown formats. */
        fun open(context: Context, entry: MediaEntry): CompletableFuture<KeyFrames?> =
            CompletableFuture.supplyAsync({
                val extractor = MediaExtractor()
                runCatching {
                    val path = entry.path ?: entry.uri.takeIf { it.scheme == "file" }?.path
                    if (path != null && File(path).canRead()) extractor.setDataSource(path)
                    else extractor.setDataSource(context, entry.uri, null)
                    val track = (0 until extractor.trackCount).firstOrNull {
                        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                    } ?: error("no video")
                    extractor.selectTrack(track)
                    val format = extractor.getTrackFormat(track)
                    fun number(key: String): Long = if (!format.containsKey(key)) 0 else
                        runCatching { format.getInteger(key).toLong() }
                            .recoverCatching { format.getLong(key) }
                            .recoverCatching { format.getFloat(key).toLong() }
                            .getOrDefault(0)
                    KeyFrames(
                        extractor,
                        mime = format.getString(MediaFormat.KEY_MIME) ?: "",
                        width = number(MediaFormat.KEY_WIDTH).toInt(),
                        height = number(MediaFormat.KEY_HEIGHT).toInt(),
                        framesPerSecond = number(MediaFormat.KEY_FRAME_RATE).toInt(),
                        durationMs = number(MediaFormat.KEY_DURATION) / 1000,
                    )
                }.getOrElse {
                    runCatching { extractor.release() }
                    null
                }
            }, worker)
    }
}
