package app.letadlo.gl

import android.opengl.Matrix
import app.letadlo.game.AircraftMeshes
import app.letadlo.game.AircraftType
import app.letadlo.game.AirlinerPanels
import app.letadlo.game.AirlinerPose
import app.letadlo.game.FighterBrake

/** Sada bufferů pro danou variantu stroje. Provoz a stojánka sdílejí běžnou variantu. */
internal class FlightMeshes(type: AircraftType, floats: Boolean = false) {
    private val panels = if (type == AircraftType.AIRLINER) AirlinerPanels() else null
    private val shield = if (type == AircraftType.FIGHTER) FighterBrake() else null
    private val body = GpuMesh(if (panels != null) AircraftMeshes.airliner(panels) else AircraftMeshes.body(type, floats))
    private var moving: DynamicMesh? = null
    private val gear: GpuMesh?
    /** Horní konec podvozkových noh. Do něj se podvozek zasouvá, aby kola neprošla křídlem. */
    private val gearTop: Float
    val retractable: Boolean get() = gear != null
    private val rotors = AircraftMeshes.rotors(type).map { Pair(it, GpuMesh(it.mesh)) }
    private val part = FloatArray(16)

    init {
        val wheels = AircraftMeshes.gear(type)
        gear = wheels?.let { GpuMesh(it) }
        gearTop = wheels?.top ?: 0f
    }

    fun draw(
        p: GlProgram, model: FloatArray, turns: Float, extension: Float,
        pose: AirlinerPose? = null, airBrake: Float = 0f,
    ) {
        p.setMatrix("uModel", model)
        if (panels == null || pose == null || (pose.flaps == 0f && pose.spoilers == 0f)) {
            body.draw()
        } else {
            body.draw(0, panels.fixedCount)
            val mesh = moving ?: DynamicMesh().also { it.init(); moving = it }
            if (panels.update(pose.flaps, pose.spoilers)) mesh.upload(panels.batch)
            mesh.draw()
        }
        if (airBrake > 0f && shield != null) {
            val mesh = moving ?: DynamicMesh().also { it.init(); moving = it }
            if (shield.update(airBrake)) mesh.upload(shield.batch)
            mesh.draw()
        }
        if (gear != null && extension > 0.01f) {
            Matrix.translateM(part, 0, model, 0, 0f, gearTop * (1f - extension), 0f)
            Matrix.scaleM(part, 0, 1f, extension, 1f)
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
