package app.monivie.geo

import app.monivie.data.Sport

/** Une position reçue du GPS. [acc] : précision (m), [alt] : altitude (m), [baro] : altitude du baromètre (m, relative). */
data class Fix(val t: Long, val lat: Double, val lon: Double, val acc: Double, val alt: Double? = null, val baro: Double? = null,
    val hr: Double? = null, val cad: Double? = null, val power: Double? = null)

/**
 * Construit une séance à partir des positions du GPS, sans Android (testable) :
 * - écarte les positions imprécises et les sauts impossibles ;
 * - n'avance pas tant qu'on ne bouge pas vraiment (le point GPS « danse » à l'arrêt) ;
 * - pause automatique quand on s'arrête, reprise dès qu'on repart ;
 * - altitude du baromètre si le téléphone en a un (bien plus stable), calée sur celle du GPS.
 */
class TrackBuilder(val sport: Sport, private val autoPause: Boolean = true) {

    val points = ArrayList<GeoPoint>()
    var distance = 0.0; private set
    var ascent = 0.0; private set
    var descent = 0.0; private set
    /** Temps en mouvement (ms). */
    var movingMs = 0L; private set
    var autoPaused = false; private set
    /** Vitesse actuelle (m/s), lissée. */
    var speed = 0.0; private set
    var lastFix: Fix? = null; private set
    var maxSpeed = 0.0; private set
    /** Temps (ms, en mouvement) à chaque kilomètre franchi. */
    val kmTimes = ArrayList<Long>()

    private var anchor: Fix? = null
    private var prevFix: Fix? = null
    private var movingAtLastMove = 0L
    private var lastMoveAt = 0L
    private var lastTickAt = 0L
    private var seg = 0
    private var newSegment = false
    private var eleRef: Double? = null
    private var eleSmooth: Double? = null
    private var baroOffset: Double? = null
    private val offsets = ArrayList<Double>()

    /** Vitesse au-delà de laquelle une position est un saut du GPS (m/s). */
    private val maxPlausible = when (sport) {
        Sport.CYCLING, Sport.MTB, Sport.BMX, Sport.ROLLER, Sport.SKATEBOARD -> 30.0
        Sport.SKIING -> 45.0
        Sport.RUNNING, Sport.TRAIL -> 12.0
        Sport.KAYAK, Sport.ROWING -> 8.0
        else -> 7.0
    }

    /** Vitesse en dessous de laquelle on considère qu'on est arrêté (m/s). */
    private val stillSpeed = when (sport) {
        Sport.CYCLING, Sport.MTB, Sport.BMX, Sport.ROLLER, Sport.SKATEBOARD, Sport.SKIING -> 1.2
        else -> 0.45
    }

    /** Une pause demandée : le prochain point démarre un nouveau tronçon (pas de trait par-dessus la pause). */
    fun pause() { newSegment = true; anchor = null; prevFix = null; lastTickAt = 0; speed = 0.0; autoPaused = false }

    /** Ajoute une position ; renvoie le point gardé (à enregistrer), ou null. */
    fun add(f: Fix): GeoPoint? {
        lastFix = f
        if (f.acc > 30) return null
        val prev = prevFix
        prevFix = f
        val alt = altitude(f)
        val a = anchor
        if (a == null) {
            anchor = f; lastMoveAt = f.t; lastTickAt = f.t
            if (newSegment && points.isNotEmpty()) seg++
            newSegment = false
            return keep(f, alt)
        }
        val dt = (f.t - lastTickAt).coerceAtLeast(0)
        val d = Geo.distance(a.lat, a.lon, f.lat, f.lon)
        val sinceAnchor = (f.t - a.t) / 1000.0
        if (sinceAnchor > 0 && d / sinceAnchor > maxPlausible) return null
        // Vitesse instantanée, d'une position à la suivante
        val vInst = prev?.let { p -> Geo.distance(p.lat, p.lon, f.lat, f.lon) / ((f.t - p.t) / 1000.0).coerceAtLeast(1.0) } ?: 0.0
        // Déplacement réel : plus grand que l'incertitude des positions. À l'arrêt, le point « danse » :
        // pour repartir, il faut s'éloigner franchement du point d'arrêt ET avancer à une vraie vitesse.
        val moved = if (autoPaused) d >= maxOf(8.0, f.acc) && vInst > stillSpeed
            else d >= maxOf(3.0, (a.acc + f.acc) * 0.35)
        lastTickAt = f.t
        if (moved) {
            val v = if (autoPaused) vInst else if (sinceAnchor > 0) d / sinceAnchor else 0.0
            speed = if (speed == 0.0) v else speed * 0.6 + v * 0.4
            if (v > stillSpeed || autoPaused) { lastMoveAt = f.t; movingAtLastMove = movingMs + dt }
            autoPaused = false
        } else if (f.t - lastMoveAt > 3000) speed *= 0.5
        val stopped = autoPause && f.t - lastMoveAt > 8000
        // À l'arrêt : rien n'est compté, le point d'arrêt reste la référence
        if (stopped) {
            // Les secondes d'attente avant de conclure à l'arrêt ne sont pas du temps en mouvement
            if (!autoPaused) movingMs = maxOf(movingAtLastMove, movingMs - (f.t - lastMoveAt) + 1000)
            autoPaused = true; speed = 0.0; return null
        }
        movingMs += dt
        if (!moved) return null
        distance += d
        if (speed > maxSpeed && speed < maxPlausible) maxSpeed = speed
        while (distance >= (kmTimes.size + 1) * 1000.0) kmTimes += movingMs
        anchor = f
        return keep(f, alt)
    }

    private fun keep(f: Fix, alt: Double?): GeoPoint {
        alt?.let { climb(it) }
        val p = GeoPoint(f.lat, f.lon, alt, f.t, f.hr, seg, f.cad, f.power)
        points += p
        return p
    }

    /** Altitude : baromètre calé sur la moyenne GPS, sinon GPS lissé. */
    private fun altitude(f: Fix): Double? {
        val gps = f.alt?.takeIf { f.acc <= 20 }
        if (f.baro != null) {
            if (gps != null && offsets.size < 30) { offsets += gps - f.baro; baroOffset = offsets.average() }
            return baroOffset?.let { f.baro + it } ?: gps
        }
        val raw = gps ?: return eleSmooth
        val s = eleSmooth
        eleSmooth = if (s == null) raw else s * 0.75 + raw * 0.25
        return eleSmooth
    }

    private fun climb(e: Double) {
        val r = eleRef ?: run { eleRef = e; return }
        val threshold = if (baroOffset != null) 2.0 else 5.0
        if (e - r >= threshold) { ascent += e - r; eleRef = e } else if (r - e >= threshold) { descent += r - e; eleRef = e }
    }

    /** Reprend un enregistrement interrompu (points déjà en base). */
    fun restore(saved: List<GeoPoint>) {
        for (p in saved) {
            val f = Fix(p.t ?: continue, p.lat, p.lon, 5.0, p.ele, null, p.hr)
            val prev = points.lastOrNull()
            if (prev != null) {
                if (p.seg != prev.seg) { seg = p.seg; anchor = null }
                else {
                    val d = Geo.distance(prev, p)
                    distance += d
                    val dt = (p.t - (prev.t ?: p.t))
                    if (dt in 0..10_000) movingMs += dt
                    while (distance >= (kmTimes.size + 1) * 1000.0) kmTimes += movingMs
                }
            }
            p.ele?.let { climb(it) }
            points += p
            anchor = f; lastFix = f; lastMoveAt = f.t; lastTickAt = f.t
        }
    }
}
