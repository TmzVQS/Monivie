package app.monivie.geo

import android.content.Context
import app.monivie.BuildConfig
import app.monivie.MonivieApp
import app.monivie.data.SecretBox
import app.monivie.data.Sport
import app.monivie.data.Workout
import app.monivie.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

/**
 * Classement public (serveur Podium, TmzVQS/Podium), facultatif. Ne part que :
 * un pseudo, un département s'il est choisi, et des totaux par jour et par sport (km, D+,
 * nombre de sorties, temps en mouvement) des sorties enregistrées au GPS ou importées.
 * Jamais de trace, d'heure ni de lieu.
 */
object Podium {
    /** Sports classés (clé côté serveur). Les séances sans trace ne comptent pas. */
    val sports = listOf("course" to "Course", "trail" to "Trail", "rando" to "Rando", "marche" to "Marche",
        "velo" to "Vélo", "vtt" to "VTT", "roller" to "Roller", "ski" to "Ski")

    fun keyOf(s: Sport): String? = when (s) {
        Sport.RUNNING -> "course"; Sport.TRAIL -> "trail"; Sport.HIKING -> "rando"; Sport.WALKING -> "marche"
        Sport.CYCLING -> "velo"; Sport.MTB -> "vtt"; Sport.ROLLER -> "roller"; Sport.SKIING -> "ski"
        else -> null
    }

    data class Day(val day: LocalDate, val sport: String, val km: Double, val dplus: Double, val count: Int, val seconds: Double)

    /** Totaux par jour et par sport (seulement des séances avec une trace). */
    fun days(workouts: List<Workout>, zone: ZoneId = ZoneId.systemDefault()): List<Day> =
        workouts.filter { it.trackId != null && (it.distanceM ?: 0.0) > 0 }
            .mapNotNull { w -> keyOf(w.sport)?.let { k -> Triple(w.start.atZone(zone).toLocalDate(), k, w) } }
            .groupBy { it.first to it.second }
            .map { (k, l) -> Day(k.first, k.second, l.sumOf { it.third.distanceM ?: 0.0 } / 1000, l.sumOf { it.third.ascentM ?: 0.0 },
                l.size, l.sumOf { it.third.minutes * 60 }) }
            .sortedBy { it.day }

    // ------------------------------------------------------------------ Réglages

    val url: String get() = BuildConfig.PODIUM_URL.trimEnd('/')
    val available get() = url.isNotBlank()

    private fun prefs(c: Context) = c.getSharedPreferences("podium", Context.MODE_PRIVATE)
    fun token(c: Context): String? = prefs(c).getString("jeton", null)?.let { SecretBox.open(it) }
    fun joined(c: Context) = available && token(c) != null
    fun pseudo(c: Context): String = prefs(c).getString("pseudo", "").orEmpty()
    fun zone(c: Context): String = prefs(c).getString("zone", "").orEmpty()
    fun lastSync(c: Context): Long = prefs(c).getLong("envoi", 0)

    // ------------------------------------------------------------------ Appels

    private suspend fun call(method: String, path: String, token: String?, body: JSONObject?): JSONObject = withContext(Dispatchers.IO) {
        val b = Request.Builder().url(url + path).header("User-Agent", Http.userAgent)
        token?.let { b.header("Authorization", "Bearer $it") }
        val rb = body?.toString()?.toRequestBody("application/json".toMediaType())
        when (method) { "GET" -> b.get(); "DELETE" -> b.delete(rb); else -> b.method(method, rb ?: "{}".toRequestBody("application/json".toMediaType())) }
        try {
            Http.client.newCall(b.build()).execute().use { r ->
                val text = r.body.string()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (!r.isSuccessful) throw IOException(json.optString("erreur").ifBlank { "Le classement ne répond pas (${r.code})." })
                json
            }
        } catch (e: java.net.UnknownHostException) { throw IOException("Pas de connexion Internet.") }
        catch (e: java.net.ConnectException) { throw IOException("Le serveur du classement est injoignable pour l'instant.") }
    }

    suspend fun join(c: Context, pseudo: String, zone: String) {
        val r = call("POST", "/v1/inscription", null, JSONObject().put("pseudo", pseudo.trim()).put("zone", zone))
        prefs(c).edit().putString("jeton", SecretBox.seal(r.getString("jeton"))).putString("pseudo", pseudo.trim()).putString("zone", zone).apply()
        sync(c)
    }

    suspend fun update(c: Context, pseudo: String, zone: String) {
        call("PUT", "/v1/profil", token(c) ?: return, JSONObject().put("pseudo", pseudo.trim()).put("zone", zone))
        prefs(c).edit().putString("pseudo", pseudo.trim()).putString("zone", zone).apply()
    }

    /** Quitter : tout est effacé du serveur, puis du téléphone. */
    suspend fun leave(c: Context) {
        token(c)?.let { runCatching { call("DELETE", "/v1/compte", it, null) }.onFailure { e -> if ("inconnu" !in (e.message ?: "")) throw e } }
        prefs(c).edit().clear().apply()
    }

    /** Envoie les totaux des 400 derniers jours (ils remplacent ceux déjà envoyés). */
    suspend fun sync(c: Context) {
        val t = token(c) ?: return
        val app = c.applicationContext as MonivieApp
        val today = LocalDate.now()
        val since = today.minusDays(399)
        val list = withContext(Dispatchers.IO) { days(app.repo.workouts(since, today)) }
        val a = JSONArray()
        list.forEach { d ->
            a.put(JSONObject().put("jour", d.day.toString()).put("sport", d.sport).put("km", d.km).put("dplus", d.dplus)
                .put("sorties", d.count).put("secondes", d.seconds))
        }
        call("PUT", "/v1/jours", t, JSONObject().put("depuis", since.toString()).put("jours", a))
        prefs(c).edit().putLong("envoi", System.currentTimeMillis()).apply()
    }

    /** Après une nouvelle sortie : envoi discret, sans erreur affichée. */
    suspend fun syncQuietly(c: Context) { if (joined(c)) runCatching { sync(c) } }

    data class Line(val rank: Int, val pseudo: String, val zone: String, val value: Double, val me: Boolean)
    data class Board(val from: LocalDate, val to: LocalDate, val count: Int, val lines: List<Line>, val myRank: Int?, val myValue: Double?)

    suspend fun board(c: Context, sport: String, period: String, measure: String, zone: String): Board {
        val q = "/v1/classement?sport=$sport&periode=$period&mesure=$measure&zone=$zone&jour=${LocalDate.now()}"
        val r = call("GET", q, token(c), null)
        val a = r.optJSONArray("lignes") ?: JSONArray()
        val me = r.optJSONObject("moi")
        return Board(LocalDate.parse(r.getString("debut")), LocalDate.parse(r.getString("fin")), r.optInt("participants"),
            (0 until a.length()).map { i -> a.getJSONObject(i).let { Line(it.getInt("rang"), it.getString("pseudo"), it.optString("zone"), it.getDouble("valeur"), it.optBoolean("moi")) } },
            me?.optInt("rang"), me?.optDouble("valeur"))
    }

    /** Départements (code, nom), pour le classement local. */
    val departements: List<Pair<String, String>> by lazy {
        ("01 Ain|02 Aisne|03 Allier|04 Alpes-de-Haute-Provence|05 Hautes-Alpes|06 Alpes-Maritimes|07 Ardèche|08 Ardennes|09 Ariège|10 Aube|" +
            "11 Aude|12 Aveyron|13 Bouches-du-Rhône|14 Calvados|15 Cantal|16 Charente|17 Charente-Maritime|18 Cher|19 Corrèze|2A Corse-du-Sud|" +
            "2B Haute-Corse|21 Côte-d'Or|22 Côtes-d'Armor|23 Creuse|24 Dordogne|25 Doubs|26 Drôme|27 Eure|28 Eure-et-Loir|29 Finistère|30 Gard|" +
            "31 Haute-Garonne|32 Gers|33 Gironde|34 Hérault|35 Ille-et-Vilaine|36 Indre|37 Indre-et-Loire|38 Isère|39 Jura|40 Landes|" +
            "41 Loir-et-Cher|42 Loire|43 Haute-Loire|44 Loire-Atlantique|45 Loiret|46 Lot|47 Lot-et-Garonne|48 Lozère|49 Maine-et-Loire|50 Manche|" +
            "51 Marne|52 Haute-Marne|53 Mayenne|54 Meurthe-et-Moselle|55 Meuse|56 Morbihan|57 Moselle|58 Nièvre|59 Nord|60 Oise|61 Orne|" +
            "62 Pas-de-Calais|63 Puy-de-Dôme|64 Pyrénées-Atlantiques|65 Hautes-Pyrénées|66 Pyrénées-Orientales|67 Bas-Rhin|68 Haut-Rhin|69 Rhône|" +
            "70 Haute-Saône|71 Saône-et-Loire|72 Sarthe|73 Savoie|74 Haute-Savoie|75 Paris|76 Seine-Maritime|77 Seine-et-Marne|78 Yvelines|" +
            "79 Deux-Sèvres|80 Somme|81 Tarn|82 Tarn-et-Garonne|83 Var|84 Vaucluse|85 Vendée|86 Vienne|87 Haute-Vienne|88 Vosges|89 Yonne|" +
            "90 Territoire de Belfort|91 Essonne|92 Hauts-de-Seine|93 Seine-Saint-Denis|94 Val-de-Marne|95 Val-d'Oise|971 Guadeloupe|972 Martinique|" +
            "973 Guyane|974 La Réunion|975 Saint-Pierre-et-Miquelon|976 Mayotte")
            .split("|").map { it.substringBefore(' ') to it.substringAfter(' ') } + ("autre" to "Hors de France")
    }
    fun zoneName(code: String) = departements.firstOrNull { it.first == code }?.let { if (code == "autre") it.second else "${it.second} (${it.first})" } ?: ""
}
