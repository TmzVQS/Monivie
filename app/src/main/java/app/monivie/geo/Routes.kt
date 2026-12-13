package app.monivie.geo

import app.monivie.data.Sport

/** Type d'un parcours (pour l'icône, la couleur et le sport proposé quand on le suit). */
enum class RouteKind(val key: String, val label: String, val sport: Sport) {
    HIKING("hiking", "Randonnée", Sport.HIKING),
    MTB("mtb", "VTT", Sport.MTB),
    BIKE("bike", "Vélo", Sport.CYCLING),
    RUNNING("running", "Course à pied", Sport.RUNNING),
    WALKING("walking", "Balade", Sport.WALKING),
    OTHER("other", "Parcours", Sport.HIKING);

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: OTHER
        fun forSport(s: Sport) = when (s) {
            Sport.HIKING -> HIKING; Sport.MTB -> MTB; Sport.CYCLING -> BIKE
            Sport.RUNNING, Sport.TRAIL -> RUNNING; Sport.WALKING -> WALKING; else -> OTHER
        }
    }
}

/**
 * Un parcours gardé dans Moni-vie. [origin] : « osm:relation/123 », « fichier », « séance:… ».
 * [url] : page d'origine (OpenStreetMap, site de randonnée…).
 */
data class SavedRoute(
    val id: String,
    val name: String,
    val kind: RouteKind,
    val origin: String,
    val created: Long,
    val distanceM: Double,
    val ascentM: Double?,
    val descentM: Double?,
    val url: String? = null,
    val note: String? = null,
)
