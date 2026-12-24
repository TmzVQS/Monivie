package app.monivie.geo

import kotlin.math.pow

/**
 * Alerte orage sans réseau (comme celle des montres Garmin) : le baromètre du téléphone donne la pression ;
 * on la ramène au niveau de la mer avec l'altitude GPS (sinon chaque montée ressemblerait à une dépression),
 * on la moyenne par tranches de 10 min, et on prévient une fois si elle baisse vite :
 * au moins [dropHpa] hPa sur [overMs] (par défaut 3 hPa en 1 h 30, soit plus de 2 hPa/h).
 */
class StormWatch(private val dropHpa: Double = 3.0, private val overMs: Long = 90 * 60_000L) {
    private val buckets = ArrayList<Pair<Long, Double>>()   // début de tranche, moyenne
    private var sum = 0.0; private var n = 0; private var bucketStart = -1L
    var warned = false; private set

    /** Pression ramenée au niveau de la mer (hPa) depuis la pression mesurée et l'altitude (m). */
    fun seaLevel(pressure: Double, altitude: Double) = pressure / (1 - altitude / 44330.0).pow(5.255)

    /** Nouvelle mesure. Renvoie la baisse (hPa) la première fois qu'elle dépasse le seuil, sinon null. */
    fun sample(t: Long, pressure: Double, altitude: Double?): Double? {
        if (altitude == null || pressure < 300 || pressure > 1100) return null
        val p = seaLevel(pressure, altitude)
        if (bucketStart < 0) bucketStart = t
        if (t - bucketStart >= 10 * 60_000L) {
            if (n > 0) buckets += bucketStart to sum / n
            sum = 0.0; n = 0; bucketStart = t
            while (buckets.size > 30) buckets.removeAt(0)
            return check()
        }
        sum += p; n++
        return null
    }

    private fun check(): Double? {
        if (warned || buckets.size < 2) return null
        val last = buckets.last()
        // La tranche la plus ancienne dans la fenêtre : on compare à elle
        val ref = buckets.firstOrNull { last.first - it.first <= overMs } ?: return null
        if (last.first - ref.first < overMs / 2) return null
        val drop = ref.second - last.second
        if (drop >= dropHpa * (last.first - ref.first) / overMs) { warned = true; return drop }
        return null
    }

    companion object {
        fun say(drop: Double) = "Attention, la pression baisse vite, moins " + Math.round(drop) +
            " hectopascals : le temps se dégrade, risque d'orage. Pensez à rentrer ou à vous mettre à l'abri."
    }
}
