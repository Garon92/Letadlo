package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AircraftPartsTest {

    private fun MeshData.bottom() = (0 until vertexCount).minOf { vertices[it * MeshBuilder.STRIDE + 1] }

    @Test
    fun landingGearMeetsRunwayAndRetractableWheelsAreSeparate() {
        val retractable = setOf(AircraftType.FIGHTER, AircraftType.AIRLINER, AircraftType.BOMBER)
        for (type in AircraftType.entries) {
            val body = AircraftMeshes.body(type)
            val gear = AircraftMeshes.gear(type)
            assertEquals(type.name, type in retractable, gear != null)
            assertEquals(type.name, -type.gearHeight, (gear ?: body).bottom(), .006f)
            if (gear != null) assertTrue(type.name, body.bottom() > gear.bottom())
        }
    }

    @Test
    fun mirroredAndUprightWingsFaceOutwardsIncludingEndCaps() {
        val paint = floatArrayOf(1f, 1f, 1f)
        for (side in floatArrayOf(-1f, 1f)) for (vertical in listOf(false, true)) {
            val x = if (vertical) 0f else 2f
            val y = if (vertical) 2f else 0f
            val mesh = MeshBuilder().apply {
                wing(side, Rib(0f, 0f, -1f, 1f, .12f, paint), Rib(x, y, -1f, 1f, .12f, paint))
            }.build()
            // U přímého křídla je střed uvnitř všech poloprostorů vymezených stěnami.
            val v = mesh.vertices
            for (i in 0 until mesh.vertexCount) {
                val j = i * MeshBuilder.STRIDE
                val dot = (v[j] - side * x * .5f) * v[j + 3] +
                    (v[j + 1] - y * .5f) * v[j + 4] + v[j + 2] * v[j + 5]
                assertTrue("side=$side vertical=$vertical vertex=$i", dot > 0f)
            }
        }
    }

    @Test
    fun allExteriorPartsHaveValidNormalsAndFitTheMobileMeshBudget() {
        for (type in AircraftType.entries) {
            val parts = listOfNotNull(AircraftMeshes.body(type), AircraftMeshes.gear(type)) +
                AircraftMeshes.rotors(type).map { it.mesh }
            assertTrue(type.name, parts.sumOf { it.indexCount / 3 } < 4000)
            for (part in parts) {
                val v = part.vertices
                assertTrue(type.name, part.indices.all { it in 0 until part.vertexCount })
                for (i in 0 until part.vertexCount) {
                    val n = i * MeshBuilder.STRIDE + 3
                    val lengthSquared = v[n] * v[n] + v[n + 1] * v[n + 1] + v[n + 2] * v[n + 2]
                    assertTrue(type.name, abs(lengthSquared - 1f) < .001f)
                }
            }
        }
    }
}
