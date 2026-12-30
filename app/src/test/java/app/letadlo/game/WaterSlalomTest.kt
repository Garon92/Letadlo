package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class WaterSlalomTest {
    private val race = WaterSlalom()
    private val messages = ArrayList<Popup>()

    // Let v 80 m/s. Rovinu pylonu překročíme ve čtvrtině kroku.
    private fun cross(i: Int, at: Float, offset: Float = 22f, height: Float = 12f, dir: Int = 1) {
        val x = WaterSlalom.x(i) + WaterSlalom.side(i) * offset
        val z = WaterSlalom.z(i)
        race.sample(x - 1f, height, z + dir, at - .0125f, messages)
        race.sample(x + 3f, height, z - dir * 3f, at + .0375f, messages)
    }

    @Test fun startFromEitherEndAndTimeFromFirstToLastCrossing() {
        for (dir in listOf(1, -1)) {
            for (p in 0 until 10) {
                val i = if (dir == 1) p else 9 - p
                cross(i, (if (dir == 1) 3f else 77f) + p * 4f, dir = dir)
                assertEquals(p + 1, race.passed)
                assertEquals(p < 9, race.active)
            }
            assertEquals(36f, race.result, .001f)
            assertEquals(0, race.misses)
            assertEquals(Fx.BIG, messages.last().fx)
        }
    }

    @Test fun errorsCostTimeButThePlayerKeepsFlying() {
        cross(0, 1f)
        cross(1, 5f, offset = 0f)
        assertTrue(race.bend(1, 5.3f) < -1f)
        assertEquals(0f, race.bend(1, 8.3f))
        cross(2, 9f, offset = -20f)
        cross(3, 13f, height = 33f)
        cross(4, 17f, offset = 46f)
        cross(5, 21f, height = 1f)
        for (i in 6..9) cross(i, 1f + 4f * i)
        assertEquals(5, race.misses)
        assertEquals(51f, race.result, .001f)
        assertEquals(5, messages.count { it.fx == Fx.BAD })
    }

    @Test fun noAccidentalEntryOrDoubleCounting() {
        cross(0, 1f, offset = 110f)
        for (i in 1..9) cross(i, 1f + 4f * i)
        assertTrue(messages.isEmpty())
        cross(0, 58f, offset = 8.1f)
        assertTrue(race.active)
        cross(0, 75f)
        assertEquals(1, race.passed)
        race.sample(Islands.LANE_X + 280f, 20f, WaterSlalom.z(0), 83f, messages)
        assertFalse(race.active)
        race.reset()
        cross(2, 1f)
        assertFalse(race.active)
        assertEquals(0, race.passed)
    }

    @Test fun pylonsAndLanesAreOffTheMainChannelAndNeverOnTheShore() {
        val world = World(MapType.ISLANDS)
        for (i in 0 until WaterSlalom.COUNT) {
            for (offset in -4..48 step 2) {
                val x = WaterSlalom.x(i) + offset * WaterSlalom.side(i)
                assertTrue(abs(x - Islands.LANE_X) > 60f)
                assertTrue(world.groundHeight(x, WaterSlalom.z(i)) < -2f)
            }
        }
        for (side in listOf(-1, 1)) {
            val m = SlalomMesh.gate(side)
            assertTrue(m.indexCount / 3 in 100..510)
            assertEquals(32f, m.top)
            assertTrue((0 until m.indexCount).all { m.indices[it] in 0 until m.vertexCount })
        }
    }

    @Test fun straightFlightDoesNotTriggerChallengesOrRequireAChangeOfCourse() {
        val w = World(MapType.ISLANDS)
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, f.type, freeFlight = true)
        f.startFreeFlight(false)
        repeat(58 * 30) {
            repeat(3) { f.update(1f / 90, 0f, 0f) }
            m.update(1f / 30, f, null)
        }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        assertTrue(f.z < WaterSlalom.z(9))
        assertEquals(0, m.slalom!!.passed)
        assertEquals(0, m.score)
        assertNull(Missions(w, f.type, freeFlight = true, alternate = true).slalom)
        assertNull(Missions(w, f.type).slalom)
        assertNull(Missions(w, AircraftType.FIGHTER, freeFlight = true).slalom)
    }
}
