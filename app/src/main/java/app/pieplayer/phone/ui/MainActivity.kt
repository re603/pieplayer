package app.pieplayer.phone.ui

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import app.pieplayer.phone.data.MediaEntry
import app.pieplayer.phone.data.MediaRepository
import app.pieplayer.phone.playback.PlayerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

/**
 * The one screen of the app: the lists, and on top of them the player, which is either full screen
 * or a small floating player in the corner.
 */
class MainActivity : ComponentActivity() {
    /** Bumped whenever permissions may have changed, so the screen re-checks them. */
    private val permissionTick = mutableIntStateOf(0)
    private var askedOnce = false
    private var askedTwice = false
    private var refreshJob: Job? = null

    /** True while the player covers the screen; false while it is the small player (or nothing is loaded). */
    private val playerFull = mutableStateOf(false)
    private val inPip = mutableStateOf(false)

    /** The current file was handed to us by another app; Back then returns to that app. */
    private var openedFromOutside = false
    private var videoLayout: VLCVideoLayout? = null
    private var started = false
    private var resumeAfterPicker = false

    /** Set by the rotate button; cleared when another file starts. */
    private var userOrientation: Int? = null
    private var orientationLoadId = -1

    /** While true the player does not ask for a particular screen direction (see picture-in-picture below). */
    private var holdOrientation = false
    private var barsHidden: Boolean? = null

    /**
     * Some phones (Samsung, with auto-rotate off) keep the whole phone sideways after an app has turned
     * the screen for a video. So when a full-screen video is left, the app briefly asks for the direction
     * the screen had before the video, then lets the phone decide again.
     */
    private var wasFullVideo = false
    private var orientationBeforeVideo = Configuration.ORIENTATION_UNDEFINED
    private var restoreOrientation: Int? = null
    private val releaseRestore = Runnable {
        restoreOrientation = null
        applyWindow()
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permissionTick.intValue++
            refresh()
        }

    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importSubtitle(uri) else if (resumeAfterPicker) PlayerEngine.resume()
    }

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(debounceMs = 600)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        askedOnce = savedInstanceState?.getBoolean("askedOnce") ?: false

        val openingFile = savedInstanceState == null && handleIntent(intent)

        lifecycleScope.launch {
            PlayerEngine.state.collect { applyWindow() }
        }

        setContent {
            PieTheme {
                Box(Modifier.fillMaxSize()) {
                    LibraryScreen(
                        permissionTick = permissionTick.intValue,
                        onRequestPermission = ::requestMediaPermissions,
                        onPlay = ::play,
                    )
                    PieTheme(dark = true) {
                        PlayerOverlay(
                            full = playerFull.value,
                            inPip = inPip.value,
                            createVideoLayout = { context ->
                                VLCVideoLayout(context).also { layout ->
                                    layout.setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    videoLayout = layout
                                    layout.post { if (started && videoLayout === layout) PlayerEngine.attach(layout) }
                                }
                            },
                            releaseVideoLayout = { layout ->
                                if (videoLayout === layout) {
                                    videoLayout = null
                                    PlayerEngine.detach()
                                }
                            },
                            onMinimise = ::minimise,
                            onBack = ::backFromFull,
                            onExpand = { setFull(true) },
                            onVideoEnded = ::videoEnded,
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
        }
        if (!openingFile && !askedOnce && !(MediaRepository.canReadVideo(this) && MediaRepository.canReadAudio(this))) {
            askedOnce = true
            launchPermissionDialog()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("askedOnce", askedOnce)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Returns true when the intent asks to play a file from another app. */
    private fun handleIntent(intent: Intent?): Boolean {
        val uri = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && uri != null) {
            lifecycleScope.launch {
                val entry = MediaRepository.resolveExternal(this@MainActivity, uri, intent.type)
                val siblings = MediaRepository.siblings(entry)
                val index = siblings.indexOfFirst { it.key == entry.key }
                val list = if (index >= 0) siblings else listOf(entry)
                val st = PlayerEngine.state.value
                if (st.entry?.key == entry.key && !st.ended && st.error == null) {
                    PlayerEngine.setPlaylistAround(list)
                    if (!st.playing) PlayerEngine.resume()
                } else {
                    PlayerEngine.play(list, index.coerceAtLeast(0), expectScreen = true)
                }
                openedFromOutside = true
                setFull(true)
            }
            return true
        }
        if (intent?.action == ACTION_SHOW_PLAYER && PlayerEngine.state.value.entry != null) setFull(true)
        return false
    }

    override fun onStart() {
        super.onStart()
        started = true
        permissionTick.intValue++
        refresh()
        runCatching {
            contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
            contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        }
        PlayerEngine.onPlayerUiStart()
        videoLayout?.let { PlayerEngine.attach(it) }
    }

    override fun onStop() {
        super.onStop()
        started = false
        runCatching { contentResolver.unregisterContentObserver(observer) }
        PlayerEngine.onPlayerUiStop()
        PlayerEngine.detach()
    }

    // ------------------------------------------------------------ library

    private fun refresh(debounceMs: Long = 0) {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            MediaRepository.refresh(this@MainActivity)
        }
    }

    private fun launchPermissionDialog() {
        val wanted = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(MediaRepository.videoPermission(), MediaRepository.audioPermission())
        } else {
            arrayOf(MediaRepository.videoPermission())
        }
        permissionLauncher.launch(wanted)
    }

    private fun requestMediaPermissions() {
        val permanentlyDenied = listOf(MediaRepository.videoPermission(), MediaRepository.audioPermission()).distinct().any {
            checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
                !shouldShowRequestPermissionRationale(it)
        }
        if (permanentlyDenied && askedTwice) {
            // Android stops showing the dialog after repeated refusals; send the user to the app's settings page.
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            )
        } else {
            askedTwice = true
            launchPermissionDialog()
        }
    }

    private fun play(list: List<MediaEntry>, index: Int) {
        val entry = list.getOrNull(index) ?: return
        val st = PlayerEngine.state.value
        if (st.entry?.key == entry.key && !st.ended && st.error == null) {
            PlayerEngine.setPlaylistAround(list)   // already loaded: show it and carry on playing
            if (!st.playing) PlayerEngine.resume()
        } else {
            PlayerEngine.play(list, index, expectScreen = true)
        }
        openedFromOutside = false
        setFull(true)
    }

    // ------------------------------------------------------------ full screen and small player

    private fun setFull(full: Boolean) {
        if (playerFull.value != full) {
            playerFull.value = full
            // A paused picture is not redrawn by itself when its size changes. Twice, because on some
            // phones the screen is still turning at the first try.
            PlayerEngine.redrawPausedFrame(350)
            PlayerEngine.redrawPausedFrame(1000)
        }
        applyWindow()
    }

    /** Swipe down or the arrow in the corner: carry on in the small player over the lists. */
    private fun minimise() {
        openedFromOutside = false
        if (PlayerEngine.state.value.error != null) PlayerEngine.stop()
        setFull(false)
    }

    /** The Back button while the player is full screen. */
    private fun backFromFull() {
        if (!openedFromOutside) {
            minimise()
            return
        }
        // Opened from another app: Back goes back there. Video ends when you leave it; audio keeps playing.
        openedFromOutside = false
        val st = PlayerEngine.state.value
        if (!st.audioOnly || st.error != null || st.ended) PlayerEngine.stop()
        setFull(false)
        moveTaskToBack(true)
    }

    /** A video with nothing after it closes when it finishes. */
    private fun videoEnded() {
        if (openedFromOutside && playerFull.value) backFromFull() else PlayerEngine.stop()
    }

    private fun applyWindow() {
        val st = PlayerEngine.state.value
        val entry = st.entry
        if (entry == null) {
            if (playerFull.value) playerFull.value = false
            openedFromOutside = false
        }
        val full = entry != null && playerFull.value
        val fullVideo = full && !st.audioOnly
        PlayerEngine.setCompact(entry != null && !full && !inPip.value)

        if (entry != null && st.playing && !st.audioOnly) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (barsHidden != fullVideo) {
            barsHidden = fullVideo
            if (fullVideo) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        // The player is always dark; the lists follow the phone's theme.
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val lightBars = !night && !full
        if (controller.isAppearanceLightStatusBars != lightBars) controller.isAppearanceLightStatusBars = lightBars
        if (controller.isAppearanceLightNavigationBars != lightBars) controller.isAppearanceLightNavigationBars = lightBars

        if (orientationLoadId != st.loadId) {
            orientationLoadId = st.loadId
            if (!st.looped) userOrientation = null
        }
        if (fullVideo != wasFullVideo) {
            wasFullVideo = fullVideo
            window.decorView.removeCallbacks(releaseRestore)
            val now = resources.configuration.orientation
            if (fullVideo) {
                if (restoreOrientation == null) orientationBeforeVideo = now
                restoreOrientation = null
            } else {
                val autoRotateOff = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 0
                if (autoRotateOff && !inPip.value && orientationBeforeVideo != Configuration.ORIENTATION_UNDEFINED && now != orientationBeforeVideo) {
                    restoreOrientation =
                        if (orientationBeforeVideo == Configuration.ORIENTATION_PORTRAIT) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    window.decorView.postDelayed(releaseRestore, 1500)
                }
            }
        }
        // The playing picture's real shape when known, otherwise what the phone's media index says.
        val shapeW = if (st.videoWidth > 0) st.videoWidth else entry?.width ?: 0
        val shapeH = if (st.videoHeight > 0) st.videoHeight else entry?.height ?: 0
        val wanted = when {
            holdOrientation -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            !fullVideo -> restoreOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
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
        applyWindow()
    }

    private fun toggleOrientation() {
        val landscapeNow = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        userOrientation = if (landscapeNow) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        applyWindow()
    }

    // ------------------------------------------------------------ picture-in-picture

    private fun enterPip() {
        val st = PlayerEngine.state.value
        if (st.entry == null || st.audioOnly || !playerFull.value) return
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
            PlayerEngine.stop()
            setFull(false)
        } else {
            window.decorView.postDelayed({
                holdOrientation = false
                if (!isFinishing && !isDestroyed) applyWindow()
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
                Toast.makeText(this@MainActivity, "Subtitle loaded", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@MainActivity, "That is not a subtitle file PiePlayer can read", Toast.LENGTH_LONG).show()
            }
            if (resumeAfterPicker) PlayerEngine.resume()
        }
    }

    companion object {
        const val ACTION_SHOW_PLAYER = "app.pieplayer.phone.SHOW_PLAYER"
    }
}
