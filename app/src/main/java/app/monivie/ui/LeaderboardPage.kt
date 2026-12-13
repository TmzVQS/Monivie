package app.monivie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.monivie.data.Fmt
import app.monivie.geo.Podium
import kotlinx.coroutines.launch

/** Réglages / Sport › Classement public (facultatif, sous un pseudo). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LeaderboardPage() {
    val c = Palette.colors
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val joined = remember(version) { Podium.joined(context) }
    when {
        !Podium.available -> MvCard {
            Text("Bientôt", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("Le classement public n'est pas encore en service dans cette version.", style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
        }
        !joined -> JoinCard { version++ }
        else -> Board { version++ }
    }
}

@Composable
private fun WhatIsShared() {
    val c = Palette.colors
    Text("Ce qui est partagé", style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.padding(top = 10.dp))
    Text("• Votre pseudo, et votre département si vous le choisissez.\n" +
        "• Pour chaque jour et chaque sport : kilomètres, dénivelé positif, nombre de sorties, temps en mouvement.\n" +
        "• Seulement les sorties enregistrées au GPS ou importées d'un fichier.\n\n" +
        "Jamais vos traces, vos heures, vos lieux, votre nom ni vos données de santé. Pas d'e-mail ni de mot de passe : " +
        "vous pouvez tout effacer du serveur à tout moment.",
        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun JoinCard(onDone: () -> Unit) {
    val c = Palette.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pseudo by remember { mutableStateOf("") }
    var zone by remember { mutableStateOf("") }
    var pickZone by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFFF5A524), Color(0xFFE5484D)))).padding(20.dp)) {
            Column {
                Icon(Icons.Default.EmojiEvents, null, tint = Color.White, modifier = Modifier.size(34.dp))
                Text("Classement public", style = MaterialTheme.typography.headlineSmall, color = Color.White, modifier = Modifier.padding(top = 6.dp))
                Text("Comparez vos kilomètres et votre dénivelé de la semaine, du mois ou de l'année, en France ou dans votre département.",
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.92f), modifier = Modifier.padding(top = 4.dp))
            }
        }
        MvCard {
            OutlinedTextField(pseudo, { pseudo = it.take(24); error = null }, label = { Text("Pseudo (affiché à tous)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = { pickZone = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(if (zone.isEmpty()) "Département (facultatif)" else Podium.zoneName(zone), color = c.text)
            }
            WhatIsShared()
            error?.let { Text(it, color = c.bad, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            Button(enabled = !busy && pseudo.trim().length >= 3, onClick = {
                busy = true
                scope.launch {
                    runCatching { Podium.join(context, pseudo, zone) }.onSuccess { onDone() }.onFailure { error = it.message }
                    busy = false
                }
            }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(50.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = c.onAccent, strokeWidth = 2.dp) else Text("Rejoindre le classement")
            }
        }
    }
    if (pickZone) ZoneDialog(zone, { zone = it }) { pickZone = false }
}

@Composable
private fun ZoneDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val c = Palette.colors
    var q by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, containerColor = c.card, title = { Text("Département") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, label = { Text("Chercher (nom ou numéro)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 340.dp).padding(top = 8.dp)) {
                    item { Text("Aucun (classement national seulement)", color = if (current.isEmpty()) c.accent else c.text, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(""); onDismiss() }.padding(vertical = 10.dp)) }
                    items(Podium.departements.filter { (k, n) -> q.isBlank() || k.startsWith(q.trim(), true) || n.contains(q.trim(), true) }) { (k, n) ->
                        Text(if (k == "autre") n else "$k  $n", color = if (k == current) c.accent else c.text, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().clickable { onPick(k); onDismiss() }.padding(vertical = 10.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer", color = c.textSecondary) } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Board(onLeft: () -> Unit) {
    val c = Palette.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sport by rememberSaveable { mutableStateOf("course") }
    var period by rememberSaveable { mutableStateOf("semaine") }
    var measure by rememberSaveable { mutableStateOf("km") }
    var local by rememberSaveable { mutableStateOf(false) }
    var board by remember { mutableStateOf<Podium.Board?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val myZone = Podium.zone(context)
    LaunchedEffect(Unit) { runCatching { Podium.sync(context) } }
    LaunchedEffect(sport, period, measure, local) {
        loading = true; error = null
        runCatching { Podium.board(context, sport, period, measure, if (local) myZone else "") }.onSuccess { board = it }.onFailure { error = it.message }
        loading = false
    }
    fun fmt(v: Double) = when (measure) { "km" -> Fmt.num(v, if (v < 100) 1 else 0) + " km"; "dplus" -> Fmt.num(v, 0) + " m"; else -> Fmt.num(v, 0) + " sortie" + if (v >= 2) "s" else "" }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCard {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Podium.sports.forEach { (k, l) ->
                    FilterChip(k == sport, { sport = k }, { Text(l) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent.copy(alpha = 0.18f)))
                }
            }
            Spacer(Modifier.height(8.dp))
            Chips(listOf("semaine", "mois", "annee"), period, { mapOf("semaine" to "Semaine", "mois" to "Mois", "annee" to "Année")[it]!! }, { period = it }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Chips(listOf("km", "dplus", "sorties"), measure, { mapOf("km" to "Distance", "dplus" to "Dénivelé", "sorties" to "Sorties")[it]!! }, { measure = it }, Modifier.fillMaxWidth())
            if (myZone.isNotEmpty() && myZone != "autre") {
                Spacer(Modifier.height(8.dp))
                Chips(listOf(false, true), local, { if (it) Podium.zoneName(myZone) else "France" }, { local = it }, Modifier.fillMaxWidth())
            }
        }
        val b = board
        if (b != null) {
            // Ma place, en grand
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(c.accent, Color(0xFFFF8A4C)))).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(Podium.pseudo(context), style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("Du ${Fmt.dayShort(b.from)} au ${Fmt.dayShort(b.to)} · ${b.count} participant${if (b.count > 1) "s" else ""}",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.9f))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(b.myRank?.let { "${it}${if (it == 1) "er" else "e"}" } ?: "–", style = MaterialTheme.typography.headlineMedium.merge(TabularNums), color = Color.White)
                    Text(b.myValue?.let { fmt(it) } ?: "pas encore de sortie", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.9f))
                }
            }
            MvCard {
                if (b.lines.isEmpty()) Text("Personne n'a encore de sortie sur cette période.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                b.lines.forEachIndexed { i, l ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (l.me) c.accent.copy(alpha = 0.10f) else Color.Transparent)
                        .padding(vertical = 8.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val medal = when (l.rank) { 1 -> Color(0xFFF5C518); 2 -> Color(0xFFB8C0CC); 3 -> Color(0xFFCD7F32); else -> null }
                        Box(Modifier.size(32.dp).clip(CircleShape).background(medal ?: c.field), contentAlignment = Alignment.Center) {
                            Text(l.rank.toString(), style = MaterialTheme.typography.labelLarge, color = if (medal != null) Color(0xFF1C2024) else c.text)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(l.pseudo, style = MaterialTheme.typography.bodyLarge, color = c.text, maxLines = 1)
                            if (l.zone.isNotEmpty() && !local) Text(Podium.zoneName(l.zone), style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 1)
                        }
                        Text(fmt(l.value), style = MaterialTheme.typography.titleSmall.merge(TabularNums), color = c.text, textAlign = TextAlign.End)
                    }
                    if (i < b.lines.lastIndex) HorizontalDivider(color = c.separator.copy(alpha = 0.5f))
                }
            }
        }
        if (loading && b == null) CircularProgressIndicator(color = c.accent, modifier = Modifier.padding(8.dp))
        error?.let { Text(it, color = c.bad, style = MaterialTheme.typography.bodyMedium) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { editing = true }, modifier = Modifier.weight(1f)) { Text("Pseudo, département", color = c.text) }
            OutlinedButton(onClick = { leaving = true }, modifier = Modifier.weight(1f)) { Text("Quitter", color = c.bad) }
        }
        Text("Seules les sorties enregistrées au GPS ou importées comptent. Les totaux sont envoyés après chaque sortie ; les chiffres impossibles sont écartés par le serveur.",
            style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
    }

    if (editing) {
        var pseudo by remember { mutableStateOf(Podium.pseudo(context)) }
        var zone by remember { mutableStateOf(myZone) }
        var pick by remember { mutableStateOf(false) }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { editing = false }, containerColor = c.card, title = { Text("Mon profil public") },
            text = {
                Column {
                    OutlinedTextField(pseudo, { pseudo = it.take(24) }, label = { Text("Pseudo") }, singleLine = true)
                    OutlinedButton(onClick = { pick = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(if (zone.isEmpty()) "Aucun département" else Podium.zoneName(zone), color = c.text)
                    }
                    err?.let { Text(it, color = c.bad, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton(onClick = { scope.launch { runCatching { Podium.update(context, pseudo, zone) }.onSuccess { editing = false; onLeft() }.onFailure { err = it.message } } }) { Text("Enregistrer", color = c.accent) } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Annuler", color = c.textSecondary) } })
        if (pick) ZoneDialog(zone, { zone = it }) { pick = false }
    }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false }, containerColor = c.card, title = { Text("Quitter le classement ?") },
        text = { Text("Votre pseudo et tous vos totaux seront effacés du serveur. Vos activités restent sur le téléphone.") },
        confirmButton = { TextButton(onClick = { scope.launch { runCatching { Podium.leave(context) }.onSuccess { leaving = false; onLeft() }.onFailure { error = it.message; leaving = false } } }) { Text("Tout effacer", color = c.bad) } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Annuler", color = c.textSecondary) } })
}
