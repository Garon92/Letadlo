package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class AlpineRailTest {
    private val w = World(MapType.MOUNTAINS)
    private val z = AlpineRail.Z

    @Test fun stoneAndClearanceMatchEachFacetOnBothSides() {
        for (span in -7..5) {
            val x = span * AlpineRail.SPAN
            for (i in 0 until 18) {
                val angle = (i + .5) * PI / 18
                val dx = cos(angle).toFloat()
                val dy = sin(angle).toFloat()
                assertFalse(AlpineRail.hit(x + 54f * dx, 284f + 54f * dy, z, 3f))
                assertTrue(AlpineRail.hit(x + 55f * dx, 284f + 55f * dy, z, 3f))
            }
        }
        assertFalse(AlpineRail.hit(55f, 275f, z, 2.95f))
        assertTrue(AlpineRail.hit(55f, 275f, z, 3.05f))
        assertFalse(AlpineRail.hit(66f, 275f, z + 10f, 3f))
        assertFalse(AlpineRail.hit(0f, 359f, z, 3f))
        assertEquals(ObstacleKind.BRIDGE, w.hitObstacleCached(0f, 345f, z, 1f, null))
        assertNull(w.hitObstacle(0f, 320f, z, 3f))
    }

    @Test fun modelNeverWrapsInSightOrFloatsOffTheTrack() {
        val train = AlpineTrain.mesh
        val hull = AlpineRail.mesh()
        var half = 0f
        var low = Float.POSITIVE_INFINITY
        for (i in 0 until train.vertexCount) {
            val k = i * MeshBuilder.STRIDE
            low = minOf(low, train.vertices[k + 1])
            half = maxOf(half, abs(train.vertices[k]))
        }
        assertEquals(0f, low, .03f)
        assertEquals(AlpineRail.TRAIN_HALF, half, .1f)
        assertEquals(4.15f, train.top, .05f)
        assertTrue(hull.vertexCount in 100..8000 && train.vertexCount in 100..1100)
        var x = AlpineRail.trainX(0f)
        var wraps = 0
        for (i in 1..1600) {
            val next = AlpineRail.trainX(i * .1f)
            if (next < x) {
                assertTrue(w.groundHeight(x - half, z) > AlpineRail.TRACK + train.top)
                assertTrue(w.groundHeight(next + half, z) > AlpineRail.TRACK + train.top)
                wraps++
            } else assertEquals(AlpineRail.TRAIN_SPEED * .1f, next - x, .001f)
            x = next
        }
        assertEquals(2, wraps)
    }

    @Test fun passingBetweenPiersUnderACarOrNextDoor() {
        for (type in listOf(AircraftType.DRONE, AircraftType.SPORT)) for (fps in listOf(20, 30, 60)) {
            val f = FlightModel(w, type)
            val m = Missions(w, type, freeFlight = true)
            f.startFreeFlight()
            val text = if (type.drone) "Rychlejší než vlak!" else "Pod vlakem!"
            repeat(fps * 13) {
                repeat(3) { f.update(1f / (fps * 3), 0f, 0f) }
                m.update(1f / fps, f, null)
            }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertTrue(m.score == 0 && m.popups.count { it.text == text && it.points == 0 } == 1)
        }
        val f = FlightModel(w, AircraftType.SPORT)
        val m = Missions(w, f.type)
        f.placeInAir(AlpineRail.SPAN, 313f, z - 80f, PI.toFloat(), 82f)
        repeat(96) {
            f.update(1f / 60f, 0f, 0f)
            m.update(1f / 60f, f, null)
        }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        assertEquals(1, m.popups.count { it.text == "Pod viaduktem! +350" })
    }

    @Test fun passingAboveMissesAndTurningBackHalfwayDoesNotCount() {
        val f = FlightModel(w)
        val pass = BridgePass(alpine = true)
        fun check(dz: Float, y: Float, x: Float = 0f): Boolean {
            f.placeInAir(x, y, z + dz, 0f, 83f)
            return pass.update(f)
        }
        assertFalse(check(20f, 370f))
        assertFalse(check(-20f, 370f))
        assertFalse(check(20f, 305f, 1200f))
        assertFalse(check(0f, 305f))
        assertFalse(check(11f, 305f))
        assertTrue(check(-10f, 305f))
        assertTrue(check(12f, 305f))
    }

    @Test fun aPartialOrHighOvertakeDoesNotCount() {
        for (height in listOf(7f, 20f)) {
            val f = FlightModel(w, AircraftType.DRONE)
            val m = Missions(w, f.type, freeFlight = true)
            val gap = if (height > 10f) 62f else 25f
            f.placeInAir(AlpineRail.trainX(0f) - gap, AlpineRail.TRACK + height, z, (PI / 2).toFloat(), 42f)
            repeat(60 * 9) {
                f.update(1f / 60f, 0f, 0f)
                m.update(1f / 60f, f, null)
            }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertFalse(m.popups.any { it.text.contains("vlak") })
        }
    }

    @Test fun trainSoundFadesAfterThePassAndIsSilentOutsideIt() {
        val s = TrainSound(AlpineRail.TRAIN_SPEED)
        assertFalse(s.prepare(205f, 0f))
        val r = java.util.Random(90)
        var peak = 0.0
        for (i in 0..180) {
            val distance = abs(i - 90).toFloat() * 2f
            assertTrue(s.prepare(distance, if (i < 90) 84f else -84f))
            repeat(512) { peak = maxOf(peak, abs(s.sample(r.nextDouble() - .5))) }
        }
        assertTrue("peak=$peak", peak in .03..0.55)
        repeat(12) {
            if (s.prepare(Float.POSITIVE_INFINITY, 0f)) repeat(512) { s.sample(r.nextDouble() - .5) }
        }
        assertFalse(s.prepare(Float.POSITIVE_INFINITY, 0f))
    }

    @Test fun tunnelPortalsAreSolidButLeaveSpaceToEnter() {
        for (x in listOf(RailMouth.EAST_X, RailMouth.WEST_X)) {
            val dir = if (x > 0) 1 else -1
            assertNull(w.hitObstacle(x, 357f, z, .45f))
            assertTrue(AlpineRail.hit(x, 357f, z + 4f, .45f))
            assertTrue(AlpineRail.hit(x, 360.4f, z, .45f))
            assertTrue(AlpineRail.hit(x + dir * 4.7f, 357f, z, .45f))
            assertFalse(AlpineRail.hit(x - dir * .7f, 362f, z, .45f))
            assertFalse(AlpineRail.hit(x, 364f, z, .45f))
            assertTrue(w.groundHeight(x + dir * 5f, z) < AlpineRail.TRACK)
        }
    }

    @Test fun rearCoachCountsAtTrackCenterEvenAfterItMovesOn() {
        val f = FlightModel(w, AircraftType.DRONE)
        val pass = BridgePass(alpine = true)
        val atCenter = AlpineRail.trainX(1f)
        f.placeInAir(atCenter - 42f, 320f, z + 42f, 0f, 42f)
        var counted = false
        repeat(90) {
            f.update(1f / 60f, 0f, 0f)
            if (pass.update(f)) {
                assertTrue(abs(f.x - AlpineRail.trainX(f.totalTime)) > AlpineRail.TRAIN_HALF)
                assertTrue(pass.underTrain)
                counted = true
            }
        }
        assertTrue(counted)
    }

    @Test fun fastJetClipsMovingRoofBetweenTwoPhysicsSamples() {
        val f = FlightModel(w, AircraftType.FIGHTER)
        for (alt in listOf(361f, 363f)) {
            f.placeInAir(AlpineRail.trainX(0f), alt, z + 5f, 0f, 600f)
            f.update(1f / 60f, 0f, 0f)
            assertEquals(if (alt < 362f) CrashReason.TRAIN else null, f.crashReason)
        }
    }

    @Test fun chaseCameraFitsWhenAirshipPassesJustUnderTheArch() {
        val outside = AlpineRail.cameraY(0f, 330f, z + 140f, 344.4f)
        val approach = AlpineRail.cameraY(0f, 330f, z + 60f, 344.4f)
        val inside = AlpineRail.cameraY(0f, 330f, z, 344.4f)
        assertTrue(outside == 344.4f && approach < outside && inside < approach)
        assertTrue(AlpineRail.opening(0f, inside, 1f))
        assertEquals(362f, AlpineRail.cameraY(0f, 358f, z, 362f), .001f)
    }

    @Test fun droneHitsActualTrainAndNotAnEmptyTrack() {
        fun fly(x: Float, y: Float): CrashReason? {
            val f = FlightModel(w, AircraftType.DRONE)
            f.placeInAir(x, y, z + 42f, 0f, f.type.cruise)
            repeat(90) { f.update(1f / 60f, 0f, 0f) }
            return f.crashReason
        }
        val train = AlpineRail.trainX(1f)
        assertEquals(CrashReason.TRAIN, fly(train, 356f))
        assertNull(fly(train, 359f))
        assertNull(fly(train + 50f, 356f))
        assertEquals(CrashReason.BRIDGE, fly(0f, 343f))
        assertEquals(CrashReason.BRIDGE, fly(66f, 290f))
    }
}
