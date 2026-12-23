package com.radioaz.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedOutputStream
import java.io.IOException

enum class RecorderState {
    IDLE,
    RECORDING
}

data class RecorderUiState(
    val state: RecorderState = RecorderState.IDLE,
    val elapsedMs: Long = 0L,
    val maxDurationMs: Long = 300_000L,
    val activeStationName: String = "",
    val activeFileName: String = "",
    val clipsCount: Int = 0,
    val lastError: String? = null
)

class RetroClipRecorder(
    private val repository: ClipsRepository,
    private val maxDurationMs: Long = 300_000L
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private val chunkChannel = Channel<ByteArray>(capacity = 256)

    private var currentOutput: PendingClipOutput? = null
    private var bufferedOut: BufferedOutputStream? = null
    private var recordingJob: Job? = null
    private var writerJob: Job? = null
    private var startTimeMs: Long = 0L
    private var writtenBytes: Long = 0L
    private var isHlsMode: Boolean = false

    @Volatile
    private var isRecordingActive: Boolean = false

    private val _uiState = MutableStateFlow(
        RecorderUiState(
            maxDurationMs = maxDurationMs,
            clipsCount = runCatching { repository.listClips().size }.getOrDefault(0)
        )
    )
    val uiState: StateFlow<RecorderUiState> = _uiState.asStateFlow()

    fun refreshClipsCount() {
        scope.launch {
            val count = runCatching { repository.listClips().size }.getOrDefault(_uiState.value.clipsCount)
            _uiState.value = _uiState.value.copy(clipsCount = count)
        }
    }

    fun startRecording(
        stationName: String,
        preBuffer: StreamRingBuffer,
        isHls: Boolean,
        mimeTypeHint: String? = null
    ) {
        scope.launch {
            ioMutex.withLock {
                if (isRecordingActive) return@withLock

                val (ext, mime) = resolveFormat(isHls = isHls, mimeTypeHint = mimeTypeHint)
                val snapshot = preBuffer.snapshot()

                val output = try {
                    repository.createClipOutput(
                        stationName = stationName,
                        extension = ext,
                        mimeType = mime
                    )
                } catch (e: Exception) {
                    _uiState.value = _uiState.value.copy(
                        state = RecorderState.IDLE,
                        lastError = e.message ?: "Failed to create clip"
                    )
                    return@withLock
                }

                val bos = BufferedOutputStream(output.outputStream, 64 * 1024)
                try {
                    if (snapshot.isNotEmpty()) {
                        bos.write(snapshot)
                        bos.flush()
                        writtenBytes = snapshot.size.toLong()
                    } else {
                        writtenBytes = 0L
                    }
                } catch (e: IOException) {
                    runCatching { bos.close() }
                    runCatching { output.cancelClip() }
                    _uiState.value = _uiState.value.copy(
                        state = RecorderState.IDLE,
                        lastError = e.message ?: "Failed to write pre-buffer"
                    )
                    return@withLock
                }

                currentOutput = output
                bufferedOut = bos
                isHlsMode = isHls
                startTimeMs = System.currentTimeMillis()
                isRecordingActive = true

                _uiState.value = RecorderUiState(
                    state = RecorderState.RECORDING,
                    elapsedMs = 0L,
                    maxDurationMs = maxDurationMs,
                    activeStationName = stationName,
                    activeFileName = output.fileName,
                    clipsCount = _uiState.value.clipsCount,
                    lastError = null
                )

                writerJob?.cancel()
                writerJob = scope.launch {
                    for (chunk in chunkChannel) {
                        ioMutex.withLock {
                            val stream = bufferedOut ?: return@withLock
                            if (!isRecordingActive) return@withLock
                            if (System.currentTimeMillis() - startTimeMs >= maxDurationMs) {
                                stopRecordingInternal()
                                return@withLock
                            }
                            try {
                                stream.write(chunk)
                                writtenBytes += chunk.size.toLong()
                            } catch (e: IOException) {
                                stopRecordingInternal(errorMessage = e.message ?: "Write error")
                            }
                        }
                    }
                }

                recordingJob?.cancel()
                recordingJob = scope.launch {
                    while (isActive && isRecordingActive) {
                        val elapsed = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
                        if (elapsed >= maxDurationMs) {
                            ioMutex.withLock { stopRecordingInternal() }
                            break
                        }
                        _uiState.value = _uiState.value.copy(elapsedMs = elapsed)
                        delay(250L)
                    }
                }
            }
        }
    }

    fun onStreamChunk(data: ByteArray, offset: Int = 0, length: Int = data.size) {
        if (!isRecordingActive) return
        if (length <= 0 || offset < 0 || offset + length > data.size) return
        val copy = data.copyOfRange(offset, offset + length)
        chunkChannel.trySend(copy)
    }

    fun onHlsSegment(segmentBytes: ByteArray) {
        if (!isHlsMode || !isRecordingActive) return
        chunkChannel.trySend(segmentBytes)
    }

    fun stopRecording() {
        scope.launch {
            ioMutex.withLock {
                stopRecordingInternal()
            }
        }
    }

    fun cancelRecording() {
        scope.launch {
            ioMutex.withLock {
                isRecordingActive = false
                recordingJob?.cancel()
                recordingJob = null
                writerJob?.cancel()
                writerJob = null
                drainChannel()

                val bos = bufferedOut
                bufferedOut = null
                val out = currentOutput
                currentOutput = null
                writtenBytes = 0L

                if (bos != null) runCatching { bos.close() }
                if (out != null) runCatching { out.cancelClip() }

                val count = runCatching { repository.listClips().size }.getOrDefault(_uiState.value.clipsCount)
                _uiState.value = RecorderUiState(
                    state = RecorderState.IDLE,
                    elapsedMs = 0L,
                    maxDurationMs = maxDurationMs,
                    clipsCount = count
                )
            }
        }
    }

    private fun drainChannel() {
        while (chunkChannel.tryReceive().isSuccess) {
            // drop pending chunks on cancel
        }
    }

    private fun stopRecordingInternal(errorMessage: String? = null) {
        isRecordingActive = false
        recordingJob?.cancel()
        recordingJob = null
        writerJob?.cancel()
        writerJob = null
        drainChannel()

        val bos = bufferedOut
        bufferedOut = null
        val out = currentOutput
        currentOutput = null
        val durationMs = (System.currentTimeMillis() - startTimeMs)
            .coerceIn(0L, maxDurationMs)
        val size = writtenBytes
        writtenBytes = 0L
        isHlsMode = false

        if (bos != null) {
            runCatching {
                bos.flush()
                bos.close()
            }
        }
        var finalError = errorMessage
        if (out != null) {
            if (size <= 0L) {
                runCatching { out.cancelClip() }
                if (finalError == null) {
                    finalError = "No audio stream captured"
                }
            } else {
                runCatching {
                    out.finalizeClip(durationMs, size)
                }
                runCatching {
                    repository.enforceFifoLimit()
                }
            }
        }

        val count = runCatching { repository.listClips().size }.getOrDefault(_uiState.value.clipsCount)
        _uiState.value = RecorderUiState(
            state = RecorderState.IDLE,
            elapsedMs = 0L,
            maxDurationMs = maxDurationMs,
            clipsCount = count,
            lastError = finalError
        )
    }

    private fun resolveFormat(isHls: Boolean, mimeTypeHint: String?): Pair<String, String> {
        val hint = mimeTypeHint?.lowercase().orEmpty()
        if (isHls) {
            return if ("mp2t" in hint || "ts" in hint) {
                "ts" to "video/mp2t"
            } else {
                "aac" to "audio/aac"
            }
        }
        return when {
            "aac" in hint || "mp4a" in hint -> "aac" to "audio/aac"
            "ogg" in hint -> "ogg" to "audio/ogg"
            else -> "mp3" to "audio/mpeg"
        }
    }
}
