package app.letadlo.game

import kotlin.math.*

/** Plynulá svislice kamery i při průchodu kolmo nahoru a dolů. */
internal class ChaseUp {
    var x = 0f
        private set
    var y = 1f
        private set
    var z = 0f
        private set
    private var fx = 0f
    private var fy = 0f
    private var fz = 0f
    private var correction = 0f

    fun reset() {
        fx = 0f; fy = 0f; fz = 0f
        correction = 0f
    }

    fun follow(dt: Float, dx: Float, dy: Float, dz: Float, ux: Float, uy: Float, uz: Float, lean: Float = 0f) {
        val length = sqrt(dx * dx + dy * dy + dz * dz)
        if (length < 1e-5f) return
        val nx = dx / length
        val ny = dy / length
        val nz = dz / length
        val denom = 1f + fx * nx + fy * ny + fz * nz
        val init = (fx == 0f && fy == 0f && fz == 0f) || denom < .0001f
        if (init) {
            x = ux; y = uy; z = uz
            if (abs(x * nx + y * ny + z * nz) > .9999f) {
                x = if (abs(nx) < .8f) 1f else 0f
                y = 1f - x; z = 0f
            }
        } else {
            // Nejkratší rotace mezi směry pohledu přenese svislici bez přidaného výkrutu.
            val k = (x * nx + y * ny + z * nz) / denom
            x -= (fx + nx) * k
            y -= (fy + ny) * k
            z -= (fz + nz) * k
        }
        fx = nx; fy = ny; fz = nz
        // Ortonormální báze pohledu. Po dlouhém letu se tak nesčítají chyby zaokrouhlení.
        val a = ny * z - nz * y
        val b = nz * x - nx * z
        val c = nx * y - ny * x
        val norm = sqrt(a * a + b * b + c * c)
        val rx = a / norm; val ry = b / norm; val rz = c / norm
        val tx = ry * nz - rz * ny
        val ty = rz * nx - rx * nz
        val tz = rx * ny - ry * nx
        val side = ux * rx + uy * ry + uz * rz
        val top = ux * tx + uy * ty + uz * tz
        var angle = lean
        if (side * side + top * top > .0001f) angle += atan2(side, top)
        if (!init) {
            angle = FlightModel.wrapPi(angle)
            // Při povolení přemetu se může vztažná soustava otočit o půl otáčky.
            // Drž zvolený směr návratu i při drobném kmitání okolo ±π.
            if (abs(angle) > 2.85f && correction * angle < 0f) angle = -angle
            angle = (angle * (1f - exp(-dt * 6f))).coerceIn(-2.2f * dt, 2.2f * dt)
        }
        correction = angle
        val ca = cos(angle); val sa = sin(angle)
        x = tx * ca + rx * sa
        y = ty * ca + ry * sa
        z = tz * ca + rz * sa
    }
}
