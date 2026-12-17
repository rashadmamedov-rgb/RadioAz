package com.radioaz.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class RoutePreset(
    val id: String,
    var title: String,
    var lat: Double,
    var lon: Double
) {
    fun hasCoords(): Boolean = lat != 0.0 || lon != 0.0
}

object RoutePresetRepository {
    private const val PREF_KEY = "navigator_route_presets_json"
    private const val ACTIVE_ID_KEY = "navigator_active_route_id"

    fun defaultPresets(): MutableList<RoutePreset> {
        return mutableListOf(
            RoutePreset(id = "home", title = "Дом", lat = 0.0, lon = 0.0),
            RoutePreset(id = "work", title = "Работа", lat = 0.0, lon = 0.0),
            RoutePreset(id = "dacha", title = "Дача", lat = 0.0, lon = 0.0),
            RoutePreset(id = "highway", title = "Трасса", lat = 0.0, lon = 0.0)
        )
    }

    fun loadPresets(context: Context): MutableList<RoutePreset> {
        val sp = context.getSharedPreferences("radioaz_prefs", Context.MODE_PRIVATE)
        val raw = sp.getString(PREF_KEY, null)
        if (raw.isNullOrBlank()) {
            val defs = defaultPresets()
            savePresets(context, defs)
            return defs
        }
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<RoutePreset>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val title = o.optString("title", "").trim()
                if (title.isEmpty()) continue
                list.add(
                    RoutePreset(
                        id = o.optString("id", "route_$i"),
                        title = title,
                        lat = o.optDouble("lat", 0.0),
                        lon = o.optDouble("lon", 0.0)
                    )
                )
            }
            if (list.isEmpty()) defaultPresets() else list
        } catch (_: Exception) {
            defaultPresets()
        }
    }

    fun savePresets(context: Context, presets: List<RoutePreset>) {
        val arr = JSONArray()
        for (p in presets) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("title", p.title)
                    put("lat", p.lat)
                    put("lon", p.lon)
                }
            )
        }
        context.getSharedPreferences("radioaz_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_KEY, arr.toString())
            .apply()
    }

    fun getActivePresetId(context: Context): String? {
        return context.getSharedPreferences("radioaz_prefs", Context.MODE_PRIVATE)
            .getString(ACTIVE_ID_KEY, null)
    }

    fun setActivePresetId(context: Context, id: String?) {
        context.getSharedPreferences("radioaz_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString(ACTIVE_ID_KEY, id)
            .apply()
    }

    fun launchWazeNavigation(context: Context, preset: RoutePreset): Boolean {
        if (!preset.hasCoords()) return false
        return try {
            val uri = Uri.parse("waze://?ll=${preset.lat},${preset.lon}&navigate=yes")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.waze")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            try {
                val fallbackUri = Uri.parse("https://waze.com/ul?ll=${preset.lat},${preset.lon}&navigate=yes")
                val fallbackIntent = Intent(Intent.ACTION_VIEW, fallbackUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
