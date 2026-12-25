package app.monivie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.monivie.geo.Tutorial

/** Carte d'entrée du tutoriel, en tête de l'onglet Débuter. */
@Composable
fun TutorialRow(onClick: () -> Unit) {
    val c = Palette.colors
    MenuCard { MenuRow(Icons.Default.School, c.accent, "Prise en main de Moni-sport", "Chaque onglet expliqué, et les mots du sport en clair", onClick = onClick) }
}

@Composable
fun TutorialDetail(bottomPadding: Dp, onBack: () -> Unit) {
    val c = Palette.colors
    val nav = LocalNav.current
    Column {
    TopAppBar(title = { Text("Prise en main") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } })
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding + 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(Tutorial.STEPS) { i, s ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.card).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = c.onAccent)
                    }
                    Text(s.title, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(start = 10.dp))
                }
                Text(s.what, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 8.dp))
                s.how.forEach { h ->
                    Row(Modifier.padding(top = 6.dp)) {
                        Text("•", style = MaterialTheme.typography.bodyMedium, color = c.accent, modifier = Modifier.width(18.dp))
                        Text(h, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    }
                }
                s.tab?.let { t -> Tab.entries.firstOrNull { it.name == t } }?.let { tab ->
                    TextButton(onClick = { nav.tab = tab }, modifier = Modifier.padding(top = 10.dp)) { Text("Ouvrir « ${tab.label} »") }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.card).padding(16.dp)) {
                Text("Les mots du sport", style = MaterialTheme.typography.titleMedium, color = c.text)
                Tutorial.WORDS.forEach { (w, d) ->
                    Text(w, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = c.text, modifier = Modifier.padding(top = 10.dp))
                    Text(d, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
            }
        }
    }
    }
}
