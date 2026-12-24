package app.monivie.geo

import android.media.AudioManager
import app.monivie.data.Sport
import android.media.ToneGenerator
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock

/**
 * Métronome de cadence (comme Runna ou les montres Garmin) : un bip court à chaque pas, à [spm] pas par minute.
 * Le son se mélange à la musique (pas de prise du focus audio). Tourne sur son propre fil, à heure fixe (pas de dérive).
 */
class Metronome(private val spm: Int) {
    private var thread: HandlerThread? = null
    private var tone: ToneGenerator? = null
    private var next = 0L

    val periodMs get() = 60_000.0 / spm

    fun start() {
        if (thread != null || spm !in MIN..MAX) return
        val t = HandlerThread("metronome").also { it.start() }; thread = t
        tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 55) }.getOrNull()
        val h = Handler(t.looper)
        var k = 0L
        val t0 = SystemClock.uptimeMillis() + 300
        val beat = object : Runnable {
            override fun run() {
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 35)
                k++
                next = t0 + (k * periodMs).toLong()
                h.postAtTime(this, next)
            }
        }
        h.postAtTime(beat, t0)
    }

    fun stop() {
        thread?.quitSafely(); thread = null
        runCatching { tone?.release() }; tone = null
    }

    companion object {
        const val MIN = 120; const val MAX = 210
        val SPORTS = setOf(Sport.RUNNING, Sport.TRAIL, Sport.TREADMILL)
    }
}
