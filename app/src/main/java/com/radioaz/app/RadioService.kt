package com.radioaz.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.media.AudioAttributes as SysAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.metadata.icy.IcyHeaders
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.LinkedHashSet
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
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
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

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
    private var lastLiveTrackTitle: String? = null
    private var lastTrafficTickMs: Long = 0L
    private val artworkBytesCache = mutableMapOf<String, ByteArray>()
    private val triedFallbackIndices = mutableSetOf<Int>()
    private var insecureItvOkHttpClient: OkHttpClient? = null
    private var currentStationItemCount: Int = 0

    private val ringBuffer = StreamRingBuffer()
    private lateinit var clipsRepository: ClipsRepository
    private lateinit var retroRecorder: RetroClipRecorder
    private val recorderScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recorderCollectJob: Job? = null
    private var lastMediaItemId: String? = null

    private var sideCaptureCall: Call? = null
    private var sideCaptureJob: Job? = null
    @Volatile
    private var sideCaptureActive: Boolean = false
    @Volatile
    private var lastHlsDiag: String = ""
    @Volatile
    private var lastHlsUrlUsed: String = ""
    @Volatile
    private var lastHlsSegmentsCount: Int = 0
    @Volatile
    private var lastHlsBytesCount: Long = 0L

    private val sideCaptureClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
    private val hlsCaptureClient: OkHttpClient by lazy {
        if (BuildConfig.ALLOW_INSECURE_STREAM_SSL) {
            getOrCreateInsecureItvClient()
        } else {
            sideCaptureClient
        }
    }

    @Volatile
    private var activeMetadata: MediaMetadata = MediaMetadata.EMPTY
    private val sessionPlayerListeners = CopyOnWriteArrayList<Player.Listener>()

    companion object {
        var instance: RadioService? = null
        var currentEqualizer: Equalizer? = null
        var currentAudioSessionId: Int = 0
        var currentBitrateKbps: Int = 0
        var currentStationName: String = "106.3 FM"
        var currentStationIndex: Int = 0
        var isPlayingNow: Boolean = false
        var isBufferingNow: Boolean = false
        var currentStations: List<Station> = emptyList()

        var currentRecorderState: RecorderState = RecorderState.IDLE
        var currentRecorderElapsedMs: Long = 0L
        var currentRecorderMaxMs: Long = 300_000L
        var currentClipsCount: Int = 0
        var currentRecorderError: String? = null

        private const val ITV_HOST = "stream.itv.az"
        private const val ITV_PLAYLIST_URL = "https://stream.itv.az/rtmp:/radio/playlist.m3u8"
        private const val ITV_REFERER = "https://itv.az/"
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13; BYD) AppleWebKit/537.36 RadioAz/3.0.30"

        private val _recorderUiState = MutableStateFlow(RecorderUiState())
        val recorderUiState: StateFlow<RecorderUiState> = _recorderUiState.asStateFlow()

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

        fun toggleRetroRecording() {
            val svc = instance ?: return
            if (svc.sideCaptureActive || svc.retroRecorder.uiState.value.state == RecorderState.RECORDING) {
                svc.finishRecordingSafely(showHlsDiag = true)
            } else {
                val idx = svc.player.currentMediaItemIndex
                val station = currentStations.getOrNull(idx)
                val stationName = station?.name ?: currentStationName
                val item = svc.player.currentMediaItem
                val uriStr = item?.localConfiguration?.uri?.toString().orEmpty()
                val mimeHint = item?.localConfiguration?.mimeType
                val isHls = mimeHint == MimeTypes.APPLICATION_M3U8 ||
                    uriStr.contains(".m3u8", ignoreCase = true) ||
                    svc.isIctimaiStationNameOrUri(stationName, uriStr)

                svc.lastHlsDiag = "init"
                svc.lastHlsUrlUsed = ""
                svc.lastHlsSegmentsCount = 0
                svc.lastHlsBytesCount = 0L
                svc.sideCaptureActive = true

                svc.retroRecorder.startRecording(
                    stationName = stationName,
                    preBuffer = svc.ringBuffer,
                    isHls = isHls,
                    mimeTypeHint = mimeHint
                )
                if (isHls) {
                    val hlsUrl = uriStr.ifBlank {
                        if (svc.isIctimaiStationNameOrUri(stationName, uriStr)) ITV_PLAYLIST_URL
                        else station?.streamUrl.orEmpty()
                    }
                    svc.startSideHlsCapture(hlsUrl)
                } else {
                    val streamUrl = uriStr.ifBlank { station?.streamUrl.orEmpty() }
                    svc.startSideStreamCapture(streamUrl)
                }
            }
        }

        fun stopRetroRecording() {
            val svc = instance ?: return
            svc.finishRecordingSafely(showHlsDiag = true)
        }

        fun listClips(): List<RadioClip> {
            val svc = instance ?: return emptyList()
            return svc.clipsRepository.listClips()
        }

        fun deleteClip(id: Long): Boolean {
            val svc = instance ?: return false
            val removed = svc.clipsRepository.deleteClip(id)
            svc.retroRecorder.refreshClipsCount()
            return removed
        }

        fun pauseRadioForClipPlayback() {
            val svc = instance ?: return
            if (svc.player.isPlaying) {
                svc.player.pause()
            }
        }

        private fun switchToIndex(svc: RadioService, targetIndex: Int) {
            if (svc.player.mediaItemCount == 0) return
            val clamped = targetIndex.coerceIn(0, svc.player.mediaItemCount - 1)
            svc.reconnectHandler.removeCallbacksAndMessages(null)
            svc.triedFallbackIndices.clear()
            svc.finishRecordingSafely(showHlsDiag = false)
            svc.ringBuffer.clear()
            svc.player.stop()
            svc.player.seekTo(clamped, C.TIME_UNSET)
            svc.player.prepare()
            svc.player.play()
        }

        fun playPause() {
            val svc = instance ?: return
            if (svc.player.isPlaying) {
                svc.player.pause()
            } else {
                svc.reconnectHandler.removeCallbacksAndMessages(null)
                svc.triedFallbackIndices.clear()
                if (svc.player.playerError != null) {
                    svc.player.stop()
                    svc.player.seekTo(svc.player.currentMediaItemIndex, C.TIME_UNSET)
                }
                svc.player.prepare()
                svc.player.play()
            }
        }

        fun nextStation() {
            val svc = instance ?: return
            val count = svc.player.mediaItemCount
            if (count <= 0) return
            val nextIdx = (svc.player.currentMediaItemIndex + 1) % count
            switchToIndex(svc, nextIdx)
        }

        fun prevStation() {
            val svc = instance ?: return
            val count = svc.player.mediaItemCount
            if (count <= 0) return
            val prevIdx = (svc.player.currentMediaItemIndex - 1 + count) % count
            switchToIndex(svc, prevIdx)
        }

        fun selectStation(index: Int) {
            val svc = instance ?: return
            if (index in currentStations.indices) {
                switchToIndex(svc, index)
            }
        }
    }

    private fun showDiagToast(message: String) {
        Handler(Looper.getMainLooper()).post {
            try {
                Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
            }
        }
    }

    private fun finishRecordingSafely(showHlsDiag: Boolean) {
        val wasRecording = sideCaptureActive || (::retroRecorder.isInitialized &&
            retroRecorder.uiState.value.state == RecorderState.RECORDING)
        val activeUri = if (::player.isInitialized) {
            player.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()
        } else {
            ""
        }
        val isIctimaiSession = isIctimaiStationNameOrUri(currentStationName, activeUri)
        val diagSnapshot = lastHlsDiag
        val urlSnapshot = lastHlsUrlUsed.ifBlank { activeUri }
        val segsSnapshot = lastHlsSegmentsCount
        val bytesSnapshot = lastHlsBytesCount

        sideCaptureActive = false
        stopSideStreamCapture()
        if (wasRecording && ::retroRecorder.isInitialized) {
            retroRecorder.stopRecording()
        }

        if (showHlsDiag && wasRecording && isIctimaiSession && (diagSnapshot.isNotBlank() || segsSnapshot == 0)) {
            val reason = diagSnapshot.ifBlank { "no segments" }
            val urlTail = urlSnapshot.takeLast(30).ifBlank { "no-uri" }
            val msg = "İctimai: $reason [$urlTail] (seg=$segsSnapshot, bytes=$bytesSnapshot)"
            currentRecorderError = msg
            showDiagToast(msg)
        }
    }

    private fun resolveHlsUrl(baseUrl: String, line: String): String {
        val trimmed = line.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        val baseWithoutQuery = baseUrl.substringBefore('?')
        val query = baseUrl.substringAfter('?', "")
        val baseDir = baseWithoutQuery.substringBeforeLast('/')
        val combined = "$baseDir/${trimmed.trimStart('/')}"
        return if (query.isNotBlank() && !combined.contains("?")) {
            "$combined?$query"
        } else {
            combined
        }
    }

    private suspend fun currentPlayerMediaUri(): String? = withContext(Dispatchers.Main.immediate) {
        if (!::player.isInitialized) return@withContext null
        player.currentMediaItem?.localConfiguration?.uri?.toString()?.takeIf { it.isNotBlank() }
    }

    private fun fetchPlaylistBody(url: String): Pair<Int, String?> {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", ITV_REFERER)
            .header("Accept", "*/*")
            .build()
        val call = hlsCaptureClient.newCall(req)
        sideCaptureCall = call
        return try {
            call.execute().use { resp ->
                resp.code to if (resp.isSuccessful) resp.body?.string() else null
            }
        } finally {
            if (sideCaptureCall === call) {
                sideCaptureCall = null
            }
        }
    }

    private fun startSideHlsCapture(initialPlaylistUrl: String) {
        stopSideStreamCapture()
        if (initialPlaylistUrl.isBlank()) {
            lastHlsDiag = "empty initial URL"
            return
        }

        sideCaptureActive = true
        sideCaptureJob = recorderScope.launch(Dispatchers.IO) {
            var activePlaylistUrl = initialPlaylistUrl
            lastHlsUrlUsed = activePlaylistUrl
            val seenSegments = LinkedHashSet<String>()
            var emptyCycles = 0
            lastHlsDiag = "pl-req"

            while (isActive && sideCaptureActive) {
                var capturedInCycle = 0
                try {
                    val freshUri = currentPlayerMediaUri()
                    if (!freshUri.isNullOrBlank() && freshUri.contains(".m3u8", ignoreCase = true)) {
                        activePlaylistUrl = freshUri
                    }
                    lastHlsUrlUsed = activePlaylistUrl
                    lastHlsDiag = "pl-req"

                    val (code, text) = fetchPlaylistBody(activePlaylistUrl)
                    if (code !in 200..299 || text.isNullOrBlank()) {
                        lastHlsDiag = "pl HTTP $code, SSL=${BuildConfig.ALLOW_INSECURE_STREAM_SSL}"
                        if (emptyCycles < 2) {
                            val candidates = listOfNotNull(
                                freshUri,
                                activePlaylistUrl.replace("rtmp:/", ""),
                                ITV_PLAYLIST_URL,
                                ITV_PLAYLIST_URL.replace("rtmp:/", ""),
                                currentStations.getOrNull(currentStationIndex)?.streamUrl
                            ).distinct()
                            val nextUrl = candidates.firstOrNull { it != activePlaylistUrl }
                            if (nextUrl != null) {
                                activePlaylistUrl = nextUrl
                                lastHlsUrlUsed = activePlaylistUrl
                            }
                        }
                    } else {
                        val entries = text.lineSequence()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() && !it.startsWith("#") }
                            .map { resolveHlsUrl(activePlaylistUrl, it) }
                            .toList()

                        val variantUrl = entries.firstOrNull { it.contains(".m3u8", ignoreCase = true) }
                        val segmentUrls = if (variantUrl != null) {
                            lastHlsDiag = "sub-req"
                            val (subCode, subText) = fetchPlaylistBody(variantUrl)
                            if (subCode !in 200..299 || subText.isNullOrBlank()) {
                                lastHlsDiag = "sub-playlist HTTP $subCode"
                                emptyList()
                            } else {
                                subText.lineSequence()
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                                    .map { resolveHlsUrl(variantUrl, it) }
                                    .toList()
                            }
                        } else {
                            entries
                        }

                        if (segmentUrls.isEmpty()) {
                            val preview = text.lineSequence().firstOrNull { it.isNotBlank() }?.take(35).orEmpty()
                            lastHlsDiag = "0 segs: $preview"
                        }

                        for (segUrl in segmentUrls) {
                            if (!isActive || !sideCaptureActive) break
                            val segKey = segUrl.substringBefore('?')
                            if (!seenSegments.add(segKey)) continue
                            if (seenSegments.size > 256) {
                                val iter = seenSegments.iterator()
                                repeat(128) {
                                    if (iter.hasNext()) {
                                        iter.next()
                                        iter.remove()
                                    }
                                }
                            }
                            lastHlsDiag = "seg-req"
                            val segReq = Request.Builder()
                                .url(segUrl)
                                .header("User-Agent", USER_AGENT)
                                .header("Referer", ITV_REFERER)
                                .header("Accept", "*/*")
                                .build()
                            val segCall = hlsCaptureClient.newCall(segReq)
                            sideCaptureCall = segCall
                            val (segCode, bytes) = try {
                                segCall.execute().use { resp ->
                                    resp.code to if (resp.isSuccessful) resp.body?.bytes() else null
                                }
                            } finally {
                                if (sideCaptureCall === segCall) {
                                    sideCaptureCall = null
                                }
                            }
                            if (bytes != null && bytes.isNotEmpty()) {
                                retroRecorder.onHlsSegment(bytes)
                                lastHlsSegmentsCount++
                                lastHlsBytesCount += bytes.size.toLong()
                                lastHlsDiag = "ok"
                                capturedInCycle++
                            } else {
                                lastHlsDiag = "seg HTTP $segCode, empty"
                            }
                        }
                    }
                } catch (e: Exception) {
                    lastHlsDiag = "${e.javaClass.simpleName}: ${e.message?.take(60).orEmpty()}"
                }

                if (capturedInCycle == 0) {
                    emptyCycles++
                } else {
                    emptyCycles = 0
                }
                delay(2_000L)
            }
        }
    }

    private fun startSideStreamCapture(streamUrl: String) {
        stopSideStreamCapture()
        if (streamUrl.isBlank() || streamUrl.contains(".m3u8", ignoreCase = true)) return

        sideCaptureActive = true
        sideCaptureJob = recorderScope.launch(Dispatchers.IO) {
            val req = Request.Builder()
                .url(streamUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", ITV_REFERER)
                .header("Accept", "*/*")
                .build()
            val call = sideCaptureClient.newCall(req)
            sideCaptureCall = call
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body ?: return@use
                    val buf = ByteArray(16 * 1024)
                    body.byteStream().use { input ->
                        while (isActive && sideCaptureActive) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            retroRecorder.onStreamChunk(buf, 0, read)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                if (sideCaptureCall === call) {
                    sideCaptureCall = null
                }
            }
        }
    }

    private fun stopSideStreamCapture() {
        val job = sideCaptureJob
        val call = sideCaptureCall
        sideCaptureJob = null
        sideCaptureCall = null
        job?.cancel()
        try {
            call?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun isIctimaiStationNameOrUri(name: String, uri: String): Boolean {
        val n = name.lowercase()
        return n.contains("ictimai") ||
            n.contains("içtimai") ||
            n.contains("i̇ctimai") ||
            uri.contains(ITV_HOST, ignoreCase = true)
    }

    private fun isIctimaiStation(station: Station): Boolean {
        val id = station.id.lowercase()
        val name = station.name.lowercase()
        return id.contains("ictimai") ||
            id.contains("itv") ||
            name.contains("ictimai") ||
            name.contains("içtimai") ||
            name.contains("i̇ctimai") ||
            station.streamUrl.contains(ITV_HOST, ignoreCase = true)
    }

    private fun isIctimaiMediaItem(mediaItem: MediaItem): Boolean {
        val uriStr = mediaItem.localConfiguration?.uri?.toString().orEmpty()
        return mediaItem.mediaId.contains("ictimai", ignoreCase = true) ||
            mediaItem.mediaId.contains("itv", ignoreCase = true) ||
            uriStr.contains(ITV_HOST, ignoreCase = true)
    }

    private fun fallbackStreamUrlFor(station: Station): String? {
        if (isIctimaiStation(station)) return ITV_PLAYLIST_URL
        if (!station.lowUrl.isNullOrBlank()) return station.lowUrl
        return null
    }

    private fun buildMediaItem(station: Station, url: String, metadata: MediaMetadata): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId(station.id)
            .setUri(url)
            .setMediaMetadata(metadata)
        if (url.contains(".m3u8", ignoreCase = true)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return builder.build()
    }

    @OptIn(UnstableApi::class)
    private fun getOrCreateInsecureItvClient(): OkHttpClient {
        insecureItvOkHttpClient?.let { return it }

        val trustAllCerts = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        )

        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, trustAllCerts, SecureRandom())
        }

        val hostVerifier = HostnameVerifier { hostname, session ->
            hostname.equals(ITV_HOST, ignoreCase = true) ||
                session.peerHost.equals(ITV_HOST, ignoreCase = true)
        }

        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustAllCerts[0] as X509TrustManager)
            .hostnameVerifier(hostVerifier)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
            .also { insecureItvOkHttpClient = it }
    }

    @OptIn(UnstableApi::class)
    private fun createItvInsecureDataSourceFactory(): DataSource.Factory {
        val client = getOrCreateInsecureItvClient()
        return DataSource.Factory {
            object : DataSource {
                private var call: Call? = null
                private var response: Response? = null
                private var uri: Uri? = null

                override fun addTransferListener(transferListener: TransferListener) = Unit

                override fun open(dataSpec: DataSpec): Long {
                    uri = dataSpec.uri
                    val reqBuilder = Request.Builder()
                        .url(dataSpec.uri.toString())
                        .header("User-Agent", USER_AGENT)
                        .header("Referer", ITV_REFERER)
                        .header("Accept", "*/*")
                    if (dataSpec.length > 0) {
                        val end = dataSpec.position + dataSpec.length - 1
                        reqBuilder.header("Range", "bytes=${dataSpec.position}-$end")
                    }
                    val callInstance = client.newCall(reqBuilder.build())
                    call = callInstance
                    val resp = callInstance.execute()
                    if (!resp.isSuccessful) {
                        resp.close()
                        throw IOException("HTTP ${resp.code} for ${dataSpec.uri}")
                    }
                    response = resp
                    return resp.body?.contentLength() ?: C.LENGTH_UNSET.toLong()
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    val stream = response?.body?.byteStream() ?: return C.RESULT_END_OF_INPUT
                    val read = stream.read(buffer, offset, length)
                    return if (read == -1) C.RESULT_END_OF_INPUT else read
                }

                override fun getUri(): Uri? = uri

                override fun close() {
                    try {
                        response?.close()
                    } catch (_: Exception) {
                    }
                    response = null
                    call = null
                }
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
                    player.prepare()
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

    private fun bitmapToJpegBytes(bmp: Bitmap): ByteArray {
        val scaled = if (bmp.width > 512 || bmp.height > 512) {
            Bitmap.createScaledBitmap(bmp, 512, 512, true)
        } else {
            bmp
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        return out.toByteArray()
    }

    private fun generateFallbackArtworkBytes(station: Station): ByteArray {
        val cacheKey = "fallback_${station.id}_${station.accent}_${station.displayMark()}"
        artworkBytesCache[cacheKey]?.let { return it }

        val size = 360
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(station.accentColorInt())

        val markText = station.displayMark()
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = if (markText.length <= 4) 108f else 74f
        }
        val bounds = Rect()
        textPaint.getTextBounds(markText, 0, markText.length, bounds)
        val yCenter = size * 0.48f - bounds.exactCenterY()
        canvas.drawText(markText, size / 2f, yCenter, textPaint)

        if (station.isFrequencyMark()) {
            val fmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E2E8F0")
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                textSize = 36f
                letterSpacing = 0.2f
            }
            canvas.drawText("FM", size / 2f, size * 0.72f, fmPaint)
        }

        val bytes = bitmapToJpegBytes(bmp)
        bmp.recycle()
        artworkBytesCache[cacheKey] = bytes
        return bytes
    }

    private fun buildMetadataForStation(
        station: Station,
        artworkBytes: ByteArray?,
        liveTitle: String? = null
    ): MediaMetadata {
        val cleanedLive = liveTitle?.trim()?.takeIf { it.isNotBlank() }
        val displayTitle = if (cleanedLive != null) {
            "${station.name} • $cleanedLive"
        } else {
            station.name
        }
        val displayArtist = cleanedLive ?: station.subtitle
        val art = artworkBytes ?: generateFallbackArtworkBytes(station)
        return MediaMetadata.Builder()
            .setTitle(displayTitle)
            .setDisplayTitle(displayTitle)
            .setSubtitle(displayArtist)
            .setArtist(displayArtist)
            .setAlbumTitle(station.name)
            .setStation(station.name)
            .setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .build()
    }

    private fun pushStationMetadata(index: Int, artworkBytes: ByteArray? = null, liveTitle: String? = null) {
        if (index !in currentStations.indices) return
        val station = currentStations[index]
        val existingArt = artworkBytes ?: artworkBytesCache["logo_${station.id}"]
        val meta = buildMetadataForStation(station, existingArt, liveTitle)

        if (index == currentStationIndex) {
            activeMetadata = meta
            val displayTitle = meta.title?.toString() ?: station.name
            val displayArtist = meta.artist?.toString() ?: station.subtitle
            try {
                val intent = Intent("com.android.music.metachanged").apply {
                    putExtra("track", displayTitle)
                    putExtra("artist", displayArtist)
                    putExtra("album", station.name)
                    putExtra("playing", isPlayingNow)
                }
                sendBroadcast(intent)
            } catch (_: Exception) {
            }
            Handler(Looper.getMainLooper()).post {
                sessionPlayerListeners.forEach { l ->
                    try {
                        l.onMediaMetadataChanged(meta)
                    } catch (_: Exception) {
                    }
                }
            }
        }

        if (::player.isInitialized &&
            currentStationItemCount == currentStations.size &&
            index < player.mediaItemCount &&
            index != player.currentMediaItemIndex
        ) {
            val curItem = player.getMediaItemAt(index)
            val updatedItem = curItem.buildUpon()
                .setMediaMetadata(meta)
                .build()
            player.replaceMediaItem(index, updatedItem)
        }
        notifyListeners()
    }

    private fun fetchArtworkAndPush(index: Int) {
        if (index !in currentStations.indices) return
        val station = currentStations[index]
        val cached = artworkBytesCache["logo_${station.id}"]
        pushStationMetadata(index, cached, lastLiveTrackTitle)

        LogoLoader.load(this, station) { bmp ->
            if (bmp != null) {
                val jpeg = bitmapToJpegBytes(bmp)
                artworkBytesCache["logo_${station.id}"] = jpeg
            }
        }
    }

    private fun applyLiveTrackCandidate(rawCandidate: String?) {
        val candidate = rawCandidate?.trim()?.takeIf { it.isNotBlank() } ?: return
        val curStation = currentStations.getOrNull(currentStationIndex) ?: return
        if (candidate.equals(curStation.name, ignoreCase = true) ||
            candidate.equals(curStation.subtitle, ignoreCase = true) ||
            candidate.startsWith("${curStation.name} •")
        ) {
            return
        }
        if (candidate != lastLiveTrackTitle) {
            lastLiveTrackTitle = candidate
            pushStationMetadata(currentStationIndex, null, lastLiveTrackTitle)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        clipsRepository = ClipsRepository(applicationContext, maxClips = 30)
        retroRecorder = RetroClipRecorder(clipsRepository, maxDurationMs = 300_000L)
        retroRecorder.refreshClipsCount()
        recorderCollectJob = recorderScope.launch {
            retroRecorder.uiState.collect { st ->
                _recorderUiState.value = st
                currentRecorderState = st.state
                currentRecorderElapsedMs = st.elapsedMs
                currentRecorderMaxMs = st.maxDurationMs
                currentClipsCount = st.clipsCount
                currentRecorderError = st.lastError
                notifyListeners()
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.CONTENT_TYPE_MUSIC)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)

        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val baseMediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val hlsInsecureFactory = HlsMediaSource.Factory(createItvInsecureDataSourceFactory())
            .setAllowChunklessPreparation(true)

        val mediaSourceFactory = object : MediaSource.Factory {
            override fun setDrmSessionManagerProvider(
                drmSessionManagerProvider: DrmSessionManagerProvider
            ): MediaSource.Factory {
                baseMediaSourceFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
                return this
            }

            override fun setLoadErrorHandlingPolicy(
                loadErrorHandlingPolicy: LoadErrorHandlingPolicy
            ): MediaSource.Factory {
                baseMediaSourceFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                return this
            }

            override fun getSupportedTypes(): IntArray = baseMediaSourceFactory.supportedTypes

            override fun createMediaSource(mediaItem: MediaItem): MediaSource {
                return if (BuildConfig.ALLOW_INSECURE_STREAM_SSL && isIctimaiMediaItem(mediaItem)) {
                    hlsInsecureFactory.createMediaSource(mediaItem)
                } else {
                    baseMediaSourceFactory.createMediaSource(mediaItem)
                }
            }
        }

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .build()

        loadStationsIntoPlayer(keepCurrent = false)

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                initAudioEffects(audioSessionId)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBufferingNow = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    triedFallbackIndices.remove(player.currentMediaItemIndex)
                }
                notifyListeners()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPlayingNow = isPlaying
                if (isPlaying) {
                    requestAudioFocus()
                    prefs.wasPlayingLast = true
                    applyCurrentStationVolume()
                    pushStationMetadata(currentStationIndex, null, lastLiveTrackTitle)
                } else if (!resumeOnFocusGain) {
                    prefs.wasPlayingLast = false
                }
                notifyListeners()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = player.currentMediaItemIndex
                val newId = mediaItem?.mediaId
                if (lastMediaItemId != null && lastMediaItemId != newId) {
                    finishRecordingSafely(showHlsDiag = false)
                    ringBuffer.clear()
                }
                lastMediaItemId = newId

                currentStationIndex = idx
                prefs.lastStationIndex = idx
                lastLiveTrackTitle = null
                if (idx in currentStations.indices) {
                    currentStationName = currentStations[idx].name
                    currentBitrateKbps = currentStations[idx].audioKbps
                    applyCurrentStationVolume()
                    fetchArtworkAndPush(idx)
                }
                notifyListeners()
            }

            override fun onMetadata(metadata: Metadata) {
                for (i in 0 until metadata.length()) {
                    val entry = metadata.get(i)
                    when (entry) {
                        is IcyInfo -> {
                            val title = entry.title?.trim()
                            if (!title.isNullOrBlank()) {
                                applyLiveTrackCandidate(title)
                            }
                        }
                        is IcyHeaders -> {
                            if (entry.bitrate > 0) {
                                currentBitrateKbps = entry.bitrate / 1000
                            }
                        }
                    }
                }
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                val incomingTitle = mediaMetadata.title?.toString()?.trim()
                val incomingArtist = mediaMetadata.artist?.toString()?.trim()
                val combined = when {
                    !incomingArtist.isNullOrBlank() && !incomingTitle.isNullOrBlank() &&
                        !incomingTitle.contains(incomingArtist, ignoreCase = true) ->
                        "$incomingArtist — $incomingTitle"
                    !incomingTitle.isNullOrBlank() -> incomingTitle
                    !incomingArtist.isNullOrBlank() -> incomingArtist
                    else -> null
                }

                if (combined == null) {
                    return
                }
                applyLiveTrackCandidate(combined)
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
                flushTrafficUsage()
                val idx = player.currentMediaItemIndex
                val station = currentStations.getOrNull(idx)
                val fallbackUrl = station?.let(::fallbackStreamUrlFor)

                if (station != null &&
                    fallbackUrl != null &&
                    fallbackUrl != station.streamUrl &&
                    triedFallbackIndices.add(idx)
                ) {
                    val meta = buildMetadataForStation(
                        station = station,
                        artworkBytes = artworkBytesCache["logo_${station.id}"],
                        liveTitle = null
                    )
                    if (currentStationItemCount == currentStations.size && idx < player.mediaItemCount) {
                        player.replaceMediaItem(idx, buildMediaItem(station, fallbackUrl, meta))
                        player.seekTo(idx, C.TIME_UNSET)
                        player.prepare()
                        player.play()
                        return
                    }
                }

                reconnectHandler.removeCallbacksAndMessages(null)
                reconnectHandler.postDelayed({
                    if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                        player.seekTo(player.currentMediaItemIndex, C.TIME_UNSET)
                        player.prepare()
                        player.play()
                    }
                }, 2500)
            }
        })

        initAudioEffects(player.audioSessionId)

        val sessionPlayer = object : ForwardingPlayer(player) {
            override fun addListener(listener: Player.Listener) {
                sessionPlayerListeners.addIfAbsent(listener)
                super.addListener(listener)
            }

            override fun removeListener(listener: Player.Listener) {
                sessionPlayerListeners.remove(listener)
                super.removeListener(listener)
            }

            override fun getMediaMetadata(): MediaMetadata {
                return if (activeMetadata != MediaMetadata.EMPTY) activeMetadata else super.getMediaMetadata()
            }

            override fun play() {
                reconnectHandler.removeCallbacksAndMessages(null)
                if (player.playerError != null || player.playbackState == Player.STATE_IDLE) {
                    player.seekTo(player.currentMediaItemIndex, C.TIME_UNSET)
                    player.prepare()
                }
                super.play()
            }
        }

        mediaSession = MediaSession.Builder(this, sessionPlayer).build()
        lastTrafficTickMs = System.currentTimeMillis()
        val trafficTick = object : Runnable {
            override fun run() {
                flushTrafficUsage()
                reconnectHandler.postDelayed(this, 1000L)
            }
        }
        reconnectHandler.postDelayed(trafficTick, 1000L)
        if (currentStations.isNotEmpty()) {
            fetchArtworkAndPush(currentStationIndex)
        }
    }

    fun flushTrafficUsage() {
        val now = System.currentTimeMillis()
        val canCount = ::player.isInitialized &&
            player.isPlaying &&
            player.playbackState == Player.STATE_READY &&
            player.playerError == null
        if (lastTrafficTickMs > 0L && canCount) {
            val elapsedMs = (now - lastTrafficTickMs).coerceIn(0L, 10_000L)
            val kbps = currentBitrateKbps.takeIf { it > 0 } ?: 128
            val bytes = (kbps.toLong() * 1000L * elapsedMs) / 8000L
            if (bytes > 0L) {
                prefs.addTrafficBytes(bytes)
            }
        }
        lastTrafficTickMs = now
    }

    fun applyCurrentStationVolume() {
        if (!::player.isInitialized) return
        val activeIdx = if (player.mediaItemCount > 0) {
            player.currentMediaItemIndex.coerceIn(0, currentStations.lastIndex.coerceAtLeast(0))
        } else {
            currentStationIndex.coerceIn(0, currentStations.lastIndex.coerceAtLeast(0))
        }
        currentStationIndex = activeIdx
        val st = currentStations.getOrNull(activeIdx)
        val pct = (st?.volumePercent ?: 100).coerceIn(50, 150)
        val duckMult = if (isDucked) 0.2f else 1.0f

        val baseVol = if (pct <= 100) (pct / 100f) else 1.0f
        player.volume = (baseVol * duckMult).coerceIn(0f, 1f)

        val extraGainMb = if (pct > 100) (pct - 100) * 14 else 0
        val levelingGainMb = if (prefs.autoVolumeLeveling) prefs.autoVolumeLevelPercent * 6 else 0
        val totalGainMb = (extraGainMb + levelingGainMb).coerceIn(0, 2000)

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
        triedFallbackIndices.clear()
        val saveData = prefs.mobileDataMode == 1 && isOnMobileData()

        val mediaItems = currentStations.map { station ->
            val targetUrl = if (saveData && !station.lowUrl.isNullOrBlank()) {
                station.lowUrl
            } else {
                station.streamUrl
            }
            val initialMeta = buildMetadataForStation(
                station = station,
                artworkBytes = artworkBytesCache["logo_${station.id}"],
                liveTitle = null
            )
            buildMediaItem(station, targetUrl, initialMeta)
        }

        player.setMediaItems(mediaItems)
        currentStationItemCount = mediaItems.size
        player.repeatMode = Player.REPEAT_MODE_ALL

        val newIndex = if (currentId != null) {
            currentStations.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
        } else {
            prefs.lastStationIndex.coerceIn(0, mediaItems.lastIndex.coerceAtLeast(0))
        }

        currentStationIndex = newIndex
        lastMediaItemId = mediaItems.getOrNull(newIndex)?.mediaId
        lastLiveTrackTitle = null
        if (mediaItems.isNotEmpty()) {
            player.seekTo(newIndex, C.TIME_UNSET)
            currentStationName = currentStations[newIndex].name
            currentBitrateKbps = currentStations[newIndex].audioKbps
            applyCurrentStationVolume()
            fetchArtworkAndPush(newIndex)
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
        finishRecordingSafely(showHlsDiag = false)
        recorderCollectJob?.cancel()
        recorderScope.cancel()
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
