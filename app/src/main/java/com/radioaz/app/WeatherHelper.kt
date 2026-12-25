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
            "az" -> "Yağış: \$precipProb%"
            "en" -> "Rain: \$precipProb%"
            else -> "Дождь: \$precipProb%"
        }
        val windTag = when (lang) {
            "az" -> "\$windKmh km/s"
            "en" -> "\$windKmh km/h"
            else -> "\$windKmh км/ч"
        }
        val prefix = if (isToday) {
            when (lang) {
                "az" -> "\$dayLabel (Bu gün)"
                "en" -> "\$dayLabel (Today)"
                else -> "\$dayLabel (Сегодня)"
            }
        } else {
            dayLabel
        }
        return "\$prefix: ${emoji()}$tempRange • 💧 $rainTag • $windTag"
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
        return "\${emoji()} $sign${tempC}°"
    }

    fun shortLine(lang: String): String {
        val sign = if (tempC > 0) "+" else ""
        return "${emoji()}$sign${tempC}°C,${description(lang).lowercase()}"
    }

    fun detailedLine(lang: String): String {
        val sign = if (tempC > 0) "+" else ""
        val feelSign = if (feelsLikeC > 0) "+" else ""
        val desc = description(lang).lowercase()
        return when (lang) {
            "az" -> "\${emoji()} $sign${tempC}°C, hiss olunur $feelSign${feelsLikeC}°C, $desc, külək ${windKmh} km/s"
            "en" -> "\${emoji()} $sign${tempC}°C, feels like $feelSign${feelsLikeC}°C, $desc, wind${windKmh} km/h"
            else -> "\${emoji()} $sign${tempC}°C, ощущается $feelSign${feelsLikeC}°C, $desc, ветер ${windKmh} км/ч"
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
        return " (\$label)"
    }

    fun dialogBody(lang: String): String {
        val sign = if (tempC > 0) "+" else ""
        val feelSign = if (feelsLikeC > 0) "+" else ""
        val desc = description(lang)
        val dirStr = windDirLabel(lang)
        val gustStr = if (windGustsKmh != null && windGustsKmh > windKmh + 3) {
            when (lang) {
                "az" -> " (güclənmə \${windGustsKmh})"
                "en" -> " (gusts \${windGustsKmh})"
                else -> " (порывы \${windGustsKmh})"
            }
        } else ""

        val lines = mutableListOf<String>()
        lines.add("${emoji()}$desc")
        lines.add(
            when (lang) {
                "az" -> "🌡️ Temperatur: $sign${tempC}°C (hiss: $feelSign${feelsLikeC}°C)"
                "en" -> "🌡️ Temp: $sign${tempC}°C (feels: $feelSign${feelsLikeC}°C)"
                else -> "🌡️ Температура: $sign${tempC}°C (ощ. $feelSign${feelsLikeC}°C)"
            }
        )
        lines.add(
            when (lang) {
                "az" -> "💨 Külək: \${windKmh} km/s$dirStr$gustStr"
                "en" -> "💨 Wind: \${windKmh} km/h$dirStr$gustStr"
                else -> "💨 Ветер: \${windKmh} км/ч$dirStr$gustStr"
            }
        )

        val extraParts = mutableListOf<String>()
        if (humidity != null) {
            extraParts.add(
                when (lang) {
                    "az" -> "💧 Rütubət: \$humidity%"
                    "en" -> "💧 Humidity: \$humidity%"
                    else -> "💧 Влажность: \$humidity%"
                }
            )
        }
        if (pressureHpa != null) {
            val mmHg = (pressureHpa * 0.75006).roundToInt()
            extraParts.add(
                when (lang) {
                    "az" -> "🧭 Təzyiq: \$mmHg mm"
                    "en" -> "🧭 Pressure: \$pressureHpa hPa"
                    else -> "🧭 Давление: \$mmHg мм рт. ст."
                }
            )
        }
        if (extraParts.isNotEmpty()) {
            lines.add(extraParts.joinToString(" • "))
        }

        lines.add(
            when (lang) {
                "az" -> "☔ Yağış ehtimalı: \$precipProb%"
                "en" -> "☔ Rain chance: \$precipProb%"
                else -> "☔ Вероятность дождя: \$precipProb%"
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
        return "\$dayStr, $dayNum$monthStr"
    }

    fun formatDateShort(lang: String): String {
        return formatDayShortFromCalendar(Calendar.getInstance(), lang)
    }

    fun formatTime(): String {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    fun formatCityDateTime(context: Context): String {
        val lang = Prefs(context).languageCode
        return "\${currentCityName(context)} • ${formatDateShort(lang)}${formatTime()}"
    }

    fun formatCityDate(context: Context): String {
        val lang = Prefs(context).languageCode
        return "${currentCityName(context)} •${formatDateShort(lang)}"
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
