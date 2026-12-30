package app.letadlo.game

/**
 * Medaile za skóre jednoho letu. Každé letadlo boduje jinak rychle
 * (dopravní let trvá minuty, dron sbírá brány po vteřinách), proto má
 * každé vlastní hranice.
 */
object Medals {
    const val NONE = 0
    const val BRONZE = 1
    const val SILVER = 2
    const val GOLD = 3

    /** Hranice bronz / stříbro / zlato. */
    fun thresholds(type: AircraftType): IntArray = when (type) {
        AircraftType.GLIDER -> intArrayOf(1_000, 4_000, 12_000)
        AircraftType.SPORT -> intArrayOf(5_000, 20_000, 60_000)
        AircraftType.FIGHTER -> intArrayOf(8_000, 30_000, 90_000)
        AircraftType.AIRLINER -> intArrayOf(4_000, 12_000, 30_000)
        AircraftType.HELICOPTER -> intArrayOf(3_000, 10_000, 30_000)
        AircraftType.BOMBER -> intArrayOf(5_000, 20_000, 60_000)
        AircraftType.AIRSHIP -> intArrayOf(3_000, 10_000, 25_000)
        AircraftType.DRONE -> intArrayOf(5_000, 20_000, 60_000)
    }

    fun medal(type: AircraftType, score: Int): Int {
        val t = thresholds(type)
        return when {
            score >= t[2] -> GOLD
            score >= t[1] -> SILVER
            score >= t[0] -> BRONZE
            else -> NONE
        }
    }

    /** Kolik bodů chybí do další medaile (0 = už má zlatou). */
    fun toNext(type: AircraftType, score: Int): Int {
        val m = medal(type, score)
        return if (m == GOLD) 0 else thresholds(type)[m] - score
    }

    fun emoji(medal: Int): String = when (medal) {
        GOLD -> "🥇"
        SILVER -> "🥈"
        BRONZE -> "🥉"
        else -> ""
    }

    fun name(medal: Int): String = when (medal) {
        GOLD -> "zlatá"
        SILVER -> "stříbrná"
        BRONZE -> "bronzová"
        else -> ""
    }

    /** Jméno medaile ve 2. pádě („do zlaté"). */
    fun genitive(medal: Int): String = when (medal) {
        GOLD -> "zlaté"
        SILVER -> "stříbrné"
        BRONZE -> "bronzové"
        else -> ""
    }
}
