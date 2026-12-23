package app.monivie.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import app.monivie.data.Fmt
import app.monivie.data.Workout
import app.monivie.geo.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max

/**
 * Image carrée d'une sortie, à partager : le tracé (sans le départ ni l'arrivée si la zone privée est réglée)
 * et les quatre chiffres principaux. Dessinée sur place, sans fond de carte : rien ne part sur Internet.
 */
suspend fun writeShareCard(context: Context, w: Workout, points: List<GeoPoint>, movingSeconds: Double): File = withContext(Dispatchers.Default) {
    val size = 1080
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    val accent = Color.rgb(255, 140, 66)
    cv.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 0f, size.toFloat(), Color.rgb(24, 28, 36), Color.rgb(12, 14, 18), Shader.TileMode.CLAMP) })

    // Tracé, dans le carré du haut (projection équirectangulaire, suffisante à cette échelle)
    if (points.size >= 2) {
        val box = android.graphics.RectF(90f, 220f, size - 90f, 720f)
        val lat0 = points.sumOf { it.lat } / points.size
        val k = cos(Math.toRadians(lat0))
        val xs = points.map { it.lon * k }; val ys = points.map { it.lat }
        val w0 = max(xs.max() - xs.min(), 1e-9); val h0 = max(ys.max() - ys.min(), 1e-9)
        val s = minOf(box.width() / w0, box.height() / h0)
        val ox = box.left + (box.width() - w0 * s) / 2; val oy = box.top + (box.height() - h0 * s) / 2
        fun px(i: Int) = (ox + (xs[i] - xs.min()) * s).toFloat()
        fun py(i: Int) = (oy + (ys.max() - ys[i]) * s).toFloat()
        val step = max(1, points.size / 1500)
        val path = Path().apply {
            moveTo(px(0), py(0))
            for (i in step until points.size step step) if (points[i].seg != points[i - step].seg) moveTo(px(i), py(i)) else lineTo(px(i), py(i))
            lineTo(px(points.lastIndex), py(points.lastIndex))
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        cv.drawPath(path, line.apply { color = Color.argb(70, 255, 140, 66); strokeWidth = 26f })
        cv.drawPath(path, line.apply { color = accent; strokeWidth = 10f })
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        cv.drawCircle(px(0), py(0), 14f, dot.apply { color = Color.rgb(46, 204, 113) })
        cv.drawCircle(px(points.lastIndex), py(points.lastIndex), 14f, dot.apply { color = accent })
    }

    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(160, 168, 180); textSize = 34f }
    val date = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH).format(w.start.atZone(ZoneId.systemDefault()))
    text.textSize = 64f
    cv.drawText((w.title ?: w.sport.label).take(28), 90f, 130f, text)
    cv.drawText(date.replaceFirstChar { it.uppercase() } + " · " + w.sport.label, 90f, 185f, sub)

    val (pv, pu) = speedOrPace(w.sport, (w.distanceM ?: 0.0) / max(movingSeconds, 1.0))
    val stats = listOf(
        Triple(kmText(w.distanceM ?: 0.0), "km", "Distance"),
        Triple(durationText(movingSeconds), "", "Temps"),
        Triple(pv, pu, if (w.sport.usesPace) "Allure" else "Vitesse"),
        Triple(Fmt.num(w.ascentM ?: 0.0, 0), "m", "Dénivelé +"),
    )
    val colW = (size - 180f) / 2
    stats.forEachIndexed { i, (v, u, label) ->
        val x = 90f + (i % 2) * colW; val y = 840f + (i / 2) * 150f
        text.textSize = 72f; cv.drawText(v, x, y, text)
        if (u.isNotEmpty()) { val vw = text.measureText(v); cv.drawText(" $u", x + vw, y, sub.apply { textSize = 38f }) }
        cv.drawText(label.uppercase(), x, y + 46f, sub.apply { textSize = 28f; letterSpacing = 0.08f })
        sub.letterSpacing = 0f
    }
    cv.drawText("Moni-sport", size - 90f - sub.apply { textSize = 30f; color = accent }.measureText("Moni-sport"), size - 50f, sub)

    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    File(dir, "sortie.png").apply { outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }; bmp.recycle() }
}
