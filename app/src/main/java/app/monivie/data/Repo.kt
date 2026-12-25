package app.monivie.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Point d'entrée des données : synchronisation des sources et lecture avec priorité des sources. */
class Repo(
    private val prefs: Prefs,
    val db: Db,
    private val hc: HealthConnect,
    private val withings: Withings,
    private val scope: CoroutineScope,
) {
    data class SyncState(val running: Boolean = false, val errors: List<String> = emptyList(), val last: Long = 0)

    private val _sync = MutableStateFlow(SyncState(last = prefs.lastSync))
    val sync: StateFlow<SyncState> = _sync.asStateFlow()

    /** Change à chaque modification des données : les écrans relisent alors la base. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()
    fun changed() { _version.value++ }

    private val mutex = Mutex()
    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun syncInBackground() { scope.launch { syncNow() } }

    /** Recalcule IMC et énergie (après un changement de profil), hors du fil d'affichage. */
    fun recomputeInBackground() { scope.launch(Dispatchers.IO) { computeDerived(); changed() } }

    @Volatile private var again = false

    /** Synchronise ; si une synchro tourne déjà, elle sera refaite juste après (rien n'est perdu). */
    suspend fun syncNow(background: Boolean = false): Unit = withContext(Dispatchers.IO) {
        // Synchro déjà en cours : elle repassera une fois pour nous (again), et l'on attend qu'elle ait fini
        // pour rendre des données à jour. Si elle s'est terminée sans repasser, on la fait nous-mêmes.
        val waiting = mutex.isLocked
        if (waiting) again = true
        mutex.withLock {
            if (waiting && !again) return@withLock
            do {
                again = false
                syncOnce(background)
            } while (again)
        }
    }

    /** [background] : appli fermée ; Health Connect n'est lu que si Android l'autorise (sinon : Withings seul). */
    private suspend fun syncOnce(background: Boolean = false) {
        run {
            _sync.value = _sync.value.copy(running = true)
            val errors = mutableListOf<String>()
            val today = LocalDate.now(zone)
            // Health Connect
            if (prefs.hcEnabled && hc.status() == HealthConnect.Status.AVAILABLE && hc.grantedPermissions().isNotEmpty() && (!background || hc.backgroundGranted())) {
                try {
                    // 1.0.1 : calories totales et cumuls lus autrement → relecture complète une fois
                    if (prefs.hcDataVersion < HC_DATA_VERSION) { prefs.hcSyncedUntil = null; prefs.hcDataVersion = HC_DATA_VERSION }
                    // Changements depuis la dernière fois : une appli qui ajoute un historique ancien
                    // (Withings, MyFitnessPal…) fait relire à partir de la date la plus ancienne touchée.
                    val token = prefs.hcChangesToken
                    val ch = if (token != null && prefs.hcSyncedUntil != null) hc.changesSince(token, zone) else null
                    if (ch == null || ch.full) prefs.hcSyncedUntil = null
                    val newToken = hc.changesToken()
                    var from = prefs.hcSyncedUntil?.minusDays(3) ?: today.minusYears(HC_HISTORY_YEARS)
                    ch?.earliest?.let { if (it < from) from = maxOf(it, today.minusYears(HC_HISTORY_YEARS)) }
                    val r = hc.read(from, today, zone)
                    // Lecture incomplète (quota d'appels de Health Connect dépassé, type refusé…) : on ne
                    // supprime rien, sinon les données de ce type disparaîtraient ; on garde ce qui est arrivé
                    // et la prochaine synchro reprend du même point.
                    val complete = r.errors.isEmpty()
                    if (complete) {
                        db.replaceRange(Sources.HEALTH_CONNECT, from, today, r.daily, r.samples, null, zone)
                        db.replaceWorkouts(Sources.HEALTH_CONNECT, from.atStartOfDay(zone).toInstant().toEpochMilli(), today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), r.workouts)
                    } else {
                        db.putSamples(r.samples)
                        db.putDaily(r.daily)
                        db.putWorkouts(r.workouts)
                    }
                    r.heightCm?.let { if (!prefs.heightManual && prefs.heightCm <= 0) prefs.heightCm = it }
                    errors += r.errors
                    if (complete) {
                        prefs.hcSyncedUntil = today
                        prefs.hcChangesToken = newToken
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Health Connect", t)
                    errors += "Health Connect : ${t.message ?: t.javaClass.simpleName}"
                }
                changed()
            }
            // Withings
            if (withings.configured && prefs.withingsConnected) {
                val w = withings.sync()
                errors += w
                prefs.withingsLastReport = withingsReport(w)
                changed()
            }
            runCatching { computeDerived() }.onFailure { Log.w(TAG, "calculs", it); errors += "Calculs : ${it.message}" }
            prefs.lastSync = System.currentTimeMillis()
            _sync.value = SyncState(running = false, errors = errors, last = prefs.lastSync)
            changed()
        }
    }

    /** Résumé lisible de ce que Withings a fourni (API) : sert à voir d'un coup d'œil si tout arrive. */
    fun withingsReport(errors: List<String>): String {
        val d = db.daysByMetric(Sources.WITHINGS)
        fun n(m: Metric) = d[m] ?: 0
        val parts = listOfNotNull(
            "${n(Metric.WEIGHT)} jours de pesée".takeIf { n(Metric.WEIGHT) > 0 },
            "${n(Metric.SYSTOLIC)} jours de tension".takeIf { n(Metric.SYSTOLIC) > 0 },
            "${n(Metric.SLEEP_TOTAL)} nuits".takeIf { n(Metric.SLEEP_TOTAL) > 0 },
            "${n(Metric.STEPS)} jours d'activité".takeIf { n(Metric.STEPS) > 0 },
        )
        val got = if (parts.isEmpty()) "Aucune donnée reçue de Withings pour l'instant." else "Reçu de Withings : " + parts.joinToString(", ") + "."
        return if (errors.isEmpty()) got else got + "\n" + errors.joinToString("\n")
    }

    /** IMC à partir du poids retenu chaque jour et de la taille du profil. */
    fun computeDerived() {
        val h = prefs.heightCm
        val first = db.firstDay() ?: run { db.deleteSource(Sources.COMPUTED); return }
        val today = LocalDate.now(zone)
        val weights = series(Metric.WEIGHT, first, today)
        val out = mutableListOf<Db.Daily>()
        if (h in 100.0..250.0) {
            out += (weights.map { (day, w) -> Db.Daily(Metric.BMI, day, Sources.COMPUTED, w / ((h / 100) * (h / 100))) })
        }
        computeEnergy(first, today, weights, out)
        // Minutes de sport du jour : d'après les séances, toutes sources fusionnées
        val all = workouts(first, today)
        out += all.groupBy { it.start.atZone(zone).toLocalDate() }.map { (d, l) -> Db.Daily(Metric.EXERCISE_MIN, d, Sources.COMPUTED, l.sumOf { it.minutes }) }
        // Seules les valeurs qui changent sont écrites (des années de calculs étaient réécrites à chaque synchro)
        db.replaceRange(Sources.COMPUTED, LocalDate.of(1900, 1, 1), LocalDate.of(2999, 12, 31), out, null)
    }

    // ------------------------------------------------------------------ Sport

    /** Séances du [from] au [to] inclus, une seule fois chacune même si plusieurs sources la donnent. */
    fun workouts(from: LocalDate, to: LocalDate): List<Workout> =
        WorkoutMerge.merge(db.workouts(from.atStartOfDay(zone).toInstant().toEpochMilli(), to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()), ::rank)

    /** Séance d'après sa trace (ou son identifiant), toutes sources fusionnées. */
    fun workoutByTrack(id: String): Workout? {
        val raw = db.workout(id) ?: return null
        val day = raw.start.atZone(zone).toLocalDate()
        return workouts(day, day).firstOrNull { it.trackId == id || it.id == id } ?: raw
    }

    /** Calories d'une séance (mesurées, sinon estimées avec le profil et le poids du jour). */
    fun workoutEnergy(w: Workout): WorkoutEnergy.Result {
        val day = w.start.atZone(zone).toLocalDate()
        val weight = latest(Metric.WEIGHT, day)?.second
        val age = prefs.birthDate?.let { Energy.age(it, day) }
        val bmr = latest(Metric.BMR, day)?.second
        return WorkoutEnergy.estimate(w, weight, age, prefs.sex, bmr)
    }

    /** Séance saisie à la main ; [toHealthConnect] : aussi visible par les autres applis. */
    suspend fun addWorkout(w: Workout, toHealthConnect: Boolean): String? {
        db.putWorkouts(listOf(w))
        var err: String? = null
        // Health Connect reçoit les calories estimées ; Moni-vie, lui, les recalcule (profil à jour)
        if (toHealthConnect) err = runCatching { hc.writeWorkout(w.copy(activeKcal = w.activeKcal ?: workoutEnergy(w).activeKcal), zone) }.exceptionOrNull()?.let { "Health Connect : ${it.message}" }
        computeDerived(); changed()
        return err
    }

    suspend fun deleteWorkout(w: Workout) {
        db.deleteWorkout(w.id)
        w.trackId?.let { db.deleteWorkout(it); db.deleteTrack(it) }
        if (w.source == Sources.MANUAL || w.source == Sources.GPS) hc.deleteWorkout(w.id)
        computeDerived(); changed()
    }

    /** Poids du jour, sinon le dernier connu avant (jusqu'à 1 an). */
    private fun weightOn(weights: java.util.TreeMap<LocalDate, Double>, day: LocalDate): Double? =
        weights.floorEntry(day)?.takeIf { !it.key.isBefore(day.minusYears(1)) }?.value

    /** Valeurs mesurées par un appareil ou une appli (sans celles calculées ici). */
    private fun measured(metric: Metric, from: LocalDate, to: LocalDate): Map<LocalDate, Double> =
        db.daily(metric, from, to).mapNotNull { (d, m) -> resolve(m.filterKeys { it != Sources.COMPUTED }, metric)?.let { d to it } }.toMap()

    /**
     * Métabolisme de base, calories actives (d'après les pas) et calories totales estimés, source « calcul » :
     * ils ne servent que les jours où aucun appareil ne les mesure (priorité la plus basse).
     */
    private fun computeEnergy(first: LocalDate, today: LocalDate, weights: Map<LocalDate, Double>, out: MutableList<Db.Daily>) {
        if (weights.isEmpty()) return
        val sorted = java.util.TreeMap(weights)
        val birth = prefs.birthDate
        val h = prefs.heightCm
        val profileOk = birth != null && h in 100.0..250.0
        val realBmr = measured(Metric.BMR, first, today)
        val steps = series(Metric.STEPS, first, today)
        val realActive = measured(Metric.ACTIVE_KCAL, first, today)
        val start = maxOf(first, sorted.firstKey())
        var d = start
        while (!d.isAfter(today)) {
            val w = weightOn(sorted, d)
            if (w != null) {
                val bmr = realBmr[d] ?: if (profileOk) Energy.mifflin(w, h, Energy.age(birth!!, d), prefs.sex) else null
                if (bmr != null && realBmr[d] == null) out += Db.Daily(Metric.BMR, d, Sources.COMPUTED, bmr)
                val active = realActive[d] ?: steps[d]?.let { Energy.fromSteps(it, w) }
                if (active != null && realActive[d] == null) out += Db.Daily(Metric.ACTIVE_KCAL, d, Sources.COMPUTED, active)
                // Total : les jours où l'on sait quelque chose de l'activité, et toujours aujourd'hui
                if (bmr != null && (active != null || d == today)) {
                    out += Db.Daily(Metric.TOTAL_KCAL, d, Sources.COMPUTED, bmr * dayFraction(d) + (active ?: 0.0))
                }
            }
            d = d.plusDays(1)
        }
    }

    /** Part de la journée écoulée (1 pour les jours passés) : la dépense de repos s'accumule heure par heure. */
    private fun dayFraction(d: LocalDate): Double {
        val now = java.time.ZonedDateTime.now(zone)
        if (d != now.toLocalDate()) return 1.0
        return (now.toLocalTime().toSecondOfDay() / 86400.0).coerceIn(0.0, 1.0)
    }

    /** Bilan du jour : mangé, dépensé, besoin, avec la façon dont chaque valeur est obtenue. */
    fun energy(day: LocalDate): Energy.Day {
        val notes = mutableListOf<String>()
        fun src(m: Metric) = readDaily(m, day, day)[day]?.let { resolvedSource(it) }
        val eaten = value(Metric.ENERGY_IN, day)
        notes += if (eaten != null) "Consommées : vos repas (${sourceName(src(Metric.ENERGY_IN))})."
            else "Consommées : aucun repas enregistré ce jour-là (NutriFood, MyFitnessPal ou autre appli reliée à Health Connect)."
        val bmr = value(Metric.BMR, day)
        val profileMissing = prefs.birthDate == null || prefs.heightCm !in 100.0..250.0
        if (bmr != null) notes += if (src(Metric.BMR) == Sources.COMPUTED)
            "Métabolisme de base : ${Fmt.num(bmr, 0)} kcal/jour, calculé avec votre poids, taille, âge et sexe (formule de Mifflin-St Jeor)."
            else "Métabolisme de base : ${Fmt.num(bmr, 0)} kcal/jour, mesuré (${sourceName(src(Metric.BMR))})."
        val active = value(Metric.ACTIVE_KCAL, day)
        if (active != null) notes += if (src(Metric.ACTIVE_KCAL) == Sources.COMPUTED)
            "Activité : ${Fmt.num(active, 0)} kcal, estimées d'après vos pas (environ 0,5 kcal par kg et par 1 000 pas)."
            else "Activité : ${Fmt.num(active, 0)} kcal, mesurées (${sourceName(src(Metric.ACTIVE_KCAL))})."
        val burned = value(Metric.TOTAL_KCAL, day)
        if (burned != null && src(Metric.TOTAL_KCAL) == Sources.COMPUTED) notes += if (day == LocalDate.now(zone))
            "Dépensées : le métabolisme de base compté jusqu'à maintenant, plus l'activité. Le total monte au fil de la journée."
            else "Dépensées : métabolisme de base de la journée plus l'activité."
        else if (burned != null) notes += "Dépensées : total mesuré (${sourceName(src(Metric.TOTAL_KCAL))})."
        val need = bmr?.let {
            val past = series(Metric.ACTIVE_KCAL, day.minusDays(30), day.minusDays(1)).values
            val usual = if (past.size >= 4) past.average() else active ?: 0.0
            notes += "Besoin : métabolisme de base + 10 % pour la digestion + votre activité habituelle (${Fmt.num(usual, 0)} kcal, moyenne 30 jours). C'est ce qu'il faut manger pour garder le même poids."
            it * Energy.THERMIC + usual
        }
        return Energy.Day(eaten, burned, need, bmr, active, notes, profileMissing && bmr == null)
    }

    private fun sourceName(s: String?): String = when {
        s == null -> "?"
        s.startsWith(Sources.HEALTH_CONNECT + ":") -> "Health Connect"
        else -> Sources.label(s)
    }

    // ------------------------------------------------------------------ Lecture

    /** Valeurs par jour et par source, sans les calories totales manifestement incomplètes ([Energy.withoutPartialTotal]). */
    private fun readDaily(metric: Metric, from: LocalDate, to: LocalDate): Map<LocalDate, Map<String, Double>> {
        val all = db.daily(metric, from, to)
        return if (metric == Metric.TOTAL_KCAL) all.mapValues { (_, m) -> Energy.withoutPartialTotal(m) } else all
    }

    /** Valeur retenue pour un jour, selon l'ordre des sources (plusieurs applis d'une même source : moyenne). */
    fun resolve(bySource: Map<String, Double>, metric: Metric? = null): Double? {
        // Plusieurs applis d'une même source (ex. téléphone + montre dans Health Connect) :
        // pour un cumul (pas, calories…) on garde la plus grande valeur, jamais la somme ni la moyenne.
        fun pick(values: Collection<Double>) = if (metric?.kind == Kind.TOTAL) values.max() else values.average()
        for (group in prefs.sourceOrder) {
            val values = bySource.filterKeys { it == group || it.startsWith("$group:") }.values
            if (values.isNotEmpty()) return pick(values)
        }
        return bySource.values.takeIf { it.isNotEmpty() }?.let(::pick)
    }

    /** Groupe de source (« hc:com.withings… » → « hc ») et son rang dans l'ordre de priorité. */
    private fun rank(source: String): Int {
        val i = prefs.sourceOrder.indexOfFirst { source == it || source.startsWith("$it:") }
        return if (i < 0) Int.MAX_VALUE else i
    }

    /** Source retenue pour un jour (affichage « Source : … »). */
    fun resolvedSource(bySource: Map<String, Double>): String? {
        for (group in prefs.sourceOrder) {
            bySource.keys.firstOrNull { it == group || it.startsWith("$group:") }?.let { return it }
        }
        return bySource.keys.firstOrNull()
    }

    fun series(metric: Metric, from: LocalDate, to: LocalDate): Map<LocalDate, Double> =
        readDaily(metric, from, to).mapNotNull { (d, m) -> resolve(m, metric)?.let { d to it } }.toMap(sortedMapOf())

    /**
     * D'où vient la valeur retenue chaque jour : toutes les applis du groupe prioritaire (« hc:montre+hc:téléphone »).
     * Sert à ne pas comparer deux périodes mesurées par des appareils différents.
     */
    fun origins(metric: Metric, from: LocalDate, to: LocalDate): Map<LocalDate, String> =
        readDaily(metric, from, to).filterValues { it.isNotEmpty() }.mapValues { (_, bySource) ->
            val best = bySource.keys.minOf(::rank)
            bySource.keys.filter { rank(it) == best }.sorted().joinToString("+")
        }

    fun value(metric: Metric, day: LocalDate): Double? = series(metric, day, day)[day]

    /** Dernière valeur connue au plus tard le jour donné. */
    fun latest(metric: Metric, upTo: LocalDate): Pair<LocalDate, Double>? {
        val day = db.lastDay(metric, upTo) ?: return null
        return value(metric, day)?.let { day to it }
    }

    fun sources(metric: Metric, from: LocalDate, to: LocalDate): Set<String> =
        readDaily(metric, from, to).values.mapNotNull { resolvedSource(it) }.toSet()

    /**
     * Mesures ponctuelles, une seule source par jour : une pesée arrivée à la fois par l'API Withings
     * et par Health Connect (appli Withings) n'apparaît qu'une fois, depuis la source prioritaire.
     */
    fun samples(metric: Metric, from: LocalDate, to: LocalDate): List<Sample> =
        db.samples(metric, from.atStartOfDay(zone).toInstant().toEpochMilli(), to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            .groupBy { java.time.Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }
            .values.flatMap { day ->
                val best = day.minOf { rank(it.source) }
                val kept = day.filter { rank(it.source) == best }
                // Même groupe mais plusieurs applis Health Connect : celle qui a le plus de mesures ce jour-là
                if (kept.map { it.source }.distinct().size <= 1 || kept.first().source == Sources.MANUAL) kept
                else kept.groupBy { it.source }.maxBy { it.value.size }.value
            }

    fun metricsWithData(): Set<Metric> = db.metricsWithData()

    // ------------------------------------------------------------------ Saisie manuelle

    fun addManual(values: List<Pair<Metric, Double>>, time: Instant) {
        val ms = time.toEpochMilli()
        db.putSamples(values.map { (m, v) -> Sample(m, ms, v, Sources.MANUAL) })
        val day = time.atZone(zone).toLocalDate()
        values.forEach { (m, _) -> db.rebuildDaily(m, day, Sources.MANUAL, zone) }
        if (values.any { it.first == Metric.WEIGHT }) computeDerived()
        changed()
    }

    fun deleteSample(sample: Sample) {
        db.deleteSample(sample, zone)
        if (sample.metric == Metric.WEIGHT) computeDerived()
        changed()
    }

    /** Efface toutes les données locales ; elles seront relues depuis les sources. */
    fun resetAll(keepManual: Boolean) {
        if (keepManual) {
            db.deleteSource(Sources.HEALTH_CONNECT)
            db.deleteSource(Sources.WITHINGS)
            db.deleteSource(Sources.COMPUTED)
        } else db.deleteAll()
        prefs.hcSyncedUntil = null
        prefs.withingsMeasSince = 0
        prefs.withingsSyncedUntil = null
        changed()
    }

    companion object {
        private const val TAG = "Monivie"
        /** Première lecture de Health Connect : jusqu'à 5 ans (si l'historique est autorisé). */
        const val HC_HISTORY_YEARS = 5L
        const val HC_DATA_VERSION = 3
    }
}
