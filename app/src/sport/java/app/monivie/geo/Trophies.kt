package app.monivie.geo

import app.monivie.data.Sport
import app.monivie.data.Workout
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields

/**
 * Trophées et défis du mois (comme ceux de Strava), calculés sur le téléphone à partir de l'historique :
 * rien à télécharger, rien à rejoindre.
 */
object Trophies {
    /** Un trophée : gagné le [earned] (null : pas encore), avec la progression [value] / [goal]. */
    data class Badge(val id: String, val title: String, val detail: String, val earned: LocalDate?, val value: Double, val goal: Double) {
        val progress get() = (value / goal).coerceIn(0.0, 1.0)
    }

    /** Un défi du mois : [value] sur [goal], dans [unit]. */
    data class Challenge(val title: String, val value: Double, val goal: Double, val unit: String) {
        val done get() = value >= goal
        val progress get() = (value / goal).coerceIn(0.0, 1.0)
    }

    private val RUN = setOf(Sport.RUNNING, Sport.TRAIL, Sport.TREADMILL)
    private val BIKE = setOf(Sport.CYCLING, Sport.MTB)
    private val FOOT = setOf(Sport.WALKING, Sport.HIKING)

    /** Trophées gagnés d'abord (les plus récents en tête), puis les autres, du plus avancé au moins avancé. */
    fun badges(workouts: List<Workout>, logs: Collection<Logbook.Session>, zone: ZoneId = ZoneId.systemDefault()): List<Badge> {
        val ws = workouts.sortedBy { it.start }
        fun day(w: Workout) = w.start.atZone(zone).toLocalDate()
        val out = ArrayList<Badge>()

        // Une sortie qui atteint [meters] dans ces sports
        fun single(id: String, title: String, detail: String, sports: Set<Sport>, meters: Double) {
            val hit = ws.firstOrNull { it.sport in sports && (it.distanceM ?: 0.0) >= meters }
            val best = ws.filter { it.sport in sports }.maxOfOrNull { it.distanceM ?: 0.0 } ?: 0.0
            out += Badge(id, title, detail, hit?.let(::day), best, meters)
        }
        // Un cumul qui atteint [goal] (dans l'ordre des sorties)
        fun cumul(id: String, title: String, detail: String, goal: Double, of: (Workout) -> Double) {
            var sum = 0.0; var at: LocalDate? = null
            for (w in ws) { sum += of(w); if (at == null && sum >= goal) at = day(w) }
            out += Badge(id, title, detail, at, sum, goal)
        }

        single("5k", "Premier 5 km", "Courir 5 km d'une traite", RUN, 5000.0)
        single("10k", "Premier 10 km", "Courir 10 km d'une traite", RUN, 10_000.0)
        single("semi", "Semi-marathon", "Courir 21,1 km d'une traite", RUN, 21_097.0)
        single("marathon", "Marathon", "Courir 42,2 km d'une traite", RUN, 42_195.0)
        single("velo50", "50 km à vélo", "Une sortie de 50 km à vélo ou en VTT", BIKE, 50_000.0)
        single("velo100", "Centaine", "Une sortie de 100 km à vélo", BIKE, 100_000.0)
        single("rando20", "Grande rando", "Marcher 20 km dans la journée", FOOT, 20_000.0)
        run {
            val hit = ws.firstOrNull { (it.ascentM ?: 0.0) >= 1000 }
            out += Badge("d1000", "1 000 m de montée", "Grimper 1 000 m de dénivelé en une sortie", hit?.let(::day), ws.maxOfOrNull { it.ascentM ?: 0.0 } ?: 0.0, 1000.0)
        }
        for ((km, name) in listOf(100 to "100 km", 500 to "500 km", 1000 to "1 000 km", 5000 to "5 000 km"))
            cumul("total$km", "$name au compteur", "Toutes sorties confondues", km * 1000.0) { it.distanceM ?: 0.0 }
        cumul("everest", "Everest", "8 849 m de dénivelé positif cumulé", 8849.0) { it.ascentM ?: 0.0 }
        for (n in listOf(10, 50, 100, 500)) cumul("seances$n", "$n séances", "Toutes activités", n.toDouble()) { 1.0 }

        // Régularité : semaines d'affilée avec au moins une séance
        run {
            val weeks = ws.map { day(it).let { d -> d.get(IsoFields.WEEK_BASED_YEAR) * 100 + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) to d } }
            for (goal in listOf(4, 12)) {
                var best = 0; var run = 0; var prevMonday: LocalDate? = null; var at: LocalDate? = null
                for ((_, d) in weeks.distinctBy { it.first }) {
                    val monday = d.minusDays((d.dayOfWeek.value - 1).toLong())
                    run = if (prevMonday != null && ChronoUnit.WEEKS.between(prevMonday, monday) == 1L) run + 1 else 1
                    prevMonday = monday; best = maxOf(best, run)
                    if (at == null && run >= goal) at = d
                }
                out += Badge("regulier$goal", "$goal semaines d'affilée", "Au moins une séance par semaine, $goal semaines de suite", at, best.toDouble(), goal.toDouble())
            }
        }
        run {
            val early = ws.firstOrNull { it.start.atZone(zone).hour < 7 }
            out += Badge("aube", "Lève-tôt", "Une séance commencée avant 7 h", early?.let(::day), if (early != null) 1.0 else 0.0, 1.0)
        }

        // Carnet : escalade, séries, piscine, figures
        val ls = logs.sortedBy { it.startMs }
        fun logDay(s: Logbook.Session) = java.time.Instant.ofEpochMilli(s.startMs).atZone(zone).toLocalDate()
        fun logFirst(id: String, title: String, detail: String, goal: Double, value: (Logbook.Session) -> Double, cumulative: Boolean) {
            var sum = 0.0; var best = 0.0; var at: LocalDate? = null
            for (s in ls) {
                val v = value(s); sum += v; best = maxOf(best, v)
                if (at == null && (if (cumulative) sum else v) >= goal) at = logDay(s)
            }
            out += Badge(id, title, detail, at, if (cumulative) sum else best, goal)
        }
        if (ls.any { it.ascents.isNotEmpty() }) {
            for (g in listOf("6a", "7a")) {
                val gi = Logbook.gradeIndex(g).toDouble()
                logFirst("cot$g", "Premier $g", "Réussir une voie ou un bloc en $g ou plus", gi,
                    { s -> s.ascents.filter { it.style.sent }.maxOfOrNull { Logbook.gradeIndex(it.grade).toDouble() } ?: -1.0 }, false)
            }
            logFirst("voies100", "100 voies", "100 voies ou blocs notés", 100.0, { it.ascents.size.toDouble() }, true)
        }
        if (ls.any { it.sets.isNotEmpty() }) logFirst("reps1000", "1 000 répétitions", "En street workout ou en salle", 1000.0,
            { s -> s.sets.filter { !it.hold }.sumOf { it.reps }.toDouble() }, true)
        if (ls.any { it.laps.isNotEmpty() }) {
            logFirst("nage1k", "Un kilomètre à la nage", "Nager 1 000 m dans une séance", 1000.0, { it.poolDistance.toDouble() }, false)
            logFirst("nage10k", "10 km à la nage", "En cumulé, en bassin", 10_000.0, { it.poolDistance.toDouble() }, true)
        }
        if (ls.any { it.tricks.isNotEmpty() }) {
            var known = HashSet<String>(); var at: LocalDate? = null
            for (s in ls) { known.addAll(s.tricks.filter { it.landed > 0 }.map { s.sport.key + ":" + it.name }); if (at == null && known.size >= 10) at = logDay(s) }
            out += Badge("figures10", "10 figures", "Réussir 10 figures différentes (skate, BMX, roller)", at, known.size.toDouble(), 10.0)
        }

        return out.sortedWith(compareBy<Badge>({ it.earned == null }, { -(it.earned?.toEpochDay() ?: 0) }, { -it.progress }))
    }

    /** Les défis du mois en cours : distance, séances, dénivelé, régularité. */
    fun challenges(workouts: List<Workout>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Challenge> {
        val month = workouts.filter { it.start.atZone(zone).toLocalDate().let { d -> d.year == today.year && d.month == today.month } }
        val days = month.map { it.start.atZone(zone).toLocalDate() }.distinct().size
        return listOf(
            Challenge("Parcourir 100 km", month.sumOf { it.distanceM ?: 0.0 } / 1000, 100.0, "km"),
            Challenge("Faire 12 séances", month.size.toDouble(), 12.0, "séances"),
            Challenge("Monter 1 000 m", month.sumOf { it.ascentM ?: 0.0 }, 1000.0, "m"),
            Challenge("Bouger 15 jours", days.toDouble(), 15.0, "jours"),
        )
    }

    /** Trophées gagnés par la séance du [day] (pour la féliciter) : ceux dont c'est la date. */
    fun newOn(badges: List<Badge>, day: LocalDate) = badges.filter { it.earned == day }
}
