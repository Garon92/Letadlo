package app.letadlo.game

import kotlin.math.abs
import kotlin.math.floor
import org.junit.Assert.assertTrue
import org.junit.Test

class CitySkylineTest {
    @Test
    fun distantRoofsMatchDetailedCity() {
        val mesh = CitySkyline.build()
        val city = World(MapType.CITY)
        assertTrue(mesh.vertexCount in 1..12000)
        assertTrue(mesh.indices.all { it in 0 until mesh.vertexCount })
        val v = mesh.vertices
        var roofs = 0
        for (k in v.indices step MeshBuilder.STRIDE) {
            if (v[k + 4] < 0.99f) continue
            val x = v[k]
            val y = v[k + 1]
            val z = v[k + 2]
            // Blok v detailním městě patří chunku, ve kterém leží jeho počátek.
            val bx = floor((x - World.CITY_X) / World.BLOCK)
            val bz = floor((z - World.CITY_Z) / World.BLOCK)
            val cx = World.chunkOf(World.CITY_X + bx * World.BLOCK)
            val cz = World.chunkOf(World.CITY_Z + bz * World.BLOCK)
            val matches = city.content(cx, cz).buildings.any {
                (x == it.minX || x == it.maxX) && (z == it.minZ || z == it.maxZ) && abs(y - it.maxY) < 0.001f
            }
            assertTrue("Neodpovídající roh střechy v $x, $y, $z", matches)
            roofs++
        }
        assertTrue(roofs >= 400)
    }
}
