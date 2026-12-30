package app.letadlo.game

/** Záchytné lano a tlakový katapult. Sdílí šum motoru (±0,5) a vzorkování 22 050 Hz. */
internal class DeckSound {
    private var lastSpeed = 0.0
    private var armed = false
    private var caught = false
    private var firing = false
    private var hit = 0.0
    private var clang = 0.0
    private var hammer = 0.0
    private var tension = 0.0
    private var tensionTarget = 0.0
    private var cable = 0.0
    private var vibration = 0.0
    private var rate = .12
    private var rateTarget = .12
    private var burst = 0.0
    private var valve = 0.0
    private var valveTarget = 0.0
    private var air = 0.0
    private var body = 0.0
    private var bass = 0.0

    /** Jednou na blok, rychlost v m/s. Po zastavení běží jen krátké dozvuky. */
    fun prepare(speed: Double, arresting: Boolean, launching: Boolean): Boolean {
        val v = if (speed.isFinite()) speed.coerceIn(0.0, 110.0) else 0.0
        // Po dosednutí kola chvíli jedou volně. Teprve první pokles rychlosti značí záběr háku.
        if (!arresting || launching || v == 0.0) {
            armed = false
            caught = false
        } else if (!caught) {
            if (armed && lastSpeed - v > .02) {
                caught = true
                // Ráz působí na rychlost kmitání. Hlasitost úderu nezávisí jen na náhodném šumu.
                hammer += .96
                hit = .45
            } else if (v >= 60.0) armed = true
        }
        lastSpeed = v
        tensionTarget = if (caught) (v / 48.0).coerceAtMost(1.0) else 0.0
        if (caught) rateTarget = .12 + .10 * (1.0 - v / 110.0)

        // Po návratu z pauzy v půli rozjezdu už ventil podruhé nebouchne.
        if (launching && !firing) burst = if (v < 12.0) 1.0 else 0.0
        firing = launching
        valveTarget = if (launching) .68 + .32 * (v / 96.0).coerceAtMost(1.0) else 0.0
        return firing || caught || tension + hit + valve > .0001
    }

    fun sample(noise: Double): Double {
        // Krátký kovový úder a hlubší drnčení lana. S napínáním roste frekvence, síla klesá.
        hammer += .36 * (noise * hit - clang) - .006 * hammer
        clang += .36 * hammer
        hit *= .988
        tension += (tensionTarget - tension) * .0014
        rate += (rateTarget - rate) * .0014
        vibration += rate * (noise * tension - cable) - .016 * vibration
        cable += rate * vibration

        // Tlakový čelní ráz rychle odezní, syčení narůstá až do odlepení od paluby.
        valve += (valveTarget - valve) * (if (firing) .005 else .0015)
        burst *= .99972
        air += (noise - air) * .66
        body += (air - body) * .105
        bass += (body - bass) * .023
        val steam = (body - bass) * (.24 + 1.30 * burst) + (air - body) * (.15 + .10 * burst)
        return (.115 * clang + .075 * cable + valve * steam).coerceIn(-.36, .36)
    }
}
