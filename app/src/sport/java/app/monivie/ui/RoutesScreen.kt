package app.monivie.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
import app.monivie.geo.geoStore
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import app.monivie.data.Fmt
import app.monivie.data.Sport
import app.monivie.geo.Geo
import app.monivie.geo.GeoFiles
import app.monivie.geo.ParsedTrack
import app.monivie.geo.RouteKind
import app.monivie.geo.SavedRoute
import app.monivie.geo.LoopSport
import app.monivie.geo.Terrain
import app.monivie.geo.Suggestion
import app.monivie.geo.Suggest
import app.monivie.geo.Trail
import app.monivie.geo.Overpass
import app.monivie.geo.Podium
import app.monivie.ui.map.MvMap
import app.monivie.ui.map.mapDark
import app.monivie.ui.map.Marker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** Parcours gardés : importés d'un site, d'OpenStreetMap, tirés d'une séance. */
@Composable
fun RoutesView(bottomPadding: androidx.compose.ui.unit.Dp) {
    val c = Palette.colors
    val nav = LocalNav.current
    val routes by load { db.routes().map { it to Geo.simplify(db.routePoints(it.id), 15.0) } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) nav.importUri = uri }
    var suggest by remember { mutableStateOf(false) }
    if (suggest) SuggestSheet { suggest = false }
    var drawing by remember { mutableStateOf(false) }
    if (drawing) RouteBuilder { drawing = false }
    var strava by remember { mutableStateOf(false) }
    if (strava) StravaImportDialog { strava = false }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF30A46C), Color(0xFF0090FF)))).clickable { suggest = true }.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Me proposer un parcours", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("Une boucle de la distance voulue, depuis là où vous êtes : rando, course, vélo, VTT, roller.",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.9f), modifier = Modifier.padding(top = 4.dp))
                }
                Box(Modifier.padding(start = 12.dp).size(54.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Route, null, tint = Color(0xFF30A46C), modifier = Modifier.size(28.dp))
                }
            }
        }
        item {
            OutlinedButton(onClick = { pick.launch(GeoFiles.mimeTypes) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Default.FileOpen, null, tint = c.accent); Spacer(Modifier.width(8.dp)); Text("Importer un fichier (GPX, FIT, KML…)", color = c.text)
            }
        }
        item {
            OutlinedButton(onClick = { drawing = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Default.Draw, null, tint = c.accent); Spacer(Modifier.width(8.dp)); Text("Tracer un parcours sur la carte", color = c.text)
            }
        }
        item {
            OutlinedButton(onClick = { strava = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Default.History, null, tint = c.accent); Spacer(Modifier.width(8.dp)); Text("Reprendre mon historique Strava", color = c.text)
            }
        }
        item { SitesHelp() }
        val list = routes
        if (list != null && list.isEmpty()) item {
            MvCard {
                Text("Aucun parcours pour l'instant", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Gardez un itinéraire balisé depuis l'onglet Explorer, importez un fichier téléchargé sur un site de randonnée, " +
                    "ou gardez le tracé d'une de vos activités. Vous pourrez ensuite le suivre pendant l'enregistrement.",
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
            }
        }
        items(list.orEmpty(), key = { it.first.id }) { (r, pts) ->
            MvCard(onClick = { nav.push(Route.RouteDetail(r.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)).background(r.kind.color().copy(alpha = 0.10f))) {
                        TrackShape(pts, r.kind.color(), Modifier.fillMaxSize().padding(6.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(r.name, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 2, modifier = Modifier.weight(1f))
                            RouteMenu(r)
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill(r.kind.label, r.kind.color())
                            Text("  " + listOfNotNull(kmText(r.distanceM) + " km", r.ascentM?.let { "D+ " + Fmt.num(it, 0) + " m" }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

/** Comment récupérer le fichier d'un parcours sur les sites connus. */
@Composable
private fun SitesHelp() {
    val c = Palette.colors
    var open by remember { mutableStateOf(false) }
    MvCard(Modifier.animateContentSize(), onClick = { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Route, null, tint = c.accent, modifier = Modifier.size(20.dp))
            Text("  Récupérer un parcours de Visorando, AllTrails, Komoot…", style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = c.textSecondary)
        }
        if (open) {
            Text("Ces sites ne laissent pas d'autres applis lire leurs parcours directement : téléchargez le fichier depuis la page du parcours " +
                "(souvent avec un compte gratuit), puis ouvrez-le avec Moni-sport (depuis la notification de téléchargement, l'appli Fichiers, " +
                "ou « Partager » → Moni-sport). Tous les formats sont lus : GPX, KML, KMZ, TCX, FIT, GeoJSON.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
            listOf(
                "Visorando" to "page de la rando › « Télécharger » › fichier GPX",
                "AllTrails" to "page du sentier › « … » ou « Télécharger » › GPX (selon l'abonnement)",
                "Komoot" to "sur le site, un itinéraire ou une sortie › « … » › « Télécharger GPX »",
                "Wikiloc" to "page de l'itinéraire › « Télécharger » › GPX ou KML",
                "UtagawaVTT" to "fiche de la rando VTT › « Télécharger la trace » (GPX)",
                "Openrunner, Géoportail" to "« Exporter » ou « Télécharger » › GPX",
                "Strava" to "une activité › « … » › « Exporter GPX » (ou export complet du compte : fichiers FIT/GPX)",
                "Garmin, Coros, Wahoo" to "export d'activité en FIT ou GPX depuis leur site ou appli",
            ).distinctBy { it.first }.forEach { (site, how) ->
                Row(Modifier.padding(top = 8.dp)) {
                    Text(site, style = MaterialTheme.typography.labelLarge, color = c.text, modifier = Modifier.width(112.dp))
                    Text(how, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Durée de marche estimée (norme DIN 33466 : 4 km/h, 300 m/h en montée, 500 m/h en descente). */
fun hikingHours(distanceM: Double, up: Double, down: Double): Double {
    val h = distanceM / 1000 / 4
    val v = up / 300 + down / 500
    return max(h, v) + min(h, v) / 2
}

/** Fiche d'un parcours : carte, profil, et le suivre. */
@Composable
fun RouteDetailScreen(id: String) {
    val c = Palette.colors
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by load(id) { db.route(id)?.let { it to db.routePoints(id) } }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(c.background)) {
        val (r, pts) = data ?: return@Box
        val color = r.kind.color()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(400.dp)) {
                    MvMap(Modifier.fillMaxSize(), dark = mapDark(), compassTopDp = 64, onReady = { h ->
                        h.line("route", pts, color, 5f)
                        if (pts.isNotEmpty()) h.markers("ends", listOf(
                            Marker("start", pts.first().lat, pts.first().lon, Color(0xFF30A46C)),
                            Marker("end", pts.last().lat, pts.last().lon, color),
                        ), radius = 6f, labels = false)
                        h.fit(pts, intArrayOf(40, 90, 40, 56))
                    })
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(40.dp).background(Brush.verticalGradient(listOf(Color.Transparent, c.background))))
                    Box(Modifier.statusBarsPadding().padding(12.dp)) { RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour") { nav.pop() } }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Pill(r.kind.label, color)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.name, style = MaterialTheme.typography.headlineSmall, color = c.text, modifier = Modifier.weight(1f).padding(top = 8.dp))
                        Icon(Icons.Default.Edit, "Renommer", tint = c.textSecondary, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { renaming = true }.padding(8.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth()) {
                        BigStat(kmText(r.distanceM), "km", "Distance", Modifier.weight(1f), align = Alignment.Start)
                        BigStat(r.ascentM?.let { Fmt.num(it, 0) } ?: "–", "m", "Dénivelé +", Modifier.weight(1f), align = Alignment.Start)
                        BigStat(r.descentM?.let { Fmt.num(it, 0) } ?: "–", "m", "Dénivelé −", Modifier.weight(1f), align = Alignment.Start)
                    }
                    val effort by load(id, r.kind) { geoStore.effort(r.kind, r.distanceM, r.ascentM ?: 0.0, r.descentM ?: 0.0) }
                    effort?.let { EffortSummary(it, r.kind, Modifier.padding(top = 18.dp)) }
                    r.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 10.dp)) }
                }
            }
            if (pts.any { it.ele != null }) item {
                MvCard(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp)) {
                    Text("Profil d'altitude", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 12.dp))
                    ElevationProfile(pts, color)
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(Icons.Default.IosShare, "Exporter (GPX)", Modifier.weight(1f)) {
                            scope.launch { share(context, writeGpx(context, r.name, pts), "application/gpx+xml") }
                        }
                        ActionButton(Icons.Default.Map, "Organic Maps…", Modifier.weight(1f)) {
                            scope.launch { open(context, writeGpx(context, r.name, pts), "application/gpx+xml") }
                        }
                    }
                    r.url?.let { url -> ActionButton(Icons.Default.OpenInNew, "Page d'origine", Modifier.fillMaxWidth()) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    } }
                    if (!confirmDelete) ActionButton(Icons.Default.DeleteOutline, "Supprimer le parcours", Modifier.fillMaxWidth(), c.bad) { confirmDelete = true }
                    else OutlinedButton(onClick = { scope.launch { withContext(Dispatchers.IO) { app.db.deleteRoute(id) }; app.repo.changed(); nav.pop() } },
                        modifier = Modifier.fillMaxWidth()) { Text("Confirmer la suppression", color = c.bad) }
                    if (r.origin.startsWith("osm:")) Text("Tracé © contributeurs OpenStreetMap (ODbL). Altitude : Copernicus DEM via Open-Meteo.",
                        style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                }
            }
        }
        // Bouton principal, toujours visible
        Button(onClick = { nav.pop(); nav.push(Route.Record(id)) },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
            Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp))
            Text("Suivre ce parcours", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
        }
        if (renaming) {
            var name by remember { mutableStateOf(r.name) }
            AlertDialog(onDismissRequest = { renaming = false }, containerColor = c.card, title = { Text("Renommer") },
                text = { OutlinedTextField(name, { name = it }, singleLine = true) },
                confirmButton = { TextButton(onClick = { scope.launch { withContext(Dispatchers.IO) { app.db.renameRoute(id, name.trim().ifEmpty { r.name }) }; app.repo.changed() }; renaming = false }) { Text("OK", color = c.accent) } },
                dismissButton = { TextButton(onClick = { renaming = false }) { Text("Annuler", color = c.textSecondary) } })
        }
    }
}

/** Import d'un fichier reçu : séance (horodatée) ou parcours. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImportSheet(uri: Uri, onDismiss: () -> Unit) {
    val c = Palette.colors
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tracks by remember { mutableStateOf<List<ParsedTrack>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var fileName by remember { mutableStateOf("") }
    var asActivity by remember { mutableStateOf(true) }
    var sport by remember { mutableStateOf(Sport.HIKING) }
    var kind by remember { mutableStateOf(RouteKind.HIKING) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(uri) {
        try {
            val (name, bytes) = withContext(Dispatchers.IO) {
                val n = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                    if (cur.moveToFirst()) cur.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
                val b = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Fichier illisible.")
                if (b.size > 60_000_000) error("Fichier trop gros.")
                n to b
            }
            fileName = name
            val t = withContext(Dispatchers.Default) { GeoFiles.parse(bytes, name) }
            tracks = t
            asActivity = t.all { it.timed }
            t.firstNotNullOfOrNull { it.sport }?.let { sport = it; kind = RouteKind.forSport(it) }
                ?: guessKind(name)?.let { kind = it; sport = it.sport }
        } catch (e: Exception) { error = e.message ?: "Fichier illisible." }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text("Importer", style = MaterialTheme.typography.headlineSmall, color = c.text)
            Text(fileName, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            val list = tracks
            when {
                error != null -> Text(error!!, color = c.bad, style = MaterialTheme.typography.bodyMedium)
                list == null -> CircularProgressIndicator(color = c.accent)
                else -> {
                    list.forEach { t ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(c.field)) {
                                TrackShape(t.points, if (asActivity) c.accent else kind.color(), Modifier.fillMaxSize().padding(6.dp))
                            }
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(t.name ?: fileName.substringBeforeLast('.'), style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 2)
                                val (up, _) = Geo.climb(t.points)
                                Text(listOfNotNull(kmText(Geo.length(t.points)) + " km", if (t.points.any { it.ele != null }) "D+ " + Fmt.num(up, 0) + " m" else null,
                                    t.points.first().t?.let { Fmt.dayYear(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate()) })
                                    .joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val canActivity = list.all { it.timed }
                    if (canActivity) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(asActivity, { asActivity = true }, { Text("Une activité faite") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent.copy(alpha = 0.18f)))
                        FilterChip(!asActivity, { asActivity = false }, { Text("Un parcours à suivre") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent.copy(alpha = 0.18f)))
                    }
                    Text(if (asActivity) "Elle rejoint vos activités (heure, durée, allure, calories), comme si elle avait été enregistrée ici."
                        else "Il rejoint vos parcours : vous pourrez le suivre pendant un enregistrement, l'exporter ou l'ouvrir dans une appli de cartes.",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (asActivity) GPS_SPORTS.forEach { s ->
                            FilterChip(s == sport, { sport = s }, { Text(s.label) }, leadingIcon = { Icon(s.icon(), null, Modifier.size(16.dp)) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent.copy(alpha = 0.18f)))
                        } else RouteKind.entries.forEach { k ->
                            FilterChip(k == kind, { kind = k }, { Text(k.label) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = k.color().copy(alpha = 0.2f)))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            var lastId: String? = null; var skipped = 0
                            for (t in list) {
                                if (asActivity) {
                                    val w = app.geoStore.importActivity(t, sport)
                                    if (w == null) skipped++ else lastId = w.trackId
                                } else {
                                    val name = t.name ?: fileName.substringBeforeLast('.')
                                    lastId = app.geoStore.saveRoute(name, kind, "fichier:$fileName", Geo.simplify(t.points, 1.5), note = t.description).id
                                }
                            }
                            busy = false
                            if (asActivity) app.scope.launch { Podium.syncQuietly(app) }
                            onDismiss()
                            if (skipped > 0 && lastId == null) toast(context, "Cette activité est déjà dans Moni-sport.")
                            lastId?.let { nav.push(if (asActivity) Route.Activity(it) else Route.RouteDetail(it)) }
                        }
                    }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = c.onAccent, strokeWidth = 2.dp)
                        else Text(if (asActivity) "Ajouter à mes activités" else "Garder le parcours")
                    }
                }
            }
        }
    }
}

private fun guessKind(name: String): RouteKind? {
    val n = name.lowercase()
    return when {
        "vtt" in n || "mtb" in n -> RouteKind.MTB
        "velo" in n || "vélo" in n || "bike" in n || "cyclo" in n -> RouteKind.BIKE
        "course" in n || "run" in n || "trail" in n -> RouteKind.RUNNING
        "rando" in n || "hike" in n || "gr" in n.split(Regex("[^a-z0-9]")) -> RouteKind.HIKING
        else -> null
    }
}

/** « Me proposer un parcours » : boucles calculées depuis ma position, et itinéraires balisés proches. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SuggestSheet(onDismiss: () -> Unit) {
    val c = Palette.colors
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sport by remember { mutableStateOf(LoopSport.HIKING) }
    var km by remember { mutableStateOf(sport.defaultKm.toFloat()) }
    var terrain by remember { mutableStateOf(Terrain.ANY) }
    var here by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loops by remember { mutableStateOf<List<Suggestion>>(emptyList()) }
    var trails by remember { mutableStateOf<List<Trail>>(emptyList()) }
    LaunchedEffect(Unit) { currentLocation(context) { la, lo -> if (here == null) here = la to lo } }

    fun propose() {
        val (la, lo) = here ?: run { error = "Position inconnue : autorisez la position et sortez à découvert un instant."; return }
        busy = true; error = null; loops = emptyList(); trails = emptyList()
        scope.launch {
            runCatching { Suggest.loops(sport, la, lo, km.toDouble(), terrain) }.onSuccess { loops = it }.onFailure { error = it.message }
            busy = false
        }
        scope.launch { runCatching { Suggest.markedTrails(sport, la, lo, km.toDouble()) }.onSuccess { trails = it } }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text("Me proposer un parcours", style = MaterialTheme.typography.headlineSmall, color = c.text)
            Text(if (here == null) "Recherche de votre position…" else "Des boucles qui partent d'ici et y reviennent, sur les chemins et petites routes.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LoopSport.entries.forEach { s ->
                    FilterChip(s == sport, { sport = s; km = s.defaultKm.toFloat(); loops = emptyList(); trails = emptyList() }, { Text(s.label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = s.kind.color().copy(alpha = 0.2f)))
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(Fmt.num(km.toDouble(), 0), style = TabularNums.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold), color = c.text)
                Text(" km environ", style = MaterialTheme.typography.titleMedium, color = c.textSecondary, modifier = Modifier.padding(bottom = 6.dp))
            }
            androidx.compose.material3.Slider(km, { km = kotlin.math.round(it) }, valueRange = sport.range.first.toFloat()..sport.range.last.toFloat(),
                colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent))
            Text("Relief", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
            Chips(Terrain.entries, terrain, { it.label }, { terrain = it; loops = emptyList() }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Button(enabled = !busy && here != null, onClick = { propose() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                if (busy) { CircularProgressIndicator(Modifier.size(18.dp), color = c.onAccent, strokeWidth = 2.dp); Text("  Calcul des boucles…") }
                else Text(if (loops.isEmpty()) "Proposer des boucles" else "D'autres propositions")
            }
            error?.let { Text(it, color = c.bad, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            loops.forEach { s ->
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.field.copy(alpha = 0.6f)).clickable(enabled = !saving) {
                    saving = true
                    scope.launch {
                        val name = "Boucle ${sport.label.lowercase()} de ${kmText(s.distanceM)} km"
                        val r = app.geoStore.saveRoute(name, sport.kind, "proposition:brouter", s.points, note = "Boucle proposée par Moni-sport (calcul BRouter sur OpenStreetMap). Vérifiez sur place que les chemins sont praticables.")
                        saving = false; onDismiss(); nav.push(Route.RouteDetail(r.id))
                    }
                }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)).background(sport.kind.color().copy(alpha = 0.1f))) {
                        TrackShape(s.points, sport.kind.color(), Modifier.fillMaxSize().padding(6.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        val roller = sport == LoopSport.ROLLER
                        val e by load(s, sport) { geoStore.effort(if (roller) RouteKind.BIKE else sport.kind, s.distanceM, s.ascentM, Geo.climb(s.points).second, roller) }
                        Text(kmText(s.distanceM) + " km · D+ " + Fmt.num(s.ascentM, 0) + " m", style = MaterialTheme.typography.titleMedium, color = c.text)
                        Text(listOfNotNull(e?.let { "≈ " + Fmt.duration(it.seconds / 60) }, e?.let { "≈ " + Fmt.num(it.kcal, 0) + " kcal" },
                            "vers le " + direction(s.heading)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    Text("Garder", style = MaterialTheme.typography.labelLarge, color = c.accent)
                }
            }
            if (trails.isNotEmpty()) {
                Text("Itinéraires balisés de cette longueur", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
                trails.forEach { t ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(enabled = !saving) {
                        saving = true
                        scope.launch {
                            runCatching {
                                val g = Overpass.trailGeometry(t.relationId)
                                app.geoStore.saveRoute(t.name, t.kind.kind, "osm:relation/${t.relationId}", g, t.osmUrl, t.description)
                            }.onSuccess { r -> onDismiss(); nav.push(Route.RouteDetail(r.id)) }.onFailure { error = it.message }
                            saving = false
                        }
                    }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Pill(t.kind.label, androidx.compose.ui.graphics.Color(t.kind.color))
                        Text("  " + t.name, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(t.distanceKm?.let { Fmt.num(it, 1) + " km" } ?: "", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    }
                }
            }
            if (saving) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = c.accent, strokeWidth = 2.dp)
                Text("  Enregistrement du parcours…", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
    }
}

private fun direction(deg: Int): String = listOf("nord", "nord-est", "est", "sud-est", "sud", "sud-ouest", "ouest", "nord-ouest")[((deg + 22) % 360) / 45]


/** Menu d'un parcours dans la liste : renommer, supprimer (avec confirmation). */
@Composable
private fun RouteMenu(r: SavedRoute) {
    val c = Palette.colors
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    Box {
        Icon(Icons.Default.MoreVert, "Options", tint = c.textSecondary,
            modifier = Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable { open = true }.padding(4.dp))
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = c.card) {
            androidx.compose.material3.DropdownMenuItem({ Text("Renommer") }, { open = false; renaming = true },
                leadingIcon = { Icon(Icons.Default.Edit, null) })
            androidx.compose.material3.DropdownMenuItem({ Text("Supprimer", color = c.bad) }, { open = false; confirm = true },
                leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = c.bad) })
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, containerColor = c.card,
        title = { Text("Supprimer « ${r.name} » ?") }, text = { Text("Le parcours est retiré de la liste. Vos activités ne changent pas.") },
        confirmButton = { TextButton(onClick = { confirm = false; scope.launch { withContext(Dispatchers.IO) { app.db.deleteRoute(r.id) }; app.repo.changed() } }) { Text("Supprimer", color = c.bad) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Annuler", color = c.textSecondary) } })
    if (renaming) {
        var name by remember { mutableStateOf(r.name) }
        AlertDialog(onDismissRequest = { renaming = false }, containerColor = c.card, title = { Text("Renommer") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { renaming = false; scope.launch { withContext(Dispatchers.IO) { app.db.renameRoute(r.id, name.trim().ifEmpty { r.name }) }; app.repo.changed() } }) { Text("OK", color = c.accent) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Annuler", color = c.textSecondary) } })
    }
}
