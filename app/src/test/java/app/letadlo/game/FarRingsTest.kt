package app.letadlo.game

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max

/**
 * Rychlému letadlu leží další kruh dál, než je načtená krajina. Ani tam nesmí viset naslepo
 * vysoko nad zemí nebo v překážce, kterou hra ještě nezná.
 */
class FarRingsTest {

    private fun rings(map: MapType, type: AircraftType, speed: Float) {
        val w = World(map).also { it.generateForQueries = false }
        val m = Missions(w, type, 5)
        val n = 24
        var blind = 0
        var inArch = 0
        for (k in 0 until n) {
            // pokaždé z jiného místa, aby kolem nebylo nic načtené; ve městě směrem k mrakodrapům
            val a = (2.0 * PI * k / n).toFloat()
            val z = if (map == MapType.CITY) World.CITY_Z + kotlin.math.cos(a) * 2600f else -9000f - 2600f * k
            val x = when (map) {
                MapType.CITY -> World.CITY_X - kotlin.math.sin(a) * 2600f
                MapType.CANYONS -> Canyon.axis(z)
                else -> 900f * kotlin.math.sin(k * 1.7f)
            }
            val heading = when (map) {
                MapType.CITY -> a
                MapType.CANYONS -> atan2(Canyon.axis(z - 400f) - x, 400f)
                else -> 0f
            }
            w.evictFar(1 shl 20, 0, 0)
            val g = m.spawnRing(x, w.groundHeight(x, z) + 150f, z, heading, speed)!!
            val ground = max(w.groundHeight(g.x, g.z), World.SEA_LEVEL)
            if (type != AircraftType.AIRLINER && g.y - ground > 270f) blind++
            if (w.arches(World.chunkOf(g.x), World.chunkOf(g.z)).any { it.inOpening(g.x, g.y, g.z) && abs(it.along(g.x, g.z)) < 1f }) inArch++
            // a teď se krajina kolem kruhu dopočítá
            for (dz in -1..1) for (dx in -1..1) w.content(World.chunkOf(g.x) + dx, World.chunkOf(g.z) + dz)
            assertTrue(
                "$map $type: kruh $k v překážce (${g.x}, ${g.y - ground} m nad zemí, ${g.z})",
                m.ringClear(g.x, g.y, g.z, g.radius, g.nx, g.nz),
            )
        }
        println("$map $type: $blind z $n kruhů naslepo, $inArch pod obloukem")
        assertTrue("$map $type: $blind z $n kruhů naslepo", blind <= n / 8)
        if (map == MapType.CANYONS && type == AircraftType.FIGHTER) assertTrue("pod obloukem jen $inArch", inArch >= 3)
    }

    @Test
    fun fighterRingsStayLowAndFree() = MapType.entries.forEach { rings(it, AircraftType.FIGHTER, 560f) }

    @Test
    fun airlinerRouteIsFree() = MapType.entries.forEach { rings(it, AircraftType.AIRLINER, 250f) }

    /** Oblouk je pevný, i když se krajina chunku, ve kterém má střed, ještě nespočítala. */
    @Test
    fun archesAreKnownBeforeTheLandscape() {
        val w = World(MapType.CANYONS).also { it.generateForQueries = false }
        val a = (-40..40).firstNotNullOf { cz -> (-8..8).firstNotNullOfOrNull { cx -> Canyon.arches(cx, cz).firstOrNull() } }
        val hit = w.hitObstacleCached(a.x, a.ground + a.rise + a.crown * 0.5f, a.z, 1f, null)
        assertTrue("oblouk nezná: $hit", hit == ObstacleKind.ROCK)
        assertTrue(abs(a.across(a.x, a.z)) < 0.01f)
        assertTrue("seznam oblouků se nemění", w.arches(World.chunkOf(a.x), World.chunkOf(a.z)) === w.content(World.chunkOf(a.x), World.chunkOf(a.z)).arches)
    }
}
