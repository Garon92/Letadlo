package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterRunTest {
    @Test
    fun allAircraftCanSkimTheLakeAndPullUpInFreeFlight() {
        val world = World(MapType.COUNTRYSIDE)
        for (type in AircraftType.entries) {
            val f = FlightModel(world, type)
            val m = Missions(world, type, freeFlight = true)
            f.placeInAir(-1500f, f.gearHeight + WaterRun.ceiling(type) * 0.8f, 6150f, 0f, minOf(type.cruise, 165f))
            repeat(260) { frame ->
                repeat(3) { f.update(1f / 180f, 0f, if (frame < 140) 0f else 0.7f) }
                m.update(1f / 60f, f, null)
            }
            assertEquals(type.name, FlightPhase.AIRBORNE, f.phase)
            val pass = m.popups.filter { it.text.startsWith("Nad hladinou") }
            assertEquals(type.name, 1, pass.size)
            assertTrue(pass.single().text.endsWith(" m"))
            assertEquals(Fx.WHOOSH, pass.single().fx)
            assertEquals(0, pass.single().points)
            assertTrue(m.score == 0 && m.multiplier == 1 && m.goals.isEmpty())
        }
    }

    @Test
    fun oneCompletedPassGivesABoundedBonusWithoutRaisingCombo() {
        val world = World(MapType.COUNTRYSIDE)
        val f = FlightModel(world, AircraftType.SPORT)
        val m = Missions(world, f.type)
        f.placeInAir(-1500f, 5f, 6150f, 0f, f.type.cruise)
        repeat(210) { frame ->
            f.update(1f / 60f, 0f, if (frame < 120) 0f else 0.7f)
            m.update(1f / 60f, f, null)
        }
        val pass = m.popups.single { it.text.startsWith("Nad hladinou") }
        assertTrue(pass.points in 120..360)
        assertTrue(m.score >= pass.points)
        assertEquals(1, m.multiplier)
    }

    @Test
    fun shortBreakAddsNoDistanceAndLongBreakEndsThePassOnce() {
        val run = WaterRun(AircraftType.SPORT)
        repeat(10) { assertEquals(0, run.sample(0.1f, 10f * (it + 1), true)) }
        assertEquals(0, run.sample(0.1f, 112f, false))
        repeat(10) { assertEquals(0, run.sample(0.1f, 112f + 10f * (it + 1), true)) }
        assertEquals(200, run.sample(0.1f, 234f, false))
        repeat(10) { assertEquals(0, run.sample(0.1f, 234f, false)) }
    }

    @Test
    fun hoveringDivingAndRestartDoNotGivePhantomDistance() {
        val run = WaterRun(AircraftType.FIGHTER)
        repeat(6) { run.sample(0.1f, 60f * (it + 1), true) }
        repeat(100) { assertEquals(0, run.sample(0.1f, 360f, true)) }
        repeat(15) { run.sample(0.1f, 360f + 30f * (it + 1), true) }
        run.reset()
        repeat(3) { assertEquals(0, run.sample(0.1f, 30f * (it + 1), true)) }
        assertEquals(0, run.sample(0.1f, 120f, false))
    }
}
