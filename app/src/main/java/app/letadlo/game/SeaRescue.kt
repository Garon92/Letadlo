package app.letadlo.game

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Trosečník na vlnách. Při volném letu jen krátká záchrana, v misích následuje nemocnice. */
internal class SeaRescue(val quick: Boolean) {
    companion object {
        const val Z = Islands.LIGHT_Z + 215f
        fun start(f: FlightModel) = f.placeInAir(Islands.LANE_X, 22f, Z + 425f, 0f, f.type.cruise)
    }

    private val anchorX = if (quick) Islands.LANE_X else 955f
    private val anchorZ = if (quick) Z else -870f
    val target = Goal(GoalKind.PICKUP, anchorX, .25f, anchorZ, 9f)
    var waiting = true
        private set
    var yaw = 0f
        private set
    private var savedAt = Float.POSITIVE_INFINITY

    fun pose(time: Float) {
        target.x = anchorX + 3.2f * sin(time * .29f)
        target.z = anchorZ + 1.8f * sin(time * .41f)
        target.y = .34f + .11f * sin(time * 2.4f)
        yaw = .23f * cos(time * .46f)
    }

    fun hoisted(time: Float) {
        savedAt = time
        waiting = false
    }

    fun restart(time: Float) {
        if (time < savedAt) savedAt = Float.POSITIVE_INFINITY
        waiting = !savedAt.isFinite()
        pose(time)
    }

    fun hint(f: FlightModel, progress: Float): String? {
        if (!quick || !waiting || f.phase != FlightPhase.AIRBORNE) return null
        val dx = target.x - f.x
        val dz = target.z - f.z
        val d = sqrt(dx * dx + dz * dz)
        val height = f.y - f.gearHeight - target.y
        return when {
            d > 900f -> null
            d >= target.radius + 8f -> when {
                f.hoverInput -> "Pusť H a doleť blíž ke člunu."
                else -> "Leť k červenému světlu · ${d.toInt()} m"
            }
            height <= 1.5f -> "Nad člunem trochu vystoupej."
            height >= 30f -> "Klesni na 15 m nad vodou."
            !f.hoverInput -> "Pro vytažení trosečníka podrž H."
            f.speed >= 8f -> "Drž H · brzdění"
            else -> "Drž H · naviják ${(progress * 100f).toInt()} %"
        }
    }
}
