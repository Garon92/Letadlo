package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2

class ProgressTest {

    private val dt = 1f / 60f

    private fun stats(
        aircraft: AircraftType = AircraftType.SPORT, tookOff: Boolean = true, distance: Float = 1000f,
        maxSpeed: Float = 50f, bestCombo: Int = 1, targets: Int = 0, rescued: Int = 0, aerobatics: Int = 0,
        stars: Int = 0, laps: Int = 0, airliner: Int = 0, near: Int = 0,
    ) = FlightStats(
        aircraft, tookOff, 60f, distance, 1000, maxSpeed, bestCombo, 0, targets, rescued, 0, stars,
        0, laps, aerobatics, near, 0, airliner,
    )

    @Test
    fun helicopterWinchesTheInjuredWhileHovering() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.HELICOPTER)
        val m = Missions(w, AircraftType.HELICOPTER)
        m.update(dt, f, null)
        val pick = m.goals.first { it.kind == GoalKind.PICKUP }
        // visí 12 m nad zraněným (nepřistane)
        f.placeInAir(pick.x + 3f, pick.y + f.gearHeight + 12f, pick.z, 0f, 0f)
        var t = 0f
        var sawWinch = false
        while (t < 6f && !m.carrying) {
            f.update(dt, 0f, 0f)
            m.update(dt, f, null)
            if (m.winch > 0.3f) sawWinch = true
            t += dt
        }
        assertTrue("naviják běžel", sawWinch)
        assertTrue("zraněný na palubě bez přistání", m.carrying)
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        // u nemocnice zase stačí viset
        val drop = m.goals.first { it.kind == GoalKind.DROPOFF }
        f.placeInAir(drop.x, drop.y + f.gearHeight + 10f, drop.z, 0f, 0f)
        t = 0f
        while (t < 6f && m.rescued == 0) {
            f.update(dt, 0f, 0f)
            m.update(dt, f, null)
            t += dt
        }
        assertEquals(1, m.rescued)
    }

    @Test
    fun helicopterSlowsDownNearTheTarget() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.HELICOPTER)
        val m = Missions(w, AircraftType.HELICOPTER)
        m.update(dt, f, null)
        val pick = m.goals.first { it.kind == GoalKind.PICKUP }
        f.placeInAir(pick.x, pick.y + f.gearHeight + 20f, pick.z + 15f, 0f, 30f)
        // do 2,5 s nad zraněným skoro zastaví (pak ho naviják vytáhne a letí se dál)
        repeat(150) {
            f.update(dt, 0f, 0f)
            m.update(dt, f, null)
        }
        assertTrue("u cíle skoro stojí (${f.speed} m/s)", f.speed < 2f)
        assertTrue("zastavil kousek od zraněného", kotlin.math.abs(f.z - pick.z) < 10f)
        assertEquals(0f, FlightModel(w, AircraftType.HELICOPTER).hoverAssist)
    }

    @Test
    fun droneLapRecordIsTracked() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.DRONE)
        val m = Missions(w, AircraftType.DRONE)
        m.lapRecord = 500f
        f.placeInAir(3000f, w.groundHeight(3000f, 3000f) + 10f, 3000f, 0f, 42f)
        m.update(dt, f, null)
        repeat(10) {
            val g = m.goals.first { it.kind == GoalKind.GATE && !it.preview }
            f.placeInAir(g.x - g.nx * 10f, g.y, g.z - g.nz * 10f, atan2(g.nx, -g.nz), 42f)
            g.prevSide = Float.NaN
            repeat(30) {
                f.update(dt, 0f, 0f)
                m.update(dt, f, null)
            }
        }
        assertEquals(1, m.laps)
        assertTrue(m.bestLap > 0f && m.bestLap < 500f)
        assertEquals(m.bestLap, m.lapRecord)
        assertTrue(m.popups.any { it.text.startsWith("Nový rekord úseku") })
    }

    @Test
    fun comboMilestonesHaveTheirOwnFanfare() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, AircraftType.SPORT)
        f.placeInAir(2000f, 600f, 2000f, 0f, 70f)
        m.update(dt, f, null)
        repeat(3) {
            val g = m.goals.first { it.kind == GoalKind.RING && !it.preview }
            f.placeInAir(g.x - g.nx * 60f, g.y, g.z - g.nz * 60f, atan2(g.nx, -g.nz), 70f)
            g.prevSide = Float.NaN
            var t = 0f
            while (t < 1.2f) { f.update(dt, 0f, 0f); m.update(dt, f, null); t += dt }
        }
        val combo = m.popups.first { it.text.startsWith("Kombo ×4") }
        assertEquals(Fx.COMBO, combo.fx)
    }

    @Test
    fun achievementsUnlockFromTotalsAndFlights() {
        val t = Totals()
        val first = stats()
        t.add(first)
        val got = Achievements.newlyUnlocked(t, first, Medals.NONE, emptySet()).map { it.id }
        assertEquals(listOf("takeoff"), got)
        // na zemi se nic nepočítá
        val ground = stats(tookOff = false, distance = 500000f)
        t.add(ground)
        assertEquals(1, t.flights)
        assertTrue(t.distance < 100000f)
        // sbírané součty
        repeat(5) { t.add(stats(rescued = 1, aircraft = AircraftType.HELICOPTER)) }
        val f2 = stats(maxSpeed = 400f, bestCombo = 8, aerobatics = 1, stars = 3, aircraft = AircraftType.FIGHTER)
        t.add(f2)
        val ids = Achievements.newlyUnlocked(t, f2, Medals.GOLD, setOf("takeoff")).map { it.id }.toSet()
        assertTrue(ids.containsAll(listOf("rescuer", "mach", "combo8", "aerobat", "butter", "golden")))
        assertFalse("už odemčené se neopakuje", "takeoff" in ids)
        assertFalse("všechna letadla ještě ne", "allplanes" in ids)
        for (a in AircraftType.entries) t.add(stats(aircraft = a))
        assertTrue("allplanes" in Achievements.newlyUnlocked(t, stats(), Medals.NONE, emptySet()).map { it.id })
        assertEquals(13, Achievements.ALL.size)
        assertEquals("každý úspěch má jedinečné id", Achievements.ALL.size, Achievements.ALL.map { it.id }.toSet().size)
    }

    @Test
    fun closePassesWhoosh() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.FIGHTER)
        val m = Missions(w, AircraftType.FIGHTER)
        f.placeInAir(0f, 1200f, -8000f, 0f, 250f)
        val t = AirTraffic(w)
        val p = t.planes[0]
        t.spawn(p, f)
        p.x = f.x + 40f; p.z = f.z - 600f; p.y = f.y; p.heading = 3.14159f; p.speed = 160f; p.agl = 5000f
        var sounds = 0
        var time = 0f
        while (time < 5f && f.phase != FlightPhase.CRASHED) {
            f.update(dt, 0f, 0f)
            p.x = f.x + 40f
            t.update(dt, f)
            t.flyby?.let {
                assertEquals(p.type, it.type)
                assertTrue(it.speed > 300f && it.eta > 0f)
                sounds++
            }
            m.update(dt, f, null, t)
            time += dt
        }
        assertEquals(1, sounds)
        assertEquals(Fx.AIR_PASS, m.popups.first { it.text.startsWith("Těsně kolem letadla") }.fx)
    }
}
