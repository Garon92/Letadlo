package app.letadlo.game

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.hypot

/** Srovnávací pilot. Žádné znalosti budoucích bran, terénu ani náhradní pokusy. */
class DroneLineTest {
    private val dt = 1f / 60f

    @Test
    fun continuousApproachFromRunway() {
        for (map in MapType.entries) {
            val world = World(map)
            // Stejné načtené okolí pro všechny pokusy a stejný režim dotazů jako ve hře.
            for (cz in -2..5) for (cx in -4..3) world.content(cx, cz)
            world.generateForQueries = false
            for (seed in 5L..16L) {
                val f = FlightModel(world, AircraftType.DRONE)
                val m = Missions(world, f.type, seed)
                val result = fly(f, m, if (seed == 5L) 10 else 3)
                assertTrue("$map seed=$seed brána ${m.gates + 1} – $result", result == null)
            }
        }
    }

    private fun fly(f: FlightModel, m: Missions, count: Int): String? {
        var roll = 0f
        var pitch = 0.32f // při roztočení motorů už držíme vzletovou výchylku
        var steerAt = 0
        for (frame in 0 until 80 * 60) {
            val g = m.primaryGoal(f)
            if (f.phase == FlightPhase.AIRBORNE && g != null && frame >= steerAt) {
                // Kontrola směru 10× za sekundu. Posledních 12 m už nedoháníme.
                steerAt = frame + 6
                val dx = g.x - f.x
                val dz = g.z - f.z
                if (hypot(dx, dz) > 12f) {
                    val turn = FlightModel.wrapPi(atan2(dx, -dz) - f.heading)
                    roll = (turn * 0.60f).coerceIn(-0.45f, 0.45f)
                    pitch = ((g.y - f.y) * 0.025f).coerceIn(-0.28f, 0.28f)
                }
            }
            val before = m.gates
            repeat(3) { f.update(dt / 3f, roll, pitch) }
            m.update(dt, f, null)
            if (f.phase == FlightPhase.CRASHED) return "náraz ${f.crashReason}"
            if (f.landings > 0) return "dosednutí"
            if (m.gates == count) return null
            if (m.gates > before) {
                // Po průletu hráč srovná stroj a reaguje na nový cíl za 300 ms.
                roll = 0f
                pitch = 0f
                steerAt = frame + 1 + 18
            } else if (g != null && m.primaryGoal(f) !== g) {
                return "minutí, další pokus by už mířil na náhradní bránu"
            }
        }
        return "čas přes 80 s"
    }
}
