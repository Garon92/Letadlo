package app.letadlo.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Krátká historie jen pro volný let. Ukládají se vzorky polohy, nikoli celý svět. */
internal class FlightRetry {
    internal class Point {
        var time = 0f
        var air = 0f
        var distance = 0f
        var highest = 0f
        var fastest = 0f
        var x = 0f
        var y = 0f
        var z = 0f
        var heading = 0f
        var bank = 0f
        var pitch = 0f
        var speed = 0f
        var vertical = 0f
        var steam = 0f
        var flaps = false
        var deck = false
        var ditching = false
        var tank = 0f
        var brake = 0f

        fun capture(f: FlightModel) {
            time = f.totalTime
            air = f.airTime
            distance = f.distance
            highest = f.maxAltitudeAgl
            fastest = f.maxSpeed
            x = f.x
            y = f.y
            z = f.z
            heading = f.heading
            bank = f.bank
            pitch = f.pitch
            speed = f.speed
            vertical = f.verticalSpeed
            steam = f.steam
            flaps = f.landingFlaps
            deck = f.deckRun
            ditching = f.ditching
            tank = f.tank
            brake = f.airBrake
        }
    }

    private val samples = Array(50) { Point() }
    private var next = 0
    private var size = 0
    private var after = 1f
    private var selected: Point? = null

    fun reset() {
        next = 0
        size = 0
        after = 1f
        selected = null
    }

    fun record(f: FlightModel) {
        if (f.phase != FlightPhase.AIRBORNE || f.totalTime < after || (f.soaring?.tow ?: 0f) > 0f) return
        after = f.totalTime + 0.25f
        // Nespouštět nový pokus uprostřed výkrutu, salta nebo letu na zádech.
        if (f.flipTime > 0f || abs(f.bank) > 1.2f || abs(f.pitch) > 0.9f) return
        samples[next].capture(f)
        next = (next + 1) % samples.size
        if (size < samples.size) size++
    }

    /** Test až po nárazu. Vyber místo, odkud jde alespoň dvě sekundy rovně pokračovat. */
    fun prepare(f: FlightModel): Int {
        selected = null
        if (size == 0 || f.phase != FlightPhase.CRASHED) return 0
        val probe = FlightModel(f.world, f.type)
        probe.floats = f.floats
        probe.canyonAssist = f.canyonAssist
        for (target in intArrayOf(6, 7, 5, 8, 4, 9, 10, 11, 12)) {
            var best = 0.51f
            var point: Point? = null
            for (i in 0 until size) {
                val p = samples[i]
                val age = f.totalTime - p.time
                if (age !in 4f..12f) continue
                val error = abs(age - target)
                if (error < best) {
                    point = p
                    best = error
                }
            }
            if (point == null) continue
            probe.resumeAt(point)
            // I u stíhačky kontrolovat překážky po několika metrech.
            val steps = max(120, (point.speed * 0.5f).roundToInt())
            val dt = 2f / steps
            for (i in 0 until steps) {
                probe.update(dt, 0f, 0f)
                if (probe.phase != FlightPhase.AIRBORNE) break
            }
            if (probe.phase == FlightPhase.AIRBORNE) {
                selected = point
                return (f.totalTime - point.time).roundToInt()
            }
        }
        return 0
    }

    fun restore(f: FlightModel): Boolean {
        val p = selected ?: return false
        f.resumeAt(p)
        reset()
        after = p.time + 1f
        return true
    }
}
