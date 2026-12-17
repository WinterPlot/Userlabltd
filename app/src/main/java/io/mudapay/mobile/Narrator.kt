package io.mudapay.mobile

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * Custom narrator: the phone says out loud what happened to the money. Off until the member turns it on.
 * He chooses the voice, speed, pitch, an opening phrase, whether amounts are spoken and whether app messages are read.
 * Uses the phone's own text-to-speech (works offline) and stays quiet in silent / vibrate mode.
 */
object Narrator {
    private var app: Context? = null
    private var prefs: SharedPreferences? = null
    private var tts: TextToSpeech? = null
    var ready by mutableStateOf(false)
        private set
    private var waiting: String? = null
    private var lastText = ""
    private var lastAt = 0L
    private val main = Handler(Looper.getMainLooper())

    var enabled by mutableStateOf(false); private set
    var amounts by mutableStateOf(true); private set
    var popups by mutableStateOf(false); private set
    var speed by mutableStateOf(1f); private set
    var pitch by mutableStateOf(1f); private set
    var opening by mutableStateOf(""); private set
    var voice by mutableStateOf(""); private set

    fun init(ctx: Context) {
        app = ctx.applicationContext
        val p = app!!.getSharedPreferences("mudapay_narrator", Context.MODE_PRIVATE)
        prefs = p
        enabled = p.getBoolean("on", false)
        amounts = p.getBoolean("amounts", true)
        popups = p.getBoolean("popups", false)
        speed = p.getFloat("speed", 1f)
        pitch = p.getFloat("pitch", 1f)
        opening = p.getString("opening", "") ?: ""
        voice = p.getString("voice", "") ?: ""
    }

    private fun save() {
        prefs?.edit()?.putBoolean("on", enabled)?.putBoolean("amounts", amounts)?.putBoolean("popups", popups)
            ?.putFloat("speed", speed)?.putFloat("pitch", pitch)?.putString("opening", opening)?.putString("voice", voice)?.apply()
    }

    fun changeEnabled(v: Boolean) { enabled = v; save(); if (v) start() else tts?.stop() }
    fun changeAmounts(v: Boolean) { amounts = v; save() }
    fun changePopups(v: Boolean) { popups = v; save() }
    fun changeSpeed(v: Float) { speed = v; save() }
    fun changePitch(v: Float) { pitch = v; save() }
    fun changeOpening(v: String) { opening = v.take(40); save() }
    fun changeVoice(v: String) { voice = v; save() }

    fun start() {
        val c = app ?: return
        if (tts != null) return
        tts = TextToSpeech(c) { status ->
            main.post {
                if (status == TextToSpeech.SUCCESS) {
                    ready = true
                    waiting?.let { waiting = null; speakNow(it) }
                } else { tts = null; waiting = null }
            }
        }
    }

    private fun locale(): Locale = when (AppLanguage.current) {
        "fr" -> Locale.FRANCE
        "cs" -> Locale("cs", "CZ")
        "ha" -> Locale("ha", "NG")
        "pt" -> Locale("pt", "BR")
        "sw" -> Locale("sw", "TZ")
        "rw" -> Locale("rw", "RW")
        else -> Locale.US
    }

    /** Offline voices of the app's language, as id -> label. */
    fun voices(): List<Pair<String, String>> = try {
        tts?.voices.orEmpty()
            .filter { it.locale.language == locale().language && !it.isNetworkConnectionRequired }
            .sortedBy { it.name }
            .mapIndexed { i, v -> v.name to "${L("Voice")} ${i + 1} (${v.locale.displayCountry})" }
    } catch (e: Exception) { emptyList() }

    /** A completed transaction. The same sentence within 20 s (seen in the app and in a push) is said once. */
    fun transaction(type: String, amountText: String?) {
        val what = when (type) {
            "payment_transfer_in" -> "Money received"
            "payment_transfer_out" -> "Money sent"
            "payment_deposit" -> "Deposit completed"
            "withdrawal_paid" -> "Withdrawal paid"
            else -> return
        }
        say(L(what) + if (amounts && !amountText.isNullOrBlank()) ". $amountText" else "")
    }

    /** The first "SYMBOL 1,234" in a notification title or body. */
    fun amountIn(text: String): String? {
        val sym = Session.user?.str("symbol").orEmpty()
        if (sym.isEmpty()) return null
        return Regex(Regex.escape(sym) + "\\s?\\d[\\d,. \u00a0]*\\d|" + Regex.escape(sym) + "\\s?\\d").find(text)?.value
    }

    fun popup(text: String) { if (popups) say(text) }

    private fun say(text: String) {
        if (!enabled) return
        val now = System.currentTimeMillis()
        if (text == lastText && now - lastAt < 20000L) return
        lastText = text; lastAt = now
        // after the "money done" sound, not on top of it
        main.postDelayed({ speakNow(text) }, 900L)
    }

    fun test() { speakNow(L("Money received") + if (amounts) ". " + money(Session.user?.str("symbol").orEmpty(), 5000.0) else "") }

    private fun speakNow(text: String) {
        val c = app ?: return
        val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val t = tts
        if (t == null || !ready) { waiting = text; start(); return }
        try {
            val r = t.setLanguage(locale())
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) t.setLanguage(Locale.US)
            t.voices?.firstOrNull { it.name == voice && it.locale.language == locale().language }?.let { t.voice = it }
            t.setSpeechRate(speed)
            t.setPitch(pitch)
            t.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            val full = if (opening.isBlank()) text else "${opening.trim()}. $text"
            t.speak(full, TextToSpeech.QUEUE_ADD, null, "narrator_" + System.nanoTime())
        } catch (e: Throwable) { ErrorReporter.nonFatal(e, "Narrator.speak") }
    }
}

@Composable
private fun NarratorToggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun NarratorSettings() {
    LaunchedEffect(Unit) { Narrator.start() }
    Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(L("Narrator"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(L("Your phone says out loud when money arrives or leaves. Silent in silent or vibrate mode."), color = Muted, fontSize = 12.sp)
        NarratorToggle(L("Use narrator"), Narrator.enabled) { Narrator.changeEnabled(it) }
        if (Narrator.enabled) {
            NarratorToggle(L("Say amounts"), Narrator.amounts) { Narrator.changeAmounts(it) }
            NarratorToggle(L("Read app messages"), Narrator.popups) { Narrator.changePopups(it) }
            InputField(L("Opening phrase (e.g. Boss)"), Narrator.opening, { Narrator.changeOpening(it) })
            val list = if (Narrator.ready) Narrator.voices() else emptyList()
            if (list.isNotEmpty()) Dropdown(L("Voice"), Narrator.voice, listOf("" to L("Default")) + list) { Narrator.changeVoice(it) }
            Text(L("Speed"), color = Muted, fontSize = 12.sp)
            Slider(value = Narrator.speed, onValueChange = { Narrator.changeSpeed(it) }, valueRange = 0.6f..1.6f)
            Text(L("Pitch"), color = Muted, fontSize = 12.sp)
            Slider(value = Narrator.pitch, onValueChange = { Narrator.changePitch(it) }, valueRange = 0.6f..1.6f)
            PrimaryButton(softCase(L("TEST THE NARRATOR")), { Narrator.test() }, icon = MudaIcons.NotificationsActive)
        }
    }
}
