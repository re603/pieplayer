package app.pieplayer.phone.ui

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.lifecycleScope
import app.pieplayer.phone.data.MediaEntry
import app.pieplayer.phone.data.MediaRepository
import app.pieplayer.phone.playback.PlayerEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Bumped whenever permissions may have changed, so the screen re-checks them. */
    private val permissionTick = mutableIntStateOf(0)
    private var askedOnce = false
    private var refreshJob: Job? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permissionTick.intValue++
            refresh()
        }

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(debounceMs = 600)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        askedOnce = savedInstanceState?.getBoolean("askedOnce") ?: false
        setContent {
            PieTheme {
                LibraryScreen(
                    permissionTick = permissionTick.intValue,
                    onRequestPermission = ::requestMediaPermissions,
                    onPlay = ::play,
                    onOpenPlayer = { startActivity(Intent(this, PlayerActivity::class.java)) },
                )
            }
        }
        if (!askedOnce && !(MediaRepository.canReadVideo(this) && MediaRepository.canReadAudio(this))) {
            askedOnce = true
            launchPermissionDialog()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("askedOnce", askedOnce)
    }

    override fun onStart() {
        super.onStart()
        permissionTick.intValue++
        refresh()
        runCatching {
            contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
            contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        }
    }

    override fun onStop() {
        super.onStop()
        runCatching { contentResolver.unregisterContentObserver(observer) }
    }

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

    private var askedTwice = false

    private fun play(list: List<MediaEntry>, index: Int) {
        val entry = list.getOrNull(index) ?: return
        val st = PlayerEngine.state.value
        if (st.entry?.key == entry.key && !st.ended && st.error == null) {
            PlayerEngine.setPlaylistAround(list)   // already playing: just show it
        } else {
            PlayerEngine.play(list, index, expectScreen = true)
        }
        startActivity(Intent(this, PlayerActivity::class.java))
    }
}
