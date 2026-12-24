package app.monivie.geo

import app.monivie.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

/** Lieux de sport, cherchés dans OpenStreetMap. [color] : couleur du repère sur la carte. */
enum class PlaceKind(val key: String, val label: String, val color: Long, val query: List<String>) {
    GYM("gym", "Salles de sport", 0xFF3E63DD, listOf("""nwr["leisure"="fitness_centre"]""")),
    WORKOUT("workout", "Street workout", 0xFFF76B15, listOf("""nwr["leisure"="fitness_station"]""")),
    SKATE("skate", "Skateparks", 0xFF3A3F42, listOf("""nwr["leisure"="pitch"]["sport"~"skateboard|bmx|roller_skating|scooter"]""",
        """nwr["leisure"="sports_centre"]["sport"~"skateboard|bmx|roller_skating"]""", """nwr["leisure"="track"]["sport"~"bmx|roller_skating"]""")),
    POOL("pool", "Piscines", 0xFF0090FF, listOf("""nwr["leisure"="sports_centre"]["sport"~"swimming"]""",
        """nwr["leisure"="swimming_pool"]["sport"~"swimming"]["access"!~"private|no"]""", """nwr["leisure"="water_park"]""", """nwr["leisure"="swimming_area"]""")),
    CLIMB("climb", "Escalade", 0xFFAD7F58, listOf("""nwr["leisure"="sports_centre"]["sport"~"climbing"]""", """nwr["leisure"="pitch"]["sport"~"climbing"]""",
        // Falaises et blocs en plein air (OpenStreetMap : climbing=crag/area/boulder)
        """nwr["climbing"~"crag|area|boulder|route"]""")),
    FIELD("field", "Terrains", 0xFF30A46C, listOf("""nwr["leisure"="pitch"]["sport"~"soccer|basketball|tennis|multi|volleyball|beachvolleyball|table_tennis|padel|handball|rugby_union|athletics"]["access"!~"private|no|customers"]""")),
    TRACK("track", "Athlétisme", 0xFFD6409F, listOf("""nwr["leisure"="track"]["sport"~"running|athletics"]""", """nwr["leisure"="sports_centre"]["sport"="athletics"]""")),
    PARK("park", "Parcs", 0xFF46A758, listOf("""nwr["leisure"="park"]["name"]""")),
    WATER("water", "Points d'eau", 0xFF05A2C2, listOf("""node["amenity"="drinking_water"]["access"!~"private|no"]"""));

    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } }
}

/** Itinéraires balisés d'OpenStreetMap (GR, PR, circuits VTT, véloroutes…). */
enum class TrailKind(val key: String, val label: String, val routeTags: String, val kind: RouteKind, val color: Long) {
    HIKING("hiking", "Randonnée", "hiking|foot", RouteKind.HIKING, 0xFFE5484D),
    MTB("mtb", "VTT", "mtb", RouteKind.MTB, 0xFF8E4EC6),
    BIKE("bike", "Vélo", "bicycle", RouteKind.BIKE, 0xFF0090FF),
    RUNNING("running", "Course et parcours santé", "running|fitness_trail", RouteKind.RUNNING, 0xFFF76B15);
}

data class Place(
    val id: String,
    val kind: PlaceKind,
    val lat: Double,
    val lon: Double,
    val name: String?,
    val tags: Map<String, String>,
) {
    val title get() = name ?: kind.label.removeSuffix("s").let { if (kind == PlaceKind.WATER) "Point d'eau" else it }
    val osmUrl get() = "https://www.openstreetmap.org/" + id.replace(":", "/")

    /** Ce qu'on sait du lieu, en clair. */
    fun facts(): List<Pair<String, String>> = buildList {
        val addr = listOfNotNull(tags["addr:housenumber"]?.let { n -> tags["addr:street"]?.let { "$n $it" } } ?: tags["addr:street"],
            listOfNotNull(tags["addr:postcode"], tags["addr:city"]).joinToString(" ").takeIf { it.isNotBlank() }).joinToString(", ")
        if (addr.isNotBlank()) add("Adresse" to addr)
        tags["sport"]?.let { add("Sports" to it.split(";").joinToString(", ") { s -> SPORT_NAMES[s.trim()] ?: s.trim() }) }
        tags["opening_hours"]?.let { add("Horaires" to OpeningHours.french(it)) }
        tags["surface"]?.let { add("Revêtement" to (SURFACES[it] ?: it)) }
        tags["lit"]?.let { add("Éclairé" to if (it == "yes") "oui" else "non") }
        tags["fee"]?.let { add("Payant" to when (it) { "yes" -> "oui"; "no" -> "non (gratuit)"; else -> it }) }
        tags["access"]?.let { if (it != "yes") add("Accès" to (ACCESS[it] ?: it)) }
        tags["covered"]?.let { if (it == "yes") add("Couvert" to "oui") }
        (tags["indoor"] ?: tags["building"])?.let { if (it == "yes" && kind != PlaceKind.GYM) add("Intérieur" to "oui") }
        tags["operator"]?.let { add("Gestionnaire" to it) }
        tags["brand"]?.let { if (it != name) add("Enseigne" to it) }
        tags["fitness_station"]?.let { add("Agrès" to it.split(";").joinToString(", ") { s -> STATIONS[s.trim()] ?: s.trim() }) }
        tags["wheelchair"]?.let { add("Fauteuil roulant" to when (it) { "yes" -> "accessible"; "limited" -> "en partie"; "no" -> "non accessible"; else -> it }) }
        // Escalade : ce qu'OpenStreetMap sait souvent d'un site (cotations, voies, hauteur, rocher)
        val gMin = tags["climbing:grade:french:min"]; val gMax = tags["climbing:grade:french:max"]
        if (gMin != null || gMax != null) add("Cotations" to listOfNotNull(gMin, gMax).joinToString(" à "))
        tags["climbing:routes"]?.let { add("Voies" to it) }
        tags["climbing:length:max"]?.let { add("Hauteur max." to "$it m") }
        tags["climbing:rock"]?.let { add("Rocher" to (ROCKS[it] ?: it)) }
        tags["climbing"]?.let { CLIMB_TYPES[it]?.let { t -> add("Type" to t) } }
        tags["description"]?.let { add("Description" to it) }
    }

    val website get() = tags["website"] ?: tags["contact:website"] ?: tags["url"]
    val phone get() = tags["phone"] ?: tags["contact:phone"]

    companion object {
        val ROCKS = mapOf("limestone" to "calcaire", "granite" to "granite", "sandstone" to "grès", "gneiss" to "gneiss",
            "basalt" to "basalte", "conglomerate" to "poudingue", "quartzite" to "quartzite", "volcanic" to "volcanique")
        val CLIMB_TYPES = mapOf("crag" to "falaise", "area" to "site", "boulder" to "bloc", "route" to "voie")
        val SPORT_NAMES = mapOf(
            "fitness" to "fitness", "skateboard" to "skate", "bmx" to "BMX", "roller_skating" to "roller", "scooter" to "trottinette",
            "swimming" to "natation", "climbing" to "escalade", "soccer" to "football", "basketball" to "basket", "tennis" to "tennis",
            "multi" to "multisport", "volleyball" to "volley", "beachvolleyball" to "beach-volley", "table_tennis" to "ping-pong",
            "padel" to "padel", "handball" to "handball", "rugby_union" to "rugby", "athletics" to "athlétisme", "running" to "course",
            "boxing" to "boxe", "yoga" to "yoga", "martial_arts" to "arts martiaux", "weightlifting" to "haltérophilie",
            "crossfit" to "CrossFit", "bouldering" to "bloc", "calisthenics" to "street workout", "parkour" to "parkour",
        )
        val SURFACES = mapOf("asphalt" to "bitume", "concrete" to "béton", "wood" to "bois", "grass" to "herbe", "artificial_turf" to "synthétique",
            "tartan" to "tartan", "clay" to "terre battue", "sand" to "sable", "gravel" to "gravier", "dirt" to "terre", "metal" to "métal", "acrylic" to "résine")
        val ACCESS = mapOf("customers" to "clients", "members" to "membres", "permissive" to "toléré", "private" to "privé", "no" to "interdit", "public" to "public")
        val STATIONS = mapOf("horizontal_bar" to "barre fixe", "parallel_bars" to "barres parallèles", "sit-up" to "abdos", "push-up" to "pompes",
            "rings" to "anneaux", "wall_bars" to "espalier", "monkey_bars" to "échelle", "stretch_bars" to "étirements", "box" to "box",
            "beam" to "poutre", "balance_beam" to "poutre", "rower" to "rameur", "exercise_bike" to "vélo", "elliptical_trainer" to "elliptique",
            "horizontal_ladder" to "échelle", "hyperextension" to "lombaires", "slalom" to "slalom", "stairs" to "marches", "steps" to "marches")
    }
}

/** Un itinéraire trouvé (sans sa géométrie, chargée quand on l'ouvre). */
data class Trail(
    val relationId: Long,
    val kind: TrailKind,
    val name: String,
    val lat: Double,
    val lon: Double,
    val tags: Map<String, String>,
) {
    val distanceKm: Double? get() = tags["distance"]?.replace(",", ".")?.let { Regex("[0-9.]+").find(it)?.value?.toDoubleOrNull() }
    val ref get() = tags["ref"]
    val network get() = when (tags["network"]) { "iwn" -> "International"; "nwn" -> "National (GR)"; "rwn" -> "Régional (GRP)"; "lwn" -> "Local (PR)"
        "icn", "ncn" -> "National"; "rcn" -> "Régional"; "lcn" -> "Local"; else -> null }
    val description get() = tags["description:fr"] ?: tags["description"] ?: tags["note"]
    val osmUrl get() = "https://www.openstreetmap.org/relation/$relationId"
}

/** Recherche dans OpenStreetMap via l'API Overpass (serveurs publics, sans compte). */
object Overpass {
    private val servers = listOf("https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter", "https://overpass.kumi.systems/api/interpreter")
    /** Le serveur principal peut mettre plus de 30 s quand il est chargé, et une grande case (recherche par rayon) jusqu'à 2 min. */
    private val client by lazy { Http.client.newBuilder().readTimeout(150, java.util.concurrent.TimeUnit.SECONDS).build() }

    /** Zone d'au plus ~30 km de côté autour du centre de [b] (au-delà, les serveurs refusent ou peinent). */
    fun clamp(b: Bounds, maxDeg: Double = 0.28): Bounds {
        val h = minOf(b.north - b.south, maxDeg) / 2; val w = minOf(b.east - b.west, maxDeg * 1.4) / 2
        return Bounds(b.centerLat - h, b.centerLon - w, b.centerLat + h, b.centerLon + w)
    }

    private fun bbox(b: Bounds) = "%.5f,%.5f,%.5f,%.5f".format(java.util.Locale.ROOT, b.south, b.west, b.north, b.east)

    /** Lieux et itinéraires trouvés d'un coup. */
    data class Found(val places: List<Place>, val trails: List<Trail>)

    suspend fun places(kinds: Set<PlaceKind>, area: Bounds): List<Place> = search(kinds, emptySet(), area).places

    /**
     * Lieux [pk] et itinéraires [tk] d'une zone, en une seule requête. [maxDeg] : taille au plus de la zone
     * (0,28° ≈ 30 km pour la zone affichée ; plus grand pour les cases d'une recherche « autour de moi »).
     */
    suspend fun search(pk: Set<PlaceKind>, tk: Set<TrailKind>, area: Bounds, maxDeg: Double = 0.28): Found {
        if (pk.isEmpty() && tk.isEmpty()) return Found(emptyList(), emptyList())
        val b = bbox(clamp(area, maxDeg))
        val parts = pk.flatMap { k -> k.query.map { "$it($b);" } }.joinToString("") +
            tk.flatMap { it.routeTags.split("|") }.distinct().joinToString("") { """relation["route"="$it"]($b);""" }
        // Grande case : plus de temps et de résultats permis
        val big = maxDeg > 0.3
        val limit = (if (pk.isNotEmpty()) (if (big) 3000 else 600) else 0) + (if (tk.isNotEmpty()) (if (big) 800 else 300) else 0)
        val json = run("[out:json][timeout:${if (big) 120 else 40}];($parts);out tags center $limit;")
        val els = json.optJSONArray("elements") ?: return Found(emptyList(), emptyList())
        val places = LinkedHashMap<String, Place>()
        val trails = LinkedHashMap<Long, Trail>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            val tags = e.optJSONObject("tags")?.let { t -> t.keys().asSequence().associateWith { t.getString(it) } } ?: emptyMap()
            val route = tags["route"]
            if (e.optString("type") == "relation" && route != null) {
                val kind = tk.firstOrNull { k -> route in k.routeTags.split("|") } ?: continue
                val c = e.optJSONObject("center") ?: continue
                val name = tags["name:fr"] ?: tags["name"] ?: listOfNotNull(tags["ref"], tags["from"]?.let { f -> tags["to"]?.let { "$f → $it" } }).joinToString(" ").ifBlank { null } ?: continue
                trails[e.getLong("id")] = Trail(e.getLong("id"), kind, name, c.getDouble("lat"), c.getDouble("lon"), tags)
                continue
            }
            val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.getDouble("lat") ?: continue
            val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.getDouble("lon") ?: continue
            val kind = pk.firstOrNull { matches(it, tags) } ?: continue
            val id = e.getString("type") + ":" + e.getLong("id")
            places[id] = Place(id, kind, lat, lon, tags["name"], tags)
        }
        return Found(places.values.toList(), trails.values.toList())
    }

    /** Case d'une recherche « autour de moi » : ≈ 55 km de côté (plus, les serveurs peinent ; moins, trop de requêtes). */
    const val TILE_DEG = 0.5

    /** Zone carrée qui contient le cercle de [km] autour d'un point. */
    fun around(lat: Double, lon: Double, km: Double): Bounds {
        val dLat = km / 111.2
        val dLon = km / (111.2 * kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(0.1))
        return Bounds(lat - dLat, lon - dLon, lat + dLat, lon + dLon)
    }

    /** Cases (au plus [deg]° de haut, [deg]×1,4 de large) qui couvrent le cercle de [km] autour du point ; les plus proches d'abord. */
    fun tiles(lat: Double, lon: Double, km: Double, deg: Double = TILE_DEG): List<Bounds> {
        val b = around(lat, lon, km)
        val rows = kotlin.math.ceil((b.north - b.south) / deg).toInt().coerceAtLeast(1)
        val cols = kotlin.math.ceil((b.east - b.west) / (deg * 1.4)).toInt().coerceAtLeast(1)
        val h = (b.north - b.south) / rows; val w = (b.east - b.west) / cols
        val out = mutableListOf<Bounds>()
        for (r in 0 until rows) for (c in 0 until cols) {
            val t = Bounds(b.south + r * h, b.west + c * w, b.south + (r + 1) * h, b.west + (c + 1) * w)
            // Case hors du cercle (coins) : inutile
            val nLat = lat.coerceIn(t.south, t.north); val nLon = lon.coerceIn(t.west, t.east)
            if (Geo.distance(lat, lon, nLat, nLon) <= km * 1000) out += t
        }
        return out.sortedBy { Geo.distance(lat, lon, it.centerLat, it.centerLon) }
    }

    /** Catégorie d'un lieu d'après ses étiquettes (même logique que les requêtes). */
    fun matches(k: PlaceKind, t: Map<String, String>): Boolean {
        val sport = t["sport"].orEmpty(); val leisure = t["leisure"].orEmpty()
        val open = t["access"] !in setOf("private", "no")
        return when (k) {
            PlaceKind.GYM -> leisure == "fitness_centre"
            PlaceKind.WORKOUT -> leisure == "fitness_station"
            PlaceKind.SKATE -> Regex("skateboard|bmx|roller_skating|scooter").containsMatchIn(sport)
            PlaceKind.POOL -> leisure == "swimming_area" || leisure == "water_park" || ("swimming" in sport && open)
            PlaceKind.CLIMB -> "climbing" in sport || t["climbing"] in setOf("crag", "area", "boulder", "route")
            PlaceKind.FIELD -> leisure == "pitch" && t["access"] !in setOf("private", "no", "customers")
            PlaceKind.TRACK -> leisure == "track" || sport == "athletics"
            PlaceKind.PARK -> leisure == "park"
            PlaceKind.WATER -> t["amenity"] == "drinking_water"
        }
    }

    suspend fun trails(kinds: Set<TrailKind>, area: Bounds): List<Trail> = search(emptySet(), kinds, area).trails

    /** Géométrie d'un itinéraire : ses chemins remis bout à bout (tronçons séparés s'ils ne se touchent pas). */
    suspend fun trailGeometry(relationId: Long): List<GeoPoint> {
        val json = run("[out:json][timeout:40];relation($relationId);out geom;")
        val rel = json.optJSONArray("elements")?.optJSONObject(0) ?: throw IOException("Itinéraire introuvable.")
        val members = rel.optJSONArray("members") ?: return emptyList()
        val ways = mutableListOf<List<Pair<Double, Double>>>()
        for (i in 0 until members.length()) {
            val m = members.getJSONObject(i)
            if (m.optString("type") != "way") continue
            if (m.optString("role") in setOf("platform", "stop")) continue
            val g = m.optJSONArray("geometry") ?: continue
            ways += (0 until g.length()).mapNotNull { j -> g.optJSONObject(j)?.let { it.getDouble("lat") to it.getDouble("lon") } }
        }
        return chain(ways)
    }

    /** Remet des chemins dans l'ordre et le bon sens, en tronçons continus. */
    fun chain(ways: List<List<Pair<Double, Double>>>): List<GeoPoint> {
        val out = mutableListOf<GeoPoint>()
        var seg = 0
        var cur = mutableListOf<Pair<Double, Double>>()
        fun near(a: Pair<Double, Double>, b: Pair<Double, Double>) = Geo.distance(a.first, a.second, b.first, b.second) < 30
        fun flush() { cur.forEach { out += GeoPoint(it.first, it.second, seg = seg) }; if (cur.isNotEmpty()) seg++; cur = mutableListOf() }
        for (w in ways.filter { it.size >= 2 }) {
            if (cur.isEmpty()) { cur.addAll(w); continue }
            val end = cur.last(); val start = cur.first()
            when {
                near(end, w.first()) -> cur.addAll(w.drop(1))
                near(end, w.last()) -> cur.addAll(w.reversed().drop(1))
                near(start, w.first()) -> { cur.reverse(); cur.addAll(w.drop(1)) }
                near(start, w.last()) -> { cur.reverse(); cur.addAll(w.reversed().drop(1)) }
                else -> { flush(); cur.addAll(w) }
            }
        }
        flush()
        return out
    }

    /** Dernier serveur qui a répondu : essayé en premier la fois suivante (gardé d'un lancement à l'autre). */
    @Volatile private var preferred: String? = null
        set(v) { field = v; store?.edit()?.putString("serveur", v)?.apply() }
    private var store: android.content.SharedPreferences? = null

    fun init(c: android.content.Context) {
        store = c.getSharedPreferences("overpass", android.content.Context.MODE_PRIVATE)
        preferred = store?.getString("serveur", null)?.takeIf { it in servers }
    }

    /** Un appel à un serveur ; [calls] garde l'appel pour pouvoir l'annuler. */
    private fun fetch(url: String, query: String, calls: MutableList<okhttp3.Call>): JSONObject {
        val req = Request.Builder().url(url).header("User-Agent", Http.userAgent + " (Android ; carte des lieux de sport)")
            .post(FormBody.Builder().add("data", query).build()).build()
        val call = client.newCall(req).also { calls += it }
        call.execute().use { r ->
            if (r.code == 429 || r.code >= 500) throw IOException("serveur occupé (${r.code})")
            if (!r.isSuccessful) throw IOException("erreur ${r.code}")
            val body = r.body.string()
            // Un serveur en panne répond parfois 200 avec une page d'erreur : on l'écarte
            if (!body.trimStart().startsWith("{")) throw IOException("réponse invalide")
            val json = JSONObject(body)
            json.optString("remark").takeIf { "error" in it.lowercase() && json.optJSONArray("elements")?.length() == 0 }?.let { throw IOException(it) }
            return json
        }
    }

    /**
     * La même demande à plusieurs serveurs à la fois : la première bonne réponse gagne, les autres
     * appels sont annulés (les serveurs publics sont parfois lents à 30 s, parfois en panne).
     */
    private suspend fun race(urls: List<String>, query: String, errors: MutableList<Exception>): JSONObject? = kotlinx.coroutines.coroutineScope {
        val done = kotlinx.coroutines.CompletableDeferred<JSONObject?>()
        val calls = java.util.concurrent.CopyOnWriteArrayList<okhttp3.Call>()
        val left = java.util.concurrent.atomic.AtomicInteger(urls.size)
        for (u in urls) launch(Dispatchers.IO) {
            try {
                val json = fetch(u, query, calls)
                if (done.complete(json)) preferred = u
            } catch (e: Exception) {
                if (!done.isCompleted) errors += e
            } finally {
                if (left.decrementAndGet() == 0) done.complete(null)
            }
        }
        val r = done.await()
        calls.forEach { it.cancel() }
        r
    }

    private suspend fun run(query: String): JSONObject = withContext(Dispatchers.IO) {
        val errors = java.util.Collections.synchronizedList(mutableListOf<Exception>())
        val order = listOfNotNull(preferred) + servers.filter { it != preferred }
        // Deux à la fois (le dernier qui a marché + un autre), puis les suivants, puis un second essai
        repeat(2) { round ->
            if (round > 0) {
                if (errors.lastOrNull() is java.net.UnknownHostException) return@repeat
                kotlinx.coroutines.delay(3000)
            }
            for (pair in order.chunked(2)) race(pair, query, errors)?.let { return@withContext it }
        }
        val last = errors.lastOrNull()
        if (last is java.net.UnknownHostException || last is java.net.ConnectException)
            throw IOException("Pas de connexion Internet : la carte gardée hors ligne reste utilisable, la recherche reviendra avec le réseau.")
        throw IOException("OpenStreetMap ne répond pas pour l'instant (serveurs publics saturés). Réessayez dans un moment.")
    }
}

/** Altitude des parcours qui n'en ont pas (OpenStreetMap), d'après le modèle de terrain Copernicus (Open-Meteo). */
object Elevation {
    suspend fun fill(points: List<GeoPoint>): List<GeoPoint> = withContext(Dispatchers.IO) {
        if (points.size < 2 || points.count { it.ele != null } > points.size / 2) return@withContext points
        val length = Geo.length(points)
        val step = maxOf(30.0, length / 400)
        val samples = Geo.resample(points, step)
        val elevations = ArrayList<Double>()
        for (chunk in samples.chunked(100)) {
            val lat = chunk.joinToString(",") { "%.5f".format(java.util.Locale.ROOT, it.second.lat) }
            val lon = chunk.joinToString(",") { "%.5f".format(java.util.Locale.ROOT, it.second.lon) }
            val req = Request.Builder().url("https://api.open-meteo.com/v1/elevation?latitude=$lat&longitude=$lon")
                .header("User-Agent", Http.userAgent).build()
            Http.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IOException("altitude indisponible (${r.code})")
                val a = JSONObject(r.body.string()).getJSONArray("elevation")
                for (i in 0 until a.length()) elevations += a.getDouble(i)
            }
        }
        // Altitude de chaque point par interpolation sur la distance
        val cum = Geo.cumulative(points)
        var j = 0
        points.mapIndexed { i, p ->
            while (j < samples.size - 2 && samples[j + 1].first < cum[i]) j++
            val (d0, _) = samples[j]; val d1 = samples.getOrNull(j + 1)?.first ?: d0
            val e0 = elevations.getOrNull(j) ?: return@mapIndexed p
            val e1 = elevations.getOrNull(j + 1) ?: e0
            val f = if (d1 > d0) ((cum[i] - d0) / (d1 - d0)).coerceIn(0.0, 1.0) else 0.0
            p.copy(ele = e0 + (e1 - e0) * f)
        }
    }
}

/** Horaires OpenStreetMap (« Mo-Fr 07:00-22:00; Sa 09:00-18:00 ») en français. */
object OpeningHours {
    private val days = mapOf("Mo" to "lun.", "Tu" to "mar.", "We" to "mer.", "Th" to "jeu.", "Fr" to "ven.", "Sa" to "sam.", "Su" to "dim.", "PH" to "jours fériés")
    fun french(s: String): String {
        if (s.trim() == "24/7") return "24 h/24, 7 j/7"
        var t = s
        days.forEach { (k, v) -> t = t.replace(Regex("\\b$k\\b"), v) }
        return t.replace("-", " – ").replace(";", " ;").replace(" off", " fermé").replace(",", ", ").replace(":", "h").replace("  ", " ")
    }
}
