package app.letadlo.game

import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Kapky v rovině čelního skla. Jedna jednotka je polovina výšky displeje. */
internal class RainGlass {
    private class Drop {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var radius = 0f
        var hold = 0f
        var age = 0f
        var life = 0f
    }

    private val rng = Random(1977)
    private val drops = Array(220) { Drop() }
    val quads = DynamicBatch(4 * drops.size)
    private var populated = false
    private var lastAspect = 0f

    private fun seed(a: Drop, aspect: Float, prefill: Boolean) {
        a.x = aspect * (rng.nextFloat() * 2f - 1f)
        a.y = rng.nextFloat() * 1.84f - .84f
        a.vx = 0f
        a.vy = 0f
        val scale = rng.nextFloat()
        a.radius = .004f + .015f * scale * scale
        a.hold = .14f + rng.nextFloat() * .88f
        a.life = 1.45f + rng.nextFloat() * 3.2f
        a.age = if (prefill) rng.nextFloat() * a.life else 0f
    }

    fun clear() {
        populated = false
        quads.clear()
    }

    fun update(dt: Float, speed: Float, bank: Float, aspect: Float): Boolean {
        if (populated && dt <= 0f && lastAspect == aspect) return false
        lastAspect = aspect
        quads.clear()
        val air = min(speed / 95f, 3f)
        val gX = sin(bank)
        val gY = -cos(bank)
        val k = 1f - exp(-dt * 9f)
        for (a in drops) {
            if (!populated || a.age >= a.life || abs(a.x) > aspect + .13f || abs(a.y) > 1.18f)
                seed(a, aspect, !populated)
            a.age += dt
            // Gravitace stáhne větší kapku, proud vzduchu ji v rychlosti žene k rámu.
            val size = a.radius * 53f
            val gravity = .045f + .42f * size * size
            val gx = gravity * gX + air * a.x * .57f
            val gy = gravity * gY + air * (.61f + .37f * a.y)
            val force = sqrt(gx * gx + gy * gy)
            val grip = a.hold * (1f - .65f * size) * (1f - .72f * a.age / a.life)
            val mobility = World.smoothstep(grip, grip + .34f, force)
            a.vx += (gx * mobility - a.vx) * k
            a.vy += (gy * mobility - a.vy) * k
            a.x += a.vx * dt
            a.y += a.vy * dt
            // Ve středu ponechat čistý výhled na brány a cíl přistání.
            val clear = World.smoothstep(.04f, .55f, a.x*a.x + 2.4f*a.y*a.y)
            val opacity = (.07f + .86f * clear) * World.smoothstep(0f, .085f, a.age) *
                World.smoothstep(0f, .42f, a.life - a.age)
            if (opacity < .035f) continue
            val speed2 = sqrt(a.vx*a.vx + a.vy*a.vy)
            val ux = if (speed2 > .008f) a.vx / speed2 else 0f
            val uy = if (speed2 > .008f) a.vy / speed2 else 1f
            val radius = a.radius / (1f + .15f * air)
            val streak = min(16f, speed2 * .078f / radius)
            val tail = 1.15f + streak
            val w = 1.15f * radius
            val x0 = a.x - ux * radius * tail
            val y0 = a.y - uy * radius * tail
            val x1 = a.x + ux * w
            val y1 = a.y + uy * w
            // z a alfa jsou místní souřadnice kapky. V RGB je směr k obloze a krytí.
            quads.addQuad(
                (x0-uy*w)/aspect, y0+ux*w, -1.15f, (x0+uy*w)/aspect, y0-ux*w, 1.15f,
                (x1+uy*w)/aspect, y1-ux*w, 1.15f, (x1-uy*w)/aspect, y1+ux*w, -1.15f,
                -ux, uy, opacity, -tail, 1.15f,
            )
        }
        populated = true
        return true
    }
}
