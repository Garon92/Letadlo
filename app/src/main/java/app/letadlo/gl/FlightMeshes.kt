package app.letadlo.gl

import android.opengl.Matrix
import app.letadlo.game.AircraftMeshes
import app.letadlo.game.AircraftType
import app.letadlo.game.AirlinerPanels
import app.letadlo.game.AirlinerPose
import app.letadlo.game.GliderBrakes
import app.letadlo.game.FighterBrake
import app.letadlo.game.RotorBlur
import app.letadlo.game.RotorSpec
import app.letadlo.game.TrafficShape

/** Sada bufferů pro danou variantu stroje. Provoz a stojánka sdílejí běžnou variantu. */
internal class FlightMeshes(type: AircraftType, floats: Boolean = false, animateRotors: Boolean = false) {
    private val panels = if (type == AircraftType.AIRLINER) AirlinerPanels() else null
    private val sailBrakes = if (type == AircraftType.GLIDER) GliderBrakes() else null
    private val shield = if (type == AircraftType.FIGHTER) FighterBrake() else null
    private val body = GpuMesh(if (panels != null) AircraftMeshes.airliner(panels) else AircraftMeshes.body(type, floats))
    private class Distant(shape: TrafficShape) {
        val body = GpuMesh(shape.mesh)
        val flying = shape.flyingCount
        val rotor = shape.rotor?.let { GpuMesh(it) }
    }
    private val distant = if (floats) null else TrafficShape.build(type)?.let { Distant(it) }
    private var moving: DynamicMesh? = null
    private val gear: GpuMesh?
    /** Horní konec podvozkových noh. Do něj se podvozek zasouvá, aby kola neprošla křídlem. */
    private val gearTop: Float
    val retractable: Boolean get() = gear != null
    private class Rotor(val spec: RotorSpec, val solid: GpuMesh, val blur: GpuMesh?)
    private val rotors = AircraftMeshes.rotors(type).mapIndexed { i, spec ->
        val blur = if (animateRotors) RotorBlur.mesh(type, i) else null
        Rotor(spec, GpuMesh(spec.mesh), blur?.let { GpuMesh(it) })
    }
    val canBlur = rotors.any { it.blur != null }
    private val part = FloatArray(16)

    init {
        val wheels = AircraftMeshes.gear(type)
        gear = wheels?.let { GpuMesh(it) }
        gearTop = wheels?.top ?: 0f
    }

    /** V dálce stačí jedno volání pro celý trup a případně druhé pro točící se rotor. */
    fun drawOther(p: GlProgram, model: FloatArray, turns: Float, parked: Boolean, far: Boolean) {
        if (!far || distant == null) {
            draw(p, model, turns, if (parked) 1f else 0f)
            return
        }
        p.setMatrix("uModel", model)
        distant.body.draw(0, if (parked) distant.body.indexCount else distant.flying)
        distant.rotor?.let {
            placeRotor(p, model, turns, rotors[0].spec)
            it.draw()
        }
    }

    fun draw(
        p: GlProgram, model: FloatArray, turns: Float, extension: Float,
        pose: AirlinerPose? = null, airBrake: Float = 0f, blur: Boolean = false,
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
        if (airBrake > 0f && sailBrakes != null) {
            val mesh = moving ?: DynamicMesh().also { it.init(); moving = it }
            if (sailBrakes.update(airBrake)) mesh.upload(sailBrakes.batch)
            mesh.draw()
        }
        if (gear != null && extension > 0.01f) {
            Matrix.translateM(part, 0, model, 0, 0f, gearTop * (1f - extension), 0f)
            Matrix.scaleM(part, 0, 1f, extension, 1f)
            p.setMatrix("uModel", part)
            gear.draw()
        }
        for (i in rotors.indices) {
            val r = rotors[i]
            placeRotor(p, model, turns, r.spec)
            if (blur && r.blur != null) {
                r.solid.draw(r.spec.hubStart, r.solid.indexCount - r.spec.hubStart)
            } else r.solid.draw()
        }
    }

    fun drawBlur(p: GlProgram, model: FloatArray, turns: Float, amount: Float) {
        for (i in rotors.indices) {
            val r = rotors[i]
            val mesh = r.blur ?: continue
            placeRotor(p, model, turns, r.spec)
            if (amount < 1f) {
                p.set("uTint", 1f, 1f, 1f, 1f - amount)
                r.solid.draw(0, r.spec.hubStart)
                p.set("uTint", 1f, 1f, 1f, amount)
            }
            mesh.draw()
        }
        if (amount < 1f) p.set("uTint", 1f, 1f, 1f, 1f)
    }

    private fun placeRotor(p: GlProgram, model: FloatArray, turns: Float, spec: RotorSpec) {
        Matrix.translateM(part, 0, model, 0, spec.x, spec.y, spec.z)
        when (spec.axis) {
            'y' -> Matrix.rotateM(part, 0, -90f, 1f, 0f, 0f)
            'x' -> Matrix.rotateM(part, 0, 90f, 0f, 1f, 0f)
        }
        Matrix.rotateM(part, 0, (turns * 360f * spec.speed) % 360f, 0f, 0f, 1f)
        p.setMatrix("uModel", part)
    }
}
