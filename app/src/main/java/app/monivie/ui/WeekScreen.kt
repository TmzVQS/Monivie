package app.monivie.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.monivie.MonivieApp
import app.monivie.data.Metric
import app.monivie.data.Period
import app.monivie.data.Sample
import app.monivie.data.WeekSentence
import app.monivie.data.WeekSummary
import app.monivie.data.WeekWriter
import java.time.LocalDate

/** Résumé écrit de la semaine de [day], sans les mesures masquées de l'écran Aujourd'hui. */
fun MonivieApp.weekSummary(day: LocalDate): WeekSummary = WeekWriter.write(
    object : WeekWriter.Source {
        override fun series(metric: Metric, from: LocalDate, to: LocalDate): Map<LocalDate, Double> = repo.series(metric, from, to)
        override fun origins(metric: Metric, from: LocalDate, to: LocalDate): Map<LocalDate, String> = repo.origins(metric, from, to)
        override fun samples(metric: Metric, from: LocalDate, to: LocalDate): List<Sample> = repo.samples(metric, from, to)
    },
    day, LocalDate.now(), hiddenFromSummary(),
)

/** Mesure masquée elle-même, ou dont le bloc entier est masqué sans qu'elle soit dans « L'essentiel ». */
private fun MonivieApp.hiddenFromSummary(): Set<Metric> {
    val blocks = prefs.todayHidden
    val kept = if (TodaySection.ESSENTIALS.key in blocks) emptyList() else prefs.todayEssentials
    val categories = TodaySection.entries.filter { it.key in blocks }.mapNotNull { it.category }
    return Metric.entries.filter { it.key in prefs.hiddenMetrics || (it.category in categories && it.key !in kept) }.toSet()
}

/** Bloc de l'écran Aujourd'hui : les premières phrases, le reste en un appui. */
@Composable
fun WeekCard(w: WeekSummary, onClick: () -> Unit) {
    val c = Palette.colors
    MvCard(onClick = onClick) {
        Text("Résumé de la semaine", style = MaterialTheme.typography.titleMedium, color = c.text)
        Text(w.title, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        w.sentences.take(3).forEach { s ->
            Spacer(Modifier.height(8.dp))
            SentenceRow(s, figures = false)
        }
        Spacer(Modifier.height(10.dp))
        Text(if (w.sentences.size > 3) "Lire la suite et voir les chiffres" else "Voir les chiffres", style = MaterialTheme.typography.labelLarge, color = c.accent)
    }
}

/** Un nombre et son unité ne se séparent pas en bout de ligne (« 58 bpm », « 6 h 54 », « 8 766 pas »). */
private fun joined(text: String) = text.replace(Regex("(?<=\\d) (?=[\\p{L}\\d])|(?<=\\bh) (?=\\d)| (?=[:;])"), "\u00A0")

@Composable
private fun SentenceRow(s: WeekSentence, figures: Boolean, modifier: Modifier = Modifier) {
    val c = Palette.colors
    val alert = s.tone == WeekSentence.Tone.ALERT
    Row(modifier.fillMaxWidth()) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).background(c.category(s.metric.category), CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (alert) Text("À signaler", style = MaterialTheme.typography.labelLarge, color = c.bad)
            Text(joined(s.text), style = if (figures) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium, color = c.text)
            if (figures) Text(joined(s.figures), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Page « Résumé de la semaine » : phrases, chiffres, semaines précédentes, partage en texte. */
@Composable
fun WeekPage() {
    val c = Palette.colors
    val nav = LocalNav.current
    val context = LocalContext.current
    val today = LocalDate.now()
    val day = nav.weekDay
    val summary by load(day, today) { weekSummary(day) }
    // Pendant le chargement d'une autre semaine, l'ancienne ne s'affiche pas sous le nouveau titre
    val w = summary?.takeIf { day in it.start..it.end }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { nav.weekDay = Period.WEEK.shift(day, -1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Semaine précédente", tint = c.text)
            }
            Text(w?.title.orEmpty(), style = MaterialTheme.typography.titleMedium, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            val canNext = Period.WEEK.range(day).endInclusive < today
            IconButton(onClick = { nav.weekDay = Period.WEEK.shift(day, 1) }, enabled = canNext) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Semaine suivante", tint = if (canNext) c.text else c.separator)
            }
        }
        if (w == null) {
            Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = c.accent) }
            return@Column
        }
        if (w.sentences.isNotEmpty()) SettingGroup {
            w.sentences.forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(color = c.separator, modifier = Modifier.padding(start = 34.dp))
                SentenceRow(s, figures = true, modifier = Modifier
                    .clickable(onClickLabel = "Voir la mesure") { nav.openMetric(s.metric, Period.WEEK, w.start) }
                    .padding(horizontal = 16.dp, vertical = 12.dp))
            }
        }
        (w.notes + listOfNotNull(WeekSummary.HABIT.takeIf { w.compares })).forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(horizontal = 4.dp))
        }
        Text("Ce résumé est écrit sur ce téléphone par des règles fixes, à partir de vos mesures. Ce n'est pas un avis médical.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(horizontal = 4.dp))
        if (w.sentences.isNotEmpty()) OutlinedButton(onClick = {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Résumé de santé").putExtra(Intent.EXTRA_TEXT, w.shareText())
            context.startActivity(Intent.createChooser(i, "Partager le résumé"))
        }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Share, null, tint = c.text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Partager en texte", color = c.text)
        }
    }
}
