package app.pieplayer.phone

import android.app.Application
import app.pieplayer.phone.data.Prefs
import app.pieplayer.phone.data.ProgressStore
import app.pieplayer.phone.playback.PlayerEngine

class PieApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        ProgressStore.init(this)
        PlayerEngine.init(this)
    }
}
