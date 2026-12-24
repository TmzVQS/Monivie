package app.monivie.geo

import app.monivie.data.Sport
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * L'archive que Strava donne à qui la demande (Paramètres › Mon compte › Télécharger ou supprimer
 * votre compte › Demander votre archive) : un .zip avec activities.csv (une ligne par sortie : date,
 * nom, sport, durée, distance, fichier) et le dossier activities/ (GPX, TCX ou FIT, souvent en .gz).
 * Tout est lu ici, sur le téléphone, sans compte Strava ni réseau.
 */
object StravaArchive {

    data class Row(
        val id: String,
        val start: Instant?,
        val name: String?,
        val type: String?,
        val elapsedSeconds: Double?,
        val distanceM: Double?,
        /** Chemin du fichier dans l'archive (activities/123.gpx.gz), ou null pour une sortie sans trace. */
        val file: String?,
    )

    /** CSV à la RFC 4180 : champs entre guillemets, virgules et retours à la ligne dedans, "" pour un guillemet. */
    fun csv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val f = StringBuilder()
        var quoted = false
        var i = 0
        val s = text.removePrefix("\uFEFF")
        while (i < s.length) {
            val ch = s[i]
            if (quoted) {
                if (ch == '"') { if (i + 1 < s.length && s[i + 1] == '"') { f.append('"'); i++ } else quoted = false }
                else f.append(ch)
            } else when (ch) {
                '"' -> quoted = true
                ',' -> { row += f.toString(); f.clear() }
                '\r' -> Unit
                '\n' -> { row += f.toString(); f.clear(); rows += row; row = ArrayList() }
                else -> f.append(ch)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row += f.toString(); rows += row }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    private val DATE = DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm:ss a", Locale.ENGLISH)

    /** « Jan 5, 2024, 7:12:03 AM » (heure UTC, comme Strava l'écrit), ou une date ISO. */
    fun date(s: String?): Instant? {
        val t = s?.trim()?.replace('\u202F', ' ')?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { LocalDateTime.parse(t, DATE).toInstant(ZoneOffset.UTC) }.getOrNull()
            ?: runCatching { Instant.parse(t) }.getOrNull()
            ?: runCatching { LocalDateTime.parse(t.replace(' ', 'T')).toInstant(ZoneOffset.UTC) }.getOrNull()
    }

    /** Les sorties de activities.csv. */
    fun rows(text: String): List<Row> {
        val all = csv(text)
        val head = all.firstOrNull() ?: return emptyList()
        fun col(name: String) = head.indexOfFirst { it.trim().equals(name, ignoreCase = true) }
        val id = col("Activity ID"); val date = col("Activity Date"); val name = col("Activity Name"); val type = col("Activity Type")
        val elapsed = col("Elapsed Time"); val file = col("Filename")
        // « Distance » vient deux fois : en km d'abord, puis en mètres plus loin (exports récents)
        val dists = head.indices.filter { head[it].trim().equals("Distance", ignoreCase = true) }
        if (id < 0 || date < 0) return emptyList()
        return all.drop(1).mapNotNull { r ->
            fun get(i: Int) = r.getOrNull(i)?.trim()?.takeIf { i >= 0 && it.isNotEmpty() }
            val meters = if (dists.size >= 2) get(dists[1])?.replace(",", "")?.toDoubleOrNull()
                else get(dists.firstOrNull() ?: -1)?.replace(",", "")?.toDoubleOrNull()?.times(1000)
            Row(get(id) ?: return@mapNotNull null, date(get(date)), get(name), get(type),
                get(elapsed)?.replace(",", "")?.toDoubleOrNull(), meters, get(file))
        }
    }

    /** Le sport Moni-sport d'un « Activity Type » de Strava (en anglais ou en français). */
    fun sport(type: String?): Sport {
        val t = type?.lowercase()?.trim().orEmpty()
        return when {
            t.isEmpty() -> Sport.OTHER
            "virtual ride" in t || "virtualride" in t || "home trainer" in t -> Sport.INDOOR_CYCLING
            "virtual run" in t || "virtualrun" in t || "treadmill" in t || "tapis" in t -> Sport.TREADMILL
            "weight" in t || "muscu" in t -> Sport.STRENGTH
            "crossfit" in t || "hiit" in t || "high intensity" in t -> Sport.HIIT
            "yoga" in t -> Sport.YOGA
            "pilates" in t -> Sport.PILATES
            "elliptical" in t || "elliptique" in t -> Sport.ELLIPTICAL
            "climb" in t || "escalade" in t -> Sport.CLIMBING
            "soccer" in t || "football" in t -> Sport.FOOTBALL
            "basket" in t -> Sport.BASKETBALL
            "badminton" in t -> Sport.BADMINTON
            "tennis" in t || "squash" in t || "padel" in t -> Sport.TENNIS
            "danc" in t || "danse" in t -> Sport.DANCING
            "boxing" in t || "boxe" in t || "martial" in t -> Sport.BOXING
            "inline" in t || "roller" in t -> Sport.ROLLER
            "ice skate" in t || "iceskate" in t -> Sport.OTHER
            "snowboard" in t || "snowshoe" in t -> Sport.SKIING
            "stand up" in t || "sup" == t || "canoe" in t || "kayak" in t -> Sport.KAYAK
            "gravel" in t || "e-bike" in t || "ebike" in t || "velomobile" in t || "handcycle" in t -> Sport.CYCLING
            else -> GeoFiles.sportOf(t) ?: Sport.OTHER
        }
    }

    /** Le contenu d'un fichier de l'archive, décompressé s'il finit par .gz. */
    fun decode(name: String, bytes: ByteArray): ByteArray =
        if (name.lowercase().endsWith(".gz") || (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()))
            GZIPInputStream(bytes.inputStream()).use { it.readLimited(80_000_000) } else bytes

    /** Lit l'entrée en cours, sans dépasser [max] octets (une archive piégée ne remplit pas la mémoire). */
    fun InputStream.readLimited(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw GeoFileException("Fichier trop gros dans l'archive.")
        }
        return out.toByteArray()
    }

    /** activities.csv, lu en parcourant l'archive (null si absent : ce n'est pas une archive Strava). */
    fun findCsv(zip: InputStream): String? {
        ZipInputStream(zip.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: return null
                val n = e.name.replace('\\', '/')
                if (!e.isDirectory && (n == "activities.csv" || n.endsWith("/activities.csv")) && n.count { it == '/' } <= 1)
                    return String(z.readLimited(50_000_000), Charsets.UTF_8)
            }
        }
    }

    /** Chaque fichier de sortie du dossier activities/ : son chemin dans l'archive et son contenu décompressé. */
    inline fun eachActivityFile(zip: InputStream, onFile: (String, ByteArray) -> Unit) {
        ZipInputStream(zip.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val n = e.name.replace('\\', '/')
                if (e.isDirectory || !n.substringBeforeLast('/', "").endsWith("activities")) continue
                val lower = n.lowercase()
                if (!listOf(".gpx", ".tcx", ".fit", ".gpx.gz", ".tcx.gz", ".fit.gz").any { lower.endsWith(it) }) continue
                val bytes = runCatching { decode(n, z.readLimited(80_000_000)) }.getOrNull() ?: continue
                onFile(n.substringAfter("activities/").let { "activities/$it" }, bytes)
            }
        }
    }
}
