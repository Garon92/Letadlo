package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class DisplayTrafficTest {
    private val w = World(MapType.CANYONS)
    private val f = FlightModel(w, AircraftType.FIGHTER)
    private val traffic = AirTraffic(w)
    private val m = Missions(w, f.type, freeFlight = true)
    private val dt = 1f / 60f

    @Test fun formationCountsOnceAndCannotBeFarmedForClosePasses() {
        f.startFreeFlight(alternate = true)
        traffic.startTeam(f)
        val team = requireNotNull(traffic.team)
        assertEquals(3, traffic.activeCount())
        repeat(15 * 60) { frame ->
            val pitch = if (frame in 120 until 240) .05f else 0f
            repeat(3) { f.update(dt / 3, 0f, pitch) }
            traffic.update(dt, f)
            m.update(dt, f, null, traffic)
            assertNull(traffic.flyby)
            assertTrue(team.left.active && team.lead.active && team.right.active)
        }
        assertEquals(1, m.popups.count { it.text == "Ve formaci!" })
        assertEquals(0, m.trafficPasses)
        assertEquals(0, m.score)
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        traffic.reset()
        traffic.startTeam(f)
        assertNull(traffic.team)
        f.startFreeFlight(alternate = true)
        traffic.startTeam(f)
        assertSame(team.left, traffic.team?.left)
        assertEquals(3, traffic.activeCount())
        assertEquals(0f, traffic.formationSeconds, 0f)
    }

    @Test fun gentlePullHasRoomForErrorButFullPitchBankAndBrakeStayManual() {
        for (pull in listOf(.05f, .15f, .37f)) {
            f.startFreeFlight(alternate = true)
            traffic.reset()
            traffic.startTeam(f)
            val team = requireNotNull(traffic.team)
            assertEquals(0f, team.trim(f, 0f, 0f), 0f)
            assertEquals(.9f, team.trim(f, 0f, .9f), 0f)
            assertEquals(-.3f, team.trim(f, .7f, -.3f), 0f)
            f.airBrakeInput = true
            assertEquals(.3f, team.trim(f, 0f, .3f), 0f)
            f.airBrakeInput = false
            repeat(8 * 60) { frame ->
                val stick = if (frame in 120 until 240) pull else 0f
                val pitch = team.trim(f, 0f, stick)
                repeat(3) { f.update(dt / 3, 0f, pitch) }
                traffic.update(dt, f)
            }
            assertTrue("$pull y=${f.y}", team.seconds > 1.5f)
        }
    }

    @Test fun otherFreeStartDoesNotSummonTheDisplay() {
        f.startFreeFlight()
        traffic.startTeam(f)
        assertNull(traffic.team)
        assertEquals(0, traffic.activeCount())
    }
}
