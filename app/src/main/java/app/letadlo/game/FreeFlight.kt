package app.letadlo.game

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val AircraftType.lowOnRiver: Boolean
    get() = this == AircraftType.SPORT || drone || helicopter || this == AircraftType.BOMBER

internal fun freeStartName(map: MapType, aircraft: AircraftType, alternate: Boolean): String {
    if (aircraft == AircraftType.GLIDER) return when {
        alternate -> "Na přistání"
        map == MapType.CANYONS -> "Pod obloukem"
        else -> "Za dravci"
    }
    return mapStartName(map, aircraft, alternate)
}

private fun mapStartName(map: MapType, aircraft: AircraftType, alternate: Boolean): String = when (map) {
    MapType.ISLANDS -> when {
        alternate && aircraft.helicopter -> "Noční záchrana"
        alternate && aircraft == AircraftType.FIGHTER -> "Na palubu"
        alternate && aircraft == AircraftType.SPORT -> "Hašení z moře"
        alternate -> "Nad lagunou"
        aircraft == AircraftType.SPORT -> "Na plovácích"
        else -> "U majáku"
    }
    MapType.CANYONS -> when {
        !alternate -> "Skalní oblouky"
        aircraft == AircraftType.SPORT -> "Let ve dvojici"
        aircraft == AircraftType.FIGHTER -> "V letce"
        aircraft == AircraftType.AIRLINER -> "Na přistání"
        else -> "Nad kaňonem"
    }
    MapType.CITY -> when {
        !alternate && aircraft.helicopter -> "Na střechách"
        !alternate -> "Mezi věžemi"
        aircraft == AircraftType.AIRLINER -> "Nouzově na řeku"
        aircraft.lowOnRiver -> "Pod mosty"
        else -> "Nad řekou"
    }
    MapType.COUNTRYSIDE -> when {
        !alternate -> "Nad jezerem"
        aircraft == AircraftType.FIGHTER -> "Nácvik přistání"
        BalloonFestival.featured(aircraft) -> "Mezi balóny"
        aircraft.drone -> "Mezi lopatkami"
        else -> "Mezi větrníky"
    }
    MapType.MOUNTAINS -> when {
        alternate && aircraft.drone -> "Noční lanovka"
        alternate -> "Polární záře"
        aircraft == AircraftType.SPORT -> "Pod viaduktem"
        aircraft.drone -> "Za expresem"
        aircraft.helicopter -> "Pod lanovkou"
        else -> "Údolí"
    }
}

/** Nástupy přímo do zajímavé části mapy. Rychlejší stroje dostanou delší nálet. */
internal fun FlightModel.startFreeFlight(alternate: Boolean = false) {
    floats = type == AircraftType.SPORT && world.map == MapType.ISLANDS
    if (soaring != null) {
        fun thermal(u: Int, v: Int, alt: Float) =
            placeInAir(u * Soaring.STEP, alt, v * Soaring.STEP + 235f, 0f, type.cruise)
        if (alternate) {
            placeInAir(0f, world.airportHeight + gearHeight + 31f, World.RUNWAY_HALF_LENGTH + 720f, 0f, type.cruise)
        } else when (world.map) {
            MapType.ISLANDS -> thermal(-2, -3, 340f)
            MapType.COUNTRYSIDE -> thermal(-1, 4, 385f)
            MapType.CITY -> thermal(1, -3, 420f)
            MapType.MOUNTAINS -> thermal(0, -4, 610f)
            MapType.CANYONS -> {
                val arch = Canyon.riverArch(-5)
                val lead = type.cruise * 5f
                placeInAir(arch.x - arch.uz * lead, 72f, arch.z + arch.ux * lead,
                    atan2(arch.uz, arch.ux), type.cruise)
            }
        }
        return
    }
    val speed = if (type == AircraftType.FIGHTER && world.map == MapType.CANYONS) 120f else min(type.cruise, 165f)
    val slow = type.vertical
    if (alternate) {
        when (world.map) {
            MapType.ISLANDS -> if (type.helicopter) SeaRescue.start(this)
            else if (type == AircraftType.FIGHTER) {
                placeInAir(Carrier.X, Carrier.DECK + gearHeight + 72.55f, Carrier.Z + 1585f, 0f, 80f)
                deckRun = true
            } else if (floats) {
                val cay = Islands.cays.last()
                placeInAir(cay.x, 12f, cay.z + 1620f, 0f, 65f)
            } else placeInAir(Islands.LANE_X, 392f, -3000f, 0f, speed)
            MapType.CITY -> {
                // Přímá část řeky se dvěma mosty. Nejtěžší a nejrychlejší stroje
                // mají výhled nad věžemi a mohou se k řece snést vlastní rychlostí.
                if (type == AircraftType.AIRLINER) RiverGlide.start(this)
                else if (type.lowOnRiver) {
                    val lead = min(480f, speed * 5.5f)
                    val z = RiverBridge.all.first().z + lead
                    placeInAir(2378f + 0.024f * (z + 4239f), if (type.drone) 7f else 13.5f, z, -0.024f, speed)
                } else {
                    placeInAir(2370f, if (type.airship) 116f else 365f, -3600f, 0f, speed)
                }
            }
            MapType.COUNTRYSIDE -> {
                if (type == AircraftType.FIGHTER) {
                    // Po krátkém letu rovně se stíhačka dostane na sestupovou osu 3°.
                    placeInAir(0f, world.airportHeight + gearHeight + 105f, World.RUNWAY_HALF_LENGTH + 1920f, 0f, 155f)
                    return
                }
                if (BalloonFestival.featured(type)) {
                    placeInAir(BalloonFestival.X, 105f, if (type.airship) 6740f else 6870f, 0f, speed)
                    return
                }
                if (type.drone) {
                    // U prvního větrníku se po 6,9 s otevře mezera 21 m od náboje.
                    // Za ním je možné zahnout k dalším dvěma ve stejné výšce.
                    placeInAir(7709.485f, 98.475f, -5734.276f, -atan2(World.TURBINE_DIR_X, World.TURBINE_DIR_Z), speed)
                    return
                }
                val z = -5890f + min(700f, speed * 5f)
                placeInAir(6435f, 105f, z, 0f, speed)
            }
            MapType.MOUNTAINS -> if (type.drone) {
                placeInAir(Cableway.EAST - 7.9f, Cableway.height(Cableway.EAST) - 5.4f,
                    Cableway.Z + speed * 6f, 0f, speed)
            } else placeInAir(0f, 930f, -3120f, 0f, speed)
            MapType.CANYONS -> if (type == AircraftType.AIRLINER) {
                startFinalApproach()
            } else placeInAir(Canyon.axis(-5700f) - 730f, Canyon.CLEAR + 20f, -5700f, 0.56f, speed)
        }
        return
    }
    when (world.map) {
        MapType.ISLANDS -> {
            val height = when (type) {
                AircraftType.DRONE -> 7f
                AircraftType.SPORT -> 12f
                AircraftType.HELICOPTER -> 19f
                AircraftType.AIRLINER, AircraftType.AIRSHIP -> 69f
                else -> 38f
            }
            val entry = if (floats) 65f else speed
            val lead = (entry * 6f).coerceIn(240f, 800f)
            placeInAir(Islands.LANE_X, height, Islands.LIGHT_Z + lead, 0f, entry)
        }
        MapType.CANYONS -> {
            // Přímá část toku u druhého velkého oblouku. Trať vede středem otvoru.
            val arch = Canyon.riverArch(-5)
            val course = atan2(arch.uz, arch.ux)
            val lead = when {
                type != AircraftType.FIGHTER -> speed * 7.5f
                canyonAssist -> 1500f
                else -> 2110f
            }
            placeInAir(arch.x - sin(course) * lead, arch.rise * 0.53f,
                arch.z + cos(course) * lead, course, speed)
        }
        MapType.CITY -> {
            if (type.helicopter) return RoofLanding.start(this)
            // Osa široké třídy. Rozměrné stroje mají výhled nad střechami.
            val height = when (type) {
                AircraftType.DRONE -> 44f
                AircraftType.HELICOPTER, AircraftType.SPORT -> 98f
                AircraftType.FIGHTER -> 165f
                else -> 270f
            }
            placeInAir(World.CITY_X + World.ROAD / 2f, World.CITY_HEIGHT + height,
                World.CITY_Z + speed * 8f + 360f, 0f, speed)
        }
        MapType.COUNTRYSIDE -> {
            if (type == AircraftType.SPORT || type.drone) {
                // Podél jezera. I při neutrálu zbývá přes 15 sekund na vytažení.
                val height = if (type.drone) 2.45f else 3.8f
                placeInAir(-2200f, height + type.gearHeight, 6970f, 0f, speed)
            } else {
                // Rychlejší stroje potřebují víc výšky na přelet protějšího břehu.
                val height = if (slow) 65f else speed * 0.85f + 30f
                placeInAir(-1500f, height, 6150f, 0f, speed)
            }
        }
        MapType.MOUNTAINS -> {
            if (type.helicopter) return Cableway.start(this)
            if (type.drone) {
                placeInAir(AlpineRail.trainX(0f) - 117f, AlpineRail.TRACK + 7.2f,
                    AlpineRail.Z + 3.2f, (PI / 2).toFloat(), speed)
            } else if (type == AircraftType.SPORT) {
                placeInAir(0f, 323f, AlpineRail.Z + speed * AlpineRail.MEET_TIME, 0f, speed)
            } else {
                placeInAir(0f, if (slow) 317f else 300f + speed * 0.85f, -2580f, 0f, speed)
            }
        }
    }
}
