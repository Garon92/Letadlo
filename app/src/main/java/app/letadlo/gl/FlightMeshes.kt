package app.letadlo.gl

import android.opengl.Matrix
import app.letadlo.game.AircraftMeshes
import app.letadlo.game.AircraftType

/** Jediná sada bufferů na typ stroje, společná pro hráče, provoz a stojánku. */
internal class FlightMeshes(type: AircraftType) {
    private val body = GpuMesh(AircraftMeshes.body(type))
    private val gear = AircraftMeshes.gear(type)?.let(::GpuMesh)
    val retractable: Boolean get() = gear != null
    private val rotors = AircraftMeshes.rotors(type).map { Pair(it, GpuMesh(it.mesh)) }
    private val part = FloatArray(16)

    fun draw(p: GlProgram, model: FloatArray, turns: Float, extension: Float) {
        p.setMatrix("uModel", model)
        body.draw()
        if (gear != null && extension > 0.01f) {
            Matrix.scaleM(part, 0, model, 0, 1f, extension, 1f)
            p.setMatrix("uModel", part)
            gear.draw()
        }
        for ((spec, mesh) in rotors) {
            Matrix.translateM(part, 0, model, 0, spec.x, spec.y, spec.z)
            when (spec.axis) {
                'y' -> Matrix.rotateM(part, 0, -90f, 1f, 0f, 0f)
                'x' -> Matrix.rotateM(part, 0, 90f, 0f, 1f, 0f)
            }
            Matrix.rotateM(part, 0, (turns * 360f * spec.speed) % 360f, 0f, 0f, 1f)
            p.setMatrix("uModel", part)
            mesh.draw()
        }
    }
}
