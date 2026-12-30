package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow

class CanyonTest {
    private val w = World(MapType.CANYONS)

    private fun arches(range: Int): List<Arch> {
        val out = ArrayList<Arch>()
        for (cz in -range..range) for (cx in -range..range) out += Canyon.arches(cx, cz)
        return out
    }

    @Test
    fun riverRunsThroughTheWholeCanyon() {
        var walls = 0
        var n = 0
        var z = -30000f
        while (z <= 30000f) {
            assertTrue("řeka u z=$z", w.rawHeight(Canyon.river(z), z) < -5f)
            val floor = w.rawHeight(Canyon.axis(z), z)
            assertTrue("dno u z=$z je $floor", floor < 60f)
            n++
            // na obou stranách se zvedá stěna (místy ji proráží boční kaňon)
            for (side in -1..1 step 2) if (w.rawHeight(Canyon.axis(z) + side * 1350f, z) > 300f) walls++
            z += 250f
        }
        assertTrue("stěny jen v ${walls * 50 / n} % míst", walls > n * 1.2f)
    }

    /** Stíhačka zatáčí s poloměrem asi 1,2 km – ostřejší zatáčka by se nedala proletět. */
    @Test
    fun turnsAreFlyable() {
        var z = -40000.0
        var sharpest = Double.MAX_VALUE
        while (z < 40000.0) {
            val d = 60.0
            val a = Canyon.axis((z - d).toFloat()).toDouble()
            val b = Canyon.axis(z.toFloat()).toDouble()
            val c = Canyon.axis((z + d).toFloat()).toDouble()
            val slope = (c - a) / (2 * d)
            val bend = abs(a - 2 * b + c) / (d * d)
            if (bend > 1e-9) sharpest = minOf(sharpest, (1 + slope * slope).pow(1.5) / bend)
            z += 25.0
        }
        assertTrue("nejostřejší zatáčka $sharpest m", sharpest > 1200.0)
    }

    @Test
    fun approachToTheRunwayIsFree() {
        var d = 0f
        while (d < 7600f) {
            val glide = w.airportHeight + (d + 300f) * 0.0524f
            for (x in listOf(-60f, 0f, 60f)) {
                val g = w.groundHeight(x, World.RUNWAY_HALF_LENGTH + d)
                assertTrue("terén $g m, sestup $glide m, $d m před prahem", g < glide - 10f)
            }
            d += 50f
        }
        assertTrue("kolem letiště nestojí oblouk", arches(20).none { abs(it.x) < 600f && it.z > -4500f && it.z < 9000f })
    }

    @Test
    fun archesCanBeFlownThrough() {
        val list = arches(40)
        val big = list.count { it.leg > 25f }
        println("oblouky: $big nad řekou, ${list.size - big} v bočních kaňonech")
        assertTrue("nad řekou jen $big", big >= 12)
        assertTrue("v bočních kaňonech jen ${list.size - big}", list.size - big >= 20)
        for (a in list) {
            val mid = a.ground + a.rise * 0.48f
            assertNull("otvor musí být volný", w.hitObstacle(a.x, mid, a.z, 6f).takeIf { it == ObstacleKind.ROCK })
            assertTrue(w.groundHeight(a.x, a.z) < mid - 12f)
            for (side in -1..1 step 2) {
                val u = side * (a.halfSpan + a.leg * 0.5f)
                assertTrue("noha je pevná", a.hit(a.x + a.ux * u, a.ground + a.rise * 0.2f, a.z + a.uz * u, 1f))
            }
            assertEquals(ObstacleKind.ROCK, w.hitObstacle(a.x, a.ground + a.rise + a.crown * 0.5f, a.z, 1f))
            // hrbolatý kámen přesahuje hladkou elipsu nejvýš o 12 %
            val above = (a.rise + a.crown) * 1.12f + 6f
            val beside = (a.halfSpan + a.leg) * 1.12f + 6f
            assertTrue("nad obloukem je volno", !a.hit(a.x, a.ground + above, a.z, 5f))
            assertTrue("vedle oblouku je volno", !a.hit(a.x + a.ux * beside, a.ground + 10f, a.z + a.uz * beside, 5f))
        }
    }

    /** Naráží se právě do toho, co je vidět: povrch kamene a hranice nárazu se liší nejvýš o dva metry. */
    @Test
    fun archCollidesAsDrawn() {
        for (a in arches(30)) {
            val mb = MeshBuilder(512)
            Canyon.addArch(mb, a)
            val m = mb.build()
            fun hit(u: Float, h: Float, v: Float, r: Float) =
                a.hit(a.x + u * a.ux - v * a.uz, a.ground + h, a.z + u * a.uz + v * a.ux, r)
            for (i in 0 until m.vertexCount) {
                val o = i * MeshBuilder.STRIDE
                val h = m.vertices[o + 1] - a.ground
                if (h < 1f) continue
                val u = a.across(m.vertices[o], m.vertices[o + 2])
                val v = a.along(m.vertices[o], m.vertices[o + 2])
                val out = if (hypot(u / (a.halfSpan + a.leg / 2f), h / (a.rise + a.crown / 2f)) > 1f) 2.5f else -2.5f
                val l = hypot(u, h)
                assertTrue("viditelný kámen je pevný: $u, $h, $v", hit(u, h, v, 1.5f))
                assertTrue("kousek od kamene je volno: $u, $h, $v", !hit(u + u / l * out, h + h / l * out, v, 0.5f))
                assertTrue("kousek před kamenem je volno: $u, $h, $v", !hit(u, h, v + if (v > 0f) 2.5f else -2.5f, 0.5f))
            }
        }
    }

    /** Kámen nesmí být vidět uvnitř otvoru, kterým se dá proletět. */
    @Test
    fun visibleStoneStaysOutOfTheOpening() {
        for (a in arches(30)) {
            val mb = MeshBuilder(512)
            Canyon.addArch(mb, a)
            val m = mb.build()
            for (i in 0 until m.vertexCount) {
                val o = i * MeshBuilder.STRIDE
                val y = m.vertices[o + 1]
                if (y < a.ground + 1f) continue
                val u = abs(a.across(m.vertices[o], m.vertices[o + 2])) / a.halfSpan
                val h = (y - a.ground) / a.rise
                assertTrue("vrchol uvnitř otvoru: $u, $h", u * u + h * h > 0.98f)
            }
        }
    }

    @Test
    fun ringsFollowTheCanyon() {
        for (type in listOf(AircraftType.SPORT, AircraftType.FIGHTER)) {
            val m = Missions(w, type)
            var low = 0
            var inArch = 0
            val n = 60
            for (k in 0 until n) {
                val z = -5000f - k * 330f
                val x = Canyon.axis(z)
                val ahead = atan2(Canyon.axis(z - 400f) - x, 400f)
                val cx = World.chunkOf(x)
                val cz = World.chunkOf(z)
                for (dz in -5..2) for (dx in -3..3) w.content(cx + dx, cz + dz)
                val g = m.spawnRing(x, 160f, z, ahead, if (type == AircraftType.FIGHTER) 500f else 75f)
                assertNotNull(g)
                if (g!!.y < 330f) low++
                if (Canyon.arches(World.chunkOf(g.x), World.chunkOf(g.z)).any { it.inOpening(g.x, g.y, g.z) && abs(it.along(g.x, g.z)) < 1f }) inArch++
            }
            println("$type: $low z $n kruhů v kaňonu, $inArch pod obloukem")
            assertTrue("$type: jen $low z $n kruhů v kaňonu", low > n * 0.85f)
            assertTrue("$type: pod obloukem $inArch", inArch >= 4)
        }
    }

    @Test
    fun flyingUnderAnArchScores() {
        val a = arches(40).first { it.leg > 25f && it.z < 0f }
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, AircraftType.SPORT)
        for (dz in -1..1) for (dx in -1..1) w.content(World.chunkOf(a.x) + dx, World.chunkOf(a.z) + dz)
        val nx = -a.uz
        val nz = a.ux
        f.placeInAir(a.x - nx * 200f, a.ground + a.rise * 0.45f, a.z - nz * 200f, atan2(nx, -nz), 75f)
        var t = 0f
        while (t < 6f && f.phase == FlightPhase.AIRBORNE && m.arches == 0) {
            f.update(1f / 60f, 0f, 0f)
            m.update(1f / 60f, f, null)
            t += 1f / 60f
        }
        assertEquals("průlet se počítá právě jednou", 1, m.arches)
    }
}
