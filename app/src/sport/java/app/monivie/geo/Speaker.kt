package app.monivie.geo

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.monivie.BuildConfig
import java.util.Locale

/**
 * La voix du coach : la synthèse vocale du téléphone (hors ligne), qui baisse la musique le temps
 * de parler. Sans voix française installée (GrapheneOS n'en a pas d'office), [ready] reste faux et
 * l'appli le dit dans les réglages du coach.
 */
class Speaker(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var tts: TextToSpeech? = null
    @Volatile var ready = false; private set
    @Volatile var failed = false; private set
    private val pending = ArrayList<String>()
    private var focus: AudioFocusRequest? = null

    init {
        tts = TextToSpeech(app) { status ->
            val t = tts
            if (status != TextToSpeech.SUCCESS || t == null) { failed = true; return@TextToSpeech }
            val lang = t.setLanguage(Locale.FRANCE).takeIf { it >= TextToSpeech.LANG_AVAILABLE } ?: t.setLanguage(Locale.FRENCH)
            if (lang < TextToSpeech.LANG_AVAILABLE) { failed = true; return@TextToSpeech }
            t.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) { if (t.isSpeaking.not()) release() }
                @Deprecated("API 21") override fun onError(id: String?) { release() }
            })
            ready = true
            synchronized(pending) { pending.forEach { say(it) }; pending.clear() }
        }
    }

    /** Dit [text] après ce qui est en cours (la musique baisse le temps de la phrase). */
    fun say(text: String) {
        val t = tts ?: return
        if (BuildConfig.DEBUG) android.util.Log.d("MoniCoach", text)
        if (!ready) { if (!failed) synchronized(pending) { pending += text }; return }
        grab()
        t.speak(text, TextToSpeech.QUEUE_ADD, null, "coach-" + System.nanoTime())
    }

    /** Deux petites vibrations (changement d'étape d'un fractionné : utile même sans écouteurs). */
    fun buzz() {
        val v = if (Build.VERSION.SDK_INT >= 31) (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") (app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
        runCatching { v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 180, 120, 180), -1)) }
    }

    private fun grab() {
        if (focus != null) return
        val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build()
        focus = r
        audio.requestAudioFocus(r)
    }

    private fun release() { focus?.let { audio.abandonAudioFocusRequest(it) }; focus = null }

    fun shutdown() { release(); runCatching { tts?.shutdown() }; tts = null; ready = false }
}
