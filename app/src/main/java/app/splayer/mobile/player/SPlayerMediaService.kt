package app.splayer.mobile.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import android.os.Bundle
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import app.splayer.mobile.FloatingLyricService
import app.splayer.mobile.widget.SPlayerWidgetProvider
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.MediaStorage
import app.splayer.mobile.Library
import app.splayer.mobile.LyricData
import app.splayer.mobile.MainActivity
import app.splayer.mobile.R
import app.splayer.mobile.SongItem
import app.splayer.mobile.StreamInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

const val REPEAT_OFF = 0
const val REPEAT_ALL = 1
const val REPEAT_ONE = 2

data class PlaybackSnapshot(
    val current: SongItem? = null,
    val queue: List<SongItem> = emptyList(),
    val order: List<SongItem> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isReady: Boolean = false,
    val isResolving: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = REPEAT_ALL,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val loopA: Int = -1,
    val loopB: Int = -1,
    val loopEnabled: Boolean = false,
    val sleepEndElapsedMs: Long = 0L,
    val sleepAfterCurrent: Boolean = false,
    val origin: String = "",
    val fmLabel: String = "",
    val smartLabel: String = "",
    val failure: String = "",
    val cover: Bitmap? = null,
    val lyrics: LyricData? = null,
    val readingLyrics: Boolean = false,
    val lyricVersion: Int = 0,
    // Phase 2 audio engine settings & telemetry
    val allowConcurrentPlayback: Boolean = false,
    val gaplessEnabled: Boolean = true,
    val preloadEnabled: Boolean = true,
    val crossfadeSec: Int = 0,
    val fadeEnabled: Boolean = true,
    val normalizationMode: Int = NORM_OFF,
    val spectrumEnabled: Boolean = false,
    val eqEnabled: Boolean = false,
    val eqPresetId: String = "flat",
    val eqPreampDb: Float = 0f,
    val eqBandsDb: List<Float> = List(10) { 0f },
    val replayGainTagDb: Float? = null,
    val preloadedTitle: String = "",
    val isCrossfading: Boolean = false,
    // Alpha.10 audio stream telemetry
    val audioCodec: String = "",
    val sampleRateHz: Int = 0,
    val bitRateBps: Int = 0,
    val channelCount: Int = 0,
    val pcmEncoding: Int = 0,
    val outputDeviceName: String = "",
)

object PlaybackHub {
    private val _state = MutableStateFlow(PlaybackSnapshot())
    val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    // Dedicated high-frequency flow so 25 fps spectrum bars never recompose lists/nav.
    private val _spectrum = MutableStateFlow(FloatArray(32))
    val spectrum: StateFlow<FloatArray> = _spectrum.asStateFlow()

    @Volatile
    var uiVisible: Boolean = true

    @Volatile
    var service: SPlayerMediaService? = null
        internal set

    internal fun publish(snapshot: PlaybackSnapshot) {
        _state.value = snapshot
    }

    internal fun publishSpectrum(bars: FloatArray) {
        _spectrum.value = bars
    }

    fun ensureStarted(context: Context) {
        if (service != null) return
        try {
            context.startService(Intent(context, SPlayerMediaService::class.java))
        } catch (_: Exception) {}
    }

    fun open(context: Context, song: SongItem, songs: List<SongItem>, startMs: Int = 0, fmOwner: String? = null, smartLabel: String = "") {
        val svc = service
        if (svc != null) svc.open(song, songs, startMs, fmOwner, smartLabel)
        else {
            pendingAction = { it.open(song, songs, startMs, fmOwner, smartLabel) }
            ensureStarted(context)
        }
    }

    fun toggle(context: Context) {
        val svc = service
        if (svc != null) svc.toggle()
        else {
            pendingAction = { it.toggle() }
            ensureStarted(context)
        }
    }

    fun play(context: Context) {
        val svc = service
        if (svc != null) svc.playCurrent()
        else {
            pendingAction = { it.playCurrent() }
            ensureStarted(context)
        }
    }

    fun leaveFm() { service?.leaveFm() }
    fun trashFmCurrent(): Boolean = service?.trashFmCurrent() == true
    fun selectQueued(song: SongItem) { service?.selectQueued(song) }
    fun reorder(was: List<String>, next: List<String>) = service?.reorder(was, next) == true
    fun pause() { service?.pauseCurrent() }
    fun seek(ms: Int) { service?.seekTo(ms) }
    fun step(delta: Int) { service?.step(delta) }
    fun cycleRepeat() { service?.cycleRepeat() }
    fun toggleShuffle() { service?.toggleShuffle() }
    fun enqueueNext(context: Context, song: SongItem) {
        val svc = service
        if (svc != null) svc.enqueueNext(song)
        else open(context, song, listOf(song), 0)
    }
    fun enqueueAll(context: Context, songs: List<SongItem>): Int {
        if (songs.isEmpty()) return 0
        val svc = service
        return if (svc != null) svc.enqueueAll(songs)
        else {
            open(context, songs.first(), songs, 0)
            songs.size
        }
    }
    fun removeFromQueue(song: SongItem) { service?.removeSong(song) }
    fun stopAll() { service?.stopAll() }
    fun setSpeed(value: Float) { service?.setSpeed(value) }
    fun setPitch(value: Float) { service?.setPitch(value) }
    fun playInPlace(context: Context, song: SongItem, startMs: Int = 0) {
        val svc = service
        if (svc != null) svc.playInPlace(song, startMs)
        else {
            pendingAction = { it.playInPlace(song, startMs) }
            ensureStarted(context)
        }
    }
    fun setSleepMinutes(minutes: Int) { service?.setSleep(minutes) }
    fun setSleepAfterCurrent(enabled: Boolean) { service?.setSleepAfterCurrent(enabled) }
    fun setLoopA() { service?.setLoopA() }
    fun setLoopB() { service?.setLoopB() }
    fun clearLoop() { service?.clearLoop() }
    fun reloadCurrent(keepPos: Boolean) { service?.reloadCurrent(keepPos) }
    fun changeQuality(code: String) { service?.changeQuality(code) }
    fun reloadLyrics() { service?.loadLyrics() }
    fun lyricPosition(id: String): Int? = service?.lyricPosition(id)
    fun reloadArtwork() { service?.loadArtwork() }
    fun rebindLibrary() { service?.rebindLibrary() }
    fun commitStats() { service?.commitTime() }
    fun stepOrStart(context: Context, delta: Int) {
        val svc = service
        if (svc != null) svc.step(delta)
        else {
            pendingAction = { it.step(delta) }
            ensureStarted(context)
        }
    }
    fun toggleCurrentLike(context: Context) {
        val svc = service
        if (svc != null) svc.toggleCurrentLike()
        else {
            pendingAction = { it.toggleCurrentLike() }
            ensureStarted(context)
        }
    }
    fun isCurrentLiked(): Boolean = service?.isCurrentLiked() == true
    fun currentLyricLine(): String = service?.currentLyricLine().orEmpty()
    fun refreshExternalUi() { service?.refreshExternalUi() }

    // Audio engine & DSP controls
    fun setAllowConcurrentPlayback(enabled: Boolean) { service?.setAllowConcurrentPlayback(enabled) }
    fun setGapless(enabled: Boolean) { service?.setGapless(enabled) }
    fun setPreload(enabled: Boolean) { service?.setPreload(enabled) }
    fun setCrossfadeSec(sec: Int) { service?.setCrossfadeSec(sec) }
    fun setFadeEnabled(enabled: Boolean) { service?.setFadeEnabled(enabled) }
    fun setNormalizationMode(mode: Int) { service?.setNormalizationMode(mode) }
    fun setSpectrumEnabled(enabled: Boolean) { service?.setSpectrumEnabled(enabled) }
    fun setEqEnabled(enabled: Boolean) { service?.setEqEnabled(enabled) }
    fun selectEqPreset(presetId: String) { service?.selectEqPreset(presetId) }
    fun setEqPreamp(db: Float) { service?.setEqPreamp(db) }
    fun setEqBand(index: Int, db: Float) { service?.setEqBand(index, db) }
    fun resetEq() { service?.resetEq() }

    @Volatile
    internal var pendingAction: ((SPlayerMediaService) -> Unit)? = null
}

@OptIn(UnstableApi::class)
class SPlayerMediaService : MediaSessionService() {
    private class Deck(val exo: ExoPlayer, val processor: SPlayerAudioProcessor) {
        var ready = false
        var buffering = false
        var preparedSongId: String? = null
        var preparedOrigin: String = ""
        var rgInfo: ReplayGainInfo? = null
        var listener: Player.Listener? = null
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var lib: Library
    private lateinit var deckA: Deck
    private lateinit var deckB: Deck
    private lateinit var activeDeck: Deck
    private lateinit var standbyDeck: Deck
    private lateinit var session: MediaSession

    private val order = ArrayList<SongItem>()
    private val queue = ArrayList<SongItem>()
    private var current: SongItem? = null
    private var routes: List<String> = emptyList()
    private var routeIndex = 0
    private var catalogFailure = ""
    private var scriptFailure = ""
    private var playTicket = 0
    private var lyricTicket = 0
    private var preloadTicket = 0
    // null = regular queue, empty = guest, otherwise the account identifier.
    private var fmOwner: String? = null
    private var smartLabel: String = ""
    private var fmJob: Job? = null
    private var advanceFm = false
    private var fmSkipped = 0
    private var fmRepeat = REPEAT_OFF
    private val activeRepeat get() = if (fmOwner == null) repeatMode else fmRepeat
    private var resolveJob: Job? = null
    private var preloadJob: Job? = null
    private var qualityPending: String? = null
    private var qualityReady: CompletableDeferred<Boolean>? = null
    private var qualityDeadline: Job? = null
    private var crossfadeJob: Job? = null
    private var microFadeJob: Job? = null
    private var artJob: Job? = null
    private var lyricJob: Job? = null
    private var tickerJob: Job? = null
    private var spectrumJob: Job? = null

    private var wantPlay = false
    private var resolving = false
    private var isCrossfading = false
    private var pendingPosMs = 0
    private var shuffle = false
    private var repeatMode = REPEAT_ALL
    private var speed = 1f
    private var pitch = 1f
    private var sleepEndElapsedMs = 0L
    private var sleepAfterCurrent = false
    private var loopA = -1
    private var loopB = -1
    private var loopEnabled = false
    private var lastLoopMs = 0L
    private var lastSaveMs = 0L
    private var origin = ""
    private var failure = ""
    private var cover: Bitmap? = null
    private var coverBytes: ByteArray? = null
    private var lyrics: LyricData? = null
    private var readingLyrics = false
    private var lyricVersion = 0
    private var sampleStartMs = 0L
    private var uncommittedMs = 0L
    private var playedOnCurrentMs = 0L
    private var scrobbledCurrent = false
    private var countedCurrent = false

    // Phase 2 settings
    private val musicAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()
    private var allowConcurrentPlayback = false
    private var gaplessEnabled = true
    private var preloadEnabled = true
    private var crossfadeSec = 0
    private var fadeEnabled = true
    private var normalizationMode = NORM_OFF
    private var spectrumEnabled = false
    private var eqEnabled = false
    private var eqPresetId = "flat"
    private var eqPreampDb = 0f
    private val eqBandsDb = FloatArray(10)

    private var preloadedSong: SongItem? = null
    private val spectrumScratch = FloatArray(32)
    private val spectrumSmoothed = FloatArray(32)
    private var lastExternalSig: String = ""
    private var lastLikeButtonState: Boolean? = null

    private val toggleLikeCommand = SessionCommand("app.splayer.mobile.TOGGLE_LIKE", Bundle.EMPTY)

    private fun buildLikeButton(liked: Boolean): CommandButton =
        CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setSessionCommand(toggleLikeCommand)
            .setDisplayName(if (liked) "取消喜欢" else "喜欢")
            .build()

    fun isCurrentLiked(): Boolean = current?.let { CoreBridge.isLiked(lib, it.id) } == true

    fun toggleCurrentLike() {
        val s = current ?: return
        CoreBridge.flipLike(lib, s)
        refreshExternalUi()
    }

    fun currentLyricLine(): String {
        val s = current ?: return ""
        val data = lyrics ?: return ""
        if (data.rows.isEmpty()) return ""
        val offset = CoreBridge.lyricOffset(lib, s.id)
        val idx = data.indexAt(positionMs() - offset)
        return data.rows.getOrNull(idx)?.text.orEmpty()
    }

    fun refreshExternalUi() {
        if (!::session.isInitialized) return
        val liked = isCurrentLiked()
        if (lastLikeButtonState != liked) {
            lastLikeButtonState = liked
            runCatching { session.setCustomLayout(listOf(buildLikeButton(liked))) }
        }
        val snap = PlaybackHub.state.value
        val line = currentLyricLine()
        val sig = "${snap.current?.id}|${snap.isPlaying}|$liked|$line|${snap.cover?.hashCode() ?: 0}"
        if (sig != lastExternalSig) {
            lastExternalSig = sig
            runCatching { SPlayerWidgetProvider.updateAll(this, snap, liked, line) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        lib = application as Library
        loadAudioPrefs()

        deckA = createDeck()
        deckB = createDeck()
        activeDeck = deckA
        standbyDeck = deckB
        attachListeners()
        pushDspConfig()

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .setAction("player")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notifications = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId("splayer_playback")
            .setChannelName(R.string.playback_channel)
            .build()
        notifications.setSmallIcon(R.drawable.ic_music_2)
        setMediaNotificationProvider(notifications)

        session = MediaSession.Builder(this, createForwarding(activeDeck.exo))
            .setSessionActivity(openAppIntent)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(toggleLikeCommand)
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(sessionCommands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (customCommand.customAction == toggleLikeCommand.customAction) {
                        toggleCurrentLike()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
                }
            })
            .build()
        // PlaybackHub can play before an external controller calls onGetSession.
        addSession(session)

        if (CoreBridge.getBool(lib, FloatingLyricService.PREF_ENABLED, false) && FloatingLyricService.canDraw(this)) {
            FloatingLyricService.start(this)
        }

        CoreBridge.bootSources(lib)
        restore()
        PlaybackHub.service = this
        PlaybackHub.pendingAction?.let { action ->
            PlaybackHub.pendingAction = null
            action(this)
        }
        publishState()
    }

    private fun loadAudioPrefs() {
        shuffle = CoreBridge.getBool(lib, "shuffle", false)
        repeatMode = if (CoreBridge.getInt(lib, "repeatMode", -1) in 0..2) {
            CoreBridge.getInt(lib, "repeatMode", REPEAT_ALL)
        } else {
            if (CoreBridge.getBool(lib, "repeat", false)) REPEAT_ONE else REPEAT_ALL
        }
        speed = CoreBridge.getFloat(lib, "speed", 1f).coerceIn(0.5f, 2f)
        pitch = CoreBridge.getFloat(lib, "pitch", 1f).coerceIn(0.5f, 2f)

        allowConcurrentPlayback = CoreBridge.getBool(lib, "audio.allowConcurrentPlayback", false)
        gaplessEnabled = CoreBridge.getBool(lib, "audio.gapless", true)
        preloadEnabled = CoreBridge.getBool(lib, "audio.preload", true)
        crossfadeSec = CoreBridge.getInt(lib, "audio.crossfadeSec", 0).coerceIn(0, 12)
        fadeEnabled = CoreBridge.getBool(lib, "audio.fadeEnabled", true)
        normalizationMode = CoreBridge.getInt(lib, "audio.normMode", NORM_OFF).coerceIn(0, 2)
        spectrumEnabled = CoreBridge.getBool(lib, "audio.spectrum", false)

        eqEnabled = CoreBridge.getBool(lib, "dsp.eq.enabled", false)
        eqPresetId = CoreBridge.getString(lib, "dsp.eq.preset", "flat")
        eqPreampDb = CoreBridge.getFloat(lib, "dsp.eq.preamp", 0f).coerceIn(-12f, 12f)
        for (i in eqBandsDb.indices) {
            eqBandsDb[i] = CoreBridge.getFloat(lib, "dsp.eq.band.$i", 0f).coerceIn(-12f, 12f)
        }
    }

    private fun createDeck(): Deck {
        val processor = SPlayerAudioProcessor()
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(processor))
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }
        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(musicAttributes, !allowConcurrentPlayback)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        return Deck(exo, processor)
    }

    private fun attachListeners() {
        listOf(deckA, deckB).forEach { deck ->
            val l = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (deck === standbyDeck) {
                        if (qualityPending != null) {
                            if (playbackState == Player.STATE_READY) qualityReady?.complete(true)
                            if (playbackState == Player.STATE_ENDED) qualityReady?.complete(false)
                            return
                        }
                        if (playbackState == Player.STATE_READY) {
                            deck.ready = true
                            deck.buffering = false
                            publishState()
                        } else if (playbackState == Player.STATE_BUFFERING) {
                            deck.buffering = true
                        }
                        return
                    }
                    // Active deck events
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            deck.buffering = true
                            publishState()
                        }
                        Player.STATE_READY -> {
                            deck.buffering = false
                            deck.ready = true
                            fmSkipped = 0
                            if (pendingPosMs > 0) {
                                val d = deck.exo.duration.takeIf { it > 0 && it != C.TIME_UNSET }?.toInt() ?: 0
                                val target = if (d > 0 && pendingPosMs >= d) 0 else pendingPosMs
                                if (target > 0) deck.exo.seekTo(target.toLong())
                                pendingPosMs = 0
                            }
                            if (wantPlay && !isCrossfading) {
                                deck.exo.playbackParameters = PlaybackParameters(speed, pitch)
                                markPlayedOnce()
                            }
                            current?.let { CoreBridge.setLastPlayed(lib, it.id, System.currentTimeMillis()) }
                            updateMediaMetadata()
                            savePosition()
                            maybeSchedulePreload()
                            publishState()
                        }
                        Player.STATE_ENDED -> {
                            deck.buffering = false
                            if (!wantPlay || isCrossfading) return
                            if (sleepAfterCurrent) {
                                sleepAfterCurrent = false
                                sleepEndElapsedMs = 0L
                                pauseCurrent()
                                deck.exo.seekTo(0L)
                                pendingPosMs = 0
                                publishState()
                                return
                            }
                            if (loopEnabled) {
                                lastLoopMs = SystemClock.elapsedRealtime()
                                deck.exo.seekTo(loopA.toLong())
                                deck.exo.play()
                            } else if (activeRepeat == REPEAT_ONE) {
                                deck.exo.seekTo(0L)
                                deck.exo.play()
                            } else {
                                val next = nextSongInQueue()
                                if (next == null && fmOwner != null) {
                                    fillFm(advance = true)
                                } else if (next == null) {
                                    pauseCurrent()
                                    deck.exo.seekTo(0L)
                                    pendingPosMs = 0
                                    publishState()
                                } else if (gaplessEnabled && standbyDeck.ready && standbyDeck.preparedSongId == next.id) {
                                    swapToStandby(next, crossfade = false)
                                } else {
                                    load(next, 0)
                                }
                            }
                        }
                        Player.STATE_IDLE -> {
                            deck.buffering = false
                        }
                    }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    // Transient suppression leaves playWhenReady set so Media3 can resume.
                    if (playWhenReady || !wantPlay) return
                    if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS &&
                        reason != Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) return
                    // The incoming deck can take focus from the outgoing one during a fade.
                    val playingDeck = if (isCrossfading) standbyDeck else activeDeck
                    if (deck === playingDeck) pauseCurrent()
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (deck !== activeDeck) return
                    if (isPlaying) {
                        sampleStartMs = SystemClock.elapsedRealtime()
                        startTicker()
                        startSpectrumLoop()
                    } else {
                        commitTime()
                        sampleStartMs = 0L
                        if (!isCrossfading) startSpectrumDecay()
                    }
                    publishState()
                }

                override fun onMetadata(metadata: Metadata) {
                    extractReplayGain(deck, metadata)
                }

                override fun onTracksChanged(tracks: Tracks) {
                    for (group in tracks.groups) {
                        for (i in 0 until group.length) {
                            val meta = group.getTrackFormat(i).metadata
                            if (meta != null) extractReplayGain(deck, meta)
                        }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (deck === standbyDeck) {
                        if (qualityPending != null) {
                            qualityReady?.complete(false)
                            return
                        }
                        resetStandby()
                        return
                    }
                    val s = current ?: return
                    val msg = "音频不可用（${error.errorCodeName}），请换源或重试"
                    nextOrFail(s, playTicket, msg)
                }
            }
            deck.listener = l
            deck.exo.addListener(l)
        }
    }

    private fun extractReplayGain(deck: Deck, metadata: Metadata) {
        val tags = HashMap<String, String>()
        for (i in 0 until metadata.length()) {
            when (val entry = metadata.get(i)) {
                is VorbisComment -> tags[entry.key] = entry.value
                is TextInformationFrame -> {
                    val desc = entry.description
                    val value = entry.values.firstOrNull()
                    if (!desc.isNullOrBlank() && !value.isNullOrBlank()) {
                        tags[desc] = value
                    }
                }
            }
        }
        val info = ReplayGainParser.fromTags(tags) ?: return
        deck.rgInfo = info
        if (deck === activeDeck) {
            pushDspConfig()
            publishState()
        }
    }

    private fun pushDspConfig() {
        listOf(deckA, deckB).forEach { deck ->
            val rg = deck.rgInfo
            deck.processor.pipeline.updateConfig(
                DspConfig(
                    eqEnabled = eqEnabled,
                    preampDb = eqPreampDb,
                    bandsDb = eqBandsDb.copyOf(),
                    normalizationMode = normalizationMode,
                    replayGainDb = rg?.gainDb ?: 0f,
                    replayGainPeak = rg?.peak ?: 1f,
                    hasReplayGainTag = rg != null,
                    spectrumEnabled = spectrumEnabled,
                ),
            )
        }
    }

    private fun createForwarding(target: ExoPlayer): ForwardingPlayer {
        return object : ForwardingPlayer(target) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .addAll(
                        COMMAND_PLAY_PAUSE,
                        COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                        COMMAND_SEEK_TO_NEXT,
                        COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        COMMAND_SEEK_TO_PREVIOUS,
                        COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                        COMMAND_STOP,
                    )
                    .build()
            }

            override fun getMediaMetadata(): MediaMetadata {
                return current?.let { buildMetadata(it) } ?: super.getMediaMetadata()
            }

            override fun play() { playCurrent() }
            override fun pause() { pauseCurrent() }
            override fun stop() { stopAll() }
            override fun seekToNext() { step(1) }
            override fun seekToNextMediaItem() { step(1) }
            override fun seekToPrevious() { step(-1) }
            override fun seekToPreviousMediaItem() { step(-1) }
            override fun seekTo(positionMs: Long) { this@SPlayerMediaService.seekTo(positionMs.toInt()) }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!wantPlay) {
            pauseCurrent()
            stopSelf()
        }
    }

    override fun onDestroy() {
        PlaybackHub.service = null
        commitTime()
        savePosition()
        cancelBackgroundJobs()
        session.release()
        deckA.exo.release()
        deckB.exo.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun cancelBackgroundJobs() {
        resolveJob?.cancel()
        preloadJob?.cancel()
        crossfadeJob?.cancel()
        microFadeJob?.cancel()
        artJob?.cancel()
        lyricJob?.cancel()
        tickerJob?.cancel()
        spectrumJob?.cancel()
    }

    private fun resetStandby() {
        qualityDeadline?.cancel()
        qualityDeadline = null
        qualityPending = null
        qualityReady?.cancel()
        qualityReady = null
        preloadTicket++
        preloadJob?.cancel()
        preloadedSong = null
        standbyDeck.ready = false
        standbyDeck.buffering = false
        standbyDeck.preparedSongId = null
        standbyDeck.preparedOrigin = ""
        standbyDeck.rgInfo = null
        standbyDeck.exo.volume = 1f
        standbyDeck.exo.stop()
        standbyDeck.exo.clearMediaItems()
    }

    private fun cancelCrossfade() {
        if (isCrossfading) {
            crossfadeJob?.cancel()
            isCrossfading = false
            activeDeck.exo.volume = 1f
            standbyDeck.exo.volume = 1f
            standbyDeck.exo.pause()
        }
    }

    private fun restore() {
        if (current != null || !CoreBridge.isReady(lib)) return
        val savedId = CoreBridge.currentSavedId(lib)
        val s = if (savedId.isNotEmpty()) CoreBridge.findSong(lib, savedId) else null
        if (s == null) return
        current = s
        order.clear()
        order.addAll(CoreBridge.readQueue(lib, "orderedIds"))
        queue.clear()
        queue.addAll(CoreBridge.readQueue(lib, "queueIds"))
        val valid = order.any { it.id == s.id } &&
            queue.any { it.id == s.id } &&
            order.size == queue.size &&
            order.map { it.id }.toSet() == queue.map { it.id }.toSet()
        if (!valid) setQueue(CoreBridge.localQueue(lib, s), s)
        pendingPosMs = CoreBridge.savedPosition(lib)
        if (s.durationMs > 0 && pendingPosMs >= s.durationMs) pendingPosMs = 0
        loadArtwork()
        loadLyrics()
        publishState()
    }

    fun rebindLibrary() {
        if (current == null) {
            restore()
            return
        }
        val cur = current ?: return
        order.replaceAll { CoreBridge.findSong(lib, it.id) ?: it }
        queue.replaceAll { CoreBridge.findSong(lib, it.id) ?: it }
        val updated = CoreBridge.findSong(lib, cur.id)
        if (updated != null && updated != cur) {
            current = updated
            if (updated.lyricUri != cur.lyricUri || updated.cueStartMs != cur.cueStartMs ||
                updated.durationMs != cur.durationMs || updated.uri != cur.uri) loadLyrics()
            if (updated.hasArt != cur.hasArt || updated.raw !== cur.raw) loadArtwork()
            if (updated.title != cur.title || updated.artist != cur.artist || updated.album != cur.album)
                updateMediaMetadata()
        }
        publishState()
    }

    private fun setQueue(songs: List<SongItem>, anchor: SongItem) {
        val unique = LinkedHashMap<String, SongItem>()
        for (s in songs) unique.putIfAbsent(s.id, s)
        unique.putIfAbsent(anchor.id, anchor)
        CoreBridge.retain(lib, unique.values)
        order.clear()
        order.addAll(unique.values)
        queue.clear()
        queue.addAll(order)
        if (shuffle && fmOwner == null) {
            queue.removeAll { it.id == anchor.id }
            Collections.shuffle(queue, Random())
            queue.add(0, anchor)
        }
        CoreBridge.saveQueue(lib, order.map { it.id }, queue.map { it.id })
    }

    private fun nextSongInQueue(): SongItem? {
        val cur = current ?: return null
        if (queue.isEmpty() || activeRepeat == REPEAT_ONE) return null
        val idx = queue.indexOfFirst { it.id == cur.id }
        if (idx < 0) return queue.firstOrNull()
        return if (idx + 1 < queue.size) {
            queue[idx + 1]
        } else if (fmOwner == null && repeatMode == REPEAT_ALL && queue.size > 1) {
            queue[0]
        } else {
            null
        }
    }

    fun leaveFm() {
        if (fmOwner == null) return
        fmOwner = null
        fmRepeat = REPEAT_OFF
        fmJob?.cancel()
        fmJob = null
        advanceFm = false
        fmSkipped = 0
        cancelCrossfade()
        resetStandby()
        publishState()
    }

    // A guest response can contain just one song. Keep two upcoming tracks
    // ready without ever wrapping back to the first song at the live edge.
    private fun fillFm(advance: Boolean = false) {
        val owner = fmOwner ?: return
        if (advance) {
            advanceFm = true
            wantPlay = true
            failure = ""
            publishState()
        }
        if (fmJob?.isActive == true) return
        fmJob = scope.launch {
            var attempts = 0
            var message = "没有新的 FM 曲目，请稍后再试"
            while (isActive && owner == fmOwner && attempts++ < 4) {
                val index = queue.indexOfFirst { it.id == current?.id }
                if (index < 0 || queue.size - index > 2) break
                val result = try {
                    CoreBridge.neteasePersonalFm(lib, owner)
                } catch (e: Exception) {
                    if (!isActive) return@launch
                    message = CoreBridge.netError(e)
                    break
                }
                if (!isActive || owner != fmOwner) return@launch
                val added = result.items.filter { song -> queue.none { it.id == song.id } }.take(8)
                if (added.isEmpty()) continue
                CoreBridge.retain(lib, added)
                queue.addAll(added)
                order.addAll(added)
                while (queue.size > 32 && queue.first().id != current?.id) {
                    val old = queue.removeAt(0)
                    order.removeAll { it.id == old.id }
                }
                CoreBridge.saveQueue(lib, order.map { it.id }, queue.map { it.id })
                if (advanceFm) {
                    advanceFm = false
                    step(1)
                } else {
                    if (activeDeck.ready) maybeSchedulePreload()
                    publishState()
                }
            }
            if (advanceFm && isActive && fmOwner == owner) {
                advanceFm = false
                pauseCurrent()
                failure = message
                Toast.makeText(this@SPlayerMediaService, message, Toast.LENGTH_SHORT).show()
                publishState()
            }
        }
    }

    fun trashFmCurrent(): Boolean {
        val owner = fmOwner ?: return false
        val cur = current ?: return false
        val playedSec = (positionMs() / 1000).coerceAtLeast(1)
        if (owner.isNotEmpty()) {
            CoreBridge.neteaseFmTrashAsync(lib, owner, cur, playedSec)
        }
        val idx = queue.indexOfFirst { it.id == cur.id }
        order.removeAll { it.id == cur.id }
        queue.removeAll { it.id == cur.id }
        CoreBridge.saveQueue(lib, order.map { it.id }, queue.map { it.id })
        cancelCrossfade()
        resetStandby()
        if (queue.isEmpty()) {
            fillFm(advance = true)
            return owner.isNotEmpty()
        }
        val next = queue.getOrNull(idx.coerceIn(0, queue.lastIndex)) ?: queue.first()
        load(next, 0)
        fillFm()
        return owner.isNotEmpty()
    }

    fun open(song: SongItem, songs: List<SongItem>, startMs: Int, fmOwner: String? = null, smartLabel: String = "") {
        leaveFm()
        this.fmOwner = fmOwner
        this.smartLabel = smartLabel
        setQueue(songs, song)
        load(song, startMs)
    }

    fun playInPlace(song: SongItem, startMs: Int = 0) {
        val cur = current
        if (cur == null || queue.isEmpty()) {
            open(song, listOf(song), startMs)
            return
        }
        if (queue.none { it.id == song.id }) {
            CoreBridge.retain(lib, listOf(song))
            for (list in listOf(order, queue)) {
                val idx = list.indexOfFirst { it.id == cur.id }
                list.add(if (idx < 0) list.size else idx + 1, song)
            }
            CoreBridge.saveQueue(lib, order.map { it.id }, queue.map { it.id })
        }
        resetStandby()
        load(song, startMs)
    }

    fun selectQueued(song: SongItem) {
        queue.firstOrNull { it.id == song.id }?.let { load(it, 0) }
    }

    fun enqueueNext(song: SongItem) {
        val cur = current
        if (cur == null) {
            open(song, listOf(song), 0)
            return
        }
        if (cur.id == song.id) return
        CoreBridge.retain(lib, listOf(song))
        for (list in listOf(order, queue)) {
            list.removeAll { it.id == song.id }
            val idx = list.indexOfFirst { it.id == cur.id }
            list.add(if (idx < 0) list.size else idx + 1, song)
        }
        CoreBridge.saveQueue(lib, order.map { it.id }, queue.map { it.id })
        resetStandby()
        maybeSchedulePreload()
        publishState()
    }

    fun enqueueAll(songs: List<SongItem>): Int {
        if (songs.isEmpty()) return 0
        val cur = current
        if (cur == null) {
            open(songs.first(), songs, 0)
            return songs.size
        }
        val existing = queue.mapTo(hashSetOf()) { it.id }
        val fresh = songs.filter { it.id != cur.id && existing.add(it.id) }
        if (fresh.isEmpty()) return 0
        CoreBridge.retain(lib, fresh)
        queue.addAll(fresh)
        val orderIds = order.mapTo(hashSetOf()) { it.id }
        order.addAll(fresh.filter { orderIds.add(it.id) })
        CoreBridge.saveQueue(lib, order.map { it.id }, queue.map { it.id })
        resetStandby()
        maybeSchedulePreload()
        publishState()
        return fresh.size
    }

    fun reorder(was: List<String>, next: List<String>): Boolean {
        if (queue.map { it.id } != was || next.size != was.size || next.toSet() != was.toSet()) return false
        if (next == was) return true
        val tracks = queue.associateBy { it.id }
        cancelCrossfade()
        resetStandby()
        queue.clear()
        queue.addAll(next.map { tracks.getValue(it) })
        // Preserve the original order while shuffled, just like desktop queue.ts.
        if (!shuffle || fmOwner != null) {
            order.clear()
            order.addAll(queue)
        }
        CoreBridge.saveQueue(lib, order.map { it.id }, queue.map { it.id })
        fillFm()
        maybeSchedulePreload()
        publishState()
        return true
    }

    fun removeSong(song: SongItem) {
        order.removeAll { it.id == song.id }
        queue.removeAll { it.id == song.id }
        if (current?.id == song.id) stopAll()
        else {
            CoreBridge.saveQueue(lib, order.map { it.id }, queue.map { it.id })
            if (preloadedSong?.id == song.id) {
                resetStandby()
                maybeSchedulePreload()
            }
            publishState()
        }
    }

    fun toggleShuffle() {
        leaveFm()
        shuffle = !shuffle
        CoreBridge.setBool(lib, "shuffle", shuffle)
        current?.let { setQueue(order.toList(), it) }
        resetStandby()
        maybeSchedulePreload()
        publishState()
    }

    fun cycleRepeat() {
        if (fmOwner != null) {
            fmRepeat = if (fmRepeat == REPEAT_ONE) REPEAT_OFF else REPEAT_ONE
        } else {
            repeatMode = (repeatMode + 1) % 3
            CoreBridge.setInt(lib, "repeatMode", repeatMode)
            CoreBridge.setBool(lib, "repeat", repeatMode == REPEAT_ONE)
        }
        resetStandby()
        maybeSchedulePreload()
        publishState()
    }

    fun step(delta: Int) {
        val cur = current ?: return
        if (queue.isEmpty()) return
        val idx = queue.indexOfFirst { it.id == cur.id }
        if (fmOwner != null && idx >= 0) {
            if (idx + delta >= queue.size) {
                fillFm(advance = true)
                return
            }
            if (idx + delta < 0) {
                seekTo(0)
                return
            }
        }
        val target = queue[if (idx < 0) 0 else Math.floorMod(idx + delta, queue.size)]
        if (delta == 1 && standbyDeck.ready && standbyDeck.preparedSongId == target.id) {
            swapToStandby(target, crossfade = false)
        } else {
            load(target, 0)
        }
    }

    fun reloadCurrent(keepPos: Boolean) {
        val cur = current ?: return
        val pos = if (keepPos) positionMs() else 0
        load(cur, pos)
    }

    private fun load(song: SongItem, startMs: Int) {
        playTicket++
        val ticket = playTicket
        cancelCrossfade()
        microFadeJob?.cancel()
        resolveJob?.cancel()
        resetStandby()
        commitTime()
        sampleStartMs = 0L
        countedCurrent = false
        playedOnCurrentMs = 0L
        scrobbledCurrent = false
        activeDeck.ready = false
        activeDeck.buffering = false
        activeDeck.rgInfo = null
        activeDeck.exo.volume = 1f
        resolving = false
        failure = ""
        origin = ""
        clearLoopInternal()
        cover = null
        coverBytes = null
        current = song
        advanceFm = false
        fillFm()
        pendingPosMs = startMs.coerceAtLeast(0)
        wantPlay = true
        activeDeck.exo.stop()
        activeDeck.exo.clearMediaItems()
        pushDspConfig()
        loadLyrics()
        loadArtwork()

        if (song.isOnline) {
            routes = CoreBridge.routes(lib, song)
            routeIndex = 0
            catalogFailure = ""
            scriptFailure = ""
            if (routes.isEmpty()) {
                failPlayback("请在音源管理启用支持 ${song.source} 的播放脚本")
                return
            }
            resolveNext(song, ticket)
        } else {
            prepareOnDeck(activeDeck, song, null, autoPlay = true)
        }
    }

    private fun resolveNext(song: SongItem, ticket: Int) {
        if (ticket != playTicket || current?.id != song.id) return
        val pluginId = routes[routeIndex++]
        resolving = true
        activeDeck.buffering = true
        origin = if (routes.size > 1) "正在解析 $routeIndex / ${routes.size}" else "正在解析音源"
        publishState()
        resolveJob?.cancel()
        resolveJob = scope.launch {
            try {
                val stream = withContext(Dispatchers.IO) {
                    CoreBridge.resolveStream(lib, song, pluginId)
                }
                if (ticket != playTicket || current?.id != song.id) return@launch
                resolving = false
                origin = stream.title
                prepareOnDeck(activeDeck, song, stream, autoPlay = wantPlay)
            } catch (e: Exception) {
                if (ticket != playTicket || current?.id != song.id) return@launch
                nextOrFail(song, ticket, CoreBridge.netError(e))
            }
        }
    }

    private fun nextOrFail(song: SongItem, ticket: Int, reason: String) {
        if (ticket != playTicket || current?.id != song.id) return
        val catalog = song.pluginId.isEmpty() && song.source in setOf("tx", "kg") && !activeDeck.ready
        if (catalog) {
            val id = routes.getOrNull(routeIndex - 1)
            if (id == "") catalogFailure = reason
            else if (id != null && id != app.splayer.mobile.Downloads.ROUTE) {
                scriptFailure = if (reason.contains("所有音源均失败")) "脚本未返回可播放地址" else reason
            }
        }
        if (song.isOnline && routeIndex < routes.size && !activeDeck.ready) {
            activeDeck.exo.stop()
            resolveNext(song, ticket)
        } else {
            val details = listOf(catalogFailure, scriptFailure).filter { it.isNotBlank() }.distinct()
            failPlayback(if (catalog && details.isNotEmpty()) details.joinToString("\n") else reason)
        }
    }

    private fun buildMediaSource(song: SongItem, stream: StreamInfo?): MediaSource {
        return if (stream == null || stream.url.startsWith("file:")) {
            val item = MediaItem.Builder()
                .setMediaId(song.id)
                .setUri(Uri.parse(stream?.url ?: song.uri))
                .apply {
                    if (song.cueStartMs >= 0) {
                        setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(song.cueStartMs.toLong())
                            .setEndPositionMs(song.cueStartMs.toLong() + song.durationMs).build())
                    }
                }
                .setMediaMetadata(buildMetadata(song))
                .build()
            DefaultMediaSourceFactory(DefaultDataSource.Factory(this)).createMediaSource(item)
        } else {
            val httpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setUserAgent("SPlayerNext/0.3 (Android)")
                .setConnectTimeoutMs(12_000)
                .setReadTimeoutMs(15_000)
            if (stream.headers.isNotEmpty()) httpFactory.setDefaultRequestProperties(stream.headers)
            val item = MediaItem.Builder()
                .setMediaId(song.id)
                .setUri(Uri.parse(stream.url))
                .setMediaMetadata(buildMetadata(song))
                .build()
            val path = Uri.parse(stream.url).path?.lowercase(Locale.ROOT) ?: ""
            if (path.endsWith(".m3u8")) HlsMediaSource.Factory(httpFactory).createMediaSource(item)
            else {
                val factory = if (song.source == "itunes" || song.source.startsWith("server.")) httpFactory
                    else MediaStorage.playback(lib, httpFactory)
                DefaultMediaSourceFactory(factory).createMediaSource(item)
            }
        }
    }

    private fun prepareOnDeck(deck: Deck, song: SongItem, stream: StreamInfo?, autoPlay: Boolean) {
        try {
            deck.ready = false
            deck.buffering = false
            deck.rgInfo = null
            deck.preparedSongId = song.id
            deck.preparedOrigin = stream?.title ?: ""
            deck.exo.volume = if (autoPlay) 1f else 0f
            deck.exo.setMediaSource(buildMediaSource(song, stream))
            deck.exo.playbackParameters = PlaybackParameters(speed, pitch)
            deck.exo.prepare()
            deck.exo.playWhenReady = autoPlay
            if (deck === activeDeck) publishState()
        } catch (_: Exception) {
            if (deck === activeDeck) {
                nextOrFail(song, playTicket, "无法载入此音源")
            } else {
                resetStandby()
            }
        }
    }

    // Use the inactive player to validate a replacement. It must never count as the next track.
    fun changeQuality(code: String) {
        val song = current ?: return
        if (isCrossfading) {
            lib.message("已保存音质，当前正在交叉淡化")
            return
        }
        resetStandby()
        if (!song.isOnline || !activeDeck.ready || activeDeck.exo.playbackState == Player.STATE_ENDED ||
            origin == "离线下载" || resolving || advanceFm) {
            if (song.isOnline) lib.message("已保存音质，下次解析在线音源时使用")
            if (activeDeck.ready) maybeSchedulePreload()
            publishState()
            return
        }
        val candidates = CoreBridge.qualityRoutes(lib, song, code)
        if (candidates.isEmpty()) {
            lib.message("没有可用的脚本支持此音质，保留原播放")
            maybeSchedulePreload()
            publishState()
            return
        }
        val ticket = preloadTicket
        val generation = playTicket
        val target = standbyDeck
        qualityPending = code
        publishState()
        fun valid() = ticket == preloadTicket && generation == playTicket && current?.id == song.id &&
            standbyDeck === target && qualityPending == code
        qualityDeadline = scope.launch {
            delay(25_000)
            if (valid()) cancelQuality("切换超时")
        }
        preloadJob = scope.launch {
            var reason = "切换音质失败"
            for (id in candidates) {
                if (!valid()) return@launch
                try {
                    val stream = withContext(Dispatchers.IO) { CoreBridge.qualityStream(lib, song, id, code) }
                    if (!valid()) return@launch
                    if (id !in CoreBridge.qualityRoutes(lib, song, code)) continue
                    val player = target.exo
                    player.pause()
                    player.stop()
                    player.clearMediaItems()
                    target.rgInfo = null
                    player.volume = 0f
                    player.playbackParameters = PlaybackParameters(speed, pitch)
                    val gate = CompletableDeferred<Boolean>()
                    qualityReady = gate
                    player.setMediaSource(buildMediaSource(song, stream), positionMs().toLong())
                    player.prepare()
                    // Resume outside the listener so a queued error or cancellation wins.
                    val ready = gate.await()
                    kotlinx.coroutines.yield()
                    if (!valid()) return@launch
                    qualityReady = null
                    if (!ready || player.playbackState != Player.STATE_READY) {
                        reason = "新音频无法播放"
                        continue
                    }
                    if (id !in CoreBridge.qualityRoutes(lib, song, code)) {
                        reason = "音源已停用"
                        continue
                    }
                    val position = positionMs().toLong()
                    if ((player.duration > 0 && position >= player.duration) ||
                        (position > 0 && !player.isCurrentMediaItemSeekable)) {
                        reason = "新音频无法续播"
                        continue
                    }
                    if (activeDeck.exo.playbackState == Player.STATE_ENDED || advanceFm || isCrossfading) break
                    if (kotlin.math.abs(position - player.currentPosition) > 80) {
                        val seekGate = CompletableDeferred<Boolean>()
                        qualityReady = seekGate
                        player.seekTo(position)
                        if (player.playbackState == Player.STATE_READY) seekGate.complete(true)
                        val settled = seekGate.await()
                        kotlinx.coroutines.yield()
                        if (!valid()) return@launch
                        qualityReady = null
                        if (!settled || player.playbackState != Player.STATE_READY) {
                            reason = "新音频无法定位"
                            continue
                        }
                    }
                    // The user may have sought or paused while the second player was buffering.
                    val latest = positionMs().toLong()
                    if (activeDeck.exo.playbackState == Player.STATE_ENDED || advanceFm || isCrossfading) break
                    if (id !in CoreBridge.qualityRoutes(lib, song, code) ||
                        kotlin.math.abs(latest - player.currentPosition) > 1000) {
                        reason = "音源或播放位置已变化，请重试"
                        continue
                    }
                    target.preparedOrigin = stream.title
                    target.preparedSongId = song.id
                    target.ready = true
                    target.buffering = player.playbackState == Player.STATE_BUFFERING
                    break
                } catch (e: Exception) {
                    if (!valid() || !isActive) return@launch
                    reason = CoreBridge.netError(e)
                }
            }
            if (!valid()) return@launch
            if (target.ready) finishQualitySwitch() else cancelQuality(reason)
        }
    }

    private fun cancelQuality(reason: String) {
        resetStandby()
        lib.message(reason + "，保留原播放")
        maybeSchedulePreload()
        publishState()
    }

    private fun finishQualitySwitch() {
        // Do not run the next-track path: keep the queue, lyrics, scrobble counters and A/B loop.
        val previous = activeDeck
        val resume = wantPlay && previous.exo.playWhenReady && previous.exo.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
        microFadeJob?.cancel()
        commitTime()
        previous.exo.pause()
        activeDeck = standbyDeck
        standbyDeck = previous
        preloadJob = null
        resetStandby()
        origin = activeDeck.preparedOrigin
        failure = ""
        wantPlay = resume
        session.player = createForwarding(activeDeck.exo)
        activeDeck.exo.playbackParameters = PlaybackParameters(speed, pitch)
        pushDspConfig()
        activeDeck.exo.volume = 1f
        if (resume) activeDeck.exo.play()
        updateMediaMetadata()
        savePosition()
        maybeSchedulePreload()
        publishState()
    }

    private fun maybeSchedulePreload() {
        if (qualityPending != null) return
        if (!preloadEnabled && crossfadeSec == 0 && !gaplessEnabled) return
        val next = nextSongInQueue() ?: return
        if (next.id == current?.id || standbyDeck.preparedSongId == next.id) return
        if (loopEnabled || activeRepeat == REPEAT_ONE) return
        val ticket = ++preloadTicket
        preloadJob?.cancel()
        preloadJob = scope.launch {
            preloadedSong = next
            if (!next.isOnline) {
                prepareOnDeck(standbyDeck, next, null, autoPlay = false)
                return@launch
            }
            val nextRoutes = CoreBridge.routes(lib, next)
            for (pluginId in nextRoutes) {
                try {
                    val stream = withContext(Dispatchers.IO) { CoreBridge.resolveStream(lib, next, pluginId) }
                    if (ticket != preloadTicket || nextSongInQueue()?.id != next.id) return@launch
                    prepareOnDeck(standbyDeck, next, stream, autoPlay = false)
                    publishState()
                    return@launch
                } catch (_: Exception) {}
            }
            if (ticket == preloadTicket) preloadedSong = null
        }
    }

    private fun startCrossfadeTo(next: SongItem) {
        if (isCrossfading || !standbyDeck.ready || standbyDeck.preparedSongId != next.id) return
        isCrossfading = true
        val outDeck = activeDeck
        val inDeck = standbyDeck
        val fadeMs = (crossfadeSec * 1000L).coerceAtLeast(1000L)
        inDeck.exo.seekTo(0L)
        inDeck.exo.playbackParameters = PlaybackParameters(speed, pitch)
        inDeck.exo.volume = 0f
        inDeck.exo.play()
        publishState()

        crossfadeJob?.cancel()
        crossfadeJob = scope.launch {
            val start = SystemClock.elapsedRealtime()
            while (isActive) {
                val elapsed = SystemClock.elapsedRealtime() - start
                val t = (elapsed.toFloat() / fadeMs.toFloat()).coerceIn(0f, 1f)
                // Equal-power cosine/sine crossfade curve
                val outVol = cos(t * (PI / 2.0)).toFloat()
                val inVol = sin(t * (PI / 2.0)).toFloat()
                outDeck.exo.volume = outVol
                inDeck.exo.volume = inVol
                if (t >= 1f) break
                delay(40L)
            }
            isCrossfading = false
            swapToStandby(next, crossfade = true)
        }
    }

    private fun swapToStandby(next: SongItem, crossfade: Boolean) {
        commitTime()
        val oldDeck = activeDeck
        val newDeck = standbyDeck
        oldDeck.exo.pause()
        oldDeck.exo.volume = 1f
        oldDeck.exo.stop()
        oldDeck.exo.clearMediaItems()
        oldDeck.ready = false
        oldDeck.buffering = false
        oldDeck.preparedSongId = null
        oldDeck.preparedOrigin = ""
        oldDeck.rgInfo = null

        activeDeck = newDeck
        standbyDeck = oldDeck
        session.player = createForwarding(activeDeck.exo)

        current = next
        advanceFm = false
        fmSkipped = 0
        fillFm()
        origin = activeDeck.preparedOrigin
        failure = ""
        resolving = false
        countedCurrent = false
        playedOnCurrentMs = 0L
        scrobbledCurrent = false
        pendingPosMs = 0
        clearLoopInternal()
        preloadedSong = null
        activeDeck.exo.volume = 1f
        activeDeck.exo.playbackParameters = PlaybackParameters(speed, pitch)
        wantPlay = true
        if (!crossfade) activeDeck.exo.seekTo(0L)
        activeDeck.exo.play()
        markPlayedOnce()
        CoreBridge.setLastPlayed(lib, next.id, System.currentTimeMillis())
        sampleStartMs = SystemClock.elapsedRealtime()
        pushDspConfig()
        loadArtwork()
        loadLyrics()
        updateMediaMetadata()
        startTicker()
        startSpectrumLoop()
        maybeSchedulePreload()
        publishState()
    }

    private fun failPlayback(reason: String) {
        if (fmOwner != null && current?.isOnline == true && wantPlay && routes.isNotEmpty() && !activeDeck.ready && fmSkipped < 2) {
            fmSkipped++
            resolving = false
            activeDeck.buffering = false
            origin = "此曲暂不可播，正在换歌"
            step(1)
            return
        }
        resolving = false
        activeDeck.buffering = false
        activeDeck.ready = false
        wantPlay = false
        origin = ""
        failure = reason
        activeDeck.exo.stop()
        Toast.makeText(this, reason, Toast.LENGTH_SHORT).show()
        publishState()
    }

    private fun markPlayedOnce() {
        val cur = current ?: return
        if (!countedCurrent) {
            CoreBridge.addPlayCount(lib, cur.id)
            CoreBridge.reportScrobbleAsync(lib, cur, submission = false)
            countedCurrent = true
        }
    }

    fun commitTime() {
        val now = SystemClock.elapsedRealtime()
        if (sampleStartMs != 0L && current != null && activeDeck.exo.isPlaying) {
            val delta = (now - sampleStartMs).coerceAtLeast(0L)
            uncommittedMs += delta
            playedOnCurrentMs += delta
        }
        sampleStartMs = now
        val cur = current
        if (cur != null && !scrobbledCurrent) {
            val dur = durationMs().toLong()
            val threshold = if (dur > 0L) minOf(30_000L, dur / 2L).coerceAtLeast(5_000L) else 30_000L
            if (playedOnCurrentMs >= threshold) {
                scrobbledCurrent = true
                CoreBridge.reportScrobbleAsync(lib, cur, submission = true)
            }
        }
        if (cur != null && uncommittedMs > 0L) {
            CoreBridge.addListenedMs(lib, cur.id, uncommittedMs)
            uncommittedMs = 0L
        }
    }

    private fun savePosition() {
        val cur = current ?: return
        CoreBridge.saveCurrentPosition(lib, cur.id, positionMs())
    }

    fun playCurrent() {
        val cur = current ?: return
        if (fmOwner != null && activeDeck.exo.playbackState == Player.STATE_ENDED) {
            step(1)
            return
        }
        if (wantPlay && activeDeck.exo.isPlaying) return
        if (!activeDeck.ready && !resolving && activeDeck.exo.playbackState == Player.STATE_IDLE) {
            load(cur, pendingPosMs)
            return
        }
        wantPlay = true
        microFadeJob?.cancel()
        if (fadeEnabled) {
            activeDeck.exo.volume = 0f
            activeDeck.exo.play()
            microFadeJob = scope.launch {
                val start = SystemClock.elapsedRealtime()
                val dur = 200f
                while (isActive) {
                    val t = ((SystemClock.elapsedRealtime() - start) / dur).coerceIn(0f, 1f)
                    activeDeck.exo.volume = t
                    if (t >= 1f) break
                    delay(20L)
                }
            }
        } else {
            activeDeck.exo.volume = 1f
            activeDeck.exo.play()
        }
        startTicker()
        startSpectrumLoop()
        publishState()
    }

    fun pauseCurrent() {
        advanceFm = false
        cancelCrossfade()
        microFadeJob?.cancel()
        commitTime()
        sampleStartMs = 0L
        if (resolving || (!activeDeck.ready && current?.isOnline == true)) {
            playTicket++
            resolveJob?.cancel()
            resolving = false
            activeDeck.buffering = false
            origin = ""
        }
        wantPlay = false
        if (fadeEnabled && activeDeck.exo.isPlaying) {
            val outExo = activeDeck.exo
            microFadeJob = scope.launch {
                val start = SystemClock.elapsedRealtime()
                val dur = 180f
                while (isActive) {
                    val t = ((SystemClock.elapsedRealtime() - start) / dur).coerceIn(0f, 1f)
                    outExo.volume = 1f - t
                    if (t >= 1f) break
                    delay(20L)
                }
                if (!wantPlay) outExo.pause()
                outExo.volume = 1f
                savePosition()
                publishState()
            }
        } else {
            activeDeck.exo.pause()
            activeDeck.exo.volume = 1f
        }
        savePosition()
        startSpectrumDecay()
        publishState()
    }

    fun toggle() {
        if (wantPlay) pauseCurrent() else playCurrent()
    }

    fun stopAll() {
        leaveFm()
        playTicket++
        cancelCrossfade()
        microFadeJob?.cancel()
        resolveJob?.cancel()
        resetStandby()
        wantPlay = false
        activeDeck.exo.stop()
        activeDeck.exo.clearMediaItems()
        current = null
        queue.clear()
        order.clear()
        pendingPosMs = 0
        sleepEndElapsedMs = 0L
        sleepAfterCurrent = false
        clearLoopInternal()
        cover = null
        coverBytes = null
        lyrics = null
        failure = ""
        origin = ""
        activeDeck.ready = false
        activeDeck.rgInfo = null
        CoreBridge.clearSavedPlayback(lib)
        startSpectrumDecay()
        publishState()
    }

    fun seekTo(ms: Int) {
        cancelCrossfade()
        val d = durationMs()
        val target = if (d > 0) ms.coerceIn(0, (d - 1).coerceAtLeast(0)) else ms.coerceAtLeast(0)
        pendingPosMs = target
        val st = activeDeck.exo.playbackState
        if (activeDeck.ready || st == Player.STATE_READY || st == Player.STATE_BUFFERING) {
            activeDeck.exo.seekTo(target.toLong())
        }
        current?.let { CoreBridge.saveCurrentPosition(lib, it.id, target) }
        publishState()
    }

    fun setSpeed(value: Float) {
        speed = value.coerceIn(0.5f, 2f)
        CoreBridge.setFloat(lib, "speed", speed)
        activeDeck.exo.playbackParameters = PlaybackParameters(speed, pitch)
        publishState()
    }

    fun setPitch(value: Float) {
        pitch = value.coerceIn(0.5f, 2f)
        CoreBridge.setFloat(lib, "pitch", pitch)
        activeDeck.exo.playbackParameters = PlaybackParameters(speed, pitch)
        publishState()
    }

    fun setSleep(minutes: Int) {
        sleepEndElapsedMs = if (minutes <= 0) 0L else SystemClock.elapsedRealtime() + minutes * 60_000L
        if (minutes > 0) sleepAfterCurrent = false
        startTicker()
        publishState()
    }

    fun setSleepAfterCurrent(enabled: Boolean) {
        sleepAfterCurrent = enabled
        if (enabled) {
            sleepEndElapsedMs = 0L
            cancelCrossfade()
        }
        startTicker()
        publishState()
    }

    fun setLoopA() {
        if (!activeDeck.ready) return
        val a = positionMs().coerceAtLeast(0)
        loopA = a
        loopEnabled = loopB > loopA
        if (!loopEnabled) loopB = -1
        cancelCrossfade()
        startTicker()
        publishState()
    }

    fun setLoopB() {
        if (!activeDeck.ready || loopA < 0) return
        val b = positionMs()
        if (b - loopA < 500) return
        loopB = b
        loopEnabled = true
        seekTo(loopA)
        playCurrent()
        startTicker()
        publishState()
    }

    fun clearLoop() {
        clearLoopInternal()
        publishState()
    }

    private fun clearLoopInternal() {
        loopA = -1
        loopB = -1
        loopEnabled = false
    }

    // Audio engine settings setters
    fun setAllowConcurrentPlayback(enabled: Boolean) {
        if (allowConcurrentPlayback == enabled) return
        allowConcurrentPlayback = enabled
        CoreBridge.setBool(lib, "audio.allowConcurrentPlayback", enabled)
        // Update both decks in place so a preload or quality swap keeps the same policy.
        deckA.exo.setAudioAttributes(musicAttributes, !enabled)
        deckB.exo.setAudioAttributes(musicAttributes, !enabled)
        publishState()
    }

    fun setGapless(enabled: Boolean) {
        gaplessEnabled = enabled
        CoreBridge.setBool(lib, "audio.gapless", enabled)
        if (enabled) maybeSchedulePreload()
        publishState()
    }

    fun setPreload(enabled: Boolean) {
        preloadEnabled = enabled
        CoreBridge.setBool(lib, "audio.preload", enabled)
        if (enabled) maybeSchedulePreload() else if (crossfadeSec == 0 && !gaplessEnabled) resetStandby()
        publishState()
    }

    fun setCrossfadeSec(sec: Int) {
        crossfadeSec = sec.coerceIn(0, 12)
        CoreBridge.setInt(lib, "audio.crossfadeSec", crossfadeSec)
        if (crossfadeSec > 0) maybeSchedulePreload() else cancelCrossfade()
        publishState()
    }

    fun setFadeEnabled(enabled: Boolean) {
        fadeEnabled = enabled
        CoreBridge.setBool(lib, "audio.fadeEnabled", enabled)
        publishState()
    }

    fun setNormalizationMode(mode: Int) {
        normalizationMode = mode.coerceIn(0, 2)
        CoreBridge.setInt(lib, "audio.normMode", normalizationMode)
        pushDspConfig()
        publishState()
    }

    fun setSpectrumEnabled(enabled: Boolean) {
        spectrumEnabled = enabled
        CoreBridge.setBool(lib, "audio.spectrum", enabled)
        pushDspConfig()
        if (enabled && activeDeck.exo.isPlaying) startSpectrumLoop() else startSpectrumDecay()
        publishState()
    }

    fun setEqEnabled(enabled: Boolean) {
        eqEnabled = enabled
        CoreBridge.setBool(lib, "dsp.eq.enabled", enabled)
        pushDspConfig()
        publishState()
    }

    fun selectEqPreset(presetId: String) {
        val preset = EqPresets.byId(presetId) ?: return
        eqPresetId = preset.id
        eqPreampDb = preset.preampDb
        preset.bandsDb.copyInto(eqBandsDb)
        persistEq()
        pushDspConfig()
        publishState()
    }

    fun setEqPreamp(db: Float) {
        eqPreampDb = db.coerceIn(-12f, 12f)
        eqPresetId = "custom"
        persistEq()
        pushDspConfig()
        publishState()
    }

    fun setEqBand(index: Int, db: Float) {
        if (index !in eqBandsDb.indices) return
        eqBandsDb[index] = db.coerceIn(-12f, 12f)
        eqPresetId = "custom"
        persistEq()
        pushDspConfig()
        publishState()
    }

    fun resetEq() {
        selectEqPreset("flat")
    }

    private fun persistEq() {
        CoreBridge.setString(lib, "dsp.eq.preset", eqPresetId)
        CoreBridge.setFloat(lib, "dsp.eq.preamp", eqPreampDb)
        for (i in eqBandsDb.indices) CoreBridge.setFloat(lib, "dsp.eq.band.$i", eqBandsDb[i])
    }

    // Main-thread reads only when the lyrics screen is visible. Includes rate, buffering and seeks.
    fun lyricPosition(id: String): Int? = if (current?.id == id) positionMs() else null

    fun loadLyrics() {
        val s = current
        val ticket = ++lyricTicket
        lyricJob?.cancel()
        lyrics = null
        readingLyrics = s != null
        publishState()
        if (s == null) return
        lyricJob = scope.launch {
            val loaded = CoreBridge.loadLyrics(lib, s)
            if (ticket != lyricTicket || current?.id != s.id) return@launch
            readingLyrics = false
            lyrics = loaded
            lyricVersion++
            publishState()
        }
    }

    fun loadArtwork() {
        val s = current
        artJob?.cancel()
        cover = null
        coverBytes = null
        if (s == null) return
        artJob = scope.launch {
            val loaded = if (s.hasArt) CoreBridge.loadArtwork(lib, s, large = true, fetchOnline = true) else null
            if (current?.id != s.id) return@launch
            cover = loaded
            coverBytes = loaded?.let {
                withContext(Dispatchers.IO) { CoreBridge.bitmapToJpegBytes(it) }
            }
            updateMediaMetadata()
            publishState()
        }
    }

    private fun buildMetadata(song: SongItem): MediaMetadata {
        val b = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
        coverBytes?.let { b.setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
        return b.build()
    }

    private fun updateMediaMetadata() {
        val song = current ?: return
        val idx = activeDeck.exo.currentMediaItemIndex
        if (idx >= 0 && idx < activeDeck.exo.mediaItemCount) {
            val old = activeDeck.exo.getMediaItemAt(idx)
            val updated = old.buildUpon().setMediaMetadata(buildMetadata(song)).build()
            activeDeck.exo.replaceMediaItem(idx, updated)
        }
    }

    private fun positionMs(): Int {
        val st = activeDeck.exo.playbackState
        return if (activeDeck.ready || st == Player.STATE_READY || st == Player.STATE_BUFFERING) {
            activeDeck.exo.currentPosition.coerceAtLeast(0L).toInt()
        } else pendingPosMs
    }

    private fun durationMs(): Int {
        val d = activeDeck.exo.duration
        return if (d > 0 && d != C.TIME_UNSET) d.toInt() else current?.durationMs ?: 0
    }

    private fun startSpectrumLoop() {
        if (!spectrumEnabled) return
        spectrumJob?.cancel()
        spectrumJob = scope.launch {
            while (isActive && wantPlay && activeDeck.exo.isPlaying && spectrumEnabled) {
                if (PlaybackHub.uiVisible) {
                    activeDeck.processor.pipeline.spectrum.copyBars(spectrumScratch)
                    val out = FloatArray(32)
                    for (i in 0 until 32) {
                        val prev = spectrumSmoothed[i]
                        val cur = spectrumScratch[i]
                        spectrumSmoothed[i] = if (cur > prev) prev + (cur - prev) * 0.65f else prev + (cur - prev) * 0.25f
                        out[i] = spectrumSmoothed[i]
                    }
                    PlaybackHub.publishSpectrum(out)
                }
                delay(42L)
            }
        }
    }

    private fun startSpectrumDecay() {
        spectrumJob?.cancel()
        spectrumJob = scope.launch {
            while (isActive) {
                var any = false
                val out = FloatArray(32)
                for (i in 0 until 32) {
                    val v = spectrumSmoothed[i] * 0.78f
                    spectrumSmoothed[i] = if (v < 0.01f) 0f else v
                    if (spectrumSmoothed[i] > 0f) any = true
                    out[i] = spectrumSmoothed[i]
                }
                PlaybackHub.publishSpectrum(out)
                if (!any) break
                delay(42L)
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && (wantPlay || sleepEndElapsedMs > 0L)) {
                val now = SystemClock.elapsedRealtime()
                if (sleepEndElapsedMs > 0L && now >= sleepEndElapsedMs) {
                    sleepEndElapsedMs = 0L
        sleepAfterCurrent = false
                    pauseCurrent()
                }
                if (wantPlay && activeDeck.ready && activeDeck.exo.isPlaying) {
                    val pos = positionMs()
                    val dur = durationMs()
                    if (loopEnabled && pos >= loopB && now - lastLoopMs > 150L) {
                        lastLoopMs = now
                        activeDeck.exo.seekTo(loopA.toLong())
                    }
                    // Trigger equal-power crossfade when remaining <= crossfadeSec
                    if (!isCrossfading && !sleepAfterCurrent && crossfadeSec >= 2 && !loopEnabled && activeRepeat != REPEAT_ONE && dur > crossfadeSec * 1500) {
                        val remaining = dur - pos
                        if (remaining in 400..(crossfadeSec * 1000)) {
                            val next = nextSongInQueue()
                            if (next != null && standbyDeck.ready && standbyDeck.preparedSongId == next.id) {
                                startCrossfadeTo(next)
                            }
                        }
                    }
                    if (now - lastSaveMs > 4000L) {
                        lastSaveMs = now
                        commitTime()
                        savePosition()
                    }
                    publishState()
                    delay(if (loopEnabled) 45L else 380L)
                } else if (sleepEndElapsedMs > 0L) {
                    delay((sleepEndElapsedMs - now).coerceIn(250L, 5000L))
                } else {
                    break
                }
            }
        }
    }

    private fun currentOutputDeviceName(): String = runCatching {
        val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val devices = am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
        val preferred = devices.firstOrNull {
            it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == android.media.AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
        } ?: devices.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val kind = when (preferred?.type) {
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            android.media.AudioDeviceInfo.TYPE_BLE_HEADSET -> "蓝牙音频"
            android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
            android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "USB 音频"
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "有线耳机"
            android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "扬声器"
            else -> "默认输出"
        }
        val product = preferred?.productName?.toString()?.trim().orEmpty()
        if (product.isNotEmpty() && !product.equals(kind, ignoreCase = true)) "$kind · $product" else kind
    }.getOrDefault("默认输出")

    private fun publishState() {
        val fmt = activeDeck.exo.audioFormat
        val codec = (fmt?.sampleMimeType ?: fmt?.codecs ?: "").substringAfterLast('/').uppercase(Locale.ROOT)
        PlaybackHub.publish(
            PlaybackSnapshot(
                current = current,
                queue = queue.toList(),
                order = order.toList(),
                isPlaying = wantPlay && (advanceFm || activeDeck.exo.isPlaying || activeDeck.buffering || resolving || isCrossfading),
                isBuffering = activeDeck.buffering,
                isReady = activeDeck.ready,
                isResolving = resolving || advanceFm,
                positionMs = positionMs(),
                durationMs = durationMs(),
                shuffle = shuffle && fmOwner == null,
                repeatMode = activeRepeat,
                speed = speed,
                pitch = pitch,
                loopA = loopA,
                loopB = loopB,
                loopEnabled = loopEnabled,
                sleepEndElapsedMs = sleepEndElapsedMs,
                sleepAfterCurrent = sleepAfterCurrent,
                origin = if (advanceFm) "正在获取下一首…" else qualityPending?.let { "正在切换到 " + CoreBridge.qualityName(it) + "…" } ?: origin,
                fmLabel = when (fmOwner) {
                    null -> ""
                    "" -> "私人 FM · 访客试听"
                    else -> "私人 FM"
                },
                smartLabel = if (fmOwner == null) smartLabel else "",
                failure = failure,
                cover = cover,
                lyrics = lyrics,
                readingLyrics = readingLyrics,
                lyricVersion = lyricVersion,
                allowConcurrentPlayback = allowConcurrentPlayback,
                gaplessEnabled = gaplessEnabled,
                preloadEnabled = preloadEnabled,
                crossfadeSec = crossfadeSec,
                fadeEnabled = fadeEnabled,
                normalizationMode = normalizationMode,
                spectrumEnabled = spectrumEnabled,
                eqEnabled = eqEnabled,
                eqPresetId = eqPresetId,
                eqPreampDb = eqPreampDb,
                eqBandsDb = eqBandsDb.toList(),
                replayGainTagDb = activeDeck.rgInfo?.gainDb,
                preloadedTitle = if (standbyDeck.ready) preloadedSong?.title ?: "" else "",
                isCrossfading = isCrossfading,
                audioCodec = codec,
                sampleRateHz = fmt?.sampleRate?.takeIf { it > 0 } ?: 0,
                bitRateBps = fmt?.bitrate?.takeIf { it > 0 } ?: 0,
                channelCount = fmt?.channelCount?.takeIf { it > 0 } ?: 0,
                pcmEncoding = fmt?.pcmEncoding?.takeIf { it > 0 } ?: 0,
                outputDeviceName = currentOutputDeviceName(),
            ),
        )
        refreshExternalUi()
    }
}
