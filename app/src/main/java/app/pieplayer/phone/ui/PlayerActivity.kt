package app.pieplayer.phone.ui

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import app.pieplayer.phone.data.MediaRepository
import app.pieplayer.phone.playback.PlayerEngine
import app.pieplayer.phone.playback.PlayerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

class PlayerActivity : ComponentActivity() {
    private val inPip = mutableStateOf(false)
    private var videoLayout: VLCVideoLayout? = null
    private var started = false
    private var hadEntry = false
    private var resolving = false
    private var resumeAfterPicker = false

    /** Set by the rotate button; cleared when another file starts. */
    private var userOrientation: Int? = null
    private var orientationLoadId = -1

    /** While true the player does not ask for a particular screen direction (see picture-in-picture below). */
    private var holdOrientation = false
    private var barsHidden: Boolean? = null

    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importSubtitle(uri) else if (resumeAfterPicker) PlayerEngine.resume()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        volumeControlStream = AudioManager.STREAM_MUSIC

        if (savedInstanceState == null || PlayerEngine.state.value.entry == null) handleIntent(intent)
        applyKnownOrientation()

        lifecycleScope.launch {
            PlayerEngine.state.collect { st -> applyWindow(st) }
        }

        setContent {
            PieTheme(dark = true) {
                PlayerScreen(
                    inPip = inPip.value,
                    createVideoLayout = { context ->
                        VLCVideoLayout(context).also { layout ->
                            videoLayout = layout
                            if (started) layout.post { if (started) PlayerEngine.attach(layout) }
                        }
                    },
                    onClose = ::closePlayer,
                    onRotate = ::toggleOrientation,
                    onPip = ::enterPip,
                    onPickSubtitle = {
                        resumeAfterPicker = PlayerEngine.state.value.playing
                        runCatching { subtitlePicker.launch(arrayOf("*/*")) }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
        applyKnownOrientation()
    }

    /**
     * Videos from the library already know their shape, so turn the screen before playback starts
     * instead of a moment after. Files from other apps are measured once they start playing.
     */
    private fun applyKnownOrientation() {
        val entry = PlayerEngine.state.value.entry ?: return
        if (entry.isAudio || entry.width <= 0 || entry.height <= 0 || holdOrientation) return
        val wanted = if (entry.width > entry.height * 1.05f) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        if (requestedOrientation != wanted) requestedOrientation = wanted
    }

    private fun handleIntent(intent: Intent?) {
        val uri = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && uri != null) {
            resolving = true
            lifecycleScope.launch {
                val entry = MediaRepository.resolveExternal(this@PlayerActivity, uri, intent.type)
                val siblings = MediaRepository.siblings(entry)
                val index = siblings.indexOfFirst { it.key == entry.key }
                val list = if (index >= 0) siblings else listOf(entry)
                val st = PlayerEngine.state.value
                if (st.entry?.key == entry.key && !st.ended && st.error == null) {
                    PlayerEngine.setPlaylistAround(list)
                } else {
                    PlayerEngine.play(list, index.coerceAtLeast(0), expectScreen = true)
                }
                resolving = false
            }
        } else if (PlayerEngine.state.value.entry == null) {
            finish()
        }
    }

    override fun onStart() {
        super.onStart()
        started = true
        PlayerEngine.onPlayerUiStart()
        videoLayout?.let { PlayerEngine.attach(it) }
    }

    override fun onStop() {
        super.onStop()
        started = false
        PlayerEngine.onPlayerUiStop()
        PlayerEngine.detach()
    }

    // ------------------------------------------------------------ window behaviour

    private fun applyWindow(st: PlayerState) {
        if (st.entry == null) {
            if (hadEntry && !resolving) finish()
            return
        }
        hadEntry = true

        if (st.playing && !st.audioOnly) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val hide = !st.audioOnly
        if (barsHidden != hide) {
            barsHidden = hide
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            if (hide) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }

        if (orientationLoadId != st.loadId) {
            orientationLoadId = st.loadId
            userOrientation = null
        }
        // The playing picture's real shape when known, otherwise what the phone's media index says.
        val shapeW = if (st.videoWidth > 0) st.videoWidth else st.entry.width
        val shapeH = if (st.videoHeight > 0) st.videoHeight else st.entry.height
        val wanted = when {
            st.audioOnly || holdOrientation -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            userOrientation != null -> userOrientation!!
            shapeW > 0 && shapeH > 0 ->
                if (shapeW > shapeH * 1.05f) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> requestedOrientation
        }
        if (requestedOrientation != wanted) requestedOrientation = wanted
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // System bars can come back after a dialog or the notification shade; hide them again for video.
        if (hasFocus && barsHidden == true) {
            WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        PlayerEngine.redrawPausedFrame()
    }

    private fun toggleOrientation() {
        val landscapeNow = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        userOrientation = if (landscapeNow) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        requestedOrientation = userOrientation!!
    }

    private fun closePlayer() {
        val st = PlayerEngine.state.value
        // Video ends when you leave it. Audio keeps playing; the library shows a small player bar.
        if (!st.audioOnly || st.error != null || st.ended) PlayerEngine.stop()
        finish()
    }

    // ------------------------------------------------------------ picture-in-picture

    private fun enterPip() {
        val st = PlayerEngine.state.value
        if (st.entry == null || st.audioOnly) return
        val w = st.videoWidth.takeIf { it > 0 } ?: 16
        val h = st.videoHeight.takeIf { it > 0 } ?: 9
        // Android only accepts shapes between about 2.39:1 and 1:2.39.
        val ratio = (w.toFloat() / h).coerceIn(0.42f, 2.38f)
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
            .build()
        runCatching { enterPictureInPictureMode(params) }
            .onFailure { Toast.makeText(this, "Picture-in-picture is not available", Toast.LENGTH_SHORT).show() }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip.value = isInPictureInPictureMode
        PlayerEngine.redrawPausedFrame(400)
        if (isInPictureInPictureMode) {
            // The small window does not need a screen direction. Dropping the request here means that
            // growing back to full screen is not combined with a screen rotation in one step, which
            // Android handles unreliably; the rotation is asked for again a moment after the expand.
            holdOrientation = true
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else if (lifecycle.currentState == Lifecycle.State.CREATED) {
            // The small window was closed with its X button.
            holdOrientation = false
            closePlayer()
        } else {
            window.decorView.postDelayed({
                holdOrientation = false
                if (!isFinishing && !isDestroyed) applyWindow(PlayerEngine.state.value)
            }, 700)
        }
    }

    // ------------------------------------------------------------ subtitle files

    private fun importSubtitle(uri: Uri) {
        lifecycleScope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    var name = "subtitle.srt"
                    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0)?.let { name = it }
                    }
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext !in MediaRepository.SUBTITLE_EXTENSIONS) return@runCatching null
                    val dir = File(cacheDir, "subs").apply { mkdirs() }
                    val dayAgo = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
                    dir.listFiles()?.forEach { if (it.lastModified() < dayAgo) it.delete() }
                    val safe = name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
                    val out = File(dir, safe)
                    contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
                    out.takeIf { it.length() > 0 }?.absolutePath
                }.getOrNull()
            }
            if (path != null) {
                PlayerEngine.addSubtitleFile(path)
                Toast.makeText(this@PlayerActivity, "Subtitle loaded", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@PlayerActivity, "That is not a subtitle file PiePlayer can read", Toast.LENGTH_LONG).show()
            }
            if (resumeAfterPicker) PlayerEngine.resume()
        }
    }
}
