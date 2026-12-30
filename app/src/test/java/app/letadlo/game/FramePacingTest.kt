package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Test

class FramePacingTest {
    private val pacing = FramePacing()

    private fun feed(fps: Int, seconds: Int) {
        repeat(fps * seconds) { pacing.sample(1f / fps, true) }
    }

    @Test
    fun isolatedStallsAndPauseDoNotCutQuality() {
        feed(60, 2)
        pacing.sample(0.55f, true)
        feed(60, 3)
        feed(35, 3)
        pacing.sample(30f, false)
        feed(60, 3)
        assertEquals(2, pacing.quality)
    }

    @Test
    fun respondsToSustainedLoadAndRecoversAfterLongStableStretch() {
        feed(48, 5)
        assertEquals(1, pacing.quality)
        feed(30, 6)
        assertEquals(0, pacing.quality)
        feed(60, 10)
        assertEquals(0, pacing.quality)
        feed(60, 10)
        assertEquals(1, pacing.quality)
        feed(60, 18)
        assertEquals(2, pacing.quality)
    }

    @Test
    fun slowsDownRepeatedFailedUpgrades() {
        feed(48, 5)
        feed(60, 18)
        assertEquals(2, pacing.quality)
        feed(45, 6)
        feed(60, 20)
        assertEquals(1, pacing.quality)
        feed(60, 17)
        assertEquals(2, pacing.quality)
    }

    @Test
    fun persistentOverloadReducesOneLevelAtATime() {
        for (rate in listOf(10, 15, 20, 24)) {
            val m = FramePacing()
            val dt = 1f / rate
            repeat(rate / 2) { m.sample(dt, true) }
            assertEquals(2, m.quality)
            for (i in rate / 2 until rate * 3 / 2) {
                if (m.sample(dt, true) == 1) break
            }
            assertEquals(1, m.quality)
            repeat(rate / 2) { m.sample(dt, true) }
            assertEquals(1, m.quality)
            repeat(rate) { m.sample(dt, true) }
            assertEquals(0, m.quality)
        }
    }

    @Test
    fun pauseAndSmoothFramesClearPartialOverload() {
        repeat(4) {
            feed(20, 1)
            pacing.sample(10f, false)
        }
        assertEquals(2, pacing.quality)
        repeat(15) {
            repeat(3) { pacing.sample(.15f, true) }
            feed(60, 2)
        }
        assertEquals(2, pacing.quality)
    }
}
