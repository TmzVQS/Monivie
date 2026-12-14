package app.monivie.geo

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Mémoire d'Explorer, gardée sur le téléphone : les lieux et itinéraires déjà trouvés, et les zones
 * déjà fouillées (par catégorie). Une zone fouillée il y a moins de [FRESH_MS] n'est pas recherchée à nouveau :
 * ses résultats s'affichent tout de suite, même sans réseau.
 *
 * Catégories : « p:gym », « t:hiking »… (voir [placeKey], [trailKey]).
 */
class ExploreCache(private val file: File?) {

    data class Searched(val kind: String, val area: Bounds, val at: Long)

    private val places = LinkedHashMap<String, Place>()
    private val trails = LinkedHashMap<Long, Trail>()
    /** Où chaque itinéraire a été trouvé (union des zones fouillées) : un GR traverse la zone sans y avoir son centre. */
    private val trailZones = HashMap<Long, Bounds>()
    private val searched = ArrayList<Searched>()
    private var loaded = file == null

    /** Lit le fichier (une seule fois ; fichier absent ou abîmé : on repart de zéro). */
    @Synchronized fun load() {
        if (loaded) return
        loaded = true
        val f = file ?: return
        if (!f.exists()) return
        runCatching { read(JSONObject(f.readText())) }.onFailure { places.clear(); trails.clear(); trailZones.clear(); searched.clear() }
    }

    /**
     * Toutes les catégories [kinds] ont-elles été fouillées récemment sur toute la zone [area] ?
     * Contrôlé sur une grille de points, pour qu'une zone couverte par plusieurs recherches voisines compte aussi.
     */
    @Synchronized fun covered(kinds: Collection<String>, area: Bounds, now: Long = System.currentTimeMillis()): Boolean {
        if (kinds.isEmpty()) return true
        val fresh = searched.filter { now - it.at in 0 until FRESH_MS }
        return kinds.all { k ->
            val mine = fresh.filter { it.kind == k }
            mine.isNotEmpty() && grid(area).all { (la, lo) -> mine.any { it.area.contains(la, lo) } }
        }
    }

    /** Lieux de ces catégories autour de la zone (avec une marge d'une demi-zone), les plus proches du centre d'abord. */
    @Synchronized fun places(kinds: Collection<PlaceKind>, area: Bounds, max: Int = 1500): List<Place> {
        val b = grow(area, 0.5)
        return places.values.filter { it.kind in kinds && b.contains(it.lat, it.lon) }
            .sortedBy { Geo.distance(area.centerLat, area.centerLon, it.lat, it.lon) }.take(max)
    }

    @Synchronized fun trails(kinds: Collection<TrailKind>, area: Bounds, max: Int = 400): List<Trail> {
        val b = grow(area, 0.5)
        return trails.values.filter { it.kind in kinds && (b.contains(it.lat, it.lon) || trailZones[it.relationId]?.let { z -> overlaps(z, area) } == true) }
            .sortedBy { Geo.distance(area.centerLat, area.centerLon, it.lat, it.lon) }.take(max)
    }

    /** Résultats d'une recherche de lieux : remplacent ceux de la zone (un lieu disparu d'OpenStreetMap disparaît ici aussi). */
    @Synchronized fun putPlaces(kinds: Collection<PlaceKind>, area: Bounds, found: List<Place>, now: Long = System.currentTimeMillis()) {
        places.values.removeAll { it.kind in kinds && area.contains(it.lat, it.lon) }
        found.forEach { places.remove(it.id); places[it.id] = it }
        mark(kinds.map { placeKey(it) }, area, now)
        trim(area, now)
        save()
    }

    @Synchronized fun putTrails(kinds: Collection<TrailKind>, area: Bounds, found: List<Trail>, now: Long = System.currentTimeMillis()) {
        // Disparus d'OpenStreetMap : ceux qu'on n'avait trouvés que dans cette zone, et qui n'y sont plus
        val ids = found.map { it.relationId }.toSet()
        trails.values.removeAll { t -> t.kind in kinds && t.relationId !in ids && trailZones[t.relationId].let { z -> z == null || inside(z, area) } }
        trailZones.keys.retainAll(trails.keys)
        found.forEach { t ->
            trails.remove(t.relationId); trails[t.relationId] = t
            trailZones[t.relationId] = trailZones[t.relationId]?.let { union(it, area) } ?: area
        }
        mark(kinds.map { trailKey(it) }, area, now)
        trim(area, now)
        save()
    }

    /** Oublie tout (Réglages). */
    @Synchronized fun clear() {
        places.clear(); trails.clear(); trailZones.clear(); searched.clear()
        runCatching { file?.delete() }
    }

    @Synchronized fun size() = places.size + trails.size

    private fun mark(kinds: List<String>, area: Bounds, now: Long) {
        // Une recherche plus récente sur une zone qui englobe une ancienne la remplace
        searched.removeAll { s -> s.kind in kinds && area.contains(s.area.south, s.area.west) && area.contains(s.area.north, s.area.east) }
        kinds.forEach { searched += Searched(it, area, now) }
    }

    /** Limites : les zones les plus anciennes et les résultats les plus loin de la dernière recherche partent d'abord. */
    private fun trim(last: Bounds, now: Long) {
        searched.removeAll { now - it.at > KEEP_MS }
        while (searched.size > MAX_SEARCHES) searched.removeAt(searched.indexOf(searched.minBy { it.at }))
        fun <K, V> cut(m: LinkedHashMap<K, V>, max: Int, lat: (V) -> Double, lon: (V) -> Double) {
            if (m.size <= max) return
            val far = m.entries.sortedByDescending { Geo.distance(last.centerLat, last.centerLon, lat(it.value), lon(it.value)) }
                .take(m.size - max).map { it.key }
            far.forEach { m.remove(it) }
        }
        cut(places, MAX_PLACES, { it.lat }, { it.lon })
        cut(trails, MAX_TRAILS, { it.lat }, { it.lon })
        trailZones.keys.retainAll(trails.keys)
    }

    private fun save() {
        val f = file ?: return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(write().toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    private fun write() = JSONObject().apply {
        put("v", 1)
        put("zones", JSONArray().apply { searched.forEach { s -> put(JSONObject().put("k", s.kind).put("at", s.at).put("b", bounds(s.area))) } })
        put("lieux", JSONArray().apply { places.values.forEach { p ->
            put(JSONObject().put("id", p.id).put("k", p.kind.key).put("lat", p.lat).put("lon", p.lon).put("nom", p.name ?: JSONObject.NULL).put("tags", JSONObject(p.tags)))
        } })
        put("itineraires", JSONArray().apply { trails.values.forEach { t ->
            put(JSONObject().put("id", t.relationId).put("k", t.kind.key).put("lat", t.lat).put("lon", t.lon).put("nom", t.name).put("tags", JSONObject(t.tags))
                .apply { trailZones[t.relationId]?.let { put("zone", bounds(it)) } })
        } })
    }

    private fun read(o: JSONObject) {
        if (o.optInt("v") != 1) return
        o.optJSONArray("zones")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { z ->
            bounds(z.optJSONArray("b"))?.let { b -> searched += Searched(z.getString("k"), b, z.getLong("at")) }
        } }
        o.optJSONArray("lieux")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { p ->
            val kind = PlaceKind.of(p.optString("k")) ?: return@let
            val id = p.getString("id")
            places[id] = Place(id, kind, p.getDouble("lat"), p.getDouble("lon"), if (p.isNull("nom")) null else p.optString("nom"), tags(p.optJSONObject("tags")))
        } }
        o.optJSONArray("itineraires")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { t ->
            val kind = TrailKind.entries.firstOrNull { it.key == t.optString("k") } ?: return@let
            val id = t.getLong("id")
            trails[id] = Trail(id, kind, t.getString("nom"), t.getDouble("lat"), t.getDouble("lon"), tags(t.optJSONObject("tags")))
            bounds(t.optJSONArray("zone"))?.let { trailZones[id] = it }
        } }
    }

    companion object {
        const val FRESH_MS = 30L * 24 * 3600 * 1000      // un mois : OpenStreetMap change peu
        const val KEEP_MS = 180L * 24 * 3600 * 1000
        const val MAX_SEARCHES = 400
        const val MAX_PLACES = 15000
        const val MAX_TRAILS = 5000

        fun placeKey(k: PlaceKind) = "p:${k.key}"
        fun trailKey(k: TrailKind) = "t:${k.key}"

        /** Zone agrandie de [f] fois sa taille de chaque côté. */
        fun grow(b: Bounds, f: Double): Bounds {
            val h = (b.north - b.south) * f; val w = (b.east - b.west) * f
            return Bounds(b.south - h, b.west - w, b.north + h, b.east + w)
        }

        /** Points de contrôle : grille 5 × 5, légèrement en retrait des bords. */
        fun grid(b: Bounds): List<Pair<Double, Double>> {
            val inner = grow(b, -0.05)
            return (0..4).flatMap { i -> (0..4).map { j ->
                (inner.south + (inner.north - inner.south) * i / 4) to (inner.west + (inner.east - inner.west) * j / 4)
            } }
        }

        fun overlaps(a: Bounds, b: Bounds) = a.south <= b.north && b.south <= a.north && a.west <= b.east && b.west <= a.east
        fun inside(a: Bounds, outer: Bounds) = outer.contains(a.south, a.west) && outer.contains(a.north, a.east)
        fun union(a: Bounds, b: Bounds) = Bounds(minOf(a.south, b.south), minOf(a.west, b.west), maxOf(a.north, b.north), maxOf(a.east, b.east))

        private fun bounds(b: Bounds) = JSONArray().put(b.south).put(b.west).put(b.north).put(b.east)
        private fun bounds(a: JSONArray?): Bounds? =
            if (a == null || a.length() != 4) null else Bounds(a.getDouble(0), a.getDouble(1), a.getDouble(2), a.getDouble(3))
        private fun tags(o: JSONObject?): Map<String, String> =
            o?.keys()?.asSequence()?.associateWith { o.optString(it) } ?: emptyMap()
    }
}
