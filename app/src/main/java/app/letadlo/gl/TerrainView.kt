package app.letadlo.gl

import app.letadlo.game.FarMesher
import kotlin.math.abs
import kotlin.math.sqrt

/** Půdorys výhledu kamery pro objednávání vzdálené krajiny. */
internal class TerrainView {
    companion object {
        // Kužel kolem úhlopříčky pokryje i nakloněnou kameru a let na zádech.
        // Při pohledu přes zenit nebo nadir je potřeba celý kruh.
        fun halfCosine(xScale: Float, yScale: Float, vertical: Float): Float {
            val cos2 = 1f / (1f + 1f / (xScale * xScale) + 1f / (yScale * yScale))
            val v2 = vertical * vertical
            return if (v2 >= cos2) 0f else sqrt((cos2 - v2) / (1f - v2))
        }
    }

    private var x = 0f
    private var z = 0f
    private var cosine = 0f
    private var lx = 0f
    private var lz = 0f
    private var rx = 0f
    private var rz = 0f
    private var left = 0f
    private var right = 0f

    /** Znovu počítat pokrytí až při otočení o 3° nebo změně zorného úhlu. */
    fun set(fx: Float, fz: Float, halfCos: Float): Boolean {
        val len2 = fx * fx + fz * fz
        if (len2 < .0001f || halfCos < .13f) {
            if (cosine == 0f) return false
            cosine = 0f
            return true
        }
        val inv = 1f / sqrt(len2)
        val nx = fx * inv
        val nz = fz * inv
        val delta = halfCos - cosine
        if (x * nx + z * nz > .99863f && delta >= -.002f && delta <= .025f) return false
        x = nx
        z = nz
        cosine = halfCos

        // Normály hran směrem dovnitř. Rozšíření o 7° kryje otáčení mezi kontrolami.
        val c = halfCos * .992546f - sqrt(1f - halfCos * halfCos) * .121869f
        val s = sqrt(1f - c * c)
        lx = x * s - z * c
        lz = z * s + x * c
        rx = x * s + z * c
        rz = z * s - x * c
        val half = FarMesher.SIZE * .5f
        left = half * (abs(lx) + abs(lz)) + 150f
        right = half * (abs(rx) + abs(rz)) + 150f
        return true
    }

    fun includes(dx: Float, dz: Float): Boolean = cosine == 0f ||
        (lx * dx + lz * dz >= -left && rx * dx + rz * dz >= -right)
}
