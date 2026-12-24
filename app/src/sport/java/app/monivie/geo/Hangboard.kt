package app.monivie.geo

/**
 * Minuteur de poutre (entraînement des doigts en escalade, comme Crimpd ou Beastmaker) :
 * suspensions de [hang] s, [rest] s de pause, [reps] fois par série, [sets] séries séparées de [setRest] s.
 */
object Hangboard {
    data class Protocol(val name: String, val level: String, val hang: Int, val rest: Int, val reps: Int, val sets: Int, val setRest: Int) {
        /** Durée totale en secondes. */
        val total get() = sets * (reps * hang + (reps - 1) * rest) + (sets - 1) * setRest
        fun describe() = "$hang s suspendu, $rest s de pause, × $reps" + (if (sets > 1) " · $sets séries, ${setRest / 60} min entre deux" else "")
    }

    val PROTOCOLS = listOf(
        Protocol("Découverte", "Débutant", 5, 5, 6, 3, 120),
        Protocol("Répétitions 7/3", "Intermédiaire", 7, 3, 6, 5, 180),
        Protocol("Suspensions max", "Avancé", 10, 180, 5, 1, 0),
        Protocol("Endurance 10/5", "Intermédiaire", 10, 5, 8, 3, 180),
    )

    enum class Kind { HANG, REST, SET_REST, DONE }

    /** Où l'on en est : phase, série et répétition (de 1), secondes restantes dans la phase. */
    data class Phase(val kind: Kind, val set: Int, val rep: Int, val left: Int)

    fun phase(p: Protocol, elapsedS: Int): Phase {
        var t = elapsedS.coerceAtLeast(0)
        for (s in 1..p.sets) {
            for (r in 1..p.reps) {
                if (t < p.hang) return Phase(Kind.HANG, s, r, p.hang - t)
                t -= p.hang
                if (r < p.reps) {
                    if (t < p.rest) return Phase(Kind.REST, s, r, p.rest - t)
                    t -= p.rest
                }
            }
            if (s < p.sets) {
                if (t < p.setRest) return Phase(Kind.SET_REST, s, p.reps, p.setRest - t)
                t -= p.setRest
            }
        }
        return Phase(Kind.DONE, p.sets, p.reps, 0)
    }

    /** Ce que dit la voix au début d'une phase. */
    fun announce(p: Protocol, ph: Phase): String = when (ph.kind) {
        Kind.HANG -> if (ph.rep == 1) "Série ${ph.set} sur ${p.sets}. Suspendu !" else "Suspendu !"
        Kind.REST -> "Pause"
        Kind.SET_REST -> "Série terminée. Repos " + (if (p.setRest >= 60) "${p.setRest / 60} minutes" else "${p.setRest} secondes") + "."
        Kind.DONE -> "Poutre terminée, bravo !"
    }
}
