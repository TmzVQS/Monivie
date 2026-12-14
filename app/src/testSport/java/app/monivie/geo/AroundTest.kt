package app.monivie.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recherche « autour de moi » : découpage du cercle en cases que les serveurs OpenStreetMap acceptent. */
class AroundTest {
    private val lat = 45.899; private val lon = 6.1296   // Annecy

    @Test fun smallRadiusIsOneTile() {
        assertEquals(1, Overpass.tiles(lat, lon, 5.0).size)
        assertEquals(1, Overpass.tiles(lat, lon, 20.0).size)
    }

    @Test fun hundredKmStaysReasonable() {
        val t = Overpass.tiles(lat, lon, 100.0)
        // Pas plus de 16 requêtes, coins hors du cercle écartés
        assertTrue("${t.size} cases", t.size in 9..16)
        t.forEach { assertTrue(it.north - it.south <= Overpass.TILE_DEG + 1e-9) }
        // La plus proche d'abord : elle contient le point de départ
        assertTrue(t.first().contains(lat, lon))
    }

    @Test fun tilesCoverTheWholeCircle() {
        val km = 75.0
        val t = Overpass.tiles(lat, lon, km)
        // Points sur le cercle, tous les 10°, légèrement à l'intérieur
        for (deg in 0 until 360 step 10) {
            val a = Math.toRadians(deg.toDouble())
            val pLat = lat + (km * 0.98) / 111.2 * kotlin.math.cos(a)
            val pLon = lon + (km * 0.98) / (111.2 * kotlin.math.cos(Math.toRadians(lat))) * kotlin.math.sin(a)
            assertTrue("point à $deg° non couvert", t.any { it.contains(pLat, pLon) })
        }
    }

    @Test fun aroundIsSquareInKilometres() {
        val b = Overpass.around(lat, lon, 50.0)
        assertEquals(100.0, Geo.distance(b.south, lon, b.north, lon) / 1000, 1.0)
        assertEquals(100.0, Geo.distance(lat, b.west, lat, b.east) / 1000, 2.0)
    }
}
