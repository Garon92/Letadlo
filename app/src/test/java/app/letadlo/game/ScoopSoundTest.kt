package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class ScoopSoundTest {
    private val rates = intArrayOf(8000, 22050, 48000)

    @Test fun closeLatchThenFlowAndDistantSteam() {
        for (rate in rates) {
            val water = ScoopSound(rate)
            val steam = ScoopSound(rate)
            assertFalse(water.active)
            assertEquals(0f, water.sample(), 0f)
            water.drop()
            steam.putOut()
            var latch = 0f
            var flowEnergy = 0.0
            var steamEnergy = 0.0
            repeat(rate * 3 / 10) { i ->
                val a = water.sample()
                val b = steam.sample()
                if (i < rate / 100) latch = maxOf(latch, abs(a))
                if (i < rate * 60 / 1000) assertEquals(0f, b, 0f)
                if (i >= rate * 15 / 100) {
                    flowEnergy += (a * a).toDouble()
                    steamEnergy += (b * b).toDouble()
                }
            }
            assertTrue("latch $latch at $rate", latch > .06f)
            assertTrue("inaudible steam at $rate", steamEnergy > rate * .000005)
            assertTrue("flow=$flowEnergy, steam=$steamEnergy at $rate", flowEnergy > steamEnergy)
        }
    }

    @Test fun overlapStaysBoundedAndLetsLastReflectionFinish() {
        for (rate in rates) {
            val sound = ScoopSound(rate)
            sound.drop()
            var peak = 0f
            var tail = 0f
            repeat(rate * 15 / 10) { i ->
                if (i == rate / 2) sound.putOut()
                if (i == rate * 13 / 10) assertTrue(sound.active)
                val sample = abs(sound.sample())
                peak = maxOf(peak, sample)
                if (i >= rate * 13 / 10) tail = maxOf(tail, sample)
            }
            assertTrue(peak in 0.06f..0.25f)
            assertTrue("missing reflection at $rate", tail > .00001f)
            assertFalse(sound.active)
            repeat(512) { assertEquals(0f, sound.sample(), 0f) }
        }
    }

    @Test fun aSecondSortieStartsQuietlyWithoutAnOldReflection() {
        val sound = ScoopSound(22050)
        sound.drop()
        repeat(23000) { sound.sample() }
        assertFalse(sound.active)
        sound.putOut()
        repeat(1300) { assertEquals(0f, sound.sample(), 0f) }
        repeat(20000) { sound.sample() }
        assertFalse(sound.active)
        sound.drop()
        assertTrue(sound.active)
        assertTrue(abs(sound.sample()) > 0f)
    }
}
