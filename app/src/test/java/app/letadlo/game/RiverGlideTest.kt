package app.letadlo.game

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class RiverGlideTest {
    private val world = World(MapType.CITY)
    private fun start() = FlightModel(world, AircraftType.AIRLINER).apply { startFreeFlight(true) }

    @Test fun coastOverTheBridgeAndSettleInTheRiverAtDifferentFrameRates() {
        for (rate in listOf(20, 30, 60)) for (y in listOf(8f, 12f, 15f)) for (p in listOf(.2f, .32f, .85f)) {
            val f = start()
            val m = Missions(world, f.type, freeFlight = true, alternate = true)
            val dt = 1f / rate
            var overBridge = false
            repeat(rate * 36) {
                val pull = if (f.y < y) p else 0f
                repeat(3) { f.update(dt / 3, 0f, pull) }
                m.update(dt, f, null)
                assertNull("$rate Hz, h=$y, p=$p", f.crashReason)
                assertFalse(f.readyForTakeoff)
                if (abs(f.z - RiverGlide.BRIDGE_Z) < 10f) {
                    assertTrue(f.y > 55f)
                    overBridge = true
                }
            }
            assertTrue(overBridge)
            assertTrue(f.onRiver)
            assertEquals(1, f.landings)
            assertEquals(0f, f.speed)
            assertTrue(f.waterDistance in 145f..235f)
            assertEquals(0f, f.altitudeAgl, .001f)
            assertEquals(0, m.score)
            assertTrue(m.goals.isEmpty())
            assertTrue(m.popups.none { "Nad hladinou" in it.text || "vzlet" in it.text })
            assertTrue(m.popups.any { "dosednutí" in it.text || "Na řece" in it.text })
        }
    }

    @Test fun normalApproachGivesTheFlareCueAndOffersAReplayOnlyAfterRescue() {
        val f = start()
        val phases = mutableSetOf<RiverCue>()
        repeat(42 * 60) {
            val cue = requireNotNull(RiverGlide.cue(f))
            phases.add(cue)
            assertFalse("Unexpected steering at ${f.y}", cue == RiverCue.LEFT || cue == RiverCue.RIGHT)
            assertEquals(f.splashTime > 14f, cue == RiverCue.REPLAY)
            f.update(1f / 60, 0f, if (f.y < 12f) .32f else 0f)
        }
        assertTrue(phases.containsAll(listOf(RiverCue.FLARE, RiverCue.HOLD, RiverCue.SLIDE,
            RiverCue.RESCUE, RiverCue.REPLAY)))
        f.startFreeFlight(false)
        assertNull(RiverGlide.cue(f))
    }

    @Test fun hardImpactCanBeRetriedWithoutRestoringThrust() {
        val f = start()
        val retry = FlightRetry()
        repeat(23 * 60) {
            f.update(1f / 60, 0f, 0f)
            retry.record(f)
        }
        assertEquals(CrashReason.HARD_SPLASH, f.crashReason)
        assertTrue(retry.prepare(f) in 5..7)
        assertTrue(retry.restore(f))
        assertTrue(f.ditching)
        assertTrue(f.y in 28f..48f)
        repeat(16 * 60) { f.update(1f / 60, 0f, if (f.y < 11f) .3f else 0f) }
        assertTrue(f.onRiver)
        assertEquals(0f, f.speed)
        f.startFreeFlight(false)
        assertFalse(f.ditching)
        assertFalse(f.onRiver)
        assertEquals(0f, f.splashTime)
        assertEquals(f.type.gearHeight, f.gearHeight)
    }

    @Test fun ordinaryFlightsCannotLandOnWater() {
        val f = FlightModel(world, AircraftType.AIRLINER)
        f.placeInAir(World.riverX(-5800f), 1f, -5800f, RiverGlide.heading, 80f)
        f.update(1f / 60, 0f, 0f)
        assertEquals(CrashReason.WATER, f.crashReason)
        for (map in MapType.entries) {
            val test = FlightModel(World(map), AircraftType.AIRLINER)
            test.startFreeFlight(true)
            assertEquals(map == MapType.CITY, test.ditching)
        }
    }

    @Test fun sprayClearsAndTheLaunchWaitsBesideTheForwardDoor() {
        val f = start()
        val response = RiverResponse()
        val foam = FloatSpray(true)
        val out = SoftBatch()
        var seenSpray = false
        repeat(44 * 60) {
            val dt = 1f/60
            f.update(dt, 0f, if (f.y < 12f) .32f else 0f)
            response.step(dt, f)
            foam.update(dt, f)
            if (response.visible) {
                val b = response.boat
                assertTrue(world.isWater(b.x, b.z))
                assertTrue(hypot(b.x-f.x, b.z-f.z) > 10f)
            }
            if (f.onRiver && f.splashTime in .35f.. .5f) {
                out.begin(f.x, f.y + 15f, f.z + 60f)
                foam.draw(out, 2)
                assertTrue(out.count > 25)
                seenSpray = true
            }
        }
        assertTrue(seenSpray)
        assertEquals(0f, foam.intensity)
        assertTrue(response.visible && response.boat.hold)
        val dx = response.boat.x - f.x
        val dz = response.boat.z - f.z
        assertEquals(12f, dx * sin(f.heading) - dz * cos(f.heading), .1f)
        assertEquals(8f, abs(dx * cos(f.heading) + dz * sin(f.heading)), .1f)
        response.reset()
        assertFalse(response.visible)
    }
}
