package app.monivie

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.monivie.data.AppleHealthImport
import app.monivie.data.Metric
import app.monivie.data.WorkoutExtra
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** Données de santé ajoutées en 1.7 : mobilité, cœur, cycle, bien-être, détails des séances. */
@RunWith(AndroidJUnit4::class)
class AppleExtrasTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val d = "2026-12-10"
    private fun r(type: String, unit: String, value: String, start: String = "08:00:00", end: String = start, src: String = "Apple Watch") =
        """ <Record type="$type" sourceName="$src" unit="$unit" startDate="$d $start +0100" endDate="$d $end +0100" value="$value"/>"""

    private val xml = """<?xml version="1.0" encoding="UTF-8"?>
<HealthData locale="fr_FR">
${r("HKQuantityTypeIdentifierWalkingSpeed", "km/hr", "4.8")}
${r("HKQuantityTypeIdentifierWalkingSpeed", "km/hr", "5.2", "09:00:00")}
${r("HKQuantityTypeIdentifierWalkingAsymmetryPercentage", "%", "0.04")}
${r("HKQuantityTypeIdentifierAppleWalkingSteadiness", "%", "0.82")}
${r("HKQuantityTypeIdentifierWalkingHeartRateAverage", "count/min", "96")}
${r("HKQuantityTypeIdentifierHeartRateRecoveryOneMinute", "count/min", "28")}
${r("HKQuantityTypeIdentifierEnvironmentalAudioExposure", "dBASPL", "62")}
${r("HKQuantityTypeIdentifierDietarySodium", "mg", "1200")}
${r("HKQuantityTypeIdentifierDietarySodium", "mg", "800", "19:00:00")}
${r("HKQuantityTypeIdentifierWaistCircumference", "cm", "84")}
${r("HKCategoryTypeIdentifierHighHeartRateEvent", "", "HKCategoryValueNotApplicable", "10:00:00")}
${r("HKCategoryTypeIdentifierHighHeartRateEvent", "", "HKCategoryValueNotApplicable", "14:00:00")}
${r("HKCategoryTypeIdentifierAppleStandHour", "", "HKCategoryValueAppleStandHourStood", "10:00:00", "11:00:00")}
${r("HKCategoryTypeIdentifierAppleStandHour", "", "HKCategoryValueAppleStandHourIdle", "11:00:00", "12:00:00")}
${r("HKCategoryTypeIdentifierAppleStandHour", "", "HKCategoryValueAppleStandHourStood", "12:00:00", "13:00:00")}
${r("HKCategoryTypeIdentifierMindfulSession", "", "HKCategoryValueNotApplicable", "07:00:00", "07:10:00")}
${r("HKCategoryTypeIdentifierMenstrualFlow", "", "HKCategoryValueMenstrualFlowLight", "07:00:00", src = "Santé")}
${r("HKCategoryTypeIdentifierMenstrualFlow", "", "HKCategoryValueVaginalBleedingHeavy", "18:00:00", src = "Santé")}
${r("HKDataTypeIdentifierElectrocardiogram", "", "sinusRhythm", "09:00:00", "09:00:30")}
${r("HKDataTypeIdentifierElectrocardiogram", "", "atrialFibrillation", "15:00:00", "15:00:30")}
${r("HKDataTypeIdentifierStateOfMind", "", "0.5", "21:00:00", src = "Santé")}
 <Workout workoutActivityType="HKWorkoutActivityTypeRunning" duration="30" durationUnit="min" sourceName="Apple Watch" startDate="$d 17:00:00 +0100" endDate="$d 17:30:00 +0100">
  <MetadataEntry key="HKElevationAscended" value="4523 cm"/>
  <WorkoutStatistics type="HKQuantityTypeIdentifierRunningPower" startDate="$d 17:00:00 +0100" endDate="$d 17:30:00 +0100" unit="W" average="245" maximum="410"/>
  <WorkoutStatistics type="HKQuantityTypeIdentifierRunningStrideLength" startDate="$d 17:00:00 +0100" endDate="$d 17:30:00 +0100" unit="m" average="1.12"/>
  <WorkoutStatistics type="HKQuantityTypeIdentifierRunningSpeed" startDate="$d 17:00:00 +0100" endDate="$d 17:30:00 +0100" unit="km/hr" average="11" maximum="16.5"/>
 </Workout>
</HealthData>"""

    @Test fun nouvellesDonnees() {
        val p = AppleHealthImport.parse(xml.byteInputStream(), zone)
        val day = LocalDate.parse(d)
        fun v(m: Metric) = p.daily.filter { it.metric == m && it.day == day }.map { it.value }.singleOrNull()
        assertEquals(5.0, v(Metric.WALK_SPEED)!!, 1e-9)
        assertEquals(4.0, v(Metric.WALK_ASYMMETRY)!!, 1e-9)
        assertEquals(82.0, v(Metric.WALK_STEADINESS)!!, 1e-9)
        assertEquals(96.0, v(Metric.HR_WALKING)!!, 1e-9)
        assertEquals(28.0, v(Metric.HR_RECOVERY)!!, 1e-9)
        assertEquals(62.0, v(Metric.ENV_NOISE)!!, 1e-9)
        assertEquals(2000.0, v(Metric.SODIUM)!!, 1e-9)
        assertEquals(84.0, v(Metric.WAIST)!!, 1e-9)
        assertEquals(2.0, v(Metric.ALERT_HIGH_HR)!!, 1e-9)
        assertEquals(2.0, v(Metric.STAND_HOURS)!!, 1e-9)
        assertEquals(10.0, v(Metric.MINDFUL_MIN)!!, 1e-9)
        assertEquals(3.0, v(Metric.MENSTRUATION)!!, 1e-9)
        assertEquals(2.0, v(Metric.ECG_COUNT)!!, 1e-9)
        assertEquals(1.0, v(Metric.ECG_AFIB)!!, 1e-9)
        assertEquals(50.0, v(Metric.MOOD)!!, 1e-9)
        assertNull(v(Metric.OVULATION_POSITIVE))
        val w = p.workouts.single()
        assertEquals(45.23, w.ascentM!!, 1e-9)
        assertEquals(245.0, w.extras[WorkoutExtra.POWER.key]!!, 1e-9)
        assertEquals(410.0, w.extras[WorkoutExtra.MAX_POWER.key]!!, 1e-9)
        assertEquals(1.12, w.extras[WorkoutExtra.STRIDE.key]!!, 1e-9)
        assertEquals(16.5, w.extras[WorkoutExtra.MAX_SPEED.key]!!, 1e-9)
    }

    @Test fun mesures() {
        assertEquals(45.23, AppleHealthImport.meters("4523 cm")!!, 1e-9)
        assertEquals(12.0, AppleHealthImport.meters("12")!!, 1e-9)
        assertNull(AppleHealthImport.meters("12 parsecs"))
        assertEquals(mapOf("power" to 245.0, "cadence" to 88.5), WorkoutExtra.decode(WorkoutExtra.encode(mapOf("power" to 245.0, "cadence" to 88.5))))
        assertNull(WorkoutExtra.encode(emptyMap()))
    }
}
