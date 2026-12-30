package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/**
 * Celé úkoly odletěné jednoduchým autopilotem od začátku do konce. Zkoušky, které letadlo k cíli
 * jen přenesou, nepoznají, že se k němu ve hře nedá doletět.
 */
class FlownMissionsTest {

    private val dt = 1f / 60f

    private fun step(f: FlightModel, m: Missions, roll: Float, pitch: Float) {
        repeat(3) { f.update(dt / 3f, roll, pitch) }
        m.update(dt, f, null)
    }

    /** Letí vrtulníkem k cíli záchrany a nad ním klesne na [hover] metrů. Vrátí čas, nebo −1. */
    private fun flyTo(kind: GoalKind, w: World, f: FlightModel, m: Missions, hover: Float): Float {
        var t = 0f
        while (t < 200f && f.phase != FlightPhase.CRASHED) {
            val g = m.goals.firstOrNull { it.kind == kind } ?: return t
            val d = hypot(g.x - f.x, g.z - f.z)
            val turn = FlightModel.wrapPi(atan2(g.x - f.x, -(g.z - f.z)) - f.heading)
            var want = max(hover, hover + (d - 250f) * 0.17f)
            // cestou se drží nad svahy i nad domy
            if (d > g.radius) for (ahead in 0..140 step 20) {
                val x = f.x + sin(f.heading) * ahead
                val z = f.z - cos(f.heading) * ahead
                want = max(want, w.surfaceHeight(x, z) + 25f - g.y)
                var y = f.y
                while (w.hitObstacle(x, y, z, 12f) != null) y += 15f
                if (y > f.y) want = max(want, y - f.gearHeight - g.y)
            }
            step(f, m, (turn * 2.5f).coerceIn(-1f, 1f), ((want - (f.y - f.gearHeight - g.y)) * 0.12f).coerceIn(-1f, 1f))
            t += dt
        }
        return -1f
    }

    @Test
    fun rescueCanBeFlownFromStartToHospital() {
        for (map in MapType.entries) for (hover in listOf(8f, 20f)) {
            val w = World(map)
            val f = FlightModel(w, AircraftType.HELICOPTER)
            val m = Missions(w, AircraftType.HELICOPTER)
            m.update(dt, f, null)
            val pick = m.goals.first { it.kind == GoalKind.PICKUP }
            f.placeInAir(pick.x, pick.y + f.gearHeight + 120f, pick.z + 900f, 0f, 70f)
            val there = flyTo(GoalKind.PICKUP, w, f, m, hover)
            assertTrue("$map z $hover m: ke zraněnému se nedá doletět (${f.crashReason})", there > 0f)
            assertTrue("$map: cesta trvala $there s", there < 60f)
            assertTrue(m.carrying)
            // zpátky k nemocnici na letišti
            f.placeInAir(Missions.HOSPITAL_X, w.airportHeight + 150f, 900f, 0f, 70f)
            val back = flyTo(GoalKind.DROPOFF, w, f, m, hover)
            assertTrue("$map z $hover m: do nemocnice se nedá doletět (${f.crashReason})", back > 0f)
            assertEquals(1, m.rescued)
        }
    }

    @Test
    fun helicopterIsNotTrappedAboveTheTarget() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.HELICOPTER)
        val m = Missions(w, AircraftType.HELICOPTER)
        m.update(dt, f, null)
        val pick = m.goals.first { it.kind == GoalKind.PICKUP }
        f.placeInAir(pick.x, pick.y + f.gearHeight + 50f, pick.z, 0f, 0f)
        var t = 0f
        while (t < 30f && hypot(f.x - pick.x, f.z - pick.z) < 150f) {
            step(f, m, 0f, 0.6f)
            t += dt
        }
        assertTrue("stoupáním se od cíle dá odletět (${t} s)", t < 25f)
    }

    /** Přiletí po 3° ose PAPI, podrovná v [flare] metrech a po dosednutí nechá letadlo dobrzdit. */
    private fun land(f: FlightModel, m: Missions, w: World, flare: Float) {
        val slope = Math.toRadians(3.0).toFloat()
        val aim = World.RUNWAY_HALF_LENGTH - 100f
        val start = World.RUNWAY_HALF_LENGTH + 8_000f
        f.placeInAir(0f, w.airportHeight + (start - aim) * tan(slope) + f.gearHeight, start, 0f, 180f)
        var t = 0f
        while (t < 170f && f.phase == FlightPhase.AIRBORNE) {
            val agl = f.y - f.gearHeight - w.airportHeight
            val want = max((f.z - aim) * tan(slope), 0f)
            val vs = if (agl < flare) -max(2.2f, agl * 0.6f) else -f.speed * sin(slope) + (want - agl) * 0.4f
            val nose = asin((vs / f.speed).coerceIn(-0.35f, 0.35f))
            step(f, m, 0f, nose / FlightModel.rad(if (nose < 0f) f.type.maxPitchDownDeg else f.type.maxPitchUpDeg))
            t += dt
        }
    }

    @Test
    fun airlinerLandsAndStopsOnTheRunway() {
        for (map in MapType.entries) for (flare in listOf(10f, 25f)) {
            val w = World(map)
            val f = FlightModel(w, AircraftType.AIRLINER)
            val m = Missions(w, AircraftType.AIRLINER)
            f.placeInAir(0f, 1800f, -3000f, 0f, 150f)
            m.update(dt, f, null)
            repeat(Missions.ROUTE_RINGS) {
                val g = m.goals.first { it.kind == GoalKind.RING && !it.preview }
                f.placeInAir(g.x - g.nx * 60f, g.y, g.z - g.nz * 60f, atan2(g.nx, -g.nz), 150f)
                g.prevSide = Float.NaN
                repeat(60) { f.update(dt, 0f, 0f); m.update(dt, f, null) }
            }
            assertTrue(m.objective, m.objective.contains("koridor"))
            land(f, m, w, flare)
            assertEquals("$map, podrovnání $flare m: ${f.crashReason}", FlightPhase.ROLLING, f.phase)
            assertEquals("$map: všechny brány koridoru", Missions.ROUTE_RINGS + 3, m.rings)
            val touchdown = f.speed
            var t = 0f
            while (t < 60f && f.phase == FlightPhase.ROLLING && f.speed > 1f && m.airlinerFlights >= 1) {
                step(f, m, 0f, 0f)
                assertTrue("$map: dosedl $touchdown m/s a vyjel z dráhy", abs(f.z) < World.RUNWAY_HALF_LENGTH)
                t += dt
            }
            assertEquals("$map: ${f.crashReason}", FlightPhase.ROLLING, f.phase)
            assertEquals(1, m.airlinerFlights)
        }
    }

    /** Pod sestupovou osou a kolem ní nesmí od nejvzdálenější brány koridoru stát kopec. */
    @Test
    fun approachToTheRunwayIsClear() {
        for (map in MapType.entries) {
            val w = World(map)
            for (d in 200..7_500 step 100) for (side in listOf(-120f, 0f, 120f)) {
                val z = World.RUNWAY_HALF_LENGTH + d
                val path = w.airportHeight + (d + 300f) * tan(Math.toRadians(3.0)).toFloat()
                val ground = w.surfaceHeight(side, z)
                assertTrue("$map: $d m před dráhou je terén ${ground - path} m nad sestupovou osou", ground < path - 6f)
                assertNull("$map: překážka $d m před dráhou", w.hitObstacle(side, path, z, 5f))
            }
        }
    }

    /** Les kolem letiště nekončí rovnou čarou na hraně letištního údolí. */
    @Test
    fun forestContinuesAcrossTheAirportValleyEdge() {
        for (map in MapType.entries) {
            val w = World(map)
            for (z in -3000..3000 step 100) for (side in listOf(-1f, 1f)) {
                var inside = 0f
                var outside = 8000f
                if (w.airportWeight(0f, z.toFloat()) <= 0f) continue
                repeat(24) {
                    val x = (inside + outside) / 2f
                    if (w.airportWeight(side * x, z.toFloat()) > 0f) inside = x else outside = x
                }
                val jump = abs(w.forestMask(side * inside, z.toFloat()) - w.forestMask(side * outside, z.toFloat()))
                assertTrue("$map: les skočí o $jump v ${side * inside}, $z", jump < 0.05f)
            }
        }
    }

    /** Kolize odstavených letadel sedí na jejich tvar i se svislou ocasní plochou. */
    @Test
    fun parkedAircraftAreSolidUpToTheTail() {
        val w = World(MapType.COUNTRYSIDE)
        for (p in w.parkedAircraft) {
            val mesh = AircraftMeshes.body(p.type)
            var missed = 0
            for (i in 0 until mesh.vertexCount) {
                val o = i * MeshBuilder.STRIDE
                // příď míří do +X
                val x = p.x - mesh.vertices[o + 2]
                val y = w.airportHeight + p.type.gearHeight + mesh.vertices[o + 1]
                val z = p.z + mesh.vertices[o]
                if (w.hitObstacle(x, y, z, 0.6f) != ObstacleKind.BUILDING) missed++
            }
            assertEquals("${p.type}: vrcholy mimo kolizi", 0, missed)
        }
    }

    @Test
    fun comboMaximumIsAnnouncedOnce() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, AircraftType.SPORT)
        f.placeInAir(0f, 700f, -4000f, 0f, 70f)
        m.update(dt, f, null)
        val said = ArrayList<String>()
        repeat(14) {
            val g = m.goals.firstOrNull { it.kind == GoalKind.RING && !it.preview } ?: return@repeat
            f.placeInAir(g.x - g.nx * 20f, g.y, g.z - g.nz * 20f, atan2(g.nx, -g.nz), 70f)
            g.prevSide = Float.NaN
            repeat(45) {
                f.update(dt, 0f, 0f)
                m.update(dt, f, null)
                said += m.popups.map { it.text }
                m.popups.clear()
            }
        }
        assertEquals(Missions.MAX_MULT, m.multiplier)
        assertEquals("$said", 1, said.count { it.contains("maximum") })
        assertEquals(1, said.count { it.startsWith("Kombo ×4") })
    }

    @Test
    fun unfinishedFlightCanBeStored() {
        val f = FlightStats(
            AircraftType.DRONE, true, 61.5f, 1234.25f, 9876, 44.5f, 8, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11,
        )
        val g = FlightStats.decode(f.encode())!!
        assertEquals(f.encode(), g.encode())
        assertEquals(AircraftType.DRONE, g.aircraft)
        assertEquals(11, g.airlinerFlights)
        assertEquals(61.5f, g.airTime, 0f)
        assertNull(FlightStats.decode("něco jiného"))
        assertNull(FlightStats.decode("DRONE;true;1.0"))
    }
}
