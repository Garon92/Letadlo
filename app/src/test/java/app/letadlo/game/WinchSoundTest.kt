package app.letadlo.game

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class WinchSoundTest {
    @Test fun normalHoistStopsWithoutReversingOrHanging() {
        for (rate in intArrayOf(8000, 22050, 48000)) {
            val sound = WinchSound(rate)
            val random = Random(21L)
            assertFalse(sound.active)
            assertEquals(0.0, sound.sample(.5), 0.0)
            var peak = 0.0
            var energy = 0.0
            for (step in 1..29) {
                sound.setProgress(step / 30f)
                repeat(rate / 10) {
                    val v = sound.sample(random.nextDouble() - .5)
                    peak = maxOf(peak, abs(v))
                    energy += v * v
                }
            }
            assertTrue("peak=$peak at $rate", peak in 0.05..0.20)
            assertTrue(energy > rate * .0002)
            sound.setProgress(0f)
            assertTrue(sound.active)
            repeat(rate / 4) { sound.sample(random.nextDouble() - .5) }
            assertFalse(sound.active)
            assertEquals(0.0, sound.sample(-.5), 0.0)
        }
    }

    @Test fun fallingProgressSpeedsUpAndRepeatedHudValuesKeepDirection() {
        fun crossings(reversing: Boolean, repeated: Boolean): Int {
            val sound = WinchSound()
            sound.setProgress(.5f)
            repeat(4500) { sound.sample(0.0) }
            var crossings = 0
            var previous = 0.0
            repeat(6) { step ->
                val value = .5f + (step + 1) * (if (reversing) -2f else 1f) / 30f
                sound.setProgress(value)
                repeat(2205) { i ->
                    if (repeated && i % 512 == 0) sound.setProgress(value)
                    val sample = sound.sample(0.0)
                    if (previous <= 0.0 && sample > 0.0) crossings++
                    previous = sample
                }
            }
            return crossings
        }
        val reverse = crossings(true, false)
        assertTrue(reverse > crossings(false, false) * 1.15)
        assertEquals(reverse, crossings(true, true))
    }
}
