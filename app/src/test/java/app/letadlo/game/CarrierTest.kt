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
}
