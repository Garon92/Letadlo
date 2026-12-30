package app.letadlo.game

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Nástupy přímo do zajímavé části mapy. Rychlejší stroje dostanou delší nálet. */
internal fun FlightModel.startFreeFlight() {
    val speed = if (type == AircraftType.FIGHTER && world.map == MapType.CANYONS) 120f else min(type.cruise, 165f)
    val slow = type.vertical
    when (world.map) {
        MapType.CANYONS -> {
            // Přímá část toku u druhého velkého oblouku. Trať vede středem otvoru.
            val arch = Canyon.riverArch(-5)
            val course = atan2(arch.uz, arch.ux)
            val lead = if (type == AircraftType.FIGHTER) 2110f else speed * 7.5f
            placeInAir(arch.x - sin(course) * lead, arch.rise * 0.53f,
                arch.z + cos(course) * lead, course, speed)
        }
        MapType.CITY -> {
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
            val height = when {
                type.drone -> 263f
                slow -> 317f
                else -> 300f + speed * 0.85f
            }
            placeInAir(0f, height, -2580f, 0f, speed)
        }
    }
}
