package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class TargetPaceTest {
    private val w = World(MapType.COUNTRYSIDE)
    private val combat = Combat(w, Life(w))
    private val startZ = -15000f
    private val bomber = FlightModel(w, AircraftType.BOMBER).apply { placeInAir(0f, 600f, startZ, 0f, 120f) }
    private val m = Missions(w, bomber.type)

    private fun ground(behind: Float, style: Int, x: Float = 0f) =
        Goal(GoalKind.GROUND_TARGET, x, 80f, startZ + behind, TargetStyle.radius(style), style)

    private fun formation() = listOf(
        ground(260f, TargetStyle.RADAR),
        ground(1700f, TargetStyle.FUEL, 750f),
        ground(2400f, TargetStyle.FACTORY),
    ).also { m.goals.addAll(it) }

    private fun waitFrames(n: Int) = repeat(n) { m.update(0.05f, bomber, combat) }

    @Test
    fun swapsJustOneDistantTargetAndPointsAtTheNewPass() {
        val initial = formation()
        waitFrames(55)
        assertEquals(initial, m.goals)
        waitFrames(15)
        val next = m.primaryGoal(bomber)!!
        assertTrue(next.z < startZ)
        assertEquals(TargetStyle.FACTORY, next.style)
        assertEquals(listOf(initial[0], initial[1], next), m.goals)
        waitFrames(100)
        assertEquals(listOf(initial[0], initial[1], next), m.goals)
        assertEquals(0, m.score)
        assertEquals(0, m.targets)
    }

    @Test
    fun turnAndRestartInterruptTheDelayAndCloseTargetsStay() {
        val initial = formation()
        waitFrames(55)
        bomber.placeInAir(0f, 600f, startZ, PI.toFloat(), 120f)
        waitFrames(40)
        bomber.placeInAir(0f, 600f, startZ, 0f, 120f)
        waitFrames(55)
        assertEquals(initial, m.goals)
        m.reset()
        m.goals.addAll(initial)
        waitFrames(55)
        assertEquals(initial, m.goals)
        initial.forEach { it.z = startZ + 550f }
        waitFrames(100)
        assertEquals(initial, m.goals)
    }

    @Test
    fun pendingBombStillScoresWhileAnotherTargetMovesAhead() {
        val initial = formation()
        val target = initial.last()
        combat.bombs.add(Bomb(target.x, 130f, target.z + 140f, 0f, -55f, -120f))
        waitFrames(75)
        assertTrue(target in m.goals)
        assertTrue(initial[1] !in m.goals)
        assertTrue(m.goals.any { it.z < startZ && it.style == TargetStyle.FUEL })
        combat.explosion(target.x, target.y, target.z, Combat.BOMB_BLAST)
        waitFrames(1)
        assertTrue(target.dead)
        assertEquals(1, m.targets)
    }

    @Test
    fun fighterKeepsTheBalloonInTheRocketPathAndBothKindsOfTargets() {
        val f = FlightModel(w, AircraftType.FIGHTER).apply { placeInAir(0f, 600f, startZ, 0f, 350f) }
        val missions = Missions(w, f.type)
        val aimed = Goal(GoalKind.AIR_TARGET, 0f, 490f, startZ + 2700f, 8f, TargetStyle.BALLOON)
        val other = Goal(GoalKind.AIR_TARGET, 800f, 490f, startZ + 2000f, 8f, TargetStyle.BALLOON)
        missions.goals.addAll(listOf(aimed, other, ground(420f, TargetStyle.RADAR), ground(900f, TargetStyle.FUEL)))
        combat.rockets.add(Rocket(0f, aimed.y, aimed.z + 260f, 0f, 0f, -850f))
        repeat(75) { missions.update(0.05f, f, combat) }
        val air = missions.goals.filter { it.kind == GoalKind.AIR_TARGET }
        assertEquals(2, air.size)
        assertTrue(aimed in air && other !in air)
        assertTrue(air.any { it.z < startZ && it.style == TargetStyle.BALLOON })
        assertEquals(2, missions.goals.count { it.kind == GoalKind.GROUND_TARGET })
        assertEquals(GoalKind.RING, missions.primaryGoal(f)?.kind)
    }

    @Test
    fun noLoadedSpotKeepsOldTargetsAndFreeFlightStaysEmpty() {
        w.generateForQueries = false
        val initial = formation()
        waitFrames(95)
        assertEquals(initial, m.goals)
        val free = Missions(w, bomber.type, freeFlight = true)
        repeat(95) { free.update(0.05f, bomber, combat) }
        assertTrue(free.goals.isEmpty())
    }

    @Test
    fun airshipRetainsPiratesBehindIt() {
        val f = FlightModel(w, AircraftType.AIRSHIP).apply { placeInAir(0f, 600f, startZ, 0f, 35f) }
        val missions = Missions(w, f.type)
        missions.update(0.05f, f, combat)
        val pirates = missions.goals.filter { it.style == TargetStyle.PIRATE }
        assertEquals(2, pirates.size)
        for (g in pirates) g.cz = startZ + 2800f
        repeat(95) { missions.update(0.05f, f, combat) }
        assertTrue(pirates.all { it in missions.goals && it.z > f.z })
    }
}
