package com.radioaz.app

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

data class Station(
    val id: String,
    var name: String,
    var streamUrl: String,
    var subtitle: String = "Azerbaijan FM",
    val mark: String = "",
    val accent: String = "#2563EB",
    val logoAsset: String? = null,
    val logoUrl: String? = null,
    val lowUrl: String? = null,
    val audioKbps: Int = 128,
    var volumePercent: Int = 100,
    var isExtra: Boolean = false
) {
    fun isFrequencyMark(): Boolean {
        val m = mark.trim()
        return m.isNotEmpty() && m.all { it.isDigit() || it == '.' }
    }

    fun displayMark(): String {
        return mark.ifBlank { name.take(6) }
    }

    fun accentColorInt(): Int {
        return try {
            Color.parseColor(accent)
        } catch (_: Exception) {
            Color.parseColor("#2563EB")
        }
    }
}

object StationRepository {

    fun loadAllStations(context: Context): MutableList<Station> {
        val prefs = Prefs(context)
        val savedJson = prefs.customStationsJson
        val defaults = loadDefaultFromAssets(context)
        if (!savedJson.isNullOrBlank()) {
            try {
                val saved = parseArray(JSONArray(savedJson), defaultExtra = false)
                var migrated = false
                for (item in saved) {
                    if (item.id == "powerturkeniyiler" && item.streamUrl == "https://listen.powerapp.com.tr/powerturkeniyiler/mpeg/icecast.audio") {
                        item.streamUrl = "https://listen.powerapp.com.tr/powerpop/mpeg/icecast.audio?/;stream.mp3"
                        migrated = true
                    }
                }
                if (migrated) {
                    saveStations(context, saved)
                }
                // Merge any newly added default extraStations that weren't in an older saved list
                val existingIds = saved.map { it.id }.toSet()
                for (def in defaults) {
                    if (def.id !in existingIds) {
                        saved.add(def)
                    }
                }
                return saved
            } catch (_: Exception) {
            }
        }
        return defaults
    }

    fun loadStations(context: Context): MutableList<Station> {
        val prefs = Prefs(context)
        val all = loadAllStations(context)
        val favs = prefs.favoriteStationIds
        if (prefs.showFavoritesOnly) {
            val filtered = all.filter { it.id in favs }.toMutableList()
            if (filtered.isNotEmpty()) return filtered
        }
        return if (prefs.showExtraStations) {
            all
        } else {
            val primary = all.filter { !it.isExtra }.toMutableList()
            if (primary.isNotEmpty()) primary else all
        }
    }

    fun saveStations(context: Context, stations: List<Station>) {
        val arr = JSONArray()
        for (s in stations) {
            val obj = JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("audioURL", s.streamUrl)
                put("subtitle", s.subtitle)
                put("mark", s.mark)
                put("accent", s.accent)
                if (!s.logoAsset.isNullOrBlank()) put("logoAsset", s.logoAsset)
                if (!s.logoUrl.isNullOrBlank()) put("logoURL", s.logoUrl)
                if (!s.lowUrl.isNullOrBlank()) put("lowURL", s.lowUrl)
                put("audioKbps", s.audioKbps)
                put("volumePercent", s.volumePercent)
                put("isExtra", s.isExtra)
            }
            arr.put(obj)
        }
        Prefs(context).customStationsJson = arr.toString()
    }

    private fun loadDefaultFromAssets(context: Context): MutableList<Station> {
        return try {
            val raw = context.assets.open("stations.json").bufferedReader().use { it.readText() }
            val root = JSONObject(raw)
            val list = parseArray(root.getJSONArray("stations"), defaultExtra = false)
            if (root.has("extraStations")) {
                list.addAll(parseArray(root.getJSONArray("extraStations"), defaultExtra = true))
            }
            list
        } catch (_: Exception) {
            mutableListOf(
                Station(
                    id = "1063fm",
                    name = "106.3 FM",
                    streamUrl = "https://audiostr.atv.az/106.3fm",
                    subtitle = "Milli musiqi, Milli radioda",
                    mark = "106.3",
                    accent = "#E8443A",
                    logoAsset = "logo-1063fm",
                    audioKbps = 192,
                    isExtra = false
                )
            )
        }
    }

    private fun parseArray(arr: JSONArray, defaultExtra: Boolean): MutableList<Station> {
        val list = mutableListOf<Station>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.optString("id", "st_$i")
            val name = o.optString("name", "Radio $i")
            val url = o.optString("audioURL", "")
            if (url.isBlank()) continue
            list.add(
                Station(
                    id = id,
                    name = name,
                    streamUrl = url,
                    subtitle = o.optString("subtitle", "Azerbaijan FM"),
                    mark = o.optString("mark", name.take(6)),
                    accent = o.optString("accent", "#2563EB"),
                    logoAsset = o.optString("logoAsset", "").ifBlank { null },
                    logoUrl = o.optString("logoURL", "").ifBlank { null },
                    lowUrl = o.optString("lowURL", "").ifBlank { null },
                    audioKbps = o.optInt("audioKbps", 128),
                    volumePercent = o.optInt("volumePercent", 100).coerceIn(50, 150),
                    isExtra = o.optBoolean("isExtra", defaultExtra)
                )
            )
        }
        return list
    }
}
