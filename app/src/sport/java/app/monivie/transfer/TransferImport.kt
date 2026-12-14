package app.monivie.transfer

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import app.monivie.Edition
import app.monivie.MonivieApp
import app.monivie.data.Db
import app.monivie.data.SecretBox
import app.monivie.data.Transfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipInputStream

/** Moni-sport reprend les sorties GPS déjà enregistrées dans Moni-vie (une fois ; rien n'est effacé dans Moni-vie). */
object TransferImport {
    data class Count(val workouts: Int, val routes: Int) { val empty get() = workouts == 0 && routes == 0 }

    private fun prefs(c: Context) = c.getSharedPreferences("transfert", Context.MODE_PRIVATE)
    fun done(c: Context) = prefs(c).getBoolean("fait", false)
    fun dismiss(c: Context) = prefs(c).edit { putBoolean("fait", true) }

    private fun uri(path: String = "") = Uri.parse("content://" + Transfer.authority(Edition.partnerId) + "/" + path)

    /** Ce que Moni-vie peut donner (null : Moni-vie absente, trop ancienne, ou d'une autre signature). */
    fun count(c: Context): Count? = runCatching {
        c.contentResolver.call(uri(), Transfer.COUNT, null, null)?.let { Count(it.getInt("sorties"), it.getInt("parcours")) }
    }.getOrNull()

    /** Reprend tout ; renvoie le nombre de sorties et de parcours ajoutés. */
    suspend fun run(c: Context): Count = withContext(Dispatchers.IO) {
        val app = c.applicationContext as MonivieApp
        val files = HashMap<String, ByteArray>()
        c.contentResolver.openInputStream(uri(Transfer.FILE))?.use { raw ->
            ZipInputStream(raw.buffered()).use { z -> while (true) { val e = z.nextEntry ?: break; files[e.name] = z.readBytes() } }
        } ?: error("Moni-vie n'a rien renvoyé")
        val base = files["monivie.db"] ?: error("Sauvegarde de Moni-vie incomplète")
        val name = "transfert-monivie.db"
        c.deleteDatabase(name)
        c.getDatabasePath(name).apply { parentFile?.mkdirs() }.writeBytes(base)
        var nw = 0; var nr = 0
        try {
            val from = Db(c, name)
            try {
                // Sorties avec trace (enregistrées, importées, Apple Watch) : séance et points
                val known = app.db.workouts(0, Long.MAX_VALUE).map { it.id }.toSet()
                val withTrack = from.workouts(0, Long.MAX_VALUE).filter { it.trackId != null && it.id !in known }
                for (w in withTrack) {
                    val pts = from.track(w.trackId!!)
                    if (pts.size >= 2) app.db.putTrack(w.trackId, pts)
                }
                app.db.putWorkouts(withTrack)
                nw = withTrack.size
                val mine = app.db.routes().map { it.id }.toSet()
                for (r in from.routes()) if (r.id !in mine) { app.db.putRoute(r, from.routePoints(r.id)); nr++ }
            } finally { from.close() }
        } finally { c.deleteDatabase(name) }
        // Carte Explorer, classement, capteurs : seulement s'il n'y a encore rien ici
        files["explorer.json"]?.let { b -> File(c.filesDir, "explorer.json").takeIf { !it.exists() }?.writeBytes(b) }
        restorePrefs(c, "podium", files["podium.json"]) { k, v -> if (k == "jeton_clair") "jeton" to SecretBox.seal(v as String) else k to v }
        restorePrefs(c, "capteurs", files["capteurs.json"]) { k, v -> k to v }
        files["profil.json"]?.let { b ->
            val o = JSONObject(String(b))
            val p = app.prefs
            if (p.birthDate == null) o.optString("naissance").takeIf { it.isNotBlank() && it != "null" }?.let { s -> runCatching { p.birthDate = LocalDate.parse(s) } }
            if (p.sex.isBlank()) o.optString("sexe").takeIf { it.isNotBlank() }?.let { p.sex = it }
            if (p.heightCm <= 0) o.optDouble("taille").takeIf { !it.isNaN() && it > 0 }?.let { p.heightCm = it }
        }
        dismiss(c)
        app.repo.changed()
        Count(nw, nr)
    }

    private fun restorePrefs(c: Context, name: String, json: ByteArray?, map: (String, Any) -> Pair<String, Any?>) {
        json ?: return
        val sp = c.getSharedPreferences(name, Context.MODE_PRIVATE)
        if (sp.all.isNotEmpty()) return
        val o = JSONObject(String(json))
        sp.edit(commit = true) {
            for (k0 in o.keys()) {
                val e = o.getJSONObject(k0)
                val v0: Any = when (e.getString("t")) { "b" -> e.getBoolean("v"); "i" -> e.getInt("v"); "l" -> e.getLong("v"); "f" -> e.getDouble("v").toFloat(); else -> e.getString("v") }
                val (k, v) = map(k0, v0)
                when (v) { is Boolean -> putBoolean(k, v); is Int -> putInt(k, v); is Long -> putLong(k, v); is Float -> putFloat(k, v); is String -> putString(k, v) }
            }
        }
    }
}
