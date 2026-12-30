package app.letadlo

import android.content.Context
import app.letadlo.game.Achievements
import app.letadlo.game.AircraftType
import app.letadlo.game.FlightStats
import app.letadlo.game.MapType
import app.letadlo.game.Medals
import app.letadlo.game.Totals

/** Rekordy (nejdelší let) a nastavení uložené v telefonu. */
object Records {
    private const val PREFS = "letadlo"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun bestTime(c: Context, map: MapType): Float = prefs(c).getFloat("best_time_${map.name}", 0f)

    fun bestDistance(c: Context, map: MapType): Float = prefs(c).getFloat("best_dist_${map.name}", 0f)

    /** Uloží výsledek; vrátí true, pokud jde o nový rekord v délce letu. */
    fun submit(c: Context, map: MapType, airTime: Float, distance: Float): Boolean {
        if (airTime < 1f) return false
        val p = prefs(c)
        val e = p.edit()
        var record = false
        if (airTime > bestTime(c, map)) {
            e.putFloat("best_time_${map.name}", airTime)
            record = true
        }
        if (distance > bestDistance(c, map)) e.putFloat("best_dist_${map.name}", distance)
        e.apply()
        return record
    }

    fun sound(c: Context): Boolean = prefs(c).getBoolean("sound", true)

    fun setSound(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("sound", v).apply()
    }

    fun bestScore(c: Context, map: MapType, a: AircraftType): Int = prefs(c).getInt("score_${map.name}_${a.name}", 0)

    /** Uloží skóre; vrátí true, pokud je to nový rekord pro mapu a letadlo. */
    fun submitScore(c: Context, map: MapType, a: AircraftType, score: Int): Boolean {
        if (score <= bestScore(c, map, a)) return false
        prefs(c).edit().putInt("score_${map.name}_${a.name}", score).apply()
        return true
    }

    fun aircraft(c: Context): AircraftType = AircraftType.fromName(prefs(c).getString("aircraft", null))

    fun setAircraft(c: Context, t: AircraftType) {
        prefs(c).edit().putString("aircraft", t.name).apply()
    }

    fun map(c: Context): MapType = MapType.fromName(prefs(c).getString("map", MapType.MOUNTAINS.name))

    fun setMap(c: Context, map: MapType) {
        prefs(c).edit().putString("map", map.name).apply()
    }

    fun cockpit(c: Context): Boolean = prefs(c).getBoolean("cockpit", false)

    fun setCockpit(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("cockpit", v).apply()
    }

    fun sensitivity(c: Context): Int = prefs(c).getInt("sensitivity", TiltInput.DEFAULT_SENSITIVITY)

    fun setSensitivity(c: Context, v: Int) {
        prefs(c).edit().putInt("sensitivity", v).apply()
    }

    fun canyonAssist(c: Context): Boolean = prefs(c).getBoolean("canyon_assist", true)

    fun setCanyonAssist(c: Context, enabled: Boolean) {
        prefs(c).edit().putBoolean("canyon_assist", enabled).apply()
    }

    /** Krátké zavibrování při úspěchu a havárii. */
    fun vibrate(c: Context): Boolean = prefs(c).getBoolean("vibrate", true)

    fun setVibrate(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("vibrate", v).apply()
    }

    /** Karta s ovládáním konkrétního letadla se ukáže při jeho prvním letu. */
    fun aircraftIntroSeen(c: Context, a: AircraftType): Boolean = prefs(c).getBoolean("intro_${a.name}", false)

    fun setAircraftIntroSeen(c: Context, a: AircraftType) {
        prefs(c).edit().putBoolean("intro_${a.name}", true).apply()
    }

    // ---------------------------------------------------------------- statistiky a úspěchy

    fun totals(c: Context): Totals {
        val p = prefs(c)
        return Totals(
            flights = p.getInt("t_flights", 0),
            airTime = p.getFloat("t_air", 0f),
            distance = p.getFloat("t_dist", 0f),
            score = p.getLong("t_score", 0L),
            rings = p.getInt("t_rings", 0),
            targets = p.getInt("t_targets", 0),
            rescues = p.getInt("t_rescues", 0),
            landings = p.getInt("t_landings", 0),
            gates = p.getInt("t_gates", 0),
            aerobatics = p.getInt("t_aero", 0),
            closeCalls = p.getInt("t_close", 0),
            topSpeed = p.getFloat("t_top", 0f),
            bestCombo = p.getInt("t_combo", 1),
            aircraftMask = p.getInt("t_mask", 0),
        )
    }

    /** Připočte let ke statistikám a vrátí nové součty. */
    fun addFlight(c: Context, f: FlightStats): Totals {
        val t = totals(c)
        t.add(f)
        prefs(c).edit()
            .putInt("t_flights", t.flights).putFloat("t_air", t.airTime).putFloat("t_dist", t.distance)
            .putLong("t_score", t.score).putInt("t_rings", t.rings).putInt("t_targets", t.targets)
            .putInt("t_rescues", t.rescues).putInt("t_landings", t.landings).putInt("t_gates", t.gates)
            .putInt("t_aero", t.aerobatics).putInt("t_close", t.closeCalls).putFloat("t_top", t.topSpeed)
            .putInt("t_combo", t.bestCombo).putInt("t_mask", t.aircraftMask)
            .apply()
        return t
    }

    /** Připočte skončený let do statistik a vrátí nově získané úspěchy. */
    fun recordFlight(c: Context, f: FlightStats): List<Achievements.Def> {
        keepOpenFlight(c, null)
        if (!f.tookOff) return emptyList()
        val fresh = Achievements.newlyUnlocked(addFlight(c, f), f, Medals.medal(f.aircraft, f.score), achievements(c))
        unlock(c, fresh.map { it.id })
        return fresh
    }

    /** Kolik letů běží v tomto procesu. Jejich rozdělaný let se nesmí připočíst podruhé. */
    var liveFlights = 0

    /** Uloží rozdělaný let pro případ, že systém aplikaci v pauze ukončí (null = už je započtený). */
    fun keepOpenFlight(c: Context, f: FlightStats?) {
        prefs(c).edit().putString("open_flight", f?.encode()).apply()
    }

    /** Připočte let, který minule přerušilo ukončení aplikace. */
    fun finishInterrupted(c: Context): List<Achievements.Def> {
        if (liveFlights > 0) return emptyList()
        val text = prefs(c).getString("open_flight", null) ?: return emptyList()
        val flight = FlightStats.decode(text)
        if (flight == null) keepOpenFlight(c, null)
        return flight?.let { recordFlight(c, it) } ?: emptyList()
    }

    fun achievements(c: Context): Set<String> = prefs(c).getStringSet("achievements", null)?.toSet() ?: emptySet()

    fun unlock(c: Context, ids: Collection<String>) {
        if (ids.isEmpty()) return
        prefs(c).edit().putStringSet("achievements", HashSet(achievements(c) + ids)).apply()
    }

    /** Nejrychlejší úsek 10 bran dronem na mapě (s, 0 = žádný). */
    fun bestLap(c: Context, map: MapType): Float = prefs(c).getFloat("lap_${map.name}", 0f)

    fun submitLap(c: Context, map: MapType, seconds: Float) {
        if (seconds <= 0f) return
        val best = bestLap(c, map)
        if (best == 0f || seconds < best) prefs(c).edit().putFloat("lap_${map.name}", seconds).apply()
    }

    /** Návod i karty letadel se při dalším letu ukážou znovu. */
    fun resetTutorials(c: Context) {
        val e = prefs(c).edit().putBoolean("tutorial_seen", false)
        for (a in AircraftType.entries) e.putBoolean("intro_${a.name}", false)
        e.apply()
    }

    /** Návod k ovládání se ukáže jen při úplně prvním letu. */
    fun tutorialSeen(c: Context): Boolean = prefs(c).getBoolean("tutorial_seen", false)

    fun setTutorialSeen(c: Context) {
        prefs(c).edit().putBoolean("tutorial_seen", true).apply()
    }

    fun invertPitch(c: Context): Boolean = prefs(c).getBoolean("invert_pitch", false)

    fun setInvertPitch(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("invert_pitch", v).apply()
    }
}
