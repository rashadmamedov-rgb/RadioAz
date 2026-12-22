package com.radioaz.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    private var currentOutput: PendingClipOutput? = null
    private var recordingJob: Job? = null
    private var startTimeMs: Long = 0L
    private var writtenBytes: Long = 0L
    private var isHlsMode: Boolean = false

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
                if (_uiState.value.state == RecorderState.RECORDING) return@withLock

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

                try {
                    if (snapshot.isNotEmpty()) {
                        output.outputStream.write(snapshot)
                        output.outputStream.flush()
                        writtenBytes = snapshot.size.toLong()
                    } else {
                        writtenBytes = 0L
                    }
                } catch (e: IOException) {
                    runCatching { output.outputStream.close() }
                    runCatching { output.cancelClip() }
                    _uiState.value = _uiState.value.copy(
                        state = RecorderState.IDLE,
                        lastError = e.message ?: "Failed to write pre-buffer"
                    )
                    return@withLock
                }

                currentOutput = output
                isHlsMode = isHls
                startTimeMs = System.currentTimeMillis()

                _uiState.value = RecorderUiState(
                    state = RecorderState.RECORDING,
                    elapsedMs = 0L,
                    maxDurationMs = maxDurationMs,
                    activeStationName = stationName,
                    activeFileName = output.fileName,
                    clipsCount = _uiState.value.clipsCount,
                    lastError = null
                )

                recordingJob?.cancel()
                recordingJob = scope.launch {
                    while (isActive && _uiState.value.state == RecorderState.RECORDING) {
                        val elapsed = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
                        if (elapsed >= maxDurationMs) {
                            stopRecordingInternal()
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
        if (_uiState.value.state != RecorderState.RECORDING) return
        if (length <= 0 || offset < 0 || offset + length > data.size) return

        scope.launch {
            ioMutex.withLock {
                val out = currentOutput ?: return@withLock
                val elapsed = System.currentTimeMillis() - startTimeMs
                if (elapsed >= maxDurationMs) {
                    stopRecordingInternal()
                    return@withLock
                }
                try {
                    out.outputStream.write(data, offset, length)
                    writtenBytes += length.toLong()
                } catch (e: IOException) {
                    stopRecordingInternal(errorMessage = e.message ?: "Write error")
                }
            }
        }
    }

    fun onHlsSegment(segmentBytes: ByteArray) {
        if (!isHlsMode) return
        onStreamChunk(segmentBytes, 0, segmentBytes.size)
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
                recordingJob?.cancel()
                recordingJob = null
                val out = currentOutput
                currentOutput = null
                writtenBytes = 0L
                if (out != null) {
                    runCatching { out.outputStream.close() }
                    runCatching { out.cancelClip() }
                }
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

    private fun stopRecordingInternal(errorMessage: String? = null) {
        recordingJob?.cancel()
        recordingJob = null

        val out = currentOutput
        currentOutput = null
        val durationMs = (System.currentTimeMillis() - startTimeMs)
            .coerceIn(0L, maxDurationMs)
        val size = writtenBytes
        writtenBytes = 0L
        isHlsMode = false

        if (out != null) {
            runCatching {
                out.outputStream.flush()
                out.outputStream.close()
            }
            runCatching {
                out.finalizeClip(durationMs, size)
            }
            runCatching {
                repository.enforceFifoLimit()
            }
        }

        val count = runCatching { repository.listClips().size }.getOrDefault(_uiState.value.clipsCount)
        _uiState.value = RecorderUiState(
            state = RecorderState.IDLE,
            elapsedMs = 0L,
            maxDurationMs = maxDurationMs,
            clipsCount = count,
            lastError = errorMessage
        )
    }

    private fun resolveFormat(isHls: Boolean, mimeTypeHint: String?): Pair<String, String> {
        if (isHls) return "ts" to "video/mp2t"
        val hint = mimeTypeHint?.lowercase().orEmpty()
        return when {
            "aac" in hint || "mp4a" in hint -> "aac" to "audio/aac"
            "ogg" in hint -> "ogg" to "audio/ogg"
            else -> "mp3" to "audio/mpeg"
        }
    }
}
