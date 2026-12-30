package app.letadlo.game

import kotlin.math.sin
import kotlin.math.sqrt

/** Vzdálený provoz. Stejné souřadnice, materiály a zlomy siluety jako v AircraftMeshes. */
internal object TrafficJets {
    private val white = floatArrayOf(.96f, .97f, 1f)
    private val navy = floatArrayOf(.056f, .105f, .20f)
    private val dark = floatArrayOf(.063f, .076f, .10f)
    private val glass = floatArrayOf(.062f, .18f, .28f, .94f)
    private val metal = floatArrayOf(.62f, .70f, .78f, .98f)
    private val port = floatArrayOf(1f, .15f, .10f, .7f)
    private val starboard = floatArrayOf(.15f, 1f, .30f, .7f)

    fun airliner(m: MeshBuilder) {
        val wing = floatArrayOf(.83f, .88f, .95f)
        val blue = floatArrayOf(.065f, .31f, .78f)
        val aqua = floatArrayOf(.10f, .82f, .83f)
        // V bočním pásu se v tomto měřítku slévá bílý lak, okna a hrana modrého pruhu.
        val windows = floatArrayOf(.69f, .78f, .88f)
        m.loftZ(arrayOf(
            floatArrayOf(-19.6f, .12f, .12f, .16f),
            floatArrayOf(-18.6f, 1.24f, 1.06f, .12f),
            floatArrayOf(-16.5f, 1.96f, 1.98f, .12f),
            floatArrayOf(10f, 2f, 2.05f, .10f),
            floatArrayOf(15f, 1.6f, 1.6f, .60f),
            floatArrayOf(20.2f, .15f, .2f, 1.6f),
        ), 12) { segment, angle ->
            val h = sin(angle)
            when {
                segment == 1 && h > .2f && h < .8f -> glass
                segment < 2 -> white
                segment > 4 -> blue
                h < -.70f -> navy
                h < -.20f -> blue
                segment == 2 && h < .2f -> windows
                else -> white
            }
        }
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            m.panel(s,
                Rib(1.34f, -1.17f, -4.46f, 4.68f, .48f, wing),
                Rib(6.6f, -.67f, -1.5f, 4.83f, .31f, wing),
                Rib(13.13f, -.04f, 2.26f, 5.85f, .19f, aqua),
                Rib(13.61f, .01f, 2.55f, 5.92f, .18f, white),
                Rib(14.53f, .11f, 3.06f, 6.07f, .167f, blue),
                Rib(17f, .52f, 4.64f, 6.57f, .11f, blue),
                Rib(17.54f, 1.21f, 5.32f, 6.67f, .088f, aqua),
                Rib(17.83f, 2.38f, 6.13f, 6.8f, .054f, blue))
            // Obrys závěsu je stejně důležitý jako sání, aby motor nevisel ve vzduchu.
            m.panel(s,
                Rib(7f, -1.67f, -4.8f, -1.52f, .29f, wing),
                Rib(7f, -.63f, -1.33f, 1.41f, .22f, wing))
            m.loftZ(arrayOf(
                floatArrayOf(-6.40f, 1.08f, 1.08f, -2.1f),
                floatArrayOf(-5.84f, 1.25f, 1.25f, -2.1f),
                floatArrayOf(-1.32f, .92f, .92f, -2.1f),
            ), 8, s * 7f) { segment, _ ->
                when (segment) {
                    0 -> metal
                    1 -> blue
                    else -> dark
                }
            }
            m.panel(s,
                Rib(.6f, 1.2f, 14.66f, 18.5f, .19f, wing),
                Rib(5.98f, 1.89f, 17.56f, 19.49f, .09f, blue),
                Rib(6.74f, 1.99f, 18.2f, 19.58f, .056f, blue))
        }
        m.panel(1f,
            Rib(0f, 1.52f, 11.67f, 19.47f, .37f, blue),
            Rib(0f, 3.74f, 14.22f, 19.97f, .29f, navy),
            Rib(0f, 5.81f, 15.88f, 20.25f, .23f, aqua),
            Rib(0f, 7.07f, 16.86f, 20.4f, .18f, white),
            Rib(0f, 7.58f, 17.25f, 20.46f, .16f, blue),
            Rib(0f, 9.48f, 18.82f, 20.67f, .09f, blue))
    }

    fun fighter(m: MeshBuilder) {
        val body = floatArrayOf(.36f, .46f, .59f)
        val shadow = floatArrayOf(.17f, .23f, .31f)
        val ice = floatArrayOf(.52f, .82f, .94f)
        val gold = floatArrayOf(1f, .69f, .09f)
        val nozzle = floatArrayOf(1f, .42f, .14f, .7f)
        m.loftZ(arrayOf(
            floatArrayOf(-8f, .05f, .05f, 0f),
            floatArrayOf(-6.5f, .44f, .42f, .05f),
            floatArrayOf(-2f, .99f, .86f, .15f),
            floatArrayOf(2f, 1.1f, .84f, .10f),
            floatArrayOf(5.5f, .99f, .74f, .05f),
            floatArrayOf(7.2f, .70f, .62f, .05f),
            floatArrayOf(7.92f, .47f, .45f, .05f),
        ), 8) { segment, angle ->
            when {
                segment > 5 -> nozzle
                segment == 5 -> metal
                segment <= 0 || sin(angle) > .74f -> navy
                sin(angle) < -.6f -> shadow
                else -> body
            }
        }
        m.loftZ(arrayOf(
            floatArrayOf(-5.3f, .25f, .24f, .48f),
            floatArrayOf(-3.2f, .59f, .63f, .96f),
            floatArrayOf(-2.1f, .53f, .53f, .91f),
            floatArrayOf(2f, .35f, .17f, .83f),
        ), 6) { segment, angle -> if (segment >= 2 || sin(angle) < -.3f) navy else glass }
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            m.loftZ(arrayOf(
                floatArrayOf(-3.25f, .45f, .38f, -.08f),
                floatArrayOf(-.45f, .65f, .52f, -.09f),
                floatArrayOf(3.47f, .60f, .46f, -.06f),
                floatArrayOf(5.92f, .15f, .17f, -.015f),
            ), 6, s * 1.02f) { segment, angle ->
                if (segment < 0) dark else if (sin(angle) < .2f) shadow else body
            }
            m.panel(s,
                Rib(.68f, .01f, -3.76f, 5.09f, .24f, shadow),
                Rib(1.8f, -.04f, -1.89f, 4.98f, .15f, body),
                Rib(3.5f, -.10f, .79f, 4.83f, .095f, ice),
                Rib(3.73f, -.11f, 1.17f, 4.78f, .09f, navy),
                Rib(4.58f, -.13f, 2.47f, 4.7f, .061f, gold),
                Rib(5f, -.15f, 3.1f, 4.6f, .049f, if (side > 0) starboard else port))
            m.panel(s,
                Rib(.58f, .05f, 4.79f, 7.24f, .12f, body),
                Rib(2.45f, -.12f, 6.03f, 7.43f, .061f, navy),
                Rib(2.94f, -.17f, 6.37f, 7.48f, .042f, navy))
            m.panel(s,
                Rib(.83f, .19f, 2.59f, 6.38f, .132f, navy),
                Rib(1.42f, 1.84f, 4.36f, 6.61f, .097f, ice),
                Rib(1.5f, 2.05f, 4.56f, 6.65f, .085f, navy),
                Rib(1.77f, 2.76f, 5.37f, 6.76f, .067f, gold),
                Rib(1.87f, 3.01f, 5.66f, 6.79f, .052f, gold))
        }
    }

    /** Tři vrcholy v řezu. Vzepětí natáčí profil i na ploutvích a zahnutých koncích křídel. */
    private fun MeshBuilder.panel(side: Float, vararg ribs: Rib) {
        fun section(i: Int): Array<FloatArray> {
            val a = ribs[maxOf(i - 1, 0)]
            val b = ribs[minOf(i + 1, ribs.lastIndex)]
            val r = ribs[i]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val t = r.thickness / sqrt(dx*dx + dy*dy)
            fun p(z: Float, height: Float) = floatArrayOf(
                side * (r.x - dy * t * height), r.y + dx * t * height, z)
            return arrayOf(p(r.front, -.32f), p(r.front + .29f * (r.rear - r.front), 1f), p(r.rear, -.23f))
        }
        var a = section(0)
        for (i in 1..ribs.lastIndex) {
            val b = section(i)
            val paint = ribs[i - 1].paint
            for (j in 0..2) {
                val k = (j + 1) % 3
                val p = a[j]
                val q = if (side > 0f) a[k] else b[j]
                val r = b[k]
                val s = if (side > 0f) b[j] else a[k]
                val shade = if (j == 2) .84f else 1f
                quad(p[0], p[1], p[2], q[0], q[1], q[2], r[0], r[1], r[2], s[0], s[1], s[2],
                    paint[0] * shade, paint[1] * shade, paint[2] * shade)
            }
            a = b
        }
        // Kořen je uvnitř trupu či motoru. Uzavřít stačí vnější čelo.
        val p = a[0]
        val q = a[if (side > 0f) 1 else 2]
        val r = a[if (side > 0f) 2 else 1]
        val c = ribs.last().paint
        triangle(p[0], p[1], p[2], q[0], q[1], q[2], r[0], r[1], r[2], c[0], c[1], c[2], c.getOrNull(3) ?: 1f)
    }
}
