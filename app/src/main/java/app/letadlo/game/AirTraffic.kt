package app.letadlo.game

import java.util.Random
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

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
        const val SPAWN_MIN = 2600f
        const val SPAWN_MAX = 5200f
        const val DESPAWN = 7500f
        /** Těsný průlet kolem cizího letadla (m). */
        const val NEAR_PASS = 80f
    }

    val planes = Array(TYPES.size) { AiPlane(TYPES[it]) }
    private val rnd = Random(seed)
    private var spawnTimer = 1.5f

    fun reset() {
        for (p in planes) p.active = false
        spawnTimer = 1.5f
    }

    fun activeCount(): Int = planes.count { it.active }

    fun update(dt: Float, f: FlightModel) {
        if (dt <= 0f) return
        for (p in planes) {
            if (!p.active) continue
            step(p, dt)
            val dx = p.x - f.x
            val dz = p.z - f.z
            if (dx * dx + dz * dz > DESPAWN * DESPAWN) p.active = false
        }
        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawnTimer = 4f + rnd.nextFloat() * 7f
            // náhodné volné místo, ať se druhy letadel střídají
            val start = rnd.nextInt(planes.size)
            for (i in planes.indices) {
                val p = planes[(start + i) % planes.size]
                if (!p.active) {
                    spawn(p, f)
                    break
                }
            }
        }
        if (f.phase == FlightPhase.AIRBORNE) {
            for (p in planes) {
                if (!p.active) continue
                val dx = p.x - f.x
                val dy = p.y - f.y
                val dz = p.z - f.z
                val r = p.type.radius * 0.8f + f.type.radius
                if (dx * dx + dy * dy + dz * dz < r * r) {
                    f.collideMidAir()
                    break
                }
            }
        }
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
        val d = SPAWN_MIN + rnd.nextFloat() * (SPAWN_MAX - SPAWN_MIN)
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
        p.passed = false
        p.active = true
    }

    /** Výška nad nejvyšším terénem pod letadlem a kus před ním (stoupá s předstihem). */
    private fun safeHeight(p: AiPlane): Float {
        val fx = sin(p.heading)
        val fz = -cos(p.heading)
        var top = world.surfaceHeight(p.x, p.z)
        top = max(top, world.surfaceHeight(p.x + fx * 500f, p.z + fz * 500f))
        top = max(top, world.surfaceHeight(p.x + fx * 1000f, p.z + fz * 1000f))
        return min(top + p.agl, p.type.ceiling - 50f).coerceAtLeast(top + 40f)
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
