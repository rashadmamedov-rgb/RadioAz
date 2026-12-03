package com.radioaz.app

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.getSharedPreferences("radioaz_prefs", Context.MODE_PRIVATE)

    var lastStationIndex: Int
        get() = sp.getInt("last_station_index", 0)
        set(value) = sp.edit().putInt("last_station_index", value).apply()

    var autoPlayOnStart: Boolean
        get() = sp.getBoolean("auto_play_on_start", true)
        set(value) = sp.edit().putBoolean("auto_play_on_start", value).apply()

    var openOnBoot: Boolean
        get() = sp.getBoolean("open_on_boot", true)
        set(value) = sp.edit().putBoolean("open_on_boot", value).apply()

    var wasPlayingLast: Boolean
        get() = sp.getBoolean("was_playing_last", false)
        set(value) = sp.edit().putBoolean("was_playing_last", value).apply()

    // 0 = Dark, 1 = Light, 2 = Auto
    var themeMode: Int
        get() = sp.getInt("theme_mode", 0)
        set(value) = sp.edit().putInt("theme_mode", value).apply()

    // "ru", "az", "en"
    var languageCode: String
        get() = sp.getString("language_code", "ru") ?: "ru"
        set(value) = sp.edit().putString("language_code", value).apply()

    var firstLaunchDone: Boolean
        get() = sp.getBoolean("first_launch_done", false)
        set(value) = sp.edit().putBoolean("first_launch_done", value).apply()

    // "car" or "phone"
    var deviceProfile: String
        get() = sp.getString("device_profile", "car") ?: "car"
        set(value) = sp.edit().putString("device_profile", value).apply()

    // 0 = Full quality, 1 = Save on mobile data
    var mobileDataMode: Int
        get() = sp.getInt("mobile_data_mode", 0)
        set(value) = sp.edit().putInt("mobile_data_mode", value).apply()

    // 0 = Duck, 1 = Pause, 2 = Ignore
    var navFocusMode: Int
        get() = sp.getInt("nav_focus_mode", 0)
        set(value) = sp.edit().putInt("nav_focus_mode", value).apply()

    // Weather settings
    var weatherEnabled: Boolean
        get() = sp.getBoolean("weather_enabled", true)
        set(value) = sp.edit().putBoolean("weather_enabled", value).apply()

    var weatherCityIndex: Int
        get() = sp.getInt("weather_city_index", 0)
        set(value) = sp.edit().putInt("weather_city_index", value).apply()

    // Audio leveling
    var autoVolumeLeveling: Boolean
        get() = sp.getBoolean("auto_volume_leveling", true)
        set(value) = sp.edit().putBoolean("auto_volume_leveling", value).apply()

    var autoVolumeLevelPercent: Int
        get() = sp.getInt("auto_volume_level_percent", 50).coerceIn(0, 100)
        set(value) = sp.edit().putInt("auto_volume_level_percent", value.coerceIn(0, 100)).apply()

    var eqPreset: Int
        get() = sp.getInt("eq_preset", 0)
        set(value) = sp.edit().putInt("eq_preset", value).apply()

    // Floating Panel settings
    var panelAlphaPercent: Int
        get() = sp.getInt("panel_alpha_percent", 85).coerceIn(30, 100)
        set(value) = sp.edit().putInt("panel_alpha_percent", value.coerceIn(30, 100)).apply()

    var panelLocked: Boolean
        get() = sp.getBoolean("panel_locked", false)
        set(value) = sp.edit().putBoolean("panel_locked", value).apply()

    var panelX: Int
        get() = sp.getInt("panel_x", 24)
        set(value) = sp.edit().putInt("panel_x", value).apply()

    var panelY: Int
        get() = sp.getInt("panel_y", 70)
        set(value) = sp.edit().putInt("panel_y", value).apply()

    var panelWidthDp: Int
        get() = sp.getInt("panel_width_dp", 240).coerceIn(170, 460)
        set(value) = sp.edit().putInt("panel_width_dp", value.coerceIn(170, 460)).apply()

    var panelHeightDp: Int
        get() = sp.getInt("panel_height_dp", 390).coerceIn(280, 680)
        set(value) = sp.edit().putInt("panel_height_dp", value.coerceIn(280, 680)).apply()

    var shortcut1Package: String?
        get() = sp.getString("shortcut_1_pkg", null)
        set(value) = sp.edit().putString("shortcut_1_pkg", value).apply()

    var shortcut2Package: String?
        get() = sp.getString("shortcut_2_pkg", null)
        set(value) = sp.edit().putString("shortcut_2_pkg", value).apply()

    var customStationsJson: String?
        get() = sp.getString("custom_stations_json", null)
        set(value) = sp.edit().putString("custom_stations_json", value).apply()

    var showExtraStations: Boolean
        get() = sp.getBoolean("show_extra_stations", false)
        set(value) = sp.edit().putBoolean("show_extra_stations", value).apply()

    var showFavoritesOnly: Boolean
        get() = sp.getBoolean("show_favorites_only", false)
        set(value) = sp.edit().putBoolean("show_favorites_only", value).apply()

    var favoriteStationIds: Set<String>
        get() = sp.getStringSet("favorite_station_ids", emptySet()) ?: emptySet()
        set(value) = sp.edit().putStringSet("favorite_station_ids", value).apply()

    fun isFavorite(stationId: String): Boolean = favoriteStationIds.contains(stationId)

    fun toggleFavorite(stationId: String): Boolean {
        val next = favoriteStationIds.toMutableSet()
        val added = if (next.contains(stationId)) {
            next.remove(stationId)
            false
        } else {
            next.add(stationId)
            true
        }
        favoriteStationIds = next
        return added
    }

    fun spHasAskedLocation(): Boolean = sp.getBoolean("asked_location_perm", false)
    fun markAskedLocation() = sp.edit().putBoolean("asked_location_perm", true).apply()

    fun saveEqBand(band: Int, level: Int) {
        sp.edit().putInt("eq_band_$band", level).apply()
    }

    fun getEqBand(band: Int, defaultLevel: Int): Int {
        return sp.getInt("eq_band_$band", defaultLevel)
    }

    fun applyTheme() {
        val mode = when (themeMode) {
            1 -> AppCompatDelegate.MODE_NIGHT_NO
            2 -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            else -> AppCompatDelegate.MODE_NIGHT_YES
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun applyLanguage() {
        val locales = LocaleListCompat.forLanguageTags(languageCode)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    private fun currentDayKey(): Int {
        val cal = java.util.Calendar.getInstance()
        return cal.get(java.util.Calendar.YEAR) * 10000 +
            (cal.get(java.util.Calendar.MONTH) + 1) * 100 +
            cal.get(java.util.Calendar.DAY_OF_MONTH)
    }

    private fun currentMonthKey(): Int {
        val cal = java.util.Calendar.getInstance()
        return cal.get(java.util.Calendar.YEAR) * 100 + (cal.get(java.util.Calendar.MONTH) + 1)
    }

    private fun ensureTrafficPeriodsCurrent() {
        val dayKey = currentDayKey()
        val monthKey = currentMonthKey()
        val savedDay = sp.getInt("traffic_day_key", dayKey)
        val savedMonth = sp.getInt("traffic_month_key", monthKey)
        val editor = sp.edit()
        if (savedDay != dayKey) {
            editor.putInt("traffic_day_key", dayKey)
            editor.putLong("traffic_day_bytes", 0L)
        }
        if (savedMonth != monthKey) {
            editor.putInt("traffic_month_key", monthKey)
            editor.putLong("traffic_month_bytes", 0L)
        }
        editor.apply()
    }

    fun getDailyTrafficBytes(): Long {
        ensureTrafficPeriodsCurrent()
        return sp.getLong("traffic_day_bytes", 0L).coerceAtLeast(0L)
    }

    fun getMonthlyTrafficBytes(): Long {
        ensureTrafficPeriodsCurrent()
        return sp.getLong("traffic_month_bytes", 0L).coerceAtLeast(0L)
    }

    fun addTrafficBytes(deltaBytes: Long) {
        if (deltaBytes <= 0L) return
        ensureTrafficPeriodsCurrent()
        val nextDay = (sp.getLong("traffic_day_bytes", 0L) + deltaBytes).coerceAtLeast(0L)
        val nextMonth = (sp.getLong("traffic_month_bytes", 0L) + deltaBytes).coerceAtLeast(0L)
        sp.edit()
            .putLong("traffic_day_bytes", nextDay)
            .putLong("traffic_month_bytes", nextMonth)
            .apply()
    }

    fun resetDailyTraffic() {
        ensureTrafficPeriodsCurrent()
        sp.edit().putLong("traffic_day_bytes", 0L).apply()
    }
}
