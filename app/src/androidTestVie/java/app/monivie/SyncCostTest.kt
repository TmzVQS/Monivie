package app.monivie

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.monivie.data.Db
import app.monivie.data.HealthConnect
import app.monivie.data.Metric
import app.monivie.data.Prefs
import app.monivie.data.Repo
import app.monivie.data.Sample
import app.monivie.data.Sources
import app.monivie.data.Sport
import app.monivie.data.Withings
import app.monivie.data.Workout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Une synchro sans nouveauté n'écrit rien (batterie, usure, sauvegardes inutiles), et une vraie nouveauté est bien prise. */
@RunWith(AndroidJUnit4::class)
class SyncCostTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now(zone)
    private fun ms(d: LocalDate, h: Int) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun changes(db: Db) = db.readableDatabase.rawQuery("SELECT total_changes()", null).use { it.moveToFirst(); it.getLong(0) }

    @Test fun fiveYearsOfCalculations() {
        ctx.getSharedPreferences("test_cost", 0).edit().clear().commit()
        val prefs = Prefs(ctx, "test_cost")
        prefs.birthDate = today.minusYears(35); prefs.sex = "H"; prefs.heightCm = 180.0
        val db = Db(ctx, null)
        val repo = Repo(prefs, db, HealthConnect(ctx), Withings(prefs, db, OkHttpClient()), CoroutineScope(Dispatchers.IO))
        val days = (0L..1825L).map { today.minusDays(it) }
        db.putDaily(days.map { Db.Daily(Metric.WEIGHT, it, Sources.WITHINGS, 80.0 + it.dayOfMonth / 10.0) })
        db.putDaily(days.map { Db.Daily(Metric.STEPS, it, "hc:android", 8000.0 + it.dayOfYear) })
        val t0 = System.nanoTime(); repo.computeDerived(); val t1 = System.nanoTime()
        val before = changes(db)
        repo.computeDerived()
        val t2 = System.nanoTime()
        val rewritten = changes(db) - before
        Log.i("COUT", "premier calcul ${(t1 - t0) / 1_000_000} ms, suivant ${(t2 - t1) / 1_000_000} ms, $rewritten lignes réécrites")
        val bmi = db.daily(Metric.BMI, today, today)[today]!!.values.single()
        assertEquals((80.0 + today.dayOfMonth / 10.0) / (1.8 * 1.8), bmi, 1e-6)
        assertEquals(1826, db.daily(Metric.TOTAL_KCAL, days.last(), today).size)
        assertTrue("$rewritten lignes", rewritten <= 2) // seul le total d'aujourd'hui avance
        // Nouveau poids : IMC refait ; poids effacé : IMC repris du jour d'avant ou retiré
        db.putDaily(listOf(Db.Daily(Metric.WEIGHT, today, Sources.WITHINGS, 81.0)))
        repo.computeDerived()
        assertEquals(81.0 / (1.8 * 1.8), db.daily(Metric.BMI, today, today)[today]!!.values.single(), 1e-6)
        db.deleteSource(Sources.WITHINGS)
        repo.computeDerived()
        assertTrue(db.daily(Metric.BMI, days.last(), today).isEmpty())
        db.deleteAll(); repo.computeDerived()
        assertEquals(null, db.firstDay())
    }

    @Test fun rereadingTheSameDataWritesNothing() {
        val db = Db(ctx, null)
        val from = today.minusDays(3)
        val daily = listOf(Db.Daily(Metric.STEPS, today, "hc:a", 10.0), Db.Daily(Metric.STEPS, from, "hc:a", 20.0), Db.Daily(Metric.STEPS, from, "hc:b", 30.0))
        val samples = listOf(Sample(Metric.WEIGHT, ms(today, 7), 80.0, "hc:a"), Sample(Metric.WEIGHT, ms(from, 7), 81.0, "hc:a"))
        val sport = Sport.entries.first()
        val w = Workout("w1", "hc:a", sport, Instant.ofEpochMilli(ms(today, 8)).plusNanos(1234), Instant.ofEpochMilli(ms(today, 9)), distanceM = 5000.0)
        db.putDaily(listOf(Db.Daily(Metric.STEPS, today.minusDays(9), "hc:a", 5.0), Db.Daily(Metric.STEPS, today, "withings", 7.0)))
        db.putWorkouts(listOf(Workout("autre", "withings", sport, w.start, w.end)))
        fun sync(d: List<Db.Daily> = daily, s: List<Sample> = samples, l: List<Workout> = listOf(w)) {
            db.replaceRange(Sources.HEALTH_CONNECT, from, today, d, s, null, zone)
            db.replaceWorkouts(Sources.HEALTH_CONNECT, ms(from, 0), ms(today.plusDays(1), 0), l)
        }
        sync()
        val n = changes(db); val f = db.fingerprint()
        sync()
        assertEquals(n, changes(db)); assertEquals(f, db.fingerprint())
        // Une valeur change, une disparaît, une séance est effacée
        sync(d = listOf(daily[0].copy(value = 11.0), daily[1]), s = samples.drop(1), l = emptyList())
        assertNotEquals(f, db.fingerprint())
        assertEquals(mapOf("hc:a" to 11.0, "withings" to 7.0), db.daily(Metric.STEPS, today, today)[today])
        assertEquals(mapOf("hc:a" to 20.0), db.daily(Metric.STEPS, from, from)[from])
        assertEquals(5.0, db.daily(Metric.STEPS, today.minusDays(9), today.minusDays(9)).values.single()["hc:a"]!!, 0.0) // hors période : intact
        assertEquals(1, db.samples(Metric.WEIGHT, 0, Long.MAX_VALUE).size)
        assertEquals(listOf("autre"), db.workouts(0, Long.MAX_VALUE).map { it.id })
    }
}
