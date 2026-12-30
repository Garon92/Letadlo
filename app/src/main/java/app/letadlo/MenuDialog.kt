package app.letadlo

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import app.letadlo.game.Achievements
import app.letadlo.game.AircraftType
import app.letadlo.game.FlightModel
import app.letadlo.game.MapType
import java.util.Locale
import kotlin.math.roundToInt

internal class MenuDialog(private val activity: Activity) : Dialog(activity, android.R.style.Theme_Material_Dialog) {
    private val content: LinearLayout
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(R.layout.menu_dialog)
        content = findViewById(R.id.dialogContent)
        findViewById<View>(R.id.closeDialog).setOnClickListener { dismiss() }
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(0.58f)
            val bounds = activity.window.decorView
            setLayout(minOf(dp(540), bounds.width - dp(36)), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun open(title: String) {
        findViewById<TextView>(R.id.dialogTitle).text = title
        show()
        window?.hideSystemBars()
    }

    private fun label(text: String, size: Float, color: Int) = TextView(context).also {
        it.text = text
        it.textSize = size
        it.setTextColor(context.getColor(color))
    }

    private fun heading(text: String) {
        content.addView(label(text, 14f, R.color.ice).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(12), 0, dp(5))
        })
    }

    private fun line(text: String) {
        content.addView(label(text, 15f, R.color.white).apply {
            setPadding(0, dp(3), dp(6), dp(3))
        })
    }

    private fun toggle(title: Int, checked: Boolean, change: (Boolean) -> Unit) {
        content.addView(Switch(context).apply {
            setText(title)
            textSize = 15f
            minHeight = dp(48)
            setTextColor(context.getColor(R.color.white))
            isChecked = checked
            setOnCheckedChangeListener { _, on -> change(on) }
        })
    }

    fun settings() {
        val controls = layoutInflater.inflate(R.layout.tilt_controls, content, false)
        content.addView(controls)
        bindTiltControls(controls)
        toggle(R.string.sound_short, Records.sound(context)) { Records.setSound(context, it) }
        toggle(R.string.vibrate_short, Records.vibrate(context)) { Records.setVibrate(context, it) }
        content.addView(label("Vyšší citlivost znamená menší náklon telefonu pro plnou zatáčku. Úhel vpravo ukazuje, kolik stačí.", 13f, R.color.muted).apply {
            setPadding(0, dp(8), 0, 0)
        })
        open(context.getString(R.string.settings))
    }

    fun help() {
        heading("Kam poletíš?")
        line("Volný let začíná rovnou ve vzduchu, bez úkolů a bodů. Klepnutím doprostřed obrazovky skryješ přístroje a dalším je vrátíš. Tlačítkem Vzlétnout začneš na letišti s úkolem pro vybraný stroj.")
        line("Na každé mapě máš pro volný let dvě místa startu. V menu je přepneš klepnutím na název mezi šipkami nahoře.")
        heading("Ovládání telefonu")
        line("Při odpočtu drž telefon na šířku v klidu. Novou polohu pro rovný let nastavíš dvojím klepnutím na obrazovku.")
        line("Zatáčej jako volantem. " + pitchHelp(Records.invertPitch(context)))
        line("Při plné výchylce se kolem tečky objeví zlatý lem. Nakloň telefon ještě o kousek dál a tečka zoranžoví. Začíná výkrut nebo looping.")
        line("V kaňonech stíhačka mezi skalami sama zpomalí. V pauze nebo v nastavení můžeš zpomalení vypnout.")
        heading("Během letu")
        line("Šipka vede k cíli. Ve volném letu značka dráhy na okraji mapy ukazuje směr k letišti. Klepnutím na mapu změníš přiblížení.")
        line("Tažením přes scénu si stroj zvenku prohlédneš ze všech stran. Po puštění se kamera sama vrátí. Vpravo dole přepneš pohled a počasí. Podržením tlačítka pohledu zapneš filmový průlet.")
        line("Pauzu otevřeš nahoře u mapy nebo tlačítkem Zpět. Trojúhelníkem pokračuješ, kulatou šipkou začneš znovu a domečkem se vrátíš do menu. Pod ozubeným kolečkem upravíš citlivost.")
        line("Ve Volné kameře tažením změníš úhel, dvěma prsty přiblížení a klepnutím se vrátíš do pauzy.")
        line("Po nehodě spustí žlutá šipka nový let. Když ve volném letu uvidíš dvě šipky doleva, můžeš se vrátit pár sekund před náraz.")
        heading("Úkoly")
        for (type in AircraftType.entries) line("${type.title}  ·  ${type.mission}")
        content.addView(Button(context, null, 0, R.style.Action_Primary).apply {
            text = "Příště ukázat návod i ve hře"
            setOnClickListener {
                Records.resetTutorials(context)
                dismiss()
                Toast.makeText(activity, "Návod se ukáže před dalším letem.", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(14) })
        open("Jak se létá")
    }

    fun stats() {
        val t = Records.totals(context)
        val got = Records.achievements(context)
        val hours = (t.airTime / 3600f).toInt()
        val minutes = ((t.airTime % 3600f) / 60f).toInt()
        val km = String.format(Locale.ROOT, "%.1f", t.distance / 1000f).replace('.', ',')
        val summary = LinearLayout(context)
        fun metric(name: String, value: String) {
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(label(value, 18f, R.color.accent).apply { typeface = Typeface.DEFAULT_BOLD })
                addView(label(name, 13f, R.color.muted))
            }
            summary.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
        }
        metric("Letů", points(t.flights))
        metric("Ve vzduchu", "$hours h $minutes min")
        metric("Uletěno", "$km km")
        metric("Bodů", points(t.score))
        content.addView(summary)
        heading("Osobní rekordy")
        line("Rychlost ${(t.topSpeed * 3.6f).toInt()} km/h   ·   Kombo ×${t.bestCombo}")
        heading("Celkem")
        line("Kruhy ${t.rings}   ·   Brány ${t.gates}   ·   Cíle ${t.targets}   ·   Záchrany ${t.rescues}")
        line("Přistání ${t.landings}   ·   Akrobacie ${t.aerobatics}   ·   Těsné průlety ${t.closeCalls}")
        heading("Úspěchy   ${got.size} / ${Achievements.ALL.size}")
        for (item in Achievements.ALL) {
            val done = item.id in got
            val row = label("${item.title}  ·  ${item.desc}", 15f, if (done) R.color.accent else R.color.muted)
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(if (done) R.drawable.ic_chosen else R.drawable.ic_locked, 0, 0, 0)
            row.compoundDrawablePadding = dp(10)
            row.setPadding(0, dp(6), dp(6), dp(6))
            row.contentDescription = (if (done) "Splněno, " else "Nesplněno, ") + row.text
            content.addView(row)
        }
        open(context.getString(R.string.stats))
    }
}

internal fun pitchHelp(inverted: Boolean): String =
    if (inverted) "Pro stoupání nakloň horní hranu od sebe, pro klesání k sobě."
    else "Pro stoupání nakloň horní hranu k sobě, pro klesání od sebe."

/** V pauze nabídni jen volby, které se vztahují k právě rozehranému letu. */
internal fun bindTiltControls(view: View, tilt: TiltInput? = null, flight: FlightModel? = null) {
    val context = view.context
    val sensitivity = view.findViewById<SeekBar>(R.id.pauseSensitivity)
    val label = view.findViewById<TextView>(R.id.pauseSensitivityLabel)
    fun update(value: Int) {
        label.text = "$value · ${TiltInput.fullRollDeg(value).roundToInt()}°"
    }
    sensitivity.progress = Records.sensitivity(context)
    update(sensitivity.progress)
    sensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
            tilt?.sensitivity = value
            Records.setSensitivity(context, value)
            update(value)
        }
        override fun onStartTrackingTouch(bar: SeekBar) = Unit
        override fun onStopTrackingTouch(bar: SeekBar) = Unit
    })
    view.findViewById<CompoundButton>(R.id.pauseInvert).apply {
        isChecked = Records.invertPitch(context)
        setOnCheckedChangeListener { _, checked ->
            tilt?.invertPitch = checked
            Records.setInvertPitch(context, checked)
        }
    }
    view.findViewById<CompoundButton>(R.id.pauseCanyonAssist).apply {
        if (flight != null && (flight.type != AircraftType.FIGHTER || flight.world.map != MapType.CANYONS)) {
            visibility = View.GONE
            return@apply
        }
        isChecked = Records.canyonAssist(context)
        setOnCheckedChangeListener { _, enabled ->
            flight?.canyonAssist = enabled
            Records.setCanyonAssist(context, enabled)
        }
    }
}
