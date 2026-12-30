package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Záchranný ostrůvek. Počátek člunu je na hladině, z +Z je vidět doprostřed na posádku. */
internal object RescueRaft {
    private val TAU = (2 * PI).toFloat()
    private const val RUBBER = 0x202334
    private const val ROPE = 0xffdba0
    private const val AMBER = 0xffb00a
    private const val RED = 0xf52621
    private const val WHITE = 0xe7f5ff
    private const val SUIT = 0x133667
    private const val SKIN = 0xd9895c

    val mesh: MeshData by lazy {
        MeshBuilder(872, 3822).apply {
            hull()
            equipment()
            shelter()
            // Světelná čočka končí těsně pod středem přidaného záblesku.
            pole(-1.52f,.78f,0f, -1.52f,.89f,0f, .18f,.155f, RUBBER, 8)
            pole(-1.52f,.88f,0f, -1.52f,1.016f,0f, .085f,.105f, 0x455362, 8)
            pole(-1.52f,1.01f,0f, -1.52f,1.1f,0f, .104f,.069f, 0xffdc83, 8, true)
        }.build()
    }

    /** Postava má počátek u chodidel. Před vytažením stojí v místním bodě (0, 0.25, 0). */
    val survivor: MeshData by lazy {
        MeshBuilder(296, 1416).apply { person() }.build()
    }

    private fun MeshBuilder.point(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float,
                                  rgb: Int, shade: Float = 1f, lit: Boolean = false) {
        val k = 1f / sqrt(nx*nx + ny*ny + nz*nz)
        val c = shade / 255f
        vertex(x, y, z, nx*k, ny*k, nz*k, (rgb shr 16)*c, ((rgb shr 8) and 255)*c,
            (rgb and 255)*c, if (lit) .7f else 1f)
    }

    private fun MeshBuilder.join(first: Int, n: Int, next: Int = first+n) {
        for (i in 0 until n) {
            val j = (i+1) % n
            tri(first+i, next+i, next+j)
            tri(first+i, next+j, first+j)
        }
    }

    private fun MeshBuilder.caps(first: Int, n: Int, top: Int = first+n) {
        for (i in 1 until n-1) {
            tri(first, first+i, first+i+1)
            tri(top, top+i+1, top+i)
        }
    }

    /** Obvod se čtyřmi zaoblenými rohy. Na rovných bocích zůstávají jen koncové vrcholy. */
    private fun MeshBuilder.outline(r: Float, h: Float, radial: Float, up: Float, rgb: Int, tone: Float) {
        for (i in 0 until 16) {
            val quadrant = i / 4
            val a = (quadrant * 3 + i%4) * TAU / 12f
            val c = cos(a)
            val s = sin(a)
            val x = if (quadrant == 0 || quadrant == 3) .59f else -.59f
            val z = if (quadrant < 2) 1.29f else -1.29f
            point(x+r*c, h, z+r*s, radial*c, up, radial*s, rgb, tone)
        }
    }

    private fun MeshBuilder.hull() {
        val floor = vertexCount
        outline(.875f, -.06f, .3f, -1f, RUBBER, 1f)
        outline(.835f, .25f, .1f, 1f, 0x293950, 1f)
        join(floor, 16)
        caps(floor, 16)
        for (i in -4..4) {
            val z = i * .36f
            quad(-1.18f,.255f,z, -1.18f,.255f,z+.028f, 1.18f,.255f,z+.028f, 1.18f,.255f,z, .26f,.34f,.43f)
        }
        for (layer in 0..1) {
            val start = vertexCount
            val upper = layer == 1
            for (j in 0..7) {
                val a = j * TAU / 8f
                val c = cos(a)
                val s = sin(a)
                val height = if (upper) .58f + .255f*s else .16f + .26f*s
                val tone = when {
                    !upper && j in 1..3 -> .56f
                    j in 4..7 -> .77f
                    else -> 1f
                }
                outline(.90f + (if (upper) .302f else .31f)*c, height, c*.84f, s,
                    if (upper) 0xff6804 else RED, tone)
            }
            for (i in 0..7) join(start + i*16, 16, start + ((i+1)%8)*16)
        }
        val edge = vertexCount
        outline(1.217f, .10f, 1f, -.12f, RUBBER, 1f)
        outline(1.217f, .20f, 1f, .12f, RUBBER, 1f)
        join(edge, 16)

        for (s in -1..1 step 2) {
            // Poutka na horním válci, pod nimi prověšené záchytné lano.
            for (i in -1..1) band(s*1.49f, i*1.14f, s*1f, 0f)
            for (i in -1..1 step 2) {
                band(i*.39f, s*2.19f, 0f, s*1f)
                val x = s*1.795f
                val bow = s*1.865f
                pole(x,.615f,0f, bow,.395f,i*.57f, .022f,.022f, ROPE, 4)
                pole(bow,.395f,i*.57f, x,.615f,i*1.14f, .022f,.022f, ROPE, 4)
            }
        }
    }

    private fun MeshBuilder.band(x: Float, z: Float, nx: Float, nz: Float) {
        val start = vertexCount
        for (i in -1..3) {
            val a = i * TAU / 8f
            val c = cos(a)
            val s = sin(a)
            for (j in -1..1 step 2) {
                point(x + nx*.314f*c - nz*j*.088f, .58f + .268f*s, z + nz*.314f*c + nx*j*.088f,
                    nx*c, s, nz*c, WHITE, if (i < 1) .72f else 1f, lit = true)
            }
            if (i > -1) {
                val k = start + i*2
                tri(k, k+2, k+3)
                tri(k, k+3, k+1)
            }
        }
    }

    private fun MeshBuilder.equipment() {
        // Plochý záchranný kruh s bílými pásy na přídi.
        val start = vertexCount
        for (j in 0 until 6) {
            val b = j * TAU / 6f
            val r = .385f + .104f*cos(b)
            for (i in 0 until 16) {
                val a = i * TAU / 16f
                point(r*cos(a), .344f+.105f*sin(b), -1.30f+r*sin(a),
                    cos(a)*cos(b), sin(b), sin(a)*cos(b), if (i%4 == 0) WHITE else RED)
            }
        }
        for (i in 0 until 6) join(start + i*16, 16, start + ((i+1)%6)*16)
        // Vodotěsný žlutý kufr se dvěma popruhy. Vedle něj modrý barel s uzávěrem.
        block(-.62f,.25f,1.23f, .36f,.42f,.29f, AMBER)
        for (s in -1..1 step 2) block(-.62f+s*.215f,.26f,1.23f, .035f,.43f,.303f, RUBBER)
        block(-.62f,.664f,1.23f, .108f,.08f,.036f, 0x816146)
        pole(.89f,.25f,-.89f, .89f,.83f,-.89f, .21f,.206f, 0x1b8bb6, 8)
        pole(.89f,.82f,-.89f, .89f,.91f,-.89f, .205f,.154f, 0xd8efff, 8)
    }

    /** Nízká plátěná stříška nad pravým rohem. Zleva i z osy +Z je vidět na nataženou ruku. */
    private fun MeshBuilder.shelter() {
        val start = vertexCount
        // Řezy látky směrem od otevřeného okraje k zadnímu válci.
        val xs = floatArrayOf(.46f, .50f, .68f, .96f, 1.26f, 1.43f, 1.48f)
        val ys = floatArrayOf(.68f, 1.20f, 1.42f, 1.51f, 1.39f, 1.14f, .80f)
        val edges = floatArrayOf(0f, .13f, .24f, .72f, .84f, 1f)
        for (i in 0 until edges.lastIndex) {
            val c = when (i) {
                1, 3 -> WHITE
                2 -> 0xff7610
                else -> RED
            }
            for (j in 0 until xs.lastIndex) {
                fun corner(k: Int, t: Float) {
                    val end = 2.19f - .54f*(xs[k]-.46f)*(xs[k]-.46f)
                    val h = ys[k] + (.78f-ys[k])*t*t
                    val lo = (k-1).coerceAtLeast(0)
                    val hi = (k+1).coerceAtMost(xs.lastIndex)
                    point(xs[k], h, .60f+(end-.60f)*t, (ys[lo]-ys[hi])*(1f-t*t),
                        xs[hi]-xs[lo], t*.32f, c, if (k == 0) .6f else 1f)
                }
                val a = start + (i*xs.lastIndex+j)*4
                corner(j, edges[i])
                corner(j, edges[i+1])
                corner(j+1, edges[i+1])
                corner(j+1, edges[i])
                tri(a, a+1, a+2)
                tri(a, a+2, a+3)
            }
        }
        pole(.46f,.25f,.6f, .46f,.73f,.6f, .035f,.035f, RUBBER, 4)
        pole(.46f,.25f,1.61f, .46f,.75f,1.61f, .035f,.035f, RUBBER, 4)
        pole(.46f,.68f,.6f, .46f,.78f,2.19f, .045f,.045f, ROPE, 4)
    }

    /** Kuželový profil v libovolném směru. Prstence a víčka sdílejí vrcholy. */
    private fun MeshBuilder.pole(x: Float, y: Float, z: Float, tx: Float, ty: Float, tz: Float,
                                 r: Float, end: Float, rgb: Int, n: Int = 6, lit: Boolean = false) {
        val dx = tx-x
        val dy = ty-y
        val dz = tz-z
        val len = sqrt(dx*dx + dy*dy + dz*dz)
        val xy = sqrt(dx*dx + dy*dy)
        val ux = if (xy > .0001f) dy/xy else 1f
        val uy = if (xy > .0001f) -dx/xy else 0f
        val vx = uy*dz/len
        val vy = -ux*dz/len
        val vz = (ux*dy - uy*dx)/len
        val first = vertexCount
        for (k in 0..1) for (i in 0 until n) {
            val a = TAU*i/n
            val nx = cos(a)*ux + sin(a)*vx
            val ny = cos(a)*uy + sin(a)*vy
            val nz = sin(a)*vz
            val radius = if (k == 0) r else end
            val axial = (if (k == 0) -.24f else .24f) / len
            point(x+k*dx+radius*nx, y+k*dy+radius*ny, z+k*dz+radius*nz,
                nx+axial*dx, ny+axial*dy, nz+axial*dz, rgb, lit = lit)
        }
        join(first, n)
        caps(first, n)
    }

    private fun MeshBuilder.block(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, rgb: Int) {
        val first = vertexCount
        for (i in 0..7) {
            val sx = if ((i and 3) in 1..2) 1f else -1f
            val sz = if ((i and 2) == 0) -1f else 1f
            val up = i >= 4
            point(x+w*sx, if (up) y+h else y, z+d*sz, sx, if (up) 1f else -1f, sz, rgb,
                if (up) 1f else .74f)
        }
        join(first, 4)
        caps(first, 4)
    }

    private fun MeshBuilder.person() {
        for (s in -1..1 step 2) {
            val x = s*.166f
            val z = s*.074f
            block(x,0f,z+.048f, .076f,.144f,.142f, RUBBER)
            pole(x,.094f,z, s*.151f,.493f,z+.043f, .072f,.095f, SUIT)
            pole(s*.151f,.455f,z+.043f, s*.097f,.953f,0f, .096f,.111f, 0x142954)
        }
        // Mírně vypouklá vesta s dvojím reflexním pruhem a černým popruhem.
        fun ring(h: Float, w: Float, depth: Float, z: Float, rgb: Int) {
            for (i in 0 until 8) {
                val a = i * TAU / 8f
                point(w*cos(a), h, z + depth*sin(a), cos(a), .12f, sin(a), rgb)
            }
        }
        val torso = vertexCount
        ring(.844f,.196f,.132f,0f, SUIT)
        ring(.970f,.186f,.149f,0f, SUIT)
        ring(1.00f,.232f,.168f,0f, 0xff6711)
        ring(1.23f,.25f,.184f,.01f, 0xffed00)
        ring(1.43f,.275f,.171f,.015f, 0xffe200)
        ring(1.51f,.147f,.112f,.02f, 0xff6804)
        for (i in 0..4) join(torso+i*8, 8)
        caps(torso, 8, torso+40)
        for (s in -1..1 step 2) {
            val x = s*.123f
            val a = if (s < 0) .151f else .175f
            val b = if (s < 0) .175f else .151f
            quad(x-.039f,1.17f,a, x+.039f,1.17f,b, x+.039f,1.43f,b+.004f,
                x-.039f,1.43f,a+.004f, .93f,.99f,1f,.72f)
            quad(x+.039f,1.17f,.015f-b, x-.039f,1.17f,.015f-a, x-.039f,1.43f,.029f-a,
                x+.039f,1.43f,.029f-b, .93f,.99f,1f,.72f)
        }
        block(0f,1.036f,.003f,.226f,.065f,.178f, RUBBER)
        quad(-.020f,1.08f,.19f, .020f,1.08f,.19f, .020f,1.46f,.202f, -.020f,1.46f,.202f, .12f,.09f,.1f)

        // Zdvihnutá pravá paže, druhá přidržuje vestu před tělem.
        pole(-.211f,1.398f,.01f, -.439f,1.67f,.037f, .094f,.074f, SUIT)
        pole(-.427f,1.635f,.037f, -.51f,1.983f,.068f, .078f,.055f, 0x24639a)
        pole(-.5f,1.927f,.063f, -.514f,1.985f,.068f, .065f,.063f, AMBER)
        pole(-.51f,1.973f,.068f, -.491f,2.13f,.073f, .058f,.049f, SKIN)
        pole(.215f,1.39f,0f, .367f,1.109f,.063f, .094f,.08f, SUIT)
        pole(.365f,1.117f,.065f, .201f,1.157f,.246f, .077f,.058f, 0x24639a)
        pole(.201f,1.157f,.246f, .088f,1.20f,.22f, .059f,.061f, SKIN)

        // Tvář natočená k přilétajícímu vrtulníku. Pod kšiltem zůstane vidět čelo a oči.
        pole(0f,1.46f,.018f, 0f,1.59f,.034f, .078f,.077f, SKIN)
        val head = vertexCount
        ring(1.536f,.081f,.086f,.056f, 0xb65a40)
        ring(1.614f,.114f,.128f,.045f, SKIN)
        ring(1.724f,.117f,.126f,.019f, 0xf4af72)
        ring(1.774f,.104f,.1f,.013f, 0x532e29)
        for (i in 0..2) join(head+i*8, 8)
        caps(head, 8, head+24)
        pole(0f,1.722f,.009f, 0f,1.805f,-.009f, .141f,.092f, RED, 8)
        quad(-.114f,1.73f,.056f, -.098f,1.755f,.213f, .098f,1.755f,.213f, .114f,1.73f,.056f, .99f,.21f,.04f)
        for (s in -1..1 step 2) {
            val x = s*.045f
            quad(x-.014f,1.661f,.157f, x+.014f,1.661f,.157f, x+.014f,1.686f,.151f,
                x-.014f,1.686f,.151f, .10f,.065f,.052f)
        }
    }
}
