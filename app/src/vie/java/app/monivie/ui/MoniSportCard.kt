package app.monivie.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.Edition
import app.monivie.data.Category

/** Page de téléchargement de Moni-sport. */
const val MONISPORT_URL = "https://github.com/TmzVQS/Moni-sport/releases/latest"

/** Moni-vie : enregistrer une sortie, cartes et partage se font dans Moni-sport. */
@Composable
fun MoniSportCard() {
    val c = Palette.colors
    val context = LocalContext.current
    val installed = context.packageManager.getLaunchIntentForPackage(Edition.partnerId)
    MvCard(onClick = {
        if (installed != null) context.startActivity(installed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        else openUrl(context, MONISPORT_URL)
    }) {
        CardLink(Icons.AutoMirrored.Filled.DirectionsRun, c.category(Category.ACTIVITY), if (installed != null) "Ouvrir Moni-sport" else "Sorties GPS : Moni-sport",
            "Enregistrer une sortie, cartes, parcours et classement sont dans l'appli Moni-sport. Ses séances arrivent ici par Health Connect.")
    }
}

/** Moni-sport a repris les sorties : proposer d'effacer les traces GPS restées dans Moni-vie. */
@Composable
fun CleanupCard() {
    val c = Palette.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { show = withContext(Dispatchers.IO) { app.monivie.transfer.TransferCleanup.shouldOffer(context) } }
    if (!show) return
    MvCard {
        Text("Vos sorties GPS sont dans Moni-sport", style = MaterialTheme.typography.titleMedium, color = c.text)
        Text("Moni-sport les a reprises. Effacer d'ici les traces GPS, les parcours et la carte Explorer ? Les séances restent dans Moni-vie (durée, distance, calories) ; seules les positions partent.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            Button(onClick = { scope.launch { withContext(Dispatchers.IO) { app.monivie.transfer.TransferCleanup.erase(context) }; show = false } }) { Text("Effacer les traces") }
            OutlinedButton(onClick = { app.monivie.transfer.TransferCleanup.keep(context); show = false }) { Text("Garder") }
        }
    }
    Spacer(Modifier.height(10.dp))
}
