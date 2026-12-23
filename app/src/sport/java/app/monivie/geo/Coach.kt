package app.monivie.geo

import app.monivie.data.Sport
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

// ---------------------------------------------------------------- Fractionné

/** Une étape d'une séance de fractionné : durée (s) ou distance (m). */
data class Step(val kind: Kind, val seconds: Int? = null, val meters: Int? = null) {
    enum class Kind(val key: String, val label: String, val spoken: String) {
        WARMUP("echauffement", "Échauffement", "Échauffement"), WORK("effort", "Effort", "Effort"),
        REST("recup", "Récupération", "Récupération"), COOLDOWN("retour", "Retour au calme", "Retour au calme")
    }
    fun amount(): String = when {
        meters != null -> if (meters >= 1000 && meters % 1000 == 0) "${meters / 1000} km" else "$meters m"
        seconds != null -> if (seconds >= 60 && seconds % 60 == 0) "${seconds / 60} min" else if (seconds >= 60) "${seconds / 60} min ${seconds % 60} s" else "$seconds s"
        else -> ""
    }
    fun spokenAmount(): String = when {
        meters != null -> if (meters >= 1000 && meters % 1000 == 0) "${meters / 1000} kilomètre" + (if (meters >= 2000) "s" else "") else "$meters mètres"
        seconds != null -> Voice.duration(seconds.toDouble())
        else -> ""
    }
}

/** Une séance de fractionné : échauffement, N × (effort, récupération), retour au calme. */
data class IntervalPlan(val name: String, val warmup: Step?, val work: Step, val rest: Step?, val repeats: Int, val cooldown: Step?) {
    /** Toutes les étapes dans l'ordre (la dernière récupération est sautée). */
    val steps: List<Step> = buildList {
        warmup?.let { add(it) }
        repeat(repeats) { i -> add(work); if (rest != null && i < repeats - 1) add(rest) }
        cooldown?.let { add(it) }
    }

    fun summary(): String = buildList {
        warmup?.let { add(it.amount() + " d'échauffement") }
        add("$repeats × " + work.amount() + (rest?.let { " (récup " + it.amount() + ")" } ?: ""))
        cooldown?.let { add(it.amount() + " de retour au calme") }
    }.joinToString(", ")

    fun toJson(): JSONObject = JSONObject().put("nom", name).put("n", repeats)
        .put("echauffement", warmup?.toJson() ?: JSONObject.NULL).put("effort", work.toJson())
        .put("recup", rest?.toJson() ?: JSONObject.NULL).put("retour", cooldown?.toJson() ?: JSONObject.NULL)

    companion object {
        private fun Step.toJson() = JSONObject().put("type", kind.key).put("s", seconds ?: JSONObject.NULL).put("m", meters ?: JSONObject.NULL)
        private fun step(o: JSONObject?): Step? = o?.let {
            Step(Step.Kind.entries.first { k -> k.key == it.getString("type") }, if (it.isNull("s")) null else it.getInt("s"), if (it.isNull("m")) null else it.getInt("m"))
        }
        fun fromJson(o: JSONObject) = IntervalPlan(o.getString("nom"), step(o.optJSONObject("echauffement")), step(o.getJSONObject("effort"))!!,
            step(o.optJSONObject("recup")), o.getInt("n"), step(o.optJSONObject("retour")))

        private val W10 = Step(Step.Kind.WARMUP, seconds = 600)
        private val C10 = Step(Step.Kind.COOLDOWN, seconds = 600)
        /** Séances classiques, prêtes à l'emploi. */
        val PRESETS = listOf(
            IntervalPlan("30/30", W10, Step(Step.Kind.WORK, seconds = 30), Step(Step.Kind.REST, seconds = 30), 10, C10),
            IntervalPlan("1 min / 1 min", W10, Step(Step.Kind.WORK, seconds = 60), Step(Step.Kind.REST, seconds = 60), 8, C10),
            IntervalPlan("4 × 4 min", W10, Step(Step.Kind.WORK, seconds = 240), Step(Step.Kind.REST, seconds = 180), 4, C10),
            IntervalPlan("6 × 400 m", W10, Step(Step.Kind.WORK, meters = 400), Step(Step.Kind.REST, seconds = 90), 6, C10),
            IntervalPlan("5 × 1 000 m", W10, Step(Step.Kind.WORK, meters = 1000), Step(Step.Kind.REST, seconds = 120), 5, C10),
            IntervalPlan("Marche / course (débutant)", Step(Step.Kind.WARMUP, seconds = 300), Step(Step.Kind.WORK, seconds = 60), Step(Step.Kind.REST, seconds = 90), 8, Step(Step.Kind.COOLDOWN, seconds = 300)),
        )
    }
}

/**
 * Où on en est dans une séance de fractionné. Chaque étape commence au temps en mouvement et à la
 * distance réels où la précédente a fini ([startSeconds], [startMeters]) ; l'état tient en trois
 * nombres, gardés pour reprendre après un redémarrage.
 */
class Intervals(val plan: IntervalPlan, var index: Int = 0, var startSeconds: Double = 0.0, var startMeters: Double = 0.0) {
    data class At(val index: Int, val step: Step?, val left: Double, val unitMeters: Boolean, val repeat: Int, val done: Boolean)

    /** Avance d'après les chiffres du moment ; renvoie l'état et si une étape (ou plus) vient de finir. */
    fun update(movingSeconds: Double, meters: Double): Pair<At, Boolean> {
        var changed = false
        while (index < plan.steps.size) {
            val s = plan.steps[index]
            val finished = if (s.meters != null) meters - startMeters >= s.meters else movingSeconds - startSeconds >= (s.seconds ?: 0)
            if (!finished) break
            index++; startSeconds = movingSeconds; startMeters = meters; changed = true
        }
        return at(movingSeconds, meters) to changed
    }

    fun at(movingSeconds: Double, meters: Double): At {
        val rep = plan.steps.take(index + 1).count { it.kind == Step.Kind.WORK }
        val s = plan.steps.getOrNull(index) ?: return At(index, null, 0.0, false, rep, true)
        return if (s.meters != null) At(index, s, (s.meters - (meters - startMeters)).coerceAtLeast(0.0), true, rep, false)
        else At(index, s, ((s.seconds ?: 0) - (movingSeconds - startSeconds)).coerceAtLeast(0.0), false, rep, false)
    }
}

// ---------------------------------------------------------------- Phrases du coach vocal

/** Ce que dit le coach : des phrases courtes, en français, faciles à suivre en courant. */
object Voice {
    data class Settings(
        val enabled: Boolean = false,
        /** Annonce tous les [everyKm] km (0 : jamais). */
        val everyKm: Double = 1.0,
        /** Annonce toutes les [everyMin] minutes (0 : jamais). */
        val everyMin: Int = 0,
        val sayPace: Boolean = true,
        val sayLastSplit: Boolean = true,
        val sayHr: Boolean = true,
        val sayPause: Boolean = true,
    )

    fun duration(seconds: Double): String {
        val s = seconds.roundToInt()
        val h = s / 3600; val m = (s / 60) % 60; val sec = s % 60
        return buildList {
            if (h > 0) add("$h heure" + if (h > 1) "s" else "")
            if (m > 0) add("$m minute" + if (m > 1) "s" else "")
            if (sec > 0 && h == 0) add("$sec seconde" + if (sec > 1) "s" else "")
        }.ifEmpty { listOf("0 seconde") }.joinToString(" ")
    }

    fun distance(meters: Double): String {
        val km = meters / 1000
        return when {
            km < 1 -> "${(meters / 10).roundToInt() * 10} mètres"
            km % 1.0 < 0.05 -> "${km.toInt()} kilomètre" + if (km >= 2) "s" else ""
            else -> String.format(java.util.Locale.FRANCE, "%.1f", km).replace(",0", "") + " kilomètres"
        }
    }

    /** Allure (min/km) dite à voix haute : « 5 minutes 30 au kilomètre ». */
    fun pace(metersPerSecond: Double): String? {
        if (metersPerSecond < 0.3) return null
        val s = (1000 / metersPerSecond).roundToInt()
        return "${s / 60} minute" + (if (s / 60 > 1) "s" else "") + (if (s % 60 > 0) " ${s % 60}" else "") + " au kilomètre"
    }

    fun speed(metersPerSecond: Double): String? = if (metersPerSecond < 0.3) null else "${(metersPerSecond * 3.6).roundToInt()} kilomètres heure"

    /** L'annonce de mi-parcours : distance, temps, allure ou vitesse, dernier km, pouls. */
    fun update(s: Settings, sport: Sport, usesPace: Boolean, meters: Double, movingSeconds: Double, lastSplitSeconds: Double?, hr: Double?): String = buildList {
        add(distance(meters))
        add("temps " + duration(movingSeconds))
        if (s.sayPace && movingSeconds > 0 && meters > 0) {
            val avg = meters / movingSeconds
            (if (usesPace) pace(avg)?.let { "allure moyenne $it" } else speed(avg)?.let { "vitesse moyenne $it" })?.let { add(it) }
        }
        if (s.sayLastSplit && usesPace && lastSplitSeconds != null && lastSplitSeconds > 0) add("dernier kilomètre " + duration(lastSplitSeconds))
        if (s.sayHr && hr != null) add("pouls ${hr.roundToInt()}")
    }.joinToString(". ") { it.replaceFirstChar { c -> c.uppercase() } } + "."

    /** Changement d'étape d'un fractionné. */
    fun step(plan: IntervalPlan, at: Intervals.At): String {
        val s = at.step ?: return "Séance de fractionné terminée. Bravo !"
        val work = plan.steps.count { it.kind == Step.Kind.WORK }
        return when (s.kind) {
            Step.Kind.WORK -> "Effort ${at.repeat} sur $work. " + s.spokenAmount() + ". C'est parti !"
            Step.Kind.REST -> "Récupération. " + s.spokenAmount() + "."
            Step.Kind.WARMUP -> "Échauffement. " + s.spokenAmount() + "."
            Step.Kind.COOLDOWN -> "Retour au calme. " + s.spokenAmount() + "."
        }
    }

    fun toJson(s: Settings): String = JSONObject().put("actif", s.enabled).put("km", s.everyKm).put("min", s.everyMin).put("allure", s.sayPace)
        .put("dernier", s.sayLastSplit).put("fc", s.sayHr).put("pause", s.sayPause).toString()

    fun fromJson(j: String?): Settings = j?.let { runCatching { JSONObject(it) }.getOrNull() }?.let { o ->
        Settings(o.optBoolean("actif"), o.optDouble("km", 1.0), o.optInt("min"), o.optBoolean("allure", true), o.optBoolean("dernier", true),
            o.optBoolean("fc", true), o.optBoolean("pause", true))
    } ?: Settings()
}

/** Quand annoncer : à chaque palier de distance ou de temps franchi (une seule fois par palier). */
class Announcer(private val settings: Voice.Settings) {
    private var lastKmMark = 0
    private var lastMinMark = 0

    /** Repart des chiffres actuels (reprise d'un enregistrement) sans annoncer ce qui est déjà passé. */
    fun resumeAt(meters: Double, movingSeconds: Double) {
        if (settings.everyKm > 0) lastKmMark = (meters / 1000 / settings.everyKm).toInt()
        if (settings.everyMin > 0) lastMinMark = (movingSeconds / 60 / settings.everyMin).toInt()
    }

    /** Vrai si un palier vient d'être franchi. */
    fun due(meters: Double, movingSeconds: Double): Boolean {
        var due = false
        if (settings.everyKm > 0) {
            val k = (meters / 1000 / settings.everyKm).toInt()
            if (k > lastKmMark) { lastKmMark = k; due = true }
        }
        if (settings.everyMin > 0) {
            val k = (movingSeconds / 60 / settings.everyMin).toInt()
            if (k > lastMinMark) { lastMinMark = k; due = true }
        }
        return due
    }
}

internal fun intervalPlansToJson(l: List<IntervalPlan>) = JSONArray(l.map { it.toJson() }).toString()
internal fun intervalPlansFromJson(s: String?): List<IntervalPlan> = s?.let { runCatching { JSONArray(it).objects().map(IntervalPlan::fromJson) }.getOrNull() } ?: emptyList()
