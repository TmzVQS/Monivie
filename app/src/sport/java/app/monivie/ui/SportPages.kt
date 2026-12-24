package app.monivie.ui

import app.monivie.geo.Metronome
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.monivie.data.Fmt
import app.monivie.data.Sport
import app.monivie.data.Workout
import app.monivie.geo.LiveField
import app.monivie.geo.Gear
import app.monivie.geo.Geo
import app.monivie.geo.GeoPoint
import app.monivie.geo.Goal
import app.monivie.geo.IntervalPlan
import app.monivie.geo.Segment
import app.monivie.geo.SegmentEffort
import app.monivie.geo.Speaker
import app.monivie.geo.SportData
import app.monivie.geo.Step
import app.monivie.geo.Training
import app.monivie.geo.Voice
import app.monivie.geo.YearReview
import app.monivie.geo.family
import app.monivie.geo.sportData
import app.monivie.ui.map.MvMap
import app.monivie.ui.map.mapDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private val Gold = Color(0xFFF5A524)
private val Blue = Color(0xFF3E9BEA)
private val Green = Color(0xFF30A46C)

/** Les sports qu'on choisit pour un objectif, un segment, la carte de chaleur. */
private val MAIN_SPORTS = listOf(Sport.RUNNING, Sport.CYCLING, Sport.WALKING, Sport.HIKING, Sport.MTB, Sport.SWIMMING)

// =====================================================================================  Progrès

private class ProgressModel(
    val workouts: List<Workout>,
    val goals: List<Goal>,
    val load: List<Training.LoadDay>,
    val efforts: Map<LocalDate, Double>,
    val runRecords: List<SportData.Record>,
    val bikeRecords: List<SportData.Record>,
    val predictions: Map<Double, Double>,
    val vo2max: Double?,
    val streak: Int,
    /** Heures de repos restantes après la dernière sortie, et le total conseillé. */
    val recovery: Pair<Double, Double>?,
)

/** Objectifs, forme et fatigue, calendrier, records, prédictions. */
@Composable
fun ProgressPage() {
    val c = Palette.colors
    val nav = LocalNav.current
    val app = LocalApp.current
    val today = LocalDate.now()
    val model by load {
        val sd = sportData
        val ws = sd.allWorkouts()
        val efforts = sd.dailyEfforts(ws, prefs.birthDate)
        val run = sd.records(Sport.RUNNING, ws)
        val best = run.associate { it.meters to it.seconds }
        val load = Training.load(efforts, today.minusDays(89), today)
        val recovery = ws.maxByOrNull { it.end }?.let { last ->
            val total = Training.recoveryHours(sd.effortOf(last, prefs.birthDate), load.last().fitness)
            val left = total - java.time.Duration.between(last.end, Instant.now()).toMinutes() / 60.0
            (left to total).takeIf { total > 0 && left > 0 }
        }
        ProgressModel(ws, sd.goals, load, efforts, run, sd.records(Sport.CYCLING, ws),
            Training.predictions(best), Training.bestVo2max(best), Training.weekStreak(ws.map { it.start.atZone(ZoneId.systemDefault()).toLocalDate() }, today), recovery)
    }
    var addGoal by remember { mutableStateOf(false) }
    val m = model ?: return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Objectifs
        MvCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Objectifs", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
                if (m.streak > 0) {
                    Icon(Icons.Default.Whatshot, null, tint = c.accent, modifier = Modifier.size(18.dp))
                    Text(" ${m.streak} semaine" + (if (m.streak > 1) "s" else "") + " d'affilée", style = MaterialTheme.typography.labelLarge, color = c.accent)
                }
            }
            if (m.goals.isEmpty()) Text("Fixez-vous un cap : 20 km de course par semaine, 3 sorties, 1 000 km de vélo dans l'année…",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
            m.goals.forEach { g ->
                GoalRow(g, m.workouts, today) { app.sportData.goals = m.goals.filter { it.id != g.id } }
            }
            TextButton(onClick = { addGoal = true }) { Icon(Icons.Default.Add, null, tint = c.accent); Text(" Ajouter un objectif", color = c.accent) }
        }

        // Forme et fatigue
        MvCard {
            Text("Forme et fatigue", style = MaterialTheme.typography.titleMedium, color = c.text)
            val now = m.load.last()
            Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                BigStat(Fmt.num(now.fitness, 0), null, "Forme", Modifier.weight(1f), align = Alignment.Start)
                BigStat(Fmt.num(now.fatigue, 0), null, "Fatigue", Modifier.weight(1f), align = Alignment.Start)
                BigStat((if (now.form > 0) "+" else "") + Fmt.num(now.form, 0), null, "Fraîcheur", Modifier.weight(1f), align = Alignment.Start)
            }
            Text(Training.formText(now), style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 8.dp))
            m.recovery?.let { (left, total) ->
                Text("Récupération : encore ${left.toInt().coerceAtLeast(1)} h sur ${total.toInt()} h conseillées après votre dernière sortie. Une sortie facile reste possible.",
                    style = MaterialTheme.typography.bodyMedium, color = Gold, modifier = Modifier.padding(top = 6.dp))
            }
            LoadChart(m.load, Modifier.fillMaxWidth().height(120.dp).padding(top = 12.dp))
            Row(Modifier.padding(top = 6.dp)) {
                Legend(Blue, "Forme (6 semaines)"); Spacer(Modifier.width(14.dp)); Legend(Gold, "Fatigue (7 jours)")
            }
            Text("Chaque sortie compte selon sa durée et son intensité (le pouls s'il est mesuré, sinon le sport et la vitesse). " +
                "La forme monte lentement avec la régularité ; la fatigue monte et redescend vite. Quand la fatigue dépasse nettement la forme, reposez-vous.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
        }

        // Calendrier
        MvCard { TrainingCalendar(m.workouts, m.efforts) }

        // Bilan de l'année
        if (m.workouts.isNotEmpty()) MvCard { YearReviewBlock(m.workouts) }

        // Records et prédictions
        if (m.runRecords.isNotEmpty()) MvCard {
            Text("Course à pied : records", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 6.dp))
            m.runRecords.forEach { r -> RecordRow(r) { nav.push(Route.Activity(r.trackId)) } }
            if (m.predictions.isNotEmpty()) {
                HorizontalDivider(color = c.separator, modifier = Modifier.padding(vertical = 10.dp))
                Text("Temps possibles en course", style = MaterialTheme.typography.titleSmall, color = c.text)
                // Deux par ligne : « 4:01:45 » ne tient pas à quatre de front.
                listOf(5000.0 to "5 km", 10_000.0 to "10 km", 21_097.5 to "Semi", 42_195.0 to "Marathon").chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        row.forEach { (d, l) -> m.predictions[d]?.let { BigStat(durationText(it), null, l, Modifier.weight(1f), align = Alignment.Start) } ?: Spacer(Modifier.weight(1f)) }
                    }
                }
                m.vo2max?.let {
                    Text("VO₂max estimée : ${Fmt.num(it, 0)} ml/kg/min", style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 10.dp))
                }
                Text("D'après vos meilleurs temps (formules de Riegel et de Daniels). C'est une estimation : il faut s'être entraîné pour la distance.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (m.bikeRecords.isNotEmpty()) MvCard {
            Text("Vélo : records", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(bottom = 6.dp))
            m.bikeRecords.forEach { r -> RecordRow(r) { nav.push(Route.Activity(r.trackId)) } }
        }

        // Plus loin
        SettingGroup {
            SettingRow("Carte de chaleur", "Toutes vos traces sur une carte", Icons.Default.Whatshot, c.accent) { nav.push(Route.Sub(Page.HEATMAP)) }
            HorizontalDivider(color = c.separator, modifier = Modifier.padding(start = 64.dp))
            SettingRow("Segments", "Vos passages chronométrés", Icons.Default.Timeline, Blue) { nav.push(Route.Sub(Page.SEGMENTS)) }
            HorizontalDivider(color = c.separator, modifier = Modifier.padding(start = 64.dp))
            SettingRow("Matériel", "Chaussures, vélos, usure", Icons.AutoMirrored.Filled.DirectionsRun, Green) { nav.push(Route.Sub(Page.GEAR)) }
        }
    }
    if (addGoal) GoalSheet(onDismiss = { addGoal = false }) { g -> app.sportData.goals = m.goals + g; addGoal = false }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(" $text", style = MaterialTheme.typography.labelSmall, color = Palette.colors.textSecondary)
    }
}

@Composable
private fun LoadChart(days: List<Training.LoadDay>, modifier: Modifier) {
    val c = Palette.colors
    Canvas(modifier) {
        if (days.size < 2) return@Canvas
        val max = days.maxOf { maxOf(it.fitness, it.fatigue) }.coerceAtLeast(10.0)
        fun path(v: (Training.LoadDay) -> Double) = Path().apply {
            days.forEachIndexed { i, d ->
                val x = size.width * i / (days.size - 1); val y = size.height * (1 - (v(d) / max)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        // Les efforts du jour, en petites barres
        val bw = size.width / days.size
        days.forEachIndexed { i, d ->
            if (d.effort > 0) drawRect(c.separator, Offset(i * bw, size.height * (1 - (d.effort / max).coerceAtMost(1.0)).toFloat()),
                androidx.compose.ui.geometry.Size(bw * 0.6f, size.height * (d.effort / max).coerceAtMost(1.0).toFloat()))
        }
        drawPath(path { it.fatigue }, Gold, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        drawPath(path { it.fitness }, Blue, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun GoalRow(g: Goal, workouts: List<Workout>, today: LocalDate, onDelete: () -> Unit) {
    val c = Palette.colors
    val (done, part) = remember(g, workouts) { g.progress(workouts, today) }
    val expected = g.expectedBy(today)
    Column(Modifier.padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(g.title(), style = MaterialTheme.typography.bodyLarge, color = c.text)
                val unit = if (g.metric.unit.isEmpty()) "" else " " + g.metric.unit
                Text(Fmt.num(done, if (g.metric == Goal.Metric.DISTANCE && done < 100) 1 else 0) + " / " + Fmt.num(g.target, 0) + unit + " · " + when {
                    part >= 1 -> "objectif atteint !"
                    done >= expected -> "en avance"
                    else -> "il reste " + Fmt.num(g.target - done, if (g.metric == Goal.Metric.DISTANCE) 1 else 0) + unit
                }, style = MaterialTheme.typography.bodySmall, color = if (part >= 1) Green else c.textSecondary)
            }
            IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Supprimer", tint = c.textSecondary) }
        }
        LinearProgressIndicator(progress = { part.toFloat().coerceIn(0f, 1f) }, color = if (part >= 1) Green else c.accent, trackColor = c.field,
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GoalSheet(onDismiss: () -> Unit, onAdd: (Goal) -> Unit) {
    val c = Palette.colors
    val app = LocalApp.current
    var period by remember { mutableStateOf(Goal.Period.WEEK) }
    var metric by remember { mutableStateOf(Goal.Metric.DISTANCE) }
    var sport by remember { mutableStateOf<Sport?>(Sport.RUNNING) }
    var target by remember { mutableStateOf("20") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Nouvel objectif", style = MaterialTheme.typography.headlineSmall, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Goal.Period.entries.forEach { p -> Choice(p.label, p == period) { period = p } } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Goal.Metric.entries.forEach { x -> Choice(x.label, x == metric) { metric = x } } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Tous les sports", sport == null) { sport = null }
                MAIN_SPORTS.forEach { s -> Choice(s.label, s == sport) { sport = s } }
            }
            OutlinedTextField(target, { target = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' } }, singleLine = true,
                label = { Text("Cible" + if (metric.unit.isNotEmpty()) " (${metric.unit})" else "") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            val value = target.replace(',', '.').toDoubleOrNull()
            Button(onClick = { onAdd(Goal(app.sportData.newId("objectif"), period, metric, value!!, sport)) }, enabled = value != null && value > 0,
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) { Text("Ajouter") }
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = Palette.colors
    Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) c.accent else c.text,
        modifier = Modifier.clip(CircleShape).background(if (selected) c.accent.copy(alpha = 0.14f) else c.field.copy(alpha = 0.6f))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))
}

@Composable
private fun RecordRow(r: SportData.Record, onClick: () -> Unit) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.EmojiEvents, null, tint = Gold, modifier = Modifier.size(20.dp))
        Text(r.label, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.padding(start = 10.dp).weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(durationText(r.seconds), style = MaterialTheme.typography.titleMedium.merge(TabularNums), color = c.text)
            Text(Fmt.dayLong(r.day), style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
    }
}

/** Le mois en cases : une pastille par jour de sport, plus grosse quand l'effort est grand. */
@Composable
private fun TrainingCalendar(workouts: List<Workout>, efforts: Map<LocalDate, Double>) {
    val c = Palette.colors
    var month by remember { mutableStateOf(YearMonth.now()) }
    val zone = ZoneId.systemDefault()
    val inMonth = remember(workouts, month) { workouts.filter { YearMonth.from(it.start.atZone(zone)) == month } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mois précédent", tint = c.text) }
        Text(month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.FRENCH).replaceFirstChar { it.uppercase() } + " " + month.year,
            style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
        IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < YearMonth.now()) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Mois suivant", tint = if (month < YearMonth.now()) c.text else c.separator)
        }
    }
    Row(Modifier.fillMaxWidth()) {
        DayOfWeek.entries.forEach { d ->
            Text(d.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.FRENCH), style = MaterialTheme.typography.labelSmall, color = c.textSecondary,
                modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
        }
    }
    val first = month.atDay(1)
    val offset = first.dayOfWeek.value - 1
    val maxE = efforts.filterKeys { YearMonth.from(it) == month }.values.maxOrNull()?.coerceAtLeast(30.0) ?: 30.0
    val today = LocalDate.now()
    (0 until (offset + month.lengthOfMonth() + 6) / 7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            (0 until 7).forEach { col ->
                val n = week * 7 + col - offset + 1
                Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                    if (n in 1..month.lengthOfMonth()) {
                        val day = month.atDay(n)
                        val e = efforts[day] ?: 0.0
                        if (e > 0) Box(Modifier.size((14 + 22 * (e / maxE).coerceAtMost(1.0)).dp).clip(CircleShape).background(c.accent.copy(alpha = 0.85f)))
                        Text("$n", style = MaterialTheme.typography.labelSmall, color = if (e > 0) Color.White else if (day == today) c.accent else c.textSecondary)
                    }
                }
            }
        }
    }
    val km = inMonth.sumOf { it.distanceM ?: 0.0 } / 1000
    val hours = inMonth.sumOf { it.minutes } / 60
    Text("${inMonth.size} sortie" + (if (inMonth.size > 1) "s" else "") + " · " + Fmt.num(km, 0) + " km · " + Fmt.num(hours, 1) + " h",
        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp).fillMaxWidth(), textAlign = TextAlign.Center)
}

/** Carte d'accueil des activités : le premier objectif, ou une invitation à en fixer un. */
@Composable
fun ProgressCard() {
    val c = Palette.colors
    val nav = LocalNav.current
    val today = LocalDate.now()
    val data by load {
        val sd = sportData
        val goals = sd.goals
        val ws = sd.allWorkouts().filter { !it.start.isBefore(today.minusYears(1).atStartOfDay(ZoneId.systemDefault()).toInstant()) }
        Triple(goals.firstOrNull()?.let { it to it.progress(ws, today) }, Training.weekStreak(ws.map { it.start.atZone(ZoneId.systemDefault()).toLocalDate() }, today), goals.size)
    }
    val (first, streak, count) = data ?: return
    MvCard(onClick = { nav.push(Route.Sub(Page.PROGRESS)) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Flag, null, tint = c.accent, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(first?.first?.title()?.replaceFirstChar { it.uppercase() } ?: "Progrès", style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(when {
                    first != null -> Fmt.num(first.second.first, 1) + " / " + Fmt.num(first.first.target, 0) + " " + first.first.metric.unit +
                        (if (count > 1) " · ${count - 1} autre" + (if (count > 2) "s" else "") + " objectif" + (if (count > 2) "s" else "") else "")
                    else -> "Objectifs, forme, calendrier, records"
                } + (if (streak > 1) " · $streak sem. d'affilée" else ""), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.textSecondary)
        }
        first?.let { (_, p) ->
            LinearProgressIndicator(progress = { p.second.toFloat().coerceIn(0f, 1f) }, color = if (p.second >= 1) Green else c.accent, trackColor = c.field,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(6.dp).clip(CircleShape))
        }
    }
}

// =====================================================================================  Carte de chaleur

/** Toutes les traces d'un sport superposées : les chemins pratiqués souvent ressortent. */
@Composable
fun HeatmapPage() {
    val c = Palette.colors
    var sport by remember { mutableStateOf<Sport?>(null) }
    val lines by load(sport) {
        withContext(Dispatchers.Default) {
            val t0 = System.nanoTime()
            val ws = sportData.allWorkouts().filter { it.trackId != null && (sport == null || it.sport in sport!!.family()) }
            // Traces simplifiées (15 m) et mises bout à bout, une « partie » chacune : une seule couche sur la carte
            var seg = 0
            val cache = db.kvPrefix("chaleur:")
            (ws.flatMap { w -> sportData.heatTrack(w.trackId!!, cached = cache["chaleur:" + w.trackId]).let { pts -> seg++; pts.map { it.copy(seg = seg * 1000 + it.seg) } } } to ws.size).also {
                if (app.monivie.BuildConfig.DEBUG) android.util.Log.d("MoniPerf", "chaleur ${ws.size} traces, ${it.first.size} points : ${(System.nanoTime() - t0) / 1_000_000} ms")
            }
        }
    }
    var handle by remember { mutableStateOf<app.monivie.ui.map.MapHandle?>(null) }
    LaunchedEffect(handle, lines) {
        val h = handle ?: return@LaunchedEffect
        val pts = lines?.first ?: return@LaunchedEffect
        h.line("chaleur", pts, c.accent, 3f, opacity = 0.35f)
        // Cadré sur là où vous sortez le plus : une sortie lointaine (vacances) ne dézoome pas toute la carte
        app.monivie.geo.coreBounds(pts)?.let { h.fit(it, intArrayOf(30, 30, 30, 30)) }
    }
    @OptIn(ExperimentalLayoutApi::class)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Tout", sport == null) { sport = null }
            listOf(Sport.RUNNING, Sport.CYCLING, Sport.HIKING).forEach { s -> Choice(s.family().joinToString(", ") { it.label.substringBefore(" à pied") }, sport == s) { sport = s } }
        }
        Box(Modifier.fillMaxWidth().height(520.dp).clip(RoundedCornerShape(18.dp))) {
            MvMap(Modifier.fillMaxSize(), dark = mapDark(), onReady = { handle = it })
        }
        Text(lines?.let { "${it.second} trace" + (if (it.second > 1) "s" else "") + ". Calculée sur le téléphone, jamais envoyée." } ?: "Calcul…",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
}

// =====================================================================================  Segments

/** Les segments créés depuis vos sorties, avec vos meilleurs passages. */
@Composable
fun SegmentsPage() {
    val c = Palette.colors
    val nav = LocalNav.current
    val app = LocalApp.current
    val list by load { sportData.segments().map { it to sportData.efforts(it.id) } }
    var open by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCard {
            Text("Vos segments", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("Une côte, un tour de lac, la ligne droite du quai… Ouvrez une sortie, touchez « Créer un segment » et choisissez le morceau. " +
                "Chaque passage, dans vos sorties passées et à venir, est chronométré : votre classement personnel, sans compte ni serveur.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
        }
        list?.forEach { (s, efforts) ->
            MvCard(onClick = { open = if (open == s.id) null else s.id }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Timeline, null, tint = Blue, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(s.name, style = MaterialTheme.typography.titleMedium, color = c.text)
                        Text(s.sport.label + " · " + kmText(s.meters) + " km · ${efforts.size} passage" + (if (efforts.size > 1) "s" else ""),
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    efforts.firstOrNull()?.let { Text(durationText(it.seconds), style = MaterialTheme.typography.titleMedium.merge(TabularNums), color = Gold) }
                }
                if (open == s.id) {
                    Spacer(Modifier.height(8.dp))
                    efforts.take(10).forEachIndexed { i, e -> EffortRow(i + 1, e, s) { nav.push(Route.Activity(e.trackId)) } }
                    if (confirm != s.id) TextButton(onClick = { confirm = s.id }) { Text("Supprimer ce segment", color = c.bad) }
                    else OutlinedButton(onClick = { app.sportData.deleteSegment(s.id); confirm = null }) { Text("Confirmer la suppression", color = c.bad) }
                }
            }
        }
    }
}

@Composable
private fun EffortRow(rank: Int, e: SegmentEffort, s: Segment, onClick: () -> Unit) {
    val c = Palette.colors
    val day = Instant.ofEpochMilli(e.start).atZone(ZoneId.systemDefault()).toLocalDate()
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$rank", style = MaterialTheme.typography.labelLarge, color = if (rank == 1) Gold else c.textSecondary, modifier = Modifier.width(28.dp))
        Text(Fmt.dayLong(day), style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
        val (v, u) = speedOrPace(s.sport, s.meters / e.seconds)
        Text("$v $u", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(end = 10.dp))
        Text(durationText(e.seconds), style = MaterialTheme.typography.titleSmall.merge(TabularNums), color = c.text)
    }
}

// =====================================================================================  Matériel

/** Chaussures et vélos : les km de chaque sortie s'additionnent, avec une alerte d'usure. */
@Composable
fun GearPage() {
    val c = Palette.colors
    val app = LocalApp.current
    val data by load { sportData.gear to sportData.gearKm() }
    var adding by remember { mutableStateOf(false) }
    val (list, km) = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCard {
            Text("Matériel", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("Ajoutez vos chaussures ou vos vélos : chaque nouvelle sortie du sport choisi leur est comptée d'office (modifiable dans la sortie). " +
                "Des chaussures de course durent en général 600 à 800 km.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
        }
        list.forEach { g ->
            val k = km[g.id] ?: g.startKm
            MvCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(g.name + if (g.retired) " (à la retraite)" else "", style = MaterialTheme.typography.titleMedium, color = if (g.retired) c.textSecondary else c.text)
                        Text(g.kind.label + (if (g.defaultFor.isNotEmpty()) " · " + g.defaultFor.joinToString(", ") { it.label.lowercase() } else ""),
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    Text(Fmt.num(k, 0) + " km", style = MaterialTheme.typography.titleLarge.merge(TabularNums), color = if (g.worn(k)) c.bad else c.text)
                }
                g.limitKm?.let { lim ->
                    LinearProgressIndicator(progress = { (k / lim).toFloat().coerceIn(0f, 1f) }, color = if (g.worn(k)) c.bad else if (k > lim * 0.8) Gold else Green,
                        trackColor = c.field, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(6.dp).clip(CircleShape))
                    if (g.worn(k)) Text("Usé : plus de ${Fmt.num(lim, 0)} km. Pensez à le remplacer.", style = MaterialTheme.typography.bodySmall, color = c.bad, modifier = Modifier.padding(top = 6.dp))
                }
                Row {
                    TextButton(onClick = { app.sportData.gear = list.map { if (it.id == g.id) it.copy(retired = !it.retired) else it } }) {
                        Text(if (g.retired) "Remettre en service" else "Mettre à la retraite", color = c.accent)
                    }
                    TextButton(onClick = { app.sportData.gear = list.filter { it.id != g.id } }) { Text("Supprimer", color = c.bad) }
                }
            }
        }
        OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Default.Add, null, tint = c.accent); Text(" Ajouter du matériel", color = c.text)
        }
    }
    if (adding) GearSheet(onDismiss = { adding = false }) { g -> app.sportData.gear = list + g; adding = false }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GearSheet(onDismiss: () -> Unit, onAdd: (Gear) -> Unit) {
    val c = Palette.colors
    val app = LocalApp.current
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(Gear.Kind.SHOES) }
    var sports by remember { mutableStateOf(setOf(Sport.RUNNING, Sport.TRAIL)) }
    var start by remember { mutableStateOf("0") }
    var limit by remember { mutableStateOf("700") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Nouveau matériel", style = MaterialTheme.typography.headlineSmall, color = c.text)
            OutlinedTextField(name, { name = it }, label = { Text("Nom (marque, modèle…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Gear.Kind.entries.forEach { k -> Choice(k.label, k == kind) {
                    kind = k
                    limit = k.defaultLimit?.let { Fmt.num(it, 0) } ?: ""
                    sports = when (k) { Gear.Kind.SHOES -> setOf(Sport.RUNNING, Sport.TRAIL); Gear.Kind.BIKE -> setOf(Sport.CYCLING); else -> emptySet() }
                } }
            }
            Text("Compté d'office pour :", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (GPS_SPORTS - Sport.OTHER).forEach { s -> Choice(s.label, s in sports) { sports = if (s in sports) sports - s else sports + s } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(start, { start = it.filter(Char::isDigit) }, label = { Text("Km déjà faits") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                OutlinedTextField(limit, { limit = it.filter(Char::isDigit) }, label = { Text("Alerte à (km)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            }
            Button(onClick = {
                onAdd(Gear(app.sportData.newId("materiel"), name.trim(), kind, sports, start.toDoubleOrNull() ?: 0.0, limit.toDoubleOrNull()?.takeIf { it > 0 }))
            }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) { Text("Ajouter") }
        }
    }
}

// =====================================================================================  Coach et fractionné

/** Réglages du coach vocal, séances de fractionné, confidentialité des exports. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoachPage() {
    val c = Palette.colors
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by load { Triple(sportData.voice, sportData.intervalPlans, sportData.privacyMeters) }
    val screen by load { sportData.liveFields to sportData.autoLapKm }
    var speaker by remember { mutableStateOf<Speaker?>(null) }
    var ttsFailed by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { speaker?.shutdown() } }
    var creating by remember { mutableStateOf(false) }
    val (v, plans, privacy) = saved ?: return
    fun set(n: Voice.Settings) { scope.launch(Dispatchers.IO) { app.sportData.voice = n } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SafetyCard()
        MvCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Coach vocal", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text("Annonces dans les écouteurs pendant l'enregistrement, écran éteint. La musique baisse le temps de la phrase.",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                Switch(v.enabled, { set(v.copy(enabled = it)) }, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
            }
            if (v.enabled) {
                Text("Une annonce tous les…", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.0 to "Sans (distance)", 0.5 to "500 m", 1.0 to "1 km", 2.0 to "2 km", 5.0 to "5 km").forEach { (k, l) -> Choice(l, v.everyKm == k) { set(v.copy(everyKm = k)) } }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Sans (durée)", 5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min").forEach { (k, l) -> Choice(l, v.everyMin == k) { set(v.copy(everyMin = k)) } }
                }
                ToggleRow("Allure ou vitesse moyenne", v.sayPace) { set(v.copy(sayPace = it)) }
                ToggleRow("Temps du dernier kilomètre", v.sayLastSplit) { set(v.copy(sayLastSplit = it)) }
                ToggleRow("Pouls (capteur Bluetooth)", v.sayHr) { set(v.copy(sayHr = it)) }
                ToggleRow("Pause et reprise", v.sayPause) { set(v.copy(sayPause = it)) }
                OutlinedButton(onClick = {
                    val s = speaker ?: Speaker(context).also { speaker = it }
                    s.say(Voice.update(v, Sport.RUNNING, true, 5000.0, 1650.0, 320.0, 152.0))
                    scope.launch { kotlinx.coroutines.delay(2500); ttsFailed = s.failed }
                }, modifier = Modifier.padding(top = 8.dp)) { Text("Écouter un exemple", color = c.text) }
                if (ttsFailed) Text("Pas de voix française sur ce téléphone : installez une synthèse vocale (par exemple RHVoice ou eSpeak NG, sur F-Droid) " +
                    "puis choisissez-la dans Paramètres › Accessibilité › Synthèse vocale.", style = MaterialTheme.typography.bodySmall, color = c.bad, modifier = Modifier.padding(top = 6.dp))
            }
        }

        MvCard {
            Text("Alertes d'allure et de pouls", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("La voix prévient et le téléphone vibre quand vous sortez de votre zone plus de 15 secondes, même sans coach vocal. Muettes pendant un fractionné.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
            ToggleRow("Allure (course, marche)", v.paceAlert) { on -> set(if (on) v.copy(paceFast = 300, paceSlow = 360) else v.copy(paceFast = 0, paceSlow = 0)) }
            if (v.paceAlert) {
                Stepper("Pas plus vite que", paceText(v.paceFast), { set(v.copy(paceFast = (v.paceFast - 5).coerceAtLeast(120))) },
                    { if (v.paceFast + 5 < v.paceSlow) set(v.copy(paceFast = v.paceFast + 5)) })
                Stepper("Pas plus lent que", paceText(v.paceSlow), { if (v.paceSlow - 5 > v.paceFast) set(v.copy(paceSlow = v.paceSlow - 5)) },
                    { set(v.copy(paceSlow = (v.paceSlow + 5).coerceAtMost(1200))) })
            }
            ToggleRow("Pouls (capteur Bluetooth)", v.hrAlert) { on -> set(if (on) v.copy(hrLow = 120, hrHigh = 155) else v.copy(hrLow = 0, hrHigh = 0)) }
            if (v.hrAlert) {
                Stepper("Pas en dessous de", "${v.hrLow} bpm", { set(v.copy(hrLow = (v.hrLow - 5).coerceAtLeast(60))) },
                    { if (v.hrLow + 5 < v.hrHigh) set(v.copy(hrLow = v.hrLow + 5)) })
                Stepper("Pas au-dessus de", "${v.hrHigh} bpm", { if (v.hrHigh - 5 > v.hrLow) set(v.copy(hrHigh = v.hrHigh - 5)) },
                    { set(v.copy(hrHigh = (v.hrHigh + 5).coerceAtMost(220))) })
            }
        }

        MvCard {
            Text("Métronome de cadence", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("En course, un bip court à chaque pas, par-dessus la musique, pour tenir une cadence (170 à 180 pas par minute ménagent les genoux). Coupé pendant les pauses.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
            ToggleRow("Métronome", v.metronome > 0) { on -> set(v.copy(metronome = if (on) 170 else 0)) }
            if (v.metronome > 0) Stepper("Cadence", "${v.metronome} pas/min", { set(v.copy(metronome = (v.metronome - 2).coerceAtLeast(Metronome.MIN))) },
                { set(v.copy(metronome = (v.metronome + 2).coerceAtMost(Metronome.MAX))) })
        }

        ReminderCard()

        MvCard {
            Text("Fractionné guidé", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("Choisissez une séance avant de partir (bouton « Fractionné » sur l'écran d'enregistrement) : la voix annonce chaque étape et le téléphone vibre, même sans coach vocal.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            (plans + IntervalPlan.PRESETS).forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.bodyLarge, color = c.text)
                        Text(p.summary(), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    if (p in plans) IconButton(onClick = { scope.launch(Dispatchers.IO) { app.sportData.intervalPlans = plans - p } }) {
                        Icon(Icons.Default.DeleteOutline, "Supprimer", tint = c.textSecondary)
                    }
                }
            }
            TextButton(onClick = { creating = true }) { Icon(Icons.Default.Add, null, tint = c.accent); Text(" Créer une séance", color = c.accent) }
        }

        screen?.let { (fields, autoLap) ->
            MvCard {
                Text("Écran d'enregistrement", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Les trois grands chiffres sous la durée : touchez une case pour la changer.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                var slot by remember { mutableStateOf<Int?>(null) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fields.forEachIndexed { i, f -> Box(Modifier.weight(1f)) { Choice(f.label, slot == i) { slot = if (slot == i) null else i } } }
                }
                slot?.let { s ->
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                        LiveField.entries.forEach { f ->
                            Choice(f.label, fields[s] == f) {
                                scope.launch(Dispatchers.IO) { app.sportData.liveFields = fields.toMutableList().also { it[s] = f } }; slot = null
                            }
                        }
                    }
                }
                Text("Tour automatique", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.0 to "Non", 1.0 to "Chaque km", 5.0 to "Tous les 5 km", 10.0 to "Tous les 10 km").forEach { (k, l) ->
                        Choice(l, autoLap == k) { scope.launch(Dispatchers.IO) { app.sportData.autoLapKm = k } }
                    }
                }
            }
        }

        MvCard {
            Text("Confidentialité des exports", style = MaterialTheme.typography.titleMedium, color = c.text)
            Text("À l'export GPX, le début et la fin de la trace sont retirés : on ne voit pas d'où vous partez (votre domicile). La trace gardée sur le téléphone reste entière.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Rien", 200 to "200 m", 500 to "500 m", 1000 to "1 km").forEach { (mtr, l) ->
                    Choice(l, privacy == mtr) { scope.launch(Dispatchers.IO) { app.sportData.privacyMeters = mtr } }
                }
            }
        }
    }
    if (creating) PlanEditor(onDismiss = { creating = false }) { p -> scope.launch(Dispatchers.IO) { app.sportData.intervalPlans = plans + p }; creating = false }
}

private fun paceText(secondsPerKm: Int) = "${secondsPerKm / 60}'" + (secondsPerKm % 60).toString().padStart(2, '0') + "\"/km"

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.weight(1f))
        IconButton(onClick = onMinus) { Icon(Icons.Default.Remove, "Moins", tint = c.accent) }
        Text(value, style = MaterialTheme.typography.titleMedium.merge(TabularNums), color = c.text, textAlign = TextAlign.Center, modifier = Modifier.width(96.dp))
        IconButton(onClick = onPlus) { Icon(Icons.Default.Add, "Plus", tint = c.accent) }
    }
}

@Composable
private fun ToggleRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
        Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PlanEditor(onDismiss: () -> Unit, onSave: (IntervalPlan) -> Unit) {
    val c = Palette.colors
    var name by remember { mutableStateOf("") }
    var repeats by remember { mutableStateOf("6") }
    var byDistance by remember { mutableStateOf(false) }
    var work by remember { mutableStateOf("60") }
    var rest by remember { mutableStateOf("60") }
    var warm by remember { mutableStateOf("10") }
    var cool by remember { mutableStateOf("5") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Nouvelle séance", style = MaterialTheme.typography.headlineSmall, color = c.text)
            OutlinedTextField(name, { name = it }, label = { Text("Nom") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Efforts en secondes", !byDistance) { byDistance = false; work = "60" }
                Choice("Efforts en mètres", byDistance) { byDistance = true; work = "400" }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumField(repeats, "Répétitions", Modifier.weight(1f)) { repeats = it }
                NumField(work, if (byDistance) "Effort (m)" else "Effort (s)", Modifier.weight(1f)) { work = it }
                NumField(rest, "Récup (s)", Modifier.weight(1f)) { rest = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumField(warm, "Échauffement (min)", Modifier.weight(1f)) { warm = it }
                NumField(cool, "Retour au calme (min)", Modifier.weight(1f)) { cool = it }
            }
            val n = repeats.toIntOrNull() ?: 0
            val w = work.toIntOrNull() ?: 0
            Button(onClick = {
                val effort = if (byDistance) Step(Step.Kind.WORK, meters = w) else Step(Step.Kind.WORK, seconds = w)
                onSave(IntervalPlan(name.ifBlank { "$n × " + effort.amount() },
                    warm.toIntOrNull()?.takeIf { it > 0 }?.let { Step(Step.Kind.WARMUP, seconds = it * 60) }, effort,
                    rest.toIntOrNull()?.takeIf { it > 0 }?.let { Step(Step.Kind.REST, seconds = it) }, n,
                    cool.toIntOrNull()?.takeIf { it > 0 }?.let { Step(Step.Kind.COOLDOWN, seconds = it * 60) }))
            }, enabled = n in 1..50 && w > 0, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) { Text("Garder la séance") }
        }
    }
}

@Composable
private fun NumField(value: String, label: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, { onChange(it.filter(Char::isDigit).take(5)) }, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = modifier)
}


// =====================================================================================  Bilan de l'année

/** « 53 min », « 1 h 27 » : une durée de bilan, sans les secondes. */
private fun hoursText(seconds: Double): String {
    val m = (seconds / 60).toInt()
    return if (m < 60) "$m min" else "${m / 60} h " + (m % 60).toString().padStart(2, '0')
}

private val MOMENTS = listOf("le matin", "le midi", "l'après-midi", "le soir")

/** Le bilan d'une année : totaux, comparaison avec l'année d'avant, sports, mois par mois, habitudes. */
@Composable
private fun YearReviewBlock(workouts: List<Workout>) {
    val c = Palette.colors
    val nav = LocalNav.current
    val years = remember(workouts) { YearReview.years(workouts) }
    var year by remember(workouts) { mutableStateOf(years.first()) }
    val r = remember(workouts, year) { YearReview.of(workouts, year) }
    val before = remember(workouts, year) { YearReview.of(workouts, year - 1).takeIf { it.count > 0 } }
    val i = years.indexOf(year)
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { year = years[i + 1] }, enabled = i < years.lastIndex) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Année d'avant") }
        Text("Bilan $year", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
        IconButton(onClick = { year = years[i - 1] }, enabled = i > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Année d'après") }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        BigStat(r.count.toString(), null, if (r.count > 1) "sorties" else "sortie", Modifier.weight(1f), align = Alignment.Start)
        BigStat(Fmt.num(r.meters / 1000, 0), "km", "distance", Modifier.weight(1f), align = Alignment.Start)
        BigStat(Fmt.num(r.seconds / 3600, 0), "h", "de sport", Modifier.weight(1f), align = Alignment.Start)
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        BigStat(Fmt.num(r.ascent, 0), "m", "D+", Modifier.weight(1f), align = Alignment.Start)
        BigStat(r.activeDays.toString(), null, "jours actifs", Modifier.weight(1f), align = Alignment.Start)
        BigStat(r.longestStreakDays.toString(), null, "jours d'affilée", Modifier.weight(1f), align = Alignment.Start)
    }
    before?.let { b ->
        fun pct(now: Double, was: Double) = if (was <= 0) null else ((now - was) / was * 100)
        val parts = listOfNotNull(
            pct(r.seconds, b.seconds)?.let { "temps " + (if (it >= 0) "+" else "") + Fmt.num(it, 0) + " %" },
            pct(r.meters, b.meters)?.let { "distance " + (if (it >= 0) "+" else "") + Fmt.num(it, 0) + " %" },
        )
        if (parts.isNotEmpty()) Text("Par rapport à ${year - 1} : " + parts.joinToString(", ") + ".",
            style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 10.dp))
    }
    // Mois par mois
    val max = r.months.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val accent = c.accent
    val track = c.separator
    Canvas(Modifier.fillMaxWidth().height(64.dp).padding(top = 12.dp)) {
        val bw = size.width / 12
        r.months.forEachIndexed { k, v ->
            val h = (v / max * size.height).toFloat().coerceAtLeast(if (v > 0) 3f else 1f)
            drawRect(if (v > 0) accent else track, Offset(k * bw + bw * 0.15f, size.height - h), androidx.compose.ui.geometry.Size(bw * 0.7f, h))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        "JFMAMJJASOND".forEach { Text(it.toString(), style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f), textAlign = TextAlign.Center) }
    }
    // Sports
    r.sports.take(4).forEach { (s, n, secs) ->
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(s.label, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
            Text("$n · " + hoursText(secs), style = MaterialTheme.typography.bodyMedium.merge(TabularNums), color = c.textSecondary)
        }
        LinearProgressIndicator(progress = { (secs / r.seconds).toFloat() }, color = accent, trackColor = track,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp).clip(RoundedCornerShape(2.dp)))
    }
    // Habitudes
    val habits = listOfNotNull(
        r.favoriteDay?.let { "Votre jour : le " + it.getDisplayName(TextStyle.FULL, Locale.FRENCH) + "." },
        r.favoriteMoment?.let { "Vous sortez surtout " + MOMENTS[it] + "." },
        r.bestMonth?.let { (mo, secs) -> "Mois le plus actif : " + java.time.Month.of(mo).getDisplayName(TextStyle.FULL, Locale.FRENCH) + " (" + hoursText(secs) + ")." },
    )
    if (habits.isNotEmpty()) Text(habits.joinToString(" "), style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 10.dp))
    r.longest?.let { w ->
        val d = w.start.atZone(ZoneId.systemDefault()).toLocalDate()
        val label = (w.title ?: w.sport.label) + " · " + d.dayOfMonth + " " + d.month.getDisplayName(TextStyle.FULL, Locale.FRENCH) +
            (w.distanceM?.takeIf { it > 0 }?.let { " · " + Fmt.num(it / 1000, 1) + " km" } ?: "")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = w.trackId != null) { w.trackId?.let { nav.push(Route.Activity(it)) } }
            .padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.EmojiEvents, null, tint = Gold, modifier = Modifier.size(18.dp))
            Column(Modifier.padding(start = 8.dp).weight(1f)) {
                Text("Plus longue sortie", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Text(label, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}


/** Rappels d'entraînement : jours et heure, une notification si rien n'est fait ce jour-là. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderCard() {
    val c = Palette.colors
    val context = LocalContext.current
    var r by remember { mutableStateOf(app.monivie.geo.Reminder.get(context)) }
    fun set(v: app.monivie.geo.Reminder.Settings) { r = v; app.monivie.geo.Reminder.set(context, v) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    MvCard {
        Text("Rappels d'entraînement", style = MaterialTheme.typography.titleMedium, color = c.text)
        Text("Une notification les jours choisis, avec la séance de votre plan s'il y en a un. Rien si vous avez déjà bougé ce jour-là.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
        ToggleRow("Me rappeler de m'entraîner", r.enabled) { on ->
            if (on && android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            set(r.copy(enabled = on))
        }
        if (r.enabled) {
            val names = listOf("L", "M", "M", "J", "V", "S", "D")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 12.dp, top = 4.dp)) {
                java.time.DayOfWeek.entries.forEachIndexed { i, d ->
                    androidx.compose.material3.FilterChip(d in r.days, { set(r.copy(days = if (d in r.days) r.days - d else r.days + d)) }, { Text(names[i]) })
                }
            }
            Stepper("Heure", "%d h %02d".format(r.hour, r.minute),
                { val m = (r.hour * 60 + r.minute - 15 + 1440) % 1440; set(r.copy(hour = m / 60, minute = m % 60)) },
                { val m = (r.hour * 60 + r.minute + 15) % 1440; set(r.copy(hour = m / 60, minute = m % 60)) })
        }
    }
}
