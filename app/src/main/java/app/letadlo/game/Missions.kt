package app.letadlo.game

import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class GoalKind { RING, GROUND_TARGET, AIR_TARGET, PICKUP, DROPOFF, RUNWAY, GEAR, GATE, THERMAL }

/** Cíl mise: kruh k průletu, terč ke zničení, místo k přistání… */
class Goal(val kind: GoalKind, var x: Float, var y: Float, var z: Float, val radius: Float, val style: Int = 0) {
    /** Vodorovná normála kruhu (směr průletu). */
    var nx = 0f
    var nz = -1f
    var prevSide = Float.NaN
    internal var prevAcross = 0f
    internal var prevAbove = 0f
    /** Nálet a případný odlet po minutí cíle. */
    internal var approached = false
    internal var outboundSince = Float.NaN
    /** Další kruh v pořadí – jen ukázka trasy. */
    var preview = false
    var age = 0f
    var vx = 0f
    var vz = 0f
    var spawnDist = 1000f
    var dead = false
    /** Kroužící cíl (pirát): střed a poloměr dráhy. */
    var cx = 0f
    var cz = 0f
    var orbit = 0f
    var angle = 0f

    internal fun pirateAngleAfter(seconds: Float) = angle + seconds * TargetStyle.PIRATE_SPEED / orbit

    internal fun movePirate(dt: Float) {
        angle = pirateAngleAfter(dt)
        val c = cos(angle)
        val s = sin(angle)
        x = cx + c * orbit
        z = cz + s * orbit
        vx = -s * TargetStyle.PIRATE_SPEED
        vz = c * TargetStyle.PIRATE_SPEED
    }

    /** Pořadí ozubeného kola v řetězu. */
    var order = 0
}

/** Zvuk a zavibrování k hlášce. */
object Fx {
    const val NONE = 0
    /** Drobný úspěch: kruh, brána, kolo, akrobacie. */
    const val SMALL = 1
    /** Velký úspěch: zničený cíl, přistání, záchrana. */
    const val BIG = 2
    /** Nezdar: minutý kruh, ztracené kombo. */
    const val BAD = 3
    /** Kombo dosáhlo ×4 nebo maxima ×8. */
    const val COMBO = 4
    /** Těsný průlet – zasvištění. */
    const val WHOOSH = 5
    /** Průběžné body patří do ukazatele nízkého letu. */
    const val LOW = 6
    /** Jen vibrace. Zvuk průletu se spouští přímo při křížení drah. */
    const val AIR_PASS = 7
}

class Popup(val text: String, val points: Int, val fx: Int = Fx.NONE)

/** Terče: 0 radar, 1 nádrže s palivem, 2 tank, 3 továrna, 4 plovoucí terč, 10 terčový balon. */
object TargetStyle {
    const val RADAR = 0
    const val FUEL = 1
    const val TANK = 2
    const val FACTORY = 3
    const val BUOY = 4
    const val BALLOON = 10
    const val PIRATE = 11
    const val PIRATE_SPEED = 18f

    fun radius(style: Int): Float = when (style) {
        RADAR -> 9f
        FUEL -> 13f
        TANK -> 6f
        FACTORY -> 24f
        BUOY -> Buoy.RADIUS
        PIRATE -> 14f
        else -> 8f
    }

    fun name(style: Int): String = when (style) {
        RADAR -> "Radar zničen"
        FUEL -> "Sklad paliva"
        TANK -> "Tank zničen"
        FACTORY -> "Továrna zničena"
        BUOY -> "Zásah bóje!"
        PIRATE -> "Piráti sestřeleni"
        else -> "Balon sestřelen"
    }

    fun points(style: Int): Int = when (style) {
        RADAR -> 400
        FUEL -> 500
        TANK -> 450
        FACTORY -> 700
        BUOY -> 500
        PIRATE -> 650
        else -> 300
    }
}

/**
 * Herní cíle a body. Každé letadlo má vlastní náplň:
 *  - sportovní: kruhy nízko nad krajinou, přistání
 *  - stíhačka: kruhy v údolích a ulicích, balony a pozemní cíle pro rakety
 *  - bombardér: velké pozemní cíle
 *  - vrtulník: záchrana zraněných (i ze střech) a let do nemocnice
 *  - dopravní: trasa přes body, přistávací koridor a hodnocené přistání
 * Všichni sbírají body za nízký let a těsné průlety, kombo násobí body.
 */
class Missions(
    private val world: World,
    val type: AircraftType,
    seed: Long = 5L,
    private val freeFlight: Boolean = false,
    alternate: Boolean = false,
) {

    companion object {
        const val MAX_MULT = 8
        const val COMBO_TIME = 22f
        const val ROUTE_RINGS = 4
        /** Nemocniční heliport u terminálu letiště. */
        const val HOSPITAL_X = -70f
        const val HOSPITAL_Z = 40f
        /** Jak dlouho se vrtulník musí vznášet nad cílem, než naviják zraněného vytáhne / spustí (s). */
        const val WINCH_TIME = 3f
        private const val WINCH_MIN = 1.5f
        private const val WINCH_MAX = 30f
        private const val WINCH_SPEED = 8f
    }

    private enum class Stage { ROUTE, APPROACH, LAND, BRAKING, DONE }

    var score = 0; private set
    var multiplier = 1; private set
    var comboLeft = 0f; private set
    var rings = 0; private set
    var targets = 0; private set
    var rescued = 0; private set
    var landingsScored = 0; private set
    var nearMisses = 0; private set
    var gates = 0; private set
    var flipsScored = 0; private set
    val goals = ArrayList<Goal>()
    val popups = ArrayList<Popup>()
    var objective = ""; private set
    var lowFlying = false; private set
    var carrying = false; private set

    private val rnd = Random(seed)
    internal val landingPad = if (freeFlight && type.helicopter && world.hasCity) RoofLanding() else null
    private var climb = 0f
    private var started = false
    private var lowAccum = 0f
    private var lowTimer = 0f
    private var nearCooldown = 0f
    private var nearPending = false
    private var seenLandings = 0
    private var noTargetAhead = 0f
    private var rescueTimer = 0f
    private var stage = Stage.ROUTE
    internal val landingCorridor: Boolean get() = stage == Stage.LAND
    private var routeDone = 0
    private var stageTimer = 0f

    private val ringRadius = when (type) {
        AircraftType.GLIDER -> 30f
        AircraftType.SPORT -> 17f
        AircraftType.FIGHTER -> 24f
        AircraftType.AIRLINER -> 60f
        AircraftType.BOMBER -> 45f
        AircraftType.HELICOPTER -> 16f
        AircraftType.AIRSHIP -> 30f
        AircraftType.DRONE -> 3.5f
    }
    private val lowLimit = when (type) {
        AircraftType.GLIDER -> 32f
        AircraftType.SPORT -> 45f
        AircraftType.FIGHTER -> 110f
        AircraftType.AIRLINER -> 120f
        AircraftType.BOMBER -> 90f
        AircraftType.HELICOPTER -> 25f
        AircraftType.AIRSHIP -> 40f
        AircraftType.DRONE -> 12f
    }
    private val cruise = type.cruise
    private var chainTotal = 0
    private var chainGot = 0
    internal var nextGear: Goal? = null
        private set
    private var lapGates = 0
    private var lapTime = 0f
    private var wasOnWater = false
    private var seenFlips = 0
    private var gateFlip = false
    private var seenLoops = 0
    private var seenRolls = 0
    var aerobatics = 0; private set
    /** Nejvyšší dosažený násobič komba v tomto letu. */
    var bestMultiplier = 1; private set
    /** Nejlepší přistání v tomto letu (počet hvězd). */
    var bestLandingStars = 0; private set
    /** Dokončené úseky dronu a lety dopravního letadla. */
    var laps = 0; private set
    var airlinerFlights = 0; private set
    /** Rekord úseku dronu na této mapě (s, 0 = zatím žádný) – nastaví hra z uložených rekordů. */
    var lapRecord = 0f
    /** Nejrychlejší úsek tohoto letu (s, 0 = žádný). */
    var bestLap = 0f; private set
    /** Naviják vrtulníku: 0..1, nad kterým cílem se vznáší. */
    var winch = 0f; private set
    var winchGoal: Goal? = null; private set
    private var formationAnnounced = false
    /** Těsné průlety kolem cizích letadel. */
    var trafficPasses = 0; private set
    /** Průlety pod skalními oblouky. */
    var arches = 0; private set
    private var seenMach = 0
    private var seenRotors = 0

    /** Herní čas misí (pro opakování manévrů). */
    private var clock = 0f
    /** Opakovaný manévr v krátké době dává čím dál méně bodů. */
    private class Streak(val window: Float) {
        var last = -1000f
        var n = 0
    }
    private val loopStreak = Streak(20f)
    private val rollStreak = Streak(20f)
    private val flipStreak = Streak(20f)
    private val nearStreak = Streak(8f)
    private val machStreak = Streak(30f)
    private val archStreak = Streak(40f)
    private val waterStreak = Streak(12f)
    private val waterRun = WaterRun(type)
    internal val slalom = if (freeFlight && !alternate && world.map == MapType.ISLANDS && type == AircraftType.SPORT)
        WaterSlalom() else null
    internal var raft = if (freeFlight && alternate && world.map == MapType.ISLANDS && type.helicopter)
        SeaRescue(true) else null
        private set
    private val baskets = if (world.map == MapType.COUNTRYSIDE) BasketPass() else null
    private val bridges = when (world.map) {
        MapType.CITY -> BridgePass()
        MapType.MOUNTAINS -> BridgePass(alpine = true)
        else -> null
    }
    private var lastBridge = -100f
    private var behindTrain = false
    /** Oblouk, ke kterému se letí, a strana, na které letadlo je. */
    private var arch: Arch? = null
    private var archSide = 0f
    /** Od posledního dosednutí: čas ve vzduchu a největší výška – proti bodům za „poskakování" po dráze. */
    private var airSinceTouch = 0f
    private var aglSinceTouch = 0f
    private var landingsJudged = 0
    private var hudTimer = 1f

    private fun repeatFactor(s: Streak): Float {
        s.n = if (clock - s.last < s.window) s.n + 1 else 0
        s.last = clock
        return 1f / (1 shl min(s.n, 4))
    }

    fun reset(resumeTime: Float = 0f) {
        slalom?.reset()
        if (freeFlight) raft?.restart(resumeTime) else raft = null
        score = 0; multiplier = 1; comboLeft = 0f
        rings = 0; targets = 0; rescued = 0; landingsScored = 0; nearMisses = 0
        gateFlip = false
        nearPending = false
        gates = 0; flipsScored = 0; lapGates = 0; lapTime = 0f; seenFlips = 0
        seenLoops = 0; seenRolls = 0; aerobatics = 0
        climb = 0f
        goals.clear(); popups.clear()
        lowFlying = false
        started = false; lowAccum = 0f; lowTimer = 0f; nearCooldown = 0f; seenLandings = 0
        noTargetAhead = 0f
        carrying = false; rescueTimer = 0f
        nextGear = null
        stage = Stage.ROUTE; routeDone = 0; stageTimer = 0f
        objective = ""
        clock = 0f
        waterRun.reset()
        wasOnWater = false
        landingPad?.reset()
        baskets?.reset()
        bridges?.reset()
        lastBridge = -100f
        seenRotors = 0
        behindTrain = false
        for (st in arrayOf(loopStreak, rollStreak, flipStreak, nearStreak, machStreak, archStreak, waterStreak)) { st.last = -1000f; st.n = 0 }
        formationAnnounced = false
        bestMultiplier = 1; trafficPasses = 0; seenMach = 0; arches = 0; arch = null
        bestLandingStars = 0; laps = 0; airlinerFlights = 0; bestLap = 0f; winch = 0f; winchGoal = null
        airSinceTouch = 0f; aglSinceTouch = 0f; landingsJudged = 0; hudTimer = 1f
    }

    // ------------------------------------------------------------------ hlavní smyčka

    fun update(dt: Float, f: FlightModel, combat: Combat?, traffic: AirTraffic? = null) {
        if (f.phase == FlightPhase.CRASHED) {
            combat?.recentExplosions?.clear()
            return
        }
        clock += dt
        raft?.pose(f.totalTime)
        if (f.landings < seenLandings) seenLandings = f.landings // letový model začal znovu
        if (f.phase == FlightPhase.AIRBORNE) {
            airSinceTouch += dt
            aglSinceTouch = max(aglSinceTouch, f.altitudeAgl)
        }
        if (!freeFlight && !started && (f.hasTakenOff || type.vertical)) {
            started = true
            seenLandings = f.landings
            start(f)
        }
        if (comboLeft > 0f) {
            // Při 78 m/s trvá přímý let od poslední brány až k dotyku
            // okolo 34 s. Po vysunutí klapek dej pilotovi na další úsek 40 s.
            comboLeft -= if (f.landingFlaps) dt * (COMBO_TIME / 40f) else dt
            if (comboLeft <= 0f && multiplier > 1) {
                multiplier = 1
                popups.add(Popup("Kombo vypršelo", 0))
            }
        }
        nearCooldown -= dt
        if (!freeFlight) updateLowFlying(dt, f)
        if (f.onWater != wasOnWater) {
            wasOnWater = f.onWater
            if (f.onWater) {
                waterRun.reset()
                val label = if (f.touchdownVs > -2.6f) "Hladké přistání na vodě" else "Na hladině!"
                popups.add(Popup(label, 0, Fx.WHOOSH))
            } else if (f.waterDistance >= 35f) {
                popups.add(Popup("Skluz po vodě · ${f.waterDistance.toInt()} m", 0, Fx.WHOOSH))
            }
        }
        val metres = if (f.ditching) 0 else waterRun.update(dt, f)
        if (metres > 0 && clock - waterStreak.last >= 3f) {
            val base = min(360, 60 + 60 * metres / waterRun.minimum)
            award((base * repeatFactor(waterStreak)).toInt(), "Nad hladinou · $metres m", false, extend = false, fx = Fx.WHOOSH)
        }
        updateNearMiss(f)
        if (type.drone && seenRotors != f.rotorPasses) {
            if (seenRotors < f.rotorPasses) award(550, "Mezi lopatkami!", true, fx = Fx.WHOOSH)
            seenRotors = f.rotorPasses
        }
        if (baskets?.update(f) == true) award(400, "Pod košem!", true, fx = Fx.WHOOSH)
        if (bridges?.update(f) == true && clock - lastBridge > 1f) {
            lastBridge = clock
            when {
                world.hasCity -> award(350, "Pod mostem!", true, fx = Fx.WHOOSH)
                bridges.throughStation -> award(700, "Skrz stanici!", true, fx = Fx.WHOOSH)
                bridges.underCable -> award(450, "Pod lanovkou!", true, fx = Fx.WHOOSH)
                bridges.underTrain -> award(550, "Pod vlakem!", true, fx = Fx.WHOOSH)
                else -> award(350, "Pod viaduktem!", true, fx = Fx.WHOOSH)
            }
        }
        if (world.map == MapType.MOUNTAINS) overtake(f)
        landingPad?.update(dt, f)
        updateLandings(f)
        updateAerobatics(f)
        updateSonic(f)
        if (traffic != null) updateTraffic(f, traffic)
        if (world.map == MapType.CANYONS) updateArches(f)
        if (freeFlight) {
            // Ve volném letu zůstane zvuk průletu a zpětná vazba na triky. Bez generování úkolů.
            slalom?.sample(f.x, f.y, f.z, f.totalTime, popups)
            if (type.drone) updateFlips(f)
            raft?.let { boat ->
                if (boat.waiting && operateWinch(dt, f, boat.target, f.hoverInput)) {
                    boat.hoisted(f.totalTime)
                    f.hoverAssist = 0f
                    winch = 0f
                    winchGoal = null
                    popups.add(Popup("Trosečník na palubě!", 0, Fx.BIG))
                }
            }
            if (type == AircraftType.AIRLINER && f.brake) updateAirliner(dt, f)
            combat?.recentExplosions?.clear()
            return
        }

        for (g in goals) {
            g.age += dt
            if (g.kind == GoalKind.GROUND_TARGET && (g.vx != 0f || g.vz != 0f)) {
                val nx = g.x + g.vx * dt
                val nz = g.z + g.vz * dt
                val gh = world.groundHeight(nx, nz)
                if (gh < World.SEA_LEVEL + 1f || blocked(nx, gh + 2f, nz, 4f)) {
                    g.vx = -g.vx; g.vz = -g.vz
                } else {
                    g.x = nx; g.z = nz; g.y = gh
                }
            } else if (g.kind == GoalKind.AIR_TARGET && g.style == TargetStyle.PIRATE) {
                g.movePirate(dt)
            } else if (g.kind == GoalKind.AIR_TARGET) {
                g.x += g.vx * dt
                g.z += g.vz * dt
                g.y += sin(g.age * 0.8f) * 0.6f * dt
            }
        }

        if (f.soaring != null && f.phase == FlightPhase.AIRBORNE) {
            // Přitažení ani naviják nejsou výškové metry získané v termice.
            climb += dt * min(f.verticalSpeed, f.soaring.vario).coerceAtLeast(0f)
            if (climb >= 30f) {
                climb -= 30f
                award(300, "Termika · +30 m", true)
            }
        }
        updateRings(f)
        if (combat != null) updateTargets(f, combat)
        if (type.helicopter) updateRescue(dt, f)
        if (type.airship) updateGears(f)
        if (type.drone) {
            updateGates(dt, f)
            updateFlips(f)
        }
        if (type == AircraftType.AIRLINER) updateAirliner(dt, f)
        if (started) refreshTargets(dt, f, combat)
        // text úkolu stačí obnovit v rytmu HUD (formátování je drahé)
        hudTimer += dt
        if (hudTimer >= 0.1f) {
            hudTimer = 0f
            objective = describe(f)
        }
        combat?.recentExplosions?.clear()
    }

    /** Okamžitě přepočítá text úkolu (jinak se obnovuje 10× za sekundu). */
    fun refreshObjective(f: FlightModel) {
        objective = if (freeFlight) "" else describe(f)
    }

    /** Místo pro cíl: nic negeneruje; nespočítané okolí bere jako obsazené. */
    private fun blocked(x: Float, y: Float, z: Float, r: Float): Boolean =
        world.hitObstacleCached(x, y, z, r, ObstacleKind.BUILDING) != null

    private fun start(f: FlightModel) {
        when (type) {
            AircraftType.GLIDER -> Unit
            AircraftType.SPORT -> startRings(f, takeoff = true)
            AircraftType.FIGHTER -> startRings(f)
            AircraftType.AIRLINER -> {
                stage = Stage.ROUTE
                routeDone = 0
                startRings(f)
            }
            AircraftType.HELICOPTER -> spawnPickup(f)
            AircraftType.BOMBER -> {
                // První shoz v ose za koncem dráhy. Stačí po vzletu srovnat let.
                if (world.map == MapType.ISLANDS && world.onRunway(f.x, f.z) &&
                    cos(f.travelHeading) > 0.97f && goals.isEmpty()
                ) {
                    goals.add(Goal(GoalKind.GROUND_TARGET, 0f, World.SEA_LEVEL, Buoy.FIRST_Z, Buoy.RADIUS, TargetStyle.BUOY))
                }
            }
            AircraftType.AIRSHIP -> if (!f.hasTakenOff && world.onRunway(f.x, f.z)) {
                // První pirát přeletí napříč dráhou po prvních dvou ozubených kolech.
                goals.add(Goal(GoalKind.AIR_TARGET, 0f, world.airportHeight + 51f, 0f,
                    TargetStyle.radius(TargetStyle.PIRATE), TargetStyle.PIRATE).apply {
                    orbit = 180f
                    cz = World.START_Z - 860f - orbit
                    angle = (PI / 2).toFloat() - 19.5f * TargetStyle.PIRATE_SPEED / orbit
                    movePirate(0f)
                })
            }
            AircraftType.DRONE -> startGates(f, takeoff = true)
        }
    }

    /**
     * Připíše body (× kombo). [comboUp] zvedne násobič, [extend] prodlouží běžící kombo
     * (akrobacie ve výšce ho prodlužovat nesmí – šlo by ho držet donekonečna bez rizika).
     */
    private fun award(base: Int, label: String, comboUp: Boolean, extend: Boolean = true, fx: Int = Fx.SMALL) {
        if (freeFlight) {
            popups.add(Popup(label, 0, fx))
            return
        }
        val pts = base * multiplier
        score += pts
        popups.add(Popup("$label +$pts", pts, fx))
        if (comboUp) {
            val raised = multiplier < MAX_MULT
            if (raised) multiplier++
            bestMultiplier = max(bestMultiplier, multiplier)
            comboLeft = COMBO_TIME
            if (raised) when {
                multiplier == MAX_MULT -> popups.add(Popup("Kombo ×$multiplier – maximum!", 0, Fx.COMBO))
                multiplier == 4 -> popups.add(Popup("Kombo ×4!", 0, Fx.COMBO))
                multiplier >= 3 -> popups.add(Popup("Kombo ×$multiplier", 0))
            }
        } else if (extend && multiplier > 1) {
            comboLeft = min(COMBO_TIME, comboLeft + 3f)
        }
    }

    private fun breakCombo(label: String) {
        if (multiplier > 1) popups.add(Popup("$label – kombo ztraceno", 0, Fx.BAD)) else popups.add(Popup(label, 0, Fx.BAD))
        multiplier = 1
        comboLeft = 0f
    }

    // ------------------------------------------------------------------ nízký let a těsné průlety

    // V údolí lze získat body i se staženým plynem. Stejná hranice platí
    // s pomocí i bez ní, počet bodů za metr stále vychází z rychlosti stroje.
    private fun passSpeed(f: FlightModel): Float =
        if (type == AircraftType.FIGHTER && world.map == MapType.CANYONS && f.y < Canyon.PLATEAU)
            2f * FlightModel.CANYON_CRUISE else cruise

    private fun updateLowFlying(dt: Float, f: FlightModel) {
        val agl = f.altitudeAgl
        lowFlying = f.phase == FlightPhase.AIRBORNE && (f.soaring?.tow ?: 0f) <= 0f &&
            agl > 1.5f && agl < lowLimit && f.speed > passSpeed(f) * 0.3f
        if (lowFlying) {
            val close = 1f - agl / lowLimit
            val rate = 70f * (f.speed / cruise).coerceIn(0f, 1.5f) * close * close
            lowAccum += rate * dt
            lowTimer += dt
            if (lowTimer > 2.5f) flushLow()
        } else if (lowAccum > 0f) {
            flushLow()
        }
    }

    private fun flushLow() {
        val base = lowAccum.toInt()
        lowAccum = 0f
        lowTimer = 0f
        if (base > 0) award(base, "Nízký let", false, fx = Fx.LOW)
    }

    /** Nízký průlet od posledního vozu přes celou pohybující se soupravu. */
    private fun overtake(f: FlightModel) {
        if (f.phase != FlightPhase.AIRBORNE || abs(f.z - AlpineRail.Z) > 10f ||
            f.y < AlpineRail.TRACK || f.y > AlpineRail.TRACK + 15f) {
            behindTrain = false
            return
        }
        val dx = f.x - AlpineRail.trainX(f.totalTime)
        if (abs(dx) > 100f || f.x < RailMouth.WEST_X || f.x > RailMouth.EAST_X) behindTrain = false
        else if (dx <= -AlpineRail.TRAIN_HALF) behindTrain = true
        else if (behindTrain && dx >= AlpineRail.TRAIN_HALF) {
            behindTrain = false
            award(600, "Rychlejší než vlak!", true, fx = Fx.WHOOSH)
        }
    }

    private fun updateNearMiss(f: FlightModel) {
        if (f.phase != FlightPhase.AIRBORNE || f.speed < passSpeed(f) * 0.45f) {
            nearPending = false
            return
        }
        if (nearCooldown > 0f) return
        // pomalé stroje mají menší „bublinu", ať se nedá bez rizika sbírat nad lesem
        val probe = when {
            type.helicopter -> world.hitObstacle(f.x, f.y + 1.5f, f.z, 9f)
            type.airship -> world.hitObstacle(f.x, f.y, f.z, 16f)
            type.drone -> world.hitObstacle(f.x, f.y, f.z, 5f)
            else -> world.hitObstacle(f.x, f.y, f.z, type.radius + 14f)
        }
        if (probe != null && probe != ObstacleKind.BRIDGE && probe != ObstacleKind.CABLE &&
            !(type.drone && probe == ObstacleKind.TURBINE)) {
            // Těsný průlet je úspěšný až při výletu z okolí překážky.
            nearPending = true
        } else if (nearPending) {
            nearPending = false
            nearCooldown = if (type.drone) 1.1f else 1.6f
            val pts = (150 * repeatFactor(nearStreak)).toInt()
            if (pts >= 20) {
                nearMisses++
                award(pts, "Těsně!", false, fx = Fx.WHOOSH)
            }
        }
    }

    /** Stíhačka prorazila zvukovou bariéru (třesk obstará renderer, body jsou tady). */
    private fun updateSonic(f: FlightModel) {
        if (f.machCrossings < seenMach) seenMach = f.machCrossings
        while (f.machCrossings > seenMach) {
            seenMach++
            val pts = (300 * repeatFactor(machStreak)).toInt()
            if (pts >= 20) award(pts, "Zvuková bariéra!", false, extend = false, fx = Fx.NONE)
        }
    }

    /** Nejbližší skalní oblouk v okolí. */
    private fun archNear(x: Float, z: Float, range: Float): Arch? {
        var best: Arch? = null
        var bestD = range * range
        for (cz in World.chunkOf(z - range)..World.chunkOf(z + range)) for (cx in World.chunkOf(x - range)..World.chunkOf(x + range)) {
            for (a in world.arches(cx, cz)) {
                val d = (a.x - x) * (a.x - x) + (a.z - z) * (a.z - z)
                if (d < bestD) { bestD = d; best = a }
            }
        }
        return best
    }

    /** Body za průlet pod skalním obloukem. */
    private fun updateArches(f: FlightModel) {
        val a = archNear(f.x, f.z, 350f)
        val side = a?.along(f.x, f.z) ?: 0f
        if (a != null && a === arch && (side < 0f) != (archSide < 0f) && f.phase == FlightPhase.AIRBORNE && a.inOpening(f.x, f.y, f.z)) {
            arches++
            award((400 * repeatFactor(archStreak)).toInt(), "Průlet obloukem!", true, fx = Fx.WHOOSH)
        }
        arch = a
        archSide = side
    }

    /** Těsný průlet kolem cizího letadla – jednou za každé přiblížení. */
    private fun updateTraffic(f: FlightModel, traffic: AirTraffic) {
        if (f.phase != FlightPhase.AIRBORNE) return
        if (!formationAnnounced && traffic.formationSeconds >= 1.5f) {
            popups.add(Popup("Ve formaci!", 0, Fx.BIG))
            formationAnnounced = true
        }
        for (p in traffic.planes) {
            if (!p.active || traffic.inFormation(p)) continue
            val d = traffic.distanceTo(p, f)
            if (!p.passed && (p.closeThisFrame || d < AirTraffic.NEAR_PASS)) {
                p.passed = true
                trafficPasses++
                award(250, "Těsně kolem letadla!", false, fx = Fx.AIR_PASS)
            } else if (p.passed && d > AirTraffic.NEAR_PASS * 4f) {
                p.passed = false
            }
        }
    }

    /** Body za dokončený looping a výkrut (nízko nad zemí dvojnásob). */
    private fun updateAerobatics(f: FlightModel) {
        val low = f.altitudeAgl < lowLimit * 1.5f
        if (f.loops < seenLoops) seenLoops = f.loops
        if (f.rolls < seenRolls) seenRolls = f.rolls
        while (f.loops > seenLoops) {
            seenLoops++
            aerobatics++
            val k = repeatFactor(loopStreak)
            award(((if (low) 600 else 300) * k).toInt(), if (low) "Nízký looping" else "Looping", false, extend = low)
        }
        while (f.rolls > seenRolls) {
            seenRolls++
            aerobatics++
            val k = repeatFactor(rollStreak)
            award(((if (low) 360 else 180) * k).toInt(), if (low) "Nízký výkrut" else "Výkrut", false, extend = low)
        }
    }

    private fun updateLandings(f: FlightModel) {
        if (f.landings <= seenLandings) return
        seenLandings = f.landings
        // první přistání letu se počítá vždy, další jen po opravdovém letu (ne „poskakováním" po dráze)
        val earned = landingsJudged == 0 || (airSinceTouch >= 15f && aglSinceTouch >= 30f)
        airSinceTouch = 0f
        aglSinceTouch = 0f
        if (landingPad?.onMark == true && earned) {
            landingsJudged++
            val label = when {
                landingPad.centered && f.touchdownVs > -1.6f -> "Přesně na H!"
                f.touchdownVs > -2.6f -> "Měkké přistání na střeše"
                else -> "Na ploše!"
            }
            popups.add(Popup(label, 0, Fx.BIG))
        }
        if (f.onRiver) {
            popups.add(Popup(if (f.touchdownVs > -2.7f) "Hladké dosednutí!" else "Na řece!", 0, Fx.BIG))
            return
        }
        if (type.vertical || !f.lastLandingOnRunway) return
        landingsJudged++
        if (earned) {
            val vs = f.touchdownVs
            val (stars, base) = when {
                vs > -1.3f -> Pair("★★★", 1500)
                vs > -2.6f -> Pair("★★", 800)
                else -> Pair("★", 400)
            }
            bestLandingStars = max(bestLandingStars, stars.length)
            landingsScored++
            award(base, "Přistání $stars", true, fx = Fx.BIG)
        } else if (!freeFlight && type != AircraftType.AIRLINER) {
            popups.add(Popup("Přistání – body až po dalším okruhu", 0))
        }
        if (type == AircraftType.AIRLINER && stage == Stage.LAND) {
            award(2500, "Let dokončen", false, fx = Fx.BIG)
            airlinerFlights++
            routeDone = 0
            f.brake = true
        }
        // Dosednutí mimo poslední bránu nedokončí misi. I tehdy musí po
        // zastavení následovat otočení, odbrzdění a další možnost přiblížení.
        if (type == AircraftType.AIRLINER && f.brake) {
            goals.removeAll { it.kind == GoalKind.RUNWAY || it.kind == GoalKind.RING }
            stage = Stage.BRAKING
        }
    }

    // ------------------------------------------------------------------ kruhy

    private fun usesRings() = type == AircraftType.SPORT || type == AircraftType.FIGHTER ||
        (type == AircraftType.AIRLINER && (stage == Stage.ROUTE || stage == Stage.APPROACH))

    private fun startRings(f: FlightModel, takeoff: Boolean = false) {
        goals.removeAll { it.kind == GoalKind.RING }
        // První kruh po vzletu je přímo nad volnou dráhou. Na zamíření stačí
        // upravit výšku, zatáčka přichází až s druhým kruhem.
        val z = f.z - 570f
        val first = if (takeoff && f.altitudeAgl < 8f && abs(f.travelHeading) < 0.1f &&
            world.onRunway(f.x, f.z) && world.onRunway(0f, z)) {
            Goal(GoalKind.RING, 0f, world.airportHeight + 34f, z, ringRadius).apply { spawnDist = 570f }
        } else spawnRing(f.x, f.y, f.z, f.travelHeading, f.speed) ?: return
        goals.add(first)
        addPreview(first, f.travelHeading, f.speed)
    }

    private fun addPreview(from: Goal, heading: Float, speed: Float) {
        if (type == AircraftType.AIRLINER && routeDone + 1 >= ROUTE_RINGS) return
        val h = kotlin.math.atan2(from.nx, -from.nz).takeIf { !it.isNaN() } ?: heading
        val p = spawnRing(from.x, from.y, from.z, h, speed) ?: return
        p.preview = true
        goals.add(p)
    }

    private fun ringDistance(speed: Float): Float = when (type) {
        AircraftType.GLIDER -> 480f
        AircraftType.SPORT -> 650f
        AircraftType.FIGHTER -> (speed * 4.5f).coerceIn(900f, 2600f)
        AircraftType.AIRLINER -> 3800f
        AircraftType.BOMBER -> 2200f
        AircraftType.HELICOPTER -> 600f
        AircraftType.AIRSHIP -> 600f
        AircraftType.DRONE -> 200f
    }

    private fun ringHeights(city: Boolean): Pair<Float, Float> = when {
        city && type != AircraftType.AIRLINER -> Pair(16f, 50f)
        type == AircraftType.SPORT -> Pair(10f, 45f)
        type == AircraftType.FIGHTER -> Pair(15f, 80f)
        type == AircraftType.AIRLINER -> Pair(150f, 450f)
        else -> Pair(40f, 160f)
    }

    /** Najde průchozí místo pro kruh před daným bodem; v horách dává přednost údolím, ve městě ulicím. */
    fun spawnRing(fromX: Float, fromY: Float, fromZ: Float, heading: Float, speed: Float): Goal? {
        val dist = ringDistance(speed)
        val canyon = world.map == MapType.CANYONS && type != AircraftType.AIRLINER
        val valley = canyon || world.map == MapType.MOUNTAINS && type != AircraftType.AIRLINER
        if (canyon && rnd.nextFloat() < 0.5f) archRing(fromX, fromY, fromZ, heading, dist)?.let { return it }
        var best: Goal? = null
        var bestScore = Float.MAX_VALUE
        for (k in 0 until 18) {
            val ang = heading + (rnd.nextFloat() - 0.5f) * 1.3f
            val d = dist * (0.8f + 0.4f * rnd.nextFloat())
            var px = fromX + sin(ang) * d
            var pz = fromZ - cos(ang) * d
            var nx = px - fromX
            var nz = pz - fromZ
            val city = world.hasCity && world.distToCity(px, pz) < World.CITY_RADIUS - 200f && type != AircraftType.AIRLINER
            var r = ringRadius
            if (city) {
                // kruh nad ulicí mezi domy, natočený podél ulice
                r = min(r, 13f)
                if (abs(nx) > abs(nz)) {
                    pz = World.CITY_Z + floor((pz - World.CITY_Z) / World.BLOCK) * World.BLOCK + World.ROAD / 2f
                    nz = 0f
                } else {
                    px = World.CITY_X + floor((px - World.CITY_X) / World.BLOCK) * World.BLOCK + World.ROAD / 2f
                    nx = 0f
                }
            }
            val nl = sqrt(nx * nx + nz * nz)
            if (nl < 1e-3f) continue
            nx /= nl; nz /= nl
            var gh = max(world.groundHeight(px, pz), World.SEA_LEVEL)
            // dopravní letadlo letí nad krajinou, ne po dně kaňonu
            if (type == AircraftType.AIRLINER) gh = max(gh, world.openSky - 150f)
            val (lo, hi) = ringHeights(city)
            val py = gh + r + lo + rnd.nextFloat() * (hi - lo)
            if (py > type.ceiling - 50f) continue
            // v údolích vyhrává nejnižší místo; vyšší už nemá smysl zkoumat
            if (valley && gh >= bestScore) continue
            if (!ringClear(px, py, pz, r, nx, nz)) continue
            val sc = when {
                // kaňonem: na dně a pokud možno na dohled, ať se letí zatáčkami a ne přes plošinu
                canyon -> gh + 1.5f * wallBetween(fromX, fromY, fromZ, px, py, pz)
                valley -> gh
                else -> rnd.nextFloat()
            }
            if (sc < bestScore) {
                bestScore = sc
                best = Goal(GoalKind.RING, px, py, pz, r).also {
                    it.nx = nx; it.nz = nz
                    it.spawnDist = sqrt((px - fromX) * (px - fromX) + (pz - fromZ) * (pz - fromZ))
                }
            }
        }
        if (best == null) {
            // nouzově vysoko nad terénem
            val px = fromX + sin(heading) * dist
            val pz = fromZ - cos(heading) * dist
            var py = max(world.groundHeight(px, pz), World.SEA_LEVEL) + 280f
            if (type == AircraftType.AIRLINER) py = max(py, world.openSky + 130f)
            var lift = 0
            while (lift++ < 6 && world.towerBeyond(px, py, pz, ringRadius)) py += 40f
            best = Goal(GoalKind.RING, px, min(py, type.ceiling - 60f), pz, ringRadius).also {
                it.nx = sin(heading); it.nz = -cos(heading); it.spawnDist = dist
            }
        }
        return best
    }

    /** O kolik nejvýš přesahuje terén spojnici dvou bodů (0 = je na ni vidět). */
    private fun wallBetween(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float): Float {
        var over = 0f
        for (s in 1..7) {
            val t = s / 8f
            over = max(over, world.groundHeight(ax + (bx - ax) * t, az + (bz - az) * t) - (ay + (by - ay) * t))
        }
        return over
    }

    /** Kruh přímo v otvoru skalního oblouku, pokud nějaký leží zhruba ve směru letu. */
    private fun archRing(fromX: Float, fromY: Float, fromZ: Float, heading: Float, dist: Float): Goal? {
        val a = archNear(fromX + sin(heading) * dist, fromZ - cos(heading) * dist, dist * 0.7f) ?: return null
        val dx = a.x - fromX
        val dz = a.z - fromZ
        val d = sqrt(dx * dx + dz * dz)
        if (d < dist * 0.45f || abs(FlightModel.wrapPi(kotlin.math.atan2(dx, -dz) - heading)) > 0.8f) return null
        val r = min(ringRadius, min(a.rise * 0.38f, a.halfSpan * 0.55f))
        val y = a.ground + a.rise * 0.48f
        // otočit ve směru, ze kterého se přilétá
        val s = if (a.along(fromX, fromZ) < 0f) 1f else -1f
        val nx = -a.uz * s
        val nz = a.ux * s
        if (wallBetween(fromX, fromY, fromZ, a.x, y, a.z) > 0f || !ringClear(a.x, y, a.z, r, nx, nz)) return null
        return Goal(GoalKind.RING, a.x, y, a.z, r).also { it.nx = nx; it.nz = nz; it.spawnDist = d }
    }

    /** Kruh nesmí zasahovat do terénu ani do budov a stromů. */
    fun ringClear(px: Float, py: Float, pz: Float, r: Float, nx: Float, nz: Float): Boolean {
        val sx = -nz
        val sz = nx
        val ex = abs(sx) * r + 2f
        val ez = abs(sz) * r + 2f
        val known = world.hasContent(World.chunkOf(px - ex), World.chunkOf(pz - ez)) &&
            world.hasContent(World.chunkOf(px + ex), World.chunkOf(pz + ez))
        // rychlému letadlu leží další kruh tak daleko, že tam krajina ještě není spočítaná
        if (!known && !world.generateForQueries) {
            for (k in 0 until 10) {
                val a = (2.0 * PI * k / 10).toFloat()
                val side = cos(a) * r
                val qy = py + sin(a) * r
                val ground = max(world.groundHeight(px + sx * side, pz + sz * side), World.SEA_LEVEL)
                if (qy < ground + 12f) return false
                // koruny stromů přesahují o pár metrů i vedle kruhu
                val wide = side + if (side < 0f) -8f else 8f
                if (qy < ground + max(world.reserveBeyond(px + sx * side, pz + sz * side), world.reserveBeyond(px + sx * wide, pz + sz * wide))) return false
            }
            return !world.towerBeyond(px, py, pz, r)
        }
        if (blocked(px, py, pz, r * 0.95f)) return false
        for (k in 0 until 10) {
            val a = (2.0 * PI * k / 10).toFloat()
            val qx = px + sx * cos(a) * r
            val qz = pz + sz * cos(a) * r
            val qy = py + sin(a) * r
            if (qy < max(world.groundHeight(qx, qz), World.SEA_LEVEL) + 3f) return false
            if (blocked(qx, qy, qz, 2f)) return false
        }
        return true
    }

    /** Široké minutí. U šikmé brány může její rovina ležet daleko za místem,
     * kde jsme ji skutečně minuli. Sledujeme proto přiblížení a odlet ve směru letu. */
    private fun flewPast(g: Goal, f: FlightModel, prev: Float, side: Float): Boolean {
        if (prev.isNaN() || f.phase != FlightPhase.AIRBORNE) {
            g.approached = false
            g.outboundSince = Float.NaN
        }
        if (f.phase != FlightPhase.AIRBORNE) return false
        val course = f.travelHeading
        val vx = sin(course)
        val vz = -cos(course)
        val away = (f.x - g.x) * vx + (f.z - g.z) * vz
        if (side < 0f && away < 0f) g.approached = true
        if (!g.approached) return false
        // Záměrný obrat necháme dokončit, i kdyby se hráč pro kruh vrátil zezadu.
        if (side <= prev || away <= 0f || vx * g.nx + vz * g.nz < 0.25f ||
            abs(f.bank) > 0.22f || abs(f.pitch) > 1f) {
            g.outboundSince = Float.NaN
            return false
        }
        if (g.outboundSince.isNaN()) g.outboundSince = clock
        return clock - g.outboundSince >= 1.4f && away > 2f * g.radius
    }

    private enum class Pass { PENDING, MISSED, THROUGH, CENTER }

    /** Průsečík úsečky s rovinou cíle, i při šikmém průletu mezi dvěma snímky. */
    private fun passResult(g: Goal, f: FlightModel): Pass {
        val gate = g.kind == GoalKind.GATE
        val dx = f.x - g.x
        val dy = f.y - g.y
        val dz = f.z - g.z
        val side = dx * g.nx + dz * g.nz
        val across = dz * g.nx - dx * g.nz
        val prev = g.prevSide
        val prevAcross = g.prevAcross
        val prevAbove = g.prevAbove
        g.prevSide = side
        g.prevAcross = across
        g.prevAbove = dy
        if (!prev.isNaN() && (prev < 0f) != (side < 0f)) {
            val t = prev / (prev - side)
            val error = CourseLine.error(g, World.lerp(prevAcross, across, t), World.lerp(prevAbove, dy, t))
            if (error <= 0.30f) return Pass.CENTER
            if (error <= (if (gate) 1.1f else 1.05f)) return Pass.THROUGH
            if (error < (if (gate) 4f else 3f)) return Pass.MISSED
        }
        if ((gate || type == AircraftType.SPORT) && flewPast(g, f, prev, side)) return Pass.MISSED
        val far = if (gate) g.age > 6f && sqrt(dx * dx + dz * dz) > g.spawnDist * 2f + 400f
            else g.age > 8f && sqrt(dx * dx + dy * dy + dz * dz) > g.spawnDist * 1.6f + 900f
        return if (far) Pass.MISSED else Pass.PENDING
    }

    private fun updateRings(f: FlightModel) {
        if (!usesRings()) return
        val current = goals.firstOrNull { it.kind == GoalKind.RING && !it.preview } ?: return
        when (val pass = passResult(current, f)) {
            Pass.THROUGH, Pass.CENTER -> {
                goals.remove(current)
                rings++
                val base = when (type) {
                    AircraftType.AIRLINER -> 350
                    AircraftType.FIGHTER -> 250
                    else -> 200
                }
                val label = when {
                    type == AircraftType.AIRLINER && stage == Stage.APPROACH -> "Koridor"
                    type == AircraftType.AIRLINER -> "Bod trasy"
                    pass == Pass.CENTER -> "Kruh · střed!"
                    else -> "Kruh"
                }
                award(base, label, true)
                if (type == AircraftType.AIRLINER) {
                    val before = stage
                    onAirlinerRing(f)
                    // trasa skončila – brány koridoru už jsou připravené
                    if (before != stage && stage == Stage.APPROACH) return
                }
                val next = goals.firstOrNull { it.kind == GoalKind.RING && it.preview }
                if (next != null) {
                    next.preview = false
                    next.prevSide = Float.NaN
                    if (!(type == AircraftType.AIRLINER && stage == Stage.APPROACH)) addPreview(next, f.travelHeading, f.speed)
                } else if (!(type == AircraftType.AIRLINER && stage != Stage.ROUTE)) {
                    startRings(f)
                }
            }
            Pass.MISSED -> {
                breakCombo("Vedle!")
                if (type == AircraftType.AIRLINER && stage == Stage.APPROACH) {
                    startApproach(f)
                } else {
                    startRings(f)
                }
            }
            Pass.PENDING -> Unit
        }
    }

    // ------------------------------------------------------------------ dopravní letadlo

    private fun onAirlinerRing(f: FlightModel) {
        if (stage == Stage.ROUTE) {
            routeDone++
            if (routeDone >= ROUTE_RINGS) {
                popups.add(Popup("Trasa splněna – leť do přistávacího koridoru", 0, Fx.BIG))
                startApproach(f)
            }
        } else if (stage == Stage.APPROACH) {
            // Při průletu od letiště ven nech pilotovi plný tah na obrat.
            if (f.phase == FlightPhase.AIRBORNE && abs(f.heading) < FlightModel.rad(45f)) {
                f.landingFlaps = true
            }
            if (goals.any { it.kind == GoalKind.RING }) return
            stage = Stage.LAND
            goals.add(Goal(GoalKind.RUNWAY, 0f, world.airportHeight, World.RUNWAY_HALF_LENGTH - 300f, 30f))
            popups.add(Popup("Přistaň na dráze", 0))
        }
    }

    /**
     * Tři brány na sestupové ose k prahu dráhy (přílet od +Z, let směrem -Z). Výšky
     * klesají k dráze a přímka mezi branami (i od poslední k prahu) vede nad terénem.
     */
    private fun startApproach(f: FlightModel) {
        stage = Stage.APPROACH
        f.landingFlaps = false
        goals.removeAll { it.kind == GoalKind.RING || it.kind == GoalKind.RUNWAY }
        val threshold = World.RUNWAY_HALF_LENGTH
        val dists = floatArrayOf(2200f, 4500f, 7000f)
        val ys = FloatArray(3)
        var innerD = 0f
        var innerY = world.airportHeight + 12f
        for ((i, d) in dists.withIndex()) {
            // na 3° sestupové ose mířící 300 m za práh – tam, kam míří i světla PAPI (2 bílá + 2 červená)
            var y = max(world.airportHeight + (d + 300f) * 0.0524f + type.gearHeight + 1.2f, world.groundHeight(0f, threshold + d) + 70f)
            var s = innerD + 100f
            while (s < d) {
                val margin = (12f + s * 0.025f).coerceAtMost(45f)
                val t = max(world.groundHeight(0f, threshold + s), World.SEA_LEVEL) + margin
                val k = (s - innerD) / (d - innerD)
                y = max(y, innerY + (t - innerY) / k)
                s += 100f
            }
            y = max(y, innerY)
            ys[i] = y
            innerD = d
            innerY = y
        }
        // nejvzdálenější brána je první v pořadí
        for (i in 2 downTo 0) {
            val z = threshold + dists[i]
            goals.add(Goal(GoalKind.RING, 0f, ys[i], z, ringRadius).also {
                it.nx = 0f; it.nz = -1f
                it.preview = i < 2
                // na bránu se letí z velké dálky – nesmí se hned počítat jako minutá
                val dx = f.x - it.x
                val dz = f.z - it.z
                it.spawnDist = max(9000f, sqrt(dx * dx + dz * dz) + 2000f)
            })
        }
    }

    private fun updateAirliner(dt: Float, f: FlightModel) {
        when (stage) {
            Stage.LAND -> {
                // přeletěl a vzdálil se – nový nálet
                if (f.phase == FlightPhase.AIRBORNE && sqrt(f.x * f.x + f.z * f.z) > 9000f) startApproach(f)
            }
            Stage.BRAKING -> if (f.phase == FlightPhase.ROLLING && f.speed < 2f) {
                stage = Stage.DONE
                stageTimer = 3f
                // otočí se tam, kde zbývá dost dráhy na další rozjezd (a srovná se do osy)
                f.taxiTarget = f.bestTakeoffHeading()
                popups.add(Popup(if (freeFlight) "Zastaveno · připrav se na vzlet" else "Stojíš – další let za chvíli", 0))
            }
            Stage.DONE -> {
                stageTimer -= dt
                if (stageTimer <= 0f && f.taxiTarget.isNaN()) {
                    f.brake = false
                    if (routeDone >= ROUTE_RINGS) {
                        startApproach(f)
                    } else {
                        stage = Stage.ROUTE
                        if (!freeFlight) startRings(f)
                    }
                }
            }
            else -> Unit
        }
    }

    // ------------------------------------------------------------------ cíle (stíhačka, bombardér)

    private fun refreshTargets(dt: Float, f: FlightModel, combat: Combat?) {
        val wantAir = when (type) {
            AircraftType.FIGHTER -> 2
            AircraftType.AIRSHIP -> 2
            else -> 0
        }
        val wantGround = when (type) {
            AircraftType.FIGHTER -> 2
            AircraftType.BOMBER -> 3
            else -> 0
        }
        // vzdálené a zmizelé cíle nahradit novými před letadlem
        goals.removeAll {
            (it.kind == GoalKind.GROUND_TARGET || it.kind == GoalKind.AIR_TARGET) &&
                (it.dead || dist2(it, f) > 9000f * 9000f && !incoming(it, combat))
        }
        var air = goals.count { it.kind == GoalKind.AIR_TARGET }
        var ground = goals.count { it.kind == GoalKind.GROUND_TARGET }
        var attempts = 0
        while (air < wantAir && attempts++ < 3) {
            spawnAirTarget(f)?.let { goals.add(it); air++ }
        }
        attempts = 0
        while (ground < wantGround && attempts++ < 3) {
            val style = if (type == AircraftType.BOMBER) {
                intArrayOf(TargetStyle.FACTORY, TargetStyle.FUEL, TargetStyle.RADAR, TargetStyle.FACTORY)[rnd.nextInt(4)]
            } else {
                intArrayOf(TargetStyle.RADAR, TargetStyle.FUEL, TargetStyle.TANK)[rnd.nextInt(3)]
            }
            spawnGroundTarget(f, style)?.let { goals.add(it); ground++ }
        }

        // Po přeletu celé skupiny nabídnout jediný další nálet. V zatáčce
        // může pilot mířit zpět a blízké cíle musí zůstat na místě.
        if (type != AircraftType.BOMBER && type != AircraftType.FIGHTER) return
        if (air < wantAir || ground < wantGround || f.phase != FlightPhase.AIRBORNE ||
            abs(f.bank) > 0.2f || abs(f.pitch) > 1f
        ) {
            noTargetAhead = 0f
            return
        }
        noTargetAhead += dt
        val hx = sin(f.travelHeading)
        val hz = -cos(f.travelHeading)
        var farthest = 1100f
        var replace = -1
        for (i in goals.indices) {
            val g = goals[i]
            if (g.kind != GoalKind.GROUND_TARGET && g.kind != GoalKind.AIR_TARGET) continue
            val behind = (f.x - g.x) * hx + (f.z - g.z) * hz
            if (behind <= 0f) {
                noTargetAhead = 0f
                return
            }
            if (noTargetAhead >= 3f && behind > farthest && !incoming(g, combat)) {
                farthest = behind
                replace = i
            }
        }
        if (noTargetAhead < 3f) return
        noTargetAhead = 2.4f // při neúspěchu zkusit až za 0,6 s
        if (replace < 0) return
        val old = goals[replace]
        val next = if (old.kind == GoalKind.AIR_TARGET) spawnAirTarget(f) else spawnGroundTarget(f, old.style)
        if (next != null) {
            goals[replace] = next
            noTargetAhead = 0f
        }
    }

    /** V půdorysu letí i bomba rovně. Bez odporu a výšky raději ochráníme delší úsek. */
    private fun incoming(g: Goal, combat: Combat?): Boolean {
        if (combat == null) return false
        val speed = sqrt(g.vx * g.vx + g.vz * g.vz)
        fun near(x: Float, z: Float, vx: Float, vz: Float, t: Float, blast: Float): Boolean {
            val r = g.radius + blast * 0.5f + speed * t
            return segDist2(x, 0f, z, x + vx * t, 0f, z + vz * t, g.x, 0f, g.z) <= r * r
        }
        for (r in combat.rockets) if (near(r.x, r.z, r.vx, r.vz, Combat.ROCKET_LIFE - r.age, Combat.ROCKET_BLAST)) return true
        for (b in combat.bombs) if (near(b.x, b.z, b.vx, b.vz, Combat.BOMB_LIFE - b.age, Combat.BOMB_BLAST)) return true
        return false
    }

    private fun dist2(g: Goal, f: FlightModel): Float {
        val dx = g.x - f.x
        val dz = g.z - f.z
        return dx * dx + dz * dz
    }

    fun spawnGroundTarget(f: FlightModel, style: Int): Goal? {
        val ocean = world.map == MapType.ISLANDS
        // Při vzletu má zůstat nejbližším cílem bóje v ose dráhy.
        val lead = if (ocean && type == AircraftType.BOMBER && world.onRunway(f.x, f.z) &&
            goals.any { it.style == TargetStyle.BUOY && it.z == Buoy.FIRST_Z }
        ) max(1400f, f.z - Buoy.FIRST_Z + 300f) else 1400f
        val r = TargetStyle.radius(style)
        var best: Goal? = null
        var choices = if (world.map == MapType.CANYONS) 3 else 1 // v kaňonech radši na dně než na plošině
        for (k in 0 until 24) {
            val ang = f.travelHeading + (rnd.nextFloat() - 0.5f) * 1.8f
            val d = lead + rnd.nextFloat() * 2600f
            val px = f.x + sin(ang) * d
            val pz = f.z - cos(ang) * d
            val gh = world.groundHeight(px, pz)
            if (ocean) {
                if (goals.any {
                    val dx = it.x - px
                    val dz = it.z - pz
                    it.kind == GoalKind.GROUND_TARGET && dx * dx + dz * dz < 340f * 340f
                }) continue
                // Na pevnině zůstávají běžné cíle. Na otevřeném moři se nemusí
                // každým snímkem znovu hledat vhodná rovina pro pozemní cíl.
                if (gh < World.SEA_LEVEL - 2f && (k >= 4 || style == TargetStyle.BUOY) &&
                    Buoy.fits(world, px, pz)
                ) return Goal(GoalKind.GROUND_TARGET, px, World.SEA_LEVEL, pz, Buoy.RADIUS, TargetStyle.BUOY)
                if (style == TargetStyle.BUOY) continue
            }
            if (gh < World.SEA_LEVEL + 1f) continue
            val slope = abs(world.groundHeight(px + r, pz) - world.groundHeight(px - r, pz)) +
                abs(world.groundHeight(px, pz + r) - world.groundHeight(px, pz - r))
            if (slope > 6f) continue
            if (world.airportWeight(px, pz) > 0.3f) continue
            if (blocked(px, gh + 4f, pz, r + 4f)) continue
            val g = Goal(GoalKind.GROUND_TARGET, px, gh, pz, r, style)
            if (style == TargetStyle.TANK) {
                val a = rnd.nextFloat() * 2f * PI.toFloat()
                g.vx = cos(a) * 5f
                g.vz = sin(a) * 5f
            }
            if (best == null || g.y < best.y) best = g
            if (--choices == 0) break
        }
        return best
    }

    private fun spawnAirTarget(f: FlightModel): Goal? {
        if (type.airship) return spawnPirate(f)
        var best: Goal? = null
        var choices = if (world.map == MapType.CANYONS) 3 else 1
        for (k in 0 until 10) {
            val ang = f.travelHeading + (rnd.nextFloat() - 0.5f) * 2.2f
            val d = 1200f + rnd.nextFloat() * 1800f
            val px = f.x + sin(ang) * d
            val pz = f.z - cos(ang) * d
            val gh = world.surfaceHeight(px, pz)
            val py = min(gh + 120f + rnd.nextFloat() * 330f, type.ceiling - 150f)
            if (py < gh + 60f) continue
            if (blocked(px, py, pz, 15f)) continue
            val g = Goal(GoalKind.AIR_TARGET, px, py, pz, 8f, TargetStyle.BALLOON).also {
                val a = rnd.nextFloat() * 2f * PI.toFloat()
                it.vx = cos(a) * 3f
                it.vz = sin(a) * 3f
            }
            if (best == null || g.y < best.y) best = g
            if (--choices == 0) break
        }
        return best
    }

    /** Zaměřovač i vyhodnocení výbuchu musí počítat se stejnou výškou a velikostí cíle. */
    private fun inBlast(g: Goal, x: Float, y: Float, z: Float, radius: Float): Boolean {
        val dx = g.x - x
        val dy = g.y + (if (g.style == TargetStyle.BUOY) Buoy.DECK else g.radius * 0.5f) - y
        val dz = g.z - z
        val reach = radius * 0.5f + g.radius
        return dx * dx + dy * dy + dz * dz < reach * reach
    }

    internal fun bombOnTarget(impact: FloatArray): Boolean {
        if (freeFlight || type != AircraftType.BOMBER) return false
        for (g in goals) {
            if (g.kind == GoalKind.GROUND_TARGET && !g.dead &&
                inBlast(g, impact[0], impact[1], impact[2], Combat.BOMB_BLAST)) return true
        }
        return false
    }

    private fun updateTargets(f: FlightModel, combat: Combat) {
        // přímý zásah balonu raketou nebo piráta dělovou koulí
        // (zkoumá se celá úsečka uletěná za snímek – rychlá raketa jinak balon „přeskočí")
        for (g in goals) {
            if (g.kind != GoalKind.AIR_TARGET || g.dead) continue
            val rr = (g.radius + Combat.ROCKET_MARGIN) * (g.radius + Combat.ROCKET_MARGIN)
            var hit: Rocket? = null
            for (r in combat.rockets) {
                if (segDist2(r.px, r.py, r.pz, r.x, r.y, r.z, g.x, g.y, g.z) < rr) { hit = r; break }
            }
            if (hit != null) {
                // vybuchne v místě největšího přiblížení
                closestOnSegment(hit.px, hit.py, hit.pz, hit.x, hit.y, hit.z, g.x, g.y, g.z)
                hit.x = seg[0]; hit.y = seg[1]; hit.z = seg[2]
                combat.detonate(hit)
            }
            val rs = (g.radius + Combat.SHELL_MARGIN) * (g.radius + Combat.SHELL_MARGIN)
            var shell: Shell? = null
            for (sh in combat.shells) {
                if (segDist2(sh.px, sh.py, sh.pz, sh.x, sh.y, sh.z, g.x, g.y, g.z) < rs) { shell = sh; break }
            }
            if (shell != null) {
                closestOnSegment(shell.px, shell.py, shell.pz, shell.x, shell.y, shell.z, g.x, g.y, g.z)
                shell.x = seg[0]; shell.y = seg[1]; shell.z = seg[2]
                combat.detonateShell(shell)
            }
        }
        if (combat.recentExplosions.isEmpty()) return
        val secondary = ArrayList<FloatArray>()
        for (e in combat.recentExplosions) {
            for (g in goals) {
                if (g.dead || (g.kind != GoalKind.GROUND_TARGET && g.kind != GoalKind.AIR_TARGET)) continue
                if (inBlast(g, e[0], e[1], e[2], e[3])) {
                    g.dead = true
                    targets++
                    award(TargetStyle.points(g.style), TargetStyle.name(g.style), true, fx = Fx.BIG)
                    if (g.kind == GoalKind.GROUND_TARGET) {
                        val boom = when (g.style) {
                            TargetStyle.FUEL -> 120f
                            TargetStyle.FACTORY -> 150f
                            else -> 80f
                        }
                        secondary.add(floatArrayOf(g.x, g.y + 3f, g.z, boom))
                    }
                }
            }
        }
        for (s in secondary) combat.explosion(s[0], s[1], s[2], s[3])
    }

    // ------------------------------------------------------------------ FPV dron: závodní brány

    private fun startGates(f: FlightModel, takeoff: Boolean = false) {
        goals.removeAll { it.kind == GoalKind.GATE }
        val first = if (takeoff && f.phase == FlightPhase.ROLLING && world.onRunway(f.x, f.z)) {
            Goal(GoalKind.GATE, f.x, world.airportHeight + 13f, f.z - 215f, 3.5f).apply { spawnDist = 215f }
        } else spawnGate(f.x, f.z, f.travelHeading, maxAngle = 0.66f, fromY = f.y) ?: return
        goals.add(first)
        followingGate(first)?.let {
            it.preview = true
            goals.add(it)
        }
    }

    private fun followingGate(prev: Goal): Goal? {
        // První dvě změny kurzu dají čas na srovnání po vzletu i na salto před bránou.
        val turn = when (gates) {
            0 -> 0.43f
            1 -> 0.66f
            else -> 1.1f
        }
        return spawnGate(prev.x, prev.z, kotlin.math.atan2(prev.nx, -prev.nz), turn, prev.y)
    }

    /** Po průletu hráč reaguje a zatáčí postupně. Kontroluj oblouk i výlet za bránu. */
    private fun gateLeg(x: Float, y: Float, z: Float, heading: Float, px: Float, py: Float, pz: Float): Boolean {
        val dx = px - x
        val dz = pz - z
        val d = sqrt(dx * dx + dz * dz)
        if (d < 80f || abs(py - y) > d * .13f) return false
        // Před zatáčkou počítej s 0,3 s na reakci a s tím, že se dron ještě musí naklonit.
        val ux = sin(heading)
        val uz = -cos(heading)
        val lead = min(37f, d * .26f)
        val cx = x + ux * lead
        val cz = z + uz * lead
        val length = sqrt((px - cx) * (px - cx) + (pz - cz) * (pz - cz))
        val tx = (px - cx) / length
        val tz = (pz - cz) / length
        // Na rovině mezi bránami se smí kličkovat. Vyžadujeme alespoň jednu volnou stopu.
        var left = -30f
        while (left < length + lead - 6f) {
            val v = length - left
            val turn = when {
                v >= 18f -> 0f
                v <= -18f -> -v
                else -> (18f - v) * (18f - v) / 72f
            }
            val qx = cx + tx * v + (tx - ux) * turn
            val qz = cz + tz * v + (tz - uz) * turn
            val climb = ((v + lead - 17f) / 86f).coerceIn(0f, 1f)
            val qy = World.lerp(y, py, climb * (2f - climb))
            val reserve = if (left > 12f && v > 0f) 5.2f else 3.6f
            if (world.surfaceHeight(qx, qz) + 2.6f >= qy || blocked(qx, qy, qz, reserve)) return false
            left += 5f
        }
        return true
    }

    /**
     * Neonová brána nízko nad zemí: ve městě v ulici mezi domy, jinde co nejblíž
     * stromům a domům (aby se kličkovalo), ale vždy průletná.
     */
    fun spawnGate(fromX: Float, fromZ: Float, heading: Float, maxAngle: Float = 1.1f,
                  fromY: Float = Float.NaN): Goal? {
        val half = 3.5f
        val warmup = fromY.isFinite() && gates < 2
        var best: Goal? = null
        var detour: Goal? = null
        var bestScore = Float.MAX_VALUE
        var detourScore = Float.MAX_VALUE
        val leadX = sin(heading) * 37f
        val leadZ = -cos(heading) * 37f
        for (k in 0 until 32) {
            // Posledních osm pokusů nad korunami až v případě, že v lese nic nenajdeme.
            if (k >= 24 && (best != null || !fromY.isFinite())) break
            val ang = heading + (rnd.nextFloat() * 2f - 1f) * maxAngle
            val d = if (warmup) 155f + rnd.nextFloat() * 65f else 140f + rnd.nextFloat() * 130f
            var px = fromX + sin(ang) * d
            var pz = fromZ - cos(ang) * d
            var nx = px - fromX
            var nz = pz - fromZ
            if (world.hasCity && world.distToCity(px, pz) < World.CITY_ROAD_RADIUS - 60f) {
                if (abs(nx) > abs(nz)) {
                    pz = World.CITY_Z + floor((pz - World.CITY_Z) / World.BLOCK) * World.BLOCK + World.ROAD / 2f
                    nz = 0f
                } else {
                    px = World.CITY_X + floor((px - World.CITY_X) / World.BLOCK) * World.BLOCK + World.ROAD / 2f
                    nx = 0f
                }
            } else if (fromY.isFinite()) {
                // Natočit rám podle konce oblouku, kterým dron k bráně přilétá.
                nx -= leadX
                nz -= leadZ
            }
            val nl = sqrt(nx * nx + nz * nz)
            if (nl < 1e-3f) continue
            nx /= nl; nz /= nl
            val gh = world.surfaceHeight(px, pz)
            val extra = if (world.map == MapType.MOUNTAINS || world.map == MapType.CANYONS) 18f else 9f
            val height = gh + half + 1.5f + rnd.nextFloat() * extra
            val py = when {
                k >= 24 -> gh + 21f
                warmup -> height.coerceIn(fromY - 4f, fromY + 4f)
                else -> height
            }
            if (py < gh + half + 1f || py > gh + 26f) continue
            if (!gateClear(px, py, pz, half, nx, nz)) continue
            // čím víc překážek kolem, tím zábavnější průlet
            var near = 0
            for (s in 0 until 6) {
                val a = (2 * PI * s / 6).toFloat()
                if (world.hitObstacleCached(px + cos(a) * 14f, py, pz + sin(a) * 14f, 6f, null) != null) near++
            }
            val climb = if (fromY.isFinite()) max(0f, abs(py - fromY) - 6f) else 0f
            // Neveď trasu z údolí za prudký zlom jen proto, že u něj roste více stromů.
            val score = -near + rnd.nextFloat() + climb * (if (world.map == MapType.MOUNTAINS) .55f else .20f)
            if (score < bestScore) {
                if (fromY.isFinite() && !gateLeg(fromX, fromY, fromZ, heading, px, py, pz)) {
                    // Hluboko v zástavbě může být nutné obletět blok domů.
                    val cost = abs(py - fromY) + abs(ang - heading) * 7f + near * 1.5f
                    if (cost < detourScore) {
                        detourScore = cost
                        detour = Goal(GoalKind.GATE, px, py, pz, half).also {
                            it.nx = nx; it.nz = nz; it.spawnDist = d
                        }
                    }
                    continue
                }
                bestScore = score
                best = Goal(GoalKind.GATE, px, py, pz, half).also { it.nx = nx; it.nz = nz; it.spawnDist = d }
            }
        }
        if (best == null && detour != null) return detour
        if (best == null) {
            val px = fromX + sin(heading) * 180f
            val pz = fromZ - cos(heading) * 180f
            best = Goal(GoalKind.GATE, px, world.surfaceHeight(px, pz) + 30f, pz, half).also {
                it.nx = sin(heading); it.nz = -cos(heading); it.spawnDist = 180f
            }
        }
        return best
    }

    /** Rám brány nesmí zasahovat do terénu, domů ani stromů. */
    fun gateClear(px: Float, py: Float, pz: Float, half: Float, nx: Float, nz: Float): Boolean {
        if (blocked(px, py, pz, half * 1.2f)) return false
        val sx = -nz
        val sz = nx
        for (i in -1..1) for (j in -1..1) {
            val qx = px + sx * half * i
            val qz = pz + sz * half * i
            val qy = py + half * j
            if (qy < world.groundHeight(qx, qz) + 0.8f) return false
            if (blocked(qx, qy, qz, 0.8f)) return false
        }
        return true
    }

    private fun updateGates(dt: Float, f: FlightModel) {
        if (!started || f.phase != FlightPhase.AIRBORNE && goals.none { it.kind == GoalKind.GATE }) return
        if (f.phase == FlightPhase.AIRBORNE) lapTime += dt
        val current = goals.firstOrNull { it.kind == GoalKind.GATE && !it.preview }
        if (current == null) {
            if (f.phase == FlightPhase.AIRBORNE) startGates(f)
            return
        }
        when (val pass = passResult(current, f)) {
            Pass.THROUGH, Pass.CENTER -> {
                goals.remove(current)
                gates++
                lapGates++
                if (f.flipTime > 0f || f.flips > seenFlips) gateFlip = true
                award(120, if (pass == Pass.CENTER) "Brána · střed!" else "Brána", true)
                if (lapGates >= 10) {
                    val t = lapTime
                    val bonus = 500 + (max(0f, 70f - t) * 20f).toInt()
                    award(bonus, String.format(Locale.ROOT, "Úsek %d:%02d", t.toInt() / 60, t.toInt() % 60), false, fx = Fx.BIG)
                    laps++
                    if (bestLap == 0f || t < bestLap) bestLap = t
                    if (lapRecord == 0f || t < lapRecord) {
                        if (lapRecord > 0f) popups.add(Popup("Nový rekord úseku!", 0, Fx.COMBO))
                        lapRecord = t
                    }
                    lapGates = 0
                    lapTime = 0f
                }
                val next = goals.firstOrNull { it.kind == GoalKind.GATE && it.preview }
                if (next != null) {
                    next.preview = false
                    next.prevSide = Float.NaN
                    followingGate(next)?.let {
                        it.preview = true
                        goals.add(it)
                    }
                } else {
                    startGates(f)
                }
            }
            Pass.MISSED -> {
                breakCombo("Mimo bránu")
                startGates(f)
            }
            Pass.PENDING -> Unit
        }
    }

    private fun updateFlips(f: FlightModel) {
        if (f.flips < seenFlips) seenFlips = f.flips
        if (f.flips <= seenFlips) return
        seenFlips = f.flips
        flipsScored++
        val k = repeatFactor(flipStreak)
        when {
            gateFlip -> award((450 * k).toInt(), "Salto bránou!", false, fx = Fx.BIG)
            f.altitudeAgl < 6f || world.hitObstacle(f.x, f.y, f.z, 8f) != null ->
                award((300 * k).toInt(), "Těsné salto", false)
            else -> award((150 * k).toInt(), "Salto", false, extend = false)
        }
        gateFlip = false
    }

    // ------------------------------------------------------------------ vzducholoď: ozubená kola a piráti

    /** Pirátská vzducholoď kroužící nad krajinou před hráčem. */
    private fun spawnPirate(f: FlightModel): Goal? {
        var best: Goal? = null
        for (k in 0 until 12) {
            val ang = f.travelHeading + (rnd.nextFloat() - 0.5f) * 2.4f
            val d = 900f + rnd.nextFloat() * 1600f
            val cx = f.x + sin(ang) * d
            val cz = f.z - cos(ang) * d
            val orbit = 160f + rnd.nextFloat() * 160f
            // nejvyšší terén na kružnici, ať pirát nenarazí do kopce
            var top = 0f
            for (s in 0 until 8) {
                val a = (2 * PI * s / 8).toFloat()
                top = max(top, world.surfaceHeight(cx + cos(a) * orbit, cz + sin(a) * orbit))
            }
            val y = min(top + 110f + rnd.nextFloat() * 200f, type.ceiling - 100f)
            if (y < top + 80f) continue
            val a0 = rnd.nextFloat() * 2f * PI.toFloat()
            val g = Goal(GoalKind.AIR_TARGET, cx + cos(a0) * orbit, y, cz + sin(a0) * orbit, TargetStyle.radius(TargetStyle.PIRATE), TargetStyle.PIRATE).also {
                it.cx = cx; it.cz = cz; it.orbit = orbit; it.angle = a0
            }
            // v kaňonech vybrat piráta, ke kterému se nemusí stoupat přes stěnu
            if (best == null || g.y < best.y) best = g
            if (world.map != MapType.CANYONS) break
        }
        return best
    }

    private val steer = floatArrayOf(-0.35f, 0.35f, -0.7f, 0.7f, -1.05f, 1.05f, -1.4f, 1.4f)

    /** O kolik by se muselo stoupat na nejbližších 230 m daným směrem. */
    private fun climbAhead(x: Float, z: Float, h: Float, y: Float): Float =
        max(world.surfaceHeight(x + sin(h) * 115f, z - cos(h) * 115f), world.surfaceHeight(x + sin(h) * 230f, z - cos(h) * 230f)) + 45f - y

    /** Řetěz zlatých ozubených kol po plynulé křivce údolími a mezi domy. */
    fun spawnGearChain(f: FlightModel) {
        goals.removeAll { it.kind == GoalKind.GEAR }
        val takeoff = !f.hasTakenOff && f.phase == FlightPhase.ROLLING
        var h = f.travelHeading + (rnd.nextFloat() - 0.5f) * (if (takeoff) 0f else 0.6f)
        // První kolo přímo nad dráhou. Na další řetěz má loď už cestovní rychlost.
        val lead = if (takeoff) 16f else 150f
        var x = f.x + sin(h) * lead
        var z = f.z - cos(h) * lead
        var y = max(f.y, world.surfaceHeight(x, z) + 60f)
        var turn = (rnd.nextFloat() - 0.5f) * 0.5f
        val count = 10
        for (i in 0 until count) {
            turn = (turn + (rnd.nextFloat() - 0.5f) * 0.35f).coerceIn(-0.45f, 0.45f)
            // Nechat po druhém kole čas i výhled na piráta nad letištěm.
            // Třetí kolo navede do pozvolné zatáčky mimo osu děla.
            val crossing = takeoff && i == 2
            if (takeoff && i < 2) turn = 0f
            if (crossing) turn = if (turn < 0f) -0.41f else 0.41f
            h += turn * 0.5f
            // před strmou stěnou řetěz uhne podél ní, vzducholoď by ji nestihla přelétnout
            var climb = climbAhead(x, z, h, y)
            if (climb > 40f) {
                val straight = h
                for (side in steer) {
                    val c = climbAhead(x, z, straight + side, y)
                    if (c < climb - 8f) { climb = c; h = straight + side }
                }
                turn = 0f
            }
            val spacing = if (crossing) 225f else 115f
            x += sin(h) * spacing
            z -= cos(h) * spacing
            val gh = world.surfaceHeight(x, z)
            val want = gh + 45f + rnd.nextFloat() * 70f
            y = when {
                takeoff && i == 0 -> f.y + 36f
                takeoff && i == 1 -> f.y + 51f
                else -> y + ((want - y) * 0.5f).coerceIn(-29f, 27f)
            }
            y = max(y, gh + 30f)
            // kolo nesmí viset v mrakodrapu – zvedat, dokud není volno
            var lift = 0
            while (lift++ < 16 && world.hitObstacleCached(x, y, z, 16f, null) != null) y += 25f
            y = min(y, type.ceiling - 60f)
            goals.add(Goal(GoalKind.GEAR, x, y, z, 14f).also { it.order = i })
        }
        chainTotal = count
        chainGot = 0
        nextGear = goals.first { it.kind == GoalKind.GEAR }
    }

    private fun updateGears(f: FlightModel) {
        if (!started) return
        val hx = sin(f.travelHeading)
        val hz = -cos(f.travelHeading)
        var nearestD2 = Float.MAX_VALUE
        var nearest: Goal? = null
        var forward: Goal? = null
        // Minutá kola zůstanou k dispozici při otočce. Šipka, text i značka
        // v obraze vždy používají totéž kolo, bez kopie seznamu v každém snímku.
        for (i in goals.lastIndex downTo 0) {
            val g = goals[i]
            if (g.kind != GoalKind.GEAR) continue
            val dx = g.x - f.x
            val dz = g.z - f.z
            val dy = g.y - f.y
            val d2 = dx * dx + dz * dz
            // Sbírá se balonem i gondolou.
            if (d2 + min(dy * dy, (dy + 10f) * (dy + 10f)) < 20f * 20f) {
                goals.removeAt(i)
                chainGot++
                val steam = f.steam
                f.addSteam(0.12f)
                award(60, if (steam < .98f) "Kolo · pára doplněna" else "Ozubené kolo", false)
                continue
            }
            if (d2 < nearestD2) { nearestD2 = d2; nearest = g }
            if (dx * hx + dz * hz >= -12f && (forward == null || g.order < forward.order)) forward = g
        }
        nextGear = forward ?: nearest
        if (nearest == null) {
            if (chainTotal > 0 && chainGot >= chainTotal) award(600, "Řetěz kompletní", true, fx = Fx.BIG)
            spawnGearChain(f)
        } else if (nearestD2 > 1800f * 1800f ||
            (forward == null && nearestD2 > 630f * 630f && abs(f.bank) < 0.035f)
        ) {
            popups.add(Popup("Nový řetěz před tebou", 0))
            spawnGearChain(f)
        }
    }

    // ------------------------------------------------------------------ záchrana (vrtulník)

    private fun landedAt(g: Goal, f: FlightModel): Boolean {
        if (f.phase != FlightPhase.ROLLING) return false
        val dx = f.x - g.x
        val dz = f.z - g.z
        return dx * dx + dz * dz < (g.radius + 4f) * (g.radius + 4f) && abs(f.y - f.gearHeight - g.y) < 4f
    }

    private fun overTarget(g: Goal, f: FlightModel): Boolean {
        val reach = g.radius + 8f
        return dist2(g, f) < reach * reach
    }

    /** Výška nad místem záchrany, které může být i na střeše. */
    private fun winchHeight(g: Goal, f: FlightModel) = f.y - f.gearHeight - g.y

    private fun hoveringOver(g: Goal, f: FlightModel): Boolean {
        if (f.phase != FlightPhase.AIRBORNE || f.speed >= WINCH_SPEED || !overTarget(g, f)) return false
        val h = winchHeight(g, f)
        return h > WINCH_MIN && h < WINCH_MAX
    }

    /**
     * Jak moc vrtulník u cíle sám brzdí: přímo nad ním zastaví, cestou jen zpomalí, aby k němu
     * doletěl. Vysoko nad cílem nebrzdí, takže stoupáním se od něj dá kdykoli odletět.
     */
    private fun hoverAssist(g: Goal, f: FlightModel): Float {
        val d = sqrt(dist2(g, f))
        if (freeFlight && !f.hoverInput && g === raft?.target) {
            // Otočení ve visu od člunu umožní znovu se rozletět i bez záchrany.
            val ahead = (g.x - f.x) * sin(f.heading) - (g.z - f.z) * cos(f.heading)
            if (ahead < -2f) return 0f
        }
        val near = if (d < g.radius + 4f) 1f else 0.92f * World.smoothstep(150f, 30f, d)
        return near * World.smoothstep(150f, 80f, f.y - f.gearHeight - g.y)
    }

    private fun operateWinch(dt: Float, f: FlightModel, target: Goal?, enabled: Boolean): Boolean {
        f.hoverAssist = if (target != null) hoverAssist(target, f) else 0f
        if (enabled && target != null && hoveringOver(target, f)) {
            winch = min(1f, winch + dt / WINCH_TIME)
            winchGoal = target
        } else {
            winch = max(0f, winch - dt * 2f / WINCH_TIME)
            if (winch == 0f) winchGoal = null
        }
        return winch >= 1f
    }

    private fun updateRescue(dt: Float, f: FlightModel) {
        rescueTimer += dt
        val pickup = goals.firstOrNull { it.kind == GoalKind.PICKUP }
        val drop = goals.firstOrNull { it.kind == GoalKind.DROPOFF }
        // u cíle vrtulník sám zpomalí, ať jde nad ním viset (naviják) i přistát
        val target = drop ?: pickup
        val winched = operateWinch(dt, f, target, true)
        if (pickup != null && (landedAt(pickup, f) || (winched && winchGoal === pickup))) {
            if (pickup === raft?.target) raft?.hoisted(f.totalTime)
            goals.remove(pickup)
            carrying = true
            winch = 0f
            winchGoal = null
            val rescuedWho = if (pickup === raft?.target) "Trosečník" else "Zraněný"
            popups.add(Popup("$rescuedWho na palubě! Leť do nemocnice", 0, Fx.SMALL))
            goals.add(Goal(GoalKind.DROPOFF, HOSPITAL_X, world.airportHeight, HOSPITAL_Z, 14f))
        } else if (drop != null && (landedAt(drop, f) || (winched && winchGoal === drop))) {
            winch = 0f
            winchGoal = null
            goals.remove(drop)
            carrying = false
            rescued++
            val bonus = (max(0f, 150f - rescueTimer) * 10f).toInt()
            award(1000 + bonus, "Záchrana", true, fx = Fx.BIG)
            rescueTimer = 0f
            spawnPickup(f)
        } else if (pickup == null && drop == null && started) {
            spawnPickup(f)
        } else if (pickup != null && (rescueTimer > 240f || dist2(pickup, f) > 8000f * 8000f)) {
            // k zraněnému se nedá dostat (nebo odletěl daleko) – převezme ho sanitka
            goals.remove(pickup)
            val help = if (pickup === raft?.target) "Trosečníka převzala loď" else "Zraněného odvezla sanitka"
            winch = 0f
            winchGoal = null
            popups.add(Popup("$help · nové volání", 0))
            spawnPickup(f)
        }
    }

    /** Místo, kde čeká zraněný: střecha mrakodrapu, horský svah, louka u vesnice… */
    fun spawnPickup(f: FlightModel) {
        rescueTimer = 0f
        raft = null
        if (world.map == MapType.ISLANDS && abs(f.x) < 4000f && abs(f.z) < 4000f) {
            // Mýtiny jsou přístupné od moře a vždy volné, i před načtením okolí.
            val leg = rescued % (Islands.cays.size + 1)
            if (leg == 1) {
                val boat = SeaRescue(false)
                boat.pose(f.totalTime)
                raft = boat
                goals.add(boat.target)
                return
            }
            val cay = Islands.cays[if (leg > 1) leg - 1 else leg]
            goals.add(Goal(GoalKind.PICKUP, cay.x, world.groundHeight(cay.x, cay.z), cay.z, 10f))
            return
        }
        if (world.hasCity && world.distToCity(f.x, f.z) < World.CITY_ROAD_RADIUS + 2500f) {
            val roofs = ArrayList<Box>()
            val c0x = World.chunkOf(f.x)
            val c0z = World.chunkOf(f.z)
            // načtené okolí sahá ~4 km – i od nemocnice na letišti se dosáhne na první mrakodrapy
            for (dz in -7..7) for (dx in -7..7) {
                val c = world.cachedContent(c0x + dx, c0z + dz) ?: continue
                for (b in c.buildings) {
                    if (b.destroyed) continue
                    val h = b.top - b.minY
                    val bx = (b.minX + b.maxX) / 2f
                    val bz = (b.minZ + b.maxZ) / 2f
                    val ddx = bx - f.x
                    val ddz = bz - f.z
                    val d2 = ddx * ddx + ddz * ddz
                    if (h in 35f..230f && b.maxX - b.minX > 18f && b.maxZ - b.minZ > 18f && d2 in 500f * 500f..4300f * 4300f &&
                        // na střeše s nástavbou by vrtulník dosedl na nástavbu a zraněného nevyzvedl
                        (world.roofTop(bx, bz) ?: b.top) <= b.top + 0.5f
                    ) roofs.add(b)
                }
            }
            if (roofs.isNotEmpty()) {
                val b = roofs[rnd.nextInt(roofs.size)]
                goals.add(Goal(GoalKind.PICKUP, (b.minX + b.maxX) / 2f, b.top, (b.minZ + b.maxZ) / 2f, 9f, 1))
                return
            }
        }
        var best: Goal? = null
        var bestH = -Float.MAX_VALUE
        val high = rnd.nextBoolean()
        for (k in 0 until 30) {
            val ang = rnd.nextFloat() * 2f * PI.toFloat()
            val d = 700f + rnd.nextFloat() * 1900f
            val px = f.x + sin(ang) * d
            val pz = f.z - cos(ang) * d
            val gh = world.groundHeight(px, pz)
            if (gh < World.SEA_LEVEL + 2f) continue
            val slope = abs(world.groundHeight(px + 12f, pz) - world.groundHeight(px - 12f, pz)) +
                abs(world.groundHeight(px, pz + 12f) - world.groundHeight(px, pz - 12f))
            if (slope > 4f) continue
            if (world.forestMask(px, pz) > 0.15f || blocked(px, gh + 3f, pz, 14f)) continue
            // v horách co nejvýš na svahu, v kaňonech na plošině i na dně, jinde kdekoli
            val score = when (world.map) {
                MapType.MOUNTAINS -> gh
                MapType.CANYONS -> if (high) gh else -gh
                else -> rnd.nextFloat()
            }
            if (score > bestH) {
                bestH = score
                best = Goal(GoalKind.PICKUP, px, gh, pz, 10f, 0)
            }
        }
        best?.let { goals.add(it) }
    }

    // ------------------------------------------------------------------ text pro HUD

    /** Vzdálenost s desetinnou čárkou, jak se píše česky (1,2 km). */
    private fun fmtDist(d: Float): String =
        if (d >= 1000f) String.format(Locale.ROOT, "%.1f\u00a0km", d / 1000f).replace('.', ',') else "${d.toInt()}\u00a0m"

    private fun nearest(f: FlightModel, kind: GoalKind): Goal? {
        var best: Goal? = null
        var bd = Float.MAX_VALUE
        // U bombardéru mají text i šipka ukázat další nálet, i když je přeletěný cíl blíž.
        val hx = if (type == AircraftType.BOMBER) sin(f.travelHeading) else 0f
        val hz = if (type == AircraftType.BOMBER) -cos(f.travelHeading) else 0f
        var bestAhead = false
        for (g in goals) {
            if (g.kind != kind || g.preview || g.dead) continue
            val ahead = type != AircraftType.BOMBER || (g.x - f.x) * hx + (g.z - f.z) * hz >= 0f
            if (bestAhead && !ahead) continue
            val d = dist2(g, f)
            if (ahead != bestAhead || d < bd) { bd = d; best = g; bestAhead = ahead }
        }
        return best
    }

    private fun rescueGuidance(g: Goal, f: FlightModel): String {
        val d = sqrt(dist2(g, f))
        val h = winchHeight(g, f)
        val over = overTarget(g, f)
        val hospital = g.kind == GoalKind.DROPOFF
        val offshore = g === raft?.target
        // Na stoupání ke střeše upozorni předem. Klesat naváděj až nad cílem.
        if (!over && (d >= 250f || h > WINCH_MIN)) {
            if (offshore) return "K záchrannému člunu · ${fmtDist(d)}"
            return if (hospital) "Do nemocnice na letišti · ${fmtDist(d)}" else "Zastav nad zraněným · ${fmtDist(d)}"
        }
        val place = if (hospital) "Nemocnice" else if (offshore) "Trosečník" else "Zraněný"
        val action = when {
            f.phase != FlightPhase.AIRBORNE && h > WINCH_MIN -> "Vzleť nad cíl"
            h <= WINCH_MIN -> "Vystoupej o ${fmtDist(15f - h)}"
            h >= WINCH_MAX -> "Klesni o ${fmtDist(h - 15f)}"
            f.speed >= WINCH_SPEED -> "Drž výšku, brzdím…"
            else -> "Drž výšku · Naviják ${(winch * 100f).toInt()} %"
        }
        return if (over) "$place\n$action" else "$place · ${fmtDist(d)}\n$action"
    }

    private fun describe(f: FlightModel): String {
        fun d(g: Goal) = fmtDist(sqrt(dist2(g, f)))
        return when (type) {
            AircraftType.HELICOPTER -> goals.firstOrNull { it.kind == GoalKind.PICKUP || it.kind == GoalKind.DROPOFF }
                ?.let { rescueGuidance(it, f) } ?: "Hledám zraněné…"
            AircraftType.AIRLINER -> when (stage) {
                Stage.ROUTE -> nearest(f, GoalKind.RING)?.let { "Bod trasy ${routeDone + 1}/$ROUTE_RINGS · ${d(it)}" } ?: "Vzlétni a leť po trase"
                Stage.APPROACH -> nearest(f, GoalKind.RING)?.let { "Přistávací koridor · ${d(it)}" } ?: "Koridor"
                Stage.LAND -> "Přistaň na dráze co nejměkčeji"
                Stage.BRAKING -> "Brzdíme…"
                Stage.DONE -> "Let dokončen"
            }
            AircraftType.BOMBER -> nearest(f, GoalKind.GROUND_TARGET)?.let {
                if (it.style == TargetStyle.BUOY) "Zasáhni bóji · ${d(it)}" else "Zbombarduj cíl · ${d(it)}"
            } ?: if (started) "Hledám cíle…" else "Vzlétni a najdi cíle"
            AircraftType.FIGHTER -> {
                val ring = nearest(f, GoalKind.RING)
                val t = goals.count { (it.kind == GoalKind.GROUND_TARGET || it.kind == GoalKind.AIR_TARGET) && !it.dead }
                when {
                    !started -> "Vzlétni a proleť kruhy"
                    ring != null -> "Kruh · ${d(ring)}  ·  Cíle $t"
                    else -> "Cíle $t"
                }
            }
            AircraftType.GLIDER -> {
                val air = requireNotNull(f.soaring)
                when {
                    f.brake -> "Na dráze"
                    !f.hasTakenOff || air.tow > 0f -> "Start na navijáku"
                    air.vario > .2f -> "Kruž v proudu · ${climb.toInt()}/30 m"
                    else -> "K dravcům · ${fmtDist(air.distance)}"
                }
            }
            AircraftType.SPORT -> nearest(f, GoalKind.RING)?.let { "Kruh · ${d(it)}" } ?: "Vzlétni a proleť kruhy"
            AircraftType.DRONE -> {
                val g = goals.firstOrNull { it.kind == GoalKind.GATE && !it.preview }
                val time = String.format(Locale.ROOT, "%d:%02d", lapTime.toInt() / 60, lapTime.toInt() % 60)
                val rec = if (lapRecord > 0f) String.format(Locale.ROOT, "  ·  Rekord %d:%02d", lapRecord.toInt() / 60, lapRecord.toInt() % 60) else ""
                if (g != null) "Brána ${lapGates + 1}/10 · ${d(g)}\nČas $time$rec" else "Vzlétni a proleť branami"
            }
            AircraftType.AIRSHIP -> {
                val next = nextGear ?: return "Vzlétni a sbírej kola"
                val climb = next.y + 5f - f.y
                val cue = when {
                    climb > 18f -> "↑ ${fmtDist(climb)}"
                    climb < -18f -> "↓ ${fmtDist(-climb)}"
                    else -> "Piráti ${goals.count { it.kind == GoalKind.AIR_TARGET && !it.dead }}"
                }
                "Kola $chainGot/$chainTotal · ${d(next)}  ·  $cue"
            }
        }
    }

    private val seg = FloatArray(3)

    /** Nejbližší bod úsečky A→B k bodu C (do [seg]). */
    private fun closestOnSegment(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float) {
        val dx = bx - ax
        val dy = by - ay
        val dz = bz - az
        val l2 = dx * dx + dy * dy + dz * dz
        val t = if (l2 > 1e-6f) (((cx - ax) * dx + (cy - ay) * dy + (cz - az) * dz) / l2).coerceIn(0f, 1f) else 0f
        seg[0] = ax + dx * t
        seg[1] = ay + dy * t
        seg[2] = az + dz * t
    }

    private fun segDist2(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float): Float {
        closestOnSegment(ax, ay, az, bx, by, bz, cx, cy, cz)
        val ex = seg[0] - cx
        val ey = seg[1] - cy
        val ez = seg[2] - cz
        return ex * ex + ey * ey + ez * ez
    }

    private fun firstActive(kind: GoalKind): Goal? = goals.firstOrNull { it.kind == kind && !it.preview && !it.dead }

    /** Hlavní cíl, ke kterému ukazuje šipka na obrazovce. */
    fun primaryGoal(f: FlightModel): Goal? = when (type) {
        AircraftType.HELICOPTER -> raft?.takeIf { it.waiting }?.target
            ?: goals.firstOrNull { it.kind == GoalKind.DROPOFF } ?: goals.firstOrNull { it.kind == GoalKind.PICKUP }
        AircraftType.AIRLINER -> if (stage == Stage.LAND) goals.firstOrNull { it.kind == GoalKind.RUNWAY } else firstActive(GoalKind.RING)
        AircraftType.GLIDER -> f.soaring?.takeIf {
            !freeFlight && f.phase == FlightPhase.AIRBORNE && it.tow <= 0f && it.distance > 170f
        }?.target
        AircraftType.SPORT -> firstActive(GoalKind.RING)
        AircraftType.FIGHTER -> firstActive(GoalKind.RING) ?: run {
            val g = nearest(f, GoalKind.GROUND_TARGET)
            val a = nearest(f, GoalKind.AIR_TARGET)
            if (g == null) a else if (a == null) g else if (dist2(a, f) < dist2(g, f)) a else g
        }
        AircraftType.BOMBER -> nearest(f, GoalKind.GROUND_TARGET)
        AircraftType.AIRSHIP -> nextGear ?: nearest(f, GoalKind.AIR_TARGET)
        AircraftType.DRONE -> firstActive(GoalKind.GATE)
    }

    /** Pro minimapu: [x, z, druh] pro každý aktivní cíl. */
    fun markers(): FloatArray {
        val list = goals.filter { !it.dead }
        val out = FloatArray(list.size * 3)
        for ((i, g) in list.withIndex()) {
            out[i * 3] = g.x
            out[i * 3 + 1] = g.z
            out[i * 3 + 2] = if (g.preview) -1f else g.kind.ordinal.toFloat()
        }
        return out
    }
}
