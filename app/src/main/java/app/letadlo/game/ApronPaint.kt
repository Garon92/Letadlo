package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Odbavovací plocha v jediné statické síti letiště. Všechny přídě míří k pojezdovce (+X). */
internal object ApronPaint {
    private const val WEST = -179f
    private const val EAST = -65f
    private const val NORTH = 16f
    private const val SOUTH = 956f
    private const val YELLOW = 0xffb51f
    private const val WHITE = 0xe9ece6
    private const val RED = 0xd93e32
    private const val DARK = 0x22303a
    private const val JOINT = 0x636e77

    fun add(m: MeshBuilder, world: World) {
        val slab = world.airportHeight + .045f
        val paint = slab + .055f
        m.paving(slab)
        // Bílý obvod a dvojitá žlutá hrana s otvory u vjezdů.
        m.flat(WEST+.7f, NORTH+.7f, WEST+1.1f, SOUTH-.7f, paint, WHITE)
        m.flat(WEST+1.1f, NORTH+.7f, EAST-2f, NORTH+1.1f, paint, WHITE)
        m.flat(WEST+1.1f, SOUTH-1.1f, EAST-2f, SOUTH-.7f, paint, WHITE)
        var from = NORTH + 1f
        fun edge(to: Float) {
            if (to <= from) return
            m.flat(EAST-1.33f, from, EAST-1.05f, to, paint, YELLOW)
            m.flat(EAST-.69f, from, EAST-.41f, to, paint, YELLOW)
        }
        // Čísla rostou v pořadí stání podél dráhy, nezávisle na pořadí v seznamu světa.
        world.parkedAircraft.sortedBy { it.z }.forEachIndexed { index, p ->
            edge(p.z-10f)
            from = p.z + 10f
            val n = index + 1
            when (p.type) {
                AircraftType.HELICOPTER -> m.helipad(p.x, p.z, paint, n)
                AircraftType.AIRLINER -> m.stand(p, paint, n, 24f, 22f, 15f)
                AircraftType.BOMBER -> m.stand(p, paint, n, 20f, 20f, 8.6f)
                else -> m.stand(p, paint, n, 10.25f, 9.5f, 5.2f)
            }
        }
        edge(SOUTH-1f)
    }

    /** Spáry jsou v mezerách mezi deskami ve stejné výšce. Žádné překrytí velkou deskou. */
    private fun MeshBuilder.paving(y: Float) {
        val cols = 7
        val rows = 56
        val gap = .065f
        fun x(i: Int) = WEST + (EAST-WEST)*i/cols
        fun z(j: Int) = NORTH + (SOUTH-NORTH)*j/rows
        for (i in 1 until cols) flat(x(i)-gap, NORTH, x(i)+gap, SOUTH, y, JOINT)
        for (j in 1 until rows) flat(WEST, z(j)-gap, EAST, z(j)+gap, y, JOINT)
        for (j in 0 until rows) {
            val a = if (j == 0) NORTH else z(j)+gap
            val b = if (j == rows-1) SOUTH else z(j+1)-gap
            for (i in 0 until cols) {
                val l = if (i == 0) WEST else x(i)+gap
                val r = if (i == cols-1) EAST else x(i+1)-gap
                val tone = (Noise.hash01(i, j, 628)-.5f)*.038f
                val warm = (Noise.hash01(i, j, 841)-.5f)*.015f
                quad(l,y,b, r,y,b, r,y,a, l,y,a, .455f+tone+warm, .485f+tone, .502f+tone-warm)
            }
        }
    }

    private fun MeshBuilder.stand(p: ParkedAircraft, y: Float, number: Int,
                                  length: Float, width: Float, wheel: Float) {
        val x = p.x
        val z = p.z
        val small = length < 15f
        val bevel = if (small) 1.6f else 2.8f
        val leg = if (small) 4.5f else 7.5f
        // Volný průjezd techniky mezi stáními a dráhou. Jen osa pokračuje přes pás -84..-72.
        val front = minOf(x+length, -84.6f)
        for (s in -1..1 step 2) {
            val side = z + s*width
            for (d in -1..1 step 2) {
                val end = if (d < 0) x-length else front
                stroke(end, side-s*leg, end, side-s*bevel, y)
                stroke(end, side-s*bevel, end-d*bevel, side, y)
                stroke(end-d*bevel, side, end-d*leg, side, y)
            }
            // Šrafy jsou sousední rovnoběžníky, nikoliv dvě vrstvy přes sebe.
            val count = if (small) 6 else 10
            val step = if (small) 1f else 1.3f
            for (j in 0 until count) {
                val a = x + (j-count/2)*step
                val b = a + step
                val dz = s*.63f
                val c = if (j % 2 == 0) RED else WHITE
                quad(a+dz,y,side+.82f, b+dz,y,side+.82f, b-dz,y,side-.82f, a-dz,y,side-.82f,
                    (c shr 16)/255f, ((c shr 8) and 255)/255f, (c and 255)/255f)
            }
        }
        // Příčná značka je v ose příďového kola, šipka ukazuje výjezd k pojezdovce.
        flat(x+wheel-.27f, z-2.85f, x+wheel+.27f, z+2.85f, y, YELLOW)
        flat(x-3f, z-.24f, -71.6f, z+.24f, y, YELLOW)
        triangle(-71.6f,y,z+1.75f, -67.7f,y,z, -71.6f,y,z-1.75f, 1f,.71f,.12f)
        flat(-67.9f, z-.24f, -54.25f, z+.24f, y, YELLOW)
        label(front-6.2f, sideZ = z+width+6f, y, number)
    }

    private fun MeshBuilder.helipad(x: Float, z: Float, y: Float, number: Int) {
        val n = 28
        val first = vertexCount
        for (i in 0 until n) {
            val angle = (2*PI*i/n).toFloat()
            val dx = cos(angle)
            val dz = sin(angle)
            for (j in 0..1) {
                val r = 7.1f + j*.78f
                vertex(x+r*dx, y, z+r*dz, 0f,1f,0f, .94f,.95f,.91f)
            }
        }
        for (i in 0 until n) {
            val a = first + i*2
            val b = first + ((i+1)%n)*2
            tri(a, b, b+1)
            tri(a, b+1, a+1)
        }
        flat(x-2.7f, z-3.6f, x-1.65f, z+3.6f, y, WHITE)
        flat(x+1.65f, z-3.6f, x+2.7f, z+3.6f, y, WHITE)
        flat(x-1.65f, z-.52f, x+1.65f, z+.52f, y, WHITE)
        flat(x+8f, z-.24f, -54.25f, z+.24f, y, YELLOW)
        label(x, z+14f, y, number)
    }

    /** Černé pole, žlutý lem a číslice čitelné při příletu od +Z. */
    private fun MeshBuilder.label(x: Float, sideZ: Float, y: Float, number: Int) {
        val z = sideZ
        flat(x-5.6f,z-4.2f,x+5.6f,z+4.2f,y,DARK)
        for (s in -1..1 step 2) {
            val a = x + s*5.76f
            val b = z + s*4.36f
            flat(a-.16f,z-4.2f,a+.16f,z+4.2f,y,YELLOW)
            flat(x-5.92f,b-.16f,x+5.92f,b+.16f,y,YELLOW)
        }
        // Segmenty v pořadí horní, vpravo nahoře a dole, spodní, vlevo dole a nahoře, střed.
        fun digit(cx: Float, d: Int) {
            val mask = segments[d]
            val h = y + .055f
            fun bar(i: Int, x0: Float, z0: Float, x1: Float, z1: Float) {
                if ((mask and (1 shl i)) != 0) flat(cx+x0, z+z0, cx+x1, z+z1, h, YELLOW)
            }
            bar(0,-1.77f,-3.22f, 1.77f,-2.41f)
            bar(1, .95f,-2.41f, 1.77f, 0f)
            bar(2, .95f, 0f, 1.77f, 2.41f)
            bar(3,-1.77f, 2.41f, 1.77f, 3.22f)
            bar(4,-1.77f, 0f,-.95f, 2.41f)
            bar(5,-1.77f,-2.41f,-.95f, 0f)
            bar(6,-1.77f,-.4f, 1.77f, .4f)
        }
        digit(x-2.4f, number/10)
        digit(x+2.4f, number%10)
    }

    private val segments = intArrayOf(0x3f, 0x06, 0x5b, 0x4f, 0x66, 0x6d, 0x7d, 0x07, 0x7f, 0x6f)

    private fun MeshBuilder.stroke(x: Float, z: Float, u: Float, v: Float, y: Float) {
        val dx = u-x
        val dz = v-z
        val f = .22f / sqrt(dx*dx + dz*dz)
        val a = f*dz
        val b = -f*dx
        quad(x-a,y,z-b, u-a,y,v-b, u+a,y,v+b, x+a,y,z+b, .91f,.925f,.90f)
    }

    private fun MeshBuilder.flat(x0: Float, z0: Float, x1: Float, z1: Float, y: Float, c: Int) {
        quad(x0,y,z1, x1,y,z1, x1,y,z0, x0,y,z0,
            (c shr 16)/255f, ((c shr 8) and 255)/255f, (c and 255)/255f)
    }
}
