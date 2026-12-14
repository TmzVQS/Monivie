package app.monivie

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import app.monivie.data.AppleHealthImport
import app.monivie.data.Db
import app.monivie.data.Metric
import app.monivie.data.Prefs
import app.monivie.data.Sources
import app.monivie.data.Sport
import app.monivie.iphone.IphoneLink
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Un envoi de Moni-vie pour iPhone, de bout en bout : déchiffré, décompressé, importé. */
class IphoneImportTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun importsIphoneEnvoi() = runBlocking {
        val key = ByteArray(32) { it.toByte() }
        val sealed = javaClass.classLoader!!.getResource("iphone-envoi.bin")!!.readBytes()
        val zip = File(ctx.cacheDir, "iphone-test.zip").apply { writeBytes(IphoneLink.inflate(IphoneLink.open(key, sealed, "/v1/envoi"))) }
        ctx.getSharedPreferences("test_iphone", 0).edit().clear().commit()
        val db = Db(ctx, null)
        val imp = AppleHealthImport(ctx, db, Prefs(ctx, "test_iphone"))
        val zone = ZoneId.of("Europe/Paris")
        imp.import(Uri.fromFile(zip), zone)
        assertTrue("${imp.state.value}", imp.state.value is AppleHealthImport.State.Done)
        val d = LocalDate.of(2025, 12, 13)
        fun v(m: Metric) = db.daily(m, d, d)[d]?.get(Sources.APPLE)
        val w = db.workouts(0, Long.MAX_VALUE).single()
        assertEquals(Sport.RUNNING, w.sport)
        assertEquals(5200.0, w.distanceM!!, 1e-6)
        assertEquals(410.0, w.activeKcal!!, 1e-6)
        assertEquals(151.0, w.avgHr!!, 1e-6)
        if (!app.monivie.Edition.sport) {
            // Moni-vie : toute la santé, mais pas de tracé GPS (il va dans Moni-sport)
            assertEquals(9876.0, v(Metric.STEPS)!!, 1e-6)
            assertEquals(71.0, v(Metric.HR_AVG)!!, 1e-6)
            assertEquals(52.0, v(Metric.HR_MIN)!!, 1e-6)
            assertEquals(154.0, v(Metric.HR_MAX)!!, 1e-6)
            assertEquals(55.0, v(Metric.HR_RESTING)!!, 1e-6)
            assertEquals(72.4, v(Metric.WEIGHT)!!, 1e-6)
            assertNull(w.trackId)
            return@runBlocking
        }
        // Moni-sport : la séance et son tracé, mais aucune autre donnée de santé
        assertNull(v(Metric.STEPS)); assertNull(v(Metric.HR_RESTING))
        assertNotNull(w.trackId)
        val pts = db.track(w.trackId!!)
        assertEquals(300, pts.size)
        assertEquals(150.0, pts[10].hr!!, 1e-6)
        assertTrue(w.ascentM!! > 40)
    }
}
