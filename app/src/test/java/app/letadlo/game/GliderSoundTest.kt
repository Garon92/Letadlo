package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class GliderSoundTest {
    @Test fun windFollowsSpeedAndBrakesAndStopsAtRest() {
        fun energy(speed: Float, brake: Float): Double {
            val sound = GliderSound(22050)
            assertEquals(0f, sound.sample(), 0f)
            sound.update(speed, -2f, brake)
            repeat(5120) { sound.sample() }
            var sum = 0.0
            repeat(22050) {
                val value = sound.sample()
                assertTrue(abs(value) <= .25f)
                sum += (value * value).toDouble()
            }
            sound.update(0f, 0f, 0f)
            repeat(12000) { sound.sample() }
            assertEquals(0f, sound.sample(), 0f)
            return sum
        }
        val slow = energy(25f, 0f)
        val fast = energy(70f, 0f)
        val braking = energy(70f, 1f)
        assertTrue(slow > 0.0 && fast > slow * 3.0 && braking > fast * 1.3)
    }

    @Test fun strongerLiftGivesMoreAndShorterPulses() {
        // Stejný proud vzduchu v obou kanálech. Rozdíl obsahuje jen variometr.
        fun pulses(rate: Int, lift: Float): Pair<Int, Int> {
            val quiet = GliderSound(rate)
            val climb = GliderSound(rate)
            var count = 0
            var last = -rate
            var audible = 0
            var previous = 0f
            repeat(rate * 2) { i ->
                if (i % 512 == 0) {
                    quiet.update(30f, -1.5f, 0f)
                    climb.update(30f, lift, 0f)
                }
                val signal = climb.sample() - quiet.sample()
                assertTrue(abs(signal) < .06f)
                assertTrue(abs(signal - previous) < .05f)
                previous = signal
                if (abs(signal) > .003f) {
                    if (i - last > rate / 32) count++
                    last = i
                    audible++
                }
            }
            return count to audible
        }
        for (rate in intArrayOf(8000, 22050, 48000)) {
            assertEquals(0, pulses(rate, .2f).first)
            val weak = pulses(rate, .5f)
            val strong = pulses(rate, 7.5f)
            assertEquals(3, weak.first)
            assertEquals(10, strong.first)
            assertTrue(strong.second / strong.first < weak.second / weak.first)
        }
    }

    @Test fun variometerFadesWhenLeavingThermalButWindContinues() {
        val wind = GliderSound(22050)
        val glide = GliderSound(22050)
        wind.update(36f, 0f, .5f)
        glide.update(36f, 3f, .5f)
        repeat(850) { wind.sample(); glide.sample() }
        glide.update(36f, -.2f, .5f)
        var energy = 0f
        repeat(512) {
            val delta = glide.sample() - wind.sample()
            energy += delta * delta
        }
        assertTrue(energy > .001f)
        repeat(1024) { assertEquals(wind.sample(), glide.sample(), 0f) }
        glide.update(0f, 8f, 1f)
        repeat(12000) { glide.sample() }
        assertEquals(0f, glide.sample(), 0f)
    }
}
