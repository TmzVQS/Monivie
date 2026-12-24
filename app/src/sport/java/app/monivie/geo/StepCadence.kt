package app.monivie.geo

import app.monivie.data.Sport

/**
 * Cadence (pas par minute) sans capteur, avec l'accéléromètre du téléphone et sans permission :
 * chaque pas donne un pic d'accélération. On lisse le signal, on compte les pics nets au-dessus
 * de la moyenne (au moins 250 ms entre deux, soit 240 pas/min au plus) sur les 10 dernières secondes.
 */
class StepCadence(private val windowMs: Long = 10_000) {
    private var smooth = Double.NaN
    private var mean = Double.NaN
    private var above = false
    private var lastStep: Long? = null
    private val steps = ArrayDeque<Long>()

    fun sample(t: Long, mag: Double) {
        smooth = if (smooth.isNaN()) mag else smooth + 0.3 * (mag - smooth)
        mean = if (mean.isNaN()) mag else mean + 0.02 * (mag - mean)
        val high = smooth > mean + 1.5
        if (high && !above && (lastStep?.let { t - it >= 250 } ?: true)) { steps.addLast(t); lastStep = t }
        above = if (above) smooth > mean + 0.5 else high
        while (steps.isNotEmpty() && t - steps.first() > windowMs) steps.removeFirst()
    }

    /** Pas par minute à l'instant [t], ou null si l'on ne marche ni ne court (moins de 6 pas récents). */
    fun cadence(t: Long): Double? {
        val recent = steps.filter { t - it <= windowMs }
        if (recent.size < 6) return null
        val span = (recent.last() - recent.first()) / 60_000.0
        if (span <= 0 || t - recent.last() > 3500) return null  // mesures livrées par paquets de 2 s
        return (recent.size - 1) / span
    }

    companion object {
        val SPORTS = setOf(Sport.RUNNING, Sport.TRAIL, Sport.WALKING, Sport.HIKING)
    }
}
