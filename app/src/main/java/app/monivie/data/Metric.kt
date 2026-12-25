package app.monivie.data

import app.monivie.Edition

/** Grandes familles de mesures, dans l'ordre d'affichage. */
enum class Category(val label: String) {
    SLEEP("Sommeil"),
    HEART("Cœur et circulation"),
    BODY("Composition corporelle"),
    VITALS("Respiration et température"),
    ACTIVITY("Activité"),
    MOBILITY("Mobilité"),
    NUTRITION("Nutrition et glycémie"),
    WELLBEING("Bien-être et environnement"),
    CYCLE("Cycle menstruel"),
}

/**
 * Comment combiner plusieurs jours :
 * - [AVERAGE] : moyenne des valeurs journalières (poids, tension…) ;
 * - [TOTAL] : valeur cumulée chaque jour (pas, calories…), affichée en moyenne par jour et en total.
 */
enum class Kind { AVERAGE, TOTAL }

/**
 * Toutes les mesures connues de Moni-vie, en unités de stockage :
 * kg, %, bpm, ms, mmHg, °C, minutes, mètres, kcal, litres, mmol/L.
 *
 * [better] : +1 si une hausse est plutôt bonne, -1 si une baisse est plutôt bonne, 0 si neutre.
 * [manual] : saisie manuelle possible.
 */
enum class Metric(
    val key: String,
    val label: String,
    val short: String,
    val unit: String,
    val category: Category,
    val kind: Kind = Kind.AVERAGE,
    val decimals: Int = 0,
    val better: Int = 0,
    val manual: Boolean = false,
    val info: String = "",
) {
    // --- Sommeil (durées en minutes) ---
    SLEEP_SCORE("sleep_score", "Score de sommeil", "Score", "/100", Category.SLEEP, better = 1,
        info = "Calculé par Withings quand l'appareil le fournit, sinon estimé par ${Edition.name} à partir de la durée, des phases et de l'efficacité du sommeil."),
    SLEEP_TOTAL("sleep_total", "Durée de sommeil", "Sommeil", "h", Category.SLEEP, decimals = 1, better = 1,
        info = "Temps réellement endormi, sans les réveils. Recommandation adulte : 7 à 9 h."),
    SLEEP_IN_BED("sleep_in_bed", "Temps au lit", "Au lit", "h", Category.SLEEP, decimals = 1),
    SLEEP_DEEP("sleep_deep", "Sommeil profond", "Profond", "h", Category.SLEEP, decimals = 1, better = 1,
        info = "Phase de récupération physique. Souvent 13 à 23 % de la nuit."),
    SLEEP_REM("sleep_rem", "Sommeil paradoxal", "Paradoxal", "h", Category.SLEEP, decimals = 1, better = 1,
        info = "Phase des rêves, importante pour la mémoire. Souvent 20 à 25 % de la nuit."),
    SLEEP_LIGHT("sleep_light", "Sommeil léger", "Léger", "h", Category.SLEEP, decimals = 1),
    SLEEP_AWAKE("sleep_awake", "Éveils pendant la nuit", "Éveillé", "min", Category.SLEEP, better = -1),
    SLEEP_EFFICIENCY("sleep_efficiency", "Efficacité du sommeil", "Efficacité", "%", Category.SLEEP, better = 1,
        info = "Part du temps au lit passée à dormir. Au-dessus de 85 % est considéré comme bon."),
    SLEEP_LATENCY("sleep_latency", "Délai d'endormissement", "Endormissement", "min", Category.SLEEP, better = -1),
    WAKEUP_COUNT("wakeup_count", "Nombre de réveils", "Réveils", "", Category.SLEEP, better = -1),
    SLEEP_HR("sleep_hr", "Fréquence cardiaque nocturne", "FC nuit", "bpm", Category.SLEEP, better = -1),
    SLEEP_RR("sleep_rr", "Respiration nocturne", "Resp. nuit", "/min", Category.SLEEP,
        info = "Nombre de respirations par minute pendant le sommeil. Souvent 12 à 20."),
    AHI("ahi", "Index d'apnées-hypopnées", "IAH", "/h", Category.SLEEP, decimals = 1, better = -1,
        info = "Interruptions de la respiration par heure de sommeil. Moins de 5 : normal ; 5 à 15 : léger ; 15 à 30 : modéré ; 30 et plus : sévère. Seul un médecin peut poser un diagnostic d'apnée du sommeil."),
    BREATHING_DISTURBANCES("breathing_disturbances", "Perturbations respiratoires", "Perturbations", "", Category.SLEEP, better = -1,
        info = "Intensité des perturbations respiratoires mesurées par Withings pendant la nuit."),
    SNORING("snoring", "Ronflements", "Ronflements", "min", Category.SLEEP, better = -1),
    CORE_TEMP("core_temp", "Température corporelle (nuit)", "Temp. nuit", "°C", Category.SLEEP, decimals = 2),
    SLEEP_BREATHING("sleep_breathing", "Perturbations respiratoires (Apple Watch)", "Perturb. resp.", "/h", Category.SLEEP, decimals = 1, better = -1,
        info = "Nombre moyen de perturbations de la respiration par heure de sommeil, mesuré par l'Apple Watch. Une hausse durable peut évoquer une apnée du sommeil : seul un médecin peut poser ce diagnostic."),

    // --- Cœur et circulation ---
    HR_RESTING("hr_resting", "Fréquence cardiaque au repos", "FC repos", "bpm", Category.HEART, better = -1, manual = true,
        info = "Mesurée au calme. Chez l'adulte, souvent entre 50 et 80 bpm ; une baisse durable traduit en général une meilleure forme."),
    HR_AVG("hr_avg", "Fréquence cardiaque moyenne", "FC moy.", "bpm", Category.HEART),
    HR_MIN("hr_min", "Fréquence cardiaque minimale", "FC min", "bpm", Category.HEART),
    HR_MAX("hr_max", "Fréquence cardiaque maximale", "FC max", "bpm", Category.HEART),
    HR_SPOT("hr_spot", "Pouls (mesure ponctuelle)", "Pouls", "bpm", Category.HEART, manual = true,
        info = "Pouls relevé par un tensiomètre, une balance ou une saisie manuelle."),
    HRV("hrv", "Variabilité cardiaque (VFC)", "VFC", "ms", Category.HEART, better = 1,
        info = "RMSSD : variation entre deux battements. Très personnelle ; c'est son évolution par rapport à votre moyenne qui compte. Une hausse indique en général une bonne récupération."),
    HRV_SDNN("hrv_sdnn", "Variabilité cardiaque (SDNN, Apple)", "VFC SDNN", "ms", Category.HEART, better = 1,
        info = "Mesure de la variabilité utilisée par l'Apple Watch (SDNN). Elle n'est pas directement comparable au RMSSD des autres appareils, d'où une courbe séparée."),
    SYSTOLIC("systolic", "Tension systolique", "Systolique", "mmHg", Category.HEART, better = -1, manual = true,
        info = "Chiffre du haut. Optimale sous 120 ; hypertension à partir de 140 (mesure au cabinet) ou 135 (automesure à domicile)."),
    DIASTOLIC("diastolic", "Tension diastolique", "Diastolique", "mmHg", Category.HEART, better = -1, manual = true,
        info = "Chiffre du bas. Optimale sous 80 ; hypertension à partir de 90 (mesure au cabinet) ou 85 (automesure à domicile)."),
    SPO2("spo2", "Saturation en oxygène (SpO₂)", "SpO₂", "%", Category.HEART, decimals = 0, better = 1, manual = true,
        info = "Normalement 95 à 100 %. Une valeur durablement sous 94 % justifie un avis médical."),
    PWV("pwv", "Vitesse de l'onde de pouls", "VOP", "m/s", Category.HEART, decimals = 1, better = -1,
        info = "Reflet de la rigidité des artères (balances Withings Body Cardio / Body Scan). Plus elle est basse, plus les artères sont souples."),
    VASCULAR_AGE("vascular_age", "Âge vasculaire", "Âge vasc.", "ans", Category.HEART, better = -1),
    VO2MAX("vo2max", "VO₂ max", "VO₂ max", "ml/kg/min", Category.HEART, decimals = 1, better = 1,
        info = "Capacité cardio-respiratoire maximale estimée."),
    HR_WALKING("hr_walking", "Fréquence cardiaque moyenne à la marche", "FC marche", "bpm", Category.HEART, better = -1,
        info = "Pouls moyen pendant la marche. Comme la FC au repos, une baisse durable traduit en général une meilleure forme."),
    HR_RECOVERY("hr_recovery", "Récupération cardiaque (1 min)", "Récupération", "bpm", Category.HEART, better = 1,
        info = "Baisse du pouls dans la minute qui suit l'effort. Plus elle est grande, mieux le cœur récupère ; moins de 12 bpm est considéré comme faible."),
    AFIB_BURDEN("afib_burden", "Charge de fibrillation atriale", "Charge FA", "%", Category.HEART, decimals = 1, better = -1,
        info = "Part du temps passé en fibrillation atriale (historique de FA de l'Apple Watch, pour les personnes diagnostiquées). À suivre avec votre cardiologue."),
    ECG_COUNT("ecg_count", "Électrocardiogrammes", "ECG", "", Category.HEART, Kind.TOTAL,
        info = "Nombre d'ECG enregistrés (Apple Watch, Withings…)."),
    ECG_AFIB("ecg_afib", "ECG avec signes de fibrillation atriale", "ECG FA", "", Category.HEART, Kind.TOTAL, better = -1,
        info = "ECG classés « fibrillation atriale » par l'appareil. Un tel résultat doit être montré à un médecin."),
    ALERT_HIGH_HR("alert_high_hr", "Alertes de pouls élevé", "Alertes FC haute", "", Category.HEART, Kind.TOTAL, better = -1,
        info = "Pouls resté au-dessus du seuil choisi alors que vous sembliez inactif."),
    ALERT_LOW_HR("alert_low_hr", "Alertes de pouls bas", "Alertes FC basse", "", Category.HEART, Kind.TOTAL, better = -1),
    ALERT_IRREGULAR("alert_irregular", "Alertes de rythme irrégulier", "Rythme irrégulier", "", Category.HEART, Kind.TOTAL, better = -1,
        info = "Rythme cardiaque irrégulier évoquant une fibrillation atriale, détecté à plusieurs reprises. À signaler à un médecin."),

    // --- Composition corporelle ---
    WEIGHT("weight", "Poids", "Poids", "kg", Category.BODY, decimals = 1, manual = true),
    BMI("bmi", "Indice de masse corporelle", "IMC", "", Category.BODY, decimals = 1,
        info = "Poids ÷ taille². 18,5 à 25 : corpulence normale ; 25 à 30 : surpoids ; 30 et plus : obésité. Calculé avec la taille du profil."),
    FAT_RATIO("fat_ratio", "Taux de masse grasse", "Masse grasse", "%", Category.BODY, decimals = 1, manual = true),
    FAT_MASS("fat_mass", "Masse grasse", "Graisse", "kg", Category.BODY, decimals = 1),
    LEAN_MASS("lean_mass", "Masse maigre", "Masse maigre", "kg", Category.BODY, decimals = 1),
    MUSCLE_MASS("muscle_mass", "Masse musculaire", "Muscles", "kg", Category.BODY, decimals = 1, better = 1),
    BONE_MASS("bone_mass", "Masse osseuse", "Os", "kg", Category.BODY, decimals = 1),
    WATER_MASS("water_mass", "Eau corporelle", "Eau", "kg", Category.BODY, decimals = 1),
    VISCERAL_FAT("visceral_fat", "Graisse viscérale", "Viscérale", "", Category.BODY, decimals = 1, better = -1,
        info = "Indice de la graisse autour des organes. Un indice élevé est associé à un risque cardio-métabolique plus grand."),
    BMR("bmr", "Métabolisme de base", "Métabolisme", "kcal", Category.BODY),
    METABOLIC_AGE("metabolic_age", "Âge métabolique", "Âge métab.", "ans", Category.BODY, better = -1),
    WAIST("waist", "Tour de taille", "Taille (tour)", "cm", Category.BODY, decimals = 1, better = -1, manual = true,
        info = "Un tour de taille élevé (plus de 94 cm chez l'homme, 80 cm chez la femme) est associé à un risque cardio-métabolique plus grand."),
    EXTRACELLULAR_WATER("ecw", "Eau extracellulaire", "Eau extra.", "kg", Category.BODY, decimals = 1),
    INTRACELLULAR_WATER("icw", "Eau intracellulaire", "Eau intra.", "kg", Category.BODY, decimals = 1),

    // --- Respiration et température ---
    RESP_RATE("resp_rate", "Fréquence respiratoire", "Respiration", "/min", Category.VITALS, decimals = 1),
    BODY_TEMP("body_temp", "Température corporelle", "Température", "°C", Category.VITALS, decimals = 1, manual = true,
        info = "Normale autour de 36,1 à 37,2 °C ; fièvre à partir de 38 °C. Une valeur sous 35 °C vient souvent d'une mesure prise sur la peau (montre, bracelet) : elle ne dit rien d'une fièvre."),
    SKIN_TEMP("skin_temp", "Température cutanée", "Temp. peau", "°C", Category.VITALS, decimals = 1),
    SKIN_TEMP_DELTA("skin_temp_delta", "Écart de température cutanée", "Écart temp.", "°C", Category.VITALS, decimals = 2,
        info = "Écart à votre température de référence pendant le sommeil. Une hausse nette peut précéder une infection."),

    // --- Activité ---
    STEPS("steps", "Pas", "Pas", "", Category.ACTIVITY, Kind.TOTAL, better = 1),
    DISTANCE("distance", "Distance", "Distance", "km", Category.ACTIVITY, Kind.TOTAL, decimals = 1, better = 1),
    FLOORS("floors", "Étages montés", "Étages", "", Category.ACTIVITY, Kind.TOTAL, better = 1),
    ACTIVE_KCAL("active_kcal", "Calories actives", "Cal. actives", "kcal", Category.ACTIVITY, Kind.TOTAL, better = 1),
    TOTAL_KCAL("total_kcal", "Calories totales", "Cal. totales", "kcal", Category.ACTIVITY, Kind.TOTAL),
    ACTIVE_MIN("active_min", "Temps actif", "Temps actif", "min", Category.ACTIVITY, Kind.TOTAL, better = 1,
        info = "Activité modérée à intense. L'OMS recommande au moins 150 min par semaine."),
    EXERCISE_MIN("exercise_min", "Séances de sport", "Sport", "min", Category.ACTIVITY, Kind.TOTAL, better = 1),
    ELEVATION("elevation", "Dénivelé positif", "Dénivelé", "m", Category.ACTIVITY, Kind.TOTAL, better = 1),
    STAND_MIN("stand_min", "Temps debout", "Debout", "min", Category.ACTIVITY, Kind.TOTAL, better = 1),
    STAND_HOURS("stand_hours", "Heures avec un moment debout", "Heures debout", "", Category.ACTIVITY, Kind.TOTAL, better = 1,
        info = "Heures de la journée où vous vous êtes levé et avez bougé au moins une minute (objectif Apple : 12)."),

    // --- Mobilité (marche, mesurée par l'iPhone ou la montre) ---
    WALK_SPEED("walk_speed", "Vitesse de marche", "Vitesse marche", "km/h", Category.MOBILITY, decimals = 1, better = 1,
        info = "Vitesse habituelle de marche sur terrain plat. C'est un bon indicateur de la forme générale."),
    STEP_LENGTH("step_length", "Longueur du pas", "Pas (longueur)", "cm", Category.MOBILITY, better = 1),
    WALK_ASYMMETRY("walk_asymmetry", "Asymétrie de la marche", "Asymétrie", "%", Category.MOBILITY, decimals = 1, better = -1,
        info = "Écart entre les pas gauche et droit. Une hausse peut traduire une douleur ou une blessure."),
    DOUBLE_SUPPORT("double_support", "Temps en double appui", "Double appui", "%", Category.MOBILITY, decimals = 1, better = -1,
        info = "Part du temps de marche passée avec les deux pieds au sol. Une valeur élevée traduit une marche plus prudente."),
    WALK_STEADINESS("walk_steadiness", "Stabilité de la marche", "Stabilité", "%", Category.MOBILITY, better = 1,
        info = "Estimation d'Apple du risque de chute dans les 12 mois : au-dessus de 50 %, la stabilité est jugée correcte."),
    STAIR_UP("stair_up", "Vitesse à la montée des escaliers", "Escaliers ↑", "m/s", Category.MOBILITY, decimals = 2, better = 1),
    STAIR_DOWN("stair_down", "Vitesse à la descente des escaliers", "Escaliers ↓", "m/s", Category.MOBILITY, decimals = 2, better = 1),
    SIX_MIN_WALK("six_min_walk", "Distance de marche en 6 minutes", "Marche 6 min", "m", Category.MOBILITY, better = 1,
        info = "Distance estimée en 6 minutes de marche, test utilisé par les médecins pour la capacité à l'effort."),

    // --- Nutrition et glycémie ---
    GLUCOSE("glucose", "Glycémie", "Glycémie", "mmol/L", Category.NUTRITION, decimals = 1, manual = true,
        info = "À jeun : normale entre 3,9 et 5,5 mmol/L (0,70 à 1,00 g/L)."),
    HYDRATION("hydration", "Eau bue", "Eau bue", "L", Category.NUTRITION, Kind.TOTAL, decimals = 1, better = 1),
    ENERGY_IN("energy_in", "Énergie consommée", "Apports", "kcal", Category.NUTRITION, Kind.TOTAL,
        info = "Calories des repas enregistrés (MyFitnessPal ou autre appli de nutrition reliée à Health Connect)."),
    PROTEIN("protein", "Protéines", "Protéines", "g", Category.NUTRITION, Kind.TOTAL),
    CARBS("carbs", "Glucides", "Glucides", "g", Category.NUTRITION, Kind.TOTAL),
    SUGAR("sugar", "Sucres", "Sucres", "g", Category.NUTRITION, Kind.TOTAL),
    FAT("fat", "Lipides", "Lipides", "g", Category.NUTRITION, Kind.TOTAL),
    FIBER("fiber", "Fibres", "Fibres", "g", Category.NUTRITION, Kind.TOTAL, better = 1,
        info = "Recommandation : au moins 25 à 30 g par jour."),
    SATURATED_FAT("saturated_fat", "Acides gras saturés", "Graisses sat.", "g", Category.NUTRITION, Kind.TOTAL, better = -1),
    SODIUM("sodium", "Sodium", "Sodium", "mg", Category.NUTRITION, Kind.TOTAL, better = -1,
        info = "Recommandation : moins de 2 000 mg de sodium par jour (5 g de sel)."),
    CAFFEINE("caffeine", "Caféine", "Caféine", "mg", Category.NUTRITION, Kind.TOTAL,
        info = "Jusqu'à 400 mg par jour chez l'adulte (environ 4 tasses de café)."),
    ALCOHOL("alcohol", "Boissons alcoolisées", "Alcool", "verres", Category.NUTRITION, Kind.TOTAL, better = -1,
        info = "Repères en France : pas plus de 2 verres par jour, et pas tous les jours."),

    // --- Bien-être et environnement ---
    MINDFUL_MIN("mindful_min", "Pleine conscience", "Méditation", "min", Category.WELLBEING, Kind.TOTAL, better = 1),
    MOOD("mood", "Humeur", "Humeur", "", Category.WELLBEING, better = 1,
        info = "Humeur notée dans Santé, de −100 (très désagréable) à +100 (très agréable)."),
    DAYLIGHT("daylight", "Temps à la lumière du jour", "Lumière du jour", "min", Category.WELLBEING, Kind.TOTAL, better = 1,
        info = "Mesuré par l'Apple Watch. Passer du temps dehors à la lumière du jour aide le sommeil et l'humeur."),
    ENV_NOISE("env_noise", "Bruit ambiant", "Bruit", "dB", Category.WELLBEING, better = -1,
        info = "Niveau sonore moyen autour de vous. Une exposition prolongée au-dessus de 80 dB peut abîmer l'audition."),
    HEADPHONE_NOISE("headphone_noise", "Volume au casque", "Casque", "dB", Category.WELLBEING, better = -1,
        info = "Niveau sonore moyen dans les écouteurs. Au-dessus de 80 dB plusieurs heures par semaine, l'audition peut en souffrir."),

    // --- Cycle menstruel ---
    MENSTRUATION("menstruation", "Règles", "Règles", "", Category.CYCLE,
        info = "Flux noté : 1 léger, 2 moyen, 3 abondant. Un jour sans valeur est un jour sans règles notées."),
    SPOTTING("spotting", "Saignements hors règles", "Saignements", "", Category.CYCLE, Kind.TOTAL),
    OVULATION_POSITIVE("ovulation_positive", "Test d'ovulation positif", "Ovulation", "", Category.CYCLE, Kind.TOTAL),
    BASAL_TEMP("basal_temp", "Température basale", "Temp. basale", "°C", Category.CYCLE, decimals = 2,
        info = "Température au réveil. Elle monte d'environ 0,2 à 0,5 °C après l'ovulation."),
    ;

    /** Valeur stockée → valeur affichée (minutes → heures, mètres → km). */
    fun display(stored: Double): Double = when (unit) {
        "h" -> stored / 60.0
        "km" -> stored / 1000.0
        else -> stored
    }

    /** Valeur saisie (unité affichée) → valeur stockée. */
    fun store(displayed: Double): Double = when (unit) {
        "h" -> displayed * 60.0
        "km" -> displayed * 1000.0
        else -> displayed
    }

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun of(key: String): Metric? = byKey[key]
    }
}

/** Une mesure ponctuelle (heure précise), par ex. une pesée ou une prise de tension. */
data class Sample(val metric: Metric, val time: Long, val value: Double, val source: String)

/** Origines des données, de la plus prioritaire à la moins prioritaire par défaut. */
object Sources {
    const val MANUAL = "manuel"
    /** Séances enregistrées avec le GPS du téléphone. */
    const val GPS = "gps"
    /** Séances importées d'un fichier (GPX, FIT, TCX…). */
    const val IMPORT = "fichier"
    const val WITHINGS = "withings"
    const val HEALTH_CONNECT = "hc"
    const val COMPUTED = "calcul"
    const val APPLE = "apple"
    /** Données Health Connect d'un ancien téléphone, reprises d'une sauvegarde (jamais effacées par la synchro). */
    const val ARCHIVE = "sauvegarde"

    val defaultOrder = listOf(MANUAL, GPS, IMPORT, WITHINGS, HEALTH_CONNECT, APPLE, ARCHIVE, COMPUTED)

    /** Source d'une ligne restaurée : « hc:… » → « sauvegarde:hc:… », le reste inchangé. */
    fun restored(source: String): String =
        if (source == HEALTH_CONNECT || source.startsWith("$HEALTH_CONNECT:")) "$ARCHIVE:$source" else source

    /** Ordre enregistré complété des sources apparues depuis : chacune juste après celle qui la précède par défaut. */
    fun completeOrder(saved: List<String>): List<String> {
        val out = saved.filter { it in defaultOrder }.distinct().toMutableList()
        for ((i, s) in defaultOrder.withIndex()) if (s !in out) {
            val prev = defaultOrder.take(i).lastOrNull { it in out }
            if (prev == null) out.add(0, s) else out.add(out.indexOf(prev) + 1, s)
        }
        return out
    }

    fun label(source: String): String = when {
        source == MANUAL -> "Saisie manuelle"
        source == GPS -> "Enregistrée avec ${Edition.name} (GPS)"
        source == IMPORT -> "Fichier importé"
        source == WITHINGS -> "Withings"
        source == COMPUTED -> "Calcul ${Edition.name}"
        source == APPLE -> "Apple Santé (iPhone, Apple Watch)"
        source == ARCHIVE || source.startsWith("$ARCHIVE:") -> "Sauvegarde restaurée"
        source.startsWith(HEALTH_CONNECT) -> "Health Connect"
        else -> source
    }
}
