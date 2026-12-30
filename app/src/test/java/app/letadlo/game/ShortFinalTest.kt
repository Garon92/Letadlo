package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class ShortFinalTest {
    private class Run(rate: Int = 60) {
        val f = FlightModel(World(MapType.CANYONS), AircraftType.AIRLINER)
        val missions = Missions(f.world, f.type, freeFlight = true)
        val dt = 1f / rate
        init { f.startFreeFlight(alternate = true) }
        fun step(pitch: Float, roll: Float = 0f) {
            repeat(3) { f.update(dt / 3, roll, pitch) }
            missions.update(dt, f, null)
        }
    }

    @Test
    fun glideFlareBrakeAndDepartAgainWithoutScoring() {
        for (rate in listOf(20, 60, 120)) with(Run(rate)) {
            assertTrue(f.landingFlaps)
            assertEquals(ApproachCue.START, ApproachCue.read(f))
            val contact = Touchdown(f)
            assertTrue(contact.nose > 3f)
            var sawGlide = false
            var sawFlare = false
            for (i in 0 until 40 * rate) {
                val cue = ApproachCue.read(f)
                if (cue == ApproachCue.GLIDE) sawGlide = true
                if (f.verticalSpeed < -4f) assertNotEquals(ApproachCue.HIGH, cue)
                if (cue == ApproachCue.FLARE) sawFlare = true
                step(when {
                    f.airTime < 0.6f -> 0f
                    f.altitudeAgl > 3f -> -0.25f
                    else -> -0.05f
                })
                contact.step(dt)
                if (f.phase != FlightPhase.AIRBORNE) break
            }
            assertTrue(sawGlide && sawFlare)
            assertEquals(FlightPhase.ROLLING, f.phase)
            assertTrue(f.lastLandingOnRunway && f.brake && !f.landingFlaps)
            assertTrue("time ${f.airTime}", f.airTime in 25f..35f)
            assertTrue("touchdown ${f.touchdownVs}", f.touchdownVs in -2.6f..0f)
            assertTrue(missions.bestLandingStars >= 2)
            val batch = SoftBatch()
            batch.begin(f.x, f.y + 4f, f.z + 24f)
            contact.step(0.2f)
            contact.draw(batch)
            assertTrue(batch.vertexCount > 0)
            var stopped = false
            for (i in 0 until 45 * rate) {
                if (f.speed < 0.2f) stopped = true
                step(if (f.readyForTakeoff) 0.6f else 0f)
                if (f.phase != FlightPhase.ROLLING) break
            }
            contact.step(4f)
            batch.begin(f.x, f.y + 4f, f.z + 24f)
            contact.draw(batch)
            assertEquals(0, batch.vertexCount)
            assertEquals(0f, contact.nose, 0f)
            assertTrue(stopped)
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertFalse(f.brake)
            assertTrue(missions.goals.isEmpty())
            assertEquals(0, missions.score)
            assertEquals(1, missions.landingsScored)
        }
    }

    @Test
    fun noInputFliesOverAndStrongPullStartsGoAround() = with(Run()) {
        repeat(35 * 60) { step(0f) }
        assertEquals(ApproachCue.GO_AROUND, ApproachCue.read(f))
        assertEquals(0, f.landings)
        assertTrue(f.altitudeAgl > 80f)
        repeat(6 * 60) { step(0.7f) }
        assertFalse(f.landingFlaps || f.brake)
        assertTrue(f.verticalSpeed > 10f && f.speed > 80f)
        f.startFreeFlight(true)
        assertTrue(f.landingFlaps)
        f.reset()
        assertFalse(f.landingFlaps)
    }

    @Test
    fun steepDescentRequiresCorrectionAndCanStillCrash() = with(Run()) {
        repeat(4 * 60) { step(-0.49f) }
        assertEquals(ApproachCue.LOW, ApproachCue.read(f))
        repeat(17 * 60) { step(-0.49f) }
        assertEquals(FlightPhase.CRASHED, f.phase)
        assertFalse(f.brake)
        assertEquals(0, f.landings)
    }

    @Test
    fun runwayRolloutCorrectsMinorDriftAfterTouchdownFromEitherEnd() {
        for (dir in listOf(1f, -1f)) for (side in listOf(-1f, 1f)) with(Run()) {
            val heading = FlightModel.rad(if (dir > 0) 5f * side else 180f - 5f * side)
            f.placeInAir(side * 10f, f.world.airportHeight + f.gearHeight + 0.1f, dir * 1150f, heading, 78f)
            repeat(60 * 14) {
                val before = f.heading
                step(-0.1f)
                if (f.landings > 0) f.brake = true
                assertTrue(kotlin.math.abs(FlightModel.wrapPi(f.heading - before)) < FlightModel.rad(0.1f))
            }
            assertEquals(FlightPhase.ROLLING, f.phase)
            assertEquals(0f, f.speed, 0f)
            assertTrue(kotlin.math.abs(f.x) < 3f)
        }
    }

    @Test
    fun doNotSuggestDescendingIntoGroundBeforeRunway() = with(Run()) {
        f.placeInAir(0f, f.world.airportHeight + f.gearHeight + 3f, 1600f, 0f, 76f)
        assertEquals(ApproachCue.SHORT, ApproachCue.read(f))
    }

    @Test
    fun crossTrackGuidanceDoesNotSteer() {
        for (sign in listOf(-1f, 1f)) with(Run()) {
            repeat(4 * 60) { step(-0.25f, sign * 0.5f) }
            assertEquals(if (sign > 0) ApproachCue.LEFT else ApproachCue.RIGHT, ApproachCue.read(f))
            assertTrue(sign * f.heading > 0f)
        }
    }
}
