package app.monivie.geo

import app.monivie.MonivieApp
import app.monivie.data.Db
import app.monivie.data.Energy
import app.monivie.data.Metric
import app.monivie.data.Repo
import app.monivie.data.Sources
import app.monivie.data.Sport
import app.monivie.data.Workout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Objectifs, matériel, segments, tours, coach vocal, records : tout est rangé dans la base
 * (table sport_kv), donc gardé dans les sauvegardes. Les calculs lourds (meilleurs efforts,
 * passages sur les segments) sont faits une fois par sortie puis gardés.
 */
class SportData(private val db: Db, private val repo: Repo) {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    // ------------------------------------------------------------ Réglages

    var voice: Voice.Settings
        get() = Voice.fromJson(db.kv("coach"))
        set(v) { db.putKv("coach", Voice.toJson(v)); repo.changed() }

    /** Les trois grands chiffres de l'écran d'enregistrement, dans l'ordre. */
    var liveFields: List<LiveField>
        get() = db.kv("champs")?.split(",")?.mapNotNull { k -> LiveField.entries.firstOrNull { it.key == k } }?.takeIf { it.size == 3 } ?: LiveField.DEFAULT
        set(v) { db.putKv("champs", v.joinToString(",") { it.key }); repo.changed() }

    /** Tour automatique tous les N km (0 : non). */
    /** Contact d'urgence et alerte d'immobilité. */
    var safety: Safety.Settings
        get() = Safety.fromJson(db.kv("securite"))
        set(v) { db.putKv("securite", Safety.toJson(v)); repo.changed() }

    var autoLapKm: Double
        get() = db.kv("tour-auto")?.toDoubleOrNull() ?: 0.0
        set(v) { db.putKv("tour-auto", v.toString()); repo.changed() }

    /** Début et fin des traces cachés à l'export (m, 0 : rien). */
    var privacyMeters: Int
        get() = db.kv("confidentialite")?.toIntOrNull() ?: 0
        set(v) { db.putKv("confidentialite", v.toString()); repo.changed() }

    // ------------------------------------------------------------ Objectifs

    var goals: List<Goal>
        get() = Goal.listFromJson(db.kv("objectifs"))
        set(v) { db.putKv("objectifs", Goal.listToJson(v)); repo.changed() }

    fun newId(prefix: String) = prefix + ":" + UUID.randomUUID().toString().take(8)

    // ------------------------------------------------------------ Matériel

    var gear: List<Gear>
        get() = Gear.listFromJson(db.kv("materiel"))
        set(v) { db.putKv("materiel", Gear.listToJson(v)); repo.changed() }

    fun gearOf(workoutId: String): String? = db.kv("materiel-de:$workoutId")
    fun setGear(workoutId: String, gearId: String?) { db.putKv("materiel-de:$workoutId", gearId); repo.changed() }

    /** Km de chaque matériel (identifiant → km). */
    fun gearKm(): Map<String, Double> {
        val list = gear
        if (list.isEmpty()) return emptyMap()
        val byWorkout = db.kvPrefix("materiel-de:").mapKeys { it.key.removePrefix("materiel-de:") }
        val all = allWorkouts().associateBy { it.id }
        return list.associate { g -> g.id to g.km(byWorkout.filterValues { it == g.id }.keys.mapNotNull { all[it] }) }
    }

    // ------------------------------------------------------------ Tours

    fun laps(trackId: String): List<Long> = Laps.fromJson(db.kv("tours:$trackId"))
    fun setLaps(trackId: String, marks: List<Long>) = db.putKv("tours:$trackId", marks.takeIf { it.isNotEmpty() }?.let { Laps.toJson(it) })
    fun jumps(trackId: String): List<Jumps.Jump> = Jumps.fromJson(db.kv("sauts:$trackId"))
    fun setJumps(trackId: String, l: List<Jumps.Jump>) = db.putKv("sauts:$trackId", l.takeIf { it.isNotEmpty() }?.let { Jumps.toJson(it) })

    // ------------------------------------------------------------ Fractionné

    /** Plan d'entraînement suivi et numéro de la prochaine séance, ou null. */
    var trainingPlan: Pair<TrainingPlan, Int>?
        get() = db.kv("plan-entrainement")?.split(";")?.let { (id, n) -> TrainingPlans.of(id)?.let { it to (n.toIntOrNull() ?: 0) } }
        set(v) { db.putKv("plan-entrainement", v?.let { "${it.first.id};${it.second}" }); repo.changed() }

    /** Prochaine séance du plan suivi, ou null (pas de plan, ou plan terminé). */
    val nextSession: PlanSession? get() = trainingPlan?.let { (p, n) -> p.sessions.getOrNull(n) }

    /** Une sortie faite avec la séance [planName] : le plan passe à la suivante. */
    fun sessionDone(planName: String?) {
        val (p, n) = trainingPlan ?: return
        if (planName != null && p.sessions.getOrNull(n)?.plan?.name == planName) trainingPlan = p to n + 1
    }

    var intervalPlans: List<IntervalPlan>
        get() = intervalPlansFromJson(db.kv("fractionnes"))
        set(v) { db.putKv("fractionnes", intervalPlansToJson(v)); repo.changed() }

    // ------------------------------------------------------------ Segments

    fun segments(): List<Segment> = db.kvPrefix("segment:").values.mapNotNull { runCatching { Segment.fromJson(JSONObject(it)) }.getOrNull() }
        .sortedByDescending { it.created }

    fun efforts(segmentId: String): List<SegmentEffort> = SegmentEffort.listFromJson(db.kv("passages:$segmentId")).sortedBy { it.seconds }

    /** Nouveau segment tiré d'une sortie : il est aussitôt cherché dans toutes les sorties du même genre. */
    suspend fun createSegment(name: String, sport: Sport, points: List<GeoPoint>): Segment = withContext(Dispatchers.IO) {
        val s = Segment(newId("segment"), name.ifBlank { "Segment" }, sport, points, System.currentTimeMillis())
        db.putKv(s.id, s.toJson().toString())
        val found = allWorkouts().filter { it.trackId != null && it.sport in sport.family() }
            .flatMap { w -> Segments.efforts(s.points, w.trackId!!, db.track(w.trackId)) }
        db.putKv("passages:${s.id}", SegmentEffort.listToJson(found))
        repo.changed()
        s
    }

    fun deleteSegment(id: String) { db.putKv(id, null); db.putKv("passages:$id", null); repo.changed() }

    fun renameSegment(s: Segment, name: String) { db.putKv(s.id, s.copy(name = name).toJson().toString()); repo.changed() }

    /** Passages de cette sortie sur les segments déjà faits (après l'enregistrement ou l'import). */
    fun matchSegments(w: Workout, points: List<GeoPoint>): List<Pair<Segment, SegmentEffort>> {
        val trackId = w.trackId ?: return emptyList()
        val out = ArrayList<Pair<Segment, SegmentEffort>>()
        for (s in segments()) {
            if (w.sport !in s.sport.family()) continue
            val mine = Segments.efforts(s.points, trackId, points)
            val others = efforts(s.id).filter { it.trackId != trackId }
            db.putKv("passages:${s.id}", SegmentEffort.listToJson(others + mine))
            mine.forEach { out += s to it }
        }
        return out
    }

    /** Passages de cette sortie, avec le rang parmi tous les passages du segment. */
    data class SegmentResult(val segment: Segment, val effort: SegmentEffort, val rank: Int, val count: Int, val best: Double)

    fun segmentResults(trackId: String): List<SegmentResult> = segments().flatMap { s ->
        val all = efforts(s.id)
        all.filter { it.trackId == trackId }.map { e -> SegmentResult(s, e, all.indexOf(e) + 1, all.size, all.first().seconds) }
    }

    /**
     * La trace simplifiée (15 m) d'une sortie pour la carte de chaleur, gardée une fois calculée :
     * la carte relit quelques dizaines de points par sortie au lieu de toute la trace.
     */
    fun heatTrack(trackId: String, points: List<GeoPoint>? = null, cached: String? = db.kv("chaleur:$trackId")): List<GeoPoint> {
        cached?.let { HeatCache.decode(it) }?.let { return it }
        val simple = Geo.simplify(points ?: db.track(trackId), 15.0)
        db.putKv("chaleur:$trackId", HeatCache.encode(simple))
        return simple
    }

    /** Une sortie supprimée : ses passages et son matériel s'en vont avec elle. */
    fun forget(w: Workout) {
        db.putKv("materiel-de:${w.id}", null); db.putKv("ressenti:${w.id}", null); db.putKv("trophees:${w.id}", null); db.putKv("photos:${w.id}", null); db.putKv("meteo-de:${w.id}", null)
        w.trackId?.let { t ->
            db.putKv("tours:$t", null); db.putKv("records:$t", null); db.putKv("chaleur:$t", null); db.putKv("sauts:$t", null)
            for (s in segments()) {
                val all = efforts(s.id)
                if (all.any { it.trackId == t }) db.putKv("passages:${s.id}", SegmentEffort.listToJson(all.filter { it.trackId != t }))
            }
        }
    }

    // ------------------------------------------------------------ Records et forme

/** Une autre fois sur le même parcours. */
    data class SimilarRun(val w: Workout, val moving: Double)

    /** Les sorties faites sur le même parcours que [w] (celle-ci comprise), de la plus rapide à la plus lente. */
    fun similar(w: Workout, points: List<GeoPoint>): List<SimilarRun> {
        val d = w.distanceM ?: return emptyList()
        val fam = w.sport.family()
        val t0 = System.nanoTime()
        val heat = db.kvPrefix("chaleur:")
        val others = allWorkouts().filter { o ->
            o.trackId != null && o.trackId != w.trackId && o.sport.family() == fam && kotlin.math.abs((o.distanceM ?: 0.0) - d) <= 0.08 * d
        }.filter { o -> sameEnds(points, o.trackId!!, heat) }.take(200).mapNotNull { o ->
            val pts = db.track(o.trackId!!)
            if (Similar.same(points, pts, d, o.distanceM ?: 0.0)) SimilarRun(o, Geo.movingSeconds(pts).takeIf { it > 0 } ?: (o.minutes * 60.0)) else null
        }
        if (app.monivie.BuildConfig.DEBUG) android.util.Log.d("MoniPerf", "similaires : ${others.size} en ${(System.nanoTime() - t0) / 1_000_000} ms")
        if (others.isEmpty()) return emptyList()
        return (others + SimilarRun(w, Geo.movingSeconds(points).takeIf { it > 0 } ?: (w.minutes * 60.0))).sortedBy { it.moving }
    }

    /**
     * Tri rapide avant de relire une trace : départ et arrivée à moins de 150 m, d'après la trace
     * simplifiée gardée pour la carte de chaleur (qui garde ses deux bouts). Sans elle, on ne sait pas : on garde.
     */
    private fun sameEnds(points: List<GeoPoint>, trackId: String, heat: Map<String, String>): Boolean {
        val h = heat["chaleur:$trackId"]?.let { HeatCache.decode(it) }?.takeIf { it.size >= 2 } ?: return true
        return Geo.distance(points.first(), h.first()) <= 150 && Geo.distance(points.last(), h.last()) <= 150
    }

    /** Meilleure sortie passée sur ce parcours (même sport), pour la course contre soi-même. */
    fun bestOnRoute(route: List<GeoPoint>, sport: Sport): Pair<Workout, Ghost>? {
        if (route.size < 10) return null
        val d = Geo.length(route)
        val heat = db.kvPrefix("chaleur:")
        return allWorkouts().filter { o ->
            o.trackId != null && o.sport.family() == sport.family() && kotlin.math.abs((o.distanceM ?: 0.0) - d) <= 0.08 * d
        }.filter { o -> sameEnds(route, o.trackId!!, heat) }.take(200).mapNotNull { o ->
            val pts = db.track(o.trackId!!)
            if (Similar.same(route, pts, d, o.distanceM ?: 0.0)) Ghost.of(pts)?.let { o to it } else null
        }.minByOrNull { it.second.total }
    }

    // ------------------------------------------------------------ Carnet de séance (sans GPS)

    /** Séance du carnet en cours, gardée à chaque geste : rien de perdu si Android ferme l'appli. */
    var logDraft: Logbook.Session?
        get() = Logbook.fromJson(db.kv("seance:brouillon"))
        set(v) { db.putKv("seance:brouillon", v?.let { Logbook.toJson(it) }) }

    fun log(workoutId: String): Logbook.Session? = Logbook.fromJson(db.kv("seance:$workoutId"))

    /** Séances du carnet encore présentes (une séance supprimée sort des records). */
    fun allLogs(): Map<String, Logbook.Session> {
        // Séances encore enregistrées (même si une montre a envoyé la même séance, fusionnée à l'affichage)
        return db.kvPrefix("seance:").mapNotNull { (k, v) ->
            val id = k.removePrefix("seance:")
            if (id == "brouillon" || db.workout(id) == null) null else Logbook.fromJson(v)?.let { id to it }
        }.toMap()
    }

    /** Figures ou exercices ajoutés à la main pour ce sport. */
    fun logCustom(sport: Sport): List<String> =
        db.kv("seance-perso:${sport.key}")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    fun addLogCustom(sport: Sport, name: String) {
        val l = logCustom(sport); if (name.isBlank() || name in l) return
        db.putKv("seance-perso:${sport.key}", (l + name.trim()).joinToString("\n"))
    }

    /** Termine la séance : une séance (durée, distance en bassin) et son carnet. */
    suspend fun finishLog(app: MonivieApp, s: Logbook.Session, endMs: Long = System.currentTimeMillis()): Workout {
        val id = "seance-" + UUID.randomUUID()
        val end = maxOf(endMs, s.laps.lastOrNull()?.let { s.startMs + it } ?: 0L, s.startMs + 1000)
        val w = Workout(id, Sources.MANUAL, s.sport, java.time.Instant.ofEpochMilli(s.startMs), java.time.Instant.ofEpochMilli(end),
            distanceM = if (s.kind == Logbook.Kind.POOL && s.poolDistance > 0) s.poolDistance.toDouble() else null, title = s.title())
        db.putKv("seance:$id", Logbook.toJson(s))
        logDraft = null
        val toHc = runCatching { (app.hc.workoutWritePermissions - app.hc.grantedPermissions()).isEmpty() }.getOrDefault(false)
        repo.addWorkout(w, toHc)
        runCatching { markNewTrophies(w) }
        return w
    }

    suspend fun deleteLog(w: Workout) { db.putKv("seance:${w.id}", null); db.putKv("trophees:${w.id}", null); db.putKv("meteo-de:${w.id}", null); repo.deleteWorkout(w) }

        fun allWorkouts(): List<Workout> = repo.workouts(LocalDate.of(2000, 1, 1), LocalDate.now().plusDays(1))

    /** Distances des meilleurs efforts selon le sport. */
    fun recordDistances(sport: Sport): List<Pair<Double, String>> = when (sport) {
        Sport.RUNNING, Sport.TRAIL, Sport.TREADMILL -> listOf(400.0 to "400 m", 1000.0 to "1 km", 5000.0 to "5 km", 10_000.0 to "10 km", 21_097.5 to "Semi-marathon", 42_195.0 to "Marathon")
        Sport.CYCLING, Sport.MTB -> listOf(5000.0 to "5 km", 10_000.0 to "10 km", 20_000.0 to "20 km", 40_000.0 to "40 km", 100_000.0 to "100 km")
        Sport.WALKING, Sport.HIKING -> listOf(1000.0 to "1 km", 5000.0 to "5 km", 10_000.0 to "10 km")
        else -> emptyList()
    }

    /**
     * Meilleurs temps de cette sortie (mètres → secondes), calculés une fois puis gardés :
     * ouvrir une sortie ne relit plus toutes les traces.
     */
    fun bestOf(w: Workout, points: List<GeoPoint>? = null): Map<Double, Double> {
        val t = w.trackId ?: return emptyMap()
        val wanted = recordDistances(w.sport).map { it.first }
        db.kv("records:$t")?.let { j ->
            runCatching { JSONObject(j).let { o -> o.keys().asSequence().associate { it.toDouble() to o.getDouble(it) } } }.getOrNull()
                ?.let { return it.filter { (m, s) -> Plausible.effort(w.sport, m, s) } }
        }
        val pts = points ?: db.track(t)
        // Un saut du GPS (ou un fichier abîmé) ne fait pas un record : vitesse impossible pour ce sport, écartée
        val best = wanted.mapNotNull { m -> Geo.bestEffort(pts, m)?.takeIf { Plausible.effort(w.sport, m, it) }?.let { m to it } }.toMap()
        db.putKv("records:$t", JSONObject().apply { best.forEach { (m, s) -> put(m.toString(), s) } }.toString())
        return best
    }

    data class Record(val meters: Double, val label: String, val seconds: Double, val trackId: String, val day: LocalDate)

    /** Records de tous les temps pour une famille de sports. */
    fun records(sport: Sport, workouts: List<Workout> = allWorkouts()): List<Record> {
        val fam = sport.family()
        val labels = recordDistances(sport).toMap()
        val best = HashMap<Double, Record>()
        for (w in workouts) {
            if (w.sport !in fam || w.trackId == null) continue
            for ((m, s) in bestOf(w)) {
                val label = labels[m] ?: continue
                if (s < (best[m]?.seconds ?: Double.MAX_VALUE)) best[m] = Record(m, label, s, w.trackId, w.start.atZone(zone).toLocalDate())
            }
        }
        return best.values.sortedBy { it.meters }
    }

    /** Pouls de repos et maximum pour l'effort : mesures du profil, sinon estimations. */
    fun heartRange(day: LocalDate, birth: LocalDate?): Pair<Double?, Double?> {
        val rest = repo.latest(Metric.HR_RESTING, day)?.second
        val max = birth?.let { 208 - 0.7 * Energy.age(it, day) }
        return rest to max
    }

    /** Trophées que [w] vient de faire gagner (comparés à l'historique sans elle), gardés pour sa fiche. */
    fun markNewTrophies(w: Workout) {
        val all = allWorkouts(); val logs = allLogs().values
        val before = Trophies.badges(all.filter { it.id != w.id }, logs.filter { it.startMs != w.start.toEpochMilli() })
            .filter { it.earned != null }.map { it.id }.toSet()
        val won = Trophies.badges(all, logs).filter { it.earned != null && it.id !in before }.map { it.title }
        db.putKv("trophees:${w.id}", won.takeIf { it.isNotEmpty() }?.joinToString("\n"))
    }

    fun newTrophies(workoutId: String): List<String> = db.kv("trophees:$workoutId")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    /** Dernière prévision météo gardée (JSON Open-Meteo), lisible hors ligne. */
    var forecast: String?
        get() = db.kv("meteo")
        set(v) { db.putKv("meteo", v) }

    /** Le temps qu'il faisait pendant une sortie (« 14 °C · nuageux · vent 18 km/h »). */
    fun weatherOf(workoutId: String): String? = db.kv("meteo-de:$workoutId")
    fun setWeather(workoutId: String, line: String) = db.putKv("meteo-de:$workoutId", line)

    /** Photos d'une sortie : liens vers la galerie (rien n'est copié, l'appli reste légère). */
    fun photosOf(workoutId: String): List<String> = db.kv("photos:$workoutId")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    fun setPhotos(workoutId: String, uris: List<String>) {
        db.putKv("photos:$workoutId", uris.distinct().takeIf { it.isNotEmpty() }?.joinToString("\n")); repo.changed()
    }

    /** Ressenti (1 à 10) et note personnelle d'une sortie. */
    data class Feel(val rpe: Int?, val note: String)

    fun feelOf(workoutId: String): Feel = db.kv("ressenti:$workoutId")?.let { s ->
        runCatching { JSONObject(s).let { Feel(it.optInt("rpe", 0).takeIf { r -> r in 1..10 }, it.optString("note")) } }.getOrNull()
    } ?: Feel(null, "")

    fun setFeel(workoutId: String, feel: Feel) {
        db.putKv("ressenti:$workoutId", if (feel.rpe == null && feel.note.isBlank()) null
            else JSONObject().apply { feel.rpe?.let { put("rpe", it) }; put("note", feel.note.trim()) }.toString())
        repo.changed()
    }

    /** Effort : d'après le pouls s'il y en a, sinon d'après le ressenti noté, sinon d'après le sport et la vitesse. */
    fun effortOf(w: Workout, birth: LocalDate?): Double {
        if (w.avgHr == null) feelOf(w.id).rpe?.let { return Training.effortFromFeel(w.minutes, it) }
        val day = w.start.atZone(zone).toLocalDate()
        val (rest, max) = heartRange(day, birth)
        return Training.effort(w.minutes, w.sport, w.avgHr, rest, max ?: w.maxHr?.let { it / 0.95 }, w.speedKmh)
    }

    /** Effort de chaque jour (pour la courbe de forme). */
    fun dailyEfforts(workouts: List<Workout>, birth: LocalDate?): Map<LocalDate, Double> =
        workouts.groupBy { it.start.atZone(zone).toLocalDate() }.mapValues { (_, l) -> l.sumOf { effortOf(it, birth) } }

    /** Après l'enregistrement ou l'import d'une sortie : matériel d'office, records, segments. */
    fun afterNewWorkout(w: Workout, points: List<GeoPoint>, withGear: Boolean = true, notify: Boolean = true): List<Pair<Segment, SegmentEffort>> {
        if (withGear && gearOf(w.id) == null) Gear.defaultFor(gear, w.sport)?.let { db.putKv("materiel-de:${w.id}", it.id) }
        bestOf(w, points)
        w.trackId?.let { heatTrack(it, points) }
        val seg = matchSegments(w, points)
        if (notify) repo.changed()
        return seg
    }
}

/** Un chiffre affichable en grand pendant l'enregistrement. */
enum class LiveField(val key: String, val label: String) {
    DISTANCE("distance", "Distance"), SPEED("allure", "Allure ou vitesse"), AVG("moyenne", "Allure ou vitesse moyenne"),
    ASCENT("denivele", "Dénivelé +"), HR("pouls", "Pouls"), MOVING("mouvement", "Temps en mouvement"),
    ALTITUDE("altitude", "Altitude"), CADENCE("cadence", "Cadence"), LAP("tour", "Temps du tour"),
    SUNSET("soleil", "Temps avant la nuit"), HOME("retour", "Retour au départ");
    companion object { val DEFAULT = listOf(DISTANCE, SPEED, ASCENT) }
}

private var data: SportData? = null

val MonivieApp.sportData: SportData
    get() = data ?: synchronized(SportData::class.java) { data ?: SportData(db, repo).also { data = it } }
