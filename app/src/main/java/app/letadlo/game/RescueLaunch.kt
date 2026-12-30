package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Říční záchranný člun. Hladina y=0, příď -Z, oba motory jsou na zádi. */
internal object RescueLaunch {
    const val BEACON_Y = 2.82f
    const val BEACON_Z = .15f
    private const val ORANGE = 0xff5911
    private const val AMBER = 0xff8a0d
    private const val WHITE = 0xf3f7f6
    private const val FENDER = 0x182433
    private const val NAVY = 0x153961
    private const val STEEL = 0xb9cbd2
    private const val WINDOW = 0x0b354d
    private const val YELLOW = 0xffe525
    private const val RED = 0xec3020
    private const val DECK = .72f
    private val tau = (2 * PI).toFloat()

    fun mesh(): MeshData {
        val m = MeshBuilder(1766, 1198 * 3)
        m.hull()
        m.cabin()
        m.lifebuoy()
        for (s in -1..1 step 2) {
            m.motor(s*.63f)
            m.rails(s)
            m.rescuer(s)
        }
        return m.build()
    }

    private class P(val x: Float, val y: Float, val z: Float)

    private fun MeshBuilder.panel(a: P, b: P, c: P, d: P, color: Int, alpha: Float = 1f) {
        quad(a.x,a.y,a.z, b.x,b.y,b.z, c.x,c.y,c.z, d.x,d.y,d.z,
            (color shr 16)/255f, ((color shr 8) and 255)/255f, (color and 255)/255f, alpha)
    }

    private fun MeshBuilder.join(a: Array<P>, b: Array<P>, color: Int, alpha: Float = 1f) {
        for (i in a.indices) {
            val j = (i+1) % a.size
            panel(a[i], b[i], b[j], a[j], color, alpha)
        }
    }

    private fun rect(y: Float, w: Float, f: Float, b: Float, x: Float = 0f) =
        arrayOf(P(x-w,y,f), P(x+w,y,f), P(x+w,y,b), P(x-w,y,b))

    private fun MeshBuilder.cover(r: Array<P>, color: Int) = panel(r[0],r[3],r[2],r[1],color)

    private fun MeshBuilder.hull() {
        // Pevné dno, podélný bílý pás a zaoblený gumový odrazník. Příď se zvedá nad vlnu.
        val w = floatArrayOf(.105f, .88f, 1.32f, 1.48f, 1.46f, 1.29f)
        val z = floatArrayOf(-4.46f, -3.64f, -2.30f, -1.02f, 2.03f, 3.65f)
        val lift = floatArrayOf(.39f, .22f, .065f, 0f, 0f, 0f)
        fun rim(y: Float, scale: Float, rise: Float = 1f) = Array(12) { k ->
            val j = minOf(k, 11-k)
            P((if (k < 6) 1f else -1f)*w[j]*scale, y+lift[j]*rise, z[j]*(.61f+.39f*scale))
        }
        val bottom = rim(-.40f,.69f,0f)
        val water = rim(.06f,.89f,.45f)
        val stripe = rim(.30f,.952f,.80f)
        val upper = rim(.43f,.976f,.9f)
        val rubber = rim(.58f,1f)
        val chine = rim(.69f,1.02f)
        val rail = rim(.825f,.99f)
        val inside = rim(.87f,.88f)
        val floor = rim(DECK,.86f,0f)
        join(bottom, water, 0x263646)
        join(water, stripe, 0xe8410c)
        join(stripe, upper, WHITE)
        join(upper, rubber, ORANGE)
        join(rubber, chine, 0x111f2a)
        join(chine, rail, 0x293848)
        join(rail, inside, ORANGE)
        join(inside, floor, 0xc84411)
        for (i in floor.indices) {
            val j = (i+1) % floor.size
            val a = floor[i]
            val b = floor[j]
            triangle(0f,DECK,0f, b.x,DECK,b.z, a.x,DECK,a.z, .51f,.57f,.59f)
            val u = bottom[i]
            val v = bottom[j]
            triangle(0f,-.40f,0f, u.x,u.y,u.z, v.x,v.y,v.z, .07f,.11f,.15f)
        }
        // Vazák a příčná příďová průvlačnice.
        pole(P(0f,.71f,-3.56f),P(0f,.96f,-3.56f),.10f,.078f, FENDER, 6)
        pole(P(-.26f,.96f,-3.56f),P(.26f,.96f,-3.56f),.057f,.057f, STEEL, 5, caps = true)
    }

    private fun MeshBuilder.cabin() {
        val base = rect(.705f,.915f,-.44f,1.54f)
        val trim = rect(1.235f,.98f,-.53f,1.57f)
        val belt = rect(1.37f,1f,-.55f,1.58f)
        val sill = rect(1.48f,1.01f,-.56f,1.59f)
        val top = rect(2.36f,.84f,-.29f,1.44f)
        join(base, trim, ORANGE)
        join(trim, belt, WHITE)
        join(belt, sill, AMBER)
        // Samostatné šikmé tabule a sloupky. Materiál se neinterpoluje přes hranu okna.
        val cuts = floatArrayOf(0f,.053f,.476f,.524f,.947f,1f)
        for (i in 0..3) {
            val j = (i+1) % 4
            fun edge(r: Array<P>, t: Float): P {
                val a = r[i]
                val b = r[j]
                return P(a.x+(b.x-a.x)*t, a.y, a.z+(b.z-a.z)*t)
            }
            for (k in 0 until cuts.lastIndex) {
                val t = cuts[k]
                val u = cuts[k+1]
                val glass = k == 1 || k == 3
                panel(edge(sill,t), edge(top,t), edge(top,u), edge(sill,u),
                    if (glass) WINDOW else WHITE, if (glass) .94f else 1f)
            }
        }
        val roof = rect(2.38f,1.035f,-.48f,1.61f)
        val rim = rect(2.49f,1.035f,-.48f,1.61f)
        val cap = rect(2.57f,.93f,-.39f,1.52f)
        join(top, roof, FENDER)
        join(roof, rim, WHITE)
        join(rim, cap, ORANGE)
        cover(cap, ORANGE)
        cover(rect(2.581f,.88f,.76f,.91f), WHITE)
        cover(rect(2.581f,.88f,1.04f,1.19f), WHITE)
        for (s in -1..1 step 2) {
            val x = s*.68f
            // Předsazené pátrací světlomety a poziční světla na rozích nástavby.
            pole(P(x,2.421f,-.372f),P(x,2.421f,-.594f),.14f,.127f,FENDER, 6)
            pole(P(x,2.421f,-.59f),P(x,2.421f,-.63f),.117f,.10f,0xfff1c5,6,.7f, true)
            pole(P(s*.973f,2.46f,1.37f),P(s*.973f,2.588f,1.37f),.086f,.069f,
                if (s > 0) 0x3fff88 else 0xff2b21, 5,.7f, true)
        }
        // Záblesk se přidává samostatně v místním bodě (0, BEACON_Y, BEACON_Z).
        pole(P(0f,2.56f,BEACON_Z),P(0f,2.693f,BEACON_Z),.25f,.212f,FENDER,8,caps = true)
        pole(P(0f,BEACON_Y-.135f,BEACON_Z),P(0f,BEACON_Y+.135f,BEACON_Z),
            .196f,.159f,0x208bff,8,.7f,true)
        pole(P(.70f,2.56f,1.35f), P(.70f,3.58f,1.49f), .031f,.014f,FENDER,4)
    }

    private fun MeshBuilder.lifebuoy() {
        // Otevřený střed a čtyři světlé pásy. Kruh je vně zadní stěny kabiny.
        val n = 16
        fun rim(z: Float, r: Float) = Array(n) { i ->
            val a = tau*i/n
            P(cos(a)*r, 1.196f+sin(a)*r, z)
        }
        val inside = rim(1.72f,.215f)
        val outside = rim(1.72f,.371f)
        val rear = rim(1.515f,.345f)
        val hole = rim(1.515f,.224f)
        for (i in 0 until n) {
            val j = (i+1) % n
            val color = if (i%4 == 0) WHITE else RED
            panel(inside[i], outside[i], outside[j], inside[j], color)
            panel(outside[i], rear[i], rear[j], outside[j], color)
            panel(hole[i], inside[i], inside[j], hole[j], color)
        }
    }

    private fun MeshBuilder.rails(s: Int) {
        fun p(x: Float, y: Float, z: Float) = P(s*x,y,z)
        val a = p(.86f,1.425f,-3.45f)
        val b = p(1.27f,1.28f,-1.11f)
        val c = p(1.25f,1.29f,1.73f)
        val d = p(1.13f,1.29f,3.29f)
        pole(p(.84f,.835f,-3.45f),a,.038f,.032f,STEEL,4)
        pole(p(1.26f,.71f,-1.11f),b,.038f,.032f,STEEL,4)
        pole(a,b,.041f,.041f,STEEL,4)
        pole(p(1.24f,.71f,1.73f),c,.038f,.032f,STEEL,4)
        pole(p(1.13f,.71f,3.29f),d,.038f,.032f,STEEL,4)
        pole(c,d,.041f,.041f,STEEL,4)
    }

    private fun MeshBuilder.motor(x: Float) {
        box(x-.142f,-.48f,3.94f, x+.142f,.81f,4.27f, .07f,.105f,.15f)
        box(x-.16f,.48f,3.49f, x+.16f,.64f,4.11f, .32f,.38f,.43f)
        val foot = rect(.665f,.265f,3.78f,4.39f,x)
        val rim = rect(.951f,.33f,3.715f,4.5f,x)
        val band = rect(1.029f,.325f,3.719f,4.48f,x)
        val top = rect(1.28f,.268f,3.79f,4.32f,x)
        join(foot, rim, FENDER)
        join(rim, band, WHITE)
        join(band, top, 0x314858, .98f)
        cover(top, FENDER)
        panel(foot[0], foot[1], foot[2], foot[3], FENDER)
        for (i in 0..1) {
            val h = .756f+i*.084f
            val z = 4.397f+(h-.665f)*.385f
            panel(P(x-.175f,h,z), P(x+.175f,h,z), P(x+.175f,h+.035f,z+.014f),
                P(x-.175f,h+.035f,z+.014f), 0x060f19)
        }
    }

    private fun MeshBuilder.rescuer(s: Int) {
        // Jeden navádí z přídě, druhý jistí záď u zábradlí. Oba hledí ven z člunu.
        val cx = if (s > 0) .53f else -.748f
        val cz = if (s > 0) -1.67f else 2.31f
        fun p(x: Float, h: Float, z: Float) = P(cx+s*x,DECK+h,cz+s*z)
        for (leg in -1..1 step 2) {
            val x = leg*.159f
            val z = leg*.097f
            pole(p(x,.077f,z+.084f),p(x,.077f,z-.174f),.092f,.081f,FENDER,4,caps = true)
            pole(p(x,.10f,z),p(leg*.098f,.913f,0f),.086f,.123f,NAVY,5)
        }
        fun vest(h: Float, r: Float, depth: Float) = Array(6) { k ->
            val a = k*tau/6f
            p(r*cos(a), h, depth*sin(a))
        }
        val hips = vest(.808f,.214f,.193f)
        val waist = vest(.962f,.219f,.19f)
        val chest = vest(1.218f,.266f,.22f)
        val tape = vest(1.296f,.272f,.218f)
        val shoulder = vest(1.424f,.278f,.19f)
        val neck = vest(1.506f,.12f,.119f)
        join(hips,waist,FENDER)
        join(waist,chest,YELLOW)
        join(chest,tape,WHITE)
        join(tape,shoulder,YELLOW)
        join(shoulder,neck,ORANGE)
        panel(p(.021f,.975f,-.18f),p(-.021f,.975f,-.18f),
            p(-.021f,1.421f,-.201f),p(.021f,1.421f,-.201f),FENDER)
        // Obličej pod hledím, kontrastní přilba s krátkým štítkem.
        pole(p(0f,1.47f,0f),p(0f,1.732f,-.034f),.095f,.133f,0xd99061,6)
        pole(p(0f,1.675f,-.015f),p(0f,1.836f,-.015f),.172f,.109f,
            if (s > 0) WHITE else RED,6,caps = true)
        panel(p(.125f,1.681f,-.107f),p(.103f,1.675f,-.217f),
            p(-.103f,1.675f,-.217f),p(-.125f,1.681f,-.107f),FENDER)
        panel(p(.089f,1.595f,-.148f),p(-.089f,1.595f,-.148f),
            p(-.09f,1.652f,-.158f),p(.09f,1.652f,-.158f),WINDOW,.94f)

        fun arm(side: Int, elbow: P, wrist: P, glove: P) {
            pole(p(side*.213f,1.38f,0f),elbow,.101f,.081f,NAVY,4)
            pole(elbow,wrist,.091f,.059f,0x235b83,4)
            pole(wrist,glove,.073f,.059f,AMBER,4,caps = true)
        }
        if (s > 0) arm(1,p(.453f,1.62f,-.01f),p(.545f,1.938f,-.052f),p(.52f,2.09f,-.091f))
        else arm(1,p(.372f,1.012f,-.053f),p(.466f,.633f,-.05f),p(.463f,.551f,-.105f))
        arm(-1,p(-.368f,1.09f,-.062f),p(-.211f,1.197f,-.225f),p(-.09f,1.248f,-.232f))
    }

    /** Sdílené prstence v rovině kolmé na osu vzpěry. */
    private fun MeshBuilder.pole(a: P, b: P, r: Float, end: Float, color: Int, n: Int,
                                 alpha: Float = 1f, caps: Boolean = false) {
        val x = b.x-a.x
        val y = b.y-a.y
        val z = b.z-a.z
        val len = sqrt(x*x + y*y + z*z)
        val xy = sqrt(x*x + y*y)
        val ux = if (xy > .0001f) y/xy else 1f
        val uy = if (xy > .0001f) -x/xy else 0f
        val vx = uy*z/len
        val vy = -ux*z/len
        val vz = (ux*y-uy*x)/len
        val first = vertexCount
        for (k in 0..1) for (i in 0 until n) {
            val t = tau*i/n
            val nx = cos(t)*ux + sin(t)*vx
            val ny = cos(t)*uy + sin(t)*vy
            val nz = sin(t)*vz
            val p = if (k == 0) a else b
            val w = if (k == 0) r else end
            val f = (if (k == 0) -.32f else .32f)/len
            val dx = nx+f*x
            val dy = ny+f*y
            val dz = nz+f*z
            val u = 1f/sqrt(dx*dx+dy*dy+dz*dz)
            vertex(p.x+w*nx, p.y+w*ny, p.z+w*nz, dx*u,dy*u,dz*u,
                (color shr 16)/255f, ((color shr 8) and 255)/255f, (color and 255)/255f, alpha)
        }
        for (i in 0 until n) {
            val p = first+i
            val q = first+(i+1)%n
            tri(p,p+n,q+n)
            tri(p,q+n,q)
        }
        if (caps) for (i in 1 until n-1) {
            tri(first,first+i,first+i+1)
            tri(first+n,first+n+i+1,first+n+i)
        }
    }
}
