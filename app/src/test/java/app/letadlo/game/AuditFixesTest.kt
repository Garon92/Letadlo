package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Chyby nalezené při kontrole herní logiky – každá má svůj test. */
class AuditFixesTest {

    private val dt = 1f / 60f

    private fun landSoftly(f: FlightModel, m: Missions, maxTime: Float = 20f) {
        var t = 0f
        while (t < maxTime && f.phase == FlightPhase.AIRBORNE) {
            f.update(dt, 0f, -0.08f)
            m.update(dt, f, null)
            t += dt
        }
    }

    @Test
    fun touchAndGoDoesNotFarmLandingPoints() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, AircraftType.SPORT)
        f.placeInAir(0f, w.airportHeight + f.gearHeight + 6f, 800f, 0f, 45f)
        landSoftly(f, m)
        assertEquals(FlightPhase.ROLLING, f.phase)
        m.update(dt, f, null)
        assertEquals("první přistání se počítá", 1, m.landingsScored)
        // hned znovu nadskočit a dosednout
        repeat(5) {
            var t = 0f
            while (t < 1.5f && f.phase != FlightPhase.CRASHED) {
                f.update(dt, 0f, if (f.phase == FlightPhase.ROLLING) 0.5f else -0.1f)
                m.update(dt, f, null)
                t += dt
            }
        }
        assertEquals("poskakování po dráze body nedává", 1, m.landingsScored)
    }

    @Test
    fun repeatedAerobaticsGiveLessAndLess() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.FIGHTER)
        val m = Missions(w, AircraftType.FIGHTER)
        f.placeInAir(0f, 2800f, -20000f, 0f, 450f)
        val points = ArrayList<Int>()
        var t = 0f
        while (t < 12f && points.size < 4) {
            f.update(dt, FlightModel.MAX_INPUT, 0f)
            m.update(dt, f, null)
            for (p in m.popups) if (p.text.contains("ýkrut")) points += p.points
            m.popups.clear()
            t += dt
        }
        assertTrue("aspoň čtyři výkruty (${points.size})", points.size >= 4)
        assertTrue("každý další dává méně: $points", points[1] < points[0] && points[2] < points[1])
        assertEquals("akrobacie ve výšce nedrží kombo", 1, m.multiplier)
    }

    @Test
    fun approachGatesWaitForAFarAwayAirliner() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.AIRLINER)
        val m = Missions(w, AircraftType.AIRLINER)
        // trasa končí daleko od letiště
        f.placeInAir(0f, 800f, -30000f, 0f, 150f)
        m.update(dt, f, null)
        repeat(Missions.ROUTE_RINGS) {
            val g = m.goals.first { it.kind == GoalKind.RING && !it.preview }
            f.placeInAir(g.x - g.nx * 60f, g.y, g.z - g.nz * 60f, atan2(g.nx, -g.nz), 150f)
            g.prevSide = Float.NaN
            repeat(60) { f.update(dt, 0f, 0f); m.update(dt, f, null) }
        }
        assertTrue(m.objective, m.objective.contains("koridor"))
        val gate = m.goals.first { it.kind == GoalKind.RING && !it.preview }
        // míří rovnou na první bránu, ale je ještě desítky km daleko
        f.placeInAir(0f, 900f, gate.z - 30000f, PI.toFloat(), 220f)
        var t = 0f
        while (t < 40f) {
            f.update(dt, 0f, 0f)
            m.update(dt, f, null)
            assertFalse("brána se nesmí počítat jako minutá", m.popups.any { it.text.startsWith("Vedle") })
            m.popups.clear()
            t += dt
        }
    }

    @Test
    fun approachCorridorStaysAboveTerrain() {
        for (map in MapType.entries) {
            val w = World(map)
            val f = FlightModel(w, AircraftType.AIRLINER)
            val m = Missions(w, AircraftType.AIRLINER)
            f.placeInAir(0f, 800f, -3000f, 0f, 150f)
            m.update(dt, f, null)
            repeat(Missions.ROUTE_RINGS) {
                val g = m.goals.first { it.kind == GoalKind.RING && !it.preview }
                f.placeInAir(g.x - g.nx * 60f, g.y, g.z - g.nz * 60f, atan2(g.nx, -g.nz), 150f)
                g.prevSide = Float.NaN
                repeat(60) { f.update(dt, 0f, 0f); m.update(dt, f, null) }
            }
            val gates = m.goals.filter { it.kind == GoalKind.RING }.sortedBy { it.z }
            assertEquals(3, gates.size)
            // body cesty: brány od nejbližší k prahu dráhy
            val pts = ArrayList<FloatArray>()
            pts += floatArrayOf(World.RUNWAY_HALF_LENGTH, w.airportHeight + 12f)
            for (g in gates) pts += floatArrayOf(g.z, g.y)
            for (i in 1 until pts.size) {
                assertTrue("$map výšky bran klesají k dráze", pts[i][1] >= pts[i - 1][1] - 0.01f)
                var z = pts[i - 1][0] + 150f
                while (z < pts[i][0]) {
                    val k = (z - pts[i - 1][0]) / (pts[i][0] - pts[i - 1][0])
                    val y = pts[i - 1][1] + (pts[i][1] - pts[i - 1][1]) * k
                    assertTrue("$map koridor nad terénem v z=$z", y > w.groundHeight(0f, z) + 5f)
                    z += 100f
                }
            }
        }
    }

    @Test
    fun airlinerTurnsAroundAfterLongLanding() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.AIRLINER)
        val m = Missions(w, AircraftType.AIRLINER)
        f.placeInAir(0f, 800f, -3000f, 0f, 150f)
        m.update(dt, f, null)
        repeat(Missions.ROUTE_RINGS + 3) {
            val g = m.goals.first { it.kind == GoalKind.RING && !it.preview }
            f.placeInAir(g.x - g.nx * 60f, g.y, g.z - g.nz * 60f, atan2(g.nx, -g.nz), 120f)
            g.prevSide = Float.NaN
            repeat(80) { f.update(dt, 0f, 0f); m.update(dt, f, null) }
        }
        assertTrue(m.objective, m.objective.contains("Přistaň"))
        // dlouhé přistání daleko za prahem
        f.placeInAir(0f, w.airportHeight + f.gearHeight + 4f, -500f, 0f, 78f)
        landSoftly(f, m)
        assertEquals(FlightPhase.ROLLING, f.phase)
        var t = 0f
        while (t < 90f && f.phase != FlightPhase.CRASHED && !(f.phase == FlightPhase.AIRBORNE && f.altitudeAgl > 50f)) {
            f.update(dt, 0f, if (f.readyForTakeoff) 0.6f else 0f)
            m.update(dt, f, null)
            t += dt
        }
        assertNotEquals("po zastavení se otočí a znovu vzlétne (${f.crashReason})", FlightPhase.CRASHED, f.phase)
        assertEquals(FlightPhase.AIRBORNE, f.phase)
    }

    @Test
    fun fastRocketHitsBalloonEvenAtLowFrameRate() {
        val w = World(MapType.COUNTRYSIDE)
        val life = Life(w)
        val combat = Combat(w, life)
        val f = FlightModel(w, AircraftType.FIGHTER)
        val m = Missions(w, AircraftType.FIGHTER)
        f.placeInAir(0f, 900f, -15000f, 0f, 300f)
        m.update(dt, f, combat)
        val air = m.goals.first { it.kind == GoalKind.AIR_TARGET }
        // raketa letí 1100 m/s, při 20 fps uletí za snímek 55 m – začne 30 m před balonem
        combat.rockets.add(Rocket(air.x, air.y, air.z + 30f, 0f, 0f, -1100f))
        val slow = 1f / 20f
        combat.update(slow, f, Weapon.NONE)
        m.update(slow, f, combat)
        assertTrue("balon sestřelen", air.dead)
        assertEquals(1, m.targets)
    }

    @Test
    fun restartDoesNotAwardPhantomLanding() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, AircraftType.SPORT)
        f.placeInAir(0f, w.airportHeight + f.gearHeight + 6f, 800f, 0f, 45f)
        landSoftly(f, m)
        m.update(dt, f, null)
        assertEquals(1, f.landings)
        f.reset()
        m.reset()
        repeat(30) { f.update(dt, 0f, 0f); m.update(dt, f, null) }
        assertEquals(0, m.score)
        assertFalse(m.popups.any { it.text.startsWith("Přistání") })
    }

    @Test
    fun verticalTouchdownsMustBeSlowAndUpright() {
        val w = World(MapType.COUNTRYSIDE)
        // vrtulník přiletí k zemi 35 m/s – to není přistání
        val h = FlightModel(w, AircraftType.HELICOPTER)
        h.placeInAir(3000f, w.groundHeight(3000f, 3000f) + h.gearHeight + 1.5f, 3000f, 0f, 35f)
        repeat(60 * 3) { if (h.phase == FlightPhase.AIRBORNE) h.update(dt, 0f, -1f) }
        assertEquals(FlightPhase.CRASHED, h.phase)
        // pomalé dosednutí je v pořádku
        val h2 = FlightModel(w, AircraftType.HELICOPTER)
        h2.placeInAir(3000f, w.groundHeight(3000f, 3000f) + h2.gearHeight + 3f, 3000f, 0f, 0f)
        repeat(60 * 5) { if (h2.phase == FlightPhase.AIRBORNE) h2.update(dt, 0f, -0.3f) }
        assertEquals(FlightPhase.ROLLING, h2.phase)
        // dron uprostřed salta u země se rozbije
        val d = FlightModel(w, AircraftType.DRONE)
        d.placeInAir(3000f, w.groundHeight(3000f, 3000f) + 0.6f, 3000f, 0f, 24f)
        d.startFlip()
        repeat(60) { if (d.phase == FlightPhase.AIRBORNE) d.update(dt, 0f, -1f) }
        assertEquals(FlightPhase.CRASHED, d.phase)
    }

    @Test
    fun slidingIntoBuildingCrashesInsteadOfJumpingOnRoof() {
        val w = World(MapType.CITY)
        val ccx = World.chunkOf(World.CITY_X)
        val ccz = World.chunkOf(World.CITY_Z)
        for (dz in -1..1) for (dx in -1..1) w.content(ccx + dx, ccz + dz)
        val b = w.content(ccx, ccz).buildings.first { it.maxX - it.minX > 25f && it.maxY - it.minY > 50f }
        val f = FlightModel(w, AircraftType.DRONE)
        // těsně před zdí, letí k ní a dosedne
        val x = (b.minX + b.maxX) / 2f
        val z = b.maxZ + 12f
        f.placeInAir(x, w.groundHeight(x, z) + 0.4f, z, 0f, 24f)
        var t = 0f
        while (t < 4f && f.phase != FlightPhase.CRASHED) {
            f.update(dt, 0f, if (f.phase == FlightPhase.AIRBORNE) -1f else 0f)
            t += dt
        }
        assertTrue("nesmí se ocitnout na střeše (y=${f.y}, střecha ${b.top})", f.y < b.top - 10f)
    }

    @Test
    fun spawnsAheadOfTravelDirectionDuringLoop() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.FIGHTER)
        val m = Missions(w, AircraftType.FIGHTER)
        f.placeInAir(0f, 2500f, -20000f, 0f, 450f)
        var t = 0f
        while (t < 18f && cos(f.pitch) > -.6f) {
            f.update(dt, 0f, FlightModel.MAX_INPUT)
            t += dt
        }
        assertTrue("je za svislicí", cos(f.pitch) < 0f)
        val vx = sin(f.heading) * cos(f.pitch)
        val vz = -cos(f.heading) * cos(f.pitch)
        repeat(10) {
            val g = m.spawnRing(f.x, f.y, f.z, f.travelHeading, f.speed)!!
            assertTrue("kruh před letadlem", (g.x - f.x) * vx + (g.z - f.z) * vz > 0f)
        }
        val gt = m.spawnGroundTarget(f, TargetStyle.RADAR)!!
        assertTrue("cíl před letadlem", (gt.x - f.x) * vx + (gt.z - f.z) * vz > 0f)
    }

    @Test
    fun airshipCannotFarmNearMissesOverForest() {
        val w = World(MapType.COUNTRYSIDE)
        // les: najít místo s hustými stromy
        var best: Tree? = null
        loop@ for (cz in -8..8) for (cx in -8..8) {
            val c = w.content(cx, cz)
            val trees = c.trees.filter { it.kind.collides && it.kind != PropKind.ROCK }
            if (trees.size > 120) { best = trees[trees.size / 2]; break@loop }
        }
        val tree = best!!
        val f = FlightModel(w, AircraftType.AIRSHIP)
        val m = Missions(w, AircraftType.AIRSHIP)
        f.placeInAir(tree.x, tree.y + tree.height + 24f, tree.z, 0.7f, 26f)
        var t = 0f
        while (t < 60f && f.phase == FlightPhase.AIRBORNE) {
            f.update(dt, 0f, 0f)
            m.update(dt, f, null)
            t += dt
        }
        val nearPoints = m.popups.filter { it.text.startsWith("Těsně") }.sumOf { it.points }
        assertTrue("těsné průlety nad lesem nesmí být hlavní zdroj bodů ($nearPoints)", nearPoints < 1500)
    }

    @Test
    fun gearsNeverInsideBuildings() {
        val w = World(MapType.CITY)
        for (dz in -8..8) for (dx in -8..8) w.content(World.chunkOf(World.CITY_X) + dx, World.chunkOf(World.CITY_Z) + dz)
        val f = FlightModel(w, AircraftType.AIRSHIP)
        val m = Missions(w, AircraftType.AIRSHIP)
        repeat(40) { i ->
            val a = i * 0.7f
            f.placeInAir(World.CITY_X + cos(a) * 900f, 200f, World.CITY_Z + sin(a) * 900f, a, 30f)
            m.spawnGearChain(f)
            for (g in m.goals.filter { it.kind == GoalKind.GEAR }) {
                assertNull("kolo $i/${g.order} v budově", w.hitObstacle(g.x, g.y, g.z, 10f))
            }
        }
    }

    @Test
    fun rooftopRescueIsReachableFromHospital() {
        val w = World(MapType.CITY)
        val f = FlightModel(w, AircraftType.HELICOPTER)
        val m = Missions(w, AircraftType.HELICOPTER)
        // okolí do ~4,5 km, jako má hra načtené kolem nemocnice
        val c0x = World.chunkOf(Missions.HOSPITAL_X)
        val c0z = World.chunkOf(Missions.HOSPITAL_Z)
        for (dz in -7..7) for (dx in -7..7) w.content(c0x + dx, c0z + dz)
        var roofs = 0
        repeat(20) {
            f.placeInAir(Missions.HOSPITAL_X, w.airportHeight + 30f, Missions.HOSPITAL_Z, 0f, 0f)
            m.goals.clear()
            m.spawnPickup(f)
            val p = m.goals.first { it.kind == GoalKind.PICKUP }
            if (p.style == 1) {
                roofs++
                val roof = w.roofTop(p.x, p.z)!!
                assertEquals("vrtulník dosedne přesně k zraněnému", p.y, roof, 0.6f)
            }
        }
        assertTrue("aspoň některé záchrany jsou ze střech ($roofs)", roofs > 0)
    }

    @Test
    fun queriesDoNotGenerateWhenDisabled() {
        val w = World(MapType.CITY)
        w.generateForQueries = false
        assertEquals(ObstacleKind.BUILDING, w.hitObstacleCached(World.CITY_X, 40f, World.CITY_Z, 5f, ObstacleKind.BUILDING))
        assertFalse("nic se nevygenerovalo", w.hasContent(World.chunkOf(World.CITY_X), World.chunkOf(World.CITY_Z)))
        assertNull(w.hitObstacleCached(World.CITY_X, 40f, World.CITY_Z, 5f, null))
        // výbuch v nespočítaném okolí nic negeneruje
        w.damage(World.CITY_X, 40f, World.CITY_Z, 50f)
        assertFalse(w.hasContent(World.chunkOf(World.CITY_X), World.chunkOf(World.CITY_Z)))
    }

    @Test
    fun feedbackKindsOnPopups() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, AircraftType.SPORT)
        f.placeInAir(0f, w.airportHeight + f.gearHeight + 6f, 800f, 0f, 45f)
        landSoftly(f, m)
        m.update(dt, f, null)
        val p = m.popups.first { it.text.startsWith("Přistání") }
        assertEquals(Fx.BIG, p.fx)
        assertTrue(abs(p.points) > 0)
    }
}
