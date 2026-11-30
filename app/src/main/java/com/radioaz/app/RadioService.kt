package com.radioaz.app

import android.media.audiofx.Equalizer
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
    private val reconnectHandler = Handler(Looper.getMainLooper())

    companion object {
        var currentEqualizer: Equalizer? = null
        var currentAudioSessionId: Int = 0
        var currentBitrateKbps: Int = 0
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val handleAudioFocus = prefs.navFocusMode != 2 // 2 = Ignore

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, handleAudioFocus)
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

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                initEqualizer(audioSessionId)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                prefs.lastStationIndex = player.currentMediaItemIndex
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
                // Auto-reconnect after 3 seconds on network drop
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
            // Some head units restrict software Equalizer
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        reconnectHandler.removeCallbacksAndMessages(null)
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
