package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class AirBrakeTest {
    private val world = World(MapType.COUNTRYSIDE)
    private fun jet(speed: Float) = FlightModel(world, AircraftType.FIGHTER).apply {
        placeInAir(0f, 2600f, 0f, 0f, speed)
    }

    private fun FlightModel.fly(frames: Int, turn: Float = 0f) {
        repeat(frames) { update(1f / 60f, turn, 0f) }
        assertEquals(FlightPhase.AIRBORNE, phase)
    }

    @Test fun panelMovesWithDragAndRetractsAsThrustReturns() {
        val f = jet(560f)
        f.airBrakeInput = true
        f.fly(12)
        assertEquals(.5f, f.airBrake, .002f)
        // V první pětině sekundy štít teprve otvírá, rychlost klesne asi o 5 m/s.
        assertEquals(555f, f.speed, 1.5f)
        // Při nejvýše 5 g trvá přibrzdění pod Mach 1 téměř pět sekund.
        f.fly(300)
        assertEquals(1f, f.airBrake, 0f)
        assertTrue(f.speed < FlightModel.SPEED_OF_SOUND)
        f.fly(720)
        assertTrue(f.speed in 175f..181f)
        f.airBrakeInput = false
        f.fly(20)
        assertEquals(0f, f.airBrake, 0f)
        f.fly(540)
        assertTrue(f.speed > FlightModel.SPEED_OF_SOUND)
        assertEquals(2, f.machCrossings)
    }

    @Test fun sameStickMakesATighterReturnAndDoesNotStallWithTheBrakeHeld() {
        val fast = jet(590f)
        val slow = jet(590f)
        slow.airBrakeInput = true
        for (f in listOf(slow, fast)) f.fly(630, 1f)
        // Po přibrzdění lze se stejnou výchylkou křídel otočit kurz rychleji.
        assertTrue(abs(slow.heading) > 1.25f * abs(fast.heading))
        assertTrue(abs(slow.heading) > 2f)
        assertTrue(hypot(slow.x, slow.z) < .68f * hypot(fast.x, fast.z))
        slow.fly(960, 1f)
        assertTrue(slow.speed in 145f..160f)
        assertEquals(2600f, slow.y, .01f)
    }

    @Test fun resetReleasesTheControlAndOtherAircraftCannotDeployIt() {
        val f = jet(175f)
        f.airBrakeInput = true
        f.fly(60)
        f.reset()
        assertFalse(f.airBrakeInput)
        assertEquals(0f, f.airBrake, 0f)
        val sport = FlightModel(world, AircraftType.SPORT)
        sport.placeInAir(0f, 1200f, 0f, 0f, 60f)
        sport.airBrakeInput = true
        sport.fly(60)
        assertEquals(0f, sport.airBrake, 0f)
    }

    @Test fun brakingAndTurningShareTheLoadLimit() {
        val f = jet(600f)
        f.airBrakeInput = true
        val dt = 1f / 120
        var maximum = 0f
        repeat(480) {
            val v = f.speed
            f.update(dt, 1f, 0f)
            val along = (v - f.speed) / (dt * FlightModel.G)
            val total = hypot(along, f.maneuverG)
            assertTrue("podélně $along g", along <= 5.01f)
            assertTrue("celkem $total g", total < 9.05f)
            maximum = maxOf(maximum, total)
        }
        assertTrue(maximum > 8.95f)
    }

    @Test fun shieldRisesBetweenTheFinsAndDoesNotRebuildForTheShadowPass() {
        val panel = FighterBrake()
        var top = 0f
        for (i in 1..10) {
            val opening = i / 10f
            assertTrue(panel.update(opening))
            assertFalse(panel.update(opening))
            val batch = panel.batch
            val next = (0 until batch.vertexCount).maxOf {
                val j = it * MeshBuilder.STRIDE
                assertTrue(abs(batch.vertices[j]) < .75f)
                batch.vertices[j + 1]
            }
            assertTrue(next > top)
            top = next
        }
        assertTrue(top in 2.6f..2.9f)
        assertTrue(panel.update(0f))
        assertEquals(0, panel.batch.indexCount)
    }
}
