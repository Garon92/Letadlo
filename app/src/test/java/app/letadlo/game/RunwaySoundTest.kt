package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class RunwaySoundTest {
    @Test
    fun onlyPlaysOnGroundAndFadesToSilence() {
        val wheel = RunwaySound()
        assertFalse(wheel.prepare(90.0, false, false, Float.NaN))
        assertTrue(wheel.prepare(75.0, true, true, -2f))
        val r = Random(31)
        repeat(3 * 44) { i ->
            val speed = (75 - i).coerceAtLeast(0)
            if (wheel.prepare(speed.toDouble(), true, true, Float.NaN)) repeat(512) {
                assertTrue(abs(wheel.sample(r.nextDouble() - 0.5)) < 0.5)
            }
        }
        assertFalse(wheel.prepare(0.0, true, true, Float.NaN))
        assertFalse(wheel.prepare(80.0, false, false, Float.NaN))
    }

    @Test
    fun hardTouchMakesStrongerImpulse() {
        fun energy(speed: Float): Double {
            val r = Random(8)
            val wheel = RunwaySound()
            assertTrue(wheel.prepare(78.0, true, true, speed))
            var sum = 0.0
            repeat(3000) {
                val sample = wheel.sample(r.nextDouble() - 0.5)
                sum += sample * sample
            }
            return sum
        }
        assertTrue(energy(-4.3f) > 1.5 * energy(-1.1f))
    }
}
