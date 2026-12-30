package app.letadlo.game

enum class MapType(val title: String) {
    MOUNTAINS("Hory"),
    CANYONS("Kaňony"),
    CITY("Město"),
    COUNTRYSIDE("Krajina"),
    ISLANDS("Ostrovy");

    companion object {
        fun fromName(name: String?): MapType = entries.firstOrNull { it.name == name } ?: COUNTRYSIDE
    }
}
