package app.monivie.geo

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Un point d'une trace ou d'un parcours. [t] : heure (ms) si connue, [ele] : altitude (m), [hr] : pouls. */
data class GeoPoint(
    val lat: Double,
    val lon: Double,
    val ele: Double? = null,
    val t: Long? = null,
    val hr: Double? = null,
    /** Numéro du tronçon (un parcours OSM ou un GPX peut en avoir plusieurs, non reliés). */
    val seg: Int = 0,
    /** Cadence (tours ou pas par minute) et puissance (W), si un capteur les donnait. */
    val cad: Double? = null,
    val power: Double? = null,
)

data class Bounds(val south: Double, val west: Double, val north: Double, val east: Double) {
    val centerLat get() = (south + north) / 2
    val centerLon get() = (west + east) / 2
    fun contains(lat: Double, lon: Double) = lat in south..north && lon in west..east
    companion object {
        fun of(points: Collection<GeoPoint>): Bounds? = if (points.isEmpty()) null else Bounds(
            points.minOf { it.lat }, points.minOf { it.lon }, points.maxOf { it.lat }, points.maxOf { it.lon },
        )
    }
}

/** Un kilomètre (ou mile) parcouru : durée en mouvement et dénivelé. */
data class Split(val index: Int, val km: Double, val seconds: Double, val ascent: Double, val descent: Double, val avgHr: Double?)

/** Calculs sur les traces : distance, dénivelé, découpage, simplification. */
object Geo {
    private const val R = 6_371_008.8

    /** Distance (m) entre deux points, formule de haversine. */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
        val dp = p2 - p1; val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * R * asin(sqrt(min(1.0, a)))
    }

    fun distance(a: GeoPoint, b: GeoPoint) = distance(a.lat, a.lon, b.lat, b.lon)

    /** Longueur totale (m), sans relier les tronçons entre eux. */
    fun length(points: List<GeoPoint>): Double {
        var d = 0.0
        for (i in 1 until points.size) if (points[i].seg == points[i - 1].seg) d += distance(points[i - 1], points[i])
        return d
    }

    /** Distance cumulée (m) à chaque point. */
    fun cumulative(points: List<GeoPoint>): DoubleArray {
        val out = DoubleArray(points.size)
        for (i in 1 until points.size) out[i] = out[i - 1] + if (points[i].seg == points[i - 1].seg) distance(points[i - 1], points[i]) else 0.0
        return out
    }

    /**
     * Dénivelé positif et négatif (m). Les petites variations (bruit du GPS) sont ignorées :
     * l'altitude n'est comptée qu'une fois qu'elle a bougé d'au moins [threshold] mètres.
     */
    fun climb(elevations: List<Double?>, threshold: Double = 4.0): Pair<Double, Double> {
        var up = 0.0; var down = 0.0
        var ref: Double? = null
        for (e in elevations) {
            if (e == null || !e.isFinite()) continue
            val r = ref
            if (r == null) { ref = e; continue }
            val d = e - r
            if (d >= threshold) { up += d; ref = e } else if (d <= -threshold) { down -= d; ref = e }
        }
        return up to down
    }

    fun climb(points: List<GeoPoint>): Pair<Double, Double> = climb(smoothElevation(points.map { it.ele }))

    /** Moyenne glissante de l'altitude (5 points), pour un profil et un dénivelé réalistes. */
    fun smoothElevation(e: List<Double?>, half: Int = 2): List<Double?> = e.indices.map { i ->
        if (e[i] == null) null else {
            val w = (max(0, i - half)..min(e.lastIndex, i + half)).mapNotNull { e[it] }
            w.average()
        }
    }

    /** Points tous les [step] mètres environ (profil d'altitude, requête d'altitude). */
    fun resample(points: List<GeoPoint>, step: Double): List<Pair<Double, GeoPoint>> {
        if (points.isEmpty()) return emptyList()
        val cum = cumulative(points)
        val out = mutableListOf(0.0 to points[0])
        var next = step
        for (i in 1 until points.size) {
            while (cum[i] >= next && cum[i] > cum[i - 1]) {
                val f = (next - cum[i - 1]) / (cum[i] - cum[i - 1])
                val a = points[i - 1]; val b = points[i]
                val ele = if (a.ele != null && b.ele != null) a.ele + (b.ele - a.ele) * f else a.ele ?: b.ele
                out += next to GeoPoint(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f, ele, seg = b.seg)
                next += step
            }
        }
        if (cum.last() > out.last().first) out += cum.last() to points.last()
        return out
    }

    /** Simplification de Douglas-Peucker (tolérance en mètres), pour dessiner vite. */
    fun simplify(points: List<GeoPoint>, tolerance: Double): List<GeoPoint> {
        if (points.size < 3) return points
        val keep = BooleanArray(points.size)
        keep[0] = true; keep[points.lastIndex] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.add(0 to points.lastIndex)
        val lat0 = Math.toRadians(points[0].lat)
        fun xy(p: GeoPoint) = Pair(Math.toRadians(p.lon) * cos(lat0) * R, Math.toRadians(p.lat) * R)
        val pts = points.map { xy(it) }
        while (stack.isNotEmpty()) {
            val (s, e) = stack.removeLast()
            var maxD = 0.0; var idx = -1
            val (x1, y1) = pts[s]; val (x2, y2) = pts[e]
            val dx = x2 - x1; val dy = y2 - y1
            val len2 = dx * dx + dy * dy
            for (i in s + 1 until e) {
                val (x, y) = pts[i]
                val d = if (len2 == 0.0) sqrt((x - x1) * (x - x1) + (y - y1) * (y - y1))
                else abs(dy * x - dx * y + x2 * y1 - y2 * x1) / sqrt(len2)
                if (d > maxD) { maxD = d; idx = i }
            }
            if (idx >= 0 && maxD > tolerance) { keep[idx] = true; stack.add(s to idx); stack.add(idx to e) }
        }
        return points.filterIndexed { i, p -> keep[i] || (i > 0 && points[i - 1].seg != p.seg) || (i < points.lastIndex && points[i + 1].seg != p.seg) }
    }

    /** Découpage par kilomètre d'une trace horodatée (temps en mouvement : les arrêts de plus de 10 s sont retirés). */
    fun splits(points: List<GeoPoint>, unit: Double = 1000.0): List<Split> {
        if (points.size < 2 || points.any { it.t == null }) return emptyList()
        val out = mutableListOf<Split>()
        var dist = 0.0; var secs = 0.0
        var startDist = 0.0; var startSecs = 0.0
        val ele = smoothElevation(points.map { it.ele })
        val segEle = mutableListOf<Double?>()
        val hrs = mutableListOf<Double>()
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            if (a.seg != b.seg) continue
            val d = distance(a, b)
            val dt = (b.t!! - a.t!!) / 1000.0
            if (dt <= 0) continue
            dist += d
            if (dt <= 10 || d / dt > 0.5) secs += dt
            segEle += ele[i]
            b.hr?.let { hrs += it }
            while (dist - startDist >= unit) {
                val (up, down) = climb(segEle)
                out += Split(out.size + 1, unit / 1000, secs - startSecs, up, down, hrs.takeIf { it.isNotEmpty() }?.average())
                startDist += unit; startSecs = secs
                segEle.clear(); segEle += ele[i]; hrs.clear()
            }
        }
        val rest = dist - startDist
        if (rest >= unit * 0.1) {
            val (up, down) = climb(segEle)
            out += Split(out.size + 1, rest / 1000, secs - startSecs, up, down, hrs.takeIf { it.isNotEmpty() }?.average())
        }
        return out
    }

    /** Durée en mouvement (s) d'une trace horodatée. */
    fun movingSeconds(points: List<GeoPoint>): Double {
        var secs = 0.0
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            val ta = a.t ?: continue; val tb = b.t ?: continue
            val dt = (tb - ta) / 1000.0
            if (dt <= 0 || a.seg != b.seg) continue
            if (dt <= 10 || distance(a, b) / dt > 0.5) secs += dt
        }
        return secs
    }

    /** Meilleur temps (s) sur [meters] mètres d'une trace horodatée, ou null si la trace est plus courte. */
    fun bestEffort(points: List<GeoPoint>, meters: Double): Double? {
        if (points.size < 2 || points.any { it.t == null }) return null
        val cum = cumulative(points)
        if (cum.last() < meters) return null
        var best = Double.MAX_VALUE
        var j = 0
        for (i in points.indices) {
            while (j < points.size && cum[j] - cum[i] < meters) j++
            if (j >= points.size) break
            // Interpolation au point exact où la distance est atteinte
            val over = cum[j] - cum[i] - meters
            val segLen = cum[j] - cum[j - 1]
            val tj = points[j].t!! - if (segLen > 0) (points[j].t!! - points[j - 1].t!!) * (over / segLen) else 0.0
            val secs = (tj - points[i].t!!) / 1000.0
            if (secs > 0 && secs < best) best = secs
        }
        return best.takeIf { it < Double.MAX_VALUE }
    }
}
