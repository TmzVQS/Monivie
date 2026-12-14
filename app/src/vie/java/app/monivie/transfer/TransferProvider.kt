package app.monivie.transfer

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import app.monivie.MonivieApp
import app.monivie.data.SecretBox
import app.monivie.data.Transfer
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Moni-vie → Moni-sport : sorties GPS, parcours, carte Explorer, classement, capteurs et profil.
 * Lisible seulement par une appli signée avec la même clé (voir [Transfer.PERMISSION]).
 */
class TransferProvider : ContentProvider() {
    override fun onCreate() = true

    private fun app() = context!!.applicationContext as MonivieApp
    private fun check() {
        context!!.enforceCallingPermission(Transfer.PERMISSION, "Réservé à Moni-sport")
        // Moni-vie démarrée par cet appel : attendre que la base soit ouverte
        check(MonivieApp.ready.await(20, java.util.concurrent.TimeUnit.SECONDS)) { "Moni-vie ne répond pas" }
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        check()
        if (method != Transfer.COUNT) return null
        val db = app().db
        return Bundle().apply {
            putInt("sorties", db.workouts(0, Long.MAX_VALUE).count { it.trackId != null })
            putInt("parcours", db.routes().size)
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        check()
        require(mode == "r" && uri.lastPathSegment == Transfer.FILE) { "Lecture seule" }
        val c = context!!
        val out = File(c.cacheDir, "transfert/" + Transfer.FILE).apply { parentFile?.mkdirs(); delete() }
        val tmp = File(c.cacheDir, "transfert/base.tmp")
        try {
            app().db.exportTo(tmp)
            ZipOutputStream(out.outputStream().buffered()).use { z ->
                fun put(name: String, bytes: ByteArray) { z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() }
                put("monivie.db", tmp.readBytes())
                put("podium.json", prefsJson(c, "podium") { k, v -> if (k == "jeton") "jeton_clair" to SecretBox.open(v as String) else k to v }.toByteArray())
                put("capteurs.json", prefsJson(c, "capteurs") { k, v -> k to v }.toByteArray())
                val p = app().prefs
                put("profil.json", JSONObject().put("naissance", p.birthDate?.toString()).put("sexe", p.sex).put("taille", p.heightCm).toString().toByteArray())
                File(c.filesDir, "explorer.json").takeIf { it.exists() }?.let { put("explorer.json", it.readBytes()) }
            }
        } finally { tmp.delete() }
        TransferCleanup.markTaken(c)
        return ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    /** Réglages d'un fichier de préférences, en JSON typé. */
    private fun prefsJson(c: Context, name: String, map: (String, Any) -> Pair<String, Any?>): String {
        val o = JSONObject()
        for ((k0, v0) in c.getSharedPreferences(name, Context.MODE_PRIVATE).all) {
            if (v0 == null) continue
            val (k, v) = map(k0, v0)
            if (v == null) continue
            val t = when (v) { is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is String -> "s"; else -> continue }
            o.put(k, JSONObject().put("t", t).put("v", v))
        }
        return o.toString()
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String = "application/zip"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
