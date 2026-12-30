package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class WaterScoopTest {
    private val world = World(MapType.ISLANDS)
    private fun start() = FlightModel(world, AircraftType.SPORT).apply { startFreeFlight(true) }

    @Test fun skimClimbAndReactToGreenAtPhoneFrameRates() {
        for (rate in listOf(20, 30, 60, 120)) for (reaction in listOf(.2f, .65f, 1.15f)) {
            val f = start()
            val s = WaterScoop(f)
            val dt = 1f / rate
            var climbed = false
            var green = 0f
            var seen = false
            var dropped = false
            for (step in 0 until 29 * rate) {
                val input = when {
                    f.landings == 0 -> -.12f
                    f.onWater -> if (f.waterDistance < 145f) 0f else .51f
                    !climbed && f.y + f.verticalSpeed / 3.2f < 75f -> .51f
                    else -> { climbed = true; 0f }
                }
                if (s.ready) {
                    green += dt
                    if (green >= reaction) s.release()
                }
                repeat(3) { f.update(dt / 3, 0f, input) }
                s.update(dt)
                if (s.level == 1f) seen = true
                if (s.airborne) {
                    dropped = true
                    if (s.y < 38f) assertTrue(s.camera > .9f)
                    assertFalse(s.ready)
                    assertEquals(0f, s.level, 0f)
                }
                if (s.sinceHit >= 0f) break
            }
            val label = "$rate Hz, reakce $reaction, zelená $green, ${f.phase} ${f.crashReason}"
            assertTrue(label, climbed && seen && dropped)
            assertEquals(label, ScoopCue.OUT, s.cue())
            assertEquals(label, FlightPhase.AIRBORNE, f.phase)
            assertEquals(label, 1, f.landings)
        }
    }

    @Test fun emptyOrEarlyDropCannotExtinguishTheFire() {
        val f = start()
        val s = WaterScoop(f)
        s.release()
        s.update(.04f)
        assertFalse(s.airborne)
        f.placeInAir(s.fireX, 75f, s.fireZ + 610f, 0f, 75f)
        f.tank = 1f
        s.update(.04f)
        assertFalse(s.ready)
        s.release()
        s.update(.04f)
        assertTrue(s.airborne)
        repeat(36) { s.update(.05f) }
        val out = SoftBatch()
        out.begin(s.x + 45f, s.y + 60f, s.z + 75f)
        s.draw(out, 2)
        out.finish()
        // Kromě tenkých pruhů musí být před dopadem vidět i rozptýlená voda.
        val dry = SoftBatch()
        dry.begin(s.x + 45f, s.y + 60f, s.z + 75f)
        BrushFire().draw(dry, s.fireX, 6f, s.fireZ, f.totalTime, -1f, 2)
        dry.finish()
        assertTrue(out.count >= dry.count + 25)
        repeat(60) { s.update(.05f) }
        assertFalse(s.airborne)
        assertTrue(s.burning)
        assertEquals(ScoopCue.MISS, s.cue())
    }

    @Test fun threeClearingsShutDownInOrderAndStayQuiet() {
        val f = start()
        val s = WaterScoop(f)
        for (site in Islands.cays.indices.reversed()) {
            assertEquals(Islands.cays[site].x, s.fireX, .01f)
            assertTrue(s.burning)
            f.placeInAir(s.fireX, 75f, s.fireZ + 200f, 0f, 75f)
            f.tank = 1f
            s.update(.04f)
            assertTrue(s.ready)
            s.release()
            repeat(90) { s.update(.05f) }
            assertEquals(if (site == 0) ScoopCue.CLEAR else ScoopCue.OUT, s.cue())
            repeat(160) { s.update(.05f) }
        }
        assertFalse(s.burning)
        s.reset(false)
        assertTrue(s.burning)
        assertEquals(Islands.cays.last().x, s.fireX, .01f)
    }

    @Test fun restoringAFullTankDiscardsPendingRelease() {
        val f = start()
        val s = WaterScoop(f)
        val history = FlightRetry()
        f.placeInAir(s.fireX, 150f, s.fireZ + 1200f, 0f, 73f)
        f.tank = 1f
        repeat(540) {
            f.update(1f / 60f, 0f, 0f)
            s.update(1f / 60f)
            history.record(f)
        }
        s.release()
        f.collideMidAir()
        assertEquals(6, history.prepare(f))
        assertTrue(history.restore(f))
        s.reset(true)
        s.update(.05f)
        assertFalse(s.airborne)
        assertEquals(1f, s.level, 0f)
    }
}
