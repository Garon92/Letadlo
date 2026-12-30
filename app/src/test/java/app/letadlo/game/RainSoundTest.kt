package app.letadlo.game

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class RainSoundTest {
    @Test fun dryWeatherAndSnowAreSilentAndRainFadesOut() {
        val rain = RainSound(22050)
        rain.set(0f, 600f, true)
        assertFalse(rain.active)
        assertEquals(0.0, rain.sample(.5), 0.0)
        rain.set(1f, 55f, true)
        repeat(22050) { rain.sample(.1) }
        rain.set(0f, 55f, true)
        assertTrue(rain.active)
        repeat(11025) { rain.sample(.1) }
        assertFalse(rain.active)
        rain.set(Float.NaN, Float.NaN, false)
        assertEquals(0.0, rain.sample(.5), 0.0)
    }

    @Test fun individualDropsOnlyHitTheCockpitGlass() {
        for (rate in intArrayOf(8000, 22050, 48000)) {
            val rain = RainSound(rate)
            rain.set(1f, 50f, false)
            repeat(rate / 2) { assertEquals(0.0, rain.sample(0.0), 0.0) }
            rain.set(1f, 50f, true)
            var peak = 0.0
            repeat(rate) { peak = maxOf(peak, abs(rain.sample(0.0))) }
            assertTrue("peak=$peak at $rate", peak in 0.04..0.17)
            rain.set(1f, 50f, false)
            repeat(rate / 2) { rain.sample(0.0) }
            assertTrue(rain.active)
            assertEquals(0.0, rain.sample(0.0), 0.0)
        }
    }

    @Test fun intensityWindAndCameraAffectTheMixWithoutRetriggering() {
        fun energy(level: Float, speed: Float, cockpit: Boolean, repeatState: Boolean = false): Double {
            val rain = RainSound(22050)
            val noise = Random(23L)
            rain.set(level, speed, cockpit)
            var energy = 0.0
            repeat(44100) { i ->
                if (repeatState && i % 512 == 0) rain.set(level, speed, cockpit)
                val value = rain.sample(noise.nextDouble() - .5)
                assertTrue(abs(value) <= .17)
                energy += value * value
            }
            return energy
        }
        val fast = energy(1f, 610f, false)
        val cabin = energy(1f, 610f, true)
        assertTrue(fast > 2.0 * energy(1f, 0f, false))
        assertTrue(fast > 3.9 * energy(.5f, 610f, false))
        assertTrue(cabin > 2.0 * fast)
        assertEquals(cabin, energy(1f, 610f, true, true), 0.0)
    }
}
