package app.monivie.ui

import androidx.compose.foundation.layout.heightIn
import app.monivie.Edition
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
    var always by remember { mutableStateOf(IphoneLink.alwaysReady(context)) }
    val st by IphoneLink.state.collectAsState()
    val pairing = st.pairingUntil > System.currentTimeMillis() || st.request?.status == "attente"
    // Page ouverte : on écoute (jumelage et envois)
    DisposableEffect(Unit) { IphoneLink.acquire(context); onDispose { IphoneLink.release(); IphoneLink.closePairing() } }
    // Fin du jumelage (accepté) : l'écran se met à jour
    androidx.compose.runtime.LaunchedEffect(st.request?.status) { if (st.request?.status == "accepte") version++ }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PhoneIphone, null, tint = c.accent)
                }
                Text("  Vos données d'iPhone et d'Apple Watch", style = MaterialTheme.typography.titleMedium, color = c.text)
            }
            Text((if (Edition.sport) "L'appli Moni-vie pour iPhone lit vos entraînements dans Santé (Apple Watch : tracé GPS, pouls, puissance…) " +
                    "et les envoie à Moni-sport par le Wi-Fi de la maison, chiffrés. Seulement le sport : le reste de Santé va à Moni-vie, si vous l'utilisez. "
                else "L'appli Moni-vie pour iPhone lit Santé (pas, sommeil, cœur, poids, entraînements…) " +
                    "et l'envoie à ce téléphone par le Wi-Fi de la maison, chiffré. Les tracés GPS vont à Moni-sport, si vous l'utilisez. ") +
                "Rien ne passe par Internet ni par un serveur.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
        }

        val req = st.request
        when {
            req != null && req.status == "attente" -> MvCard {
                Text("Vérifiez le code", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("« ${req.name} » demande à se relier. L'iPhone affiche-t-il le même code ?", style = MaterialTheme.typography.bodyMedium,
                    color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
                Text(req.code.chunked(3).joinToString(" "), style = TabularNums.copy(fontSize = androidx.compose.ui.unit.TextUnit(44f, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit(4f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    color = c.text, modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { IphoneLink.refuse() }, modifier = Modifier.weight(1f)) { Text("Non", color = c.bad) }
                    Button(onClick = { IphoneLink.accept(context) }, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) { Text("Oui, relier") }
                }
                Text("Si les codes sont différents, touchez « Non » : un autre appareil essaie peut-être de se faire passer pour votre iPhone.",
                    style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
            }
            pairing -> MvCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = c.accent, strokeWidth = 2.dp)
                    Text("  En attente de l'iPhone…", style = MaterialTheme.typography.titleMedium, color = c.text)
                }
                Text("Sur l'iPhone (même Wi-Fi que ce téléphone), ouvrez l'appli Moni-vie et touchez « ${if (Edition.sport) "Relier Moni-sport" else "Relier"} ». Il trouvera « ${android.os.Build.MODEL} ».",
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
                IphoneLink.localIp(context)?.let { ip ->
                    Text("Si l'iPhone ne le trouve pas, entrez cette adresse : $ip", style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
                } ?: Text("Ce téléphone n'est pas sur un Wi-Fi : connectez-le d'abord.", color = c.bad, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp))
                if (req?.status == "refuse") Text("Jumelage refusé.", color = c.bad, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { IphoneLink.closePairing() }) { Text("Annuler", color = c.textSecondary) }
            }
            !IphoneLink.paired(context) -> Button(onClick = { IphoneLink.openPairing() }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                Icon(Icons.Default.PhoneIphone, null); Text("  Relier un iPhone")
            }
        }

        if (remember(version) { IphoneLink.paired(context) }) {
            MvCard {
                Text("Réception", style = MaterialTheme.typography.titleMedium, color = c.text)
                val name = IphoneLink.pairedName(context)
                val dot = when { st.receiving -> Color(0xFF0090FF); st.listening -> Color(0xFF30A46C); else -> c.textSecondary }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
                    Text("  " + when { st.receiving -> "Réception en cours…"; st.listening -> "Prêt à recevoir"; else -> "En attente (ouvrez ${Edition.name})" },
                        style = MaterialTheme.typography.bodyLarge, color = c.text)
                }
                Text(if (name.isNotEmpty()) "Relié à « $name »." else "Relié.",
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
                        Text("Recevoir même quand ${Edition.name} est fermé (une notification discrète reste affichée). Sinon, ouvrez ${Edition.name} avant d'envoyer depuis l'iPhone.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    Switch(always, { always = it; IphoneLink.setAlwaysReady(context, it) }, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { IphoneLink.openPairing() }, modifier = Modifier.weight(1f)) { Text("Relier un autre iPhone", color = c.text) }
                OutlinedButton(onClick = { IphoneLink.unpair(context); always = false; version++ }, modifier = Modifier.weight(1f)) { Text("Délier", color = c.bad) }
            }
            Text("Les données de l'iPhone apparaissent avec la source « Apple Santé » : priorité réglable dans Réglages › Sources et données.",
                style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
    }
}
