package com.radioaz.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.max

data class StreamMetadataResult(
    val stationName: String? = null,
    val genreOrSubtitle: String? = null,
    val logoUrl: String? = null
)

object LogoLoader {
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13; BYD) AppleWebKit/537.36 RadioAz/2.0.0"
    private const val MAX_DECODE_DIM = 512

    private val cache = LruCache<String, Bitmap>(96)
    private val autoLogoUrlCache = LruCache<String, String>(128)
    private val executor = Executors.newFixedThreadPool(3)
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun buildCacheKey(station: Station): String? {
        if (!station.logoAsset.isNullOrBlank()) return "asset:${station.logoAsset}"
        if (!station.logoUrl.isNullOrBlank()) return "url:${station.id}:${station.logoUrl.hashCode()}"
        if (station.streamUrl.isNotBlank()) return "stream_auto:${station.streamUrl.hashCode()}"
        return null
    }

    fun resolveMetadataFromStream(streamUrl: String, onResult: (StreamMetadataResult) -> Unit) {
        val cleanUrl = streamUrl.trim()
        if (cleanUrl.isBlank()) {
            mainHandler.post { onResult(StreamMetadataResult()) }
            return
        }

        executor.execute {
            val result = fetchMetadataInternal(cleanUrl)
            result.logoUrl?.let { discovered ->
                if (discovered.isNotBlank()) {
                    autoLogoUrlCache.put(cleanUrl, discovered)
                }
            }
            mainHandler.post { onResult(result) }
        }
    }

    private fun fetchMetadataInternal(streamUrl: String): StreamMetadataResult {
        var icyName: String? = null
        var icyGenre: String? = null
        var icyLogo: String? = null

        try {
            val conn = (URL(streamUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = true
                setRequestProperty("Icy-MetaData", "1")
                setRequestProperty("User-Agent", USER_AGENT)
            }

            for ((k, v) in conn.headerFields) {
                val key = k?.lowercase() ?: continue
                val firstVal = v?.firstOrNull()?.trim().orEmpty()
                if (firstVal.isBlank()) continue
                when (key) {
                    "icy-name" -> if (icyName.isNullOrBlank()) icyName = firstVal
                    "icy-genre" -> if (icyGenre.isNullOrBlank()) icyGenre = firstVal
                    "icy-logo" -> if (icyLogo.isNullOrBlank()) icyLogo = resolveRelativeUrl(streamUrl, firstVal)
                }
            }

            val contentType = conn.contentType?.lowercase().orEmpty()
            if (contentType.contains("text/html") || contentType.contains("application/xhtml")) {
                val html = BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                    val sb = StringBuilder()
                    val buf = CharArray(2048)
                    var readTotal = 0
                    while (readTotal < 65536) {
                        val n = reader.read(buf)
                        if (n <= 0) break
                        sb.append(buf, 0, n)
                        readTotal += n
                    }
                    sb.toString()
                }
                conn.disconnect()
                val htmlMeta = parseHtmlMeta(streamUrl, html)
                return StreamMetadataResult(
                    stationName = icyName ?: htmlMeta.stationName,
                    genreOrSubtitle = icyGenre ?: htmlMeta.genreOrSubtitle,
                    logoUrl = icyLogo ?: htmlMeta.logoUrl
                )
            }
            conn.disconnect()
        } catch (_: Exception) {
        }

        return StreamMetadataResult(
            stationName = icyName,
            genreOrSubtitle = icyGenre,
            logoUrl = icyLogo
        )
    }

    private fun parseHtmlMeta(baseUrl: String, html: String): StreamMetadataResult {
        val ogTitle = Regex(
            """<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)?.trim()

        val pageTitle = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim()

        val ogImage = Regex(
            """<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)?.trim()

        val appleIcon = Regex(
            """<link[^>]+rel=["'][^"']*apple-touch-icon[^"']*["'][^>]+href=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)?.trim()

        val iconHref = Regex(
            """<link[^>]+rel=["'][^"']*icon[^"']*["'][^>]+href=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)?.trim()

        val rawLogo = ogImage ?: appleIcon ?: iconHref
        val resolvedLogo = rawLogo?.let { resolveRelativeUrl(baseUrl, it) }

        return StreamMetadataResult(
            stationName = (ogTitle ?: pageTitle)?.take(40),
            genreOrSubtitle = null,
            logoUrl = resolvedLogo
        )
    }

    private fun resolveRelativeUrl(baseUrl: String, raw: String): String {
        return try {
            URI(baseUrl).resolve(raw.trim()).toString()
        } catch (_: Exception) {
            raw.trim()
        }
    }

    private fun decodeBoundedBitmap(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val w = boundsOpts.outWidth
        val h = boundsOpts.outHeight
        if (w <= 0 || h <= 0) return null

        var sample = 1
        val maxSide = max(w, h)
        while (maxSide / sample > MAX_DECODE_DIM) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    private fun downloadBitmap(urlStr: String, cacheFile: File?): Bitmap? {
        if (cacheFile != null && cacheFile.exists() && cacheFile.length() > 0) {
            try {
                val existingBytes = cacheFile.readBytes()
                decodeBoundedBitmap(existingBytes)?.let { return it }
            } catch (_: Exception) {
            }
        }
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6500
                readTimeout = 6500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "image/webp,image/png,image/jpeg,image/*,*/*;q=0.8")
            }
            val code = conn.responseCode
            val bmp = if (code == HttpURLConnection.HTTP_OK) {
                val bytes = conn.inputStream.use { it.readBytes() }
                val decoded = decodeBoundedBitmap(bytes)
                if (decoded != null) {
                    try {
                        cacheFile?.writeBytes(bytes)
                    } catch (_: Exception) {
                    }
                }
                decoded
            } else {
                null
            }
            conn.disconnect()
            bmp
        } catch (_: Exception) {
            null
        }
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
                        val bytes = stream.readBytes()
                        bmp = decodeBoundedBitmap(bytes)
                    }
                } else if (!station.logoUrl.isNullOrBlank()) {
                    val cacheDir = File(appCtx.cacheDir, "station_logos").apply { mkdirs() }
                    val cacheFile = File(cacheDir, "${station.id}_${station.logoUrl.hashCode()}.img")
                    bmp = downloadBitmap(station.logoUrl!!, cacheFile)
                } else if (station.streamUrl.isNotBlank()) {
                    val cachedAuto = autoLogoUrlCache.get(station.streamUrl)
                    val meta = if (cachedAuto != null) {
                        StreamMetadataResult(logoUrl = cachedAuto)
                    } else {
                        fetchMetadataInternal(station.streamUrl)
                    }
                    val discoveredUrl = meta.logoUrl
                    if (!discoveredUrl.isNullOrBlank()) {
                        autoLogoUrlCache.put(station.streamUrl, discoveredUrl)
                        val cacheDir = File(appCtx.cacheDir, "station_logos").apply { mkdirs() }
                        val cacheFile = File(cacheDir, "auto_${station.streamUrl.hashCode()}.img")
                        bmp = downloadBitmap(discoveredUrl, cacheFile)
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
