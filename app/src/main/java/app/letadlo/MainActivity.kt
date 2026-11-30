package app.letadlo

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.util.TypedValue
import android.view.Gravity
import android.widget.CheckBox
import android.widget.GridLayout
import android.widget.SeekBar
import android.widget.TextView
import app.letadlo.game.Achievements
import app.letadlo.game.AircraftType
import app.letadlo.game.MapType
import app.letadlo.game.Medals
import java.util.Locale

class MainActivity : Activity() {

    private val chips = ArrayList<TextView>()
    private lateinit var invert: CheckBox
    private lateinit var sens: SeekBar
    private lateinit var sensLabel: TextView
    private var selected = AircraftType.SPORT
    /** Čas posledního spuštění letu – dvojí klepnutí nesmí otevřít dvě hry naráz. */
    private var launchedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<View>(R.id.menuContent).applySafeInsets()

        selected = Records.aircraft(this)
        // letadla v mřížce 4 + 3 – žádné vodorovné posouvání
        val grid = findViewById<GridLayout>(R.id.aircraftGrid)
        val dp = resources.displayMetrics.density
        for (t in AircraftType.entries) {
            val chip = TextView(this).apply {
                text = "${t.emoji} ${t.title}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding((6 * dp).toInt(), (7 * dp).toInt(), (6 * dp).toInt(), (7 * dp).toInt())
                setBackgroundResource(R.drawable.chip_bg)
                isClickable = true
                isFocusable = true
                tag = t
                setOnClickListener {
                    selected = t
                    Records.setAircraft(this@MainActivity, t)
                    refreshChips()
                    refreshRecords()
                }
            }
            val lp = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
            )
            lp.width = 0
            val m = (3 * dp).toInt()
            lp.setMargins(m, m, m, m)
            grid.addView(chip, lp)
            chips.add(chip)
        }
        refreshChips()

        bind(R.id.cardMountains, MapType.MOUNTAINS)
        bind(R.id.cardCity, MapType.CITY)
        bind(R.id.cardCountryside, MapType.COUNTRYSIDE)

        invert = findViewById(R.id.invertPitch)
        invert.isChecked = Records.invertPitch(this)
        invert.setOnCheckedChangeListener { _, checked -> Records.setInvertPitch(this, checked) }

        sensLabel = findViewById(R.id.sensitivityLabel)
        sens = findViewById(R.id.sensitivity)
        sens.max = 10
        sens.progress = Records.sensitivity(this)
        showSensitivity(sensLabel, sens.progress)
        sens.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                Records.setSensitivity(this@MainActivity, value)
                showSensitivity(sensLabel, value)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        val sound = findViewById<CheckBox>(R.id.sound)
        sound.isChecked = Records.sound(this)
        sound.setOnCheckedChangeListener { _, checked -> Records.setSound(this, checked) }

        findViewById<View>(R.id.btnHelp).setOnClickListener { showHelp() }
        findViewById<View>(R.id.btnStats).setOnClickListener { showStats() }

        val vibrate = findViewById<CheckBox>(R.id.vibrate)
        vibrate.isChecked = Records.vibrate(this)
        vibrate.setOnCheckedChangeListener { _, checked -> Records.setVibrate(this, checked) }

        // na nízkém displeji nebo s velkým písmem se z karet map vynechají popisky (a případně ikony)
        val cards = findViewById<ViewGroup>(R.id.mapCards)
        cards.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) cards.post { fitCards(cards) }
        }
    }

    override fun onResume() {
        super.onResume()
        launchedAt = 0L
        // citlivost a výškovka se mohly změnit v pauze během letu
        sens.progress = Records.sensitivity(this)
        showSensitivity(sensLabel, sens.progress)
        invert.isChecked = Records.invertPitch(this)
        refreshRecords()
    }

    private fun fitCards(row: ViewGroup) {
        val cards = (0 until row.childCount).map { row.getChildAt(it) as ViewGroup }
        if (cards.isEmpty() || cards[0].height <= 0) return
        for (c in cards) for (tag in arrayOf("emoji", "desc")) c.findViewWithTag<View>(tag)?.visibility = View.VISIBLE
        for (tag in arrayOf("desc", "emoji")) {
            if (cards.all { contentHeight(it) <= it.height - it.paddingTop - it.paddingBottom }) return
            for (c in cards) c.findViewWithTag<View>(tag)?.visibility = View.GONE
        }
    }

    private fun contentHeight(card: ViewGroup): Int {
        var h = 0
        val w = View.MeasureSpec.makeMeasureSpec(card.width, View.MeasureSpec.AT_MOST)
        val free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        for (i in 0 until card.childCount) {
            val v = card.getChildAt(i)
            if (v.visibility == View.GONE) continue
            v.measure(w, free)
            val lp = v.layoutParams as? ViewGroup.MarginLayoutParams
            h += v.measuredHeight + (lp?.topMargin ?: 0) + (lp?.bottomMargin ?: 0)
        }
        return h
    }

    private fun refreshRecords() {
        showRecord(R.id.recordMountains, MapType.MOUNTAINS)
        showRecord(R.id.recordCity, MapType.CITY)
        showRecord(R.id.recordCountryside, MapType.COUNTRYSIDE)
    }

    private fun showSensitivity(label: TextView, value: Int) {
        label.text = String.format(Locale.ROOT, "%d · %.0f°", value, TiltInput.fullRollDeg(value))
    }

    private fun refreshChips() {
        for (c in chips) {
            val on = c.tag == selected
            c.isSelected = on
            c.setTextColor(if (on) 0xFF0E2238.toInt() else 0xFFFFFFFF.toInt())
        }
        // pod letadly krátce, co vybrané letadlo umí (na vlastním řádku, ať se vejde celé)
        findViewById<TextView>(R.id.aircraftBlurb).text = "${selected.emoji} ${selected.title}: ${blurb(selected)}"
    }

    private fun blurb(t: AircraftType): String = when (t) {
        AircraftType.SPORT -> "klidné, kruhy nízko a kouř"
        AircraftType.FIGHTER -> "rychlá, rakety a zvuková bariéra"
        AircraftType.AIRLINER -> "trasa a hodnocené přistání"
        AircraftType.HELICOPTER -> "záchrana zraněných"
        AircraftType.BOMBER -> "bomby na továrny a radary"
        AircraftType.AIRSHIP -> "pára, kola a piráti"
        AircraftType.DRONE -> "závod neonovými branami"
    }

    private fun bind(id: Int, map: MapType) {
        findViewById<View>(id).setOnClickListener {
            val now = SystemClock.elapsedRealtime()
            if (now - launchedAt < 1500L) return@setOnClickListener
            launchedAt = now
            startActivity(
                Intent(this, GameActivity::class.java)
                    .putExtra(GameActivity.EXTRA_MAP, map.name)
                    .putExtra(GameActivity.EXTRA_AIRCRAFT, selected.name)
            )
        }
    }

    /** Přehled ovládání a úkolů všech letadel; návod jde zapnout i znovu do hry. */
    private fun showHelp() {
        val text = listOf(
            "Telefon drž na šířku jako volant.",
            "• Natočení do strany = zatáčení, horní hrana k sobě = stoupání.",
            "• Za plnou výchylkou: výkrut a looping (tečka v umělém horizontu zoranžoví).",
            "• Při odpočtu se uloží poloha telefonu jako rovný let, znovu ji nastavíš dvojím ťuknutím.",
            "• ⏸ nebo zpět = pauza – tam jde měnit i citlivost a obrácená výškovka.",
            "• Tlačítko pohledu vpravo dole: ťuknutí = zvenku / z kabiny, podržení = filmový průlet.",
            "• Ťuknutí na mapu ji přiblíží / oddálí, šipka u středu obrazovky ukazuje k cíli.",
            "",
            "🛩️ Sportovní – kruhy nízko nad zemí, akrobatický kouř",
            "⚡ Stíhačka – kruhy, balony a pozemní cíle pro rakety",
            "✈️ Dopravní – trasa, koridor a přistání (PAPI: 2 bílá + 2 červená)",
            "🚁 Vrtulník – záchrana zraněných do nemocnice na letišti",
            "💣 Bombardér – továrny, sklady a radary",
            "⚙️ Vzducholoď – ozubená kola a pirátské vzducholodě",
            "🎥 FPV dron – závod neonovými branami",
        ).joinToString("\n")
        android.app.AlertDialog.Builder(this)
            .setTitle("Jak se létá")
            .setMessage(text)
            .setPositiveButton("Rozumím", null)
            .setNeutralButton("Návod i ve hře") { _, _ -> Records.resetTutorials(this) }
            .show()
    }

    /** Souhrn všech letů a seznam úspěchů (odemčené ✅, zbývající ⬜). */
    private fun showStats() {
        val t = Records.totals(this)
        val got = Records.achievements(this)
        val hours = (t.airTime / 3600f).toInt()
        val minutes = ((t.airTime % 3600f) / 60f).toInt()
        val lines = ArrayList<String>()
        lines += String.format(Locale.ROOT, "Letů: %d  ·  ve vzduchu %d h %d min", t.flights, hours, minutes)
        lines += String.format(Locale.ROOT, "Uletěno %s km  ·  body celkem %,d", formatKm(t.distance), t.score).replace(',', ' ')
        lines += String.format(Locale.ROOT, "Nejvyšší rychlost %d km/h  ·  nejvyšší kombo ×%d", (t.topSpeed * 3.6f).toInt(), t.bestCombo)
        lines += "Kruhy ${t.rings} · cíle ${t.targets} · záchrany ${t.rescues} · přistání ${t.landings}"
        lines += "Brány ${t.gates} · akrobacie ${t.aerobatics} · těsné průlety ${t.closeCalls}"
        lines += ""
        lines += "Úspěchy ${got.size} / ${Achievements.ALL.size}:"
        for (a in Achievements.ALL) {
            lines += (if (a.id in got) "✅ ${a.icon} " else "⬜ ") + "${a.title} – ${a.desc}"
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Statistiky a úspěchy")
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton("Zavřít", null)
            .show()
    }

    private fun formatKm(m: Float): String = String.format(Locale.ROOT, "%.1f", m / 1000f).replace('.', ',')

    private fun showRecord(id: Int, map: MapType) {
        val best = Records.bestScore(this, map, selected)
        // medaile za rekord (jinak ikona letadla)
        val icon = Medals.emoji(Medals.medal(selected, best)).ifEmpty { selected.emoji }
        findViewById<TextView>(id).text = if (best <= 0) {
            "${selected.emoji} zatím bez skóre"
        } else {
            String.format(Locale.ROOT, "%s rekord %,d", icon, best).replace(',', ' ')
        }
    }
}
