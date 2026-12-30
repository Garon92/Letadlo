package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal class PropellerMesh(val mesh: MeshData, val hubStart: Int)

/** Otáčející se díl (vrtule, rotor) – síť je postavená s osou otáčení Z. */
class RotorSpec internal constructor(
    blade: PropellerMesh,
    val x: Float, val y: Float, val z: Float,
    /** 'z' = vrtule (osa podél trupu), 'y' = hlavní rotor, 'x' = ocasní rotor. */
    val axis: Char,
    val speed: Float,
) {
    val mesh = blade.mesh
    internal val hubStart = blade.hubStart
}

/**
 * Nízkopolygonové modely všech letadel. Nos míří do -Z, Y nahoru, X doprava,
 * spodek kol leží ve výšce -gearHeight. Materiál určuje alfa (pod 0,9 světlo, 0,94 sklo, 0,98 kov, 1 lak).
 */
object AircraftMeshes {

    private val WHITE = floatArrayOf(.96f, .97f, 1f)
    private val RED = floatArrayOf(.96f, .09f, .12f)
    private val GOLD = floatArrayOf(1f, .69f, .09f)
    private val NAVY = floatArrayOf(.056f, .105f, .20f)
    private val GLASS = floatArrayOf(.062f, .18f, .28f, .94f)
    private val DARK = floatArrayOf(.063f, .076f, .10f)
    private val METAL = floatArrayOf(.62f, .70f, .78f, .98f)
    private val NAV_RED = floatArrayOf(1f, 0.15f, 0.1f, 0.7f)
    private val NAV_GREEN = floatArrayOf(0.15f, 1f, 0.3f, 0.7f)

    // ------------------------------------------------------------------ veřejné API

    fun body(type: AircraftType, floats: Boolean = false): MeshData = when (type) {
        AircraftType.GLIDER -> GliderMesh.body()
        AircraftType.SPORT -> sport(floats)
        AircraftType.FIGHTER -> fighter()
        AircraftType.AIRLINER -> airliner()
        AircraftType.HELICOPTER -> helicopter()
        AircraftType.BOMBER -> bomber()
        AircraftType.AIRSHIP -> airship(false)
        AircraftType.DRONE -> drone()
    }

    /** Zatahovací podvozek. Vysunutá kola stojí přesně na povrchu dráhy. */
    fun gear(type: AircraftType): MeshData? {
        val y = -type.gearHeight
        val mb = MeshBuilder(1024)
        when (type) {
            AircraftType.FIGHTER -> {
                mb.wheel(0f, -5.2f, y, -.34f, .3f, .11f)
                for (s in -1..1 step 2) mb.wheel(s * 1.4f, 1.6f, y, -.08f, .38f, .15f)
            }
            AircraftType.AIRLINER -> {
                mb.wheel(0f, -15f, y, -1.6f, .4f, .15f)
                for (s in -1..1 step 2) for (d in -1..1 step 2) {
                    mb.wheel(s * 3f + d * .24f, 1f, y, -1.05f, .53f, .18f)
                }
            }
            AircraftType.BOMBER -> {
                mb.wheel(0f, -8.6f, y, -1.1f, .4f, .15f)
                for (s in -1..1 step 2) mb.wheel(s * 4.5f, -1.5f, y, -.65f, .55f, .22f)
            }
            else -> return null
        }
        return mb.build()
    }

    /** Pirátská vzducholoď (cíl) – stejný tvar, temně rudý balon, bez svítících oken. */
    fun pirateAirship(): MeshData = airship(true)

    fun rotors(type: AircraftType): List<RotorSpec> = when (type) {
        AircraftType.GLIDER -> emptyList()
        AircraftType.SPORT -> listOf(RotorSpec(propeller(1.05f, 2, 0.18f, DARK), 0f, 0.05f, -3.72f, 'z', 1f))
        AircraftType.FIGHTER, AircraftType.AIRLINER -> emptyList()
        AircraftType.HELICOPTER -> listOf(
            RotorSpec(propeller(5.6f, 4, 0.36f, floatArrayOf(0.15f, 0.15f, 0.16f)), 0f, 2.0f, 0.1f, 'y', 1f),
            RotorSpec(propeller(0.95f, 2, 0.16f, floatArrayOf(0.15f, 0.15f, 0.16f)), 0.28f, 1.15f, 8.75f, 'x', 4.5f),
        )
        AircraftType.DRONE -> {
            val front = propeller(0.13f, 3, 0.036f, floatArrayOf(1f, 0.45f, 0.08f))
            val back = propeller(0.13f, 3, 0.036f, floatArrayOf(0.15f, 0.15f, 0.16f))
            listOf(
                RotorSpec(front, -0.226f, 0.05f, -0.226f, 'y', 1f),
                RotorSpec(front, 0.226f, 0.05f, -0.226f, 'y', -1f),
                RotorSpec(back, -0.226f, 0.05f, 0.226f, 'y', -1f),
                RotorSpec(back, 0.226f, 0.05f, 0.226f, 'y', 1f),
            )
        }
        AircraftType.AIRSHIP -> {
            val wood = floatArrayOf(0.5f, 0.32f, 0.17f)
            val side = propeller(2.3f, 4, 0.55f, wood)
            listOf(
                RotorSpec(side, -6.8f, -9f, 6.6f, 'z', 0.7f),
                RotorSpec(side, 6.8f, -9f, 6.6f, 'z', 0.7f),
                RotorSpec(propeller(3.2f, 4, 0.7f, wood), 0f, 0f, 30.2f, 'z', 0.5f),
            )
        }
        AircraftType.BOMBER -> {
            val p = propeller(1.75f, 3, 0.3f, DARK)
            listOf(
                RotorSpec(p, -9f, -0.2f, -5.45f, 'z', 0.8f),
                RotorSpec(p, -4.5f, -0.2f, -5.45f, 'z', 0.8f),
                RotorSpec(p, 4.5f, -0.2f, -5.45f, 'z', 0.8f),
                RotorSpec(p, 9f, -0.2f, -5.45f, 'z', 0.8f),
            )
        }
    }

    /** Poloha očí pilota v souřadnicích letadla. */
    fun eye(type: AircraftType): FloatArray = when (type) {
        AircraftType.GLIDER -> floatArrayOf(0f, .60f, -1.05f)
        AircraftType.SPORT -> floatArrayOf(0f, 1.0f, -0.55f)
        AircraftType.FIGHTER -> floatArrayOf(0f, 1.18f, -3.55f)
        AircraftType.AIRLINER -> floatArrayOf(-0.55f, 0.95f, -16.6f)
        AircraftType.HELICOPTER -> floatArrayOf(-0.45f, 0.8f, -1.6f)
        // u čelního skla: hřbet trupu před pilotem zůstane celý pod hranou palubní desky
        AircraftType.BOMBER -> floatArrayOf(-0.3f, 1.98f, -7.6f)
        // vzducholoď: na přídi gondoly, co nejdál pod balonem
        AircraftType.AIRSHIP -> floatArrayOf(0f, -9.0f, -10.6f)
        AircraftType.DRONE -> floatArrayOf(0f, 0.04f, -0.17f)
    }

    /** Plochý obrys pro stín (y = 0). */
    fun shadow(type: AircraftType, floats: Boolean = false): MeshData {
        val mb = MeshBuilder(32)
        fun rect(x0: Float, z0: Float, x1: Float, z1: Float) =
            mb.quad(x0, 0f, z1, x1, 0f, z1, x1, 0f, z0, x0, 0f, z0, 0f, 0f, 0f)
        when (type) {
            AircraftType.GLIDER -> {
                rect(-9f, -.34f, 9f, .38f)
                rect(-.35f, -2.65f, .35f, 1f)
                rect(-.13f, .85f, .13f, 4.65f)
                rect(-1.55f, 4.22f, 1.55f, 4.72f)
            }
            AircraftType.SPORT -> {
                rect(-5.2f, -0.9f, 5.2f, 0.2f); rect(-0.6f, -3.7f, 0.6f, 3.9f); rect(-1.9f, 3.2f, 1.9f, 3.9f)
                if (floats) SportFloats.addShadow(mb)
            }
            AircraftType.FIGHTER -> {
                mb.quad(-0.9f, 0f, 4.8f, 0.9f, 0f, 4.8f, 5f, 0f, 4.6f, -5f, 0f, 4.6f, 0f, 0f, 0f)
                mb.triangle(0.9f, 0f, -2.5f, 0.9f, 0f, 4.8f, 5f, 0f, 4.6f, 0f, 0f, 0f)
                mb.triangle(-0.9f, 0f, -2.5f, -5f, 0f, 4.6f, -0.9f, 0f, 4.8f, 0f, 0f, 0f)
                rect(-1f, -8f, 1f, 7.5f); rect(-2.9f, 6.2f, 2.9f, 7.3f)
            }
            AircraftType.AIRLINER -> {
                rect(-2f, -19.5f, 2f, 20f)
                mb.quad(-17f, 0f, 6.5f, 17f, 0f, 6.5f, 17f, 0f, 4.5f, -17f, 0f, 4.5f, 0f, 0f, 0f)
                mb.quad(-1.8f, 0f, 4f, 1.8f, 0f, 4f, 17f, 0f, 4.5f, -17f, 0f, 4.5f, 0f, 0f, 0f)
                mb.quad(-1.8f, 0f, -4f, 1.8f, 0f, -4f, 1.8f, 0f, 4f, -1.8f, 0f, 4f, 0f, 0f, 0f)
                mb.triangle(1.8f, 0f, -4f, 17f, 0f, 4.5f, 1.8f, 0f, 4f, 0f, 0f, 0f)
                mb.triangle(-1.8f, 0f, -4f, -1.8f, 0f, 4f, -17f, 0f, 4.5f, 0f, 0f, 0f)
                rect(-6.5f, 15f, 6.5f, 19.5f)
            }
            AircraftType.HELICOPTER -> {
                // Měkký průsvitný kotouč rotoru, výraznější trup, ocasní nosník a stabilizátor.
                val hub = mb.vertex(0f, 0f, 0.1f, 0f, 1f, 0f, 0f, 0f, 0f, 0.53f)
                val n = 24
                for (k in 0 until n) {
                    val a = k * (2f * PI.toFloat() / n)
                    mb.vertex(kotlin.math.cos(a) * 6.5f, 0f, 0.1f + sin(a) * 6.5f,
                        0f, 1f, 0f, 0f, 0f, 0f, 0.015f)
                }
                for (k in 0 until n) mb.tri(hub, hub + 1 + (k + 1) % n, hub + 1 + k)
                mb.quad(-1.15f, 0f, 1.65f, 1.15f, 0f, 1.65f, 1.05f, 0f, -2.35f, -1.05f, 0f, -2.35f, 0f, 0f, 0f)
                mb.quad(-1.05f, 0f, -2.35f, 1.05f, 0f, -2.35f, 0.51f, 0f, -3.6f, -0.51f, 0f, -3.6f, 0f, 0f, 0f)
                mb.quad(-0.25f, 0f, 4f, 0.25f, 0f, 4f, 1.15f, 0f, 1.65f, -1.15f, 0f, 1.65f, 0f, 0f, 0f)
                rect(-0.25f, 4f, 0.25f, 9.2f)
                rect(-1.75f, 7.1f, 1.75f, 7.65f)
            }
            AircraftType.BOMBER -> {
                rect(-16f, -3.5f, 16f, 1.5f); rect(-1.3f, -11.5f, 1.3f, 12f); rect(-6f, 9.5f, 6f, 12f)
            }
            AircraftType.DRONE -> {
                mb.quad(-0.3f, 0f, 0.3f, -0.26f, 0f, 0.34f, 0.3f, 0f, -0.3f, 0.26f, 0f, -0.34f, 0f, 0f, 0f)
                mb.quad(0.26f, 0f, 0.34f, 0.3f, 0f, 0.3f, -0.26f, 0f, -0.34f, -0.3f, 0f, -0.3f, 0f, 0f, 0f)
            }
            AircraftType.AIRSHIP -> {
                rect(-5f, -24f, 5f, 26f); rect(-7.5f, -16f, 7.5f, 16f); rect(-8.3f, -6f, 8.3f, 8f)
                rect(-13f, 19f, 13f, 27f)
            }
        }
        return mb.build()
    }

    // ------------------------------------------------------------------ pomocné tvary

    private fun propeller(radius: Float, blades: Int, chord: Float, c: FloatArray): PropellerMesh {
        val mb = MeshBuilder(384)
        val hub = minOf(radius * .15f, chord * .72f)
        val depth = .10f * chord
        for (i in 0 until blades) {
            val a = (2 * PI * i / blades).toFloat()
            val dx = cos(a)
            val dy = sin(a)
            fun x(r: Float, t: Float) = dx * radius * r - dy * chord * t
            fun y(r: Float, t: Float) = dy * radius * r + dx * chord * t
            fun blade(r0: Float, r1: Float, w0: Float, w1: Float, t0: Float, t1: Float, paint: FloatArray) {
                val a0 = t0 - w0
                val b0 = t0 + w0
                val a1 = t1 - w1
                val b1 = t1 + w1
                mb.hexa8(
                    x(r0, a0), y(r0, a0), -depth, x(r1, a1), y(r1, a1), -depth,
                    x(r1, a1), y(r1, a1), depth, x(r0, a0), y(r0, a0), depth,
                    x(r0, b0), y(r0, b0), -depth, x(r1, b1), y(r1, b1), -depth,
                    x(r1, b1), y(r1, b1), depth, x(r0, b0), y(r0, b0), depth,
                    paint[0], paint[1], paint[2],
                )
            }
            blade(.06f, .34f, .23f, .53f, 0f, 0f, c)
            blade(.34f, .88f, .53f, .4f, 0f, .23f, c)
            blade(.88f, 1f, .4f, .23f, .23f, .44f, if (radius < .2f) WHITE else GOLD)
        }
        val hubStart = mb.indexCount
        mb.loftZ(arrayOf(
            floatArrayOf(-hub, .55f * hub, .55f * hub, 0f),
            floatArrayOf(-depth, hub, hub, 0f),
            floatArrayOf(hub * .68f, .7f * hub, .7f * hub, 0f),
        ), 10) { seg, _ -> if (seg == 0) METAL else DARK }
        return PropellerMesh(mb.build(), hubStart)
    }

    private fun disc(mb: MeshBuilder, cx: Float, cy: Float, z: Float, r: Float, cr: Float, cg: Float, cb: Float, a: Float) {
        for (k in 0 until 6) {
            val a0 = (k * PI / 3).toFloat()
            val a1 = ((k + 1) * PI / 3).toFloat()
            mb.triangle(cx, cy, z, cx + kotlin.math.cos(a0) * r, cy + sin(a0) * r, z,
                cx + kotlin.math.cos(a1) * r, cy + sin(a1) * r, z, cr, cg, cb, a)
        }
    }

    private fun light(mb: MeshBuilder, x: Float, y: Float, z: Float, c: FloatArray) {
        mb.loftZ(arrayOf(
            floatArrayOf(z - .18f, .046f, .041f, y),
            floatArrayOf(z - .06f, .097f, .076f, y),
            floatArrayOf(z + .18f, .074f, .065f, y),
        ), 6, x) { _, _ -> c }
    }

    private fun box(mb: MeshBuilder, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, c: FloatArray) =
        mb.box(x0, y0, z0, x1, y1, z1, c[0], c[1], c[2], if (c.size > 3) c[3] else 1f, c[0], c[1], c[2])

    /** Plášť motoru, leštěný prstenec sání a tmavý výstup. */
    private fun engine(
        mb: MeshBuilder, x: Float, y: Float, z0: Float, z1: Float,
        r0: Float, r1: Float, c: FloatArray, fan: Boolean,
    ) {
        val st = arrayOf(
            floatArrayOf(z0, r0 * .88f, r0 * .88f, y),
            floatArrayOf(z0 + r0 * .16f, r0, r0, y),
            floatArrayOf(z0 + r0 * .64f, r0 * 1.05f, r0 * 1.05f, y),
            floatArrayOf(z1 - .5f, r1 * 1.18f, r1 * 1.18f, y),
            floatArrayOf(z1, r1, r1, y),
        )
        mb.loftZ(st, 12, cx = x) { seg, _ ->
            when (seg) {
                -1, st.size -> DARK
                0, 3 -> METAL
                1 -> if (fan) c else GOLD
                else -> c
            }
        }
        if (fan) {
            mb.loftZ(arrayOf(floatArrayOf(z0 - .20f, .16f, .16f, y), floatArrayOf(z0, .28f, .28f, y)), 8, x) { _, _ -> METAL }
            for (i in 0 until 12) {
                mb.bladeZ((i * PI / 6).toFloat(), .25f, r0 * .8f, .1f, .04f, .25f, .29f, .35f, z0 - .04f, x, y)
            }
        }
    }

    // ------------------------------------------------------------------ sportovní

    private fun sport(floats: Boolean): MeshData {
        val mb = MeshBuilder(if (floats) 5376 else 3072)
        val st = arrayOf(
            floatArrayOf(-3.62f, .29f, .29f, .05f),
            floatArrayOf(-3.38f, .54f, .5f, .045f),
            floatArrayOf(-3.24f, .58f, .58f, .06f),
            floatArrayOf(-2.20f, .62f, .68f, .08f),
            floatArrayOf(-.50f, .62f, .72f, .12f),
            floatArrayOf(1f, .5f, .56f, .14f),
            floatArrayOf(2.8f, .25f, .33f, .24f),
            floatArrayOf(4.05f, .08f, .15f, .32f),
        )
        mb.loftZ(st, 16) { seg, ang ->
            val h = sin(ang)
            when {
                seg == 1 -> NAVY
                seg <= 2 || seg >= 6 -> RED
                h < -.8f -> NAVY
                h > .87f -> if (seg == 3) NAVY else RED
                abs(h) < .3f || (h > 0 && h < .6f && seg == 5) -> RED
                else -> WHITE
            }
        }
        // Kapkovitý překryt s tenkým rámem mezi čelním sklem a kabinou.
        mb.loftZ(arrayOf(
            floatArrayOf(-1.75f, .34f, .22f, .57f),
            floatArrayOf(-.93f, .51f, .54f, .76f),
            floatArrayOf(-.85f, .52f, .56f, .76f),
            floatArrayOf(-.12f, .51f, .59f, .76f),
            floatArrayOf(.64f, .43f, .41f, .68f),
            floatArrayOf(1.44f, .29f, .13f, .53f),
        ), 12) { k, angle ->
            when {
                k == 1 -> WHITE
                k >= 4 -> RED
                sin(angle) < -.25f -> NAVY
                else -> GLASS
            }
        }
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            mb.wing(s,
                Rib(.38f, -.24f, -1.17f, .61f, .14f, WHITE),
                Rib(2.8f, -.11f, -1.08f, .48f, .11f, NAVY),
                Rib(3.07f, -.09f, -1.07f, .47f, .105f, WHITE),
                Rib(3.23f, -.08f, -1.06f, .46f, .102f, RED),
                Rib(3.62f, -.05f, -1.04f, .43f, .1f, WHITE),
                Rib(4.48f, .01f, -1f, .34f, .086f, RED),
                Rib(5.1f, .055f, -.84f, .21f, .065f, RED),
                Rib(5.32f, .09f, -.62f, .06f, .041f, RED), edge = RED)
            mb.wing(s,
                Rib(0f, .32f, 3f, 4.04f, .084f, WHITE),
                Rib(1.17f, .38f, 3.13f, 4.02f, .063f, NAVY),
                Rib(1.36f, .395f, 3.15f, 4.01f, .06f, WHITE),
                Rib(1.58f, .41f, 3.21f, 4f, .055f, RED),
                Rib(1.99f, .45f, 3.45f, 3.92f, .034f, RED))
            light(mb, s * 5.3f, .06f, -.4f, if (side > 0) NAV_GREEN else NAV_RED)
            if (floats) continue
            val x = s * 1.35f
            mb.wheel(x, -.65f, -AircraftType.SPORT.gearHeight, -.19f, .28f, .11f)
            // Laminátové kryty hlavního podvozku.
            mb.loftZ(arrayOf(
                floatArrayOf(-1.06f, .04f, .06f, -1.28f),
                floatArrayOf(-.79f, .18f, .21f, -1.24f),
                floatArrayOf(-.48f, .17f, .18f, -1.22f),
                floatArrayOf(-.03f, .025f, .045f, -1.27f),
            ), 8, x) { _, a -> if (sin(a) > .3f) WHITE else RED }
        }
        mb.wing(1f,
            Rib(0f, .32f, 2.45f, 4.08f, .116f, RED),
            Rib(0f, 1.02f, 3.18f, 4.15f, .086f, WHITE),
            Rib(0f, 1.23f, 3.31f, 4.15f, .078f, NAVY),
            Rib(0f, 1.45f, 3.42f, 4.15f, .066f, RED),
            Rib(0f, 1.87f, 3.68f, 4.1f, .042f, RED))
        if (floats) SportFloats.addTo(mb)
        else mb.wheel(0f, -2.55f, -AircraftType.SPORT.gearHeight, -.3f, .245f, .095f)
        return mb.build()
    }

    // ------------------------------------------------------------------ stíhačka

    private fun fighter(): MeshData {
        val mb = MeshBuilder(2048)
        val body = floatArrayOf(.36f, .46f, .59f)
        val dark = floatArrayOf(.17f, .23f, .31f)
        val ice = floatArrayOf(.52f, .82f, .94f)
        val st = arrayOf(
            floatArrayOf(-8f, .05f, .05f, 0f),
            floatArrayOf(-6.5f, .42f, .4f, .05f),
            floatArrayOf(-4.5f, .72f, .66f, .15f),
            floatArrayOf(-2f, .95f, .82f, .15f),
            floatArrayOf(2f, 1.05f, .8f, .10f),
            floatArrayOf(5.5f, .95f, .70f, .05f),
            floatArrayOf(7.2f, .68f, .60f, .05f),
        )
        mb.loftZ(st, 12, capBack = false) { seg, ang ->
            when {
                seg <= 0 || sin(ang) > .74f -> NAVY
                seg > 4 -> METAL
                sin(ang) < -.6f -> dark
                else -> body
            }
        }
        mb.loftZ(arrayOf(
            floatArrayOf(-5.3f, .22f, .24f, .48f),
            floatArrayOf(-4f, .51f, .57f, .92f),
            floatArrayOf(-3.9f, .52f, .58f, .92f),
            floatArrayOf(-3.2f, .53f, .63f, .96f),
            floatArrayOf(-2.1f, .48f, .53f, .91f),
            floatArrayOf(-1.2f, .42f, .31f, .89f),
            floatArrayOf(2f, .32f, .17f, .83f),
        ), 12) { seg, a -> if (seg == 1 || seg > 3 || sin(a) < -.3f) NAVY else GLASS }
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            mb.loftZ(arrayOf(
                floatArrayOf(-3.25f, .35f, .36f, -.08f),
                floatArrayOf(-3.08f, .41f, .41f, -.08f),
                floatArrayOf(-.45f, .58f, .52f, -.09f),
                floatArrayOf(3.47f, .53f, .46f, -.06f),
                floatArrayOf(5.92f, .13f, .17f, -.015f),
            ), 8, s * 1.02f) { k, a -> if (k < 0) DARK else if (k == 0) METAL else if (sin(a) < .2f) dark else body }
            mb.wing(s,
                Rib(.68f, .01f, -3.76f, 5.09f, .24f, dark),
                Rib(1.8f, -.04f, -1.89f, 4.98f, .15f, body),
                Rib(3.5f, -.10f, .79f, 4.83f, .095f, ice),
                Rib(3.73f, -.11f, 1.17f, 4.78f, .09f, NAVY),
                Rib(4.58f, -.13f, 2.47f, 4.7f, .061f, GOLD),
                Rib(5f, -.15f, 3.1f, 4.6f, .049f, GOLD), edge = METAL)
            mb.wing(s,
                Rib(.58f, .05f, 4.79f, 7.24f, .12f, body),
                Rib(2.45f, -.12f, 6.03f, 7.43f, .061f, NAVY),
                Rib(2.94f, -.17f, 6.37f, 7.48f, .042f, NAVY))
            // Dvojice odkloněných ploutví je dobře čitelná i přímo zezadu.
            mb.wing(s,
                Rib(.83f, .19f, 2.59f, 6.38f, .132f, NAVY),
                Rib(1.42f, 1.84f, 4.36f, 6.61f, .097f, ice),
                Rib(1.5f, 2.05f, 4.56f, 6.65f, .085f, NAVY),
                Rib(1.77f, 2.76f, 5.37f, 6.76f, .067f, GOLD),
                Rib(1.87f, 3.01f, 5.66f, 6.79f, .052f, GOLD))
            light(mb, s * 5f, -.15f, 4.2f, if (side > 0) NAV_GREEN else NAV_RED)
        }
        // tryska a plamen přídavného spalování
        val nozzle = arrayOf(
            floatArrayOf(7.2f, 0.62f, 0.56f, 0.05f),
            floatArrayOf(7.9f, 0.55f, 0.52f, 0.05f),
        )
        mb.loftZ(nozzle, 16, capFront = false) { seg, a ->
            if (seg >= nozzle.size) DARK else if (cos(a * 8) > 0f) dark else METAL
        }
        // Proměnlivý plamen za tryskou vykresluje renderer, zde jen žhavé jádro.
        disc(mb, 0f, .05f, 7.93f, .43f, 1f, .42f, .14f, .7f)
        return mb.build()
    }

    // ------------------------------------------------------------------ dopravní

    internal fun airliner(panels: AirlinerPanels = AirlinerPanels()): MeshData {
        val mb = MeshBuilder(4608)
        val wing = floatArrayOf(.83f, .88f, .95f)
        val blue = floatArrayOf(.065f, .31f, .78f)
        val aqua = floatArrayOf(.10f, .82f, .83f)
        val st = arrayOf(
            floatArrayOf(-19.6f, .12f, .12f, .16f),
            floatArrayOf(-19.26f, .81f, .65f, .11f),
            floatArrayOf(-18.6f, 1.24f, 1.06f, .12f),
            floatArrayOf(-17.46f, 1.63f, 1.63f, .12f),
            floatArrayOf(-16.5f, 1.85f, 1.95f, .12f),
            floatArrayOf(-13f, 2f, 2.05f, .1f),
            floatArrayOf(10f, 2f, 2.05f, .1f),
            floatArrayOf(15f, 1.6f, 1.6f, .6f),
            floatArrayOf(19f, .6f, .6f, 1.4f),
            floatArrayOf(20.2f, .15f, .2f, 1.6f),
        )
        mb.loftZ(st, 16) { seg, ang ->
            val h = sin(ang)
            when {
                seg in 2..3 && h > .18f && (h < .6f || seg == 2 && h < .8f) -> GLASS
                seg in 4..7 && h > -.5f && h < -.1f -> blue
                seg in 5..7 && h < -.5f -> NAVY
                seg >= 8 -> blue
                else -> WHITE
            }
        }
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            // Jednotlivá okna na plochém pásu trupu, místo souvislé tmavé čáry.
            val wx = s * 1.973f
            for (i in 0..31) {
                val z = -12.56f + i * .71f
                val door = i == 1 || i == 20 || i == 30
                val bottom = if (door) -.25f else .04f
                val half = if (door) .29f else .18f
                val p = if (door) wing else GLASS
                mb.quad(wx, bottom, z + s * half, wx, bottom, z - s * half,
                    wx, .44f, z - s * half, wx, .44f, z + s * half,
                    p[0], p[1], p[2], if (door) 1f else .94f)
            }
            mb.wing(s,
                Rib(1.34f, -1.17f, -4.46f, 4.68f, .48f, wing),
                Rib(6.6f, -.67f, -1.5f, 4.83f, .31f, wing),
                Rib(13.13f, -.04f, 2.26f, 5.85f, .19f, aqua),
                Rib(13.61f, .01f, 2.55f, 5.92f, .18f, WHITE),
                Rib(14.53f, .11f, 3.06f, 6.07f, .167f, blue),
                Rib(16.32f, .38f, 4.21f, 6.46f, .13f, blue),
                Rib(17f, .52f, 4.64f, 6.57f, .11f, blue),
                Rib(17.54f, 1.21f, 5.32f, 6.67f, .088f, aqua),
                Rib(17.67f, 1.63f, 5.58f, 6.73f, .072f, blue),
                Rib(17.83f, 2.38f, 6.13f, 6.8f, .054f, blue), edge = METAL) { i, a, b ->
                panels.span(mb, s, i, a, b, wing)
            }
            // Závěs motoru napojený na spodní stranu náběžné hrany.
            val x = s * 7f
            mb.hexa8(
                x - .24f, -1.49f, -4.8f, x + .24f, -1.49f, -4.8f,
                x + .24f, -1.49f, -1.52f, x - .24f, -1.49f, -1.52f,
                x - .16f, -.66f, -1.42f, x + .16f, -.66f, -1.42f,
                x + .16f, -.66f, 1.41f, x - .16f, -.66f, 1.41f,
                wing[0], wing[1], wing[2],
            )
            engine(mb, x, -2.1f, -6.4f, -1.32f, 1.13f, .82f, blue, true)
            mb.wing(s,
                Rib(.6f, 1.2f, 14.66f, 18.5f, .19f, wing),
                Rib(5.76f, 1.86f, 17.45f, 19.44f, .10f, aqua),
                Rib(5.98f, 1.89f, 17.56f, 19.49f, .09f, blue),
                Rib(6.74f, 1.99f, 18.2f, 19.58f, .056f, blue), edge = METAL)
            light(mb, s * 17.1f, .64f, 5.6f, if (side > 0) NAV_GREEN else NAV_RED)
        }
        mb.wing(1f,
            Rib(0f, 1.52f, 11.67f, 19.47f, .37f, blue),
            Rib(0f, 3.74f, 14.22f, 19.97f, .29f, NAVY),
            Rib(0f, 5.81f, 15.88f, 20.25f, .23f, aqua),
            Rib(0f, 7.07f, 16.86f, 20.4f, .18f, WHITE),
            Rib(0f, 7.58f, 17.25f, 20.46f, .16f, blue),
            Rib(0f, 9.48f, 18.82f, 20.67f, .09f, blue))
        return panels.finish(mb)
    }

    // ------------------------------------------------------------------ vrtulník

    private fun helicopter(): MeshData {
        val mb = MeshBuilder(3584)
        val st = arrayOf(
            floatArrayOf(-3.2f, .25f, .3f, .15f),
            floatArrayOf(-2.87f, .71f, .67f, .18f),
            floatArrayOf(-2.39f, .95f, .98f, .2f),
            floatArrayOf(-1f, 1.09f, 1.15f, .25f),
            floatArrayOf(-.84f, 1.1f, 1.16f, .25f),
            floatArrayOf(.67f, 1.09f, 1.15f, .26f),
            floatArrayOf(1.34f, 1.01f, 1.1f, .3f),
            floatArrayOf(2.56f, .55f, .65f, .5f),
            floatArrayOf(3.3f, .3f, .35f, .65f),
            floatArrayOf(6.27f, .24f, .26f, .8f),
            floatArrayOf(6.63f, .23f, .24f, .82f),
            floatArrayOf(7f, .21f, .22f, .84f),
            floatArrayOf(7.36f, .2f, .21f, .86f),
            floatArrayOf(8.92f, .14f, .16f, .97f),
        )
        mb.loftZ(st, 16) { seg, ang ->
            val h = sin(ang)
            when {
                seg < 0 -> NAVY
                seg < 2 && h > -.5f -> GLASS
                (seg == 2 || seg == 4) && h > -.18f && h < .83f -> GLASS
                seg == 3 && h > -.18f && h < .83f -> NAVY
                seg in 9..11 -> if (seg == 10) NAVY else GOLD
                seg in 5..6 && h > .18f -> WHITE
                seg < 8 && h < -.8f -> NAVY
                seg < 9 && h < -.17f && h > -.6f -> WHITE
                else -> RED
            }
        }
        mb.wing(1f,
            Rib(0f, .86f, 7.72f, 8.97f, .11f, RED),
            Rib(0f, 1.8f, 8.29f, 9.15f, .082f, WHITE),
            Rib(0f, 2.19f, 8.48f, 9.2f, .071f, RED),
            Rib(0f, 2.54f, 8.68f, 9.25f, .063f, RED))
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            mb.wing(s,
                Rib(.12f, .85f, 7.31f, 7.96f, .078f, WHITE),
                Rib(1.22f, .98f, 7.54f, 8.08f, .05f, RED),
                Rib(1.46f, 1.1f, 7.66f, 8.09f, .035f, RED))
            // Vzpěry lyžin s výztuhou, zaoblené konce nad zemí.
            val x = s * 1.05f
            mb.loftZ(arrayOf(
                floatArrayOf(-2.53f, .055f, .05f, -1.35f),
                floatArrayOf(-2.3f, .075f, .072f, -1.55f),
                floatArrayOf(-1.9f, .09f, .08f, -1.67f),
                floatArrayOf(2.1f, .09f, .08f, -1.67f),
                floatArrayOf(2.35f, .062f, .06f, -1.58f),
            ), 6, x) { i, _ -> if (i == 0) GOLD else NAVY }
            for (z in floatArrayOf(-1.24f, 1.2f)) {
                val root = s * .55f
                mb.hexa8(
                    x - .064f, -1.67f, z - .07f, x + .064f, -1.67f, z - .07f,
                    x + .064f, -1.67f, z + .07f, x - .064f, -1.67f, z + .07f,
                    root - .08f, -.44f, z - .07f, root + .08f, -.44f, z - .07f,
                    root + .08f, -.44f, z + .07f, root - .08f, -.44f, z + .07f, .2f, .24f, .28f,
                )
            }
            // Dvojice kapot na hřbetě s kovovými výstupy.
            mb.loftZ(arrayOf(
                floatArrayOf(-1.06f, .12f, .15f, 1.19f),
                floatArrayOf(-.34f, .37f, .32f, 1.32f),
                floatArrayOf(1.42f, .35f, .31f, 1.31f),
                floatArrayOf(1.89f, .24f, .24f, 1.26f),
                floatArrayOf(2.12f, .21f, .21f, 1.24f),
            ), 10, s * .48f) { i, _ -> if (i == 3) METAL else if (i in 0..2) RED else DARK }
            light(mb, s * 1.04f, .4f, .8f, if (side > 0) NAV_GREEN else NAV_RED)
        }
        mb.cylinderY(0f, 1.29f, .1f, .33f, 1.54f, .23f, 10, .2f, .23f, .27f)
        mb.cylinderY(0f, 1.54f, .1f, .11f, 2f, .11f, 10, .69f, .74f, .76f)
        box(mb, -.02f, 1.1f, 8.68f, .29f, 1.2f, 8.82f, DARK)
        return mb.build()
    }

    // ------------------------------------------------------------------ FPV dron

    /** Závodní kvadrokoptéra (~0,5 m): karbonový X rám, motory, kryt kamery, baterie a LED. */
    private fun drone(): MeshData {
        val mb = MeshBuilder(2944)
        val orange = floatArrayOf(1f, .36f, .042f)
        val graphite = floatArrayOf(.15f, .19f, .23f)
        val cyan = floatArrayOf(.04f, .94f, 1f, .7f)
        val quarter = (PI / 4).toFloat()
        for (s in -1..1 step 2) {
            val a = s * quarter
            mb.obox(0f, -.019f, 0f, .33f, .027f, .022f, a, .065f, .079f, .1f)
            mb.obox(0f, .003f, 0f, .31f, .015f, .007f, a, 1f, .36f, .042f)
            for (end in -1..1 step 2) {
                val x = s * .226f
                val z = end * .226f
                // Pružná patka, vinutí motoru, pouzdro a hřídel.
                mb.cylinderY(x, -.05f, z, .023f, -.02f, .036f, 8, .13f, .16f, .19f)
                mb.cylinderY(x, -.02f, z, .036f, .002f, .036f, 10, 1f, .36f, .042f)
                mb.cylinderY(x, .002f, z, .035f, .021f, .033f, 10, .45f, .5f, .62f)
                mb.cylinderY(x, .021f, z, .033f, .039f, .026f, 10, .095f, .14f, .2f)
                mb.cylinderY(x, .039f, z, .026f, .046f, .012f, 10, 1f, .56f, .08f)
            }
            // Diody na zadních ramenech a antény přijímače.
            val x = s * .12f
            mb.obox(x, -.025f, .12f, .096f, .015f, .009f, s * quarter, .04f, .94f, 1f, .7f)
            mb.obox(s * .036f, .003f, .102f, .081f, .004f, .009f, s * 1.21f, .08f, .1f, .13f, offAlong = .077f * s)
            mb.obox(s * .036f, .003f, .102f, .02f, .006f, .011f, s * 1.21f, 1f, .38f, .04f, offAlong = .149f * s)
        }
        // Karbonová klec s bočnicemi a párem svítících zadních pásů.
        box(mb, -.06f, -.025f, -.12f, .06f, .016f, .12f, graphite)
        for (s in -1..1 step 2) {
            val x = s * .055f
            box(mb, x - .012f, -.027f, -.127f, x + .012f, .034f, .116f, orange)
            box(mb, x - .013f, -.008f, -.112f, x + .013f, .012f, .096f, DARK)
            box(mb, x * .58f - .023f, -.012f, .12f, x * .58f + .023f, .009f, .126f, cyan)
        }
        box(mb, -.052f, .016f, -.092f, .052f, .084f, .082f, GOLD)
        for (z in floatArrayOf(-.049f, .031f)) box(mb, -.054f, .016f, z, .054f, .086f, z + .016f, DARK)
        mb.loftZ(arrayOf(
            floatArrayOf(-.211f, .026f, .026f, .04f),
            floatArrayOf(-.203f, .036f, .036f, .04f),
            floatArrayOf(-.178f, .037f, .037f, .04f),
            floatArrayOf(-.166f, .063f, .062f, .04f),
            floatArrayOf(-.122f, .071f, .066f, .04f),
            floatArrayOf(-.084f, .062f, .055f, .022f),
        ), 12) { k, _ ->
            when (k) {
                -1 -> GLASS
                0 -> METAL
                1 -> DARK
                else -> orange
            }
        }
        return mb.build()
    }

    // ------------------------------------------------------------------ vzducholoď

    private fun airship(pirate: Boolean): MeshData {
        val mb = MeshBuilder(4096)
        val canvasA = if (pirate) floatArrayOf(0.38f, 0.08f, 0.07f) else floatArrayOf(.98f, .85f, .58f)
        val canvasB = if (pirate) floatArrayOf(0.24f, 0.05f, 0.05f) else floatArrayOf(.89f, .66f, .38f)
        val copper = floatArrayOf(.7f, .32f, .14f, .98f)
        val trim = floatArrayOf(.98f, .68f, .22f, .98f)
        val enamel = if (pirate) NAVY else floatArrayOf(.035f, .34f, .36f)
        val brass = floatArrayOf(0.85f, 0.66f, 0.26f)
        val wood = if (pirate) floatArrayOf(0.2f, 0.13f, 0.08f) else floatArrayOf(0.47f, 0.29f, 0.15f)
        val leather = if (pirate) floatArrayOf(0.12f, 0.1f, 0.1f) else floatArrayOf(0.55f, 0.22f, 0.15f)

        // Obal je sešit z podélných klínů, na přídi a zádi jsou kovové koncovky.
        val env = arrayOf(
            floatArrayOf(-28f, 0.4f, 0.4f, 0f),
            floatArrayOf(-26f, 3.6f, 3.6f, 0f),
            floatArrayOf(-22f, 6.2f, 6.2f, 0f),
            floatArrayOf(-15f, 7.8f, 7.8f, 0f),
            floatArrayOf(-5f, 8.3f, 8.3f, 0f),
            floatArrayOf(6f, 8.2f, 8.2f, 0f),
            floatArrayOf(16f, 7f, 7f, 0f),
            floatArrayOf(24f, 4.4f, 4.4f, 0f),
            floatArrayOf(29.5f, 1f, 1f, 0f),
        )
        val sides = if (pirate) 12 else 24
        mb.loftZ(env, sides) { seg, ang ->
            when {
                seg <= 0 || seg >= 7 -> copper
                abs(sin(ang)) < .1f -> enamel
                cos(ang * sides * .5f) < 0f -> canvasB
                else -> canvasA
            }
        }
        // Na vypouklém obalu mají obě hrany každé obruče jiný poloměr.
        for (z in floatArrayOf(-22f, -15f, -5f, 6f, 16f, 24f)) {
            fun band(offset: Float, inset: Float): FloatArray {
                val r = interpRadius(env, z + offset) + inset
                return floatArrayOf(z + offset, r, r, 0f)
            }
            val profile = if (pirate) arrayOf(band(-.35f, .14f), band(.35f, .14f))
            else arrayOf(band(-.42f, .02f), band(-.28f, .19f), band(.28f, .19f), band(.42f, .02f))
            mb.loftZ(profile, sides, capFront = false, capBack = false) { seg, _ ->
                if (pirate || seg == 1) copper else trim
            }
        }
        // Křížové ocasní plochy lemované mosazí.
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            mb.wing(s,
                Rib(2.4f, 0f, 15.1f, 28.1f, .39f, leather),
                Rib(9.2f, 0f, 18.43f, 28.57f, .28f, trim),
                Rib(9.93f, 0f, 18.97f, 28.6f, .25f, enamel),
                Rib(13.55f, 0f, 22.87f, 28.22f, .15f, trim), edge = trim)
            mb.wing(1f,
                Rib(0f, s * 2.4f, 15.1f, 28.1f, .39f, leather),
                Rib(0f, s * 9.2f, 18.43f, 28.57f, .28f, trim),
                Rib(0f, s * 9.93f, 18.97f, 28.6f, .25f, enamel),
                Rib(0f, s * 12.98f, 22.87f, 28.22f, .15f, trim), edge = trim)
        }
        mb.loftZ(arrayOf(floatArrayOf(29.48f, .81f, .81f, 0f), floatArrayOf(30.21f, .44f, .44f, 0f)),
            12) { _, _ -> trim }
        // gondola: dřevěný trup lodi s mosazným lemem
        mb.hexa8(
            -1.6f, -13.1f, -9f, 1.6f, -13.1f, -9f, 1.6f, -13.1f, 9f, -1.6f, -13.1f, 9f,
            -2.6f, -9.5f, -11.5f, 2.6f, -9.5f, -11.5f, 2.6f, -9.5f, 11f, -2.6f, -9.5f, 11f,
            wood[0], wood[1], wood[2],
        )
        mb.box(-2.7f, -9.7f, -11.6f, 2.7f, -9.35f, 11.1f, brass[0], brass[1], brass[2])
        // kajuta s okny (v noci svítí)
        mb.box(-2.2f, -9.35f, -8.5f, 2.2f, -7.4f, 6f, wood[0] * 0.8f, wood[1] * 0.8f, wood[2] * 0.8f, 1f, brass[0], brass[1], brass[2])
        if (!pirate) {
            for (z in floatArrayOf(-6.5f, -3.5f, -0.5f, 2.5f)) {
                // okna směřují ven – zevnitř kabiny jsou průhledná
                mb.quad(-2.21f, -8.9f, z, -2.21f, -8.9f, z + 1.6f, -2.21f, -7.9f, z + 1.6f, -2.21f, -7.9f, z, 1f, 0.78f, 0.4f, 0.7f)
                mb.quad(2.21f, -8.9f, z + 1.6f, 2.21f, -8.9f, z, 2.21f, -7.9f, z, 2.21f, -7.9f, z + 1.6f, 1f, 0.78f, 0.4f, 0.7f)
            }
        }
        // přední okno můstku
        mb.quad(1.8f, -9.2f, -8.51f, -1.8f, -9.2f, -8.51f, -1.8f, -7.7f, -8.51f, 1.8f, -7.7f, -8.51f, 0.2f, 0.28f, 0.34f)
        // Vzpěry od obručí po bočnice a světlíky na zádi.
        if (!pirate) {
            for (s in -1..1 step 2) {
                val deck = s * 2.48f
                val top = s * 6.7f
                for (z in floatArrayOf(-5f, 6f)) {
                    mb.hexa8(
                        deck - .11f, -9.48f, z - .12f, deck + .11f, -9.48f, z - .12f,
                        deck + .11f, -9.48f, z + .12f, deck - .11f, -9.48f, z + .12f,
                        top - .11f, -4.72f, z - .12f, top + .11f, -4.72f, z - .12f,
                        top + .11f, -4.72f, z + .12f, top - .11f, -4.72f, z + .12f,
                        trim[0], trim[1], trim[2], .98f,
                    )
                }
            }
            for (x in -1..1) {
                disc(mb, x * 1.28f, -10.58f, 10.77f, .57f, trim[0], trim[1], trim[2], .98f)
                disc(mb, x * 1.28f, -10.58f, 10.8f, .41f, 1f, .76f, .36f, .7f)
            }
        }
        // ramena s gondolami vrtulí a komínky
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            mb.box(if (side > 0) 2.6f else -6.9f, -9.3f, 3.6f, if (side > 0) 6.9f else -2.6f, -8.8f, 4.2f, brass[0], brass[1], brass[2])
            val nac = arrayOf(floatArrayOf(1.8f, 0.7f, 0.7f, -9f), floatArrayOf(6.4f, 0.55f, 0.55f, -9f))
            mb.loftZ(nac, 8, cx = s * 6.8f) { _, _ -> copper }
            mb.cylinderY(s * 5.4f, -9.4f, 3.9f, 0.55f, -6.6f, 0.45f, 8, brass[0], brass[1], brass[2])
            mb.cylinderY(s * 5.4f, -6.6f, 3.9f, 0.62f, -6.3f, 0.62f, 8, 0.15f, 0.12f, 0.1f)
            // mosazné dělo na přídi
            val gun = arrayOf(floatArrayOf(-15.5f, 0.28f, 0.28f, -10.5f), floatArrayOf(-11.3f, 0.36f, 0.36f, -10.5f))
            mb.loftZ(gun, 8, cx = s * 2.4f) { seg, _ -> if (seg == -1) DARK else brass }
            if (!pirate) {
                light(mb, s * 13.55f, 0f, 23.2f, if (side > 0) NAV_GREEN else NAV_RED)
                AirshipPennants.mount(mb, s)
            }
        }
        // kotevní nohy
        for (z in floatArrayOf(-6f, 6f)) mb.box(-0.15f, -13.2f, z - 0.15f, 0.15f, -12.9f, z + 0.15f, DARK[0], DARK[1], DARK[2])
        return mb.build()
    }

    private fun interpRadius(st: Array<FloatArray>, z: Float): Float {
        for (i in 0 until st.size - 1) {
            if (z >= st[i][0] && z <= st[i + 1][0]) {
                val t = (z - st[i][0]) / (st[i + 1][0] - st[i][0])
                return st[i][1] + (st[i + 1][1] - st[i][1]) * t
            }
        }
        return st.last()[1]
    }

    // ------------------------------------------------------------------ bombardér

    private fun bomber(): MeshData {
        val mb = MeshBuilder(4096)
        val olive = floatArrayOf(.35f, .43f, .28f)
        val forest = floatArrayOf(.17f, .275f, .205f)
        val belly = floatArrayOf(.63f, .67f, .61f)
        val glass = floatArrayOf(.35f, .48f, .55f)
        val st = arrayOf(
            floatArrayOf(-11.6f, .3f, .4f, -.25f),
            floatArrayOf(-10.5f, .9f, 1.1f, -.1f),
            floatArrayOf(-8.5f, 1.25f, 1.45f, .15f),
            floatArrayOf(3.84f, 1.25f, 1.45f, .15f),
            floatArrayOf(4.28f, 1.25f, 1.45f, .15f),
            floatArrayOf(5f, 1.25f, 1.45f, .15f),
            floatArrayOf(9f, .8f, 1f, .5f),
            floatArrayOf(12.2f, .3f, .45f, .9f),
        )
        mb.loftZ(st, 16) { seg, ang ->
            when {
                seg <= 0 -> GLASS
                seg == 3 -> WHITE
                seg == 4 -> GOLD
                sin(ang) < -.5f -> belly
                sin(ang) > .87f -> forest
                else -> olive
            }
        }
        mb.loftZ(arrayOf(
            floatArrayOf(-8.56f, .71f, .28f, 1.24f),
            floatArrayOf(-7.52f, .96f, .6f, 1.47f),
            floatArrayOf(-7.39f, .98f, .62f, 1.49f),
            floatArrayOf(-5.65f, .99f, .62f, 1.48f),
            floatArrayOf(-4.62f, .74f, .35f, 1.31f),
        ), 12) { k, angle -> if (k == 1 || k >= 3 || sin(angle) > .95f) olive else GLASS }
        box(mb, -0.55f, 1.5f, -3.6f, 0.55f, 2.1f, -2.6f, glass)
        box(mb, -0.55f, -1.9f, 1.6f, 0.55f, -1.2f, 2.6f, glass)
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            mb.wing(s,
                Rib(.75f, -.35f, -3.72f, 1.55f, .45f, olive),
                Rib(8.36f, -.09f, -3.07f, 1.39f, .36f, forest),
                Rib(10.21f, .01f, -2.91f, 1.3f, .33f, WHITE),
                Rib(10.83f, .04f, -2.86f, 1.27f, .30f, forest),
                Rib(11.57f, .10f, -2.8f, 1.21f, .28f, WHITE),
                Rib(12.18f, .14f, -2.73f, 1.17f, .26f, olive),
                Rib(14.86f, .33f, -2.32f, .87f, .202f, GOLD),
                Rib(15.87f, .4f, -1.84f, .51f, .139f, GOLD),
                Rib(16.19f, .42f, -1.20f, -.05f, .079f, GOLD), edge = forest)
            // dva motory na každé straně
            engine(mb, s * 4.5f, -0.2f, -5.3f, 0.8f, 0.8f, 0.42f, olive, false)
            engine(mb, s * 9f, -0.2f, -5.3f, 0.6f, 0.75f, 0.4f, olive, false)
            mb.wing(s,
                Rib(.36f, .84f, 8.86f, 12.06f, .17f, olive),
                Rib(4.78f, .98f, 9.91f, 11.96f, .115f, forest),
                Rib(5.41f, 1f, 10.1f, 11.92f, .093f, GOLD),
                Rib(6.11f, 1.03f, 10.73f, 11.67f, .054f, GOLD))
            light(mb, s * 16.19f, .41f, -.6f, if (side > 0) NAV_GREEN else NAV_RED)
        }
        mb.wing(1f,
            Rib(0f, 1.16f, 5.84f, 12.3f, .23f, forest),
            Rib(0f, 2.85f, 7.61f, 12.45f, .21f, olive),
            Rib(0f, 3.91f, 8.42f, 12.41f, .175f, forest),
            Rib(0f, 4.49f, 8.89f, 12.31f, .134f, GOLD),
            Rib(0f, 4.96f, 9.48f, 12.11f, .102f, GOLD),
            Rib(0f, 5.17f, 10.28f, 11.65f, .065f, GOLD))
        return mb.build()
    }
}
