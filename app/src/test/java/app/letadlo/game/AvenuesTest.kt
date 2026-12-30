package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.floor

class AvenuesTest {
    @Test
    fun furnitureLeavesCrossingsRoadsAndRiverClear() {
        val batch = DynamicBatch()
        fun offset(v: Float) = v - floor(v / World.BLOCK) * World.BLOCK
        for (x in listOf(911f, 1040f, 1211f, 2180f, 2311f, -300f)) {
            batch.clear()
            Avenues.append(batch, x, 47f, World.CITY_Z + 200f, 1f) { _, _, _ -> true }
            if (x == 911f) assertTrue(batch.vertexCount > 0)
            for (i in 0 until batch.vertexCount) {
                val at = i * MeshBuilder.STRIDE
                val px = batch.vertices[at]
                val pz = batch.vertices[at + 2]
                assertTrue(abs(px - World.riverX(pz)) > 180f)
                assertTrue(offset(px - World.CITY_X) > World.ROAD)
                assertTrue(offset(pz - World.CITY_Z) > World.ROAD)
            }
        }
    }

    @Test
    fun fewerDetailsAtLowerQualityAndNoneAboveCityOrOutsideView() {
        val batch = DynamicBatch()
        fun count(y: Float, range: Float, visible: Boolean = true): Int {
            batch.clear()
            Avenues.append(batch, 911f, y, -5300f, range) { _, _, _ -> visible }
            return batch.indexCount
        }
        assertEquals(0, count(250f, 1f))
        assertEquals(0, count(50f, 1f, visible = false))
        val low = count(50f, 0.6f)
        assertTrue(low > 0)
        assertTrue(low < count(50f, 1f))
    }
}
