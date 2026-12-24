package app.monivie.ui

import app.monivie.geo.BRouterLocal
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.monivie.data.Fmt
import app.monivie.geo.Geo
import app.monivie.geo.GeoStore
import app.monivie.geo.Podium
import app.monivie.geo.GeoPoint
import app.monivie.geo.LoopSport
import app.monivie.geo.RouteDraft
import app.monivie.geo.Suggest
import app.monivie.geo.geoStore
import app.monivie.ui.map.MapHandle
import app.monivie.ui.map.Marker
import app.monivie.ui.map.MvMap
import app.monivie.ui.map.mapDark
import kotlinx.coroutines.launch

/**
 * Tracer un parcours à la main : chaque touche sur la carte ajoute un point. Les points sont reliés
 * en suivant les chemins (BRouter, gratuit, s'il y a du réseau) ou en ligne droite (hors ligne,
 * pratique hors sentier). Le parcours gardé se suit ensuite comme les autres.
 */
@Composable
fun RouteBuilder(onDismiss: () -> Unit) {
    val c = Palette.colors
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val draft = remember { RouteDraft() }
    var version by remember { mutableIntStateOf(0) }   // redessine après chaque changement du brouillon
    var sport by remember { mutableStateOf(LoopSport.RUNNING) }
    var follow by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }
    var handle by remember { mutableStateOf<MapHandle?>(null) }
    var centered by remember { mutableStateOf(false) }
    val offline = remember { BRouterLocal.installed(context) }

    fun addPoint(p: GeoPoint) {
        val prev = draft.waypoints.lastOrNull()
        if (prev == null || !follow) { draft.add(p); version++; return }
        busy = true
        scope.launch {
            val leg = runCatching { Suggest.path(sport, prev, p) }
                .onFailure { note = "Pas de chemin calculé (${it.message ?: "réseau ?"}) : ce tronçon est en ligne droite." }
                .onSuccess { note = null }.getOrNull()
            draft.add(p, leg); version++; busy = false
        }
    }

    LaunchedEffect(handle) {
        if (handle != null && !centered) currentLocation(context) { la, lo -> if (!centered && draft.isEmpty) { centered = true; handle?.center(la, lo, 14.0, animate = false) } }
    }
    LaunchedEffect(handle, version) {
        val h = handle ?: return@LaunchedEffect
        val pts = draft.points
        if (pts.size >= 2) h.line("trace", pts, sport.kind.color(), 5f) else h.remove("trace")
        h.markers("points", draft.waypoints.mapIndexed { i, p ->
            Marker("p$i", p.lat, p.lon, if (i == 0) Color(0xFF30A46C) else sport.kind.color())
        }, radius = 6f, labels = false)
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(c.background)) {
            MvMap(Modifier.fillMaxSize(), dark = mapDark(), compassTopDp = 72, onReady = { handle = it },
                onClick = { _, ll -> if (!busy) addPoint(GeoPoint(ll.latitude, ll.longitude)) })
            Row(Modifier.statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Icons.Default.Close, "Fermer") { onDismiss() }
                Spacer(Modifier.width(10.dp))
                Text(if (draft.isEmpty) "Touchez la carte pour poser le départ" else "Touchez la carte pour continuer",
                    style = MaterialTheme.typography.labelLarge, color = c.text,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(c.card.copy(alpha = 0.92f)).padding(horizontal = 14.dp, vertical = 8.dp))
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(c.card).navigationBarsPadding().padding(16.dp)) {
                val pts = remember(version) { draft.points }
                val meters = remember(version) { draft.meters }
                val up = remember(version) { pts.takeIf { p -> p.any { it.ele != null } }?.let { Geo.climb(it).first } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(kmText(meters) + " km" + (up?.let { " · D+ " + Fmt.num(it, 0) + " m" } ?: ""),
                            style = MaterialTheme.typography.titleLarge.merge(TabularNums), color = c.text)
                        Text("${draft.waypoints.size} point" + (if (draft.waypoints.size > 1) "s" else ""), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = c.accent, strokeWidth = 2.dp)
                    TextButton(enabled = !busy && !draft.isEmpty, onClick = { draft.undo(); version++ }) {
                        Icon(Icons.AutoMirrored.Filled.Undo, "Annuler le dernier point", tint = if (!busy && !draft.isEmpty) c.text else c.textSecondary.copy(alpha = 0.4f))
                    }
                    TextButton(enabled = !busy && draft.waypoints.size >= 2, onClick = { addPoint(draft.waypoints.first()) }) {
                        Icon(Icons.Default.Loop, "Revenir au départ", tint = if (!busy && draft.waypoints.size >= 2) c.text else c.textSecondary.copy(alpha = 0.4f))
                    }
                    TextButton(enabled = !busy && !draft.isEmpty, onClick = { draft.clear(); version++ }) {
                        Icon(Icons.Default.DeleteOutline, "Tout effacer", tint = if (!busy && !draft.isEmpty) c.text else c.textSecondary.copy(alpha = 0.4f))
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LoopSport.entries.forEach { s ->
                        FilterChip(s == sport, { sport = s; version++ }, { Text(s.label) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = s.kind.color().copy(alpha = 0.2f)))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Suivre les chemins", style = MaterialTheme.typography.bodyLarge, color = c.text)
                        Text(if (!follow) "Ligne droite, hors ligne" else if (offline) "Calcul hors ligne avec l'appli BRouter" else "Calcul BRouter en ligne (installez l'appli BRouter pour le hors ligne)",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    Switch(follow, { follow = it }, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                }
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.bad, modifier = Modifier.padding(top = 4.dp)) }
                Button(enabled = !busy && pts.size >= 2, onClick = { naming = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                    Text("Garder ce parcours")
                }
            }
        }
        if (naming) {
            var name by remember { mutableStateOf("Parcours ${sport.label.lowercase()} de ${kmText(draft.meters)} km") }
            var saving by remember { mutableStateOf(false) }
            AlertDialog(onDismissRequest = { if (!saving) naming = false }, containerColor = c.card, title = { Text("Nom du parcours") },
                text = { OutlinedTextField(name, { name = it }, singleLine = true) },
                confirmButton = {
                    TextButton(enabled = !saving, onClick = {
                        saving = true
                        scope.launch {
                            val r = app.geoStore.saveRoute(name.trim(), sport.kind, "trace:main", draft.points,
                                note = if (follow) "Tracé dans Moni-sport (chemins calculés par BRouter sur OpenStreetMap). Vérifiez sur place que les chemins sont praticables." else null)
                            naming = false; onDismiss(); nav.push(Route.RouteDetail(r.id))
                        }
                    }) { Text("Garder", color = c.accent) }
                },
                dismissButton = { TextButton(enabled = !saving, onClick = { naming = false }) { Text("Annuler", color = c.textSecondary) } })
        }
    }
}

/**
 * Reprendre son historique Strava : l'archive .zip demandée sur strava.com est lue ici, en entier,
 * sans compte ni réseau. Les sorties déjà là sont sautées : on peut relancer sans doublons.
 */
@Composable
fun StravaImportDialog(onDismiss: () -> Unit) {
    val c = Palette.colors
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0 to 0) }
    var result by remember { mutableStateOf<GeoStore.ArchiveResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; error = null; result = null
        scope.launch {
            runCatching {
                app.geoStore.importStravaArchive({ context.contentResolver.openInputStream(uri) ?: error("Fichier illisible.") }) { d, t ->
                    scope.launch { progress = d to t }
                }
            }.onSuccess { result = it; app.scope.launch { Podium.syncQuietly(app) } }
                .onFailure { error = it.message ?: "Archive illisible." }
            busy = false
        }
    }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, containerColor = c.card,
        title = { Text("Reprendre mon historique Strava") },
        text = {
            Column {
                when {
                    busy -> {
                        val (d, t) = progress
                        Text(if (t > 0) "Import : $d / $t sorties…" else "Lecture de l'archive…", style = MaterialTheme.typography.bodyMedium, color = c.text)
                        androidx.compose.material3.LinearProgressIndicator(progress = { if (t > 0) d.toFloat() / t else 0f }, color = c.accent,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                        Text("Gardez cet écran ouvert. Une grosse archive peut prendre quelques minutes.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
                    }
                    result != null -> {
                        val r = result!!
                        Text("${r.added + r.withoutTrack} sortie" + (if (r.added + r.withoutTrack > 1) "s ajoutées" else " ajoutée") +
                            (if (r.withoutTrack > 0) " (dont ${r.withoutTrack} sans trace GPS)" else "") + ".",
                            style = MaterialTheme.typography.bodyLarge, color = c.text)
                        if (r.already > 0) Text("${r.already} déjà dans Moni-sport, laissée" + (if (r.already > 1) "s" else "") + " telle" + (if (r.already > 1) "s" else "") + " quelle" + (if (r.already > 1) "s" else "") + ".",
                            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
                        if (r.unreadable > 0) Text("${r.unreadable} fichier" + (if (r.unreadable > 1) "s" else "") + " sans trace lisible, ignoré" + (if (r.unreadable > 1) "s" else "") + ".",
                            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
                        Text("Records, bilan de l'année, forme et carte de chaleur en tiennent compte.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
                    }
                    else -> {
                        Text("1. Sur strava.com : Paramètres › Mon compte › Télécharger ou supprimer votre compte › Demander votre archive.\n" +
                            "2. Strava envoie un lien par e-mail : téléchargez le .zip sur ce téléphone.\n" +
                            "3. Choisissez-le ici. Tout est lu sur le téléphone : traces, sports, noms, et les séances sans GPS.",
                            style = MaterialTheme.typography.bodyMedium, color = c.text)
                        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.bad, modifier = Modifier.padding(top = 8.dp)) }
                    }
                }
            }
        },
        confirmButton = {
            if (!busy) TextButton(onClick = { if (result != null) onDismiss() else pick.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) {
                Text(if (result != null) "Terminé" else "Choisir l'archive (.zip)", color = c.accent)
            }
        },
        dismissButton = { if (!busy && result == null) TextButton(onClick = onDismiss) { Text("Annuler", color = c.textSecondary) } })
}
