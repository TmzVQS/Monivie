package app.monivie.data

import app.monivie.BuildConfig

/**
 * Passage des sorties GPS de Moni-vie à Moni-sport, sur le téléphone, d'appli à appli.
 * Seule une appli signée avec la même clé que Moni-vie peut le lire (autorisation « signature »).
 */
object Transfer {
    /** Autorisation partagée par les deux applis (« .debug » pour les versions de test). */
    val PERMISSION = "app.monivie.permission.TRANSFERT" + if (BuildConfig.DEBUG) ".debug" else ""
    fun authority(monivieId: String) = "$monivieId.transfert"
    const val FILE = "sorties.zip"
    /** call() : nombre de sorties avec trace et de parcours à reprendre. */
    const val COUNT = "compte"
}
