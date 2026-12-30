package app.letadlo.game

import kotlin.math.atan2
import org.junit.Assert.*
import org.junit.Test

class RescueCameraTest {
    @Test fun landingSiteAndHelicopterStayInViewEvenAboveTheRoof() {
        val w = World(MapType.CITY)
        val f = FlightModel(w, AircraftType.HELICOPTER)
        val goal = Goal(GoalKind.PICKUP, 0f, 220f, 0f, 9f)
        for (height in listOf(4f, 15f, 30f, 55f, 88f)) {
            val rc = RescueCamera()
            f.placeInAir(0f, goal.y + height, 0f, 0f, 0f)
            f.hoverAssist = 1f
            repeat(120) { rc.update(1f / 60f, f, goal, 0f) }
            assertTrue(rc.blend > 0.99f)
            val aim = atan2(rc.lift + rc.down, rc.back)
            assertTrue(aim - atan2(rc.lift, rc.back) < FlightModel.rad(15f))
            assertTrue(atan2(rc.lift + height, rc.back) - aim < FlightModel.rad(18f))
            rc.update(1f / 60f, f, null, 0f)
            assertTrue(rc.blend in 0.95f..0.99f)
            repeat(40) { rc.update(1f / 60f, f, goal, 1f) }
            assertTrue(rc.blend < 0.01f)
            rc.reset()
            assertEquals(0f, rc.blend, 0f)
        }
    }

    @Test fun doNotLookDownDuringFastOrDistantFlyBy() {
        val f = FlightModel(World(MapType.COUNTRYSIDE), AircraftType.HELICOPTER)
        val goal = Goal(GoalKind.PICKUP, 0f, 150f, 0f, 9f)
        val rc = RescueCamera()
        for ((x, speed) in listOf(0f to 74f, 300f to 0f)) {
            f.placeInAir(x, 180f, 0f, 0f, speed)
            f.hoverAssist = 1f
            repeat(60) { rc.update(1f / 60f, f, goal, 0f) }
            assertEquals(0f, rc.blend, 0f)
        }
    }

    @Test fun winchReachesTheAircraftEvenWhenThePilotStopsOffCentre() {
        val w = World(MapType.CITY)
        val f = FlightModel(w, AircraftType.HELICOPTER)
        val pose = WinchPose()
        f.placeInAir(4f, 178f, -6f, 0f, 0f)
        for (kind in listOf(GoalKind.PICKUP, GoalKind.DROPOFF)) {
            val g = Goal(kind, 0f, 160f, 0f, 9f)
            val start = if (kind == GoalKind.PICKUP) 0f else 1f
            pose.update(g, f, start)
            assertEquals(0f, pose.x, 0f)
            assertEquals(0f, pose.z, 0f)
            assertTrue(pose.y in 160f..160.21f)
            pose.update(g, f, 0.5f)
            assertTrue(pose.x in 1.5f..2.5f && pose.z in -3.5f..-2.5f)
            assertTrue(pose.y in 166f..169f)
            pose.update(g, f, 1f - start)
            assertEquals(f.x, pose.x, 0f)
            assertEquals(f.z, pose.z, 0f)
            assertEquals(f.y - f.gearHeight - 1.8f, pose.y, 0.01f)
        }
    }
}
