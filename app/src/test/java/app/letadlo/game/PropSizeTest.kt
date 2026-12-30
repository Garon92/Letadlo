package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class PropSizeTest {
    @Test fun reservedGeometryMatchesAllShapesIncludingDamageAndCactusArms() {
        val shapes = mutableSetOf<ChunkMesher.PropSize>()
        val trees = mutableListOf<Tree>()
        var vertices = 0
        var indices = 0
        for (kind in PropKind.entries) for (burnt in listOf(false, true)) {
            repeat(if (kind == PropKind.CACTUS) 40 else 1) { n ->
                val t = Tree(n * 200f, 3f, 56f, 9f, 4f, kind, .8f, 1f)
                t.burnt = burnt
                val size = ChunkMesher.propSize(t)
                val mesh = MeshBuilder()
                ChunkMesher.addTree(mesh, t)
                assertEquals("$kind burnt=$burnt", mesh.vertexCount, size.vertices)
                assertEquals("$kind burnt=$burnt", mesh.indexCount, size.indices)
                trees.add(t)
                shapes.add(size)
                vertices += size.vertices
                indices += size.indices
            }
        }
        assertEquals(ChunkMesher.PropSize.entries.toSet(), shapes)
        val mixed = ChunkMesher.trees(trees)
        assertEquals(vertices * MeshBuilder.STRIDE, mixed.vertices.size)
        assertEquals(indices, mixed.indices.size)
        assertTrue(mixed.indices.all { it in 0 until vertices })
        assertTrue(ChunkMesher.trees(emptyList()).isEmpty)
    }
}
