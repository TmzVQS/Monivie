package app.monivie

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.monivie.data.Sources
import app.monivie.data.Sport
import app.monivie.data.Workout
import app.monivie.geo.GeoPoint
import app.monivie.geo.RouteKind
import app.monivie.geo.SavedRoute
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Données de démonstration dans Moni-vie (émulateur seulement), pour essayer la reprise par Moni-sport.
 * Ne tourne qu'à la demande : `-e seed 1`.
 */
@RunWith(AndroidJUnit4::class)
class TransferSeed {
    @Test fun seed() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("seed") == "1")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MonivieApp
        val t0 = Instant.parse("2026-12-06T09:00:00Z")
        val pts = (0 until 400).map { i -> GeoPoint(45.18 + i * 0.0001, 5.72 + i * 0.00005, 210.0 + i * 0.2, t0.toEpochMilli() + i * 5000L, 140.0 + i % 20) }
        val id = "gps:seed1"
        app.db.putTrack(id, pts)
        app.db.putWorkouts(listOf(Workout(id, Sources.GPS, Sport.RUNNING, t0, t0.plusSeconds(2000), distanceM = 4870.0, avgHr = 149.0, title = "Course de démonstration", ascentM = 80.0, trackId = id)))
        val route = SavedRoute("route:seed1", "Boucle de démonstration", RouteKind.RUNNING, "fichier:demo.gpx", t0.toEpochMilli(), 4870.0, 80.0, 80.0)
        app.db.putRoute(route, pts.map { it.copy(t = null, hr = null) })
        app.prefs.birthDate = java.time.LocalDate.of(1990, 5, 1)
        app.repo.changed()
    }
}
