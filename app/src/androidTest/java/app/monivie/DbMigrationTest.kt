package app.monivie

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.monivie.data.Db
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/** Une base de la version 4 (Moni-vie 1.6) passe en version 5 sans perdre ses séances. */
@RunWith(AndroidJUnit4::class)
class DbMigrationTest {
    @Test fun version4VersVersion5() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-test.db"
        ctx.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(ctx.getDatabasePath(name), null).use { db ->
            db.execSQL("CREATE TABLE daily (metric TEXT NOT NULL, day TEXT NOT NULL, source TEXT NOT NULL, value REAL NOT NULL, PRIMARY KEY (metric, day, source))")
            db.execSQL("CREATE TABLE samples (metric TEXT NOT NULL, time INTEGER NOT NULL, source TEXT NOT NULL, value REAL NOT NULL, PRIMARY KEY (metric, time, source))")
            db.execSQL("CREATE TABLE workouts (id TEXT PRIMARY KEY, source TEXT NOT NULL, sport TEXT NOT NULL, start INTEGER NOT NULL, end_time INTEGER NOT NULL, " +
                "distance REAL, kcal REAL, avg_hr REAL, max_hr REAL, title TEXT, ascent REAL, track TEXT)")
            db.execSQL("CREATE TABLE track_points (track TEXT NOT NULL, i INTEGER NOT NULL, seg INTEGER NOT NULL DEFAULT 0, lat REAL NOT NULL, lon REAL NOT NULL, " +
                "ele REAL, t INTEGER, hr REAL, cad REAL, pow REAL, PRIMARY KEY (track, i))")
            db.execSQL("INSERT INTO workouts (id, source, sport, start, end_time, distance) VALUES ('apple:1', 'apple', 'running', 1000, 2000, 5000)")
            db.version = 4
        }
        val db = Db(ctx, name)
        val old = db.workouts(0, Long.MAX_VALUE).single()
        assertEquals(5000.0, old.distanceM!!, 0.0)
        assertTrue(old.extras.isEmpty())
        db.putWorkouts(listOf(old.copy(extras = mapOf("power" to 250.0), start = Instant.ofEpochMilli(1000))))
        assertEquals(250.0, db.workouts(0, Long.MAX_VALUE).single().extras["power"]!!, 0.0)
        db.close()
        ctx.deleteDatabase(name)
    }
}
