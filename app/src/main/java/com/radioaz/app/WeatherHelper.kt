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

data class DailyWeatherDay(
    val dayLabel: String,
    val weatherCode: Int,
    val tempMinC: Int,
    val tempMaxC: Int,
    val precipProb: Int,
    val windKmh: Int
) {
    fun emoji(): String = WeatherHelper.emojiForCode(weatherCode)

    fun formatLine(lang: String, isToday: Boolean): String {
        val minSign = if (tempMinC > 0) "+" else ""
        val maxSign = if (tempMaxC > 0) "+" else ""
        val tempRange = "$minSign${tempMinC}°..$maxSign${tempMaxC}°"
        val rainTag = when (lang) {
            "az" -> "Yağış: $precipProb%"
            "en" -> "Rain: $precipProb%"
            else -> "Дождь: $precipProb%"
        }
        val windTag = when (lang) {
            "az" -> "$windKmh km/s"
            "en" -> "$windKmh km/h"
            else -> "$windKmh км/ч"
        }
        val prefix = if (isToday) {
            when (lang) {
                "az" -> "$dayLabel (Bu gün)"
                "en" -> "$dayLabel (Today)"
                else -> "$dayLabel (Сегодня)"
            }
        } else {
            dayLabel
        }
        return "$prefix: ${emoji()} $tempRange • 💧 $rainTag • $windTag"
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
    val dailyForecast: List<DailyWeatherDay> = emptyList(),
    val fetchedAtMs: Long
) {
    fun cityName(lang: String): String {
        val idx = cityIndex.coerceIn(0, WeatherHelper.cities.lastIndex)
        return WeatherHelper.cities[idx].localizedName(lang)
    }

    fun emoji(): String = WeatherHelper.emojiForCode(weatherCode)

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
        val rainNowLabel = when (lang) {
            "az" -> "Yağış ehtimalı"
            "en" -> "Rain chance"
            else -> "Вероятность дождя"
        }
        return when (lang) {
            "az" -> "${emoji()} $desc\nTemperatur: $sign${tempC}°C (hiss: $feelSign${feelsLikeC}°C)\n$rainNowLabel: $precipProb% • Külək: ${windKmh} km/s"
            "en" -> "${emoji()} $desc\nTemp: $sign${tempC}°C (feels: $feelSign${feelsLikeC}°C)\n$rainNowLabel: $precipProb% • Wind: ${windKmh} km/h"
            else -> "${emoji()} $desc\nТемпература: $sign${tempC}°C (ощ. $feelSign${feelsLikeC}°C)\n$rainNowLabel: $precipProb% • Ветер: ${windKmh} км/ч"
        }
    }

    fun threeDayForecastText(lang: String): String {
        if (dailyForecast.isEmpty()) return ""
        val header = when (lang) {
            "az" -> "3 günlük proqnoz:"
            "en" -> "3-day forecast:"
            else -> "Прогноз на 3 дня:"
        }
        val rows = dailyForecast.take(3).mapIndexed { idx, day ->
            day.formatLine(lang, isToday = idx == 0)
        }
        return "$header\n${rows.joinToString("\n")}"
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

    fun emojiForCode(weatherCode: Int): String = when (weatherCode) {
        0 -> "☀️"
        1, 2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
        71, 73, 75, 77, 85, 86 -> "❄️"
        95, 96, 99 -> "⛈️"
        else -> "🌤️"
    }

    fun currentCityName(context: Context): String {
        val prefs = Prefs(context)
        val idx = prefs.weatherCityIndex.coerceIn(0, cities.lastIndex)
        return cities[idx].localizedName(prefs.languageCode)
    }

    private fun formatDayShortFromCalendar(cal: Calendar, lang: String): String {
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

    fun formatDateShort(lang: String): String {
        return formatDayShortFromCalendar(Calendar.getInstance(), lang)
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
        val lang = prefs.languageCode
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
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max" +
                    "&forecast_days=3&timezone=auto"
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
                                    val em = emojiForCode(c)
                                    val hh = String.format(Locale.US, "%02d:00", hIdx % 24)
                                    nextParts.add("$hh $em $s")
                                }
                            }
                        }
                    }

                    val dailyList = mutableListOf<DailyWeatherDay>()
                    val daily = rootObj.optJSONObject("daily")
                    if (daily != null) {
                        val dCodes = daily.optJSONArray("weather_code")
                        val dMax = daily.optJSONArray("temperature_2m_max")
                        val dMin = daily.optJSONArray("temperature_2m_min")
                        val dRain = daily.optJSONArray("precipitation_probability_max")
                        val dWind = daily.optJSONArray("wind_speed_10m_max")
                        val count = minOf(
                            3,
                            dMax?.length() ?: 0,
                            dMin?.length() ?: 0
                        )
                        val baseCal = Calendar.getInstance()
                        for (i in 0 until count) {
                            val dayCal = (baseCal.clone() as Calendar).apply {
                                add(Calendar.DAY_OF_YEAR, i)
                            }
                            val label = formatDayShortFromCalendar(dayCal, lang)
                            val wCode = dCodes?.optInt(i, 0) ?: 0
                            val tMax = dMax?.optDouble(i, 0.0)?.roundToInt() ?: 0
                            val tMin = dMin?.optDouble(i, 0.0)?.roundToInt() ?: 0
                            val rainPct = dRain?.optInt(i, 0)?.coerceIn(0, 100) ?: 0
                            val windVal = dWind?.optDouble(i, 0.0)?.roundToInt() ?: 0
                            dailyList.add(
                                DailyWeatherDay(
                                    dayLabel = label,
                                    weatherCode = wCode,
                                    tempMinC = tMin,
                                    tempMaxC = tMax,
                                    precipProb = rainPct,
                                    windKmh = windVal
                                )
                            )
                        }
                        if (i0RainExists(dRain, curPrecip)) {
                            curPrecip = dRain!!.optInt(0, curPrecip).coerceIn(0, 100)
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
                        dailyForecast = dailyList,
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

    private fun i0RainExists(dRain: org.json.JSONArray?, fallback: Int): Boolean {
        return dRain != null && dRain.length() > 0 && !dRain.isNull(0) && fallback == 0
    }
}
