package app.letadlo.game

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class WeatherCullTest {
    // Kamera hledí do -Z, zorný úhel 90° v obou osách.
    private fun planes(cx: Float = 0f, cz: Float = 0f): FloatArray {
        val n = .70710677f
        return floatArrayOf(
            n, 0f, -n, (cz - cx) * n,
            -n, 0f, -n, (cz + cx) * n,
            0f, n, -n, cz * n,
            0f, -n, -n, cz * n,
        )
    }

    @Test
    fun precipitationKeepsTheWholeDropAndSnowCornersAtTheEdge() {
        val c = PrecipitationClip()
        c.prepare(planes(), .012f, 3f, 0f, 0f)
        assertTrue(c.visible(-12f, 0f, -10f)) // v záběru je jen konec
        assertTrue(c.visible(10.015f, 0f, -10f)) // zasahuje jen šířkou
        assertFalse(c.visible(-14f, 0f, -10f))
        assertFalse(c.visible(11f, 0f, -10f))
        c.prepare(planes(), .012f, -40f, 0f, 0f)
        assertTrue(c.visible(20f, 0f, -10f)) // dva konce venku na opačných stranách
        c.prepare(planes(), .012f, 0f, 0f, -12f)
        assertTrue(c.visible(0f, 0f, 2f)) // začíná za kamerou
        c.prepare(planes(20_000f, -10_000f), .07f * 1.415f)
        assertTrue(c.visible(20_010.12f, 0f, -10_010f))
        assertFalse(c.visible(20_010.5f, 0f, -10_010f))
        assertFalse(c.visible(20_000f, 0f, -9_990f))
    }

    @Test
    fun seededRainKeepsEverySegmentThatEntersTheView() {
        val c = PrecipitationClip()
        c.prepare(planes(), .012f, 0f, -.26f, 0f)
        val r = Random(31L)
        var kept = 0
        repeat(450) {
            val x = (2f * r.nextFloat() - 1f) * 32f
            val y = (2f * r.nextFloat() - 1f) * 22f
            val z = (2f * r.nextFloat() - 1f) * 32f
            val visible = c.visible(x, y, z)
            if (abs(x) <= -z && y >= z && y - .26f <= -z) assertTrue(visible)
            if (visible) kept++
        }
        println("Déšť (modelový snímek 90°)  900 → ${kept * 2} trojúhelníků")
        assertTrue(kept in 1 until 225)
    }

    private fun SoftBatch.strip(z: Float, x0: Float = -1f, x1: Float = 1f) =
        streak(x0, 0f, z, .1f, 1f, 0f, x1, 0f, z, .1f, 1f, 1f, 1f, 1f, 1f)

    @Test
    fun streaksKeepCrossingsAndExpandedScreenWidth() {
        val b = SoftBatch()
        b.begin(0f, 0f, 0f, pixel = .02f, frustum = planes())
        b.strip(-10f, -20f, 20f)
        fun narrow(x: Float) = b.streak(
            x, 0f, -10f, .02f, 1f, 0f, x, 1f, -10f, .02f, 1f, 1f, 1f, 1f, 1f,
        )
        narrow(-10.3f) // šířka na jeden pixel přesahuje levou rovinu
        assertEquals(2, b.count)
        narrow(-12f)
        b.strip(20f)
        assertEquals(2, b.count)
        b.begin(0f, 0f, 0f) // předchozí zorné pole se nesmí přenést
        b.strip(20f)
        assertEquals(1, b.count)
    }

    @Test
    fun cullingPreservesCapacitySmokeBudgetAndVisibleVertices() {
        val actual = SoftBatch(3)
        val expected = SoftBatch(3)
        for (b in arrayOf(actual, expected)) {
            b.begin(0f, 0f, 0f, budget = .015f, frustum = planes())
            b.strip(20f, 1f, 1f) // degenerovaný úsek původně nezabíral žádné místo
            b.strip(-20f)
            if (b === actual) b.strip(30f) // skrytý úsek nadále zabírá jedno místo
            repeat(2) { b.puff(0f, 0f, -20f, 2f, SoftBatch.SMOKE, 0f, 1f, 1f, 1f, 1f) }
            if (b === actual) b.strip(-40f) // čtvrtý platný prvek, přes kapacitu
            b.finish()
            assertEquals(2, b.count)
        }
        val n = expected.vertexCount * MeshBuilder.STRIDE
        assertTrue(expected.vertices.copyOf(n).contentEquals(actual.vertices.copyOf(n)))
        assertTrue(expected.indices.copyOf(expected.indexCount).contentEquals(actual.indices.copyOf(actual.indexCount)))
    }

    @Test
    fun twoLongContrailsInRearCameraSubmitOnlyTheVisibleEnd() {
        fun triangles(clip: Boolean): Int {
            val b = SoftBatch()
            b.begin(2000f, 2000f, 45f, frustum = if (clip) planes(2000f, 45f) else null)
            for (s in -1..1 step 2) for (i in 0 until 100) {
                val x = 2000f + s * 7f
                val z = 2.6f + i * 25f
                b.streak(x, 1997.6f, z, .55f, .7f, 0f, x, 1997.6f, z + 25f, 5f, .6f, 1f, 1f, 1f, 1f)
            }
            b.finish()
            return b.indexCount / 3
        }
        val before = triangles(false)
        val after = triangles(true)
        println("Dvě stopy (modelový přímý let)  $before → $after trojúhelníků")
        assertEquals(400, before)
        assertTrue(after in 4 until before / 10)
    }
}
