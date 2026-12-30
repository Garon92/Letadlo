package app.letadlo

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.letadlo.game.Achievements
import app.letadlo.game.AircraftType
import app.letadlo.game.MapType
import app.letadlo.game.Medals
import app.letadlo.game.freeStartName
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private val planes = mutableMapOf<AircraftType, View>()
    private val maps = mutableMapOf<MapType, View>()
    private lateinit var aircraft: AircraftType
    private lateinit var map: MapType
    private var alternate = false
    private var launching = false
    private var dialog: MenuDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Po spuštění přímo z instalátoru by ikona hry otevřela druhé menu nad pozastaveným letem.
        if (!isTaskRoot && intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            finish()
            return
        }
        finishInterruptedFlight()
        setContentView(R.layout.activity_main)
        findViewById<View>(R.id.menuContent).applySafeInsets()
        window.hideSystemBars()
        aircraft = Records.aircraft(this)
        map = Records.map(this)
        alternate = savedInstanceState?.getBoolean(GameActivity.EXTRA_ALTERNATE) ?: false
        val grid = findViewById<LinearLayout>(R.id.aircraftGrid)
        for (type in AircraftType.entries) {
            val tile = layoutInflater.inflate(R.layout.aircraft_choice, grid, false)
            tile.findViewById<ImageView>(R.id.thumbnail).thumbnail(type.image, 4)
            tile.findViewById<TextView>(R.id.label).text = type.title
            tile.contentDescription = type.title
            tile.setOnClickListener { selectAircraft(type) }
            if (grid.childCount > 0) {
                val params = tile.layoutParams as LinearLayout.LayoutParams
                params.marginStart = resources.getDimensionPixelSize(R.dimen.menu_gap) * 2 / 3
            }
            grid.addView(tile)
            planes[type] = tile
        }
        val cards = findViewById<LinearLayout>(R.id.mapCards)
        for (area in MapType.entries) {
            val card = layoutInflater.inflate(R.layout.map_choice, cards, false)
            card.findViewById<ImageView>(R.id.mapImage).thumbnail(area.image, 2)
            card.findViewById<TextView>(R.id.mapTitle).text = area.title
            card.clipToOutline = true // v XML to platí až od Androidu 12
            card.setOnClickListener {
                if (map != area) {
                    map = area
                    alternate = false
                    Records.setMap(this, map)
                    updateMap()
                    updateFreeStart()
                }
            }
            cards.addView(card)
            maps[area] = card
        }

        findViewById<View>(R.id.previousAircraft).setOnClickListener { step(-1) }
        findViewById<View>(R.id.nextAircraft).setOnClickListener { step(1) }
        val image = findViewById<ImageView>(R.id.aircraftImage)
        val gesture = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent) = image.performClick()

            override fun onFling(start: MotionEvent?, end: MotionEvent, vx: Float, vy: Float): Boolean {
                if (start == null || abs(vx) <= abs(vy) || abs(end.x - start.x) < 32 * resources.displayMetrics.density) return false
                step(if (vx > 0) -1 else 1)
                return true
            }
        })
        image.setOnClickListener { step(1) }
        image.setOnTouchListener { _, event -> gesture.onTouchEvent(event) }
        findViewById<View>(R.id.btnSettings).setOnClickListener { openDialog { settings() } }
        findViewById<View>(R.id.btnStats).setOnClickListener { openDialog { stats() } }
        findViewById<View>(R.id.btnHelp).setOnClickListener { openDialog { help() } }
        findViewById<View>(R.id.freeStartChoice).setOnClickListener {
            alternate = !alternate
            updateFreeStart()
        }
        bindLaunch(R.id.btnLaunch, freeFlight = false)
        bindLaunch(R.id.btnFreeFlight, freeFlight = true)
        updateMap()
        updateAircraft()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(GameActivity.EXTRA_ALTERNATE, alternate)
    }

    private fun updateFreeStart() {
        val name = freeStartName(map, aircraft, alternate)
        val mode = getString(R.string.free_flight)
        val position = if (alternate) 2 else 1
        findViewById<TextView>(R.id.freeStartMode).text = "$mode  ·  $position/2"
        findViewById<TextView>(R.id.freeStartName).text = name
        findViewById<View>(R.id.freeStartChoice).contentDescription =
            "$mode, $name, místo $position ze 2. Klepnutím změníš místo startu."
        findViewById<View>(R.id.btnFreeFlight).contentDescription = "$mode, $name"
    }

    private fun bindLaunch(id: Int, freeFlight: Boolean) {
        val button = findViewById<Button>(id)
        // Na užších displejích se vedle sebe vejdou jen krátké popisky.
        val compact = resources.configuration.screenWidthDp < 760
        val icon = button.compoundDrawablesRelative[0]
        val density = resources.displayMetrics.density
        val size = ((if (compact) 21 else 26) * density).toInt()
        icon.setBounds(0, 0, size, size)
        if (compact) {
            val padding = ((resources.getDimensionPixelSize(R.dimen.menu_launch) - size - 18 * density) / 2).toInt()
            button.setPadding(0, padding, 0, padding)
            button.compoundDrawablePadding = 0
            button.setCompoundDrawablesRelative(null, icon, null, null)
        } else {
            button.setCompoundDrawablesRelative(icon, null, null, null)
        }
        button.setOnClickListener {
            if (launching) return@setOnClickListener
            launching = true
            startActivity(
                Intent(this, GameActivity::class.java)
                    .putExtra(GameActivity.EXTRA_MAP, map.name)
                    .putExtra(GameActivity.EXTRA_AIRCRAFT, aircraft.name)
                    .putExtra(GameActivity.EXTRA_FREE_FLIGHT, freeFlight)
                    .putExtra(GameActivity.EXTRA_ALTERNATE, freeFlight && alternate)
            )
        }
    }

    override fun onResume() {
        super.onResume()
        launching = false
        updateRecords()
    }

    /** Rychlé dvojí klepnutí nesmí otevřít dvě okna přes sebe. */
    private fun openDialog(show: MenuDialog.() -> Unit) {
        if (dialog?.isShowing != true) dialog = MenuDialog(this).apply(show)
    }

    // Při letu zůstává menu v paměti. V plném rozlišení držíme jen zvolený stroj a krajinu.
    private fun ImageView.thumbnail(image: Int, sample: Int) {
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        setImageBitmap(BitmapFactory.decodeResource(resources, image, options))
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.hideSystemBars()
    }

    private fun step(delta: Int) {
        val choices = AircraftType.entries
        selectAircraft(choices[(aircraft.ordinal + delta + choices.size) % choices.size])
    }

    private fun selectAircraft(type: AircraftType) {
        if (type == aircraft) return
        aircraft = type
        Records.setAircraft(this, type)
        updateAircraft()
        updateRecords()
        val image = findViewById<View>(R.id.aircraftImage)
        image.animate().cancel()
        image.translationX = -image.width * 0.06f
        image.alpha = 0.4f
        image.animate().translationX(0f).alpha(1f).setDuration(180).start()
    }

    private fun updateAircraft() {
        for ((type, tile) in planes) {
            tile.isSelected = type == aircraft
            val label = tile.findViewById<TextView>(R.id.label)
            label.setTextColor(getColor(if (tile.isSelected) R.color.accent else R.color.white))
            // Na velmi úzké dlaždici nechat jen model. Název je vždy i nad celou řadou.
            label.visibility = if (resources.configuration.screenWidthDp < 730) View.GONE else View.VISIBLE
        }
        findViewById<ImageView>(R.id.aircraftImage).setImageResource(aircraft.image)
        findViewById<TextView>(R.id.aircraftTitle).text = aircraft.title
        val speed = (aircraft.cruise * 0.36f).roundToInt() * 10
        findViewById<TextView>(R.id.aircraftSpeed).text = points(speed) + " km/h"
        findViewById<TextView>(R.id.aircraftBlurb).text = aircraft.mission
        updateFreeStart()
    }

    private fun updateMap() {
        findViewById<ImageView>(R.id.scenery).setImageResource(map.image)
        for ((area, card) in maps) {
            card.isSelected = area == map
            card.findViewById<View>(R.id.check).visibility = if (card.isSelected) View.VISIBLE else View.GONE
        }
    }

    private fun updateRecords() {
        for ((area, card) in maps) {
            val best = Records.bestScore(this, area, aircraft)
            val medal = Medals.medal(aircraft, best)
            val label = card.findViewById<TextView>(R.id.mapRecord)
            label.text = if (best == 0) area.description else {
                val prefix = if (medal == Medals.NONE) "Rekord" else Medals.emoji(medal)
                "$prefix ${points(best)}"
            }
            label.setTextColor(getColor(if (best == 0) R.color.white else R.color.accent))
            card.contentDescription = "${area.title}, ${label.text}"
        }
    }
}

/** Dopočítá let, který přerušilo ukončení aplikace, a ohlásí úspěchy z něj. */
internal fun Activity.finishInterruptedFlight() {
    val unlocked = Records.finishInterrupted(this)
    if (unlocked.isNotEmpty()) Toast.makeText(this, unlockedText(unlocked), Toast.LENGTH_LONG).show()
}

internal fun unlockedText(list: List<Achievements.Def>) =
    "🏅 Nový úspěch: " + list.joinToString(", ") { "${it.icon} ${it.title}" }

internal fun points(value: Number) = String.format(Locale.ROOT, "%,d", value).replace(',', ' ')

internal val AircraftType.image get() = when (this) {
    AircraftType.GLIDER -> R.drawable.plane_glider
    AircraftType.SPORT -> R.drawable.plane_sport
    AircraftType.FIGHTER -> R.drawable.plane_fighter
    AircraftType.AIRLINER -> R.drawable.plane_airliner
    AircraftType.HELICOPTER -> R.drawable.plane_helicopter
    AircraftType.BOMBER -> R.drawable.plane_bomber
    AircraftType.AIRSHIP -> R.drawable.plane_airship
    AircraftType.DRONE -> R.drawable.plane_drone
}

internal val AircraftType.mission get() = when (this) {
    AircraftType.GLIDER -> "Kruž s ptáky a nabírej výšku bez motoru."
    AircraftType.SPORT -> "Proleť zlatými kruhy a předveď akrobacii."
    AircraftType.FIGHTER -> "Proleť kruhy a zasáhni cíle na zemi i ve vzduchu."
    AircraftType.AIRLINER -> "Proleť čtyřmi body a hladce přistaň na dráze."
    AircraftType.HELICOPTER -> "Doprav zraněné do nemocnice na letišti."
    AircraftType.BOMBER -> "Znič továrny, sklady a radary."
    AircraftType.AIRSHIP -> "Sbírej ozubená kola a zastav piráty."
    AircraftType.DRONE -> "Proleť deset neonových bran na čas."
}

internal val MapType.image get() = when (this) {
    MapType.MOUNTAINS -> R.drawable.scene_mountains
    MapType.CANYONS -> R.drawable.scene_canyons
    MapType.CITY -> R.drawable.scene_city
    MapType.COUNTRYSIDE -> R.drawable.scene_countryside
    MapType.ISLANDS -> R.drawable.scene_islands
}

private val MapType.description get() = when (this) {
    MapType.MOUNTAINS -> "Zasněžené štíty"
    MapType.CANYONS -> "Řeka a skalní oblouky"
    MapType.CITY -> "Mezi mrakodrapy"
    MapType.COUNTRYSIDE -> "Pole, lesy a jezera"
    MapType.ISLANDS -> "Laguna a maják"
}
