package app.monivie.transfer

import android.content.Context
import androidx.core.content.edit
import app.monivie.MonivieApp
import java.io.File

/** Après la reprise par Moni-sport : effacer, si on le veut, les traces GPS gardées dans Moni-vie (les séances restent). */
object TransferCleanup {
    private fun prefs(c: Context) = c.getSharedPreferences("transfert", Context.MODE_PRIVATE)
    fun markTaken(c: Context) = prefs(c).edit(commit = true) { putBoolean("repris", true) }
    /** Moni-sport a repris les sorties et il reste des traces ici. */
    fun shouldOffer(c: Context): Boolean {
        if (!prefs(c).getBoolean("repris", false) || prefs(c).getBoolean("decide", false)) return false
        val db = (c.applicationContext as MonivieApp).db
        return db.workouts(0, Long.MAX_VALUE).any { it.trackId != null } || db.routes().isNotEmpty()
    }
    fun keep(c: Context) = prefs(c).edit { putBoolean("decide", true) }

    /** Garde les séances (calories, durée…), retire leurs traces, les parcours et la carte Explorer. */
    fun erase(c: Context) {
        val app = c.applicationContext as MonivieApp
        val withTrack = app.db.workouts(0, Long.MAX_VALUE).filter { it.trackId != null }
        withTrack.forEach { app.db.deleteTrack(it.trackId!!) }
        app.db.putWorkouts(withTrack.map { it.copy(trackId = null) })
        app.db.routes().forEach { app.db.deleteRoute(it.id) }
        File(c.filesDir, "explorer.json").delete()
        c.getSharedPreferences("podium", Context.MODE_PRIVATE).edit(commit = true) { clear() }
        c.getSharedPreferences("capteurs", Context.MODE_PRIVATE).edit(commit = true) { clear() }
        prefs(c).edit(commit = true) { putBoolean("decide", true) }
        app.repo.changed()
    }
}
