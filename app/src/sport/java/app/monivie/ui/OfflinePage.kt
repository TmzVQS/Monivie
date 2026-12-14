package app.monivie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.data.Fmt
import app.monivie.geo.Geo
import app.monivie.geo.OfflineMaps
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** Réglages › Cartes hors ligne : zones gardées, taille, mise à jour, suppression. */
@Composable
fun OfflinePage() {
    val c = Palette.colors
    val context = LocalContext.current
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var zones by remember { mutableStateOf<List<OfflineMaps.Zone>?>(null) }
    val progress by OfflineMaps.progress.collectAsState()
    LaunchedEffect(reload, progress?.finished) { zones = OfflineMaps.zones(context) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCard {
            Text("Cartes sans réseau", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("Dans Sport › Explorer, cadrez la zone voulue puis touchez le bouton de téléchargement. Chaque zone (jusqu'à environ " +
                "80 × 80 km) garde les fonds clair et sombre, jusqu'au niveau des chemins. Les cartes viennent d'OpenFreeMap " +
                "(© OpenMapTiles, données © OpenStreetMap), sans compte ni pistage.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
        }
        val list = zones
        MvCard {
            when {
                list == null -> CircularProgressIndicator(color = c.accent, modifier = Modifier.size(24.dp))
                list.isEmpty() -> Text("Aucune zone gardée pour l'instant.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                else -> list.forEachIndexed { i, z ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(z.name, style = MaterialTheme.typography.bodyLarge, color = c.text)
                            val w = Geo.distance(z.bounds.centerLat, z.bounds.west, z.bounds.centerLat, z.bounds.east) / 1000
                            val h = Geo.distance(z.bounds.south, z.bounds.centerLon, z.bounds.north, z.bounds.centerLon) / 1000
                            Text(listOf(
                                Fmt.num(w, 0) + " × " + Fmt.num(h, 0) + " km",
                                Fmt.num(z.bytes / 1_048_576.0, 1) + " Mo",
                                if (z.complete) "complète" else "incomplète",
                                Fmt.dayYear(Instant.ofEpochMilli(z.created).atZone(ZoneId.systemDefault()).toLocalDate()),
                            ).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = if (z.complete) c.textSecondary else c.bad)
                        }
                        IconButton(onClick = {
                            scope.launch { OfflineMaps.delete(z); app.scope.launch { OfflineMaps.download(context, z.name, z.bounds) } ; reload++ }
                        }) { Icon(Icons.Default.Refresh, "Mettre à jour", tint = c.textSecondary) }
                        IconButton(onClick = { scope.launch { OfflineMaps.delete(z); reload++ } }) { Icon(Icons.Default.DeleteOutline, "Supprimer", tint = c.bad) }
                    }
                    if (i < list.lastIndex) HorizontalDivider(color = c.separator)
                }
            }
        }
        progress?.let { p ->
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(16.dp)) {
                Text(p.error ?: if (p.finished) "« ${p.name} » est prête." else "Téléchargement de « ${p.name} »… ${if (p.required > 0) p.done * 100 / p.required else 0} %",
                    style = MaterialTheme.typography.bodyMedium, color = if (p.error != null) c.bad else c.text)
            }
        }
    }
}
