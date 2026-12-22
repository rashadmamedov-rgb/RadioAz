package com.radioaz.app

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RadioClip(
    val id: Long,
    val name: String,
    val stationName: String,
    val createdAt: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val uriString: String,
    val relativePath: String
)

class ClipsRepository(
    private val context: Context,
    private val maxClips: Int = 30
) {
    private val subFolder = "Music/RadioAz/Clips"

    fun createClipOutput(
        stationName: String,
        extension: String,
        mimeType: String
    ): PendingClipOutput {
        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val safeStation = stationName
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifBlank { "Radio" }
        val cleanExt = extension.trimStart('.').lowercase(Locale.US).ifBlank { "mp3" }
        val fileName = "${timestamp}_${safeStation}.$cleanExt"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/RadioAz/Clips")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Failed to create MediaStore entry")
            val stream = resolver.openOutputStream(uri)
                ?: error("Failed to open MediaStore output stream")

            PendingClipOutput(
                fileName = fileName,
                mimeType = mimeType,
                relativePath = "$subFolder/$fileName",
                uri = uri,
                outputStream = stream,
                finalizeClip = { durationMs, sizeBytes ->
                    val doneValues = ContentValues().apply {
                        put(MediaStore.Audio.Media.IS_PENDING, 0)
                        put(MediaStore.Audio.Media.DURATION, durationMs)
                        put(MediaStore.Audio.Media.SIZE, sizeBytes)
                    }
                    resolver.update(uri, doneValues, null, null)
                    scanFile("$subFolder/$fileName", mimeType)
                },
                cancelClip = {
                    resolver.delete(uri, null, null)
                }
            )
        } else {
            @Suppress("DEPRECATION")
            val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            val dir = File(root, "RadioAz/Clips").apply { mkdirs() }
            val file = File(dir, fileName)
            val uri = Uri.fromFile(file)
            val stream = FileOutputStream(file)

            PendingClipOutput(
                fileName = fileName,
                mimeType = mimeType,
                relativePath = "$subFolder/$fileName",
                uri = uri,
                outputStream = stream,
                finalizeClip = { _, _ ->
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(file.absolutePath),
                        arrayOf(mimeType),
                        null
                    )
                },
                cancelClip = {
                    if (file.exists()) file.delete()
                }
            )
        }
    }

    fun listClips(): List<RadioClip> {
        val result = mutableListOf<RadioClip>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.RELATIVE_PATH
        )

        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.Audio.Media.DATA} LIKE ?"
        }
        val args = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf("%RadioAz/Clips%")
        } else {
            arrayOf("%/Music/RadioAz/Clips/%")
        }

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            args,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val relIdx = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val name = cursor.getString(nameIdx) ?: continue
                val dateSec = cursor.getLong(dateIdx)
                val durMs = cursor.getLong(durIdx)
                val size = cursor.getLong(sizeIdx)
                val mime = cursor.getString(mimeIdx) ?: "audio/*"
                val rel = if (relIdx >= 0) cursor.getString(relIdx) ?: subFolder else subFolder
                val uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString())
                val station = name.substringAfter('_', "Radio").substringBeforeLast('.')

                result.add(
                    RadioClip(
                        id = id,
                        name = name,
                        stationName = station,
                        createdAt = dateSec * 1000L,
                        durationMs = durMs,
                        sizeBytes = size,
                        mimeType = mime,
                        uriString = uri.toString(),
                        relativePath = rel
                    )
                )
            }
        }
        return result
    }

    fun enforceFifoLimit() {
        val clips = listClips()
        if (clips.size <= maxClips) return
        val toDelete = clips.drop(maxClips)
        toDelete.forEach { deleteClip(it.id) }
    }

    fun deleteClip(id: Long): Boolean {
        val uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString())
        return context.contentResolver.delete(uri, null, null) > 0
    }

    private fun scanFile(relativePath: String, mimeType: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return
        @Suppress("DEPRECATION")
        val path = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            "RadioAz/Clips/${relativePath.substringAfterLast('/')}"
        ).absolutePath
        MediaScannerConnection.scanFile(context, arrayOf(path), arrayOf(mimeType), null)
    }
}

data class PendingClipOutput(
    val fileName: String,
    val mimeType: String,
    val relativePath: String,
    val uri: Uri,
    val outputStream: OutputStream,
    val finalizeClip: (durationMs: Long, sizeBytes: Long) -> Unit,
    val cancelClip: () -> Unit
)
