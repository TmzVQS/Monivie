package app.monivie.geo

import kotlin.math.roundToInt

/**
 * Dynamique de course depuis la trace : cadence (capteur ou accéléromètre du téléphone) et vitesse GPS
 * donnent la longueur de foulée, kilomètre par kilomètre, et ce qu'elle dit de la fatigue.
 */
object RunDynamics {
    data class Km(val index: Int, val cadence: Double, val stride: Double, val paceSec: Double)
    data class Result(val cadence: Double, val stride: Double, val kms: List<Km>, val advice: List<String>)

    private const val MIN_SPEED = 1.6      // m/s : en dessous, c'est de la marche ou un arrêt
    private const val MAX_SPEED = 8.0      // au-dessus : saut GPS

    fun of(points: List<GeoPoint>): Result? {
        var time = 0.0; var steps = 0.0; var dist = 0.0
        val kms = mutableListOf<Km>()
        var kmT = 0.0; var kmSteps = 0.0; var kmD = 0.0
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            val ta = a.t ?: continue; val tb = b.t ?: continue
            val dt = (tb - ta) / 1000.0
            val cad = b.cad ?: a.cad ?: continue
            if (dt <= 0 || dt > 30 || cad < 100 || cad > 240) continue
            val d = Geo.distance(a, b)
            val v = d / dt
            if (v < MIN_SPEED || v > MAX_SPEED) continue
            val s = cad / 60 * dt
            time += dt; steps += s; dist += d
            kmT += dt; kmSteps += s; kmD += d
            if (kmD >= 1000) {
                kms += Km(kms.size + 1, kmSteps / kmT * 60, kmD / kmSteps, kmT / kmD * 1000)
                kmT = 0.0; kmSteps = 0.0; kmD = 0.0
            }
        }
        if (time < 60 || steps <= 0) return null
        val cadence = steps / time * 60
        val stride = dist / steps
        return Result(cadence, stride, kms, advice(cadence, kms))
    }

    fun advice(cadence: Double, kms: List<Km>): List<String> = buildList {
        if (cadence < 160) add("Cadence plutôt basse (${cadence.roundToInt()} pas/min) : des pas un peu plus courts et plus rapides (+5 %) réduisent les chocs sur les genoux.")
        else if (cadence >= 175) add("Bonne cadence (${cadence.roundToInt()} pas/min) : foulée rapide et économe.")
        if (kms.size >= 3) {
            val n = maxOf(1, kms.size / 3)
            val first = kms.take(n); val last = kms.takeLast(n)
            val dc = last.map { it.cadence }.average() / first.map { it.cadence }.average() - 1
            val ds = last.map { it.stride }.average() / first.map { it.stride }.average() - 1
            if (ds <= -0.06) add("Votre foulée raccourcit en fin de sortie (${pct(ds)}) : c'est souvent la fatigue des mollets et des hanches. Le renforcement et les sorties longues aident.")
            if (dc <= -0.04) add("Votre cadence baisse en fin de sortie (${pct(dc)}) : pensez à garder des pas rapides quand la fatigue arrive.")
            if (ds > -0.06 && dc > -0.04) add("Foulée et cadence tenues du début à la fin : bonne endurance.")
        }
    }

    private fun pct(x: Double) = (if (x < 0) "−" else "+") + kotlin.math.abs((x * 100).roundToInt()) + " %"
}
