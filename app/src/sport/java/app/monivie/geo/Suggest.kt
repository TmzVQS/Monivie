package app.monivie.geo

import app.monivie.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Sports pour lesquels on sait proposer une boucle, avec le profil de calcul BRouter. */
enum class LoopSport(val label: String, val kind: RouteKind, val profile: String, val defaultKm: Int, val range: IntRange) {
    HIKING("Randonnée", RouteKind.HIKING, "hiking-mountain", 10, 3..40),
    RUNNING("Course", RouteKind.RUNNING, "hiking-beta", 8, 2..30),
    WALKING("Balade", RouteKind.WALKING, "hiking-beta", 5, 1..20),
    BIKE("Vélo", RouteKind.BIKE, "trekking", 40, 10..150),
    MTB("VTT", RouteKind.MTB, "mtb", 25, 5..80),
    ROLLER("Roller", RouteKind.OTHER, "skating", 15, 5..50),
}

/** Relief souhaité : on calcule plus de boucles et on garde celles qui s'en approchent le plus. */
enum class Terrain(val label: String) { FLAT("Plutôt plat"), ANY("Peu importe"), HILLY("Du dénivelé") }

/** Une boucle proposée. [seconds] : durée estimée pour ce sport. */
data class Suggestion(val points: List<GeoPoint>, val distanceM: Double, val ascentM: Double, val seconds: Double, val heading: Int)

/**
 * Propose des boucles depuis un point de départ : des points de passage sur un cercle, reliés
 * par BRouter (calcul d'itinéraire libre sur OpenStreetMap, qui préfère chemins et petites routes
 * selon le sport), puis la taille du cercle est corrigée pour approcher la distance voulue.
 */
object Suggest {
    /** Contexte de l'appli (pour BRouter hors ligne), donné au démarrage. */
    @Volatile var context: android.content.Context? = null

    /**
     * GeoJSON BRouter : d'abord l'appli BRouter du téléphone (hors ligne) si elle est installée,
     * sinon le serveur brouter.de (il faut du réseau).
     */
    private suspend fun brouter(lonlats: String, profile: String, why: String): String {
        context?.let { c -> BRouterLocal.route(c, lonlats, profile)?.let { return it } }
        val url = "https://brouter.de/brouter?lonlats=$lonlats&profile=$profile&alternativeidx=0&format=geojson"
        val req = Request.Builder().url(url).header("User-Agent", Http.userAgent + " (Android ; $why)").build()
        return withContext(Dispatchers.IO) {
            try {
                Http.client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("calcul impossible (${r.code})")
                    r.body.string()
                }
            } catch (e: IOException) {
                if (context?.let { BRouterLocal.installed(it) } == true) throw IOException("BRouter n'a pas les données de cette région, et pas de réseau", e)
                throw IOException("pas de réseau (installez l'appli BRouter pour calculer sans réseau)", e)
            }
        }
    }
    private const val R = 6_371_008.8
    /** Les chemins font des détours : un cercle de périmètre P donne environ 1,3 × P de trajet. */
    private const val DETOUR = 1.3

    /** Point à [meters] de (lat, lon) dans la direction [bearing] (degrés). */
    fun offset(lat: Double, lon: Double, meters: Double, bearing: Double): Pair<Double, Double> {
        val d = meters / R; val b = Math.toRadians(bearing)
        val p1 = Math.toRadians(lat); val l1 = Math.toRadians(lon)
        val p2 = asin(sin(p1) * cos(d) + cos(p1) * sin(d) * cos(b))
        val l2 = l1 + atan2(sin(b) * sin(d) * cos(p1), cos(d) - sin(p1) * sin(p2))
        return Math.toDegrees(p2) to Math.toDegrees(l2)
    }

    /** Points de passage d'une boucle d'environ [km] partant vers [heading]. */
    fun waypoints(lat: Double, lon: Double, km: Double, heading: Double, scale: Double = 1.0): List<Pair<Double, Double>> {
        val radius = km * 1000 / (2 * PI * DETOUR) * scale
        val (cLat, cLon) = offset(lat, lon, radius, heading)
        // Le départ est sur le cercle (à l'angle heading + 180 vu du centre) ; 3 points en tournant
        return listOf(lat to lon) + (1..3).map { i -> offset(cLat, cLon, radius, heading + 180 + i * 90.0) } + (lat to lon)
    }

    suspend fun loops(sport: LoopSport, lat: Double, lon: Double, km: Double, terrain: Terrain = Terrain.ANY, keep: Int = 3): List<Suggestion> = coroutineScope {
        val count = if (terrain == Terrain.ANY) keep else 6
        val first = (Math.random() * 360).toInt()
        val found = (0 until count).map { i ->
            async(Dispatchers.IO) { runCatching { loop(sport, lat, lon, km, ((first + i * 360 / count) % 360).toDouble()) }.getOrNull() }
        }.map { it.await() }.filterNotNull()
        if (found.isEmpty()) throw IOException("Aucune boucle trouvée ici (serveur de calcul indisponible, ou pas assez de chemins). Réessayez, ou changez de distance.")
        rank(found, km, terrain).take(keep)
    }

    /** Classement des boucles : distance la plus proche, ou relief le plus doux / le plus marqué (m de D+ par km). */
    fun rank(list: List<Suggestion>, km: Double, terrain: Terrain): List<Suggestion> = when (terrain) {
        Terrain.ANY -> list.sortedBy { abs(it.distanceM - km * 1000) }
        Terrain.FLAT -> list.sortedBy { it.ascentM / (it.distanceM / 1000) + abs(it.distanceM / 1000 - km) * 2 }
        Terrain.HILLY -> list.sortedByDescending { it.ascentM / (it.distanceM / 1000) - abs(it.distanceM / 1000 - km) * 2 }
    }

    private suspend fun loop(sport: LoopSport, lat: Double, lon: Double, km: Double, heading: Double): Suggestion {
        var scale = 1.0
        var best: Suggestion? = null
        repeat(2) {
            val s = route(sport, waypoints(lat, lon, km, heading, scale), heading)
            if (best == null || abs(s.distanceM - km * 1000) < abs(best!!.distanceM - km * 1000)) best = s
            val ratio = km * 1000 / s.distanceM
            if (abs(1 - ratio) < 0.15) return best!!
            scale *= ratio.coerceIn(0.5, 1.8)
        }
        return best!!
    }

    private suspend fun route(sport: LoopSport, pts: List<Pair<Double, Double>>, heading: Double): Suggestion = withContext(Dispatchers.IO) {
        val lonlats = pts.joinToString("|") { (la, lo) -> String.format(Locale.ROOT, "%.6f,%.6f", lo, la) }
        parse(brouter(lonlats, sport.profile, "propositions de boucles"), sport, heading.toInt())
    }

    /** Le chemin de [from] à [to] pour ce sport (BRouter, sur OpenStreetMap ; il faut du réseau). */
    suspend fun path(sport: LoopSport, from: GeoPoint, to: GeoPoint): List<GeoPoint> = withContext(Dispatchers.IO) {
        val lonlats = String.format(Locale.ROOT, "%.6f,%.6f|%.6f,%.6f", from.lon, from.lat, to.lon, to.lat)
        parse(brouter(lonlats, sport.profile, "trace de parcours"), sport).points
    }

    fun parse(json: String, sport: LoopSport, heading: Int = 0): Suggestion {
        val f = JSONObject(json).getJSONArray("features").getJSONObject(0)
        val c = f.getJSONObject("geometry").getJSONArray("coordinates")
        val pts = (0 until c.length()).map { i ->
            val p = c.getJSONArray(i)
            GeoPoint(p.getDouble(1), p.getDouble(0), if (p.length() > 2) p.getDouble(2) else null)
        }
        val props = f.getJSONObject("properties")
        val dist = props.optString("track-length").toDoubleOrNull() ?: Geo.length(pts)
        val up = props.optString("filtered ascend").toDoubleOrNull() ?: Geo.climb(pts).first
        val down = Geo.climb(pts).second
        val secs = when (sport) {
            LoopSport.HIKING, LoopSport.WALKING -> app.monivie.ui.hikingHours(dist, up, down) * 3600 * (if (sport == LoopSport.WALKING) 1.1 else 1.0)
            LoopSport.RUNNING -> dist / (10 / 3.6) + up * 1.5          // 10 km/h, +1,5 s par mètre de montée
            else -> props.optString("total-time").toDoubleOrNull() ?: (dist / (18 / 3.6))
        }
        return Suggestion(pts, dist, up, secs, heading)
    }

    /** Itinéraires balisés d'OpenStreetMap proches, de longueur voisine (± 35 %), les plus proches d'abord. */
    suspend fun markedTrails(sport: LoopSport, lat: Double, lon: Double, km: Double): List<Trail> {
        val kind = when (sport) {
            LoopSport.HIKING, LoopSport.WALKING -> TrailKind.HIKING; LoopSport.RUNNING -> TrailKind.RUNNING
            LoopSport.BIKE, LoopSport.ROLLER -> TrailKind.BIKE; LoopSport.MTB -> TrailKind.MTB
        }
        val (s, w) = offset(lat, lon, 12_000.0, 225.0); val (n, e) = offset(lat, lon, 12_000.0, 45.0)
        return Overpass.trails(setOf(kind), Bounds(s, w, n, e))
            .filter { t -> t.distanceKm?.let { it in km * 0.65..km * 1.35 } ?: false }
            .sortedBy { Geo.distance(lat, lon, it.lat, it.lon) }
            .take(8)
    }
}
