package app.monivie.geo

import app.monivie.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Météo gratuite d'Open-Meteo (sans compte ni clé), gardée sur le téléphone : la prévision reste lisible
 * hors ligne, et sert aussi à noter le temps qu'il faisait pendant une sortie (deux jours en arrière).
 * La position envoyée est arrondie à environ 10 km.
 */
object Weather {
    data class Hour(val t: Long, val temp: Double, val feels: Double, val rainProb: Int, val rainMm: Double,
                    val code: Int, val wind: Double, val gust: Double, val uv: Double)
    data class Forecast(val fetchedAt: Long, val lat: Double, val lon: Double, val hours: List<Hour>,
                        val sun: List<Pair<Long, Long>> = emptyList()) {
        fun daylight(t: Long) = sun.isEmpty() || sun.any { (a, b) -> t in a..b }
    }

    fun url(lat: Double, lon: Double) = String.format(Locale.ROOT,
        "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f" +
            "&hourly=temperature_2m,apparent_temperature,precipitation_probability,precipitation,weather_code,wind_speed_10m,wind_gusts_10m,uv_index" +
            "&daily=sunrise,sunset&timeformat=unixtime&timezone=auto&past_days=2&forecast_days=3", lat, lon)

    suspend fun fetch(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url(lat, lon)).header("User-Agent", Http.userAgent + " (Android ; meteo)").build()
        Http.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("météo indisponible (${r.code})")
            val body = r.body.string()
            JSONObject(body).put("fetchedAt", System.currentTimeMillis()).toString()
        }
    }

    fun parse(json: String): Forecast? = runCatching {
        val o = JSONObject(json)
        val h = o.getJSONObject("hourly")
        val time = h.getJSONArray("time")
        fun d(k: String, i: Int) = h.optJSONArray(k)?.let { if (it.isNull(i)) 0.0 else it.optDouble(i, 0.0) } ?: 0.0
        val hours = (0 until time.length()).map { i ->
            Hour(time.getLong(i) * 1000, d("temperature_2m", i), d("apparent_temperature", i), d("precipitation_probability", i).roundToInt(),
                d("precipitation", i), d("weather_code", i).toInt(), d("wind_speed_10m", i), d("wind_gusts_10m", i), d("uv_index", i))
        }
        val sun = o.optJSONObject("daily")?.let { dl ->
            val a = dl.optJSONArray("sunrise"); val b = dl.optJSONArray("sunset")
            if (a == null || b == null) emptyList() else (0 until minOf(a.length(), b.length())).map { a.getLong(it) * 1000 to b.getLong(it) * 1000 }
        } ?: emptyList()
        Forecast(o.optLong("fetchedAt"), o.optDouble("latitude"), o.optDouble("longitude"), hours, sun)
    }.getOrNull()

    /** L'heure de la prévision la plus proche de [t] (à moins d'une heure), sinon null. */
    fun at(f: Forecast, t: Long): Hour? = f.hours.minByOrNull { abs(it.t - t) }?.takeIf { abs(it.t - t) <= 3_600_000 }

    /** Le temps (code WMO) en mots. */
    fun sky(code: Int): String = when (code) {
        0 -> "ciel dégagé"
        1 -> "peu nuageux"
        2 -> "nuageux"
        3 -> "couvert"
        45, 48 -> "brouillard"
        in 51..57 -> "bruine"
        in 61..67 -> "pluie"
        in 71..77 -> "neige"
        in 80..82 -> "averses"
        85, 86 -> "averses de neige"
        in 95..99 -> "orage"
        else -> "—"
    }

    fun deg(v: Double) = (if (v.roundToInt() < 0) "−" else "") + abs(v.roundToInt()) + " °C"

    /** Une ligne pour une sortie : « 14 °C · nuageux · vent 18 km/h ». */
    fun line(h: Hour): String = deg(h.temp) + " · " + sky(h.code) + " · vent " + h.wind.roundToInt() + " km/h" +
        (if (h.rainMm >= 0.2) " · pluie " + String.format(Locale.FRANCE, "%.1f", h.rainMm) + " mm" else "")

    private fun hourText(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).hour.toString() + " h"

    /** Conseils pour les [span] prochaines heures : orage, pluie, vent, chaleur, gel, UV. */
    fun advice(f: Forecast, now: Long, span: Int = 3): List<String> {
        val next = f.hours.filter { it.t >= now - 3_600_000 && it.t <= now + span * 3_600_000L }
        if (next.isEmpty()) return emptyList()
        return buildList {
            next.firstOrNull { it.code >= 95 }?.let { add("Orage prévu vers ${hourText(it.t)} : évitez les crêtes, les arbres isolés et l'eau libre.") }
            if (none { it.startsWith("Orage") }) next.firstOrNull { it.rainProb >= 60 || it.rainMm >= 0.5 }
                ?.let { add("Pluie probable vers ${hourText(it.t)} (${it.rainProb} %) : sol glissant, prévoyez un coupe-vent.") }
            next.maxBy { it.gust }.takeIf { it.gust >= 50 }?.let { add("Rafales jusqu'à ${it.gust.roundToInt()} km/h : prudence à vélo, en roller et en hauteur.") }
            next.maxBy { it.feels }.takeIf { it.feels >= 30 }?.let { add("Chaleur (${deg(it.feels)} ressentis) : buvez souvent, sortez plutôt tôt ou tard.") }
            next.minBy { it.temp }.takeIf { it.temp <= 1 }?.let { add("Gel possible (${deg(it.temp)}) : verglas, attention à vélo, en roller et en skate.") }
            next.maxBy { it.uv }.takeIf { it.uv >= 6 }?.let { add("UV forts (indice ${it.uv.roundToInt()}) : crème, lunettes et casquette.") }
        }
    }

    /** Note d'inconfort d'une heure (plus bas = mieux) : pluie, vent, chaleur, froid, orage. */
    fun penalty(h: Hour): Double = h.rainProb * 0.6 + h.rainMm * 15 + maxOf(0.0, h.gust - 25) * 0.8 +
        maxOf(0.0, h.feels - 24) * 4 + maxOf(0.0, 8 - h.feels) * 2.5 + (if (h.code >= 95) 80.0 else 0.0)

    /** Le meilleur créneau d'une heure, de jour, dans les [within] prochaines heures. */
    fun bestSlot(f: Forecast, now: Long, within: Int = 12): Hour? =
        f.hours.filter { it.t >= now - 1_800_000 && it.t <= now + within * 3_600_000L && f.daylight(it.t) }.minByOrNull { penalty(it) }
}
