package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class FlightRetryTest {
    private val retry = FlightRetry()
    private val hz = 60
    private fun lake() = FlightModel(World(MapType.COUNTRYSIDE), AircraftType.SPORT).apply { startFreeFlight() }

    private fun FlightModel.frame(pitch: Float = 0f, roll: Float = 0f, record: Boolean = true) {
        repeat(3) { update(1f / (3 * hz), roll, pitch) }
        if (record && phase != FlightPhase.CRASHED) retry.record(this)
    }

    private fun FlightModel.state() = floatArrayOf(x, y, z, heading, pitch, bank, speed, totalTime,
        airTime, distance, maxSpeed, maxAltitudeAgl)

    @Test fun lakeDiveRewindsOnceAndSecondCrashCannotReuseHistory() {
        val f = lake()
        repeat(11 * hz + hz / 2) { f.frame() }
        repeat(hz) { f.frame(-0.45f) }
        assertEquals(CrashReason.WATER, f.crashReason)
        val crashedAt = f.totalTime
        val impact = f.state()
        assertEquals(6, retry.prepare(f))
        assertEquals(FlightPhase.CRASHED, f.phase)
        assertArrayEquals(impact, f.state(), 0f)
        assertTrue(retry.restore(f))
        assertFalse(retry.restore(f))
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        assertNull(f.crashReason)
        assertEquals(6f, crashedAt - f.totalTime, 0.45f)
        repeat(2 * hz) { f.frame() }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        repeat(hz) { f.frame(-0.45f) }
        assertEquals(CrashReason.WATER, f.crashReason)
        assertEquals(0, retry.prepare(f))
        assertFalse(retry.restore(f))
    }

    @Test fun neutralWouldHitTheLakeSoChooseASaferMoment() {
        val f = lake()
        val neutral = lake()
        repeat(6 * hz) { i ->
            // Mírné klesání. I při omezeném přetížení ještě zbývá prostor na přitažení.
            val p = if (i < 6 * hz - 2 * hz / 5) 0f else -0.20f
            f.frame(p)
            neutral.frame(p, record = false)
        }
        // Po šesti sekundách je ještě nad vodou, ale bez přitažení by už nevybral klesání.
        assertEquals(FlightPhase.AIRBORNE, neutral.phase)
        repeat(2 * hz) { neutral.frame(record = false) }
        assertEquals(CrashReason.WATER, neutral.crashReason)
        repeat(6 * hz) { i -> f.frame(if (i < hz) 1f else 0f) }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        f.collideMidAir()
        assertTrue(retry.prepare(f) in 4..12)
        assertTrue(retry.restore(f))
        repeat(2 * hz) { f.frame() }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
    }

    @Test fun airlinerRecoversApproachFlapsAfterAbortedLanding() {
        val f = FlightModel(World(MapType.CANYONS), AircraftType.AIRLINER)
        f.startFreeFlight(alternate = true)
        repeat(12 * hz) { f.frame(-0.25f) }
        assertTrue(f.landingFlaps)
        repeat(hz) { f.frame(0.55f) }
        assertFalse(f.landingFlaps)
        f.collideMidAir()
        assertEquals(6, retry.prepare(f))
        assertTrue(retry.restore(f))
        assertTrue(f.landingFlaps)
        assertFalse(f.brake)
        repeat(2 * hz) { f.frame() }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        assertTrue(f.landingFlaps)
    }

    @Test fun longFlightRestoresTheRecordedPoseBothClocksAndPersonalBests() {
        val f = FlightModel(World(MapType.ISLANDS), AircraftType.SPORT)
        f.startFreeFlight()
        repeat(7 * hz) { f.frame(-0.12f) }
        assertTrue(f.onWater)
        repeat(33 * hz) { f.frame(0.56f) }
        repeat(12 * hz) { f.frame(-0.24f) }
        val history = HashMap<Float, FloatArray>()
        repeat(13 * hz) { i ->
            f.frame(if (i < 9 * hz) 0.12f else -0.93f, 0.03f)
            history[f.totalTime] = f.state()
        }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        assertTrue(f.totalTime > f.airTime + 1f)
        val end = f.totalTime
        f.collideMidAir()
        assertEquals(6, retry.prepare(f))
        assertTrue(retry.restore(f))
        assertEquals(6f, end - f.totalTime, 0.45f)
        assertArrayEquals(history.getValue(f.totalTime), f.state(), 0.001f)
    }

    @Test fun restartDiscardsPreparedPointAndEarlyCrashHasNoRetry() {
        val f = lake()
        repeat(9 * hz) { f.frame() }
        f.collideMidAir()
        assertTrue(retry.prepare(f) > 0)
        retry.reset()
        f.startFreeFlight()
        assertFalse(retry.restore(f))
        repeat(4 * hz + hz / 2) { f.frame() }
        f.collideMidAir()
        assertEquals(0, retry.prepare(f))
        assertFalse(retry.restore(f))
    }
}
