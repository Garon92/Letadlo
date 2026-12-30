package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class CanyonAssistTest {
    private val canyon = World(MapType.CANYONS)
    private val jet = FlightModel(canyon, AircraftType.FIGHTER)
    private val step = 1f / 180f

    @Test fun smallBankCanConnectTheFirstThreeArches() {
        val missions = Missions(canyon, jet.type, freeFlight = true)
        jet.startFreeFlight()
        val gentle = TiltMath.shape(5f, 14.6f)
        repeat(36 * 60) { frame ->
            val input = if (frame in 876 until 1136) gentle else 0f
            repeat(3) { jet.update(step, input, 0f) }
            missions.update(1f / 60f, jet, null)
            assertEquals("t=${jet.airTime}, ${jet.crashReason}", FlightPhase.AIRBORNE, jet.phase)
            if (frame == 720) {
                assertEquals(1, missions.arches)
                assertEquals(165f, jet.speed, .1f)
            }
        }
        assertEquals(3, missions.arches)
        assertEquals(0, missions.score)
        assertEquals(0, jet.rolls)
    }

    @Test fun pilotStillSteersAndCanUseTheBrakeForATighterBend() {
        jet.startFreeFlight()
        val course = jet.heading
        repeat(8 * 180) { jet.update(step, 0f, 0f) }
        assertTrue(jet.canyonLimited)
        jet.airBrakeInput = true
        repeat(6 * 180) { jet.update(step, 0f, 0f) }
        assertEquals(105f, jet.speed, 1.5f)
        assertEquals(course, jet.heading, 0f)
        assertEquals(FlightPhase.AIRBORNE, jet.phase)
        jet.airBrakeInput = false
        repeat(180) { jet.update(step, 0f, 0f) }
        assertTrue(jet.speed > 120f)
    }

    @Test fun switchControlsTheNextStartAndNeverJumpsInSpeed() {
        jet.canyonAssist = false
        jet.startFreeFlight()
        repeat(9 * 180) { jet.update(step, 0f, 0f) }
        assertFalse(jet.canyonLimited)
        assertTrue(jet.speed > 340f)
        val before = jet.speed
        jet.canyonAssist = true
        jet.update(step, 0f, 0f)
        assertTrue(jet.canyonLimited)
        assertTrue(jet.speed < before && before - jet.speed <= 30.1f * step)
        jet.canyonAssist = false
        jet.update(step, 0f, 0f)
        jet.reset()
        assertFalse(jet.canyonAssist)
    }

    @Test fun highFormationAndOtherMapsRetainFullThrust() {
        val other = FlightModel(World(MapType.COUNTRYSIDE), jet.type)
        jet.startFreeFlight(alternate = true)
        other.placeInAir(jet.x, jet.y, jet.z, jet.heading, jet.speed)
        repeat(12 * 180) {
            jet.update(step, 0f, 0f)
            other.update(step, 0f, 0f)
        }
        assertFalse(jet.canyonLimited)
        assertTrue(jet.speed > 340f)
        assertEquals(other.speed, jet.speed, 0f)
        other.placeInAir(0f, 175f, 1100f, 0f, 165f)
        repeat(180) { other.update(step, 0f, 0f) }
        assertTrue(other.speed > 185f)
    }

    @Test fun speedAssistanceDoesNotRemoveLowFlightPoints() {
        val missions = Missions(canyon, jet.type)
        jet.startFreeFlight()
        repeat(240) {
            repeat(3) { jet.update(step, 0f, 0f) }
            missions.update(1f / 60f, jet, null)
        }
        assertTrue(missions.lowFlying)
        assertTrue(missions.score > 0)
    }
}
