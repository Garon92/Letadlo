package app.letadlo.game

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class BuoyTest {
    private val world = World(MapType.ISLANDS).also { it.generateForQueries = false }
    private val bomber = FlightModel(world, AircraftType.BOMBER)

    @Test fun firstBuoyCanBeHitByFollowingRunwayHeadingAtDifferentFrameRates() {
        for (rate in listOf(30, 60, 120)) {
            val m = Missions(world, bomber.type)
            val combat = Combat(world, Life(world))
            val dt = 1f / rate
            val impact = FloatArray(3)
            bomber.placeInAir(0f, 160f, 240f, 0f, 115f)
            m.update(dt, bomber, combat)
            val first = checkNotNull(m.primaryGoal(bomber))
            assertEquals(TargetStyle.BUOY, first.style)
            assertTrue(m.objective.contains("bóji"))
            assertTrue(Buoy.fits(world, first.x, first.z))
            var released = false
            for (step in 0 until 30 * rate) {
                bomber.update(dt, 0f, 0f)
                combat.update(dt, bomber, Weapon.BOMBS)
                m.update(dt, bomber, combat)
                if (first.dead) break
                // Letadlo má menší ztrátu rychlosti než padající bomba.
                // Po přeletu už šipka ukazuje další cíl, shoz musí dál platit.
                if (bomber.z >= first.z) assertSame("před přeletem z=${bomber.z}", first, m.primaryGoal(bomber))
                else assertTrue("přelet před shozem", released && first in m.goals)
                if (!released && combat.predictBombImpact(bomber, impact) && m.bombOnTarget(impact) &&
                    abs(impact[2] - first.z) < 5f) {
                    combat.dropBomb(bomber)
                    released = true
                }
            }
            assertTrue("shoz $rate", released && first.dead)
            assertEquals(1, m.targets)
            assertEquals(Blast.WATER, combat.blasts.first().surface)
            assertTrue(m.popups.any { it.text == "Zásah bóje! +500" && it.points == 500 })
            assertEquals(3, m.goals.count { it.kind == GoalKind.GROUND_TARGET && !it.dead })
        }
    }

    @Test fun offshoreAndReplacementTargetsNeedNoLoadedLandOrOverlappingPlatforms() {
        var count = 0
        for (i in 0..39) {
            val m = Missions(world, bomber.type, seed = i.toLong())
            bomber.placeInAir(9420f + i * 1311f, 600f, -9200f, i * .72f, 105f)
            repeat(3) { m.update(.05f, bomber, null) }
            assertEquals(3, m.goals.size)
            for (g in m.goals) {
                if (g.style != TargetStyle.BUOY) continue
                count++
                assertTrue(Buoy.fits(world, g.x, g.z))
                assertEquals(World.SEA_LEVEL, g.y, 0f)
                assertFalse(world.hasContent(World.chunkOf(g.x), World.chunkOf(g.z)))
                assertTrue(m.goals.none { it !== g && hypot(it.x - g.x, it.z - g.z) < 340f })
            }
            val old = m.goals.toList()
            bomber.placeInAir(bomber.x, 600f, bomber.z, bomber.heading + PI.toFloat(), 105f)
            repeat(100) { m.update(.05f, bomber, null) }
            val next = m.primaryGoal(bomber)!!
            assertFalse(next in old)
            assertEquals(TargetStyle.BUOY, next.style)
            assertTrue(world.isWater(next.x, next.z))
        }
        assertTrue(count >= 110)
    }

    @Test fun deckMatchesMarkerAndExcludesShoreAndBoatLane() {
        val mesh = Buoy.mesh()
        assertTrue(mesh.indices.all { it in 0 until mesh.vertexCount })
        assertTrue(mesh.vertices.all { it.isFinite() })
        assertEquals(Buoy.DECK, mesh.vertices[1], .001f)
        assertFalse(Buoy.fits(world, Islands.LANE_X, -4600f))
        assertFalse(Buoy.fits(world, Islands.LIGHT_X, Islands.LIGHT_Z))
        assertFalse(Buoy.fits(world, 0f, 0f))
        assertTrue(Buoy.fits(world, 0f, Buoy.FIRST_Z))
        assertFalse(Buoy.fits(world, 0f, 1750f))
    }
}
