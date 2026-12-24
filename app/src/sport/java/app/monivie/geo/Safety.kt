package app.monivie.geo

import app.monivie.data.Sport
import org.json.JSONObject
import java.util.Locale

/**
 * Sécurité pendant une sortie, sans serveur ni compte : un contact d'urgence, prévenu par SMS
 * (réseau téléphonique, pas besoin d'internet) si l'on reste immobile trop longtemps sans répondre.
 */
object Safety {

    data class Settings(val enabled: Boolean = false, val name: String = "", val phone: String = "", val minutes: Int = 10,
                        /** Balise : position envoyée au contact par SMS au départ puis toutes les [beacon] minutes (0 : non). */
                        val beacon: Int = 0) {
        val ready get() = enabled && phone.count { it.isDigit() } >= 6
    }

    fun toJson(s: Settings): String = JSONObject().put("actif", s.enabled).put("nom", s.name).put("tel", s.phone).put("minutes", s.minutes).put("balise", s.beacon).toString()

    fun fromJson(text: String?): Settings = runCatching {
        val o = JSONObject(text ?: return Settings())
        Settings(o.optBoolean("actif"), o.optString("nom"), o.optString("tel"), o.optInt("minutes", 10).coerceIn(3, 60), o.optInt("balise", 0).coerceIn(0, 240))
    }.getOrDefault(Settings())

    /** Lien de carte lisible sur n'importe quel téléphone. */
    fun mapLink(lat: Double, lon: Double) =
        String.format(Locale.ROOT, "https://www.openstreetmap.org/?mlat=%.5f&mlon=%.5f#map=17/%.5f/%.5f", lat, lon, lat, lon)

    /** SMS d'alerte (court : un seul SMS si possible). */
    fun alertText(sport: Sport, minutes: Int, lat: Double?, lon: Double?, battery: Int?): String =
        "Alerte Moni-sport : je ne bouge plus depuis $minutes min pendant ma sortie (${sport.label.lowercase()}) et je n'ai pas répondu." +
            (if (lat != null && lon != null) " Dernière position : " + mapLink(lat, lon) else " Position inconnue.") +
            (battery?.let { " Batterie $it %." } ?: "")

    /** SMS de la balise : départ ou point régulier, avec distance, durée et batterie. */
    fun beaconText(sport: Sport, start: Boolean, lat: Double?, lon: Double?, km: Double, minutes: Long, battery: Int?): String =
        (if (start) "Moni-sport : je pars (${sport.label.lowercase()})." else "Moni-sport : tout va bien, ${String.format(Locale.FRANCE, "%.1f", km)} km en " +
            (if (minutes >= 60) "${minutes / 60} h ${"%02d".format(minutes % 60)}" else "$minutes min") + ".") +
            (if (lat != null && lon != null) " Je suis ici : " + mapLink(lat, lon) else "") + (battery?.let { " Batterie $it %." } ?: "")

    /** SMS « voici où je suis », envoyé à la main. */
    fun positionText(sport: Sport?, lat: Double, lon: Double): String =
        "Je suis ici" + (sport?.let { " (sortie ${it.label.lowercase()})" } ?: "") + " : " + mapLink(lat, lon)

    /**
     * Détecteur d'immobilité : on « bouge » dès qu'on s'éloigne de plus de [radiusM] du point d'ancrage.
     * Après [limitMs] sans bouger : alarme. Après [graceMs] d'alarme sans réponse : envoi (une seule fois).
     */
    class Stillness(private val limitMs: Long, private val graceMs: Long = 60_000, private val radiusM: Double = 30.0) {
        enum class Event { ALARM, SEND }

        private var anchorLat = Double.NaN; private var anchorLon = Double.NaN
        private var since = Long.MIN_VALUE
        private var alarmAt = Long.MIN_VALUE
        private var sent = false

        val alarming get() = alarmAt != Long.MIN_VALUE && !sent

        fun position(lat: Double, lon: Double, t: Long) {
            if (anchorLat.isNaN() || Geo.distance(anchorLat, anchorLon, lat, lon) > radiusM) {
                anchorLat = lat; anchorLon = lon; since = t; alarmAt = Long.MIN_VALUE; sent = false
            }
        }

        /** « Je vais bien » (ou reprise après une pause demandée) : on repart de zéro. */
        fun reset(t: Long) { since = t; alarmAt = Long.MIN_VALUE; sent = false }

        fun check(t: Long): Event? {
            if (since == Long.MIN_VALUE) since = t
            if (sent) return null
            if (alarmAt == Long.MIN_VALUE) {
                if (t - since >= limitMs) { alarmAt = t; return Event.ALARM }
                return null
            }
            if (t - alarmAt >= graceMs) { sent = true; return Event.SEND }
            return null
        }
    }
}
