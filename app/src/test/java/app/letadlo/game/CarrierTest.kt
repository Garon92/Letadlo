package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class CarrierTest {
    private val world = World(MapType.ISLANDS)
    private val cx = Carrier.X
    private val cz = Carrier.Z

    @Test fun clearApproachAndFlightDeckOverOpenWater() {
        for (dz in -5200..2200 step 80) for (dx in -160..160 step 80) {
            assertTrue(world.rawHeight(cx + dx, cz + dz) < -10f)
        }
        assertFalse(world.isWater(cx, cz))
        assertFalse(Buoy.fits(world, cx, cz))
        assertEquals(18f, world.surfaceHeight(cx, cz), 0f)
        assertTrue(world.isWater(cx, cz + 170f))
        assertNull(World(MapType.CITY).roofTop(cx, cz))
        assertEquals(ObstacleKind.CARRIER, world.hitObstacle(cx, 12f, cz, 1f))
        for (dz in -170..170 step 4) {
            assertNull(world.hitAircraft(cx, 20.15f, cz + dz, 4f, null))
        }
        assertEquals(ObstacleKind.CARRIER, world.hitObstacle(cx + 31f, 27f, cz + 11f, 1f))
        assertEquals(ObstacleKind.CARRIER, world.hitObstacle(cx + 31f, 66f, cz + 5f, 1f))
        assertEquals(ObstacleKind.CARRIER, world.hitObstacle(cx + 31f, 22f, cz + 78f, 1f))
        assertNull(world.hitObstacle(cx + 31f, 71f, cz + 5f, 1f))
    }

    @Test fun rotorcraftCanTouchDownButCannotFlyThroughTheHull() {
        val f = FlightModel(world, AircraftType.HELICOPTER)
        f.placeInAir(cx, Carrier.DECK + f.gearHeight + .32f, cz, 0f, 0f)
        f.hoverInput = true
        repeat(90) { f.update(1f / 60f, 0f, -.27f) }
        assertEquals(FlightPhase.ROLLING, f.phase)
        assertEquals(0f, f.altitudeAgl, .001f)
        repeat(60) { f.update(1f / 60f, 0f, .45f) }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        val jet = FlightModel(world, AircraftType.FIGHTER)
        jet.placeInAir(cx, 8f, cz + 210f, 0f, 200f)
        repeat(90) { jet.update(1f / 180f, 0f, 0f) }
        assertEquals(CrashReason.CARRIER, jet.crashReason)
    }

    @Test fun shipIsDrawnAtItsCollisionPosition() {
        val mesh = CarrierMesh.build()
        val x = (0 until mesh.vertexCount).map { mesh.vertices[it * MeshBuilder.STRIDE] }
        assertEquals(cx - 34f, x.min(), .01f)
        assertEquals(cx + 42f, x.max(), .01f)
        assertEquals(68f, mesh.top, .05f)
        assertTrue(mesh.indexCount in 4500..10800)
        assertTrue(mesh.indices.take(mesh.indexCount).all { it in 0 until mesh.vertexCount })
    }

    private fun approach() = FlightModel(world, AircraftType.FIGHTER).apply { startFreeFlight(true) }

    @Test fun deliberateDescentArrestsAndWaitsForAnotherPull() {
        val rig = CarrierRig()
        val batch = DynamicBatch()
        for (rate in listOf(20, 60, 120)) for (delay in listOf(0f, .6f, 1.8f)) for (pitch in listOf(-.20f, -.25f, -.31f)) {
            val f = approach()
            val dt = 1f / (3 * rate)
            assertEquals(DeckCue.ENTER, Carrier.cue(f))
            val label = "$rate Hz, reakce $delay, řízení $pitch"
            var contact = false
            var arrest = false
            repeat(27 * rate) {
                val input = when {
                    f.airTime < delay || f.onDeck -> 0f
                    f.y - f.gearHeight - Carrier.DECK < 2f -> -.08f
                    else -> pitch
                }
                repeat(3) { f.update(dt, 0f, input) }
                if (!contact && f.onDeck) {
                    contact = true
                    assertTrue(label, f.wireZ in 59f..107f)
                    assertTrue(label, f.touchdownVs in -4.5f..0f)
                }
                if (!arrest && f.onDeck && f.speed in 10f..55f) {
                    arrest = true
                    assertEquals(DeckCue.ARREST, Carrier.cue(f))
                    batch.clear()
                    rig.append(batch, f, 1f)
                    assertTrue(batch.vertexCount > 0)
                }
            }
            assertTrue("$label ${f.crashReason} z=${f.z - cz}", contact && arrest)
            assertEquals(DeckCue.READY, Carrier.cue(f))
            assertEquals(0f, f.speed, .01f)
            assertEquals(cz + 15f, f.z, .01f)
            assertTrue(f.wireZ.isNaN())
            repeat(rate) { f.update(dt, 0f, .48f) }
            assertEquals(DeckCue.LAUNCH, Carrier.cue(f))
            repeat(9 * rate) { f.update(dt, 0f, 0f) }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertTrue(f.speed > 96f && f.y > Carrier.DECK + 4f)
            assertFalse(f.deckRun || f.brake)
            assertEquals(1, f.landings)
        }
    }

    @Test fun steadyPhoneTiltCanLandWithoutLastSecondCorrection() {
        val f = approach()
        repeat(24 * 60) { f.update(1f / 60f, 0f, -.25f) }
        assertEquals(DeckCue.READY, Carrier.cue(f))
        assertEquals(1, f.landings)
        assertEquals(0f, f.speed, .01f)
    }

    @Test fun goAroundMissedCableAndExcessiveSinkDoNotCatchTheJet() {
        val f = approach()
        repeat(8 * 60) { f.update(1f / 60f, 0f, -.25f) }
        repeat(10 * 60) { f.update(1f / 60f, 0f, .5f) }
        assertNull(Carrier.cue(f))
        assertTrue(f.speed > 210f)
        f.placeInAir(cx, Carrier.DECK + f.gearHeight + .05f, cz + 45f, 0f, 78f)
        repeat(20) { f.update(1f / 60f, 0f, -.12f) }
        assertEquals(CrashReason.DECK, f.crashReason)
        f.startFreeFlight(true)
        repeat(600) { f.update(1f / 60f, 0f, -.7f) }
        assertEquals(CrashReason.WATER, f.crashReason)
        assertEquals(0, f.landings)
    }

    @Test fun retryKeepsTheJetConfiguredForTheDeck() {
        val f = approach()
        val history = FlightRetry()
        repeat(12 * 60) {
            f.update(1f / 60f, 0f, -.25f)
            history.record(f)
        }
        f.collideMidAir()
        assertEquals(6, history.prepare(f))
        assertTrue(history.restore(f))
        assertTrue(f.deckRun && !f.onDeck)
        assertEquals(DeckCue.HOLD, Carrier.cue(f))
    }
}
