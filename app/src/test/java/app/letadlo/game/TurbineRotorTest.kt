package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class TurbineRotorTest {
    private val t = Turbine(0f, 0f, 0f, 72f, 34f, 0f)
    private val world = World(MapType.COUNTRYSIDE)
    private val drone = AircraftType.DRONE
    private val f = FlightModel(world, drone)
    private val game = Missions(world, drone, freeFlight = true)

    @Test fun samePointCanHitABladeOrPassDependingOnThePhase() {
        val x = 15.6f
        val z = -13.3f
        fun hit(time: Float) = TurbineRotor.hit(t, x, 72f, z, time, x, 72f, z, time, drone.radius)
        assertTrue(hit(0f))
        val gap = PI.toFloat() / 3.9f
        assertFalse(hit(gap))
        assertTrue(hit(2f * gap))
        // Oba krajní okamžiky jsou volné, list přitom celou cestu přetne.
        assertFalse(hit(.1f))
        assertTrue(TurbineRotor.hit(t, x, 72f, z, -.1f, x, 72f, z, .1f, drone.radius))
    }

    @Test fun collisionMatchesTheRenderedVerticesEvenAtTheTips() {
        val blades = LifeMeshes.turbineBlades(t.rotorRadius)
        val batch = DynamicBatch()
        for (time in floatArrayOf(0f, .84f, 32.4f, 659.4f)) {
            batch.clear()
            TurbineRotor.addTo(batch, blades, t, time)
            for (i in 0 until batch.vertexCount) {
                val k = i * MeshBuilder.STRIDE
                val x = batch.vertices[k]
                val y = batch.vertices[k + 1]
                val z = batch.vertices[k + 2]
                assertTrue("vertex $i at $time", TurbineRotor.hit(t, x, y, z, time, x, y, z, time, .002f))
            }
        }
        assertTrue(TurbineRotor.hit(t, 0f, 21f, 0f, 0f, 0f, 21f, 0f, 0f, .45f))
        assertTrue(TurbineRotor.hit(t, -3f, 72f, -2.25f, 1f, -3f, 72f, -2.25f, 1f, .45f))
    }

    private fun fly(seconds: Int, fps: Int = 60) {
        repeat(seconds * fps) {
            repeat(3) { f.update(1f / (3 * fps), 0f, 0f) }
            game.update(1f / fps, f, null)
        }
    }

    @Test fun normalStartClearsAllBladesOnceInBothDirectionsAndAfterRestart() {
        for (fps in intArrayOf(60, 30, 12)) {
            f.startFreeFlight(true)
            game.reset()
            assertEquals(0, f.rotorPasses)
            if (fps == 30) {
                val d = 2f * 6.889f * f.speed
                f.placeInAir(f.x + sin(f.heading) * d, f.y, f.z - cos(f.heading) * d, f.heading + PI.toFloat(), f.speed)
            }
            fly(6, fps)
            assertEquals(0, f.rotorPasses)
            fly(4, fps)
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertEquals("fps $fps", 1, f.rotorPasses)
            assertEquals(1, game.popups.count { it.text == "Mezi lopatkami!" && it.fx == Fx.WHOOSH })
            assertEquals(0, game.nearMisses)
            assertEquals(0, game.score)
        }
    }

    @Test fun arrivingHalfAGapEarlierHitsTheActualBladeWithoutPoints() {
        f.startFreeFlight(true)
        val shift = f.speed * PI.toFloat() / 3.9f
        f.placeInAir(f.x + sin(f.heading) * shift, f.y, f.z - cos(f.heading) * shift, f.heading, f.speed)
        fly(8)
        assertEquals(CrashReason.TURBINE, f.crashReason)
        assertEquals(0, f.rotorPasses)
        assertTrue(game.popups.none { it.fx == Fx.WHOOSH })
    }
}
