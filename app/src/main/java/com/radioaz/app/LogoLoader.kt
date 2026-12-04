package com.radioaz.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object LogoLoader {
    private val cache = LruCache<String, Bitmap>(64)
    private val executor = Executors.newFixedThreadPool(3)
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun buildCacheKey(station: Station): String? {
        if (!station.logoAsset.isNullOrBlank()) return "asset:${station.logoAsset}"
        if (!station.logoUrl.isNullOrBlank()) return "url:${station.id}:${station.logoUrl.hashCode()}"
        return null
    }

    fun load(context: Context, station: Station, onResult: (Bitmap?) -> Unit) {
        val key = buildCacheKey(station)
        if (key.isNullOrBlank()) {
            onResult(null)
            return
        }

        cache.get(key)?.let {
            onResult(it)
            return
        }

        val appCtx = context.applicationContext
        executor.execute {
            var bmp: Bitmap? = null
            try {
                if (!station.logoAsset.isNullOrBlank()) {
                    val path = "logos/${station.logoAsset}.png"
                    appCtx.assets.open(path).use { stream ->
                        bmp = BitmapFactory.decodeStream(stream)
                    }
                } else if (!station.logoUrl.isNullOrBlank()) {
                    val cacheDir = File(appCtx.cacheDir, "station_logos").apply { mkdirs() }
                    val cacheFile = File(cacheDir, "${station.id}_${station.logoUrl.hashCode()}.img")
                    if (cacheFile.exists() && cacheFile.length() > 0) {
                        bmp = BitmapFactory.decodeFile(cacheFile.absolutePath)
                    }
                    if (bmp == null) {
                        val conn = (URL(station.logoUrl).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 6000
                            readTimeout = 6000
                            instanceFollowRedirects = true
                            setRequestProperty("User-Agent", "RadioAz/1.6.0 (Android)")
                        }
                        val code = conn.responseCode
                        if (code == HttpURLConnection.HTTP_OK) {
                            val bytes = conn.inputStream.use { it.readBytes() }
                            if (bytes.isNotEmpty()) {
                                cacheFile.writeBytes(bytes)
                                bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }
                        }
                        conn.disconnect()
                    }
                }
            } catch (_: Exception) {
                bmp = null
            }

            if (bmp != null) {
                cache.put(key, bmp!!)
            }
            mainHandler.post { onResult(bmp) }
        }
    }
}
