package app.letadlo.game

/**
 * Pracovník přenechává pole vrcholů hotové síti. Teprve po nahrání na GPU
 * nebo po vyřazení výsledku ho smí GL vlákno vrátit. Obě úrovně blízkého
 * terénu sdílejí jediné pole. Na volné místo se nikdy nečeká.
 */
class TerrainBuffers(capacity: Int) {
    private val slots = arrayOfNulls<FloatArray>(capacity)
    private var size = 0

    internal fun take(floats: Int): FloatArray {
        synchronized(this) {
            for (i in size - 1 downTo 0) {
                val v = slots[i]!!
                if (v.size != floats) continue
                slots[i] = slots[--size]
                slots[size] = null
                return v
            }
        }
        return FloatArray(floats)
    }

    @Synchronized
    fun recycle(terrain: MeshData) {
        if (terrain.isEmpty || size == slots.size) return
        val v = terrain.vertices
        for (i in 0 until size) if (slots[i] === v) return
        slots[size++] = v
    }

    companion object {
        // Mřížka s lemem pro výpočet normál nikdy neopouští vlákno generátoru.
        private val scratch = ThreadLocal<FloatArray>()
        internal fun heights(side: Int): FloatArray {
            val h = scratch.get()
            val n = side * side
            return if (h != null && h.size >= n) h else FloatArray(n).also { scratch.set(it) }
        }
    }
}
