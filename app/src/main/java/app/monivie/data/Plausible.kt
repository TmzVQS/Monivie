package app.monivie.data

/**
 * Bornes de ce qui est possible, en unités de stockage : pour refuser une faute de frappe ou une valeur absurde d'un appareil.
 * Ce ne sont pas des repères de santé.
 */
object Plausible {
    private val ranges: Map<Metric, ClosedFloatingPointRange<Double>> = mapOf(
        Metric.SYSTOLIC to 60.0..260.0,
        Metric.DIASTOLIC to 30.0..160.0,
        Metric.HR_SPOT to 25.0..230.0,
        Metric.HR_RESTING to 25.0..200.0,
        Metric.SLEEP_HR to 25.0..200.0,
        Metric.HRV to 1.0..400.0,
        Metric.HRV_SDNN to 1.0..400.0,
        Metric.WEIGHT to 20.0..350.0,
        Metric.FAT_RATIO to 2.0..75.0,
        Metric.SPO2 to 50.0..100.0,
        Metric.BODY_TEMP to 30.0..44.0,
        Metric.GLUCOSE to 1.0..40.0,
        Metric.SLEEP_TOTAL to 1.0..1440.0,
        Metric.AHI to 0.0..200.0,
        Metric.STEPS to 1.0..200_000.0,
        Metric.ACTIVE_MIN to 1.0..1440.0,
        Metric.ACTIVE_KCAL to 1.0..20_000.0,
        Metric.ENERGY_IN to 1.0..20_000.0,
    )

    fun range(metric: Metric): ClosedFloatingPointRange<Double> = ranges[metric] ?: (-Double.MAX_VALUE..Double.MAX_VALUE)

    fun ok(metric: Metric, value: Double): Boolean = value.isFinite() && value in range(metric)
}
