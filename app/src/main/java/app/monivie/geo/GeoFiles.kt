package app.monivie.geo

import app.monivie.data.Sport
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Une trace lue dans un fichier : horodatée (une séance) ou non (un parcours à suivre). */
data class ParsedTrack(
    val name: String?,
    val points: List<GeoPoint>,
    val sport: Sport? = null,
    val description: String? = null,
) {
    val timed: Boolean get() = points.size >= 2 && points.count { it.t != null } >= points.size * 0.9
}

class GeoFileException(message: String) : Exception(message)

/**
 * Lecture des fichiers de traces des sites et des montres : GPX (Visorando, AllTrails, Komoot,
 * Wikiloc, UtagawaVTT, Strava, Openrunner…), TCX (Garmin, Strava), KML/KMZ (Google Earth, Wikiloc),
 * GeoJSON et FIT (montres et compteurs Garmin, Wahoo, Coros…). Écriture en GPX.
 */
object GeoFiles {

    /** Formats acceptés (pour le sélecteur de fichiers). */
    val mimeTypes = arrayOf(
        "application/gpx+xml", "application/gpx", "application/vnd.garmin.tcx+xml", "application/vnd.google-earth.kml+xml",
        "application/vnd.google-earth.kmz", "application/geo+json", "application/vnd.ant.fit", "application/fit",
        "application/octet-stream", "application/xml", "text/xml", "application/json", "application/zip",
    )

    fun parse(bytes: ByteArray, fileName: String = ""): List<ParsedTrack> {
        val lower = fileName.lowercase()
        val tracks = when {
            isFit(bytes) -> listOf(Fit.parse(bytes))
            isZip(bytes) -> parseKmz(bytes)
            else -> {
                val text = String(bytes, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
                when {
                    text.startsWith("{") || lower.endsWith(".geojson") || lower.endsWith(".json") -> parseGeoJson(text)
                    text.startsWith("<") -> parseXml(bytes)
                    else -> throw GeoFileException("Ce fichier n'est pas une trace (GPX, TCX, KML, KMZ, GeoJSON ou FIT).")
                }
            }
        }.map { t -> t.copy(points = t.points.filter { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 && !(it.lat == 0.0 && it.lon == 0.0) }) }
            .filter { it.points.size >= 2 }
        if (tracks.isEmpty()) throw GeoFileException("Aucune trace dans ce fichier (seulement des points isolés, ou un fichier vide).")
        return tracks
    }

    private fun isFit(b: ByteArray) = b.size > 14 && b[8] == '.'.code.toByte() && b[9] == 'F'.code.toByte() && b[10] == 'I'.code.toByte() && b[11] == 'T'.code.toByte()
    private fun isZip(b: ByteArray) = b.size > 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()

    // ------------------------------------------------------------------ XML (GPX, TCX, KML)

    private fun parseXml(bytes: ByteArray): List<ParsedTrack> {
        val f = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            // Pas d'entités externes (fichier venu d'Internet)
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            isExpandEntityReferences = false
        }
        val doc = try { f.newDocumentBuilder().parse(ByteArrayInputStream(bytes)) }
        catch (e: Exception) { throw GeoFileException("Fichier illisible : ${e.message}") }
        val root = doc.documentElement
        return when (root.local()) {
            "gpx" -> parseGpx(root)
            "TrainingCenterDatabase" -> parseTcx(root)
            "kml" -> parseKml(root)
            else -> throw GeoFileException("Format inconnu (« ${root.local()} »).")
        }
    }

    private fun Node.local(): String = localName ?: nodeName.substringAfter(':')
    private fun Element.kids(name: String): List<Element> {
        val out = mutableListOf<Element>()
        var n = firstChild
        while (n != null) { if (n is Element && n.local() == name) out += n; n = n.nextSibling }
        return out
    }
    private fun Element.kid(name: String): Element? = kids(name).firstOrNull()
    private fun Element.text(name: String): String? = kid(name)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    /** Tous les descendants de ce nom, quel que soit le préfixe. */
    private fun Element.all(name: String): List<Element> {
        val nl = getElementsByTagNameNS("*", name)
        return (0 until nl.length).map { nl.item(it) as Element }
    }

    private fun time(s: String?): Long? = s?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.LocalDateTime.parse(it).toInstant(java.time.ZoneOffset.UTC).toEpochMilli() }.getOrNull() }

    private fun gpxPoint(e: Element, seg: Int): GeoPoint? {
        val lat = e.getAttribute("lat").toDoubleOrNull() ?: return null
        val lon = e.getAttribute("lon").toDoubleOrNull() ?: return null
        val hr = e.all("hr").firstOrNull()?.textContent?.trim()?.toDoubleOrNull()
            ?: e.all("heartrate").firstOrNull()?.textContent?.trim()?.toDoubleOrNull()
        val cad = e.all("cad").firstOrNull()?.textContent?.trim()?.toDoubleOrNull()
        val power = (e.all("power").firstOrNull() ?: e.all("PowerInWatts").firstOrNull())?.textContent?.trim()?.toDoubleOrNull()
        return GeoPoint(lat, lon, e.text("ele")?.toDoubleOrNull(), time(e.text("time")), hr, seg, cad, power)
    }

    private fun parseGpx(root: Element): List<ParsedTrack> {
        val fileName = root.kid("metadata")?.text("name")
        val out = mutableListOf<ParsedTrack>()
        for (trk in root.kids("trk")) {
            val pts = mutableListOf<GeoPoint>()
            trk.kids("trkseg").forEachIndexed { s, seg -> seg.kids("trkpt").mapNotNullTo(pts) { gpxPoint(it, s) } }
            out += ParsedTrack(trk.text("name") ?: fileName, pts, sportOf(trk.text("type")), trk.text("desc"))
        }
        for (rte in root.kids("rte")) {
            out += ParsedTrack(rte.text("name") ?: fileName, rte.kids("rtept").mapNotNull { gpxPoint(it, 0) }, sportOf(rte.text("type")), rte.text("desc"))
        }
        return out
    }

    private fun parseTcx(root: Element): List<ParsedTrack> {
        val out = mutableListOf<ParsedTrack>()
        fun points(container: Element): List<GeoPoint> {
            val pts = mutableListOf<GeoPoint>()
            container.all("Track").forEachIndexed { s, track ->
                for (tp in track.kids("Trackpoint")) {
                    val pos = tp.kid("Position") ?: continue
                    val lat = pos.text("LatitudeDegrees")?.toDoubleOrNull() ?: continue
                    val lon = pos.text("LongitudeDegrees")?.toDoubleOrNull() ?: continue
                    pts += GeoPoint(lat, lon, tp.text("AltitudeMeters")?.toDoubleOrNull(), time(tp.text("Time")),
                        tp.kid("HeartRateBpm")?.text("Value")?.toDoubleOrNull(), s, tp.text("Cadence")?.toDoubleOrNull(),
                        tp.all("Watts").firstOrNull()?.textContent?.trim()?.toDoubleOrNull())
                }
            }
            return pts
        }
        for (a in root.all("Activity")) out += ParsedTrack(a.text("Notes"), points(a), sportOf(a.getAttribute("Sport")))
        for (c in root.all("Course")) out += ParsedTrack(c.text("Name"), points(c), null)
        return out
    }

    private fun parseKml(root: Element): List<ParsedTrack> {
        val out = mutableListOf<ParsedTrack>()
        for (pm in root.all("Placemark")) {
            val pts = mutableListOf<GeoPoint>()
            var seg = 0
            for (ls in pm.all("LineString")) {
                val coords = ls.all("coordinates").firstOrNull()?.textContent ?: continue
                coords.trim().split(Regex("\\s+")).forEach { c ->
                    val p = c.split(",")
                    val lon = p.getOrNull(0)?.toDoubleOrNull(); val lat = p.getOrNull(1)?.toDoubleOrNull()
                    if (lat != null && lon != null) pts += GeoPoint(lat, lon, p.getOrNull(2)?.toDoubleOrNull()?.takeIf { it != 0.0 }, seg = seg)
                }
                seg++
            }
            // gx:Track : horodaté (Google, Wikiloc)
            for (tr in pm.all("Track")) {
                val whens = tr.all("when").map { time(it.textContent.trim()) }
                tr.all("coord").forEachIndexed { i, c ->
                    val p = c.textContent.trim().split(Regex("\\s+"))
                    val lon = p.getOrNull(0)?.toDoubleOrNull(); val lat = p.getOrNull(1)?.toDoubleOrNull()
                    if (lat != null && lon != null) pts += GeoPoint(lat, lon, p.getOrNull(2)?.toDoubleOrNull(), whens.getOrNull(i), seg = seg)
                }
                seg++
            }
            if (pts.size >= 2) out += ParsedTrack(pm.text("name"), pts, null, pm.text("description")?.let { stripHtml(it) })
        }
        return out
    }

    private fun parseKmz(bytes: ByteArray): List<ParsedTrack> {
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name.lowercase().endsWith(".kml")) return parseXml(z.readBytes())
                if (e.name.lowercase().endsWith(".gpx")) return parseXml(z.readBytes())
            }
        }
        throw GeoFileException("Cette archive ne contient pas de trace (KML ou GPX).")
    }

    private fun stripHtml(s: String) = s.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim().takeIf { it.isNotEmpty() }

    // ------------------------------------------------------------------ GeoJSON

    private fun parseGeoJson(text: String): List<ParsedTrack> {
        val root = try { org.json.JSONObject(text) } catch (e: Exception) { throw GeoFileException("GeoJSON illisible : ${e.message}") }
        val out = mutableListOf<ParsedTrack>()
        fun line(coords: org.json.JSONArray, seg: Int, times: org.json.JSONArray?): List<GeoPoint> = (0 until coords.length()).mapNotNull { i ->
            val c = coords.optJSONArray(i) ?: return@mapNotNull null
            GeoPoint(c.optDouble(1), c.optDouble(0), if (c.length() > 2) c.optDouble(2).takeIf { it.isFinite() } else null,
                times?.optString(i)?.let { time(it) }, seg = seg)
        }
        fun feature(f: org.json.JSONObject) {
            val g = f.optJSONObject("geometry") ?: return
            val props = f.optJSONObject("properties")
            val name = props?.optString("name")?.takeIf { it.isNotBlank() }
            val times = props?.optJSONObject("coordinateProperties")?.optJSONArray("times") ?: props?.optJSONArray("coordTimes")
            val pts = when (g.optString("type")) {
                "LineString" -> line(g.getJSONArray("coordinates"), 0, times)
                "MultiLineString" -> {
                    val all = g.getJSONArray("coordinates")
                    (0 until all.length()).flatMap { s -> line(all.getJSONArray(s), s, times?.optJSONArray(s)) }
                }
                else -> emptyList()
            }
            if (pts.size >= 2) out += ParsedTrack(name, pts, sportOf(props?.optString("type")), props?.optString("description")?.takeIf { it.isNotBlank() })
        }
        when (root.optString("type")) {
            "FeatureCollection" -> root.getJSONArray("features").let { a -> for (i in 0 until a.length()) feature(a.getJSONObject(i)) }
            "Feature" -> feature(root)
            "LineString", "MultiLineString" -> feature(org.json.JSONObject().put("geometry", root))
        }
        return out
    }

    // ------------------------------------------------------------------ Sports

    /** Type indiqué dans le fichier (« running », « Biking », « 9 »…) → sport. */
    fun sportOf(type: String?): Sport? {
        val t = type?.lowercase()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            "mountain" in t || "mtb" in t || "vtt" in t -> Sport.MTB
            "bmx" in t -> Sport.BMX
            "trail" in t -> Sport.TRAIL
            "run" in t || "course" in t || t == "9" -> Sport.RUNNING
            "bik" in t || "cycl" in t || "ride" in t || "vélo" in t || "velo" in t || t == "1" -> Sport.CYCLING
            "hik" in t || "rando" in t || t == "4" -> Sport.HIKING
            "walk" in t || "marche" in t || t == "10" -> Sport.WALKING
            "swim" in t || "nata" in t -> Sport.SWIMMING
            "ski" in t -> Sport.SKIING
            "skate" in t -> Sport.SKATEBOARD
            "roller" in t || "inline" in t -> Sport.ROLLER
            "kayak" in t || "canoe" in t || "paddl" in t -> Sport.KAYAK
            "row" in t -> Sport.ROWING
            else -> null
        }
    }

    // ------------------------------------------------------------------ Écriture GPX

    private val iso = DateTimeFormatter.ISO_INSTANT

    fun toGpx(name: String, points: List<GeoPoint>, sport: Sport? = null, description: String? = null): String = buildString {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<gpx version="1.1" creator="Moni-vie" xmlns="http://www.topografix.com/GPX/1/1" """)
        append("""xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">""").append('\n')
        append("  <metadata><name>").append(esc(name)).append("</name></metadata>\n")
        append("  <trk>\n    <name>").append(esc(name)).append("</name>\n")
        description?.let { append("    <desc>").append(esc(it)).append("</desc>\n") }
        sport?.let { append("    <type>").append(it.key).append("</type>\n") }
        points.groupBy { it.seg }.toSortedMap().values.forEach { seg ->
            append("    <trkseg>\n")
            for (p in seg) {
                append("      <trkpt lat=\"").append("%.7f".format(java.util.Locale.ROOT, p.lat)).append("\" lon=\"").append("%.7f".format(java.util.Locale.ROOT, p.lon)).append("\">")
                p.ele?.let { append("<ele>").append("%.1f".format(java.util.Locale.ROOT, it)).append("</ele>") }
                p.t?.let { append("<time>").append(iso.format(Instant.ofEpochMilli(it))).append("</time>") }
                if (p.hr != null || p.cad != null || p.power != null) {
                    append("<extensions>")
                    p.power?.let { append("<power>").append(it.toInt()).append("</power>") }
                    if (p.hr != null || p.cad != null) {
                        append("<gpxtpx:TrackPointExtension>")
                        p.hr?.let { append("<gpxtpx:hr>").append(it.toInt()).append("</gpxtpx:hr>") }
                        p.cad?.let { append("<gpxtpx:cad>").append(it.toInt()).append("</gpxtpx:cad>") }
                        append("</gpxtpx:TrackPointExtension>")
                    }
                    append("</extensions>")
                }
                append("</trkpt>\n")
            }
            append("    </trkseg>\n")
        }
        append("  </trk>\n</gpx>\n")
    }
}

/**
 * Lecteur minimal du format FIT (Garmin) : messages « record » (position, altitude, pouls, heure)
 * et « session » (sport). Spécification publique du SDK FIT.
 */
object Fit {
    private const val FIT_EPOCH = 631_065_600L // 31/12/1989 00:00 UTC

    private class Def(val global: Int, val big: Boolean, val fields: List<Triple<Int, Int, Int>>, val devSize: Int)

    fun parse(bytes: ByteArray): ParsedTrack {
        val headerSize = bytes[0].toInt() and 0xFF
        val dataSize = ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val end = (headerSize + dataSize).coerceAtMost(bytes.size)
        val defs = HashMap<Int, Def>()
        val points = mutableListOf<GeoPoint>()
        var sport: Sport? = null
        var lastTs = 0L
        var pos = headerSize
        fun u8(i: Int) = bytes[i].toInt() and 0xFF
        while (pos < end) {
            val h = u8(pos); pos++
            if (h and 0x80 != 0) {
                // En-tête compressé : message de données avec un décalage de temps
                val local = (h shr 5) and 0x03
                val offset = h and 0x1F
                val ts = (lastTs and 0x1F.inv().toLong()) + offset + if (offset < (lastTs and 0x1F)) 0x20 else 0
                lastTs = ts
                val d = defs[local] ?: throw GeoFileException("Fichier FIT abîmé.")
                pos = readData(bytes, pos, d, ts) { p, s -> if (p != null) points += p; if (s != null) sport = s }
                continue
            }
            val local = h and 0x0F
            if (h and 0x40 != 0) {
                val dev = h and 0x20 != 0
                pos++ // réservé
                val big = u8(pos) == 1; pos++
                val global = if (big) (u8(pos) shl 8) or u8(pos + 1) else u8(pos) or (u8(pos + 1) shl 8); pos += 2
                val n = u8(pos); pos++
                val fields = (0 until n).map { val f = Triple(u8(pos), u8(pos + 1), u8(pos + 2)); pos += 3; f }
                var devSize = 0
                if (dev) { val nd = u8(pos); pos++; repeat(nd) { devSize += u8(pos + 1); pos += 3 } }
                defs[local] = Def(global, big, fields, devSize)
            } else {
                val d = defs[local] ?: throw GeoFileException("Fichier FIT abîmé.")
                pos = readData(bytes, pos, d, null) { p, s -> if (p != null) points += p; if (s != null) sport = s }
                points.lastOrNull()?.t?.let { lastTs = it / 1000 - FIT_EPOCH }
            }
        }
        return ParsedTrack(null, points, sport)
    }

    /** Lit un message ; renvoie la position suivante. */
    private inline fun readData(b: ByteArray, start: Int, d: Def, compressedTs: Long?, emit: (GeoPoint?, Sport?) -> Unit): Int {
        var pos = start
        val bb = ByteBuffer.wrap(b).order(if (d.big) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN)
        var lat: Int? = null; var lon: Int? = null; var alt: Double? = null; var hr: Double? = null; var ts: Long? = compressedTs
        var cad: Double? = null; var pow: Double? = null
        var sportCode: Int? = null
        for ((num, size, _) in d.fields) {
            if (pos + size > b.size) return b.size
            if (d.global == 20) when (num) {
                253 -> if (size == 4) bb.getInt(pos).toLong().and(0xFFFFFFFFL).takeIf { it != 0xFFFFFFFFL }?.let { ts = it }
                0 -> if (size == 4) bb.getInt(pos).takeIf { it != 0x7FFFFFFF }?.let { lat = it }
                1 -> if (size == 4) bb.getInt(pos).takeIf { it != 0x7FFFFFFF }?.let { lon = it }
                2 -> if (size == 2 && alt == null) (bb.getShort(pos).toInt() and 0xFFFF).takeIf { it != 0xFFFF }?.let { alt = it / 5.0 - 500 }
                78 -> if (size == 4) bb.getInt(pos).toLong().and(0xFFFFFFFFL).takeIf { it != 0xFFFFFFFFL }?.let { alt = it / 5.0 - 500 }
                3 -> if (size == 1) (b[pos].toInt() and 0xFF).takeIf { it != 0xFF }?.let { hr = it.toDouble() }
                4 -> if (size == 1) (b[pos].toInt() and 0xFF).takeIf { it != 0xFF }?.let { cad = it.toDouble() }
                7 -> if (size == 2) (bb.getShort(pos).toInt() and 0xFFFF).takeIf { it != 0xFFFF }?.let { pow = it.toDouble() }
            } else if (d.global == 18 && num == 5 && size == 1) sportCode = b[pos].toInt() and 0xFF
            pos += size
        }
        pos += d.devSize
        val semi = 180.0 / 2147483648.0
        val point = if (d.global == 20 && lat != null && lon != null)
            GeoPoint(lat!! * semi, lon!! * semi, alt, ts?.let { (it + FIT_EPOCH) * 1000 }, hr, 0, cad, pow) else null
        val sport = when (sportCode) {
            1 -> Sport.RUNNING; 2 -> Sport.CYCLING; 5 -> Sport.SWIMMING; 11 -> Sport.WALKING; 17 -> Sport.HIKING
            13 -> Sport.SKIING; 15 -> Sport.ROWING; 30 -> Sport.ROLLER; 41 -> Sport.KAYAK; else -> null
        }
        emit(point, sport)
        return pos
    }
}
