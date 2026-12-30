package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class FighterApproachTest {
    private val jet = FlightModel(World(MapType.COUNTRYSIDE), AircraftType.FIGHTER)
    private val dt = 1f / 60f

    @Test fun practiceStartAllowsReactionTimeThenStopsAndTakesOff() = with(jet) {
        for (rate in listOf(20, 60, 120)) for (delay in listOf(0f, 1.5f, 4f)) {
            startFreeFlight(alternate = true)
            val cues = mutableSetOf<FighterCue>()
            val step = 1f / (3 * rate)
            val label = "$rate Hz delay=$delay"
            for (i in 0 until 40 * rate) {
                airBrakeInput = airTime >= delay
                repeat(3) { update(step, 0f, 0f) }
                cues += approach.cue
                if (phase != FlightPhase.AIRBORNE) break
            }
            assertEquals("$label z=$z v=$speed $crashReason $cues", FlightPhase.ROLLING, phase)
            if (delay > 0f) assertTrue(label, FighterCue.HOLD_BRAKE in cues)
            assertTrue(label, FighterCue.ALIGN in cues && FighterCue.DESCEND in cues && FighterCue.FLARE in cues)
            assertFalse(label, FighterCue.GO_AROUND in cues)
            assertTrue("$label speed=$speed vs=$touchdownVs", speed in 76f..80f && touchdownVs in -2.5f..0f)
            assertTrue(label, lastLandingOnRunway && brake && !airBrakeInput && !approach.active)
            assertEquals(1, landings)
            repeat(15 * rate * 3) { update(step, 0f, 0f) }
            assertEquals(label, 0f, speed, .001f)
            assertTrue(label, world.onRunway(x, z))
            repeat(7 * rate * 3) { update(step, 0f, .45f) }
            assertEquals(label, FlightPhase.AIRBORNE, phase)
            airBrakeInput = true
            repeat(rate * 3) { update(step, 0f, 0f) }
            assertEquals(label, FighterCue.NONE, approach.cue)
            assertFalse(label, approach.active || brake)
        }
    }

    @Test fun bothEndsWithOffsetHeadingAndSmallPilotInputs() {
        val f = FlightModel(World(MapType.ISLANDS), AircraftType.FIGHTER)
        for (end in listOf(-1f, 1f)) for (side in listOf(-1f, 1f)) with(f) {
            val heading = FlightModel.rad((if (end < 0f) 180f else 0f) + 7f * side)
            placeInAir(95f * side, world.airportHeight + gearHeight + 115f, end * 3300f, heading, 205f)
            airBrakeInput = true
            for (i in 0 until 40 * 60) {
                update(dt, .09f * side, -.22f)
                if (phase != FlightPhase.AIRBORNE) break
            }
            val msg = "end=$end side=$side x=$x z=$z $crashReason"
            assertEquals(msg, FlightPhase.ROLLING, phase)
            assertTrue(msg, abs(x) < 6f && abs(bank) < FlightModel.rad(5f))
            assertTrue(msg, touchdownVs in -2.5f..0f && speed in 76f..80f)
        }
    }

    @Test fun lowLevelCaptureDoesNotNeedExtraPitch() = with(jet) {
        placeInAir(0f, world.airportHeight + gearHeight + 1.6f, 900f, 0f, 78f)
        airBrakeInput = true
        repeat(2 * 60) { update(dt, 0f, 0f) }
        assertTrue(lastLandingOnRunway && brake && touchdownVs in -2.5f..0f)
    }

    @Test fun releaseAndStrongInputsGiveControlBackImmediately() = with(jet) {
        startFreeFlight(alternate = true)
        airBrakeInput = true
        repeat(5 * 60) { update(dt, 0f, 0f) }
        assertTrue(approach.active)
        val slow = speed
        airBrakeInput = false
        update(dt, 0f, 0f)
        assertFalse(approach.active)
        repeat(60) { update(dt, 0f, 0f) }
        assertTrue(speed > slow + 10f)
        for ((r, p) in listOf(.75f to 0f, 0f to .6f, 0f to -.7f)) {
            startFreeFlight(alternate = true)
            airBrakeInput = true
            repeat(60) { update(dt, 0f, 0f) }
            assertTrue(approach.active)
            update(dt, r, p)
            assertFalse(approach.active)
            repeat(60) { update(dt, 0f, 0f) }
            assertFalse(approach.active)
        }
    }

    @Test fun rejectLateHighFastOrUnrecoverableEntries() = with(jet) {
        val runway = world.airportHeight + gearHeight
        for ((z0, h, v) in listOf(Triple(-980f, 12f, 92f), Triple(-300f, 6f, 155f),
            Triple(300f, 190f, 120f), Triple(950f, 22f, 390f))) {
            placeInAir(0f, runway + h, z0, 0f, v)
            airBrakeInput = true
            update(dt, 0f, 0f)
            assertEquals(FighterCue.GO_AROUND, approach.cue)
            assertFalse(approach.active)
        }
        placeInAir(0f, runway + 9f, 900f, 0f, 148f)
        for (frame in 0 until 120) {
            if (altitudeAgl <= 2f || phase != FlightPhase.AIRBORNE) break
            update(dt, 0f, -.18f)
        }
        assertTrue(verticalSpeed < -10f)
        airBrakeInput = true
        update(dt, 0f, 0f)
        assertEquals(FighterCue.GO_AROUND, approach.cue)
    }

    @Test fun noLandingOfferOverTheApronOrBetweenBuildings() {
        fun check(f: FlightModel, x: Float, z: Float, height: Float, heading: Float) {
            f.placeInAir(x, f.world.airportHeight + f.gearHeight + height, z, FlightModel.rad(heading), 155f)
            for (held in listOf(false, true)) {
                f.approach.update(f, dt, held)
                assertEquals(FighterCue.GO_AROUND, f.approach.cue)
                assertFalse(f.approach.active)
            }
        }
        check(jet, -135f, 200f, 6f, -14f)
        check(FlightModel(World(MapType.CITY), AircraftType.FIGHTER), -95f, -2400f, 6f, 187f)
    }

    @Test fun carrierAndCrossingRunwayRemainManual() {
        val f = FlightModel(World(MapType.ISLANDS), AircraftType.FIGHTER)
        f.startFreeFlight(alternate = true)
        f.airBrakeInput = true
        repeat(60) { f.update(dt, 0f, 0f) }
        assertTrue(f.deckRun)
        assertEquals(FighterCue.NONE, f.approach.cue)
        jet.placeInAir(0f, 145f, 1000f, FlightModel.rad(90f), 140f)
        jet.airBrakeInput = true
        jet.update(dt, 0f, 0f)
        assertEquals(FighterCue.NONE, jet.approach.cue)
    }
}
