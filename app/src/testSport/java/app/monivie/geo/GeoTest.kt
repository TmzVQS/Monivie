package app.monivie.geo

import app.monivie.data.Sport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GeoTest {

    /** Ligne droite vers le nord : 1° de latitude ≈ 111,2 km ; un point par seconde à [speed] m/s. */
    private fun line(n: Int, speed: Double, start: Long = 1_700_000_000_000, ele: (Int) -> Double? = { null }): List<GeoPoint> {
        val dLat = speed / 111_195.0
        return (0 until n).map { i -> GeoPoint(45.0 + i * dLat, 5.0, ele(i), start + i * 1000L) }
    }

    @Test fun distance() {
        assertEquals(111_195.0, Geo.distance(45.0, 5.0, 46.0, 5.0), 50.0)
        assertEquals(0.0, Geo.distance(45.0, 5.0, 45.0, 5.0), 0.001)
    }

    @Test fun lengthIgnoresGapsBetweenSegments() {
        val a = line(11, 10.0)
        val b = a.map { it.copy(seg = 1, lat = it.lat + 1) }
        assertEquals(200.0, Geo.length(a + b), 1.0)
    }

    @Test fun climbFiltersNoise() {
        // Bruit de ±1 m autour d'une montée de 100 m
        val e = (0..200).map { i -> i * 0.5 + if (i % 2 == 0) 1.0 else -1.0 }
        val (up, down) = Geo.climb(e)
        assertEquals(100.0, up, 6.0)
        assertTrue(down < 5)
    }

    @Test fun splitsPerKilometre() {
        // 2,5 km à 4 m/s : 2 kilomètres de 250 s, puis un reste de 0,5 km
        val pts = line(626, 4.0)
        val s = Geo.splits(pts)
        assertEquals(3, s.size)
        assertEquals(250.0, s[0].seconds, 2.0)
        assertEquals(0.5, s[2].km, 0.01)
    }

    @Test fun bestEffort() {
        // 1 km lent (5 m/s… non : 2,5 m/s) puis 1 km rapide (5 m/s)
        val slow = line(401, 2.5)
        val last = slow.last()
        val fast = (1..200).map { i -> GeoPoint(last.lat + i * 5.0 / 111_195.0, 5.0, null, last.t!! + i * 1000L) }
        val best = Geo.bestEffort(slow + fast, 1000.0)!!
        assertEquals(200.0, best, 2.0)
        assertNull(Geo.bestEffort(slow, 5000.0))
    }

    @Test fun simplifyKeepsEnds() {
        val pts = line(500, 3.0)
        val s = Geo.simplify(pts, 2.0)
        assertEquals(2, s.size)
        assertEquals(pts.first(), s.first()); assertEquals(pts.last(), s.last())
    }

    @Test fun trackBuilderAutoPauseAndOutliers() {
        val b = TrackBuilder(Sport.RUNNING)
        val t0 = 1_700_000_000_000L
        var lat = 45.0
        // 60 s de course à 3 m/s
        for (i in 0..60) { b.add(Fix(t0 + i * 1000L, lat, 5.0, 5.0, 300.0)); lat += 3 / 111_195.0 }
        assertEquals(180.0, b.distance, 5.0)
        // Un saut de 500 m en 1 s : ignoré
        assertNull(b.add(Fix(t0 + 61_000, lat + 500 / 111_195.0, 5.0, 5.0)))
        // 30 s sur place (le point bouge de ±1 m) : pause automatique, distance inchangée
        val before = b.distance
        for (i in 61..90) b.add(Fix(t0 + i * 1000L, lat + (if (i % 2 == 0) 1 else -1) / 111_195.0, 5.0, 5.0))
        assertTrue(b.autoPaused)
        assertEquals(before, b.distance, 5.0)
        val moving = b.movingMs
        assertTrue("temps en mouvement : $moving", moving in 55_000..72_000)
        // On repart : la pause se lève
        for (i in 91..100) { lat += 3 / 111_195.0; b.add(Fix(t0 + i * 1000L, lat, 5.0, 5.0)) }
        assertTrue(!b.autoPaused)
        assertTrue(b.distance > before + 20)
    }

    @Test fun trackBuilderManualPauseStartsNewSegment() {
        val b = TrackBuilder(Sport.CYCLING, autoPause = false)
        val t0 = 1_700_000_000_000L
        for (i in 0..10) b.add(Fix(t0 + i * 1000L, 45.0 + i * 8 / 111_195.0, 5.0, 4.0))
        b.pause()
        for (i in 0..10) b.add(Fix(t0 + 100_000 + i * 1000L, 45.01 + i * 8 / 111_195.0, 5.0, 4.0))
        assertEquals(setOf(0, 1), b.points.map { it.seg }.toSet())
        assertEquals(160.0, b.distance, 5.0)
    }

    @Test fun gpxRoundTrip() {
        val pts = line(20, 3.0, ele = { 100.0 + it }).map { it.copy(hr = 140.0) }
        val gpx = GeoFiles.toGpx("Sortie & test", pts, Sport.RUNNING)
        val back = GeoFiles.parse(gpx.toByteArray(), "x.gpx").single()
        assertEquals("Sortie & test", back.name)
        assertEquals(Sport.RUNNING, back.sport)
        assertEquals(20, back.points.size)
        assertTrue(back.timed)
        assertEquals(119.0, back.points.last().ele!!, 0.01)
        assertEquals(140.0, back.points.first().hr!!, 0.01)
        assertEquals(pts.last().t, back.points.last().t)
    }

    @Test fun gpxRouteWithoutTime() {
        val xml = """<?xml version="1.0"?><gpx xmlns="http://www.topografix.com/GPX/1/1"><rte><name>Boucle</name>
            <rtept lat="45.1" lon="5.1"><ele>200</ele></rtept><rtept lat="45.11" lon="5.1"/><rtept lat="45.12" lon="5.12"/></rte></gpx>"""
        val t = GeoFiles.parse(xml.toByteArray()).single()
        assertEquals("Boucle", t.name)
        assertTrue(!t.timed)
        assertEquals(3, t.points.size)
    }

    @Test fun tcx() {
        val xml = """<TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2"><Activities><Activity Sport="Biking">
            <Lap><Track><Trackpoint><Time>2024-05-01T08:00:00Z</Time><Position><LatitudeDegrees>45.0</LatitudeDegrees><LongitudeDegrees>5.0</LongitudeDegrees></Position><AltitudeMeters>210</AltitudeMeters><HeartRateBpm><Value>120</Value></HeartRateBpm></Trackpoint>
            <Trackpoint><Time>2024-05-01T08:00:10Z</Time><Position><LatitudeDegrees>45.001</LatitudeDegrees><LongitudeDegrees>5.0</LongitudeDegrees></Position></Trackpoint></Track></Lap></Activity></Activities></TrainingCenterDatabase>"""
        val t = GeoFiles.parse(xml.toByteArray()).single()
        assertEquals(Sport.CYCLING, t.sport)
        assertEquals(120.0, t.points[0].hr!!, 0.1)
        assertTrue(t.timed)
    }

    @Test fun kmlLineString() {
        val xml = """<kml xmlns="http://www.opengis.net/kml/2.2"><Document><Placemark><name>GR 9</name><LineString><coordinates>
            5.0,45.0,300 5.01,45.01,320
            5.02,45.02,310</coordinates></LineString></Placemark></Document></kml>"""
        val t = GeoFiles.parse(xml.toByteArray()).single()
        assertEquals("GR 9", t.name)
        assertEquals(3, t.points.size)
        assertEquals(45.01, t.points[1].lat, 1e-9)
        assertEquals(320.0, t.points[1].ele!!, 1e-9)
    }

    @Test fun geoJson() {
        val json = """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"name":"Piste"},
            "geometry":{"type":"MultiLineString","coordinates":[[[5,45],[5.01,45]],[[5.02,45],[5.03,45,12]]]}}]}"""
        val t = GeoFiles.parse(json.toByteArray(), "a.geojson").single()
        assertEquals("Piste", t.name)
        assertEquals(4, t.points.size)
        assertEquals(1, t.points.last().seg)
        assertEquals(12.0, t.points.last().ele!!, 0.0)
    }

    @Test fun fitRecords() {
        val data = ByteArrayOutputStream()
        fun le(n: Int, v: Long) { val b = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array(); data.write(b, 0, n) }
        // Définition locale 0 = « record » (20) : heure, lat, lon, altitude améliorée, pouls
        data.write(byteArrayOf(0x40, 0, 0, 20, 0, 5, 253.toByte(), 4, 0x86.toByte(), 0, 4, 0x85.toByte(), 1, 4, 0x85.toByte(),
            78, 4, 0x86.toByte(), 3, 1, 2))
        val semi = 2147483648.0 / 180.0
        for (i in 0 until 3) {
            data.write(0x00)
            le(4, 1_000_000_000L + i)                       // secondes depuis 1989
            le(4, ((45.0 + i * 0.001) * semi).toLong())
            le(4, (5.0 * semi).toLong())
            le(4, ((250.0 + i + 500) * 5).toLong())         // altitude 250 m (+ i)
            data.write(130 + i)
        }
        // Définition locale 1 = « session » (18) : sport = course (1)
        data.write(byteArrayOf(0x41, 0, 0, 18, 0, 1, 5, 1, 0))
        data.write(byteArrayOf(0x01, 1))
        val body = data.toByteArray()
        val header = ByteBuffer.allocate(14).order(ByteOrder.LITTLE_ENDIAN)
            .put(14).put(0x20).putShort(2100).putInt(body.size).put(".FIT".toByteArray()).putShort(0).array()
        val t = GeoFiles.parse(header + body + byteArrayOf(0, 0), "a.fit").single()
        assertEquals(Sport.RUNNING, t.sport)
        assertEquals(3, t.points.size)
        assertEquals(45.002, t.points[2].lat, 1e-6)
        assertEquals(252.0, t.points[2].ele!!, 0.01)
        assertEquals(132.0, t.points[2].hr!!, 0.01)
        assertEquals((1_000_000_000L + 631_065_600L) * 1000, t.points[0].t)
    }

    @Test fun overpassChainJoinsReversedWays() {
        val w1 = listOf(45.0 to 5.0, 45.001 to 5.0)
        val w2 = listOf(45.002 to 5.0, 45.001 to 5.0)    // à l'envers
        val w3 = listOf(46.0 to 5.0, 46.001 to 5.0)      // ailleurs : nouveau tronçon
        val pts = Overpass.chain(listOf(w1, w2, w3))
        assertEquals(listOf(45.0, 45.001, 45.002), pts.filter { it.seg == 0 }.map { it.lat })
        assertEquals(2, pts.count { it.seg == 1 })
    }

    @Test fun placeCategories() {
        assertTrue(Overpass.matches(PlaceKind.SKATE, mapOf("leisure" to "pitch", "sport" to "skateboard;bmx")))
        assertTrue(!Overpass.matches(PlaceKind.POOL, mapOf("leisure" to "swimming_pool", "sport" to "swimming", "access" to "private")))
        assertNotNull(OfflineMaps.tileCount(Bounds(45.0, 5.0, 45.3, 5.4)).takeIf { it in 500..3000 })
    }

    @Test fun hikingTime() {
        // 12 km et 600 m de montée : 3 h à plat, 2 h de montée → 3 h + 1 h = 4 h
        assertEquals(4.0, app.monivie.ui.hikingHours(12_000.0, 600.0, 0.0), 0.01)
    }

    @Test fun loopProgressUsesDistanceDone() {
        // Boucle carrée de 4 km : départ = arrivée
        val k = 1000 / 111_195.0
        val sq = listOf(0.0 to 0.0, k to 0.0, k to k, 0.0 to k, 0.0 to 0.0)
        val pts = sq.zipWithNext().flatMap { (a, b) -> (0 until 100).map { i -> GeoPoint(45 + a.first + (b.first - a.first) * i / 100, 5 + (a.second + (b.second - a.second) * i / 100) / Math.cos(Math.toRadians(45.0))) } } + GeoPoint(45.0, 5.0)
        // Au départ : presque toute la boucle reste
        assertEquals(4000.0, app.monivie.ui.routeProgress(pts, 45.0, 5.0, 0.0).second, 60.0)
        // Après 3 990 m au même endroit : il ne reste presque rien
        assertTrue(app.monivie.ui.routeProgress(pts, 45.0, 5.0, 3990.0).second < 60)
    }
}

class OutdoorClimbingTest {
    @org.junit.Test fun cragIsClimbingWithFacts() {
        val t = mapOf("natural" to "cliff", "climbing" to "crag", "climbing:grade:french:min" to "5a", "climbing:grade:french:max" to "7b",
            "climbing:routes" to "42", "climbing:rock" to "limestone")
        org.junit.Assert.assertTrue(Overpass.matches(PlaceKind.CLIMB, t))
        val f = Place("node:1", PlaceKind.CLIMB, 0.0, 0.0, "Falaise", t).facts().toMap()
        org.junit.Assert.assertEquals("5a à 7b", f["Cotations"]); org.junit.Assert.assertEquals("calcaire", f["Rocher"])
        org.junit.Assert.assertEquals("falaise", f["Type"]); org.junit.Assert.assertEquals("42", f["Voies"])
    }
}
