package app.letadlo.game

import java.util.Random
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceRushTest {
    @Test
    fun silentWhenHighOrStillAndFadesOverTheShore() {
        val fx = SurfaceRush(AircraftType.SPORT)
        assertFalse(fx.prepare(0.0, 0f, 1f))
        assertFalse(fx.prepare(82.0, Float.POSITIVE_INFINITY, 1f))
        assertTrue(fx.prepare(82.0, 2f, 1f))
        repeat(4096) { fx.sample(0.25) }
        assertTrue(fx.prepare(82.0, 100f, 0f))
        repeat(22050) { fx.sample(-0.25) }
        assertFalse(fx.prepare(82.0, 100f, 0f))
    }

    @Test
    fun proximityAndSprayIncreaseSoundWithoutDrowningOutTheEngine() {
        for (type in AircraftType.entries) {
            val speed = type.cruise.toDouble()
            fun rms(height: Float, splash: Float): Double {
                val fx = SurfaceRush(type)
                val random = Random(87)
                assertTrue(fx.prepare(speed, height, splash))
                var energy = 0.0
                repeat(22050) {
                    val s = fx.sample(random.nextDouble() - 0.5)
                    assertTrue(abs(s) < 0.15)
                    energy += s * s
                }
                return sqrt(energy / 22050)
            }
            val low = rms(1f, 0f)
            val wet = rms(1f, 1f)
            assertTrue(low > rms(12f, 0f))
            assertTrue(wet > low && wet < 0.03)
        }
    }
}
