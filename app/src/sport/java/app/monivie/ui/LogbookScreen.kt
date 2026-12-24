package app.monivie.ui

import androidx.compose.runtime.rememberUpdatedState
import app.monivie.geo.Speaker
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.monivie.data.Fmt
import app.monivie.data.Sport
import app.monivie.geo.Logbook
import app.monivie.geo.Logbook.Kind
import app.monivie.geo.sportData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Séance du carnet à afficher (touchée dans la liste des activités), montrée par Flavor.Overlays. */
var openLog by mutableStateOf<String?>(null)

/** Carte d'accueil : ouvrir le carnet de séance, ou reprendre celle en cours. */
@Composable
fun LogbookCard() {
    val c = Palette.colors
    val app = LocalApp.current
    var open by remember { mutableStateOf(false) }
    val version by app.repo.version.collectAsState()
    val draft by load(version, open) { app.sportData.logDraft }
    MvCard(onClick = { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.EditNote, null, tint = c.accent, modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                val d = draft
                Text(if (d != null) Logbook.label(d.sport) + " en cours" else "Séance sans GPS", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(if (d != null) d.summary().ifEmpty { "Touchez pour reprendre" } else "Escalade, street workout, muscu, piscine, figures en skate, BMX, roller",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.textSecondary)
        }
    }
    if (open) LogbookDialog { open = false }
}

/** Le carnet : choix du sport, puis la séance en direct. */
@Composable
fun LogbookDialog(onDismiss: () -> Unit) {
    val c = Palette.colors
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<Logbook.Session?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var bests by remember { mutableStateOf<Logbook.Bests?>(null) }
    var progress by remember { mutableStateOf<List<Logbook.Series>>(emptyList()) }
    var custom by remember { mutableStateOf<List<String>>(emptyList()) }
    var confirmQuit by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            session = app.sportData.logDraft
            val all = app.sportData.allLogs().values
            bests = Logbook.bests(all)
            progress = Logbook.progress(all)
        }
        loaded = true
    }
    LaunchedEffect(session?.sport) {
        val s = session?.sport ?: return@LaunchedEffect
        custom = withContext(Dispatchers.IO) { app.sportData.logCustom(s) }
    }
    fun update(s: Logbook.Session) {
        session = s
        scope.launch(Dispatchers.IO) { app.sportData.logDraft = s }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding()) {
            val s = session
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Fermer (la séance en cours est gardée)", tint = c.text) }
                Text(if (s == null) "Carnet de séance" else Logbook.label(s.sport), style = MaterialTheme.typography.titleLarge, color = c.text,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s != null) TextButton(onClick = { confirmQuit = true }) { Text("Abandonner", color = c.bad) }
            }
            if (!loaded) return@Column
            if (s == null) {
                SportPicker(bests, progress) { sp -> update(Logbook.Session(sp, System.currentTimeMillis())) }
            } else {
                KeepScreenOn()
                Chrono(s.startMs)
                Box(Modifier.weight(1f)) {
                    when (s.kind) {
                        Kind.CLIMB -> ClimbPanel(s, ::update)
                        Kind.SETS -> SetsPanel(s, bests, custom, { n -> custom = custom + n; scope.launch(Dispatchers.IO) { app.sportData.addLogCustom(s.sport, n) } }, ::update)
                        Kind.POOL -> PoolPanel(s, ::update)
                        Kind.TRICKS -> TricksPanel(s, bests, custom, { n -> custom = custom + n; scope.launch(Dispatchers.IO) { app.sportData.addLogCustom(s.sport, n) } }, ::update)
                        null -> {}
                    }
                }
                Button(enabled = !saving, onClick = {
                    saving = true
                    scope.launch {
                        withContext(Dispatchers.IO) { app.sportData.finishLog(app, s) }
                        saving = false; onDismiss()
                    }
                }, modifier = Modifier.fillMaxWidth().padding(12.dp).heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                    Text("Terminer la séance")
                }
            }
        }
        if (confirmQuit) AlertDialog(onDismissRequest = { confirmQuit = false }, containerColor = c.card,
            title = { Text("Abandonner la séance ?") }, text = { Text("Rien ne sera enregistré.") },
            confirmButton = { TextButton(onClick = {
                confirmQuit = false; session = null
                scope.launch(Dispatchers.IO) { app.sportData.logDraft = null }
            }) { Text("Abandonner", color = c.bad) } },
            dismissButton = { TextButton(onClick = { confirmQuit = false }) { Text("Continuer", color = c.textSecondary) } })
    }
}

/** Comptage automatique des longueurs en cours : l'écran doit pouvoir s'éteindre (l'eau sur l'écran allumé ajouterait des longueurs). */
private val poolAutoOn = mutableStateOf(false)

@Composable
private fun KeepScreenOn() {
    if (poolAutoOn.value) return
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
}

@Composable
private fun Chrono(startMs: Long) {
    val c = Palette.colors
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startMs) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    Text(clock((now - startMs) / 1000), style = MaterialTheme.typography.displaySmall.merge(TabularNums), color = c.text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
}

private fun clock(sec: Long): String {
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun vibrate(context: Context) {
    val v = if (Build.VERSION.SDK_INT >= 31) (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    runCatching { v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 250, 150, 250), -1)) }
}

// ---------------------------------------------------------------- Choix du sport

@Composable
private fun SportPicker(bests: Logbook.Bests?, progress: List<Logbook.Series>, onPick: (Sport) -> Unit) {
    val c = Palette.colors
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text("Pour les séances où le GPS ne dit rien : on note ce qui compte vraiment, au fil de la séance.",
            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(bottom = 10.dp))
        for (sp in Logbook.SPORTS) {
            MvCard(onClick = { onPick(sp) }, modifier = Modifier.padding(bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(sp.icon(), null, tint = c.accent, modifier = Modifier.size(26.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(Logbook.label(sp), style = MaterialTheme.typography.titleMedium, color = c.text)
                        Text(when (Logbook.kindOf(sp)) {
                            Kind.CLIMB -> "Voies et blocs, cotation et style (à vue, flash, enchaînée)"
                            Kind.SETS -> "Séries et répétitions, lest, records, minuteur de repos"
                            Kind.POOL -> "Compteur de longueurs, allure aux 100 m"
                            Kind.TRICKS -> "Figures tentées et réussies, celles que vous maîtrisez"
                            null -> ""
                        }, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
            }
        }
        if (progress.isNotEmpty()) ProgressCard(progress)
        bests?.let { b -> BestsCard(b) }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ProgressCard(series: List<Logbook.Series>) {
    val c = Palette.colors
    MvCard(modifier = Modifier.padding(top = 6.dp)) {
        Text("Vos progrès", style = MaterialTheme.typography.titleMedium, color = c.text)
        Text("Séance après séance, de la première à la dernière.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        series.take(12).forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.bodyLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (s.values.size >= 2) s.first + " → " + s.last else s.last, style = MaterialTheme.typography.bodySmall,
                        color = if (s.improved) c.accent else c.textSecondary)
                }
                if (s.values.size >= 2) Sparkline(if (s.lowerIsBetter) s.values.map { -it } else s.values, if (s.improved) c.accent else c.textSecondary,
                    Modifier.width(96.dp).height(32.dp))
            }
        }
    }
}

@Composable
private fun BestsCard(b: Logbook.Bests) {
    val c = Palette.colors
    val lines = buildList {
        b.routeGrade?.let { add("Escalade : voie la plus dure enchaînée, $it") }
        b.boulderGrade?.let { add("Bloc le plus dur réussi : $it") }
        if (b.longestSwim > 0) add("Piscine : ${b.longestSwim} m d'affilée" + (b.bestPace100?.let { " · meilleure allure " + swimPace(it) + " /100 m" } ?: ""))
        b.sets.values.sortedBy { it.exercise }.take(8).forEach { add(it.exercise + " : " + setText(it)) }
        b.tricksLanded.forEach { (sp, set) -> if (set.isNotEmpty()) add(sp.label + " : ${set.size} figure" + (if (set.size > 1) "s" else "") + " réussie" + (if (set.size > 1) "s" else "")) }
    }
    if (lines.isEmpty()) return
    MvCard(modifier = Modifier.padding(top = 6.dp)) {
        Text("Vos records", style = MaterialTheme.typography.titleMedium, color = c.text)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp)) }
    }
}

private fun swimPace(sec: Double): String { val s = sec.toInt(); return "%d:%02d".format(s / 60, s % 60) }

private fun setText(s: Logbook.WorkSet): String =
    (if (s.hold) "${s.reps} s" else "${s.reps} rép.") + (if (s.kg > 0) " · " + Fmt.num(s.kg, if (s.kg % 1.0 == 0.0) 0 else 1) + " kg" else "")

// ---------------------------------------------------------------- Escalade

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClimbPanel(s: Logbook.Session, update: (Logbook.Session) -> Unit) {
    val c = Palette.colors
    var boulder by remember { mutableStateOf(s.ascents.lastOrNull()?.boulder ?: false) }
    var grade by remember { mutableStateOf(s.ascents.lastOrNull()?.grade ?: "5c") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!boulder, { boulder = false }, { Text("Voie") })
            FilterChip(boulder, { boulder = true }, { Text("Bloc") })
        }
        Text("Cotation", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
        // Ouverte sur la cotation choisie (5c par défaut) plutôt que sur le 3
        val gradeScroll = rememberScrollState()
        val density = androidx.compose.ui.platform.LocalDensity.current
        LaunchedEffect(Unit) { gradeScroll.scrollTo(with(density) { (Logbook.gradeIndex(grade).coerceAtLeast(0) * 62).dp.roundToPx() } - with(density) { 120.dp.roundToPx() }) }
        Row(Modifier.horizontalScroll(gradeScroll), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Logbook.GRADES.forEach { g ->
                FilterChip(g == grade, { grade = g }, { Text(g) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent.copy(alpha = 0.25f)))
            }
        }
        Text("Ajouter, selon comment ça s'est passé :", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            Logbook.Style.entries.forEach { st ->
                Button(onClick = { update(s.copy(ascents = s.ascents + Logbook.Ascent(grade, st, boulder))) },
                    colors = ButtonDefaults.buttonColors(containerColor = if (st.sent) c.accent else c.card, contentColor = if (st.sent) c.onAccent else c.text),
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text(st.label) }
            }
        }
        Text("À vue : du premier coup sans rien savoir · Flash : du premier coup, avec des conseils · Enchaînée : réussie après des essais.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
        HangboardCard()
        if (s.ascents.isNotEmpty()) {
            Text(s.summary(), style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            s.ascents.withIndex().reversed().forEach { (i, a) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text((if (a.boulder) "Bloc " else "Voie ") + a.grade, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.width(110.dp))
                    Text(a.style.label, style = MaterialTheme.typography.bodyMedium, color = if (a.style.sent) c.accent else c.textSecondary, modifier = Modifier.weight(1f))
                    IconButton(onClick = { update(s.copy(ascents = s.ascents.filterIndexed { j, _ -> j != i })) }) {
                        Icon(Icons.Default.DeleteOutline, "Retirer", tint = c.textSecondary)
                    }
                }
            }
        }
    }
}

/** Minuteur de poutre : suspensions et pauses chronométrées, annoncées à la voix. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HangboardCard() {
    val c = Palette.colors
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }
    var proto by remember { mutableStateOf(app.monivie.geo.Hangboard.PROTOCOLS[0]) }
    var startMs by remember { mutableStateOf<Long?>(null) }
    var elapsed by remember { mutableStateOf(0) }
    val start = startMs
    LaunchedEffect(start, proto) {
        if (start == null) return@LaunchedEffect
        var last: app.monivie.geo.Hangboard.Phase? = null
        var lastCount = 0
        while (true) {
            elapsed = Math.floorDiv(System.currentTimeMillis() - start, 1000L).toInt()
            if (elapsed < 0) {
                // Décompte avant la première suspension : « 3, 2, 1 »
                if (-elapsed in 1..3 && elapsed != lastCount) speaker.say((-elapsed).toString())
                lastCount = elapsed; delay(100); continue
            }
            val ph = app.monivie.geo.Hangboard.phase(proto, elapsed)
            if (last == null || ph.kind != last.kind || ph.rep != last.rep || ph.set != last.set) {
                speaker.say(app.monivie.geo.Hangboard.announce(proto, ph)); if (ph.kind == app.monivie.geo.Hangboard.Kind.HANG) speaker.buzz()
            } else if (ph.kind == app.monivie.geo.Hangboard.Kind.SET_REST && ph.left in 1..3) speaker.say(ph.left.toString())
            last = ph
            if (ph.kind == app.monivie.geo.Hangboard.Kind.DONE) { startMs = null; break }
            delay(250)
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 18.dp).clip(RoundedCornerShape(18.dp)).background(c.card).padding(16.dp)) {
        Text("Poutre (doigts)", style = MaterialTheme.typography.titleMedium, color = c.text)
        if (start == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                app.monivie.geo.Hangboard.PROTOCOLS.forEach { p -> FilterChip(p == proto, { proto = p }, { Text(p.name) }) }
            }
            Text(proto.level + " · " + proto.describe() + " · " + (proto.total + 59) / 60 + " min",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
            Text("Échauffez-vous avant (quelques voies faciles). Arrêtez à la moindre douleur aux doigts.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
            Button(onClick = { startMs = System.currentTimeMillis() + 5000; speaker.say("Prêt ? Départ dans 5 secondes.") },
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp)) { Text("Démarrer") }
        } else {
            val ph = app.monivie.geo.Hangboard.phase(proto, elapsed)
            val before = elapsed < 0
            Text(when {
                    before -> "Prêt…"
                    ph.kind == app.monivie.geo.Hangboard.Kind.HANG -> "Suspendu"
                    ph.kind == app.monivie.geo.Hangboard.Kind.REST -> "Pause"
                    else -> "Repos"
                }, style = MaterialTheme.typography.titleLarge,
                color = if (!before && ph.kind == app.monivie.geo.Hangboard.Kind.HANG) c.accent else c.text, modifier = Modifier.padding(top = 8.dp))
            Text(if (before) (-elapsed).toString() else "%d:%02d".format(ph.left / 60, ph.left % 60), fontSize = 56.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text("Série ${ph.set} sur ${proto.sets} · suspension ${ph.rep} sur ${proto.reps}", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            OutlinedButton(onClick = { startMs = null }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Arrêter") }
        }
    }
}

// ---------------------------------------------------------------- Séries

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetsPanel(s: Logbook.Session, bests: Logbook.Bests?, custom: List<String>, addCustom: (String) -> Unit, update: (Logbook.Session) -> Unit) {
    val c = Palette.colors
    val context = LocalContext.current
    val catalog = remember(s.sport, custom) { Logbook.exercises(s.sport) + custom.map { Logbook.Exercise(it) } }
    var ex by remember { mutableStateOf(catalog.firstOrNull { it.name == s.sets.lastOrNull()?.exercise } ?: catalog.first()) }
    val last = s.sets.lastOrNull { it.exercise == ex.name } ?: bests?.sets?.get(ex.name)
    val guidedStep = Logbook.programAt(s)?.let { (p, i) -> p.plan.getOrNull(i) }
    var reps by remember(ex, guidedStep) { mutableIntStateOf(guidedStep?.takeIf { it.exercise.name == ex.name }?.target ?: last?.reps ?: if (ex.hold) 30 else 10) }
    var kg by remember(ex) { mutableStateOf(last?.kg ?: 0.0) }
    var rest by remember { mutableIntStateOf(90) }
    var restEnd by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var record by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    // Séance guidée : l'exercice et l'objectif suivants sont mis tout seuls, et dits à la voix
    val guided = Logbook.programAt(s)
    val speaker = remember { Speaker(context) }
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }
    val nextLine by rememberUpdatedState(guided?.let { (p, i) -> Logbook.announce(p, i) })
    LaunchedEffect(guided?.first?.name, guided?.second) {
        val (p, i) = guided ?: return@LaunchedEffect
        p.plan.getOrNull(i)?.let { st -> ex = catalog.firstOrNull { it.name == st.exercise.name } ?: st.exercise }
        rest = p.rest
        if (restEnd == 0L) speaker.say(Logbook.announce(p, i))
    }
    LaunchedEffect(restEnd) {
        while (restEnd > 0) {
            now = System.currentTimeMillis()
            if (now >= restEnd) { restEnd = 0; vibrate(context); nextLine?.let { speaker.say(it) }; break }
            delay(250)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        if (guided == null) {
            val progs = remember(s.sport) { Logbook.programs(s.sport) }
            if (progs.isNotEmpty()) {
                Text("Séance guidée", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    progs.forEach { p ->
                        Column(Modifier.width(200.dp).clip(RoundedCornerShape(14.dp)).background(c.card)
                            .clickable { restEnd = 0; update(s.copy(program = p.name, programFrom = s.sets.size)) }.padding(12.dp)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.describe(), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        } else {
            val (p, i) = guided
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp)).background(c.accent.copy(alpha = 0.15f)).padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { update(s.copy(program = null)) }) { Text(if (i >= p.plan.size) "Fermer" else "Arrêter", color = c.textSecondary) }
                }
                if (i >= p.plan.size) Text("Séance terminée, bravo !", style = MaterialTheme.typography.titleLarge, color = c.accent)
                else {
                    val st = p.plan[i]
                    Text("Tour " + (i / p.steps.size + 1) + " sur " + p.rounds + " · série " + (i + 1) + " sur " + p.plan.size,
                        style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    Text(st.exercise.name + " × " + st.target + (if (st.exercise.hold) " s" else ""), style = MaterialTheme.typography.headlineSmall, color = c.text)
                    p.plan.getOrNull(i + 1)?.let { n -> Text("Ensuite : " + n.exercise.name.lowercase() + " × " + n.target + (if (n.exercise.hold) " s" else ""),
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            catalog.forEach { e -> FilterChip(e == ex, { ex = e; record = null }, { Text(e.name) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent.copy(alpha = 0.25f))) }
            FilterChip(false, { adding = true }, { Text("+ Autre") })
        }
        app.monivie.geo.Technique.of(ex.name)?.let { sh ->
            var showTech by remember(ex) { mutableStateOf(false) }
            TextButton(onClick = { showTech = true }) {
                Icon(androidx.compose.material.icons.Icons.Default.Info, null, tint = c.accent, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text("Comment faire : " + ex.name.lowercase(), color = c.accent)
            }
            if (showTech) TechniqueDialog(sh) { showTech = false }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Counter(if (ex.hold) "Secondes" else "Répétitions", reps.toString(), Modifier.weight(1f),
                onMinus = { reps = (reps - (if (ex.hold) 5 else 1)).coerceAtLeast(1) }, onPlus = { reps += if (ex.hold) 5 else 1 })
            Counter(if (s.sport == Sport.STRENGTH) "Charge (kg)" else "Lest (kg)", Fmt.num(kg, if (kg % 1.0 == 0.0) 0 else 1), Modifier.weight(1f),
                onMinus = { kg = (kg - 2.5).coerceAtLeast(0.0) }, onPlus = { kg += 2.5 })
        }
        Button(onClick = {
            val set = Logbook.WorkSet(ex.name, reps, kg, ex.hold)
            val before = (s.sets.filter { it.exercise == ex.name } + listOfNotNull(bests?.sets?.get(ex.name))).maxWithOrNull(compareBy({ it.reps }, { it.kg }))
            record = if (before != null && Logbook.isRecord(set, before)) "Record sur " + ex.name.lowercase() + " !" else null
            update(s.copy(sets = s.sets + set))
            restEnd = System.currentTimeMillis() + rest * 1000L; now = System.currentTimeMillis()
        }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
            Icon(Icons.Default.Check, null); Spacer(Modifier.width(8.dp)); Text("Série faite")
        }
        record?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = c.accent, modifier = Modifier.padding(top = 6.dp)) }
        // Repos : décompte, puis vibration
        Text("Repos entre les séries", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(45, 60, 90, 120, 180).forEach { r ->
                FilterChip(r == rest, { rest = r }, { Text(if (r < 60) "$r s" else "${r / 60}:${"%02d".format(r % 60)}") })
            }
        }
        if (restEnd > 0) {
            val left = ((restEnd - now) / 1000).coerceAtLeast(0)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(16.dp))
                .background(c.card).padding(14.dp)) {
                Text("Repos : " + clock(left), style = MaterialTheme.typography.headlineMedium.merge(TabularNums), color = c.text, modifier = Modifier.weight(1f))
                TextButton(onClick = { restEnd += 15_000 }) { Text("+15 s", color = c.accent) }
                TextButton(onClick = { restEnd = 0; if (guided != null) nextLine?.let { speaker.say(it) } }) { Text("Passer", color = c.textSecondary) }
            }
        }
        if (s.sets.isNotEmpty()) {
            Text(s.summary(), style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            s.sets.groupBy { it.exercise }.forEach { (name, l) ->
                Text(name + " : " + l.joinToString(", ") { setText(it) }, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 2.dp))
            }
            TextButton(onClick = { update(s.copy(sets = s.sets.dropLast(1))) }) {
                Icon(Icons.AutoMirrored.Filled.Undo, null, tint = c.textSecondary); Spacer(Modifier.width(6.dp)); Text("Retirer la dernière série", color = c.textSecondary)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    if (adding) NameDialog("Nouvel exercice", { adding = false }) { n -> addCustom(n); ex = Logbook.Exercise(n) }
}

@Composable
private fun Counter(label: String, value: String, modifier: Modifier, onMinus: () -> Unit, onPlus: () -> Unit) {
    val c = Palette.colors
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(c.card).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMinus) { Icon(Icons.Default.Remove, "Moins", tint = c.text) }
            Text(value, style = MaterialTheme.typography.headlineSmall.merge(TabularNums), color = c.text, modifier = Modifier.weight(1f, fill = false))
            IconButton(onClick = onPlus) { Icon(Icons.Default.Add, "Plus", tint = c.text) }
        }
    }
}

@Composable
private fun NameDialog(title: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    val c = Palette.colors
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, containerColor = c.card, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onOk(name.trim()); onDismiss() }) { Text("Ajouter", color = c.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler", color = c.textSecondary) } })
}

// ---------------------------------------------------------------- Bassin

@Composable
private fun PoolPanel(s: Logbook.Session, update: (Logbook.Session) -> Unit) {
    val c = Palette.colors
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }
    val swim = Logbook.swimAt(s)
    var restEnd by remember { mutableStateOf(0L) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    // Nouvelle répétition (ou fin) : repos annoncé, puis la suivante
    LaunchedEffect(swim?.program?.name, swim?.index) {
        val a = swim ?: return@LaunchedEffect
        val prev = a.program.plan.getOrNull(a.index - 1)?.let { a.program.blocks[it.first] }
        if (a.index > 0 && !a.finished && prev != null && prev.rest > 0) {
            restEnd = System.currentTimeMillis() + prev.rest * 1000L
            speaker.say("Repos ${prev.rest} secondes. Ensuite : " + Logbook.swimAnnounce(a))
            while (System.currentTimeMillis() < restEnd) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(250) }
            restEnd = 0; speaker.buzz(); speaker.say("C'est reparti !")
        } else speaker.say(Logbook.swimAnnounce(a))
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bassin", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(end = 8.dp))
            listOf(25, 33, 50).forEach { m -> FilterChip(m == s.poolM, { update(s.copy(poolM = m)) }, { Text("$m m") }, modifier = Modifier.padding(end = 6.dp)) }
        }
        if (swim == null) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Logbook.SWIMS.forEach { p ->
                    Column(Modifier.width(170.dp).clip(RoundedCornerShape(14.dp)).background(c.card)
                        .clickable { update(s.copy(program = p.name, programFrom = s.laps.size)) }.padding(10.dp)) {
                        Text("Séance guidée · " + p.name, style = MaterialTheme.typography.labelLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(p.level + " · " + Fmt.num(p.total.toDouble(), 0) + " m", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp)).background(c.accent.copy(alpha = 0.15f)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(swim.program.name, style = MaterialTheme.typography.labelLarge, color = c.accent, modifier = Modifier.weight(1f))
                    Text(if (swim.finished) "Fermer" else "Arrêter", style = MaterialTheme.typography.labelLarge, color = c.textSecondary,
                        modifier = Modifier.clickable { update(s.copy(program = null)) })
                }
                val b = swim.block
                when {
                    b == null -> Text("Séance terminée, bravo !", style = MaterialTheme.typography.titleMedium, color = c.text)
                    restEnd > now -> Text("Repos " + clock((restEnd - now + 999) / 1000), style = MaterialTheme.typography.titleLarge, color = c.text)
                    else -> Text((if (b.reps > 1) "${swim.rep}/${b.reps} · " else "") + "${b.meters} m ${b.what} · encore ${maxOf(0, Logbook.lapsFor(b.meters, s.poolM) * s.poolM - swim.doneInRep)} m",
                        style = MaterialTheme.typography.titleMedium, color = c.text)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Stat("Longueurs", s.laps.size.toString(), Modifier.weight(1f))
            Stat("Distance", "${s.poolDistance} m", Modifier.weight(1f))
            Stat("Allure /100 m", s.pacePer100()?.let { swimPace(it) } ?: "–", Modifier.weight(1f))
        }
        // Comptage automatique : demi-tours détectés par le capteur d'orientation (téléphone à la ceinture)
        var auto by remember { mutableStateOf(false) }
        val current by rememberUpdatedState(s)
        val upd by rememberUpdatedState(update)
        DisposableEffect(auto, s.poolM) {
            val counter = if (auto) app.monivie.geo.AutoLaps(context, s.poolM) { at ->
                val cur = current
                upd(cur.copy(laps = cur.laps + (at - cur.startMs)))
                android.util.Log.d("MoniLongueurs", "longueur ${cur.laps.size + 1}")
            }.also { it.start() } else null
            poolAutoOn.value = auto
            onDispose { counter?.stop(); poolAutoOn.value = false }
        }
        val canAuto = remember { (context.getSystemService(android.content.Context.SENSOR_SERVICE) as android.hardware.SensorManager)
            .getDefaultSensor(android.hardware.Sensor.TYPE_GAME_ROTATION_VECTOR) != null }
        if (canAuto) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Compter tout seul (essai)", style = MaterialTheme.typography.bodyLarge, color = c.text)
                Text(if (auto) "Actif : chaque demi-tour au mur compte une longueur. Éteignez l'écran avant d'entrer dans l'eau : l'eau sur l'écran appuierait sur les boutons."
                    else "Téléphone dans une pochette étanche, à la ceinture ou dans le dos : les demi-tours comptent les longueurs. Vérifiez le total et corrigez avec +1 ou Retirer.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            androidx.compose.material3.Switch(auto, { auto = it })
        }
        val lastLap = s.laps.takeLast(2).let { if (it.size == 2) it[1] - it[0] else it.firstOrNull() }
        lastLap?.let { Text("Dernière longueur : " + clock(it / 1000), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp)) }
        // Le gros bouton : facile à toucher en sortant de l'eau, téléphone au bord du bassin
        Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = 14.dp).clip(RoundedCornerShape(28.dp)).background(c.accent)
            .clickable { update(s.copy(laps = s.laps + (System.currentTimeMillis() - s.startMs))) }, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("+1", color = c.onAccent, fontSize = 72.sp, fontWeight = FontWeight.Bold)
                Text("longueur", color = c.onAccent, style = MaterialTheme.typography.titleLarge)
            }
        }
        if (s.laps.isNotEmpty()) TextButton(onClick = { update(s.copy(laps = s.laps.dropLast(1))) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.AutoMirrored.Filled.Undo, null, tint = c.textSecondary); Spacer(Modifier.width(6.dp)); Text("Retirer la dernière longueur", color = c.textSecondary)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    val c = Palette.colors
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall.merge(TabularNums), color = c.text)
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
    }
}

// ---------------------------------------------------------------- Figures

@Composable
private fun TricksPanel(s: Logbook.Session, bests: Logbook.Bests?, custom: List<String>, addCustom: (String) -> Unit, update: (Logbook.Session) -> Unit) {
    val c = Palette.colors
    val names = remember(s.sport, custom) { (Logbook.TRICKS[s.sport].orEmpty() + custom).distinct() }
    val known = bests?.tricksLanded?.get(s.sport).orEmpty()
    var adding by remember { mutableStateOf(false) }
    var gaming by remember { mutableStateOf(false) }
    fun bump(name: String, landed: Boolean) {
        val cur = s.tricks.firstOrNull { it.name == name } ?: Logbook.TrickTry(name, 0, 0)
        val next = cur.copy(landed = cur.landed + (if (landed) 1 else 0), tries = cur.tries + 1)
        update(s.copy(tricks = s.tricks.filter { it.name != name } + next))
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text(if (s.tricks.isEmpty()) "Touchez ✓ quand vous plaquez une figure, ✗ quand vous la ratez." else s.summary(),
            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(bottom = 6.dp))
        names.forEach { n ->
            val t = s.tricks.firstOrNull { it.name == n }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(n, style = MaterialTheme.typography.bodyLarge, color = c.text)
                    Text(when {
                        t != null -> "${t.landed} / ${t.tries} aujourd'hui"
                        n in known -> "Déjà réussie"
                        else -> "Pas encore réussie"
                    }, style = MaterialTheme.typography.bodySmall, color = if (t != null && t.landed > 0 || n in known) c.accent else c.textSecondary)
                }
                IconButton(onClick = { bump(n, false) }) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(c.card), contentAlignment = Alignment.Center) { Icon(Icons.Default.Close, "Ratée : $n", tint = c.textSecondary) }
                }
                IconButton(onClick = { bump(n, true) }) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) { Icon(Icons.Default.Check, "Réussie : $n", tint = c.onAccent) }
                }
            }
        }
        OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Ajouter une figure", color = c.text) }
        val word = app.monivie.geo.SkateGame.wordFor(s.sport)
        Button(onClick = { gaming = true }, colors = ButtonDefaults.buttonColors(containerColor = c.card, contentColor = c.text),
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).heightIn(min = 48.dp)) {
            Text("Jeu de " + word.toList().joinToString(".") + ". entre amis")
        }
    }
    if (adding) NameDialog("Nouvelle figure", { adding = false }) { n -> addCustom(n) }
    if (gaming) SkateGameDialog(app.monivie.geo.SkateGame.wordFor(s.sport), names) { gaming = false }
}

/** Jeu de S.K.A.T.E. : qui a quelles lettres, à qui c'est, plaquée ou ratée, et retour en arrière. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkateGameDialog(word: String, tricks: List<String>, onDismiss: () -> Unit) {
    val c = Palette.colors
    val title = word.toList().joinToString(".") + "."
    val players = remember { mutableStateListOf("Joueur 1", "Joueur 2") }
    var game by remember { mutableStateOf<app.monivie.geo.SkateGame?>(null) }
    val history = remember { mutableStateListOf<app.monivie.geo.SkateGame>() }
    var trick by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Fermer", tint = c.text) }
                Text("Jeu de $title", style = MaterialTheme.typography.titleLarge, color = c.text)
            }
            val g = game
            if (g == null) {
                Text("Le meneur tente une figure. S'il la plaque, chacun doit la refaire : celui qui la rate prend une lettre. S'il la rate, la main passe. " +
                    "Le mot complet ($title) élimine ; le dernier en jeu gagne.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 8.dp))
                players.forEachIndexed { i, n ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(n, { players[i] = it.take(20) }, singleLine = true, label = { Text("Joueur ${i + 1}") }, modifier = Modifier.weight(1f).padding(vertical = 2.dp))
                        if (players.size > 2) IconButton(onClick = { players.removeAt(i) }) { Icon(Icons.Default.DeleteOutline, "Retirer", tint = c.textSecondary) }
                    }
                }
                if (players.size < 6) TextButton(onClick = { players += "Joueur ${players.size + 1}" }) { Text("Ajouter un joueur", color = c.accent) }
                Button(onClick = { game = app.monivie.geo.SkateGame(word, players.map { it.ifBlank { "?" } }); history.clear() },
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent), shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp)) { Text("C'est parti") }
                return@Column
            }
            g.players.forEachIndexed { i, n ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (i == g.turn && !g.over) c.accent.copy(alpha = 0.18f) else c.card).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(n + (if (i == g.setter && !g.over) " · meneur" else ""), style = MaterialTheme.typography.bodyLarge,
                        color = if (g.out(i)) c.textSecondary else c.text, modifier = Modifier.weight(1f))
                    Text(if (g.out(i)) "$title éliminé" else g.lettersOf(i).ifEmpty { "—" }, style = MaterialTheme.typography.titleMedium,
                        color = if (g.letters[i] > 0) c.bad else c.textSecondary, fontWeight = FontWeight.Bold)
                }
            }
            val w = g.winner
            if (w != null) {
                Text(g.players[w] + " gagne !", style = MaterialTheme.typography.headlineSmall, color = c.accent, modifier = Modifier.padding(top = 16.dp))
                Button(onClick = { game = app.monivie.geo.SkateGame(word, g.players, setter = w); history.clear() },
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent), shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp)) { Text("Revanche") }
            } else {
                val copying = g.toCopy.isNotEmpty()
                Text(if (copying) g.players[g.turn] + " : refais " + (g.trick ?: "la figure") + " !" else g.players[g.turn] + " : à toi de proposer une figure",
                    style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(top = 14.dp))
                if (!copying && tricks.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    tricks.forEach { t -> FilterChip(t == trick, { trick = if (trick == t) null else t }, { Text(t) }) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { history += g; game = g.play(false); trick = null }, colors = ButtonDefaults.buttonColors(containerColor = c.card, contentColor = c.text),
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Ratée") }
                    Button(onClick = { history += g; game = g.play(true, trick); trick = null }, colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Plaquée") }
                }
            }
            if (history.isNotEmpty()) TextButton(onClick = { game = history.removeAt(history.lastIndex) }) { Text("Annuler le dernier coup", color = c.textSecondary) }
        }
    }
}

// ---------------------------------------------------------------- Fiche d'une séance du carnet

@Composable
fun LogDetailDialog(workoutId: String, onDismiss: () -> Unit) {
    val c = Palette.colors
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val data by load(workoutId) {
        val w = app.sportData.allWorkouts().firstOrNull { it.id == workoutId }
        w?.let { it to app.sportData.log(workoutId) }
    }
    val (w, s) = data ?: return
    AlertDialog(onDismissRequest = onDismiss, containerColor = c.card,
        icon = { Icon(w.sport.icon(), null, tint = c.accent) },
        title = { Text(w.title ?: w.sport.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(Fmt.duration(w.minutes) + (s?.summary()?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyLarge, color = c.text)
                when (s?.kind) {
                    Kind.CLIMB -> s.ascents.forEach { a -> Text((if (a.boulder) "Bloc " else "Voie ") + a.grade + " · " + a.style.label, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
                    Kind.SETS -> s.sets.groupBy { it.exercise }.forEach { (n, l) -> Text(n + " : " + l.joinToString(", ") { setText(it) }, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
                    Kind.POOL -> {
                        s.pacePer100()?.let { Text("Allure moyenne : " + swimPace(it) + " /100 m (bassin de ${s.poolM} m)", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
                        val laps = s.laps.zipWithNext { a, b -> b - a }.let { listOfNotNull(s.laps.firstOrNull()) + it }
                        laps.minOrNull()?.let { Text("Longueur la plus rapide : " + clock(it / 1000), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
                    }
                    Kind.TRICKS -> s.tricks.sortedByDescending { it.landed }.forEach { t -> Text(t.name + " : ${t.landed} / ${t.tries}", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
                    null -> {}
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer", color = c.accent) } },
        dismissButton = { TextButton(onClick = { scope.launch { withContext(Dispatchers.IO) { app.sportData.deleteLog(w) }; onDismiss() } }) { Text("Supprimer", color = c.bad) } })
}
