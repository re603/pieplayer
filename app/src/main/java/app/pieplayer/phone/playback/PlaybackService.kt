package app.pieplayer.phone.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import app.pieplayer.phone.R
import app.pieplayer.phone.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps playback alive while the app is not on screen, and shows the notification
 * with play/pause, next and previous (also on the lock screen).
 */
class PlaybackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var foreground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Playback", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Controls for what is playing"
                setShowBadge(false)
            }
        )
        scope.launch {
            PlayerEngine.state
                .map { NotificationKey(it.entry?.key, it.playing, it.hasNext, it.art != null, it.error != null) }
                .distinctUntilChanged()
                .collect { key ->
                    if (key.entryKey == null || key.error) {
                        stopSelf()
                    } else {
                        show()
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> PlayerEngine.togglePlay()
            ACTION_NEXT -> PlayerEngine.next()
            ACTION_PREVIOUS -> PlayerEngine.previous()
            ACTION_STOP -> PlayerEngine.stop()
        }
        if (PlayerEngine.state.value.entry == null) {
            // Nothing to play (for example the app was restarted by the system): show and leave.
            show()
            stopSelf()
        } else {
            show()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App swiped away from recents: keep going only if something is actually playing.
        if (!PlayerEngine.state.value.playing) PlayerEngine.stop()
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    private fun show() {
        val notification = build()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foreground = true
        } catch (e: Exception) {
            Log.w("PieService", "startForeground failed", e)
            runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun action(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this, requestCode, Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun build(): Notification {
        val st = PlayerEngine.state.value
        val entry = st.entry
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(entry?.title ?: "PiePlayer")
            .setContentText(entry?.artist ?: entry?.folderName ?: "")
            .setLargeIcon(st.art)
            .setContentIntent(open)
            .setDeleteIntent(action(ACTION_STOP, 4))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(st.playing)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(R.drawable.ic_previous, "Previous", action(ACTION_PREVIOUS, 1))
            .addAction(
                if (st.playing) R.drawable.ic_pause else R.drawable.ic_notification,
                if (st.playing) "Pause" else "Play",
                action(ACTION_TOGGLE, 2),
            )
            .addAction(R.drawable.ic_next, "Next", action(ACTION_NEXT, 3))
            .addAction(R.drawable.ic_close, "Close", action(ACTION_STOP, 4))
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(PlayerEngine.session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private data class NotificationKey(
        val entryKey: String?, val playing: Boolean, val hasNext: Boolean, val hasArt: Boolean, val error: Boolean,
    )

    companion object {
        @Volatile
        var running = false
            private set

        private const val CHANNEL = "playback"
        private const val NOTIFICATION_ID = 1
        const val ACTION_TOGGLE = "app.pieplayer.phone.TOGGLE"
        const val ACTION_NEXT = "app.pieplayer.phone.NEXT"
        const val ACTION_PREVIOUS = "app.pieplayer.phone.PREVIOUS"
        const val ACTION_STOP = "app.pieplayer.phone.STOP"
    }
}
