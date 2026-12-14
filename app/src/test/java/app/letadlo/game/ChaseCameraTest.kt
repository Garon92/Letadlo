package app.letadlo.game

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class ChaseCameraTest {
    @Test
    fun orbitIsBoundedAndRecentersWithDifferentFrameRates() {
        for (rate in listOf(20, 60, 120)) {
            val camera = ChaseCamera(AircraftType.SPORT)
            camera.drag(1f, 2f)
            repeat(rate) { camera.update(1f / rate, 0f, 0f) }
            assertEquals(PI.toFloat(), camera.azimuth, 0.001f)
            assertEquals(1.1f, camera.elevation, 0.001f)
            assertEquals(1f, camera.focus, 0.001f)
            camera.update(0.01f, 0f, 1f)
            assertEquals(0f, camera.azimuth, 0f)
            camera.release()
            repeat(rate * 2) { camera.update(1f / rate, 0f, 0f) }
            assertEquals(0f, camera.azimuth, 0.001f)
            assertEquals(0f, camera.elevation, 0.001f)
            assertEquals(0f, camera.focus, 0.001f)
        }
    }

    @Test
    fun freeCameraKeepsItsAngleAndLimitsZoom() {
        val start = Orbit()
        val left = start.drag(-0.25f, 0f)
        assertEquals(start.yaw, left.drag(0.25f, 0f).yaw, 0.0001f)
        assertEquals(start.yaw, start.drag(1f, 0f).yaw, 0.0001f)
        assertEquals(1.35f, left.drag(0f, 1f).pitch, 0.001f)
        assertEquals(-1.35f, left.drag(0f, -1f).pitch, 0.001f)
        assertEquals(0.7f, start.zoom(5f).distance, 0.001f)
        assertEquals(2.4f, start.zoom(0.01f).distance, 0.001f)
        assertEquals(left, left.zoom(0f))
    }

    @Test
    fun startViewSettlesBeforeTakeoff() {
        for (type in AircraftType.entries) {
            val camera = ChaseCamera(type)
            val f = FlightModel(World(MapType.MOUNTAINS), type)
            var last = camera.intro(f)
            assertEquals(1f, last, 0.001f)
            for (i in 0..1500) {
                f.update(1f / 60f, 0f, 0f)
                val k = camera.intro(f)
                assertTrue(type.name, k in 0f..last)
                last = k
                if (f.readyForTakeoff) break
            }
            assertEquals(type.name, 0f, last, 0.001f)
            f.placeInAir(0f, 1000f, 0f, 0f, type.cruise)
            assertEquals(0f, camera.intro(f), 0.001f)
        }
    }

    @Test
    fun fuselageFitsLandscapeScreenThroughoutRollout() {
        for (type in AircraftType.entries) {
            val camera = ChaseCamera(type)
            val v = AircraftMeshes.body(type).vertices
            val fov = tan(Math.toRadians(if (type.drone) 29.0 else 24.5)).toFloat()
            val aspect = 16f / 9f
            val back = camera.distance * (1.85f / aspect)
            for (step in 0..10) {
                val intro = step / 10f
                camera.update(0f, intro, 0f)
                val angle = camera.azimuth
                val lift = camera.lift + intro * 0.05f
                val tilt = atan2(lift - camera.aim, 1.43f)
                var extent = 0f
                for (i in v.indices step MeshBuilder.STRIDE) {
                    val x = v[i] * cos(angle) - v[i + 2] * sin(angle)
                    val y = v[i + 1] - back * lift
                    val z = v[i] * sin(angle) + v[i + 2] * cos(angle) - back
                    val d = (-z * cos(tilt) - y * sin(tilt)) * fov
                    val vertical = y * cos(tilt) - z * sin(tilt)
                    extent = maxOf(extent, abs(x / aspect / d), abs(vertical / d))
                }
                assertTrue("$type intro=$intro extent=$extent", extent < 0.97f)
            }
        }
    }
}
