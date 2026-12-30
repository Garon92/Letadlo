package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class BalloonFestivalTest {
    private val map = World(MapType.COUNTRYSIDE)
    private val b = BalloonFestival.fleet.first()

    @Test fun allEnvelopesAndBasketsStayClearOfTheSurfaceAndOfEachOther() {
        for (i in 0..1800) {
            val time = i * .5f
            for ((j, a) in BalloonFestival.fleet.withIndex()) {
                val x = a.x(time)
                val z = a.z(time)
                val y = a.y(time)
                if (i % 20 == 0) assertTrue(y - 19f > map.surfaceHeight(x, z) + 10f)
                assertTrue(BalloonFestival.hit(x, y, z, .45f, time))
                assertTrue(BalloonFestival.hit(x, y - 18.5f, z, .45f, time))
                for (p in 0 until j) {
                    val other = BalloonFestival.fleet[p]
                    assertTrue(abs(x - other.x(time)) > 22f || abs(z - other.z(time)) > 22f)
                }
            }
        }
    }

    @Test fun pilotCanSkimBelowTheBasketButNotCutThroughIt() {
        val t = 75f
        val x = b.x(t)
        val y = b.y(t)
        val z = b.z(t)
        assertFalse(b.hit(x, y - 22.1f, z, 3f, t))
        assertTrue(b.hit(x, y - 21.9f, z, 3f, t))
        assertFalse(b.hit(x + 7f, y - 16f, z, 1f, t))
        assertTrue(b.hit(x + 9.5f, y, z, 1f, t))
        assertFalse(b.hit(x + 6f, y + 10f, z, .45f, t))
        val f = FlightModel(map)
        f.placeInAir(b.x(1f), b.y(1f) - 18f, b.z(1f) + f.type.cruise, 0f, f.type.cruise)
        repeat(205) { f.update(1f / 180f, 0f, 0f) }
        assertEquals(CrashReason.BALLOON, f.crashReason)
        assertFalse(BalloonFestival.hit(x, y, z, 1f, 90f))
    }

    @Test fun sportPilotHasToClimbForTheTrickOnTheLake() {
        fun fly(pitch: Float): Int {
            val f = FlightModel(map)
            val m = Missions(map, f.type, freeFlight = true)
            f.startFreeFlight(alternate = true)
            repeat(60 * 15) { i ->
                repeat(3) { f.update(1f / 180f, 0f, if (i in 222 until 348) pitch else 0f) }
                m.update(1f / 60f, f, null)
            }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertEquals(0, m.score)
            return m.popups.count { it.text == "Pod košem!" }
        }
        assertEquals(0, fly(0f))
        assertEquals(1, fly(.16f))
    }

    @Test fun fastCrossingCannotSkipTheBasketOrEarnASecondPassByHangingAround() {
        val f = FlightModel(map, AircraftType.FIGHTER)
        val pass = BasketPass()
        fun fly(x: Float, y: Float, z: Float): Boolean {
            f.placeInAir(b.x(0f) + x, b.y(0f) + y, b.z(0f) + z, 0f, 470f)
            return pass.update(f)
        }
        assertFalse(fly(0f, -31f, 30f))
        assertTrue(fly(0f, -31f, -30f))
        assertFalse(fly(0f, -31f, 30f))
        pass.reset()
        assertFalse(fly(11f, -31f, -30f))
        assertFalse(fly(11f, -31f, 30f))
        assertFalse(fly(0f, -49f, -30f))
        assertFalse(fly(0f, -49f, 30f))
    }
}
