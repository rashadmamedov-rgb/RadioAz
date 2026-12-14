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
    var mark: String = "",
    val accent: String = "#2563EB",
    val logoAsset: String? = null,
    var logoUrl: String? = null,
    val lowUrl: String? = null,
    var audioKbps: Int = 128,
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

    private fun naxcivanRadioStation(): Station {
        return Station(
            id = "naxcivan1041fm",
            name = "Naxçıvan Radiosu",
            streamUrl = "https://radio-stream.ntv.az/live",
            subtitle = "Naxçıvan FM • 104.1",
            mark = "104.1",
            accent = "#0EA5E9",
            audioKbps = 128,
            isExtra = false
        )
    }

    private fun isRemovedStation(id: String, name: String): Boolean {
        val cleanId = id.trim().lowercase()
        val cleanName = name.trim().lowercase()
        return cleanId == "radiocuore" ||
            cleanId == "radiofenomen" ||
            cleanId == "101rutop90s" ||
            cleanId == "record90s" ||
            cleanName.contains("cuore") ||
            cleanName.contains("fenomen") ||
            cleanName.contains("record 90")
    }

    fun loadAllStations(context: Context): MutableList<Station> {
        val prefs = Prefs(context)
        val savedJson = prefs.customStationsJson
        val defaults = loadDefaultFromAssets(context)
        val defaultsById = defaults.associateBy { it.id }

        if (!savedJson.isNullOrBlank()) {
            try {
                val saved = parseArray(JSONArray(savedJson), defaultExtra = false)
                var migrated = false

                val iterator = saved.iterator()
                while (iterator.hasNext()) {
                    val item = iterator.next()
                    if (isRemovedStation(item.id, item.name)) {
                        iterator.remove()
                        migrated = true
                        continue
                    }
                    if (item.id == "powerturkeniyiler" && item.streamUrl == "https://listen.powerapp.com.tr/powerturkeniyiler/mpeg/icecast.audio") {
                        item.streamUrl = "https://listen.powerapp.com.tr/powerpop/mpeg/icecast.audio?/;stream.mp3"
                        migrated = true
                    }
                    if (item.id == "radiocto" && item.streamUrl.contains("radyohizmeti.com/radiocto")) {
                        item.streamUrl = "https://yayin5.radyohizmeti.com/8140/stream"
                        migrated = true
                    }
                    val defMatch = defaultsById[item.id]
                    if (defMatch != null) {
                        if (item.logoUrl.isNullOrBlank() && !defMatch.logoUrl.isNullOrBlank()) {
                            item.logoUrl = defMatch.logoUrl
                            migrated = true
                        }
                        if (item.id == "palnostalji90s" && item.streamUrl != defMatch.streamUrl) {
                            item.streamUrl = defMatch.streamUrl
                            migrated = true
                        }
                    }
                }

                val existingIds = saved.map { it.id }.toSet()
                for (def in defaults) {
                    if (def.id !in existingIds && !isRemovedStation(def.id, def.name)) {
                        saved.add(def)
                        migrated = true
                    }
                }

                val naxcivan = naxcivanRadioStation()
                if (naxcivan.id !in saved.map { it.id }) {
                    saved.add(naxcivan)
                    migrated = true
                }

                if (migrated) {
                    saveStations(context, saved)
                }

                return saved
            } catch (_: Exception) {
            }
        }
        val naxcivan = naxcivanRadioStation()
        if (defaults.none { it.id == naxcivan.id }) {
            defaults.add(naxcivan)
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
        // Все каналы собраны в общем списке «Радиостанции» независимо от isExtra и сценария установки/обновления
        return all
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
                list.addAll(parseArray(root.getJSONArray("extraStations"), defaultExtra = false))
            }
            list.filterNot { isRemovedStation(it.id, it.name) }.toMutableList()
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
                ),
                naxcivanRadioStation()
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
            if (url.isBlank() || isRemovedStation(id, name)) continue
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
