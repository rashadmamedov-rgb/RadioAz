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

    private const val ICTIMAI_RADIO_URL = "https://stream.itv.az/rtmp:/radio/playlist.m3u8"

    private fun isIctimaiRadio(id: String, name: String): Boolean {
        val cleanId = id.trim().lowercase()
        val cleanName = name.trim().lowercase()
        return cleanId.contains("ictimai") ||
            cleanId.contains("itv") ||
            cleanName.contains("ictimai") ||
            cleanName.contains("içtimai") ||
            cleanName.contains("i̇ctimai")
    }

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

    private fun extraBuiltInStations(): List<Station> {
        return listOf(
            naxcivanRadioStation(),
            Station(
                id = "jazzradioaz",
                name = "Jazz Radio AZ",
                streamUrl = "https://stream.radiojar.com/789upfkg1tpwv",
                subtitle = "Bakı Jazz • Online",
                mark = "JAZZ",
                accent = "#D97706",
                audioKbps = 128,
                isExtra = false
            ),
            Station(
                id = "radioparadisemain",
                name = "Radio Paradise",
                streamUrl = "https://stream.radioparadise.com/aac-320",
                subtitle = "Main Mix • No Ads",
                mark = "RP",
                accent = "#F59E0B",
                lowUrl = "https://stream.radioparadise.com/aac-128",
                audioKbps = 320,
                isExtra = false
            ),
            Station(
                id = "radioparadisemellow",
                name = "Radio Paradise Mellow",
                streamUrl = "https://stream.radioparadise.com/mellow-320",
                subtitle = "Mellow Mix • No Ads",
                mark = "MELLOW",
                accent = "#0D9488",
                lowUrl = "https://stream.radioparadise.com/mellow-128",
                audioKbps = 320,
                isExtra = false
            ),
            Station(
                id = "somafmgroovesalad",
                name = "SomaFM Groove Salad",
                streamUrl = "https://ice1.somafm.com/groovesalad-128-aac",
                subtitle = "Chill / Ambient • No Ads",
                mark = "GROOVE",
                accent = "#10B981",
                audioKbps = 128,
                isExtra = false
            ),
            Station(
                id = "somafm70s",
                name = "SomaFM Left Coast 70s",
                streamUrl = "https://ice1.somafm.com/seventies-128-aac",
                subtitle = "70s Classics • No Ads",
                mark = "70s",
                accent = "#EA580C",
                audioKbps = 128,
                isExtra = false
            ),
            Station(
                id = "somafm80s",
                name = "SomaFM Underground 80s",
                streamUrl = "https://ice1.somafm.com/u80s-128-aac",
                subtitle = "80s Hits & Synth • No Ads",
                mark = "80s",
                accent = "#9333EA",
                audioKbps = 128,
                isExtra = false
            ),
            Station(
                id = "zaycevpop256",
                name = "Zaycev.FM Pop",
                streamUrl = "https://abs.zaycev.fm/pop256k",
                subtitle = "Zaycev.FM • Pop 256k",
                mark = "POP",
                accent = "#EC4899",
                audioKbps = 256,
                isExtra = false
            ),
            Station(
                id = "zaycevlove256",
                name = "Zaycev.FM Love",
                streamUrl = "https://abs.zaycev.fm/love256k",
                subtitle = "Zaycev.FM • Love 256k",
                mark = "LOVE",
                accent = "#F43F5E",
                audioKbps = 256,
                isExtra = false
            ),
            Station(
                id = "zaycevdisco256",
                name = "Zaycev.FM Disco",
                streamUrl = "https://abs.zaycev.fm/disco256k",
                subtitle = "Zaycev.FM • Disco 256k",
                mark = "DISCO",
                accent = "#8B5CF6",
                audioKbps = 256,
                isExtra = false
            ),
            Station(
                id = "laut1000hits",
                name = "1000 Hits",
                streamUrl = "https://1000hits.stream.laut.fm/1000hits",
                subtitle = "Laut.fm • Hits",
                mark = "1000",
                accent = "#06B6D4",
                audioKbps = 128,
                isExtra = false
            ),
            Station(
                id = "lautkapparadio",
                name = "Kappa Radio",
                streamUrl = "https://kapparadio.stream.laut.fm/kapparadio",
                subtitle = "Laut.fm • Radio",
                mark = "KAPPA",
                accent = "#6366F1",
                audioKbps = 128,
                isExtra = false
            )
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
                    if (isIctimaiRadio(item.id, item.name) && item.streamUrl != ICTIMAI_RADIO_URL) {
                        item.streamUrl = ICTIMAI_RADIO_URL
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

                val currentIds = saved.map { it.id }.toMutableSet()
                for (extra in extraBuiltInStations()) {
                    if (extra.id !in currentIds) {
                        saved.add(extra)
                        currentIds.add(extra.id)
                        migrated = true
                    }
                }

                if (migrated) {
                    saveStations(context, saved)
                }

                return saved
            } catch (_: Exception) {
            }
        }
        val defaultIds = defaults.map { it.id }.toMutableSet()
        for (extra in extraBuiltInStations()) {
            if (extra.id !in defaultIds) {
                defaults.add(extra)
                defaultIds.add(extra.id)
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
                )
            ).apply {
                addAll(extraBuiltInStations())
            }
        }
    }

    private fun parseArray(arr: JSONArray, defaultExtra: Boolean): MutableList<Station> {
        val list = mutableListOf<Station>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.optString("id", "st_$i")
            val name = o.optString("name", "Radio $i")
            var url = o.optString("audioURL", "")
            if (url.isBlank() || isRemovedStation(id, name)) continue
            if (isIctimaiRadio(id, name)) {
                url = ICTIMAI_RADIO_URL
            }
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
