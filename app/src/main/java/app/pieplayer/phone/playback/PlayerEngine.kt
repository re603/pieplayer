package app.pieplayer.phone.playback

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import androidx.core.content.ContextCompat
import app.pieplayer.phone.R
import app.pieplayer.phone.data.MediaEntry
import app.pieplayer.phone.data.MediaRepository
import app.pieplayer.phone.data.Prefs
import app.pieplayer.phone.data.Progress
import app.pieplayer.phone.data.ProgressStore
import app.pieplayer.phone.data.Thumbs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.min

data class TrackInfo(val id: Int, val name: String)

enum class ScaleMode(val label: String) { FIT("Fit"), FILL("Fill"), STRETCH("Stretch") }

data class PlayerState(
    val entry: MediaEntry? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val durationMs: Long = 0,
    val audioOnly: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val audioTracks: List<TrackInfo> = emptyList(),
    val audioTrack: Int = -1,
    val subTracks: List<TrackInfo> = emptyList(),
    val subTrack: Int = -1,
    val speed: Float = 1f,
    val subDelayMs: Long = 0,
    val audioDelayMs: Long = 0,
    val scale: ScaleMode = ScaleMode.FIT,
    /** True when this is the same file starting again because of the loop option. */
    val looped: Boolean = false,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val ended: Boolean = false,
    val error: String? = null,
    val art: Bitmap? = null,
    val loadId: Int = 0,
    /**
     * True while subtitles cannot be drawn yet: the engine is still doing its one-time setup right after
     * the app was installed, and this file plays on the quick engine meanwhile.
     */
    val preparing: Boolean = false,
)

/**
 * The one player in the app. Screens and the background service all talk to this object,
 * so playback carries on when a screen is rotated, closed or replaced.
 */
object PlayerEngine {
    private const val TAG = "PieEngine"
    private const val USE_TEXTURE_VIEW = false
    private const val FILE_CACHING_MS = 300
    const val ACTION_CLOSE = "app.pieplayer.phone.CLOSE"
    private const val LONG_AUDIO_MS = 10 * 60 * 1000L

    // Jumps (see jump()): the most picture the engine may have to rebuild for a jump to stay exact, how
    // long a jump waits for the full-picture lookup, and how far past a full picture the engine is sent.
    // (On a mid-range phone's video chip a 1080p film costs about 0.27 s of waiting per second rebuilt.)
    private const val EXACT_MAX_REBUILD_MS = 1_000L
    private const val SKIP_RUN_MS = 1_000L       // skips closer together than this count as one run
    // The longest a file's start waits for its index. It is normally there in under 0.05 s; right after
    // the app starts, on a slow phone, it can take a few tenths, and missing it means slow jumps all film long.
    private const val INDEX_WAIT_MS = 500L
    private const val KEY_FRAME_WAIT_MS = 60L
    private const val KEY_FRAME_MARGIN_MS = 300L

    private lateinit var app: Application
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var libVlc: LibVLC? = null
    private var player: MediaPlayer? = null

    /** Engine prepared in the background at app start, with the subtitle size it was created for. */
    @Volatile private var warmVlc: LibVLC? = null
    @Volatile private var warmFontSize = 0
    @Volatile private var warmingUp = true

    /**
     * True while the current player is the quick first-use engine. Right after installing, the full engine
     * needs many seconds to index the phone's fonts for subtitles. A file opened in that time plays at once
     * on an engine with subtitles switched off entirely; the full engine takes over at the next file, or
     * straight away (the file restarts at the same spot) when the file has subtitles to show.
     */
    private var quickEngine = false

    /** The subtitle the viewer picked while on the quick engine (-1 = off), or null if they left it alone. */
    private var quickSubChoice: Int? = null

    /** The viewer opened a subtitle file while on the quick engine: show it as soon as the full engine runs. */
    private var quickManualSub = false
    private var mediaFd: ParcelFileDescriptor? = null
    private var layout: VLCVideoLayout? = null
    private var viewsAttached = false
    private var videoOffForBackground = false

    private var playlist: List<MediaEntry> = emptyList()
    private var index = -1
    private var mediaRepeats = false   // the loaded file was told to repeat by itself

    /** Subtitle files the viewer opened by hand for the current file. */
    private var manualSubtitles: List<String> = emptyList()
    private var manualSubtitlesFor: String? = null

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position

    private var startedOk = false
    private var loadStartedAt = 0L
    private var firstOutputLogged = false
    private var seekGuardUntil = 0L
    private var seekAskedAt = 0L
    private var seekAskedTarget = 0L

    /** Where the current video's full pictures are (see [KeyFrames]); null until known, or if it cannot be told. */
    private var keyFrames: KeyFrames? = null
    private var quickJumps = false  // this file's picture is decoded by the engine itself: exact jumps are quick
    private var jumpCount = 0
    private var skipAskedAt = 0L    // when the last skip was asked for, and the spot it was aiming at
    private var skipAimedAt = 0L
    private var lastSaveAt = 0L
    private var pendingAudioTrack = Progress.TRACK_UNSET
    private var pendingSubTrack = Progress.TRACK_UNSET
    private var uiVisible = false
    private var resumeOnFocusGain = false
    private var hasFocus = false

    lateinit var session: MediaSessionCompat
        private set
    private lateinit var audioManager: AudioManager
    private lateinit var wakeLock: PowerManager.WakeLock

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                Log.d(TAG, "audio focus lost")
                hasFocus = false
                resumeOnFocusGain = false
                pauseInternal()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // A call or another short interruption.
                Log.d(TAG, "audio focus lost for a moment")
                val st = _state.value
                val wasPlaying = st.playing
                pauseInternal()
                resumeOnFocusGain = wasPlaying && (st.audioOnly || !uiVisible)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    resume()
                }
            }
        }
    }

    private val focusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            .setOnAudioFocusChangeListener(focusListener, main)
            .setWillPauseWhenDucked(false)
            .build()
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Headphones unplugged or Bluetooth dropped: never blast sound from the speaker.
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                Log.d(TAG, "headphones disconnected")
                pause()
            }
        }
    }

    fun init(application: Application) {
        app = application
        audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        wakeLock = (app.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PiePlayer:playback").apply { setReferenceCounted(false) }
        session = MediaSessionCompat(app, "PiePlayer").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = resume()
                override fun onPause() {
                    Log.d(TAG, "pause requested by a button or notification")
                    pause()
                }
                override fun onSkipToNext() = next()
                override fun onSkipToPrevious() = previous()
                override fun onSeekTo(pos: Long) = seekTo(pos)
                override fun onFastForward() = seekBy(10_000)
                override fun onRewind() = seekBy(-10_000)
                override fun onStop() = stop()
                override fun onCustomAction(action: String?, extras: Bundle?) {
                    if (action == ACTION_CLOSE) stop()
                }
            }, main)
        }
        ContextCompat.registerReceiver(
            app, noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        Thread { warmUp() }.start()
    }

    /**
     * Gets the playback engine ready ahead of time. On the very first start after installing, the engine
     * has to index the phone's fonts (for subtitles), which takes several seconds; doing it here means the
     * first video does not have to wait for it.
     */
    private fun warmUp() {
        val t0 = SystemClock.elapsedRealtime()
        try {
            val fontSize = fontSizeOption()
            val vlc = LibVLC(app, engineOptions(fontSize))
            if (Prefs.fontCacheVersion() != LibVLC.FONT_CONFIG_VERSION) {
                val ok = vlc.buildFontCache()
                if (ok) Prefs.setFontCacheVersion(LibVLC.FONT_CONFIG_VERSION)
                Log.d(TAG, "font index prepared ($ok) in ${SystemClock.elapsedRealtime() - t0} ms")
            }
            warmFontSize = fontSize
            warmVlc = vlc
        } catch (t: Throwable) {
            Log.w(TAG, "warm-up failed", t)
        }
        Log.d(TAG, "engine ready after ${SystemClock.elapsedRealtime() - t0} ms")
        main.post {
            warmingUp = false
            onFullEngineReady()
        }
    }

    /** The one-time setup has finished while a file may already be playing on the quick engine. */
    private fun onFullEngineReady() {
        if (!quickEngine) return
        val st = _state.value
        when {
            st.entry == null || st.error != null -> releasePlayer()
            wantsSubtitles(st) -> switchToFullEngine()
            // Nothing to draw: carry on undisturbed. The next file starts on the full engine.
            else -> _state.update { it.copy(preparing = false) }
        }
    }

    /**
     * The quick engine cannot say which subtitle would come on by itself, so any file that has subtitles
     * counts, unless the viewer already chose "Off" for it.
     */
    private fun wantsSubtitles(st: PlayerState): Boolean {
        if (st.audioOnly || st.ended) return false
        if (quickManualSub) return true
        val choice = quickSubChoice
        return if (choice != null) choice != -1 else st.subTracks.isNotEmpty()
    }

    /**
     * Restarts the current file at the same spot on the full engine, which can draw subtitles.
     * A video only switches while its screen is there: started without one it would have no picture.
     * If the screen is away (another app on top, a file being picked), [attach] does it on return.
     */
    private fun switchToFullEngine() {
        val st = _state.value
        if (!quickEngine || warmingUp || st.entry == null) return
        if (!st.audioOnly && layout == null) return
        Log.d(TAG, "switching to the full engine at ${_position.value} ms")
        saveProgress()
        val pos = _position.value
        val wasPlaying = st.playing
        val showOpenedFile = quickManualSub
        releasePlayer()
        load(startAtMs = pos, startPaused = !wasPlaying, autoSubtitle = showOpenedFile)
    }

    private fun engineOptions(fontSize: Int, quick: Boolean = false) = arrayListOf(
        "--audio-time-stretch",              // speed changes keep the pitch
        "--no-sub-autodetect-file",          // we look for subtitle files ourselves
        "--freetype-rel-fontsize=$fontSize",
    ).apply {
        // Load no subtitle text drawer at all, so the engine never waits for the font index that is still
        // being built ("none" is the engine's own word for "no module"; this build has no dummy drawer).
        if (quick) add("--text-renderer=none")
    }

    // ---------------------------------------------------------------- engine lifetime

    private fun fontSizeOption(): Int = when (Prefs.subtitleSize.value) {
        0 -> 20
        2 -> 12
        3 -> 9
        else -> 16
    }

    private fun ensurePlayer(): MediaPlayer {
        player?.let { return it }
        val fontSize = fontSizeOption()
        if (warmingUp) {
            val quick = LibVLC(app, engineOptions(fontSize, quick = true))
            val p = MediaPlayer(quick)
            p.setEventListener { event -> onEvent(event) }
            libVlc = quick
            player = p
            quickEngine = true
            layout?.let { attachViewsTo(p, it) }
            Log.d(TAG, "first use: starting on the quick engine")
            return p
        }
        var vlc = warmVlc
        warmVlc = null
        if (vlc != null && warmFontSize != fontSize) {
            runCatching { vlc!!.release() }
            vlc = null
        }
        if (vlc == null) vlc = LibVLC(app, engineOptions(fontSize))
        val p = MediaPlayer(vlc)
        p.setEventListener { event -> onEvent(event) }
        libVlc = vlc
        player = p
        layout?.let { attachViewsTo(p, it) }
        return p
    }

    private fun releasePlayer() {
        player?.let { p ->
            runCatching { p.stop() }
            runCatching { if (viewsAttached) p.detachViews() }
            p.setEventListener(null)
            runCatching { p.release() }
        }
        runCatching { libVlc?.release() }
        player = null
        libVlc = null
        quickEngine = false
        quickSubChoice = null
        quickManualSub = false
        viewsAttached = false
        videoOffForBackground = false
        closeFd()
    }

    private fun closeFd() {
        keyFrames?.close()
        keyFrames = null
        runCatching { mediaFd?.close() }
        mediaFd = null
    }

    private fun createMedia(entry: MediaEntry): Media {
        val vlc = libVlc!!
        val path = entry.path ?: entry.uri.takeIf { it.scheme == "file" }?.path
        if (path != null && File(path).canRead()) return Media(vlc, path)
        val pfd = app.contentResolver.openFileDescriptor(entry.uri, "r") ?: error("cannot open")
        mediaFd = pfd
        return Media(vlc, pfd.fileDescriptor)
    }

    // ---------------------------------------------------------------- starting playback

    /** Starts playing [list] at [startIndex]. The rest of the list is used for next/previous. */
    /**
     * [expectScreen]: the player screen is about to open. A video then waits for its picture surface before
     * it starts, so the picture decoder does not have to restart a moment into the file (which shows as a
     * garbled picture until the next full frame).
     */
    fun play(list: List<MediaEntry>, startIndex: Int, startOver: Boolean = false, expectScreen: Boolean = false) {
        if (list.isEmpty()) return
        saveProgress()
        playlist = list
        index = startIndex.coerceIn(list.indices)
        _state.update { it.copy(speed = 1f) }
        load(startOver = startOver, expectScreen = expectScreen)
    }

    /** Replaces the list used for next/previous without interrupting what is playing. */
    fun setPlaylistAround(list: List<MediaEntry>) {
        val current = _state.value.entry ?: return
        val i = list.indexOfFirst { it.key == current.key }
        if (i < 0) return
        playlist = list
        index = i
        _state.update { it.copy(hasNext = hasNext(), hasPrevious = i > 0) }
        updateSession()
    }

    private fun load(
        startOver: Boolean = false, startAtMs: Long? = null, startPaused: Boolean = false, expectScreen: Boolean = false,
        repeat: Boolean = false, autoSubtitle: Boolean = false,
    ) {
        val entry = playlist.getOrNull(index) ?: return
        val old = _state.value
        // The full engine became ready while the previous file played on the quick one: use it from here on.
        if (quickEngine && !warmingUp) releasePlayer()
        val p = ensurePlayer()
        if (quickEngine && entry.key != old.entry?.key) {
            quickSubChoice = null
            quickManualSub = false
        }
        runCatching { p.stop() }
        closeFd()
        // Reads the file's index: what kind of picture it holds, and where its full pictures are.
        val opening = if (entry.isAudio) null else KeyFrames.open(app, entry)

        startedOk = false
        seekGuardUntil = 0
        loadStartedAt = SystemClock.elapsedRealtime()
        firstOutputLogged = false
        val saved = ProgressStore.get(entry.key)
        pendingAudioTrack = saved?.audioTrack ?: Progress.TRACK_UNSET
        pendingSubTrack = if (autoSubtitle) Progress.TRACK_UNSET else saved?.subTrack ?: Progress.TRACK_UNSET

        val resumeAt = when {
            startAtMs != null -> startAtMs
            startOver || saved == null || saved.finished -> 0L
            saved.positionMs < 5_000 -> 0L
            entry.isAudio && saved.durationMs < LONG_AUDIO_MS -> 0L   // songs start from the beginning
            else -> saved.positionMs
        }

        val media = try {
            createMedia(entry)
        } catch (e: Exception) {
            Log.w(TAG, "cannot open ${entry.name}", e)
            opening?.thenAccept { it?.close() }
            _state.value = PlayerState(
                entry = entry, audioOnly = entry.isAudio, error = OPEN_ERROR_TEXT, loadId = old.loadId + 1,
                hasNext = hasNext(), hasPrevious = index > 0,
            )
            updateSession()
            return
        }
        // An everyday video is decoded by the engine itself, not by the phone's video chip: exact jumps
        // are then several times quicker (see KeyFrames.lightToDecode). The index is normally read in a
        // few hundredths of a second; if it is not there in time the file plays on the chip as before.
        val fileIndex = opening?.let { runCatching { it.get(INDEX_WAIT_MS, TimeUnit.MILLISECONDS) }.getOrNull() }
        quickJumps = fileIndex?.lightToDecode(entry.sizeBytes, entry.durationMs) == true
        if (quickJumps) media.setHWDecoderEnabled(false, false)
        if (opening != null) Log.d(TAG, "index after ${SystemClock.elapsedRealtime() - loadStartedAt} ms" +
            (if (fileIndex == null) " (none)" else "") + ", picture decoded by " + if (quickJumps) "the engine" else "the chip")
        if (resumeAt > 0) media.addOption(":start-time=" + String.format(Locale.US, "%.3f", resumeAt / 1000.0))
        if (startPaused) media.addOption(":start-paused")
        // How far ahead the engine reads a file. Its Android wrapper would set 1.5 s, and on every speed
        // change (also holding for 2x) all sound read ahead is thrown away: about a second of silence.
        // With 0.3 s, the engine's usual value for local files, that gap is about a quarter of a second.
        media.addOption(":file-caching=$FILE_CACHING_MS")
        // Subtitles stay off on the quick engine: styled subtitles would make it wait for the font index too.
        if (quickEngine) media.addOption(":no-spu")
        // Loop: the playback library repeats the file itself, which has no black blink between rounds.
        // A file opened through another app's link cannot be rewound that way; it is reloaded each round instead.
        mediaRepeats = Prefs.loop.value && mediaFd == null
        if (mediaRepeats) media.addOption(":input-repeat=65535")
        p.media = media
        media.release()
        p.rate = old.speed
        p.videoScale = shownScale(old.scale)

        _position.value = resumeAt
        val loadId = old.loadId + 1
        _state.value = PlayerState(
            entry = entry,
            playing = !startPaused,
            buffering = true,
            durationMs = entry.durationMs.takeIf { it > 0 } ?: saved?.durationMs ?: 0,
            audioOnly = entry.isAudio,
            speed = old.speed,
            scale = old.scale,
            hasNext = hasNext(),
            looped = repeat,
            // The same file again: its picture shape is already known, so the screen does not have to settle anew.
            videoWidth = if (repeat) old.videoWidth else 0,
            videoHeight = if (repeat) old.videoHeight else 0,
            hasPrevious = index > 0,
            loadId = loadId,
            preparing = quickEngine,
        )
        requestFocus()
        if (expectScreen && !entry.isAudio && !viewsAttached) {
            deferredPlayLoadId = loadId
            main.postDelayed({ startDeferred(loadId) }, 1500)   // never wait long for a screen that does not come
        } else {
            deferredPlayLoadId = -1
            p.play()
        }
        Log.d(TAG, "load ${entry.name} at $resumeAt ms, focus=$hasFocus, waiting for screen=${deferredPlayLoadId == loadId}")
        session.isActive = true
        updateSession()
        updateService()

        if (entry.isAudio) loadArt(entry, loadId) else {
            loadSubtitleFiles(entry, loadId)
            opening?.thenAccept { found ->
                main.post {
                    if (found != null && _state.value.loadId == loadId && player != null) keyFrames = found
                    else found?.close()
                }
            }
        }
    }

    private var deferredPlayLoadId = -1

    private fun startDeferred(loadId: Int) {
        if (deferredPlayLoadId != loadId) return
        deferredPlayLoadId = -1
        val st = _state.value
        if (st.loadId != loadId || st.entry == null || !st.playing) return   // closed or paused meanwhile
        player?.play()
    }

    private fun loadArt(entry: MediaEntry, loadId: Int) {
        scope.launch {
            val art = Thumbs.coverArt(app, entry)
            if (_state.value.loadId == loadId && art != null) {
                _state.update { it.copy(art = art) }
                updateSession()
            }
        }
    }

    private fun loadSubtitleFiles(entry: MediaEntry, loadId: Int) {
        scope.launch {
            val found = withContext(Dispatchers.IO) { MediaRepository.findSubtitleFiles(app, entry) }
            if (_state.value.loadId != loadId) return@launch
            val manual = if (manualSubtitlesFor == entry.key) manualSubtitles else emptyList()
            val files = found + manual
            if (files.isEmpty()) return@launch
            val p = player ?: return@launch
            // Pick one automatically unless the viewer made a subtitle choice for this file before:
            // the last hand-picked file if there is one, otherwise the first file found next to the video.
            // (Never on the quick engine, where subtitles stay off.)
            val auto = pendingSubTrack == Progress.TRACK_UNSET && !quickEngine
            val selectIndex = if (manual.isNotEmpty()) files.lastIndex else 0
            files.forEachIndexed { i, path ->
                runCatching { p.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(File(path)), auto && i == selectIndex) }
            }
        }
    }

    // ---------------------------------------------------------------- engine events

    private fun onEvent(e: MediaPlayer.Event) {
        val p = player ?: return
        when (e.type) {
            MediaPlayer.Event.Opening -> _state.update { it.copy(buffering = true) }
            MediaPlayer.Event.Buffering -> {
                val done = e.buffering >= 100f
                if (_state.value.buffering == done) _state.update { it.copy(buffering = !done) }
            }
            MediaPlayer.Event.Playing -> {
                _state.update { it.copy(playing = true, buffering = false, ended = false) }
                refreshTracks()
                refreshVideo()
                val loadId = _state.value.loadId
                main.postDelayed({ checkAudioOnly(loadId) }, 800)
                onPlayingChanged()
            }
            MediaPlayer.Event.Paused -> {
                _state.update { it.copy(playing = false, buffering = false) }
                saveProgress()
                onPlayingChanged()
            }
            MediaPlayer.Event.Stopped -> {
                // A "stopped" that arrives right after a new file was started belongs to the previous one.
                if (_state.value.playing && SystemClock.elapsedRealtime() - loadStartedAt > 1500 && startedOk) {
                    _state.update { it.copy(playing = false, buffering = false) }
                    onPlayingChanged()
                }
            }
            MediaPlayer.Event.EndReached -> main.post { onEnd() }
            MediaPlayer.Event.EncounteredError -> onError()
            MediaPlayer.Event.TimeChanged -> {
                val t = e.timeChanged
                if (t > 0) startedOk = true
                if (seekAskedAt != 0L) {
                    val took = SystemClock.elapsedRealtime() - seekAskedAt
                    if (took > 30 && kotlin.math.abs(t - seekAskedTarget) < 2_000) {
                        Log.d(TAG, "jump to $seekAskedTarget ms: playing again at $t after $took ms")
                        seekAskedAt = 0
                    }
                }
                if (!firstOutputLogged && t > 0) {
                    firstOutputLogged = true
                    Log.d(TAG, "playing after ${SystemClock.elapsedRealtime() - loadStartedAt} ms: ${_state.value.entry?.name}")
                }
                val now = SystemClock.elapsedRealtime()
                if (now >= seekGuardUntil) _position.value = t
                if (now - lastSaveAt > 5_000) saveProgress()
            }
            MediaPlayer.Event.LengthChanged -> {
                val len = e.lengthChanged
                if (len > 0 && len != _state.value.durationMs) {
                    startedOk = true
                    _state.update { it.copy(durationMs = len) }
                    updateSession()
                }
            }
            MediaPlayer.Event.Vout -> {
                if (e.voutCount > 0) {
                    startedOk = true
                    Log.d(TAG, "picture after ${SystemClock.elapsedRealtime() - loadStartedAt} ms")
                }
                refreshVideo()
            }
            MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESDeleted, MediaPlayer.Event.ESSelected -> {
                refreshTracks()
                refreshVideo()
                // A subtitle came on (a file next to the video, or one opened by hand) after the one-time
                // setup finished, while this file still runs on the quick engine.
                if (quickEngine && !warmingUp && wantsSubtitles(_state.value)) main.post { switchToFullEngine() }
            }
        }
        if (p.isReleased) return
    }

    private fun onEnd() {
        val st = _state.value
        val entry = st.entry ?: return
        if (!startedOk) {
            onError()
            return
        }
        saveProgress(finished = true)
        if (Prefs.loop.value) {
            load(startOver = true, repeat = true)
        } else if (Prefs.autoplay.value && index < playlist.lastIndex) {
            index++
            load()
        } else {
            _position.value = st.durationMs
            _state.update { it.copy(playing = false, buffering = false, ended = true) }
            onPlayingChanged()
            Log.d(TAG, "ended ${entry.name}")
        }
    }

    private fun onError() {
        _state.update { it.copy(playing = false, buffering = false, error = ERROR_TEXT) }
        onPlayingChanged()
        updateService()
    }

    private fun refreshTracks() {
        val p = player ?: return
        val audio = p.audioTracks?.filter { it.id != -1 }?.map { TrackInfo(it.id, it.name ?: "Track ${it.id}") } ?: emptyList()
        val subs = p.spuTracks?.filter { it.id != -1 }?.map { TrackInfo(it.id, it.name ?: "Track ${it.id}") } ?: emptyList()

        if (pendingAudioTrack != Progress.TRACK_UNSET && audio.any { it.id == pendingAudioTrack }) {
            if (p.audioTrack != pendingAudioTrack) p.setAudioTrack(pendingAudioTrack)
            pendingAudioTrack = Progress.TRACK_UNSET
        }
        if (pendingSubTrack != Progress.TRACK_UNSET && subs.isNotEmpty()) {
            if (pendingSubTrack == -1 || subs.any { it.id == pendingSubTrack }) {
                // On the quick engine a choice remembered from before is only noted; the full engine applies it.
                if (quickEngine) quickSubChoice = quickSubChoice ?: pendingSubTrack
                else if (p.spuTrack != pendingSubTrack) p.setSpuTrack(pendingSubTrack)
                pendingSubTrack = Progress.TRACK_UNSET
            }
        }
        val shownSub = if (quickEngine) quickSubChoice ?: -1 else p.spuTrack
        _state.update {
            it.copy(audioTracks = audio, audioTrack = p.audioTrack, subTracks = subs, subTrack = shownSub)
        }
    }

    private fun refreshVideo() {
        val p = player ?: return
        val vt = runCatching { p.currentVideoTrack }.getOrNull() ?: return
        if (vt.width <= 0 || vt.height <= 0) return
        var w = vt.width
        var h = vt.height
        if (vt.sarNum > 0 && vt.sarDen > 0 && vt.sarNum != vt.sarDen) w = (w.toLong() * vt.sarNum / vt.sarDen).toInt()
        if (vt.orientation >= IMedia.VideoTrack.Orientation.LeftTop) {
            val t = w; w = h; h = t
        }
        val st = _state.value
        if (st.videoWidth != w || st.videoHeight != h) _state.update { it.copy(videoWidth = w, videoHeight = h) }
    }

    /** Files opened from another app do not always say what they are; decide once playback has started. */
    private fun checkAudioOnly(loadId: Int) {
        val p = player ?: return
        val st = _state.value
        if (st.loadId != loadId || st.entry == null || st.audioOnly || st.error != null) return
        if (p.videoTracksCount <= 0 && st.audioTracks.isNotEmpty()) {
            _state.update { it.copy(audioOnly = true) }
            loadArt(st.entry, loadId)
            updateService()
        }
    }

    // ---------------------------------------------------------------- controls

    fun togglePlay() {
        val st = _state.value
        when {
            st.entry == null || st.error != null -> {}
            st.ended -> restart()
            st.playing -> pause()
            else -> resume()
        }
    }

    fun pause() {
        resumeOnFocusGain = false
        pauseInternal()
    }

    private fun pauseInternal() {
        val p = player ?: return
        if (_state.value.entry == null) return
        if (p.isPlaying) p.pause()
        if (_state.value.playing) {
            _state.update { it.copy(playing = false) }
            onPlayingChanged()
        }
    }

    fun resume() {
        val st = _state.value
        val p = player ?: return
        if (st.entry == null || st.error != null) return
        if (st.ended) {
            restart()
            return
        }
        requestFocus()
        p.play()
        _state.update { it.copy(playing = true) }
        onPlayingChanged()
    }

    fun restart() {
        if (_state.value.entry == null) return
        load(startOver = true)
    }

    /** Jumps to a spot picked on the seek line (or asked for by a headset or the notification). */
    fun seekTo(ms: Long) {
        skipAskedAt = 0
        jump(ms, exact = false)
    }

    /**
     * Skips forward or back (double tap, skip buttons): always by exactly the amount asked, and at once.
     * Skips in quick succession add up from the spot the last one asked for, since the engine may not have
     * got there yet: three taps are 30 seconds.
     */
    fun seekBy(deltaMs: Long) {
        val now = SystemClock.elapsedRealtime()
        val from = if (now - skipAskedAt < SKIP_RUN_MS) skipAimedAt else _position.value
        val max = _state.value.durationMs.let { if (it > 0) (it - 500).coerceAtLeast(0) else Long.MAX_VALUE }
        skipAimedAt = (from + deltaMs).coerceIn(0, max)
        skipAskedAt = now
        jump(skipAimedAt, exact = true)
    }

    /**
     * Showing an exact spot means rebuilding the picture from the last full picture before it, which in a
     * film can be 10 seconds of work. Where the engine decodes the picture itself ([quickJumps]) that is
     * quick, and every jump is exact. On the phone's video chip it can take seconds. A skip pays that,
     * because a skip must be exact. A spot picked on the seek line cannot be aimed that finely anyway (a
     * finger covers far more than a few seconds of a film), so there, when the exact spot would be slow,
     * the jump lands on the full picture nearest to it, if one lies within 1.5 % of the line.
     */
    private fun jump(ms: Long, exact: Boolean) {
        val p = player ?: return
        val st = _state.value
        if (st.entry == null || st.error != null) return
        val max = if (st.durationMs > 0) (st.durationMs - 500).coerceAtLeast(0) else Long.MAX_VALUE
        val target = ms.coerceIn(0, max)
        if (st.ended) {
            load(startAtMs = target)
            return
        }
        val count = ++jumpCount
        _position.value = target
        seekGuardUntil = SystemClock.elapsedRealtime() + 800
        val index = keyFrames
        if (exact || quickJumps || index == null) {
            land(p, target, onFullPicture = false)
            return
        }
        val slack = st.durationMs * 15 / 1000
        var landed = false
        fun finish(around: LongArray?) {
            if (landed) return
            landed = true
            if (count != jumpCount || player !== p) return   // a newer jump or another file took over
            val before = around?.get(0) ?: -1
            val after = around?.get(1) ?: -1
            val full = if (before < 0 || target - before <= EXACT_MAX_REBUILD_MS) null else {
                listOf(before, after).filter { it >= 0 && kotlin.math.abs(it - target) <= slack }
                    .minByOrNull { kotlin.math.abs(it - target) }
            }
            if (full != null) land(p, full, onFullPicture = true) else land(p, target, onFullPicture = false)
        }
        index.around(target) { around -> main.post { finish(around) } }
        main.postDelayed({ finish(null) }, KEY_FRAME_WAIT_MS)   // never hold a jump up for the lookup
    }

    private fun land(p: MediaPlayer, ms: Long, onFullPicture: Boolean) {
        // A little past the full picture, so a small difference in how the two readers count time
        // cannot make the engine pick the full picture before it.
        if (onFullPicture) p.setTime(ms + KEY_FRAME_MARGIN_MS, true) else p.setTime(ms, false)
        seekAskedAt = SystemClock.elapsedRealtime()
        seekAskedTarget = ms
        Log.d(TAG, "jump to $ms ms" + if (onFullPicture) " (full picture)" else " (exact)")
        _position.value = ms
        seekGuardUntil = SystemClock.elapsedRealtime() + 800
        updateSession()
    }

    fun next() {
        if (!hasNext()) return
        saveProgress()
        index++
        load()
    }

    private fun hasNext(): Boolean = index < playlist.lastIndex

    fun setAutoplay(on: Boolean) = Prefs.setAutoplay(on)

    fun setLoop(on: Boolean) {
        if (Prefs.loop.value == on) return
        Prefs.setLoop(on)
        val st = _state.value
        if (!on && mediaRepeats && st.entry != null && st.error == null && !st.ended) {
            // The file was set to repeat by itself: load it again at the same spot without that.
            saveProgress()
            load(startAtMs = _position.value, startPaused = !st.playing, repeat = true)
        }
    }

    fun previous() {
        val st = _state.value
        if (st.audioOnly && _position.value > 5_000) {
            seekTo(0)
        } else if (index > 0) {
            saveProgress()
            index--
            load()
        } else {
            seekTo(0)
        }
    }

    fun setSpeed(rate: Float) {
        player?.rate = rate
        _state.update { it.copy(speed = rate) }
        updateSession()
    }

    fun setAudioTrack(id: Int) {
        val p = player ?: return
        p.setAudioTrack(id)
        _state.update { it.copy(audioTrack = id) }
        saveProgress()
    }

    fun setSubTrack(id: Int) {
        val p = player ?: return
        if (quickEngine) {
            // Remember the choice; it is applied when the file moves to the full engine, which happens
            // now if the one-time setup has finished, and the moment it finishes otherwise.
            quickSubChoice = id
            quickManualSub = false
            _state.update { it.copy(subTrack = id) }
            saveProgress()
            if (id != -1 && !warmingUp) switchToFullEngine()
            return
        }
        p.setSpuTrack(id)
        _state.update { it.copy(subTrack = id) }
        saveProgress()
        // Jump to where we already are, so the line being spoken right now appears without waiting for the next one.
        if (id != -1 && !_state.value.ended) {
            main.postDelayed({
                val pl = player
                if (pl != null && _state.value.subTrack == id) pl.setTime(_position.value, false)
            }, 150)
        }
    }

    fun setSubDelay(ms: Long) {
        player?.setSpuDelay(ms * 1000)
        _state.update { it.copy(subDelayMs = ms) }
    }

    fun setAudioDelay(ms: Long) {
        player?.setAudioDelay(ms * 1000)
        _state.update { it.copy(audioDelayMs = ms) }
    }

    fun setScale(mode: ScaleMode) {
        _state.update { it.copy(scale = mode) }
        player?.videoScale = shownScale(mode)
    }

    /** The small player always shows the whole picture, whatever picture size is chosen for full screen. */
    private var compact = false

    fun setCompact(on: Boolean) {
        if (compact == on) return
        compact = on
        player?.videoScale = shownScale(_state.value.scale)
    }

    private fun shownScale(chosen: ScaleMode): MediaPlayer.ScaleType = (if (compact) ScaleMode.FIT else chosen).toVlc()

    fun addSubtitleFile(path: String) {
        val p = player ?: return
        val key = _state.value.entry?.key ?: return
        if (manualSubtitlesFor != key) {
            manualSubtitlesFor = key
            manualSubtitles = emptyList()
        }
        manualSubtitles = manualSubtitles + path
        pendingSubTrack = Progress.TRACK_UNSET
        if (quickEngine) {
            quickSubChoice = null
            quickManualSub = true
        }
        runCatching { p.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(File(path)), !quickEngine) }
    }

    /** Subtitle text size is fixed when the engine starts, so changing it restarts the file at the same spot. */
    fun setSubtitleSize(step: Int) {
        if (step == Prefs.subtitleSize.value) return
        Prefs.setSubtitleSize(step)
        val st = _state.value
        if (st.entry == null || player == null) {
            releasePlayer()
            return
        }
        saveProgress()
        val pos = _position.value
        val wasPlaying = st.playing
        releasePlayer()
        load(startAtMs = pos, startPaused = !wasPlaying)
    }

    fun setBackgroundPlay(on: Boolean) {
        Prefs.setBackgroundPlay(on)
        updateService()
    }

    /** Closes the current file completely. */
    fun stop() {
        saveProgress()
        deferredPlayLoadId = -1
        resumeOnFocusGain = false
        player?.let { p -> runCatching { p.stop() } }
        closeFd()
        abandonFocus()
        playlist = emptyList()
        index = -1
        mediaRepeats = false
        val old = _state.value
        _state.value = PlayerState(scale = old.scale, loadId = old.loadId + 1)
        _position.value = 0
        session.isActive = false
        updateWakeLock()
        updateService()
    }

    // ---------------------------------------------------------------- video surface

    private fun attachViewsTo(p: MediaPlayer, l: VLCVideoLayout) {
        runCatching {
            if (p.vlcVout.areViewsAttached()) p.detachViews()
            p.attachViews(l, null, true, USE_TEXTURE_VIEW)
            p.videoScale = shownScale(_state.value.scale)
            viewsAttached = true
            startDeferred(_state.value.loadId)
        }.onFailure { Log.w(TAG, "attach failed", it) }
    }

    fun attach(l: VLCVideoLayout) {
        layout = l
        val p = player ?: return
        if (viewsAttached) return
        // The one-time setup finished while the screen was away and this file has subtitles to show.
        if (quickEngine && !warmingUp && wantsSubtitles(_state.value)) {
            switchToFullEngine()
            return
        }
        attachViewsTo(p, l)
        val st = _state.value
        if (videoOffForBackground) {
            videoOffForBackground = false
            p.setVideoTrackEnabled(true)
            // Without this the picture only returns at the next key frame, which can take several seconds.
            main.postDelayed({
                val pl = player
                if (pl != null && viewsAttached && _state.value.entry?.key == st.entry?.key) pl.setTime(_position.value, false)
            }, 200)
        } else if (st.entry != null && !st.audioOnly && !st.ended && st.error == null && !st.playing) {
            // Coming back to a paused video: nudge the engine so the frozen picture is drawn again.
            redrawPausedFrame(200)
        }
    }

    /**
     * A paused video is not redrawn by the engine when its window changes size (rotation, picture-in-picture),
     * which would leave it black. Jumping to the spot it is already at makes the engine draw the frame again.
     */
    fun redrawPausedFrame(delayMs: Long = 300) {
        val key = _state.value.entry?.key ?: return
        main.postDelayed({
            val p = player ?: return@postDelayed
            val st = _state.value
            if (viewsAttached && st.entry?.key == key && !st.audioOnly && !st.playing && !st.ended && st.error == null) {
                p.setTime(_position.value, false)
            }
        }, delayMs)
    }

    fun detach() {
        val p = player
        if (p != null && viewsAttached) {
            val st = _state.value
            if (st.entry != null && !st.audioOnly && st.playing) {
                // Sound carries on in the background; stop decoding pictures nobody sees.
                p.setVideoTrackEnabled(false)
                videoOffForBackground = true
            }
            runCatching { p.detachViews() }
        }
        viewsAttached = false
        layout = null
    }

    fun onPlayerUiStart() {
        uiVisible = true
    }

    /** The player screen is no longer visible (Home pressed, screen off, another app on top). */
    fun onPlayerUiStop() {
        uiVisible = false
        val st = _state.value
        if (st.entry != null && !st.audioOnly && !Prefs.backgroundPlay.value) {
            Log.d(TAG, "player screen left: pausing video")
            pause()
        }
        saveProgress()
    }

    // ---------------------------------------------------------------- progress

    private fun saveProgress(finished: Boolean = false) {
        val st = _state.value
        val entry = st.entry ?: return
        if (st.error != null || (!startedOk && !finished)) return
        lastSaveAt = SystemClock.elapsedRealtime()
        val dur = st.durationMs
        val pos = if (st.ended) dur else _position.value
        val done = finished || st.ended || (dur > 0 && pos >= dur - min(10_000L, dur / 20))
        val before = ProgressStore.get(entry.key)
        ProgressStore.save(
            Progress(
                key = entry.key,
                positionMs = if (done) 0 else pos,
                durationMs = dur,
                updated = System.currentTimeMillis(),
                finished = done,
                audioTrack = if (st.audioTracks.isNotEmpty()) st.audioTrack else before?.audioTrack ?: Progress.TRACK_UNSET,
                subTrack = when {
                    // On the quick engine "no subtitle showing" is not a choice the viewer made.
                    quickEngine && quickSubChoice == null -> before?.subTrack ?: Progress.TRACK_UNSET
                    st.subTracks.isNotEmpty() -> st.subTrack
                    else -> before?.subTrack ?: Progress.TRACK_UNSET
                },
            )
        )
    }

    // ---------------------------------------------------------------- system integration

    private fun requestFocus() {
        if (hasFocus) return
        hasFocus = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        if (!hasFocus) return
        audioManager.abandonAudioFocusRequest(focusRequest)
        hasFocus = false
    }

    private fun onPlayingChanged() {
        updateSession()
        updateWakeLock()
    }

    private fun needsService(st: PlayerState) =
        st.entry != null && st.error == null && (st.audioOnly || Prefs.backgroundPlay.value)

    private fun updateWakeLock() {
        val st = _state.value
        val want = st.playing && needsService(st)
        runCatching {
            if (want && !wakeLock.isHeld) wakeLock.acquire(6 * 60 * 60 * 1000L)
            else if (!want && wakeLock.isHeld) wakeLock.release()
        }
    }

    private fun updateService() {
        val need = needsService(_state.value)
        val intent = Intent(app, PlaybackService::class.java)
        if (need && !PlaybackService.running) {
            runCatching { ContextCompat.startForegroundService(app, intent) }
                .onFailure { Log.w(TAG, "could not start service", it) }
        } else if (!need && PlaybackService.running) {
            app.stopService(intent)
        }
        updateWakeLock()
    }

    private fun updateSession() {
        val st = _state.value
        val entry = st.entry
        if (entry == null) {
            session.setPlaybackState(
                PlaybackStateCompat.Builder().setState(PlaybackStateCompat.STATE_NONE, 0, 0f).build()
            )
            return
        }
        var actions = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SEEK_TO or
            PlaybackStateCompat.ACTION_STOP or PlaybackStateCompat.ACTION_FAST_FORWARD or
            PlaybackStateCompat.ACTION_REWIND or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
        if (st.hasNext) actions = actions or PlaybackStateCompat.ACTION_SKIP_TO_NEXT
        val pbState = if (st.playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(pbState, _position.value, if (st.playing) st.speed else 0f)
                .addCustomAction(
                    PlaybackStateCompat.CustomAction.Builder(ACTION_CLOSE, "Close", R.drawable.ic_close).build()
                )
                .build()
        )
        session.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, entry.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, entry.artist ?: entry.folderName)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, st.durationMs)
                .apply { st.art?.let { putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it) } }
                .build()
        )
    }

    private fun ScaleMode.toVlc(): MediaPlayer.ScaleType = when (this) {
        ScaleMode.FIT -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
        ScaleMode.FILL -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
        ScaleMode.STRETCH -> MediaPlayer.ScaleType.SURFACE_FILL
    }

    private const val ERROR_TEXT = "This file can't be played. It may be damaged or in a format that isn't supported."
    private const val OPEN_ERROR_TEXT =
        "PiePlayer couldn't open this file. It may have been moved or deleted, or PiePlayer isn't allowed to read it."
}
