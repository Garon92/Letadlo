package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class IslandsTest {
    private val world = World(MapType.ISLANDS)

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
