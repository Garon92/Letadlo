package app.letadlo.game

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class BurnerSoundTest {
    @Test fun silentUntilIgnitionAndFadesAfterTheValveCloses() {
        for (rate in intArrayOf(8000, 22050, 48000)) {
            val sound = BurnerSound(rate)
            sound.setLevel(Float.NaN)
            assertFalse(sound.active)
            assertEquals(0.0, sound.sample(.5), 0.0)
            sound.setLevel(1f)
            assertTrue(sound.active)
            val rnd = Random(31L)
            var peak = 0.0
            repeat(rate) {
                peak = maxOf(peak, abs(sound.sample(rnd.nextDouble() - .5)))
            }
            assertTrue("peak=$peak at $rate", peak in 0.05..0.29)
            sound.setLevel(0f)
            assertTrue(sound.active)
            var frames = 0
            while (sound.active && frames < rate / 2) {
                sound.sample(rnd.nextDouble() - .5)
                frames++
            }
            assertTrue("tail=$frames at $rate", frames in rate / 6..rate / 3)
            assertFalse(sound.active)
            assertEquals(0.0, sound.sample(-.5), 0.0)
        }
    }

    @Test fun distanceControlsLevelAndRepeatedBlocksDoNotReignite() {
        fun energy(level: Float, repeatUpdate: Boolean): Double {
            val sound = BurnerSound()
            val rnd = Random(27L)
            sound.setLevel(level)
            var sum = 0.0
            repeat(3 * 22050) { i ->
                if (repeatUpdate && i % 512 == 0) sound.setLevel(level)
                val value = sound.sample(rnd.nextDouble() - .5)
                if (i >= 2 * 22050) sum += value * value
            }
            assertTrue(sound.active)
            return sum
        }
        val near = energy(1f, false)
        val far = energy(.25f, false)
        assertTrue(far > 0.0 && near > 8.0 * far)
        assertEquals(near, energy(1f, true), 0.0)
        assertEquals(near, energy(2f, true), 0.0)
    }
}
