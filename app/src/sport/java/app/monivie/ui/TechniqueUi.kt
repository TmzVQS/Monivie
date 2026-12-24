package app.monivie.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import app.monivie.geo.Technique

/** Fiche « Comment faire » : silhouette animée, points clés, erreurs, plus facile / plus dur. */
@Composable
fun TechniqueDialog(sheet: Technique.Sheet, onDismiss: () -> Unit) {
    val c = Palette.colors
    AlertDialog(onDismissRequest = onDismiss, containerColor = c.card,
        title = { Text(sheet.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (sheet.a != null) TechniqueAnimation(sheet, Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)).background(c.background))
                Text(sheet.muscles, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
                Section("Points clés", sheet.cues, c.accent)
                Section("Erreurs fréquentes", sheet.mistakes, Color(0xFFE5484D))
                Text("Plus facile : " + sheet.easier, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 12.dp))
                Text("Plus dur : " + sheet.harder, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 4.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer", color = c.accent) } })
}

@Composable
private fun Section(title: String, lines: List<String>, dot: Color) {
    val c = Palette.colors
    Text(title, style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.padding(top = 12.dp))
    lines.forEach { l ->
        Row(Modifier.padding(top = 4.dp)) {
            Text("•", color = dot, modifier = Modifier.padding(end = 8.dp))
            Text(l, style = MaterialTheme.typography.bodyMedium, color = c.text)
        }
    }
}

/** Silhouette en mouvement (dessin vectoriel, aucune vidéo). */
@Composable
fun TechniqueAnimation(sheet: Technique.Sheet, modifier: Modifier) {
    val c = Palette.colors
    var ms by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sheet) { val start = withFrameMillis { it }; while (true) withFrameMillis { ms = it - start } }
    val pose = Technique.at(sheet, ms) ?: return
    val body = c.accent
    val far = if (sheet.front) c.accent else c.accent.copy(alpha = 0.45f)
    val prop = c.textSecondary.copy(alpha = 0.6f)
    val bg = c.background
    Canvas(modifier) {
        val side = minOf(size.width, size.height) * 0.92f
        val ox = (size.width - side) / 2; val oy = (size.height - side) / 2 + side * 0.04f
        fun o(p: Technique.P) = Offset(ox + p.x * side, oy + p.y * side)
        val w = side * 0.035f
        when (sheet.prop) {
            Technique.Prop.FLOOR -> line(prop, o(Technique.P(0.02f, 0.91f)), o(Technique.P(0.98f, 0.91f)), w * 0.4f)
            Technique.Prop.BAR -> line(prop, o(Technique.P(minOf(pose.hand.x, pose.hand2.x) - 0.15f, pose.hand.y)), o(Technique.P(maxOf(pose.hand.x, pose.hand2.x) + 0.15f, pose.hand.y)), w * 0.6f)
            Technique.Prop.PARALLEL -> line(prop, o(Technique.P(pose.hand.x - 0.25f, pose.hand.y + 0.01f)), o(Technique.P(pose.hand.x + 0.25f, pose.hand.y + 0.01f)), w * 0.6f)
            Technique.Prop.LEG_PRESS -> {
                // siège incliné sous le dos et plateau sous les pieds
                line(prop, o(Technique.P(0.08f, 0.50f)), o(Technique.P(0.30f, 0.86f)), w * 0.9f)
                line(prop, o(Technique.P(0.30f, 0.86f)), o(Technique.P(0.42f, 0.86f)), w * 0.9f)
                line(prop, o(Technique.P(pose.foot.x + 0.05f, pose.foot.y - 0.10f)), o(Technique.P(pose.foot.x + 0.01f, pose.foot.y + 0.10f)), w * 0.9f)
                line(prop, o(Technique.P(0.02f, 0.91f)), o(Technique.P(0.98f, 0.91f)), w * 0.4f)
            }
            Technique.Prop.BENCH -> {
                line(prop, o(Technique.P(0.15f, 0.64f)), o(Technique.P(0.9f, 0.64f)), w * 0.8f)
                line(prop, o(Technique.P(pose.hand.x - 0.3f, pose.hand.y)), o(Technique.P(pose.hand.x + 0.3f, pose.hand.y)), w * 0.4f)
            }
        }
        // côté éloigné d'abord, plus pâle
        limb(far, w, o(pose.shoulder), o(pose.elbow2), o(pose.hand2))
        limb(far, w, o(pose.hip), o(pose.knee2), o(pose.foot2))
        line(body, o(pose.shoulder), o(pose.hip), w * 1.3f)
        // membres du premier plan détourés pour se détacher du buste
        limb(bg, w * 2f, o(pose.hip), o(pose.knee), o(pose.foot))
        limb(body, w, o(pose.hip), o(pose.knee), o(pose.foot))
        limb(bg, w * 2f, o(pose.shoulder), o(pose.elbow), o(pose.hand))
        limb(body, w, o(pose.shoulder), o(pose.elbow), o(pose.hand))
        line(body, o(pose.shoulder), o(pose.head), w)
        drawCircle(body, side * 0.055f, o(pose.head))
    }
}

private fun DrawScope.line(color: Color, a: Offset, b: Offset, w: Float) = drawLine(color, a, b, w, StrokeCap.Round)
private fun DrawScope.limb(color: Color, w: Float, a: Offset, b: Offset, c: Offset) { line(color, a, b, w); line(color, b, c, w) }
