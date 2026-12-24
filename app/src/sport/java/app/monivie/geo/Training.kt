package app.monivie.geo

import app.monivie.data.Sport
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Calculs d'entraînement, tous faits sur le téléphone : effort d'une sortie, forme et fatigue,
 * prédictions de course, VO₂max, séries de semaines actives. Sans pouls, on estime l'intensité
 * d'après le sport et la vitesse ; avec, on prend le TRIMP de Banister, la base de ce que font
 * Strava (« Effort relatif ») et les montres.
 */
object Training {

    /**
     * Effort d'une sortie, en points (≈ 1 point par minute d'effort modéré, ~100 pour une heure
     * soutenue). [hrRest] et [hrMax] : pouls de repos et maximum ; sans pouls moyen, l'intensité
     * vient du sport et de la vitesse ([kmh]).
     */
    fun effort(minutes: Double, sport: Sport, avgHr: Double?, hrRest: Double?, hrMax: Double?, kmh: Double? = null): Double {
        if (minutes <= 0) return 0.0
        if (avgHr != null && hrMax != null) {
            val rest = hrRest ?: 60.0
            if (hrMax > rest + 20) {
                // TRIMP de Banister : minutes × réserve cardiaque × 0,64 × e^(1,92 × réserve)
                val hrr = ((avgHr - rest) / (hrMax - rest)).coerceIn(0.0, 1.0)
                return minutes * hrr * 0.64 * exp(1.92 * hrr)
            }
        }
        return minutes * perMinute(met(sport, kmh))
    }

    /**
     * Effort d'après le ressenti (« RPE de séance » de Foster, repris par Strava) : minutes × ressenti (1 à 10),
     * ramené à l'échelle des points : une heure à 6/10 (soutenu) ≈ 100 points, une heure facile à 3/10 ≈ 50.
     */
    fun effortFromFeel(minutes: Double, rpe: Int): Double = if (minutes <= 0) 0.0 else minutes * rpe.coerceIn(1, 10) / 3.5

    /** Le mot d'un ressenti de 1 à 10. */
    fun feelWord(rpe: Int) = when (rpe) {
        1, 2 -> "Très facile"; 3, 4 -> "Facile"; 5, 6 -> "Modéré"; 7, 8 -> "Difficile"; 9 -> "Très difficile"; else -> "Maximal"
    }

    /** MET d'après le sport, et la vitesse quand elle en dit plus (course, marche, vélo). */
    fun met(sport: Sport, kmh: Double?): Double {
        val v = kmh?.takeIf { it > 0 } ?: return sport.met
        return when (sport) {
            Sport.RUNNING, Sport.TREADMILL, Sport.TRAIL -> (3.5 + 0.2 * v * 1000 / 60) / 3.5
            Sport.WALKING, Sport.HIKING -> (3.5 + 0.1 * v * 1000 / 60) / 3.5 + (if (sport == Sport.HIKING) 1.5 else 0.0)
            Sport.CYCLING, Sport.MTB -> when { v < 16 -> 4.0; v < 19 -> 6.8; v < 22 -> 8.0; v < 25 -> 10.0; v < 30 -> 12.0; else -> 15.8 } +
                (if (sport == Sport.MTB) 1.0 else 0.0)
            else -> sport.met
        }.coerceIn(1.5, 18.0)
    }

    /**
     * Points d'effort par minute pour un MET donné, calés sur le TRIMP : un footing à 10 km/h
     * (≈ 10,5 MET, ~70 % de la réserve cardiaque) vaut ~1,7 point par minute.
     */
    private fun perMinute(met: Double): Double {
        val hrr = ((met - 1) / 14).coerceIn(0.05, 1.0)
        return hrr * 0.64 * exp(1.92 * hrr)
    }

    /** Une journée de la courbe de forme. */
    data class LoadDay(val day: LocalDate, val effort: Double, val fitness: Double, val fatigue: Double) {
        /** Fraîcheur : positive = reposé, négative = fatigué. */
        val form get() = fitness - fatigue
    }

    /**
     * Forme (moyenne de l'effort sur ~6 semaines) et fatigue (sur ~1 semaine), jour par jour,
     * du [from] au [to] ; [efforts] : effort total de chaque jour (tout l'historique utile).
     */
    fun load(efforts: Map<LocalDate, Double>, from: LocalDate, to: LocalDate): List<LoadDay> {
        val first = efforts.keys.minOrNull()?.let { minOf(it, from) } ?: from
        var ctl = 0.0; var atl = 0.0
        val kc = 1 - exp(-1.0 / 42); val ka = 1 - exp(-1.0 / 7)
        val out = ArrayList<LoadDay>()
        var d = first
        while (!d.isAfter(to)) {
            val e = efforts[d] ?: 0.0
            ctl += (e - ctl) * kc
            atl += (e - atl) * ka
            if (!d.isBefore(from)) out += LoadDay(d, e, ctl, atl)
            d = d.plusDays(1)
        }
        return out
    }

    /** Ce que dit la fraîcheur, en mots simples. */
    fun formText(day: LoadDay): String {
        val f = day.form
        val base = day.fitness.coerceAtLeast(1.0)
        return when {
            // La forme se construit sur des semaines : avant, la comparer à la fatigue ne veut rien dire
            day.fitness < 8 -> "Pas encore assez de recul : la forme se mesure sur plusieurs semaines de sorties."
            f > 0.25 * base -> "Bien reposé : bon moment pour une sortie difficile ou une course."
            f > -0.1 * base -> "En forme : vous pouvez suivre votre rythme habituel."
            f > -0.3 * base -> "Entraînement soutenu : vous progressez, gardez des jours faciles."
            else -> "Fatigue élevée : prévoyez du repos ou des sorties légères."
        }
    }

    /**
     * Temps de repos conseillé (heures) après une sortie d'effort [effort], comme le « temps de
     * récupération » des montres : plus la sortie est dure par rapport à votre forme habituelle
     * ([fitness]), plus il est long. Entre 6 et 72 h ; 0 pour une sortie très légère.
     */
    fun recoveryHours(effort: Double, fitness: Double): Double =
        if (effort < 10) 0.0 else (effort * 24 / fitness.coerceAtLeast(30.0)).coerceIn(6.0, 72.0)

    /** Temps prédit (s) sur [toMeters] d'après un temps [seconds] sur [meters] (formule de Riegel). */
    fun riegel(seconds: Double, meters: Double, toMeters: Double): Double = seconds * (toMeters / meters).pow(1.06)

    /**
     * Prédictions de course à pied d'après les meilleurs efforts ([best] : mètres → secondes) :
     * pour chaque distance cible, la prédiction partie de l'effort le plus proche (≥ 1 km).
     */
    fun predictions(best: Map<Double, Double>, targets: List<Double> = listOf(5000.0, 10_000.0, 21_097.5, 42_195.0)): Map<Double, Double> {
        val sources = best.filterKeys { it >= 1000 }
        if (sources.isEmpty()) return emptyMap()
        return targets.associateWith { t ->
            val (m, s) = sources.entries.minBy { kotlin.math.abs(ln(it.key / t)) }
            riegel(s, m, t)
        }
    }

    /** VO₂max estimée (ml/kg/min) d'après une course de [meters] en [seconds] (formule de Daniels et Gilbert). */
    fun vo2max(meters: Double, seconds: Double): Double? {
        val min = seconds / 60
        if (meters < 1500 || min < 3.5) return null
        val v = meters / min
        val vo2 = -4.60 + 0.182258 * v + 0.000104 * v * v
        val pct = 0.8 + 0.1894393 * exp(-0.012778 * min) + 0.2989558 * exp(-0.1932605 * min)
        return (vo2 / pct).takeIf { it in 15.0..90.0 }
    }

    /** Meilleure VO₂max parmi les meilleurs efforts de course (mètres → secondes). */
    fun bestVo2max(best: Map<Double, Double>): Double? = best.mapNotNull { (m, s) -> vo2max(m, s) }.maxOrNull()

    /** Semaines d'affilée (lundi-dimanche) avec au moins une sortie, jusqu'à cette semaine (si elle en a une) ou la précédente. */
    fun weekStreak(days: Collection<LocalDate>, today: LocalDate): Int {
        val weeks = days.map { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.toSet()
        var w = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        if (w !in weeks) w = w.minusWeeks(1)
        var n = 0
        while (w in weeks) { n++; w = w.minusWeeks(1) }
        return n
    }
}

/** Une montée trouvée dans une trace : du point bas au point haut. */
data class Climb(val from: Int, val to: Int, val meters: Double, val gain: Double, val seconds: Double?) {
    /** Pente moyenne (%). */
    val grade get() = if (meters > 0) gain / meters * 100 else 0.0
    /** Catégorie à la façon du Tour de France (pente × distance), ou null pour une petite côte. */
    val category: String? get() = (gain * grade).let { s ->
        when { s >= 6400 -> "Hors catégorie"; s >= 3200 -> "1re catégorie"; s >= 1600 -> "2e catégorie"; s >= 800 -> "3e catégorie"; s >= 300 -> "4e catégorie"; else -> null }
    }
}

object Climbs {
    /**
     * Montées d'au moins [minGain] m de dénivelé et [minGrade] % de pente moyenne. Une descente de
     * moins de [tolerance] m ne coupe pas une montée (un replat, une petite bosse à l'envers).
     */
    fun of(points: List<GeoPoint>, minGain: Double = 30.0, minGrade: Double = 3.0, tolerance: Double = 10.0, plateau: Double = 400.0): List<Climb> {
        if (points.size < 3) return emptyList()
        val ele = Geo.smoothElevation(points.map { it.ele })
        if (ele.count { it != null } < 3) return emptyList()
        val cum = Geo.cumulative(points)
        val out = ArrayList<Climb>()
        var low = -1; var high = -1
        fun close() {
            if (low >= 0 && high > low) {
                val gain = ele[high]!! - ele[low]!!
                val dist = cum[high] - cum[low]
                if (gain >= minGain && dist > 0 && gain / dist * 100 >= minGrade) {
                    val t0 = points[low].t; val t1 = points[high].t
                    out += Climb(low, high, dist, gain, if (t0 != null && t1 != null) (t1 - t0) / 1000.0 else null)
                }
            }
        }
        for (i in points.indices) {
            val e = ele[i] ?: continue
            if (low < 0) { low = i; high = i; continue }
            when {
                // Pas encore de montée : le point bas avance tant que ça ne monte pas
                high == low && e <= ele[low]!! -> { low = i; high = i }
                e > ele[high]!! -> high = i
                // Descente franche, ou long replat (plus de [plateau] m sans monter) : la montée est finie
                e < ele[high]!! - tolerance || cum[i] - cum[high] > plateau -> { close(); low = i; high = i }
            }
        }
        close()
        return out
    }
}

/** Le bilan d'une année, comme le « Year in Sport » de Strava, calculé sur le téléphone. */
data class YearReview(
    val year: Int,
    val count: Int,
    val meters: Double,
    val seconds: Double,
    val ascent: Double,
    val activeDays: Int,
    /** Sports, du plus pratiqué (en temps) au moins pratiqué : sport, sorties, secondes. */
    val sports: List<Triple<app.monivie.data.Sport, Int, Double>>,
    val longest: app.monivie.data.Workout?,
    /** Mois (1 à 12) le plus actif en temps, et ses secondes. */
    val bestMonth: Pair<Int, Double>?,
    val favoriteDay: DayOfWeek?,
    /** 0 matin (avant 11 h), 1 midi (11 h–14 h), 2 après-midi (14 h–18 h), 3 soir. */
    val favoriteMoment: Int?,
    /** Secondes par mois, de janvier à décembre. */
    val months: List<Double>,
    val longestStreakDays: Int,
) {
    companion object {
        fun of(workouts: List<app.monivie.data.Workout>, year: Int, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): YearReview {
            val ws = workouts.filter { it.start.atZone(zone).year == year }
            val dates = ws.map { it.start.atZone(zone) }
            val secs = { w: app.monivie.data.Workout -> java.time.Duration.between(w.start, w.end).seconds.toDouble().coerceAtLeast(0.0) }
            val months = MutableList(12) { 0.0 }
            ws.forEachIndexed { i, w -> months[dates[i].monthValue - 1] += secs(w) }
            val days = dates.map { it.toLocalDate() }.toSortedSet()
            var streak = 0; var run = 0; var prev: LocalDate? = null
            for (d in days) { run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1; streak = maxOf(streak, run); prev = d }
            fun moment(h: Int) = when { h < 11 -> 0; h < 14 -> 1; h < 18 -> 2; else -> 3 }
            return YearReview(
                year = year,
                count = ws.size,
                meters = ws.sumOf { it.distanceM ?: 0.0 },
                seconds = ws.sumOf(secs),
                ascent = ws.sumOf { it.ascentM ?: 0.0 },
                activeDays = days.size,
                sports = ws.groupBy { it.sport }.map { (s, l) -> Triple(s, l.size, l.sumOf(secs)) }.sortedByDescending { it.third },
                longest = ws.filter { (it.distanceM ?: 0.0) > 0 }.maxByOrNull { it.distanceM!! } ?: ws.maxByOrNull(secs),
                bestMonth = months.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.let { it.index + 1 to it.value },
                favoriteDay = dates.groupingBy { it.dayOfWeek }.eachCount().maxByOrNull { it.value }?.key,
                favoriteMoment = dates.groupingBy { moment(it.hour) }.eachCount().maxByOrNull { it.value }?.key,
                months = months,
                longestStreakDays = streak,
            )
        }

        /** Les années qui ont au moins une sortie, de la plus récente à la plus ancienne. */
        fun years(workouts: List<app.monivie.data.Workout>, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<Int> =
            workouts.map { it.start.atZone(zone).year }.distinct().sortedDescending()
    }
}
