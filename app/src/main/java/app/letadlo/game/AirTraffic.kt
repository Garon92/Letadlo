package app.letadlo.game

import java.util.Random
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Jeden zvuk průletu. Vteřiny do největšího přiblížení mohou být těsně pod nulou. */
class TrafficPass(val type: AircraftType, val miss: Float, val speed: Float, val eta: Float)

/** Cizí letadlo na obloze (jen letí, nestřílí). */
class AiPlane(val type: AircraftType) {
    var active = false
    var x = 0f
    var y = 0f
    var z = 0f
    var heading = 0f
    var pitch = 0f
    var bank = 0f
    var speed = 0f
    /** Rychlost zatáčení (rad/s) – občas se změní, ať trasy nejsou jen přímky. */
    var turn = 0f
    var turnTimer = 0f
    /** Výška nad terénem, ve které letí. */
    var agl = 300f
    var propeller = 0f
    /** Hráč kolem něj už těsně proletěl (body jen jednou za přiblížení). */
    var passed = false
    internal var closeThisFrame = false
    // poloha na začátku kroku (srážka se hledá na celé uletěné dráze)
    var px = 0f
    var py = 0f
    var pz = 0f
}

/**
 * Letecký provoz kolem hráče: dopravní letadla vysoko, sportovní a vrtulníky
 * nízko, občas stíhačka. Objevují se v mlze před hráčem, křižují mu cestu
 * a za ním zase mizí. Srážka s nimi znamená konec letu.
 */
class AirTraffic(private val world: World, seed: Long = 23L) {

    companion object {
        val TYPES = arrayOf(
            AircraftType.AIRLINER, AircraftType.SPORT, AircraftType.HELICOPTER,
            AircraftType.AIRLINER, AircraftType.FIGHTER,
        )
        /** Těsný průlet kolem cizího letadla (m). */
        const val NEAR_PASS = 80f
        private val GEOM_AIRLINER = floatArrayOf(19f, 3f, 17f, 1.2f, -2f)
        private val GEOM_FIGHTER = floatArrayOf(7.7f, 1.1f, 5f, 0.8f, -3.5f)
        private val GEOM_HELI = floatArrayOf(5f, 1.3f, 5.6f, 0.4f, 0f)
        private val GEOM_SPORT = floatArrayOf(3.8f, 0.9f, 5.2f, 0.6f, 0.3f)
    }

    /** Letadla se rodí až za mlhou, ať se neobjevují z ničeho nic (nastaví renderer podle dohledu). */
    var spawnMin = 2600f
        private set
    var spawnMax = 5200f
        private set
    var despawn = 7500f
        private set

    fun setViewDistance(fogEnd: Float) {
        spawnMin = max(2600f, fogEnd + 250f)
        spawnMax = spawnMin + 2600f
        despawn = spawnMax + 2300f
    }

    var planes = Array(TYPES.size) { AiPlane(TYPES[it]) }
        private set
    internal var team: DisplayTeam? = null
        private set
    internal fun inFormation(p: AiPlane): Boolean = p === partner || team?.contains(p) == true
    var flyby: TrafficPass? = null
        private set
    private var formation: Formation? = null
    val partner: AiPlane? get() = formation?.plane
    val formationSeconds: Float get() = team?.seconds ?: formation?.seconds ?: 0f
    private val rnd = Random(seed)
    private var spawnTimer = 1.5f
    private var lastFx = Float.NaN
    private var lastFy = 0f
    private var lastFz = 0f

    fun reset() {
        flyby = null
        formation = null
        team = null
        for (p in planes) {
            p.active = false
            p.closeThisFrame = false
        }
        spawnTimer = 1.5f
        lastFx = Float.NaN
    }

    /** Pouze na začátku volného letu nad kaňonem, ještě před prvním snímkem. */
    fun startPair(f: FlightModel) {
        if (world.map != MapType.CANYONS || f.type != AircraftType.SPORT ||
            f.phase != FlightPhase.AIRBORNE || f.y < Canyon.CLEAR) return
        val sport = planes.firstOrNull { it.type == AircraftType.SPORT && !it.active } ?: return
        formation = Formation(sport, f)
    }

    /** Místa navíc patří pouze letce. Obvyklý provoz dál používá původních pět. */
    internal fun startTeam(f: FlightModel) {
        if (world.map != MapType.CANYONS || f.type != AircraftType.FIGHTER ||
            f.phase != FlightPhase.AIRBORNE || f.y < Canyon.CLEAR || f.airTime > 0f) return
        val n = TYPES.size
        if (planes.size == n) planes += Array(3) { AiPlane(AircraftType.FIGHTER) }
        team = DisplayTeam(planes[n], planes[n + 1], planes[n + 2], f)
    }

    fun activeCount(): Int = planes.count { it.active }

    fun update(dt: Float, f: FlightModel) {
        flyby = null
        if (dt <= 0f) return
        val fx0 = if (lastFx.isNaN()) f.x else lastFx
        val fy0 = if (lastFx.isNaN()) f.y else lastFy
        val fz0 = if (lastFx.isNaN()) f.z else lastFz
        lastFx = f.x
        lastFy = f.y
        lastFz = f.z
        val jets = team
        jets?.step(dt, f)
        for (p in planes) {
            if (!p.active) continue
            if (jets == null || p !in jets) {
                p.px = p.x; p.py = p.y; p.pz = p.z
                val pair = formation
                if (pair != null && p === pair.plane) pair.step(dt, f) else step(p, dt)
            }
            val dx = p.x - f.x
            val dz = p.z - f.z
            if (dx * dx + dz * dz > despawn * despawn) {
                if (p === partner) formation = null
                p.active = false
            }
        }
        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawnTimer = 4f + rnd.nextFloat() * 7f
            // náhodné volné místo, ať se druhy letadel střídají
            val start = rnd.nextInt(TYPES.size)
            for (i in TYPES.indices) {
                val p = planes[(start + i) % TYPES.size]
                if (!p.active) {
                    spawn(p, f)
                    break
                }
            }
        }
        if (f.phase == FlightPhase.AIRBORNE) {
            for (p in planes) {
                if (!p.active) continue
                // vzájemná poloha na začátku a na konci kroku – i rychlé míjení se projde po kouscích
                val r0x = fx0 - p.px
                val r0y = fy0 - p.py
                val r0z = fz0 - p.pz
                val r1x = f.x - p.x
                val r1y = f.y - p.y
                val r1z = f.z - p.z
                val ddx = r1x - r0x
                val ddy = r1y - r0y
                val ddz = r1z - r0z
                // Nejkratší vzdálenost na úseku snímku. Letadla mimo tuto kouli
                // nemohou zasáhnout ani křídlem. Není nutné je po 2,5 m vzorkovat.
                val length2 = ddx * ddx + ddy * ddy + ddz * ddz
                val at = if (length2 < .000001f) 0f else -(r0x * ddx + r0y * ddy + r0z * ddz) / length2
                val closest = at.coerceIn(0f, 1f)
                val mx = r0x + ddx * closest
                val my = r0y + ddy * closest
                val mz = r0z + ddz * closest
                val miss2 = mx * mx + my * my + mz * mz
                p.closeThisFrame = miss2 < NEAR_PASS * NEAR_PASS
                if (!p.closeThisFrame) continue

                val len = sqrt(length2)
                if (!p.passed && !inFormation(p) && len >= 30f * dt) {
                    // Pro zvuk použij kolmici k celé trajektorii i při přibližování.
                    val x = r0x + ddx * at
                    val y = r0y + ddy * at
                    val z = r0z + ddz * at
                    val miss = sqrt(x * x + y * y + z * z)
                    if (miss < (flyby?.miss ?: NEAR_PASS)) {
                        flyby = TrafficPass(p.type, miss, len / dt, (at - 1f) * dt)
                    }
                }
                val limit = f.type.radius + 22f // největší obálka dopravního stroje
                if (miss2 > limit * limit) continue
                val n = (len / 2.5f).toInt().coerceIn(1, 24)
                var hit = false
                for (k in 0..n) {
                    val t = k.toFloat() / n
                    if (hits(p, r0x + ddx * t, r0y + ddy * t, r0z + ddz * t, f.type.radius)) {
                        hit = true
                        break
                    }
                }
                if (hit) {
                    // obě letadla jsou v jednom výbuchu
                    if (p === partner) formation = null
                    p.active = false
                    flyby = null
                    f.collideMidAir()
                    break
                }
            }
        }
    }

    /**
     * Zasáhla koule hráče (poloměr [pr], poloha [rx],[ry],[rz] vůči středu cizího
     * letadla) jeho trup nebo křídla? Trup i křídla jsou „tobolky" podle skutečných rozměrů.
     */
    fun hits(p: AiPlane, rx: Float, ry: Float, rz: Float, pr: Float): Boolean {
        val fx = sin(p.heading)
        val fz = -cos(p.heading)
        val along = rx * fx + rz * fz
        val side = -rx * fz + rz * fx
        // (půl délky trupu, poloměr trupu, půl rozpětí, tloušťka křídla, poloha křídla podél trupu)
        val g = when (p.type) {
            AircraftType.AIRLINER -> GEOM_AIRLINER
            AircraftType.FIGHTER -> GEOM_FIGHTER
            AircraftType.HELICOPTER -> GEOM_HELI
            else -> GEOM_SPORT
        }
        val a = along.coerceIn(-g[0], g[0])
        val body = (along - a) * (along - a) + side * side + ry * ry
        if (body < (g[1] + pr) * (g[1] + pr)) return true
        val wa = along - g[4]
        val sc = side.coerceIn(-g[2], g[2])
        val wing = wa * wa + (side - sc) * (side - sc) + ry * ry
        return wing < (g[3] + pr) * (g[3] + pr)
    }

    /** Vzdálenost nejbližšího cizího letadla (pro mise). */
    fun distanceTo(p: AiPlane, f: FlightModel): Float {
        val dx = p.x - f.x
        val dy = p.y - f.y
        val dz = p.z - f.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /** Postaví letadlo do mlhy před hráče s kurzem, který mu zkříží cestu. */
    fun spawn(p: AiPlane, f: FlightModel) {
        val base = f.travelHeading + (rnd.nextFloat() - 0.5f) * 2.6f
        val d = spawnMin + rnd.nextFloat() * (spawnMax - spawnMin)
        p.x = f.x + sin(base) * d
        p.z = f.z - cos(base) * d
        val tx = f.x + (rnd.nextFloat() - 0.5f) * 2400f
        val tz = f.z + (rnd.nextFloat() - 0.5f) * 2400f
        p.heading = atan2(tx - p.x, -(tz - p.z))
        p.agl = when (p.type) {
            AircraftType.AIRLINER -> 700f + rnd.nextFloat() * 900f
            AircraftType.SPORT -> 120f + rnd.nextFloat() * 260f
            AircraftType.HELICOPTER -> 60f + rnd.nextFloat() * 140f
            else -> 250f + rnd.nextFloat() * 500f
        }
        p.speed = when (p.type) {
            AircraftType.AIRLINER -> 160f + rnd.nextFloat() * 40f
            AircraftType.SPORT -> 45f + rnd.nextFloat() * 15f
            AircraftType.HELICOPTER -> 40f + rnd.nextFloat() * 20f
            else -> 220f + rnd.nextFloat() * 80f
        }
        p.turn = 0f
        p.turnTimer = 3f + rnd.nextFloat() * 6f
        p.bank = 0f
        p.pitch = 0f
        p.y = safeHeight(p)
        // Dosud skrytý stroj se nepřesunul od místa svého posledního letu.
        p.px = p.x
        p.py = p.y
        p.pz = p.z
        p.closeThisFrame = false
        p.passed = false
        p.active = true
    }

    /**
     * Výška nad nejvyšším terénem pod letadlem a kus před ním (stoupá s předstihem);
     * nad městem vždy nad mrakodrapy.
     */
    private fun safeHeight(p: AiPlane): Float {
        val fx = sin(p.heading)
        val fz = -cos(p.heading)
        var top = world.surfaceHeight(p.x, p.z)
        top = max(top, world.surfaceHeight(p.x + fx * 500f, p.z + fz * 500f))
        top = max(top, world.surfaceHeight(p.x + fx * 1000f, p.z + fz * 1000f))
        var floor = max(top, world.openSky) + p.agl
        if (world.hasCity) {
            val dc = minOf(
                world.distToCity(p.x, p.z),
                world.distToCity(p.x + fx * 500f, p.z + fz * 500f),
                world.distToCity(p.x + fx * 1000f, p.z + fz * 1000f),
            )
            if (dc < World.CITY_RADIUS + 400f) floor = max(floor, World.CITY_HEIGHT + 420f)
        }
        return min(floor, p.type.ceiling - 50f).coerceAtLeast(top + 40f)
    }

    private fun step(p: AiPlane, dt: Float) {
        p.turnTimer -= dt
        if (p.turnTimer <= 0f) {
            p.turnTimer = 4f + rnd.nextFloat() * 8f
            val maxTurn = FlightModel.rad(p.type.maxTurnDeg) * 0.5f
            p.turn = if (rnd.nextFloat() < 0.45f) 0f else (rnd.nextFloat() * 2f - 1f) * maxTurn
        }
        p.heading = FlightModel.wrapPi(p.heading + p.turn * dt)
        val k = 1f - exp(-dt * 1.5f)
        // náklon odpovídá zatáčce (vrtulník se naklání míň)
        val wantBank = (p.turn / FlightModel.rad(p.type.maxTurnDeg).coerceAtLeast(0.01f)) * FlightModel.rad(p.type.maxBankDeg)
        p.bank += (wantBank - p.bank) * k
        val climb = if (p.type == AircraftType.AIRLINER) 7f else 12f
        val vy = ((safeHeight(p) - p.y) * 0.25f).coerceIn(-climb, climb)
        p.y += vy * dt
        p.pitch += (atan2(vy, p.speed) - p.pitch) * k
        p.x += sin(p.heading) * p.speed * dt
        p.z -= cos(p.heading) * p.speed * dt
        p.propeller += if (p.type == AircraftType.HELICOPTER) dt * 6.5f else dt * (20f + p.speed * 0.6f)
        if (p.propeller > 1000f) p.propeller -= 1000f
        // nikdy nesmí zajet pod terén
        val ground = world.surfaceHeight(p.x, p.z) + p.type.gearHeight + 15f
        if (p.y < ground) p.y = ground
    }
}
