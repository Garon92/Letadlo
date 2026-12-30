package app.letadlo.game

import kotlin.math.abs
import kotlin.math.min

/** Nízký průlet v mixu 22 050 Hz. Využívá stejný bílý šum jako vítr v EngineSound. */
internal class SurfaceRush(type: AircraftType) {
    private val fast = type.cruise.toDouble().coerceIn(40.0, 155.0)
    private var groundTarget = 0.0
    private var sprayTarget = 0.0
    private var ground = 0.0
    private var spray = 0.0
    private var rumble = 0.0
    private var bass = 0.0
    private var gust = 0.0
    private var foam = 0.0
    private var foamLow = 0.0

    /** Jednou na blok. Ve výšce po doznění obou vrstev zcela přeskočíme výpočty. */
    fun prepare(speed: Double, height: Float, splash: Float): Boolean {
        val pace = ((speed - 6.0) / (fast - 6.0)).coerceIn(0.0, 1.0)
        // Při vyšší rychlosti se blízká zem ozve dříve, u dronu až v posledních metrech.
        val reach = min(75.0, 6.0 + speed * 0.32)
        val close = (1.0 - height / reach).coerceIn(0.0, 1.0)
        groundTarget = 0.19 * pace * close * close * (3.0 - 2.0 * close)
        sprayTarget = if (close > 0 && splash > 0f) {
            0.12 * min(1f, splash) * ((speed - 3.0) / 22.0).coerceIn(0.0, 1.0)
        } else 0.0
        return groundTarget + sprayTarget > 0.0 || ground + spray > 0.00001
    }

    fun sample(noise: Double): Double {
        // Náběh cca 42 ms, delší doznění při přeletu břehu. Bez schodů mezi hodnotami z HUD.
        ground += (groundTarget - ground) * 0.00085
        spray += (sprayTarget - spray) * if (sprayTarget > spray) 0.0011 else 0.00048
        rumble += (noise - rumble) * 0.15
        bass += (rumble - bass) * 0.04
        gust += (noise - gust) * 0.0015
        val pressure = (rumble - bass) * ground * (0.79 + min(0.55, abs(gust) * 34.0))
        // Nepravidelné spršky v jasnějším pásmu. Bez samostatného tónu či oscilátoru.
        foam += (noise - foam) * 0.68
        foamLow += (foam - foamLow) * 0.39
        return pressure + (foam - foamLow) * spray * (0.57 + min(1.0, abs(bass) * 14.0))
    }
}
