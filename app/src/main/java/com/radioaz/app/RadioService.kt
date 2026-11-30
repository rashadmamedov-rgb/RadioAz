package com.radioaz.app

import android.content.Context
import android.media.AudioAttributes as SysAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.Equalizer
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

class RadioService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var prefs: Prefs
    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var resumeOnFocusGain = false
    private val reconnectHandler = Handler(Looper.getMainLooper())

    companion object {
        var currentEqualizer: Equalizer? = null
        var currentAudioSessionId: Int = 0
        var currentBitrateKbps: Int = 0
        var currentStationName: String = "106.3 FM"
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // Входящий/исходящий звонок по Bluetooth: полностью ставим на паузу
                if (player.isPlaying) {
                    resumeOnFocusGain = true
                    player.pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Задний ход (парктроник) или подсказка навигатора
                when (prefs.navFocusMode) {
                    1 -> { // Пауза
                        if (player.isPlaying) {
                            resumeOnFocusGain = true
                            player.pause()
                        }
                    }
                    2 -> { // Игнорировать
                        // Ничего не делаем
                    }
                    else -> { // Приглушать звук (по умолчанию)
                        player.volume = 0.2f
                    }
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                // Звонок завершён или задний ход выключен — возвращаем громкость и эфир
                player.volume = 1.0f
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    player.play()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                // Другой плеер полностью забрал звук
                resumeOnFocusGain = false
                player.pause()
            }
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
        prefs = Prefs(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Управляем AudioFocus вручную через audioFocusListener для точной работы звонков и заднего хода
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val mediaItems = StationRepository.defaultStations.map { station ->
            MediaItem.Builder()
                .setMediaId(station.id)
                .setUri(station.streamUrl)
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

        val startIndex = prefs.lastStationIndex.coerceIn(0, mediaItems.lastIndex)
        player.seekTo(startIndex, C.TIME_UNSET)
        currentStationName = StationRepository.defaultStations[startIndex].name

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                initEqualizer(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    requestAudioFocus()
                    prefs.wasPlayingLast = true
                } else if (!resumeOnFocusGain) {
                    prefs.wasPlayingLast = false
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = player.currentMediaItemIndex
                prefs.lastStationIndex = idx
                if (idx in StationRepository.defaultStations.indices) {
                    currentStationName = StationRepository.defaultStations[idx].name
                }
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

        initEqualizer(player.audioSessionId)
        mediaSession = MediaSession.Builder(this, player).build()
    }

    private fun initEqualizer(sessionId: Int) {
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
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        reconnectHandler.removeCallbacksAndMessages(null)
        abandonAudioFocus()
        currentEqualizer?.release()
        currentEqualizer = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
