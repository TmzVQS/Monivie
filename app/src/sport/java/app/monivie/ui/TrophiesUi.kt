package app.monivie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.monivie.data.Fmt
import app.monivie.geo.Trophies
import app.monivie.geo.sportData
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val GOLD = Color(0xFFF5A524)

/** Carte d'accueil : défis du mois et trophées gagnés. */
@Composable
fun TrophiesCard() {
    val c = Palette.colors
    var open by remember { mutableStateOf(false) }
    val data by load {
        val ws = sportData.allWorkouts()
        Trophies.challenges(ws, LocalDate.now()) to Trophies.badges(ws, sportData.allLogs().values)
    }
    val (challenges, badges) = data ?: return
    MvCard(onClick = { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.EmojiEvents, null, tint = GOLD, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Défis du mois", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("${challenges.count { it.done }} réussi" + (if (challenges.count { it.done } > 1) "s" else "") + " sur ${challenges.size} · " +
                    "${badges.count { it.earned != null }} trophée" + (if (badges.count { it.earned != null } > 1) "s" else "") + " sur ${badges.size}",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.textSecondary)
        }
        challenges.forEach { ch -> ChallengeRow(ch) }
    }
    if (open) TrophiesDialog(challenges, badges) { open = false }
}

@Composable
private fun ChallengeRow(ch: Trophies.Challenge) {
    val c = Palette.colors
    Column(Modifier.padding(top = 10.dp)) {
        Row {
            Text(ch.title, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (ch.done) "✓ " else "") + Fmt.num(minOf(ch.value, 99_999.0), 0) + " / " + Fmt.num(ch.goal, 0) + " " + ch.unit,
                style = MaterialTheme.typography.bodySmall, color = if (ch.done) GOLD else c.textSecondary)
        }
        LinearProgressIndicator(progress = { ch.progress.toFloat() }, color = if (ch.done) GOLD else c.accent, trackColor = c.background,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

@Composable
private fun TrophiesDialog(challenges: List<Trophies.Challenge>, badges: List<Trophies.Badge>, onDismiss: () -> Unit) {
    val c = Palette.colors
    val fmt = remember { DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRANCE) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = c.background) {
            LazyColumn(Modifier.fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(16.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Fermer", tint = c.text) }
                        Text("Défis et trophées", style = MaterialTheme.typography.headlineSmall, color = c.text)
                    }
                    Text("Calculés sur votre téléphone, à partir de votre historique. Les défis repartent de zéro chaque mois.",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 6.dp))
                    MvCard { Text("Ce mois-ci", style = MaterialTheme.typography.titleMedium, color = c.text); challenges.forEach { ChallengeRow(it) } }
                    Text("Trophées · ${badges.count { it.earned != null }} sur ${badges.size}", style = MaterialTheme.typography.titleMedium, color = c.text,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                }
                items(badges, key = { it.id }) { b ->
                    val got = b.earned != null
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(if (got) GOLD.copy(alpha = 0.22f) else c.card), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.EmojiEvents, null, tint = if (got) GOLD else c.textSecondary.copy(alpha = 0.5f), modifier = Modifier.size(24.dp))
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(b.title, style = MaterialTheme.typography.bodyLarge, color = if (got) c.text else c.textSecondary)
                            Text(if (got) b.detail + " · " + b.earned!!.format(fmt) else b.detail, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                            if (!got) LinearProgressIndicator(progress = { b.progress.toFloat() }, color = c.accent, trackColor = c.card,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}
