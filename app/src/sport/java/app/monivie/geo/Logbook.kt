package app.monivie.geo

import app.monivie.data.Sport
import org.json.JSONArray
import org.json.JSONObject

/**
 * Carnet de séance, pour les sports où le GPS ne dit rien d'utile :
 * escalade (voies et blocs), street workout et musculation (séries), natation en bassin (longueurs),
 * skate, BMX et roller (figures). Tout reste sur le téléphone, dans sport_kv (« seance:<id> »).
 */
object Logbook {

    enum class Kind { CLIMB, SETS, POOL, TRICKS }

    /** Sports proposés, dans l'ordre de l'écran de choix. */
    val SPORTS = listOf(Sport.CLIMBING, Sport.STREET_WORKOUT, Sport.STRENGTH, Sport.SWIMMING, Sport.SKATEBOARD, Sport.BMX, Sport.ROLLER)

    fun kindOf(s: Sport): Kind? = when (s) {
        Sport.CLIMBING -> Kind.CLIMB
        Sport.STREET_WORKOUT, Sport.STRENGTH, Sport.HIIT -> Kind.SETS
        Sport.SWIMMING -> Kind.POOL
        Sport.SKATEBOARD, Sport.BMX, Sport.ROLLER -> Kind.TRICKS
        else -> null
    }

    fun label(s: Sport): String = when (s) {
        Sport.SWIMMING -> "Natation en bassin"
        Sport.SKATEBOARD -> "Skate (figures)"
        Sport.BMX -> "BMX (figures)"
        Sport.ROLLER -> "Roller (figures)"
        else -> s.label
    }

    // ------------------------------------------------------------ Escalade

    /** Cotations françaises (voie), aussi utilisées pour le bloc (échelle de Fontainebleau). */
    val GRADES = listOf("3", "4a", "4b", "4c", "5a", "5b", "5c", "6a", "6a+", "6b", "6b+", "6c", "6c+",
        "7a", "7a+", "7b", "7b+", "7c", "7c+", "8a", "8a+", "8b", "8b+", "8c", "8c+", "9a", "9a+", "9b", "9b+", "9c")

    fun gradeIndex(g: String): Int = GRADES.indexOf(g.lowercase())

    enum class Style(val label: String, val sent: Boolean) {
        ONSIGHT("À vue", true), FLASH("Flash", true), REDPOINT("Enchaînée", true), ATTEMPT("Essai", false)
    }

    data class Ascent(val grade: String, val style: Style, val boulder: Boolean)

    // ------------------------------------------------------------ Séries

    /** Exercice tenu en secondes (gainage, L-sit…) plutôt qu'en répétitions. */
    data class Exercise(val name: String, val hold: Boolean = false)

    val STREET_EXERCISES = listOf(
        Exercise("Tractions"), Exercise("Dips"), Exercise("Pompes"), Exercise("Muscle-up"), Exercise("Squats"),
        Exercise("Tractions australiennes"), Exercise("Relevés de jambes"), Exercise("Pistol squat"), Exercise("Pompes en pike"),
        Exercise("Gainage", hold = true), Exercise("L-sit", hold = true), Exercise("Front lever", hold = true),
        Exercise("Équilibre sur les mains", hold = true), Exercise("Planche", hold = true),
    )
    val GYM_EXERCISES = listOf(
        Exercise("Développé couché"), Exercise("Squat"), Exercise("Soulevé de terre"), Exercise("Développé militaire"),
        Exercise("Rowing"), Exercise("Tractions"), Exercise("Dips"), Exercise("Curl biceps"), Exercise("Extension triceps"),
        Exercise("Presse à cuisses"), Exercise("Fentes"), Exercise("Gainage", hold = true),
    )

    fun exercises(s: Sport) = if (s == Sport.STRENGTH) GYM_EXERCISES else STREET_EXERCISES

    // ------------------------------------------------------------ Séances guidées (sans vidéo : exercice, objectif, repos, voix)

    data class Step(val exercise: Exercise, val target: Int)
    data class Program(val name: String, val level: String, val sport: Sport, val rounds: Int, val rest: Int, val steps: List<Step>) {
        /** Toutes les séries, tour après tour. */
        val plan: List<Step> get() = (1..rounds).flatMap { steps }
        fun describe() = "$level · $rounds tours · " + steps.joinToString(", ") { it.exercise.name.lowercase() }
    }

    private fun e(n: String) = STREET_EXERCISES.firstOrNull { it.name == n } ?: GYM_EXERCISES.first { it.name == n }

    val PROGRAMS = listOf(
        Program("Premiers pas", "Débutant", Sport.STREET_WORKOUT, 3, 60,
            listOf(Step(e("Tractions australiennes"), 6), Step(e("Pompes"), 8), Step(e("Squats"), 15), Step(e("Gainage"), 30))),
        Program("Tout le corps", "Intermédiaire", Sport.STREET_WORKOUT, 3, 75,
            listOf(Step(e("Tractions"), 6), Step(e("Dips"), 10), Step(e("Pompes"), 15), Step(e("Squats"), 20), Step(e("Relevés de jambes"), 10))),
        Program("Haut du corps", "Intermédiaire", Sport.STREET_WORKOUT, 4, 90,
            listOf(Step(e("Tractions"), 8), Step(e("Dips"), 12), Step(e("Pompes en pike"), 8))),
        Program("Gainage et abdos", "Tous niveaux", Sport.STREET_WORKOUT, 3, 45,
            listOf(Step(e("Gainage"), 45), Step(e("Relevés de jambes"), 12), Step(e("L-sit"), 10))),
        Program("Force avancée", "Avancé", Sport.STREET_WORKOUT, 5, 120,
            listOf(Step(e("Muscle-up"), 3), Step(e("Pistol squat"), 5), Step(e("Front lever"), 8))),
        Program("Salle : débuter", "Débutant", Sport.STRENGTH, 3, 90,
            listOf(Step(e("Squat"), 10), Step(e("Développé couché"), 10), Step(e("Rowing"), 10), Step(e("Gainage"), 30))),
        Program("Salle : force 5 × 5", "Intermédiaire", Sport.STRENGTH, 5, 150,
            listOf(Step(e("Squat"), 5), Step(e("Développé couché"), 5), Step(e("Soulevé de terre"), 5))),
    )

    fun programs(s: Sport) = PROGRAMS.filter { it.sport == s || (s == Sport.HIIT && it.sport == Sport.STREET_WORKOUT) }

    /** Où en est la séance guidée : indice de la prochaine série du plan (= taille du plan quand c'est fini). */
    fun programAt(s: Session): Pair<Program, Int>? {
        val p = PROGRAMS.firstOrNull { it.name == s.program } ?: return null
        return p to (s.sets.size - s.programFrom).coerceIn(0, p.plan.size)
    }

    // ------------------------------------------------------------ Natation guidée

    /** Un bloc de nage : [reps] × [meters] m, [rest] s de repos après chaque. */
    data class SwimBlock(val reps: Int, val meters: Int, val rest: Int, val what: String)

    data class SwimProgram(val name: String, val level: String, val blocks: List<SwimBlock>) {
        /** Chaque répétition à la suite : (bloc, n° dans le bloc). */
        val plan get() = blocks.flatMapIndexed { b, bl -> (1..bl.reps).map { b to it } }
        val total get() = blocks.sumOf { it.reps * it.meters }
        fun describe() = blocks.joinToString(" · ") { (if (it.reps > 1) "${it.reps} × " else "") + "${it.meters} m " + it.what }
    }

    val SWIMS = listOf(
        SwimProgram("Découverte", "Débutant", listOf(SwimBlock(1, 100, 30, "tranquille"), SwimBlock(6, 25, 30, "un peu plus vite"), SwimBlock(1, 100, 0, "souple"))),
        SwimProgram("Un kilomètre", "Débutant", listOf(SwimBlock(1, 200, 30, "échauffement"), SwimBlock(6, 100, 20, "régulier"), SwimBlock(1, 200, 0, "retour au calme"))),
        SwimProgram("Vitesse", "Intermédiaire", listOf(SwimBlock(1, 300, 30, "échauffement"), SwimBlock(8, 50, 15, "vite"), SwimBlock(4, 100, 20, "allure de course"), SwimBlock(1, 200, 0, "retour au calme"))),
        SwimProgram("Fond 2 000 m", "Confirmé", listOf(SwimBlock(1, 400, 30, "échauffement"), SwimBlock(3, 400, 30, "régulier"), SwimBlock(1, 400, 0, "retour au calme"))),
    )

    /** Où en est la séance de nage guidée : n° de la répétition en cours, mètres déjà faits dedans ; null si pas de séance guidée. */
    data class SwimAt(val program: SwimProgram, val index: Int, val doneInRep: Int) {
        val finished get() = index >= program.plan.size
        val block get() = program.plan.getOrNull(index)?.let { program.blocks[it.first] }
        val rep get() = program.plan.getOrNull(index)?.second ?: 0
    }

    fun swimAt(s: Session): SwimAt? {
        val p = SWIMS.firstOrNull { it.name == s.program } ?: return null
        // En longueurs entières : 25 m en bassin de 33 m, c'est une longueur
        var laps = (s.laps.size - s.programFrom).coerceAtLeast(0)
        p.plan.forEachIndexed { i, (b, _) ->
            val need = lapsFor(p.blocks[b].meters, s.poolM)
            if (laps < need) return SwimAt(p, i, laps * s.poolM)
            laps -= need
        }
        return SwimAt(p, p.plan.size, 0)
    }

    fun lapsFor(meters: Int, poolM: Int) = ((meters + poolM / 2) / poolM).coerceAtLeast(1)

    /** Ce que dit la voix au début d'une répétition (ou à la fin). */
    fun swimAnnounce(a: SwimAt): String {
        val b = a.block ?: return "Séance terminée, bravo !"
        return (if (b.reps > 1) "${a.rep} sur ${b.reps} : " else "") + "${b.meters} mètres, ${b.what}."
    }

    /** Phrase du coach pour la série [i] du programme. */
    fun announce(p: Program, i: Int): String {
        if (i >= p.plan.size) return "Séance terminée, bravo !"
        val st = p.plan[i]
        val round = i / p.steps.size + 1
        val first = i % p.steps.size == 0
        return (if (first) "Tour $round sur ${p.rounds}. " else "") + st.exercise.name + ", " +
            st.target + (if (st.exercise.hold) " secondes." else " répétitions.")
    }

    /** Une série : [reps] répétitions (ou secondes si [hold]), avec [kg] de charge ou de lest. */
    data class WorkSet(val exercise: String, val reps: Int, val kg: Double = 0.0, val hold: Boolean = false)

    // ------------------------------------------------------------ Figures

    val TRICKS: Map<Sport, List<String>> = mapOf(
        Sport.SKATEBOARD to listOf("Ollie", "Pop shove-it", "Frontside 180", "Backside 180", "Kickflip", "Heelflip", "Manual",
            "Nose manual", "50-50", "5-0", "Boardslide", "Nosegrind", "Drop-in", "Rock to fakie", "Varial kickflip", "Tre flip"),
        Sport.BMX to listOf("Bunny hop", "Manual", "Nose manual", "Fakie", "180", "360", "Barspin", "Tailwhip", "Tuck no-hander",
            "X-up", "Feeble grind", "Peg grind", "Drop", "Wallride", "Footjam", "Backflip"),
        Sport.ROLLER to listOf("T-stop", "Powerslide", "Croisés avant", "Croisés arrière", "Patinage arrière", "180", "360",
            "Saut", "Drop-in", "Soul grind", "Royale", "Mizou", "Makio", "Fishbrain", "Backside grind", "Disaster"),
    )

    /** Une figure travaillée pendant la séance : [landed] réussies sur [tries] essais. */
    data class TrickTry(val name: String, val landed: Int, val tries: Int)

    // ------------------------------------------------------------ Séance

    data class Session(
        val sport: Sport,
        val startMs: Long,
        val ascents: List<Ascent> = emptyList(),
        val sets: List<WorkSet> = emptyList(),
        val poolM: Int = 25,
        /** Fin de chaque longueur, en ms depuis le départ. */
        val laps: List<Long> = emptyList(),
        val tricks: List<TrickTry> = emptyList(),
        val note: String = "",
        /** Séance guidée en cours (nom du programme) et nombre de séries faites avant son début. */
        val program: String? = null,
        val programFrom: Int = 0,
    ) {
        val kind get() = kindOf(sport)
        val poolDistance get() = laps.size * poolM

        /** Ce qui s'affiche dans la liste des séances. */
        fun summary(): String = when (kind) {
            Kind.CLIMB -> {
                val best = ascents.filter { it.style.sent }.maxByOrNull { gradeIndex(it.grade) }
                val routes = ascents.count { !it.boulder }; val blocs = ascents.size - routes
                listOfNotNull(routes.takeIf { it > 0 }?.let { "$it voie" + (if (it > 1) "s" else "") },
                    blocs.takeIf { it > 0 }?.let { "$it bloc" + (if (it > 1) "s" else "") }).joinToString(", ") +
                    (best?.let { " · max " + it.grade } ?: "")
            }
            Kind.SETS -> {
                val byEx = sets.groupBy { it.exercise }
                "${sets.size} série" + (if (sets.size > 1) "s" else "") + " · " + byEx.keys.take(3).joinToString(", ")
            }
            Kind.POOL -> "${laps.size} longueur" + (if (laps.size > 1) "s" else "") + " · $poolDistance m"
            Kind.TRICKS -> {
                val landed = tricks.sumOf { it.landed }
                "${tricks.size} figure" + (if (tricks.size > 1) "s" else "") + " · $landed réussie" + (if (landed > 1) "s" else "")
            }
            null -> ""
        }

        /** Titre de la séance. */
        fun title(): String = when (sport) {
            Sport.CLIMBING -> if (ascents.isNotEmpty() && ascents.all { it.boulder }) "Séance de bloc" else "Séance d'escalade"
            Sport.STREET_WORKOUT -> "Street workout"
            Sport.STRENGTH -> "Musculation"
            Sport.SWIMMING -> "Piscine · $poolDistance m"
            Sport.SKATEBOARD -> "Session skate"
            Sport.BMX -> "Session BMX"
            Sport.ROLLER -> "Session roller"
            else -> sport.label
        }

        /** Allure aux 100 m (s), en bassin. */
        fun pacePer100(): Double? {
            val d = poolDistance; val t = laps.lastOrNull() ?: return null
            return if (d > 0) t / 1000.0 / d * 100 else null
        }
    }

    // ------------------------------------------------------------ Records sur toutes les séances

    data class Bests(
        val routeGrade: String?, val boulderGrade: String?, val climbs: Int,
        /** Exercice → meilleure série (le plus de répétitions ou de secondes ; à égalité, la plus lourde). */
        val sets: Map<String, WorkSet>,
        /** Bassin : plus longue séance (m) et meilleure allure aux 100 m (s) sur au moins 200 m. */
        val longestSwim: Int, val bestPace100: Double?,
        /** Sport → figures déjà réussies au moins une fois. */
        val tricksLanded: Map<Sport, Set<String>>,
    )

    fun bests(sessions: Collection<Session>): Bests {
        val sent = sessions.flatMap { it.ascents }.filter { it.style.sent }
        fun maxGrade(l: List<Ascent>) = l.maxByOrNull { gradeIndex(it.grade) }?.grade
        val sets = sessions.flatMap { it.sets }.groupBy { it.exercise }.mapValues { (_, l) ->
            l.maxWith(compareBy<WorkSet>({ it.reps }, { it.kg }))
        }
        val pools = sessions.filter { it.kind == Kind.POOL && it.laps.isNotEmpty() }
        return Bests(
            routeGrade = maxGrade(sent.filter { !it.boulder }), boulderGrade = maxGrade(sent.filter { it.boulder }),
            climbs = sessions.sumOf { it.ascents.size },
            sets = sets,
            longestSwim = pools.maxOfOrNull { it.poolDistance } ?: 0,
            bestPace100 = pools.filter { it.poolDistance >= 200 }.mapNotNull { it.pacePer100() }.minOrNull(),
            tricksLanded = sessions.filter { it.kind == Kind.TRICKS }.groupBy { it.sport }
                .mapValues { (_, l) -> l.flatMap { s -> s.tricks.filter { it.landed > 0 }.map { it.name } }.toSet() },
        )
    }

    /** Une courbe de progrès : une valeur par séance (dans l'ordre), et comment la lire. */
    data class Series(val title: String, val values: List<Double>, val first: String, val last: String, val lowerIsBetter: Boolean = false) {
        val improved get() = values.size >= 2 && (if (lowerIsBetter) values.last() < values.first() else values.last() > values.first())
    }

    /** Progrès séance après séance : chaque exercice, la cotation max, l'allure en bassin, les figures acquises. */
    fun progress(sessions: Collection<Session>): List<Series> {
        val sorted = sessions.sortedBy { it.startMs }
        val out = mutableListOf<Series>()
        // Escalade : cotation la plus dure réussie à chaque séance
        for (boulder in listOf(false, true)) {
            val v = sorted.mapNotNull { s -> s.ascents.filter { it.style.sent && it.boulder == boulder }.maxOfOrNull { gradeIndex(it.grade) }?.takeIf { it >= 0 } }
            if (v.isNotEmpty()) out += Series(if (boulder) "Bloc · cotation max" else "Voie · cotation max", v.map { it.toDouble() }, GRADES[v.first()], GRADES[v.last()])
        }
        // Séries : meilleure série de chaque séance, exercice par exercice (le plus pratiqué d'abord)
        sorted.flatMap { it.sets }.groupBy { it.exercise }.entries.sortedByDescending { it.value.size }.forEach { (ex, _) ->
            val best = sorted.mapNotNull { s -> s.sets.filter { it.exercise == ex }.maxWithOrNull(compareBy({ it.reps }, { it.kg })) }
            val weighted = best.any { it.kg > 0 }
            // Avec du lest, on suit le volume de la meilleure série (répétitions × charge) ; sinon les répétitions
            val values = best.map { if (weighted) it.reps * maxOf(it.kg, 1.0) else it.reps.toDouble() }
            fun t(w: WorkSet) = (if (w.hold) "${w.reps} s" else "${w.reps}") + (if (w.kg > 0) " × " + trim(w.kg) + " kg" else "")
            out += Series(ex, values, t(best.first()), t(best.last()))
        }
        // Bassin : allure aux 100 m, sur les séances d'au moins 200 m
        val pace = sorted.filter { it.kind == Kind.POOL && it.poolDistance >= 200 }.mapNotNull { it.pacePer100() }
        if (pace.isNotEmpty()) out += Series("Piscine · allure /100 m", pace, mmss(pace.first()), mmss(pace.last()), lowerIsBetter = true)
        // Figures : nombre de figures déjà réussies, cumulé, par sport
        sorted.filter { it.kind == Kind.TRICKS }.groupBy { it.sport }.forEach { (sp, l) ->
            val seen = HashSet<String>(); val v = l.map { s -> seen += s.tricks.filter { it.landed > 0 }.map { it.name }; seen.size.toDouble() }
            out += Series((if (sp == Sport.SKATEBOARD) "Skate" else sp.label) + " · figures", v, v.first().toInt().toString(), v.last().toInt().toString())
        }
        return out
    }

    private fun trim(kg: Double) = if (kg % 1.0 == 0.0) kg.toInt().toString() else String.format(java.util.Locale.FRANCE, "%.1f", kg)
    private fun mmss(sec: Double) = sec.toInt().let { "%d:%02d".format(it / 60, it % 60) }

    /** La série bat-elle le record de cet exercice (séances précédentes) ? */
    fun isRecord(set: WorkSet, previous: WorkSet?): Boolean =
        previous == null || set.reps > previous.reps || (set.reps == previous.reps && set.kg > previous.kg)

    // ------------------------------------------------------------ JSON

    fun toJson(s: Session): String = JSONObject().apply {
        put("sport", s.sport.key); put("debut", s.startMs); put("bassin", s.poolM)
        if (s.note.isNotEmpty()) put("note", s.note)
        s.program?.let { put("programme", it); put("programme-debut", s.programFrom) }
        put("voies", JSONArray().apply { s.ascents.forEach { put(JSONObject().put("c", it.grade).put("s", it.style.name).put("b", it.boulder)) } })
        put("series", JSONArray().apply { s.sets.forEach { put(JSONObject().put("e", it.exercise).put("r", it.reps).put("kg", it.kg).put("t", it.hold)) } })
        put("longueurs", JSONArray().apply { s.laps.forEach { put(it) } })
        put("figures", JSONArray().apply { s.tricks.forEach { put(JSONObject().put("n", it.name).put("ok", it.landed).put("x", it.tries)) } })
    }.toString()

    fun fromJson(text: String?): Session? = runCatching {
        val o = JSONObject(text ?: return null)
        fun arr(k: String) = o.optJSONArray(k) ?: JSONArray()
        val v = arr("voies"); val se = arr("series"); val lo = arr("longueurs"); val fi = arr("figures")
        Session(
            sport = Sport.of(o.getString("sport")), startMs = o.getLong("debut"), poolM = o.optInt("bassin", 25), note = o.optString("note"),
            program = o.optString("programme").takeIf { it.isNotEmpty() }, programFrom = o.optInt("programme-debut", 0),
            ascents = (0 until v.length()).map { v.getJSONObject(it).let { a ->
                Ascent(a.getString("c"), runCatching { Style.valueOf(a.getString("s")) }.getOrDefault(Style.ATTEMPT), a.optBoolean("b")) } },
            sets = (0 until se.length()).map { se.getJSONObject(it).let { a -> WorkSet(a.getString("e"), a.getInt("r"), a.optDouble("kg", 0.0), a.optBoolean("t")) } },
            laps = (0 until lo.length()).map { lo.getLong(it) },
            tricks = (0 until fi.length()).map { fi.getJSONObject(it).let { a -> TrickTry(a.getString("n"), a.getInt("ok"), a.getInt("x")) } },
        )
    }.getOrNull()
}
