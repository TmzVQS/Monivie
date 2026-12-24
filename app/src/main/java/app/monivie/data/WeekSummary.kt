package app.monivie.data

import app.monivie.Edition
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.sqrt

/** Une phrase du résumé, avec les chiffres qui la justifient et la mesure à ouvrir pour les voir. */
data class WeekSentence(val metric: Metric, val tone: Tone, val text: String, val figures: String) {
    /** Du plus important au moins important. */
    enum class Tone { ALERT, CHANGE, USUAL, FEW }
}

data class WeekSummary(
    val start: LocalDate,
    val end: LocalDate,
    val inProgress: Boolean,
    val sentences: List<WeekSentence>,
    /** Ce qui limite le résumé : semaine en cours, trop peu de recul, valeurs écartées… */
    val notes: List<String>,
) {
    /** Au moins une phrase compare la semaine aux habitudes : il faut dire ce que « d'habitude » veut dire. */
    val compares get() = sentences.any { "d'habitude " in it.figures }

    /** « Semaine du 28 décembre 2026 au 3 janvier 2027 ». */
    val title: String get() {
        fun day(d: LocalDate) = if (d.dayOfMonth == 1) "1er" else d.dayOfMonth.toString()
        fun month(d: LocalDate) = d.month.getDisplayName(TextStyle.FULL, Fmt.locale)
        val from = when {
            start.year != end.year -> "${day(start)} ${month(start)} ${start.year}"
            start.month != end.month -> "${day(start)} ${month(start)}"
            else -> day(start)
        }
        return "Semaine du $from au ${day(end)} ${month(end)} ${end.year}"
    }

    /** Texte à partager. */
    fun shareText(): String = buildString {
        appendLine("Résumé de santé").appendLine(title).appendLine()
        sentences.forEach { appendLine("• ${it.text}").appendLine("  (${it.figures})") }
        if (sentences.isNotEmpty()) appendLine()
        notes.forEach { appendLine(it) }
        if (compares) appendLine(HABIT)
        append("Écrit par ${Edition.name} à partir des mesures enregistrées. Ce n'est pas un avis médical.")
    }

    companion object {
        const val HABIT = "« D'habitude » : la moyenne des 30 jours avant cette semaine. Une hausse ou une baisse n'est signalée que si elle dépasse les variations normales."
    }
}

/**
 * Écrit le résumé d'une semaine avec des règles fixes : chaque nombre vient d'un calcul sur les mesures, rien n'est interprété.
 *
 * - Habitude : les 30 jours avant le lundi (la « moyenne des 30 jours précédents » de l'écran de détail).
 * - Hausse ou baisse : seulement si l'écart affiché dépasse deux fois l'incertitude de la moyenne de la semaine
 *   (d'après la dispersion des jours) et un écart minimal par mesure.
 * - Semaine en cours : aucune comparaison ; les cumuls (pas, repas) s'arrêtent à hier.
 * - Repères de santé : seulement ceux déjà utilisés par le rapport et les fiches des mesures.
 */
object WeekWriter {
    const val HABIT_DAYS = 30L
    const val MAX_SENTENCES = 6

    interface Source {
        fun series(metric: Metric, from: LocalDate, to: LocalDate): Map<LocalDate, Double>
        /** Appareil ou appli de chaque jour. */
        fun origins(metric: Metric, from: LocalDate, to: LocalDate): Map<LocalDate, String>
        fun samples(metric: Metric, from: LocalDate, to: LocalDate): List<Sample>
    }

    private data class Obs(val day: LocalDate, val value: Double, val origin: String)

    /** Comment parler d'une mesure. */
    private class Topic(
        val metric: Metric,
        /** Nom court pour les remarques. */
        val name: String,
        /** Phrase sans point final ; reçoit la valeur affichée. */
        val fact: (String) -> String,
        /** Phrase quand il n'y a qu'un jour. */
        val single: (String) -> String,
        val one: String,
        val many: String,
        /** Écart minimal digne d'être signalé, selon l'habitude. */
        val floor: (Double) -> Double,
        val minWeek: Int = 4,
        val minHabit: Int = 7,
        /** Phrase entière quand la mesure ne bouge pas. */
        val stable: (String) -> String = { fact(it) + ", à peu près comme d'habitude" },
        val unit: String = metric.unit,
        val step: Double? = null,
    ) {
        fun count(n: Int) = "$n ${if (n > 1) many else one}"

        /** Arrondi affiché : les écarts sont calculés dessus, pour que le lecteur retombe sur les mêmes chiffres. */
        fun round(v: Double): Double = when {
            step != null -> Math.round(v / step) * step
            metric.unit == "h" -> Math.round(v).toDouble()
            else -> BigDecimal.valueOf(v).setScale(metric.decimals, RoundingMode.HALF_UP).toDouble()
        }

        fun show(v: Double) = if (metric.unit == "h") Fmt.duration(v) else Fmt.num(v, metric.decimals) + if (unit.isEmpty()) "" else " $unit"
    }

    private fun heart(m: Metric, name: String) = Topic(m, name,
        { "Votre $name a été de $it en moyenne" }, { "Un seul jour de $name : $it" }, "jour mesuré", "jours mesurés",
        floor = { if (m.unit == "bpm") 2.0 else maxOf(2.0, it * 0.05) },
        stable = { "Votre $name est stable, à $it en moyenne" })

    private val SLEEP = listOf(Topic(Metric.SLEEP_TOTAL, "sommeil",
        { "Vous avez dormi $it par nuit en moyenne" }, { "Une seule nuit mesurée : $it de sommeil" }, "nuit mesurée", "nuits mesurées", floor = { 15.0 }))
    private val RESTING = listOf(heart(Metric.HR_RESTING, "fréquence cardiaque au repos"), heart(Metric.SLEEP_HR, "fréquence cardiaque nocturne"))
    private val HRV = listOf(heart(Metric.HRV, "variabilité cardiaque (VFC)"), heart(Metric.HRV_SDNN, "variabilité cardiaque (SDNN)"))
    private val ACTIVITY = listOf(
        Topic(Metric.STEPS, "pas", { "Vous avez fait $it pas par jour en moyenne" }, { "Un seul jour de pas mesuré : $it pas" },
            "jour mesuré", "jours mesurés", floor = { it * 0.10 }),
        Topic(Metric.ACTIVE_MIN, "temps actif", { "Votre temps actif a été de $it par jour en moyenne" }, { "Un seul jour de temps actif mesuré : $it" },
            "jour mesuré", "jours mesurés", floor = { maxOf(5.0, it * 0.10) }),
        Topic(Metric.ACTIVE_KCAL, "calories actives", { "Bouger vous a fait dépenser $it par jour en moyenne" }, { "Un seul jour d'activité mesuré : $it" },
            "jour mesuré", "jours mesurés", floor = { maxOf(30.0, it * 0.10) }, step = 10.0),
    )
    private val WEIGHT = listOf(Topic(Metric.WEIGHT, "poids",
        { "Votre poids a été de $it en moyenne" }, { "Un seul jour de pesée : $it" }, "jour de pesée", "jours de pesée",
        floor = { 0.5 }, minWeek = 2, minHabit = 4, stable = { "Votre poids est stable, à $it en moyenne" }))
    private val MEALS = listOf(Topic(Metric.ENERGY_IN, "repas",
        { "Vos repas enregistrés ont apporté $it par jour en moyenne" }, { "Un seul jour de repas enregistré : $it" },
        "jour enregistré", "jours enregistrés", floor = { it * 0.10 }, step = 10.0))

    private enum class Verdict { UP, DOWN, STABLE, NEAR, IN_PROGRESS, FEW_WEEK, FEW_HABIT, OTHER_SOURCE }

    private class Result(val topic: Topic, val now: Double, val habit: Double?, val n: Int, val nHabit: Int, val verdict: Verdict, val days: List<Obs>) {
        val diff get() = abs(now - habit!!)
    }

    private fun judge(diff: Double, now: PeriodStats, habit: PeriodStats, floor: Double): Verdict {
        val sw = now.sd ?: 0.0
        val sh = habit.sd ?: 0.0
        // Dispersion habituelle, et dispersion propre à la semaine (une seule nuit très courte ne fait pas une tendance)
        val usual = 2 * sh * sqrt(1.0 / now.days + 1.0 / habit.days)
        val both = 2 * sqrt(sw * sw / now.days + sh * sh / habit.days)
        return when {
            abs(diff) < floor -> Verdict.STABLE
            abs(diff) < maxOf(usual, both) -> Verdict.NEAR
            diff > 0 -> Verdict.UP
            else -> Verdict.DOWN
        }
    }

    /** Même appareil ou même appli avant et pendant la semaine (au moins la moitié des jours d'habitude). */
    private fun sameOrigin(week: List<Obs>, habit: List<Obs>): Boolean {
        val main = week.groupingBy { it.origin }.eachCount().maxByOrNull { it.value }?.key ?: return false
        return habit.count { it.origin == main } * 2 >= habit.size
    }

    /**
     * [day] : un jour de la semaine voulue ; [today] : aujourd'hui.
     * [hidden] : mesures que la personne a masquées (les alertes restent dites).
     */
    fun write(src: Source, day: LocalDate, today: LocalDate, hidden: Set<Metric> = emptySet(), zone: ZoneId = ZoneId.systemDefault()): WeekSummary {
        val range = Period.WEEK.range(day)
        val start = range.start
        val end = range.endInclusive
        val inProgress = end >= today
        val habitFrom = start.minusDays(HABIT_DAYS)
        val habitTo = start.minusDays(1)
        val notes = mutableListOf<String>()
        val impossible = mutableListOf<String>()

        /** Mesures d'une période, sans le jour en cours pour un cumul (il n'est pas fini). */
        fun observations(m: Metric, from: LocalDate, to: LocalDate): List<Obs> {
            val last = minOf(to, if (m.kind == Kind.TOTAL) today.minusDays(1) else today)
            if (last < from) return emptyList()
            val origins = src.origins(m, from, last)
            return src.series(m, from, last).toSortedMap().map { (d, v) -> Obs(d, v, origins[d].orEmpty()) }
        }

        fun evaluate(t: Topic): Result? {
            val raw = observations(t.metric, start, end).filter { it.value != 0.0 }
            var week = raw.filter { Plausible.ok(t.metric, it.value) }
            if (week.size < raw.size) impossible += "${t.name} (${raw.size - week.size})"
            var habit = observations(t.metric, habitFrom, habitTo).filter { Plausible.ok(t.metric, it.value) }
            if (t.metric == Metric.WEIGHT) {
                // Quelqu'un d'autre sur la balance : une pesée à plus de 10 % des autres n'est pas comptée, et c'est dit
                val all = (week + habit).map { it.value }.sorted()
                if (all.size >= 5) {
                    val mid = all[all.size / 2]
                    fun far(o: Obs) = abs(o.value - mid) > mid * 0.10
                    val odd = week.filter(::far)
                    // La majorité des pesées de la semaine : ce n'est plus une erreur isolée, on les garde
                    if (odd.size <= maxOf(1, week.size / 2)) {
                        odd.forEach { notes += "Pesée très éloignée des autres, non comptée : ${t.show(it.value)} (${weekday(it.day)})." }
                        week = week - odd.toSet()
                    }
                    habit = habit.filterNot(::far)
                }
            }
            if (week.isEmpty()) return null
            val now = PeriodStats.of(week.map { it.value })
            val before = PeriodStats.of(habit.map { it.value })
            val shown = t.round(now.mean!!)
            val usual = before.mean?.let(t::round)
            val verdict = when {
                inProgress -> Verdict.IN_PROGRESS
                now.days < t.minWeek -> Verdict.FEW_WEEK
                before.days < t.minHabit -> Verdict.FEW_HABIT
                !sameOrigin(week, habit) -> Verdict.OTHER_SOURCE
                else -> judge(shown - usual!!, now, before, t.floor(usual))
            }
            return Result(t, shown, usual, now.days, before.days, verdict, week)
        }

        /** Première façon de mesurer (hors mesures masquées) qui a le plus de jours. */
        fun best(topics: List<Topic>): Result? = topics.filter { it.metric !in hidden }.mapNotNull(::evaluate).maxByOrNull { it.n }

        val alerts = mutableListOf<WeekSentence>()
        val body = mutableListOf<WeekSentence>()
        val noHabit = mutableListOf<String>()
        val otherSource = mutableListOf<String>()
        fun remark(v: Verdict, name: String) {
            if (v == Verdict.FEW_HABIT) noHabit += name
            if (v == Verdict.OTHER_SOURCE) otherSource += name
        }

        fun sentence(r: Result): WeekSentence {
            val t = r.topic
            val v = t.show(r.now)
            remark(r.verdict, t.name)
            val text = when {
                r.n == 1 -> t.single(v)
                r.verdict == Verdict.UP -> "${t.fact(v)}, ${t.show(r.diff)} de plus que d'habitude"
                r.verdict == Verdict.DOWN -> "${t.fact(v)}, ${t.show(r.diff)} de moins que d'habitude"
                r.verdict == Verdict.STABLE -> t.stable(v)
                r.verdict == Verdict.NEAR -> "${t.fact(v)}, sans écart net avec vos habitudes"
                r.verdict == Verdict.FEW_WEEK -> "${t.fact(v)}, mais sur ${t.count(r.n)} seulement"
                else -> t.fact(v)
            }
            return WeekSentence(t.metric, tone(r.verdict), "$text.", figures(v, r.habit?.takeIf { compared(r.verdict) }?.let(t::show), t.count(r.n)))
        }

        // --- Sommeil
        best(SLEEP)?.let { body += sentence(it) }

        // --- Cœur : une seule phrase si le pouls au repos et la VFC ne bougent pas
        val rest = best(RESTING)
        val hrv = best(HRV)
        if (rest?.verdict == Verdict.STABLE && hrv?.verdict == Verdict.STABLE) {
            val a = rest.topic; val b = hrv.topic
            body += WeekSentence(a.metric, WeekSentence.Tone.USUAL,
                "Votre ${a.name} et votre ${b.name} sont stables, à ${a.show(rest.now)} et ${b.show(hrv.now)} en moyenne.",
                "${a.metric.short} : ${a.show(rest.now)} · d'habitude ${a.show(rest.habit!!)} · ${a.count(rest.n)} ; " +
                    "${b.metric.short} : ${b.show(hrv.now)} · d'habitude ${b.show(hrv.habit!!)} · ${b.count(hrv.n)}")
        } else {
            rest?.let { body += sentence(it) }
            hrv?.let { body += sentence(it) }
        }

        // --- Tension
        pressure(src, start, minOf(end, today), habitFrom, habitTo, inProgress, zone, Metric.SYSTOLIC in hidden, ::remark) { impossible += "tension ($it)" }?.let {
            if (it.tone == WeekSentence.Tone.ALERT) alerts += it else body += it
        }

        // --- Activité, et sa journée la plus active
        val activity = best(ACTIVITY)
        val peak = activity?.let { peak(it) }
        activity?.let { body += sentence(it) }
        val peakAt = body.size
        best(WEIGHT)?.let { body += sentence(it) }
        best(MEALS)?.let { body += sentence(it) }

        alerts += otherAlerts(src, start, minOf(end, today), zone)

        if (peak != null) {
            val (o, value) = peak
            if (alerts.size + body.size < MAX_SENTENCES) {
                val name = weekday(o.day).replaceFirstChar { it.uppercase() }
                body.add(peakAt, WeekSentence(activity.topic.metric, WeekSentence.Tone.USUAL,
                    "$name ${if (inProgress) "est pour l'instant" else "a été"} votre journée la plus active.", "${Fmt.dayLong(o.day)} : $value"))
            } else {
                val s = body[peakAt - 1]
                body[peakAt - 1] = s.copy(text = s.text.dropLast(1) + " ; la journée la plus active ${if (inProgress) "est pour l'instant" else "a été"} ${weekday(o.day)}.",
                    figures = s.figures + " · ${weekday(o.day)} : $value")
            }
        }

        // Le plus important d'abord ; à importance égale, l'ordre des thèmes ci-dessus (tri stable)
        val sorted = (alerts + body).sortedBy { it.tone }
        val kept = sorted.take(MAX_SENTENCES)
        val dropped = sorted.drop(MAX_SENTENCES)

        if (inProgress && kept.isNotEmpty()) notes.add(0, "Semaine en cours : chiffres provisoires, sans comparaison avec vos habitudes. Les pas et les repas sont comptés jusqu'à hier.")
        if (kept.isEmpty()) notes.add(0, if (inProgress) "Pas encore de mesure à résumer cette semaine." else "Aucune mesure à résumer cette semaine-là.")
        else if (kept.size < 3 && !inProgress) notes += "Peu de choses mesurées cette semaine-là : le résumé est court."
        if (noHabit.isNotEmpty()) notes += "Trop peu de mesures dans les 30 jours d'avant pour comparer : ${noHabit.joinToString(", ")}."
        if (otherSource.isNotEmpty()) notes += "Mesuré par un autre appareil ou une autre appli que les 30 jours d'avant, donc sans comparaison : ${otherSource.joinToString(", ")}."
        if (impossible.isNotEmpty()) notes += "Valeurs impossibles non comptées : ${impossible.joinToString(", ")}."
        if (dropped.isNotEmpty()) notes += "Aussi mesuré, voir Tendances : ${dropped.joinToString(", ") { it.metric.label.replaceFirstChar { c -> c.lowercase() } }}."
        return WeekSummary(start, end, inProgress, kept, notes)
    }

    private fun compared(v: Verdict) = v in setOf(Verdict.UP, Verdict.DOWN, Verdict.STABLE, Verdict.NEAR)

    private fun tone(v: Verdict) = when (v) {
        Verdict.UP, Verdict.DOWN -> WeekSentence.Tone.CHANGE
        Verdict.FEW_WEEK -> WeekSentence.Tone.FEW
        else -> WeekSentence.Tone.USUAL
    }

    private fun figures(mean: String, habit: String?, count: String) =
        listOfNotNull(if (count.startsWith("1 ")) mean else "moyenne $mean", habit?.let { "d'habitude $it" }, count).joinToString(" · ").replaceFirstChar { it.uppercase() }

    private fun weekday(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.FULL, Fmt.locale)

    /** Journée la plus active, s'il y a assez de jours et un seul maximum. */
    private fun peak(r: Result): Pair<Obs, String>? {
        if (r.n < r.topic.minWeek) return null
        val top = r.days.maxBy { it.value }
        if (r.days.count { r.topic.round(it.value) == r.topic.round(top.value) } > 1) return null
        val v = r.topic.show(r.topic.round(top.value))
        return top to if (r.topic.metric == Metric.STEPS) "$v pas" else v
    }

    /** Tension : moyenne des prises comme dans le rapport, avec ses seuils. */
    private fun pressure(
        src: Source, from: LocalDate, to: LocalDate, habitFrom: LocalDate, habitTo: LocalDate, inProgress: Boolean, zone: ZoneId,
        hidden: Boolean, remark: (Verdict, String) -> Unit, onImpossible: (Int) -> Unit,
    ): WeekSentence? {
        fun ok(r: BloodPressure.Reading) = Plausible.ok(Metric.SYSTOLIC, r.sys) && Plausible.ok(Metric.DIASTOLIC, r.dia) && r.sys > r.dia
        fun day(r: BloodPressure.Reading) = Instant.ofEpochMilli(r.systolic.time).atZone(zone).toLocalDate()
        fun read(a: LocalDate, b: LocalDate) = BloodPressure.readings(src.samples(Metric.SYSTOLIC, a, b), src.samples(Metric.DIASTOLIC, a, b))
        fun show(sys: Double, dia: Double) = "${Fmt.num(sys, 0)}/${Fmt.num(dia, 0)}"
        val all = read(from, to)
        val week = all.filter(::ok)
        if (week.size < all.size && !hidden) onImpossible(all.size - week.size)
        if (week.isEmpty()) return null
        val sys = PeriodStats.of(week.map { it.sys })
        val dia = PeriodStats.of(week.map { it.dia })
        val n = week.size
        val mean = show(sys.mean!!, dia.mean!!)
        val count = "$n mesure${if (n > 1) "s" else ""}"
        val home = "${Fmt.num(BloodPressure.HOME_SYS, 0)}/${Fmt.num(BloodPressure.HOME_DIA, 0)} mmHg"
        val enough = n >= 3 && week.map(::day).distinct().size >= 2
        val above = BloodPressure.aboveHome(sys.mean, dia.mean)
        val worst = week.filter { BloodPressure.grade3(it.sys, it.dia) }.maxWithOrNull(compareBy({ it.sys }, { it.dia }))

        if (worst != null) {
            val grade3 = "${Fmt.num(BloodPressure.GRADE3_SYS, 0)}/${Fmt.num(BloodPressure.GRADE3_DIA, 0)} mmHg"
            return WeekSentence(Metric.SYSTOLIC, WeekSentence.Tone.ALERT,
                "Une mesure de tension a atteint ${show(worst.sys, worst.dia)} mmHg ${weekday(day(worst))}, dans la classe la plus élevée (à partir de $grade3) : parlez-en à un médecin sans tarder.",
                figures("$mean mmHg", null, count))
        }
        if (above && enough) return WeekSentence(Metric.SYSTOLIC, WeekSentence.Tone.ALERT,
            "Votre tension a été de $mean mmHg en moyenne, au-dessus du repère pour une mesure à la maison ($home) : parlez-en à un médecin.",
            figures("$mean mmHg", null, count))
        if (hidden) return null

        val fact = if (n == 1) "Une seule mesure de tension : $mean mmHg" else "Votre tension a été de $mean mmHg en moyenne"
        val habit = read(habitFrom, habitTo).filter(::ok)
        val hs = PeriodStats.of(habit.map { it.sys })
        val hd = PeriodStats.of(habit.map { it.dia })
        fun obs(l: List<BloodPressure.Reading>) = l.map { Obs(day(it), it.sys, it.systolic.source) }
        fun whole(v: Double) = Math.round(v).toDouble()
        var vs = when {
            inProgress -> Verdict.IN_PROGRESS
            !enough -> Verdict.FEW_WEEK
            habit.size < 4 -> Verdict.FEW_HABIT
            !sameOrigin(obs(week), obs(habit)) -> Verdict.OTHER_SOURCE
            else -> judge(whole(sys.mean) - whole(hs.mean!!), sys, hs, BP_FLOOR)
        }
        remark(vs, "tension")
        val changed = setOf(Verdict.UP, Verdict.DOWN)
        var part = "le chiffre du haut"
        var diff = if (compared(vs)) abs(whole(sys.mean) - whole(hs.mean!!)) else 0.0
        if (compared(vs) && vs !in changed) {
            val vd = judge(whole(dia.mean) - whole(hd.mean!!), dia, hd, BP_FLOOR)
            if (vd in changed) { vs = vd; part = "le chiffre du bas"; diff = abs(whole(dia.mean) - whole(hd.mean)) }
            else if (vd == Verdict.NEAR) vs = Verdict.NEAR
        }
        val text = when {
            above -> "$fact, au-dessus du repère pour une mesure à la maison ($home), mais c'est trop peu de mesures pour conclure"
            vs == Verdict.UP -> "$fact, soit ${Fmt.num(diff, 0)} mmHg de plus que d'habitude pour $part"
            vs == Verdict.DOWN -> "$fact, soit ${Fmt.num(diff, 0)} mmHg de moins que d'habitude pour $part"
            vs == Verdict.STABLE -> "Votre tension est stable, à $mean mmHg en moyenne"
            vs == Verdict.NEAR -> "$fact, sans écart net avec vos habitudes"
            vs == Verdict.FEW_WEEK && n > 1 -> "$fact, mais sur $count seulement"
            else -> fact
        }
        // Au-dessus du repère, même sur peu de mesures : dit parmi les premières phrases, jamais laissé de côté
        return WeekSentence(Metric.SYSTOLIC, if (above) WeekSentence.Tone.CHANGE else tone(vs), "$text.", figures("$mean mmHg", if (compared(vs)) show(hs.mean!!, hd.mean!!) + " mmHg" else null, count))
    }

    /** Autres valeurs pour lesquelles les fiches des mesures conseillent déjà un avis médical. */
    private fun otherAlerts(src: Source, from: LocalDate, to: LocalDate, zone: ZoneId): List<WeekSentence> {
        val out = mutableListOf<WeekSentence>()
        fun add(m: Metric, text: String, figures: String) { out += WeekSentence(m, WeekSentence.Tone.ALERT, text, figures) }
        fun total(m: Metric) = Math.round(src.series(m, from, to).values.filter { it > 0 }.sum()).toInt()

        val ecg = total(Metric.ECG_AFIB)
        if (ecg > 0) add(Metric.ECG_AFIB,
            if (ecg == 1) "Un électrocardiogramme a été classé « fibrillation atriale » par l'appareil : montrez-le à un médecin."
            else "$ecg électrocardiogrammes ont été classés « fibrillation atriale » par l'appareil : montrez-les à un médecin.",
            "$ecg ECG")
        val rhythm = total(Metric.ALERT_IRREGULAR)
        if (rhythm > 0) add(Metric.ALERT_IRREGULAR,
            if (rhythm == 1) "Une alerte de rythme cardiaque irrégulier a été enregistrée : signalez-la à un médecin."
            else "$rhythm alertes de rythme cardiaque irrégulier ont été enregistrées : signalez-les à un médecin.",
            "$rhythm alerte${if (rhythm > 1) "s" else ""}")

        val spo2 = src.series(Metric.SPO2, from, to).values.filter { Plausible.ok(Metric.SPO2, it) }
        if (spo2.size >= 3 && Math.round(spo2.average() * 10) / 10.0 < SPO2_LOW) {
            val v = Fmt.num(spo2.average(), 1) + " %"
            add(Metric.SPO2, "Votre saturation en oxygène a été de $v en moyenne, sous le repère de ${Fmt.num(SPO2_LOW, 0)} % : parlez-en à un médecin.",
                figures(v, null, "${spo2.size} jours mesurés"))
        }
        val ahi = src.series(Metric.AHI, from, to).values.filter { Plausible.ok(Metric.AHI, it) }
        if (ahi.size >= 3 && ahi.average() >= AHI_MODERATE) {
            val v = Fmt.value(Metric.AHI, ahi.average())
            add(Metric.AHI, "Votre index d'apnées-hypopnées a été de $v en moyenne, au-dessus du repère de ${Fmt.num(AHI_MODERATE, 0)}/h (mesure de dépistage) : parlez-en à un médecin.",
                figures(v, null, "${ahi.size} nuits mesurées"))
        }
        val fever = src.samples(Metric.BODY_TEMP, from, to).filter { Plausible.ok(Metric.BODY_TEMP, it.value) }.maxByOrNull { it.value }
        if (fever != null && fever.value >= FEVER) {
            val d = Instant.ofEpochMilli(fever.time).atZone(zone).toLocalDate()
            val v = Fmt.value(Metric.BODY_TEMP, fever.value)
            add(Metric.BODY_TEMP, "Votre température a atteint $v ${weekday(d)}, au-dessus du repère de fièvre (${Fmt.num(FEVER, 0)} °C) : si cela dure ou vous inquiète, parlez-en à un médecin.",
                "Maximum $v")
        }
        return out
    }

    private const val BP_FLOOR = 5.0
    /** Repères des fiches de [Metric] (SPO2, AHI, BODY_TEMP). */
    private const val SPO2_LOW = 94.0
    private const val AHI_MODERATE = 15.0
    private const val FEVER = 38.0
}
