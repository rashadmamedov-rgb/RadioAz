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
    var lowUrl: String? = null,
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
                id = "zaycevfmpop",
                name = "Зайцев.FM Pop",
                streamUrl = "https://abs.zaycev.fm/pop128k",
                subtitle = "Поп-хиты • Без рекламы",
                mark = "POP",
                accent = "#EC4899",
                audioKbps = 128,
                isExtra = false
            ),
            Station(
                id = "zaycevfmdisco",
                name = "Зайцев.FM Disco",
                streamUrl = "https://abs.zaycev.fm/disco128k",
                subtitle = "Диско-хиты • Без рекламы",
                mark = "DISCO",
                accent = "#8B5CF6",
                audioKbps = 128,
                isExtra = false
            ),
            Station(
                id = "zaycevfmlove",
                name = "Зайцев.FM Love",
                streamUrl = "https://abs.zaycev.fm/love128k",
                subtitle = "Романтика и хиты • Без рекламы",
                mark = "LOVE",
                accent = "#F43F5E",
                audioKbps = 128,
                isExtra = false
            ),
            Station(
                id = "onefmtop40",
                name = "1.FM Top 40",
                streamUrl = "http://strm112.1.fm/top40_mobile_mp3",
                subtitle = "Pop Hits • No Ads",
                mark = "TOP 40",
                accent = "#EF4444",
                audioKbps = 128,
                isExtra = false
            )
        )
    }

    private fun normalizeUrl(url: String): String {
        return url.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
            .lowercase()
    }

    private fun isRemovedStation(id: String, name: String): Boolean {
        val cleanId = id.trim().lowercase()
        val cleanName = name.trim().lowercase()
        return cleanId == "radiocuore" ||
            cleanId == "radiofenomen" ||
            cleanId == "101rutop90s" ||
            cleanId == "record90s" ||
            cleanId == "onefmtop40ballads" ||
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
                val rawSaved = parseArray(JSONArray(savedJson), defaultExtra = false)
                val saved = mutableListOf<Station>()
                val seenIds = mutableSetOf<String>()
                val seenUrls = mutableSetOf<String>()
                var migrated = false

                for (item in rawSaved) {
                    if (isRemovedStation(item.id, item.name)) {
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
                    if (item.id == "zaycevfmpop" && item.streamUrl.contains("cdnvideo.ru")) {
                        item.streamUrl = "https://abs.zaycev.fm/pop128k"
                        item.lowUrl = null
                        item.audioKbps = 128
                        migrated = true
                    }
                    if (item.id == "zaycevfmdisco" && item.streamUrl.contains("cdnvideo.ru")) {
                        item.streamUrl = "https://abs.zaycev.fm/disco128k"
                        item.lowUrl = null
                        item.audioKbps = 128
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

                    val normId = item.id.trim().lowercase()
                    val normUrl = normalizeUrl(item.streamUrl)
                    if (normId in seenIds || (normUrl.isNotEmpty() && normUrl in seenUrls)) {
                        migrated = true
                        continue
                    }
                    seenIds.add(normId)
                    if (normUrl.isNotEmpty()) seenUrls.add(normUrl)
                    saved.add(item)
                }

                for (def in defaults) {
                    val normId = def.id.trim().lowercase()
                    val normUrl = normalizeUrl(def.streamUrl)
                    if (!isRemovedStation(def.id, def.name) &&
                        normId !in seenIds &&
                        (normUrl.isEmpty() || normUrl !in seenUrls)
                    ) {
                        seenIds.add(normId)
                        if (normUrl.isNotEmpty()) seenUrls.add(normUrl)
                        saved.add(def)
                        migrated = true
                    }
                }

                for (extra in extraBuiltInStations()) {
                    val normId = extra.id.trim().lowercase()
                    val normUrl = normalizeUrl(extra.streamUrl)
                    if (normId !in seenIds && (normUrl.isEmpty() || normUrl !in seenUrls)) {
                        seenIds.add(normId)
                        if (normUrl.isNotEmpty()) seenUrls.add(normUrl)
                        saved.add(extra)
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

        val combined = mutableListOf<Station>()
        val seenIds = mutableSetOf<String>()
        val seenUrls = mutableSetOf<String>()
        for (st in defaults) {
            val normId = st.id.trim().lowercase()
            val normUrl = normalizeUrl(st.streamUrl)
            if (normId !in seenIds && (normUrl.isEmpty() || normUrl !in seenUrls)) {
                seenIds.add(normId)
                if (normUrl.isNotEmpty()) seenUrls.add(normUrl)
                combined.add(st)
            }
        }
        for (extra in extraBuiltInStations()) {
            val normId = extra.id.trim().lowercase()
            val normUrl = normalizeUrl(extra.streamUrl)
            if (normId !in seenIds && (normUrl.isEmpty() || normUrl !in seenUrls)) {
                seenIds.add(normId)
                if (normUrl.isNotEmpty()) seenUrls.add(normUrl)
                combined.add(extra)
            }
        }
        return combined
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
