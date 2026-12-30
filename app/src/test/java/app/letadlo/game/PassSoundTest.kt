package app.letadlo.game

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class PassSoundTest {
    @Test fun noAmbientLoopOrDistantAndParallelPasses() {
        val s = PassSound(22050)
        assertFalse(s.active)
        s.start(AircraftType.FIGHTER, AirTraffic.NEAR_PASS, 310f, .18f)
        s.start(AircraftType.SPORT, 30f, 4f, .4f)
        s.start(AircraftType.AIRLINER, Float.NaN, 140f, .3f)
        s.start(AircraftType.HELICOPTER, 15f, 85f, Float.POSITIVE_INFINITY)
        assertFalse(s.active)
        assertEquals(0.0, s.sample(.5), 0.0)
    }

    @Test fun allTrafficTypesFadeToSilenceEvenAtExtremeRelativeSpeed() {
        for (rate in intArrayOf(8000, 22050, 48000)) {
            val s = PassSound(rate)
            for (type in AirTraffic.TYPES) {
                val random = Random(31L)
                s.start(type, 6f, 1020f, -.012f)
                assertTrue(s.active)
                assertEquals(0.0, s.sample(.5), 0.0)
                var peak = 0.0
                var last = 0.0
                var frames = 1
                while (s.active && frames < rate) {
                    last = s.sample(random.nextDouble() - .5)
                    peak = maxOf(peak, abs(last))
                    frames++
                }
                assertTrue("$type/$rate frames=$frames", frames in rate * 4 / 10..rate * 6 / 10)
                assertTrue("$type/$rate peak=$peak", peak in .04..0.33)
                assertEquals(0.0, last, 0.0)
                assertFalse(s.active)
                assertEquals(0.0, s.sample(-.5), 0.0)
            }
        }
    }

    @Test fun closerPassStandsOutAndASecondPlaneDoesNotCutItOff() {
        fun energy(miss: Float, interrupt: Boolean): Double {
            val s = PassSound(22050)
            s.start(AircraftType.AIRLINER, miss, 240f, .22f)
            val random = Random(8L)
            var sum = 0.0
            repeat(22050) { i ->
                if (interrupt && i == 4800) s.start(AircraftType.SPORT, 30f, 130f, .3f)
                val sample = s.sample(random.nextDouble() - .5)
                sum += sample * sample
            }
            return sum
        }
        val near = energy(14f, false)
        assertTrue(near > 2.0 * energy(76f, false))
        assertEquals(near, energy(14f, true), 0.0)
    }

    @Test fun approachIsBrighterThanDeparture() {
        val rate = 22050
        val s = PassSound(rate)
        val random = Random(29L)
        s.start(AircraftType.FIGHTER, 14f, 400f, .16f)
        // Poměr energie změn mezi vzorky k energii signálu oddělí výšky od hlasitosti.
        val power = DoubleArray(2)
        val change = DoubleArray(2)
        var previous = 0.0
        repeat(rate / 3) { i ->
            val sample = s.sample(random.nextDouble() - .5)
            val t = i.toDouble() / rate - .16
            if (abs(t) in .025..0.115) {
                val k = if (t < 0) 0 else 1
                power[k] += sample * sample
                change[k] += (sample - previous) * (sample - previous)
            }
            previous = sample
        }
        assertTrue(change[0] / power[0] > 1.15 * change[1] / power[1])
    }
}
