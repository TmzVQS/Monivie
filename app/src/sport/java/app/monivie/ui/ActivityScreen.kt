package app.monivie.ui

import app.monivie.geo.geoStore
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

private class ActivityModel(val row: WorkoutRow, val points: List<GeoPoint>)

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
        ActivityModel(WorkoutRow(w, repo.workoutEnergy(w)), db.track(trackId))
    }
    val m = model
    var confirmDelete by remember { mutableStateOf(false) }
    var savedRoute by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(c.background)) {
        if (m == null) return@Box
        val w = m.row.w
        val pts = m.points
        val splits = remember(pts) { Geo.splits(pts) }
        val moving = remember(pts) { Geo.movingSeconds(pts).takeIf { it > 0 } ?: (w.minutes * 60) }
        val bests by load(trackId, "records") { geoStore.bestEfforts(w, pts) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(380.dp)) {
                    MvMap(Modifier.fillMaxSize(), dark = mapDark(), compassTopDp = 64, onReady = { h ->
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
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth()) {
                        BigStat(Fmt.num(m.row.energy.activeKcal, 0), "kcal", "Calories actives", Modifier.weight(1f), align = Alignment.Start)
                        w.avgHr?.let { BigStat(Fmt.num(it, 0), "bpm", "FC moyenne", Modifier.weight(1f), align = Alignment.Start) }
                            ?: Spacer(Modifier.weight(1f))
                    }
                    Text(m.row.energy.method.text, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(Icons.Default.IosShare, "Exporter (GPX)", Modifier.weight(1f)) {
                            scope.launch { share(context, writeGpx(context, w.title ?: w.sport.label, pts, w.sport), "application/gpx+xml") }
                        }
                        ActionButton(Icons.Default.BookmarkAdd, savedRoute ?: "Garder le parcours", Modifier.weight(1f)) {
                            scope.launch { app.geoStore.routeFromActivity(w)?.let { savedRoute = "Parcours gardé" } }
                        }
                    }
                    ActionButton(Icons.Default.Map, "Ouvrir dans une appli de cartes (Organic Maps…)", Modifier.fillMaxWidth()) {
                        scope.launch { open(context, writeGpx(context, w.title ?: w.sport.label, pts, w.sport), "application/gpx+xml") }
                    }
                    Text("Source : " + Sources.label(w.source), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
                    if (!confirmDelete) ActionButton(Icons.Default.DeleteOutline, "Supprimer l'activité", Modifier.fillMaxWidth(), c.bad) { confirmDelete = true }
                    else OutlinedButton(onClick = { scope.launch { app.repo.deleteWorkout(w); app.scope.launch { Podium.syncQuietly(app) }; nav.pop() } }, modifier = Modifier.fillMaxWidth()) {
                        Text("Confirmer la suppression (trace comprise)", color = c.bad)
                    }
                }
            }
        }
    }
}

@Composable
fun ActionButton(icon: ImageVector, text: String, modifier: Modifier = Modifier, tint: Color? = null, onClick: () -> Unit) {
    val c = Palette.colors
    OutlinedButton(onClick = onClick, modifier = modifier.height(48.dp), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
        Icon(icon, null, tint = tint ?: c.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = tint ?: c.text, maxLines = 1, style = MaterialTheme.typography.labelLarge)
    }
}

/** Fichier GPX dans le cache partagé (pour « Partager » ou « Ouvrir avec »). */
suspend fun writeGpx(context: Context, name: String, points: List<GeoPoint>, sport: Sport? = null): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safe = name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "trace" }.take(60)
    File(dir, "$safe.gpx").apply { writeText(GeoFiles.toGpx(name, points, sport)) }
}
