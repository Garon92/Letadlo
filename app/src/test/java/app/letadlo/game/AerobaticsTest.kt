package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class AerobaticsTest {

    private val dt = 1f / 60f

    private fun run(f: FlightModel, seconds: Float, r: Float, p: Float) {
        var t = 0f
        while (t < seconds && f.phase != FlightPhase.CRASHED) {
            f.update(dt, r, p)
            t += dt
        }
    }

    private fun fighter(): FlightModel = FlightModel(World(MapType.COUNTRYSIDE), AircraftType.FIGHTER).also {
        it.placeInAir(0f, 2500f, -20000f, 0f, 450f)
    }

    @Test
    fun fighterFliesAFullLoopAndRecovers() {
        val f = fighter()
        val h0 = f.heading
        run(f, 3.2f, 0f, FlightModel.MAX_INPUT)
        assertEquals("looping dokončen", 1, f.loops)
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        run(f, 3f, 0f, 0f)
        assertTrue("srovnal se (sklon ${f.pitch})", abs(f.pitch) < 0.15f)
        assertTrue("křídla vodorovně (${f.bank})", abs(f.bank) < 0.15f)
        assertTrue("letí původním směrem", abs(FlightModel.wrapPi(f.heading - h0)) < 0.3f)
    }

    @Test
    fun halfLoopThenReleaseIsAnImmelmannTurn() {
        val f = fighter()
        val h0 = f.heading
        run(f, 1.5f, 0f, FlightModel.MAX_INPUT)
        assertTrue("vzhůru nohama nahoře (sklon ${f.pitch})", abs(f.pitch) > 2.5f)
        run(f, 3f, 0f, 0f)
        assertTrue("srovnal se", abs(f.pitch) < 0.2f && abs(f.bank) < 0.2f)
        val turned = abs(FlightModel.wrapPi(f.heading - h0))
        assertTrue("otočil se o ~180° (${Math.toDegrees(turned.toDouble())}°)", turned > PI.toFloat() - 0.4f)
    }

    @Test
    fun fighterRollsAndLevelsOut() {
        val f = fighter()
        run(f, 1.3f, FlightModel.MAX_INPUT, 0f)
        assertEquals("výkrut", 1, f.rolls)
        run(f, 2f, 0f, 0f)
        assertTrue("křídla vodorovně (${f.bank})", abs(f.bank) < 0.2f)
    }

    @Test
    fun oversteeringSlightlyKeepsFullAuthority() {
        for (axis in listOf(0, 1)) for (direction in listOf(-1f, 1f)) {
            fun angle(input: Float, seconds: Float): Float {
                val f = fighter()
                if (axis == 0) run(f, seconds, direction * input, 0f)
                else run(f, seconds, 0f, direction * input)
                return direction * if (axis == 0) f.bank else f.pitch
            }
            assertEquals("rezerva pro plnou výchylku", angle(1f, 1f), angle(1.1f, 1f), 0.001f)
            val justOver = angle(FlightModel.FREE_START + 0.01f, 0.35f)
            assertTrue("přetažením nesmí odezva zeslábnout", justOver >= angle(1f, 0.35f) - 0.001f)
        }
    }

    @Test
    fun strongTurnsAndPullsCanBeHeldAtDefaultSensitivity() {
        for (dir in listOf(-1f, 1f)) {
            val f = fighter()
            run(f, 2f, dir * TiltMath.shape(18f, 14.6f), 0f)
            run(f, 2f, dir * TiltMath.shape(20f, 14.6f), 0f)
            assertEquals(dir * FlightModel.rad(85f), f.bank, .001f)
            assertEquals(0, f.rolls)
            run(f, 2f, -dir * TiltMath.shape(20f, 14.6f), 0f)
            assertEquals(-dir * FlightModel.rad(85f), f.bank, .001f)
            assertEquals(0, f.rolls)
            val g = fighter()
            run(g, 2f, 0f, dir * TiltMath.shape(17f, 14.6f * .85f))
            assertEquals(dir * FlightModel.rad(50f), g.pitch, .001f)
            assertEquals(0, g.loops)
        }
    }

    @Test
    fun onBothAxesRotationBuildsFromZeroToFullSpeed() {
        val w = World(MapType.COUNTRYSIDE)
        for (type in AircraftType.entries.filter { it.rollRateDeg > 0f }) {
            val f = FlightModel(w, type)
            for (roll in listOf(true, false)) for (dir in listOf(1f, -1f)) {
                val limit = if (roll) type.maxBankDeg else if (dir > 0f) type.maxPitchUpDeg else type.maxPitchDownDeg
                val rate = if (roll) type.rollRateDeg else type.loopRateDeg * if (dir > 0f) 1f else .75f
                val start = FlightModel.rad(dir * limit)
                val point = FlightRetry.Point().apply {
                    y = 1200f
                    speed = type.cruise
                    if (roll) bank = start else pitch = start
                }
                var last = 0f
                for (i in 0..44) {
                    f.resumeAt(point)
                    val stick = dir * (FlightModel.FREE_START + i * .01f)
                    if (roll) f.update(dt, stick, 0f) else f.update(dt, 0f, stick)
                    val angle = if (roll) f.bank else f.pitch
                    val fraction = dir * (angle - start) / (dt * FlightModel.rad(rate))
                    assertTrue("$type $stick skok $last → $fraction", fraction - last in -.0001f.. .035f)
                    if (i == 1) assertTrue(fraction in .0001f.. .003f)
                    last = fraction
                }
                assertEquals(1f, last, .0001f)
            }
        }
    }

    @Test
    fun easingOutOfARollDoesNotSnapBackAtTheThreshold() {
        val f = fighter()
        val point = FlightRetry.Point().apply { capture(f) }
        fun step(angle: Float, input: Float): Float {
            point.bank = FlightModel.rad(angle)
            f.resumeAt(point)
            f.update(dt, input, 0f)
            return f.bank - point.bank
        }
        val edge = FlightModel.FREE_START
        for (bank in listOf(120f, 179f, -179f, -120f)) {
            assertTrue(abs(step(bank, edge - .001f)) < FlightModel.rad(.01f))
            assertTrue(abs(step(bank, edge + .001f)) < FlightModel.rad(.01f))
        }
        assertTrue(step(120f, 1f) < FlightModel.rad(-2f))
        assertEquals(step(84.9f, -1.2f), step(85.1f, -1.2f), FlightModel.rad(.05f))
    }

    @Test
    fun recoveryFromInvertedFlightDoesNotSnap() {
        val f = fighter()
        run(f, 0.58f, -FlightModel.MAX_INPUT, 0f)
        val bank = f.bank
        assertTrue(abs(bank) > FlightModel.rad(160f))
        f.update(dt, 0f, 0f)
        val step = abs(FlightModel.wrapPi(f.bank - bank))
        assertTrue("návrat z výkrutu", step < FlightModel.rad(9f))
        run(f, 1.5f, 0f, 0f)
        assertTrue(abs(f.bank) < 0.01f)
    }

    @Test
    fun alternatingHalfRollsAreNotFullRolls() {
        val f = fighter()
        repeat(3) {
            run(f, 0.5f, FlightModel.MAX_INPUT, 0f)
            run(f, 0.5f, -FlightModel.MAX_INPUT, 0f)
        }
        assertEquals(0, f.rolls)
        run(f, 2.4f, -FlightModel.MAX_INPUT, 0f)
        assertEquals(2, f.rolls)
    }

    @Test
    fun normalRangeStaysStable() {
        val f = fighter()
        run(f, 8f, 0f, 1f)
        assertEquals(0, f.loops)
        assertTrue("sklon nepřekročí maximum", f.pitch <= FlightModel.rad(AircraftType.FIGHTER.maxPitchUpDeg) + 0.01f)
        val g = fighter()
        run(g, 5f, 1f, 0f)
        assertEquals(0, g.rolls)
        assertTrue("náklon nepřekročí maximum", abs(g.bank) <= FlightModel.rad(AircraftType.FIGHTER.maxBankDeg) + 0.01f)
    }

    @Test
    fun heavyPlanesRollSlowlyHelicopterDoesNot() {
        val a = FlightModel(World(MapType.COUNTRYSIDE), AircraftType.AIRLINER)
        a.placeInAir(0f, 2500f, -20000f, 0f, 230f)
        run(a, 7.5f, FlightModel.MAX_INPUT, 0f)
        assertTrue("dopravní pomalý výkrut (${a.rolls})", a.rolls >= 1)

        val h1 = FlightModel(World(MapType.COUNTRYSIDE), AircraftType.HELICOPTER)
        val h2 = FlightModel(World(MapType.COUNTRYSIDE), AircraftType.HELICOPTER)
        h1.placeInAir(0f, 800f, -20000f, 0f, 40f)
        h2.placeInAir(0f, 800f, -20000f, 0f, 40f)
        run(h1, 3f, FlightModel.MAX_INPUT, FlightModel.MAX_INPUT)
        run(h2, 3f, 1f, 1f)
        assertEquals("vrtulník bere jen běžný rozsah", h2.y, h1.y, 0.01f)
        assertEquals(0, h1.rolls + h1.loops)
    }

    @Test
    fun aerobaticsScorePoints() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.FIGHTER)
        val m = Missions(w, AircraftType.FIGHTER)
        f.placeInAir(0f, 2500f, -20000f, 0f, 450f)
        var t = 0f
        while (t < 3.2f) {
            f.update(dt, 0f, FlightModel.MAX_INPUT)
            m.update(dt, f, null)
            t += dt
        }
        t = 0f
        while (t < 1.3f) {
            f.update(dt, FlightModel.MAX_INPUT, 0f)
            m.update(dt, f, null)
            t += dt
        }
        assertTrue(m.popups.any { it.text.contains("ooping") })
        assertTrue(m.popups.any { it.text.contains("ýkrut") })
        assertEquals(2, m.aerobatics)
    }
}
