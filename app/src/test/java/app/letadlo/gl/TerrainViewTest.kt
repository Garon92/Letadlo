package app.letadlo.gl

import app.letadlo.game.FarMesher
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class TerrainViewTest {
    private val view = TerrainView()

    @Test fun rapidTurnsAndTopDownSwitchesCoverTheNewDirectionImmediately() {
        assertTrue(view.includes(0f, 6000f))
        assertTrue(view.set(0f, -1f, .6f))
        assertTrue(view.includes(0f, -6000f))
        assertFalse(view.includes(0f, 6000f))
        assertFalse(view.set(.01f, -.9999f, .6f))
        assertTrue(view.set(0f, .7f, .6f))
        assertTrue(view.includes(0f, 6000f))
        assertFalse(view.includes(0f, -6000f))
        assertTrue(view.set(0f, 0f, 0f))
        assertTrue(view.includes(0f, -6000f))
        assertFalse(view.set(0f, 0f, 0f))
    }

    @Test fun anyVisibleCornerKeepsItsEntireTileInTheLoadingQueue() {
        val half = FarMesher.SIZE * .5f
        for (heading in 0 until 360 step 7) {
            val h = Math.toRadians(heading.toDouble())
            view.set(sin(h).toFloat(), -cos(h).toFloat(), .5f)
            for (offset in -60..60 step 10) {
                val angle = h + Math.toRadians(offset.toDouble())
                val x = sin(angle).toFloat() * 10400f
                val z = -cos(angle).toFloat() * 10400f
                for (i in -1..1 step 2) for (j in -1..1 step 2) {
                    assertTrue(view.includes(x + half * i, z + half * j))
                }
            }
        }
        // Dlaždice pod kamerou i po přeletu hrany mezi dvěma kontrolami.
        view.set(0f, -1f, .65f)
        assertTrue(view.includes(half, half + 120f))
    }

    @Test fun rollIsCoveredByTheScreenDiagonalAndPitchWidensTheFootprint() {
        val level = TerrainView.halfCosine(1f, 2f, 0f)
        assertEquals(1f / sqrt(2.25f), level, .00001f)
        val pitch = TerrainView.halfCosine(1f, 2f, .4f)
        assertTrue(pitch < level)
        assertEquals(pitch, TerrainView.halfCosine(1f, 2f, -.4f), 0f)
        assertEquals(0f, TerrainView.halfCosine(1f, 2f, -.99f), 0f)
    }
}
