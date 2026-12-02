package com.radioaz.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

data class WeatherCity(
    val nameAz: String,
    val nameRu: String,
    val nameEn: String,
    val lat: Double,
    val lon: Double
) {
    fun localizedName(lang: String): String = when (lang) {
        "az" -> nameAz
        "en" -> nameEn
        else -> nameRu
    }
}

data class WeatherInfo(
    val cityIndex: Int,
    val tempC: Int,
    val feelsLikeC: Int,
    val windKmh: Int,
    val weatherCode: Int,
    val precipProb: Int = 0,
    val nextHoursSummary: String = "",
    val fetchedAtMs: Long
) {
    fun cityName(lang: String): String {
        val idx = cityIndex.coerceIn(0, WeatherHelper.cities.lastIndex)
        return WeatherHelper.cities[idx].localizedName(lang)
    }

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

    fun description(lang: String): String = when (lang) {
        "az" -> when (weatherCode) {
            0 -> "Açıq"
            1 -> "Əsasən açıq"
            2 -> "Dəyişkən buludlu"
            3 -> "Tutqun"
            45, 48 -> "Duman"
            51, 53, 55, 56, 57 -> "Çiskin"
            61, 63, 65, 66, 67 -> "Yağış"
            71, 73, 75, 77, 85, 86 -> "Qar"
            80, 81, 82 -> "Leysan"
            95, 96, 99 -> "Şimşək"
            else -> "Buludlu"
        }
        "en" -> when (weatherCode) {
            0 -> "Clear"
            1 -> "Mainly clear"
            2 -> "Partly cloudy"
            3 -> "Overcast"
            45, 48 -> "Fog"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 63, 65, 66, 67 -> "Rain"
            71, 73, 75, 77, 85, 86 -> "Snow"
            80, 81, 82 -> "Showers"
            95, 96, 99 -> "Thunderstorm"
            else -> "Cloudy"
        }
        else -> when (weatherCode) {
            0 -> "Ясно"
            1 -> "Преимущественно ясно"
            2 -> "Переменная облачность"
            3 -> "Пасмурно"
            45, 48 -> "Туман"
            51, 53, 55, 56, 57 -> "Морось"
            61, 63, 65, 66, 67 -> "Дождь"
            71, 73, 75, 77, 85, 86 -> "Снег"
            80, 81, 82 -> "Ливень"
            95, 96, 99 -> "Гроза"
            else -> "Облачно"
        }
    }

    fun compactText(): String {
        val sign = if (tempC > 0) "+" else ""
        return "${emoji()} $sign${tempC}°"
    }

    fun shortLine(lang: String): String {
        val sign = if (tempC > 0) "+" else ""
        return "${emoji()} $sign${tempC}°C, ${description(lang).lowercase()}"
    }

    fun detailedLine(lang: String): String {
        val sign = if (tempC > 0) "+" else ""
        val feelSign = if (feelsLikeC > 0) "+" else ""
        val desc = description(lang).lowercase()
        return when (lang) {
            "az" -> "${emoji()} $sign${tempC}°C, hiss olunur $feelSign${feelsLikeC}°C, $desc, külək ${windKmh} km/s"
            "en" -> "${emoji()} $sign${tempC}°C, feels like $feelSign${feelsLikeC}°C, $desc, wind ${windKmh} km/h"
            else -> "${emoji()} $sign${tempC}°C, ощущается $feelSign${feelsLikeC}°C, $desc, ветер ${windKmh} км/ч"
        }
    }

    fun dialogBody(lang: String): String {
        val sign = if (tempC > 0) "+" else ""
        val feelSign = if (feelsLikeC > 0) "+" else ""
        val desc = description(lang)
        return when (lang) {
            "az" -> "${emoji()} $desc\nTemperatur: $sign${tempC}°C\nHiss olunur: $feelSign${feelsLikeC}°C\nKülək: ${windKmh} km/s"
            "en" -> "${emoji()} $desc\nTemperature: $sign${tempC}°C\nFeels like: $feelSign${feelsLikeC}°C\nWind: ${windKmh} km/h"
            else -> "${emoji()} $desc\nТемпература: $sign${tempC}°C\nОщущается как: $feelSign${feelsLikeC}°C\nВетер: ${windKmh} км/ч"
        }
    }
}

object WeatherHelper {
    val cities = listOf(
        WeatherCity("Bakı", "Баку", "Baku", 40.4093, 49.8671),
        WeatherCity("Sumqayıt", "Сумгаит", "Sumgait", 40.5897, 49.6686),
        WeatherCity("Gəncə", "Гянджа", "Ganja", 40.6828, 46.3606),
        WeatherCity("Quba", "Губа", "Quba", 41.3611, 48.5134),
        WeatherCity("Qəbələ", "Габала", "Gabala", 40.9814, 47.8458),
        WeatherCity("Şamaxı", "Шемаха", "Shamakhi", 40.6314, 48.6414),
        WeatherCity("Şəki", "Шеки", "Sheki", 41.1919, 47.1706),
        WeatherCity("Lənkəran", "Ленкорань", "Lankaran", 38.7543, 48.8506)
    )

    private val daysAz = arrayOf("B", "B.e", "Ç.a", "Ç", "C.a", "C", "Ş")
    private val daysRu = arrayOf("Вс", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб")
    private val daysEn = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    private val monthsAz = arrayOf("yan", "fev", "mar", "apr", "may", "iyn", "iyl", "avq", "sen", "okt", "noy", "dek")
    private val monthsRu = arrayOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    private val monthsEn = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private const val CACHE_TTL_MS = 30 * 60 * 1000L

    @Volatile
    private var cachedInfo: WeatherInfo? = null
    @Volatile
    private var cachedCityIdx: Int = -1

    fun currentCityName(context: Context): String {
        val prefs = Prefs(context)
        val idx = prefs.weatherCityIndex.coerceIn(0, cities.lastIndex)
        return cities[idx].localizedName(prefs.languageCode)
    }

    fun formatDateShort(lang: String): String {
        val cal = Calendar.getInstance()
        val dowIdx = (cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
        val dayNum = cal.get(Calendar.DAY_OF_MONTH)
        val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
        val dayStr = when (lang) {
            "az" -> daysAz[dowIdx]
            "en" -> daysEn[dowIdx]
            else -> daysRu[dowIdx]
        }
        val monthStr = when (lang) {
            "az" -> monthsAz[monthIdx]
            "en" -> monthsEn[monthIdx]
            else -> monthsRu[monthIdx]
        }
        return "$dayStr, $dayNum $monthStr"
    }

    fun formatTime(): String {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    fun formatCityDateTime(context: Context): String {
        val lang = Prefs(context).languageCode
        return "${currentCityName(context)} • ${formatDateShort(lang)} ${formatTime()}"
    }

    fun formatCityDate(context: Context): String {
        val lang = Prefs(context).languageCode
        return "${currentCityName(context)} • ${formatDateShort(lang)}"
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
                    "&hourly=temperature_2m,precipitation_probability,weather_code" +
                    "&forecast_days=1&timezone=auto"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000
                    readTimeout = 6000
                    requestMethod = "GET"
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val rootObj = JSONObject(body)
                    val cur = rootObj.getJSONObject("current")
                    val curHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    var curPrecip = 0
                    val nextParts = mutableListOf<String>()
                    val hourly = rootObj.optJSONObject("hourly")
                    if (hourly != null) {
                        val temps = hourly.optJSONArray("temperature_2m")
                        val probs = hourly.optJSONArray("precipitation_probability")
                        val codes = hourly.optJSONArray("weather_code")
                        if (probs != null && curHour in 0 until probs.length()) {
                            curPrecip = probs.optInt(curHour, 0)
                        }
                        if (temps != null && codes != null) {
                            for (step in listOf(2, 4, 6)) {
                                val hIdx = curHour + step
                                if (hIdx in 0 until temps.length()) {
                                    val t = temps.optDouble(hIdx, 0.0).roundToInt()
                                    val s = if (t > 0) "+$t°" else "$t°"
                                    val c = codes.optInt(hIdx, 0)
                                    val em = WeatherInfo(cityIdx, t, t, 0, c, 0, "", 0L).emoji()
                                    val hh = String.format(Locale.US, "%02d:00", hIdx % 24)
                                    nextParts.add("$hh $em $s")
                                }
                            }
                        }
                    }
                    result = WeatherInfo(
                        cityIndex = cityIdx,
                        tempC = cur.getDouble("temperature_2m").roundToInt(),
                        feelsLikeC = cur.optDouble("apparent_temperature", cur.getDouble("temperature_2m")).roundToInt(),
                        windKmh = cur.optDouble("wind_speed_10m", 0.0).roundToInt(),
                        weatherCode = cur.optInt("weather_code", 0),
                        precipProb = curPrecip,
                        nextHoursSummary = nextParts.joinToString("   •   "),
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
