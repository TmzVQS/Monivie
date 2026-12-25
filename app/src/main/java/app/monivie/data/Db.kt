package app.monivie.data

import app.monivie.Edition
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Base locale (sur le téléphone uniquement) :
 * - `daily` : une valeur par mesure, jour et source ;
 * - `samples` : les mesures ponctuelles horodatées (pesées, tensions…), pour le détail et le rapport ;
 * - `workouts` : les séances de sport.
 */
class Db(context: Context, name: String? = "monivie.db") : SQLiteOpenHelper(context, name, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) = createSchema(db)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createWorkouts(db)
        else if (oldVersion < 3) {
            db.execSQL("ALTER TABLE workouts ADD COLUMN ascent REAL")
            db.execSQL("ALTER TABLE workouts ADD COLUMN track TEXT")
        }
        if (oldVersion < 3) createGeo(db)
        if (oldVersion in 3..3) {
            db.execSQL("ALTER TABLE track_points ADD COLUMN cad REAL")
            db.execSQL("ALTER TABLE track_points ADD COLUMN pow REAL")
        }
        // Avant la version 2, la table des séances vient d'être créée avec toutes ses colonnes
        if (oldVersion in 2..4) db.execSQL("ALTER TABLE workouts ADD COLUMN extra TEXT")
        if (oldVersion < 6) createKv(db)
    }

    // ------------------------------------------------------------------ Sauvegarde

    /** Copie complète de la base dans un fichier SQLite à part (contenu d'une sauvegarde). */
    fun exportTo(dest: File) {
        dest.delete()
        SQLiteDatabase.openOrCreateDatabase(dest, null).use { out ->
            createSchema(out)
            out.version = VERSION
            val src = readableDatabase
            out.transaction {
                for (t in TABLES) src.rawQuery("SELECT * FROM $t", null).use { c ->
                    val cv = ContentValues()
                    while (c.moveToNext()) {
                        cv.clear()
                        for (i in 0 until c.columnCount) when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> cv.putNull(c.getColumnName(i))
                            Cursor.FIELD_TYPE_INTEGER -> cv.put(c.getColumnName(i), c.getLong(i))
                            Cursor.FIELD_TYPE_FLOAT -> cv.put(c.getColumnName(i), c.getDouble(i))
                            else -> cv.put(c.getColumnName(i), c.getString(i))
                        }
                        out.insert(t, null, cv)
                    }
                }
            }
        }
    }

    /**
     * Remplace toutes les données par celles d'une sauvegarde. [renameSource] change la source de
     * chaque ligne (les données Health Connect de l'ancien téléphone deviennent une source à part).
     * Renvoie le nombre de lignes reprises.
     */
    fun restoreFrom(src: File, renameSource: (String) -> String): Int {
        var n = 0
        SQLiteDatabase.openDatabase(src.path, null, SQLiteDatabase.OPEN_READONLY).use { inp ->
            val tables = inp.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                buildSet { while (c.moveToNext()) add(c.getString(0)) }
            }
            if ("daily" !in tables) throw IllegalArgumentException("La sauvegarde ne contient pas de données ${Edition.name}.")
            writableDatabase.transaction {
                for (t in TABLES) delete(t, null, null)
                for (t in TABLES) if (t in tables) inp.rawQuery("SELECT * FROM $t", null).use { c ->
                    val cv = ContentValues()
                    while (c.moveToNext()) {
                        cv.clear()
                        for (i in 0 until c.columnCount) {
                            val col = c.getColumnName(i)
                            when (c.getType(i)) {
                                Cursor.FIELD_TYPE_NULL -> cv.putNull(col)
                                Cursor.FIELD_TYPE_INTEGER -> cv.put(col, c.getLong(i))
                                Cursor.FIELD_TYPE_FLOAT -> cv.put(col, c.getDouble(i))
                                else -> cv.put(col, if (col == "source") renameSource(c.getString(i)) else c.getString(i))
                            }
                        }
                        insertWithOnConflict(t, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                        n++
                    }
                }
            }
        }
        return n
    }

    companion object {
        const val VERSION = 6

        /**
         * Horloge d'appareil repartie de zéro (1970 : Unix, 2001 : Apple), qui avance ensuite quelques jours :
         * une mesure de ces deux mois n'a pas de vraie date, elle est gardée mais ignorée.
         */
        private const val DATED = "day NOT LIKE '1970-01-%' AND day NOT LIKE '2001-01-%'"
        private const val MONTH_MS = 31L * 86_400_000
        private const val APPLE_ZERO_MS = 978_307_200_000L
        private const val DATED_TIME = "time NOT BETWEEN 0 AND $MONTH_MS AND time NOT BETWEEN $APPLE_ZERO_MS AND ${APPLE_ZERO_MS + MONTH_MS}"

        /** Moyenne par jour de mesures ponctuelles (une valeur par mesure, jour et source). */
        fun dailyFromSamples(samples: Collection<Sample>, zone: ZoneId = ZoneId.systemDefault()): List<Daily> =
            samples.groupBy { Triple(it.metric, Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate(), it.source) }
                .map { (k, v) -> Daily(k.first, k.second, k.third, v.map { it.value }.average()) }
        private val TABLES = listOf("daily", "samples", "workouts", "track_points", "routes", "route_points", "sport_kv")

        fun createSchema(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE daily (metric TEXT NOT NULL, day TEXT NOT NULL, source TEXT NOT NULL, value REAL NOT NULL, " +
                    "PRIMARY KEY (metric, day, source))"
            )
            db.execSQL(
                "CREATE TABLE samples (metric TEXT NOT NULL, time INTEGER NOT NULL, source TEXT NOT NULL, value REAL NOT NULL, " +
                    "PRIMARY KEY (metric, time, source))"
            )
            db.execSQL("CREATE INDEX samples_time ON samples (time)")
            db.execSQL("CREATE INDEX daily_day ON daily (day)")
            createWorkouts(db)
            createGeo(db)
            createKv(db)
        }

        /** Données du sport rangées en JSON : objectifs, matériel, segments, tours d'une sortie… (sauvegardées avec le reste). */
        private fun createKv(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS sport_kv (k TEXT PRIMARY KEY, v TEXT NOT NULL)")
        }

        /** Traces GPS des séances, parcours enregistrés (importés, OpenStreetMap, tirés d'une séance). */
        private fun createGeo(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS track_points (track TEXT NOT NULL, i INTEGER NOT NULL, seg INTEGER NOT NULL DEFAULT 0, " +
                    "t INTEGER, lat REAL NOT NULL, lon REAL NOT NULL, ele REAL, hr REAL, cad REAL, pow REAL, PRIMARY KEY (track, i))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS routes (id TEXT PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL, origin TEXT NOT NULL, " +
                    "created INTEGER NOT NULL, distance REAL NOT NULL, ascent REAL, descent REAL, url TEXT, note TEXT)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS route_points (route TEXT NOT NULL, i INTEGER NOT NULL, seg INTEGER NOT NULL DEFAULT 0, " +
                    "lat REAL NOT NULL, lon REAL NOT NULL, ele REAL, PRIMARY KEY (route, i))"
            )
        }

        private fun createWorkouts(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS workouts (id TEXT PRIMARY KEY, source TEXT NOT NULL, sport TEXT NOT NULL, " +
                    "start INTEGER NOT NULL, end_time INTEGER NOT NULL, distance REAL, kcal REAL, avg_hr REAL, max_hr REAL, title TEXT, " +
                    "ascent REAL, track TEXT, extra TEXT)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS workouts_start ON workouts (start)")
        }
    }

    // ------------------------------------------------------------------ Données du sport (JSON)

    fun kv(key: String): String? = readableDatabase.rawQuery("SELECT v FROM sport_kv WHERE k = ?", arrayOf(key)).use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }

    /** Toutes les valeurs dont la clé commence par [prefix] (clé → JSON). */
    fun kvPrefix(prefix: String): Map<String, String> =
        readableDatabase.rawQuery("SELECT k, v FROM sport_kv WHERE k >= ? AND k < ?", arrayOf(prefix, prefix + "\uFFFF")).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
        }

    fun putKv(key: String, value: String?) {
        if (value == null) writableDatabase.delete("sport_kv", "k = ?", arrayOf(key))
        else writableDatabase.insertWithOnConflict("sport_kv", null, ContentValues().apply { put("k", key); put("v", value) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ------------------------------------------------------------------ Séances

    fun putWorkouts(list: List<Workout>) {
        if (list.isEmpty()) return
        // Séances déjà en base à l'identique : rien à réécrire
        val known = workouts(list.minOf { it.start.toEpochMilli() }, list.maxOf { it.start.toEpochMilli() } + 1).associateBy { it.id }
        val fresh = list.filter { w ->
            known[w.id] != w.copy(start = Instant.ofEpochMilli(w.start.toEpochMilli()), end = Instant.ofEpochMilli(w.end.toEpochMilli()))
        }
        if (fresh.isEmpty()) return
        writableDatabase.transaction {
            for (w in fresh) insertWithOnConflict("workouts", null, ContentValues().apply {
                put("id", w.id); put("source", w.source); put("sport", w.sport.key)
                put("start", w.start.toEpochMilli()); put("end_time", w.end.toEpochMilli())
                put("distance", w.distanceM); put("kcal", w.activeKcal); put("avg_hr", w.avgHr); put("max_hr", w.maxHr); put("title", w.title)
                put("ascent", w.ascentM); put("track", w.trackId); put("extra", WorkoutExtra.encode(w.extras))
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    /** Séances commencées entre [fromMs] et [toMs] (exclu), toutes sources. */
    fun workouts(fromMs: Long, toMs: Long): List<Workout> {
        val out = mutableListOf<Workout>()
        readableDatabase.rawQuery(
            "SELECT id, source, sport, start, end_time, distance, kcal, avg_hr, max_hr, title, ascent, track, extra FROM workouts WHERE start >= ? AND start < ? ORDER BY start DESC",
            arrayOf(fromMs.toString(), toMs.toString())
        ).use { c ->
            fun d(i: Int) = if (c.isNull(i)) null else c.getDouble(i)
            while (c.moveToNext()) out += Workout(
                c.getString(0), c.getString(1), Sport.of(c.getString(2)), Instant.ofEpochMilli(c.getLong(3)), Instant.ofEpochMilli(c.getLong(4)),
                d(5), d(6), d(7), d(8), if (c.isNull(9)) null else c.getString(9),
                ascentM = d(10), trackId = if (c.isNull(11)) null else c.getString(11),
                extras = WorkoutExtra.decode(if (c.isNull(12)) null else c.getString(12)),
            )
        }
        return out
    }

    fun deleteWorkouts(sourcePrefix: String, fromMs: Long = Long.MIN_VALUE, toMs: Long = Long.MAX_VALUE) {
        writableDatabase.delete("workouts", "(source = ? OR source LIKE ?) AND start >= ? AND start < ?",
            arrayOf(sourcePrefix, "$sourcePrefix:%", fromMs.toString(), toMs.toString()))
    }

    /** Remplace les séances d'une source sur une période, sans toucher à celles qui n'ont pas changé. */
    fun replaceWorkouts(sourcePrefix: String, fromMs: Long, toMs: Long, list: List<Workout>) {
        val keep = list.mapTo(HashSet()) { it.id }
        writableDatabase.transaction {
            workouts(fromMs, toMs).filter { (it.source == sourcePrefix || it.source.startsWith("$sourcePrefix:")) && it.id !in keep }
                .forEach { delete("workouts", "id = ?", arrayOf(it.id)) }
            putWorkouts(list)
        }
    }

    fun deleteWorkout(id: String) { writableDatabase.delete("workouts", "id = ?", arrayOf(id)) }

    fun workout(id: String): Workout? = readableDatabase.rawQuery(
        "SELECT start FROM workouts WHERE id = ? OR track = ? LIMIT 1", arrayOf(id, id)).use { c ->
        if (!c.moveToFirst()) null else workouts(c.getLong(0), c.getLong(0) + 1).firstOrNull { it.id == id || it.trackId == id }
    }

    // ------------------------------------------------------------------ Traces et parcours

    /** Remplace les points d'une trace. */
    fun putTrack(track: String, points: List<app.monivie.geo.GeoPoint>) {
        writableDatabase.transaction {
            delete("track_points", "track = ?", arrayOf(track))
            points.forEachIndexed { i, p -> insertTrackPoint(this, track, i, p) }
        }
    }

    /** Ajoute un point à la fin d'une trace (enregistrement en cours : rien n'est perdu si l'appli s'arrête). */
    fun appendTrackPoint(track: String, i: Int, p: app.monivie.geo.GeoPoint) = insertTrackPoint(writableDatabase, track, i, p)

    private fun insertTrackPoint(db: SQLiteDatabase, track: String, i: Int, p: app.monivie.geo.GeoPoint) {
        db.insertWithOnConflict("track_points", null, ContentValues().apply {
            put("track", track); put("i", i); put("seg", p.seg); put("t", p.t); put("lat", p.lat); put("lon", p.lon)
            put("ele", p.ele); put("hr", p.hr); put("cad", p.cad); put("pow", p.power)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun track(track: String): List<app.monivie.geo.GeoPoint> {
        val out = ArrayList<app.monivie.geo.GeoPoint>()
        readableDatabase.rawQuery("SELECT lat, lon, ele, t, hr, seg, cad, pow FROM track_points WHERE track = ? ORDER BY i", arrayOf(track)).use { c ->
            fun d(i: Int) = if (c.isNull(i)) null else c.getDouble(i)
            while (c.moveToNext()) out += app.monivie.geo.GeoPoint(c.getDouble(0), c.getDouble(1),
                d(2), if (c.isNull(3)) null else c.getLong(3), d(4), c.getInt(5), d(6), d(7))
        }
        return out
    }

    fun deleteTrack(track: String) { writableDatabase.delete("track_points", "track = ?", arrayOf(track)) }

    fun putRoute(r: app.monivie.geo.SavedRoute, points: List<app.monivie.geo.GeoPoint>) {
        writableDatabase.transaction {
            insertWithOnConflict("routes", null, ContentValues().apply {
                put("id", r.id); put("name", r.name); put("kind", r.kind.key); put("origin", r.origin); put("created", r.created)
                put("distance", r.distanceM); put("ascent", r.ascentM); put("descent", r.descentM); put("url", r.url); put("note", r.note)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            delete("route_points", "route = ?", arrayOf(r.id))
            points.forEachIndexed { i, p ->
                insert("route_points", null, ContentValues().apply {
                    put("route", r.id); put("i", i); put("seg", p.seg); put("lat", p.lat); put("lon", p.lon); put("ele", p.ele)
                })
            }
        }
    }

    fun renameRoute(id: String, name: String) {
        writableDatabase.update("routes", ContentValues().apply { put("name", name) }, "id = ?", arrayOf(id))
    }

    fun routes(): List<app.monivie.geo.SavedRoute> {
        val out = mutableListOf<app.monivie.geo.SavedRoute>()
        readableDatabase.rawQuery("SELECT id, name, kind, origin, created, distance, ascent, descent, url, note FROM routes ORDER BY created DESC", null).use { c ->
            fun d(i: Int) = if (c.isNull(i)) null else c.getDouble(i)
            fun s(i: Int) = if (c.isNull(i)) null else c.getString(i)
            while (c.moveToNext()) out += app.monivie.geo.SavedRoute(c.getString(0), c.getString(1), app.monivie.geo.RouteKind.of(c.getString(2)),
                c.getString(3), c.getLong(4), c.getDouble(5), d(6), d(7), s(8), s(9))
        }
        return out
    }

    fun route(id: String): app.monivie.geo.SavedRoute? = routes().firstOrNull { it.id == id }

    fun routePoints(id: String): List<app.monivie.geo.GeoPoint> {
        val out = ArrayList<app.monivie.geo.GeoPoint>()
        readableDatabase.rawQuery("SELECT lat, lon, ele, seg FROM route_points WHERE route = ? ORDER BY i", arrayOf(id)).use { c ->
            while (c.moveToNext()) out += app.monivie.geo.GeoPoint(c.getDouble(0), c.getDouble(1), if (c.isNull(2)) null else c.getDouble(2), seg = c.getInt(3))
        }
        return out
    }

    fun deleteRoute(id: String) {
        writableDatabase.transaction {
            delete("routes", "id = ?", arrayOf(id)); delete("route_points", "route = ?", arrayOf(id))
        }
    }

    data class Daily(val metric: Metric, val day: LocalDate, val source: String, val value: Double)

    /** Écrit des valeurs journalières (remplace celles de la même source). */
    fun putDaily(values: Collection<Daily>) {
        if (values.isEmpty()) return
        writableDatabase.transaction {
            compileStatement(upsert("daily", "day")).use { st ->
                values.forEach { d ->
                    if (!d.value.isFinite()) return@forEach
                    st.bindString(1, d.metric.key); st.bindString(2, d.day.toString()); st.bindString(3, d.source); st.bindDouble(4, d.value)
                    st.execute()
                }
            }
        }
    }

    /** Écrit des mesures ponctuelles (remplace celles de la même source à la même heure). */
    fun putSamples(values: Collection<Sample>) {
        if (values.isEmpty()) return
        writableDatabase.transaction {
            compileStatement(upsert("samples", "time")).use { st ->
                values.forEach { s ->
                    if (!s.value.isFinite()) return@forEach
                    st.bindString(1, s.metric.key); st.bindLong(2, s.time); st.bindString(3, s.source); st.bindDouble(4, s.value)
                    st.execute()
                }
            }
        }
    }

    /** Écrit une valeur seulement si elle est nouvelle ou différente : une synchro sans nouveauté n'écrit rien sur le téléphone. */
    private fun upsert(table: String, at: String) = "INSERT OR REPLACE INTO $table (metric, $at, source, value) SELECT ?1, ?2, ?3, ?4 " +
        "WHERE NOT EXISTS (SELECT 1 FROM $table WHERE metric = ?1 AND $at = ?2 AND source = ?3 AND value = ?4)"

    /**
     * Remplace les données d'une source sur une période par celles qu'on vient de relire : seules les lignes disparues,
     * nouvelles ou modifiées sont touchées. [samples] nul : mesures ponctuelles laissées telles quelles.
     */
    fun replaceRange(sourcePrefix: String, from: LocalDate, to: LocalDate, daily: List<Daily>, samples: List<Sample>?,
                     metrics: Collection<Metric>? = null, zone: ZoneId = ZoneId.systemDefault()) {
        val metricClause = metrics?.joinToString(",", " AND metric IN (", ")") { "'${it.key}'" } ?: ""
        /** Lignes déjà en base sur la période ; celles qui ne sont plus dans [keep] sont effacées. */
        fun known(table: String, at: String, lo: String, hi: String, keep: Set<Triple<String, String, String>>): Map<Triple<String, String, String>, Double> {
            val old = HashMap<Triple<String, String, String>, Double>()
            readableDatabase.rawQuery("SELECT metric, $at, source, value FROM $table WHERE (source = ? OR source LIKE ?) AND $at >= ? AND $at <= ?$metricClause",
                arrayOf(sourcePrefix, "$sourcePrefix:%", lo, hi)).use { c ->
                while (c.moveToNext()) old[Triple(c.getString(0), c.getString(1), c.getString(2))] = c.getDouble(3)
            }
            old.keys.filter { it !in keep }.forEach { (m, t, src) -> writableDatabase.delete(table, "metric = ? AND $at = ? AND source = ?", arrayOf(m, t, src)) }
            return old
        }
        writableDatabase.transaction {
            val days = daily.filter { it.value.isFinite() }.associateBy { Triple(it.metric.key, it.day.toString(), it.source) }
            val oldDays = known("daily", "day", from.toString(), to.toString(), days.keys)
            putDaily(days.filter { (k, d) -> oldDays[k] != d.value }.values)
            if (samples != null) {
                val points = samples.filter { it.value.isFinite() }.associateBy { Triple(it.metric.key, it.time.toString(), it.source) }
                val oldPoints = known("samples", "time", from.atStartOfDay(zone).toInstant().toEpochMilli().toString(),
                    (to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1).toString(), points.keys)
                putSamples(points.filter { (k, p) -> oldPoints[k] != p.value }.values)
            }
        }
    }

    /** Empreinte des données (hors valeurs calculées, qui bougent d'elles-mêmes) : dit si une sauvegarde est à refaire. */
    fun fingerprint(): String {
        val crc = java.util.zip.CRC32()
        fun add(sql: String) = readableDatabase.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                for (i in 0 until c.columnCount) { crc.update((c.getString(i) ?: "-").toByteArray()); crc.update(31) }
            }
        }
        add("SELECT metric, day, source, value FROM daily WHERE source <> '${Sources.COMPUTED}' ORDER BY metric, day, source")
        add("SELECT metric, time, source, value FROM samples ORDER BY metric, time, source")
        add("SELECT * FROM workouts ORDER BY id")
        add("SELECT * FROM routes ORDER BY id")
        add("SELECT track, COUNT(*), MAX(t) FROM track_points GROUP BY track ORDER BY track")
        add("SELECT route, COUNT(*) FROM route_points GROUP BY route ORDER BY route")
        return crc.value.toString()
    }

    /** Efface les données d'une source sur une période (avant de les relire à jour). */
    fun deleteRange(sourcePrefix: String, from: LocalDate, to: LocalDate, metrics: Collection<Metric>? = null, zone: ZoneId = ZoneId.systemDefault()) {
        val fromMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val toMs = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val metricClause = metrics?.joinToString(",", " AND metric IN (", ")") { "'${it.key}'" } ?: ""
        writableDatabase.transaction {
            delete("daily", "(source = ? OR source LIKE ?) AND day >= ? AND day <= ?$metricClause",
                arrayOf(sourcePrefix, "$sourcePrefix:%", from.toString(), to.toString()))
            delete("samples", "(source = ? OR source LIKE ?) AND time >= ? AND time < ?$metricClause",
                arrayOf(sourcePrefix, "$sourcePrefix:%", fromMs.toString(), toMs.toString()))
        }
    }

    fun deleteSource(sourcePrefix: String) {
        writableDatabase.transaction {
            delete("daily", "source = ? OR source LIKE ?", arrayOf(sourcePrefix, "$sourcePrefix:%"))
            delete("samples", "source = ? OR source LIKE ?", arrayOf(sourcePrefix, "$sourcePrefix:%"))
            delete("workouts", "source = ? OR source LIKE ?", arrayOf(sourcePrefix, "$sourcePrefix:%"))
        }
    }

    /** Données d'une source à partir d'un jour (inclus) : journalières, ponctuelles et séances. */
    fun deleteSourceSince(source: String, day: LocalDate, zone: ZoneId) {
        val ms = day.atStartOfDay(zone).toInstant().toEpochMilli().toString()
        writableDatabase.transaction {
            delete("daily", "(source = ? OR source LIKE ?) AND day >= ?", arrayOf(source, "$source:%", day.toString()))
            delete("samples", "(source = ? OR source LIKE ?) AND time >= ?", arrayOf(source, "$source:%", ms))
            delete("workouts", "(source = ? OR source LIKE ?) AND start >= ?", arrayOf(source, "$source:%", ms))
        }
    }

    fun deleteAll() {
        writableDatabase.transaction {
            delete("daily", null, null)
            delete("samples", null, null)
            delete("workouts", null, null)
        }
    }

    /** Supprime une mesure ponctuelle et recalcule la moyenne du jour pour sa source. */
    fun deleteSample(sample: Sample, zone: ZoneId = ZoneId.systemDefault()) {
        writableDatabase.delete("samples", "metric = ? AND time = ? AND source = ?",
            arrayOf(sample.metric.key, sample.time.toString(), sample.source))
        val day = Instant.ofEpochMilli(sample.time).atZone(zone).toLocalDate()
        rebuildDaily(sample.metric, day, sample.source, zone)
    }

    /** Recalcule la valeur journalière d'une source à partir de ses mesures ponctuelles. */
    fun rebuildDaily(metric: Metric, day: LocalDate, source: String, zone: ZoneId = ZoneId.systemDefault()) {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val values = samples(metric, from, to).filter { it.source == source }.map { it.value }
        if (values.isEmpty()) {
            writableDatabase.delete("daily", "metric = ? AND day = ? AND source = ?", arrayOf(metric.key, day.toString(), source))
        } else {
            putDaily(listOf(Daily(metric, day, source, values.average())))
        }
    }

    /** Valeurs journalières d'une mesure : jour → (source → valeur). */
    fun daily(metric: Metric, from: LocalDate, to: LocalDate): Map<LocalDate, Map<String, Double>> {
        val out = sortedMapOf<LocalDate, MutableMap<String, Double>>()
        readableDatabase.rawQuery(
            "SELECT day, source, value FROM daily WHERE metric = ? AND day >= ? AND day <= ? AND $DATED",
            arrayOf(metric.key, from.toString(), to.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.getOrPut(LocalDate.parse(c.getString(0))) { mutableMapOf() }[c.getString(1)] = c.getDouble(2)
            }
        }
        return out
    }

    fun samples(metric: Metric, fromMs: Long, toMs: Long): List<Sample> {
        val out = mutableListOf<Sample>()
        readableDatabase.rawQuery(
            "SELECT time, source, value FROM samples WHERE metric = ? AND time >= ? AND time < ? AND $DATED_TIME ORDER BY time",
            arrayOf(metric.key, fromMs.toString(), toMs.toString())
        ).use { c ->
            while (c.moveToNext()) out += Sample(metric, c.getLong(0), c.getDouble(2), c.getString(1))
        }
        return out
    }

    /** Mesures ayant au moins une valeur. */
    fun metricsWithData(): Set<Metric> {
        val out = mutableSetOf<Metric>()
        readableDatabase.rawQuery("SELECT DISTINCT metric FROM daily", null).use { c ->
            while (c.moveToNext()) Metric.of(c.getString(0))?.let { out += it }
        }
        return out
    }

    /** Dernier jour où la mesure a une valeur, au plus tard [upTo]. */
    fun lastDay(metric: Metric, upTo: LocalDate): LocalDate? =
        readableDatabase.rawQuery(
            "SELECT MAX(day) FROM daily WHERE metric = ? AND day <= ? AND $DATED", arrayOf(metric.key, upTo.toString())
        ).use { c -> if (c.moveToFirst() && !c.isNull(0)) LocalDate.parse(c.getString(0)) else null }

    /** Premier jour avec des données (toutes mesures, hors valeurs calculées). */
    fun firstDay(): LocalDate? =
        readableDatabase.rawQuery("SELECT MIN(day) FROM daily WHERE source <> '${Sources.COMPUTED}' AND $DATED", null).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) LocalDate.parse(c.getString(0)) else null
        }

    /** Nombre de valeurs par source (écran « Données »). */
    /** Nombre de jours avec une valeur, par mesure, pour une source (« withings », ou « hc:com.withings… »). */
    fun daysByMetric(source: String): Map<Metric, Int> {
        val out = mutableMapOf<Metric, Int>()
        readableDatabase.rawQuery("SELECT metric, COUNT(DISTINCT day) FROM daily WHERE source = ? OR source LIKE ? GROUP BY metric",
            arrayOf(source, "$source:%")).use { c ->
            while (c.moveToNext()) Metric.of(c.getString(0))?.let { out[it] = c.getInt(1) }
        }
        return out
    }

    /** Par source : nombre de jours qui ont au moins une donnée, et premier jour. */
    data class SourceSpan(val days: Int, val first: LocalDate?)

    fun countsBySource(): Map<String, SourceSpan> {
        val days = mutableMapOf<String, MutableSet<String>>()
        readableDatabase.rawQuery("SELECT DISTINCT source, day FROM daily WHERE $DATED", null).use { c ->
            while (c.moveToNext()) days.getOrPut(c.getString(0).substringBefore(':')) { mutableSetOf() } += c.getString(1)
        }
        return days.mapValues { (_, d) -> SourceSpan(d.size, d.minOrNull()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) }
    }

    /** Toutes les valeurs journalières (export CSV). */
    fun allDaily(block: (Daily) -> Unit) {
        readableDatabase.rawQuery("SELECT metric, day, source, value FROM daily ORDER BY day, metric", null).use { c ->
            while (c.moveToNext()) {
                val m = Metric.of(c.getString(0)) ?: continue
                block(Daily(m, LocalDate.parse(c.getString(1)), c.getString(2), c.getDouble(3)))
            }
        }
    }

    fun allSamples(block: (Sample) -> Unit) {
        readableDatabase.rawQuery("SELECT metric, time, source, value FROM samples ORDER BY time, metric", null).use { c ->
            while (c.moveToNext()) {
                val m = Metric.of(c.getString(0)) ?: continue
                block(Sample(m, c.getLong(1), c.getDouble(3), c.getString(2)))
            }
        }
    }

    private inline fun SQLiteDatabase.transaction(block: SQLiteDatabase.() -> Unit) {
        beginTransaction()
        try {
            block()
            setTransactionSuccessful()
        } finally {
            endTransaction()
        }
    }

}
