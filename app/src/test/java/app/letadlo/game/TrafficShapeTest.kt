package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class TrafficShapeTest {
    @Test fun everyTrafficAndParkedTypeHasASmallerMeshWithTheSameGroundContact() {
        val parked = World(MapType.COUNTRYSIDE).parkedAircraft
        for (type in (AirTraffic.TYPES.toSet() + parked.map { it.type })) {
            val shape = requireNotNull(TrafficShape.build(type))
            val m = shape.mesh
            val detailed = AircraftMeshes.body(type)
            val indexCount = m.indexCount + (shape.rotor?.indexCount ?: 0)
            val old = detailed.indexCount + AircraftMeshes.rotors(type).sumOf { it.mesh.indexCount } +
                (AircraftMeshes.gear(type)?.indexCount ?: 0)
            assertTrue(type.name, indexCount < old * .4f)
            assertTrue(type.name, shape.flyingCount in 3..m.indexCount)
            assertEquals(0, shape.flyingCount % 3)
            assertEquals(-type.gearHeight, (0 until m.vertexCount).minOf { m.vertices[it * 10 + 1] }, .01f)
            for (part in listOfNotNull(m, shape.rotor)) {
                assertTrue(part.vertices.all { it.isFinite() })
                assertTrue((0 until part.indexCount).all { part.indices[it] in 0 until part.vertexCount })
            }
            for (axis in listOf(0, 2)) {
                fun extent(mesh: MeshData, sign: Int) = (0 until mesh.vertexCount).maxOf {
                    mesh.vertices[it * 10 + axis] * sign
                }
                for (sign in listOf(-1, 1)) assertEquals(type.name,
                    extent(detailed, sign), extent(m, sign), if (type == AircraftType.BOMBER) .75f else .24f)
            }
        }
    }

    @Test fun jetsUseOneBufferAndLeaveWheelsBehindInFlight() {
        for (type in listOf(AircraftType.AIRLINER, AircraftType.FIGHTER)) {
            val s = requireNotNull(TrafficShape.build(type))
            val m = s.mesh
            assertTrue(m.indexCount > s.flyingCount)
            val lowest = (0 until s.flyingCount).minOf { m.vertices[m.indices[it] * 10 + 1] }
            assertTrue(lowest > -type.gearHeight + .1f)
        }
    }

    @Test fun avoidPoppingAtTheThresholdAndBringBackDetailsWhenZooming() {
        val detail = TrafficDetail(AircraftType.FIGHTER)
        fun far(depth: Float, zoom: Float = 1f) = detail.distant(depth, 720f * zoom)
        assertFalse(far(150f))
        assertFalse(far(250f))
        assertTrue(far(290f))
        assertTrue(far(250f))
        assertFalse(far(250f, 3f))
        assertFalse(far(250f))
        assertFalse(far(0f))
    }
}
