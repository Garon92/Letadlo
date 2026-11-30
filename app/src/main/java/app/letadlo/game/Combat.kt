package app.letadlo.game

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class Rocket(var x: Float, var y: Float, var z: Float, val vx: Float, val vy: Float, val vz: Float) {
    var age = 0f
    var trail = 0f
    /** Poloha na začátku snímku – zásah cíle se hledá na celé uletěné úsečce. */
    var px = x
    var py = y
    var pz = z
}

/** Volně padající bomba. */
class Bomb(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float) {
    var age = 0f
    var trail = 0f
}

enum class Weapon { NONE, ROCKETS, BOMBS, CANNON }

/** Dělová koule vzducholodi – letí po balistickém oblouku. */
class Shell(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float) {
    var age = 0f
    var trail = 0f
    var px = x
    var py = y
    var pz = z
}

/** Ohnivá koule s kouřem. */
class Blast(val x: Float, val y: Float, val z: Float, val size: Float) {
    var age = 0f
}

/** Obláček kouře (stopa rakety, kouř z trosek). */
class Puff(val x: Float, var y: Float, val z: Float, val size: Float, val dark: Boolean, val life: Float, val rise: Float) {
    var age = 0f
}

/** Hořící trosky. */
class Fire(val x: Float, val y: Float, val z: Float, val size: Float) {
    var age = 0f
    var smoke = 0f
}

/**
 * Rakety stíhačky a následky výbuchů: ohnivé koule, rozmetané auta a lidé,
 * zřícené budovy, ohořelá zem a hořící trosky.
 */
class Combat(private val world: World, private val life: Life, seed: Long = 11L) {

    companion object {
        const val ROCKET_SPEED = 500f
        const val ROCKET_LIFE = 6f
        const val FIRE_INTERVAL = 0.18f
        const val ROCKET_BLAST = 55f
        const val MAX_SCORCHES = 80
        const val MAX_FIRES = 40
        const val MAX_PUFFS = 900
        const val FIRE_LIFE = 45f
        const val BLAST_LIFE = 5f
        const val BOMB_INTERVAL = 0.55f
        const val BOMB_BLAST = 140f
        const val BOMB_LIFE = 40f
        const val CANNON_INTERVAL = 0.45f
        const val CANNON_SPEED = 230f
        const val CANNON_LIFT = 10f
        const val CANNON_BLAST = 48f
        const val SHELL_LIFE = 14f
        private const val G = 9.81f
        private const val BOMB_DRAG = 0.02f

        fun weaponFor(type: AircraftType): Weapon = when (type) {
            AircraftType.FIGHTER -> Weapon.ROCKETS
            AircraftType.BOMBER -> Weapon.BOMBS
            AircraftType.AIRSHIP -> Weapon.CANNON
            else -> Weapon.NONE
        }
    }

    val bombs = ArrayList<Bomb>()
    val shells = ArrayList<Shell>()

    val rockets = ArrayList<Rocket>()
    val blasts = ArrayList<Blast>()
    val puffs = ArrayList<Puff>()
    val fires = ArrayList<Fire>()
    val scorches = ArrayList<MeshData>()

    /** Chunky s nově zničenými budovami – renderer je přestaví. */
    val dirtyChunks = ArrayList<Long>()

    /** Výbuchy od posledního přečtení (x, y, z, poloměr) – čtou je mise. */
    val recentExplosions = ArrayList<FloatArray>()

    /** Tlačítko palby je stisknuté. */
    @Volatile var trigger = false

    /** Počet vypuštěných raket / výbuchů od posledního přečtení (pro zvuk). */
    var launches = 0
    var booms = 0

    private val rnd = Random(seed)
    private var cooldown = 0f
    private var side = 1f

    /** Vyčistí letící střely a kouř (zničení ve světě zůstává). */
    fun reset() {
        rockets.clear()
        bombs.clear()
        shells.clear()
        blasts.clear()
        puffs.clear()
        trigger = false
        cooldown = 0f
    }

    fun update(dt: Float, f: FlightModel, weapon: Weapon) {
        cooldown -= dt
        if (weapon != Weapon.NONE && trigger && f.phase != FlightPhase.CRASHED && cooldown <= 0f) {
            when (weapon) {
                Weapon.ROCKETS -> {
                    fire(f)
                    cooldown = FIRE_INTERVAL
                }
                Weapon.BOMBS -> {
                    dropBomb(f)
                    cooldown = BOMB_INTERVAL
                }
                Weapon.CANNON -> {
                    fireCannon(f)
                    cooldown = CANNON_INTERVAL
                }
                Weapon.NONE -> Unit
            }
        }
        updateRockets(dt)
        updateBombs(dt)
        updateShells(dt)

        val bi = blasts.iterator()
        while (bi.hasNext()) {
            val b = bi.next()
            b.age += dt
            if (b.age > BLAST_LIFE) bi.remove()
        }
        val fi = fires.iterator()
        while (fi.hasNext()) {
            val fire = fi.next()
            fire.age += dt
            fire.smoke += dt
            if (fire.age < FIRE_LIFE * 0.85f && fire.smoke > 0.14f) {
                fire.smoke = 0f
                puffs.add(
                    Puff(
                        fire.x + (rnd.nextFloat() - 0.5f) * fire.size, fire.y + 1f,
                        fire.z + (rnd.nextFloat() - 0.5f) * fire.size, 2f + fire.size * 0.5f, true, 6f, 7f,
                    )
                )
            }
            if (fire.age > FIRE_LIFE) fi.remove()
        }
        val pi = puffs.iterator()
        while (pi.hasNext()) {
            val p = pi.next()
            p.age += dt
            p.y += p.rise * dt
            if (p.age > p.life) pi.remove()
        }
        while (puffs.size > MAX_PUFFS) puffs.removeAt(0)
    }

    /** Raketa vybuchne hned (zásah vzdušného cíle). */
    /** Dělová koule vybuchne hned (zásah piráta). */
    fun detonateShell(s: Shell) {
        if (shells.remove(s)) explosion(s.x, s.y, s.z, CANNON_BLAST)
    }

    private var cannonSide = 1f

    /** Výstřel z mosazných děl na přídi gondoly – střídavě levé a pravé. */
    fun fireCannon(f: FlightModel) {
        velocity(f, tmpV)
        val fx = sin(f.heading)
        val fz = -cos(f.heading)
        cannonSide = -cannonSide
        val mx = f.x + fx * 15f + fz * -2.4f * cannonSide
        val mz = f.z + fz * 15f + fx * 2.4f * cannonSide
        shells.add(
            Shell(
                mx, f.y - 10.5f, mz,
                tmpV[0] + fx * CANNON_SPEED, tmpV[1] + CANNON_LIFT, tmpV[2] + fz * CANNON_SPEED,
            )
        )
        launches++
    }

    /** Kde bude dělová koule za [t] sekund (pro zaměřovač). */
    fun predictCannon(f: FlightModel, t: Float, out: FloatArray) {
        velocity(f, tmpV)
        val fx = sin(f.heading)
        val fz = -cos(f.heading)
        out[0] = f.x + fx * 15f + (tmpV[0] + fx * CANNON_SPEED) * t
        out[1] = f.y - 10.5f + (tmpV[1] + CANNON_LIFT) * t - 0.5f * 9.81f * t * t
        out[2] = f.z + fz * 15f + (tmpV[2] + fz * CANNON_SPEED) * t
    }

    private fun updateShells(dt: Float) {
        val it = shells.iterator()
        while (it.hasNext()) {
            val s = it.next()
            s.age += dt
            s.px = s.x; s.py = s.y; s.pz = s.z
            val v = sqrt(s.vx * s.vx + s.vy * s.vy + s.vz * s.vz)
            val steps = max(1, (v * dt / 6f).toInt())
            val sdt = dt / steps
            var hit = false
            for (k in 0 until steps) {
                s.vy -= 9.81f * sdt
                s.x += s.vx * sdt
                s.y += s.vy * sdt
                s.z += s.vz * sdt
                val ground = max(world.groundHeight(s.x, s.z), World.SEA_LEVEL)
                if (s.y <= ground) {
                    s.y = ground
                    hit = true
                    break
                }
                if (world.hitObstacleCached(s.x, s.y, s.z, 0.8f, null) != null) {
                    hit = true
                    break
                }
            }
            s.trail += dt
            while (s.trail > 0.05f) {
                s.trail -= 0.05f
                puffs.add(Puff(s.x, s.y, s.z, 1f, false, 1.3f, 0.4f))
            }
            if (hit) {
                explosion(s.x, s.y, s.z, CANNON_BLAST)
                it.remove()
            } else if (s.age > SHELL_LIFE) {
                it.remove()
            }
        }
    }

    fun detonate(r: Rocket) {
        if (rockets.remove(r)) explosion(r.x, r.y, r.z, ROCKET_BLAST)
    }

    /** Raketa z křídla, letí přesně ve směru nosu (tam, kam míří zaměřovač). */
    fun fire(f: FlightModel) {
        val ch = cos(f.heading)
        val sh = sin(f.heading)
        val cp = cos(f.pitch)
        val sp = sin(f.pitch)
        val fx = sh * cp
        val fy = sp
        val fz = -ch * cp
        val cb = cos(f.bank)
        val sb = sin(f.bank)
        // pravá strana letadla (s ohledem na náklon)
        val rx = ch * cb
        val ry = -sb
        val rz = sh * cb
        side = -side
        val off = 2.6f * side
        val speed = f.speed + ROCKET_SPEED
        rockets.add(
            Rocket(
                f.x + rx * off + fx * 2f, f.y + ry * off - 0.4f + fy * 2f, f.z + rz * off + fz * 2f,
                fx * speed, fy * speed, fz * speed,
            )
        )
        launches++
    }

    /** Rychlost letadla jako vektor (stejně jako ho posouvá letový model). */
    private fun velocity(f: FlightModel, out: FloatArray) {
        val cp = cos(f.pitch)
        out[0] = sin(f.heading) * cp * f.speed
        out[1] = f.verticalSpeed
        out[2] = -cos(f.heading) * cp * f.speed
    }

    private val tmpV = FloatArray(3)

    /** Bomba z pumovnice pod trupem – zdědí rychlost letadla a padá. */
    fun dropBomb(f: FlightModel) {
        velocity(f, tmpV)
        bombs.add(Bomb(f.x, f.y - 2.2f, f.z, tmpV[0], tmpV[1] - 2f, tmpV[2]))
        launches++
    }

    private fun updateBombs(dt: Float) {
        val it = bombs.iterator()
        while (it.hasNext()) {
            val b = it.next()
            b.age += dt
            val v = sqrt(b.vx * b.vx + b.vy * b.vy + b.vz * b.vz)
            val steps = max(1, (v * dt / 6f).toInt())
            val sdt = dt / steps
            var hit = false
            for (s in 0 until steps) {
                stepBomb(b, sdt)
                val ground = max(world.groundHeight(b.x, b.z), World.SEA_LEVEL)
                if (b.y <= ground) {
                    b.y = ground
                    hit = true
                    break
                }
                if (world.hitObstacleCached(b.x, b.y, b.z, 1f, null) != null) {
                    hit = true
                    break
                }
            }
            b.trail += dt
            while (b.trail > 0.06f) {
                // kouřová stopa, ať je oblouk pádu dobře vidět
                b.trail -= 0.06f
                puffs.add(Puff(b.x, b.y, b.z, 1.6f, false, 1.8f, 0.3f))
            }
            if (hit) {
                explosion(b.x, b.y, b.z, BOMB_BLAST)
                it.remove()
            } else if (b.age > BOMB_LIFE) {
                it.remove()
            }
        }
    }

    private fun stepBomb(b: Bomb, dt: Float) {
        val k = 1f - BOMB_DRAG * dt
        b.vx *= k
        b.vz *= k
        b.vy = (b.vy - G * dt) * k
        b.x += b.vx * dt
        b.y += b.vy * dt
        b.z += b.vz * dt
    }

    private val probe = Bomb(0f, 0f, 0f, 0f, 0f, 0f)

    /** Kam by teď puštěná bomba dopadla (pro zaměřovací kruh). Vrací false, když nedopadne do 30 s. */
    fun predictBombImpact(f: FlightModel, out: FloatArray): Boolean {
        velocity(f, tmpV)
        probe.x = f.x; probe.y = f.y - 2.2f; probe.z = f.z
        probe.vx = tmpV[0]; probe.vy = tmpV[1] - 2f; probe.vz = tmpV[2]
        var t = 0f
        while (t < 30f) {
            stepBomb(probe, 0.1f)
            t += 0.1f
            val ground = max(world.groundHeight(probe.x, probe.z), World.SEA_LEVEL)
            if (probe.y <= ground) {
                out[0] = probe.x; out[1] = ground; out[2] = probe.z
                return true
            }
        }
        return false
    }

    private fun updateRockets(dt: Float) {
        val it = rockets.iterator()
        while (it.hasNext()) {
            val r = it.next()
            r.age += dt
            r.px = r.x; r.py = r.y; r.pz = r.z
            val v = sqrt(r.vx * r.vx + r.vy * r.vy + r.vz * r.vz)
            val steps = max(1, (v * dt / 6f).toInt())
            val sdt = dt / steps
            var hit = false
            for (s in 0 until steps) {
                r.x += r.vx * sdt
                r.y += r.vy * sdt
                r.z += r.vz * sdt
                val ground = max(world.groundHeight(r.x, r.z), World.SEA_LEVEL)
                if (r.y <= ground) {
                    r.y = ground
                    hit = true
                    break
                }
                if (world.hitObstacleCached(r.x, r.y, r.z, 1.2f, null) != null) {
                    hit = true
                    break
                }
            }
            r.trail += dt
            while (r.trail > 0.035f) {
                r.trail -= 0.035f
                puffs.add(Puff(r.x, r.y, r.z, 0.9f, false, 1.1f, 0.6f))
            }
            if (hit) {
                explosion(r.x, r.y, r.z, ROCKET_BLAST)
                it.remove()
            } else if (r.age > ROCKET_LIFE) {
                it.remove()
            }
        }
    }

    /** Výbuch: ohnivá koule, rozházená auta a lidé, zničené stavby, spálená zem. Vrací počet zasažených. */
    fun explosion(x: Float, y: Float, z: Float, radius: Float): Int {
        blasts.add(Blast(x, y, z, radius / ROCKET_BLAST))
        booms++
        recentExplosions.add(floatArrayOf(x, y, z, radius))
        while (recentExplosions.size > 64) recentExplosions.removeAt(0)
        val hit = life.explode(x, y, z, radius)
        val rep = world.damage(x, y, z, radius * 0.42f)
        dirtyChunks.addAll(rep.chunks)
        for (fp in rep.fires) if (fires.size < MAX_FIRES) fires.add(Fire(fp[0], fp[1], fp[2], fp[3]))
        val gh = world.groundHeight(x, z)
        if (gh >= World.SEA_LEVEL - 0.5f && y - gh < radius * 0.7f) addScorch(x, z, radius * 0.38f)
        return hit
    }

    private fun addScorch(x: Float, z: Float, r: Float) {
        val mb = MeshBuilder(64)
        val seg = 14
        val ringR = floatArrayOf(0.35f, 0.72f, 1f)
        val alpha = floatArrayOf(0.9f, 0.72f, 0f)
        val center = mb.vertex(x, world.groundHeight(x, z) + 0.3f, z, 0f, 1f, 0f, 0.04f, 0.035f, 0.03f, 0.92f)
        val rings = Array(3) { IntArray(seg) }
        for (k in 0 until 3) for (s in 0 until seg) {
            val a = (2.0 * PI * s / seg).toFloat()
            val rr = r * ringR[k] * (0.8f + 0.4f * rnd.nextFloat())
            val px = x + cos(a) * rr
            val pz = z + sin(a) * rr
            val c = 0.05f + 0.035f * k
            rings[k][s] = mb.vertex(px, world.groundHeight(px, pz) + 0.3f, pz, 0f, 1f, 0f, c, c * 0.85f, c * 0.7f, alpha[k])
        }
        for (s in 0 until seg) {
            val s1 = (s + 1) % seg
            mb.tri(center, rings[0][s1], rings[0][s])
            for (k in 0 until 2) {
                mb.tri(rings[k][s], rings[k][s1], rings[k + 1][s1])
                mb.tri(rings[k][s], rings[k + 1][s1], rings[k + 1][s])
            }
        }
        scorches.add(mb.build())
        while (scorches.size > MAX_SCORCHES) scorches.removeAt(0)
    }
}
