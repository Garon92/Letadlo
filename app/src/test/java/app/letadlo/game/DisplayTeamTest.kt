package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class DisplayTeamTest {
    private class Run(val hz: Int = 60) {
        val dt = 1f / hz
        val world = World(MapType.CANYONS).apply { generateForQueries = false }
        val f = FlightModel(world, AircraftType.FIGHTER).apply { startFreeFlight(alternate = true) }
        val traffic = AirTraffic(world)
        val jets = Array(3) { AiPlane(AircraftType.FIGHTER) }
        val team = DisplayTeam(jets[0], jets[1], jets[2], f)
        val s = sin(f.heading)
        val c = cos(f.heading)
        fun ahead(p: AiPlane) = (p.x - f.x) * s - (p.z - f.z) * c
        fun side(p: AiPlane) = (p.x - f.x) * c + (p.z - f.z) * s
        fun step(pitch: Float = 0f) {
            repeat(3) { f.update(dt / 3f, 0f, pitch) }
            team.step(dt, f)
        }
    }

    @Test
    fun neutralPilotHasAStableGapAndNoAutomaticJoin() {
        for (rate in listOf(20, 60, 120)) with(Run(rate)) {
            assertTrue(team.smokeOn)
            assertFalse(AiPlane(AircraftType.FIGHTER) in team)
            for (p in jets) {
                assertTrue(p.active && p in team)
                assertEquals(p.x, p.px, 0f)
                assertEquals(p.y, p.py, 0f)
                assertEquals(p.z, p.pz, 0f)
            }
            val banks = FloatArray(3)
            repeat(hz * 26) { i ->
                val oldX = team.left.x
                val oldY = team.left.y
                val oldZ = team.left.z
                step()
                assertEquals(oldX, team.left.px, 0f)
                assertEquals(oldY, team.left.py, 0f)
                assertEquals(oldZ, team.left.pz, 0f)
                assertEquals(FlightPhase.AIRBORNE, f.phase)
                assertEquals(0f, team.seconds, 0f)
                for (j in jets.indices) {
                    val p = jets[j]
                    assertTrue(p.y > Canyon.CLEAR && p.y < p.type.ceiling)
                    assertTrue(traffic.distanceTo(p, f) > 74f)
                    assertTrue(abs(p.bank - banks[j]) <= dt * 2.01f)
                    banks[j] = p.bank
                    if (i in 6*hz until 15*hz) {
                        assertEquals(if (j == 1) 130f else 70f, ahead(p), 2f)
                        assertEquals((j-1)*36.2f, side(p), 2f)
                        assertEquals(if (j == 1) 42f else 20f, p.y - f.y, .01f)
                        assertEquals(f.heading, p.heading, .001f)
                        assertEquals(f.speed, p.speed, .1f)
                    }
                }
                if (i == 19*hz) {
                    assertTrue(team.left.bank < -.7f && team.right.bank > .7f)
                    assertTrue(team.lead.pitch > team.left.pitch)
                    assertTrue(team.smokeOn)
                }
            }
            assertTrue(side(team.left) < -900f && side(team.right) > 900f)
            assertTrue(team.lead.y > team.right.y + 400f)
            assertFalse(team.smokeOn)
        }
    }

    @Test
    fun smallPullJoinsAndBrakeDropsBackWithoutDraggingTheTeam() {
        val neutral = Run()
        with(Run()) {
            repeat(13*hz) { i ->
                neutral.step()
                f.airBrakeInput = i >= 10*hz
                step(if (i in 2*hz until 4*hz) .05f else 0f)
                if (i == 9*hz) assertTrue(team.seconds > 3f)
            }
            assertEquals(0f, team.seconds, 0f)
            assertTrue(ahead(team.left) > 160f)
            for (j in jets.indices) {
                assertEquals(neutral.jets[j].x, jets[j].x, 0f)
                assertEquals(neutral.jets[j].y, jets[j].y, 0f)
                assertEquals(neutral.jets[j].z, jets[j].z, 0f)
            }
        }
    }

    @Test
    fun tooCloseTriggersEarlyBreakAndDoesNotMaskRealCollision() {
        with(Run()) {
            repeat(8*hz) { step() }
            val p = team.left
            f.placeInAir(p.x + 21f*c, p.y, p.z + 21f*s, p.heading, p.speed)
            repeat(3*hz) { step() }
            assertTrue(p.bank < -.6f && p.y > f.y + 20f)
            assertTrue(traffic.distanceTo(p, f) > 55f)
            assertEquals(0f, team.seconds, 0f)
            repeat(3*hz) { step() }
            assertFalse(team.smokeOn)
        }
        with(Run()) {
            repeat(8*hz) { step() }
            val p = team.right
            f.placeInAir(p.x, p.y, p.z, p.heading, p.speed)
            step()
            assertTrue(traffic.hits(p, f.x - p.x, f.y - p.y, f.z - p.z, f.type.radius))
            p.active = false
            val last = p.z
            repeat(hz) { step() }
            assertFalse(p.active)
            assertEquals(last, p.z, 0f)
        }
    }
}
