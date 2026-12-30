package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class CannonSightTest {
    @Test fun firstGearRouteOffersARealCrossingShotOnEveryMap() {
        for (map in MapType.entries) {
            val w = World(map)
            val f = FlightModel(w, AircraftType.AIRSHIP)
            val m = Missions(w, f.type)
            val c = Combat(w, Life(w))
            val sight = CannonSight()
            val dt = 1f / 60
            m.update(dt, f, c)
            val pirate = m.goals.first { it.style == TargetStyle.PIRATE }
            val third = m.goals.first { it.kind == GoalKind.GEAR && it.order == 2 }
            assertTrue(abs(third.x) > 40f)
            var fireAt = 0f
            for (step in 0 until 60 * 25) {
                repeat(3) { f.update(dt / 3, 0f, if (f.altitudeAgl < 39.5f) .65f else 0f) }
                c.update(dt, f, Weapon.CANNON)
                c.trigger = false
                m.update(dt, f, c)
                if (pirate.dead) break
                if (sight.update(f, c, m.goals) && sight.target === pirate && fireAt == 0f) {
                    assertTrue(abs(sight.leadX - pirate.x) > 15f)
                    fireAt = f.totalTime
                    c.trigger = true
                }
            }
            assertTrue("$map výstřel po $fireAt s", fireAt in 13f..21f)
            assertTrue("$map minul v čase ${f.totalTime}", pirate.dead)
            assertEquals(1, c.launches)
            assertEquals(1, m.targets)
        }
    }

    @Test fun alternatingGunsMatchPreviewAtDifferentFrameRates() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.AIRSHIP)
        val c = Combat(w, Life(w))
        f.placeInAir(0f, 550f, 0f, 0f, 35f)
        val p = FloatArray(3)
        for (rate in listOf(20, 30, 60, 120)) {
            for (side in listOf(-1f, 1f)) {
                c.predictCannon(f, 3f, p)
                assertEquals(2.4f * side, p[0], .001f)
                c.fireCannon(f)
                val shell = c.shells.last()
                repeat(rate * 3) { c.update(1f / rate, f, Weapon.NONE) }
                assertArrayEquals(p, floatArrayOf(shell.x, shell.y, shell.z), .04f)
            }
            c.reset()
        }
    }

    @Test fun noCueForDeadTargetsWrongHeadingOrAHiddenPirate() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.AIRSHIP)
        val c = Combat(w, Life(w))
        val s = CannonSight()
        val g = Goal(GoalKind.AIR_TARGET, 0f, 0f, 0f, 14f, TargetStyle.PIRATE)
        val targets = listOf(g)
        fun aim(x: Float, y: Float, heading: Float): Boolean {
            f.placeInAir(x, y, 780f, heading, 35f)
            c.predictCannon(f, 2.4f, s.aim)
            g.orbit = 180f
            val a = g.pirateAngleAfter(2.4f)
            g.cx = s.aim[0] - cos(a) * g.orbit
            g.cz = s.aim[2] - sin(a) * g.orbit
            g.y = s.aim[1]
            g.movePirate(0f)
            return s.update(f, c, targets)
        }
        assertTrue(aim(0f, 250f, 0f))
        f.placeInAir(0f, 250f, 780f, FlightModel.rad(8f), 35f)
        assertFalse(s.update(f, c, targets))
        f.placeInAir(0f, 250f, 780f, FlightModel.rad(180f), 35f)
        assertFalse(s.update(f, c, targets))
        assertNull(s.target)
        // V cestě stojí řídicí věž.
        assertFalse(aim(-104f, w.airportHeight + 34f, 0f))
        g.dead = true
        assertFalse(aim(0f, 250f, 0f))
        assertNull(s.target)
    }
}
