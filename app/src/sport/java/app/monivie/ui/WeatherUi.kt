package app.monivie.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.geo.Weather
import app.monivie.geo.sportData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** Météo des prochaines heures (Open-Meteo, gardée pour le hors-ligne) avec conseils et meilleur créneau. */
@Composable
fun WeatherCard() {
    val c = Palette.colors
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var f by remember { mutableStateOf<Weather.Forecast?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        if (busy) return
        busy = true; error = null
        var asked = false
        currentLocation(context) { la, lo ->
            if (asked) return@currentLocation
            asked = true
            scope.launch {
                runCatching { Weather.fetch(la, lo) }
                    .onSuccess { j -> withContext(Dispatchers.IO) { app.sportData.forecast = j }; f = Weather.parse(j) }
                    .onFailure { android.util.Log.w("MoniMeteo", "météo", it); error = if (f == null) "Pas de réseau : la météo s'affichera à la prochaine connexion." else null }
                busy = false
            }
        }
        scope.launch { kotlinx.coroutines.delay(15_000); if (!asked) { busy = false; if (f == null) error = "Position inconnue : activez la localisation." } }
    }

    LaunchedEffect(Unit) {
        f = withContext(Dispatchers.IO) { app.sportData.forecast?.let(Weather::parse) }
        if ((f?.fetchedAt ?: 0) < System.currentTimeMillis() - 3_600_000) refresh()
    }
    // Hors ligne au lancement : mise à jour dès que le réseau revient (sans réessayer en boucle)
    DisposableEffect(Unit) {
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                main.post { if ((f?.fetchedAt ?: 0) < System.currentTimeMillis() - 3_600_000 && !busy) refresh() }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }
        onDispose { runCatching { cm.unregisterNetworkCallback(cb) } }
    }

    val now = System.currentTimeMillis()
    val fc = f
    MvCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.WbSunny, null, tint = Color(0xFFF5A524), modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                val cur = fc?.let { Weather.at(it, now) }
                Text(if (cur != null) "Météo · " + Weather.deg(cur.temp) + ", " + Weather.sky(cur.code) else "Météo",
                    style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(when {
                    fc != null -> "Mise à jour à " + hh(fc.fetchedAt) + (if (now - fc.fetchedAt > 3 * 3_600_000) " (hors ligne)" else "") + " · Open-Meteo"
                    busy -> "Chargement…"
                    else -> error ?: "Touchez ↻ pour la charger"
                }, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = c.accent, strokeWidth = 2.dp)
            else IconButton(onClick = { refresh() }) { Icon(Icons.Default.Refresh, "Mettre à jour la météo", tint = c.textSecondary) }
        }
        if (fc == null) return@MvCard
        val next = fc.hours.filter { it.t >= now - 3_600_000 }.take(12)
        if (next.isEmpty()) {
            Text("Prévision trop ancienne : reconnectez-vous pour la mettre à jour.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                modifier = Modifier.padding(top = 8.dp))
            return@MvCard
        }
        Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            next.forEach { h ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(hh(h.t), style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                    Text(h.temp.roundToInt().toString() + "°", style = MaterialTheme.typography.titleSmall, color = c.text)
                    Text(if (h.rainProb >= 20) "${h.rainProb} %" else "·", style = MaterialTheme.typography.labelSmall,
                        color = if (h.rainProb >= 50) Color(0xFF4EA8DE) else c.textSecondary)
                    Text(h.wind.roundToInt().toString(), style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                }
            }
        }
        Text("Heure · température · pluie · vent (km/h)", style = MaterialTheme.typography.labelSmall, color = c.textSecondary.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 4.dp))
        Weather.bestSlot(fc, now)?.let { b ->
            Text("Meilleur créneau : " + hh(b.t) + " (" + Weather.deg(b.temp) + ", " + Weather.sky(b.code) + ")",
                style = MaterialTheme.typography.bodyMedium, color = c.accent, modifier = Modifier.padding(top = 8.dp))
        }
        Weather.advice(fc, now).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.text, modifier = Modifier.padding(top = 4.dp)) }
    }
}

private fun hh(t: Long): String = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).let { "%d h".format(it.hour) + (if (it.minute != 0) " %02d".format(it.minute) else "") }
