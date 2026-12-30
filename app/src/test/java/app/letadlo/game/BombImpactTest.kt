package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class BombImpactTest {
    /** Od předpovědi po výbuch se nesmí změnit stav světa ani poloha při shozu. */
    private fun release(f: FlightModel, combat: Combat, fps: Int = 60): Blast {
        val marker = FloatArray(3)
        assertTrue(combat.predictBombImpact(f, marker))
        assertTrue(combat.bombs.isEmpty() && combat.blasts.isEmpty())
        combat.dropBomb(f)
        repeat(5 * fps) {
            combat.update(1f / fps, f, Weapon.NONE)
            if (combat.blasts.isNotEmpty()) {
                val hit = combat.blasts.single()
                val tolerance = if (fps == 60) 0.001f else 4f
                assertEquals(hit.x, marker[0], tolerance)
                assertEquals(hit.y, marker[1], tolerance)
                assertEquals(hit.z, marker[2], tolerance)
                return hit
            }
        }
        error("Bomba nedopadla")
    }

    @Test
    fun cueUsesSameRadiusAndHeightAsScoring() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.BOMBER)
        f.placeInAir(0f, w.airportHeight + 305f, 900f, 0f, 100f)
        for (dz in listOf(0f, 87f, 91f)) {
            val m = Missions(w, f.type)
            val target = Goal(GoalKind.GROUND_TARGET, 0f, w.airportHeight, 0f, 20f, TargetStyle.FACTORY)
            m.goals.add(target)
            val impact = floatArrayOf(0f, target.y, target.z + dz)
            val predicted = m.bombOnTarget(impact)
            assertEquals(dz < 90f, predicted)
            val c = Combat(w, Life(w))
            c.recentExplosions.add(floatArrayOf(impact[0], impact[1], impact[2], Combat.BOMB_BLAST))
            m.update(1f / 60, f, c)
            assertEquals(predicted, target.dead)
            if (predicted) assertFalse(m.bombOnTarget(impact))
        }
    }

    @Test
    fun roofAndWallMatchAtDifferentFrameRates() {
        for (fps in listOf(30, 60)) {
            val w = World(MapType.CITY).apply { generateForQueries = false }
            val f = FlightModel(w, AircraftType.BOMBER)
            val hangar = w.airportBoxes.first()
            val z = (hangar.minZ + hangar.maxZ) * 0.5f
            val west = (-PI / 2).toFloat()
            f.placeInAir(85f, w.airportHeight + 45f, z, west, 85f)
            val roof = release(f, Combat(w, Life(w)), fps)
            assertEquals(hangar.top, roof.y, 1.1f)
            assertTrue(roof.x in hangar.minX..hangar.maxX)

            f.placeInAir(130f, w.airportHeight + 45f, z, west, 85f)
            val wall = release(f, Combat(w, Life(w)), fps)
            assertEquals(hangar.maxX, wall.x, 3f)
            assertTrue(wall.y > w.airportHeight && wall.y < hangar.top)
        }
    }

    @Test
    fun gapBetweenHangarsDoesNotCountAsAHitOrGenerateChunks() {
        val w = World(MapType.CITY).apply { generateForQueries = false }
        val f = FlightModel(w, AircraftType.BOMBER)
        f.placeInAir(85f, w.airportHeight + 45f, 435f, (-PI / 2).toFloat(), 85f)
        val ground = release(f, Combat(w, Life(w)))
        assertEquals(w.airportHeight, ground.y, 0.01f)
        assertFalse(w.hasContent(0, 0))
        assertFalse(w.hasContent(-1, 0))
    }

    @Test
    fun destroyedHighRiseNoLongerCatchesTheNextBomb() {
        val w = World(MapType.CITY).apply { generateForQueries = false }
        val chunk = w.content(World.chunkOf(World.CITY_X), World.chunkOf(World.CITY_Z))
        val tower = chunk.buildings.maxBy { it.top }
        val top = tower.top
        val x = (tower.minX + tower.maxX) * 0.5f
        val z = (tower.minZ + tower.maxZ) * 0.5f
        val f = FlightModel(w, AircraftType.BOMBER)
        f.placeInAir(x, top + 27.2f, z + 160f, 0f, 80f)
        val combat = Combat(w, Life(w))
        val roof = release(f, combat)
        assertEquals(top, roof.y, 1.1f)
        assertTrue(tower.destroyed)
        val next = FloatArray(3)
        assertTrue(combat.predictBombImpact(f, next))
        assertTrue(next[1] < roof.y - 3f)
    }
}
