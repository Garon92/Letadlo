package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** Kamenný viadukt příčně přes údolí. Světlost klenby pro průlet je shodná s její sítí. */
internal object AlpineRail {
    const val Z = -6140f
    const val TRACK = 354f
    const val HALF_DEPTH = 6f
    const val SPAN = 132f
    const val WEST = -990f
    const val EAST = 726f
    const val TRAIN_SPEED = 28f
    const val TRAIN_HALF = 44f
    const val MEET_TIME = 7.5f
    private const val SPRING = 284f
    private const val RADIUS = 58f
    private const val SEGMENTS = 18
    private const val BASE = 160f
    private const val DECK = 350f
    private const val LIP = TRACK + 0.9f
    private const val STONE = 2f
    private const val BALLAST = 3f
    private const val ANGLE = PI / SEGMENTS
    private val apothem = RADIUS * cos(ANGLE * 0.5).toFloat()
    private val nx = FloatArray(SEGMENTS / 2) { cos((it + 0.5) * ANGLE).toFloat() }
    private val ny = FloatArray(SEGMENTS / 2) { sin((it + 0.5) * ANGLE).toFloat() }

    // Přesun na začátek trati proběhne v tunelu, když obě konečné skrývají celou soupravu.
    fun trainX(time: Float) = (1130f + (time - MEET_TIME) * TRAIN_SPEED) % 2040f - 1130f

    fun distance(f: FlightModel): Float {
        val dz = f.z - Z
        if (abs(dz) > 250f) return Float.POSITIVE_INFINITY
        val dx = (abs(f.x - trainX(f.totalTime)) - TRAIN_HALF).coerceAtLeast(0f)
        val dy = f.y - (TRACK + 2f)
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun hitTrain(x: Float, y: Float, z: Float, r: Float, time: Float): Boolean {
        val dz = (abs(z - Z) - 1.56f).coerceAtLeast(0f)
        if (dz > r || y > TRACK + 4.15f + r || y < TRACK - r) return false
        val dy = y - y.coerceIn(TRACK, TRACK + 4.15f)
        val dx = (abs(x - trainX(time)) - TRAIN_HALF).coerceAtLeast(0f)
        return dx * dx + dy * dy + dz * dz <= r * r
    }

    /** Kolmá vzdálenost od stěn a devíti rovin bližší poloviny každé valené klenby. */
    fun opening(x: Float, y: Float, r: Float = 0f): Boolean {
        if (x <= WEST || x >= EAST || y < BASE || y + r >= SPRING + RADIUS) return false
        val u = abs(x - SPAN * round(x / SPAN))
        if (u + r >= RADIUS) return false
        val v = y - SPRING
        if (v <= 0f) return true
        for (i in nx.indices) if (nx[i] * u + ny[i] * v + r >= apothem) return false
        return true
    }

    /** Zadní kamera musí projít pod klenbou spolu s letadlem i při nízké rezervě nad trupem. */
    fun cameraY(x: Float, y: Float, z: Float, target: Float): Float {
        val depth = abs(z - Z)
        if (depth > 125f || y >= SPRING + RADIUS || target < SPRING || target <= y ||
            x <= WEST || x >= EAST) return target
        val u = abs(x - SPAN * round(x / SPAN))
        var limit = SPRING + RADIUS
        for (i in nx.indices) limit = minOf(limit, SPRING + (apothem - nx[i] * u - 2f) / ny[i])
        if (target <= limit) return target
        return World.lerp(maxOf(y, limit), target, World.smoothstep(HALF_DEPTH + 3f, 125f, depth))
    }

    fun hit(x: Float, y: Float, z: Float, r: Float): Boolean {
        if (abs(z - Z) > HALF_DEPTH + r || y < BASE - r || x < WEST - 8f - r || x > EAST + 8f + r) return false
        if (RailMouth.hit(x, y, z, r)) return true
        if (y > LIP + r) return false
        if (y - r > TRACK) return abs(z - Z) >= HALF_DEPTH - 0.65f - r
        return !opening(x, y, r)
    }

    fun mesh(): MeshData = MeshBuilder(7000, 10500).apply {
        RailMouth.addTo(this)
        // Každé pole má podhled, čela s kamenným lemem a tmavší výplň mezi obloukem a římsou.
        for (i in -7..5) arch(i * SPAN)
        for (i in 0..13) {
            val x = WEST + SPAN * i
            box(x - 8f, BASE, Z - HALF_DEPTH, x + 8f, SPRING, Z + HALF_DEPTH,
                .70f, .56f, .45f, STONE, bottom = false)
            box(x - 4f, SPRING, Z - HALF_DEPTH, x + 4f, DECK, Z + HALF_DEPTH,
                .70f, .56f, .45f, STONE, bottom = false)
            for (s in -1..1 step 2) {
                val z = Z + s * HALF_DEPTH
                // Římsy a zapuštěné svislé pásy opticky rozčlení dlouhé pilíře.
                strip(x - 8f, x + 8f, SPRING - 2f, SPRING, z + s * .14f, s, .92f, .81f, .68f)
                strip(x - 4.5f, x + 4.5f, BASE, SPRING - 2f, z + s * .11f, s, .58f, .46f, .39f, STONE)
                strip(x - 8f, x + 8f, DECK - 3f, DECK, z + s * .12f, s, .63f, .49f, .41f)
            }
        }
        val l = WEST - 8f
        val h = EAST + 8f
        box(l, DECK, Z - 6f, h, TRACK - .80f, Z + 6f, .89f, .80f, .69f, bottom = false)
        val bed = TRACK - .28f
        quad(l, bed, Z + 6f, h, bed, Z + 6f, h, bed, Z - 6f, l, bed, Z - 6f, .32f, .31f, .30f, BALLAST)
        for (s in -1..1 step 2) {
            strip(l, h, TRACK - .80f, bed, Z + 6f * s, s, .28f, .27f, .27f)
        }
        for (s in -1..1 step 2) {
            val rail = Z + .775f * s
            box(l, TRACK - .28f, rail - .10f, h, TRACK, rail + .10f, .54f, .56f, .6f, bottom = false)
            val curb = Z + 5.675f * s
            box(l, TRACK - .28f, curb - .325f, h, LIP, curb + .325f, .39f, .27f, .19f, bottom = false)
            for (i in -14..10) {
                val x = i * (SPAN * .5f)
                val z = Z + 6.05f * s
                strip(x - 1.65f, x + 1.65f, DECK + 1f, DECK + 2.5f, z, s, 1f, .62f, .22f, .05f)
            }
        }
    }.build()

    private fun MeshBuilder.arch(x: Float) {
        for (i in 0 until SEGMENTS) {
            val a = i * ANGLE
            val b = a + ANGLE
            val x0 = x - RADIUS * cos(a).toFloat()
            val x1 = x - RADIUS * cos(b).toFloat()
            val y0 = SPRING + RADIUS * sin(a).toFloat()
            val y1 = SPRING + RADIUS * sin(b).toFloat()
            val depth = 4f
            val high0 = y0 + depth * sin(a).toFloat()
            val high1 = y1 + depth * sin(b).toFloat()
            val u = x0 - depth * cos(a).toFloat()
            val v = x1 - depth * cos(b).toFloat()
            val tone = if (i == 8 || i == 9) 1.09f else if (i % 2 == 0) 1f else .91f
            quad(x0, y0, Z - HALF_DEPTH, x1, y1, Z - HALF_DEPTH,
                x1, y1, Z + HALF_DEPTH, x0, y0, Z + HALF_DEPTH,
                .54f * tone, .42f * tone, .36f * tone)
            for (s in -1..1 step 2) {
                val z = Z + s * HALF_DEPTH
                if (s > 0) {
                    quad(x0, y0, z, x1, y1, z, v, high1, z, u, high0, z,
                        .9f * tone, .79f * tone, .65f * tone)
                    quad(u, high0, z, v, high1, z, v, DECK, z, u, DECK, z, .70f, .56f, .45f, STONE)
                } else {
                    quad(x1, y1, z, x0, y0, z, u, high0, z, v, high1, z,
                        .9f * tone, .79f * tone, .65f * tone)
                    quad(v, high1, z, u, high0, z, u, DECK, z, v, DECK, z, .70f, .56f, .45f, STONE)
                }
            }
        }
    }

    private fun MeshBuilder.strip(a: Float, b: Float, low: Float, high: Float,
                                  z: Float, sign: Int, r: Float, g: Float, blue: Float, alpha: Float = 1f) {
        val x0 = if (sign > 0) a else b
        val x1 = if (sign > 0) b else a
        quad(x0, low, z, x1, low, z, x1, high, z, x0, high, z, r, g, blue, alpha)
    }
}
