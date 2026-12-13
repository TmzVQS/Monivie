package app.monivie.geo

import app.monivie.data.Db
import app.monivie.data.Repo
import app.monivie.data.Sources
import app.monivie.data.Sport
import app.monivie.data.Workout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** Séances avec trace et parcours : import, enregistrement, records. */
class GeoStore(private val db: Db, private val repo: Repo) {

    /** Garde un parcours (altitude ajoutée d'après le relief si le fichier n'en a pas). */
    suspend fun saveRoute(
        name: String, kind: RouteKind, origin: String, points: List<GeoPoint>, url: String? = null, note: String? = null, id: String? = null,
    ): SavedRoute = withContext(Dispatchers.IO) {
        val clean = points.map { it.copy(t = null, hr = null) }
        val withEle = runCatching { Elevation.fill(clean) }.getOrDefault(clean)
        val (up, down) = Geo.climb(withEle)
        val hasEle = withEle.any { it.ele != null }
        val r = SavedRoute(id ?: ("parcours:" + UUID.randomUUID()), name.ifBlank { kind.label }, kind, origin, System.currentTimeMillis(),
            Geo.length(withEle), if (hasEle) up else null, if (hasEle) down else null, url, note)
        db.putRoute(r, withEle)
        repo.changed()
        r
    }

    /** Ajoute une séance lue dans un fichier ; null si elle existe déjà (même heure de départ). */
    suspend fun importActivity(t: ParsedTrack, sport: Sport): Workout? = withContext(Dispatchers.IO) {
        val start = t.points.first().t ?: return@withContext null
        val existing = db.workouts(start - 60_000, start + 60_000)
        if (existing.any { it.trackId != null }) return@withContext null
        val id = "fichier:" + UUID.randomUUID()
        db.putTrack(id, t.points)
        val w = app.monivie.geo.Recorder.workoutOf(id, sport, t.points, t.name, source = Sources.IMPORT)
        repo.addWorkout(w, false)
        w
    }

    suspend fun routeFromActivity(w: Workout): SavedRoute? = withContext(Dispatchers.IO) {
        val pts = w.trackId?.let { db.track(it) } ?: return@withContext null
        saveRoute(w.title ?: w.sport.label, RouteKind.forSport(w.sport), "séance:${w.id}", Geo.simplify(pts, 2.0))
    }

    /** Durée et calories prévues d'un parcours, d'après votre rythme et votre dernier poids. */
    fun effort(kind: RouteKind, distanceM: Double, up: Double, down: Double, roller: Boolean = false): Estimate.Effort {
        val today = java.time.LocalDate.now()
        val history = repo.workouts(today.minusYears(2), today)
        val weight = repo.latest(app.monivie.data.Metric.WEIGHT, today)?.second
        return Estimate.effort(kind, distanceM, up, down, weight, Estimate.personalFactor(kind, history), roller)
    }

    /** Meilleurs temps (s) sur les distances classiques, toutes séances du même sport. */
    data class Best(val meters: Double, val label: String, val seconds: Double, val isRecord: Boolean, val previous: Double?)

    suspend fun bestEfforts(w: Workout, points: List<GeoPoint>): List<Best> = withContext(Dispatchers.IO) {
        val distances = when (w.sport) {
            Sport.RUNNING, Sport.TRAIL, Sport.TREADMILL -> listOf(400.0 to "400 m", 1000.0 to "1 km", 5000.0 to "5 km", 10_000.0 to "10 km", 21_097.5 to "Semi-marathon", 42_195.0 to "Marathon")
            Sport.CYCLING, Sport.MTB -> listOf(5000.0 to "5 km", 10_000.0 to "10 km", 20_000.0 to "20 km", 40_000.0 to "40 km", 100_000.0 to "100 km")
            Sport.WALKING, Sport.HIKING -> listOf(1000.0 to "1 km", 5000.0 to "5 km", 10_000.0 to "10 km")
            else -> return@withContext emptyList()
        }
        val mine = distances.mapNotNull { (m, l) -> Geo.bestEffort(points, m)?.let { Triple(m, l, it) } }
        if (mine.isEmpty()) return@withContext emptyList()
        // Les autres séances du même sport, avant celle-ci
        val others = db.workouts(0, w.start.toEpochMilli()).filter { it.sport == w.sport && it.trackId != null && it.trackId != w.trackId }
        val bestBefore = HashMap<Double, Double>()
        for (o in others) {
            if ((o.distanceM ?: 0.0) < mine.first().first) continue
            val pts = db.track(o.trackId!!)
            for ((m, _, _) in mine) Geo.bestEffort(pts, m)?.let { s -> if (s < (bestBefore[m] ?: Double.MAX_VALUE)) bestBefore[m] = s }
        }
        mine.map { (m, l, s) -> Best(m, l, s, bestBefore[m]?.let { s < it } ?: others.isNotEmpty(), bestBefore[m]) }
    }
}
