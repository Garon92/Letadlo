package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class RoofLandingTest {
    private val w = World(MapType.CITY).apply { generateForQueries = false }
    private val f = FlightModel(w, AircraftType.HELICOPTER)
    private val m = Missions(w, f.type, freeFlight = true)
    private val approach = m.landingPad!!
    private val dt = 1f / 60f

    private fun start(): Box {
        f.startFreeFlight()
        val cx = World.chunkOf(f.x)
        val cz = World.chunkOf(f.z)
        for (i in cx - 1..cx + 1) for (j in cz - 2..cz + 1) w.content(i, j)
        val pad = w.cachedContent(cx, World.chunkOf(f.z - 380f))!!.buildings.first {
            it.helipad && abs(it.centerX - f.x) < 1f && abs(it.centerZ - f.z + 380f) < 1f
        }
        assertEquals(pad.top, w.roofTop(pad.centerX, pad.centerZ)!!, .01f)
        assertEquals(34f, f.y - pad.top - f.gearHeight, .01f)
        return pad
    }

    private fun drive(pitch: Float, step: Float = dt) {
        f.update(step, 0f, pitch)
        m.update(step, f, null)
        assertNotEquals(f.crashReason.toString(), FlightPhase.CRASHED, f.phase)
    }

    @Test
    fun freeHelicopterCanPassWithoutBrakingOrReceivingAMission() {
        val pad = start()
        var speedAbove = Float.MAX_VALUE
        repeat(22 * 60) {
            drive(0f)
            if (abs(f.z - pad.centerZ) < 12f) speedAbove = minOf(speedAbove, f.speed)
        }
        assertTrue("rychlost nad plochou $speedAbove", speedAbove in 8f..14f)
        assertTrue(f.z < pad.centerZ - 300f && f.speed > 60f)
        assertEquals(0, f.landings)
        assertEquals(0, m.score)
        assertTrue(m.goals.isEmpty())
        assertNull(approach.hint(f))
        assertEquals(0f, f.hoverAssist, 0f)
    }

    @Test
    fun brakeDescendTouchAndTakeOffAtThreeFrameRates() {
        for (fps in intArrayOf(20, 30, 60)) {
            m.reset()
            val pad = start()
            var prompts = 0
            var gotHeight = false
            for (i in 0 until 35 * fps) {
                if (f.z - pad.centerZ <= 6f) f.hoverInput = true
                val h = f.y - f.gearHeight - pad.top
                val pitch = when {
                    !f.hoverInput || f.speed > 0f -> 0f
                    h > 5f -> -.49f
                    else -> -.29f
                }
                drive(pitch, 1f / fps)
                val hint = approach.hint(f)
                if (hint == "Teď podrž H") prompts++
                if (hint?.contains("Nad plochou") == true) gotHeight = true
                if (f.phase == FlightPhase.ROLLING) break
            }
            assertTrue(prompts > fps / 2)
            assertTrue(gotHeight)
            assertEquals(1, f.landings)
            assertTrue(approach.onMark && approach.centered)
            assertEquals(0, approach.clearance)
            assertTrue(f.touchdownVs in -2.2f..0f)
            assertEquals(0, m.score)
            assertTrue(m.goals.isEmpty())
            assertEquals(1, m.popups.count { it.text.contains("na H") || it.text.contains("na střeše") })
            f.hoverInput = false
            repeat(2 * fps) { drive(0f, 1f / fps) }
            repeat(fps * 2) { drive(.65f, 1f / fps) }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertTrue(f.y > pad.top + 13f)
            assertEquals(0f, f.hoverAssist, .001f)
        }
    }

    @Test
    fun aboveHeightLimitOffToOneSideOrDestroyedDoesNotSlowDown() {
        val pad = start()
        fun position(x: Float, height: Float) {
            f.placeInAir(pad.centerX + x, pad.top + height, pad.centerZ + 23f, 0f, 50f)
            repeat(12) { drive(0f) }
        }
        position(25f, 40f)
        assertEquals(0f, f.hoverAssist, 0f)
        position(0f, 100f)
        assertEquals(0f, f.hoverAssist, 0f)
        position(0f, 35f)
        assertTrue(f.hoverAssist > .8f)
        pad.destroyed = true
        drive(0f)
        assertEquals(0f, f.hoverAssist, 0f)
        assertEquals(-1, approach.clearance)
        assertNull(approach.focus)
        assertNull(approach.hint(f))
    }
}
