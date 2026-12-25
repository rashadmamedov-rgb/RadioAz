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

    // 0 = Classic layout, 1 = Tile Grid theme
    var layoutStyle: Int
        get() = sp.getInt("layout_style", 0)
        set(value) = sp.edit().putInt("layout_style", value).apply()

    // "az", "ru", "en"
    var languageCode: String
        get() = sp.getString("language_code", "az") ?: "az"
        set(value) = sp.edit().putString("language_code", value).apply()

    fun ensureDefaultAzerbaijaniOnce() {
        if (!sp.contains("language_code")) {
            sp.edit().putString("language_code", "az").apply()
        }
    }

    var firstLaunchDone: Boolean
        get() = sp.getBoolean("first_launch_done", false)
        set(value) = sp.edit().putBoolean("first_launch_done", value).apply()

    var lastSeenVersionCode: Int
        get() = sp.getInt("last_seen_version_code", 25)
        set(value) = sp.edit().putInt("last_seen_version_code", value).apply()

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

    // 0 = Open-Meteo, 1 = Yr.no, 2 = NOAA GFS
    var weatherProvider: Int
        get() = sp.getInt("weather_provider", 0).coerceIn(0, 2)
        set(value) = sp.edit().putInt("weather_provider", value.coerceIn(0, 2)).apply()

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
        get() = sp.getBoolean("show_extra_stations", true)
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

    data class TripSessionState(
        val dayKey: String,
        val distanceMeters: Double,
        val movingTimeMs: Long,
        val maxSpeedKmh: Int,
        val lastElapsedRealtimeMs: Long,
        val lastWallClockMs: Long
    )

    fun loadTripSession(): TripSessionState? {
        if (!sp.contains("trip_session_day_key")) return null
        return TripSessionState(
            dayKey = sp.getString("trip_session_day_key", "") ?: "",
            distanceMeters = java.lang.Double.longBitsToDouble(sp.getLong("trip_session_dist_bits", 0L)),
            movingTimeMs = sp.getLong("trip_session_moving_ms", 0L).coerceAtLeast(0L),
            maxSpeedKmh = sp.getInt("trip_session_max_speed", 0).coerceAtLeast(0),
            lastElapsedRealtimeMs = sp.getLong("trip_session_elapsed_ms", -1L),
            lastWallClockMs = sp.getLong("trip_session_wall_ms", 0L)
        )
    }

    fun saveTripSession(
        dayKey: String,
        distanceMeters: Double,
        movingTimeMs: Long,
        maxSpeedKmh: Int,
        elapsedRealtimeMs: Long,
        wallClockMs: Long
    ) {
        sp.edit()
            .putString("trip_session_day_key", dayKey)
            .putLong("trip_session_dist_bits", java.lang.Double.doubleToRawLongBits(distanceMeters.coerceAtLeast(0.0)))
            .putLong("trip_session_moving_ms", movingTimeMs.coerceAtLeast(0L))
            .putInt("trip_session_max_speed", maxSpeedKmh.coerceAtLeast(0))
            .putLong("trip_session_elapsed_ms", elapsedRealtimeMs.coerceAtLeast(0L))
            .putLong("trip_session_wall_ms", wallClockMs.coerceAtLeast(0L))
            .apply()
    }

    fun clearTripSession() {
        sp.edit()
            .remove("trip_session_day_key")
            .remove("trip_session_dist_bits")
            .remove("trip_session_moving_ms")
            .remove("trip_session_max_speed")
            .remove("trip_session_elapsed_ms")
            .remove("trip_session_wall_ms")
            .apply()
    }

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
        val hasSavedDay = sp.contains("traffic_day_key")
        val hasSavedMonth = sp.contains("traffic_month_key")
        val savedDay = sp.getInt("traffic_day_key", -1)
        val savedMonth = sp.getInt("traffic_month_key", -1)

        val editor = sp.edit()
        var changed = false
        if (!hasSavedDay || savedDay != dayKey) {
            editor.putInt("traffic_day_key", dayKey)
            editor.putLong("traffic_day_bytes", 0L)
            changed = true
        }
        if (!hasSavedMonth || savedMonth != monthKey) {
            editor.putInt("traffic_month_key", monthKey)
            editor.putLong("traffic_month_bytes", 0L)
            changed = true
        }
        if (changed) {
            editor.commit()
        }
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
        val dayKey = currentDayKey()
        sp.edit()
            .putInt("traffic_day_key", dayKey)
            .putLong("traffic_day_bytes", 0L)
            .commit()
    }

    fun resetMonthlyTraffic() {
        val monthKey = currentMonthKey()
        sp.edit()
            .putInt("traffic_month_key", monthKey)
            .putLong("traffic_month_bytes", 0L)
            .commit()
    }
}
```[cite: 13]

Собрать все 3 файла в готовый `.zip` для загрузки на GitHub?
