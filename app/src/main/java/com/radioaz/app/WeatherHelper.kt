package com.radioaz.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

data class WeatherCity(
    val name: String,
    val lat: Double,
    val lon: Double
)

data class WeatherInfo(
    val cityName: String,
    val tempC: Int,
    val feelsLikeC: Int,
    val windKmh: Int,
    val weatherCode: Int,
    val fetchedAtMs: Long
) {
    fun emoji(): String = when (weatherCode) {
        0 -> "☀️"
        1, 2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
        71, 73, 75, 77, 85, 86 -> "❄️"
        95, 96, 99 -> "⛈️"
        else -> "🌤️"
    }

    fun description(): String = when (weatherCode) {
        0 -> "Ясно"
        1 -> "Преимущественно ясно"
        2 -> "Переменная облачность"
        3 -> "Пасмурно"
        45, 48 -> "Туман"
        51, 53, 55 -> "Морось"
        61, 63, 65 -> "Дождь"
        71, 73, 75 -> "Снег"
        80, 81, 82 -> "Ливень"
        95, 96, 99 -> "Гроза"
        else -> "Облачно"
    }

    fun compactText(): String {
        val sign = if (tempC > 0) "+" else ""
        return "${emoji()} $sign${tempC}°"
    }

    fun shortLine(): String {
        val sign = if (tempC > 0) "+" else ""
        return "${emoji()} $sign${tempC}°C, ${description().lowercase()}"
    }

    fun detailedLine(): String {
        val sign = if (tempC > 0) "+" else ""
        val feelSign = if (feelsLikeC > 0) "+" else ""
        return "${emoji()} $sign${tempC}°C, ощущается $feelSign${feelsLikeC}°C, ${description().lowercase()}, ветер ${windKmh} км/ч"
    }
}

object WeatherHelper {
    val cities = listOf(
        WeatherCity("Баку", 40.4093, 49.8671),
        WeatherCity("Сумгаит", 40.5897, 49.6686),
        WeatherCity("Гянджа", 40.6828, 46.3606),
        WeatherCity("Губа", 41.3611, 48.5134),
        WeatherCity("Габала", 40.9814, 47.8458),
        WeatherCity("Шемаха", 40.6314, 48.6414),
        WeatherCity("Шеки", 41.1919, 47.1706),
        WeatherCity("Ленкорань", 38.7543, 48.8506)
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private const val CACHE_TTL_MS = 30 * 60 * 1000L

    @Volatile
    private var cachedInfo: WeatherInfo? = null
    @Volatile
    private var cachedCityIdx: Int = -1


    fun currentCityName(context: Context): String {
        val idx = Prefs(context).weatherCityIndex.coerceIn(0, cities.lastIndex)
        return cities[idx].name
    }

    fun formatDateShort(): String {
        val raw = SimpleDateFormat("EEE, d MMM", Locale("ru")).format(Date())
        return raw.replaceFirstChar { it.uppercase() }.replace(".", "")
    }

    fun formatTime(): String {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    fun formatCityDateTime(context: Context): String {
        return "${currentCityName(context)} • ${formatDateShort()} ${formatTime()}"
    }

    fun formatCityDate(context: Context): String {
        return "${currentCityName(context)} • ${formatDateShort()}"
    }

    fun clearCache() {
        cachedInfo = null
        cachedCityIdx = -1
    }

    fun fetchWeather(context: Context, force: Boolean = false, onResult: (WeatherInfo?) -> Unit) {
        val prefs = Prefs(context)
        if (!prefs.weatherEnabled) {
            onResult(null)
            return
        }
        val cityIdx = prefs.weatherCityIndex.coerceIn(0, cities.lastIndex)
        val now = System.currentTimeMillis()
        val cached = cachedInfo
        if (!force && cached != null && cachedCityIdx == cityIdx && (now - cached.fetchedAtMs) < CACHE_TTL_MS) {
            onResult(cached)
            return
        }

        val city = cities[cityIdx]
        executor.execute {
            var result: WeatherInfo? = null
            try {
                val urlStr = "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=${city.lat}&longitude=${city.lon}" +
                    "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m" +
                    "&timezone=auto"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000
                    readTimeout = 6000
                    requestMethod = "GET"
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val cur = JSONObject(body).getJSONObject("current")
                    result = WeatherInfo(
                        cityName = city.name,
                        tempC = cur.getDouble("temperature_2m").roundToInt(),
                        feelsLikeC = cur.optDouble("apparent_temperature", cur.getDouble("temperature_2m")).roundToInt(),
                        windKmh = cur.optDouble("wind_speed_10m", 0.0).roundToInt(),
                        weatherCode = cur.optInt("weather_code", 0),
                        fetchedAtMs = System.currentTimeMillis()
                    )
                    cachedInfo = result
                    cachedCityIdx = cityIdx
                }
                conn.disconnect()
            } catch (_: Exception) {
                result = cached
            }
            mainHandler.post { onResult(result) }
        }
    }
}
