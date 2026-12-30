package app.letadlo.game

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** Auto nebo chodec. */
class Agent(val car: Boolean, val variant: Int) {
    var active = false
    var state = NORMAL
    var x = 0f
    var y = 0f
    var z = 0f
    var dirX = 0f
    var dirZ = -1f
    var speed = 0f
    var walk = 0f
    var alongX = true
    // Přiřazení ulice při vzniku auta, i když ještě není na mostě.
    var bridge: RiverBridge? = null
    // Střed naposledy ověřeného volného okolí v ulici.
    internal var clearX = Float.POSITIVE_INFINITY
    internal var clearZ = 0f
    var turn = 0f
    var turnX = 0f
    var turnZ = 0f
    // letová fáze po výbuchu
    var vx = 0f
    var vy = 0f
    var vz = 0f
    var yaw = 0f
    var pitch = 0f
    var roll = 0f
    var wYaw = 0f
    var wPitch = 0f
    var wRoll = 0f

    companion object {
        const val NORMAL = 0
        const val FLYING = 1
        const val LYING = 2
    }
}

class Flock(
    val cx: Float, val cz: Float, val alt: Float,
    val radius: Float, val angSpeed: Float,
    val count: Int, val span: Float, val gull: Boolean,
    val offsets: FloatArray, val phases: FloatArray,
) {
    var angle = 0f
    var scatter = 0f
    // Směr rozletu kolmo k dráze letadla a strana jednotlivých ptáků.
    var acrossX = 1f
    var acrossZ = 0f
    var right = 0
}

class Boat(var x: Float, var z: Float, var heading: Float, val speed: Float, val sail: Boolean) {
    internal val wake = WakeTrail(boat = true)
    internal var route: IslandRoute? = null
    var bob = 0f
    var course = heading
    var checkIn = 0f
    var hold = false
}

/** Dvě rovnoběžné plavby s půlkruhovými obraty. Poloha podle upluté vzdálenosti
 * zůstane uvnitř ověřeného pásu vody i po mnoha okruzích. */
internal class IslandRoute(val x: Float, val z: Float, val half: Float, startZ: Float, reverse: Boolean) {
    private val radius = 12f
    private val leg = 2f * half + PI.toFloat() * radius
    private var distance = if (reverse) leg + (startZ - z) + half else z + half - startZ

    fun advance(b: Boat, dt: Float) {
        distance += b.speed * dt
        if (distance >= 2f * leg) distance -= 2f * leg
        val back = distance >= leg
        val s = if (back) -1f else 1f
        val along = if (back) distance - leg else distance
        val arc = along - 2f * half
        val angle = if (arc > 0f) arc / radius else 0f
        b.heading = if (back) angle - PI.toFloat() else angle
        b.course = b.heading
        if (arc <= 0f) {
            b.x = x - s * radius
            b.z = z + s * (half - along)
        } else {
            b.x = x - s * radius * cos(angle)
            b.z = z - s * (half + radius * sin(angle))
        }
    }
}

/**
 * Život ve světě kolem kamery: auta a lidé ve městě (a lidé ve vesnicích),
 * hejna ptáků, lodě na vodě. Všechno se rodí jen v okolí kamery.
 */
class Life(private val world: World, seed: Long = 7L) {

    companion object {
        const val MAX_CARS = 220
        const val MAX_PEOPLE = 280
        const val MAX_FLOCKS = 7
        const val MAX_BOATS = 6
        const val CAR_VARIANTS = 7
        const val PERSON_VARIANTS = 6
        private const val AGENT_RANGE = 950f
        private const val STREET_END = World.CITY_ROAD_RADIUS - 40f
        private const val BANK = 190f
        private const val CLEAR = 24f
        private const val GUARD = CLEAR + 1f
        private const val LANE = World.ROAD / 4f
        private const val G = 9.81f
        private const val ESCAPE_TIME = 10f
        private const val OFFSHORE_HALF = 3f * World.CELL
    }

    val cars = Array(MAX_CARS) { Agent(true, it % CAR_VARIANTS) }
    val people = Array(MAX_PEOPLE) { Agent(false, it % PERSON_VARIANTS) }
    internal val shuttle = AirportShuttle(world.airportHeight)
    internal val baggage = BaggageTrain(world.airportHeight)
    private val blastGroups = arrayOf(cars, people, arrayOf(shuttle.bus), baggage.units)
    val flocks = ArrayList<Flock>()
    val boats = ArrayList<Boat>()
    private val rnd = Random(seed)
    private var boatIn = 0f
    var time = 0f
        private set

    fun reset() {
        for (a in cars) a.active = false
        for (a in people) a.active = false
        shuttle.reset()
        baggage.reset()
        flocks.clear()
        boats.clear()
        boatIn = 0f
    }

    fun update(dt: Float, camX: Float, camZ: Float, flight: FlightModel? = null) {
        time += dt
        // Na ostrovech nejsou ulice ani vesnice.
        if (world.map != MapType.ISLANDS) {
            updateAgents(cars, dt, camX, camZ)
            updateAgents(people, dt, camX, camZ)
        }
        val bus = shuttle.bus
        if (bus.active) when (bus.state) {
            Agent.NORMAL -> shuttle.update(dt, flight)
            Agent.FLYING -> fly(bus, dt)
        }
        baggage.update(dt, flight)
        for (a in baggage.units) if (a.active && a.state == Agent.FLYING) fly(a, dt)
        updateFlocks(dt, camX, camZ, flight)
        if (world.map != MapType.MOUNTAINS) updateBoats(dt, camX, camZ, flight)
    }

    // ------------------------------------------------------------------ auta a lidé

    private fun cityNear(camX: Float, camZ: Float) =
        world.hasCity && world.distToCity(camX, camZ) < World.CITY_ROAD_RADIUS + AGENT_RANGE + 200f

    private fun onCityStreets(x: Float, z: Float, bridge: RiverBridge? = null, a: Agent? = null): Boolean {
        if (a != null && abs(x - a.clearX) + abs(z - a.clearZ) <= CLEAR) return true
        val city = world.distToCity(x, z)
        if (city >= STREET_END) return false
        val bank = if (bridge == null) abs(x - World.riverX(z)) else Float.POSITIVE_INFINITY
        if (bank <= BANK) return false

        // Vzdálenost od středu i odstup od řeky se změní nejvýš o |dx| + |dz|.
        // Max. sklon World.riverX je 700/1700 + 300/650 < 1. U letiště ověříme
        // bod čtverce nejbližší k počátku. Jeden metr navíc pokryje zaokrouhlení.
        if (a != null && city < STREET_END - GUARD && bank > BANK + GUARD &&
            world.airportWeight((abs(x) - GUARD).coerceAtLeast(0f), (abs(z) - GUARD).coerceAtLeast(0f)) <= 0f) {
            a.clearX = x
            a.clearZ = z
            return true
        }
        return world.airportWeight(x, z) <= 0f
    }

    private fun updateAgents(list: Array<Agent>, dt: Float, camX: Float, camZ: Float) {
        var spawns = 0
        val city = cityNear(camX, camZ)
        for (a in list) {
            if (!a.active) {
                if (spawns < 14 && (city || !a.car)) {
                    spawns++
                    if (a.car) spawnCar(a, camX, camZ) else spawnPerson(a, camX, camZ, city)
                }
                continue
            }
            val dx = a.x - camX
            val dz = a.z - camZ
            if (dx * dx + dz * dz > (AGENT_RANGE + 250f) * (AGENT_RANGE + 250f)) {
                a.active = false
                continue
            }
            when (a.state) {
                Agent.NORMAL -> if (a.car) driveCar(a, dt) else walkPerson(a, dt)
                Agent.FLYING -> fly(a, dt)
                else -> Unit
            }
        }
    }

    private fun randomNear(camX: Float, camZ: Float, minD: Float, maxD: Float, out: FloatArray) {
        val ang = rnd.nextFloat() * 2f * PI.toFloat()
        val d = minD + rnd.nextFloat() * (maxD - minD)
        out[0] = camX + cos(ang) * d
        out[1] = camZ + sin(ang) * d
    }

    private val tmp = FloatArray(2)

    private fun spawnCar(a: Agent, camX: Float, camZ: Float) {
        randomNear(camX, camZ, 40f, AGENT_RANGE, tmp)
        val alongX = rnd.nextBoolean()
        val dir = if (rnd.nextBoolean()) 1f else -1f
        var x = tmp[0]
        var z = tmp[1]
        var bridge: RiverBridge? = null
        // pravostranný provoz: dva jízdní pruhy uprostřed silnice
        if (alongX) {
            val center = World.CITY_Z + floor((z - World.CITY_Z) / World.BLOCK) * World.BLOCK + World.ROAD / 2f
            // U řeky část dopravy z okolních ulic soustředíme na průjezdnou hlavní třídu.
            for (i in RiverBridge.all.indices) {
                val b = RiverBridge.all[i]
                if (center == b.z || abs(center - b.z) <= World.BLOCK && abs(x - b.x) < AGENT_RANGE && rnd.nextBoolean()) {
                    bridge = b
                    break
                }
            }
            z = (bridge?.z ?: center) + dir * LANE
        } else {
            val center = World.CITY_X + floor((x - World.CITY_X) / World.BLOCK) * World.BLOCK + World.ROAD / 2f
            x = center - dir * LANE
        }
        if (!onCityStreets(x, z, bridge)) return
        if (bridge != null && cars.any { it.active && it.bridge === bridge && it.dirX == dir && abs(it.x - x) < 34f }) return
        a.bridge = bridge
        a.turn = 0f
        a.x = x; a.z = z; a.y = roadHeight(x, bridge)
        a.alongX = alongX
        a.dirX = if (alongX) dir else 0f
        a.dirZ = if (alongX) 0f else dir
        a.speed = when {
            bridge != null -> 13f // kolona drží rozestupy
            a.variant >= LifeMeshes.carColors.size -> 8f
            else -> 9f + rnd.nextFloat() * 7f
        }
        reset(a)
    }

    private fun spawnPerson(a: Agent, camX: Float, camZ: Float, city: Boolean) {
        randomNear(camX, camZ, 20f, if (city) AGENT_RANGE * 0.75f else 700f, tmp)
        var x = tmp[0]
        var z = tmp[1]
        val dir = if (rnd.nextBoolean()) 1f else -1f
        val alongX = rnd.nextBoolean()
        if (city && onCityStreets(x, z)) {
            // chodník podél jedné ze stran bloku
            val off = if (rnd.nextBoolean()) World.ROAD + 2f else World.BLOCK - 2f
            if (alongX) {
                z = World.CITY_Z + floor((z - World.CITY_Z) / World.BLOCK) * World.BLOCK + off
            } else {
                x = World.CITY_X + floor((x - World.CITY_X) / World.BLOCK) * World.BLOCK + off
            }
            if (!onCityStreets(x, z)) return
            a.y = World.CITY_HEIGHT
            a.alongX = alongX
            a.dirX = if (alongX) dir else 0f
            a.dirZ = if (alongX) 0f else dir
        } else {
            if (!world.inVillage(x, z, 0f)) return
            val gh = world.groundHeight(x, z)
            if (gh < World.SEA_LEVEL + 0.5f) return
            a.y = gh
            val ang = rnd.nextFloat() * 2f * PI.toFloat()
            a.dirX = cos(ang)
            a.dirZ = sin(ang)
            a.alongX = false
        }
        a.x = x; a.z = z
        a.speed = 1.1f + rnd.nextFloat() * 0.7f
        reset(a)
    }

    private fun reset(a: Agent) {
        a.active = true
        a.state = Agent.NORMAL
        a.clearX = Float.POSITIVE_INFINITY
        a.yaw = Rot.yawFor(a.dirX, a.dirZ)
        a.pitch = 0f
        a.roll = 0f
        a.walk = rnd.nextFloat() * 6f
    }

    private fun roadHeight(x: Float, bridge: RiverBridge?) =
        if (bridge != null && abs(x - bridge.x) <= RiverBridge.HALF_LENGTH) RiverBridge.TOP else World.CITY_HEIGHT

    private fun driveCar(a: Agent, dt: Float) {
        val nx = a.x + a.dirX * a.speed * dt
        val nz = a.z + a.dirZ * a.speed * dt
        if (a.turn == 0f) {
            if (onCityStreets(nx + a.dirX * 12f, nz + a.dirZ * 12f, a.bridge, a)) {
                a.x = nx
                a.z = nz
                a.y = roadHeight(nx, a.bridge)
                return
            }
            // Na konci silnice otočka po půlkružnici kolem dělicí čáry.
            a.turnX = a.x + LANE * a.dirZ
            a.turnZ = a.z - LANE * a.dirX
        }
        a.turn = minOf(PI.toFloat(), a.turn + dt * 1.15f)
        val s = sin(a.turn)
        val c = cos(a.turn)
        a.x = a.turnX + LANE * (a.dirX * s - a.dirZ * c)
        a.z = a.turnZ + LANE * (a.dirZ * s + a.dirX * c)
        a.yaw = Rot.yawFor(a.dirX, a.dirZ) + a.turn
        if (a.turn >= PI.toFloat()) {
            a.dirX = -a.dirX
            a.dirZ = -a.dirZ
            a.turn = 0f
        }
    }

    private fun reversePerson(a: Agent) {
        a.dirX = -a.dirX
        a.dirZ = -a.dirZ
        a.yaw = Rot.yawFor(a.dirX, a.dirZ)
    }

    private fun walkPerson(a: Agent, dt: Float) {
        a.walk += dt * a.speed * 4f
        if (rnd.nextFloat() < dt * 0.04f) reversePerson(a)
        val nx = a.x + a.dirX * a.speed * dt
        val nz = a.z + a.dirZ * a.speed * dt
        val city = world.hasCity && abs(a.y - World.CITY_HEIGHT) < 0.01f
        val ok = if (city) onCityStreets(nx, nz, a = a) else world.inVillage(nx, nz, 0f)
        val ground = if (city || !ok) World.CITY_HEIGHT else world.groundHeight(nx, nz)
        if (!ok || ground < World.SEA_LEVEL + 0.5f) {
            reversePerson(a)
        } else {
            a.x = nx
            a.z = nz
            a.y = ground
        }
    }

    private fun fly(a: Agent, dt: Float) {
        a.vy -= G * dt
        val previousY = a.y
        a.x += a.vx * dt
        a.y += a.vy * dt
        a.z += a.vz * dt
        a.yaw += a.wYaw * dt
        a.pitch += a.wPitch * dt
        a.roll += a.wRoll * dt
        val deck = world.hasCity && previousY >= RiverBridge.TOP && RiverBridge.all.any {
            abs(a.z - it.z) <= RiverBridge.HALF_WIDTH && abs(a.x - it.x) <= RiverBridge.HALF_LENGTH
        }
        val gh = if (deck) RiverBridge.TOP else world.groundHeight(a.x, a.z)
        if (gh < World.SEA_LEVEL && a.y <= World.SEA_LEVEL) {
            a.active = false
            return
        }
        if (a.y <= gh) {
            a.y = gh
            if (a.vy < -4f) {
                a.vy = -a.vy * 0.3f
                a.vx *= 0.5f; a.vz *= 0.5f
                a.wYaw *= 0.5f; a.wPitch *= 0.5f; a.wRoll *= 0.5f
            } else {
                a.state = Agent.LYING
                if (a.car) {
                    a.pitch = 0f
                    a.roll = if (abs(sin(a.roll)) < 0.7f && cos(a.roll) < 0f) PI.toFloat() else 0f
                } else {
                    a.pitch = (PI / 2).toFloat()
                    a.roll = 0f
                    a.y += 0.15f
                }
            }
        }
    }

    /** Výbuch rozhází auta a lidi v okolí. Vrátí počet zasažených. */
    fun explode(x: Float, y: Float, z: Float, radius: Float): Int {
        var n = 0
        for (list in blastGroups) for (a in list) {
            if (!a.active || a.state == Agent.FLYING) continue
            val dx = a.x - x
            val dy = a.y + 1f - y
            val dz = a.z - z
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d >= radius) continue
            val k = 1f - d / radius
            val hd = sqrt(dx * dx + dz * dz).coerceAtLeast(0.5f)
            val power = (if (a.car) 20f else 30f) * (0.35f + 0.65f * k)
            a.vx = dx / hd * power + (rnd.nextFloat() - 0.5f) * 6f
            a.vz = dz / hd * power + (rnd.nextFloat() - 0.5f) * 6f
            a.vy = (if (a.car) 9f else 13f) * (0.5f + k) + 4f + rnd.nextFloat() * 4f
            val spin = if (a.car) 3f else 9f
            a.wYaw = (rnd.nextFloat() - 0.5f) * spin
            a.wPitch = (rnd.nextFloat() - 0.5f) * spin * 1.5f
            a.wRoll = (rnd.nextFloat() - 0.5f) * spin * 1.5f
            a.state = Agent.FLYING
            a.y += 0.2f
            n++
        }
        for (f in flocks) {
            val dx = f.cx + cos(f.angle) * f.radius - x
            val dz = f.cz + sin(f.angle) * f.radius - z
            if (f.scatter == 0f && dx * dx + dz * dz < (radius * 4f) * (radius * 4f)) {
                scatter(f, x, z, cos(f.angle), sin(f.angle))
            }
        }
        return n
    }

    // ------------------------------------------------------------------ ptáci

    private fun scatter(f: Flock, x: Float, z: Float, acrossX: Float, acrossZ: Float) {
        f.scatter = 0.001f
        f.acrossX = acrossX
        f.acrossZ = acrossZ
        f.right = 0
        for (i in 0 until f.count) {
            val angle = f.angle + f.offsets[i * 3] * 0.004f
            val r = f.radius + f.offsets[i * 3 + 2]
            val dx = f.cx + cos(angle) * r - x
            val dz = f.cz + sin(angle) * r - z
            if (dx * acrossX + dz * acrossZ > 0f) f.right = f.right or (1 shl i)
        }
    }

    private fun updateFlocks(dt: Float, camX: Float, camZ: Float, flight: FlightModel?) {
        val iter = flocks.iterator()
        while (iter.hasNext()) {
            val f = iter.next()
            f.angle += f.angSpeed * dt
            val dx = f.cx - camX
            val dz = f.cz - camZ
            if (dx * dx + dz * dz > 2200f * 2200f) {
                iter.remove()
            } else if (f.scatter > 0f) {
                f.scatter += dt
                if (f.scatter >= ESCAPE_TIME) f.scatter = 0f
            } else if (flight != null && flight.phase == FlightPhase.AIRBORNE && abs(f.alt - flight.y) < 44f) {
                // Hejno krouží až 160 m od středu. Posuzuj jeho aktuální polohu, ne střed kruhu.
                val x = f.cx + cos(f.angle) * f.radius - flight.x
                val z = f.cz + sin(f.angle) * f.radius - flight.z
                val c = cos(flight.heading)
                val s = sin(flight.heading)
                val ahead = x * s - z * c
                if (abs(x * c + z * s) < 58f && ahead > -20f && ahead < 45f + minOf(200f, flight.speed * 0.85f)) {
                    scatter(f, flight.x, flight.z, c, s)
                }
            }
        }
        if (flocks.size < MAX_FLOCKS && rnd.nextFloat() < dt * 2f) {
            randomNear(camX, camZ, 250f, 1500f, tmp)
            val gh = world.surfaceHeight(tmp[0], tmp[1])
            val gull = gh == World.SEA_LEVEL
            addFlock(tmp[0], tmp[1], if (gull) 24f + rnd.nextFloat() * 24f else gh + 35f + rnd.nextFloat() * 220f, gull)
        }
    }

    private fun addFlock(x: Float, z: Float, alt: Float, gull: Boolean): Flock {
        val n = 6 + rnd.nextInt(10)
        val offs = FloatArray(n * 3) { (rnd.nextFloat() - 0.5f) * if (it % 3 == 1) 8f else 30f }
        val ph = FloatArray(n) { rnd.nextFloat() * 6.28f }
        val f = Flock(
            x, z, alt, if (gull) 45f else 50f + rnd.nextFloat() * 110f,
            (0.12f + rnd.nextFloat() * 0.14f) * if (rnd.nextBoolean()) 1f else -1f,
            n, if (gull) 1.5f else 1.9f + rnd.nextFloat() * 0.6f, gull, offs, ph,
        )
        f.angle = rnd.nextFloat() * 6.28f
        flocks.add(f)
        return f
    }

    /** Pozice ptáka i v hejnu – zapisuje x, y, z, yaw, mávnutí. */
    fun birdPose(f: Flock, i: Int, out: FloatArray) {
        val ang = f.angle + f.offsets[i * 3] * 0.004f
        val r = f.radius + f.offsets[i * 3 + 2]
        val c = cos(ang)
        val s = sin(ang)
        out[0] = f.cx + c * r
        out[1] = f.alt + f.offsets[i * 3 + 1] + sin(time * 0.7f + f.phases[i]) * 1.5f
        out[2] = f.cz + s * r
        var tx = -s * r * f.angSpeed
        var tz = c * r * f.angSpeed
        out[4] = time * 7f + f.phases[i]
        if (f.scatter > 0f) {
            // Plynulý úhyb a návrat na kružnici. Natočení sleduje derivaci posunu.
            val t = f.scatter
            val k = 1f - t / ESCAPE_TIME
            val ramp = t / (t + 0.3f)
            val offset = t * ramp * k * k
            val velocity = ramp * k * ((2f - ramp) * k - 2f * t / ESCAPE_TIME)
            val speed = (12f + f.phases[i]) * if (f.right and (1 shl i) == 0) -1f else 1f
            out[0] += f.acrossX * speed * offset
            out[1] += (5f + f.phases[i]) * offset
            out[2] += f.acrossZ * speed * offset
            tx += f.acrossX * speed * velocity
            tz += f.acrossZ * speed * velocity
            out[4] += minOf(t, 4f) * 2f * PI.toFloat()
        }
        out[3] = Rot.yawFor(tx, tz)
    }

    // ------------------------------------------------------------------ lodě

    private fun riverX(z: Float) = if (world.hasCity) World.riverX(z) else Canyon.river(z)

    private fun addIslandBoat(
        x: Float, z: Float, half: Float, start: Float, reverse: Boolean, speed: Float, sail: Boolean,
    ): Boolean {
        if (boats.size >= MAX_BOATS) return false
        for (i in boats.indices) {
            val r = boats[i].route ?: continue
            if (r.x == x && r.z == z) return false
        }
        val route = IslandRoute(x, z, half, start, reverse)
        val b = Boat(x, start, 0f, speed, sail)
        b.route = route
        route.advance(b, 0f)
        boats.add(b)
        return true
    }

    private fun islandTraffic(camX: Float, camZ: Float, flight: FlightModel?) {
        val axis = Islands.LANE_X
        if (abs(camX - axis) < 1300f) {
            val channel = Islands.LIGHT_Z + 100f
            if (abs(camZ - channel) < 1880f) {
                // Na obou stranách průlivu zůstává střed lodi nejméně 28 m od osy letu.
                val origin = (flight?.z ?: camZ).coerceIn(-4350f, -3450f)
                val first = addIslandBoat(axis + 40f, channel, 765f, origin - 225f, false, 3.8f, true)
                addIslandBoat(axis - 40f, channel, 765f, origin - 435f, true, 6.6f, false)
                if (first && flocks.size < MAX_FLOCKS) {
                    // V široké zátoce se celé hejno vejde nad vodu i při rozletu.
                    val z = Islands.LIGHT_Z - 400f
                    val f = addFlock(axis - 45f, z, 14f, true)
                    f.angle = -f.angSpeed * (origin - z) / (flight?.speed ?: 55f).coerceAtLeast(35f)
                }
            }
            val bay = Islands.LIGHT_Z - 520f
            if (abs(camZ - bay) < 1750f) {
                addIslandBoat(axis + 125f, bay, 260f, bay - 70f, true, 4.1f, true)
            }
            for (i in 0..3) {
                val z = Islands.LIGHT_Z - 1250f - i * 1080f
                val left = i % 2 == 0
                if (abs(camZ - z) < 1730f) {
                    addIslandBoat(axis + if (left) -40f else 40f, z, 480f, z + 195f, left,
                        if (left) 5.9f else 3.5f, !left)
                }
            }
        }
        if (boats.size >= MAX_BOATS) return
        // Jen dvě náhodné trasy, zbylá místa potřebujeme v průlivu.
        if (boats.count { it.route?.half == OFFSHORE_HALF } >= 2) return
        if (flight != null && flight.airTime > 1f) randomNear(camX, camZ, 1550f, 1850f, tmp)
        else randomNear(camX, camZ, 480f, 1450f, tmp)
        val x = floor(tmp[0] / World.CELL) * World.CELL
        val z = floor(tmp[1] / World.CELL) * World.CELL
        if (abs(x - axis) < 200f || abs(x) < 85f || Carrier.reserved(x, z)) return
        if (boats.any { abs(it.x - x) < 45f && abs(it.z - z) < 230f }) return
        // Trasa včetně trupu zabere ±16 × ±76 m. Prověřit jednou všechny vrcholy
        // překrytých trojúhelníků je levnější než hlídat pobřeží za každou lodí.
        for (i in -1..1) for (j in -4..4) {
            if (world.rawHeight(x + i * World.CELL, z + j * World.CELL) >= -1f) return
        }
        val sail = rnd.nextBoolean()
        addIslandBoat(x, z, OFFSHORE_HALF, z, rnd.nextBoolean(), if (sail) 3.6f else 6.1f, sail)
    }

    /** Na řece se čluny drží vpravo po proudu i proti němu, na jezeře se vyhnou mělčinám. */
    private fun planCourse(b: Boat) {
        b.checkIn = 0.4f
        val fx = sin(b.heading)
        val fz = -cos(b.heading)
        // Mezi kontrolami upluje člun nanejvýš 3 m, příď má 3,35 m před středem.
        b.hold = world.groundHeight(b.x + fx * 7f, b.z + fz * 7f) >= -0.5f
        if ((world.map == MapType.CITY || world.map == MapType.CANYONS) && !b.hold) {
            val sign = if (fz > 0f) 1f else -1f
            val dx = riverX(b.z + sign * 45f) - sign * 10f - b.x
            b.course = atan2(dx, -sign * 45f)
        } else if (abs(FlightModel.wrapPi(b.course - b.heading)) < 0.05f &&
            (b.hold || world.groundHeight(b.x + fx * 25f, b.z + fz * 25f) > -1.5f)) {
            val left = world.groundHeight(b.x + fz * 24f, b.z - fx * 24f)
            val right = world.groundHeight(b.x - fz * 24f, b.z + fx * 24f)
            val turn = if (minOf(left, right) < -2f) 1.85f else 2.85f
            b.course = b.heading + if (left < right) -turn else turn
        }
    }

    private fun updateBoats(dt: Float, camX: Float, camZ: Float, flight: FlightModel?) {
        val it = boats.iterator()
        while (it.hasNext()) {
            val b = it.next()
            val route = b.route
            val dx = (route?.x ?: b.x) - camX
            val dz = (route?.z ?: b.z) - camZ
            if (dx * dx + dz * dz > 2400f * 2400f) {
                it.remove()
                continue
            }
            b.bob += dt
            if (route != null) {
                route.advance(b, dt)
                continue
            }
            b.checkIn -= dt
            if (b.checkIn <= 0f) planCourse(b)
            val limit = dt * if (b.sail) 0.36f else 0.64f
            b.heading += FlightModel.wrapPi(b.course - b.heading).coerceIn(-limit, limit)
            if (!b.hold) {
                b.x += sin(b.heading) * b.speed * dt
                b.z -= cos(b.heading) * b.speed * dt
            }
        }
        boatIn -= dt
        if (boats.size >= MAX_BOATS || boatIn > 0f) return
        boatIn = if (world.map == MapType.ISLANDS) .4f else .18f
        if (world.map == MapType.ISLANDS) {
            islandTraffic(camX, camZ, flight)
        } else if (world.map == MapType.COUNTRYSIDE) {
            // Při nízkém startu nad jezerem jsou první dvě lodě po stranách trasy, racci krouží nad ní.
            if (flight != null && flight.phase == FlightPhase.AIRBORNE && flight.airTime < 0.5f && boats.size < 2) {
                val sail = boats.isEmpty()
                val along = if (sail) 230f else 470f
                val across = if (sail) 32f else -62f
                val s = sin(flight.heading)
                val c = cos(flight.heading)
                val x = flight.x + s * along + c * across
                val z = flight.z - c * along + s * across
                if (world.groundHeight(x, z) < -3f) {
                    if (sail) {
                        boats.add(Boat(x, z, flight.heading - 0.6f, 3.8f, true))
                        if (flocks.size < MAX_FLOCKS) {
                            val f = addFlock(x - c * (across + 45f), z - s * (across + 45f), 11f, true)
                            f.angle = flight.heading - f.angSpeed * along / flight.speed.coerceAtLeast(35f)
                        }
                    } else boats.add(Boat(x, z, flight.heading + 0.55f, 6.2f, false))
                    return
                }
            }
            randomNear(camX, camZ, 450f, 1550f, tmp)
            if (world.groundHeight(tmp[0], tmp[1]) < -3f) {
                boats.add(Boat(tmp[0], tmp[1], rnd.nextFloat() * 6.28f, 3f + rnd.nextFloat() * 3f, rnd.nextBoolean()))
            }
        } else {
            val z = camZ + (if (rnd.nextBoolean()) 1f else -1f) * (300f + rnd.nextFloat() * 1150f)
            val sign = if (rnd.nextBoolean()) 1f else -1f
            if (flight?.ditching == true && z in -6600f..-4950f) return
            val x = riverX(z) - sign * 10f
            if (abs(x - camX) > 1600f || boats.any { abs(it.z - z) < 125f } || world.groundHeight(x, z) >= -3f) return
            val heading = atan2(riverX(z + sign * 45f) - riverX(z), -sign * 45f)
            boats.add(Boat(x, z, heading, 4f + rnd.nextFloat() * 3f, world.hasCity && rnd.nextBoolean()))
        }
    }

    val activeCars: Int get() = cars.count { it.active }
    val activePeople: Int get() = people.count { it.active }
}
