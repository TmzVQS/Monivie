package app.monivie

import app.monivie.data.BloodPressure
import app.monivie.data.Fmt
import app.monivie.data.Kind
import app.monivie.data.Metric
import app.monivie.data.Plausible
import app.monivie.data.Sample
import app.monivie.data.WeekSentence
import app.monivie.data.WeekSummary
import app.monivie.data.WeekWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.random.Random

class WeekSummaryTest {

    private val paris = ZoneId.of("Europe/Paris")
    /** Jeudi ; la semaine terminée est celle du lundi 14 au dimanche 20 décembre 2026. */
    private val today = LocalDate.of(2026, 12, 24)
    private val monday = LocalDate.of(2026, 12, 14)

    private class Data(val zone: ZoneId) : WeekWriter.Source {
        val daily = mutableMapOf<Metric, MutableMap<LocalDate, Pair<Double, String>>>()
        val points = mutableListOf<Sample>()
        fun put(m: Metric, d: LocalDate, v: Double, origin: String = "withings") { daily.getOrPut(m) { mutableMapOf() }[d] = v to origin }
        fun bp(d: LocalDate, sys: Double, dia: Double, at: LocalTime = LocalTime.of(8, 0), src: String = "withings") {
            val t = d.atTime(at).atZone(zone).toInstant().toEpochMilli()
            points += Sample(Metric.SYSTOLIC, t, sys, src); points += Sample(Metric.DIASTOLIC, t, dia, src)
        }
        fun day(s: Sample): LocalDate = Instant.ofEpochMilli(s.time).atZone(zone).toLocalDate()
        override fun series(metric: Metric, from: LocalDate, to: LocalDate) = daily[metric].orEmpty().filterKeys { it in from..to }.mapValues { it.value.first }
        override fun origins(metric: Metric, from: LocalDate, to: LocalDate) = daily[metric].orEmpty().filterKeys { it in from..to }.mapValues { it.value.second }
        override fun samples(metric: Metric, from: LocalDate, to: LocalDate) = points.filter { it.metric == metric && day(it) in from..to }
    }

    private fun data(build: Data.() -> Unit) = Data(paris).apply(build)
    private fun Data.write(day: LocalDate = monday, now: LocalDate = today, hidden: Set<Metric> = emptySet()) = WeekWriter.write(this, day, now, hidden, zone)
    /** 30 jours d'habitude avant [start], légèrement variables autour de [v]. */
    private fun Data.habit(m: Metric, v: Double, spread: Double, start: LocalDate = monday, origin: String = "withings") {
        for (i in 1..30) put(m, start.minusDays(i.toLong()), v + spread * ((i % 3) - 1), origin)
    }
    private fun Data.week(m: Metric, vararg v: Double, start: LocalDate = monday, origin: String = "withings") = v.forEachIndexed { i, x -> put(m, start.plusDays(i.toLong()), x, origin) }
    private fun WeekSummary.texts() = sentences.map { it.text }
    private fun WeekSummary.of(m: Metric) = sentences.single { it.metric == m }

    // ------------------------------------------------------------------ Phrases

    @Test fun shorterSleepIsSaidWithItsFigures() {
        val s = data { habit(Metric.SLEEP_TOTAL, 435.0, 15.0); week(Metric.SLEEP_TOTAL, *DoubleArray(7) { 410.0 }) }.write().of(Metric.SLEEP_TOTAL)
        assertEquals("Vous avez dormi 6 h 50 par nuit en moyenne, 25 min de moins que d'habitude.", s.text)
        assertEquals("Moyenne 6 h 50 · d'habitude 7 h 15 · 7 nuits mesurées", s.figures)
        assertEquals(WeekSentence.Tone.CHANGE, s.tone)
    }

    @Test fun perfectWeekWithEverything() {
        val w = data {
            habit(Metric.SLEEP_TOTAL, 435.0, 15.0); week(Metric.SLEEP_TOTAL, *DoubleArray(7) { 410.0 })
            habit(Metric.HR_RESTING, 58.0, 1.0); week(Metric.HR_RESTING, *DoubleArray(7) { 58.0 })
            habit(Metric.HRV, 45.0, 3.0); week(Metric.HRV, *DoubleArray(7) { 46.0 })
            habit(Metric.STEPS, 8000.0, 500.0); week(Metric.STEPS, 8000.0, 12900.0, 8100.0, 8200.0, 7900.0, 8000.0, 8000.0)
            habit(Metric.WEIGHT, 72.4, 0.2); week(Metric.WEIGHT, 72.4, 72.5, 72.3)
            habit(Metric.ENERGY_IN, 2100.0, 100.0); week(Metric.ENERGY_IN, *DoubleArray(7) { 2104.0 })
            for (i in -30L..6L) bp(monday.plusDays(i), 122.0, 78.0)
        }.write()
        assertEquals(listOf(
            "Vous avez dormi 6 h 50 par nuit en moyenne, 25 min de moins que d'habitude.",
            "Votre fréquence cardiaque au repos et votre variabilité cardiaque (VFC) sont stables, à 58 bpm et 46 ms en moyenne.",
            "Votre tension est stable, à 122/78 mmHg en moyenne.",
            "Vous avez fait 8 729 pas par jour en moyenne, à peu près comme d'habitude ; la journée la plus active a été mardi.",
            "Votre poids est stable, à 72,4 kg en moyenne.",
            "Vos repas enregistrés ont apporté 2 100 kcal par jour en moyenne, à peu près comme d'habitude.",
        ), w.texts())
        assertTrue(w.notes.toString(), w.notes.isEmpty())
        assertTrue(w.sentences[3].figures.endsWith("mardi : 12 900 pas"))
        assertEquals("Semaine du 14 au 20 décembre 2026", w.title)
        val share = w.shareText()
        w.sentences.forEach { assertTrue(it.text in share && it.figures in share) }
        assertTrue("Ce n'est pas un avis médical." in share && WeekSummary.HABIT in share)
    }

    @Test fun mostActiveDayHasItsOwnSentenceWhenThereIsRoom() {
        val w = data { habit(Metric.STEPS, 8000.0, 500.0); week(Metric.STEPS, 8000.0, 12900.0, 8100.0, 8200.0) }.write()
        assertTrue("Mardi a été votre journée la plus active." in w.texts())
        assertTrue(w.sentences.any { it.figures == "Mardi 15 décembre : 12 900 pas" })
    }

    @Test fun tiedMostActiveDaysAreNotNamed() {
        val w = data { habit(Metric.STEPS, 8000.0, 500.0); week(Metric.STEPS, 9000.0, 9000.0, 8100.0, 8200.0) }.write()
        assertFalse(w.texts().any { "la plus active" in it })
    }

    @Test fun heartUpAndDown() {
        val up = data { habit(Metric.HR_RESTING, 58.0, 1.0); week(Metric.HR_RESTING, *DoubleArray(7) { 63.0 }) }.write().of(Metric.HR_RESTING)
        assertEquals("Votre fréquence cardiaque au repos a été de 63 bpm en moyenne, 5 bpm de plus que d'habitude.", up.text)
        val down = data { habit(Metric.HRV, 50.0, 2.0); week(Metric.HRV, *DoubleArray(7) { 40.0 }) }.write().of(Metric.HRV)
        assertEquals("Votre variabilité cardiaque (VFC) a été de 40 ms en moyenne, 10 ms de moins que d'habitude.", down.text)
    }

    @Test fun nightHeartRateAndAppleHrvStandInWhenAlone() {
        val w = data {
            habit(Metric.SLEEP_HR, 55.0, 1.0); week(Metric.SLEEP_HR, *DoubleArray(7) { 60.0 })
            habit(Metric.HRV_SDNN, 50.0, 1.0); week(Metric.HRV_SDNN, *DoubleArray(7) { 40.0 })
        }.write()
        assertTrue(w.texts().any { "fréquence cardiaque nocturne a été de 60 bpm" in it })
        assertTrue(w.texts().any { "variabilité cardiaque (SDNN) a été de 40 ms" in it })
    }

    @Test fun weightStaysNeutral() {
        val s = data { habit(Metric.WEIGHT, 73.2, 0.2); week(Metric.WEIGHT, 72.4, 72.4, 72.4) }.write().of(Metric.WEIGHT)
        assertEquals("Votre poids a été de 72,4 kg en moyenne, 0,8 kg de moins que d'habitude.", s.text)
    }

    @Test fun changesComeBeforeTheRest() {
        val w = data {
            habit(Metric.SLEEP_TOTAL, 435.0, 15.0); week(Metric.SLEEP_TOTAL, *DoubleArray(7) { 435.0 })
            habit(Metric.WEIGHT, 73.2, 0.2); week(Metric.WEIGHT, 72.0, 72.0, 72.0)
        }.write()
        assertEquals(listOf(Metric.WEIGHT, Metric.SLEEP_TOTAL), w.sentences.map { it.metric })
    }

    // ------------------------------------------------------------------ Honnêteté

    @Test fun noDataAtAll() {
        val w = data { }.write()
        assertTrue(w.sentences.isEmpty())
        assertEquals(listOf("Aucune mesure à résumer cette semaine-là."), w.notes)
        assertFalse(w.compares)
        assertEquals("Pas encore de mesure à résumer cette semaine.", data { }.write(today).notes.single())
    }

    @Test fun singleDay() {
        val w = data {
            for (m in listOf(Metric.SLEEP_TOTAL, Metric.HR_RESTING, Metric.STEPS, Metric.WEIGHT, Metric.ENERGY_IN)) habit(m, if (m == Metric.WEIGHT) 72.0 else if (m == Metric.HR_RESTING) 60.0 else 440.0, 1.0)
            week(Metric.SLEEP_TOTAL, 410.0); week(Metric.HR_RESTING, 70.0); week(Metric.STEPS, 8432.0); week(Metric.WEIGHT, 72.4); week(Metric.ENERGY_IN, 2004.0)
            bp(monday, 125.0, 80.0)
        }.write()
        assertEquals(setOf("Une seule nuit mesurée : 6 h 50 de sommeil.", "Un seul jour de fréquence cardiaque au repos : 70 bpm.",
            "Une seule mesure de tension : 125/80 mmHg.", "Un seul jour de pas mesuré : 8 432 pas.", "Un seul jour de pesée : 72,4 kg.",
            "Un seul jour de repas enregistré : 2 000 kcal."), w.texts().toSet())
        assertFalse(w.compares)
    }

    @Test fun fewNightsAreNotCompared() {
        val w = data { habit(Metric.SLEEP_TOTAL, 435.0, 5.0); week(Metric.SLEEP_TOTAL, 300.0, 310.0) }.write()
        assertEquals("Vous avez dormi 5 h 05 par nuit en moyenne, mais sur 2 nuits mesurées seulement.", w.texts().single())
        assertEquals("Moyenne 5 h 05 · 2 nuits mesurées", w.sentences.single().figures)
        assertTrue(w.notes.any { "le résumé est court" in it })
    }

    @Test fun noHabitYet() {
        val w = data { week(Metric.SLEEP_TOTAL, *DoubleArray(7) { 410.0 }) }.write()
        assertEquals("Vous avez dormi 6 h 50 par nuit en moyenne.", w.texts().single())
        assertTrue(w.notes.any { it.startsWith("Trop peu de mesures dans les 30 jours d'avant pour comparer : sommeil") })
    }

    @Test fun largeUsualVariationIsNotAChange() {
        val s = data { habit(Metric.SLEEP_TOTAL, 420.0, 120.0); week(Metric.SLEEP_TOTAL, *DoubleArray(7) { 380.0 }) }.write().of(Metric.SLEEP_TOTAL)
        assertTrue(s.text, s.text.endsWith("sans écart net avec vos habitudes."))
    }

    @Test fun oneShortNightDoesNotMakeATrend() {
        val s = data { habit(Metric.SLEEP_TOTAL, 420.0, 10.0); week(Metric.SLEEP_TOTAL, 420.0, 420.0, 420.0, 420.0, 420.0, 420.0, 120.0) }.write().of(Metric.SLEEP_TOTAL)
        assertTrue(s.text, "sans écart net" in s.text)
    }

    @Test fun runningWeekIsNeverCompared() {
        val start = LocalDate.of(2026, 12, 21)
        val w = data {
            habit(Metric.SLEEP_TOTAL, 435.0, 5.0, start); week(Metric.SLEEP_TOTAL, 300.0, 300.0, 300.0, 300.0, start = start)
            habit(Metric.STEPS, 8000.0, 100.0, start); week(Metric.STEPS, 3000.0, 3200.0, 3100.0, 50.0, start = start)
        }.write(today)
        assertTrue(w.inProgress)
        assertEquals("Vous avez dormi 5 h 00 par nuit en moyenne.", w.of(Metric.SLEEP_TOTAL).text)
        // Aujourd'hui (50 pas, la journée n'est pas finie) n'est pas compté
        assertEquals("Vous avez fait 3 100 pas par jour en moyenne.", w.of(Metric.STEPS).text)
        assertFalse(w.compares)
        assertTrue(w.notes.first().startsWith("Semaine en cours"))
        assertFalse(w.texts().any { "habitude" in it })
    }

    @Test fun sundayIsStillTheRunningWeek() {
        val d = data { week(Metric.SLEEP_TOTAL, *DoubleArray(7) { 410.0 }) }
        assertTrue(d.write(monday, now = monday.plusDays(6)).inProgress)
        assertFalse(d.write(monday, now = monday.plusDays(7)).inProgress)
    }

    @Test fun mondayMorningHasNoStepsYet() {
        val w = data { week(Metric.STEPS, 12.0) }.write(monday, now = monday)
        assertTrue(w.sentences.isEmpty())
    }

    @Test fun anotherDeviceIsNotCompared() {
        val w = data { habit(Metric.STEPS, 5000.0, 100.0, origin = "hc:telephone"); week(Metric.STEPS, *DoubleArray(7) { 9000.0 + it }, origin = "hc:montre+hc:telephone") }.write()
        assertTrue(w.texts().any { it == "Vous avez fait 9 003 pas par jour en moyenne." })
        assertTrue(w.notes.any { "autre appareil" in it && it.endsWith("pas.") })
    }

    @Test fun impossibleValuesAreLeftOutAndSaid() {
        val w = data {
            habit(Metric.HR_RESTING, 58.0, 1.0); week(Metric.HR_RESTING, 58.0, 58.0, 900.0, 58.0, 58.0)
            habit(Metric.SLEEP_TOTAL, 420.0, 5.0); week(Metric.SLEEP_TOTAL, 420.0, 420.0, 3000.0, 0.0, 420.0, 420.0)
        }.write()
        assertTrue("à 58 bpm" in w.of(Metric.HR_RESTING).text)
        assertTrue(w.of(Metric.SLEEP_TOTAL).figures.endsWith("4 nuits mesurées")) // 0 = pas mesuré
        assertEquals("Valeurs impossibles non comptées : sommeil (1), fréquence cardiaque au repos (1).", w.notes.single { "impossibles" in it })
    }

    @Test fun someoneElseOnTheScale() {
        val w = data { habit(Metric.WEIGHT, 72.0, 0.2); week(Metric.WEIGHT, 72.0, 95.0, 72.1) }.write()
        assertTrue(w.of(Metric.WEIGHT).text.startsWith("Votre poids est stable, à 72,1 kg"))
        assertTrue("Pesée très éloignée des autres, non comptée : 95,0 kg (mardi)." in w.notes)
        // Une seule pesée, et c'est celle d'un autre : rien n'est écrit sur le poids
        val alone = data { habit(Metric.WEIGHT, 72.0, 0.2); week(Metric.WEIGHT, 95.0) }.write()
        assertTrue(alone.sentences.isEmpty())
    }

    @Test fun hiddenMetricsAreNotWritten() {
        val d = data { habit(Metric.WEIGHT, 72.0, 0.2); week(Metric.WEIGHT, 71.0, 71.0, 71.0); for (i in 0L..4L) bp(monday.plusDays(i), 120.0, 75.0) }
        assertTrue(d.write(hidden = setOf(Metric.WEIGHT, Metric.SYSTOLIC)).sentences.isEmpty())
    }

    // ------------------------------------------------------------------ Tension et alertes

    @Test fun pressureAboveHomeThreshold() {
        val s = data { for (i in 0L..3L) bp(monday.plusDays(i), 142.0, 84.0) }.write().sentences.single()
        assertEquals(WeekSentence.Tone.ALERT, s.tone)
        assertEquals("Votre tension a été de 142/84 mmHg en moyenne, au-dessus du repère pour une mesure à la maison (135/85 mmHg) : parlez-en à un médecin.", s.text)
        assertEquals("Moyenne 142/84 mmHg · 4 mesures", s.figures)
    }

    @Test fun oneHighReadingIsNotAConclusion() {
        val s = data { bp(monday, 142.0, 88.0) }.write().sentences.single()
        assertEquals("Une seule mesure de tension : 142/88 mmHg, au-dessus du repère pour une mesure à la maison (135/85 mmHg), mais c'est trop peu de mesures pour conclure.", s.text)
        // Dit parmi les premières phrases, même quand la semaine est bien remplie
        assertEquals(WeekSentence.Tone.CHANGE, s.tone)
    }

    @Test fun veryHighReadingComesFirstEvenHiddenOrRunning() {
        val d = data { habit(Metric.SLEEP_TOTAL, 435.0, 5.0); week(Metric.SLEEP_TOTAL, *DoubleArray(7) { 300.0 }); bp(monday.plusDays(1), 185.0, 112.0); bp(monday.plusDays(2), 120.0, 80.0) }
        val w = d.write(hidden = setOf(Metric.SYSTOLIC))
        assertTrue(w.texts().first().startsWith("Une mesure de tension a atteint 185/112 mmHg mardi"))
        assertEquals(1, w.sentences.count { it.metric == Metric.SYSTOLIC })
        assertEquals(WeekSentence.Tone.ALERT, d.write(now = monday.plusDays(3)).sentences.first().tone)
    }

    @Test fun pressureChanges() {
        val top = data { for (i in 1L..30L) bp(monday.minusDays(i), 118.0, 75.0); for (i in 0L..5L) bp(monday.plusDays(i), 128.0, 76.0) }.write().sentences.single()
        assertEquals("Votre tension a été de 128/76 mmHg en moyenne, soit 10 mmHg de plus que d'habitude pour le chiffre du haut.", top.text)
        assertEquals("Moyenne 128/76 mmHg · d'habitude 118/75 mmHg · 6 mesures", top.figures)
        val low = data { for (i in 1L..30L) bp(monday.minusDays(i), 118.0, 80.0); for (i in 0L..5L) bp(monday.plusDays(i), 118.0, 72.0) }.write().sentences.single()
        assertTrue(low.text.endsWith("soit 8 mmHg de moins que d'habitude pour le chiffre du bas."))
    }

    @Test fun otherAlertsUseTheAppThresholds() {
        val w = data {
            week(Metric.SPO2, 92.0, 93.0, 92.5); week(Metric.AHI, 18.0, 20.0, 16.0); week(Metric.ECG_AFIB, 1.0); week(Metric.ALERT_IRREGULAR, 1.0, 2.0)
            points += Sample(Metric.BODY_TEMP, monday.plusDays(2).atTime(21, 0).atZone(paris).toInstant().toEpochMilli(), 38.6, "manuel")
        }.write()
        assertEquals(5, w.sentences.size)
        assertTrue(w.sentences.all { it.tone == WeekSentence.Tone.ALERT && "médecin" in it.text })
        assertTrue(w.texts().any { it.startsWith("Un électrocardiogramme a été classé") })
        assertTrue(w.texts().any { it.startsWith("3 alertes de rythme cardiaque irrégulier ont été enregistrées") })
        assertTrue(w.texts().any { "38,6 °C mercredi" in it })
        val fine = data { week(Metric.SPO2, 94.0, 96.0, 97.0); week(Metric.AHI, 14.0, 14.0, 14.0) }.write()
        assertTrue(fine.sentences.isEmpty())
    }

    @Test fun bloodPressureClassesMatchTheReport() {
        assertEquals(listOf("Optimale", "Normale", "Normale haute", "HTA grade 1", "HTA grade 2", "HTA grade 3", "HTA grade 3"),
            listOf(110.0 to 70.0, 121.0 to 70.0, 131.0 to 70.0, 141.0 to 70.0, 161.0 to 70.0, 181.0 to 70.0, 120.0 to 110.0).map { BloodPressure.classify(it.first, it.second) })
    }

    // ------------------------------------------------------------------ Calendrier

    @Test fun yearChange() {
        val start = LocalDate.of(2026, 12, 28)
        val w = data { habit(Metric.SLEEP_TOTAL, 435.0, 5.0, start); week(Metric.SLEEP_TOTAL, *DoubleArray(7) { 410.0 }, start = start) }
            .write(LocalDate.of(2027, 1, 2), now = LocalDate.of(2027, 1, 6))
        assertEquals("Semaine du 28 décembre 2026 au 3 janvier 2027", w.title)
        assertTrue(w.sentences.single().figures.endsWith("7 nuits mesurées"))
        assertEquals("Semaine du 30 novembre au 6 décembre 2026", data { }.write(LocalDate.of(2026, 12, 1)).title)
        assertEquals("Semaine du 1er au 7 juin 2026", data { }.write(LocalDate.of(2026, 6, 3)).title)
    }

    @Test fun clockChanges() {
        // Dimanche 25 octobre 2026 (25 h) et dimanche 29 mars 2026 (23 h) : la prise de 23 h 30 reste dans la semaine, celle de lundi 0 h 10 dans la suivante
        for (sunday in listOf(LocalDate.of(2026, 10, 25), LocalDate.of(2026, 3, 29))) {
            val d = data {
                bp(sunday, 120.0, 80.0, LocalTime.of(23, 30)); bp(sunday, 122.0, 80.0, LocalTime.of(0, 5)); bp(sunday.minusDays(1), 124.0, 80.0)
                bp(sunday.plusDays(1), 150.0, 95.0, LocalTime.of(0, 10))
            }
            assertEquals("Moyenne 122/80 mmHg · 3 mesures", d.write(sunday).sentences.single().figures)
            assertEquals("150/95 mmHg · 1 mesure", d.write(sunday.plusDays(1)).sentences.single().figures)
        }
    }

    // ------------------------------------------------------------------ Semaines au hasard

    private val everyDay = listOf(Metric.SLEEP_TOTAL, Metric.HR_RESTING, Metric.SLEEP_HR, Metric.HRV, Metric.HRV_SDNN, Metric.STEPS, Metric.ACTIVE_MIN, Metric.ACTIVE_KCAL, Metric.WEIGHT, Metric.ENERGY_IN)
    private val centre = mapOf(Metric.SLEEP_TOTAL to 420.0, Metric.HR_RESTING to 60.0, Metric.SLEEP_HR to 57.0, Metric.HRV to 48.0, Metric.HRV_SDNN to 52.0,
        Metric.STEPS to 7500.0, Metric.ACTIVE_MIN to 40.0, Metric.ACTIVE_KCAL to 420.0, Metric.WEIGHT to 74.0, Metric.ENERGY_IN to 2100.0)

    private fun random(r: Random, start: LocalDate) = data {
        for (m in everyDay) {
            if (r.nextInt(4) == 0) continue
            val c = centre[m]!! * r.nextDouble(0.7, 1.3)
            val spread = c * r.nextDouble(0.0, if (m == Metric.WEIGHT) 0.02 else 0.3)
            val shift = if (r.nextBoolean()) 0.0 else c * r.nextDouble(-0.2, 0.2) * (if (m == Metric.WEIGHT) 0.2 else 1.0)
            val density = r.nextDouble()
            val change = r.nextInt(8) == 0
            for (i in -32L..8L) {
                if (r.nextDouble() > density) continue
                val v = when (r.nextInt(40)) { 0 -> 0.0; 1 -> 1e6; else -> c + r.nextDouble(-spread, spread + 1e-9) + if (i >= 0) shift else 0.0 }
                put(m, start.plusDays(i), v, if (change && i >= 0) "hc:autre" else "withings")
            }
        }
        if (r.nextBoolean()) {
            val s = r.nextDouble(105.0, 150.0); val d = r.nextDouble(65.0, 95.0)
            for (i in -32L..8L) if (r.nextInt(3) == 0) bp(start.plusDays(i), Math.round(s + r.nextDouble(-15.0, 15.0)).toDouble(), Math.round(d + r.nextDouble(-8.0, 8.0)).toDouble(), LocalTime.of(r.nextInt(24), 0))
            if (r.nextInt(6) == 0) bp(start.plusDays(r.nextLong(7)), 190.0, 100.0, LocalTime.of(12, 30))
        }
        if (r.nextInt(4) == 0) for (i in 0L..6L) put(Metric.SPO2, start.plusDays(i), r.nextDouble(90.0, 98.0))
        if (r.nextInt(4) == 0) for (i in 0L..6L) put(Metric.AHI, start.plusDays(i), r.nextDouble(0.0, 35.0))
        if (r.nextInt(9) == 0) put(Metric.ECG_AFIB, start.plusDays(1), r.nextInt(1, 4).toDouble())
    }

    /** Affichage recalculé ici, sans passer par le code testé. */
    private fun shown(m: Metric, v: Double): Double = when (m) {
        Metric.WEIGHT -> Math.round(v * 10) / 10.0
        Metric.ENERGY_IN, Metric.ACTIVE_KCAL -> Math.round(v / 10) * 10.0
        else -> Math.round(v).toDouble()
    }
    private fun text(m: Metric, v: Double): String = when (m) {
        Metric.SLEEP_TOTAL -> { val t = Math.round(v); if (t < 60) "$t min" else "${t / 60} h ${"%02d".format(t % 60)}" }
        Metric.WEIGHT -> "%.1f".format(java.util.Locale.FRANCE, v) + " kg"
        else -> { val n = Math.round(v).toString().reversed().chunked(3).joinToString(" ").reversed(); if (m == Metric.STEPS) n else "$n ${m.unit}" }
    }

    @Test fun thousandsOfRandomWeeksOnlySayWhatTheDataSays() {
        val r = Random(20261224)
        var changes = 0; var stable = 0; var alerts = 0; var checked = 0; var total = 0
        repeat(6000) { k ->
            val start = LocalDate.of(2024, 1, 1).plusWeeks(r.nextLong(200))
            val now = if (r.nextInt(4) == 0) start.plusDays(r.nextLong(7)) else start.plusDays(7 + r.nextLong(20))
            val d = random(r, start)
            val w = d.write(start.plusDays(r.nextLong(7)), now)
            val ctx = "semaine $k : $w"
            total += w.sentences.size
            assertTrue(ctx, w.sentences.size <= 6 && w.start == start && w.inProgress == (now < start.plusDays(7)))
            assertEquals(ctx, w.sentences.map { it.tone }.sorted(), w.sentences.map { it.tone })
            // Une seule phrase par mesure (la journée la plus active en plus), donc pas de contradiction possible
            assertTrue(ctx, w.sentences.filter { "journée la plus active." !in it.text }.map { it.metric }.let { it.size == it.toSet().size })
            for (s in w.sentences) {
                val t = s.text
                assertTrue(ctx, t.endsWith(".") && t.first().isUpperCase() || t.first().isDigit())
                assertFalse(ctx, "  " in t || "NaN" in t || "null" in t || " ," in t || ".." in t)
                assertFalse(ctx, Regex("(^|\\D)1 (nuits|jours|mesures|électro\\w+s|alertes)").containsMatchIn(t + " " + s.figures))
                assertFalse(ctx, Regex("(^| )([2-9]|\\d\\d) (nuit|jour|mesure)( |$)").containsMatchIn(t + " " + s.figures))
                val says = listOf("de plus que", "de moins que", "stable", "comme d'habitude", "sans écart net").count { it in t }
                assertTrue(ctx, says <= 1)
                if (w.inProgress) assertTrue(ctx, says == 0 && "d'habitude" !in s.figures)
                if (says == 1) assertTrue(ctx, "d'habitude" in s.figures)
                if (s.metric in everyDay) { checkDaily(d, w, s, now, ctx); checked++ }
                if (s.metric == Metric.SYSTOLIC) { checkPressure(d, w, s, now, ctx); checked++ }
                when (s.tone) { WeekSentence.Tone.ALERT -> { alerts++; assertTrue(ctx, "médecin" in t) }; WeekSentence.Tone.CHANGE -> changes++; else -> if ("stable" in t || "comme" in t) stable++ }
            }
        }
        println("6000 semaines : $total phrases, $checked recalculées, $changes hausses ou baisses, $stable stables, $alerts alertes")
        assertTrue(changes > 500 && stable > 500 && alerts > 300)
    }

    /** Valeurs utilisables, relues dans les données brutes. */
    private fun values(d: Data, m: Metric, from: LocalDate, to: LocalDate, now: LocalDate): Map<LocalDate, Double> =
        d.daily[m].orEmpty().filterKeys { it in from..to && (if (m.kind == Kind.TOTAL) it < now else it <= now) }.mapValues { it.value.first }.filterValues { Plausible.ok(m, it) }

    private fun checkDaily(d: Data, w: WeekSummary, s: WeekSentence, now: LocalDate, ctx: String) {
        var left = s.text + " | " + s.figures
        fun take(x: String) { assertTrue("« $x » attendu dans « $left » $ctx", x in left); left = left.replaceFirst(x, "") }
        val metrics = if ("sont stables" in s.text) listOf(s.metric, if ("SDNN" in s.text) Metric.HRV_SDNN else Metric.HRV) else listOf(s.metric)
        for (m in metrics) {
            val week = values(d, m, w.start, w.end, now)
            val top = week.maxByOrNull { it.value }
            if ("la plus active" in s.text) {
                val name = top!!.key.dayOfWeek.getDisplayName(TextStyle.FULL, Fmt.locale)
                assertTrue(ctx, name in s.text.lowercase())
                assertEquals(ctx, 1, week.values.count { shown(m, it) == shown(m, top.value) })
                val v = text(m, shown(m, top.value)) + (if (m == Metric.STEPS) " pas" else "")
                assertTrue(ctx, "$name : $v" in left || "${Fmt.dayLong(top.key)} : $v" in left)
                left = left.replace("$name : $v", "").replace("${Fmt.dayLong(top.key)} : $v", "")
                if ("en moyenne" !in s.text) continue
            }
            val mean = shown(m, week.values.average())
            val habit = values(d, m, w.start.minusDays(30), w.start.minusDays(1), now).values
            if (habit.isNotEmpty() && "d'habitude" in s.figures) {
                val usual = shown(m, habit.average())
                val diff = mean - usual
                if (s.tone == WeekSentence.Tone.CHANGE) {
                    assertTrue(ctx, if (diff > 0) "de plus que d'habitude" in s.text else "de moins que d'habitude" in s.text)
                    take(text(m, abs(diff)) + if (diff > 0) " de plus" else " de moins")
                    // Dépasse la dispersion habituelle, et assez de jours
                    val sd = kotlin.math.sqrt(habit.sumOf { (it - habit.average()) * (it - habit.average()) } / (habit.size - 1))
                    assertTrue(ctx, abs(diff) >= 2 * sd * kotlin.math.sqrt(1.0 / week.size + 1.0 / habit.size) - 1e-9)
                    assertTrue(ctx, habit.size >= 4 && week.size >= 2)
                }
                assertTrue("$m ${habit.average()} $ctx", "d'habitude ${text(m, usual)}" in left); left = left.replace("d'habitude ${text(m, usual)}", "")
            }
            assertTrue(ctx, text(m, mean) in left)
            left = left.replace(Regex("(?<!\\d)" + Regex.escape(text(m, mean))), "")
            // Le nombre de jours : dans les chiffres, et parfois dans la phrase (« sur 2 nuits mesurées seulement »)
            take("· ${week.size} ")
            left = left.replace("mais sur ${week.size} ", "")
        }
        assertFalse("chiffre sans source : « $left » $ctx", left.any { it.isDigit() })
    }

    private fun checkPressure(d: Data, w: WeekSummary, s: WeekSentence, now: LocalDate, ctx: String) {
        fun pairs(a: LocalDate, b: LocalDate) = d.samples(Metric.SYSTOLIC, a, minOf(b, now)).map { x -> x.value to d.points.first { it.metric == Metric.DIASTOLIC && it.time == x.time }.value }.filter { it.first > it.second }
        fun mean(l: List<Pair<Double, Double>>) = Math.round(l.map { it.first }.average()) to Math.round(l.map { it.second }.average())
        val week = pairs(w.start, w.end)
        val (sys, dia) = mean(week)
        assertTrue(ctx, (if (week.size > 1) "Moyenne " else "") + "$sys/$dia mmHg" in s.figures && s.figures.endsWith("${week.size} mesure${if (week.size > 1) "s" else ""}"))
        val high = week.map { it.first }.average() >= 135 || week.map { it.second }.average() >= 85
        val worst = week.any { it.first >= 180 || it.second >= 110 }
        if (worst) assertTrue(ctx, s.tone == WeekSentence.Tone.ALERT && "a atteint" in s.text)
        else if (s.tone == WeekSentence.Tone.ALERT) assertTrue(ctx, high && week.size >= 3)
        else if (high) assertTrue(ctx, "trop peu de mesures" in s.text)
        if (s.tone == WeekSentence.Tone.CHANGE && !high) {
            val (hs, hd) = mean(pairs(w.start.minusDays(30), w.start.minusDays(1)))
            val diff = if ("du haut" in s.text) sys - hs else dia - hd
            assertTrue(ctx, "soit ${abs(diff)} mmHg de ${if (diff > 0) "plus" else "moins"} que" in s.text && "d'habitude $hs/$hd" in s.figures)
        }
    }

    /** Sans vrai changement, le hasard seul ne doit presque jamais faire écrire « de plus » ou « de moins ». */
    @Test fun noiseAloneIsRarelyCalledAChange() {
        val r = java.util.Random(5)
        var said = 0
        repeat(3000) {
            val d = data { for (i in -30L..6L) put(Metric.SLEEP_TOTAL, monday.plusDays(i), 420.0 + 45 * r.nextGaussian()) }
            if (d.write().sentences.any { it.tone == WeekSentence.Tone.CHANGE }) said++
        }
        println("bruit seul : $said annonces sur 3000")
        assertTrue("$said sur 3000", said < 210)
    }
}
