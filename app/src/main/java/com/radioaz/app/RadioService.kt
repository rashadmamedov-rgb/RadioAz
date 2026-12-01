package com.radioaz.app

import android.content.Context
import android.media.AudioAttributes as SysAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.util.concurrent.CopyOnWriteArrayList

class RadioService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var prefs: Prefs
    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var resumeOnFocusGain = false
    private var isDucked = false
    private val reconnectHandler = Handler(Looper.getMainLooper())
    private var loudnessEnhancer: LoudnessEnhancer? = null

    companion object {
        var instance: RadioService? = null
        var currentEqualizer: Equalizer? = null
        var currentAudioSessionId: Int = 0
        var currentBitrateKbps: Int = 0
        var currentStationName: String = "106.3 FM"
        var currentStationIndex: Int = 0
        var isPlayingNow: Boolean = false
        var currentStations: List<Station> = emptyList()

        private val stateListeners = CopyOnWriteArrayList<() -> Unit>()

        fun addStateListener(l: () -> Unit) {
            stateListeners.addIfAbsent(l)
        }

        fun removeStateListener(l: () -> Unit) {
            stateListeners.remove(l)
        }

        private fun notifyListeners() {
            Handler(Looper.getMainLooper()).post {
                stateListeners.forEach { it.invoke() }
            }
        }

        fun reloadPlaylist(context: Context) {
            instance?.loadStationsIntoPlayer(keepCurrent = true)
        }

        fun refreshAudioLeveling() {
            instance?.applyCurrentStationVolume()
        }

        fun playPause() {
            val svc = instance ?: return
            if (svc.player.isPlaying) {
                svc.player.pause()
            } else {
                svc.player.prepare()
                svc.player.play()
            }
        }

        fun nextStation() {
            instance?.player?.seekToNextMediaItem()
        }

        fun prevStation() {
            instance?.player?.seekToPreviousMediaItem()
        }

        fun selectStation(index: Int) {
            val svc = instance ?: return
            if (index in currentStations.indices) {
                svc.player.seekTo(index, C.TIME_UNSET)
                svc.player.prepare()
                svc.player.play()
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (player.isPlaying) {
                    resumeOnFocusGain = true
                    player.pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                when (prefs.navFocusMode) {
                    1 -> {
                        if (player.isPlaying) {
                            resumeOnFocusGain = true
                            player.pause()
                        }
                    }
                    2 -> {}
                    else -> {
                        isDucked = true
                        applyCurrentStationVolume()
                    }
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                isDucked = false
                applyCurrentStationVolume()
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    player.play()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                isDucked = false
                resumeOnFocusGain = false
                player.pause()
            }
        }
    }

    private fun isOnMobileData(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } catch (_: Exception) {
            false
        }
    }

    private fun requestAudioFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    SysAudioAttributes.Builder()
                        .setUsage(SysAudioAttributes.USAGE_MEDIA)
                        .setContentType(SysAudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusListener)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .build()

        loadStationsIntoPlayer(keepCurrent = false)

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                initAudioEffects(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPlayingNow = isPlaying
                if (isPlaying) {
                    requestAudioFocus()
                    prefs.wasPlayingLast = true
                    applyCurrentStationVolume()
                } else if (!resumeOnFocusGain) {
                    prefs.wasPlayingLast = false
                }
                notifyListeners()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = player.currentMediaItemIndex
                currentStationIndex = idx
                prefs.lastStationIndex = idx
                if (idx in currentStations.indices) {
                    currentStationName = currentStations[idx].name
                    currentBitrateKbps = currentStations[idx].audioKbps
                    applyCurrentStationVolume()
                }
                notifyListeners()
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                for (group in tracks.groups) {
                    if (group.isSelected && group.length > 0) {
                        val br = group.getTrackFormat(0).bitrate
                        if (br > 0) {
                            currentBitrateKbps = br / 1000
                        }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                reconnectHandler.removeCallbacksAndMessages(null)
                reconnectHandler.postDelayed({
                    if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                        player.prepare()
                        player.play()
                    }
                }, 3000)
            }
        })

        initAudioEffects(player.audioSessionId)
        mediaSession = MediaSession.Builder(this, player).build()
    }

    fun applyCurrentStationVolume() {
        val st = currentStations.getOrNull(currentStationIndex)
        val pct = st?.volumePercent ?: 100
        val duckMult = if (isDucked) 0.2f else 1.0f

        val baseVol = if (pct <= 100) (pct / 100f) else 1.0f
        player.volume = (baseVol * duckMult).coerceIn(0f, 1f)

        val extraGainMb = if (pct > 100) (pct - 100) * 14 else 0
        val levelingGainMb = if (prefs.autoVolumeLeveling) prefs.autoVolumeLevelPercent * 6 else 0
        val totalGainMb = extraGainMb + levelingGainMb

        try {
            loudnessEnhancer?.let { le ->
                le.enabled = totalGainMb > 0
                if (totalGainMb > 0) {
                    le.setTargetGain(totalGainMb)
                }
            }
        } catch (_: Exception) {
        }
    }

    fun loadStationsIntoPlayer(keepCurrent: Boolean) {
        val wasPlaying = if (keepCurrent) player.isPlaying else false
        val currentId = if (keepCurrent) player.currentMediaItem?.mediaId else null

        currentStations = StationRepository.loadStations(this)
        val saveData = prefs.mobileDataMode == 1 && isOnMobileData()

        val mediaItems = currentStations.map { station ->
            val targetUrl = if (saveData && !station.lowUrl.isNullOrBlank()) {
                station.lowUrl
            } else {
                station.streamUrl
            }
            MediaItem.Builder()
                .setMediaId(station.id)
                .setUri(targetUrl)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(station.name)
                        .setArtist(station.subtitle)
                        .setStation(station.name)
                        .build()
                )
                .build()
        }

        player.setMediaItems(mediaItems)
        player.repeatMode = Player.REPEAT_MODE_ALL

        val newIndex = if (currentId != null) {
            currentStations.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
        } else {
            prefs.lastStationIndex.coerceIn(0, mediaItems.lastIndex.coerceAtLeast(0))
        }

        currentStationIndex = newIndex
        if (mediaItems.isNotEmpty()) {
            player.seekTo(newIndex, C.TIME_UNSET)
            currentStationName = currentStations[newIndex].name
            currentBitrateKbps = currentStations[newIndex].audioKbps
            applyCurrentStationVolume()
        }
        if (wasPlaying) {
            player.prepare()
            player.play()
        }
        notifyListeners()
    }

    private fun initAudioEffects(sessionId: Int) {
        if (sessionId == 0) return
        currentAudioSessionId = sessionId
        try {
            currentEqualizer?.release()
            val eq = Equalizer(0, sessionId)
            eq.enabled = true
            val bands = eq.numberOfBands.toInt()
            for (i in 0 until bands) {
                val saved = prefs.getEqBand(i, 0)
                eq.setBandLevel(i.toShort(), saved.toShort())
            }
            currentEqualizer = eq
        } catch (_: Exception) {
        }

        try {
            loudnessEnhancer?.release()
            loudnessEnhancer = LoudnessEnhancer(sessionId)
            applyCurrentStationVolume()
        } catch (_: Exception) {
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        reconnectHandler.removeCallbacksAndMessages(null)
        abandonAudioFocus()
        currentEqualizer?.release()
        currentEqualizer = null
        loudnessEnhancer?.release()
        loudnessEnhancer = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
