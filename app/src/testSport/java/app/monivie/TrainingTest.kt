package app.monivie

import app.monivie.geo.Safety as S
import app.monivie.geo.Logbook as L
import app.monivie.data.Sport
import app.monivie.data.Workout
import app.monivie.geo.Announcer
import app.monivie.geo.Gear
import app.monivie.geo.GeoPoint
import app.monivie.geo.Goal
import app.monivie.geo.IntervalPlan
import app.monivie.geo.Intervals
import app.monivie.geo.Laps
import app.monivie.geo.Privacy
import app.monivie.geo.Segment
import app.monivie.geo.SegmentEffort
import app.monivie.geo.Segments
import app.monivie.geo.Step
import app.monivie.geo.Training
import app.monivie.geo.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class TrainingTest {

    /** Ligne droite vers l'est : un point par seconde à [speed] m/s, [n] points. */
    private fun line(n: Int, speed: Double = 3.0, lat: Double = 45.0, lon0: Double = 5.0, t0: Long = 1_000_000L, hr: Double? = null): List<GeoPoint> {
        val dLon = speed / (111_320.0 * Math.cos(Math.toRadians(lat)))
        return (0 until n).map { GeoPoint(lat, lon0 + it * dLon, t = t0 + it * 1000L, hr = hr) }
    }

    private fun workout(day: LocalDate, sport: Sport = Sport.RUNNING, km: Double = 10.0, minutes: Long = 60, ascent: Double = 100.0): Workout {
        val start = day.atTime(8, 0).toInstant(ZoneOffset.UTC)
        return Workout("w$day$sport$km", "gps", sport, start, start.plusSeconds(minutes * 60), distanceM = km * 1000, ascentM = ascent)
    }

    @Test fun effortGrowsWithIntensityAndDuration() {
        val easy = Training.effort(60.0, Sport.RUNNING, 130.0, 55.0, 190.0)
        val hard = Training.effort(60.0, Sport.RUNNING, 170.0, 55.0, 190.0)
        val short = Training.effort(30.0, Sport.RUNNING, 170.0, 55.0, 190.0)
        assertTrue(hard > easy)
        assertEquals(hard / 2, short, 0.01)
        // Sans pouls : un footing d'une heure à 10 km/h vaut ~100 points, une marche bien moins
        val run = Training.effort(60.0, Sport.RUNNING, null, null, null, 10.0)
        val walk = Training.effort(60.0, Sport.WALKING, null, null, null, 5.0)
        assertTrue("footing $run", run in 70.0..140.0)
        assertTrue(walk < run / 2)
        assertEquals(0.0, Training.effort(0.0, Sport.RUNNING, 150.0, 60.0, 190.0), 0.0)
    }

    @Test fun fitnessRisesSlowlyFatigueFast() {
        val start = LocalDate.of(2026, 1, 1)
        val efforts = (0 until 28).associate { start.plusDays(it.toLong()) to 80.0 }
        val load = Training.load(efforts, start, start.plusDays(40))
        val day27 = load[27]; val day40 = load[40]
        assertTrue(day27.fatigue > day27.fitness)   // plus fatigué que en forme après 4 semaines chargées
        assertTrue(day27.form < 0)
        assertTrue(day40.form > 0)                   // 13 jours de repos : frais
        assertTrue(day40.fitness < day27.fitness)
        assertEquals(41, load.size)
    }

    @Test fun predictionsAndVo2max() {
        // 20 min au 5 km : ~41,5 min au 10 km (Riegel), VO₂max ~49-50 (tables de Daniels)
        val p = Training.predictions(mapOf(5000.0 to 1200.0))
        assertEquals(2501.0, p[10_000.0]!!, 5.0)
        assertTrue(p[42_195.0]!! > 3 * 3600)
        val v = Training.vo2max(5000.0, 1200.0)!!
        assertEquals(49.8, v, 1.0)
        assertNull(Training.vo2max(400.0, 70.0))
        // L'effort le plus proche de la cible sert de base
        val p2 = Training.predictions(mapOf(1000.0 to 200.0, 10_000.0 to 2700.0))
        assertEquals(Training.riegel(2700.0, 10_000.0, 21_097.5), p2[21_097.5]!!, 0.1)
    }

    @Test fun weekStreak() {
        val today = LocalDate.of(2026, 12, 23) // mercredi
        val days = listOf(today.minusDays(1), today.minusWeeks(1), today.minusWeeks(2), today.minusWeeks(4))
        assertEquals(3, Training.weekStreak(days, today))
        // Rien cette semaine : la série court jusqu'à la semaine dernière
        assertEquals(2, Training.weekStreak(listOf(today.minusWeeks(1), today.minusWeeks(2)), today))
        assertEquals(0, Training.weekStreak(listOf(today.minusWeeks(3)), today))
    }

    @Test fun goals() {
        val day = LocalDate.of(2026, 12, 23)
        val ws = listOf(workout(day), workout(day.minusDays(1), km = 5.0), workout(day.minusDays(10), km = 30.0), workout(day, Sport.CYCLING, km = 40.0))
        val g = Goal("g", Goal.Period.WEEK, Goal.Metric.DISTANCE, 30.0, Sport.RUNNING)
        val (done, part) = g.progress(ws, day, ZoneOffset.UTC)
        assertEquals(15.0, done, 0.001)
        assertEquals(0.5, part, 0.001)
        assertEquals(4.0, Goal("a", Goal.Period.MONTH, Goal.Metric.COUNT, 10.0).progress(ws, day, ZoneOffset.UTC).first, 0.0)
        assertEquals("30 km · course à pied par semaine", g.title())
        // Mercredi = 3e jour sur 7
        assertEquals(30.0 * 3 / 7, g.expectedBy(day), 0.001)
        val back = Goal.listFromJson(Goal.listToJson(listOf(g, Goal("b", Goal.Period.YEAR, Goal.Metric.DURATION, 100.0))))
        assertEquals(listOf(g, Goal("b", Goal.Period.YEAR, Goal.Metric.DURATION, 100.0)), back)
    }

    @Test fun gear() {
        val shoes = Gear("s", "Trail X", Gear.Kind.SHOES, setOf(Sport.RUNNING, Sport.TRAIL), startKm = 100.0, limitKm = 700.0)
        val ws = (1..6).map { workout(LocalDate.of(2026, 1, it), km = 100.0) }
        val km = shoes.km(ws)
        assertEquals(700.0, km, 0.001)
        assertTrue(shoes.worn(km))
        assertEquals(shoes, Gear.defaultFor(listOf(shoes.copy(id = "x", retired = true, defaultFor = setOf(Sport.RUNNING)), shoes), Sport.RUNNING))
        assertNull(Gear.defaultFor(listOf(shoes), Sport.CYCLING))
        assertEquals(listOf(shoes), Gear.listFromJson(Gear.listToJson(listOf(shoes))))
    }

    @Test fun laps() {
        val pts = line(601, speed = 3.0)                       // 10 min à 3 m/s
        val t0 = pts.first().t!!
        val laps = Laps.of(pts, listOf(t0 + 120_000, t0 + 420_000))
        assertEquals(3, laps.size)
        assertEquals(360.0, laps[0].meters, 6.0)
        assertEquals(120.0, laps[0].seconds, 1.5)
        assertEquals(300.0, laps[1].seconds, 1.5)
        assertEquals(180.0, laps[2].seconds, 1.5)
        assertEquals(listOf(5L, 6L), Laps.fromJson(Laps.toJson(listOf(5L, 6L))))
        assertTrue(Laps.of(pts, emptyList()).isEmpty())
    }

    @Test fun segmentsMatchOnlyRealPassages() {
        val ride = line(1200, speed = 5.0)                      // 6 km vers l'est
        val segment = Segments.cut(ride, 200, 500)              // de 1 à 2,5 km
        assertTrue(segment.size >= 2)
        val efforts = Segments.efforts(segment, "t", ride)
        assertEquals(1, efforts.size)
        assertEquals(300.0, efforts[0].seconds, 3.0)
        // Une autre sortie qui passe deux fois au même endroit (aller-retour)
        val out = line(600, speed = 5.0)
        val back = out.reversed().mapIndexed { i, p -> p.copy(t = out.last().t!! + (i + 1) * 1000L) }
        val twice = Segments.efforts(segment, "t2", out + back)
        assertEquals(1, twice.size)                              // le retour est dans l'autre sens : pas compté
        // Une sortie ailleurs (à 5 km au nord) : rien
        assertTrue(Segments.efforts(segment, "t3", line(1200, lat = 45.05)).isEmpty())
        // Un raccourci : départ et arrivée bons, mais écart de 200 m au milieu
        val detour = ride.mapIndexed { i, p -> if (i in 300..400) p.copy(lat = p.lat + 0.002) else p }
        assertTrue(Segments.efforts(segment, "t4", detour).isEmpty())
        val s = Segment("s", "Côte", Sport.CYCLING, segment, 1)
        val back2 = Segment.fromJson(s.toJson())
        assertEquals(s.points.size, back2.points.size)
        assertEquals(s.meters, back2.meters, 0.5)
        assertEquals(efforts, SegmentEffort.listFromJson(SegmentEffort.listToJson(efforts)))
    }

    @Test fun privacyHidesStartAndEnd() {
        val pts = line(1000, speed = 2.0)                        // 2 km
        val hidden = Privacy.hideEnds(pts, 200.0)
        assertTrue(hidden.size < pts.size)
        assertTrue(app.monivie.geo.Geo.distance(pts.first(), hidden.first()) >= 199)
        assertTrue(app.monivie.geo.Geo.distance(pts.last(), hidden.last()) >= 199)
        assertEquals(pts.take(100), Privacy.hideEnds(pts.take(100), 200.0)) // trop court : rien n'est coupé
    }

    @Test fun intervalsFollowRealBoundaries() {
        val plan = IntervalPlan("t", Step(Step.Kind.WARMUP, seconds = 60), Step(Step.Kind.WORK, meters = 400), Step(Step.Kind.REST, seconds = 60), 2, null)
        assertEquals(4, plan.steps.size)                        // échauffement, effort, récup, effort
        val r = Intervals(plan)
        assertFalse(r.update(30.0, 100.0).second)
        val (a1, ch1) = r.update(61.0, 200.0)
        assertTrue(ch1); assertEquals(Step.Kind.WORK, a1.step!!.kind); assertEquals(1, a1.repeat)
        assertEquals(400.0 - 0.0, a1.left, 0.1)                 // l'effort commence à 200 m
        val (a2, _) = r.update(120.0, 400.0)
        assertEquals(200.0, a2.left, 0.1)
        val (a3, ch3) = r.update(130.0, 601.0)
        assertTrue(ch3); assertEquals(Step.Kind.REST, a3.step!!.kind); assertEquals(60.0, a3.left, 0.1)
        val (a4, _) = r.update(191.0, 700.0)
        assertEquals(Step.Kind.WORK, a4.step!!.kind); assertEquals(2, a4.repeat)
        val (a5, _) = r.update(300.0, 1101.0)
        assertTrue(a5.done)
        assertEquals("Séance de fractionné terminée. Bravo !", Voice.step(plan, a5))
        // Reprise : l'état tient en trois nombres
        val again = Intervals(plan, 1, 61.0, 200.0)
        assertEquals(Step.Kind.WORK, again.at(100.0, 300.0).step!!.kind)
        val json = IntervalPlan.fromJson(plan.toJson())
        assertEquals(plan, json)
        assertTrue(IntervalPlan.PRESETS.all { it.steps.isNotEmpty() })
    }

    @Test fun voicePhrases() {
        val s = Voice.Settings(enabled = true)
        val text = Voice.update(s, Sport.RUNNING, true, 5000.0, 1650.0, 320.0, 152.4)
        assertEquals("5 kilomètres. Temps 27 minutes 30 secondes. Allure moyenne 5 minutes 30 au kilomètre. Dernier kilomètre 5 minutes 20 secondes. Pouls 152.", text)
        val bike = Voice.update(s.copy(sayHr = false), Sport.CYCLING, false, 20_500.0, 2700.0, null, null)
        assertEquals("20,5 kilomètres. Temps 45 minutes. Vitesse moyenne 27 kilomètres heure.", bike)
        assertEquals("1 heure 5 minutes", Voice.duration(3900.0))
        assertEquals("500 mètres", Voice.distance(500.0))
        assertEquals(s, Voice.fromJson(Voice.toJson(s)))
        assertFalse(Voice.fromJson(null).enabled)
    }

    @Test fun announcerOncePerStep() {
        val a = Announcer(Voice.Settings(enabled = true, everyKm = 1.0, everyMin = 5))
        assertFalse(a.due(900.0, 200.0))
        assertTrue(a.due(1001.0, 250.0))
        assertFalse(a.due(1500.0, 280.0))
        assertTrue(a.due(1600.0, 301.0))                        // 5 minutes
        assertFalse(a.due(1700.0, 320.0))
        val resumed = Announcer(Voice.Settings(enabled = true, everyKm = 1.0)).apply { resumeAt(4200.0, 1000.0) }
        assertFalse(resumed.due(4300.0, 1030.0))
        assertTrue(resumed.due(5001.0, 1200.0))
    }

    @Suppress("unused") private val unusedInstant = Instant.EPOCH
}

class ClimbsTest {
    @org.junit.Test fun findsRealClimbsOnly() {
        // 1 km plat, 1 km à 8 % (+80 m), 300 m de descente (-20 m), 1 km à 5 % (+50 m), puis petite bosse de 8 m
        val pts = ArrayList<app.monivie.geo.GeoPoint>()
        var ele = 100.0; var lon = 5.0; var t = 0L
        val step = 10.0 / (111_320.0 * Math.cos(Math.toRadians(45.0)))
        fun go(n: Int, de: Double) = repeat(n) { pts += app.monivie.geo.GeoPoint(45.0, lon, ele, t); lon += step; ele += de; t += 3000 }
        go(100, 0.0); go(100, 0.8); go(30, -20.0 / 30); go(100, 0.5); go(20, 0.4); go(20, -0.4)
        val c = app.monivie.geo.Climbs.of(pts)
        org.junit.Assert.assertEquals(2, c.size)
        org.junit.Assert.assertEquals(80.0, c[0].gain, 4.0)
        org.junit.Assert.assertEquals(8.0, c[0].grade, 0.8)
        org.junit.Assert.assertEquals("4e catégorie", c[0].category)
        org.junit.Assert.assertTrue(c[1].gain >= 50.0)
        org.junit.Assert.assertNotNull(c[0].seconds)
        // Trace plate : aucune montée
        org.junit.Assert.assertTrue(app.monivie.geo.Climbs.of(pts.map { it.copy(ele = 100.0) }).isEmpty())
        // Deux montées séparées par 500 m de plat : deux montées, pas une
        pts.clear(); ele = 100.0; lon = 5.0; t = 0L
        go(50, 0.0); go(100, 0.7); go(50, 0.0); go(50, 1.0); go(20, 0.0)
        val two = app.monivie.geo.Climbs.of(pts)
        org.junit.Assert.assertEquals(2, two.size)
        org.junit.Assert.assertEquals(7.0, two[0].grade, 0.8)
        org.junit.Assert.assertEquals(10.0, two[1].grade, 1.2)
    }
}

class PlansTest {
    @org.junit.Test fun plansAreProgressive() {
        val p = app.monivie.geo.TrainingPlans.FIVE_K
        org.junit.Assert.assertEquals(24, p.sessions.size)
        org.junit.Assert.assertEquals(8, p.weeks)
        // La course de chaque séance s'allonge (ou reste) de semaine en semaine
        val runs = p.sessions.map { s -> s.plan.steps.filter { it.kind == app.monivie.geo.Step.Kind.WORK }.sumOf { it.seconds ?: 0 } }
        org.junit.Assert.assertTrue(runs.zipWithNext().all { (a, b) -> b >= a })
        org.junit.Assert.assertEquals(1800, runs.last())
        val t = app.monivie.geo.TrainingPlans.TEN_K
        org.junit.Assert.assertEquals(24, t.sessions.size)
        org.junit.Assert.assertEquals(10_000, t.sessions.last().plan.work.meters)
        org.junit.Assert.assertEquals(t, app.monivie.geo.TrainingPlans.of("10k"))
        val h = app.monivie.geo.TrainingPlans.HALF
        org.junit.Assert.assertEquals(36, h.sessions.size); org.junit.Assert.assertEquals(12, h.weeks)
        org.junit.Assert.assertEquals(21_098, h.sessions.last().plan.work.meters)
        val m = app.monivie.geo.TrainingPlans.MARATHON
        org.junit.Assert.assertEquals(64, m.sessions.size); org.junit.Assert.assertEquals(16, m.weeks)
        org.junit.Assert.assertEquals(42_195, m.sessions.last().plan.work.meters)
        // Plus longue sortie : 3 h, trois semaines avant la course
        org.junit.Assert.assertEquals(180 * 60, m.sessions.filter { it.number == 4 }.dropLast(1).maxOf { it.plan.work.seconds ?: 0 })
    }
}

class SimilarTest {
    private fun line(lat0: Double, lon0: Double, n: Int, dLat: Double, dLon: Double) =
        (0 until n).map { app.monivie.geo.GeoPoint(lat0 + it * dLat, lon0 + it * dLon) }

    @org.junit.Test fun sameRouteOnly() {
        val a = line(45.0, 5.0, 200, 0.0, 0.0001)             // ~1,6 km vers l'est
        val b = line(45.00003, 5.00002, 190, 0.0, 0.000105)   // le même, décalé de quelques mètres
        val c = line(45.0, 5.0, 200, 0.0001, 0.0)             // même départ, mais vers le nord
        org.junit.Assert.assertTrue(app.monivie.geo.Similar.same(a, b))
        org.junit.Assert.assertFalse(app.monivie.geo.Similar.same(a, c))
        org.junit.Assert.assertFalse(app.monivie.geo.Similar.same(a, a.take(120)))
    }
}

class GhostTest {
    @org.junit.Test fun timeAtDistance() {
        // 100 points tous les ~7,9 m (0,0001° de longitude à 45°), toutes les 2 s, avec un arrêt de 60 s au milieu
        var t = 0L
        val pts = (0 until 100).map { i -> if (i == 50) t += 60_000 else t += 2_000; app.monivie.geo.GeoPoint(45.0, 5.0 + i * 0.0001, t = t) }
        val g = app.monivie.geo.Ghost.of(pts)!!
        org.junit.Assert.assertEquals(196.0, g.total, 0.5)           // l'arrêt ne compte pas
        val half = app.monivie.geo.Geo.length(pts.take(26))
        org.junit.Assert.assertEquals(50.0, g.at(half)!!, 0.5)
        org.junit.Assert.assertNull(g.at(10_000.0))
    }
}

class DensifyTest {
    @org.junit.Test fun straightRouteGetsPoints() {
        val route = listOf(app.monivie.geo.GeoPoint(45.2, 5.0), app.monivie.geo.GeoPoint(45.2, 5.05))   // ~3,9 km tout droit
        val d = app.monivie.geo.densify(route)
        org.junit.Assert.assertTrue(d.size > 390)
        org.junit.Assert.assertEquals(app.monivie.geo.Geo.length(route), app.monivie.geo.Geo.length(d), 1.0)
        // Au milieu de la ligne droite, on est sur le parcours
        org.junit.Assert.assertTrue(app.monivie.ui.routeProgress(d, 45.2, 5.025).first < 10)
    }
}

class YearReviewTest {
    private val z = java.time.ZoneOffset.UTC
    private fun w(id: String, date: String, hour: Int, minutes: Long, km: Double, sport: Sport = Sport.RUNNING): Workout {
        val s = java.time.LocalDate.parse(date).atTime(hour, 0).toInstant(z)
        return Workout(id, "test", sport, s, s.plusSeconds(minutes * 60), distanceM = km * 1000, ascentM = 10.0)
    }

    @Test fun totals() {
        val ws = listOf(
            w("a", "2026-03-02", 7, 30, 5.0), w("b", "2026-03-03", 8, 60, 10.0), w("c", "2026-03-04", 18, 90, 30.0, Sport.CYCLING),
            w("d", "2026-07-10", 7, 40, 6.0), w("e", "2025-12-31", 9, 30, 5.0),
        )
        val r = app.monivie.geo.YearReview.of(ws, 2026, z)
        assertEquals(4, r.count)
        assertEquals(51_000.0, r.meters, 0.1)
        assertEquals(220 * 60.0, r.seconds, 0.1)
        assertEquals(40.0, r.ascent, 0.1)
        assertEquals(4, r.activeDays)
        assertEquals(3, r.longestStreakDays)
        assertEquals(Sport.RUNNING, r.sports.first().first) // 130 min de course, 90 de vélo
        assertEquals(3, r.sports.first().second)
        assertEquals("c", r.longest?.id)
        assertEquals(3, r.bestMonth?.first)
        assertEquals(0, r.favoriteMoment)
        assertEquals(listOf(2026, 2025), app.monivie.geo.YearReview.years(ws, z))
    }

    @Test fun empty() {
        val r = app.monivie.geo.YearReview.of(emptyList(), 2026)
        assertEquals(0, r.count); assertEquals(null, r.longest); assertEquals(null, r.bestMonth); assertEquals(0, r.longestStreakDays)
    }
}

class ZoneAlertTest {
    @Test fun holdRepeatAndBack() {
        val a = app.monivie.geo.ZoneAlert(120.0, 150.0, hold = 15.0, repeat = 60.0)
        assertEquals(null, a.check(140.0, 0.0))
        assertEquals(null, a.check(160.0, 10.0))   // vient de sortir
        assertEquals(null, a.check(140.0, 20.0))   // un pic de 10 s ne compte pas
        assertEquals(null, a.check(160.0, 30.0))
        assertEquals(1, a.check(161.0, 45.0))      // 15 s au-dessus
        assertEquals(null, a.check(162.0, 80.0))   // déjà dit
        assertEquals(1, a.check(162.0, 105.0))     // redit au bout de 60 s
        assertEquals(null, a.check(140.0, 110.0))
        assertEquals(0, a.check(140.0, 125.0))     // revenu
        assertEquals(null, a.check(140.0, 200.0))
        assertEquals(null, a.check(100.0, 210.0))
        assertEquals(-1, a.check(100.0, 225.0))
        assertEquals(null, a.check(null, 230.0))   // pause, plus de mesure
        assertEquals(null, a.check(100.0, 240.0))  // le délai repart
    }

    @Test fun settingsRoundTrip() {
        val s = Voice.Settings(paceFast = 300, paceSlow = 345, hrLow = 125, hrHigh = 160)
        assertEquals(s, Voice.fromJson(Voice.toJson(s)))
        assertTrue(s.paceAlert && s.hrAlert)
        assertFalse(Voice.Settings().paceAlert)
        assertEquals("Trop vite, 4 minutes 30 au kilomètre. Ralentissez.", Voice.paceAlert(1, 1000.0 / 270))
        assertEquals("Pouls 162, au-dessus de votre zone. Ralentissez.", Voice.hrAlert(1, 162.4))
    }
}

class RecoveryTest {
    @Test fun hours() {
        assertEquals(0.0, Training.recoveryHours(5.0, 40.0), 0.01)
        assertEquals(6.0, Training.recoveryHours(10.0, 40.0), 0.01)
        assertEquals(48.0, Training.recoveryHours(80.0, 40.0), 0.01)
        assertEquals(72.0, Training.recoveryHours(300.0, 40.0), 0.01)
        assertEquals(24.0, Training.recoveryHours(30.0, 5.0), 0.01) // forme faible : base de 30
    }
}

class RouteDraftTest {
    @Test fun addUndoJoin() {
        val d = app.monivie.geo.RouteDraft()
        val a = GeoPoint(48.85, 2.35); val b = GeoPoint(48.86, 2.35); val c = GeoPoint(48.86, 2.36)
        d.add(a); assertEquals(listOf(a), d.points); assertEquals(0.0, d.meters, 0.01)
        d.add(b); assertEquals(listOf(a, b), d.points)
        val mid = GeoPoint(48.86, 2.355)
        d.add(c, listOf(b, mid, c))
        assertEquals(listOf(a, b, mid, c), d.points)  // la jonction b n'est pas doublée
        assertEquals(3, d.waypoints.size)
        d.undo(); assertEquals(listOf(a, b), d.points)
        d.undo(); d.undo(); assertTrue(d.isEmpty); d.undo()
        assertEquals(emptyList<GeoPoint>(), d.points)
    }
}

class StravaArchiveTest {
    private val S = app.monivie.geo.StravaArchive

    @Test fun csvQuotes() {
        val rows = S.csv("a,b,c\r\n1,\"deux, trois\",\"ligne\nsuivante \"\"x\"\"\"\n\n4,,6")
        assertEquals(listOf("a", "b", "c"), rows[0])
        assertEquals(listOf("1", "deux, trois", "ligne\nsuivante \"x\""), rows[1])
        assertEquals(listOf("4", "", "6"), rows[2])
        assertEquals(3, rows.size)
    }

    @Test fun rowsAndTypes() {
        val text = "Activity ID,Activity Date,Activity Name,Activity Type,Activity Description,Elapsed Time,Distance,Filename,Distance\n" +
            "111,\"Jan 5, 2024, 7:12:03 AM\",Footing du matin,Run,\"Bien, \"\"cool\"\"\",1800,\"5.02\",activities/111.gpx.gz,5020.4\n" +
            "222,\"Mar 3, 2021, 6:12:45 PM\",Muscu,Weight Training,,3600,0,,0\n"
        val r = S.rows(text)
        assertEquals(2, r.size)
        assertEquals("111", r[0].id)
        assertEquals(java.time.Instant.parse("2024-01-05T07:12:03Z"), r[0].start)
        assertEquals(5020.4, r[0].distanceM!!, 0.01)
        assertEquals("activities/111.gpx.gz", r[0].file)
        assertEquals(null, r[1].file)
        assertEquals(java.time.Instant.parse("2021-03-03T18:12:45Z"), r[1].start)
        assertEquals(Sport.RUNNING, S.sport("Run"))
        assertEquals(Sport.STRENGTH, S.sport(r[1].type))
        assertEquals(Sport.MTB, S.sport("Mountain Bike Ride"))
        assertEquals(Sport.INDOOR_CYCLING, S.sport("Virtual Ride"))
        assertEquals(Sport.ROLLER, S.sport("Inline Skate"))
        assertEquals(Sport.TRAIL, S.sport("Trail Run"))
        assertEquals(Sport.CYCLING, S.sport("Gravel Ride"))
        assertEquals(Sport.OTHER, S.sport("Workout"))
    }

    @Test fun zipStreaming() {
        val bos = java.io.ByteArrayOutputStream()
        val gpx = """<?xml version="1.0"?><gpx><trk><name>x</name><trkseg>
            <trkpt lat="48.85" lon="2.35"><time>2024-01-05T07:12:03Z</time></trkpt>
            <trkpt lat="48.851" lon="2.35"><time>2024-01-05T07:12:33Z</time></trkpt></trkseg></trk></gpx>"""
        java.util.zip.ZipOutputStream(bos).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("activities/111.gpx.gz"))
            z.write(java.io.ByteArrayOutputStream().also { b -> java.util.zip.GZIPOutputStream(b).use { it.write(gpx.toByteArray()) } }.toByteArray())
            z.putNextEntry(java.util.zip.ZipEntry("media/photo.jpg")); z.write(byteArrayOf(1, 2, 3))
            z.putNextEntry(java.util.zip.ZipEntry("activities.csv")); z.write("Activity ID,Activity Date\n111,2024-01-05T07:12:03Z\n".toByteArray())
        }
        val bytes = bos.toByteArray()
        assertEquals(1, S.rows(S.findCsv(bytes.inputStream())!!).size)
        val files = ArrayList<String>()
        S.eachActivityFile(bytes.inputStream()) { name, b ->
            files += name
            assertEquals(2, app.monivie.geo.GeoFiles.parse(b, name).first().points.size)
        }
        assertEquals(listOf("activities/111.gpx.gz"), files)
        assertEquals(null, S.findCsv(java.io.ByteArrayInputStream(ByteArray(0))))
    }
}

class PlausibleTest {
    @Test fun speeds() {
        assertTrue(app.monivie.geo.Plausible.effort(Sport.RUNNING, 400.0, 43.0))       // record du monde
        assertFalse(app.monivie.geo.Plausible.effort(Sport.RUNNING, 21_097.5, 183.0))  // semi en 3 min
        assertTrue(app.monivie.geo.Plausible.effort(Sport.CYCLING, 40_000.0, 3000.0))
        assertFalse(app.monivie.geo.Plausible.effort(Sport.CYCLING, 100_000.0, 529.0))
        assertFalse(app.monivie.geo.Plausible.effort(Sport.RUNNING, 1000.0, 0.0))
    }
}

class WeekSummaryTest {
    @Test fun week() {
        val z = java.time.ZoneOffset.UTC
        fun w(id: String, date: String, min: Long, km: Double): Workout {
            val s = java.time.LocalDate.parse(date).atTime(8, 0).toInstant(z)
            return Workout(id, "test", Sport.RUNNING, s, s.plusSeconds(min * 60), distanceM = km * 1000)
        }
        // jeudi 24 décembre 2026 : semaine du lundi 21 au dimanche 27
        val ws = listOf(w("a", "2026-12-20", 30, 5.0), w("b", "2026-12-21", 45, 8.0), w("c", "2026-12-24", 80, 12.5), w("d", "2026-12-28", 30, 5.0))
        val s = app.monivie.geo.WeekSummary.of(ws, java.time.LocalDate.parse("2026-12-24"), z)
        assertEquals(2, s.count); assertEquals(20_500.0, s.meters, 0.1)
        assertEquals("2 sorties · 2 h 05", s.subtitle())
        assertEquals("Aucune sortie : c'est le moment !", app.monivie.geo.WeekSummary(0.0, 0, 0.0).subtitle())
    }
}

class CoreBoundsTest {
    @Test fun outlierIgnored() {
        val home = (0 until 100).map { GeoPoint(48.85 + it * 0.0001, 2.35 + it * 0.0001) }
        val far = listOf(GeoPoint(45.76, 4.83), GeoPoint(45.75, 4.84))   // Lyon, deux points
        val b = app.monivie.geo.coreBounds(home + far)!!
        assertTrue(b.south > 48.8 && b.east < 2.4)
        assertEquals(null, app.monivie.geo.coreBounds(emptyList()))
    }
}

class HeatCacheTest {
    @Test fun roundTrip() {
        val pts = listOf(GeoPoint(48.853412, 2.348765, seg = 0), GeoPoint(-33.9, 151.2, seg = 2))
        val back = app.monivie.geo.HeatCache.decode(app.monivie.geo.HeatCache.encode(pts))!!
        assertEquals(2, back.size); assertEquals(48.85341, back[0].lat, 1e-6); assertEquals(2, back[1].seg)
        assertEquals(emptyList<GeoPoint>(), app.monivie.geo.HeatCache.decode(""))
        assertEquals(null, app.monivie.geo.HeatCache.decode("abc"))
    }
}

class LogbookTest {
    @Test fun jsonRoundTripAllKinds() {
        val s = L.Session(app.monivie.data.Sport.CLIMBING, 1_000L, ascents = listOf(L.Ascent("6b+", L.Style.FLASH, false), L.Ascent("7a", L.Style.ATTEMPT, true)),
            sets = listOf(L.WorkSet("Tractions", 12, 5.0), L.WorkSet("L-sit", 20, hold = true)), poolM = 50, laps = listOf(40_000, 85_000),
            tricks = listOf(L.TrickTry("Kickflip", 3, 10)), note = "ok")
        assertEquals(s, L.fromJson(L.toJson(s)))
        assertEquals(null, L.fromJson("pas du json"))
    }

    @Test fun climbSummaryUsesHardestSent() {
        val s = L.Session(app.monivie.data.Sport.CLIMBING, 0, ascents = listOf(L.Ascent("6a", L.Style.REDPOINT, false), L.Ascent("7b", L.Style.ATTEMPT, false), L.Ascent("6c+", L.Style.ONSIGHT, false)))
        assertEquals("3 voies · max 6c+", s.summary())
        assertEquals("Séance d'escalade", s.title())
    }

    @Test fun poolPace() {
        val s = L.Session(app.monivie.data.Sport.SWIMMING, 0, poolM = 25, laps = listOf(30_000, 61_000, 92_000, 120_000))
        assertEquals(100, s.poolDistance)
        assertEquals(120.0, s.pacePer100()!!, 0.01)
    }

    @Test fun bestsAcrossSessions() {
        val a = L.Session(app.monivie.data.Sport.STREET_WORKOUT, 0, sets = listOf(L.WorkSet("Tractions", 10), L.WorkSet("Tractions", 8, 10.0)))
        val b = L.Session(app.monivie.data.Sport.STREET_WORKOUT, 1, sets = listOf(L.WorkSet("Tractions", 12)))
        val c = L.Session(app.monivie.data.Sport.CLIMBING, 2, ascents = listOf(L.Ascent("7a", L.Style.REDPOINT, false), L.Ascent("7c", L.Style.ATTEMPT, false), L.Ascent("6c", L.Style.FLASH, true)))
        val d = L.Session(app.monivie.data.Sport.BMX, 3, tricks = listOf(L.TrickTry("Barspin", 1, 5), L.TrickTry("Tailwhip", 0, 4)))
        val best = L.bests(listOf(a, b, c, d))
        assertEquals(12, best.sets["Tractions"]!!.reps)
        assertEquals("7a", best.routeGrade); assertEquals("6c", best.boulderGrade)
        assertEquals(setOf("Barspin"), best.tricksLanded[app.monivie.data.Sport.BMX])
        assertTrue(L.isRecord(L.WorkSet("Tractions", 12, 5.0), best.sets["Tractions"]))
        assertTrue(!L.isRecord(L.WorkSet("Tractions", 11, 20.0), best.sets["Tractions"]))
    }

    @Test fun everyLogbookSportHasAKind() {
        L.SPORTS.forEach { assertTrue(L.kindOf(it) != null) }
        assertEquals(L.Kind.SETS, L.kindOf(app.monivie.data.Sport.STREET_WORKOUT))
    }
}

class LogbookProgressTest {
    @Test fun seriesPerExerciseGradeAndTricks() {
        val sp = app.monivie.data.Sport.STREET_WORKOUT
        val a = L.Session(sp, 1, sets = listOf(L.WorkSet("Tractions", 6), L.WorkSet("Tractions", 8)))
        val b = L.Session(sp, 2, sets = listOf(L.WorkSet("Tractions", 11)))
        val c1 = L.Session(app.monivie.data.Sport.CLIMBING, 3, ascents = listOf(L.Ascent("6a", L.Style.REDPOINT, false)))
        val c2 = L.Session(app.monivie.data.Sport.CLIMBING, 4, ascents = listOf(L.Ascent("6b", L.Style.FLASH, false), L.Ascent("7a", L.Style.ATTEMPT, false)))
        val t1 = L.Session(app.monivie.data.Sport.SKATEBOARD, 5, tricks = listOf(L.TrickTry("Ollie", 2, 3)))
        val t2 = L.Session(app.monivie.data.Sport.SKATEBOARD, 6, tricks = listOf(L.TrickTry("Ollie", 1, 1), L.TrickTry("Kickflip", 1, 9)))
        val p = L.progress(listOf(b, a, c2, c1, t2, t1)).associateBy { it.title }
        assertEquals(listOf(8.0, 11.0), p["Tractions"]!!.values); assertEquals("8 → 11".split(" → ")[1], p["Tractions"]!!.last)
        assertTrue(p["Tractions"]!!.improved)
        assertEquals("6a", p["Voie · cotation max"]!!.first); assertEquals("6b", p["Voie · cotation max"]!!.last)
        assertEquals(listOf(1.0, 2.0), p["Skate · figures"]!!.values)
    }

    @Test fun poolPaceLowerIsBetter() {
        val s1 = L.Session(app.monivie.data.Sport.SWIMMING, 1, laps = (1..8).map { it * 30_000L })   // 200 m en 4 min
        val s2 = L.Session(app.monivie.data.Sport.SWIMMING, 2, laps = (1..8).map { it * 25_000L })
        val p = L.progress(listOf(s1, s2)).single()
        assertTrue(p.lowerIsBetter && p.improved); assertEquals("2:00", p.first); assertEquals("1:40", p.last)
    }
}

class TopSpeedTest {
    private fun line(speeds: List<Double>): List<GeoPoint> {
        var lat = 48.0; val out = mutableListOf<GeoPoint>()
        speeds.forEachIndexed { i, v -> out += GeoPoint(lat, 2.0, t = i * 1000L); lat += v / 111_320.0 }
        return out
    }

    @Test fun burstIsAveragedOverFiveSeconds() {
        val v = app.monivie.geo.TopSpeed.of(line(List(20) { 3.0 } + List(8) { 8.0 } + List(20) { 3.0 }), app.monivie.data.Sport.SKATEBOARD)!!
        assertEquals(8.0, v, 0.3)
    }

    @Test fun gpsJumpIgnored() {
        val pts = line(List(30) { 2.5 } + listOf(200.0) + List(30) { 2.5 })   // un saut de 200 m en 1 s
        val v = app.monivie.geo.TopSpeed.of(pts, app.monivie.data.Sport.RUNNING)!!
        assertTrue(v < 4.0)
    }
}

class SafetyTest {
    @Test fun alarmThenSendOnceAfterGrace() {
        val st = S.Stillness(limitMs = 600_000, graceMs = 60_000)
        st.position(48.0, 2.0, 0)
        assertEquals(null, st.check(599_000))
        assertEquals(S.Stillness.Event.ALARM, st.check(600_000))
        assertEquals(null, st.check(630_000))
        assertEquals(S.Stillness.Event.SEND, st.check(660_000))
        assertEquals(null, st.check(700_000))   // une seule fois
    }

    @Test fun movingOrOkResets() {
        val st = S.Stillness(limitMs = 600_000)
        st.position(48.0, 2.0, 0)
        st.position(48.0001, 2.0, 300_000)            // 11 m : encore sur place
        assertEquals(S.Stillness.Event.ALARM, st.check(600_000))
        st.reset(610_000)                             // « Je vais bien »
        assertEquals(null, st.check(1_200_000))
        st.position(48.001, 2.0, 1_200_000)           // 111 m : il repart
        assertEquals(null, st.check(1_700_000))
        assertEquals(S.Stillness.Event.ALARM, st.check(1_800_000))
    }

    @Test fun settingsAndText() {
        val s = S.Settings(true, "Léa", "+33 6 12 34 56 78", 15)
        assertEquals(s, S.fromJson(S.toJson(s))); assertTrue(s.ready)
        assertTrue(!S.Settings(true, "", "12").ready)
        val t = S.alertText(app.monivie.data.Sport.HIKING, 15, 45.12345, 6.5, 42)
        assertTrue("15 min" in t && "mlat=45.12345" in t && "Batterie 42 %" in t && "randonnée" in t)
    }
}

class DaylightTest {
    private fun utc(s: String) = java.time.Instant.parse(s).toEpochMilli()
    private fun near(expected: String, actual: Long?) =
        assertTrue("$expected vs ${actual?.let { java.time.Instant.ofEpochMilli(it) }}", actual != null && kotlin.math.abs(actual - utc(expected)) < 4 * 60_000)

    @Test fun sunsetParisAndSydney() {
        // Paris : 24 déc. coucher 16:59 heure locale (15:59 UTC) ; 21 juin 21:58 (19:58 UTC)
        near("2026-12-24T15:59:00Z", app.monivie.geo.Daylight.sunset(48.8566, 2.3522, utc("2026-12-24T09:00:00Z")))
        near("2026-06-21T19:58:00Z", app.monivie.geo.Daylight.sunset(48.8566, 2.3522, utc("2026-06-21T18:00:00Z")))
        // Chamonix, après le coucher : toujours le même jour
        near("2026-12-24T15:50:00Z", app.monivie.geo.Daylight.sunset(45.92, 6.87, utc("2026-12-24T20:00:00Z")))
        // Pas de coucher au cercle polaire en été
        assertEquals(null, app.monivie.geo.Daylight.sunset(78.2, 15.6, utc("2026-06-21T12:00:00Z")))
    }

    @Test fun lateWhenReturnEndsAtNight() {
        val D = app.monivie.geo.Daylight
        val now = utc("2026-12-24T15:20:00Z")   // 40 min avant la nuit à Paris
        val pts = listOf(GeoPoint(48.8566, 2.3522), GeoPoint(48.8566 + 0.045, 2.3522)) // 5 km au nord
        val walk = D.status(pts, 1.2, now)!!    // 6,25 km à 1,2 m/s : ~87 min
        assertTrue(walk.late); val w = D.warning(walk)
        assertTrue(w, Regex("couche dans 3[6-9] minutes, et il vous faut environ 1 heure 2[5-9]").containsMatchIn(w))
        assertTrue(!D.status(pts, 8.0, now)!!.late) // à vélo, 13 min : ça passe
    }
}

class OffRouteTest {
    // Parcours droit vers le nord, 2 km
    private val route = (0..20).map { GeoPoint(45.0 + it * 0.0009, 6.0) }

    @Test fun warnsAfterThreeFixesAndOnReturn() {
        val g = app.monivie.geo.OffRoute(route)
        assertEquals(null, g.check(45.005, 6.0003))          // 24 m : sur le parcours
        assertEquals(null, g.check(45.005, 6.0013))          // 102 m : 1
        assertEquals(null, g.check(45.005, 6.0013))          // 2
        assertEquals(true, g.check(45.005, 6.0013))          // 3 : on le dit
        assertEquals(null, g.check(45.005, 6.0013))          // une seule fois
        assertEquals(null, g.check(45.005, 6.0007))          // 55 m : encore dans la marge
        assertEquals(false, g.check(45.005, 6.0002))         // 16 m : de retour
    }

    @Test fun oneBadFixIsIgnored() {
        val g = app.monivie.geo.OffRoute(route)
        assertEquals(null, g.check(45.005, 6.002)); assertEquals(null, g.check(45.005, 6.0)); assertEquals(null, g.check(45.005, 6.002))
        assertTrue(!g.off)
    }

    @Test fun backtrackIsReversedPrefix() {
        val b = app.monivie.geo.OffRoute.backtrack(route, 5)
        assertEquals(5, b.size); assertEquals(route[4], b.first()); assertEquals(route[0], b.last())
    }
}

class LiveSegmentsTest {
    private val seg = app.monivie.geo.Segment("segment:1", "Côte", app.monivie.data.Sport.RUNNING,
        (0..10).map { GeoPoint(45.0 + it * 0.0009, 6.0) }, 0) // 1 km vers le nord
    private fun run(lons: (Int) -> Double, n: Int, best: Double?): List<app.monivie.geo.LiveSegments.Event> {
        val ls = app.monivie.geo.LiveSegments(listOf(seg to best))
        val out = ArrayList<app.monivie.geo.LiveSegments.Event>()
        var cum = 0.0; var prev: GeoPoint? = null
        // On arrive par le sud, 10 m par seconde
        for (i in -5..n) {
            val p = GeoPoint(45.0 + i * 0.00009, lons(i), t = 1_000_000L + (i + 5) * 1000L)
            prev?.let { cum += app.monivie.geo.Geo.distance(it, p) }; prev = p
            ls.update(p, cum)?.let { out += it }
        }
        return out
    }

    @Test fun startThenRecord() {
        val e = run({ 6.0 }, 110, best = 120.0)
        assertTrue(e[0] is app.monivie.geo.LiveSegments.Event.Start)
        val f = e[1] as app.monivie.geo.LiveSegments.Event.Finish
        assertTrue(f.seconds in 99.0..101.0); assertTrue(f.record)
        assertTrue("Nouveau record" in app.monivie.geo.LiveSegments.say(f)!!)
    }

    @Test fun slowerThanRecord() {
        val f = run({ 6.0 }, 110, best = 90.0)[1] as app.monivie.geo.LiveSegments.Event.Finish
        assertTrue(!f.record); assertTrue("de plus que le record" in app.monivie.geo.LiveSegments.say(f)!!)
    }

    @Test fun leavingTheCorridorAbandons() {
        val e = run({ i -> if (i > 40) 6.002 else 6.0 }, 110, best = null) // 150 m à l'est à mi-chemin
        assertTrue(e[1] is app.monivie.geo.LiveSegments.Event.Abandon)
        assertTrue(e.none { it is app.monivie.geo.LiveSegments.Event.Finish })
    }
}

class AscentAheadTest {
    @Test fun remainingClimbOnly() {
        // Monte de 0 à 200 m sur 2 km, puis redescend
        val up = (0..20).map { GeoPoint(45.0 + it * 0.0009, 6.0, ele = it * 10.0) }
        val down = (1..20).map { GeoPoint(45.018 + it * 0.0009, 6.0, ele = 200.0 - it * 10.0) }
        val r = app.monivie.geo.densify(up + down)
        val mid = app.monivie.ui.routeAt(r, 45.009, 6.0)!!.second
        assertEquals(100.0, app.monivie.ui.ascentAhead(r, mid)!!, 15.0)
        val top = app.monivie.ui.routeAt(r, 45.018, 6.0)!!.second
        assertTrue(app.monivie.ui.ascentAhead(r, top)!! < 10)
        assertEquals(null, app.monivie.ui.ascentAhead(listOf(GeoPoint(45.0, 6.0), GeoPoint(45.1, 6.0)), 0))
    }
}

class JumpsTest {
    /** Signal à 50 Hz : [g] au sol, 0,5 en l'air pendant [air] s, choc de [shock] à l'atterrissage. */
    private fun feed(d: app.monivie.geo.Jumps.Detector, air: Double, shock: Double): List<app.monivie.geo.Jumps.Jump> {
        val out = ArrayList<app.monivie.geo.Jumps.Jump>()
        var t = 0L
        fun s(m: Double) { d.sample(t, m)?.let { out += it }; t += 20 }
        repeat(50) { s(9.8) }
        repeat((air * 50).toInt()) { s(0.5) }
        s(shock); repeat(50) { s(9.8) }
        return out
    }

    @Test fun jumpWithLanding() {
        val j = feed(app.monivie.geo.Jumps.Detector(), 0.5, 30.0)
        assertEquals(1, j.size); assertEquals(0.5, j[0].air, 0.03)
        assertEquals(0.31, j[0].height, 0.03) // ~31 cm
    }

    @Test fun noLandingShockMeansNoJump() = assertEquals(0, feed(app.monivie.geo.Jumps.Detector(), 0.5, 11.0).size)
    @Test fun tooShortIsIgnored() = assertEquals(0, feed(app.monivie.geo.Jumps.Detector(), 0.08, 30.0).size)

    @Test fun shockJustAfterCounts() {
        val d = app.monivie.geo.Jumps.Detector(); var t = 0L; var n = 0
        fun s(m: Double) { if (d.sample(t, m) != null) n++; t += 20 }
        repeat(10) { s(9.8) }; repeat(15) { s(1.0) }; s(9.0); s(12.0); s(25.0); repeat(10) { s(9.8) }
        assertEquals(1, n)
    }

    @Test fun jsonRoundTrip() {
        val l = listOf(app.monivie.geo.Jumps.Jump(1000, 0.42), app.monivie.geo.Jumps.Jump(5000, 0.3))
        assertEquals(l, app.monivie.geo.Jumps.fromJson(app.monivie.geo.Jumps.toJson(l))); assertEquals(2, app.monivie.geo.Jumps.summary(l).count); assertEquals(0.42, app.monivie.geo.Jumps.summary(l).longest!!.air, 1e-9)
    }
}

class StepCadenceTest {
    /** 50 Hz : gravité + un pic par pas à [spm] pas/min, avec du bruit. */
    private fun cadenceOf(spm: Double, amp: Double, seconds: Int = 20): Double? {
        val c = app.monivie.geo.StepCadence(); val rnd = java.util.Random(1)
        var t = 0L
        repeat(seconds * 50) {
            val phase = (t / 60_000.0 * spm) % 1.0
            val step = if (phase < 0.15) amp * kotlin.math.sin(phase / 0.15 * Math.PI) else 0.0
            c.sample(t, 9.81 + step + rnd.nextGaussian() * 0.3); t += 20
        }
        return c.cadence(t)
    }

    @Test fun running170() = assertEquals(170.0, cadenceOf(170.0, 12.0)!!, 6.0)
    @Test fun walking110() = assertEquals(110.0, cadenceOf(110.0, 5.0)!!, 5.0)
    @Test fun standingStillIsNull() = assertEquals(null, cadenceOf(110.0, 0.0))
}

class GuidedProgramTest {
    @Test fun followsThePlanAndSurvivesJson() {
        val p = app.monivie.geo.Logbook.PROGRAMS.first { it.name == "Premiers pas" }
        assertEquals(12, p.plan.size)
        var s = app.monivie.geo.Logbook.Session(app.monivie.data.Sport.STREET_WORKOUT, 0,
            sets = listOf(app.monivie.geo.Logbook.WorkSet("Pompes", 5, 0.0, false)))
        s = s.copy(program = p.name, programFrom = s.sets.size)
        assertEquals(0, app.monivie.geo.Logbook.programAt(s)!!.second)
        assertTrue(app.monivie.geo.Logbook.announce(p, 0).startsWith("Tour 1 sur 3. Tractions australiennes, 6 répétitions"))
        assertEquals("Gainage, 30 secondes.", app.monivie.geo.Logbook.announce(p, 3))
        s = s.copy(sets = s.sets + app.monivie.geo.Logbook.WorkSet("Tractions australiennes", 6, 0.0, false))
        val back = app.monivie.geo.Logbook.fromJson(app.monivie.geo.Logbook.toJson(s))!!
        assertEquals(p.name, back.program); assertEquals(1, app.monivie.geo.Logbook.programAt(back)!!.second)
        assertEquals("Séance terminée, bravo !", app.monivie.geo.Logbook.announce(p, 12))
        // Chaque exercice des programmes existe dans le catalogue de son sport
        app.monivie.geo.Logbook.PROGRAMS.forEach { pr -> pr.steps.forEach { st -> assertTrue(st.exercise in app.monivie.geo.Logbook.exercises(pr.sport)) } }
    }
}

class StormWatchTest {
    /** Une mesure par seconde pendant [minutes], pression au niveau de la mer [p](t) et altitude [alt](t). */
    private fun run(minutes: Int, p: (Double) -> Double, alt: (Double) -> Double): Double? {
        val s = app.monivie.geo.StormWatch(); var out: Double? = null
        for (sec in 0..minutes * 60 step 5) {
            val m = sec / 60.0; val a = alt(m)
            val measured = p(m) * (1 - a / 44330.0).let { Math.pow(it, 5.255) }
            s.sample(sec * 1000L, measured, a + (sec % 7 - 3) * 2.0)?.let { out = it }
        }
        return out
    }

    @Test fun fallingPressureWarns() = assertTrue(run(150, { 1015 - it / 60 * 2.5 }, { 800.0 }) != null)
    @Test fun climbingIsNotAStorm() = assertEquals(null, run(150, { 1015.0 }, { 500 + it * 8 })) // +1 200 m
    @Test fun slowDriftIsFine() = assertEquals(null, run(150, { 1015 - it / 60 * 0.8 }, { 300.0 }))
}

class FeelEffortTest {
    @Test fun hourAtSixIsAboutHundred() = assertEquals(103.0, app.monivie.geo.Training.effortFromFeel(60.0, 6), 1.0)
    @Test fun easierIsLess() = assertTrue(app.monivie.geo.Training.effortFromFeel(60.0, 3) < app.monivie.geo.Training.effortFromFeel(60.0, 8))
    @Test fun words() = assertEquals("Difficile", app.monivie.geo.Training.feelWord(7))
}

class HangboardTest {
    private val H = app.monivie.geo.Hangboard
    private val p = app.monivie.geo.Hangboard.Protocol("t", "x", 7, 3, 2, 2, 60)
    @Test fun total() = assertEquals(2 * (14 + 3) + 60, p.total)
    @Test fun phases() {
        assertEquals(app.monivie.geo.Hangboard.Kind.HANG, H.phase(p, 0).kind); assertEquals(7, H.phase(p, 0).left)
        assertEquals(app.monivie.geo.Hangboard.Kind.REST, H.phase(p, 7).kind)
        assertEquals(2, H.phase(p, 10).rep)
        assertEquals(app.monivie.geo.Hangboard.Kind.SET_REST, H.phase(p, 17).kind)
        assertEquals(2, H.phase(p, 77).set)
        assertEquals(app.monivie.geo.Hangboard.Kind.DONE, H.phase(p, p.total).kind)
    }
    @Test fun voice() = assertEquals("Série 1 sur 2. Suspendu !", H.announce(p, H.phase(p, 0)))
}

class MetronomeTest {
    @Test fun period() = assertEquals(352.9, app.monivie.geo.Metronome(170).periodMs, 0.1)
    @Test fun saved() = assertEquals(176, app.monivie.geo.Voice.fromJson(app.monivie.geo.Voice.toJson(app.monivie.geo.Voice.Settings(metronome = 176))).metronome)
}

class TrophiesTest {
    private val z = java.time.ZoneOffset.UTC
    private fun w(day: String, sport: app.monivie.data.Sport, km: Double, up: Double = 0.0, hour: Int = 10): app.monivie.data.Workout {
        val s = java.time.LocalDate.parse(day).atTime(hour, 0).toInstant(z)
        return app.monivie.data.Workout("w$day$hour", "test", sport, s, s.plusSeconds(3600), distanceM = km * 1000, ascentM = up)
    }

    @Test fun badgesEarnedInOrder() {
        val R = app.monivie.data.Sport.RUNNING
        val ws = listOf(w("2026-01-05", R, 5.2), w("2026-01-12", R, 10.5, 300.0), w("2026-01-19", R, 8.0, 800.0, hour = 6), w("2026-01-26", R, 7.0))
        val b = app.monivie.geo.Trophies.badges(ws, emptyList(), z).associateBy { it.id }
        assertEquals(java.time.LocalDate.parse("2026-01-05"), b["5k"]!!.earned)
        assertEquals(java.time.LocalDate.parse("2026-01-12"), b["10k"]!!.earned)
        assertEquals(null, b["semi"]!!.earned)
        assertEquals(java.time.LocalDate.parse("2026-01-26"), b["regulier4"]!!.earned)
        assertEquals(java.time.LocalDate.parse("2026-01-19"), b["aube"]!!.earned)
        assertEquals(30.7, b["total100"]!!.value / 1000, 0.01)
    }

    @Test fun monthChallenges() {
        val R = app.monivie.data.Sport.RUNNING
        val ws = listOf(w("2026-12-01", R, 60.0, 600.0), w("2026-12-03", R, 45.0, 500.0), w("2026-11-30", R, 50.0))
        val c = app.monivie.geo.Trophies.challenges(ws, java.time.LocalDate.parse("2026-12-24"), z)
        assertTrue(c[0].done); assertEquals(105.0, c[0].value, 0.01)
        assertEquals(2.0, c[1].value, 0.0); assertTrue(c[2].done); assertEquals(2.0, c[3].value, 0.0)
    }
}

class SkateGameTest {
    private fun g() = app.monivie.geo.SkateGame("SKATE", listOf("A", "B", "C"))
    @Test fun missPassesTheHand() = assertEquals(1, g().play(false).setter)
    @Test fun copyMissGivesLetter() {
        val x = g().play(true, "Ollie").play(false).play(true)   // B rate, C refait
        assertEquals(listOf(0, 1, 0), x.letters); assertEquals(0, x.setter); assertTrue(x.toCopy.isEmpty())
        assertEquals("S.", x.lettersOf(1))
    }
    @Test fun lastStandingWins() {
        var x = app.monivie.geo.SkateGame("BIKE", listOf("A", "B"))
        repeat(4) { x = x.play(true).play(false) }
        assertEquals(0, x.winner); assertTrue(x.out(1))
        assertEquals(x, x.play(true))
    }
    @Test fun outPlayersAreSkipped() {
        var x = app.monivie.geo.SkateGame("BIKE", listOf("A", "B", "C"), letters = listOf(0, 4, 0))
        x = x.play(false); assertEquals(2, x.setter)
        x = x.play(true); assertEquals(listOf(0), x.toCopy)
    }
}

class SwimProgramTest {
    private val L = app.monivie.geo.Logbook
    private fun session(laps: Int, pool: Int = 25) = app.monivie.geo.Logbook.Session(app.monivie.data.Sport.SWIMMING, 0L, poolM = pool,
        laps = (1..laps).map { it * 30_000L }, program = "Découverte", programFrom = 0)
    @Test fun progress() {
        assertEquals(0, L.swimAt(session(0))!!.index)
        assertEquals(50, L.swimAt(session(2))!!.doneInRep)      // 2 longueurs sur les 100 m d'échauffement
        assertEquals(1, L.swimAt(session(4))!!.index)           // 100 m faits : 1er 25 m
        assertEquals("1 sur 6 : 25 mètres, un peu plus vite.", L.swimAnnounce(L.swimAt(session(4))!!))
        assertTrue(L.swimAt(session(14))!!.finished)            // 100 + 6 × 25 + 100 = 14 longueurs
    }
    @Test fun pool33() {
        assertEquals(1, L.lapsFor(25, 33)); assertEquals(3, L.lapsFor(100, 33))
        assertTrue(L.swimAt(session(12, 33))!!.finished)        // 3 + 6 + 3
    }
    @Test fun total() = assertEquals(1000, L.SWIMS[1].total)
}

class ReminderTest {
    private val R = app.monivie.geo.Reminder
    @Test fun nextDay() {
        val s = app.monivie.geo.Reminder.Settings(true, setOf(java.time.DayOfWeek.TUESDAY, java.time.DayOfWeek.FRIDAY), 18, 30)
        // Jeudi 24 décembre 2026, 12 h → vendredi 18 h 30
        assertEquals(java.time.LocalDateTime.of(2026, 12, 25, 18, 30), R.next(s, java.time.LocalDateTime.of(2026, 12, 24, 12, 0)))
        // Mardi 22, 19 h (après l'heure) → vendredi
        assertEquals(java.time.LocalDateTime.of(2026, 12, 25, 18, 30), R.next(s, java.time.LocalDateTime.of(2026, 12, 22, 19, 0)))
        // Mardi 22, 10 h → le jour même
        assertEquals(java.time.LocalDateTime.of(2026, 12, 22, 18, 30), R.next(s, java.time.LocalDateTime.of(2026, 12, 22, 10, 0)))
        assertEquals(null, R.next(s.copy(days = emptySet()), java.time.LocalDateTime.of(2026, 12, 22, 10, 0)))
    }
}

class BeaconTest {
    private val S = app.monivie.geo.Safety
    @Test fun texts() {
        assertEquals("Moni-sport : je pars (randonnée). Je suis ici : https://www.openstreetmap.org/?mlat=45.00000&mlon=6.00000#map=17/45.00000/6.00000 Batterie 80 %.",
            S.beaconText(app.monivie.data.Sport.HIKING, true, 45.0, 6.0, 0.0, 0, 80))
        assertTrue(S.beaconText(app.monivie.data.Sport.HIKING, false, 45.0, 6.0, 12.34, 65, null).startsWith("Moni-sport : tout va bien, 12,3 km en 1 h 05."))
    }
    @Test fun saved() = assertEquals(30, S.fromJson(S.toJson(app.monivie.geo.Safety.Settings(beacon = 30))).beacon)
}

class BRouterLocalTest {
    @org.junit.Test fun profilsDeRepli() {
        val b = app.monivie.geo.BRouterLocal
        org.junit.Assert.assertEquals(listOf("mtb", "trekking"), b.profiles("mtb"))
        org.junit.Assert.assertEquals("hiking-beta", b.profiles("hiking-beta").first())
        org.junit.Assert.assertEquals(listOf("trekking"), b.profiles("trekking"))
        app.monivie.geo.LoopSport.entries.forEach { org.junit.Assert.assertEquals(it.profile, b.profiles(it.profile).first()) }
    }
}

class WeatherTest {
    private val W = app.monivie.geo.Weather
    private fun h(t: Long, temp: Double = 15.0, rain: Int = 0, mm: Double = 0.0, code: Int = 1, gust: Double = 10.0, uv: Double = 2.0) =
        app.monivie.geo.Weather.Hour(t, temp, temp, rain, mm, code, 8.0, gust, uv)
    private val H = 3_600_000L

    @org.junit.Test fun lecture() {
        val j = """{"latitude":48.9,"longitude":2.3,"fetchedAt":5,"hourly":{"time":[0,3600,7200],"temperature_2m":[10,11.5,null],
            "apparent_temperature":[9,10,11],"precipitation_probability":[0,40,80],"precipitation":[0,0,1.2],"weather_code":[0,3,61],
            "wind_speed_10m":[5,10,15],"wind_gusts_10m":[10,20,30],"uv_index":[0,1,2]},"daily":{"sunrise":[0],"sunset":[7000]}}"""
        val f = W.parse(j)!!
        org.junit.Assert.assertEquals(3, f.hours.size)
        org.junit.Assert.assertEquals(11.5, f.hours[1].temp, 0.0)
        org.junit.Assert.assertEquals(0.0, f.hours[2].temp, 0.0)
        org.junit.Assert.assertEquals("pluie", W.sky(f.hours[2].code))
        org.junit.Assert.assertTrue(f.daylight(3_600_000) && !f.daylight(7_200_000_000))
        org.junit.Assert.assertNull(W.parse("pas du json"))
    }

    @org.junit.Test fun heureProche() {
        val f = app.monivie.geo.Weather.Forecast(0, 0.0, 0.0, listOf(h(0), h(H, temp = 20.0)))
        org.junit.Assert.assertEquals(20.0, W.at(f, H + 10 * 60_000)!!.temp, 0.0)
        org.junit.Assert.assertNull(W.at(f, 5 * H))
        org.junit.Assert.assertEquals("−3 °C · couvert · vent 8 km/h · pluie 1,5 mm", W.line(h(0, temp = -3.0, mm = 1.5, code = 3)))
    }

    @org.junit.Test fun conseils() {
        val calme = app.monivie.geo.Weather.Forecast(0, 0.0, 0.0, (0..5).map { h(it * H) })
        org.junit.Assert.assertTrue(W.advice(calme, 0).isEmpty())
        val f = app.monivie.geo.Weather.Forecast(0, 0.0, 0.0, listOf(h(0), h(H, rain = 70), h(2 * H, gust = 65.0), h(3 * H, temp = 33.0, uv = 8.0)))
        val a = W.advice(f, 0)
        org.junit.Assert.assertTrue(a.any { it.startsWith("Pluie probable") })
        org.junit.Assert.assertTrue(a.any { it.startsWith("Rafales jusqu'à 65") })
        org.junit.Assert.assertTrue(a.any { it.startsWith("Chaleur") })
        org.junit.Assert.assertTrue(a.any { it.startsWith("UV forts (indice 8)") })
        val orage = app.monivie.geo.Weather.Forecast(0, 0.0, 0.0, listOf(h(H, code = 95, rain = 90)))
        org.junit.Assert.assertEquals(1, W.advice(orage, 0).size)
        org.junit.Assert.assertTrue(W.advice(app.monivie.geo.Weather.Forecast(0, 0.0, 0.0, listOf(h(H, temp = -2.0))), 0).single().startsWith("Gel"))
    }

    @org.junit.Test fun meilleurCreneau() {
        val f = app.monivie.geo.Weather.Forecast(0, 0.0, 0.0,
            listOf(h(0, rain = 80), h(H, temp = 31.0), h(2 * H, temp = 16.0), h(3 * H, temp = 17.0, gust = 70.0), h(20 * H)),
            sun = listOf(0L to 10 * H))
        org.junit.Assert.assertEquals(2 * H, W.bestSlot(f, 0)!!.t)
    }
}

class RunDynamicsTest {
    /** Course plein nord à [v] m/s et [cad] pas/min, un point par seconde. */
    private fun run(n: Int, v: (Int) -> Double, cad: (Int) -> Double): List<app.monivie.geo.GeoPoint> {
        var lat = 45.0
        return (0..n).map { i -> if (i > 0) lat += v(i) / 111_195.0; app.monivie.geo.GeoPoint(lat, 5.0, t = i * 1000L, cad = cad(i)) }
    }

    @org.junit.Test fun foulee() {
        val r = app.monivie.geo.RunDynamics.of(run(600, { 3.0 }, { 180.0 }))!!
        org.junit.Assert.assertEquals(1.0, r.stride, 0.01)            // 3 m/s à 3 pas/s
        org.junit.Assert.assertEquals(180.0, r.cadence, 0.5)
        org.junit.Assert.assertEquals(1, r.kms.size)
        org.junit.Assert.assertTrue(r.advice.first().startsWith("Bonne cadence"))
    }

    @org.junit.Test fun pausesEtMarcheIgnorees() {
        val r = app.monivie.geo.RunDynamics.of(run(300, { i -> if (i in 100..200) 1.0 else 3.0 }, { 170.0 }))!!
        org.junit.Assert.assertEquals(3.0 / (170.0 / 60), r.stride, 0.01)
        org.junit.Assert.assertNull(app.monivie.geo.RunDynamics.of(run(30, { 3.0 }, { 170.0 })))
        org.junit.Assert.assertNull(app.monivie.geo.RunDynamics.of(run(300, { 3.0 }, { 0.0 })))
    }

    @org.junit.Test fun fatigue() {
        // 6 km : la foulée passe de 1,1 m à 0,95 m, cadence stable et basse
        val pts = run(2200, { i -> if (i < 1100) 2.75 else 2.375 }, { 150.0 })
        val r = app.monivie.geo.RunDynamics.of(pts)!!
        org.junit.Assert.assertTrue(r.kms.size >= 5)
        org.junit.Assert.assertTrue(r.advice.any { it.startsWith("Cadence plutôt basse") })
        org.junit.Assert.assertTrue(r.advice.any { it.startsWith("Votre foulée raccourcit") })
    }
}

class TechniqueTest {
    private val T = app.monivie.geo.Technique

    @org.junit.Test fun chaqueExerciceASaFiche() {
        (app.monivie.geo.Logbook.STREET_EXERCISES + app.monivie.geo.Logbook.GYM_EXERCISES).forEach { e ->
            val s = T.of(e.name)
            org.junit.Assert.assertNotNull(e.name, s)
            org.junit.Assert.assertTrue(e.name, s!!.cues.size >= 2 && s.mistakes.isNotEmpty() && s.easier.isNotBlank() && s.harder.isNotBlank())
        }
        org.junit.Assert.assertNull(T.of("Exercice inventé"))
    }

    @org.junit.Test fun animationAllerRetour() {
        val s = T.of("Pompes")!!
        org.junit.Assert.assertEquals(s.a, T.at(s, 0))
        org.junit.Assert.assertEquals(s.b, T.at(s, 1300))          // pause en position basse
        org.junit.Assert.assertEquals(s.a, T.at(s, 2400))          // cycle complet
        val mid = T.at(s, 780)!!                                    // à mi-chemin de la descente
        org.junit.Assert.assertTrue(mid.shoulder.y > s.a!!.shoulder.y && mid.shoulder.y < s.b!!.shoulder.y)
        val mu = T.of("Muscle-up")!!
        org.junit.Assert.assertEquals(mu.c, T.at(mu, 2000))         // au-dessus de la barre
        org.junit.Assert.assertEquals(mu.a, T.at(mu, 3600))
    }

    @org.junit.Test fun silhouettesDansLeCadre() {
        T.SHEETS.forEach { s ->
            org.junit.Assert.assertNotNull(s.name + " sans dessin", s.a)
            listOfNotNull(s.a, s.b, s.c).forEach { p ->
                listOf(p.head, p.shoulder, p.elbow, p.hip, p.knee, p.foot, p.elbow2, p.knee2, p.foot2).forEach {
                    org.junit.Assert.assertTrue(s.name, it.x in 0f..1f && it.y in -0.05f..1f)
                }
            }
        }
    }
}

class TurnDetectorTest {
    /** Nage simulée : cap 0° puis 180° à chaque longueur de [lapS] s, avec le roulis de la nage (±40°). */
    private fun swim(laps: Int, lapS: Double, wobble: Double = 40.0, hz: Int = 16): List<Long> {
        val d = app.monivie.geo.TurnDetector(app.monivie.geo.TurnDetector.minLap(25))
        val out = mutableListOf<Long>()
        val n = (laps * lapS * hz).toInt()
        for (i in 0..n) {
            val t = (i * 1000L) / hz
            val lap = (t / (lapS * 1000)).toInt()
            val base = if (lap % 2 == 0) 10.0 else 190.0
            val h = base + wobble * kotlin.math.sin(t / 1000.0 * 2 * Math.PI / 1.2)   // un mouvement de bras toutes les 1,2 s
            d.feed(t, h)?.let { out += it }
        }
        return out
    }

    @org.junit.Test fun compteLesDemiTours() {
        val laps = swim(8, 25.0)
        org.junit.Assert.assertEquals(7, laps.size)                       // 8 longueurs = 7 virages (la dernière se finit au mur)
        laps.forEachIndexed { i, t -> org.junit.Assert.assertEquals((i + 1) * 25_000.0, t.toDouble(), 3000.0) }
    }

    @org.junit.Test fun ignoreLesFaussesAlertes() {
        // Roulis très fort mais sans demi-tour : rien
        org.junit.Assert.assertTrue(swim(1, 120.0, wobble = 70.0).isEmpty())
        val d = app.monivie.geo.TurnDetector(app.monivie.geo.TurnDetector.minLap(25))
        // Un demi-tour bref (1 s) puis retour : pas une longueur
        for (i in 0..400) { val t = i * 100L; d.feed(t, if (t in 20_000..21_000) 180.0 else 0.0).let { org.junit.Assert.assertNull(it) } }
    }

    @org.junit.Test fun angles() {
        org.junit.Assert.assertEquals(20.0, app.monivie.geo.TurnDetector.diff(350.0, 10.0), 1e-9)
        org.junit.Assert.assertEquals(180.0, app.monivie.geo.TurnDetector.diff(-90.0, 90.0), 1e-9)
        org.junit.Assert.assertEquals(10_000L, app.monivie.geo.TurnDetector.minLap(25))
    }
}

class TopoTest {
    private fun pl(id: String, lat: Double, tags: Map<String, String>, name: String? = null) =
        app.monivie.geo.Place(id, app.monivie.geo.PlaceKind.CLIMB, lat, 5.0, name, tags)

    @org.junit.Test fun voiesDuSite() {
        val site = pl("node:1", 45.0, mapOf("climbing" to "crag"), "Falaise")
        val all = listOf(site,
            pl("node:2", 45.0005, mapOf("climbing" to "route_bottom", "climbing:grade:french" to "6b", "climbing:length" to "25", "climbing:bolts" to "10"), "Pilier"),
            pl("node:3", 45.0006, mapOf("climbing" to "route_bottom", "climbing:grade:french" to "5c"), "Dalle"),
            pl("node:4", 45.0006, mapOf("climbing" to "route_bottom", "climbing:grade:french" to "5c"), "Dalle"),      // doublon
            pl("node:5", 45.0007, mapOf("climbing" to "route", "climbing:grade:uiaa" to "VI"), null),
            pl("node:6", 45.0100, mapOf("climbing" to "route_bottom", "climbing:grade:french" to "4a"), "Trop loin"),
            pl("node:7", 45.0002, mapOf("climbing" to "route_top"), "Relais"))
        val r = app.monivie.geo.Topo.routesNear(site, all)
        org.junit.Assert.assertEquals(listOf("Dalle", "Pilier", "Voie sans nom"), r.map { it.name })
        org.junit.Assert.assertEquals("VI (UIAA)", r[2].grade)
        org.junit.Assert.assertEquals("25", r[1].lengthM)
        org.junit.Assert.assertTrue(app.monivie.geo.Topo.isSite(site))
        org.junit.Assert.assertFalse(app.monivie.geo.Topo.isSite(all[1]))
    }
}

class TutorialTest {
    @org.junit.Test fun etapesCompletes() {
        val t = app.monivie.geo.Tutorial
        org.junit.Assert.assertTrue(t.STEPS.size >= 8)
        t.STEPS.forEach { s ->
            org.junit.Assert.assertTrue(s.title, s.what.isNotBlank() && s.how.isNotEmpty())
            s.tab?.let { n -> org.junit.Assert.assertNotNull(n, app.monivie.ui.Tab.entries.firstOrNull { it.name == n }) }
        }
        org.junit.Assert.assertEquals(t.WORDS.size, t.WORDS.map { it.first }.toSet().size)
    }
}
