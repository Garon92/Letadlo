package app.letadlo.game

import java.util.concurrent.atomic.AtomicBoolean

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class Rocket(var x: Float, var y: Float, var z: Float, val vx: Float, val vy: Float, val vz: Float) {
    var age = 0f
    val trail = SmokeTrail(x, y, z, size = 0.9f, life = 2.2f, every = 0.045f)
    /** Poloha na začátku snímku – zásah cíle se hledá na celé uletěné úsečce. */
    var px = x
    var py = y
    var pz = z
}

/** Volně padající bomba. */
class Bomb(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float) {
    var age = 0f
    // kouřová stopa, ať je oblouk pádu dobře vidět
    val trail = SmokeTrail(x, y, z, size = 1.3f, life = 2.4f, every = 0.07f)
}

enum class Weapon { NONE, ROCKETS, BOMBS, CANNON }

/** Dělová koule vzducholodi – letí po balistickém oblouku. */
class Shell(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float) {
    var age = 0f
    val trail = SmokeTrail(x, y, z, size = 0.9f, life = 1.7f, every = 0.05f)
    var px = x
    var py = y
    var pz = z
}

/** Kouřová stopa za střelou: bod, na který naváže další díl. */
class SmokeTrail(var x: Float, var y: Float, var z: Float, val size: Float, val life: Float, val every: Float) {
    /** Čas od posledního dílu a délka celé stopy (kresba kouře v ní plynule pokračuje). */
    var time = 0f
    var length = 0f
}

/** Ohnivá koule s kouřem. Na zemi zvedne prach barvy [dust], na hladině tříšť. */
class Blast(
    val x: Float, val y: Float, val z: Float, val size: Float,
    val surface: Int, val slopeX: Float, val slopeZ: Float, val dust: FloatArray,
) {
    var age = 0f

    companion object {
        const val AIR = 0
        const val GROUND = 1
        const val WATER = 2
    }
}

/** Obláček kouře (z trosek, pára z komínku) nebo jeden díl stopy za střelou. */
class Puff(var x: Float, var y: Float, var z: Float, val size: Float, val dark: Boolean, val life: Float, val rise: Float) {
    var age = 0f
    val seed = Noise.hash01((x * 8f).toInt(), (z * 8f).toInt(), (y * 8f).toInt())

    /** Díl stopy sahá od [fromX].. (o [lead] sekund starší konec) k (x, y, z). */
    var trail = false
    /** První díl stopy: u místa výstřelu se kouř teprve rodí, jinak by tam končil rovným řezem. */
    var first = false
    var fromX = 0f
    var fromY = 0f
    var fromZ = 0f
    var lead = 0f
    /** Konec dílu na stopě a jeho délka (m). */
    var along = 0f
    var length = 0f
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
        internal const val ROCKET_MARGIN = 5f
        const val FIRE_INTERVAL = 0.18f
        const val ROCKET_BLAST = 55f
        const val MAX_SCORCHES = 80
        const val MAX_FIRES = 40
        const val MAX_PUFFS = 900
        const val FIRE_LIFE = 45f
        const val BLAST_LIFE = 6f
        const val BOMB_INTERVAL = 0.55f
        const val BOMB_BLAST = 140f
        const val BOMB_LIFE = 40f
        internal const val SHELL_MARGIN = 6f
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
    private var wreck: Fire? = null
    val scorches = ArrayList<MeshData>()

    /** Chunky s nově zničenými budovami – renderer je přestaví. */
    val dirtyChunks = linkedSetOf<Long>()

    /** Výbuchy od posledního přečtení (x, y, z, poloměr) – čtou je mise. */
    val recentExplosions = ArrayList<FloatArray>()

    /** I krátké klepnutí mezi dvěma snímky vyvolá jeden pokus o výstřel. */
    private val pressed = AtomicBoolean()
    @Volatile var trigger = false
        set(value) {
            if (value && !field) pressed.set(true)
            field = value
        }

    fun cancelTrigger() {
        trigger = false
        pressed.set(false)
    }

    /** Počet vypuštěných raket / výbuchů od posledního přečtení (pro zvuk). */
    var launches = 0
    var booms = 0

    private val rnd = Random(seed)
    private var cooldown = 0f
    internal val readyToFire: Boolean get() = cooldown <= 0f
    private var side = 1f

    /** Po návratu do letu nesmí před pilotem dál hořet jeho vlastní stroj. */
    internal fun igniteWreck(f: FlightModel, size: Float) {
        if (f.crashReason == CrashReason.MIDAIR || f.crashReason == CrashReason.BALLOON ||
            f.crashReason == CrashReason.WATER ||
            fires.size >= MAX_FIRES || world.isWater(f.x, f.z)) return
        val fire = Fire(f.x, world.surfaceHeight(f.x, f.z), f.z, size)
        wreck = fire
        fires.add(fire)
    }

    /** Vyčistí letící střely a kouř (zničení ve světě zůstává). */
    fun reset() {
        rockets.clear()
        bombs.clear()
        shells.clear()
        blasts.clear()
        puffs.clear()
        wreck?.let { fires.remove(it) }
        wreck = null
        cancelTrigger()
        side = 1f
        cannonSide = 1f
        cooldown = 0f
    }

    fun update(dt: Float, f: FlightModel, weapon: Weapon) {
        cooldown -= dt
        val tap = pressed.get() && pressed.getAndSet(false)
        if (weapon != Weapon.NONE && (trigger || tap) && f.phase != FlightPhase.CRASHED && cooldown <= 0f) {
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
            // při mnoha požárech řidší kouř z každého – průhledné vrstvy by zdržovaly kreslení
            if (fire.age < FIRE_LIFE * 0.85f && fire.smoke > 0.26f + 0.02f * fires.size) {
                fire.smoke = 0f
                puffs.add(
                    Puff(
                        fire.x + (rnd.nextFloat() - 0.5f) * fire.size, fire.y + fire.size * 0.9f,
                        fire.z + (rnd.nextFloat() - 0.5f) * fire.size, 2f + fire.size * 0.5f, true, 7f, 7f,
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
            if (p.trail) {
                p.fromY += p.rise * dt
            } else {
                p.x += World.WIND_X * dt
                p.z += World.WIND_Z * dt
            }
            if (p.age > p.life) pi.remove()
        }
        while (puffs.size > MAX_PUFFS) puffs.removeAt(0)
    }

    /** Prodlouží stopu střely do bodu (x, y, z); [last] ji dotáhne až k místu výbuchu. */
    private fun leaveTrail(t: SmokeTrail, x: Float, y: Float, z: Float, rise: Float, dt: Float, last: Boolean) {
        t.time += dt
        if (t.time < t.every && !last) return
        val dx = x - t.x
        val dy = y - t.y
        val dz = z - t.z
        val p = Puff(x, y, z, t.size, false, t.life, rise)
        p.trail = true
        p.first = t.length == 0f
        p.fromX = t.x; p.fromY = t.y; p.fromZ = t.z
        p.lead = t.time
        p.length = sqrt(dx * dx + dy * dy + dz * dz)
        t.length += p.length
        p.along = t.length
        puffs.add(p)
        t.x = x; t.y = y; t.z = z
        t.time = 0f
    }

    /** Dělová koule vybuchne hned (zásah piráta). */
    fun detonateShell(s: Shell) {
        if (shells.remove(s)) explosion(s.x, s.y, s.z, CANNON_BLAST)
    }

    private var cannonSide = 1f

    /** Stejné ústí i rychlost pro výstřel a zaměřovač, levé a pravé dělo se střídají. */
    private inline fun nextCannon(f: FlightModel, use: (Float, Float, Float, Float, Float, Float) -> Unit) {
        velocity(f, tmpV)
        val fx = sin(f.heading)
        val fz = -cos(f.heading)
        val side = -2.4f * cannonSide
        use(
            f.x + fx * 15f - fz * side, f.y - 10.5f, f.z + fz * 15f + fx * side,
            tmpV[0] + fx * CANNON_SPEED, tmpV[1] + CANNON_LIFT, tmpV[2] + fz * CANNON_SPEED,
        )
    }

    fun fireCannon(f: FlightModel) {
        nextCannon(f) { x, y, z, vx, vy, vz -> shells.add(Shell(x, y, z, vx, vy, vz)) }
        cannonSide = -cannonSide
        launches++
    }

    /** Kde bude příští dělová koule za [t] sekund. */
    fun predictCannon(f: FlightModel, t: Float, out: FloatArray) {
        nextCannon(f) { x, y, z, vx, vy, vz ->
            out[0] = x + vx * t
            out[1] = y + vy * t - 0.5f * G * t * t
            out[2] = z + vz * t
        }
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
                s.x += s.vx * sdt
                s.y += (s.vy - 0.5f * G * sdt) * sdt
                s.vy -= G * sdt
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
            leaveTrail(s.trail, s.x, s.y, s.z, 0.4f, dt, hit)
            if (hit) {
                explosion(s.x, s.y, s.z, CANNON_BLAST)
                it.remove()
            } else if (s.age > SHELL_LIFE) {
                it.remove()
            }
        }
    }

    /** Raketa vybuchne hned (zásah vzdušného cíle). */
    fun detonate(r: Rocket) {
        if (rockets.remove(r)) explosion(r.x, r.y, r.z, ROCKET_BLAST)
    }

    /** Stejná strana křídla a rychlost pro nápovědu i skutečný výstřel. */
    private inline fun <T> nextRocket(f: FlightModel, use: (Float, Float, Float, Float, Float, Float) -> T): T {
        val ch = cos(f.heading)
        val sh = sin(f.heading)
        val cp = cos(f.pitch)
        val fx = sh * cp
        val fy = sin(f.pitch)
        val fz = -ch * cp
        val off = -2.6f * side
        val across = cos(f.bank) * off
        val speed = f.speed + ROCKET_SPEED
        return use(
            f.x + ch * across + fx * 2f, f.y - sin(f.bank) * off - 0.4f + fy * 2f,
            f.z + sh * across + fz * 2f, fx * speed, fy * speed, fz * speed,
        )
    }

    /** Balon se pomalu pohybuje. Barva značky ukazuje zamíření, bez navádění střely. */
    internal fun aligned(f: FlightModel, g: Goal): Boolean {
        if (f.phase != FlightPhase.AIRBORNE || g.dead || g.style != TargetStyle.BALLOON) return false
        return nextRocket(f) { x, y, z, vx, vy, vz ->
            val dx = g.x - x
            val dy = g.y - y
            val dz = g.z - z
            val ux = vx - g.vx
            val uz = vz - g.vz
            val t = (dx * ux + dy * vy + dz * uz) / (ux * ux + vy * vy + uz * uz)
            val ex = dx - t * ux
            val ey = dy - t * vy
            val ez = dz - t * uz
            val radius = g.radius + ROCKET_MARGIN
            t > 0f && t < ROCKET_LIFE && ex * ex + ey * ey + ez * ez < radius * radius
        }
    }

    /** Raketa z křídla, letí přesně ve směru nosu (tam, kam míří zaměřovač). */
    fun fire(f: FlightModel) {
        nextRocket(f) { x, y, z, vx, vy, vz -> rockets.add(Rocket(x, y, z, vx, vy, vz)) }
        side = -side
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
                if (bombHit(b)) {
                    hit = true
                    break
                }
            }
            leaveTrail(b.trail, b.x, b.y, b.z, 0.3f, dt, hit)
            if (hit) {
                explosion(b.x, b.y, b.z, BOMB_BLAST)
                it.remove()
            } else if (b.age > BOMB_LIFE) {
                it.remove()
            }
        }
    }

    private fun bombHit(b: Bomb): Boolean {
        val ground = world.surfaceHeight(b.x, b.z)
        if (b.y > ground) return world.hitObstacleCached(b.x, b.y, b.z, 1f, null) != null
        b.y = ground
        return true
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
        // Mimo město jsou nejvyšší překážky oblouky a větrníky. Rezerva počítá
        // i s pohybem za desetinu sekundy. Ve výšce stačí číst samotný terén.
        val ceiling = if (world.hasCity) 440f else 220f
        val dt = 1f / 60f
        for (i in 0 until 300) {
            val x = probe.x; val y = probe.y; val z = probe.z
            val vx = probe.vx; val vy = probe.vy; val vz = probe.vz
            // Stejná integrace jako při 60 fps, dražší dotazy jen po 0,1 s.
            repeat(6) { stepBomb(probe, dt) }
            val clearance = probe.y - world.surfaceHeight(probe.x, probe.z)
            if (clearance > ceiling) continue
            if (clearance > 0f) {
                // Rozšířený dotaz pokryje celý úsek včetně hran střech a tenkých stěn.
                val dx = probe.x - x; val dy = probe.y - y; val dz = probe.z - z
                // Střed úseku a půlka délky místo jeho konce a celé délky.
                // Rezerva 10 cm pokryje průhyb za 0,1 s i zaokrouhlení.
                val reach = 1.1f + 0.5f * sqrt(dx * dx + dy * dy + dz * dz)
                if (world.hitObstacleCached(x + dx * 0.5f, y + dy * 0.5f, z + dz * 0.5f, reach, null) == null) continue
            }
            // Nablízku je překážka nebo zem. Vrať se na začátek úseku a ověř
            // skutečný kontakt s poloměrem bomby, ne s rozšířenou obálkou.
            probe.x = x; probe.y = y; probe.z = z
            probe.vx = vx; probe.vy = vy; probe.vz = vz
            repeat(6) {
                stepBomb(probe, dt)
                if (bombHit(probe)) {
                    out[0] = probe.x; out[1] = probe.y; out[2] = probe.z
                    return true
                }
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
            leaveTrail(r.trail, r.x, r.y, r.z, 0.6f, dt, hit)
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
        val gh = world.groundHeight(x, z)
        val surface = when {
            y - max(gh, World.SEA_LEVEL) > radius * 0.22f -> Blast.AIR
            gh < World.SEA_LEVEL - 0.5f -> Blast.WATER
            else -> Blast.GROUND
        }
        // sklon svahu, ať se prach rozlétne po něm (ne skrz kopec)
        val d = radius * 0.3f
        val slopeX = if (surface == Blast.GROUND) (world.groundHeight(x + d, z) - world.groundHeight(x - d, z)) / (2f * d) else 0f
        val slopeZ = if (surface == Blast.GROUND) (world.groundHeight(x, z + d) - world.groundHeight(x, z - d)) / (2f * d) else 0f
        blasts.add(Blast(x, y, z, radius / ROCKET_BLAST, surface, slopeX, slopeZ, world.dust))
        booms++
        recentExplosions.add(floatArrayOf(x, y, z, radius))
        while (recentExplosions.size > 64) recentExplosions.removeAt(0)
        val hit = life.explode(x, y, z, radius)
        val rep = world.damage(x, y, z, radius * 0.42f)
        dirtyChunks.addAll(rep.chunks)
        for (fp in rep.fires) if (fires.size < MAX_FIRES) fires.add(Fire(fp[0], fp[1], fp[2], fp[3]))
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
