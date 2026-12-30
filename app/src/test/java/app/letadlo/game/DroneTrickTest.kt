package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class DroneTrickTest {
    private val w = World(MapType.COUNTRYSIDE)
    private val drone = AircraftType.DRONE

    @Test fun gateRollScoresExactlyOnceAndOnlyAfterCompletion() {
        for (rate in listOf(20, 30, 60)) for (offset in listOf(0f, 6f)) {
            val f = FlightModel(w, drone)
            val m = Missions(w, drone)
            val dt = 1f / rate
            f.placeInAir(offset, 500f, 12f, 0f, drone.cruise)
            m.update(dt, f, null)
            m.goals.clear()
            m.goals.add(Goal(GoalKind.GATE, 0f, 500f, 0f, 3.5f))
            assertTrue(f.startFlip())
            repeat(rate) {
                repeat(3) { f.update(dt / 3, 0f, 0f) }
                m.update(dt, f, null)
                assertEquals(f.flips, m.flipsScored)
            }
            val hit = offset == 0f
            assertEquals(if (hit) 1 else 0, m.gates)
            val roll = m.popups.single { it.text.contains("salto", ignoreCase = true) }
            assertEquals(hit, roll.text.startsWith("Salto bránou!"))
            assertEquals(if (hit) 900 else 150, roll.points)
        }
    }

    @Test fun proximityAloneIsNotACompletedNearMiss() {
        val f = FlightModel(w, drone)
        val m = Missions(w, drone, freeFlight = true)
        val tree = (-6..6).asSequence().flatMap { x -> w.content(x, 6).trees.asSequence() }
            .first { it.kind.collides && it.height > 5f }
        f.placeInAir(tree.x, tree.y + tree.height * .5f, tree.z + tree.radius * .7f + 2f, 0f, 42f)
        repeat(5) { m.update(1f / 60f, f, null) }
        assertEquals(0, m.nearMisses)
        f.placeInAir(0f, 150f, 0f, 0f, 42f)
        repeat(5) { m.update(1f / 60f, f, null) }
        assertEquals(1, m.nearMisses)
        assertEquals(0, m.score)
    }
}
