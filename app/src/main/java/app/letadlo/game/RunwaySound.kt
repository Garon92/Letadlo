package app.letadlo.game

/** Pneumatiky a podvozek dopravního letadla. Stejný šum a 22 050 Hz jako vítr v EngineSound. */
internal class RunwaySound {
    companion object {
        /** Mez bezpečného dosednutí je ve FlightModel −4,5 m/s. */
        fun firmness(touchdownVs: Float) = (-touchdownVs / 4.5f).coerceIn(0f, 1f)
    }

    private var roadTarget = 0.0
    private var brakeTarget = 0.0
    private var road = 0.0
    private var brake = 0.0
    private var impact = 0.0
    private var contact = 0.0
    private var joint = 0.0
    private var step = 0.0
    private var bump = 0.0
    private var tread = 0.0
    private var bass = 0.0
    private var rubber = 0.0
    private var rubberLow = 0.0
    private var bounce = 0.0
    private var compression = 0.0
    private var skid = 0.0
    private var squeal = 0.0

    /** Jednou na blok. Po zastavení nebo vzletu necháme doběhnout jen kratičký dozvuk. */
    fun prepare(speed: Double, rolling: Boolean, braking: Boolean, touchdownVs: Float): Boolean {
        val v = if (rolling) speed else 0.0
        roadTarget = ((v - 1.0) / 95.0).coerceIn(0.0, 1.0)
        brakeTarget = if (braking) ((v - 1.0) / 58.0).coerceIn(0.0, 1.0) else 0.0
        step = v / (22050.0 * 16.0)
        if (rolling && touchdownVs.isFinite()) {
            impact = (0.50 + 0.50 * firmness(touchdownVs)) * (0.8 + 0.2 * roadTarget)
            bounce = 0.34 * impact * impact
            compression = 0.0
            joint = 0.0
            bump = 0.0
        }
        return roadTarget > 0.0 || road + brake + impact + contact > 0.0001
    }

    fun sample(noise: Double): Double {
        // Podvozek tlumí ráz rychleji, než se roztočí pneumatiky. Náběh bez cvaknutí.
        contact += (impact - contact) * 0.014
        impact *= 0.99964
        road += (roadTarget - road) * 0.0008
        brake += (brakeTarget - brake) * 0.00045
        // Drobné rázy ve spárách se zpomalují s dojezdem.
        joint += step
        if (joint >= 1.0) {
            joint -= 1.0
            bump = 1.0
        }
        bump *= 0.9988
        // Tlumený ráz vzpěry. S roztočením kola rychle zaniká i písknutí běhounu.
        val resonance = 0.014 + impact * 0.008
        bounce -= resonance * compression + 0.0021 * bounce
        compression += resonance * bounce
        val slip = 0.145 + impact * 0.24
        skid += slip * (noise - squeal - 0.092 * skid)
        squeal += slip * skid
        tread += (noise - tread) * 0.06
        bass += (tread - bass) * 0.014
        val thud = contact * contact * 1.25
        val roll = road * (0.32 + 0.34 * bump) + 0.11 * brake
        // Krátké světlejší šustnutí gumy, pak tišší tření jen při skutečném brzdění.
        rubber += (noise - rubber) * (0.52 + 0.17 * contact)
        rubberLow += (rubber - rubberLow) * 0.28
        return compression + (tread - bass) * (thud + roll) + (rubber - rubberLow) * (0.18 * contact + 0.033 * brake) +
            squeal * (0.14 * contact * contact)
    }
}
