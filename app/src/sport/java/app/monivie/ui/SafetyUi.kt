package app.monivie.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.monivie.data.Sport
import app.monivie.geo.Safety
import app.monivie.geo.sportData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Réglages de sécurité : contact d'urgence et alerte d'immobilité. */
@Composable
fun SafetyCard() {
    val c = Palette.colors
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var s by remember { mutableStateOf<Safety.Settings?>(null) }
    var smsOk by remember { mutableStateOf(hasSms(context)) }
    LaunchedEffect(Unit) { s = withContext(Dispatchers.IO) { app.sportData.safety } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { smsOk = it }
    val cur = s ?: return
    fun save(n: Safety.Settings) { s = n; scope.launch(Dispatchers.IO) { app.sportData.safety = n } }
    MvCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sécurité", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Si vous restez immobile pendant une sortie, le téléphone sonne. Sans réponse dans la minute, un SMS part vers votre contact, avec votre position et la batterie. Pas besoin d'internet, juste du réseau téléphonique.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            Switch(cur.enabled, { on ->
                save(cur.copy(enabled = on))
                if (on && !smsOk) ask.launch(Manifest.permission.SEND_SMS)
            }, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
        }
        if (cur.enabled) {
            OutlinedTextField(cur.name, { save(cur.copy(name = it.take(40))) }, label = { Text("Nom du contact") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            OutlinedTextField(cur.phone, { save(cur.copy(phone = it.filter { ch -> ch.isDigit() || ch in "+ " }.take(20))) }, label = { Text("Téléphone") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            Text("Alerte après (minutes immobile)", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 10, 15, 30).forEach { m -> FilterChip(cur.minutes == m, { save(cur.copy(minutes = m)) }, { Text("$m") }) }
            }
            Text("Une pause que vous demandez (bouton Pause) ne déclenche rien.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                modifier = Modifier.padding(top = 4.dp))
            Text("Balise : ma position par SMS pendant la sortie", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Non", 15 to "15 min", 30 to "30 min", 60 to "1 h").forEach { (m, l) -> FilterChip(cur.beacon == m, { save(cur.copy(beacon = m)) }, { Text(l) }) }
            }
            if (cur.beacon > 0) Text("Un SMS au départ, puis toutes les ${if (cur.beacon >= 60) "heures" else "${cur.beacon} minutes"} : distance, durée, position et batterie. " +
                "Sans internet ; chaque SMS est compté par votre forfait.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
            when {
                !smsOk -> Text("Autoriser l'envoi de SMS", style = MaterialTheme.typography.labelLarge, color = c.accent,
                    modifier = Modifier.padding(top = 8.dp).clickable { ask.launch(Manifest.permission.SEND_SMS) })
                !cur.ready -> Text("Indiquez un numéro de téléphone.", style = MaterialTheme.typography.bodySmall, color = c.bad, modifier = Modifier.padding(top = 8.dp))
                else -> Text("Prêt : l'alerte veille pendant chaque enregistrement.", style = MaterialTheme.typography.bodySmall, color = c.accent, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

private fun hasSms(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

/** Ouvre l'appli SMS avec « je suis ici » et le lien de carte : l'utilisateur choisit à qui l'envoyer. */
fun sharePositionBySms(context: Context, lat: Double, lon: Double, sport: Sport?, phone: String?) {
    val uri = Uri.parse("smsto:" + (phone?.filter { it.isDigit() || it == '+' } ?: ""))
    val i = Intent(Intent.ACTION_SENDTO, uri).putExtra("sms_body", Safety.positionText(sport, lat, lon)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(i) }
}
