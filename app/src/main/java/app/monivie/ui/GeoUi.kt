package app.monivie.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.monivie.data.Fmt
import app.monivie.data.Sport
import app.monivie.geo.Geo
import app.monivie.geo.GeoPoint
import app.monivie.geo.RouteKind
import app.monivie.geo.Split
import kotlin.math.cos
import kotlin.math.max

/** Chiffres à chasse fixe (le chrono ne « danse » pas). */
val TabularNums = TextStyle(fontFeatureSettings = "tnum")

/** Allure (min/km) d'une vitesse en m/s : « 5'12" ». */
fun paceText(mps: Double): String {
    if (mps < 0.3) return "–'––\""
    val secPerKm = 1000 / mps
    if (secPerKm >= 3600) return "–'––\""
    return "%d'%02d\"".format((secPerKm / 60).toInt(), (secPerKm % 60).toInt())
}

/** Sports où l'on parle d'allure (min/km) plutôt que de vitesse (km/h). */
val Sport.usesPace get() = this in setOf(Sport.RUNNING, Sport.TRAIL, Sport.TREADMILL, Sport.WALKING, Sport.HIKING)

fun speedOrPace(sport: Sport, mps: Double): Pair<String, String> =
    if (sport.usesPace) paceText(mps) to "/km" else Fmt.num(mps * 3.6, 1) to "km/h"

fun kmText(m: Double): String = Fmt.num(m / 1000, if (m < 10_000) 2 else 1)

fun durationText(seconds: Double): String {
    val s = seconds.toLong()
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Couleur d'un type de parcours. */
fun RouteKind.color(): Color = when (this) {
    RouteKind.HIKING -> Color(0xFFE5484D); RouteKind.MTB -> Color(0xFF8E4EC6); RouteKind.BIKE -> Color(0xFF0090FF)
    RouteKind.RUNNING -> Color(0xFFF76B15); RouteKind.WALKING -> Color(0xFF30A46C); RouteKind.OTHER -> Color(0xFF6E56CF)
}

/** Silhouette d'une trace, sans carte (listes) : vite dessinée, toujours lisible. */
@Composable
fun TrackShape(points: List<GeoPoint>, color: Color, modifier: Modifier = Modifier, strokeDp: Float = 2.5f) {
    val pts = remember(points) { Geo.simplify(points, 8.0) }
    Canvas(modifier) {
        if (pts.size < 2) return@Canvas
        val k = cos(Math.toRadians(pts.sumOf { it.lat } / pts.size))
        val minX = pts.minOf { it.lon * k }; val maxX = pts.maxOf { it.lon * k }
        val minY = pts.minOf { it.lat }; val maxY = pts.maxOf { it.lat }
        val pad = strokeDp.dp.toPx() * 2
        val w = size.width - pad * 2; val h = size.height - pad * 2
        val scale = minOf(w / max(maxX - minX, 1e-9), h / max(maxY - minY, 1e-9))
        val ox = pad + (w - (maxX - minX) * scale) / 2; val oy = pad + (h - (maxY - minY) * scale) / 2
        fun o(p: GeoPoint) = Offset((ox + (p.lon * k - minX) * scale).toFloat(), (oy + (maxY - p.lat) * scale).toFloat())
        val path = Path()
        pts.forEachIndexed { i, p -> val q = o(p); if (i == 0 || pts[i - 1].seg != p.seg) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
        drawPath(path, color, style = Stroke(strokeDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Color(0xFF30A46C), strokeDp.dp.toPx() * 1.4f, o(pts.first()))
        drawCircle(color, strokeDp.dp.toPx() * 1.4f, o(pts.last()))
    }
}

/** Profil d'altitude : aire dégradée, altitude mini/maxi, distance. */
@Composable
fun ElevationProfile(points: List<GeoPoint>, color: Color, modifier: Modifier = Modifier, marker: Double? = null) {
    val c = Palette.colors
    val data = remember(points) {
        val step = max(10.0, Geo.length(points) / 300)
        val s = Geo.resample(points, step)
        val e = Geo.smoothElevation(s.map { it.second.ele }, 3)
        s.indices.mapNotNull { i -> e[i]?.let { s[i].first to it } }
    }
    if (data.size < 2) return
    val lo = data.minOf { it.second }; val hi = data.maxOf { it.second }
    val total = data.last().first
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f).height(120.dp)) {
                Canvas(Modifier.fillMaxWidth().height(120.dp)) {
                    val range = max(hi - lo, 20.0)
                    val base = lo - range * 0.1
                    val top = base + range * 1.2
                    fun x(d: Double) = (d / total * size.width).toFloat()
                    fun y(e: Double) = (size.height - (e - base) / (top - base) * size.height).toFloat()
                    val line = Path(); val area = Path()
                    data.forEachIndexed { i, (d, e) -> if (i == 0) { line.moveTo(x(d), y(e)); area.moveTo(x(d), size.height); area.lineTo(x(d), y(e)) } else { line.lineTo(x(d), y(e)); area.lineTo(x(d), y(e)) } }
                    area.lineTo(x(total), size.height); area.close()
                    for (g in 1..3) drawLine(c.separator, Offset(0f, size.height * g / 4), Offset(size.width, size.height * g / 4), 1f)
                    drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.45f), color.copy(alpha = 0.04f))))
                    drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    marker?.let { m ->
                        val near = data.minByOrNull { kotlin.math.abs(it.first - m) } ?: return@let
                        drawLine(c.text.copy(alpha = 0.5f), Offset(x(near.first), 0f), Offset(x(near.first), size.height), 1.5f)
                        drawCircle(color, 5.dp.toPx(), Offset(x(near.first), y(near.second)))
                        drawCircle(Color.White, 2.5.dp.toPx(), Offset(x(near.first), y(near.second)))
                    }
                }
            }
            Column(Modifier.height(120.dp).padding(start = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(Fmt.num(hi, 0) + " m", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                Text(Fmt.num(lo, 0) + " m", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, end = 44.dp)) {
            Text("0 km", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f))
            Text(kmText(total / 2) + " km", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Text(kmText(total) + " km", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
    }
}

/** Gros chiffre avec son unité et sa légende (écran d'enregistrement, détail d'une séance). */
@Composable
fun BigStat(value: String, unit: String?, label: String, modifier: Modifier = Modifier, big: Boolean = false, align: Alignment.Horizontal = Alignment.CenterHorizontally) {
    val c = Palette.colors
    Column(modifier, horizontalAlignment = align) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = c.text, maxLines = 1, style = TabularNums.copy(
                fontSize = if (big) 64.sp else 30.sp, fontWeight = FontWeight.Bold, letterSpacing = if (big) (-2).sp else (-0.5).sp))
            if (unit != null) Text(unit, color = c.textSecondary, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 3.dp, bottom = if (big) 12.dp else 5.dp))
        }
        Text(label.uppercase(), color = c.textSecondary, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp))
    }
}

/** Kilomètres : allure de chacun en barre (le plus rapide plein), dénivelé, pouls. */
@Composable
fun SplitsTable(splits: List<Split>, sport: Sport, color: Color) {
    val c = Palette.colors
    if (splits.isEmpty()) return
    val speeds = splits.map { if (it.seconds > 0) it.km * 1000 / it.seconds else 0.0 }
    val fastest = speeds.max().coerceAtLeast(0.1)
    val slowest = speeds.filter { it > 0 }.minOrNull() ?: 0.0
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text("KM", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.width(34.dp))
            Text(if (sport.usesPace) "ALLURE" else "VITESSE", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f))
            Text("D+", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.width(48.dp), textAlign = TextAlign.End)
            if (splits.any { it.avgHr != null }) Text("FC", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
        }
        splits.forEachIndexed { i, s ->
            val v = speeds[i]
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(if (s.km < 0.999) Fmt.num(s.km, 2) else s.index.toString(), style = MaterialTheme.typography.bodyMedium.merge(TabularNums), color = c.text, modifier = Modifier.width(34.dp))
                Box(Modifier.weight(1f).height(22.dp)) {
                    // Barre : de 35 % (le plus lent) à 100 % (le plus rapide)
                    val f = if (fastest > slowest) 0.35f + 0.65f * ((v - slowest) / (fastest - slowest)).toFloat() else 1f
                    Box(Modifier.fillMaxWidth(f.coerceIn(0.1f, 1f)).height(22.dp).clip(RoundedCornerShape(6.dp))
                        .background(color.copy(alpha = if (v == fastest) 0.9f else 0.35f)))
                    val (txt, _) = speedOrPace(sport, v)
                    Text(if (sport.usesPace) txt else "$txt km/h",
                        style = MaterialTheme.typography.labelMedium.merge(TabularNums), color = if (v == fastest) Color.White else c.text,
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp))
                }
                Text((if (s.ascent >= 1) "+" + Fmt.num(s.ascent, 0) else "–") , style = MaterialTheme.typography.bodySmall.merge(TabularNums), color = c.textSecondary,
                    modifier = Modifier.width(48.dp), textAlign = TextAlign.End)
                if (splits.any { it.avgHr != null }) Text(s.avgHr?.let { Fmt.num(it, 0) } ?: "–", style = MaterialTheme.typography.bodySmall.merge(TabularNums),
                    color = c.textSecondary, modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
            }
        }
    }
}

/** Petite pastille colorée + texte (légende, type de parcours). */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** Durée et calories prévues, avec d'où elles viennent. */
@Composable
fun EffortSummary(e: app.monivie.geo.Estimate.Effort, kind: RouteKind, modifier: Modifier = Modifier) {
    val c = Palette.colors
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            BigStat(Fmt.duration(e.seconds / 60), null, if (kind in setOf(RouteKind.HIKING, RouteKind.WALKING, RouteKind.OTHER)) "Marche estimée" else "Durée estimée",
                Modifier.weight(1f), align = Alignment.Start)
            BigStat("≈ " + Fmt.num(e.kcal, 0), "kcal", "Calories actives", Modifier.weight(1f), align = Alignment.Start)
        }
        e.stages?.let { n ->
            Text("Long itinéraire : environ $n étapes de 6 h de marche.", style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(top = 8.dp))
        }
        val how = buildList {
            add(if (e.factor != null) "durée adaptée à votre rythme (" + (if (e.factor >= 1) "+" else "−") + Fmt.num(kotlin.math.abs(e.factor - 1) * 100, 0) + " % par rapport à la référence, d'après vos sorties)"
                else when (kind) {
                    RouteKind.HIKING, RouteKind.WALKING, RouteKind.OTHER -> "durée selon la norme des panneaux de rando (4 km/h, 300 m de montée à l'heure), hors pauses"
                    RouteKind.RUNNING -> "durée à 10 km/h, montées comprises"
                    else -> "durée à allure moyenne, montées comprises"
                })
            add(if (e.weightKnown) "calories pour ${Fmt.num(e.weightKg, 1)} kg (votre dernière pesée)" else "calories pour 70 kg : ajoutez une pesée pour un calcul juste")
        }
        Text(how.joinToString(" ; ").replaceFirstChar { it.uppercase() } + ".", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
    }
}
