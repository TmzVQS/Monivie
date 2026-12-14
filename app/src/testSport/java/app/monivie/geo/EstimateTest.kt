package app.monivie.geo

import app.monivie.data.Sources
import app.monivie.data.Sport
import app.monivie.data.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class EstimateTest {
    @Test fun hikingReference() {
        // 12 km, 600 m de montée et de descente : 3 h à plat, 2 h + 1,2 h = 3,2 h en vertical → 3,2 + 1,5 = 4,7 h
        assertEquals(4.7 * 3600, Estimate.reference(RouteKind.HIKING, 12_000.0, 600.0, 600.0), 1.0)
    }

    @Test fun longTrailIsSplitIntoStages() {
        // 75 km et 2 500 m : bien plus d'une journée
        val e = Estimate.effort(RouteKind.HIKING, 75_000.0, 2500.0, 2500.0, 70.0, null)
        assertEquals(5, e.stages)
        assertNull(Estimate.effort(RouteKind.HIKING, 10_000.0, 200.0, 200.0, 70.0, null).stages)
    }

    @Test fun calories() {
        // 70 kg, 10 km, D+ 500 m, D− 500 m : 70 × (5 + 4,7 + 1) ≈ 749 kcal
        assertEquals(749.0, Estimate.effort(RouteKind.HIKING, 10_000.0, 500.0, 500.0, 70.0, null).kcal, 1.0)
    }

    @Test fun personalPace() {
        // Deux randos de 10 km à plat faites en 3 h (référence 2,5 h) : 20 % plus lent
        fun w(i: Int) = Workout("g$i", Sources.GPS, Sport.HIKING, Instant.ofEpochSecond(i * 100_000L), Instant.ofEpochSecond(i * 100_000L + 3 * 3600),
            distanceM = 10_000.0, ascentM = 0.0, trackId = "g$i")
        assertNull(Estimate.personalFactor(RouteKind.HIKING, listOf(w(1))))
        assertEquals(1.2, Estimate.personalFactor(RouteKind.HIKING, listOf(w(1), w(2)))!!, 0.001)
        val e = Estimate.effort(RouteKind.HIKING, 10_000.0, 0.0, 0.0, 70.0, 1.2)
        assertEquals(3 * 3600.0, e.seconds, 1.0)
    }

    @Test fun flatLoopsComeFirstWhenAsked() {
        val s = listOf(Suggestion(emptyList(), 10_000.0, 800.0, 0.0, 0), Suggestion(emptyList(), 10_500.0, 60.0, 0.0, 90))
        assertEquals(60.0, Suggest.rank(s, 10.0, Terrain.FLAT).first().ascentM, 0.0)
        assertEquals(800.0, Suggest.rank(s, 10.0, Terrain.HILLY).first().ascentM, 0.0)
    }
}
