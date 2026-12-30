package app.letadlo.game

/** Obě stanice a průběžná lana se kreslí jedním voláním. */
internal object CableMesh {
    val red = CableCar.mesh(true)
    val yellow = CableCar.mesh(false)

    fun build(): MeshData = MeshBuilder(3500, 9000).apply {
        CableStation.add(this, Cableway.WEST, Cableway.height(Cableway.WEST), Cableway.Z, false)
        CableStation.add(this, Cableway.EAST, Cableway.height(Cableway.EAST), Cableway.Z, true)
        wire(-1)
        wire(1)
        wire(0)
    }.build()

    private fun MeshBuilder.wire(side: Int) {
        val z = Cableway.Z + side * Cableway.OFFSET
        val signal = side == 0
        val r = if (signal) .12f else .16f
        val n = 5 * Cableway.MARKERS
        // Výstražné koule na horním laně ukazují průvěs i proti skále.
        if (signal) for (i in 1 until Cableway.MARKERS) {
            val x = Cableway.WEST + (Cableway.EAST - Cableway.WEST) * i / Cableway.MARKERS
            val y = Cableway.height(x) + Cableway.SIGNAL
            if (i % 2 == 0) blob(x, y, z, .85f, .9f, 8, 1f, .19f, .03f)
            else blob(x, y, z, .85f, .9f, 8, .97f, .93f, .82f)
        }
        var previous = 0
        for (i in 0..n) {
            val x = Cableway.WEST + (Cableway.EAST - Cableway.WEST) * i / n
            val y = Cableway.height(x) + if (signal) Cableway.SIGNAL else 0f
            val start = vertex(x, y, z + r, 0f, 0f, 1f, .09f, .115f, .14f)
            vertex(x, y + r, z, -.3f, .954f, 0f, .24f, .27f, .31f)
            vertex(x, y, z - r, 0f, 0f, -1f, .09f, .115f, .14f)
            vertex(x, y - r, z, .3f, -.954f, 0f, .065f, .078f, .10f)
            if (i != 0) for (a in 0..3) {
                val b = (a + 1) % 4
                tri(previous + a, start + a, start + b)
                tri(previous + a, start + b, previous + b)
            }
            previous = start
        }
    }
}
