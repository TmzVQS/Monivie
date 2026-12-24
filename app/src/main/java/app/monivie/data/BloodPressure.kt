package app.monivie.data

/** Tension : appariement des mesures et seuils, communs au rapport du médecin et au résumé de la semaine. */
object BloodPressure {
    /** Seuil d'hypertension en automesure à domicile (moyenne). */
    const val HOME_SYS = 135.0
    const val HOME_DIA = 85.0
    /** Début du grade 3, le plus élevé de la classification ESH. */
    const val GRADE3_SYS = 180.0
    const val GRADE3_DIA = 110.0

    data class Reading(val systolic: Sample, val diastolic: Sample) {
        val sys get() = systolic.value
        val dia get() = diastolic.value
    }

    /** Chiffre du haut et chiffre du bas d'une même prise (même instant, même source). */
    fun readings(systolic: List<Sample>, diastolic: List<Sample>): List<Reading> {
        val dia = diastolic.associateBy { it.time to it.source }
        return systolic.mapNotNull { s -> dia[s.time to s.source]?.let { Reading(s, it) } }
    }

    fun aboveHome(sys: Double, dia: Double) = sys >= HOME_SYS || dia >= HOME_DIA
    fun grade3(sys: Double, dia: Double) = sys >= GRADE3_SYS || dia >= GRADE3_DIA

    /** Classification d'une tension (seuils ESH 2023, mesure au cabinet). */
    fun classify(sys: Double, dia: Double): String = when {
        grade3(sys, dia) -> "HTA grade 3"
        sys >= 160 || dia >= 100 -> "HTA grade 2"
        sys >= 140 || dia >= 90 -> "HTA grade 1"
        sys >= 130 || dia >= 85 -> "Normale haute"
        sys >= 120 || dia >= 80 -> "Normale"
        else -> "Optimale"
    }
}
