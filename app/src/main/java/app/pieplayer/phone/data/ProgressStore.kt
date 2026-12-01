package app.pieplayer.phone.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors

/** Remembers how far each file has been played. Kept in memory, written to a small database. */
object ProgressStore {
    private lateinit var db: Helper
    private val writer = Executors.newSingleThreadExecutor()
    private val _all = MutableStateFlow<Map<String, Progress>>(emptyMap())
    val all: StateFlow<Map<String, Progress>> = _all

    fun init(context: Context) {
        db = Helper(context.applicationContext)
        val map = HashMap<String, Progress>()
        runCatching {
            db.readableDatabase.rawQuery(
                "SELECT k, position, duration, updated, finished, audio_track, sub_track FROM progress", null
            ).use { c ->
                while (c.moveToNext()) {
                    val p = Progress(
                        key = c.getString(0),
                        positionMs = c.getLong(1),
                        durationMs = c.getLong(2),
                        updated = c.getLong(3),
                        finished = c.getInt(4) != 0,
                        audioTrack = c.getInt(5),
                        subTrack = c.getInt(6),
                    )
                    map[p.key] = p
                }
            }
        }
        _all.value = map
    }

    fun get(key: String): Progress? = _all.value[key]

    fun save(p: Progress) {
        _all.value = _all.value + (p.key to p)
        writer.execute {
            runCatching {
                db.writableDatabase.insertWithOnConflict(
                    "progress", null,
                    ContentValues().apply {
                        put("k", p.key)
                        put("position", p.positionMs)
                        put("duration", p.durationMs)
                        put("updated", p.updated)
                        put("finished", if (p.finished) 1 else 0)
                        put("audio_track", p.audioTrack)
                        put("sub_track", p.subTrack)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
        }
    }

    private class Helper(context: Context) : SQLiteOpenHelper(context, "progress.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE progress (k TEXT PRIMARY KEY, position INTEGER NOT NULL, duration INTEGER NOT NULL, " +
                    "updated INTEGER NOT NULL, finished INTEGER NOT NULL, audio_track INTEGER NOT NULL, sub_track INTEGER NOT NULL)"
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }
}
