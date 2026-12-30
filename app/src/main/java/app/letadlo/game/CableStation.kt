package app.letadlo.game

import kotlin.math.abs

/** Koncová stanice. Počátek leží mezi kotvami nosných lan, místní +u míří k druhé stanici. */
internal object CableStation {
    private val rock = floatArrayOf(.54f, .49f, .42f, 2f)
    private val ashlar = floatArrayOf(.72f, .66f, .55f, 2f)
    private val larch = floatArrayOf(.57f, .29f, .14f, 1f)
    private val oak = floatArrayOf(.34f, .155f, .075f, 1f)
    private val iron = floatArrayOf(.095f, .135f, .18f, 1f)
    private val shadow = floatArrayOf(.043f, .054f, .072f, 1f)
    private val slate = floatArrayOf(.20f, .285f, .36f, 1f)
    private val snow = floatArrayOf(.91f, .96f, 1f, 1f)
    private val paint = floatArrayOf(1f, .135f, .035f, 1f)
    private val ivory = floatArrayOf(1f, .94f, .80f, 1f)
    private val amber = floatArrayOf(1f, .63f, .08f, 1f)
    // V materiálu staveb mají skla mírný stálý svit, světelné pásy se v noci rozsvítí naplno.
    private val pane = floatArrayOf(.88f, .61f, .31f, .14f)
    private val blue = floatArrayOf(.16f, .34f, .43f, 1f)
    private val light = floatArrayOf(1f, .83f, .51f, .05f)
    private val guide = floatArrayOf(.2f, .95f, .76f, .05f)

    fun opening(x: Float, y: Float): Boolean {
        val upper = x > Cableway.MID
        val u = if (upper) Cableway.EAST - x else x - Cableway.WEST
        val h = y - if (upper) 753f else 256f
        return u in 1.56f..9.34f && h > deck(upper) && h < 1.98f
    }

    private fun pit(upper: Boolean) = if (upper) -14.1f else -8.7f
    private fun deck(upper: Boolean) = if (upper) -8.7f else -6.0f

    /** Uvnitř střechy je místo na průlet. U je vzdálenost od kotvy k protější stanici. */
    fun hit(u: Float, h: Float, v: Float, radius: Float, upper: Boolean): Boolean {
        val r = radius
        if (abs(u) > 12f + r || v > 12f + r || h > 6f + r || h < -28f - r) return false
        val roof = 5.94f - .21f * v
        if ((u <= 3.4f + r || v >= 1.5f - r) && h >= roof - .6f - r && h <= roof + r) return true
        if (u <= -.49f + r && u >= -11.2f - r && v < 11f + r && h <= roof + r) return true
        if (h <= pit(upper) + r && v <= 11.5f + r && abs(u) < 11.5f + r) return true
        val deck = deck(upper)
        if (h <= deck + r && u <= 10.7f + r &&
            (v < 4.92f + r || abs(v - 10.14f) < .96f + r)) return true
        if (h <= deck + 4.94f + r && u <= 6.43f + r && v <= 3.93f + r) return true
        if (abs(v - 10.14f) <= .85f + r && h >= 1.98f - r && h <= 3.32f + r) return true
        if (abs(v - 10.14f) <= .48f + r && h <= 2.35f + r &&
            (abs(u - 1.1f) <= .46f + r || abs(u - 9.8f) <= .46f + r)) return true
        return u < .31f + r && abs(v - 7f) <= .86f + r && abs(h) <= .66f + r
    }

    fun add(m: MeshBuilder, x: Float, y: Float, z: Float, upper: Boolean) {
        val d = if (upper) -1f else 1f
        fun px(u: Float) = x + d * u
        fun pz(v: Float) = z + d * v

        fun block(a: Float, b: Float, lo: Float, hi: Float, l: Float, r: Float, c: FloatArray,
                  bottom: Boolean = false) {
            m.box(px(if (upper) b else a), y + lo, pz(if (upper) r else l),
                px(if (upper) a else b), y + hi, pz(if (upper) l else r),
                c[0], c[1], c[2], c[3], bottom = bottom)
        }

        fun face(u: Float, l: Float, r: Float, lo: Float, hi: Float, c: FloatArray, rear: Boolean = false) {
            val a = pz(if (rear) r else l)
            val b = pz(if (rear) l else r)
            val p = px(u)
            m.quad(p, y+lo, a, p, y+hi, a, p, y+hi, b, p, y+lo, b, c[0], c[1], c[2], c[3])
        }

        fun side(v: Float, a: Float, b: Float, lo: Float, hi: Float, c: FloatArray) {
            val l = px(if (v > 0) a else b)
            val r = px(if (v > 0) b else a)
            val p = pz(v)
            m.quad(l, y+lo, p, r, y+lo, p, r, y+hi, p, l, y+hi, p, c[0], c[1], c[2], c[3])
        }

        // Kabina může přečnívat dovnitř o 2,8 m, když je vozík ještě před hranou stavby.
        // Na horní stanici je proto dno obou šachet níž než postranní nástupiště.
        val pit = pit(upper)
        val deck = deck(upper)
        block(-11f, 10.9f, -28f, pit-4.1f, -11f, 11f, rock)
        block(-10.8f, 10.7f, pit-4.1f, pit-.9f, -10.8f, 10.8f, oak)
        block(-11.5f, 11.4f, pit-.9f, pit-.24f, -11.5f, 11.5f, ashlar, true)
        block(-11.2f, 11.2f, pit-.24f, pit, -11.2f, 11.2f, shadow)
        for (i in 0..5) {
            val a = -9.7f + 3.35f * i
            val c = if (i == 1 || i == 4) blue else pane
            face(10.77f, a, a+2.6f, pit-3.45f, pit-1.6f, c)
            face(-10.87f, a, a+2.6f, pit-3.45f, pit-1.6f, c, true)
            for (s in -1..1 step 2) side(s*10.88f, a, a+2.6f, pit-3.45f, pit-1.6f, c)
        }

        // Strojovna a zapuštěná čela obou šachet. Kotevní bloky sahají k začátkům lan.
        block(-11.1f, -.65f, pit, 3.08f, -10.9f, 10.9f, larch)
        block(-1.35f, .2f, 3.08f, 4.12f, -.92f, .92f, iron)
        block(-.7f, 10.7f, pit, deck, -4.92f, 4.92f, slate)
        for (s in -1..1 step 2) {
            val v = s*7f
            face(-.58f, v-2.28f, v+2.28f, pit, 2.45f, shadow)
            face(-.49f, v-1.7f, v+1.7f, 1.65f, 1.92f, light)
            block(-.67f, .24f, -.66f, .63f, v-.86f, v+.86f, iron, true)
            face(.31f, v-.52f, v+.52f, -.36f, .36f, amber)
            val edge = s*10.14f
            block(-.65f, 10.7f, pit, deck, edge-.96f, edge+.96f, slate)
            for (offset in 0..1) {
                val a = px(.32f)
                val b = px(10.28f)
                val line = if (offset == 0) 4.51f else 9.40f
                val l = pz(line*s-.10f)
                val r = pz(line*s+.10f)
                val h = y + deck + .045f
                m.quad(a,h,l, a,h,r, b,h,r, b,h,l, amber[0], amber[1], amber[2])
            }

            // Otevřené boky, červené sloupy a hluboká podélná římsa nad nástupištěm.
            for (i in 0..1) {
                val u = 1.1f + i*8.7f
                block(u-.46f, u+.46f, deck, 2.35f, edge-.48f, edge+.48f, paint)
                side(s*10.69f, u-.46f, u+.46f, deck+1.05f, deck+1.64f, ivory)
            }
            // Osvětlená hrana průchodu mezi posledním sloupem a výpravnou.
            side(s*10.72f, 9.35f, 9.57f, deck+.12f, deck+5.25f, guide)
            side(s*4.96f, 6.60f, 9.25f, deck-.18f, deck-.02f, guide)
            side(s*3.59f, 5.63f, 5.86f, deck+.12f, deck+4.49f, guide)
            block(-11.5f, 11.5f, 1.98f, 3.32f, edge-.85f, edge+.85f, paint, true)
            side(s*11.06f, -11.48f, 11.48f, 2.26f, 2.58f, ivory)
            side(s*11.03f, -10.7f, -.9f, deck-.23f, deck+.18f, oak)
            for (j in 0..2) {
                val a = -10.16f + j*3.13f
                side(s*10.97f, a, a+2.72f, deck+1.05f, deck+3.46f, if (j == 1) pane else blue)
                side(s*10.97f, a, a+2.72f, -1.65f, .94f, if (j == 2) blue else pane)
            }
        }

        // Prosklená výpravna na ostrůvku mezi kabinami. Nad okny je mělká stříška.
        block(-.65f, 5.85f, deck, deck+4.49f, -3.48f, 3.48f, oak)
        block(-.52f, 6.35f, deck+4.49f, deck+4.94f, -3.93f, 3.93f, paint, true)
        for (i in 0..2) {
            val a = -3.14f + i*2.15f
            face(5.93f, a, a+1.96f, deck+1.17f, deck+4f, if (i == 1) pane else blue)
            for (s in -1..1 step 2) {
                val u = -.38f + i*2.03f
                side(s*3.55f, u, u+1.83f, deck+1.17f, deck+4f, if (i == 0) blue else pane)
            }
        }
        face(6.43f, -2.8f, 2.8f, deck+4.58f, deck+4.82f, light)
        for (i in 0..6) {
            val a = -10f + i*2.91f
            face(-11.18f, a, a+2.48f, deck+.9f, deck+3.55f, if (i == 3) blue else pane, true)
            face(-11.18f, a, a+2.48f, -1.6f, .88f, if (i%2 == 0) blue else pane, true)
        }
        face(-11.2f, -10.85f, 10.85f, 1.55f, 2.96f, paint, true)
        face(-11.26f, -10.85f, 10.85f, 1.95f, 2.27f, ivory, true)

        // Štíty strojovny s větracími lamelami na zadním průčelí.
        for (i in -1..1 step 2) {
            val u = px(if (i < 0) -11.1f else -.65f)
            val v = i * 10.87f
            m.triangle(u, y+3.08f, pz(-v), u, y+5.46f, z, u, y+3.08f, pz(v),
                oak[0], oak[1], oak[2])
        }
        for (i in 0..2) {
            val w = 3.4f - i*.72f
            val h = 3.36f + i*.38f
            face(-11.18f, -w, w, h, h+.18f, shadow, true)
        }

        // Sedlová střecha s výřezem pro středové lano. Nad dolním portálem protíná
        // lano výšku hřebene, takže posledních 8,6 m podélné osy zůstává volných.
        val top = if (upper) snow else slate
        fun height(v: Float) = y + 5.94f - .21f*abs(v)
        fun roof(a: Float, b: Float, l: Float, r: Float) {
            val u = px(if (upper) b else a)
            val w = px(if (upper) a else b)
            val p = pz(if (upper) r else l)
            val q = pz(if (upper) l else r)
            val lo = height(if (upper) r else l)
            val hi = height(if (upper) l else r)
            val h = lo-.6f
            val k = hi-.6f
            m.quad(u,h,p, w,h,p, w,k,q, u,k,q, oak[0], oak[1], oak[2])
            m.quad(u,lo,p, u,hi,q, w,hi,q, w,lo,p, top[0], top[1], top[2])
            m.quad(u,h,p, u,lo,p, w,lo,p, w,h,p, top[0], top[1], top[2])
            m.quad(u,k,q, w,k,q, w,hi,q, u,hi,q, top[0], top[1], top[2])
            m.quad(u,h,p, u,k,q, u,hi,q, u,lo,p, top[0], top[1], top[2])
            m.quad(w,h,p, w,lo,p, w,hi,q, w,k,q, top[0], top[1], top[2])
        }
        roof(-12f, 3.4f, -1.5f, 0f)
        roof(-12f, 3.4f, 0f, 1.5f)
        roof(-12f, 12f, -12f, -1.5f)
        roof(-12f, 12f, 1.5f, 12f)

        // Široký šíp na obou sklonech střechy dobře vynikne i při přeletu shora.
        for (s in -1..1 step 2) {
            val v = s*11.45f
            val tip = s*1.65f
            val a = if (s > 0) tip else v
            val b = if (s > 0) v else tip
            val u = if (s > 0) 5.7f else -.9f
            val w = if (s > 0) -.9f else 5.7f
            for (i in 0..1) {
                val c = if (i == 0) paint else ivory
                val off = if (i == 0) 0f else -4.55f
                val width = if (i == 0) 4f else .78f
                val h = height(a)+.055f
                val k = height(b)+.055f
                m.quad(px(u+off-width),h,pz(a), px(w+off-width),k,pz(b),
                    px(w+off),k,pz(b), px(u+off),h,pz(a), c[0], c[1], c[2])
            }
        }
    }
}
