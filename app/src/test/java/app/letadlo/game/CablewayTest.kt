package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class CablewayTest {
    private val w = World(MapType.MOUNTAINS)
    private val x = Cableway.MID
    private val y = Cableway.height(x)
    private val z = Cableway.Z

    @Test fun uphillAndDownhillCarsMeetAndPauseAtBothPlatforms() {
        assertEquals(x, Cableway.redX(6.05f), .001f)
        assertEquals(Cableway.EAST - 4f, Cableway.redX(78f), .001f)
        assertEquals(Cableway.redX(78f), Cableway.redX(83f), 0f)
        assertEquals(Cableway.WEST + 4f, Cableway.redX(229f), .001f)
        assertEquals(Cableway.redX(0f), Cableway.redX(300f), .001f)
        var last = Cableway.redX(0f)
        repeat(3000) {
            val pos = Cableway.redX((it + 1) * .1f)
            assertTrue(abs(pos - last) < 1.06f)
            last = pos
        }
    }

    @Test fun theCabinsClearTheHillsideAndFollowTheRopes() {
        for (u in Cableway.WEST.toInt()..Cableway.EAST.toInt() step 5) {
            val h = Cableway.height(u.toFloat())
            for (s in -1..1 step 2) {
                val v = z + s * Cableway.OFFSET
                assertTrue(h - w.groundHeight(u.toFloat(), v) > 10f)
                assertEquals(ObstacleKind.CABLE, w.hitObstacle(u.toFloat(), h, v, .45f))
            }
        }
        assertFalse(Cableway.hit(x, y, z, .45f))
        assertTrue(Cableway.hit(x, y + Cableway.SIGNAL, z + 1.1f, .45f))
        assertTrue(Cableway.hitCar(x, y - 6.7f, z - Cableway.OFFSET, .45f, 6.05f))
        assertFalse(Cableway.hitCar(x, y - 6.7f, z - Cableway.OFFSET, .45f, 30f))
        assertFalse(Cableway.hitCar(x, y - 6.7f, z, .45f, 6.05f))
    }

    @Test fun aJetCannotSkipOverACableInOneStepAtMaximumSpeed() {
        val f = FlightModel(w, AircraftType.FIGHTER)
        f.placeInAir(x, y, z + Cableway.OFFSET + 6f, 0f, 720f)
        f.update(1f / 60f, 0f, 0f)
        assertEquals(CrashReason.CABLE, f.crashReason)
    }

    @Test fun bothCablesMustBeClearedBeforeThePassCounts() {
        val f = FlightModel(w, AircraftType.HELICOPTER)
        val m = Missions(w, f.type, freeFlight = true)
        f.startFreeFlight()
        repeat(240) {
            repeat(3) { f.update(1f / 60f, 0f, 0f) }
            m.update(.05f, f, null)
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            val cleared = f.z > z + Cableway.OFFSET
            assertEquals(if (cleared) 1 else 0, m.popups.count { it.text == "Pod lanovkou!" })
        }
        assertTrue(f.z > z + Cableway.OFFSET)
        assertEquals(0, m.score)
    }

    @Test fun stationsAndMovingCarriagesHaveValidFaces() {
        for (mesh in listOf(CableMesh.red, CableMesh.yellow, CableMesh.build())) {
            assertTrue(mesh.vertices.all { it.isFinite() })
            assertTrue(mesh.indices.take(mesh.indexCount).all { it in 0 until mesh.vertexCount })
        }
        assertEquals(759f, CableMesh.build().top, .1f)
    }

    @Test fun neutralDroneClearsStationAtAllFrameRates() {
        for (rate in listOf(20, 60, 120)) {
            val f = FlightModel(w, AircraftType.DRONE)
            val m = Missions(w, f.type, freeFlight = true)
            f.startFreeFlight(alternate = true)
            repeat(rate * 10) {
                repeat(3) { f.update(1f / (3 * rate), 0f, 0f) }
                m.update(1f / rate, f, null)
                assertEquals(FlightPhase.AIRBORNE, f.phase)
                assertEquals(if (f.z <= z - 12f) 1 else 0, m.popups.count { it.text == "Skrz stanici!" })
            }
            assertTrue(m.popups.none { it.text == "Pod lanovkou!" || it.text == "Těsně!" })
            assertEquals(0, m.score)
        }
    }

    @Test fun openPlatformsHaveSolidPillarsTicketOfficeAndDeck() {
        for (upper in listOf(true, false)) {
            val center = if (upper) Cableway.EAST else Cableway.WEST
            val dir = if (upper) -1 else 1
            val deck = Cableway.height(center) - if (upper) 8.7f else 6f
            fun hit(u: Float, altitude: Float, offset: Float) =
                Cableway.hit(center + dir * u, deck + altitude, z + offset, .45f)
            assertFalse(hit(7.9f, 3f, 10.1f))
            assertFalse(hit(7.9f, 3f, 0f))
            assertTrue(hit(9.8f, 3f, 10.1f))
            assertTrue(hit(3f, 2f, 0f))
            assertTrue(hit(7.9f, .4f, 0f))
        }
    }

    @Test fun aDroneTwoMetresOffLineCrashesWithoutAReward() {
        val f = FlightModel(w, AircraftType.DRONE)
        val m = Missions(w, f.type, freeFlight = true)
        f.placeInAir(Cableway.EAST - 9.8f, 747.6f, z + 38f, 0f, 42f)
        repeat(70) {
            f.update(1f / 60f, 0f, 0f)
            m.update(1f / 60f, f, null)
        }
        assertEquals(CrashReason.CABLE, f.crashReason)
        assertTrue(m.popups.none { it.fx == Fx.WHOOSH })
    }
}
