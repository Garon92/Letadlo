package app.letadlo.game

import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin

/** Šest dravců vyznačuje stoupání. Šablony mají příď v -Z, počátek v ose ramen. */
internal object ThermalBirds {
    private val radius = floatArrayOf(39f, 59f, 71f, 45f, 65f, 52f)
    private val speed = floatArrayOf(12.7f, 14.2f, 14.8f, 12.1f, 13.8f, 13.5f)
    private val phase = floatArrayOf(.16f, 1.31f, 2.15f, 3.65f, 4.24f, 5.51f)
    private val level = floatArrayOf(7f, 16f, 10f, 20f, 5f, 14f)
    private val size = floatArrayOf(.98f, 1.04f, .95f, 1.02f, .99f, 1.06f)
    private val body = bodyMesh()
    private val left = wing(-1f)
    private val right = wing(1f)

    fun add(batch: DynamicBatch, cx: Float, y: Float, cz: Float, time: Float) {
        val offset = cx * .00073f + cz * .00121f
        for (i in radius.indices) {
            val r = radius[i]
            val wave = time * .53f + i * 2.38f + offset
            val rise = sin(wave)
            val rate = cos(wave)
            // Pravá zatáčka. Tečna určuje směr přídě, rychlost otáčení náklon.
            val angle = phase[i] + offset + time * (speed[i] / r) + .05f * rise
            val v = speed[i] + r * .0265f * rate
            val bank = -atan(v * v / (9.81f * r)) - .18f - .09f * rise
            val pitch = .035f + .78f * rate / v
            val x = cx - r * cos(angle)
            val z = cz - r * sin(angle)
            val h = y + level[i] + 1.47f * rise

            // Mezi dlouhými úseky plachtění dvě mávnutí s plynulým začátkem i koncem.
            val beat = (time + i * 2.71f) % (5.8f + i * .47f)
            var flap = .022f * rise
            if (beat < 1.08f) {
                val a = beat * (3.1415927f / 1.08f)
                val envelope = sin(a)
                flap += .52f * envelope * envelope * sin(4f * a)
            }
            val scale = size[i] * 1.14f
            batch.add(body, x, h, z, -angle, pitch, bank, scale)
            batch.add(left, x, h, z, -angle, pitch, bank - flap, scale)
            batch.add(right, x, h, z, -angle, pitch, bank + flap, scale)
        }
    }

    /** Osm stěn těla, dvě plošky zobáku a rozevřený ocas s tmavým koncovým pruhem. */
    private fun bodyMesh(): MeshData {
        val m = MeshBuilder(16, 42)
        val head = m.vertex(0f, .11f, -.75f, 0f, .6f, -.8f, 1f, .99f, .93f)
        val rear = m.vertex(0f, -.035f, .68f, 0f, .18f, .98f, .74f, .68f, .59f)
        val ring = m.vertex(.21f, 0f, -.12f, 1f, 0f, 0f, .96f, .94f, .87f)
        m.vertex(0f, .23f, -.12f, 0f, 1f, 0f, 1f, .99f, .96f)
        m.vertex(-.21f, 0f, -.12f, -1f, 0f, 0f, .96f, .94f, .87f)
        m.vertex(0f, -.19f, -.12f, 0f, -1f, 0f, .94f, .90f, .81f)
        for (i in 0..3) {
            val a = ring + i
            val b = ring + ((i + 1) and 3)
            m.tri(head, b, a)
            m.tri(rear, a, b)
        }
        val bill = m.vertex(0f, .045f, -.88f, 0f, .20f, -.98f, .25f, .16f, .08f)
        m.vertex(.068f, .058f, -.60f, .8f, .6f, 0f, .95f, .55f, .09f)
        m.vertex(0f, .155f, -.66f, 0f, 1f, 0f, 1f, .74f, .18f)
        m.vertex(-.068f, .058f, -.60f, -.8f, .6f, 0f, .95f, .55f, .09f)
        m.tri(bill, bill+2, bill+1)
        m.tri(bill, bill+3, bill+2)
        val tail = m.vertex(-.10f, -.01f, .34f, 0f, 1f, 0f, .98f, .97f, .92f)
        m.vertex(.10f, -.01f, .34f, 0f, 1f, 0f, .98f, .97f, .92f)
        m.vertex(-.32f, .03f, .84f, 0f, 1f, 0f, .92f, .86f, .73f)
        m.vertex(.32f, .03f, .84f, 0f, 1f, 0f, .92f, .86f, .73f)
        m.vertex(-.36f, .055f, 1.04f, 0f, 1f, 0f, .09f, .075f, .068f)
        m.vertex(.36f, .055f, 1.04f, 0f, 1f, 0f, .09f, .075f, .068f)
        for (i in tail..tail+2 step 2) {
            m.tri(i, i+2, i+3)
            m.tri(i, i+3, i+1)
        }
        return m.build()
    }

    /** Široké klenuté křídlo s tmavou rukou a třemi oddělenými prsty. 13 trojúhelníků. */
    private fun wing(s: Float): MeshData {
        val m = MeshBuilder(18, 39)
        fun tri(a: Int, b: Int, c: Int) {
            if (s > 0f) m.tri(a, b, c) else m.tri(a, c, b)
        }
        fun row(x: Float, y: Float, leading: Float, trailing: Float) {
            m.vertex(s*x, y, leading, -.10f*s, .95f, -.29f, .45f, .28f, .13f)
            m.vertex(s*x, y+.061f, leading+.275f, -.09f*s, .995f, 0f, .32f, .18f, .09f)
            m.vertex(s*x, y-.048f, trailing, -.07f*s, .98f, .18f, .17f, .11f, .09f)
        }
        m.vertex(0f, 0f, -.29f, 0f, 1f, 0f, 1f, 1f, .98f)
        m.vertex(0f, -.048f, .22f, 0f, 1f, 0f, .85f, .82f, .76f)
        row(.74f, .12f, -.45f, .36f)
        row(1.43f, .17f, -.39f, .42f)
        tri(0, 1, 3)
        tri(0, 3, 2)
        tri(1, 4, 3)
        for (j in 2..3) {
            tri(j, j+1, j+4)
            tri(j, j+4, j+3)
        }
        fun feather(x: Float, y: Float, z: Float) =
            m.vertex(s*x, y, z, .055f*s, .995f, .08f, .105f, .095f, .11f)
        val hand = feather(1.43f, .17f, -.39f)
        feather(1.43f, .17f+.061f, -.39f+.275f)
        feather(1.43f, .17f-.048f, .42f)
        feather(1.74f, .164f, -.33f)
        feather(1.74f, .134f, .42f)
        tri(hand, hand+1, hand+3)
        tri(hand+1, hand+2, hand+4)
        tri(hand+1, hand+4, hand+3)
        val mid = feather(1.74f, .154f, -.08f)
        feather(1.74f, .144f, .17f)
        tri(hand+3, mid, feather(2.01f, .205f, -.245f))
        tri(mid, mid+1, feather(2.10f, .186f, .095f))
        tri(mid+1, hand+4, feather(1.98f, .15f, .445f))
        return m.build()
    }
}
