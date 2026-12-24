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
    private val data = SportData(db, repo)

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
        runCatching { data.afterNewWorkout(w, t.points) }
        w
    }

    /** Bilan d'un import d'archive Strava. */
    data class ArchiveResult(val added: Int, val already: Int, val unreadable: Int, val withoutTrack: Int)

    /**
     * Reprend tout l'historique d'une archive Strava ([open] rouvre le .zip : on le parcourt deux fois,
     * d'abord pour activities.csv, puis pour les traces, sans jamais le charger en entier).
     * Les sorties déjà présentes (même heure de départ) sont sautées ; le matériel n'est pas compté.
     */
    suspend fun importStravaArchive(open: () -> java.io.InputStream, progress: (Int, Int) -> Unit): ArchiveResult = withContext(Dispatchers.IO) {
        val csv = open().use { StravaArchive.findCsv(it) } ?: throw GeoFileException("Ce n'est pas une archive Strava : activities.csv est introuvable dans le .zip.")
        val rows = StravaArchive.rows(csv)
        val byFile = rows.filter { it.file != null }.associateBy { it.file!!.replace('\\', '/').removePrefix("/") }
        val total = rows.size
        var done = 0; var added = 0; var already = 0; var unreadable = 0; var noTrack = 0
        progress(0, total)
        open().use { zip ->
            StravaArchive.eachActivityFile(zip) { path, bytes ->
                val row = byFile[path]
                val t = runCatching { GeoFiles.parse(bytes, path) }.getOrNull()?.firstOrNull { it.timed }
                if (t == null) unreadable++
                else {
                    val start = t.points.first().t!!
                    if (db.workouts(start - 60_000, start + 60_000).any { it.trackId != null }) already++
                    else {
                        val id = "fichier:" + UUID.randomUUID()
                        db.putTrack(id, t.points)
                        val sport = row?.type?.let { StravaArchive.sport(it) } ?: t.sport ?: Sport.OTHER
                        val w = app.monivie.geo.Recorder.workoutOf(id, sport, t.points, row?.name ?: t.name, source = Sources.IMPORT)
                        db.putWorkouts(listOf(w))
                        runCatching { data.afterNewWorkout(w, t.points, withGear = false, notify = false) }
                        added++
                    }
                }
                done++; if (done % 10 == 0) progress(done, total)
            }
        }
        // Sorties sans trace (salle, saisie à la main) : la séance seule, d'après la ligne du CSV
        for (r in rows.filter { it.file == null }) {
            val start = r.start ?: continue
            val secs = r.elapsedSeconds?.takeIf { it > 0 } ?: continue
            val ms = start.toEpochMilli()
            if (db.workouts(ms - 60_000, ms + 60_000).isNotEmpty()) { already++; continue }
            db.putWorkouts(listOf(Workout("strava:" + r.id, Sources.IMPORT, StravaArchive.sport(r.type), start, start.plusSeconds(secs.toLong()),
                distanceM = r.distanceM?.takeIf { it > 0 }, title = r.name)))
            noTrack++; done++
        }
        progress(total, total)
        repo.computeDerived(); repo.changed()
        ArchiveResult(added, already, unreadable, noTrack)
    }

    /**
     * Rogne une sortie (GPS oublié en route, trajet en voiture à la fin…) : la trace ne garde que
     * les points [from]..[to], et la séance est recalculée (distance, durée, D+, pouls, records, segments).
     */
    suspend fun trim(w: Workout, from: Int, to: Int): Workout? = withContext(Dispatchers.IO) {
        val id = w.trackId ?: return@withContext null
        val pts = db.track(id)
        if (from < 0 || to > pts.lastIndex || to - from < 1) return@withContext null
        val kept = pts.subList(from, to + 1).toList()
        db.putTrack(id, kept)
        val fresh = app.monivie.geo.Recorder.workoutOf(id, w.sport, kept, w.title, source = w.source)
        val updated = w.copy(start = fresh.start, end = fresh.end, distanceM = fresh.distanceM, ascentM = fresh.ascentM,
            avgHr = fresh.avgHr ?: w.avgHr, maxHr = fresh.maxHr ?: w.maxHr, activeKcal = null)
        db.deleteWorkout(w.id)
        db.putWorkouts(listOf(updated))
        db.putKv("records:$id", null); db.putKv("chaleur:$id", null); db.putKv("sauts:$id", null)
        val t0 = kept.first().t; val t1 = kept.last().t
        if (t0 != null && t1 != null) data.setLaps(id, data.laps(id).filter { it in t0..t1 })
        data.afterNewWorkout(updated, kept)
        repo.computeDerived(); repo.changed()
        updated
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
        // Chaque sortie garde ses meilleurs temps : ouvrir une activité ne relit plus toutes les traces
        val own = data.bestOf(w, points)
        val mine = distances.mapNotNull { (m, l) -> own[m]?.let { Triple(m, l, it) } }
        if (mine.isEmpty()) return@withContext emptyList()
        val others = db.workouts(0, w.start.toEpochMilli()).filter { it.sport == w.sport && it.trackId != null && it.trackId != w.trackId }
        val bestBefore = HashMap<Double, Double>()
        for (o in others) {
            if ((o.distanceM ?: 0.0) < mine.first().first) continue
            for ((m, s) in data.bestOf(o)) if (s < (bestBefore[m] ?: Double.MAX_VALUE)) bestBefore[m] = s
        }
        mine.map { (m, l, s) -> Best(m, l, s, bestBefore[m]?.let { s < it } ?: others.isNotEmpty(), bestBefore[m]) }
    }
}
