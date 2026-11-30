package com.radioaz.app

data class Station(
    val id: String,
    val name: String,
    val streamUrl: String,
    val subtitle: String = "Azerbaijan FM",
    val colorHex: String = "#2563EB"
)

object StationRepository {
    val defaultStations = listOf(
        Station(
            id = "106_3_fm",
            name = "106.3 FM",
            streamUrl = "https://audiostr.atv.az/106.3fm",
            subtitle = "Azad Azərbaycan 106.3 FM",
            colorHex = "#E11D48"
        ),
        Station(
            id = "106_fm",
            name = "106 FM",
            streamUrl = "https://audiostr.atv.az/106fm",
            subtitle = "106 FM Baku",
            colorHex = "#2563EB"
        )
    )
}
