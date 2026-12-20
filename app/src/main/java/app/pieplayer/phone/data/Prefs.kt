package app.pieplayer.phone.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

/** Small settings that survive restarts. */
object Prefs {
    private lateinit var sp: SharedPreferences

    val sortKey = MutableStateFlow(SortKey.NAME)
    val sortAscending = MutableStateFlow(true)
    val backgroundPlay = MutableStateFlow(false)

    /** When a file ends, go on to the next one in its list. */
    val autoplay = MutableStateFlow(true)

    /** Play the same file again and again. Wins over [autoplay]. */
    val loop = MutableStateFlow(false)

    /** Subtitle text size step: 0 small, 1 normal, 2 large, 3 extra large. */
    val subtitleSize = MutableStateFlow(1)

    fun init(context: Context) {
        sp = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        sortKey.value = runCatching { SortKey.valueOf(sp.getString("sortKey", "NAME")!!) }.getOrDefault(SortKey.NAME)
        sortAscending.value = sp.getBoolean("sortAsc", true)
        backgroundPlay.value = sp.getBoolean("backgroundPlay", false)
        autoplay.value = sp.getBoolean("autoplay", true)
        loop.value = sp.getBoolean("loop", false)
        subtitleSize.value = sp.getInt("subtitleSize", 1).coerceIn(0, 3)
    }

    fun setSort(key: SortKey, ascending: Boolean) {
        sortKey.value = key
        sortAscending.value = ascending
        sp.edit().putString("sortKey", key.name).putBoolean("sortAsc", ascending).apply()
    }

    fun setBackgroundPlay(on: Boolean) {
        backgroundPlay.value = on
        sp.edit().putBoolean("backgroundPlay", on).apply()
    }

    fun setAutoplay(on: Boolean) {
        autoplay.value = on
        sp.edit().putBoolean("autoplay", on).apply()
    }

    fun setLoop(on: Boolean) {
        loop.value = on
        sp.edit().putBoolean("loop", on).apply()
    }

    /** Version of the playback engine's font index that has been prepared on this phone (0 = not yet). */
    fun fontCacheVersion(): Int = sp.getInt("fontCacheVersion", 0)

    fun setFontCacheVersion(version: Int) {
        sp.edit().putInt("fontCacheVersion", version).apply()
    }

    fun setSubtitleSize(step: Int) {
        subtitleSize.value = step.coerceIn(0, 3)
        sp.edit().putInt("subtitleSize", subtitleSize.value).apply()
    }
}
