package app.pieplayer.phone.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections

/** Small preview pictures for the lists, cached in memory. */
object Thumbs {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val failed = Collections.synchronizedSet(HashSet<String>())
    private val io = Dispatchers.IO.limitedParallelism(3)

    fun cached(entry: MediaEntry): Bitmap? = cache.get(entry.key)

    suspend fun load(context: Context, entry: MediaEntry): Bitmap? {
        cache.get(entry.key)?.let { return it }
        if (entry.key in failed) return null
        val bmp = withContext(io) { runCatching { decode(context.applicationContext, entry) }.getOrNull() }
        if (bmp != null) cache.put(entry.key, bmp) else failed += entry.key
        return bmp
    }

    private fun decode(context: Context, entry: MediaEntry): Bitmap? {
        if (entry.id >= 0) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    return context.contentResolver.loadThumbnail(entry.uri, Size(384, 216), null)
                } else if (!entry.isAudio) {
                    @Suppress("DEPRECATION")
                    MediaStore.Video.Thumbnails.getThumbnail(
                        context.contentResolver, entry.id, MediaStore.Video.Thumbnails.MINI_KIND, null
                    )?.let { return it }
                }
            }
        }
        // Fall back to reading the picture out of the file itself.
        val mmr = MediaMetadataRetriever()
        return try {
            if (entry.path != null) mmr.setDataSource(entry.path) else mmr.setDataSource(context, entry.uri)
            if (entry.isAudio) {
                mmr.embeddedPicture?.let { decodeSampled(it, 384) }
            } else {
                mmr.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 384, 384)
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    /** Cover art stored inside an audio file, for the player screen and the notification. */
    suspend fun coverArt(context: Context, entry: MediaEntry, maxSize: Int = 720): Bitmap? = withContext(io) {
        val mmr = MediaMetadataRetriever()
        try {
            if (entry.path != null) mmr.setDataSource(entry.path) else mmr.setDataSource(context.applicationContext, entry.uri)
            mmr.embeddedPicture?.let { decodeSampled(it, maxSize) }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun decodeSampled(bytes: ByteArray, maxSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSize && bounds.outHeight / (sample * 2) >= maxSize) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
