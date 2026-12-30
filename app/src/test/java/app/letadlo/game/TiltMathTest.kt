package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class TiltMathTest {
    private val m = TiltMath()

    @Test
    fun fineControlNearCenterKeepsTheWholeRange() {
        assertEquals(0f, TiltMath.shape(1.2f, 14.6f), 0f)
        assertTrue("drobná korekce", TiltMath.shape(2f, 14.6f) in 0.01f..0.025f)
        for (s in 0..10) for (axis in listOf(1f, .85f)) {
            val reference = (30f - 2.2f * s) * axis
            val full = TiltMath.fullTilt(reference)
            var last = 0f
            // Krok v procentech citlivosti, i u nejcitlivější výškovky.
            val step = reference * .01f
            for (i in 0..(50f / step).toInt()) {
                val a = i * step
                val v = TiltMath.shape(a, reference)
                assertTrue("plynulé ovládání $a°/$full°", v >= last && v - last < 0.02f)
                assertEquals(-v, TiltMath.shape(-a, reference), 0f)
                last = v
            }
            assertEquals(1f, TiltMath.shape(full, reference), 0f)
            assertEquals(FlightModel.MAX_INPUT, last, 0f)
        }
    }

    @Test
    fun outerRangeLeavesRoomToTightenAndHoldATurnAtEverySensitivity() {
        for (s in 0..10) for (axis in listOf(1f, .85f)) {
            val reference = (30f - 2.2f * s) * axis
            val full = TiltMath.fullTilt(reference)
            fun input(angle: Float) = TiltMath.shape(angle, reference)
            assertEquals(.45f, input(1.2f + (reference - 1.2f) * .5f), .0001f)
            assertTrue(input(reference) in .89f.. .99f)
            assertTrue(input(full - .25f) > .99f)
            assertTrue(input(full + 3f) < FlightModel.FREE_START)
            assertTrue(input(full + 4f) > FlightModel.FREE_START)
            assertEquals(FlightModel.MAX_INPUT, input(full + 13.1f), 0f)
        }
    }

    @Test
    fun openingATightTurnWhileHoldingThePhoneFlatDoesNotTriggerALoop() {
        for (dir in listOf(-1f, 1f)) {
            calibrate(gravity(dir * 90f))
            for (side in listOf(-21f, -17f, 17f, 21f)) {
                for (i in -40..40) {
                    hold(gravity(dir * 90f + i * .25f, side))
                    assertEquals(side, m.roll, .1f)
                    assertEquals(i * .25f, m.pitch, .1f)
                }
            }
        }
    }

    @Test
    fun filterDependsOnTimeInsteadOfSampleCount() {
        fun response(samples: Int, raw: Boolean): Float {
            val a = TiltMath.filterAlpha(80_000_000L / samples, raw)
            var x = 0f
            repeat(samples) { x += (1f - x) * a }
            return x
        }
        for (raw in listOf(false, true)) {
            val at25Hz = response(2, raw)
            assertEquals(at25Hz, response(4, raw), 0.0001f)
            assertEquals(at25Hz, response(16, raw), 0.0001f)
        }
        assertTrue(response(4, false) > 0.9f)
        assertTrue(response(4, true) in 0.45f..0.7f)
    }

    /**
     * Gravitace telefonu: [lean] = zaklonění (0 svisle, 90 naplocho, −90 nad hlavou), [side] = stálý
     * náklon pravé hrany dolů, [wheel] = natočení jako volantem.
     */
    private fun gravity(lean: Float, side: Float = 0f, wheel: Float = 0f): FloatArray {
        val l = Math.toRadians(lean.toDouble())
        val s = Math.toRadians(side.toDouble())
        val w = Math.toRadians(wheel.toDouble())
        val x0 = -sin(s)
        val y0 = cos(s) * cos(l)
        val z = cos(s) * sin(l)
        return floatArrayOf(((x0 * cos(w) - y0 * sin(w)) * 9.81).toFloat(), ((y0 * cos(w) + x0 * sin(w)) * 9.81).toFloat(), (z * 9.81).toFloat())
    }

    private fun hold(g: FloatArray) = m.update(g[0], g[1], g[2])

    private fun calibrate(g: FloatArray) {
        m.restart()
        hold(g)
        m.calibrate(g[0], g[1], g[2], m.rawPitch)
        hold(g)
    }

    @Test
    fun calibratedPositionMeansStraightFlight() {
        for (lean in -88..88 step 8) for (side in -4..4) {
            calibrate(gravity(lean.toFloat(), side.toFloat()))
            assertEquals("zaklonění $lean°, bokem $side°", 0f, m.roll, 0.2f)
            assertEquals(0f, m.pitch, 0.2f)
        }
    }

    @Test
    fun wheelAngleIsExactWhateverTheLean() {
        for (lean in 0..60 step 10) {
            calibrate(gravity(lean.toFloat()))
            for (wheel in -30..30 step 10) {
                hold(gravity(lean.toFloat(), wheel = wheel.toFloat()))
                assertEquals("zaklonění $lean°, volant $wheel°", wheel.toFloat(), m.roll, 0.3f)
                assertEquals("natočení nemění sklon", 0f, m.pitch, 0.3f)
            }
        }
    }

    /** Telefon držený trochu nakřivo: samotné stoupání a klesání nesmí zatáčet. */
    @Test
    fun pullingAndPushingDoesNotTurn() {
        for (lean in 20..85 step 5) for (side in listOf(-3f, 0f, 3f)) {
            calibrate(gravity(lean.toFloat(), side))
            for (move in -20..20 step 5) {
                hold(gravity(lean + move.toFloat(), side))
                assertEquals("zaklonění $lean°, bokem $side°", move.toFloat(), m.pitch, 2.5f)
                assertTrue("zaklonění $lean° + $move°, bokem $side°: natočení ${m.roll}°", abs(m.roll) < 4.5f)
            }
        }
    }

    /** Odpočet doběhl, když telefon ležel na stole; po zvednutí letadlo nesmí samo dělat výkruty. */
    @Test
    fun calibrationOnATableDoesNotRollThePlane() {
        for (lean in listOf(88f, 90f, 92f)) for (side in listOf(-1f, -0.5f, 0.5f, 1f)) {
            calibrate(gravity(lean, side))
            for (up in 0..80 step 10) {
                hold(gravity(up.toFloat()))
                assertTrue("stůl $lean°/$side°, zvednutý na $up°: ${m.roll}°", abs(m.roll) < 1.6f)
            }
        }
    }

    /** Vleže s telefonem nad hlavou musí jít stoupat i klesat. */
    @Test
    fun overheadPitchWorksBothWays() {
        for (start in listOf(-80f, -90f, -100f)) {
            calibrate(gravity(start, 1f))
            hold(gravity(start - 15f, 1f))
            val toward = m.pitch
            hold(gravity(start + 15f, 1f))
            val away = m.pitch
            assertTrue("$start°: k sobě $toward°, od sebe $away°", toward < -11f && away > 11f)
        }
    }

    @Test
    fun pitchIsContinuousAcrossTheFlatPosition() {
        for (side in listOf(0f, 2f, 5f)) for (sign in listOf(1f, -1f)) {
            m.restart()
            var last = Float.NaN
            var a = 20f
            while (a < 150f) {
                hold(gravity(a * sign, side))
                if (!last.isNaN()) assertTrue("skok ${m.rawPitch - last}° u ${a * sign}°, bokem $side°", abs(m.rawPitch - last) < 3.5f)
                last = m.rawPitch
                a += 1f
            }
        }
    }
}
