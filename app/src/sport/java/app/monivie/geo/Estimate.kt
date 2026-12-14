package app.monivie.geo

import app.monivie.data.Sport
import app.monivie.data.Workout
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Durée et calories prévues d'un parcours, avant de partir.
 *
 * Durée, « de référence » :
 * - marche et rando : norme DIN 33466 (4 km/h à plat, 300 m/h en montée, 500 m/h en descente :
 *   la plus longue des deux durées + la moitié de l'autre), celle des panneaux de randonnée ;
 * - course : 10 km/h, + 1,5 s par mètre de montée ;
 * - vélo : 18 km/h + 700 m de montée à l'heure ; VTT : 13 km/h + 450 m/h ; roller : 15 km/h.
 * Puis corrigée par **votre** rythme : le rapport médian entre vos temps réels et ces références,
 * sur vos sorties du même sport (au moins 2 de plus de 3 km).
 *
 * Calories (actives, en plus du repos), d'après votre dernier poids :
 * - à pied : 0,5 kcal/kg/km à plat (course : 0,95), plus le travail de la montée (m·g·h, rendement 25 %),
 *   plus un peu pour la descente ;
 * - vélo, VTT, roller : tables MET (Compendium 2011) sur la durée prévue.
 */
object Estimate {
    data class Effort(
        val seconds: Double,
        val kcal: Double,
        /** Rapport à votre rythme, si connu (1,2 = 20 % plus lent que la référence). */
        val factor: Double?,
        /** Pour un long itinéraire à pied : nombre d'étapes d'environ 6 h. */
        val stages: Int?,
        val weightKg: Double,
        val weightKnown: Boolean,
    )

    fun family(kind: RouteKind): Set<Sport> = when (kind) {
        RouteKind.HIKING, RouteKind.WALKING, RouteKind.OTHER -> setOf(Sport.HIKING, Sport.WALKING)
        RouteKind.RUNNING -> setOf(Sport.RUNNING, Sport.TRAIL)
        RouteKind.BIKE -> setOf(Sport.CYCLING)
        RouteKind.MTB -> setOf(Sport.MTB)
    }

    /** Durée de référence (s), sans votre rythme. */
    fun reference(kind: RouteKind, distanceM: Double, up: Double, down: Double): Double {
        val km = distanceM / 1000
        val hours = when (kind) {
            RouteKind.HIKING, RouteKind.WALKING, RouteKind.OTHER -> {
                val h = km / 4; val v = up / 300 + down / 500
                max(h, v) + min(h, v) / 2
            }
            RouteKind.RUNNING -> km / 10 + up * 1.5 / 3600
            RouteKind.BIKE -> km / 18 + up / 700
            RouteKind.MTB -> km / 13 + up / 450
        }
        return hours * 3600
    }

    /** Votre rythme : médiane de (temps réel / temps de référence), ou null s'il n'y a pas assez de sorties. */
    fun personalFactor(kind: RouteKind, history: List<Workout>): Double? {
        val sports = family(kind)
        val ratios = history.filter { it.sport in sports && it.trackId != null && (it.distanceM ?: 0.0) > 3000 && it.minutes > 10 }
            .map { w ->
                val up = w.ascentM ?: 0.0
                w.minutes * 60 / reference(kind, w.distanceM!!, up, up)
            }
            .filter { it in 0.3..3.0 }
            .sorted()
        if (ratios.size < 2) return null
        return ratios[ratios.size / 2].coerceIn(0.5, 2.0)
    }

    fun effort(kind: RouteKind, distanceM: Double, up: Double, down: Double, weightKg: Double?, factor: Double?, rollerOverride: Boolean = false): Effort {
        val kg = weightKg ?: 70.0
        var secs = reference(kind, distanceM, up, down) * (factor ?: 1.0)
        if (rollerOverride) secs = distanceM / (15 / 3.6) * (factor ?: 1.0)
        val km = distanceM / 1000
        val hours = secs / 3600
        val kcal = when (kind) {
            RouteKind.HIKING, RouteKind.WALKING, RouteKind.OTHER -> kg * (0.5 * km + 0.0094 * up + 0.002 * down)
            RouteKind.RUNNING -> kg * (0.95 * km + 0.0094 * up)
            RouteKind.BIKE -> 6.5 * kg * hours          // MET 7,5 moins le repos
            RouteKind.MTB -> 7.5 * kg * hours
        }
        val onFoot = kind in setOf(RouteKind.HIKING, RouteKind.WALKING, RouteKind.OTHER)
        val stages = if (onFoot && hours > 8) ceil(hours / 6).toInt() else null
        return Effort(secs, kcal, factor, stages, kg, weightKg != null)
    }
}
