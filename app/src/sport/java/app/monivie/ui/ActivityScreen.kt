package app.monivie.ui

import app.monivie.geo.RunDynamics
import app.monivie.geo.Weather
import app.monivie.geo.TopSpeed
import app.monivie.geo.Jumps
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
import app.monivie.geo.geoStore
import app.monivie.geo.sportData
import app.monivie.geo.Gear
import app.monivie.geo.Lap
import app.monivie.geo.Climbs
import app.monivie.geo.Laps
import app.monivie.geo.Privacy
import app.monivie.geo.Segments
import app.monivie.geo.SportData
import app.monivie.geo.Training
import app.monivie.ui.map.MapHandle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.clickable
import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.data.WorkoutExtra
import app.monivie.data.Fmt
import app.monivie.data.Energy
import app.monivie.data.Sources
import app.monivie.data.Sport
import app.monivie.geo.Geo
import app.monivie.geo.GeoFiles
import app.monivie.geo.GeoPoint
import app.monivie.geo.Podium
import app.monivie.ui.map.MvMap
import app.monivie.ui.map.mapDark
import app.monivie.ui.map.Marker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private class ActivityModel(
    val row: WorkoutRow, val points: List<GeoPoint>, val laps: List<Lap>, val effort: Double,
    val segments: List<SportData.SegmentResult>, val gear: List<Gear>, val gearId: String?,
    val similar: List<SportData.SimilarRun> = emptyList(),
    val feel: SportData.Feel = SportData.Feel(null, ""),
    val trophies: List<String> = emptyList(),
    val photos: List<String> = emptyList(),
    val weather: String? = null,
)

/** Une séance avec sa trace : carte, chiffres, profil, kilomètres, records. */
@Composable
fun ActivityScreen(trackId: String) {
    val c = Palette.colors
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val model by load(trackId) {
        val w = repo.workoutByTrack(trackId) ?: return@load null
        val pts = db.track(trackId)
        val sd = sportData
        ActivityModel(WorkoutRow(w, repo.workoutEnergy(w)), pts, Laps.of(pts, sd.laps(trackId)), sd.effortOf(w, prefs.birthDate),
            sd.segmentResults(trackId), sd.gear.filter { !it.retired || it.id == sd.gearOf(w.id) }, sd.gearOf(w.id),
            runCatching { sd.similar(w, pts) }.getOrDefault(emptyList()), sd.feelOf(w.id), sd.newTrophies(w.id), sd.photosOf(w.id),
            if (pts.isEmpty()) null else sd.weatherOf(w.id) ?: sd.forecast?.let(Weather::parse)
                ?.let { f -> Weather.at(f, (w.start.toEpochMilli() + w.end.toEpochMilli()) / 2) }
                ?.let { h -> Weather.line(h).also { sd.setWeather(w.id, it) } })
    }
    val m = model
    var confirmDelete by remember { mutableStateOf(false) }
    var savedRoute by remember { mutableStateOf<String?>(null) }
    var handle by remember { mutableStateOf<MapHandle?>(null) }
    var picking by remember { mutableStateOf<Pick?>(null) }

    Box(Modifier.fillMaxSize().background(c.background)) {
        if (m == null) return@Box
        val w = m.row.w
        val pts = m.points
        val splits = remember(pts) { Geo.splits(pts) }
        val climbs = remember(pts) { Climbs.of(pts) }
        val moving = remember(pts) { Geo.movingSeconds(pts).takeIf { it > 0 } ?: (w.minutes * 60) }
        val top = remember(pts) { TopSpeed.of(pts, w.sport) }
        val jumpList by load(trackId, "sauts") { sportData.jumps(trackId) }
        val bests by load(trackId, "records") { geoStore.bestEfforts(w, pts) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(380.dp)) {
                    MvMap(Modifier.fillMaxSize(), dark = mapDark(), compassTopDp = 64, onReady = { h ->
                        handle = h
                        h.line("trace", pts, c.accent, 5f)
                        if (pts.isNotEmpty()) h.markers("ends", listOf(
                            Marker("start", pts.first().lat, pts.first().lon, Color(0xFF30A46C)),
                            Marker("end", pts.last().lat, pts.last().lon, c.accent),
                        ), radius = 6f, labels = false)
                        h.fit(pts, intArrayOf(40, 90, 40, 56))
                    })
                    // Fondu vers le contenu
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(40.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, c.background))))
                    Box(Modifier.statusBarsPadding().padding(12.dp)) { RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour") { nav.pop() } }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                            Icon(w.sport.icon(), null, tint = c.accent, modifier = Modifier.size(22.dp))
                        }
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(w.title ?: w.sport.label, style = MaterialTheme.typography.headlineSmall, color = c.text)
                            val z = w.start.atZone(ZoneId.systemDefault())
                            Text(Fmt.dayLong(z.toLocalDate()) + " à " + z.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")) + " · " + w.sport.label,
                                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                        }
                    }
                    if (m.trophies.isNotEmpty()) Row(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(androidx.compose.ui.graphics.Color(0xFFF5A524).copy(alpha = 0.18f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(androidx.compose.material.icons.Icons.Default.EmojiEvents, null, tint = androidx.compose.ui.graphics.Color(0xFFF5A524), modifier = Modifier.size(24.dp))
                        Text((if (m.trophies.size > 1) "Nouveaux trophées : " else "Nouveau trophée : ") + m.trophies.joinToString(", "),
                            style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.padding(start = 10.dp))
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth()) {
                        BigStat(kmText(w.distanceM ?: 0.0), "km", "Distance", Modifier.weight(1f), align = Alignment.Start)
                        BigStat(durationText(moving), null, "Temps", Modifier.weight(1f), align = Alignment.Start)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth()) {
                        val avg = (w.distanceM ?: 0.0) / moving
                        val (v, u) = speedOrPace(w.sport, avg)
                        BigStat(v, u, if (w.sport.usesPace) "Allure moy." else "Vitesse moy.", Modifier.weight(1f), align = Alignment.Start)
                        BigStat(Fmt.num(w.ascentM ?: 0.0, 0), "m", "Dénivelé +", Modifier.weight(1f), align = Alignment.Start)
                    }
                    // Vitesse max (sur 5 s) : ce qui compte en skate, BMX, roller, VTT en descente
                    // Masquée si la trace ne colle pas à la distance annoncée (montre) : une « max » sous la moyenne n'a pas de sens
                    val vmax = top?.takeIf { it >= (w.distanceM ?: 0.0) / moving }
                    val jumps = remember(jumpList) { jumpList?.let { Jumps.summary(it) }?.takeIf { it.count > 0 } }
                    if (vmax != null || jumps != null) {
                        Spacer(Modifier.height(14.dp))
                        Row(Modifier.fillMaxWidth()) {
                            vmax?.let { v -> BigStat(Fmt.num(v * 3.6, 1), "km/h", "Vitesse max", Modifier.weight(1f), align = Alignment.Start) }
                            jumps?.let { j ->
                                BigStat(j.count.toString(), null, "Sauts" + (j.longest?.let { l -> " · max " + Fmt.num(l.air, 1) + " s ~" + Fmt.num(l.height * 100, 0) + " cm" } ?: ""),
                                    Modifier.weight(1f), align = Alignment.Start)
                            }
                            if (vmax == null || jumps == null) Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth()) {
                        BigStat(Fmt.num(m.row.energy.activeKcal, 0), "kcal", "Calories actives", Modifier.weight(1f), align = Alignment.Start)
                        w.avgHr?.let { BigStat(Fmt.num(it, 0), "bpm", "FC moyenne", Modifier.weight(1f), align = Alignment.Start) }
                            ?: BigStat(Fmt.num(m.effort, 0), null, "Effort", Modifier.weight(1f), align = Alignment.Start)
                    }
                    if (w.avgHr != null) {
                        Spacer(Modifier.height(14.dp))
                        Row(Modifier.fillMaxWidth()) {
                            BigStat(Fmt.num(m.effort, 0), null, "Effort", Modifier.weight(1f), align = Alignment.Start)
                            w.maxHr?.let { BigStat(Fmt.num(it, 0), "bpm", "FC max.", Modifier.weight(1f), align = Alignment.Start) } ?: Spacer(Modifier.weight(1f))
                        }
                    }
                    Text(effortWord(m.effort) + (when {
                        w.avgHr != null -> " (d'après le pouls)."
                        m.feel.rpe != null -> " (d'après votre ressenti)."
                        else -> " (estimé d'après le sport et la vitesse ; notez votre ressenti pour l'affiner)."
                    }),
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
                    Text(m.row.energy.method.text, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
                    if (m.gear.isNotEmpty()) GearPicker(m.gear, m.gearId, w.sport.icon()) { id -> scope.launch(Dispatchers.IO) { app.sportData.setGear(w.id, id) } }
                    ActivityWeather(m, w)
                    PhotosRow(m.photos) { l -> scope.launch(Dispatchers.IO) { app.sportData.setPhotos(w.id, l) } }
                    FeelEditor(m.feel) { f -> scope.launch(Dispatchers.IO) { app.sportData.setFeel(w.id, f) } }
                }
            }
            if (pts.any { it.ele != null }) item {
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp)) {
                    Text("Profil d'altitude", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 12.dp))
                    ElevationProfile(pts, c.accent)
                }
            }
            val cads = pts.mapNotNull { it.cad?.takeIf { c -> c > 0 } }
            val pows = pts.mapNotNull { it.power }
            // Mesures de la montre (puissance, foulée…), sauf celles déjà calculées depuis la trace
            val extras = WorkoutExtra.entries.mapNotNull { x -> w.extras[x.key]?.let { x to it } }.filter { (x, _) ->
                !(pows.isNotEmpty() && (x == WorkoutExtra.POWER || x == WorkoutExtra.MAX_POWER)) && !(cads.isNotEmpty() && x == WorkoutExtra.CADENCE)
            }
            if (extras.isNotEmpty()) item {
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    Text("Mesures de la montre", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 10.dp))
                    extras.chunked(2).forEachIndexed { i, row ->
                        if (i > 0) Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { (x, v) -> BigStat(Fmt.num(v, x.decimals), x.unit, x.label, Modifier.weight(1f), align = Alignment.Start) }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            if (cads.isNotEmpty() || pows.isNotEmpty()) item {
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    Text("Capteurs", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 10.dp))
                    Row(Modifier.fillMaxWidth()) {
                        if (cads.isNotEmpty()) BigStat(Fmt.num(cads.average(), 0), if (w.sport.usesPace) "pas/min" else "tr/min", "Cadence moy.", Modifier.weight(1f), align = Alignment.Start)
                        if (pows.isNotEmpty()) {
                            BigStat(Fmt.num(pows.average(), 0), "W", "Puissance moy.", Modifier.weight(1f), align = Alignment.Start)
                            BigStat(Fmt.num(pows.max(), 0), "W", "Puissance max.", Modifier.weight(1f), align = Alignment.Start)
                        }
                    }
                }
            }
            if (w.sport in setOf(Sport.RUNNING, Sport.TRAIL, Sport.TREADMILL)) {
                item { remember(pts) { RunDynamics.of(pts) }?.let { RunDynamicsCard(it) } }
            }
            if (pts.count { it.hr != null } > 30) item {
                val age = app.prefs.birthDate?.let { Energy.age(it, w.start.atZone(ZoneId.systemDefault()).toLocalDate()) }
                // FC max : formule de Tanaka (208 − 0,7 × âge), ou la plus haute mesurée si l'âge est inconnu
                val maxHr = age?.let { 208 - 0.7 * it } ?: (pts.mapNotNull { it.hr }.max() / 0.95)
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    Text("Zones cardio", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 10.dp))
                    HeartZones(pts, maxHr, if (age != null) "FC max estimée : ${Fmt.num(maxHr, 0)} bpm (formule de Tanaka, d'après votre âge)."
                        else "FC max estimée d'après cette séance : indiquez votre date de naissance (Réglages › Profil) pour des zones plus justes.")
                }
            }
            if (splits.size >= 2) item {
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    Text("Kilomètre par kilomètre", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 12.dp))
                    SplitsTable(splits, w.sport, c.accent)
                }
            }
            if (climbs.isNotEmpty()) item {
                val cum = remember(pts) { Geo.cumulative(pts) }
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    Text("Montées", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 8.dp))
                    climbs.forEach { cl ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable { handle?.line("choix", pts.subList(cl.from, cl.to + 1), Color(0xFF3E9BEA), 7f) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Au km " + kmText(cum[cl.from]) + " · " + kmText(cl.meters) + " km à " + Fmt.num(cl.grade, 1) + " %",
                                    style = MaterialTheme.typography.bodyLarge, color = c.text)
                                Text("+" + Fmt.num(cl.gain, 0) + " m" + (cl.category?.let { " · $it" } ?: "") +
                                    (cl.seconds?.takeIf { it > 0 }?.let { s -> " · " + Fmt.num(cl.gain / s * 3600, 0) + " m/h" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                            cl.seconds?.let { Text(durationText(it), style = MaterialTheme.typography.titleMedium.merge(TabularNums), color = c.text) }
                        }
                    }
                    Text("Touchez une montée pour la voir sur la carte.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
                }
            }
            if (m.laps.size >= 2) item {
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    Text("Tours", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 8.dp))
                    m.laps.forEach { l ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${l.number}", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.width(28.dp))
                            Text(kmText(l.meters) + " km", style = MaterialTheme.typography.bodyMedium.merge(TabularNums), color = c.text, modifier = Modifier.weight(1f))
                            val (v, u) = speedOrPace(w.sport, l.speed)
                            Text("$v $u", style = MaterialTheme.typography.bodyMedium.merge(TabularNums), color = c.textSecondary, modifier = Modifier.weight(1f))
                            l.avgHr?.let { Text(Fmt.num(it, 0) + " bpm", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(end = 10.dp)) }
                            Text(durationText(l.seconds), style = MaterialTheme.typography.titleSmall.merge(TabularNums), color = c.text)
                        }
                    }
                }
            }
            if (m.similar.size >= 2) item {
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    val mine = m.similar.first { it.w.id == w.id }.moving
                    val rank = m.similar.count { it.moving < mine - 0.5 } + 1
                    Text("Sur ce parcours", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text("Fait ${m.similar.size} fois · " + if (rank == 1) "votre meilleur temps !" else "${rank}e temps sur ${m.similar.size}",
                        style = MaterialTheme.typography.bodySmall, color = if (rank == 1) Color(0xFFF5A524) else c.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
                    val fmt = DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.FRENCH)
                    m.similar.take(8).forEach { r ->
                        val me = r.w.id == w.id
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !me) { r.w.trackId?.let { nav.push(Route.Activity(it)) } }
                            .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(fmt.format(r.w.start.atZone(java.time.ZoneId.systemDefault())) + if (me) " · celle-ci" else "",
                                style = MaterialTheme.typography.bodyLarge, color = if (me) c.accent else c.text, modifier = Modifier.weight(1f))
                            val (v, u) = speedOrPace(r.w.sport, (r.w.distanceM ?: 0.0) / r.moving)
                            Text("$v $u", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(end = 12.dp))
                            Text(durationText(r.moving), style = MaterialTheme.typography.titleMedium.merge(TabularNums), color = if (me) c.accent else c.text)
                        }
                    }
                }
            }
            if (m.segments.isNotEmpty()) item {
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    Text("Segments", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 8.dp))
                    m.segments.forEach { r ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { nav.push(Route.Sub(Page.SEGMENTS)) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.EmojiEvents, null, tint = if (r.rank == 1) Color(0xFFF5A524) else c.separator, modifier = Modifier.size(20.dp))
                            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(r.segment.name, style = MaterialTheme.typography.bodyLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(kmText(r.segment.meters) + " km · " + when {
                                    r.count == 1 -> "premier passage"
                                    r.rank == 1 -> "record personnel !"
                                    else -> "${r.rank}e sur ${r.count} · record " + durationText(r.best)
                                }, style = MaterialTheme.typography.labelSmall, color = if (r.rank == 1 && r.count > 1) Color(0xFFF5A524) else c.textSecondary)
                            }
                            Text(durationText(r.effort.seconds), style = MaterialTheme.typography.titleMedium.merge(TabularNums), color = c.text)
                        }
                    }
                }
            }
            bests?.takeIf { it.isNotEmpty() }?.let { list -> item {
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    Text("Meilleurs efforts", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 10.dp))
                    list.forEach { b ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.EmojiEvents, null, tint = if (b.isRecord) Color(0xFFF5A524) else c.separator, modifier = Modifier.size(20.dp))
                            Text(b.label, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.padding(start = 10.dp).weight(1f))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(durationText(b.seconds), style = MaterialTheme.typography.titleMedium.merge(TabularNums), color = c.text)
                                Text(when {
                                    b.isRecord && b.previous != null -> "Record ! −" + durationText(b.previous - b.seconds)
                                    b.isRecord -> "Premier record"
                                    b.previous != null -> "record : " + durationText(b.previous)
                                    else -> ""
                                }, style = MaterialTheme.typography.labelSmall, color = if (b.isRecord) Color(0xFFF5A524) else c.textSecondary)
                            }
                        }
                    }
                }
            } }
            item {
                Column(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(Icons.Default.Image, "Partager une image", Modifier.fillMaxWidth()) {
                        scope.launch {
                            val hide = withContext(Dispatchers.IO) { app.sportData.privacyMeters }
                            share(context, writeShareCard(context, w, Privacy.hideEnds(pts, hide.toDouble()), moving), "image/png")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(Icons.Default.IosShare, "Exporter (GPX)", Modifier.weight(1f)) {
                            scope.launch {
                                val hide = withContext(Dispatchers.IO) { app.sportData.privacyMeters }
                                share(context, writeGpx(context, w.title ?: w.sport.label, Privacy.hideEnds(pts, hide.toDouble()), w.sport), "application/gpx+xml")
                            }
                        }
                        ActionButton(Icons.Default.BookmarkAdd, savedRoute ?: "Garder le parcours", Modifier.weight(1f)) {
                            scope.launch { app.geoStore.routeFromActivity(w)?.let { savedRoute = "Parcours gardé" } }
                        }
                    }
                    if (pts.size >= 10) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(Icons.Default.Timeline, "Créer un segment", Modifier.weight(1f)) { picking = Pick.SEGMENT }
                        if (w.source == Sources.GPS || w.source == Sources.IMPORT)
                            ActionButton(Icons.Default.ContentCut, "Rogner", Modifier.weight(1f)) { picking = Pick.TRIM }
                    }
                    ActionButton(Icons.Default.Map, "Ouvrir dans une appli de cartes (Organic Maps…)", Modifier.fillMaxWidth()) {
                        scope.launch { open(context, writeGpx(context, w.title ?: w.sport.label, pts, w.sport), "application/gpx+xml") }
                    }
                    Text("Source : " + Sources.label(w.source), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
                    if (!confirmDelete) ActionButton(Icons.Default.DeleteOutline, "Supprimer l'activité", Modifier.fillMaxWidth(), c.bad) { confirmDelete = true }
                    else OutlinedButton(onClick = { scope.launch { withContext(Dispatchers.IO) { app.sportData.forget(w) }; app.repo.deleteWorkout(w); app.scope.launch { Podium.syncQuietly(app) }; nav.pop() } }, modifier = Modifier.fillMaxWidth()) {
                        Text("Confirmer la suppression (trace comprise)", color = c.bad)
                    }
                }
            }
        }
        picking?.let { kind ->
            RangeSheet(kind, w.sport, pts, onPreview = { a, b -> handle?.line("choix", pts.subList(a, b + 1), Color(0xFF3E9BEA), 7f) },
                onDismiss = { picking = null; handle?.line("choix", emptyList(), Color(0xFF3E9BEA), 7f) }) { a, b, name ->
                scope.launch {
                    if (kind == Pick.SEGMENT) app.sportData.createSegment(name, w.sport, Segments.cut(pts, a, b))
                    else app.geoStore.trim(w, a, b)
                    picking = null
                    handle?.line("choix", emptyList(), Color(0xFF3E9BEA), 7f)
                    if (kind == Pick.TRIM) { nav.pop(); nav.push(Route.Activity(trackId)) }
                }
            }
        }
    }
}

private enum class Pick { SEGMENT, TRIM }

private fun effortWord(e: Double) = when {
    e < 25 -> "Effort léger"
    e < 75 -> "Effort modéré"
    e < 150 -> "Gros effort"
    e < 250 -> "Effort très dur"
    else -> "Effort extrême"
}

/** Ressenti (1 à 10, comme Strava) et note personnelle : comment c'était, les sensations, la météo… */
@Composable
private fun FeelEditor(feel: SportData.Feel, onSave: (SportData.Feel) -> Unit) {
    val c = Palette.colors
    var rpe by remember(feel) { mutableStateOf(feel.rpe) }
    var note by remember(feel) { mutableStateOf(feel.note) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    Column(Modifier.padding(top = 14.dp)) {
        Text("Ressenti" + (rpe?.let { " · $it/10 · " + Training.feelWord(it) } ?: ""), style = MaterialTheme.typography.labelLarge, color = c.text)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 1..10) {
                val on = rpe != null && i <= rpe!!
                Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (on) c.accent.copy(alpha = 0.35f + 0.065f * i) else c.field.copy(alpha = 0.6f))
                    .clickable { rpe = if (rpe == i) null else i; onSave(SportData.Feel(rpe, note)) },
                    contentAlignment = Alignment.Center) {
                    Text(i.toString(), style = MaterialTheme.typography.labelMedium, color = if (on) c.onAccent else c.textSecondary)
                }
            }
        }
        OutlinedTextField(note, { note = it }, label = { Text("Note (sensations, météo, terrain…)") },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 1, maxLines = 5)
        if (note.trim() != feel.note) TextButton(onClick = { focus.clearFocus(); onSave(SportData.Feel(rpe, note)) }, modifier = Modifier.align(Alignment.End)) {
            Text("Enregistrer la note", color = c.accent)
        }
    }
}

/** Matériel de cette sortie (chaussures, vélo) : les km s'ajoutent à son compteur. */
@Composable
private fun GearPicker(list: List<Gear>, current: String?, icon: ImageVector, onPick: (String?) -> Unit) {
    val c = Palette.colors
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(top = 10.dp)) {
        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(c.field.copy(alpha = 0.6f)).clickable { open = true }
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = c.accent, modifier = Modifier.size(18.dp))
            Text("  " + (list.firstOrNull { it.id == current }?.name ?: "Choisir le matériel"), style = MaterialTheme.typography.labelLarge, color = c.text)
        }
        DropdownMenu(open, { open = false }) {
            list.forEach { g -> DropdownMenuItem({ Text(g.name) }, onClick = { open = false; onPick(g.id) }) }
            DropdownMenuItem({ Text("Aucun") }, onClick = { open = false; onPick(null) })
        }
    }
}

/** Choix d'un morceau de la trace (segment à créer, ou partie à garder), vu en bleu sur la carte. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RangeSheet(kind: Pick, sport: Sport, pts: List<GeoPoint>, onPreview: (Int, Int) -> Unit, onDismiss: () -> Unit, onDone: (Int, Int, String) -> Unit) {
    val c = Palette.colors
    val cum = remember(pts) { Geo.cumulative(pts) }
    val total = cum.last()
    var range by remember { mutableStateOf(if (kind == Pick.TRIM) 0f..total.toFloat() else (total * 0.2).toFloat()..(total * 0.6).toFloat()) }
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun index(m: Float) = cum.indexOfFirst { it >= m }.let { if (it < 0) pts.lastIndex else it }
    val a = index(range.start); val b = index(range.endInclusive).coerceAtLeast(a + 1).coerceAtMost(pts.lastIndex)
    LaunchedEffect(a, b) { onPreview(a, b) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(if (kind == Pick.SEGMENT) "Créer un segment" else "Rogner l'activité", style = MaterialTheme.typography.headlineSmall, color = c.text)
            Text(if (kind == Pick.SEGMENT) "Choisissez le début et la fin (en bleu sur la carte). Chaque passage, dans vos sorties passées et à venir, sera chronométré."
                else "Gardez seulement la partie en bleu : la distance, le temps, le dénivelé et les records sont recalculés. Le reste de la trace est effacé.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            RangeSlider(range, { range = it }, valueRange = 0f..total.toFloat())
            Row(Modifier.fillMaxWidth()) {
                Text("De " + kmText(cum[a]) + " km", style = MaterialTheme.typography.labelLarge, color = c.text, modifier = Modifier.weight(1f))
                Text("à " + kmText(cum[b]) + " km · " + kmText(cum[b] - cum[a]) + " km", style = MaterialTheme.typography.labelLarge, color = c.text)
            }
            if (kind == Pick.SEGMENT) OutlinedTextField(name, { name = it }, label = { Text("Nom (la côte, le tour du lac…)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            val tooShort = kind == Pick.SEGMENT && cum[b] - cum[a] < 200
            if (tooShort) Text("Un segment fait au moins 200 m.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
            Button(onClick = { busy = true; onDone(a, b, name.ifBlank { "Segment · " + sport.label.lowercase() }) },
                enabled = !busy && !tooShort, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(52.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                Text(if (busy) "Un instant…" else if (kind == Pick.SEGMENT) "Créer le segment" else "Garder cette partie")
            }
        }
    }
}

@Composable
fun ActionButton(icon: ImageVector, text: String, modifier: Modifier = Modifier, tint: Color? = null, onClick: () -> Unit) {
    val c = Palette.colors
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
        Icon(icon, null, tint = tint ?: c.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = tint ?: c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelLarge)
    }
}

/** Fichier GPX dans le cache partagé (pour « Partager » ou « Ouvrir avec »). */
suspend fun writeGpx(context: Context, name: String, points: List<GeoPoint>, sport: Sport? = null): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safe = name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "trace" }.take(60)
    File(dir, "$safe.gpx").apply { writeText(GeoFiles.toGpx(name, points, sport)) }
}

/** Le temps qu'il faisait : déjà noté, sinon cherché une fois (Open-Meteo garde deux jours en arrière). */
@Composable
private fun ActivityWeather(m: ActivityModel, w: app.monivie.data.Workout) {
    val c = Palette.colors
    val app = LocalApp.current
    var line by remember(w.id) { mutableStateOf(m.weather) }
    LaunchedEffect(w.id) {
        val p = m.points.firstOrNull() ?: return@LaunchedEffect
        if (line != null || w.start.isBefore(java.time.Instant.now().minus(java.time.Duration.ofDays(2)))) return@LaunchedEffect
        runCatching {
            val j = Weather.fetch(p.lat, p.lon)
            val h = Weather.parse(j)?.let { Weather.at(it, (w.start.toEpochMilli() + w.end.toEpochMilli()) / 2) }
            if (h != null) {
                val l = Weather.line(h)
                kotlinx.coroutines.withContext(Dispatchers.IO) { app.sportData.forecast = j; app.sportData.setWeather(w.id, l) }
                line = l
            }
        }
    }
    line?.let { Text("Météo : $it", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp)) }
}

/** Dynamique de course : foulée (vitesse ÷ cadence), cadence, leur évolution par kilomètre et un conseil. */
@Composable
private fun RunDynamicsCard(d: RunDynamics.Result) {
    val c = Palette.colors
    MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
        Text("Dynamique de course", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 10.dp))
        Row(Modifier.fillMaxWidth()) {
            BigStat(Fmt.num(d.stride, 2), "m", "Longueur de foulée", Modifier.weight(1f), align = Alignment.Start)
            BigStat(Fmt.num(d.cadence, 0), "pas/min", "Cadence en courant", Modifier.weight(1f), align = Alignment.Start)
        }
        if (d.kms.size >= 2) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                listOf("Km", "Allure", "Cadence", "Foulée").forEach { Text(it, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, modifier = Modifier.weight(1f)) }
            }
            d.kms.forEach { k ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text("${k.index}", style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
                    Text("%d'%02d\"".format(k.paceSec.toInt() / 60, k.paceSec.toInt() % 60), style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
                    Text(Fmt.num(k.cadence, 0), style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
                    Text(Fmt.num(k.stride, 2) + " m", style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
                }
            }
        }
        d.advice.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp)) }
        Text("Cadence du capteur ou du téléphone (dans une poche ou un brassard), vitesse du GPS.", style = MaterialTheme.typography.labelSmall,
            color = c.textSecondary.copy(alpha = 0.7f), modifier = Modifier.padding(top = 8.dp))
    }
}
