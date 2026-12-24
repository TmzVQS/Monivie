package app.monivie

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.monivie.data.Db
import app.monivie.data.HealthConnect
import app.monivie.data.Metric
import app.monivie.data.Period
import app.monivie.data.Prefs
import app.monivie.data.Repo
import app.monivie.data.Sample
import app.monivie.data.Sources
import app.monivie.data.Withings
import app.monivie.ui.weekSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/** Résumé de la semaine : lecture dans la vraie base, et données de démonstration à la demande (`-e semaine 1`, émulateur seulement). */
@RunWith(AndroidJUnit4::class)
class WeekTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun originsFollowSourcePriority() {
        ctx.getSharedPreferences("test_week", 0).edit().clear().commit()
        val prefs = Prefs(ctx, "test_week")
        val db = Db(ctx, null)
        val repo = Repo(prefs, db, HealthConnect(ctx), Withings(prefs, db, OkHttpClient()), CoroutineScope(Dispatchers.IO))
        val d = LocalDate.of(2026, 12, 28)
        db.putDaily(listOf(
            Db.Daily(Metric.STEPS, d, "hc:montre", 9000.0), Db.Daily(Metric.STEPS, d, "hc:telephone", 7000.0), Db.Daily(Metric.STEPS, d, Sources.APPLE, 20000.0),
            Db.Daily(Metric.STEPS, d.plusDays(1), "hc:telephone", 6000.0),
            Db.Daily(Metric.STEPS, d.plusDays(5), Sources.WITHINGS, 5000.0), Db.Daily(Metric.STEPS, d.plusDays(5), "hc:montre", 9000.0),
        ))
        assertEquals(mapOf(d to "hc:montre+hc:telephone", d.plusDays(1) to "hc:telephone", d.plusDays(5) to "withings"), repo.origins(Metric.STEPS, d, d.plusDays(6)))
        assertEquals(mapOf(d to 9000.0, d.plusDays(1) to 6000.0, d.plusDays(5) to 5000.0), repo.series(Metric.STEPS, d, d.plusDays(6)))
        db.close()
    }

    @Test fun seed() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("semaine") == "1")
        val app = ctx.applicationContext as MonivieApp
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val last = Period.WEEK.range(today.minusWeeks(1))
        val r = Random(3)
        val daily = mutableListOf<Db.Daily>()
        val samples = mutableListOf<Sample>()
        for (i in 0L..75L) {
            val d = today.minusDays(i)
            val week = d in last
            fun put(m: Metric, v: Double) { daily += Db.Daily(m, d, Sources.WITHINGS, v) }
            put(Metric.SLEEP_TOTAL, (if (week) 408.0 else 438.0) + r.nextInt(-18, 18))
            put(Metric.HR_RESTING, 58.0 + r.nextInt(-1, 2))
            put(Metric.HRV, 46.0 + r.nextInt(-3, 4))
            put(Metric.STEPS, if (week && d.dayOfWeek.value == 2) 14230.0 else 7600.0 + r.nextInt(-900, 900))
            put(Metric.ENERGY_IN, 2150.0 + r.nextInt(-150, 150))
            val t = d.atTime(7, 30).atZone(zone).toInstant().toEpochMilli()
            if (i % 2 == 0L) samples += Sample(Metric.WEIGHT, t, 72.4 + r.nextDouble(-0.2, 0.2), Sources.WITHINGS)
            // Il y a deux semaines : tension au-dessus du seuil d'automesure
            val high = d in Period.WEEK.range(today.minusWeeks(2))
            if (high || i % 3 == 0L) {
                samples += Sample(Metric.SYSTOLIC, t, (if (high) 144.0 else 122.0) + r.nextInt(-3, 4), Sources.WITHINGS)
                samples += Sample(Metric.DIASTOLIC, t, (if (high) 90.0 else 78.0) + r.nextInt(-2, 3), Sources.WITHINGS)
            }
        }
        app.db.putSamples(samples); app.db.putDaily(Db.dailyFromSamples(samples, zone)); app.db.putDaily(daily)
        app.repo.changed()
        val t0 = System.nanoTime()
        for (k in 0L..3L) println("SEMAINE\n" + app.weekSummary(today.minusWeeks(k)).shareText())
        println("SEMAINE 4 résumés en ${(System.nanoTime() - t0) / 1_000_000} ms")
    }
}
