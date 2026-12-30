package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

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

    private fun loop(f: FlightModel, half: Boolean = false) {
        repeat(25 * 60) {
            f.update(dt, 0f, FlightModel.MAX_INPUT)
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertTrue(f.y < f.type.ceiling)
            if (if (half) abs(f.pitch) > 3.12f else f.loops == 1) return
        }
        throw AssertionError("Nedokončený přemet, sklon ${f.pitch}, výška ${f.y}")
    }

    @Test
    fun fighterFliesAFullLoopAndRecovers() {
        val f = fighter()
        val h0 = f.heading
        loop(f)
        assertTrue(f.airTime > 8f && f.speed < 250f)
        assertEquals("looping dokončen", 1, f.loops)
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        run(f, 3f, 0f, 0f)
        assertTrue("srovnal se (sklon ${f.pitch})", abs(f.pitch) < 0.15f)
        assertTrue("křídla vodorovně (${f.bank})", abs(f.bank) < 0.15f)
        assertTrue("letí původním směrem", abs(FlightModel.wrapPi(f.heading - h0)) < 0.3f)
    }

    @Test
    fun fighterCanPullIntoALoopDirectlyFromCruise() {
        val f = fighter()
        f.placeInAir(0f, 800f, -20000f, 0f, f.type.cruise)
        loop(f)
        assertTrue(f.speed > f.type.stallSpeed && f.speed < 250f)
        assertTrue(abs(f.pitch) < FlightModel.rad(1f))
    }

    @Test
    fun rollAndRecoveryRespectTheAircraftsMaximumRate() {
        val world = World(MapType.COUNTRYSIDE)
        for (type in AircraftType.entries.filter { it.rollRateDeg > 0f }) {
            val f = FlightModel(world, type)
            for (input in listOf(0f, 1f, -1f, FlightModel.MAX_INPUT)) {
                f.resumeAt(FlightRetry.Point().apply {
                    y = 1100f
                    speed = type.cruise
                    bank = FlightModel.rad(-155f)
                })
                repeat(60) {
                    val old = f.bank
                    f.update(dt, input, 0f)
                    val step = abs(FlightModel.wrapPi(f.bank - old))
                    assertTrue("$type: $step", step <= FlightModel.rad(type.rollRateDeg) * dt + .00001f)
                }
            }
        }
    }

    @Test
    fun halfLoopThenReleaseIsAnImmelmannTurn() {
        val f = fighter()
        val h0 = f.heading
        loop(f, half = true)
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
        assertEquals(0, f.rolls)
        run(f, 1.1f, FlightModel.MAX_INPUT, 0f)
        assertEquals("výkrut", 1, f.rolls)
        run(f, 2f, 0f, 0f)
        assertTrue("křídla vodorovně (${f.bank})", abs(f.bank) < 0.2f)
    }

    @Test
    fun fullRollIsSlowerThanSwitchingTurns() {
        val w = World(MapType.COUNTRYSIDE)
        for ((type, period) in listOf(AircraftType.FIGHTER to 2.4f, AircraftType.SPORT to 3f)) {
            for (hz in listOf(20, 60, 120)) {
                val f = FlightModel(w, type)
                val step = 1f / (hz * 3)
                f.placeInAir(0f, 1300f, -8000f, 0f, type.cruise)
                repeat(3 * hz) { f.update(step, 1f, 0f) }
                assertTrue(f.bank > FlightModel.rad(type.maxBankDeg * .9f))
                repeat(3 * hz) { f.update(step, -1f, 0f) }
                assertTrue(f.bank < -FlightModel.rad(type.maxBankDeg * .9f))
                assertEquals(0, f.rolls)
                f.placeInAir(0f, 1300f, -8000f, 0f, type.cruise)
                var first = 0f
                repeat(7 * hz * 3) {
                    if (f.rolls < 2) {
                        f.update(step, FlightModel.MAX_INPUT, 0f)
                        if (first == 0f && f.rolls == 1) first = f.airTime
                    }
                }
                assertEquals(2, f.rolls)
                assertTrue(first in period - .22f..period + .1f)
                assertEquals(period, f.airTime - first, step + .002f)
            }
        }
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
            val g = fighter().apply { placeInAir(0f, 2500f, -20000f, 0f, 185f) }
            run(g, 4f, 0f, dir * TiltMath.shape(17f, 14.6f * .85f))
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
                    // Počkej na náběh rotace a změř změnu při aktuální rychlosti.
                    fun move() = if (roll) f.update(dt, stick, 0f) else f.update(dt, 0f, stick)
                    repeat(9) { move() }
                    val v = f.speed
                    val before = if (roll) f.bank else f.pitch
                    move()
                    val accel = (f.speed - v) / dt
                    val a = f.maxManeuverG * FlightModel.G
                    val rate = if (roll) FlightModel.rad(type.rollRateDeg)
                        else min(FlightModel.rad(type.loopRateDeg), sqrt(a * a - accel * accel) / v) * if (dir < 0f) .75f else 1f
                    val angle = if (roll) f.bank else f.pitch
                    val fraction = dir * (angle - before) / (dt * rate)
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
        // I při pomalejším výkrutu musí křídla po povolení okamžitě
        // začít zrychlovat zpět do rozsahu běžné zatáčky.
        val first = step(120f, 1f)
        assertTrue(first in FlightModel.rad(-1f)..FlightModel.rad(-.5f))
        val before = f.bank
        f.update(dt, 1f, 0f)
        assertTrue(f.bank - before < 1.8f * first)
        assertEquals(step(84.9f, -1.2f), step(85.1f, -1.2f), FlightModel.rad(.05f))
    }

    @Test
    fun fullRollReversalPassesThroughNeutralWithoutSnapping() {
        val f = fighter()
        var last = 0f
        val step = 1f / 120f
        repeat(120) {
            val bank = f.bank
            f.update(step, if (it < 55) FlightModel.MAX_INPUT else -FlightModel.MAX_INPUT, 0f)
            val rate = FlightModel.wrapPi(f.bank - bank) / step
            assertTrue(abs(rate - last) < FlightModel.rad(36f))
            if (it == 54) assertEquals(FlightModel.rad(150f), rate, .001f)
            last = rate
        }
        assertEquals(FlightModel.rad(-150f), last, .001f)
    }

    @Test
    fun recoveryFromInvertedFlightDoesNotSnap() {
        val f = fighter()
        run(f, 1.06f, -FlightModel.MAX_INPUT, 0f)
        val bank = f.bank
        assertTrue(abs(bank) > FlightModel.rad(160f))
        f.update(dt, 0f, 0f)
        val step = abs(FlightModel.wrapPi(f.bank - bank))
        assertTrue("návrat z výkrutu", step < FlightModel.rad(2.51f))
        run(f, 2f, 0f, 0f)
        assertTrue(abs(f.bank) < 0.01f)
    }

    @Test
    fun combinedSteeringLimitsTheActualChangeOfFlightDirection() {
        val world = World(MapType.COUNTRYSIDE)
        for (type in AircraftType.entries.filter { !it.vertical }) for (hz in listOf(20, 60, 120)) {
            val f = FlightModel(world, type)
            f.placeInAir(0f, 2200f, -20000f, 0f, type.cruise)
            val step = 1f / hz
            var peak = 0f
            repeat(3 * hz) { i ->
                val a = f.pitch
                val h = f.heading
                val speed = f.speed
                val dir = if (i < hz) 1f else if (i < 2 * hz) -1f else 0f
                f.update(step, dir, dir)
                // Kontrola jen ze dvou jednotkových vektorů. Přepis Eulerových úhlů ani
                // samotné otočení kolem osy trupu nesmějí vytvořit zdánlivé přetížení.
                val dx = sin(f.heading) * cos(f.pitch) - sin(h) * cos(a)
                val dy = sin(f.pitch) - sin(a)
                val dz = cos(f.heading) * cos(f.pitch) - cos(h) * cos(a)
                val g = speed * sqrt(dx * dx + dy * dy + dz * dz) / (step * FlightModel.G)
                assertTrue("$type $hz Hz: $g", g <= f.maxManeuverG + .035f)
                assertEquals("$type $hz Hz", g, f.maneuverG, .04f)
                peak = maxOf(peak, g)
            }
            assertTrue("$type $hz Hz", peak > f.maxManeuverG * .85f)
        }
    }

    @Test
    fun pullingAndReleasingTheStickBuildsAndShedsLoadOverSeveralFrames() {
        val f = fighter()
        f.update(dt, 0f, 1f)
        assertTrue(f.maneuverG in .5f..2f)
        repeat(10) { f.update(dt, 0f, 1f) }
        assertTrue(f.maneuverG in 8.6f..9.01f)
        f.update(dt, 0f, 0f)
        assertTrue(f.maneuverG in 6f..8.5f)
        f.reset()
        assertEquals(0f, f.turnRate, 0f)
        assertEquals(0f, f.maneuverG, 0f)
    }

    @Test
    fun yawChangesSignSmoothlyAcrossTheVerticalEvenOnTheDrone() {
        val world = World(MapType.COUNTRYSIDE)
        for (type in listOf(AircraftType.FIGHTER, AircraftType.SPORT, AircraftType.DRONE)) {
            val f = FlightModel(world, type)
            f.resumeAt(FlightRetry.Point().apply {
                y = 1800f
                speed = type.cruise
                pitch = FlightModel.rad(if (type.drone) 87f else 89.5f)
                bank = FlightModel.rad(type.maxBankDeg)
            })
            var before = 0f
            repeat(24) {
                f.update(1f / 120f, 1f, FlightModel.MAX_INPUT)
                if (it == 0) assertTrue(f.turnRate > 0f)
                val change = abs(f.turnRate - before)
                assertTrue("$type: $change", change < FlightModel.rad(type.maxTurnDeg) * .22f)
                before = f.turnRate
            }
            assertTrue("$type", f.turnRate < 0f)
        }
    }

    @Test
    fun releasingTheLoopWithOppositeBankRecoversWithoutAnExtraHalfTurn() {
        val f = fighter()
        f.resumeAt(FlightRetry.Point().apply {
            y = 2500f
            speed = 450f
            pitch = FlightModel.rad(91f)
            bank = FlightModel.rad(-100f)
        })
        f.update(dt, -1f, 0f)
        // Po přepisu sklonu na 89° je táž poloha křídel vyjádřena jako +80°.
        assertTrue(abs(f.bank - FlightModel.rad(80f)) <= FlightModel.rad(5.01f))
        assertTrue(abs(f.turnRate) < FlightModel.rad(2f))
        assertTrue(f.maneuverG < 2f)
    }

    @Test
    fun alternatingHalfRollsAreNotFullRolls() {
        val f = fighter()
        repeat(3) {
            run(f, 0.5f, FlightModel.MAX_INPUT, 0f)
            run(f, 0.5f, -FlightModel.MAX_INPUT, 0f)
        }
        assertEquals(0, f.rolls)
        run(f, 4.8f, -FlightModel.MAX_INPUT, 0f)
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
        while (t < 25f && f.loops == 0) {
            f.update(dt, 0f, FlightModel.MAX_INPUT)
            m.update(dt, f, null)
            t += dt
        }
        t = 0f
        while (t < 3f && f.rolls == 0) {
            f.update(dt, FlightModel.MAX_INPUT, 0f)
            m.update(dt, f, null)
            t += dt
        }
        assertTrue(m.popups.any { it.text.contains("ooping") })
        assertTrue(m.popups.any { it.text.contains("ýkrut") })
        assertEquals(2, m.aerobatics)
    }
}
