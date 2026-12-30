package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class LifeTest {

    private val dt = 1f / 30f

    @Test
    fun cityHasCarsAndPeopleOnStreets() {
        val w = World(MapType.CITY)
        val life = Life(w)
        repeat(300) { life.update(dt, World.CITY_X, World.CITY_Z) }
        assertTrue("auta (${life.activeCars})", life.activeCars > 40)
        assertTrue("lidé (${life.activePeople})", life.activePeople > 60)
        for (a in life.cars) if (a.active) {
            assertTrue("auto ve městě", w.distToCity(a.x, a.z) < World.CITY_ROAD_RADIUS)
            // auto jede v jízdním pruhu (uprostřed silnice, ne v blocích domů)
            val lane = if (a.alongX) a.z - World.CITY_Z else a.x - World.CITY_X
            val l = ((lane % World.BLOCK) + World.BLOCK) % World.BLOCK
            assertTrue("pruh $l", l < World.ROAD)
            assertEquals(null, w.hitObstacle(a.x, a.y + 1f, a.z, 0.5f).takeIf { it == ObstacleKind.BUILDING })
        }
    }

    @Test
    fun trafficCrossesEveryBridgeInBothLanesAndPeopleStayOnLand() {
        val w = World(MapType.CITY)
        for (bridge in RiverBridge.all) {
            val life = Life(w)
            var east = false
            var west = false
            repeat(350) { step ->
                life.update(0.1f, bridge.x, bridge.z)
                for (a in life.cars) if (a.active) {
                    if (abs(a.x - bridge.x) <= RiverBridge.HALF_LENGTH && abs(a.z - bridge.z) <= RiverBridge.HALF_WIDTH) {
                        assertEquals(RiverBridge.TOP, a.y, 0.001f)
                        assertEquals(bridge.z + a.dirX * World.ROAD / 4f, a.z, 0.001f)
                        assertEquals(0f, a.dirZ, 0f)
                        if (abs(a.x - bridge.x) < 0.7f) {
                            if (a.dirX > 0) east = true else west = true
                        }
                    }
                    if (step % 20 == 0 && w.isWater(a.x, a.z)) {
                        assertTrue(RiverBridge.all.any { abs(a.x - it.x) <= RiverBridge.HALF_LENGTH &&
                            abs(a.z - it.z) <= RiverBridge.HALF_WIDTH && a.y == RiverBridge.TOP })
                    }
                }
                if (step % 20 == 0) for (a in life.people) if (a.active) assertTrue(!w.isWater(a.x, a.z))
            }
            assertTrue("provoz přes most ${bridge.z}", east && west)
        }
    }

    @Test
    fun carTurnsSmoothlyAtARiverBankWithoutABridge() {
        val w = World(MapType.CITY)
        val life = Life(w)
        val z = RiverBridge.all.first().z + World.BLOCK + World.ROAD / 4f
        val x = World.riverX(z) - 225f
        val a = life.cars.first().apply {
            active = true
            this.x = x
            this.z = z
            y = World.CITY_HEIGHT
            dirX = 1f
            dirZ = 0f
            yaw = Rot.yawFor(dirX, dirZ)
            speed = 13f
        }
        repeat(210) {
            val sx = a.x
            val sz = a.z
            val heading = a.yaw
            life.update(dt, x, z)
            assertTrue(abs(a.x - sx) <= 0.45f && abs(a.z - sz) <= 0.45f)
            assertTrue(abs(FlightModel.wrapPi(a.yaw - heading)) < 0.05f)
            assertTrue(!w.isWater(a.x, a.z))
        }
        assertEquals(-1f, a.dirX, 0f)
        assertEquals(z - World.ROAD / 2f, a.z, 0.001f)
    }

    @Test
    fun explosionThrowsNearbyCarsAndPeople() {
        val w = World(MapType.CITY)
        val life = Life(w)
        repeat(300) { life.update(dt, World.CITY_X, World.CITY_Z) }
        val target = life.cars.first { it.active }
        val before = floatArrayOf(target.x, target.z)
        val hit = life.explode(target.x, target.y + 2f, target.z, 80f)
        assertTrue("zasaženo ($hit)", hit >= 1)
        assertEquals(Agent.FLYING, target.state)
        var maxY = target.y
        repeat(300) {
            life.update(dt, World.CITY_X, World.CITY_Z)
            maxY = maxOf(maxY, target.y)
        }
        assertTrue("vyletělo do vzduchu ($maxY)", maxY > World.CITY_HEIGHT + 3f)
        assertEquals("po dopadu leží", Agent.LYING, target.state)
        val dx = target.x - before[0]
        val dz = target.z - before[1]
        assertTrue("odletělo", sqrt(dx * dx + dz * dz) > 3f)
        assertTrue("leží na zemi", abs(target.y - w.groundHeight(target.x, target.z)) < 0.5f)
    }

    @Test
    fun birdsAndBoatsAppear() {
        val w = World(MapType.COUNTRYSIDE)
        val life = Life(w)
        repeat(600) { life.update(dt, 0f, -6000f) }
        assertTrue("ptáci (${life.flocks.size})", life.flocks.isNotEmpty())
        val pose = FloatArray(5)
        for (f in life.flocks) for (i in 0 until f.count) {
            life.birdPose(f, i, pose)
            assertTrue("pták nad zemí", pose[1] > w.groundHeight(pose[0], pose[2]))
        }
        val city = World(MapType.CITY)
        val cl = Life(city)
        val rz = -9000f
        repeat(600) { cl.update(dt, World.riverX(rz), rz) }
        assertTrue("lodě na řece (${cl.boats.size})", cl.boats.isNotEmpty())
        for (b in cl.boats) assertTrue(city.groundHeight(b.x, b.z) < 0f)
    }

    @Test
    fun boatSteersAlongTheShoreWithoutJumpingOrBeaching() {
        val w = World(MapType.COUNTRYSIDE)
        val life = Life(w)
        val b = Boat(-2200f, 6300f, FlightModel.rad(90f), 6f, false)
        life.boats.add(b)
        val initial = b.heading
        repeat(60 * 30) {
            val heading = b.heading
            life.update(dt, -2200f, 6300f)
            assertTrue(abs(b.heading - heading) <= dt * 0.65f)
            assertTrue(w.isWater(b.x, b.z))
            assertTrue(w.isWater(b.x + sin(b.heading) * 3.35f, b.z - cos(b.heading) * 3.35f))
        }
        assertTrue("loď doplula ke břehu a otočila se", abs(b.heading - initial) > 1f)
    }

    @Test
    fun lowPassPartsTheFlockAtItsActualPositionThenBirdsRegroup() {
        val w = World(MapType.COUNTRYSIDE)
        val life = Life(w)
        val f = FlightModel(w)
        // Střed kružnice je 140 m od trasy, ptáci jsou přímo před letadlem.
        val flock = Flock(-2340f, 6800f, 18f, 140f, 0.12f, 2, 1.5f, true,
            floatArrayOf(0f, 0f, -3f, 0f, 0f, 3f), floatArrayOf(0f, 0f))
        life.flocks.add(flock)
        f.placeInAir(-2200f, 500f, 6880f, 0f, 80f)
        life.update(dt, f.x, f.z, f)
        assertEquals(0f, flock.scatter, 0f)
        f.placeInAir(f.x, 10f, f.z, 0f, 80f)
        life.update(dt, f.x, f.z, f)
        assertTrue(flock.scatter > 0f)
        val a = FloatArray(5)
        val b = FloatArray(5)
        fun spread(): Float {
            life.birdPose(flock, 0, a)
            life.birdPose(flock, 1, b)
            return b[0] - a[0]
        }
        assertEquals(6f, spread(), 0.02f)
        repeat(30) { life.update(dt, f.x, f.z) }
        assertTrue(spread() > 18f)
        assertTrue(a[1] > 20f && b[1] > 20f)
        repeat(300) { life.update(dt, f.x, f.z) }
        assertEquals(0f, flock.scatter, 0f)
        assertTrue(abs(spread()) <= 6.01f)
    }

    @Test
    fun lakeOpensWithBothBoatTypesAndGullsOnEachRestart() {
        val w = World(MapType.COUNTRYSIDE)
        val life = Life(w)
        for (type in listOf(AircraftType.SPORT, AircraftType.DRONE)) {
            life.reset()
            val f = FlightModel(w, type)
            f.startFreeFlight()
            repeat(12) {
                f.update(dt, 0f, 0f)
                life.update(dt, f.x, f.z, f)
            }
            assertTrue(life.flocks.any { it.gull })
            assertTrue(life.boats.any { it.sail && it.x > f.x && it.z < f.z })
            assertTrue(life.boats.any { !it.sail && it.x < f.x && it.z < f.z })
        }
    }

    @Test
    fun countrysideHasTurbinesHerdsAndRocksInMountains() {
        val c = World(MapType.COUNTRYSIDE)
        var turbines = 0
        var animals = 0
        for (dz in -12..12) for (dx in -12..12) {
            val ch = c.content(dx, dz)
            turbines += ch.turbines.size
            animals += ch.trees.count { it.kind == PropKind.COW || it.kind == PropKind.SHEEP }
        }
        assertTrue("elektrárny ($turbines)", turbines > 5)
        assertTrue("zvířata ($animals)", animals > 30)
        val tb = (-12..12).flatMap { dz -> (-12..12).flatMap { dx -> c.content(dx, dz).turbines } }.first()
        assertEquals(ObstacleKind.TURBINE, c.hitObstacle(tb.x, tb.y + 30f, tb.z, 2f))

        val m = World(MapType.MOUNTAINS)
        var rocks = 0
        for (dz in -6..6) for (dx in -6..6) rocks += m.content(dx, dz).trees.count { it.kind == PropKind.ROCK }
        assertTrue("balvany ($rocks)", rocks > 20)
    }

    @Test
    fun parkedAircraftAreObstacles() {
        val w = World(MapType.COUNTRYSIDE)
        for (p in w.parkedAircraft) {
            assertEquals(ObstacleKind.BUILDING, w.hitObstacle(p.x, w.airportHeight + 2f, p.z, 1f))
        }
    }

    @Test
    fun batchTransformsTemplates() {
        val b = DynamicBatch(16)
        val car = LifeMeshes.car(0)
        b.add(car, 100f, 5f, -50f, 1.2f)
        b.add(car, 0f, 0f, 0f, 0f)
        b.addBird(0f, 50f, 0f, 0.3f, 1f, 2f, 0.2f, 0.2f, 0.2f)
        assertEquals(car.vertexCount * 2 + 9, b.vertexCount)
        for (i in 0 until b.indexCount) assertTrue(b.indices[i] in 0 until b.vertexCount)
        // první auto je posunuté kolem (100, 5, -50)
        var sx = 0f
        for (i in 0 until car.vertexCount) sx += b.vertices[i * MeshBuilder.STRIDE]
        assertEquals(100f, sx / car.vertexCount, 3f)
    }
}
