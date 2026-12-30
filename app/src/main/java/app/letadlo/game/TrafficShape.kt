package app.letadlo.game

/** Obrys pro stroj vzdálený stovky metrů. Podvozek tryskáčů je na konci stejného bufferu. */
internal class TrafficShape(
    val mesh: MeshData,
    val flyingCount: Int = mesh.indexCount,
    val rotor: MeshData? = null,
) {
    companion object {
        fun build(type: AircraftType): TrafficShape? = when (type) {
            AircraftType.FIGHTER, AircraftType.AIRLINER -> jet(type)
            AircraftType.BOMBER -> TrafficShape(TrafficBomber.parked())
            AircraftType.SPORT -> TrafficShape(TrafficProps.sport(), rotor = blades(1.05f, .18f))
            AircraftType.HELICOPTER -> TrafficShape(TrafficProps.helicopter(), rotor = blades(5.6f, .36f))
            else -> null
        }

        private fun blades(radius: Float, chord: Float): MeshData {
            val m = MeshBuilder(48, 72)
            m.bladeZ(0f, -radius, radius, chord, .055f, .15f, .15f, .16f)
            if (radius > 2f) m.bladeZ(1.5707964f, -radius, radius, chord, .055f, .15f, .15f, .16f)
            return m.build()
        }

        private fun jet(type: AircraftType): TrafficShape {
            val m = MeshBuilder(1001, 469 * 3)
            val big = type == AircraftType.AIRLINER
            if (big) TrafficJets.airliner(m) else TrafficJets.fighter(m)
            val airborne = m.indexCount
            val y = -type.gearHeight
            fun leg(x: Float, z: Float, r: Float, w: Float, top: Float) {
                m.box(x - w, y, z - r, x + w, y + 1.8f * r, z + r, .075f, .08f, .10f)
                m.box(x - .11f, y + r, z - .12f, x + .11f, top, z + .12f, .59f, .61f, .66f)
            }
            if (big) {
                leg(0f, -15f, .4f, .16f, -1.6f)
                for (s in -1..1 step 2) leg(s * 3f, 1f, .53f, .41f, -1.05f)
            } else {
                leg(0f, -5.2f, .30f, .11f, -.34f)
                for (s in -1..1 step 2) leg(s * 1.4f, 1.6f, .38f, .15f, -.08f)
            }
            return TrafficShape(m.build(), airborne)
        }
    }
}

/** Přepnutí podle průmětu ve svislé ohniskové vzdálenosti, včetně zoomu filmové kamery. */
internal class TrafficDetail(type: AircraftType) {
    private val size = when (type) {
        AircraftType.AIRLINER -> 40.3f
        AircraftType.FIGHTER -> 16f
        AircraftType.SPORT -> 10.8f
        AircraftType.HELICOPTER -> 15f
        AircraftType.BOMBER -> 32f
        else -> Float.POSITIVE_INFINITY
    }
    private var far = false

    /** Osm pixelů rezervy brání přeskakování detailu u stroje letícího vedle hráče. */
    fun distant(depth: Float, focal: Float): Boolean {
        far = size * focal < depth * (if (far) 52f else 44f)
        return far
    }
}
