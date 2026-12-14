package app.monivie.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExploreCacheTest {
    private val home = Bounds(48.80, 2.30, 48.90, 2.45)
    private val now = 1_800_000_000_000L
    private fun place(id: String, lat: Double, lon: Double, k: PlaceKind = PlaceKind.SKATE) = Place(id, k, lat, lon, "Lieu $id", mapOf("sport" to "skateboard"))

    @Test fun zoneFouilleeEstCouverteSeulementPourSesCategories() {
        val c = ExploreCache(null)
        assertFalse(c.covered(listOf("p:skate"), home, now))
        c.putPlaces(listOf(PlaceKind.SKATE, PlaceKind.GYM), home, listOf(place("node:1", 48.85, 2.35)), now)
        assertTrue(c.covered(listOf("p:skate", "p:gym"), home, now))
        assertFalse("autre catégorie", c.covered(listOf("p:skate", "p:pool"), home, now))
        // Une zone plus petite à l'intérieur : couverte ; une zone qui déborde : non
        assertTrue(c.covered(listOf("p:skate"), Bounds(48.82, 2.32, 48.86, 2.40), now))
        assertFalse(c.covered(listOf("p:skate"), Bounds(48.85, 2.40, 48.95, 2.55), now))
    }

    @Test fun deuxRecherchesVoisinesCouvrentEnsemble() {
        val c = ExploreCache(null)
        c.putPlaces(listOf(PlaceKind.SKATE), Bounds(48.80, 2.30, 48.90, 2.40), emptyList(), now)
        c.putPlaces(listOf(PlaceKind.SKATE), Bounds(48.80, 2.39, 48.90, 2.50), emptyList(), now)
        assertTrue(c.covered(listOf("p:skate"), Bounds(48.81, 2.33, 48.89, 2.47), now))
    }

    @Test fun uneVieilleRechercheNeComptePlus() {
        val c = ExploreCache(null)
        c.putPlaces(listOf(PlaceKind.SKATE), home, emptyList(), now)
        assertTrue(c.covered(listOf("p:skate"), home, now + ExploreCache.FRESH_MS - 1))
        assertFalse(c.covered(listOf("p:skate"), home, now + ExploreCache.FRESH_MS + 1))
    }

    @Test fun uneNouvelleRechercheRemplaceLesResultatsDeLaZone() {
        val c = ExploreCache(null)
        c.putPlaces(listOf(PlaceKind.SKATE), home, listOf(place("node:1", 48.85, 2.35), place("node:2", 48.86, 2.36)), now)
        c.putPlaces(listOf(PlaceKind.GYM), home, listOf(place("node:9", 48.84, 2.34, PlaceKind.GYM)), now)
        // node:2 a disparu d'OpenStreetMap ; la salle de sport (autre catégorie) reste
        c.putPlaces(listOf(PlaceKind.SKATE), home, listOf(place("node:1", 48.85, 2.35)), now + 1000)
        assertEquals(listOf("node:1"), c.places(listOf(PlaceKind.SKATE), home).map { it.id })
        assertEquals(listOf("node:9"), c.places(listOf(PlaceKind.GYM), home).map { it.id })
        assertEquals(emptyList<String>(), c.places(listOf(PlaceKind.SKATE), Bounds(45.0, 5.0, 45.1, 5.1)).map { it.id })
    }

    @Test fun garderSurLeTelephone() {
        val dir = kotlin.io.path.createTempDirectory("explore").toFile()
        try {
            val f = File(dir, "explorer.json")
            val a = ExploreCache(f)
            a.load()
            a.putPlaces(listOf(PlaceKind.SKATE), home, listOf(Place("way:5", PlaceKind.SKATE, 48.85, 2.35, null, mapOf("surface" to "concrete"))), now)
            a.putTrails(listOf(TrailKind.HIKING), home, listOf(Trail(42L, TrailKind.HIKING, "GR 1", 48.83, 2.33, mapOf("ref" to "GR 1", "network" to "nwn"))), now)
            val b = ExploreCache(f)
            b.load()
            assertTrue(b.covered(listOf("p:skate", "t:hiking"), home, now))
            val p = b.places(listOf(PlaceKind.SKATE), home).single()
            assertEquals(null, p.name); assertEquals("concrete", p.tags["surface"])
            val t = b.trails(listOf(TrailKind.HIKING), home).single()
            assertEquals("GR 1", t.ref); assertEquals("National (GR)", t.network)
            // Fichier abîmé : on repart de zéro sans planter
            f.writeText("{abîmé")
            val c = ExploreCache(f); c.load()
            assertEquals(0, c.size())
        } finally { dir.deleteRecursively() }
    }
}

class ExploreCacheTrailTest {
    private val now = 1_800_000_000_000L
    private val here = Bounds(45.87, 6.11, 45.92, 6.15)

    @Test fun unGrQuiTraverseLaZoneSAfficheMemeSiSonCentreEstLoin() {
        val c = ExploreCache(null)
        val gr = Trail(7L, TrailKind.HIKING, "GR 96", 45.40, 6.60, mapOf("ref" to "GR 96"))   // centre à 60 km
        c.putTrails(listOf(TrailKind.HIKING), here, listOf(gr), now)
        assertEquals(listOf(7L), c.trails(listOf(TrailKind.HIKING), here).map { it.relationId })
        // Ailleurs (ni le centre, ni une zone où il a été trouvé) : pas affiché
        assertEquals(emptyList<Long>(), c.trails(listOf(TrailKind.HIKING), Bounds(44.0, 4.0, 44.05, 4.05)).map { it.relationId })
        // Une recherche voisine qui ne le trouve pas ne l'efface pas (il a été vu ailleurs aussi)
        c.putTrails(listOf(TrailKind.HIKING), Bounds(45.88, 6.12, 45.90, 6.14), emptyList(), now + 1)
        assertEquals(listOf(7L), c.trails(listOf(TrailKind.HIKING), here).map { it.relationId })
        // Nouvelle recherche sur toute sa zone, sans lui : il a disparu d'OpenStreetMap
        c.putTrails(listOf(TrailKind.HIKING), Bounds(45.86, 6.10, 45.93, 6.16), emptyList(), now + 2)
        assertEquals(emptyList<Long>(), c.trails(listOf(TrailKind.HIKING), here).map { it.relationId })
    }
}
