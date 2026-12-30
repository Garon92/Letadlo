package app.letadlo.game

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Hák stíhačky a palubní mechanismy. Souřadnice ve společné dávce jsou světové. */
internal class CarrierRig {
    private val pose = FloatArray(9)
    private val hook = hookMesh()
    private val shuttle = shuttleMesh()
    private val clamp = MeshBuilder(48).apply {
        box(-.43f, .05f, -.61f, .43f, .36f, .61f, .11f, .15f, .2f,
            roofR = .39f, roofG = .48f, roofB = .54f, bottom = false)
        box(-.21f, .36f, -.49f, .21f, .46f, .49f, 1f, .62f, .06f, bottom = false)
    }.build()
    private val wire = MeshBuilder(24).apply {
        val steel = floatArrayOf(.83f, .9f, .96f)
        val dark = floatArrayOf(.12f, .17f, .24f)
        loftZ(arrayOf(floatArrayOf(0f, .12f, .12f, 0f), floatArrayOf(1f, .12f, .12f, 0f)),
            6, capFront = false, capBack = false) { _, a -> if (sin(a) > .3f) steel else dark }
    }.build()

    fun append(batch: DynamicBatch, f: FlightModel, gear: Float) {
        if (!f.deckRun || f.phase == FlightPhase.CRASHED) return
        val deck = f.onDeck
        if (deck && (!f.brake || f.speed == 0f)) {
            // Dvojice saní na lištách x = ±1,24 objímá příďové kolo. Při rotaci se kolo uvolní.
            batch.add(shuttle, Carrier.X, Carrier.DECK, f.z - 5.2f, 0f)
        }
        val drop = when {
            !deck -> gear.coerceIn(0f, 1f)
            f.brake -> 1f
            else -> 1f - World.smoothstep(0f, 24f, f.speed)
        }
        if (drop <= 0f) return

        // Tentýž počátek a rotace jako GameRenderer.bodyModel. Čep je ve spodní části trupu.
        Rot.ypr(-f.heading, f.pitch, -f.bank, pose)
        val x = f.x - .74f * pose[1] + 3f * pose[2]
        val y = f.y - .74f * pose[4] + 3f * pose[5]
        val z = f.z - .74f * pose[7] + 3f * pose[8]

        // Při dojezdu se rameno opírá o palubu i v náklonu. Za rovna je oko v z + 6 m,
        // stejně jako ve FlightModel.updateDeck. Nad palubou dorovnat plynule poslední metr.
        val near = if (deck) 1f else 1f - World.smoothstep(0f, 1f, f.y - f.gearHeight - Carrier.DECK)
        var angle = .346f
        if (near > 0f) {
            val reach = ARM * sqrt(pose[4] * pose[4] + pose[5] * pose[5]).coerceAtLeast(.01f)
            val rest = atan2(pose[5], pose[4]) + asin(((y - CABLE_Y) / reach).coerceIn(-1f, 1f))
            angle += near * (rest.coerceIn(0f, .72f) - angle)
        }
        val c = cos(angle * drop)
        val s = sin(angle * drop)
        for (i in 1..7 step 3) {
            val up = pose[i]
            val back = pose[i + 1]
            pose[i] = c * up + s * back
            pose[i + 1] = c * back - s * up
        }
        batch.addMatrix(hook, pose, x, y, z)

        if (!deck || !f.brake || f.speed <= 0f || !f.wireZ.isFinite()) return
        val anchorZ = Carrier.Z + f.wireZ
        val tipZ = z + ARM * pose[8]
        if (tipZ > anchorZ) return // příď už je za lanem, hák k němu teprve dojíždí
        val tipX = x + ARM * pose[2]
        pull(batch, tipX, tipZ, Carrier.X - 14.86f, anchorZ)
        pull(batch, tipX, tipZ, Carrier.X + 14.86f, anchorZ)
    }

    private fun pull(batch: DynamicBatch, x: Float, z: Float, anchorX: Float, anchorZ: Float) {
        batch.add(clamp, anchorX, Carrier.DECK, anchorZ, 0f)
        val dx = anchorX - x
        val dz = anchorZ - z
        val length = sqrt(dx * dx + dz * dz)
        if (length < .01f) return
        // Natahuje se pouze lokální +Z. Otevřený šestiboký profil má normály výhradně v XY.
        pose[0] = dz / length; pose[1] = 0f; pose[2] = dx
        pose[3] = 0f; pose[4] = 1f; pose[5] = 0f
        pose[6] = -dx / length; pose[7] = 0f; pose[8] = dz
        batch.addMatrix(wire, pose, x, CABLE_Y, z)
    }

    private fun hookMesh() = MeshBuilder(304).apply {
        val iron = floatArrayOf(.11f, .15f, .21f)
        val ivory = floatArrayOf(.94f, .96f, .96f)
        val steel = floatArrayOf(.52f, .65f, .76f)
        val gold = floatArrayOf(1f, .64f, .05f)
        box(-.23f, -.12f, -.18f, .23f, .23f, .22f, .18f, .24f, .31f)
        loftZ(arrayOf(
            floatArrayOf(.04f, .16f, .14f, 0f),
            floatArrayOf(.76f, .12f, .11f, 0f),
            floatArrayOf(1.25f, .116f, .106f, 0f),
            floatArrayOf(1.74f, .112f, .102f, 0f),
            floatArrayOf(2.23f, .108f, .098f, 0f),
            floatArrayOf(2.72f, .104f, .094f, 0f),
            floatArrayOf(3.02f, .14f, .13f, 0f),
            floatArrayOf(3.17f, .17f, .16f, -.03f)
        ), 6, capFront = false) { k, _ ->
            when (k) {
                1, 3 -> ivory
                2, 4 -> iron
                5 -> gold
                else -> steel
            }
        }
        // Spodní čelist se vrací pod lanem. Při pohledu od zádi je vidět žlutá špička.
        loftZ(arrayOf(
            floatArrayOf(3.06f, .13f, .09f, -.08f),
            floatArrayOf(ARM, .16f, .069f, -.146f),
            floatArrayOf(3.37f, .133f, .066f, -.124f),
            floatArrayOf(3.46f, .08f, .054f, -.035f)
        ), 6, capFront = false) { k, _ -> if (k >= 2) gold else iron }
    }.build()

    private fun shuttleMesh() = MeshBuilder(208).apply {
        box(-1.3f, .08f, -.94f, 1.3f, .24f, -.48f, .27f, .36f, .44f, bottom = false)
        for (s in -1..1 step 2) {
            val rail = s * 1.24f
            box(rail - .26f, .06f, -1.26f, rail + .26f, .32f, 1f, .77f, .34f, .04f,
                roofR = 1f, roofG = .7f, roofB = .09f, bottom = false)
            for (i in 0..1) {
                val z = .15f + .46f * i
                box(rail - .26f, .32f, z, rail + .26f, .34f, z + .22f, .1f, .14f, .2f, bottom = false)
            }
            val fork = s * .22f
            box(fork - .07f, .14f, -.63f, fork + .07f, .4f, .13f, .65f, .73f, .79f, bottom = false)
        }
    }.build()

    private companion object {
        const val ARM = 3.19f
        const val CABLE_Y = Carrier.DECK + .33f
    }
}
