package app.monivie

/** Quelle appli est compilée : Moni-vie (santé) ou Moni-sport (sorties GPS, cartes, partage). Même code, données séparées. */
object Edition {
    val sport: Boolean = BuildConfig.FLAVOR == "sport"
    val name: String = if (sport) "Moni-sport" else "Moni-vie"
    /** Identifiant de l'autre appli (même type de build : « .debug » compris). */
    val partnerId: String = if (sport) BuildConfig.APPLICATION_ID.replace("app.monisport", "app.monivie")
        else BuildConfig.APPLICATION_ID.replace("app.monivie", "app.monisport")
}
