package app.monivie.geo

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestTest {
    @Test fun offsetDistance() {
        val (la, lo) = Suggest.offset(45.0, 6.0, 1000.0, 90.0)
        assertEquals(1000.0, Geo.distance(45.0, 6.0, la, lo), 1.0)
    }

    @Test fun waypointsMakeALoopOfTheRightSize() {
        val w = Suggest.waypoints(45.0, 6.0, 10.0, 30.0)
        assertEquals(5, w.size)
        assertEquals(w.first(), w.last())
        // Périmètre du carré inscrit ≈ 0,9 × périmètre du cercle = 0,9 × 10 km / 1,3
        val per = w.zipWithNext().sumOf { (a, b) -> Geo.distance(a.first, a.second, b.first, b.second) }
        assertEquals(10_000 / 1.3 * 0.9, per, 300.0)
    }

    @Test fun parsesBrouter() {
        val json = """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"track-length":"12243","filtered ascend":"425","total-time":"10931"},
            "geometry":{"type":"LineString","coordinates":[[6.13,45.89,448],[6.14,45.88,600],[6.13,45.89,448]]}}]}"""
        val s = Suggest.parse(json, LoopSport.BIKE)
        assertEquals(12243.0, s.distanceM, 0.1)
        assertEquals(425.0, s.ascentM, 0.1)
        assertEquals(10931.0, s.seconds, 0.1)
        assertEquals(3, s.points.size)
        assertEquals(600.0, s.points[1].ele!!, 0.0)
    }
}
