package app.monivie.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.geo.PairedSensor
import app.monivie.geo.SensorKind
import app.monivie.geo.Sensors

fun SensorKind.icon(): ImageVector = when (this) {
    SensorKind.HEART -> Icons.Default.Favorite
    SensorKind.CYCLING -> Icons.AutoMirrored.Filled.DirectionsBike
    SensorKind.POWER -> Icons.Default.Bolt
    SensorKind.RUNNING -> Icons.AutoMirrored.Filled.DirectionsRun
}

/** Réglages › Capteurs : ceinture cardio, cadence, puissance, foulée (Bluetooth standard). */
@Composable
fun SensorsPage() {
    val c = Palette.colors
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val paired = remember(version) { Sensors.paired(context) }
    var scanning by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf(Sensors.granted(context)) }
    val found by Sensors.found.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        granted = r.values.all { it }
        if (granted) scanning = Sensors.startScan(context)
    }
    val enableBt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (granted) scanning = Sensors.startScan(context) }
    DisposableEffect(Unit) { onDispose { Sensors.stopScan(context) } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCard {
            Text("Capteurs Bluetooth", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("Ceinture ou brassard cardio, capteur de cadence ou de vitesse vélo, capteur de puissance, capteur de foulée : " +
                "tous ceux qui suivent la norme Bluetooth (Polar, Garmin HRM, Wahoo, Decathlon, Coospo, Magene…). " +
                "Une fois associés, ils se connectent tout seuls pendant vos enregistrements : pouls, cadence et puissance " +
                "s'affichent en direct et rejoignent la trace.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
            Text("Astuce : de nombreuses montres peuvent aussi « diffuser » le pouls en Bluetooth (option « Diffusion de la fréquence cardiaque »).",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
        }

        MvCard {
            Text("Associés", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 6.dp))
            if (paired.isEmpty()) Text("Aucun capteur pour l'instant.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            paired.forEachIndexed { i, s ->
                SensorRow(s.kind.icon(), s.name, s.kind.label) {
                    IconButton(onClick = { Sensors.forget(context, s); version++ }) { Icon(Icons.Default.DeleteOutline, "Oublier", tint = c.bad) }
                }
                if (i < paired.lastIndex) HorizontalDivider(color = c.separator)
            }
        }

        MvCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rechercher", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
                if (scanning) CircularProgressIndicator(Modifier.size(18.dp), color = c.accent, strokeWidth = 2.dp)
            }
            Text("Portez la ceinture (elle s'allume au contact de la peau) ou faites tourner le pédalier, puis lancez la recherche.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            when {
                !Sensors.available(context) -> Text("Ce téléphone n'a pas de Bluetooth.", color = c.bad, style = MaterialTheme.typography.bodyMedium)
                !scanning -> Button(onClick = {
                    when {
                        !granted -> ask.launch(Sensors.permissions())
                        !Sensors.enabled(context) -> runCatching { enableBt.launch(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                        else -> scanning = Sensors.startScan(context)
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Bluetooth, null); Text("  Rechercher des capteurs")
                }
                else -> TextButton(onClick = { Sensors.stopScan(context); scanning = false }) { Text("Arrêter la recherche", color = c.textSecondary) }
            }
            if (scanning && found.isEmpty()) Text("Recherche en cours…", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
            found.forEach { f ->
                for (k in f.kinds) {
                    val already = paired.any { it.address == f.address && it.kind == k }
                    SensorRow(k.icon(), f.name, k.label + " · signal " + signal(f.rssi)) {
                        if (already) Text("Associé", style = MaterialTheme.typography.labelLarge, color = c.good)
                        else TextButton(onClick = { Sensors.pair(context, PairedSensor(f.address, f.name, k)); version++ }) { Text("Associer", color = c.accent) }
                    }
                }
            }
        }
    }
}

private fun signal(rssi: Int) = when { rssi > -60 -> "fort"; rssi > -80 -> "moyen"; else -> "faible" }

@Composable
private fun SensorRow(icon: ImageVector, title: String, subtitle: String, trailing: @Composable () -> Unit) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.accent, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        trailing()
    }
}

/** Zones cardio (en % de la FC max) : temps passé dans chacune. */
@Composable
fun HeartZones(points: List<app.monivie.geo.GeoPoint>, maxHr: Double, explanation: String) {
    val c = Palette.colors
    val names = listOf("Récupération" to 0.5, "Endurance" to 0.6, "Tempo" to 0.7, "Seuil" to 0.8, "Maximum" to 0.9)
    val colors = listOf(0xFF8E9AAF, 0xFF0090FF, 0xFF30A46C, 0xFFF5A524, 0xFFE5484D).map { androidx.compose.ui.graphics.Color(it) }
    val secs = DoubleArray(5)
    for (i in 1 until points.size) {
        val a = points[i - 1]; val b = points[i]
        val hr = b.hr ?: continue; val ta = a.t ?: continue; val tb = b.t ?: continue
        val dt = (tb - ta) / 1000.0
        if (dt <= 0 || dt > 30 || a.seg != b.seg) continue
        val z = names.indexOfLast { hr >= it.second * maxHr }
        if (z >= 0) secs[z] += dt
    }
    val total = secs.sum().coerceAtLeast(1.0)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (z in 4 downTo 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Z${z + 1} ${names[z].first}", style = MaterialTheme.typography.bodySmall, color = c.text, modifier = Modifier.weight(0.42f))
                Box(Modifier.weight(0.4f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(c.field)) {
                    Box(Modifier.fillMaxWidth((secs[z] / total).toFloat().coerceIn(0f, 1f)).height(14.dp).clip(RoundedCornerShape(7.dp)).background(colors[z]))
                }
                Text(durationText(secs[z]), style = MaterialTheme.typography.bodySmall.merge(TabularNums), color = c.textSecondary,
                    modifier = Modifier.weight(0.18f).padding(start = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(explanation, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
    }
}
