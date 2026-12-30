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
}
