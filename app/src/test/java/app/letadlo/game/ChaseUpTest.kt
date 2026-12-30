package app.letadlo.game

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class ChaseUpTest {
    @Test fun loopingWithRollNeverFlipsTheHorizon() {
        for (hz in listOf(20, 60, 120)) for (direction in listOf(1f, -1f)) {
            val dt = 1f / hz
            val boom = ChaseUp()
            val view = ChaseUp()
            for (i in 0..4 * hz) {
                val p = direction * FlightModel.rad(90f) * i * dt
                val bank = i * dt * FlightModel.rad(214f)
                val c = cos(p)
                val s = sin(p)
                boom.follow(dt, 0f, s, -c, 0f, c, s)
                val dot = view.y * c + view.z * s
                view.follow(dt, 0f, s, -c, boom.x, boom.y, boom.z, .37f * sin(bank))
                assertEquals(0f, view.y * s - view.z * c, .00001f)
                assertEquals(1f, view.x * view.x + view.y * view.y + view.z * view.z, .00001f)
                assertTrue(dot > .90f)
                assertEquals(1f, boom.y * c + boom.z * s, .00001f)
            }
        }
    }

    @Test fun releasePastVerticalReturnsSmoothlyEvenWithAmbiguousUp() {
        val camera = ChaseUp()
        val dt = 1f / 60f
        camera.follow(dt, 0f, 0f, 1f, 0f, -1f, 0f)
        for (i in 1..180) {
            val x = camera.x
            val y = camera.y
            val z = camera.z
            // Svislice se obrátí, na okamžik dokonce míří podél pohledu.
            val sign = if (i % 2 == 0) 1f else -1f
            if (i == 4) camera.follow(dt, 0f, 0f, 1f, 0f, 0f, 1f)
            else camera.follow(dt, 0f, 0f, 1f, sign * .001f, 1f, 0f)
            assertTrue(x * camera.x + y * camera.y + z * camera.z >= cos(2.21f * dt))
        }
        assertEquals(1f, camera.y, .0001f)
        camera.reset()
        camera.follow(dt, 0f, 1f, 0f, 0f, 0f, 1f)
        assertEquals(1f, camera.z, .0001f)
    }
}
