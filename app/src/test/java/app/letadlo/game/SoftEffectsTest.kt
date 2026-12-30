package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/** Měkký kouř, oheň a výbuchy: pořadí kreslení, plynulý konec a meze pro slabé telefony. */
class SoftEffectsTest {
    private val soft = SoftBatch()
    private val effects = SoftEffects(soft)

    @Test
    fun rotorWashOnlyAppearsNearTheSurfaceAtLowSpeed() {
        val world = World(MapType.COUNTRYSIDE)
        val f = FlightModel(world, AircraftType.HELICOPTER)
        fun count(height: Float, speed: Float): Int {
            f.placeInAir(0f, world.airportHeight + f.gearHeight + height, 0f, 0f, speed)
            soft.begin(0f, world.airportHeight + 5f, 16f)
            effects.downwash(f, 2.15f)
            soft.finish()
            check()
            return soft.count
        }
        assertTrue(count(1f, 0f) in 4..18)
        assertEquals(0, count(15f, 0f))
        assertEquals(0, count(1f, 30f))
    }

    private fun blast(surface: Int, age: Float, size: Float = 1f) =
        Blast(0f, 100f, 0f, size, surface, 0.2f, -0.1f, floatArrayOf(0.5f, 0.4f, 0.3f)).also { it.age = age }

    private fun check() {
        for (i in 0 until soft.vertexCount * MeshBuilder.STRIDE) assertTrue("číslo", soft.vertices[i].isFinite())
        for (i in 0 until soft.count) {
            val alpha = soft.vertices[i * 4 * MeshBuilder.STRIDE + 9]
            assertTrue("průhlednost $alpha", alpha in 0f..1f)
        }
    }

    private fun distance(vertex: Int): Float {
        val q = vertex / 4 * 4
        var x = 0f; var y = 0f; var z = 0f
        for (k in 0 until 4) {
            val o = (q + k) * MeshBuilder.STRIDE
            x += soft.vertices[o] / 4f; y += soft.vertices[o + 1] / 4f; z += soft.vertices[o + 2] / 4f
        }
        return sqrt(x * x + y * y + z * z)
    }

    @Test
    fun farthestParticlesAreDrawnFirst() {
        soft.begin(0f, 120f, 260f)
        for (surface in 0..2) for (t in 1..11) effects.blast(blast(surface, t * 0.5f, 0.5f + surface), true)
        effects.fire(Fire(40f, 100f, 0f, 6f).also { it.age = 5f }, 3f, true)
        soft.finish()
        check()
        assertTrue("částic ${soft.count}", soft.count in 200..2000)
        var last = Float.MAX_VALUE
        for (i in 0 until soft.indexCount step 6) {
            val d = distance(soft.indices[i])
            assertTrue("pořadí $last → $d", d <= last + 0.05f)
            last = d
        }
    }

    @Test
    fun blastFadesOutBeforeItIsRemoved() {
        fun opacity(age: Float): Float {
            soft.begin(0f, 130f, 300f)
            effects.blast(blast(Blast.GROUND, age), true)
            var sum = 0f
            for (i in 0 until soft.count) sum += soft.vertices[i * 4 * MeshBuilder.STRIDE + 9]
            return sum
        }
        assertTrue("výbuch je vidět hned", opacity(0.05f) > 3f)
        assertTrue("kouř trvá", opacity(2.5f) > 1f)
        assertTrue("nezmizí skokem: ${opacity(Combat.BLAST_LIFE - 0.05f)}", opacity(Combat.BLAST_LIFE - 0.05f) < 0.1f)
    }

    /** Kamera uprostřed hustého kouře nesmí kreslit desítky vrstev přes celou obrazovku. */
    @Test
    fun thickSmokeStaysWithinBudget() {
        soft.begin(0f, 100f, 0f, 0.001f, 6f)
        for (i in 0 until 600) {
            effects.puff(Puff((i % 20) * 1.5f, 100f + i % 7, 12f + (i % 9), 6f, true, 6f, 7f).also { it.age = 3f })
        }
        var cover = 0f
        for (i in 0 until soft.count) {
            val o = i * 4 * MeshBuilder.STRIDE
            val dx = soft.vertices[o + MeshBuilder.STRIDE] - soft.vertices[o]
            val dy = soft.vertices[o + MeshBuilder.STRIDE + 1] - soft.vertices[o + 1]
            val dz = soft.vertices[o + MeshBuilder.STRIDE + 2] - soft.vertices[o + 2]
            val half = 0.5f * sqrt(dx * dx + dy * dy + dz * dz)
            val d = distance(i * 4)
            cover += half * half / (d * d)
        }
        assertTrue("překrytí $cover", cover in 1f..9f)
        soft.finish()
        check()
    }

    @Test
    fun batchNeverOverflows() {
        val small = SoftBatch(50)
        small.begin(0f, 0f, 0f)
        for (i in 0 until 500) small.puff(i * 1f, 0f, 200f, 1f, SoftBatch.SMOKE, 0.5f, 1f, 1f, 1f, 1f)
        small.streak(0f, 0f, 50f, 1f, 1f, 0f, 10f, 0f, 50f, 1f, 1f, 1f, 1f, 1f, 1f)
        small.finish()
        assertEquals(50, small.count)
        assertEquals(300, small.indexCount)
    }

    private fun value(quad: Int, corner: Int, field: Int) = soft.vertices[(quad * 4 + corner) * MeshBuilder.STRIDE + field]

    /** V zatáčce mají sousední díly stopy společnou hranu, jinak by mezi nimi prosvítala klínová mezera. */
    @Test
    fun bentTrailHasNoGaps() {
        soft.begin(0f, 0f, 0f)
        soft.streak(
            -10f, 0f, -60f, 1f, 1f, 0f, 0f, 2f, -60f, 1.2f, 1f, 1f, 1f, 1f, 1f,
            bend = floatArrayOf(1f, 0.1f, 0f, 1f, 0.3f, 0.6f),
        )
        soft.streak(
            0f, 2f, -60f, 1.2f, 1f, 1f, 6f, 5f, -52f, 1.4f, 1f, 2f, 1f, 1f, 1f,
            bend = floatArrayOf(1f, 0.3f, 0.6f, 0.5f, 0.4f, 1f),
        )
        for (field in 0..2) {
            assertEquals(value(0, 2, field), value(1, 1, field), 1e-4f)
            assertEquals(value(0, 3, field), value(1, 0, field), 1e-4f)
        }
    }

    /** Stopa v ohybu těsně kolem osy pohledu: pruh se nesmí překřížit (motýlek) ani rozpadnout. */
    @Test
    fun trailAlongTheViewIsNotTwisted() {
        val rnd = java.util.Random(5)
        fun r(k: Float) = (rnd.nextFloat() - 0.5f) * k
        soft.begin(0f, 0f, 0f)
        repeat(400) {
            val x0 = r(3f); val y0 = r(3f); val x1 = r(3f); val y1 = r(3f)
            soft.streak(
                x0, y0, -60f, 1f, 1f, 0f, x1, y1, -35f, 1f, 1f, 1f, 1f, 1f, 1f,
                bend = floatArrayOf(x1 - x0 + r(6f), y1 - y0 + r(6f), 25f, x1 - x0 + r(6f), y1 - y0 + r(6f), 25f),
            )
        }
        assertTrue("dílů ${soft.count}", soft.count > 390)
        check()
        for (i in 0 until soft.count) {
            var dot = 0f
            for (field in 0..2) dot += (value(i, 1, field) - value(i, 0, field)) * (value(i, 2, field) - value(i, 3, field))
            assertTrue("překřížený díl $i", dot >= 0f)
        }
    }

    /** U místa výstřelu ani těsně u kamery stopa nekončí rovným řezem. */
    @Test
    fun trailBeginsTransparent() {
        soft.begin(0f, 0f, 0f)
        effects.trailHead(SmokeTrail(20f, 0f, -20f, 0.9f, 2.2f, 0.045f), 20f, 0f, -60f)
        assertEquals("místo výstřelu", 0f, value(0, 0, 9), 0f)
        assertTrue("u rakety", value(0, 2, 9) > 0.5f)
        soft.streak(2.5f, 0f, -1.5f, 0.45f, 0.7f, 0f, 3f, 0f, -60f, 0.45f, 0.7f, 1f, 1f, 1f, 1f)
        assertTrue("u kamery ${value(1, 0, 9)}", value(1, 0, 9) < 0.2f)
        assertTrue("v dálce ${value(1, 2, 9)}", value(1, 2, 9) > 0.6f)
    }

    /** Stopa rakety je souvislá: každý díl začíná tam, kde předchozí skončil, a sahá až k výbuchu. */
    @Test
    fun rocketTrailIsContinuous() {
        val world = World(MapType.COUNTRYSIDE)
        val combat = Combat(world, Life(world))
        val f = FlightModel(world, AircraftType.FIGHTER)
        val y = world.airportHeight + 300f
        combat.rockets.add(Rocket(0f, y, 0f, 0f, -90f, -900f))
        repeat(60) { combat.update(1f / 60f, f, Weapon.NONE) }
        val young = combat.puffs.filter { it.trail }
        assertTrue("jen první díl vychází z ničeho", young.first().first && young.drop(1).none { it.first })
        repeat(140) { combat.update(1f / 60f, f, Weapon.NONE) }
        assertTrue("výbuch", combat.blasts.isNotEmpty())
        val parts = combat.puffs.filter { it.trail }
        assertTrue("dílů ${parts.size}", parts.size > 20)
        for (i in 1 until parts.size) {
            assertEquals(parts[i - 1].x, parts[i].fromX, 0.01f)
            assertEquals(parts[i - 1].z, parts[i].fromZ, 0.01f)
            assertEquals(parts[i - 1].along, parts[i].along - parts[i].length, 0.1f)
        }
        assertEquals(combat.blasts.first().z, parts.last().z, 0.01f)
    }
}
