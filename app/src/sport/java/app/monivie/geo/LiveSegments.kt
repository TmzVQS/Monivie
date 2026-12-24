package app.monivie.geo

/**
 * Segments en direct (comme les « Live Segments » de Strava, sans abonnement ni réseau) :
 * on annonce le départ d'un segment déjà créé, puis le temps à l'arrivée, comparé au record.
 * Le passage officiel est recalculé après la sortie par [Segments.match] ; ici on vise le direct.
 */
class LiveSegments(segments: List<Pair<Segment, Double?>>) {
    private class Target(val seg: Segment, val best: Double?, val checks: List<GeoPoint>)
    private val targets = segments.filter { it.first.points.size >= 2 }.map { (s, b) -> Target(s, b, densify(s.points, 10.0)) }

    sealed class Event {
        data class Start(val segment: Segment, val best: Double?) : Event()
        data class Finish(val segment: Segment, val seconds: Double, val best: Double?) : Event() {
            val record get() = best == null || seconds < best
        }
        data class Abandon(val segment: Segment) : Event()
    }

    /** Segment en cours, pour l'écran : nom, départ (ms) et record. */
    data class Active(val segment: Segment, val startT: Long, val best: Double?)
    var active: Active? = null; private set
    private var target: Target? = null
    private var startCum = 0.0
    private var startDist = Double.MAX_VALUE
    private var offCount = 0
    private var endDist = Double.MAX_VALUE
    private var endT = 0L

    /** Nouvelle position gardée ([p] horodaté), [cum] = distance parcourue depuis le départ de la sortie. */
    fun update(p: GeoPoint, cum: Double): Event? {
        val t = p.t ?: return null
        val cur = target
        if (cur != null) {
            val dStart = Geo.distance(p, cur.seg.points.first())
            // Encore dans la zone de départ et plus près : le vrai départ est ici
            if (cum - startCum < 60 && dStart <= Segments.END_RADIUS && dStart <= startDist) {
                startDist = dStart; startCum = cum; active = active?.copy(startT = t)
                return null
            }
            val done = cum - startCum
            // Arrivée : au point le plus proche de la fin (on le sait quand on s'en éloigne)
            val dEnd = Geo.distance(p, cur.seg.points.last())
            if (done >= cur.seg.meters * 0.7 && dEnd <= Segments.END_RADIUS && dEnd <= endDist) { endDist = dEnd; endT = t; return null }
            if (endT != 0L) {
                val a = active!!; val e = endT
                stop()
                return Event.Finish(cur.seg, (e - a.startT) / 1000.0, cur.best)
            }
            // Sorti du couloir du segment, ou bien trop long : abandonné
            offCount = if (nearest(cur.checks, p) > Segments.CORRIDOR + 20) offCount + 1 else 0
            if (offCount >= 3 || done > cur.seg.meters * 1.5 + 100) { stop(); return Event.Abandon(cur.seg) }
            return null
        }
        for (tg in targets) {
            val d = Geo.distance(p, tg.seg.points.first())
            if (d <= Segments.END_RADIUS) {
                target = tg; startCum = cum; startDist = d; offCount = 0
                active = Active(tg.seg, t, tg.best)
                return Event.Start(tg.seg, tg.best)
            }
        }
        return null
    }

    private fun stop() { target = null; active = null; startDist = Double.MAX_VALUE; offCount = 0; endDist = Double.MAX_VALUE; endT = 0L }

    private fun nearest(pts: List<GeoPoint>, p: GeoPoint): Double {
        var best = Double.MAX_VALUE
        for (q in pts) {
            if (kotlin.math.abs(q.lat - p.lat) * 111_000 >= best) continue
            val d = Geo.distance(p, q); if (d < best) best = d
        }
        return best
    }

    companion object {
        fun say(e: Event): String? = when (e) {
            is Event.Start -> "Segment ${e.segment.name}, c'est parti." + (e.best?.let { " Record : " + Voice.duration(it) + "." } ?: "")
            is Event.Finish -> "Segment ${e.segment.name} : " + Voice.duration(e.seconds) + ". " + when {
                e.best == null -> "Premier temps."
                e.record -> "Nouveau record, " + Voice.duration(e.best - e.seconds) + " de mieux !"
                else -> Voice.duration(e.seconds - e.best) + " de plus que le record."
            }
            is Event.Abandon -> null
        }
    }
}
