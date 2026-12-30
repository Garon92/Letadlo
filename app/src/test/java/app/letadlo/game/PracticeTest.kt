package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class PracticeTest {
    private val world = World(MapType.COUNTRYSIDE)
    private val f = FlightModel(world, AircraftType.FIGHTER).apply { placeInAir(0f, 950f, 1000f, 0f, 160f) }
    private val combat = Combat(world, Life(world))
    private fun balloon(x: Float = 0f, y: Float = f.y, d: Float = 1300f) =
        Goal(GoalKind.AIR_TARGET, x, y, f.z - d, 8f, TargetStyle.BALLOON)

    @Test
    fun tapBetweenFramesFiresOnlyOnceAndCanBeCancelled() {
        for (weapon in listOf(Weapon.ROCKETS, Weapon.BOMBS, Weapon.CANNON)) {
            val c = Combat(world, Life(world))
            c.trigger = true
            c.trigger = false
            repeat(60) { c.update(1f / 60f, f, weapon) }
            assertEquals(1, c.launches)
            c.trigger = true
            c.cancelTrigger()
            c.update(1f / 60f, f, weapon)
            assertEquals(1, c.launches)
            c.trigger = true
            c.reset()
            c.update(1f / 60f, f, weapon)
            assertEquals(1, c.launches)
        }
    }

    @Test
    fun greenFrameMatchesAnActualBalloonHit() {
        for (offset in listOf(0f, -22f)) {
            val c = Combat(world, Life(world))
            val m = Missions(world, f.type)
            val g = balloon(y = f.y + offset)
            m.goals.add(g)
            val aligned = c.aligned(f, g)
            assertEquals(offset == 0f, aligned)
            c.fire(f)
            repeat(150) { c.update(1f / 60, f, Weapon.NONE); m.update(1f / 60, f, c) }
            assertEquals(aligned, g.dead)
        }
    }

    @Test
    fun nextWingDriftAndTimeLimitAffectAlignment() {
        val g = balloon(-13f)
        assertTrue(combat.aligned(f, g))
        combat.fire(f)
        assertFalse(combat.aligned(f, g))
        g.vx = 3f
        assertTrue(combat.aligned(f, g))
        assertFalse(combat.aligned(f, balloon(d = 4400f)))
        assertFalse(combat.aligned(f, balloon(d = -200f)))
        g.dead = true
        assertFalse(combat.aligned(f, g))
    }

    @Test
    fun balloonIsCenteredOnCollisionAndBracketsLeaveCenterClear() {
        val sphere = LifeMeshes.target(TargetStyle.BALLOON)
        assertEquals(9.85f, sphere.top, 0.1f)
        val frame = LifeMeshes.brackets()
        assertTrue(frame.vertexCount > 0)
        for (i in 0 until frame.vertexCount) {
            val k = i * MeshBuilder.STRIDE
            assertTrue(maxOf(kotlin.math.abs(frame.vertices[k]), kotlin.math.abs(frame.vertices[k + 1])) > 0.8f)
        }
    }
}
