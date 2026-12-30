package app.letadlo

import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.media.AudioManager
import android.util.TypedValue
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import app.letadlo.game.AircraftType
import app.letadlo.game.BalloonFestival
import app.letadlo.game.TrafficPass
import app.letadlo.game.ApproachCue
import app.letadlo.game.RiverCue
import app.letadlo.game.DeckCue
import app.letadlo.game.FighterCue
import app.letadlo.game.ScoopCue
import app.letadlo.game.FlightPhase
import app.letadlo.game.Fx
import app.letadlo.game.MapType
import app.letadlo.game.Medals
import app.letadlo.game.Popup
import app.letadlo.game.RunwaySound
import app.letadlo.gl.FlightResult
import app.letadlo.gl.GameRenderer
import app.letadlo.gl.HudState
import java.util.Locale
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

class GameActivity : Activity(), GameRenderer.Listener {

    companion object {
        const val EXTRA_MAP = "map"
        const val EXTRA_FREE_FLIGHT = "freeFlight"
        const val EXTRA_ALTERNATE = "alternate"
        const val EXTRA_AIRCRAFT = "aircraft"

        private const val COUNT_STEP_MS = 650L
        /** Tlačítka na konci letu reagují až chvíli po zobrazení (ať je omylem nezmáčkne prst, co ještě střílel). */
        private const val CRASH_BUTTON_DELAY_MS = 700L
    }

    /** Co právě překrývá hru. */
    private enum class Overlay { NONE, TUTORIAL, COUNTDOWN, PAUSED, CRASHED }

    private var overlay = Overlay.NONE
    private var freeFlight = false
    private var alternate = false
    private var knowsControls = false
    private var started = false
    private var resumed = false
    /** Letadlo právě narazilo a za chvíli se ukáže konec letu – teď už se nedá pauzovat. */
    private var crashing = false
    /** První snímek už je na obrazovce; odpočet může čekat, než se objeví. */
    private var firstFrame = false
    private var pendingCountdown = false
    private lateinit var pauseSettings: View
    private lateinit var btnPauseSettings: ImageView
    private var hintFlash = ""
    private var hintFlashUntil = 0L
    // vlastní rozpoznávání ťuknutí (po prstech)
    private val downTime = LongArray(32)
    private val downX = FloatArray(downTime.size)
    private val downY = FloatArray(downTime.size)
    private val downOnControl = BooleanArray(downTime.size)
    private var overlappingTaps = false
    private var tapSlop2 = 400f
    private var orbitPointer = -1
    private var lastTapTime = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f
    private var lastSkip = 0L

    /** Skryté varování: u letadel drží místo (nic neposouvá), u svislých strojů úplně zmizí. */
    private val warnHidden: Int get() = if (aircraft.vertical) View.GONE else View.INVISIBLE

    /** Tento let už je započtený do statistik (ať se nepočítá dvakrát). */
    private var flightRecorded = false

    /** Poslední „hratelný" pohled (bez filmového průletu). */
    private var normalView = 0
    /** Na obrazovce je karta konkrétního letadla (ne obecný návod). */
    private var introCard = false

    private lateinit var map: MapType
    private lateinit var aircraft: AircraftType
    private lateinit var freeCamera: FreeCameraView
    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: GameRenderer
    private lateinit var tilt: TiltInput
    private var sound: EngineSound? = null

    private lateinit var btnView: ImageView
    private lateinit var btnTime: ImageView
    private lateinit var fpvOverlay: FpvOverlayView
    private lateinit var btnPause: View
    private lateinit var btnFire: ImageView
    private lateinit var btnAirBrake: View
    private lateinit var steamBox: View
    private lateinit var miniMap: MiniMapView
    private lateinit var hudSpeed: TextView
    private lateinit var hudTakeoff: ProgressBar
    private lateinit var hudAgl: TextView
    private lateinit var hudAglLabel: TextView
    private lateinit var hudMap: TextView
    private lateinit var hudAlt: TextView
    private lateinit var hudTime: TextView
    private lateinit var hudScore: TextView
    private lateinit var hudCombo: ProgressBar
    private lateinit var hudObjective: TextView
    private lateinit var hudWarn: TextView
    private lateinit var hudLow: TextView
    private lateinit var hudPopup: TextView
    private var steamBar: ProgressBar? = null
    private enum class HintIcon { LIFT, TURN, BRAKE, REPLAY }
    private lateinit var hint: TextView
    private var hintIcon: HintIcon? = null
    private val takeoffCue by lazy { TakeoffCue(this) }
    private lateinit var attitude: AttitudeView
    private lateinit var countdownBox: View
    private lateinit var countdown: TextView
    private lateinit var countdownSub: TextView
    private lateinit var pausePanel: View
    private lateinit var pauseInfo: TextView
    private lateinit var tutorialPanel: View
    private lateinit var crashPanel: View
    private lateinit var crashReason: TextView
    private lateinit var crashStats: TextView
    private lateinit var crashRecord: TextView

    private val recentPopups = ArrayList<String>()
    private var seenLandings = 0
    private val handler = Handler(Looper.getMainLooper())
    private var countdownStep = 0
    private val countdownTick = Runnable { tickCountdown() }
    private val hidePopup = Runnable {
        hudPopup.animate().alpha(0f).setDuration(500).withEndAction { recentPopups.clear() }.start()
    }
    private val hideGo = Runnable { if (overlay == Overlay.NONE) countdownBox.visibility = View.GONE }
    private lateinit var btnRetry: Button
    private lateinit var btnAgain: Button
    private lateinit var btnMenu: Button
    private val enableCrashButtons = Runnable {
        btnRetry.isEnabled = true
        btnRetry.animate().alpha(1f).setDuration(150).start()
        btnAgain.isEnabled = true
        btnMenu.isEnabled = true
        btnAgain.animate().alpha(1f).setDuration(150).start()
        btnMenu.animate().alpha(1f).setDuration(150).start()
    }
    private var calibratedMessageUntil = 0L
    private var lastWarnBeep = 0L
    /** Rekord před tímto letem – podle něj se pozná nový rekord, i když se skóre průběžně ukládá. */
    private var bestBefore = 0
    private var vibrator: Vibrator? = null
    private var vibrate = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finishInterruptedFlight()
        Records.liveFlights++
        freeFlight = intent.getBooleanExtra(EXTRA_FREE_FLIGHT, false)
        knowsControls = Records.tutorialSeen(this)
        map = MapType.fromName(intent.getStringExtra(EXTRA_MAP))
        aircraft = AircraftType.fromName(intent.getStringExtra(EXTRA_AIRCRAFT))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // tlačítka hlasitosti ovládají zvuk hry i v pauze (ne vyzvánění)
        volumeControlStream = AudioManager.STREAM_MUSIC
        setContentView(R.layout.activity_game)
        findViewById<ImageView>(R.id.loadingCover).setImageResource(map.image)
        findViewById<View>(R.id.hudLayer).applySafeInsets()
        window.hideSystemBars()

        tilt = TiltInput(this)
        tilt.invertPitch = Records.invertPitch(this)
        tilt.sensitivity = Records.sensitivity(this)
        if (Records.sound(this)) sound = EngineSound(aircraft)
        vibrate = Records.vibrate(this)
        vibrator = findVibrator()
        if (!tilt.available) {
            Toast.makeText(this, "Tento telefon nemá senzor náklonu.", Toast.LENGTH_LONG).show()
        }
        bestBefore = Records.bestScore(this, map, aircraft)

        hudSpeed = findViewById(R.id.hudSpeed)
        hudTakeoff = findViewById(R.id.hudTakeoff)
        hudAgl = findViewById(R.id.hudAgl)
        hudAglLabel = findViewById(R.id.hudAglLabel)
        hudMap = findViewById(R.id.hudMap)
        hudAlt = findViewById(R.id.hudAlt)
        hudTime = findViewById(R.id.hudTime)
        hudScore = findViewById(R.id.hudScore)
        hudCombo = findViewById(R.id.hudCombo)
        hudObjective = findViewById(R.id.hudObjective)
        hudWarn = findViewById(R.id.hudWarn)
        // vrtulník, vzducholoď a dron varování nemají – nemusí mu držet místo
        if (aircraft.vertical) hudWarn.visibility = View.GONE
        hudLow = findViewById(R.id.hudLow)
        hudPopup = findViewById(R.id.hudPopup)
        hint = findViewById(R.id.hint)
        attitude = findViewById(R.id.attitude)
        // tečka v umělém horizontu ukazuje aktuální náklon telefonu
        attitude.input = tilt
        attitude.aerobatic = aircraft.rollRateDeg > 0f
        miniMap = findViewById(R.id.miniMap)
        miniMap.showAirport = freeFlight
        miniMap.showCarrier = map == MapType.ISLANDS
        miniMap.deckGuide = freeFlight && aircraft == AircraftType.FIGHTER
        countdownBox = findViewById(R.id.countdownBox)
        countdown = findViewById(R.id.countdown)
        countdownSub = findViewById(R.id.countdownSub)
        // Rámeček s výškou podle textu umí písmo samo jen zmenšit, zpátky už ne. Proto má strop předem.
        for ((view, limit) in listOf(hudObjective to 14f, hint to 17f, countdownSub to 16f)) {
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, minOf(view.textSize, limit * resources.displayMetrics.density))
        }
        pausePanel = findViewById(R.id.pausePanel)
        pauseSettings = findViewById(R.id.pauseSettings)
        btnPauseSettings = findViewById(R.id.btnPauseSettings)
        pauseInfo = findViewById(R.id.pauseInfo)
        tutorialPanel = findViewById(R.id.tutorialPanel)
        crashPanel = findViewById(R.id.crashPanel)
        crashReason = findViewById(R.id.crashReason)
        crashStats = findViewById(R.id.crashStats)
        crashRecord = findViewById(R.id.crashRecord)
        btnPause = findViewById(R.id.btnPause)
        btnFire = findViewById(R.id.btnFire)
        btnAirBrake = findViewById(R.id.btnAirBrake)
        steamBox = findViewById(R.id.steamBox)
        hudMap.text = "${map.title} · ${aircraft.title}"

        if (freeFlight) findViewById<View>(R.id.scorePanel).visibility = View.GONE
        alternate = freeFlight && intent.getBooleanExtra(EXTRA_ALTERNATE, false)
        renderer = GameRenderer(map, aircraft, tilt, this, freeFlight, alternate, Records.canyonAssist(this))
        if (renderer.flight.ditching) {
            hint.setOnClickListener {
                if (overlay == Overlay.NONE && hint.isClickable) restartFlight()
            }
            hint.isClickable = false
        }
        miniMap.setRange(renderer.mapRange)
        renderer.paused = true
        // dron startuje v FPV pohledu, ostatní podle posledního nastavení
        renderer.viewMode = if (aircraft.drone || Records.cockpit(this)) 1 else 0
        // rekord úseku dronu na této mapě (HUD ho ukazuje vedle času)
        renderer.missions.lapRecord = Records.bestLap(this, map)
        btnView = findViewById(R.id.btnView)
        btnTime = findViewById(R.id.btnTime)
        fpvOverlay = findViewById(R.id.fpvOverlay)
        updateToggleIcons()
        normalView = renderer.viewMode
        btnView.setOnClickListener {
            // ťuknutí: zvenku ↔ z kabiny (bombardér i pohled dolů); z filmového průletu zpět
            val next = if (renderer.viewMode == 3) {
                normalView
            } else {
                val modes = if (aircraft == AircraftType.BOMBER) intArrayOf(0, 1, 2) else intArrayOf(0, 1)
                modes[(modes.indexOf(renderer.viewMode) + 1) % modes.size]
            }
            renderer.viewMode = next
            normalView = next
            if (!aircraft.drone) Records.setCockpit(this, next == 1)
            updateToggleIcons()
            refreshFrozenFrame()
        }
        // podržení: filmový průlet 🎬 (a zpět) – omylem se do něj uprostřed závodu nepřepne
        btnView.setOnLongClickListener {
            if (renderer.viewMode == 3) {
                renderer.viewMode = normalView
            } else {
                normalView = renderer.viewMode
                renderer.viewMode = 3
            }
            updateToggleIcons()
            refreshFrozenFrame()
            buzz(20, 80)
            true
        }
        btnTime.setOnClickListener {
            // den → západ slunce → noc → déšť (v horách sníh) → den
            renderer.timeOfDay = (renderer.timeOfDay + 1) % 4
            updateToggleIcons()
            refreshFrozenFrame()
        }
        btnPause.setOnClickListener { pauseGame() }
        setupActionButton()

        glView = findViewById(R.id.glView)
        glView.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            countdownBox.translationY = -(bottom - top) * 0.08f
            positionHint()
            claimEdges()
        }
        glView.setEGLContextClientVersion(3)
        glView.setEGLConfigChooser(DepthConfigChooser())
        glView.preserveEGLContextOnPause = true
        glView.setRenderer(renderer)
        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // na displejích 90/120 Hz stačí 60 snímků – telefon méně hřeje a vydrží déle
            glView.holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    try {
                        holder.surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                    } catch (e: Exception) {
                        // jen doporučení pro systém
                    }
                }

                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
            })
        }
        // ťuknutí se počítají pro každý prst zvlášť: palec, který jen leží na okraji
        // displeje, nic nespustí ani nezablokuje (krátké ťuknutí jiným prstem projde)
        // ťuknutí se rozpoznávají pro celé okno (dispatchTouchEvent) – i když jiný prst
        // drží tlačítko střelby nebo páry, které si jinak bere všechny další prsty
        tapSlop2 = (android.view.ViewConfiguration.get(this).scaledTouchSlop * 2f).let { it * it }
        // ťuknutí na mapu = přiblížit / oddálit (v pauze se obraz překreslí hned)
        miniMap.setOnClickListener {
            renderer.zoomMap()
            miniMap.setRange(renderer.mapRange)
            refreshFrozenFrame()
            buzz(10, 50)
        }
        // dlouhé podržení tlačítka pohledu nemá vibrovat samo od systému (vibrace se řídí volbou v menu)
        btnView.isHapticFeedbackEnabled = false

        freeCamera = findViewById(R.id.freeCamera)
        freeCamera.onPosition = { orbit ->
            renderer.freeView = orbit
            refreshFrozenFrame()
        }
        freeCamera.setOnClickListener { closeFreeCamera() }
        findViewById<Button>(R.id.btnFreeCamera).setOnClickListener {
            if (overlay == Overlay.PAUSED) {
                findViewById<View>(R.id.hudLayer).visibility = View.INVISIBLE
                findViewById<View>(R.id.shade).visibility = View.GONE
                fpvOverlay.visibility = View.GONE
                freeCamera.open()
                claimEdges()
            }
        }
        btnPauseSettings.setOnClickListener { showPauseSettings(pauseSettings.visibility != View.VISIBLE) }
        bindPanelAction(R.id.btnResume, Overlay.PAUSED) { startCountdown() }
        bindPanelAction(R.id.btnPauseRestart, Overlay.PAUSED) { restartFlight() }
        bindPanelAction(R.id.btnPauseMenu, Overlay.PAUSED) { goToMenu() }
        btnRetry = bindPanelAction(R.id.btnRetry, Overlay.CRASHED) { restartFlight(resumeSection = true) }
        btnAgain = bindPanelAction(R.id.btnAgain, Overlay.CRASHED) { restartFlight() }
        btnMenu = bindPanelAction(R.id.btnMenu, Overlay.CRASHED) { goToMenu() }
        bindTiltControls(pausePanel, tilt, renderer.flight)
        sizePanels(findViewById(R.id.hudLayer))
        // Dotyk mimo tlačítka musí někdo převzít. Jinak Android další prsty tlačítkům vůbec nepředá.
        findViewById<View>(R.id.touchField).setOnTouchListener { _, _ -> true }
        bindPanelAction(R.id.btnTutorialOk, Overlay.TUTORIAL) { dismissTutorial() }
        bindPanelAction(R.id.btnTutorialMenu, Overlay.TUTORIAL) { finish() }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // nové gesto zpět (Android 13+) – funguje stejně jako tlačítko zpět
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                OnBackInvokedCallback { handleBack() },
            )
        }
    }

    /** Tlačítka panelů zůstávají na obrazovce, dlouhý obsah roluje nad nimi. */
    private fun sizePanels(hud: View) {
        val dp = resources.displayMetrics.density
        val field = findViewById<View>(R.id.touchField)
        hud.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            // plocha pro dotyky sahá i pod výřez displeje, ovládací prvky ne
            val margins = field.layoutParams as FrameLayout.LayoutParams
            if (margins.leftMargin != -hud.paddingLeft || margins.topMargin != -hud.paddingTop ||
                margins.rightMargin != -hud.paddingRight || margins.bottomMargin != -hud.paddingBottom
            ) {
                margins.setMargins(-hud.paddingLeft, -hud.paddingTop, -hud.paddingRight, -hud.paddingBottom)
                field.layoutParams = margins
            }
            val usable = hud.width - hud.paddingLeft - hud.paddingRight
            val wide = minOf((484 * dp).toInt(), usable - (24 * dp).toInt())
            // Nech vpravo místo pro mapu a oba přepínače i na kratším telefonu.
            val pauseWidth = minOf(wide, usable - (142 * dp).toInt())
            pausePanel.translationX = minOf(0f, (usable - pauseWidth) * 0.5f - 130 * dp)
            for (panel in listOf(pausePanel, crashPanel, tutorialPanel)) {
                val target = if (panel === pausePanel) pauseWidth else wide
                if (target > 0 && panel.layoutParams.width != target) {
                    panel.layoutParams = panel.layoutParams.apply { width = target }
                }
            }
        }
    }

    /** Tlačítko vlevo dole: rakety, bomby, dělo, salto, kouř, vis, pára. */
    private fun setupActionButton() {
        if (aircraft == AircraftType.FIGHTER || aircraft == AircraftType.GLIDER) {
            // Pravý palec brzdí, levý může současně střílet.
            holdToUse(btnAirBrake) { held ->
                renderer.flight.airBrakeInput = held
                if (held) buzz(16, 65)
            }
        }
        if (aircraft.airship) {
            // vzducholoď: drž páru = zrychlení
            steamBox.visibility = View.VISIBLE
            steamBar = findViewById(R.id.steamBar)
            holdToUse(findViewById(R.id.btnSteam)) { renderer.flight.boostInput = it }
        }
        when {
            aircraft.helicopter -> {
                btnFire.visibility = View.VISIBLE
                btnFire.setImageResource(R.drawable.ic_hover)
                btnFire.setBackgroundResource(R.drawable.steam_button)
                btnFire.contentDescription = "Podržením zastavíš vrtulník ve vzduchu"
                holdToUse(btnFire) { held ->
                    renderer.flight.hoverInput = held
                    if (held) buzz(16, 65)
                }
            }
            aircraft.drone -> {
                // dron: tlačítko vlevo = salto
                btnFire.visibility = View.VISIBLE
                btnFire.setImageResource(R.drawable.ic_flip)
                btnFire.setBackgroundResource(R.drawable.steam_button)
                btnFire.contentDescription = "Salto"
                btnFire.setOnClickListener {
                    val f = renderer.flight
                    glView.queueEvent { f.startFlip() }
                }
            }
            renderer.firefighting -> {
                btnFire.visibility = View.VISIBLE
                btnFire.setImageResource(R.drawable.ic_water_drop)
                btnFire.setBackgroundResource(R.drawable.water_button)
                btnFire.contentDescription = "Shodit vodu"
                btnFire.setOnClickListener {
                    if (renderer.flight.tank < 1f) flashHint("Nádrž naplníš skluzem po vodě.")
                    else glView.queueEvent { renderer.dropWater() }
                }
            }
            aircraft == AircraftType.SPORT -> {
                // sportovní: akrobatický kouř – zapnout / vypnout
                btnFire.visibility = View.VISIBLE
                btnFire.setImageResource(R.drawable.ic_smoke)
                btnFire.setBackgroundResource(R.drawable.smoke_button)
                btnFire.contentDescription = getString(R.string.smoke)
                btnFire.isActivated = false
                btnFire.setOnClickListener {
                    renderer.smokeOn = !renderer.smokeOn
                    // zapnutý kouř: rozsvícené tlačítko (a krátká hláška, ať je jasné, co se stalo)
                    btnFire.isActivated = renderer.smokeOn
                    btnFire.contentDescription = if (renderer.smokeOn) "Vypnout kouř" else "Zapnout kouř"
                    flashHint(if (renderer.smokeOn) "Kouř zapnutý" else "Kouř vypnutý")
                    buzz(15, 60)
                }
            }
            aircraft == AircraftType.FIGHTER || aircraft == AircraftType.BOMBER || aircraft.airship -> {
                btnFire.visibility = View.VISIBLE
                if (aircraft == AircraftType.BOMBER) {
                    btnFire.setImageResource(R.drawable.ic_bomb)
                    btnFire.contentDescription = "Shodit bombu"
                }
                if (aircraft.airship) {
                    btnFire.setImageResource(R.drawable.ic_cannon)
                    btnFire.contentDescription = "Vystřelit z děla"
                }
                // drž = střílí bez omezení
                holdToUse(btnFire, renderer.combat::cancelTrigger) { renderer.combat.trigger = it }
            }
        }
    }

    private fun releaseActions() {
        renderer.combat.cancelTrigger()
        renderer.flight.boostInput = false
        renderer.flight.hoverInput = false
        renderer.flight.airBrakeInput = false
        btnFire.isPressed = false
        btnAirBrake.isPressed = false
        findViewById<View>(R.id.btnSteam).isPressed = false
    }

    private fun showAirBrake(phase: FlightPhase) {
        if (aircraft != AircraftType.FIGHTER && aircraft != AircraftType.GLIDER) return
        btnAirBrake.visibility = if (phase == FlightPhase.AIRBORNE && overlay == Overlay.NONE && !crashing)
            View.VISIBLE else View.INVISIBLE
    }

    /** Tlačítko, které platí, dokud ho prst drží. Ostatní prsty na displeji ho nepustí ani nezablokují. */
    private fun holdToUse(button: View, cancel: (() -> Unit)? = null, use: (Boolean) -> Unit) {
        var holder = -1
        fun hold(pointer: Int) {
            holder = pointer
            button.isPressed = pointer >= 0
            use(pointer >= 0)
        }
        button.setOnTouchListener { v, e ->
            val i = e.actionIndex
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> hold(e.getPointerId(i))
                // nový stisk, zatímco u tlačítka zůstal ještě jiný prst
                MotionEvent.ACTION_POINTER_DOWN ->
                    if (holder < 0 && e.getX(i) in 0f..v.width.toFloat() && e.getY(i) in 0f..v.height.toFloat()) hold(e.getPointerId(i))
                MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(i) == holder) hold(-1)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    hold(-1)
                    if (e.actionMasked == MotionEvent.ACTION_UP) v.performClick() else cancel?.invoke()
                }
            }
            true
        }
    }

    /** Text končí nad přístrojovou deskou i po přepnutí pohledu za letu. */
    private fun positionHint() {
        if (!::glView.isInitialized) return
        hint.translationY = if (renderer.viewMode == 1 && !aircraft.drone) -glView.height * 0.23f else 0f
    }

    /** Ikona i čtečka obrazovky popisují aktuální stav pohledu a počasí. */
    private fun updateToggleIcons() {
        if (renderer.viewMode != 0) stopOrbit()
        positionHint()
        fpvOverlay.visibility = if (aircraft.drone && renderer.viewMode == 1) View.VISIBLE else View.GONE
        val (camera, perspective) = when (renderer.viewMode) {
            1 -> if (aircraft.drone) R.drawable.ic_hud_fpv to "FPV" else R.drawable.ic_hud_cockpit to "Z kabiny"
            2 -> R.drawable.ic_hud_down to "Pohled dolů"
            3 -> R.drawable.ic_hud_flyby to "Filmový průlet"
            else -> R.drawable.ic_hud_camera to "Pohled zvenku"
        }
        btnView.setImageResource(camera)
        btnView.contentDescription = "$perspective. Klepnutím změň pohled, podržením přepni filmový průlet."
        val (weather, conditions) = when (renderer.timeOfDay) {
            1 -> R.drawable.ic_hud_sunset to "Západ slunce"
            2 -> R.drawable.ic_hud_night to "Noc"
            3 -> if (map == MapType.MOUNTAINS) R.drawable.ic_hud_snow to "Sněžení" else R.drawable.ic_hud_rain to "Déšť"
            else -> R.drawable.ic_hud_day to "Den"
        }
        btnTime.setImageResource(weather)
        btnTime.contentDescription = "$conditions. Klepnutím změň denní dobu a počasí."
    }

    /** V pauze se obraz nepřekresluje sám – po přepnutí pohledu či denní doby ho obnovit. */
    private fun refreshFrozenFrame() {
        if (::glView.isInitialized) glView.requestRender()
    }

    /** Za letu a ve volné kameře patří tažení od okraje displeje kameře, ne systémovému gestu Zpět. */
    private fun claimEdges() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !::glView.isInitialized) return
        val ours = overlay == Overlay.NONE || overlay == Overlay.COUNTDOWN || freeCamera.visibility == View.VISIBLE
        glView.systemGestureExclusionRects = if (ours) listOf(Rect(0, 0, glView.width, glView.height)) else emptyList()
    }

    // ---------------------------------------------------------------- stavy hry

    private fun setOverlay(o: Overlay) {
        handler.removeCallbacks(toggleGauges)
        lastTapTime = 0L
        if (renderer.hideHud) setGaugesHidden(false)
        if (o != Overlay.PAUSED && freeCamera.visibility == View.VISIBLE) closeFreeCamera()
        overlay = o
        if (o != Overlay.NONE) stopOrbit()
        if (o != Overlay.COUNTDOWN) pendingCountdown = false
        pausePanel.visibility = if (o == Overlay.PAUSED) View.VISIBLE else View.GONE
        tutorialPanel.visibility = if (o == Overlay.TUTORIAL) View.VISIBLE else View.GONE
        crashPanel.visibility = if (o == Overlay.CRASHED) View.VISIBLE else View.GONE
        if (o != Overlay.COUNTDOWN) handler.removeCallbacks(countdownTick)
        if (o != Overlay.NONE) {
            setHintIcon(null)
            hint.visibility = View.GONE
            hudWarn.visibility = warnHidden
        }
        countdownBox.visibility = if (o == Overlay.COUNTDOWN) View.VISIBLE else View.GONE
        val flying = o == Overlay.NONE || o == Overlay.COUNTDOWN
        findViewById<View>(R.id.shade).visibility = if (flying) View.GONE else View.VISIBLE
        val gauges = if (flying && firstFrame) View.VISIBLE else View.INVISIBLE
        findViewById<View>(R.id.hudTelemetry).visibility = gauges
        findViewById<View>(R.id.hudScoring).visibility = gauges
        attitude.visibility = gauges
        val options = if (flying && firstFrame || o == Overlay.PAUSED) View.VISIBLE else View.INVISIBLE
        miniMap.visibility = options
        findViewById<View>(R.id.toggleBox).visibility = options
        btnPause.visibility = if (firstFrame && flying && !crashing) View.VISIBLE else View.INVISIBLE
        // akční tlačítka jen za letu (během odpočtu nic nedělají a překrýval by je nápis)
        val action = if (o == Overlay.NONE && !crashing) View.VISIBLE else View.INVISIBLE
        if (btnFire.visibility != View.GONE) btnFire.visibility = if (renderer.flight.landingFighter) View.INVISIBLE else action
        if (steamBox.visibility != View.GONE) steamBox.visibility = action
        showAirBrake(renderer.flight.phase)
        if (o != Overlay.NONE || crashing) {
            // tlačítko zmizelo pod prstem – uvolnit ovládání
            releaseActions()
        }
        // havárie: svět běží dál (kamera krouží, trosky hoří); jinak stojí
        renderer.paused = o != Overlay.NONE && o != Overlay.CRASHED
        // v pauze a po havárii smí telefon zhasnout
        if (o == Overlay.PAUSED || o == Overlay.CRASHED) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (::glView.isInitialized) {
            val still = o == Overlay.PAUSED || o == Overlay.TUTORIAL
            glView.renderMode = if (still) GLSurfaceView.RENDERMODE_WHEN_DIRTY else GLSurfaceView.RENDERMODE_CONTINUOUSLY
            if (still) glView.requestRender()
        }
        claimEdges()
        updateSound()
    }

    /** Zvuk hraje, jen když se letí (nebo odpočítává). */
    private fun updateSound() {
        val s = sound ?: return
        if (resumed && (overlay == Overlay.NONE || overlay == Overlay.COUNTDOWN)) s.start() else s.stop()
    }

    private fun showTutorial() {
        introCard = false
        findViewById<TextView>(R.id.tutorialTitle).text = getString(R.string.tutorial_title)
        setTutorialAction(next = !Records.aircraftIntroSeen(this, aircraft))
        findViewById<View>(R.id.tutorialBody).scrollTo(0, 0)
        findViewById<ImageView>(R.id.tutorialImage).setImageResource(R.drawable.ic_tilt)
        findViewById<TextView>(R.id.tutorialText).text = listOf(
            "Při odpočtu drž telefon na šířku v klidu. Tuhle polohu si hra zapamatuje pro rovný let.",
            "Zatáčej jako volantem. " + pitchHelp(tilt.invertPitch),
            "Tažením prstu otočíš kameru kolem stroje. Dvojím klepnutím znovu nastavíš rovný let.",
        ).joinToString("\n\n")
        setOverlay(Overlay.TUTORIAL)
    }

    private fun setTutorialAction(next: Boolean) {
        findViewById<Button>(R.id.btnTutorialOk).apply {
            setText(if (next) R.string.next else R.string.got_it)
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, if (next) R.drawable.ic_next else R.drawable.ic_play, 0, 0)
        }
    }

    private fun dismissTutorial() {
        if (!introCard) {
            Records.setTutorialSeen(this)
            // po obecném návodu ještě karta s úkolem tohohle letadla (třeba legenda PAPI u dopravního)
            if (!Records.aircraftIntroSeen(this, aircraft)) {
                showAircraftIntro()
                return
            }
        } else {
            Records.setAircraftIntroSeen(this, aircraft)
        }
        startCountdown()
    }

    /** Krátká karta při prvním letu s daným letadlem (obecný návod už hráč viděl). */
    private fun showAircraftIntro() {
        introCard = true
        setTutorialAction(next = false)
        findViewById<View>(R.id.tutorialBody).scrollTo(0, 0)
        findViewById<TextView>(R.id.tutorialTitle).text = aircraft.title
        findViewById<ImageView>(R.id.tutorialImage).setImageResource(aircraft.image)
        val tip = when (aircraft) {
            AircraftType.GLIDER -> "Po rozjezdu přitáhni. Naviják tě vynese vzhůru. Kde krouží ptáci, vzduch stoupá. Náklonem tam zatáčej a poslouchej pípání."
            AircraftType.SPORT -> "Když kruh zezelená, míříš dovnitř. Tlačítkem vlevo spustíš kouř. Větším náklonem uděláš výkrut nebo looping."
            AircraftType.FIGHTER -> "Vlevo střílíš. Podrž brzdu vpravo pro přesnější míření a těsnější zatáčky. Po puštění znovu zrychlíš až za hranici zvuku."
            AircraftType.AIRLINER -> "Sleduj přistávací koridor. Dvě bílá a dvě červená světla u dráhy značí správný sestup. Za měkké přistání získáš hvězdy."
            AircraftType.HELICOPTER -> "Podrž H pro zastavení a otočení na místě. Nad zeleným kruhem drž výšku kolem 15 m, než naviják vytáhne zraněného."
            AircraftType.BOMBER -> "Zelený kruh značí místo dopadu. Tlačítkem pohledu vpravo dole se podíváš i přímo pod letadlo."
            AircraftType.AIRSHIP -> "Ozubená kola doplní páru pro zrychlení. Zamiř do rohů před pirátem. Až zezelenají, vystřel z děla."
            AircraftType.DRONE -> "Když brána zezelená, míříš dovnitř. Měří se čas na deset bran. Tlačítkem vlevo uděláš salto."
        }
        findViewById<TextView>(R.id.tutorialText).text =
            "${aircraft.mission} Šipka ukazuje k cíli.\n\n$tip"
        setOverlay(Overlay.TUTORIAL)
    }

    /** 3, 2, 1, LEŤ! – mezitím se uloží poloha telefonu jako rovný let. */
    private fun startCountdown() {
        handler.removeCallbacks(countdownTick)
        if (!firstFrame) {
            // Rozjezd ani volný let nesmí začít na pozadí, dokud není vidět svět.
            pendingCountdown = true
            setOverlay(Overlay.COUNTDOWN)
            countdown.text = map.title
            countdownSub.text = "Načítám krajinu…"
            return
        }
        pendingCountdown = false
        tilt.calibrate()
        setOverlay(Overlay.COUNTDOWN)
        countdownStep = if (freeFlight) 2 else 3
        countdownSub.visibility = View.VISIBLE
        countdownSub.text = getString(R.string.hold_still)
        showCount()
        handler.postDelayed(countdownTick, COUNT_STEP_MS)
    }

    private fun showCount() {
        countdown.text = if (countdownStep > 0) countdownStep.toString() else "LEŤ!"
        countdown.setTextColor(getColor(if (countdownStep > 0) R.color.white else R.color.accent))
        countdown.animate().cancel()
        countdown.scaleX = 1.35f
        countdown.scaleY = 1.35f
        countdown.alpha = 1f
        countdown.animate().scaleX(1f).scaleY(1f).setDuration(220).start()
        sound?.chime(if (countdownStep > 0) EngineSound.CHIME_COUNT else EngineSound.CHIME_GO)
    }

    private fun tickCountdown() {
        if (overlay != Overlay.COUNTDOWN) return
        countdownStep--
        if (countdownStep > 0) {
            showCount()
            handler.postDelayed(countdownTick, COUNT_STEP_MS)
            return
        }
        // LEŤ! – hra se rozběhne a nápis chvíli zůstane
        setOverlay(Overlay.NONE)
        countdownBox.visibility = View.VISIBLE
        countdownSub.visibility = View.GONE
        showCount()
        handler.removeCallbacks(hideGo)
        handler.postDelayed(hideGo, 600)
    }

    private fun pauseGame() {
        // po nárazu (než se ukáže konec letu) už pauza nedává smysl
        if (crashing) return
        if (overlay != Overlay.NONE && overlay != Overlay.COUNTDOWN) return
        showPauseSettings(false)
        setOverlay(Overlay.PAUSED)
        keepFlight()
        val info = if (freeFlight) "Volný let" else "${points(renderer.missions.score)} b."
        findViewById<View>(R.id.pauseBody).scrollTo(0, 0)
        pauseInfo.text = "${aircraft.title}  ·  ${map.title}  ·  ${formatTime(renderer.flight.airTime)}  ·  $info"
    }

    private fun restartFlight(resumeSection: Boolean = false) {
        if (!freeFlight && overlay == Overlay.PAUSED) {
            announceMedal()
            recordFlight(renderer.currentResult(), toast = true)
        }
        flightRecorded = false
        crashing = false
        saveProgress()
        bestBefore = Records.bestScore(this, map, aircraft)
        seenLandings = 0
        recentPopups.clear()
        handler.removeCallbacks(hidePopup)
        hudPopup.animate().cancel()
        hudPopup.text = ""
        hudWarn.visibility = warnHidden
        sound?.running = true
        glView.queueEvent { renderer.restart(resumeSection) }
        startCountdown()
    }

    private fun goToMenu() {
        if (!freeFlight && overlay == Overlay.PAUSED) {
            announceMedal()
            recordFlight(renderer.currentResult(), toast = true)
        }
        saveProgress()
        finish()
    }

    /**
     * Konec letu: připočíst ho do statistik, uložit rekord úseku a odemknout úspěchy.
     * Vrací text s nově odemčenými úspěchy (nebo prázdný).
     */
    private fun recordFlight(r: FlightResult, toast: Boolean): String {
        if (flightRecorded) return ""
        flightRecorded = true
        if (r.bestLap > 0f) Records.submitLap(this, map, r.bestLap)
        val fresh = Records.recordFlight(this, r.stats ?: return "")
        if (fresh.isEmpty()) return ""
        val text = unlockedText(fresh)
        if (toast) Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        buzz(60, 200)
        return text
    }

    /** Medaile získaná v letu, který končí z pauzy (konec letu po havárii ji ohlásí sám). */
    private fun announceMedal() {
        val m = Medals.medal(aircraft, renderer.missions.score)
        if (m > Medals.medal(aircraft, bestBefore)) {
            Toast.makeText(this, "${Medals.emoji(m)} Nová ${Medals.name(m)} medaile – ${aircraft.title}, ${map.title}!", Toast.LENGTH_LONG).show()
        }
    }

    /** Průběžné uložení rekordů – nic se neztratí ani při odchodu z rozehraného letu. */
    private fun saveProgress() {
        if (freeFlight) return
        val r = renderer.currentResult()
        Records.submit(this, r.map, r.airTime, r.distance)
        Records.submitScore(this, r.map, r.aircraft, r.score)
        if (r.bestLap > 0f) Records.submitLap(this, r.map, r.bestLap)
    }

    /** Uloží rekordy i rozdělaný let – v pauze může systém aplikaci kdykoli ukončit. */
    private fun keepFlight() {
        if (freeFlight) return
        saveProgress()
        if (!flightRecorded) Records.keepOpenFlight(this, renderer.currentResult().stats)
    }

    private fun closeFreeCamera() {
        freeCamera.close()
        findViewById<View>(R.id.hudLayer).visibility = View.VISIBLE
        findViewById<View>(R.id.shade).visibility = View.VISIBLE
        updateToggleIcons()
        claimEdges()
    }

    private fun handleBack() {
        if (freeCamera.visibility == View.VISIBLE) return closeFreeCamera()
        when (overlay) {
            Overlay.NONE, Overlay.COUNTDOWN -> pauseGame()
            // zpět z návodu = do menu (návod se ukáže příště znovu)
            Overlay.TUTORIAL -> finish()
            Overlay.PAUSED -> if (pauseSettings.visibility == View.VISIBLE) showPauseSettings(false) else startCountdown()
            Overlay.CRASHED -> goToMenu()
        }
    }

    @Deprecated("Starší Android bez OnBackInvokedCallback")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        handleBack()
    }

    // Dva současné dotyky na různá tlačítka nesmí ukončit právě spuštěný let.
    private fun bindPanelAction(id: Int, expected: Overlay, action: () -> Unit): Button =
        findViewById<Button>(id).also { button ->
            button.setOnClickListener { if (overlay == expected && !isFinishing) action() }
        }

    private fun showPauseSettings(show: Boolean) {
        pauseInfo.visibility = if (show) View.GONE else View.VISIBLE
        pauseSettings.visibility = if (show) View.VISIBLE else View.GONE
        btnPauseSettings.setImageResource(if (show) R.drawable.ic_close else R.drawable.ic_gear)
        btnPauseSettings.contentDescription = getString(if (show) R.string.close else R.string.settings)
    }

    // Dvojklepnutí patří kalibraci, až potvrzené samostatné klepnutí přepíná přístroje.
    private val toggleGauges = Runnable {
        if (overlay == Overlay.NONE && !crashing && orbitPointer < 0 && !renderer.combat.trigger &&
            !renderer.flight.boostInput && !renderer.flight.hoverInput && !renderer.flight.airBrakeInput) {
            setGaugesHidden(!renderer.hideHud)
        }
    }

    private fun setGaugesHidden(hidden: Boolean) {
        renderer.hideHud = hidden
        findViewById<View>(R.id.hudLayer).visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        if (hidden) fpvOverlay.visibility = View.GONE else updateToggleIcons()
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (freeCamera.visibility != View.VISIBLE) trackTaps(e)
        return renderer.hideHud || super.dispatchTouchEvent(e)
    }

    private val hitRect = Rect()

    /** Leží bod na viditelném ovládacím prvku (tlačítko, mapa, panel)? Takové doteky nejsou ťuknutí do hry. */
    private fun overControl(x: Float, y: Float): Boolean {
        if (renderer.hideHud) return false
        for (v in arrayOf(btnFire, btnAirBrake, steamBox, btnPause, btnView, btnTime, miniMap, pausePanel, crashPanel, tutorialPanel)) {
            if (v.visibility == View.VISIBLE && v.getGlobalVisibleRect(hitRect) && hitRect.contains(x.toInt(), y.toInt())) return true
        }
        return false
    }

    private fun stopOrbit() {
        if (orbitPointer < 0) return
        renderer.chase.release()
        orbitPointer = -1
    }

    /** Tažení volným prstem otáčí kamerou, palce na ovladačích zůstávají nezávislé. */
    private fun trackOrbit(e: MotionEvent) {
        if (overlay != Overlay.NONE || crashing || renderer.viewMode != 0) return
        for (i in 0 until e.pointerCount) {
            val id = e.getPointerId(i)
            if (id !in downTime.indices || downOnControl[id] || (orbitPointer != -1 && orbitPointer != id)) continue
            val dx = e.getX(i) - downX[id]
            val dy = e.getY(i) - downY[id]
            if (orbitPointer == -1 && dx * dx + dy * dy < tapSlop2) continue
            orbitPointer = id
            lastTapTime = 0L
            renderer.chase.drag(dx / glView.width.coerceAtLeast(1), dy / glView.height.coerceAtLeast(1))
            break
        }
    }

    /** Rozpoznávání ťuknutí po jednotlivých prstech (položený palec nic nespustí ani nezablokuje). */
    private fun trackTaps(e: MotionEvent) {
        val idx = e.actionIndex
        val id = e.getPointerId(idx)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> if (id in downTime.indices) {
                handler.removeCallbacks(toggleGauges)
                downTime[id] = e.eventTime
                downX[id] = e.getX(idx)
                downY[id] = e.getY(idx)
                downOnControl[id] = overControl(e.getX(idx), e.getY(idx)) || (overlay != Overlay.NONE && overlay != Overlay.COUNTDOWN)
                // Palce držící brzdu, spoušť či vis se do gesta nepočítají.
                // Dva současné dotyky plochy nesmějí přepnout HUD ani kalibrovat náklon.
                if (e.actionMasked == MotionEvent.ACTION_DOWN) overlappingTaps = false
                if (!downOnControl[id]) for (i in 0 until e.pointerCount) {
                    val other = e.getPointerId(i)
                    if (other != id && other in downTime.indices && !downOnControl[other]) {
                        overlappingTaps = true
                        lastTapTime = 0L
                        break
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> trackOrbit(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> if (id in downTime.indices && !downOnControl[id]) {
                if (orbitPointer == id) {
                    stopOrbit()
                    return
                }
                // prst zrušený systémem (odmítnutá dlaň, FLAG_CANCELED) není ťuknutí
                if (overlappingTaps || (e.flags and 0x20) != 0) {
                    lastTapTime = 0L
                    return
                }
                val dx = e.getX(idx) - downX[id]
                val dy = e.getY(idx) - downY[id]
                if (e.eventTime - downTime[id] < 250L && dx * dx + dy * dy < tapSlop2) {
                    onTap(e.eventTime, e.getX(idx), e.getY(idx), e.pointerCount == 1)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                stopOrbit()
                handler.removeCallbacks(toggleGauges)
                lastTapTime = 0L
                downTime.fill(0L)
            }
        }
    }

    /** Krátké ťuknutí: během odpočtu ho přeskočí, za letu dvě rychle po sobě = nová kalibrace. */
    private fun onTap(time: Long, x: Float, y: Float, singleFinger: Boolean) {
        if (overlay == Overlay.COUNTDOWN) {
            if (!tilt.calibrating && !pendingCountdown) {
                lastSkip = time
                skipCountdown()
            }
            lastTapTime = 0L
            return
        }
        if (overlay != Overlay.NONE) return
        // netrpělivé dvojí ťuknutí, kterým hráč přeskočil odpočet, nesmí hned znovu kalibrovat
        if (time - lastSkip < 600L) {
            lastTapTime = 0L
            return
        }
        val dx = x - lastTapX
        val dy = y - lastTapY
        val near = dx * dx + dy * dy < (80f * resources.displayMetrics.density).let { it * it }
        if (lastTapTime != 0L && time - lastTapTime < 350L && near) {
            lastTapTime = 0L
            recalibrate()
        } else {
            lastTapTime = time
            lastTapX = x
            lastTapY = y
            if (freeFlight && singleFinger && (renderer.hideHud || x in glView.width * 0.16f..glView.width * 0.84f)) {
                handler.postDelayed(toggleGauges, 360L)
            }
        }
    }

    /** Odpočet doběhne hned (poloha telefonu je už uložená). */
    private fun skipCountdown() {
        if (overlay != Overlay.COUNTDOWN || pendingCountdown) return
        handler.removeCallbacks(countdownTick)
        countdownStep = 1
        tickCountdown()
    }

    /** Krátká hláška v nápovědě dole (např. po přepnutí kouře). */
    private fun flashHint(text: String) {
        hintFlash = text
        hintFlashUntil = SystemClock.uptimeMillis() + 1500
    }

    private fun recalibrate() {
        if (overlay != Overlay.NONE) return
        tilt.calibrate()
        calibratedMessageUntil = SystemClock.uptimeMillis() + 2200
        buzz(30, 120)
    }

    // ---------------------------------------------------------------- životní cyklus

    override fun onResume() {
        super.onResume()
        resumed = true
        glView.onResume()
        tilt.start()
        window.hideSystemBars()
        if (!started) {
            started = true
            when {
                !freeFlight && !knowsControls -> showTutorial()
                !freeFlight && !Records.aircraftIntroSeen(this, aircraft) -> showAircraftIntro()
                else -> startCountdown()
            }
        } else {
            updateSound()
            glView.requestRender()
        }
    }

    override fun onPause() {
        resumed = false
        // odchod z aplikace (hovor, oznámení…) = pauza, ať se mezitím nevybourá
        if (overlay == Overlay.NONE || overlay == Overlay.COUNTDOWN) {
            // po nárazu už pauza nejde, výsledek se ale uložit musí
            if (crashing) keepFlight() else pauseGame()
        }
        tilt.stop()
        sound?.stop()
        glView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        Records.liveFlights--
        handler.removeCallbacksAndMessages(null)
        renderer.release()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // stažená lišta oznámení, systémový dialog… = pauza (i během odpočtu)
        if (hasFocus) window.hideSystemBars() else pauseGame()
    }

    // ---------------------------------------------------------------- vibrace

    @Suppress("DEPRECATION")
    private fun findVibrator(): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (e: Exception) {
        null
    }

    private fun buzz(ms: Long, amplitude: Int) {
        if (!vibrate) return
        val v = vibrator ?: return
        try {
            if (!v.hasVibrator()) return
            val amp = if (v.hasAmplitudeControl()) amplitude.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
            v.vibrate(VibrationEffect.createOneShot(ms, amp))
        } catch (e: Exception) {
            // vibrace je jen bonus
        }
    }

    // ---------------------------------------------------------------- HUD

    override fun onHud(state: HudState) {
        runOnUiThread { showHud(state) }
    }

    private fun showHud(s: HudState) {
        sound?.let {
            it.speed = s.speedKmh / 3.6f
            it.flybyHeight = if (s.phase == FlightPhase.AIRBORNE) s.agl.toFloat() else Float.POSITIVE_INFINITY
            it.spray = s.spray
            if (aircraft.helicopter) it.winchProgress = s.winch
            it.rain = s.rain
            it.rainOnGlass = s.rainOnGlass
            if (aircraft == AircraftType.AIRLINER) {
                it.onRiver = s.riverCue != null && s.phase == FlightPhase.ROLLING
                it.riverTime = s.riverTime
            }
            it.lift = s.vario
            it.airBrake = s.airBrake
            if (map == MapType.COUNTRYSIDE) it.burnerVolume = s.burnerVolume
            if (map == MapType.MOUNTAINS) it.railway(s.trainDistance, s.airTime)
            it.boosting = s.boosting
        }
        hudSpeed.updateText(s.speedKmh.toString())
        val overPad = s.roofClearance >= 0
        hudAglLabel.updateText(when {
            s.overDeck -> "Nad palubou"
            overPad -> "Nad plochou"
            s.overWater -> "Nad vodou"
            else -> "Nad zemí"
        })
        hudAgl.updateText("${if (overPad) s.roofClearance else s.agl} m")
        hudAlt.updateText("${s.altitude} m")
        hudTime.updateText(formatTime(s.airTime))
        val ready = s.phase == FlightPhase.ROLLING && s.readyForTakeoff
        hudTakeoff.progress = when {
            aircraft.vertical || s.riverCue != null || s.phase != FlightPhase.ROLLING -> 0
            ready -> 100
            else -> (100f * s.speedKmh / (aircraft.rotateSpeed * 3.6f)).toInt().coerceIn(0, 99)
        }
        // Machovo číslo vedle názvu mapy, aby se při rychlém letu neposouvaly přístroje.
        if (aircraft == AircraftType.FIGHTER) {
            showAirBrake(s.phase)
            if (overlay == Overlay.NONE && !crashing) {
                if (s.landingFighter && btnFire.isShown) renderer.combat.cancelTrigger()
                btnFire.visibility = if (s.landingFighter) View.INVISIBLE else View.VISIBLE
            }
            val mode = when {
                s.deckCue == null && s.landingFighter -> "Přistání"
                renderer.flight.airBrakeInput -> "Brzda"
                s.phase == FlightPhase.AIRBORNE && s.accelerationG >= 3f ->
                    String.format(Locale.ROOT, "%.1f g", s.accelerationG).replace('.', ',')
                s.canyonLimited -> "Klidný let"
                else -> aircraft.title
            }
            val speed = if (s.speedKmh > 900) String.format(Locale.ROOT, " · M%.2f", s.speedKmh / 1224f).replace('.', ',') else ""
            hudMap.updateText("${map.title} · $mode$speed")
        } else if (aircraft == AircraftType.GLIDER) {
            showAirBrake(s.phase)
            val mode = when {
                s.phase != FlightPhase.AIRBORNE -> aircraft.title
                s.tow > 0f -> "Naviják"
                else -> String.format(Locale.ROOT, "%+.1f m/s", s.vario).replace('.', ',')
            }
            hudMap.updateText("${map.title} · $mode")
        } else if (s.waterLoad >= 0) {
            hudMap.updateText("Nádrž · ${s.waterLoad} %")
            btnFire.alpha = if (s.waterLoad == 100) 1f else .62f
            btnFire.isActivated = s.scoopCue == ScoopCue.DROP
        } else if (aircraft.helicopter) {
            val state = when {
                !renderer.flight.hoverInput || s.phase != FlightPhase.AIRBORNE -> aircraft.title
                s.speedKmh > 1 -> "Brzdění"
                else -> "Vis"
            }
            hudMap.updateText("${map.title} · $state")
        }
        attitude.set(s.bankDeg, s.pitchDeg)
        miniMap.setPose(s.x, s.z, s.headingDeg)
        miniMap.setMarkers(s.markers)
        if (!freeFlight) {
            val score = points(s.score)
            hudScore.updateText(if (s.multiplier > 1) "$score  ×${s.multiplier}" else score)
            hudCombo.visibility = if (s.multiplier > 1) View.VISIBLE else View.INVISIBLE
            hudCombo.progress = (s.comboFraction * 100f).toInt()
            hudObjective.updateText(s.objective)
            if (aircraft == AircraftType.BOMBER || aircraft.airship) btnFire.isActivated = s.readyToDrop || s.cannonReady
            hudObjective.visibility = if (s.objective.isEmpty()) View.GONE else View.VISIBLE
            if (!s.lowFlying && hudLow.visibility == View.VISIBLE) hudLow.updateText("▼ NÍZKÝ LET")
            hudLow.visibility = if (s.lowFlying && overlay == Overlay.NONE && !s.pullUp) View.VISIBLE else View.INVISIBLE
        }
        val jet = aircraft == AircraftType.AIRLINER || aircraft == AircraftType.FIGHTER
        val rolling = jet && s.phase == FlightPhase.ROLLING && s.landings > 0
        val touchdown = rolling && s.landings > seenLandings && overlay == Overlay.NONE && !crashing
        seenLandings = s.landings
        if (jet) {
            if (s.riverCue == null) sound?.runway(rolling, s.brake, if (touchdown) s.touchdownVs else Float.NaN, s.deckCue != null)
            if (touchdown) {
                val hit = RunwaySound.firmness(s.touchdownVs)
                buzz(16L + (42f * hit).toLong(), 76 + (124f * hit).toInt())
            }
        }
        if (s.popups.isNotEmpty()) showPopups(s.popups, touchdown)
        steamBar?.progress = (s.steam * 100f).toInt()
        if (overlay == Overlay.COUNTDOWN && !pendingCountdown) {
            countdownSub.updateText(if (s.calibrating) getString(R.string.hold_still) else "Rovný let nastaven  ·  Klepnutím spustíš let")
        }

        val now = SystemClock.uptimeMillis()
        if (s.pullUp && overlay == Overlay.NONE && s.phase == FlightPhase.AIRBORNE) {
            hudWarn.visibility = View.VISIBLE
            hudWarn.alpha = if ((now / 250L) % 2L == 0L) 1f else 0.5f
            if (now - lastWarnBeep > 900L) {
                lastWarnBeep = now
                sound?.warn()
            }
        } else {
            hudWarn.visibility = warnHidden
        }

        val lift = if (tilt.invertPitch) "od sebe" else "k sobě"
        var icon: HintIcon? = null
        val text: String? = when {
            overlay != Overlay.NONE || s.phase == FlightPhase.CRASHED -> null
            s.calibrating -> "Drž telefon v klidu, nastavuji rovný let…"
            s.riverCue != null -> when (s.riverCue) {
                RiverCue.OUTAGE -> "Výpadek motorů · drž směr na řeku."
                RiverCue.BRIDGE -> "Drž rovný let nad středem mostu."
                RiverCue.GLIDE -> "Přistaň na řece · zatím drž směr."
                RiverCue.LEFT -> "←  Lehce doleva"
                RiverCue.RIGHT -> "Lehce doprava  →"
                RiverCue.LEVEL -> "Srovnej křídla s hladinou."
                RiverCue.PREPARE -> "Připrav se podrovnat nad vodou."
                RiverCue.FLARE -> "Teď nakloň telefon $lift a drž."
                RiverCue.HOLD -> "Drž náklon telefonu až do dotyku."
                RiverCue.SLIDE -> "Dosednutí na řeku  ·  ${s.waterDistance.toInt()} m"
                RiverCue.RESCUE -> "Záchranný člun je na cestě."
                RiverCue.REPLAY -> {
                    icon = HintIcon.REPLAY
                    "Zachráněno  ·  Klepni pro další pokus"
                }
            }
            s.slalomHint != null -> s.slalomHint
            s.scoopCue != null -> when (s.scoopCue) {
                ScoopCue.DESCEND -> if (tilt.invertPitch) "Pro nabrání vody lehce nakloň telefon k sobě."
                    else "Pro nabrání vody lehce nakloň telefon od sebe."
                ScoopCue.FILL -> "Nabíráš vodu · drž směr."
                ScoopCue.LIFT -> {
                    icon = HintIcon.LIFT
                    "Plná nádrž · pro vzlet nakloň telefon $lift."
                }
                ScoopCue.CLIMB -> "Nastoupej aspoň 40 m."
                ScoopCue.AIM -> "Leť na kouř a počkej, až kapka zezelená."
                ScoopCue.LEFT -> "Zatoč doleva ke kouři."
                ScoopCue.RIGHT -> "Zatoč doprava ke kouři."
                ScoopCue.DROP -> "Teď klepni na kapku!"
                ScoopCue.FALL -> null
                ScoopCue.MISS -> "Vedle · naber další vodu."
                ScoopCue.OUT -> "Uhašeno! Na moři můžeš doplnit vodu."
                ScoopCue.CLEAR -> "Všechny tři požáry uhašeny!"
            }
            s.deckCue != null -> when (s.deckCue) {
                DeckCue.ENTER -> if (tilt.invertPitch) "K palubě · lehce nakloň telefon k sobě." else "K palubě · lehce nakloň telefon od sebe."
                DeckCue.HOLD -> "Drž sestup k lanům."
                DeckCue.LOW -> "Příliš nízko · zpomal klesání."
                DeckCue.HIGH -> "Klesej víc k palubě."
                DeckCue.LEFT -> "Trochu doleva k ose paluby."
                DeckCue.RIGHT -> "Trochu doprava k ose paluby."
                DeckCue.FLARE -> "Drž směr až do záchytu."
                DeckCue.ARREST -> "Záchyt na palubě!"
                DeckCue.READY -> {
                    icon = HintIcon.LIFT
                    "Katapult · pro start nakloň telefon $lift."
                }
                DeckCue.LAUNCH -> "Start! Drž směr."
                DeckCue.ABORT -> "Přitáhni a opakuj nálet."
            }
            s.fighterCue == FighterCue.HOLD_BRAKE -> {
                icon = HintIcon.BRAKE
                "Pro přistání podrž brzdu vpravo."
            }
            s.fighterCue == FighterCue.ALIGN -> "Drž brzdu a telefon rovně."
            s.fighterCue == FighterCue.DESCEND -> "Sestup na dráhu · drž brzdu."
            s.fighterCue == FighterCue.FLARE -> "Podrovnání · drž brzdu až do dotyku."
            s.fighterCue == FighterCue.GO_AROUND -> "Přitáhni a opakuj nálet."
            (aircraft == AircraftType.GLIDER || aircraft == AircraftType.FIGHTER) && s.brake -> when {
                s.speedKmh > 0 -> "Dosednutí · automatické brzdění."
                s.taxiing -> "Otáčím na další start."
                else -> {
                    icon = HintIcon.LIFT
                    "Další start · nakloň telefon $lift."
                }
            }
            aircraft == AircraftType.GLIDER && s.tow > 0f ->
                if (s.tow > 8f) "Srovnej telefon, naviják tě vytáhne." else if (s.tow < 2f) "Za chvíli se odpojí lano." else null
            ready -> {
                icon = HintIcon.LIFT
                when {
                    s.floatsOverWater -> if (s.waterDistance < 240f) "Pro vzlet nakloň telefon $lift." else null
                    s.hasTakenOff -> "Přistání! Pro další vzlet nakloň telefon $lift."
                    else -> "Teď! Nakloň horní hranu telefonu $lift."
                }
            }
            s.floatsOverWater && s.phase == FlightPhase.ROLLING -> "Pro rozjezd srovnej telefon."
            now < hintFlashUntil -> hintFlash
            now < calibratedMessageUntil -> "Rovný let nastaven"
            s.phase == FlightPhase.ROLLING && aircraft.helicopter -> "Roztáčím rotor…"
            s.phase == FlightPhase.ROLLING && aircraft.airship -> "Zatápím v kotli…"
            s.phase == FlightPhase.ROLLING && aircraft.drone -> "Zapínám motory…"
            s.phase == FlightPhase.ROLLING && !s.hasTakenOff ->
                String.format(Locale.ROOT, "Rozjezd… vzlet při %d km/h", (aircraft.rotateSpeed * 3.6f).toInt())
            s.floatsOverWater && s.landings == 0 && s.airTime < 5f && s.agl < 30 ->
                "Plováky · mírným klesáním přistaneš na vodě."
            s.seaHint != null -> s.seaHint
            s.roofHint != null -> s.roofHint
            aircraft.helicopter && renderer.flight.hoverInput -> null
            aircraft.helicopter && s.phase == FlightPhase.AIRBORNE && s.airTime < 4f ->
                "Podržením H zastavíš a můžeš se otočit na místě."
            s.cannonReady -> "Pal!"
            s.readyToDrop -> "Shoď teď!"
            s.approachCue != null -> when (s.approachCue) {
                ApproachCue.START -> if (tilt.invertPitch) "Lehce nakloň telefon k sobě a klesej." else "Lehce nakloň telefon od sebe a klesej."
                ApproachCue.SHORT -> "Jsi nízko · přitáhni."
                ApproachCue.GO_AROUND -> "Krátká dráha · výrazně přitáhni."
                ApproachCue.HIGH -> "Klesej trochu víc."
                ApproachCue.LOW -> "Zpomal klesání."
                ApproachCue.GLIDE -> "Správný sestup · drž směr."
                ApproachCue.FLARE -> "Teď srovnej telefon."
                ApproachCue.EASE -> "Jemně dosedni."
                ApproachCue.LEFT -> "Vrať se doleva k ose dráhy."
                ApproachCue.RIGHT -> "Vrať se doprava k ose dráhy."
            }
            s.brake && s.speedKmh > 8 -> "Brzdění"
            s.partnerHeight != null -> {
                val dy = s.partnerHeight - s.altitude
                if (aircraft == AircraftType.FIGHTER) when {
                    dy > 9 -> "Mezi stopy · lehce přitáhni o $dy m"
                    dy < -9 -> "Mezi stopy · klesni o ${-dy} m"
                    else -> "Srovnej náklon a drž se mezi stopami."
                } else when {
                    dy > 8 -> "Modrá stopa · stoupej o $dy m"
                    dy < -8 -> "Modrá stopa · klesni o ${-dy} m"
                    else -> "Drž výšku a leť podél modré stopy."
                }
            }
            alternate && map == MapType.COUNTRYSIDE && BalloonFestival.featured(aircraft) && s.airTime < 4f ->
                "Zkus proletět těsně pod košem."
            alternate && aircraft.drone && map == MapType.MOUNTAINS && s.airTime < 4f ->
                "Miř mezi světla ve stanici."
            aircraft == AircraftType.GLIDER && s.phase == FlightPhase.AIRBORNE -> when {
                freeFlight && alternate && s.airTime < 5f -> "Miř na dráhu. Brzdou vpravo zvýšíš klesání."
                s.vario > .26f && kotlin.math.abs(s.bankDeg) < 20f && s.airTime < (if (freeFlight) 10f else 32f) -> {
                    icon = HintIcon.TURN
                    "Stoupáš! Nakloň telefon do zatáčky."
                }
                freeFlight && !alternate && s.airTime < 4f ->
                    if (map == MapType.CANYONS) "Za obloukem tě chytí stoupavý proud." else "Kde krouží dravci, vzduch stoupá."
                else -> null
            }
            freeFlight && !alternate && map == MapType.CANYONS && aircraft == AircraftType.FIGHTER &&
                s.airTime < 4f && renderer.flight.canyonAssist -> {
                icon = HintIcon.TURN
                "Zatáčej jako volantem. Stíhačka zpomalí sama."
            }
            freeFlight && aircraft == AircraftType.FIGHTER && s.airTime < 4f && knowsControls -> {
                icon = HintIcon.BRAKE
                if (renderer.flight.airBrakeInput) null else "Pro těsnější zatáčku podrž brzdu vpravo."
            }
            freeFlight -> if (s.airTime >= 3f) null else if (knowsControls) {
                "Klepnutím doprostřed skryješ přístroje."
            } else {
                icon = HintIcon.TURN
                "Zatáčej jako volantem. Nakloněním $lift stoupáš."
            }
            s.phase == FlightPhase.AIRBORNE && s.airTime < 6f ->
                when {
                    aircraft.airship -> "Sbírej kola. Podržením páry zrychlíš."
                    aircraft.drone -> "Proleť branami. Tlačítkem vlevo uděláš salto."
                    aircraft.helicopter -> null
                    aircraft == AircraftType.SPORT -> "Zelený kruh znamená, že míříš dovnitř."
                    aircraft == AircraftType.FIGHTER -> "Zelené rohy kolem balonu značí přesné zamíření."
                    aircraft == AircraftType.BOMBER -> "Shoď bombu, až kruh zezelená."
                    else -> {
                        icon = HintIcon.TURN
                        "Pro zatáčku natoč telefon jako volant."
                    }
                }
            else -> null
        }
        fpvOverlay.showRecording = overlay == Overlay.NONE && text == null && !crashing
        if (text == null) {
            setHintIcon(null)
            hint.visibility = View.GONE
        } else {
            setHintIcon(icon)
            hint.updateText(text)
            hint.visibility = View.VISIBLE
        }
    }

    private fun setHintIcon(icon: HintIcon?) {
        if (icon == hintIcon) return
        if (hintIcon == HintIcon.LIFT) takeoffCue.stop()
        hintIcon = icon
        val image = when (icon) {
            HintIcon.LIFT -> takeoffCue.apply { inverted = tilt.invertPitch }
            HintIcon.TURN -> getDrawable(R.drawable.ic_tilt)
            HintIcon.BRAKE -> getDrawable(R.drawable.ic_air_brake)
            HintIcon.REPLAY -> getDrawable(R.drawable.ic_restart)?.apply { setTint(getColor(R.color.ink)) }
            null -> null
        }
        hint.setCompoundDrawablesWithIntrinsicBounds(image, null, null, null)
        if (icon == HintIcon.LIFT) takeoffCue.start()
        hint.isClickable = icon == HintIcon.REPLAY
        hint.isActivated = icon == HintIcon.LIFT || icon == HintIcon.REPLAY
        hint.setTextColor(getColor(if (hint.isActivated) R.color.ink else R.color.white))
    }

    /** HUD se obnovuje 10× za sekundu. Přepočítat velikost textu stačí jen při změně. */
    private fun TextView.updateText(value: String) {
        if (text != value) text = value
    }

    /** Vyskakující body – poslední dvě hlášky, po chvíli zmizí. K úspěchům zvuk a krátké zavibrování. */
    private fun showPopups(list: List<Popup>, touchdown: Boolean) {
        var fx = Fx.NONE
        var hasPopup = false
        for (p in list) {
            if (p.fx == Fx.LOW) {
                // Pravidelná odměna v letu nemá překrývat cíl ani znovu rozsvítit předchozí kombo.
                if (hudLow.visibility == View.VISIBLE) hudLow.updateText("▼ NÍZKÝ LET  +${points(p.points)}")
                continue
            }
            hasPopup = true
            recentPopups.add(p.text)
            // důležitější hláška má přednost (milník komba > velký úspěch > drobný > průlet > nezdar)
            fx = when {
                p.fx == Fx.COMBO || fx == Fx.COMBO -> Fx.COMBO
                p.fx == Fx.BIG || fx == Fx.BIG -> Fx.BIG
                p.fx == Fx.SMALL || fx == Fx.SMALL -> Fx.SMALL
                p.fx == Fx.WHOOSH || p.fx == Fx.AIR_PASS || fx == Fx.WHOOSH -> Fx.WHOOSH
                p.fx == Fx.BAD || fx == Fx.BAD -> Fx.BAD
                else -> fx
            }
            if (p.fx == Fx.WHOOSH) sound?.whoosh()
        }
        if (!hasPopup) return
        when (fx) {
            Fx.COMBO -> {
                if (!touchdown) {
                    sound?.chime(EngineSound.CHIME_BIG)
                    buzz(70, 220)
                }
                // skóre zazáří zlatě
                hudScore.animate().cancel()
                hudScore.setTextColor(0xFFFFD84A.toInt())
                hudScore.scaleX = 1.14f
                hudScore.scaleY = 1.14f
                hudScore.animate().scaleX(1f).scaleY(1f).setDuration(450).withEndAction {
                    hudScore.setTextColor(0xFFFFFFFF.toInt())
                }.start()
            }
            Fx.BIG -> if (!touchdown) { sound?.chime(EngineSound.CHIME_BIG); buzz(45, 170) }
            Fx.SMALL -> if (!touchdown) { sound?.chime(EngineSound.CHIME_SMALL); buzz(18, 70) }
            Fx.WHOOSH -> if (!touchdown) buzz(25, 90)
            Fx.BAD -> if (!touchdown) { sound?.chime(EngineSound.CHIME_BAD); buzz(60, 90) }
        }
        while (recentPopups.size > 2) recentPopups.removeAt(0)
        hudPopup.text = recentPopups.joinToString("\n")
        hudPopup.animate().cancel()
        hudPopup.alpha = 1f
        hudPopup.scaleX = 1.15f
        hudPopup.scaleY = 1.15f
        hudPopup.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
        // Časovač, ne odložená animace: tu Android při vypnutých animacích přeskočí a hláška by hned zmizela.
        handler.removeCallbacks(hidePopup)
        handler.postDelayed(hidePopup, 1580)
    }

    override fun onCrash(result: FlightResult) {
        runOnUiThread { showCrash(result) }
    }

    override fun onMinimap(pixels: IntArray, size: Int, centerX: Float, centerZ: Float, metersPerPixel: Float) {
        miniMap.setImage(pixels, size, centerX, centerZ, metersPerPixel)
    }

    override fun onTrafficPass(pass: TrafficPass) {
        sound?.trafficPass(pass)
    }

    override fun onWaterDrop(extinguished: Boolean) {
        sound?.dropWater(extinguished)
        runOnUiThread { if (extinguished) buzz(54, 100) else buzz(25, 68) }
    }

    override fun onWeapons(launches: Int, booms: Int) {
        sound?.let {
            repeat(launches) { _ ->
                when {
                    aircraft == AircraftType.BOMBER -> it.whistle()
                    aircraft.airship -> it.boom()
                    else -> it.launch()
                }
            }
            repeat(booms) { _ -> it.boom() }
        }
    }

    override fun onImpact() {
        sound?.explode()
        runOnUiThread {
            crashing = true
            btnPause.visibility = View.INVISIBLE
            if (btnFire.visibility != View.GONE) btnFire.visibility = View.INVISIBLE
            if (steamBox.visibility != View.GONE) steamBox.visibility = View.INVISIBLE
            showAirBrake(FlightPhase.CRASHED)
            releaseActions()
            hudWarn.visibility = warnHidden
            buzz(320, 255)
        }
    }

    override fun onRequestRedraw() {
        glView.requestRender()
    }

    override fun onFirstFrame() {
        runOnUiThread {
            firstFrame = true
            val cover = findViewById<ImageView>(R.id.loadingCover)
            cover.animate().alpha(0f).setDuration(200).withEndAction {
                cover.visibility = View.GONE
                cover.setImageDrawable(null)
            }.start()
            if (pendingCountdown) startCountdown()
        }
    }

    override fun onSonicBoom() {
        sound?.sonicBoom()
        runOnUiThread { buzz(110, 220) }
    }

    private fun showCrash(r: FlightResult) {
        if (!freeFlight) {
            Records.submit(this, r.map, r.airTime, r.distance)
            Records.submitScore(this, r.map, r.aircraft, r.score)
        }
        val newRecord = r.score > bestBefore && r.score > 0
        crashReason.text = r.reason.text
        val medal = Medals.medal(r.aircraft, r.score)
        val scoreText = String.format(Locale.ROOT, "%sSkóre %,d", Medals.emoji(medal).let { if (it.isEmpty()) "" else "$it " }, r.score)
            .replace(',', ' ')
        findViewById<View>(R.id.crashBody).scrollTo(0, 0)
        findViewById<TextView>(R.id.crashScore).apply {
            text = scoreText
            visibility = if (r.tookOff && !freeFlight) View.VISIBLE else View.GONE
        }
        crashStats.text = if (r.tookOff) {
            val details = if (r.summary.isNotEmpty()) "${r.summary}\n" else ""
            val combo = if (r.bestCombo > 1) "  ·  kombo až ×${r.bestCombo}" else ""
            String.format(
                Locale.ROOT,
                "%sLet %s  ·  %s km  ·  max. %d m nad zemí\nMax. %d km/h%s",
                details, formatTime(r.airTime),
                String.format(Locale.ROOT, "%.1f", r.distance / 1000f).replace('.', ','), r.maxAgl.toInt(),
                (r.maxSpeed * 3.6f).toInt(), combo,
            )
        } else {
            val lift = if (tilt.invertPitch) "od sebe" else "k sobě"
            "Až se objeví žlutá výzva, nakloň horní hranu telefonu $lift."
        }
        val best = Records.bestScore(this, r.map, r.aircraft)
        val medalBefore = Medals.medal(r.aircraft, bestBefore)
        // další medaile se počítá od rekordu (stejně jako v menu), ne od tohoto letu
        val bestMedal = Medals.medal(r.aircraft, best)
        val toNext = Medals.toNext(r.aircraft, best)
        crashRecord.text = when {
            freeFlight -> ""
            medal > medalBefore -> "${Medals.emoji(medal)} Nová ${Medals.name(medal)} medaile – ${r.aircraft.title}, ${r.map.title}!"
            newRecord -> "🏆 Nový rekord: ${r.aircraft.title} na mapě ${r.map.title}!"
            best > 0 && toNext > 0 ->
                String.format(
                    Locale.ROOT, "Rekord %,d %s· do %s medaile chybí %,d",
                    best, Medals.emoji(bestMedal).let { if (it.isEmpty()) "" else "$it " }, Medals.genitive(bestMedal + 1), toNext,
                ).replace(',', ' ')
            best > 0 -> String.format(Locale.ROOT, "Rekord %s / %s: %,d 🥇", r.aircraft.title, r.map.title, best).replace(',', ' ')
            else -> ""
        }
        val unlocked = if (freeFlight) "" else recordFlight(r, toast = false)
        if (unlocked.isNotEmpty()) {
            crashRecord.text = if (crashRecord.text.isEmpty()) unlocked else "${crashRecord.text}\n$unlocked"
        }
        crashRecord.visibility = if (crashRecord.text.isEmpty()) View.GONE else View.VISIBLE
        val canRetry = freeFlight && r.retrySeconds > 0
        btnRetry.visibility = if (canRetry) View.VISIBLE else View.GONE
        if (canRetry) btnRetry.text = getString(R.string.retry_section, r.retrySeconds)
        setOverlay(Overlay.CRASHED)
        // panel plynule naběhne, tlačítka chvíli nereagují (prst mohl ještě střílet)
        crashPanel.alpha = 0f
        crashPanel.animate().alpha(1f).setDuration(250).start()
        btnRetry.isEnabled = false
        btnRetry.alpha = 0.5f
        btnAgain.isEnabled = false
        btnMenu.isEnabled = false
        btnAgain.alpha = 0.5f
        btnMenu.alpha = 0.5f
        handler.removeCallbacks(enableCrashButtons)
        handler.postDelayed(enableCrashButtons, CRASH_BUTTON_DELAY_MS)
    }

    private fun formatTime(seconds: Float): String {
        val s = seconds.toInt()
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
    }

    /** Vybere konfiguraci s 24bitovou hloubkou (kvůli velkým vzdálenostem), jinak cokoliv rozumného. */
    private class DepthConfigChooser : GLSurfaceView.EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            val attempts = arrayOf(
                intArrayOf(8, 8, 8, 8, 24),
                intArrayOf(8, 8, 8, 0, 24),
                intArrayOf(8, 8, 8, 8, 16),
                intArrayOf(5, 6, 5, 0, 16),
            )
            for (a in attempts) {
                val spec = intArrayOf(
                    EGL10.EGL_RED_SIZE, a[0],
                    EGL10.EGL_GREEN_SIZE, a[1],
                    EGL10.EGL_BLUE_SIZE, a[2],
                    EGL10.EGL_ALPHA_SIZE, a[3],
                    EGL10.EGL_DEPTH_SIZE, a[4],
                    EGL10.EGL_RENDERABLE_TYPE, 0x40, // EGL_OPENGL_ES3_BIT_KHR
                    EGL10.EGL_NONE,
                )
                val count = IntArray(1)
                if (!egl.eglChooseConfig(display, spec, null, 0, count) || count[0] <= 0) continue
                val configs = arrayOfNulls<EGLConfig>(count[0])
                if (!egl.eglChooseConfig(display, spec, configs, count[0], count)) continue
                var fallback: EGLConfig? = null
                for (c in configs) {
                    if (c == null) continue
                    val v = IntArray(1)
                    fun attr(name: Int): Int {
                        return if (egl.eglGetConfigAttrib(display, c, name, v)) v[0] else 0
                    }
                    if (attr(EGL10.EGL_RED_SIZE) == a[0] && attr(EGL10.EGL_GREEN_SIZE) == a[1] &&
                        attr(EGL10.EGL_BLUE_SIZE) == a[2] && attr(EGL10.EGL_DEPTH_SIZE) >= a[4]
                    ) {
                        // Hladší hrany křídel a rámů kabiny. Přednost má levnější 2× MSAA.
                        val samples = attr(EGL10.EGL_SAMPLES)
                        if (samples == 2) return c
                        if (samples == 4 || fallback == null) fallback = c
                    }
                }
                fallback?.let { return it }
                configs.firstOrNull { it != null }?.let { return it }
            }
            throw IllegalStateException("Nenalezena vhodná EGL konfigurace")
        }
    }
}
