package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class CanyonPillarsTest {
    @Test fun bothSummitsSurviveTheDistantGridAndHaveSolidWalls() {
        val w = World(MapType.CANYONS)
        for ((x, z) in listOf(-880f to -10640f, -480f to -10880f)) {
            val summit = w.groundHeight(x, z)
            assertTrue(summit > 220f)
            assertEquals(summit, w.rawHeight(x, z), .01f)
            assertEquals(0f, x % 80f, 0f)
            assertEquals(0f, z % 80f, 0f)
            val f = FlightModel(w)
            f.placeInAir(x, 118f, z + 240f, 0f, f.type.cruise)
            repeat(180 * 4) { f.update(1f / 180f, 0f, 0f) }
            assertEquals(FlightPhase.CRASHED, f.phase)
        }
    }

    @Test fun aClearLowRouteContinuesFromTheArchBetweenTheTowers() {
        val w = World(MapType.CANYONS)
        val f = FlightModel(w)
        f.startFreeFlight()
        val h = f.heading
        repeat(22 * 60) {
            repeat(3) { f.update(1f / 180f, 0f, 0f) }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            if (it > 840) {
                for (d in -60..60 step 20) {
                    assertTrue(w.groundHeight(f.x + cos(h)*d, f.z + sin(h)*d) < f.y - 6f)
                }
            }
        }
        assertTrue(f.z < -10880f)
    }

    @Test fun rowOptimisationMatchesDirectSamplingIncludingRunwayAndArches() {
        val w = World(MapType.CANYONS)
        for (z in -56000..86000 step 140) {
            val row = w.valleyAxis(z.toFloat())
            for (dx in -600..600 step 60) {
                val x = row + dx
                assertEquals(w.rawHeight(x, z.toFloat()), w.rawHeight(x, z.toFloat(), row), 0f)
                assertEquals(Canyon.height(x, z.toFloat()), Canyon.height(x, z.toFloat(), row), 0f)
            }
        }
    }
}
