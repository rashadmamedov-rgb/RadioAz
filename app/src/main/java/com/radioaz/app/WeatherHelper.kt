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
import java.util.TimeZone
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
    val fetchedAtMs: Long,
    val providerIndex: Int = 0,
    val humidity: Int? = null,
    val pressureHpa: Int? = null,
    val windDirDeg: Int? = null,
    val windGustsKmh: Int? = null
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

    private fun windDirLabel(lang: String): String {
        val deg = windDirDeg ?: return ""
        val dirsRu = arrayOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")
        val dirsAz = arrayOf("Ş", "ŞŞ", "Şq", "CŞ", "C", "CQ", "Q", "ŞQ")
        val dirsEn = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((deg + 22.5) % 360.0) / 45.0).toInt().coerceIn(0, 7)
        val label = when (lang) {
            "az" -> dirsAz[idx]
            "en" -> dirsEn[idx]
            else -> dirsRu[idx]
        }
        return " ($label)"
    }

    fun dialogBody(lang: String): String {
        val sign = if (tempC > 0) "+" else ""
        val feelSign = if (feelsLikeC > 0) "+" else ""
        val desc = description(lang)
        val dirStr = windDirLabel(lang)
        val gustStr = if (windGustsKmh != null && windGustsKmh > windKmh + 3) {
            when (lang) {
                "az" -> " (güclənmə ${windGustsKmh})"
                "en" -> " (gusts ${windGustsKmh})"
                else -> " (порывы ${windGustsKmh})"
            }
        } else ""

        val lines = mutableListOf<String>()
        lines.add("${emoji()} $desc")
        lines.add(
            when (lang) {
                "az" -> "🌡️ Temperatur: $sign${tempC}°C (hiss: $feelSign${feelsLikeC}°C)"
                "en" -> "🌡️ Temp: $sign${tempC}°C (feels: $feelSign${feelsLikeC}°C)"
                else -> "🌡️ Температура: $sign${tempC}°C (ощ. $feelSign${feelsLikeC}°C)"
            }
        )
        lines.add(
            when (lang) {
                "az" -> "💨 Külək: ${windKmh} km/s$dirStr$gustStr"
                "en" -> "💨 Wind: ${windKmh} km/h$dirStr$gustStr"
                else -> "💨 Ветер: ${windKmh} км/ч$dirStr$gustStr"
            }
        )

        val extraParts = mutableListOf<String>()
        if (humidity != null) {
            extraParts.add(
                when (lang) {
                    "az" -> "💧 Rütubət: $humidity%"
                    "en" -> "💧 Humidity: $humidity%"
                    else -> "💧 Влажность: $humidity%"
                }
            )
        }
        if (pressureHpa != null) {
            val mmHg = (pressureHpa * 0.75006).roundToInt()
            extraParts.add(
                when (lang) {
                    "az" -> "🧭 Təzyiq: $mmHg mm"
                    "en" -> "🧭 Pressure: $pressureHpa hPa"
                    else -> "🧭 Давление: $mmHg мм рт. ст."
                }
            )
        }
        if (extraParts.isNotEmpty()) {
            lines.add(extraParts.joinToString(" • "))
        }

        lines.add(
            when (lang) {
                "az" -> "☔ Yağış ehtimalı: $precipProb%"
                "en" -> "☔ Rain chance: $precipProb%"
                else -> "☔ Вероятность дождя: $precipProb%"
            }
        )
        return lines.joinToString("\n")
    }

    fun threeDayForecastText(lang: String): String {
        if (dailyForecast.isEmpty()) return ""
        val header = when (lang) {
            "az" -> "📅 3 günlük proqnoz:"
            "en" -> "📅 3-day forecast:"
            else -> "📅 Прогноз на 3 дня:"
        }
        val rows = dailyForecast.take(3).mapIndexed { idx, day ->
            day.formatLine(lang, isToday = idx == 0)
        }
        return "$header\n${rows.joinToString("\n")}"
    }
}

object WeatherHelper {
    const val PROVIDER_OPEN_METEO = 0
    const val PROVIDER_YR_NO = 1
    const val PROVIDER_NOAA_GFS = 2

    val providerNames = listOf("Open-Meteo", "Yr.no", "NOAA GFS")

    fun providerName(index: Int): String =
        providerNames.getOrElse(index) { providerNames[0] }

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
    private const val CACHE_TTL_MS = 20 * 60 * 1000L

    @Volatile
    private var cachedInfo: WeatherInfo? = null
    @Volatile
    private var cachedCityIdx: Int = -1
    @Volatile
    private var cachedProviderIdx: Int = -1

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
        cachedProviderIdx = -1
    }

    fun fetchWeather(context: Context, force: Boolean = false, onResult: (WeatherInfo?) -> Unit) {
        val prefs = Prefs(context)
        if (!prefs.weatherEnabled) {
            onResult(null)
            return
        }
        val cityIdx = prefs.weatherCityIndex.coerceIn(0, cities.lastIndex)
        val providerIdx = prefs.weatherProvider.coerceIn(0, 2)
        val lang = prefs.languageCode
        val now = System.currentTimeMillis()
        val cached = cachedInfo
        if (!force && cached != null && cachedCityIdx == cityIdx && cachedProviderIdx == providerIdx && (now - cached.fetchedAtMs) < CACHE_TTL_MS) {
            onResult(cached)
            return
        }

        val city = cities[cityIdx]
        executor.execute {
            var result: WeatherInfo? = null
            try {
                result = when (providerIdx) {
                    PROVIDER_YR_NO -> fetchFromYrNo(city, cityIdx, lang)
                    PROVIDER_NOAA_GFS -> fetchFromOpenMeteo(city, cityIdx, PROVIDER_NOAA_GFS, useGfs = true, lang = lang)
                    else -> fetchFromOpenMeteo(city, cityIdx, PROVIDER_OPEN_METEO, useGfs = false, lang = lang)
                }
                if (result != null) {
                    cachedInfo = result
                    cachedCityIdx = cityIdx
                    cachedProviderIdx = providerIdx
                }
            } catch (_: Exception) {
                result = if (cachedCityIdx == cityIdx && cachedProviderIdx == providerIdx) cached else null
            }
            mainHandler.post { onResult(result) }
        }
    }

    private fun fetchFromOpenMeteo(
        city: WeatherCity,
        cityIdx: Int,
        providerIdx: Int,
        useGfs: Boolean,
        lang: String
    ): WeatherInfo? {
        val endpoint = if (useGfs) "https://api.open-meteo.com/v1/gfs" else "https://api.open-meteo.com/v1/forecast"
        val urlStr = endpoint +
            "?latitude=${city.lat}&longitude=${city.lon}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,surface_pressure,wind_speed_10m,wind_direction_10m,wind_gusts_10m" +
            "&hourly=temperature_2m,precipitation_probability,weather_code" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max" +
            "&forecast_days=3&timezone=auto"
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 7000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "RadioAz/3.0")
        }
        return try {
            if (conn.responseCode != 200) return null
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
                if (probs != null && curHour in 0 until probs.length() && !probs.isNull(curHour)) {
                    curPrecip = probs.optInt(curHour, 0)
                }
                if (temps != null && codes != null) {
                    for (step in listOf(2, 4, 6, 8, 10, 12)) {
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
                val count = minOf(3, dMax?.length() ?: 0, dMin?.length() ?: 0)
                val baseCal = Calendar.getInstance()
                for (i in 0 until count) {
                    val dayCal = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, i) }
                    val label = formatDayShortFromCalendar(dayCal, lang)
                    val wCode = dCodes?.optInt(i, 0) ?: 0
                    val tMax = dMax?.optDouble(i, 0.0)?.roundToInt() ?: 0
                    val tMin = dMin?.optDouble(i, 0.0)?.roundToInt() ?: 0
                    val rainPct = dRain?.optInt(i, 0)?.coerceIn(0, 100) ?: 0
                    val windVal = dWind?.optDouble(i, 0.0)?.roundToInt() ?: 0
                    dailyList.add(DailyWeatherDay(label, wCode, tMin, tMax, rainPct, windVal))
                }
                if (i0RainExists(dRain, curPrecip)) {
                    curPrecip = dRain!!.optInt(0, curPrecip).coerceIn(0, 100)
                }
            }

            val tempVal = cur.getDouble("temperature_2m").roundToInt()
            val humVal = if (cur.has("relative_humidity_2m") && !cur.isNull("relative_humidity_2m")) {
                cur.optDouble("relative_humidity_2m").roundToInt()
            } else null
            val pressVal = if (cur.has("surface_pressure") && !cur.isNull("surface_pressure")) {
                cur.optDouble("surface_pressure").roundToInt()
            } else null
            val windDirVal = if (cur.has("wind_direction_10m") && !cur.isNull("wind_direction_10m")) {
                cur.optDouble("wind_direction_10m").roundToInt()
            } else null
            val windGustVal = if (cur.has("wind_gusts_10m") && !cur.isNull("wind_gusts_10m")) {
                cur.optDouble("wind_gusts_10m").roundToInt()
            } else null

            val hoursFormatted = if (nextParts.size > 3) {
                nextParts.take(3).joinToString("  •  ") + "\n" + nextParts.drop(3).joinToString("  •  ")
            } else {
                nextParts.joinToString("  •  ")
            }

            WeatherInfo(
                cityIndex = cityIdx,
                tempC = tempVal,
                feelsLikeC = cur.optDouble("apparent_temperature", tempVal.toDouble()).roundToInt(),
                windKmh = cur.optDouble("wind_speed_10m", 0.0).roundToInt(),
                weatherCode = cur.optInt("weather_code", 0),
                precipProb = curPrecip,
                nextHoursSummary = hoursFormatted,
                dailyForecast = dailyList,
                fetchedAtMs = System.currentTimeMillis(),
                providerIndex = providerIdx,
                humidity = humVal,
                pressureHpa = pressVal,
                windDirDeg = windDirVal,
                windGustsKmh = windGustVal
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchFromYrNo(city: WeatherCity, cityIdx: Int, lang: String): WeatherInfo? {
        val urlStr = String.format(
            Locale.US,
            "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=%.4f&lon=%.4f",
            city.lat,
            city.lon
        )
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 7000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "RadioAz/3.0 (https://github.com/radioaz)")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val rootObj = JSONObject(body)
            val series = rootObj.getJSONObject("properties").getJSONArray("timeseries")
            if (series.length() == 0) return null

            val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val nowMs = System.currentTimeMillis()

            val firstObj = series.getJSONObject(0)
            val firstData = firstObj.getJSONObject("data")
            val firstInst = firstData.getJSONObject("instant").getJSONObject("details")
            val tempC = firstInst.optDouble("air_temperature", 0.0).roundToInt()
            val windMs = firstInst.optDouble("wind_speed", 0.0)
            val windKmh = (windMs * 3.6).roundToInt()
            val humVal = if (firstInst.has("relative_humidity")) firstInst.optDouble("relative_humidity").roundToInt() else null
            val pressVal = if (firstInst.has("air_pressure_at_sea_level")) firstInst.optDouble("air_pressure_at_sea_level").roundToInt() else null
            val windDirVal = if (firstInst.has("wind_from_direction")) firstInst.optDouble("wind_from_direction").roundToInt() else null

            val next1h = firstData.optJSONObject("next_1_hours")
            val next6h = firstData.optJSONObject("next_6_hours")
            val symbolCode = next1h?.optJSONObject("summary")?.optString("symbol_code")
                ?: next6h?.optJSONObject("summary")?.optString("symbol_code")
                ?: "cloudy"
            val wCode = yrSymbolToWmo(symbolCode)
            val precipMm = next1h?.optJSONObject("details")?.optDouble("precipitation_amount", 0.0)
                ?: next6h?.optJSONObject("details")?.optDouble("precipitation_amount", 0.0)
                ?: 0.0
            val curPrecip = if (precipMm >= 1.0) 80 else if (precipMm > 0.0) 45 else 0

            val feelsLike = computeFeelsLike(tempC.toDouble(), windKmh.toDouble()).roundToInt()

            val nextParts = mutableListOf<String>()
            val dayBuckets = linkedMapOf<String, MutableList<Triple<Int, Int, Pair<Int, Double>>>>()
            val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

            for (i in 0 until series.length()) {
                val item = series.getJSONObject(i)
                val timeStr = item.optString("time", "")
                val dt = try { isoFmt.parse(timeStr) } catch (_: Exception) { null } ?: continue
                val diffHours = ((dt.time - nowMs) / 3_600_000L).toInt()
                val data = item.getJSONObject("data")
                val inst = data.getJSONObject("instant").getJSONObject("details")
                val t = inst.optDouble("air_temperature", 0.0).roundToInt()
                val w = (inst.optDouble("wind_speed", 0.0) * 3.6).roundToInt()
                val sym = data.optJSONObject("next_1_hours")?.optJSONObject("summary")?.optString("symbol_code")
                    ?: data.optJSONObject("next_6_hours")?.optJSONObject("summary")?.optString("symbol_code")
                    ?: symbolCode
                val code = yrSymbolToWmo(sym)
                val pMm = data.optJSONObject("next_1_hours")?.optJSONObject("details")?.optDouble("precipitation_amount", 0.0)
                    ?: data.optJSONObject("next_6_hours")?.optJSONObject("details")?.optDouble("precipitation_amount", 0.0)
                    ?: 0.0

                if (diffHours in listOf(2, 4, 6, 8, 10, 12) && nextParts.size < 6) {
                    val cal = Calendar.getInstance().apply { time = dt }
                    val hh = String.format(Locale.US, "%02d:00", cal.get(Calendar.HOUR_OF_DAY))
                    val s = if (t > 0) "+$t°" else "$t°"
                    nextParts.add("$hh ${emojiForCode(code)} $s")
                }

                val dk = dayKeyFmt.format(dt)
                if (dayBuckets.size < 3 || dayBuckets.containsKey(dk)) {
                    dayBuckets.getOrPut(dk) { mutableListOf() }.add(Triple(t, code, w to pMm))
                }
            }

            val dailyList = mutableListOf<DailyWeatherDay>()
            val baseCal = Calendar.getInstance()
            dayBuckets.values.take(3).forEachIndexed { idx, entries ->
                val dayCal = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, idx) }
                val label = formatDayShortFromCalendar(dayCal, lang)
                val tMin = entries.minOf { it.first }
                val tMax = entries.maxOf { it.first }
                val maxWind = entries.maxOf { it.third.first }
                val maxPrecip = entries.maxOf { it.third.second }
                val rainPct = when {
                    maxPrecip >= 2.0 -> 85
                    maxPrecip >= 0.5 -> 60
                    maxPrecip > 0.0 -> 30
                    else -> 0
                }
                val midCode = entries[entries.size / 2].second
                dailyList.add(DailyWeatherDay(label, midCode, tMin, tMax, rainPct, maxWind))
            }

            val hoursFormatted = if (nextParts.size > 3) {
                nextParts.take(3).joinToString("  •  ") + "\n" + nextParts.drop(3).joinToString("  •  ")
            } else {
                nextParts.joinToString("  •  ")
            }

            WeatherInfo(
                cityIndex = cityIdx,
                tempC = tempC,
                feelsLikeC = feelsLike,
                windKmh = windKmh,
                weatherCode = wCode,
                precipProb = curPrecip,
                nextHoursSummary = hoursFormatted,
                dailyForecast = dailyList,
                fetchedAtMs = System.currentTimeMillis(),
                providerIndex = PROVIDER_YR_NO,
                humidity = humVal,
                pressureHpa = pressVal,
                windDirDeg = windDirVal,
                windGustsKmh = null
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun computeFeelsLike(tempC: Double, windKmh: Double): Double {
        return if (tempC <= 10.0 && windKmh >= 5.0) {
            13.12 + 0.6215 * tempC - 11.37 * Math.pow(windKmh, 0.16) + 0.3965 * tempC * Math.pow(windKmh, 0.16)
        } else {
            tempC
        }
    }

    private fun yrSymbolToWmo(symbol: String): Int {
        val s = symbol.lowercase(Locale.US)
        return when {
            s.contains("thunder") -> 95
            s.contains("snow") || s.contains("sleet") -> 71
            s.contains("heavyrain") || s.contains("rainshowers") -> 80
            s.contains("rain") -> 61
            s.contains("fog") -> 45
            s.contains("clearsky") -> 0
            s.contains("fair") -> 1
            s.contains("partlycloudy") -> 2
            s.contains("cloudy") -> 3
            else -> 2
        }
    }

    private fun i0RainExists(dRain: org.json.JSONArray?, fallback: Int): Boolean {
        return dRain != null && dRain.length() > 0 && !dRain.isNull(0) && fallback == 0
    }
}
