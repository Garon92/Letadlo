package app.letadlo.game

import java.util.Random
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class DeckSoundTest {
    private class Mix {
        val deck = DeckSound()
        val rnd = Random(23L)
        var peak = 0.0
        var last = 0.0

        /** RMS jednoho bloku EngineSound. Nula znamená i možnost vynechat celou smyčku. */
        fun block(speed: Double, arresting: Boolean = false, launching: Boolean = false): Double {
            if (!deck.prepare(speed, arresting, launching)) return 0.0
            var energy = 0.0
            repeat(512) {
                last = deck.sample(rnd.nextDouble() - .5)
                peak = maxOf(peak, abs(last))
                energy += last * last
            }
            return sqrt(energy / 512.0)
        }
    }

    @Test fun onlyCatchAfterRollingFreelyAndOnlyOnce() {
        val mix = Mix()
        assertFalse(mix.deck.prepare(85.0, false, false))
        repeat(8) { assertFalse(mix.deck.prepare(85.0, true, false)) }
        val catch = mix.block(84.0, arresting = true)
        repeat(7) { mix.block(84.0, arresting = true) }
        val pull = mix.block(84.0, arresting = true)
        assertTrue("catch=$catch pull=$pull", catch > pull * 1.4 && pull > .005)
        repeat(78) { mix.block(83.0 - it, arresting = true) }
        repeat(20) { mix.block(0.0, arresting = true) }
        assertTrue(abs(mix.last) < .0001)
        assertFalse(mix.deck.prepare(0.0, true, false))
        assertFalse(mix.deck.prepare(0.0, false, false))
        assertTrue(mix.peak < .36)
    }

    @Test fun launchHitsOnceAndHissesUntilLeavingDeck() {
        val mix = Mix()
        assertFalse(mix.deck.prepare(0.0, true, false))
        val release = mix.block(0.0, launching = true)
        val step = 34.0 * 512.0 / 22050.0
        var middle = 0.0
        var end = 0.0
        for (i in 1..121) {
            end = mix.block(step * i, launching = true)
            if (i == 54) middle = end
        }
        assertTrue("start=$release middle=$middle", release > 1.5 * middle)
        assertTrue(middle > .01 && end > .01)
        val tail = mix.block(96.0)
        assertTrue(tail > .001 && tail < end)
        repeat(20) { mix.block(100.0) }
        assertTrue(abs(mix.last) < .0001)
        assertFalse(mix.deck.prepare(100.0, false, false))
        assertTrue(mix.peak < .36)
    }

    @Test fun pauseReleasesBothSoundsAndMidLaunchResumeSkipsBurst() {
        val mix = Mix()
        mix.block(70.0, arresting = true)
        mix.block(69.0, arresting = true)
        assertTrue(mix.block(69.0) > 0.0)
        repeat(20) { mix.block(69.0) }
        assertFalse(mix.deck.prepare(69.0, false, false))
        val burst = mix.block(2.0, launching = true)
        assertTrue(mix.block(2.0) > 0.0)
        repeat(20) { mix.block(2.0) }
        assertFalse(mix.deck.prepare(2.0, false, false))
        val resumed = mix.block(45.0, launching = true)
        assertTrue("burst=$burst resumed=$resumed", resumed > 0.0 && resumed < .7 * burst)
    }
}
