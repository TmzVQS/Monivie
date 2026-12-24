package app.monivie.geo

import app.monivie.data.Sport
import org.json.JSONArray

/**
 * Sauts en BMX, skate, roller ou VTT, avec l'accéléromètre du téléphone (dans une poche ou un sac) :
 * en l'air, le téléphone est en chute libre (accélération proche de 0), puis l'atterrissage donne un choc.
 * Temps en l'air t → hauteur du saut ≈ g·t²/8 (montée et descente symétriques).
 */
object Jumps {
    val SPORTS = setOf(Sport.BMX, Sport.SKATEBOARD, Sport.ROLLER, Sport.MTB)

    data class Jump(val t: Long, val air: Double) {
        /** Hauteur estimée (m). */
        val height get() = 9.81 * air * air / 8
    }

    /** Détecteur en continu : [sample] reçoit l'instant (ms) et la norme de l'accélération (m/s²). */
    class Detector(
        private val freeFall: Double = 3.5,
        private val minAir: Double = 0.18,
        private val maxAir: Double = 1.6,
        private val landing: Double = 17.0,
        private val landingWindowMs: Long = 250,
    ) {
        private var airStart = -1L
        private var pendingAir = 0.0
        private var pendingEnd = -1L

        fun sample(t: Long, mag: Double): Jump? {
            // Un saut terminé attend son choc d'atterrissage (sinon c'était un faux mouvement)
            if (pendingEnd >= 0) {
                if (mag >= landing) { val j = Jump(pendingEnd, pendingAir); pendingEnd = -1; return j }
                if (t - pendingEnd > landingWindowMs) pendingEnd = -1
            }
            if (mag < freeFall) {
                if (airStart < 0) airStart = t
            } else if (airStart >= 0) {
                val air = (t - airStart) / 1000.0
                airStart = -1
                if (air in minAir..maxAir) {
                    if (mag >= landing) return Jump(t, air)
                    pendingAir = air; pendingEnd = t
                }
            }
            return null
        }
    }

    data class Summary(val count: Int, val longest: Jump?, val totalAir: Double)

    fun summary(l: List<Jump>) = Summary(l.size, l.maxByOrNull { it.air }, l.sumOf { it.air })

    fun toJson(l: List<Jump>): String = JSONArray(l.map { JSONArray(listOf(it.t, it.air)) }).toString()
    fun fromJson(s: String?): List<Jump> = s?.let {
        runCatching { val a = JSONArray(it); (0 until a.length()).map { i -> a.getJSONArray(i).let { j -> Jump(j.getLong(0), j.getDouble(1)) } } }.getOrNull()
    } ?: emptyList()
}
