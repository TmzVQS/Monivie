package app.monivie.geo

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Longueurs comptées toutes seules : téléphone dans une pochette étanche à la ceinture (ou sous le bonnet),
 * le capteur d'orientation voit le corps faire demi-tour à chaque mur. Sans montre, sans réseau.
 */
class TurnDetector(private val minLapMs: Long) {
    private var sx = 0.0; private var sy = 0.0; private var lastT = -1L
    private var ref: Double? = null
    private var startT = -1L
    private var candidate = -1L
    private var lastLap = -1L

    /** Cap lissé (degrés), pour l'affichage et les tests. */
    val heading: Double get() = Math.toDegrees(atan2(sy, sx))

    /** [t] en ms, [headingDeg] le cap du téléphone. Renvoie l'instant du virage quand une longueur est finie, sinon null. */
    fun feed(t: Long, headingDeg: Double): Long? {
        val r = Math.toRadians(headingDeg)
        if (lastT < 0) { sx = cos(r); sy = sin(r); lastT = t; startT = t; lastLap = t; return null }
        val dt = (t - lastT).coerceIn(0, 1000) / 1000.0
        lastT = t
        val a = 1 - exp(-dt / SMOOTH_S)                 // moyenne circulaire glissante (≈ 1,5 s) : efface les mouvements de nage
        sx += (cos(r) - sx) * a; sy += (sin(r) - sy) * a
        val h = heading
        val reference = ref ?: run { if (t - startT >= 3000) ref = h; return null }
        if (diff(h, reference) >= TURN_DEG) {
            if (candidate < 0) candidate = t
            if (t - candidate >= CONFIRM_MS && candidate - lastLap >= minLapMs) {
                val at = candidate
                ref = h; lastLap = at; candidate = -1
                return at
            }
        } else candidate = -1
        return null
    }

    companion object {
        const val SMOOTH_S = 1.5
        const val TURN_DEG = 130.0
        const val CONFIRM_MS = 2500L
        fun diff(a: Double, b: Double): Double { val d = abs((a - b) % 360); return if (d > 180) 360 - d else d }
        /** Durée minimale d'une longueur : 0,4 s par mètre (très bon nageur : 25 m en 10 s). */
        fun minLap(poolM: Int) = poolM * 400L
    }
}

/** Écoute le capteur d'orientation tant que le comptage automatique est actif (écran éteint compris). */
class AutoLaps(context: Context, poolM: Int, private val onLap: (Long) -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val wake = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "monisport:longueurs")
    private val detector = TurnDetector(TurnDetector.minLap(poolM))
    private val rot = FloatArray(9); private val ori = FloatArray(3)
    /** Décalage entre l'horloge du capteur et l'heure murale, pour dater les longueurs. */
    private val wallOffset = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    val available get() = sensor != null
    private var lastLog = 0L

    fun start() {
        val s = sensor ?: return
        runCatching { wake.acquire(4 * 3600_000L) }
        sm.registerListener(this, s, 60_000)
    }

    fun stop() {
        sm.unregisterListener(this)
        runCatching { if (wake.isHeld) wake.release() }
    }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, e.values)
        SensorManager.getOrientation(rot, ori)
        val t = e.timestamp / 1_000_000 + wallOffset
        val h = Math.toDegrees(ori[0].toDouble())
        if (app.monivie.BuildConfig.DEBUG && t - lastLog > 2000) { lastLog = t; android.util.Log.d("MoniLongueurs", "cap %.0f° (lissé %.0f°)".format(h, detector.heading)) }
        detector.feed(t, h)?.let(onLap)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
