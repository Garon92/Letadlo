package app.letadlo.game

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class DitchSoundTest {
    private val rate = 22050

    private fun energy(fx: DitchSound, frames: Int, rng: Random? = null): Double {
        var sum = 0.0
        repeat(frames) {
            val x = fx.sample(if (rng == null) 0.0 else rng.nextDouble() - .5)
            assertTrue(abs(x) <= .44)
            sum += x * x
        }
        return sum / frames
    }

    @Test fun pauseFadesAndRewindDoesNotRestartTheTurbines() {
        val fx = DitchSound(rate)
        fx.set(false, false, 95f, 0f, true)
        assertFalse(fx.active)
        fx.set(true, false, 95f, 0f, true)
        val start = energy(fx, rate / 4)
        assertTrue(start > .0003)
        fx.set(true, false, 95f, .25f, false)
        assertTrue(fx.active)
        energy(fx, rate / 3)
        assertFalse(fx.active)
        fx.set(true, false, 95f, .25f, true)
        assertTrue(energy(fx, rate / 4) > .0001)
        fx.set(true, false, 90f, 3f, true)
        assertTrue(energy(fx, rate / 4) < start * .1)
        fx.set(true, false, 90f, 8f, true)
        fx.set(true, false, 90f, 0f, true)
        assertEquals(0.0, energy(fx, rate / 4), 0.0)
    }

    @Test fun aNewAttemptAfterRescueSpoolsDownAgain() {
        val fx = DitchSound(rate)
        fx.set(true, true, 0f, 39f, true)
        assertFalse(fx.active)
        fx.set(true, false, 116f, 0f, false)
        fx.set(true, false, 116f, .05f, true)
        assertTrue(energy(fx, rate / 4) > .0003)
    }

    @Test fun onlyAnActualContactAddsTheBriefHullImpact() {
        val fx = DitchSound(rate)
        fx.set(true, false, 78f, 12f, true)
        energy(fx, 1024)
        fx.set(true, true, 77f, 12.1f, true)
        assertTrue(energy(fx, rate / 10) > .0005)
        repeat(60) {
            fx.set(true, true, 72f, 12.2f + it * .023f, true)
            energy(fx, 512)
        }
        assertEquals(0.0, energy(fx, 1024), 0.0)
        val resumed = DitchSound(rate)
        resumed.set(true, true, 66f, 14f, true)
        assertEquals(0.0, energy(resumed, rate / 4), 0.0)
    }

    @Test fun sprayBuildsAboveTheWindAndSubsidesAsTheHullStops() {
        for (hz in intArrayOf(8000, rate, 48000)) {
            val fx = DitchSound(hz)
            val rng = Random(31L)
            fx.set(true, false, 76f, 16f, true)
            val wind = energy(fx, hz, rng)
            assertTrue(wind > .00001)
            fx.set(true, true, 76f, 17f, true)
            energy(fx, hz, rng)
            val full = energy(fx, hz, rng)
            assertTrue(full > wind * 4)
            fx.set(true, true, 0f, 19f, true)
            val tail = energy(fx, hz, rng)
            assertTrue(tail > 0.0 && tail < full * .4)
            energy(fx, hz * 2, rng)
            fx.set(true, true, 0f, 22f, true)
            energy(fx, hz / 3, rng)
            assertFalse(fx.active)
            assertEquals(0.0, fx.sample(.5), 0.0)
        }
    }
}
