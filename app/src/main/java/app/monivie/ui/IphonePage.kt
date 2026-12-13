package app.monivie.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.iphone.IphoneLink
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Réglages › iPhone : jumeler Moni-vie pour iPhone et recevoir ses données de Santé par le Wi-Fi. */
@Composable
fun IphonePage() {
    val c = Palette.colors
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val paired = remember(version) { IphoneLink.paired(context) }
    // Le code reste affiché tant que l'iPhone n'a encore rien envoyé
    var showQr by remember { mutableStateOf(IphoneLink.pairedName(context).isEmpty()) }
    var always by remember { mutableStateOf(IphoneLink.alwaysReady(context)) }
    val st by IphoneLink.state.collectAsState()
    // Premier envoi reçu : le code n'a plus besoin d'être affiché
    androidx.compose.runtime.LaunchedEffect(st.lastReceived) { if (st.lastReceived > 0 && IphoneLink.pairedName(context).isNotEmpty()) showQr = false }
    // Page ouverte : on écoute (même si l'appli venait d'être jumelée)
    DisposableEffect(version) { IphoneLink.acquire(context); onDispose { IphoneLink.release() } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PhoneIphone, null, tint = c.accent)
                }
                Text("  Vos données d'iPhone et d'Apple Watch", style = MaterialTheme.typography.titleMedium, color = c.text)
            }
            Text("L'appli Moni-vie pour iPhone lit Santé (pas, sommeil, cœur, poids, entraînements avec leur tracé GPS et leur pouls…) " +
                "et l'envoie à ce téléphone par le Wi-Fi de la maison, chiffré. Rien ne passe par Internet ni par un serveur.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
        }

        if (showQr) MvCard {
            val key = remember(version) { IphoneLink.key(context) ?: IphoneLink.newKey(context) }
            val link = remember(key, st.listening) { IphoneLink.pairingLink(context, key) }
            // Versions de test seulement : le lien dans le journal (essais avec le simulateur iPhone)
            if (app.monivie.BuildConfig.DEBUG) androidx.compose.runtime.LaunchedEffect(link) { android.util.Log.d("MonivieJumelage", link) }
            val noWifi = IphoneLink.localIp(context) == null
            Text("Relier l'iPhone", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("1. Ce téléphone et l'iPhone sur le même Wi-Fi.\n2. Sur l'iPhone, ouvrez Moni-vie › « Relier à Moni-vie Android ».\n3. Scannez ce code.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
            if (noWifi) Text("Ce téléphone n'est pas sur un Wi-Fi : connectez-le, puis revenez ici.", color = c.bad,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            else Box(Modifier.fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp)) {
                    Image(remember(link) { qrBitmap(link).asImageBitmap() }, "QR code de jumelage", Modifier.size(240.dp))
                }
            }
            Text("Ce code contient la clé de chiffrement : ne le montrez qu'à votre iPhone.", style = MaterialTheme.typography.labelSmall,
                color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
            if (IphoneLink.pairedName(context).isNotEmpty()) TextButton(onClick = { showQr = false }) { Text("Masquer le code", color = c.accent) }
        }

        if (IphoneLink.paired(context)) {
            MvCard {
                Text("Réception", style = MaterialTheme.typography.titleMedium, color = c.text)
                val name = IphoneLink.pairedName(context)
                val dot = when { st.receiving -> Color(0xFF0090FF); st.listening -> Color(0xFF30A46C); else -> c.textSecondary }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
                    Text("  " + when { st.receiving -> "Réception en cours…"; st.listening -> "Prêt à recevoir"; else -> "En attente (ouvrez Moni-vie)" },
                        style = MaterialTheme.typography.bodyLarge, color = c.text)
                }
                Text(if (name.isNotEmpty()) "Relié à « $name »." else "Relié : en attente du premier envoi de l'iPhone.",
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
                IphoneLink.lastReceived(context)?.let { (t, s) ->
                    val f = DateTimeFormatter.ofPattern("d MMM à HH:mm", java.util.Locale.FRANCE)
                    Text("Dernier envoi : ${Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(f)} ($s).",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
                }
                st.error?.let { Text(it, color = c.bad, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Toujours prêt", style = MaterialTheme.typography.bodyLarge, color = c.text)
                        Text("Recevoir même quand Moni-vie est fermé (une notification discrète reste affichée). Sinon, ouvrez Moni-vie avant d'envoyer depuis l'iPhone.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    Switch(always, { always = it; IphoneLink.setAlwaysReady(context, it) }, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showQr = true }, modifier = Modifier.weight(1f)) { Text("Afficher le code", color = c.text) }
                OutlinedButton(onClick = { IphoneLink.unpair(context); always = false; showQr = true; version++ }, modifier = Modifier.weight(1f)) { Text("Délier", color = c.bad) }
            }
            Text("Les données de l'iPhone apparaissent avec la source « Apple Santé » : priorité réglable dans Réglages › Sources et données.",
                style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
    }
}
