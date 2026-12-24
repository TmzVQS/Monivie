package app.monivie.geo

import app.monivie.data.Sport
import app.monivie.data.Workout
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.max

// ---------------------------------------------------------------- Objectifs

/** Un objectif : « 20 km de course par semaine », « 50 h de sport cette année »… */
data class Goal(
    val id: String,
    val period: Period,
    val metric: Metric,
    val target: Double,
    /** Sport visé, ou null pour tous. */
    val sport: Sport? = null,
) {
    enum class Period(val key: String, val label: String, val adjective: String) {
        WEEK("semaine", "Semaine", "cette semaine"), MONTH("mois", "Mois", "ce mois-ci"), YEAR("annee", "Année", "cette année");
        /** Premier et dernier jour de la période qui contient [day]. */
        fun range(day: LocalDate): ClosedRange<LocalDate> = when (this) {
            WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it..it.plusDays(6) }
            MONTH -> day.withDayOfMonth(1).let { it..it.plusMonths(1).minusDays(1) }
            YEAR -> day.withDayOfYear(1).let { it..it.plusYears(1).minusDays(1) }
        }
    }

    enum class Metric(val key: String, val label: String, val unit: String) {
        DISTANCE("distance", "Distance", "km"), DURATION("duree", "Durée", "h"), ASCENT("denivele", "Dénivelé", "m"), COUNT("sorties", "Sorties", "");
        /** Valeur d'une séance dans l'unité affichée. */
        fun of(w: Workout): Double = when (this) {
            DISTANCE -> (w.distanceM ?: 0.0) / 1000
            DURATION -> w.minutes / 60
            ASCENT -> w.ascentM ?: 0.0
            COUNT -> 1.0
        }
    }

    /** Où on en est : fait, et part de l'objectif (0..1+). */
    fun progress(workouts: List<Workout>, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Pair<Double, Double> {
        val r = period.range(day)
        val done = workouts.filter { (sport == null || it.sport == sport) && it.start.atZone(zone).toLocalDate() in r }.sumOf { metric.of(it) }
        return done to (if (target > 0) done / target else 0.0)
    }

    /**
     * Rythme : ce qu'il faudrait avoir fait aujourd'hui pour finir pile à l'heure (part du temps
     * écoulé × objectif). Sert à dire « en avance » ou « en retard ».
     */
    fun expectedBy(day: LocalDate): Double {
        val r = period.range(day)
        val total = r.endInclusive.toEpochDay() - r.start.toEpochDay() + 1
        val elapsed = day.toEpochDay() - r.start.toEpochDay() + 1
        return target * elapsed / total
    }

    fun title(): String = buildString {
        append(when (metric) {
            Metric.DISTANCE -> fmt(target) + " km"
            Metric.DURATION -> fmt(target) + " h"
            Metric.ASCENT -> fmt(target) + " m de D+"
            Metric.COUNT -> fmt(target) + " sortie" + (if (target > 1) "s" else "")
        })
        sport?.let { append(" · " + it.label.lowercase()) }
        append(" par " + when (period) { Period.WEEK -> "semaine"; Period.MONTH -> "mois"; Period.YEAR -> "an" })
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("periode", period.key).put("mesure", metric.key).put("cible", target)
        .put("sport", sport?.key ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject) = Goal(
            o.getString("id"), Period.entries.first { it.key == o.getString("periode") }, Metric.entries.first { it.key == o.getString("mesure") },
            o.getDouble("cible"), o.optString("sport").takeIf { it.isNotEmpty() && it != "null" }?.let { Sport.of(it) },
        )
        fun listFromJson(s: String?): List<Goal> = s?.let { runCatching { JSONArray(it).objects().map(::fromJson) }.getOrNull() } ?: emptyList()
        fun listToJson(l: List<Goal>): String = JSONArray(l.map { it.toJson() }).toString()
    }
}

private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else String.format(java.util.Locale.FRANCE, "%.1f", v)

// ---------------------------------------------------------------- Matériel

/** Chaussures, vélo… : les km s'additionnent à chaque sortie, avec une alerte d'usure. */
data class Gear(
    val id: String,
    val name: String,
    val kind: Kind,
    /** Sports pour lesquels il est choisi d'office. */
    val defaultFor: Set<Sport> = emptySet(),
    /** Km déjà faits avant de l'ajouter. */
    val startKm: Double = 0.0,
    /** Alerte d'usure (km), ou null. */
    val limitKm: Double? = null,
    val retired: Boolean = false,
) {
    enum class Kind(val key: String, val label: String, val defaultLimit: Double?) {
        SHOES("chaussures", "Chaussures", 700.0), BIKE("velo", "Vélo", null), OTHER("autre", "Autre", null)
    }

    /** Km au total, d'après les distances des sorties où il était. */
    fun km(workouts: Collection<Workout>): Double = startKm + workouts.sumOf { it.distanceM ?: 0.0 } / 1000

    /** Usé : au-delà de la limite d'usure. */
    fun worn(km: Double) = limitKm != null && km >= limitKm

    fun toJson(): JSONObject = JSONObject().put("id", id).put("nom", name).put("type", kind.key)
        .put("sports", JSONArray(defaultFor.map { it.key })).put("depart", startKm).put("limite", limitKm ?: JSONObject.NULL).put("retire", retired)

    companion object {
        fun fromJson(o: JSONObject) = Gear(
            o.getString("id"), o.getString("nom"), Kind.entries.firstOrNull { it.key == o.optString("type") } ?: Kind.OTHER,
            (o.optJSONArray("sports") ?: JSONArray()).let { a -> (0 until a.length()).map { Sport.of(a.getString(it)) }.toSet() },
            o.optDouble("depart", 0.0), if (o.isNull("limite")) null else o.optDouble("limite"), o.optBoolean("retire"),
        )
        fun listFromJson(s: String?): List<Gear> = s?.let { runCatching { JSONArray(it).objects().map(::fromJson) }.getOrNull() } ?: emptyList()
        fun listToJson(l: List<Gear>): String = JSONArray(l.map { it.toJson() }).toString()

        /** Matériel choisi d'office pour un sport : celui qui le vise, pas à la retraite. */
        fun defaultFor(list: List<Gear>, sport: Sport): Gear? = list.firstOrNull { !it.retired && sport in it.defaultFor }
    }
}

// ---------------------------------------------------------------- Tours

/** Un tour (bouton « Tour » pendant l'enregistrement), entre deux instants. */
data class Lap(val number: Int, val meters: Double, val seconds: Double, val avgHr: Double?) {
    val speed get() = if (seconds > 0) meters / seconds else 0.0
}

object Laps {
    /**
     * Tours d'une trace d'après les instants où le bouton a été touché ([marks], ms). Le dernier
     * tour va jusqu'à la fin. Le temps compté est le temps en mouvement, comme pour les kilomètres.
     */
    fun of(points: List<GeoPoint>, marks: List<Long>): List<Lap> {
        if (points.size < 2 || marks.isEmpty() || points.any { it.t == null }) return emptyList()
        val bounds = marks.sorted().filter { it > points.first().t!! && it < points.last().t!! }
        if (bounds.isEmpty()) return emptyList()
        val out = ArrayList<Lap>()
        var k = 0
        var dist = 0.0; var secs = 0.0; val hrs = ArrayList<Double>()
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            while (k < bounds.size && b.t!! > bounds[k]) {
                out += Lap(out.size + 1, dist, secs, hrs.takeIf { it.isNotEmpty() }?.average())
                dist = 0.0; secs = 0.0; hrs.clear(); k++
            }
            if (a.seg != b.seg) continue
            val d = Geo.distance(a, b); val dt = (b.t!! - a.t!!) / 1000.0
            if (dt <= 0) continue
            dist += d
            if (dt <= 10 || d / dt > 0.5) secs += dt
            b.hr?.let { hrs += it }
        }
        out += Lap(out.size + 1, dist, secs, hrs.takeIf { it.isNotEmpty() }?.average())
        return out.filter { it.meters > 0 || it.seconds > 0 }.mapIndexed { i, l -> l.copy(number = i + 1) }
    }

    fun toJson(marks: List<Long>): String = JSONArray(marks).toString()
    fun fromJson(s: String?): List<Long> = s?.let { runCatching { JSONArray(it).let { a -> (0 until a.length()).map { a.getLong(it) } } }.getOrNull() } ?: emptyList()
}

// ---------------------------------------------------------------- Segments

/** Un morceau de parcours choisi dans une sortie (une côte, un tour de lac…) : chaque passage est chronométré. */
data class Segment(val id: String, val name: String, val sport: Sport, val points: List<GeoPoint>, val created: Long) {
    val meters: Double = Geo.length(points)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("nom", name).put("sport", sport.key).put("cree", created)
        .put("points", JSONArray(points.map { JSONArray(listOf(it.lat, it.lon, it.ele ?: JSONObject.NULL)) }))

    companion object {
        fun fromJson(o: JSONObject): Segment {
            val a = o.getJSONArray("points")
            val pts = (0 until a.length()).map { i -> a.getJSONArray(i).let { p -> GeoPoint(p.getDouble(0), p.getDouble(1), if (p.isNull(2)) null else p.getDouble(2)) } }
            return Segment(o.getString("id"), o.getString("nom"), Sport.of(o.optString("sport")), pts, o.optLong("cree"))
        }
    }
}

/** Un passage sur un segment. */
data class SegmentEffort(val trackId: String, val start: Long, val seconds: Double, val avgHr: Double? = null) {
    fun toJson(): JSONObject = JSONObject().put("trace", trackId).put("debut", start).put("s", seconds).put("fc", avgHr ?: JSONObject.NULL)
    companion object {
        fun fromJson(o: JSONObject) = SegmentEffort(o.getString("trace"), o.getLong("debut"), o.getDouble("s"), if (o.isNull("fc")) null else o.optDouble("fc"))
        fun listFromJson(s: String?): List<SegmentEffort> = s?.let { runCatching { JSONArray(it).objects().map(::fromJson) }.getOrNull() } ?: emptyList()
        fun listToJson(l: List<SegmentEffort>): String = JSONArray(l.map { it.toJson() }).toString()
    }
}

object Segments {
    /** Distance (m) au départ ou à l'arrivée pour compter un passage. */
    const val END_RADIUS = 25.0
    /** Écart maximal (m) entre la trace et le segment, partout sur le segment. */
    const val CORRIDOR = 40.0

    /** Morceau de [points] entre les indices [from] et [to], simplifié pour la comparaison. */
    fun cut(points: List<GeoPoint>, from: Int, to: Int): List<GeoPoint> =
        Geo.simplify(points.subList(from.coerceIn(0, points.lastIndex), (to + 1).coerceIn(1, points.size)).map { it.copy(t = null, hr = null, cad = null, power = null, seg = 0) }, 3.0)

    /**
     * Passages de la trace [track] (horodatée) sur [segment] : départ à moins de [END_RADIUS] m,
     * arrivée aussi, dans l'ordre, et la trace reste à moins de [CORRIDOR] m de tout le segment
     * (un raccourci ne compte pas). Deux passages ne se chevauchent pas.
     */
    fun match(segment: List<GeoPoint>, track: List<GeoPoint>): List<IntRange> {
        if (segment.size < 2 || track.size < 2 || track.any { it.t == null }) return emptyList()
        val len = Geo.length(segment)
        val start = segment.first(); val end = segment.last()
        // Rien près du segment : on s'arrête vite (la plupart des sorties)
        val box = Bounds.of(segment)!!
        val pad = 0.001
        if (track.none { it.lat in box.south - pad..box.north + pad && it.lon in box.west - pad..box.east + pad }) return emptyList()
        val cum = Geo.cumulative(track)
        val checks = Geo.resample(segment, 25.0).map { it.second }
        val out = ArrayList<IntRange>()
        var i = 0
        while (i < track.size) {
            if (Geo.distance(track[i], start) > END_RADIUS) { i++; continue }
            // Le point le plus proche du départ dans ce passage
            var s = i
            while (s + 1 < track.size && Geo.distance(track[s + 1], start) <= END_RADIUS && Geo.distance(track[s + 1], start) <= Geo.distance(track[s], start)) s++
            // L'arrivée : le premier point proche après une distance plausible, puis le plus proche
            var e = -1
            var j = s + 1
            while (j < track.size && cum[j] - cum[s] <= len * 1.5 + 100) {
                if (cum[j] - cum[s] >= len * 0.7 && Geo.distance(track[j], end) <= END_RADIUS) {
                    e = j
                    while (e + 1 < track.size && Geo.distance(track[e + 1], end) < Geo.distance(track[e], end)) e++
                    break
                }
                j++
            }
            if (e > s && follows(checks, track.subList(s, e + 1))) {
                out += s..e
                i = e + 1
            } else i = s + 1
        }
        return out
    }

    /** Chaque point de contrôle du segment a un point de la trace à moins de [CORRIDOR] m (dans l'ordre). */
    private fun follows(checks: List<GeoPoint>, part: List<GeoPoint>): Boolean {
        var k = 0
        for (c in checks) {
            var found = false
            var j = max(0, k - 3)
            while (j < part.size) {
                if (Geo.distance(part[j], c) <= CORRIDOR) { found = true; k = j; break }
                j++
            }
            if (!found) return false
        }
        return true
    }

    /** Passages chronométrés (temps réel entre le départ et l'arrivée, comme Strava). */
    fun efforts(segment: List<GeoPoint>, trackId: String, track: List<GeoPoint>): List<SegmentEffort> = match(segment, track).map { r ->
        val hrs = track.subList(r.first, r.last + 1).mapNotNull { it.hr }
        SegmentEffort(trackId, track[r.first].t!!, (track[r.last].t!! - track[r.first].t!!) / 1000.0, hrs.takeIf { it.isNotEmpty() }?.average())
    }
}

/** Sports qui se comparent entre eux sur un segment (course et trail, vélo et VTT…). */
fun Sport.family(): Set<Sport> = when (this) {
    Sport.RUNNING, Sport.TRAIL, Sport.TREADMILL -> setOf(Sport.RUNNING, Sport.TRAIL)
    Sport.WALKING, Sport.HIKING -> setOf(Sport.WALKING, Sport.HIKING)
    Sport.CYCLING, Sport.MTB -> setOf(Sport.CYCLING, Sport.MTB)
    else -> setOf(this)
}

// ---------------------------------------------------------------- Confidentialité

object Privacy {
    /** Trace sans ses [meters] premiers et derniers mètres (pour un export : on ne voit pas d'où vous partez). */
    fun hideEnds(points: List<GeoPoint>, meters: Double): List<GeoPoint> {
        if (meters <= 0 || points.size < 2) return points
        val cum = Geo.cumulative(points)
        if (cum.last() <= 2 * meters + 50) return points
        return points.filterIndexed { i, _ -> cum[i] >= meters && cum[i] <= cum.last() - meters }
    }
}

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

// ---------------------------------------------------------------- Sorties similaires

/** Deux traces du même parcours : distance à ±8 %, départ et arrivée proches, et le tracé de l'une suit l'autre (dans les deux sens). */
object Similar {
    fun same(a: List<GeoPoint>, b: List<GeoPoint>, da: Double = Geo.length(a), db: Double = Geo.length(b)): Boolean {
        if (a.size < 10 || b.size < 10 || da < 500 || kotlin.math.abs(da - db) > 0.08 * da) return false
        if (Geo.distance(a.first(), b.first()) > 150 || Geo.distance(a.last(), b.last()) > 150) return false
        return follows(a, b) && follows(b, a)
    }

    /** Sept points répartis sur [a] sont chacun à moins de 80 m de [b]. */
    private fun follows(a: List<GeoPoint>, b: List<GeoPoint>): Boolean {
        return (1..7).all { k -> val p = a[(a.lastIndex * k) / 8]; b.any { Geo.distance(p, it) < 80 } }
    }
}

// ---------------------------------------------------------------- Partenaire virtuel

/** Une sortie passée, réduite à « temps en mouvement à chaque distance », pour courir contre elle. */
class Ghost(private val dist: DoubleArray, private val secs: DoubleArray, val total: Double) {
    /** Temps (s) qu'il avait mis pour parcourir [meters], ou null au-delà de sa trace. */
    fun at(meters: Double): Double? {
        if (dist.isEmpty() || meters > dist.last()) return null
        var lo = 0; var hi = dist.lastIndex
        while (lo < hi) { val mid = (lo + hi) / 2; if (dist[mid] < meters) lo = mid + 1 else hi = mid }
        if (lo == 0) return secs[0]
        val d0 = dist[lo - 1]; val d1 = dist[lo]
        val f = if (d1 > d0) (meters - d0) / (d1 - d0) else 0.0
        return secs[lo - 1] + f * (secs[lo] - secs[lo - 1])
    }

    companion object {
        /** Même règle de temps en mouvement que [Geo.movingSeconds]. */
        fun of(points: List<GeoPoint>): Ghost? {
            if (points.size < 2 || points.any { it.t == null }) return null
            val d = DoubleArray(points.size); val s = DoubleArray(points.size)
            for (i in 1 until points.size) {
                val a = points[i - 1]; val b = points[i]
                val step = Geo.distance(a, b); val dt = (b.t!! - a.t!!) / 1000.0
                d[i] = d[i - 1] + if (a.seg == b.seg) step else 0.0
                s[i] = s[i - 1] + if (dt > 0 && a.seg == b.seg && (dt <= 10 || step / dt > 0.5)) dt else 0.0
            }
            return Ghost(d, s, s.last())
        }
    }
}

/** Ajoute des points tous les [step] m au plus : un parcours simplifié n'a plus de longues lignes droites sans point
 *  (sinon « hors parcours » à tort au milieu d'une ligne droite, et pas de comparaison possible). */
fun densify(points: List<GeoPoint>, step: Double = 10.0): List<GeoPoint> {
    if (points.size < 2) return points
    val out = ArrayList<GeoPoint>(points.size * 2)
    out += points[0]
    for (i in 1 until points.size) {
        val a = points[i - 1]; val b = points[i]
        val n = if (a.seg == b.seg) (Geo.distance(a, b) / step).toInt() else 0
        for (k in 1..n) {
            val f = k.toDouble() / (n + 1)
            out += GeoPoint(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f,
                if (a.ele != null && b.ele != null) a.ele + (b.ele - a.ele) * f else null, seg = b.seg)
        }
        out += b
    }
    return out
}

/**
 * Un parcours tracé à la main : des points touchés sur la carte, reliés par des tronçons (en ligne
 * droite, ou le chemin calculé par BRouter). On peut revenir en arrière point par point.
 */
class RouteDraft {
    private val stops = ArrayList<GeoPoint>()
    /** Tronçon i : du point i au point i + 1 (ses deux bouts compris). */
    private val legs = ArrayList<List<GeoPoint>>()

    val waypoints: List<GeoPoint> get() = stops
    val isEmpty get() = stops.isEmpty()

    /** Ajoute un point ; [leg] : le tronçon depuis le précédent (ligne droite si null). */
    fun add(p: GeoPoint, leg: List<GeoPoint>? = null) {
        stops.lastOrNull()?.let { prev -> legs += leg?.takeIf { it.size >= 2 } ?: listOf(prev, p) }
        stops += p
    }

    fun undo() {
        if (stops.isEmpty()) return
        stops.removeAt(stops.lastIndex)
        if (legs.isNotEmpty()) legs.removeAt(legs.lastIndex)
    }

    fun clear() { stops.clear(); legs.clear() }

    /** Toute la trace, tronçons bout à bout (sans doubler les points de jonction). */
    val points: List<GeoPoint> get() = when {
        stops.size < 2 -> stops.toList()
        else -> buildList { legs.forEachIndexed { i, l -> addAll(if (i == 0) l else l.drop(1)) } }
    }

    val meters: Double get() = Geo.length(points)
}

/** Ce qu'un humain peut faire : au-delà, c'est un saut du GPS ou un fichier abîmé, pas un record. */
object Plausible {
    /** Vitesse moyenne maximale (m/s) sur un effort de ce sport (un peu au-dessus des records du monde). */
    fun maxSpeed(sport: Sport): Double = when (sport) {
        Sport.RUNNING, Sport.TRAIL, Sport.TREADMILL -> 10.5     // 37,8 km/h (le 400 m du record du monde fait 33 km/h)
        Sport.WALKING, Sport.HIKING -> 7.0
        Sport.CYCLING, Sport.MTB, Sport.INDOOR_CYCLING, Sport.BMX -> 25.0  // 90 km/h
        Sport.SWIMMING -> 2.6
        else -> 35.0
    }

    fun effort(sport: Sport, meters: Double, seconds: Double): Boolean = seconds > 0 && meters / seconds <= maxSpeed(sport)
}

/** Ce que montre le widget : la semaine en cours (lundi-dimanche). */
data class WeekSummary(val meters: Double, val count: Int, val seconds: Double) {
    companion object {
        fun of(workouts: List<app.monivie.data.Workout>, today: java.time.LocalDate, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): WeekSummary {
            val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            val ws = workouts.filter { val d = it.start.atZone(zone).toLocalDate(); !d.isBefore(monday) && !d.isAfter(monday.plusDays(6)) }
            return WeekSummary(ws.sumOf { it.distanceM ?: 0.0 }, ws.size, ws.sumOf { java.time.Duration.between(it.start, it.end).seconds.toDouble() })
        }
    }

    /** « 3 sorties · 2 h 05 », ou une invitation s'il n'y en a pas. */
    fun subtitle(): String = if (count == 0) "Aucune sortie : c'est le moment !" else {
        val m = (seconds / 60).toInt()
        "$count sortie" + (if (count > 1) "s" else "") + " · " + (if (m < 60) "$m min" else "${m / 60} h " + (m % 60).toString().padStart(2, '0'))
    }
}

/** Le cadre de la carte de chaleur : là où sont la plupart des points, sans les [cut] plus excentrés de chaque côté. */
fun coreBounds(points: List<GeoPoint>, cut: Double = 0.05): Bounds? {
    if (points.isEmpty()) return null
    val lats = points.map { it.lat }.sorted(); val lons = points.map { it.lon }.sorted()
    fun q(l: List<Double>, f: Double) = l[((l.size - 1) * f).toInt().coerceIn(0, l.lastIndex)]
    return Bounds(q(lats, cut), q(lons, cut), q(lats, 1 - cut), q(lons, 1 - cut))
}

/** Trace de carte de chaleur en texte compact : « lat,lon,tronçon;… » à 5 décimales (1 m près). */
object HeatCache {
    fun encode(points: List<GeoPoint>): String = points.joinToString(";") {
        String.format(java.util.Locale.ROOT, "%.5f,%.5f,%d", it.lat, it.lon, it.seg)
    }

    fun decode(s: String): List<GeoPoint>? = runCatching {
        if (s.isEmpty()) emptyList() else s.split(';').map { p -> val f = p.split(','); GeoPoint(f[0].toDouble(), f[1].toDouble(), seg = f[2].toInt()) }
    }.getOrNull()
}

/** Vitesse max d'une trace : la meilleure moyenne sur [windowS] secondes (un point isolé du GPS ne compte pas). */
object TopSpeed {
    fun of(points: List<GeoPoint>, sport: Sport, windowS: Double = 5.0): Double? {
        if (points.size < 3) return null
        val limit = Plausible.maxSpeed(sport) * 1.2
        val cum = DoubleArray(points.size)
        for (i in 1 until points.size) cum[i] = cum[i - 1] + (if (points[i].seg == points[i - 1].seg) Geo.distance(points[i - 1], points[i]) else 0.0)
        var best = 0.0; var j = 0
        for (i in points.indices) {
            val ti = points[i].t ?: continue
            if (j < i) j = i
            while (j + 1 < points.size && points[j + 1].seg == points[i].seg && (points[j].t ?: break) - ti < windowS * 1000) j++
            val tj = points[j].t ?: continue
            val dt = (tj - ti) / 1000.0
            if (dt < windowS * 0.8 || points[j].seg != points[i].seg) continue
            val v = (cum[j] - cum[i]) / dt
            if (v <= limit && v > best) best = v
        }
        return best.takeIf { it > 0 }
    }
}
