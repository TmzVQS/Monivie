package app.monivie.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.heightIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.material.icons.filled.Place
import androidx.compose.ui.text.style.TextOverflow
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import app.monivie.geo.TrainingPlans
import app.monivie.geo.Ghost
import app.monivie.geo.densify
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.data.Fmt
import app.monivie.data.Sport
import app.monivie.geo.LiveField
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Undo
import app.monivie.geo.OffRoute
import app.monivie.geo.Daylight
import app.monivie.geo.Geo
import app.monivie.geo.GeoPoint
import app.monivie.geo.IntervalPlan
import app.monivie.geo.Laps
import app.monivie.geo.sportData
import app.monivie.geo.LiveRecording
import app.monivie.geo.Recorder
import app.monivie.geo.RecordService
import app.monivie.ui.map.MapHandle
import app.monivie.ui.map.MvMap
import app.monivie.ui.map.mapDark
import kotlinx.coroutines.launch

/** Sports proposés à l'enregistrement GPS (ceux où une trace a du sens). */
val GPS_SPORTS = listOf(Sport.RUNNING, Sport.TRAIL, Sport.WALKING, Sport.HIKING, Sport.CYCLING, Sport.MTB,
    Sport.ROLLER, Sport.SKATEBOARD, Sport.BMX, Sport.SKIING, Sport.KAYAK, Sport.SWIMMING, Sport.OTHER)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordScreen(routeId: String?) {
    val c = Palette.colors
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val live by Recorder.state.collectAsState()
    val effectiveRoute = if (live.active) live.routeId else routeId
    val route by load(effectiveRoute) { effectiveRoute?.let { db.route(it) } }
    val routeLoaded by load(effectiveRoute) { effectiveRoute?.let { densify(db.routePoints(it)) } ?: emptyList() }
    val back = live.backtrack
    val backPts = remember(back) { if (back >= 2) densify(OffRoute.backtrack(Recorder.state.value.points, back)) else emptyList() }
    val routePts = if (back >= 2) backPts else routeLoaded ?: emptyList()
    // Meilleure fois sur ce parcours : on court contre elle
    val ghost by load(routeLoaded, live.sport) { routeLoaded?.takeIf { it.size >= 10 }?.let { sportData.bestOnRoute(it, live.sport) } }
    var sport by remember { mutableStateOf(Sport.RUNNING) }
    LaunchedEffect(route) { route?.let { if (!live.active) sport = it.kind.sport } }
    var granted by remember { mutableStateOf(Recorder.hasPermission(context)) }
    var preview by remember { mutableStateOf<Location?>(null) }
    var follow by remember { mutableStateOf(true) }
    var finishing by remember { mutableStateOf(false) }
    var map by remember { mutableStateOf<MapHandle?>(null) }
    var plan by remember { mutableStateOf<IntervalPlan?>(null) }
    var choosePlan by remember { mutableStateOf(false) }
    val voiceOn by load { sportData.voice.enabled }
    val fields by load { sportData.liveFields }
    var panel by remember { mutableStateOf(0) }
    var centered by remember(map, panel) { mutableStateOf<Pair<Double, Double>?>(null) }

    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        granted = r[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (granted && Build.VERSION.SDK_INT >= 33) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // GPS allumé avant le départ : on voit sa précision et on part avec une bonne position
    if (granted && !live.active) GpsPreview { preview = it }

    val lat = live.lat ?: preview?.latitude
    val lon = live.lon ?: preview?.longitude
    val acc = live.accuracy ?: preview?.accuracy?.toDouble()
    val accent = c.accent

    // Carte : position, trace, parcours suivi. Le début de la trace n'est redessiné que tous les 120 points,
    // la fin (courte) à chaque position : le travail n'augmente pas avec la durée de la sortie.
    val drawn = remember(map) { intArrayOf(0) }
    LaunchedEffect(map, lat, lon, live.points.size, routePts, follow, panel) {
        val m = map ?: return@LaunchedEffect
        if (routePts.isNotEmpty()) m.line("route", routePts, (route?.kind?.color() ?: c.accent), 6f, opacity = 0.55f)
        if (live.points.size >= 2) {
            val cut = live.points.size / 120 * 120
            if (cut != drawn[0]) { m.line("trace", live.points.take(cut), accent, 5f); drawn[0] = cut }
            m.line("trace-fin", live.points.drop((cut - 1).coerceAtLeast(0)), accent, 5f)
        }
        if (lat != null && lon != null) {
            m.me(lat, lon, acc, accent)
            // Carte recentrée seulement après un vrai déplacement : à l'arrêt, elle ne se redessine pas sans cesse
            if (follow && (centered?.let { (a, b) -> Geo.distance(a, b, lat, lon) > 4 } != false || m.zoom < 13)) {
                m.center(lat, lon, if (m.zoom < 13) 16.0 else null, bottomPx = panel)
                centered = lat to lon
            }
            if (!follow) centered = null
        }
    }
    LaunchedEffect(map, routePts) { if (routePts.isNotEmpty() && lat == null) map?.fit(routePts) }

    Box(Modifier.fillMaxSize().background(c.background)) {
        MvMap(Modifier.fillMaxSize(), dark = mapDark(), compassTopDp = 72, calm = follow,
            onReady = { m -> map = m; follow = true },
            onMove = { _, idle -> if (!idle) follow = false })

        // Haut : retour, état du GPS
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour") { nav.close(Route.Record(routeId)) }
            Spacer(Modifier.width(10.dp))
            GpsPill(granted, acc)
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(!follow && lat != null, enter = fadeIn(), exit = fadeOut()) {
                RoundButton(Icons.Default.MyLocation, "Recentrer") { follow = true }
            }
        }

        // Bas : panneau de commande
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .onSizeChanged { panel = it.height }
            .shadow(24.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(c.card)
            .navigationBarsPadding().padding(top = 18.dp, bottom = 16.dp)) {
            if (!live.active) {
                route?.let { r ->
                    Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Pill(r.kind.label, r.kind.color())
                        Text("  " + r.name, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(kmText(r.distanceM) + " km", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    }
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GPS_SPORTS) { s -> SportChip(s, s == sport) { sport = s } }
                }
                Spacer(Modifier.height(12.dp))
                // Coach vocal et fractionné guidé : réglés avant le départ
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OptionChip(Icons.Default.RecordVoiceOver, if (voiceOn == true) "Coach vocal" else "Coach coupé", voiceOn == true, Modifier.weight(1f)) {
                        nav.push(Route.Sub(Page.COACH))
                    }
                    OptionChip(Icons.Default.Timer, plan?.name ?: "Fractionné", plan != null, Modifier.weight(1f)) { choosePlan = true }
                }
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (!granted) {
                        Button(onClick = { askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                            modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().heightIn(min = 54.dp)) {
                            Icon(Icons.Default.GpsFixed, null); Spacer(Modifier.width(8.dp)); Text("Autoriser la position")
                        }
                    } else StartButton(ready = acc != null && acc <= 30) { Recorder.start(context, sport, routeId, plan) }
                }
                Text(
                    if (!granted) "Moni-sport utilise le GPS seulement pendant l'enregistrement. La trace reste sur votre téléphone."
                    else if (acc == null || acc > 30) "Attendez que le GPS soit précis pour une trace propre (à découvert, c'est plus rapide)."
                    else "Le GPS est prêt. L'enregistrement continue écran éteint.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp).padding(top = 12.dp).fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            } else {
                LivePanel(live, if (back >= 2) "Retour au départ" else route?.name, routePts, fields ?: LiveField.DEFAULT, ghost?.second.takeIf { back < 2 })
                if (live.active && live.distance > 300) TextButton(onClick = { Recorder.backtrack(context, back < 2) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Icon(if (back < 2) Icons.Default.Undo else Icons.Default.Close, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(if (back < 2) "Revenir par le même chemin" else "Arrêter le retour")
                }
                if (live.alarm) Button(onClick = { Recorder.safeOk(context) }, bg = c.bad, fg = Color.White,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(top = 10.dp).fillMaxWidth().heightIn(min = 64.dp)) {
                    Text("Je vais bien", style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (live.status == LiveRecording.Status.RUNNING) {
                        ControlButton(Icons.Default.Flag, "Tour", c.text, c.field, 60) { Recorder.lap(context) }
                        Spacer(Modifier.width(28.dp))
                        ControlButton(Icons.Default.Pause, "Pause", c.text, c.field, 76) { Recorder.pause(context) }
                        val la = live.lat; val lo = live.lon
                        if (la != null && lo != null) {
                            Spacer(Modifier.width(28.dp))
                            ControlButton(Icons.Default.Place, "Ma position", c.text, c.field, 60) {
                                scope.launch { val ph = withContext(Dispatchers.IO) { app.sportData.safety.phone }; sharePositionBySms(context, la, lo, live.sport, ph) }
                            }
                        }
                    } else {
                        ControlButton(Icons.Default.Stop, "Terminer", c.card, c.text, 68) { finishing = true }
                        Spacer(Modifier.width(28.dp))
                        ControlButton(Icons.Default.PlayArrow, "Reprendre", c.onAccent, c.accent, 76) { Recorder.resume(context) }
                    }
                }
            }
        }
    }

    if (choosePlan) PlanSheet(onDismiss = { choosePlan = false }) { plan = it; choosePlan = false }

    if (finishing) FinishSheet(live, onDismiss = { finishing = false }) { save, title ->
        scope.launch {
            val w = Recorder.finish(context, save, title)
            finishing = false
            nav.pop()
            if (w?.trackId != null) nav.push(Route.Activity(w.trackId))
        }
    }
}

/** Chiffres en direct. */
@Composable
private fun LivePanel(live: LiveRecording, routeName: String?, routePts: List<GeoPoint>, fields: List<LiveField>, ghost: Ghost? = null) {
    val c = Palette.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val night = if (live.distance > 1000) Daylight.status(live.points, live.avgSpeed, System.currentTimeMillis())?.takeIf { it.late } else null
        val banner = when {
            live.status == LiveRecording.Status.PAUSED -> "En pause" to c.textSecondary
            live.stormDrop != null -> "Pression en baisse (−" + Fmt.num(live.stormDrop, 0) + " hPa) : risque d'orage" to Palette.gold
            live.segName != null -> ("Segment " + live.segName + " · " + durationText(((live.points.lastOrNull()?.t ?: live.segStart) - live.segStart) / 1000.0)
                + (live.segBest?.let { " · record " + durationText(it) } ?: "")) to c.accent
            night != null -> "Nuit dans " + minText(night.toSunsetMs) + " · retour ~" + minText(night.returnMs ?: 0) to Palette.gold
            live.autoPaused -> "Pause automatique : vous êtes arrêté" to Palette.gold
            else -> null
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(live.sport.icon(), null, tint = c.accent, modifier = Modifier.size(18.dp))
            Text(" " + live.sport.label + (routeName?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelLarge, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BigStat(RecordService.chrono(live.elapsedMs), null, "Durée", big = true)
        live.step?.let { at -> IntervalBanner(live, at) }
        banner?.let { (t, col) -> Text(t, style = MaterialTheme.typography.labelLarge, color = col, modifier = Modifier.padding(bottom = 4.dp)) }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            fields.forEach { f -> val (v, u, l) = liveValue(f, live); BigStat(v, u, l, Modifier.weight(1f)) }
        }
        // Capteurs Bluetooth : pouls, cadence, puissance en direct
        val s = live.sensors
        if (s.hr != null || s.cadence != null || s.power != null) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                s.hr?.let { BigStat(Fmt.num(it, 0), "bpm", "Pouls", Modifier.weight(1f)) }
                s.cadence?.let { BigStat(Fmt.num(it, 0), if (live.sport.usesPace) "pas/min" else "tr/min", "Cadence", Modifier.weight(1f)) }
                s.power?.let { BigStat(Fmt.num(it, 0), "W", "Puissance", Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            val (avg, au) = speedOrPace(live.sport, live.avgSpeed)
            SmallFact("Moyenne", "$avg $au")
            // Contre son record sur ce parcours : en avance (vert) ou en retard (orange)
            val behind = if (live.distance > 50) ghost?.at(live.distance)?.let { live.movingMs / 1000.0 - it } else null
            if (behind != null) SmallFact(if (behind <= 0) "Avance / record" else "Retard / record",
                (if (behind <= 0) "−" else "+") + durationText(kotlin.math.abs(behind)), if (behind <= 0) Palette.colors.good else Palette.gold)
            else live.altitude?.let { SmallFact("Altitude", Fmt.num(it, 0) + " m") }
            if (live.laps.isNotEmpty() && LiveField.LAP !in fields) {
                val since = remember(live.points.size, live.laps.size) {
                    live.points.lastOrNull()?.t?.let { now -> Laps.of(live.points, live.laps).lastOrNull()?.takeIf { live.laps.last() < now } }
                }
                SmallFact("Tour ${live.laps.size + 1}", since?.let { durationText(it.seconds) } ?: "0:00")
            }
            if (live.jumps > 0) SmallFact("Sauts", live.jumps.toString())
            live.kmTimes.lastOrNull()?.let { last ->
                val prev = live.kmTimes.getOrNull(live.kmTimes.size - 2) ?: 0L
                SmallFact("Dernier km", durationText((last - prev) / 1000.0))
            }
            // Parcours suivi : ce qu'il reste, et l'écart s'il y en a un
            if (routePts.size >= 2 && live.lat != null && live.lon != null) {
                // Distances cumulées calculées une fois par parcours (un GR peut avoir des dizaines de milliers de points)
                val cum = remember(routePts) { Geo.cumulative(routePts) }
                val here = remember(routePts, live.lat, live.lon) { routeAt(routePts, live.lat, live.lon, live.distance - live.backFrom, cum) }
                val progress = here?.let { (best, at) -> best to (cum.last() - cum[at]).coerceAtLeast(0.0) } ?: (0.0 to 0.0)
                val up = remember(routePts, here?.second?.div(20)) { here?.let { ascentAhead(routePts, it.second) } }
                SmallFact("Reste" + (up?.takeIf { it >= 5 }?.let { " · ↑" + Fmt.num(it, 0) + " m" } ?: ""), kmText(progress.second) + " km")
                if (progress.first > 60) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, null, tint = Color(0xFFF5A524), modifier = Modifier.size(14.dp))
                    Text(" Hors parcours (" + Fmt.num(progress.first, 0) + " m)", style = MaterialTheme.typography.labelMedium, color = Palette.gold)
                }
            }
        }
    }
}

/** « 15 min », « 1 h 05 » : une durée qu'on ne confond pas avec une heure. */
private fun minText(ms: Long): String { val m = (ms / 60_000).toInt(); return if (m < 60) "$m min" else "${m / 60} h " + "%02d".format(m % 60) }

/** Valeur, unité et nom d'un chiffre choisi pour l'écran d'enregistrement. */
private fun liveValue(f: LiveField, live: LiveRecording): Triple<String, String?, String> = when (f) {
    LiveField.DISTANCE -> Triple(kmText(live.distance), "km", "Distance")
    LiveField.SPEED -> speedOrPace(live.sport, live.speed).let { (v, u) -> Triple(v, u, if (live.sport.usesPace) "Allure" else "Vitesse") }
    LiveField.AVG -> speedOrPace(live.sport, live.avgSpeed).let { (v, u) -> Triple(v, u, "Moyenne") }
    LiveField.ASCENT -> Triple(Fmt.num(live.ascent, 0), "m", "Dénivelé +")
    LiveField.HR -> Triple(live.sensors.hr?.let { Fmt.num(it, 0) } ?: "–", "bpm", "Pouls")
    LiveField.MOVING -> Triple(RecordService.chrono(live.movingMs), null, "En mouvement")
    LiveField.ALTITUDE -> Triple(live.altitude?.let { Fmt.num(it, 0) } ?: "–", "m", "Altitude")
    LiveField.CADENCE -> Triple(live.sensors.cadence?.let { Fmt.num(it, 0) } ?: "–", if (live.sport.usesPace) "pas/min" else "tr/min", "Cadence")
    LiveField.SUNSET -> Daylight.status(live.points, live.avgSpeed, System.currentTimeMillis())?.toSunsetMs
        .let { ms -> Triple(if (ms == null) "–" else if (ms <= 0) "Nuit" else minText(ms), null, "Avant la nuit") }
    LiveField.HOME -> Daylight.status(live.points, live.avgSpeed, System.currentTimeMillis())
        .let { s -> Triple(s?.let { kmText(it.homeM * Daylight.DETOUR) } ?: "–", "km", s?.returnMs?.let { "Retour ~" + minText(it) } ?: "Retour au départ") }
    LiveField.LAP -> {
        val now = live.points.lastOrNull()?.t
        val start = live.laps.lastOrNull() ?: live.points.firstOrNull()?.t
        Triple(if (now != null && start != null && now > start) durationText((now - start) / 1000.0) else "0:00", null, "Tour ${live.laps.size + 1}")
    }
}

/**
 * Distance au parcours (m) et distance qui reste jusqu'à son arrivée (m). Un parcours peut passer
 * deux fois au même endroit (boucle : départ = arrivée) : parmi les points proches, on garde celui
 * qui correspond le mieux à la distance déjà parcourue [done].
 */
fun routeProgress(route: List<GeoPoint>, lat: Double, lon: Double, done: Double = 0.0): Pair<Double, Double> {
    val cum = Geo.cumulative(route)
    val (best, at) = routeAt(route, lat, lon, done, cum) ?: return 0.0 to 0.0
    return best to (cum.last() - cum[at]).coerceAtLeast(0.0)
}

/** Distance au parcours (m) et indice du point où l'on en est. */
fun routeAt(route: List<GeoPoint>, lat: Double, lon: Double, done: Double = 0.0, cum: DoubleArray = Geo.cumulative(route)): Pair<Double, Int>? {
    val dist = DoubleArray(route.size) { Geo.distance(lat, lon, route[it].lat, route[it].lon) }
    val best = dist.minOrNull() ?: return null
    val at = route.indices.filter { dist[it] <= best + 30 }.minByOrNull { kotlin.math.abs(cum[it] - done) } ?: 0
    return best to at
}

/** Dénivelé positif (m) qui reste d'ici à l'arrivée du parcours, ou null si le parcours n'a pas d'altitudes. */
fun ascentAhead(route: List<GeoPoint>, at: Int): Double? {
    val rest = route.subList(at.coerceIn(0, route.lastIndex), route.size)
    if (rest.size < 2 || rest.count { it.ele != null } < rest.size / 2) return null
    return Geo.climb(rest).first
}

@Composable
private fun SmallFact(label: String, value: String, tint: Color? = null) {
    val c = Palette.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleSmall.merge(TabularNums), color = tint ?: c.text)
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
    }
}

@Composable
fun SportChip(s: Sport, selected: Boolean, onClick: () -> Unit) {
    val c = Palette.colors
    Column(
        Modifier.width(76.dp).clip(RoundedCornerShape(18.dp))
            .background(if (selected) c.accent.copy(alpha = 0.14f) else c.field.copy(alpha = 0.6f))
            .border(1.5.dp, if (selected) c.accent else Color.Transparent, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(s.icon(), null, tint = if (selected) c.accent else c.text, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(4.dp))
        Text(s.label.substringBefore(" /").substringBefore(" à pied"), style = MaterialTheme.typography.labelSmall, color = if (selected) c.accent else c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StartButton(ready: Boolean, onClick: () -> Unit) {
    val c = Palette.colors
    // Quelques battements quand le GPS est prêt, puis plus rien à redessiner
    val pulse = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(ready) {
        if (ready) repeat(4) { pulse.animateTo(1.12f, tween(1100)); pulse.animateTo(1f, tween(1100)) } else pulse.snapTo(1f)
    }
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.size(96.dp).graphicsLayer { scaleX = pulse.value; scaleY = pulse.value }.clip(CircleShape).background(c.accent.copy(alpha = 0.18f)))
        Box(
            Modifier.size(84.dp).shadow(12.dp, CircleShape).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFFD25A10), Color(0xFFA84200))))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                Text("GO", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, tint: Color, bg: Color, sizeDp: Int, onClick: () -> Unit) {
    val c = Palette.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(sizeDp.dp).shadow(8.dp, CircleShape).clip(CircleShape).background(bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = tint, modifier = Modifier.size((sizeDp * 0.42).dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
    }
}

/**
 * Haut d'une fiche qui commence par une carte : le bouton « Retour » reste là, et une barre avec le titre
 * apparaît quand la carte est sortie de l'écran (le contenu ne passe plus sous l'heure).
 */
@Composable
fun MapBar(title: String, list: androidx.compose.foundation.lazy.LazyListState, mapHeight: androidx.compose.ui.unit.Dp, onBack: () -> Unit) {
    val c = Palette.colors
    val limit = with(androidx.compose.ui.platform.LocalDensity.current) { (mapHeight - 110.dp).roundToPx() }
    val far by remember(list, limit) { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > limit } }
    val a by androidx.compose.animation.core.animateFloatAsState(if (far) 1f else 0f, androidx.compose.animation.core.tween(180), label = "barre")
    val line = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.fillMaxWidth()) {
        if (a > 0f) Box(Modifier.matchParentSize().alpha(a).background(c.background)
            .drawBehind { drawLine(line, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height), 1f) })
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour", onBack)
            if (a > 0f) Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f).padding(start = 8.dp, end = 52.dp).alpha(a))
        }
    }
}

/** Bouton rond posé sur la carte. */
@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = Palette.colors
    Box(Modifier.size(44.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(c.card).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = c.text, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun GpsPill(granted: Boolean, acc: Double?) {
    val c = Palette.colors
    val (color, text) = when {
        !granted -> c.textSecondary to "Position non autorisée"
        acc == null -> Color(0xFFF5A524) to "Recherche du GPS…"
        acc <= 10 -> Color(0xFF30A46C) to "GPS précis · ±${Fmt.num(acc, 0)} m"
        acc <= 30 -> Color(0xFFF5A524) to "GPS correct · ±${Fmt.num(acc, 0)} m"
        else -> c.bad to "GPS imprécis · ±${Fmt.num(acc, 0)} m"
    }
    Row(Modifier.shadow(6.dp, CircleShape).clip(CircleShape).background(c.card).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Text("  $text", style = MaterialTheme.typography.labelLarge, color = c.text)
    }
}

/** Positions avant le départ (pas d'enregistrement). */
@SuppressLint("MissingPermission")
@Composable
private fun GpsPreview(onFix: (Location) -> Unit) {
    val context = LocalContext.current
    // Seulement écran affiché : appli quittée ou téléphone verrouillé avant le départ, le GPS s'éteint
    androidx.lifecycle.compose.LifecycleStartEffect(Unit) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val l = LocationListener { onFix(it) }
        runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { if (System.currentTimeMillis() - it.time < 120_000) onFix(it) }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, l, Looper.getMainLooper())
        }
        onStopOrDispose { runCatching { lm.removeUpdates(l) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinishSheet(live: LiveRecording, onDismiss: () -> Unit, onDone: (save: Boolean, title: String) -> Unit) {
    val c = Palette.colors
    var title by remember { mutableStateOf(Recorder.autoTitle(live.sport, java.time.Instant.ofEpochMilli(live.startedAt.takeIf { it > 0 } ?: System.currentTimeMillis()))) }
    var confirmDelete by remember { mutableStateOf(false) }
    val tooShort = live.distance < 50
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            SheetTitle("Terminer l'activité")
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                BigStat(kmText(live.distance), "km", "Distance", Modifier.weight(1f), align = Alignment.Start)
                BigStat(RecordService.chrono(live.movingMs), null, "En mouvement", Modifier.weight(1f), align = Alignment.Start)
                BigStat(Fmt.num(live.ascent, 0), "m", "D+", Modifier.weight(0.7f), align = Alignment.Start)
            }
            OutlinedTextField(title, { title = it }, label = { Text("Titre") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
            if (tooShort) Text("Moins de 50 m parcourus : il n'y a presque rien à enregistrer.", style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onDone(true, title) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Enregistrer l'activité") }
            Spacer(Modifier.height(8.dp))
            if (!confirmDelete) TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth(), danger = true) { Text("Supprimer sans enregistrer") }
            else OutlinedButton(onClick = { onDone(false, title) }, modifier = Modifier.fillMaxWidth(), danger = true) { Text("Confirmer : supprimer cette activité") }
        }
    }
}

/** Étape en cours d'un fractionné guidé, et ce qu'il en reste. */
@Composable
private fun IntervalBanner(live: LiveRecording, at: app.monivie.geo.Intervals.At) {
    val c = Palette.colors
    val plan = live.plan ?: return
    val s = at.step
    val work = plan.steps.count { it.kind == app.monivie.geo.Step.Kind.WORK }
    val (label, color) = when {
        s == null -> "Fractionné terminé" to Color(0xFF30A46C)
        s.kind == app.monivie.geo.Step.Kind.WORK -> "Effort ${at.repeat}/$work" to c.accent
        s.kind == app.monivie.geo.Step.Kind.REST -> "Récupération" to Color(0xFF3E9BEA)
        else -> s.kind.label to c.textSecondary
    }
    Row(Modifier.padding(vertical = 4.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = color)
        if (s != null) Text("  · reste " + if (at.unitMeters) Fmt.num(at.left, 0) + " m" else durationText(at.left),
            style = MaterialTheme.typography.labelLarge.merge(TabularNums), color = c.text)
    }
}

@Composable
private fun OptionChip(icon: ImageVector, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Palette.colors
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(if (on) c.accent.copy(alpha = 0.14f) else c.field.copy(alpha = 0.6f))
        .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (on) c.accent else c.textSecondary, modifier = Modifier.size(18.dp))
        Text("  $label", style = MaterialTheme.typography.labelLarge, color = if (on) c.accent else c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Choix d'une séance de fractionné : les classiques, plus celles créées dans Coach et sécurité. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanSheet(onDismiss: () -> Unit, onPick: (IntervalPlan?) -> Unit) {
    val c = Palette.colors
    val nav = LocalNav.current
    val mine by load { sportData.intervalPlans }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            SheetTitle("Fractionné guidé")
            Text("La voix annonce chaque étape et le téléphone vibre (utile sans écouteurs).", style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            TrainingPlanBlock(onPick)
            PlanRow("Sans fractionné", "Sortie libre") { onPick(null) }
            (mine.orEmpty() + IntervalPlan.PRESETS).forEach { p -> PlanRow(p.name, p.summary()) { onPick(p) } }
            TextButton(onClick = { onDismiss(); nav.push(Route.Sub(Page.COACH)) }) { Text("Créer une séance…") }
        }
    }
}

@Composable
private fun PlanRow(title: String, sub: String, onClick: () -> Unit) {
    val c = Palette.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = c.text)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
}

/** Plan d'entraînement : la séance du jour en tête, ou le choix d'un plan. */
@Composable
private fun TrainingPlanBlock(onPick: (IntervalPlan?) -> Unit) {
    val c = Palette.colors
    val data = (LocalContext.current.applicationContext as app.monivie.MonivieApp).sportData
    var current by remember { mutableStateOf(data.trainingPlan) }
    var choosing by remember { mutableStateOf(false) }
    Text("PLAN D'ENTRAÎNEMENT", style = MaterialTheme.typography.labelMedium, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
    val cur = current
    if (cur != null && !choosing) {
        val (p, n) = cur
        val s = p.sessions.getOrNull(n)
        if (s != null) {
            PlanRow("${p.name} · semaine ${s.week}/${p.weeks}, séance ${s.number}", s.title + " — touchez pour la faire") { onPick(s.plan) }
            LinearProgressIndicator(progress = { n.toFloat() / p.sessions.size }, color = c.accent, trackColor = c.background,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp))
        } else PlanRow("${p.name} : plan terminé, bravo !", "${p.sessions.size} séances faites") { }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { choosing = true }) { Text("Changer de plan") }
            TextButton(onClick = { data.trainingPlan = null; current = null }) { Text("Arrêter le plan") }
        }
    } else {
        TrainingPlans.ALL.forEach { p ->
            PlanRow(p.name, p.summary) { data.trainingPlan = p to 0; current = p to 0; choosing = false }
        }
    }
    Text("SÉANCES", style = MaterialTheme.typography.labelMedium, color = c.textSecondary, modifier = Modifier.padding(top = 12.dp))
}
