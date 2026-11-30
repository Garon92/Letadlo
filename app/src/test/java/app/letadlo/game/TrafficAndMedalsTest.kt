package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class TrafficAndMedalsTest {

    private val dt = 1f / 60f

    @Test
    fun trafficSpawnsAheadAndStaysAboveTerrain() {
        for (map in MapType.entries) {
            val w = World(map)
            val f = FlightModel(w, AircraftType.SPORT)
            f.placeInAir(0f, w.groundHeight(0f, -6000f) + 300f, -6000f, 0f, 60f)
            val t = AirTraffic(w)
            var seen = 0
            var time = 0f
            while (time < 90f) {
                f.update(dt, 0f, 0f)
                t.update(dt, f)
                for (p in t.planes) {
                    if (!p.active) continue
                    seen = maxOf(seen, t.activeCount())
                    val ground = w.surfaceHeight(p.x, p.z)
                    assertTrue("$map ${p.type} nad terénem (${p.y - ground} m)", p.y > ground + 10f)
                    val dx = p.x - f.x
                    val dz = p.z - f.z
                    assertTrue("$map provoz v okolí hráče", dx * dx + dz * dz < AirTraffic.DESPAWN * AirTraffic.DESPAWN * 1.01f)
                }
                if (f.phase == FlightPhase.CRASHED) break
                time += dt
            }
            assertTrue("$map na obloze létají cizí letadla ($seen)", seen >= 2)
        }
    }

    @Test
    fun hittingAnotherPlaneEndsTheFlight() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.SPORT)
        f.placeInAir(0f, 900f, -8000f, 0f, 60f)
        val t = AirTraffic(w)
        val p = t.planes[0]
        t.spawn(p, f)
        // postavit ho přímo do dráhy letu
        p.x = f.x; p.z = f.z - 30f; p.y = f.y; p.heading = 3.14159f; p.speed = 160f
        var time = 0f
        while (time < 2f && f.phase != FlightPhase.CRASHED) {
            f.update(dt, 0f, 0f)
            t.update(dt, f)
            time += dt
        }
        assertEquals(FlightPhase.CRASHED, f.phase)
        assertEquals(CrashReason.MIDAIR, f.crashReason)
    }

    @Test
    fun closePassAroundAnotherPlaneScoresOnce() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.FIGHTER)
        val m = Missions(w, AircraftType.FIGHTER)
        f.placeInAir(0f, 1200f, -8000f, 0f, 250f)
        val t = AirTraffic(w)
        val p = t.planes[0]
        t.spawn(p, f)
        // míjí se 40 m vedle sebe v opačném směru
        p.x = f.x + 40f; p.z = f.z - 600f; p.y = f.y; p.heading = 3.14159f; p.speed = 160f; p.agl = 5000f
        var time = 0f
        while (time < 5f && f.phase != FlightPhase.CRASHED) {
            f.update(dt, 0f, 0f)
            p.x = f.x + 40f // držet vedle dráhy (vlastní řízení provozu by ho mohlo odklonit)
            t.update(dt, f)
            m.update(dt, f, null, t)
            time += dt
        }
        assertEquals("těsný průlet se počítá jednou", 1, m.trafficPasses)
        assertTrue(m.popups.any { it.text.startsWith("Těsně kolem letadla") })
    }

    @Test
    fun fighterBreaksSoundBarrier() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.FIGHTER)
        val m = Missions(w, AircraftType.FIGHTER)
        f.placeInAir(0f, 2500f, -20000f, 0f, 300f)
        var time = 0f
        // střemhlav nabere rychlost
        while (time < 30f && f.machCrossings == 0) {
            f.update(dt, 0f, -0.6f)
            m.update(dt, f, null)
            time += dt
        }
        assertEquals(1, f.machCrossings)
        assertTrue("max. rychlost nad zvukem", f.maxSpeed > FlightModel.SPEED_OF_SOUND)
        assertTrue(m.popups.any { it.text.startsWith("Zvuková bariéra") })
        f.reset()
        assertEquals(0, f.machCrossings)
        assertEquals(0f, f.maxSpeed)
    }

    @Test
    fun medalsFollowThresholds() {
        for (type in AircraftType.entries) {
            val t = Medals.thresholds(type)
            assertTrue(t[0] < t[1] && t[1] < t[2])
            assertEquals(Medals.NONE, Medals.medal(type, t[0] - 1))
            assertEquals(Medals.BRONZE, Medals.medal(type, t[0]))
            assertEquals(Medals.SILVER, Medals.medal(type, t[1]))
            assertEquals(Medals.GOLD, Medals.medal(type, t[2] + 5))
            assertEquals(t[1] - t[0], Medals.toNext(type, t[0]))
            assertEquals(0, Medals.toNext(type, t[2]))
        }
    }

    @Test
    fun primaryGoalPointsToTheRightTarget() {
        val w = World(MapType.COUNTRYSIDE)
        // sportovní: aktuální kruh, ne ukázka dalšího
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, AircraftType.SPORT)
        f.placeInAir(2000f, 600f, 2000f, 0f, 70f)
        m.update(dt, f, null)
        val g = m.primaryGoal(f)
        assertNotNull(g)
        assertEquals(GoalKind.RING, g!!.kind)
        assertTrue(!g.preview)
        // vrtulník: nejdřív zraněný, s ním na palubě nemocnice
        val h = FlightModel(w, AircraftType.HELICOPTER)
        val mh = Missions(w, AircraftType.HELICOPTER)
        mh.update(dt, h, null)
        assertEquals(GoalKind.PICKUP, mh.primaryGoal(h)!!.kind)
        // bombardér: nejbližší pozemní cíl
        val b = FlightModel(w, AircraftType.BOMBER)
        val mb = Missions(w, AircraftType.BOMBER)
        b.placeInAir(0f, 600f, -15000f, 0f, 120f)
        mb.update(dt, b, Combat(w, Life(w)))
        val target = mb.primaryGoal(b)!!
        assertEquals(GoalKind.GROUND_TARGET, target.kind)
        val dt0 = sqrt((target.x - b.x) * (target.x - b.x) + (target.z - b.z) * (target.z - b.z))
        for (o in mb.goals.filter { it.kind == GoalKind.GROUND_TARGET }) {
            val d = sqrt((o.x - b.x) * (o.x - b.x) + (o.z - b.z) * (o.z - b.z))
            assertTrue("vybraný je nejbližší", dt0 <= d + 0.01f)
        }
    }

    @Test
    fun bestComboAndMaxSpeedAreTracked() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, AircraftType.SPORT)
        f.placeInAir(2000f, 600f, 2000f, 0f, 70f)
        m.update(dt, f, null)
        repeat(3) {
            val g = m.goals.first { it.kind == GoalKind.RING && !it.preview }
            f.placeInAir(g.x - g.nx * 60f, g.y, g.z - g.nz * 60f, kotlin.math.atan2(g.nx, -g.nz), 70f)
            g.prevSide = Float.NaN
            var t = 0f
            while (t < 1.2f) { f.update(dt, 0f, 0f); m.update(dt, f, null); t += dt }
        }
        assertEquals(4, m.bestMultiplier)
        assertTrue(f.maxSpeed > 60f)
        m.reset()
        assertEquals(1, m.bestMultiplier)
    }

    @Test
    fun trafficHeadingCrossesPlayerPath() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.SPORT)
        f.placeInAir(0f, 600f, -6000f, 0f, 60f)
        val t = AirTraffic(w)
        repeat(30) {
            val p = t.planes[it % t.planes.size]
            t.spawn(p, f)
            // míří zhruba k hráči (do 2,5 km od něj)
            val dx = f.x - p.x
            val dz = f.z - p.z
            val d = sqrt(dx * dx + dz * dz)
            val hx = sin(p.heading)
            val hz = -cos(p.heading)
            val along = dx * hx + dz * hz
            val side = kotlin.math.abs(-dx * hz + dz * hx)
            assertTrue("letí směrem k hráči", along > 0f)
            assertTrue("mine ho nanejvýš o pár km (${side.toInt()} m z ${d.toInt()} m)", side < 2500f)
        }
    }
}
