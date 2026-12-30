package app.letadlo.game

/** Souhrn jednoho letu pro statistiky a úspěchy. */
class FlightStats(
    val aircraft: AircraftType,
    val tookOff: Boolean,
    val airTime: Float,
    val distance: Float,
    val score: Int,
    /** Nejvyšší rychlost (m/s). */
    val maxSpeed: Float,
    val bestCombo: Int,
    val rings: Int,
    val targets: Int,
    val rescued: Int,
    val landings: Int,
    val bestLandingStars: Int,
    val gates: Int,
    val laps: Int,
    val aerobatics: Int,
    val nearMisses: Int,
    val trafficPasses: Int,
    val airlinerFlights: Int,
) {
    /** Let v jednom řetězci, aby šel rozdělaný uložit (opak [decode]). */
    fun encode(): String = listOf(
        aircraft.name, tookOff, airTime, distance, score, maxSpeed, bestCombo, rings, targets, rescued, landings,
        bestLandingStars, gates, laps, aerobatics, nearMisses, trafficPasses, airlinerFlights,
    ).joinToString(";")

    companion object {
        fun decode(text: String): FlightStats? = try {
            val v = text.split(';')
            FlightStats(
                AircraftType.valueOf(v[0]), v[1].toBoolean(), v[2].toFloat(), v[3].toFloat(), v[4].toInt(), v[5].toFloat(),
                v[6].toInt(), v[7].toInt(), v[8].toInt(), v[9].toInt(), v[10].toInt(), v[11].toInt(), v[12].toInt(),
                v[13].toInt(), v[14].toInt(), v[15].toInt(), v[16].toInt(), v[17].toInt(),
            )
        } catch (e: RuntimeException) {
            null // jiná verze hry
        }
    }
}

/** Součty přes všechny lety (ukládá je Records). */
class Totals(
    var flights: Int = 0,
    var airTime: Float = 0f,
    var distance: Float = 0f,
    var score: Long = 0L,
    var rings: Int = 0,
    var targets: Int = 0,
    var rescues: Int = 0,
    var landings: Int = 0,
    var gates: Int = 0,
    var aerobatics: Int = 0,
    /** Těsné průlety kolem překážek i cizích letadel. */
    var closeCalls: Int = 0,
    /** Nejvyšší rychlost (m/s). */
    var topSpeed: Float = 0f,
    var bestCombo: Int = 1,
    /** Bit za každé letadlo, se kterým hráč aspoň jednou vzlétl. */
    var aircraftMask: Int = 0,
) {
    /** Připočte let (jen pokud se letadlo vůbec odlepilo od země). */
    fun add(f: FlightStats) {
        if (!f.tookOff) return
        flights++
        airTime += f.airTime
        distance += f.distance
        score += f.score
        rings += f.rings
        targets += f.targets
        rescues += f.rescued
        landings += f.landings
        gates += f.gates
        aerobatics += f.aerobatics
        closeCalls += f.nearMisses + f.trafficPasses
        topSpeed = maxOf(topSpeed, f.maxSpeed)
        bestCombo = maxOf(bestCombo, f.bestCombo)
        aircraftMask = aircraftMask or (1 shl f.aircraft.ordinal)
    }
}

/** Úspěchy – drobné cíle napříč všemi letadly. */
object Achievements {

    class Def(
        val id: String,
        val icon: String,
        val title: String,
        val desc: String,
        val test: (Totals, FlightStats, Int) -> Boolean,
    )

    val ALL: List<Def> = listOf(
        Def("takeoff", "🛫", "Ve vzduchu", "první vzlet") { _, f, _ -> f.tookOff },
        Def("aerobat", "🌀", "Akrobat", "looping nebo výkrut") { t, _, _ -> t.aerobatics >= 1 },
        Def("mach", "💥", "Zvuková bariéra", "rychleji než zvuk") { t, _, _ -> t.topSpeed > FlightModel.SPEED_OF_SOUND },
        Def("butter", "🧈", "Jako po másle", "přistání za ★★★") { _, f, _ -> f.bestLandingStars >= 3 },
        Def("combo8", "🔥", "Kombo ×8", "nejvyšší násobič") { t, _, _ -> t.bestCombo >= Missions.MAX_MULT },
        Def("rescuer", "🚑", "Záchranář", "5 zachráněných") { t, _, _ -> t.rescues >= 5 },
        Def("sharpshooter", "🎯", "Ostrostřelec", "25 zničených cílů") { t, _, _ -> t.targets >= 25 },
        Def("racer", "🏁", "Závodník", "úsek 10 bran dronem") { _, f, _ -> f.laps >= 1 },
        Def("captain", "🧑‍✈️", "Kapitán", "dokončený let dopravním letadlem") { _, f, _ -> f.airlinerFlights >= 1 },
        Def("daredevil", "😎", "Odvážlivec", "25 těsných průletů") { t, _, _ -> t.closeCalls >= 25 },
        Def("golden", "🥇", "Zlatý pilot", "zlatá medaile") { _, _, medal -> medal >= Medals.GOLD },
        Def("traveller", "🗺️", "Cestovatel", "celkem 100 km ve vzduchu") { t, _, _ -> t.distance >= 100_000f },
        Def("allplanes", "🛩️", "Všechno umím", "vzlet se všemi 7 stroji") { t, _, _ ->
            t.aircraftMask == (1 shl AircraftType.entries.size) - 1
        },
    )

    /** Úspěchy splněné po tomto letu, které ještě nebyly odemčené. */
    fun newlyUnlocked(totals: Totals, flight: FlightStats, medal: Int, already: Set<String>): List<Def> =
        ALL.filter { it.id !in already && it.test(totals, flight, medal) }
}
