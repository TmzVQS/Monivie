package app.monivie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.data.Fmt
import app.monivie.geo.Podium
import app.monivie.geo.RouteKind
import kotlinx.coroutines.launch

/** Haut de l'onglet Activités : sortie en cours, interrompue, ou « Démarrer » ; classement. */
@Composable
fun SportHeader() {
    val c = Palette.colors
    val nav = LocalNav.current
    val context = LocalContext.current
    val live by app.monivie.geo.Recorder.state.collectAsState()
    TransferCard()
    if (live.active) LiveBanner(live) { nav.push(Route.Record()) }
    else if (app.monivie.geo.Recorder.pending(context)) PendingBanner()
    else StartHero { nav.push(Route.Record()) }
    Spacer(Modifier.height(10.dp))
    LogbookCard()
    Spacer(Modifier.height(10.dp))
    WeatherCard()
    Spacer(Modifier.height(10.dp))
    ProgressCard()
    Spacer(Modifier.height(10.dp))
    TrophiesCard()
    if (Podium.available) {
        Spacer(Modifier.height(10.dp))
        MvCard(onClick = { nav.push(Route.Sub(Page.LEADERBOARD)) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.EmojiEvents, null, tint = androidx.compose.ui.graphics.Color(0xFFF5A524), modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Classement public", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text(if (Podium.joined(context)) "Votre place cette semaine" else "Comparez vos km, sous un pseudo (facultatif)",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.textSecondary)
            }
        }
    }
}

/** Onglet Explorer ou Parcours, avec son titre. */
@Composable
fun SportTab(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text(title, style = MaterialTheme.typography.displaySmall, color = Palette.colors.text,
            modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp))
        content()
    }
}

/** Grande carte « Démarrer une activité » en haut des activités. */
@Composable
fun StartHero(onClick: () -> Unit) {
    val c = Palette.colors
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(c.accent, androidx.compose.ui.graphics.Color(0xFFFF8A4C))))
            .clickable(onClick = onClick).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Démarrer une activité", style = MaterialTheme.typography.titleLarge, color = androidx.compose.ui.graphics.Color.White)
            Text("Course, rando, vélo, VTT, roller… avec le GPS. Tout reste sur votre téléphone.",
                style = MaterialTheme.typography.bodySmall, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f), modifier = Modifier.padding(top = 4.dp))
        }
        Box(Modifier.padding(start = 12.dp).size(54.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.White), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.PlayArrow, "Démarrer", tint = c.accent, modifier = Modifier.size(30.dp))
        }
    }
}

/** Enregistrement en cours (l'écran a été quitté) : on y revient d'un geste. */
@Composable
fun LiveBanner(live: app.monivie.geo.LiveRecording, onClick: () -> Unit) {
    val c = Palette.colors
    MvCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.FiberManualRecord, null, tint = c.accent, modifier = Modifier.size(14.dp))
            Text("  " + live.sport.label + (if (live.status == app.monivie.geo.LiveRecording.Status.PAUSED) " en pause" else " en cours"),
                style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
            Text(kmText(live.distance) + " km · " + app.monivie.geo.RecordService.chrono(live.elapsedMs),
                style = MaterialTheme.typography.titleSmall.merge(TabularNums), color = c.textSecondary)
        }
    }
}

/** Enregistrement interrompu (appli arrêtée par le système) : reprendre ou enregistrer. */
@Composable
fun PendingBanner() {
    val c = Palette.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    MvCard {
        Text("Un enregistrement a été interrompu", style = MaterialTheme.typography.titleMedium, color = c.text)
        Text("Le téléphone a arrêté Moni-sport pendant une activité. La trace jusque-là est gardée.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            Button(onClick = { app.monivie.geo.Recorder.resumePending(context); nav.push(Route.Record()) },
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) { Text("Reprendre") }
            OutlinedButton(onClick = { scope.launch {
                val w = app.monivie.geo.Recorder.finish(context, true)
                w?.trackId?.let { nav.push(Route.Activity(it)) }
            } }) { Text("Enregistrer tel quel", color = c.text) }
        }
    }
}

/** Durée et calories prévues, avec d'où elles viennent. */
@Composable
fun EffortSummary(e: app.monivie.geo.Estimate.Effort, kind: RouteKind, modifier: Modifier = Modifier) {
    val c = Palette.colors
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            BigStat(Fmt.duration(e.seconds / 60), null, if (kind in setOf(RouteKind.HIKING, RouteKind.WALKING, RouteKind.OTHER)) "Marche estimée" else "Durée estimée",
                Modifier.weight(1f), align = Alignment.Start)
            BigStat("≈ " + Fmt.num(e.kcal, 0), "kcal", "Calories actives", Modifier.weight(1f), align = Alignment.Start)
        }
        e.stages?.let { n ->
            Text("Long itinéraire : environ $n étapes de 6 h de marche.", style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 8.dp))
        }
        val how = buildList {
            add(if (e.factor != null) "durée adaptée à votre rythme (" + (if (e.factor >= 1) "+" else "−") + Fmt.num(kotlin.math.abs(e.factor - 1) * 100, 0) + " % par rapport à la référence, d'après vos sorties)"
                else when (kind) {
                    RouteKind.HIKING, RouteKind.WALKING, RouteKind.OTHER -> "durée selon la norme des panneaux de rando (4 km/h, 300 m de montée à l'heure), hors pauses"
                    RouteKind.RUNNING -> "durée à 10 km/h, montées comprises"
                    else -> "durée à allure moyenne, montées comprises"
                })
            add(if (e.weightKnown) "calories pour ${Fmt.num(e.weightKg, 1)} kg (votre dernière pesée)" else "calories pour 70 kg : ajoutez une pesée pour un calcul juste")
        }
        Text(how.joinToString(" ; ").replaceFirstChar { it.uppercase() } + ".", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Moni-vie a des sorties GPS : les reprendre ici (une seule fois). */
@Composable
private fun TransferCard() {
    val c = Palette.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var count by remember { mutableStateOf<app.monivie.transfer.TransferImport.Count?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (!app.monivie.transfer.TransferImport.done(context))
            count = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.monivie.transfer.TransferImport.count(context) }?.takeIf { !it.empty }
    }
    result?.let { r ->
        MvCard { Text(r, style = MaterialTheme.typography.bodyMedium, color = c.text) }
        Spacer(Modifier.height(10.dp))
        return
    }
    val n = count ?: return
    MvCard {
        Text("Reprendre vos sorties de Moni-vie", style = MaterialTheme.typography.titleMedium, color = c.text)
        Text("Moni-vie garde ${n.workouts} sortie${if (n.workouts > 1) "s avec leur trace" else " avec sa trace"}" +
            (if (n.routes > 0) " et ${n.routes} parcours" else "") + ". Moni-sport peut les reprendre, avec la carte Explorer, le classement et les capteurs. " +
            "Tout se passe sur ce téléphone ; rien n'est effacé dans Moni-vie.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            Button(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    result = runCatching { app.monivie.transfer.TransferImport.run(context) }.fold(
                        { r -> "Repris de Moni-vie : ${r.workouts} sortie${if (r.workouts > 1) "s" else ""}, ${r.routes} parcours." },
                        { e -> "Impossible de reprendre les sorties : ${e.message}" })
                    busy = false
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                Text(if (busy) "Reprise…" else "Reprendre")
            }
            OutlinedButton(enabled = !busy, onClick = { app.monivie.transfer.TransferImport.dismiss(context); count = null }) { Text("Non merci", color = c.text) }
        }
    }
    Spacer(Modifier.height(10.dp))
}
