package app.letadlo.game

/** Jeden souvislý průlet těsně nad hladinou. Výsledek se ukáže až při vytažení nebo za břehem. */
internal class WaterRun(type: AircraftType) {
    companion object {
        /** Světlá výška pod podvozkem v metrech, společná pro stopu i trik. */
        fun ceiling(type: AircraftType): Float = when (type) {
            AircraftType.DRONE -> 3f
            AircraftType.SPORT, AircraftType.GLIDER, AircraftType.HELICOPTER -> 8f
            AircraftType.AIRSHIP -> 10f
            else -> 12f
        }
    }

    // Vrtulník a vzducholoď u hladiny automaticky zpomalují.
    val minimum = when (type) {
        AircraftType.AIRSHIP, AircraftType.HELICOPTER -> 35
        AircraftType.DRONE -> 60
        AircraftType.GLIDER -> 55
        AircraftType.SPORT -> 120
        AircraftType.BOMBER -> 180
        AircraftType.AIRLINER -> 240
        AircraftType.FIGHTER -> 300
    }
    private val limit = ceiling(type) + type.gearHeight + World.SEA_LEVEL
    private var previous = 0f
    private var length = 0f
    private var duration = 0f
    private var gap = 0f
    private var skipped = 0f

    fun reset() {
        previous = 0f
        length = 0f
        duration = 0f
        gap = 0f
        skipped = 0f
    }

    fun update(dt: Float, f: FlightModel): Int {
        val low = f.phase == FlightPhase.AIRBORNE && f.y <= limit && f.world.isWater(f.x, f.z)
        return sample(dt, f.distance, low)
    }

    /** Letový model už sčítá vodorovnou dráhu po jednotlivých krocích fyziky, včetně zatáček. */
    fun sample(dt: Float, distance: Float, overWater: Boolean): Int {
        if (dt <= 0f) return 0
        if (distance < previous) reset()
        val step = distance - previous
        previous = distance
        if (overWater && step >= 3f * dt) {
            length += step
            duration += dt
            gap = 0f
            skipped = 0f
        } else if (length > 0f) {
            // Krátký výkyv neukončí průlet, ale nepřičte ani metr. Rychlý stroj nepřeskočí ostrov.
            gap += dt
            skipped += step
            if (gap >= 0.3f || skipped >= 18f) {
                val result = if (length >= minimum && duration >= 1f) length.toInt() else 0
                reset()
                previous = distance
                return result
            }
        }
        return 0
    }
}
