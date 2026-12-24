package app.monivie.geo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/**
 * Lumière du jour, sans réseau : coucher du soleil (équation du lever/coucher, précise à 1–2 min)
 * et temps de retour au point de départ, pour prévenir avant de se faire surprendre par la nuit.
 */
object Daylight {
    private fun rad(d: Double) = d * PI / 180
    private fun deg(r: Double) = r * 180 / PI

    /** Coucher du soleil (ms) du jour solaire numéro [n] (jours depuis le 1er janvier 2000 midi), ou null (jour ou nuit polaire). */
    private fun sunsetOf(n: Double, lat: Double, lon: Double): Long? {
        val j = n - lon / 360
        val m = (357.5291 + 0.98560028 * j).mod(360.0)
        val c = 1.9148 * sin(rad(m)) + 0.02 * sin(rad(2 * m)) + 0.0003 * sin(rad(3 * m))
        val l = (m + c + 180 + 102.9372).mod(360.0)
        val transit = 2451545.0 + j + 0.0053 * sin(rad(m)) - 0.0069 * sin(rad(2 * l))
        val sinD = sin(rad(l)) * sin(rad(23.4397))
        val cosD = cos(kotlin.math.asin(sinD))
        val cosW = (sin(rad(-0.833)) - sin(rad(lat)) * sinD) / (cos(rad(lat)) * cosD)
        if (abs(cosW) > 1) return null
        val set = transit + deg(acos(cosW)) / 360
        return ((set - 2440587.5) * 86_400_000).toLong()
    }

    /** Coucher du soleil du jour en cours à cet endroit (ms) : celui qui suit le midi solaire le plus proche de [now]. */
    fun sunset(lat: Double, lon: Double, now: Long): Long? {
        val jd = now / 86_400_000.0 + 2440587.5
        // Jour solaire local : on décale par la longitude pour tomber sur la bonne date
        val n = round(jd - 2451545.0 + lon / 360)
        return sunsetOf(n, lat, lon)
    }

    data class Status(
        /** Temps avant le coucher du soleil (ms), négatif s'il est passé. */
        val toSunsetMs: Long,
        /** Distance à vol d'oiseau jusqu'au départ (m). */
        val homeM: Double,
        /** Temps estimé pour revenir au départ (ms), d'après la vitesse moyenne ; null si on ne la connaît pas encore. */
        val returnMs: Long?,
    ) {
        /** Il est temps de rentrer : le retour finira de nuit, ou presque (marge de 10 min). */
        val late get() = returnMs != null && toSunsetMs > 0 && returnMs + 10 * 60_000 >= toSunsetMs
    }

    /** Les chemins ne vont pas en ligne droite : on compte un quart de plus que la distance à vol d'oiseau. */
    const val DETOUR = 1.25

    fun status(points: List<GeoPoint>, avgSpeed: Double, now: Long): Status? {
        val start = points.firstOrNull() ?: return null
        val here = points.last()
        val set = sunset(here.lat, here.lon, now) ?: return null
        val home = Geo.distance(start, here)
        val ret = if (avgSpeed > 0.3) (home * DETOUR / avgSpeed * 1000).toLong() else null
        return Status(set - now, home, ret)
    }

    /** Une phrase pour le coach : « Le soleil se couche dans 40 minutes… ». */
    fun warning(s: Status): String {
        val sun = (s.toSunsetMs / 60_000).toInt()
        val back = ((s.returnMs ?: 0) / 60_000).toInt()
        return "Attention, le soleil se couche dans ${minutes(sun)}, et il vous faut environ ${minutes(back)} pour revenir au départ."
    }

    private fun minutes(m: Int): String = when {
        m < 60 -> "$m minute" + (if (m > 1) "s" else "")
        m % 60 == 0 -> "${m / 60} heure" + (if (m >= 120) "s" else "")
        else -> "${m / 60} heure" + (if (m >= 120) "s" else "") + " ${m % 60}"
    }
}
