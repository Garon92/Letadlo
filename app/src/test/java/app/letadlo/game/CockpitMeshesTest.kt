package app.letadlo.game

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CockpitMeshesTest {
    private val world = World(MapType.MOUNTAINS)

    @Test
    fun onlyDroneHasNoCockpit() {
        for (type in AircraftType.entries) {
            val cabin = CockpitMeshes(type)
            val moving = cabin.instruments(FlightModel(world, type), 0f, 0f)
            assertTrue(type.name, cabin.panel().isEmpty == type.drone)
            assertTrue(type.name, (moving.indexCount == 0) == type.drone)
        }
    }

    @Test
    fun instrumentsStayBelowHorizonThroughAcrobatics() {
        for (type in AircraftType.entries.filterNot { it.drone }) {
            val eye = AircraftMeshes.eye(type)
            val cabin = CockpitMeshes(type)
            val flight = FlightModel(world, type)
            flight.placeInAir(0f, type.ceiling, 0f, 0f, type.maxSpeed)
            for (bank in listOf(-2.2f, 0f, 0.79f, 3.14f)) {
                for (pitch in listOf(-1.57f, 0f, 0.2f, 1.57f)) {
                    val b = cabin.instruments(flight, bank, pitch)
                    for (i in 0 until b.indexCount) assertTrue(b.indices[i] in 0 until b.vertexCount)
                    for (i in 0 until b.vertexCount) {
                        val j = i * MeshBuilder.STRIDE
                        val d = eye[2] - b.vertices[j + 2]
                        assertTrue(type.name, d > 0.05f)
                        assertTrue(type.name, abs(b.vertices[j] - eye[0]) / d < 0.5f)
                        assertTrue(type.name, (b.vertices[j + 1] - eye[1]) / d < -0.26f)
                    }
                }
            }
        }
    }

    @Test
    fun speedAltitudeAndBankRespondSeparatelyWithoutStaleFrames() {
        for (type in AircraftType.entries.filterNot { it.drone }) {
            val cabin = CockpitMeshes(type)
            val flight = FlightModel(world, type)
            val batch = cabin.instruments(flight, 0f, 0f)
            fun frame(speed: Float, altitude: Float, bank: Float = 0f): FloatArray {
                flight.placeInAir(0f, altitude, 0f, 0f, speed)
                assertSame(batch, cabin.instruments(flight, bank, 0f))
                return batch.vertices.copyOf(batch.vertexCount * MeshBuilder.STRIDE)
            }
            val level = frame(20f, 1300f)
            assertFalse(type.name, level.contentEquals(frame(25f, 1300f)))
            assertFalse(type.name, level.contentEquals(frame(20f, 1299f)))
            assertFalse(type.name, level.contentEquals(frame(20f, 1300f, 0.1f)))
            assertArrayEquals(type.name, level, frame(20f, 1300f), 0f)
        }
    }
}
