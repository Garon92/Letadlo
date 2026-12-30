package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class IslandsTest {
    private val world = World(MapType.ISLANDS)

    @Test fun openWaterKeepsDepthAndCloudsWithoutSeabedGeometry() {
        var water = 0
        var land = 0
        var clouds = 0
        for (z in -10..-4) for (x in -9..-1) {
            val surface = world.content(x, z)
            val meshes = ChunkMesher.build(world, surface)
            val sea = surface.heights.all { it < World.SEA_LEVEL }
            assertEquals(sea, meshes.terrainNear.isEmpty)
            assertEquals(sea, meshes.terrainFar.isEmpty)
            if (sea) {
                water++
                assertTrue(surface.colors.isEmpty() && surface.normals.isEmpty())
                assertEquals(world.cloudsOf(x, z).isEmpty(), meshes.clouds.isEmpty)
                if (!meshes.clouds.isEmpty) clouds++
                val px = x * World.CHUNK + 280f
                val pz = z * World.CHUNK + 320f
                assertEquals(world.rawHeight(px, pz), world.groundHeight(px, pz), 0.001f)
                val color = IntArray(1)
                MapRaster.draw(world, color, 1, px, pz, 40f)
                assertNotEquals(0, color[0])
            } else land++
        }
        assertTrue(water > 0 && land > 0 && clouds > 0)
    }

    @Test fun seaLaneStaysNavigableAtBothDetailLevels() {
        for (z in -9500..-3400 step 14) {
            val width = if (z in -5300..-4600) 190 else 65
            for (dx in -width..width step 5) {
                val x = Islands.LANE_X + dx
                val h = world.groundHeight(x, z.toFloat())
                assertTrue("Průliv $x $z výška $h", h < 0f)
                assertEquals(0f, world.surfaceHeight(x, z.toFloat()), 0f)
            }
        }
        // Podrobné chunky i přímý dotaz musí dávat na hraně břehu stejnou výšku.
        val points = (0..120).map { Islands.LANE_X + 25f + it * 2.71f }
        val coast = points.map { world.groundHeight(it, Islands.LIGHT_Z) }
        for (i in points.indices) {
            val x = points[i]
            world.content(World.chunkOf(x), World.chunkOf(Islands.LIGHT_Z))
            assertEquals(coast[i], world.groundHeight(x, Islands.LIGHT_Z), .002f)
        }
    }

    @Test fun lighthouseAndCottageStandOnLevelGroundEvenBeforeChunkLoad() {
        val light = checkNotNull(world.light)
        world.generateForQueries = false
        assertEquals(ObstacleKind.BUILDING, world.hitObstacleCached(light.x, light.lampY, light.z, 1f, null))
        assertTrue(world.towerBeyond(light.x + 17f, light.y + 3f, light.z - 3f, 2f))
        for (x in -9..24) for (z in -10..10) {
            assertEquals(light.y, world.groundHeight(light.x + x, light.z + z), .01f)
        }
        assertNull(world.hitObstacle(light.x + 10f, light.lampY, light.z, 1f))
        val surf = world.content(World.chunkOf(light.x), World.chunkOf(light.z))
        assertTrue(surf.trees.any { it.kind == PropKind.PALM })
        assertTrue(surf.trees.none { world.isWater(it.x, it.z) })
    }

    @Test fun rescueCaysHaveRoomForTheRotorsAndAFlatLanding() {
        for (cay in Islands.cays) {
            val y = world.groundHeight(cay.x, cay.z)
            assertTrue(y >= 5f)
            assertNull(world.hitObstacle(cay.x, y + 3f, cay.z, 24f))
            for (i in -12..12) for (j in -12..12) {
                assertEquals(y, world.groundHeight(cay.x + i, cay.z + j), 0.25f)
            }
            assertTrue(world.isWater(cay.x, cay.z + cay.radius * 1.3f))
        }
    }
}
