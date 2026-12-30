package app.letadlo.gl

import app.letadlo.game.BalloonFestival
import app.letadlo.game.BalloonMesh
import app.letadlo.game.DynamicBatch
import app.letadlo.game.FlightModel
import app.letadlo.game.MeshBuilder
import app.letadlo.game.SoftBatch
import app.letadlo.game.World
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/** Na dálku stačí silueta. Šablony se sdílí mezi balóny se stejným vzorem. */
internal class FestivalView {
    private val heat = FloatArray(BalloonFestival.fleet.size)
    var volume = 0f
        private set

    inline fun append(batch: DynamicBatch, f: FlightModel, camX: Float, camY: Float, camZ: Float,
               zoom: Float, visible: (Float, Float, Float, Float, Float) -> Boolean) {
        volume = 0f
        heat.fill(0f)
        if (abs(camZ - 5900f) > 3700f || abs(camX - BalloonFestival.X) > 3300f) return
        val time = f.totalTime
        for ((i, balloon) in BalloonFestival.fleet.withIndex()) {
            val x = balloon.x(time)
            val y = balloon.y(time)
            val z = balloon.z(time)
            val dx = x - f.x
            val dy = y - 15f - f.y
            val dz = z - f.z
            val d2 = dx * dx + dy * dy + dz * dz
            val fire = balloon.heat(time, d2)
            if (d2 < 150f * 150f) {
                val gain = (1f - World.smoothstep(3600f, 22500f, d2)) / (1f + .00038f * d2)
                volume = max(volume, gain * fire)
            }
            if (!visible(x, y, z, 2800f, 20f)) continue
            val u = camX - x
            val v = camY - y
            val w = camZ - z
            val close = u*u + v*v + w*w < 340f * 340f * zoom * zoom
            val model = BalloonMesh.model(balloon.style, close)
            val start = batch.vertexCount
            batch.add(model, x, y, z, balloon.phase + .14f * sin(time * .35f + i))
            // Nad jedničkou kódujeme prosvícení textilie, nejteplejší je u ústí.
            if (fire > .001f) {
                heat[i] = fire
                val pulse = fire * (.95f + .05f * sin(time * 21f + i))
                var offset = 0
                var dest = start * MeshBuilder.STRIDE + 9
                while (offset < model.vertexCount * MeshBuilder.STRIDE) {
                    val h = model.vertices[offset + 1]
                    if (h >= -14.41f) batch.vertices[dest] = 1f + pulse * (1f - .033f * (h + 14.4f))
                    offset += MeshBuilder.STRIDE
                    dest += MeshBuilder.STRIDE
                }
            }
        }
    }

    fun flames(out: SoftBatch, time: Float) {
        for (i in heat.indices) {
            val k = heat[i]
            if (k < .04f) continue
            val b = BalloonFestival.fleet[i]
            val x = b.x(time)
            val y = b.y(time)
            val z = b.z(time)
            val size = 1f + .14f * sin(time * 23f + i)
            out.streak(x, y - 16.65f, z, .24f, k, 0f,
                x, y - 16.62f + 3.1f * size, z, .85f, .8f*k, 1f, 1f, .72f, .23f, SoftBatch.SPARK)
            out.puff(x, y - 15.15f, z, size * 4.5f, SoftBatch.GLOW, 0f, 1f, .45f, .08f, .92f*k)
        }
    }
}
