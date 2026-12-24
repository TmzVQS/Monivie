package app.monivie.geo

/**
 * Hors parcours, pour le prévenir à la voix (écran éteint, téléphone dans le sac) :
 * on le dit après [needed] positions d'affilée à plus de [limitM] du parcours, et on dit aussi quand on y revient
 * (moins de [limitM] − 20 m, pour ne pas répéter au bord de la limite).
 */
class OffRoute(route: List<GeoPoint>, private val limitM: Double = 60.0, private val needed: Int = 3) {
    private val pts = densify(route, 10.0)
    var off = false; private set
    private var count = 0

    fun distance(lat: Double, lon: Double): Double {
        var best = Double.MAX_VALUE
        for (p in pts) {
            // Écart en latitude seul déjà trop grand : on saute le calcul complet
            if (kotlin.math.abs(p.lat - lat) * 111_000 >= best) continue
            val d = Geo.distance(lat, lon, p.lat, p.lon)
            if (d < best) best = d
        }
        return best
    }

    /** true quand on vient de sortir du parcours, false quand on vient d'y revenir, null sinon. */
    fun check(lat: Double, lon: Double): Boolean? {
        val d = distance(lat, lon)
        if (!off) {
            count = if (d > limitM) count + 1 else 0
            if (count >= needed) { off = true; count = 0; return true }
        } else if (d < limitM - 20) { off = false; return false }
        return null
    }

    companion object {
        /** Le chemin du retour : la trace déjà faite, à l'envers. */
        fun backtrack(points: List<GeoPoint>, upTo: Int): List<GeoPoint> = points.take(upTo).reversed()
    }
}
