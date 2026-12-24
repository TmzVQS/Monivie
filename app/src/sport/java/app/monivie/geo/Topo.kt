package app.monivie.geo

/**
 * Mini-topo d'un site d'escalade à partir des voies d'OpenStreetMap (données libres, déjà chargées avec la carte) :
 * nom, cotation, longueur, nombre de dégaines.
 */
object Topo {
    data class Route(val name: String, val grade: String?, val lengthM: String?, val bolts: String?, val lat: Double, val lon: Double)

    private val ROUTE_TYPES = setOf("route", "route_bottom")
    private val SITE_TYPES = setOf("crag", "area", "boulder")

    fun isSite(p: Place) = p.kind == PlaceKind.CLIMB && p.tags["climbing"] in SITE_TYPES
    fun isRoute(p: Place) = p.kind == PlaceKind.CLIMB && p.tags["climbing"] in ROUTE_TYPES

    /** Cotation française si connue, sinon UIAA, sinon la première disponible. */
    fun grade(tags: Map<String, String>): String? =
        tags["climbing:grade:french"] ?: tags["climbing:grade:uiaa"]?.let { "$it (UIAA)" }
            ?: tags["climbing:grade:font"]?.let { "$it (Font)" }
            ?: tags.entries.firstOrNull { it.key.startsWith("climbing:grade:") && !it.key.endsWith(":min") && !it.key.endsWith(":max") && !it.key.endsWith(":mean") }?.value

    /** Les voies à moins de [radiusM] du site, triées par difficulté puis par nom, sans doublons. */
    fun routesNear(site: Place, places: Collection<Place>, radiusM: Double = 400.0): List<Route> =
        places.asSequence()
            .filter { isRoute(it) && it.id != site.id && Geo.distance(site.lat, site.lon, it.lat, it.lon) <= radiusM }
            .map { Route(it.name ?: "Voie sans nom", grade(it.tags), it.tags["climbing:length"], it.tags["climbing:bolts"], it.lat, it.lon) }
            .distinctBy { it.name to it.grade }
            .sortedWith(compareBy<Route>({ r -> r.grade?.let { Logbook.gradeIndex(it.substringBefore(' ')) }?.takeIf { it >= 0 } ?: Int.MAX_VALUE }, { it.name }))
            .toList()
}
