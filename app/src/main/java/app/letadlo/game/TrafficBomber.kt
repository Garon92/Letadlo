package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Odstavený bombardér pro vzdálený pohled. Jedna síť včetně podvozku a stojících vrtulí. */
internal object TrafficBomber {
    private val olive = floatArrayOf(.35f, .43f, .28f)
    private val forest = floatArrayOf(.17f, .275f, .205f)
    private val belly = floatArrayOf(.63f, .67f, .61f)
    private val white = floatArrayOf(.96f, .97f, 1f)
    private val gold = floatArrayOf(1f, .69f, .09f)
    private val glass = floatArrayOf(.062f, .18f, .28f, .94f)
    private val dark = floatArrayOf(.063f, .076f, .10f)
    private val metal = floatArrayOf(.62f, .70f, .78f, .98f)
    private val port = floatArrayOf(1f, .15f, .1f, .7f)
    private val starboard = floatArrayOf(.15f, 1f, .3f, .7f)

    fun parked(): MeshData {
        val m = MeshBuilder(1451, 649 * 3)
        // Mírné rozšíření osmiúhelníku drží siluetu původního 16bokého trupu.
        m.loftZ(arrayOf(
            floatArrayOf(-11.6f, .31f, .42f, -.25f),
            floatArrayOf(-10.5f, .94f, 1.15f, -.1f),
            floatArrayOf(-8.5f, 1.31f, 1.52f, .15f),
            floatArrayOf(3.84f, 1.31f, 1.52f, .15f),
            floatArrayOf(4.28f, 1.31f, 1.52f, .15f),
            floatArrayOf(5f, 1.31f, 1.52f, .15f),
            floatArrayOf(9f, .84f, 1.05f, .5f),
            floatArrayOf(12.2f, .31f, .47f, .9f),
        ), 8) { i, angle ->
            when {
                i <= 0 -> glass
                i == 3 -> white
                i == 4 -> gold
                sin(angle) < -.5f -> belly
                sin(angle) > .87f -> forest
                else -> olive
            }
        }
        m.loftZ(arrayOf(
            floatArrayOf(-8.56f, .76f, .28f, 1.24f),
            floatArrayOf(-7.45f, 1.08f, .61f, 1.49f),
            floatArrayOf(-5.65f, 1.09f, .62f, 1.48f),
            floatArrayOf(-4.62f, .80f, .35f, 1.31f),
        ), 6) { i, _ -> if (i >= 2) olive else glass }
        m.box(-.55f, 1.5f, -3.6f, .55f, 2.1f, -2.6f, .35f, .48f, .55f)
        m.box(-.55f, -1.9f, 1.6f, .55f, -1.2f, 2.6f, .35f, .48f, .55f)

        m.wheel(0f, -8.6f, -1.1f, .4f, .15f)
        for (s in -1..1 step 2) {
            m.panel(s,
                Rib(.75f, -.35f, -3.72f, 1.55f, .45f, olive),
                Rib(8.36f, -.09f, -3.07f, 1.39f, .36f, forest),
                Rib(10.21f, .01f, -2.91f, 1.3f, .33f, white),
                Rib(10.83f, .04f, -2.86f, 1.27f, .30f, forest),
                Rib(11.57f, .10f, -2.8f, 1.21f, .28f, white),
                Rib(12.18f, .14f, -2.73f, 1.17f, .26f, olive),
                Rib(14.86f, .33f, -2.32f, .87f, .202f, gold),
                Rib(15.87f, .4f, -1.84f, .51f, .139f, gold),
                Rib(16.19f, .42f, -1.20f, -.05f, .079f, gold), main = true)
            m.panel(s,
                Rib(.36f, .84f, 8.86f, 12.06f, .17f, olive),
                Rib(4.78f, .98f, 9.91f, 11.96f, .115f, forest),
                Rib(5.41f, 1f, 10.1f, 11.92f, .093f, gold),
                Rib(6.11f, 1.03f, 10.73f, 11.67f, .054f, gold))
            m.engine(s*4.5f, .8f, .42f, .8f)
            m.engine(s*9f, .75f, .4f, .6f)
            m.wheel(s*4.5f, -1.5f, -.65f, .55f, .22f)
        }
        m.panel(0,
            Rib(0f, 1.16f, 5.84f, 12.3f, .23f, forest),
            Rib(0f, 2.85f, 7.61f, 12.45f, .21f, olive),
            Rib(0f, 3.91f, 8.42f, 12.41f, .175f, forest),
            Rib(0f, 4.49f, 8.89f, 12.31f, .134f, gold),
            Rib(0f, 4.96f, 9.48f, 12.11f, .102f, gold),
            Rib(0f, 5.17f, 10.28f, 11.65f, .065f, gold))
        return m.build()
    }

    private class P(val x: Float, val y: Float, val z: Float)

    private fun MeshBuilder.face(a: P, b: P, c: P, rgb: FloatArray) =
        triangle(a.x,a.y,a.z, b.x,b.y,b.z, c.x,c.y,c.z,
            rgb[0], rgb[1], rgb[2], rgb.getOrElse(3) { 1f })

    /** Každý pruh je přímo v trojúhelníkovém profilu křídla. Nula označuje kýlovku. */
    private fun MeshBuilder.panel(side: Int, vararg ribs: Rib, main: Boolean = false) {
        fun section(r: Rib): Array<P> {
            fun p(z: Float, h: Float) = if (side == 0) P(-h*r.thickness, r.y, z)
                else P(side*r.x, r.y + h*r.thickness, z)
            return arrayOf(p(r.front, -.50f), p(r.front + .11f*(r.rear-r.front), 1f), p(r.rear, -.20f))
        }
        var a = section(ribs.first())
        for (i in 1..ribs.lastIndex) {
            val b = section(ribs[i])
            for (j in 0..2) {
                val k = (j+1) % 3
                val p = a[j]
                val q = if (side < 0) b[j] else a[k]
                val r = b[k]
                val t = if (side < 0) a[k] else b[j]
                val c = if (main && j == 0) forest else ribs[i-1].paint
                val shade = if (j == 2) .84f else 1f
                quad(p.x,p.y,p.z, q.x,q.y,q.z, r.x,r.y,r.z, t.x,t.y,t.z,
                    c[0]*shade, c[1]*shade, c[2]*shade)
            }
            a = b
        }
        val p = a[0]
        val q = a[if (side < 0) 2 else 1]
        val r = a[if (side < 0) 1 else 2]
        if (main) {
            val light = P(side*16.274f, .41f, -.60f)
            face(p, q, light, if (side < 0) port else starboard)
            face(q, r, light, gold)
            face(r, p, light, gold)
        } else face(p, q, r, ribs.last().paint)
    }

    private fun MeshBuilder.engine(x: Float, radius: Float, endRadius: Float, endZ: Float) {
        loftZ(arrayOf(
            floatArrayOf(-5.30f, radius*.92f, radius*.87f, -.2f),
            floatArrayOf(-5.30f + .64f*radius, radius*1.155f, radius*1.05f, -.2f),
            floatArrayOf(endZ, endRadius*1.14f, endRadius*1.05f, -.2f),
        ), 6, x) { i, _ -> when (i) {
            0 -> gold
            1 -> olive
            else -> dark
        } }
        // Natočení odpovídá turns=0. Mírné zkroucení udržuje list viditelný i z boku.
        for (i in 0..2) {
            val a = (2*PI*i/3).toFloat()
            val dx = cos(a)
            val dy = sin(a)
            fun px(r: Float, t: Float) = x + r*dx - t*dy
            fun py(r: Float, t: Float) = -.2f + r*dy + t*dx
            fun blade(r0: Float, r1: Float, a0: Float, b0: Float, a1: Float, b1: Float, c: FloatArray) {
                quad(px(r0,a0),py(r0,a0),-5.48f, px(r0,b0),py(r0,b0),-5.42f,
                    px(r1,b1),py(r1,b1),-5.42f, px(r1,a1),py(r1,a1),-5.48f, c[0],c[1],c[2])
            }
            blade(.105f, 1.54f, -.14f, .14f, -.051f, .189f, dark)
            blade(1.54f, 1.75f, -.051f, .189f, .063f, .201f, gold)
        }
        val nose = P(x, -.2f, -5.666f)
        val base = P(x, -.2f, -5.25f)
        val rim = arrayOf(P(x+.23f,-.2f,-5.47f), P(x,.03f,-5.47f),
            P(x-.23f,-.2f,-5.47f), P(x,-.43f,-5.47f))
        for (i in 0..3) {
            val j = (i+1) % 4
            face(nose, rim[j], rim[i], metal)
            face(base, rim[i], rim[j], dark)
        }
    }

    private fun MeshBuilder.wheel(x: Float, z: Float, top: Float, r: Float, w: Float) {
        val y = -AircraftType.BOMBER.gearHeight + r
        cylinderY(x, y, z, .65f*w, top, .82f*w, 3, .54f, .6f, .66f)
        val left = P(x-w, y, z)
        val right = P(x+w, y, z)
        val rim = Array(6) { i ->
            val a = (i*PI/3).toFloat()
            P(x, y+r*cos(a), z+r*1.09f*sin(a))
        }
        for (i in rim.indices) {
            val j = (i+1) % 6
            face(left, rim[j], rim[i], dark)
            face(right, rim[i], rim[j], dark)
        }
    }
}
