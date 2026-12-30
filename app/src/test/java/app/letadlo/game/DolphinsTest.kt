package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DolphinsTest {
    private val world = World(MapType.ISLANDS)
    private val axis = Islands.LANE_X
    private val light = Islands.LIGHT_Z

    @Test fun freeFlightPassesSeveralLeapsBesideTheNose() {
        val dolphins = Dolphins()
        for (type in listOf(AircraftType.SPORT, AircraftType.DRONE, AircraftType.HELICOPTER)) {
            val f = FlightModel(world, type)
            f.startFreeFlight()
            dolphins.reset()
            val seen = BooleanArray(dolphins.pod.size)
            val dt = 1f / 60f
            repeat(7 * 60) {
                repeat(3) { f.update(dt / 3f, 0f, 0f) }
                dolphins.update(dt, f)
                for ((i, d) in dolphins.pod.withIndex()) {
                    if (d.y <= -2f) continue
                    assertTrue(world.groundHeight(d.x, d.z) < -3f)
                    val dx = abs(d.x - f.x)
                    val ahead = f.z - d.z
                    if (f.airTime > 2f && d.y > 1.4f && ahead in 18f..180f &&
                        dx > 5f && dx < 0.75f * ahead) seen[i] = true
                }
            }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertTrue("$type má delfíny v dosahu před přídí", seen.count { it } >= 3)
        }
    }

    @Test fun ballisticArcAndStationarySplashAtWaterContact() {
        val dolphins = Dolphins()
        val f = FlightModel(world, AircraftType.SPORT)
        f.startFreeFlight()
        val d = dolphins.pod.first()
        dolphins.update(d.first - 0.1f, f)
        val x0 = d.x
        val y0 = d.y
        dolphins.update(0.1f, f)
        val x1 = d.x
        val y1 = d.y
        dolphins.update(0.1f, f)
        assertEquals(x1 - x0, d.x - x1, 0.001f)
        assertEquals(-9.81f * 0.1f * 0.1f, d.y - 2f * y1 + y0, 0.001f)
        assertTrue(y1 > 2f)
        val batch = DynamicBatch()
        dolphins.append(batch)
        assertTrue(batch.vertexCount > 0)
        val out = SoftBatch()
        dolphins.update(0.73f, f)
        out.begin(axis, 7f, d.z + 24f)
        d.splash(out, 2)
        assertTrue(out.count > 1)
        assertEquals(SoftBatch.FOAM, out.vertices[5].toInt())
        val splashX = out.vertices[0]
        dolphins.update(0.2f, f)
        out.begin(axis, 7f, d.z + 24f)
        d.splash(out, 2)
        assertTrue(out.count > 1)
        // Pěna se rozšiřuje, neutíká za delfínem.
        assertTrue(abs(out.vertices[0] - splashX) < 0.5f)
    }

    @Test fun choosesTheClearSideOrStaysSubmergedWhenBothAreOccupied() {
        val dolphins = Dolphins()
        val f = FlightModel(world, AircraftType.HELICOPTER)
        val d = dolphins.pod.first()
        for (side in -1..1) {
            dolphins.reset()
            f.placeInAir(axis + side * 11f, 3f, d.z, 0f, 0f)
            val apex = (60 * d.first).toInt()
            repeat(apex + 30) {
                dolphins.update(1f / 60f, f)
                if (side == 0) assertTrue(d.y < -2f)
                if (it == apex && side != 0) {
                    assertTrue(d.y > 2f)
                    assertTrue((d.x - axis) * side < -8f)
                }
            }
        }
    }

    @Test fun afterLongAbsenceThePodReturnsAndRestartRewindsIt() {
        val dolphins = Dolphins()
        val f = FlightModel(world, AircraftType.SPORT)
        f.startFreeFlight()
        val d = dolphins.pod.first()
        dolphins.update(d.first, f)
        val start = d.x
        f.placeInAir(0f, 10f, 0f, 0f, 60f)
        dolphins.update(227f, f)
        val batch = DynamicBatch()
        dolphins.append(batch)
        assertEquals(0, batch.vertexCount)
        f.startFreeFlight()
        var leaps = 0
        repeat(300) {
            dolphins.update(0.05f, f)
            for (p in dolphins.pod) if (p.y > 0f) {
                if (p.y > 2f) leaps++
                assertTrue(abs(p.x - axis) < 22f)
                assertTrue(world.isWater(p.x, p.z))
            }
        }
        assertTrue(leaps > 0)
        dolphins.reset()
        dolphins.append(batch)
        assertEquals(0, batch.vertexCount)
        dolphins.update(d.first, f)
        assertEquals(start, d.x, 0.001f)
    }
}
