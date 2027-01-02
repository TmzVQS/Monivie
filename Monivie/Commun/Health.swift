import Foundation
import HealthKit
import CoreLocation
import MoniKit

/// Lecture de Santé : pour l'affichage sur l'iPhone (`Modele`) et pour les envois (Android, ou DomoTech sur Mac).
/// Hors du fil de l'écran : des années de mesures ne figent pas l'appli.
final class Health: @unchecked Sendable {
    let store = HKHealthStore()

    var available: Bool { HKHealthStore.isHealthDataAvailable() }

    // MARK: Ce qui est lu

    /// Cumuls du jour (somme dédoublonnée par Santé entre iPhone et montre).
    static let cumulative: [(HKQuantityTypeIdentifier, HKUnit, String)] = [
        (.stepCount, .count(), "count"),
        (.distanceWalkingRunning, .meter(), "m"),
        (.activeEnergyBurned, .kilocalorie(), "kcal"),
        (.basalEnergyBurned, .kilocalorie(), "kcal"),
        (.flightsClimbed, .count(), "count"),
        (.appleExerciseTime, .minute(), "min"),
        (.dietaryEnergyConsumed, .kilocalorie(), "kcal"),
        (.dietaryProtein, .gram(), "g"),
        (.dietaryCarbohydrates, .gram(), "g"),
        (.dietarySugar, .gram(), "g"),
        (.dietaryFatTotal, .gram(), "g"),
        (.dietaryFiber, .gram(), "g"),
        (.dietaryWater, .literUnit(with: .milli), "mL"),
        (.dietaryFatSaturated, .gram(), "g"),
        (.dietarySodium, .gramUnit(with: .milli), "mg"),
        (.dietaryCaffeine, .gramUnit(with: .milli), "mg"),
        (.numberOfAlcoholicBeverages, .count(), "count"),
        (.appleStandTime, .minute(), "min"),
        (.timeInDaylight, .minute(), "min"),
    ]

    /// Mesures fréquentes : moyenne (et mini/maxi pour le pouls) du jour.
    static var averaged: [(HKQuantityTypeIdentifier, HKUnit, String)] {
        let bpm = HKUnit.count().unitDivided(by: .minute())
        var a: [(HKQuantityTypeIdentifier, HKUnit, String)] = [
            (.heartRate, bpm, "count/min"),
            (.restingHeartRate, bpm, "count/min"),
            (.heartRateVariabilitySDNN, .secondUnit(with: .milli), "ms"),
            (.oxygenSaturation, .percent(), "%"),
            (.respiratoryRate, bpm, "count/min"),
            (.appleSleepingWristTemperature, .degreeCelsius(), "degC"),
            (.walkingHeartRateAverage, bpm, "count/min"),
            (.walkingSpeed, HKUnit.meterUnit(with: .kilo).unitDivided(by: .hour()), "km/hr"),
            (.walkingStepLength, .meterUnit(with: .centi), "cm"),
            (.walkingAsymmetryPercentage, .percent(), "%"),
            (.walkingDoubleSupportPercentage, .percent(), "%"),
            (.stairAscentSpeed, HKUnit.meter().unitDivided(by: .second()), "m/s"),
            (.stairDescentSpeed, HKUnit.meter().unitDivided(by: .second()), "m/s"),
            (.environmentalAudioExposure, .decibelAWeightedSoundPressureLevel(), "dBASPL"),
            (.headphoneAudioExposure, .decibelAWeightedSoundPressureLevel(), "dBASPL"),
        ]
        if #available(iOS 18.0, *) { a.append((.appleSleepingBreathingDisturbances, .count(), "count")) }
        // L'autre calcul de la variabilité, écrit par les appareils récents
        if #available(iOS 27.0, *) { a.append((.heartRateVariabilityRMSSD, .secondUnit(with: .milli), "ms")) }
        return a
    }

    /// Mesures ponctuelles, gardées une à une (pesées, tensions…).
    static var points: [(HKQuantityTypeIdentifier, HKUnit, String)] { [
        (.bodyMass, .gramUnit(with: .kilo), "kg"),
        (.bodyFatPercentage, .percent(), "%"),
        (.leanBodyMass, .gramUnit(with: .kilo), "kg"),
        (.bloodPressureSystolic, .millimeterOfMercury(), "mmHg"),
        (.bloodPressureDiastolic, .millimeterOfMercury(), "mmHg"),
        (.bodyTemperature, .degreeCelsius(), "degC"),
        (.bloodGlucose, HKUnit(from: "mg/dL"), "mg/dL"),
        (.vo2Max, HKUnit(from: "ml/kg*min"), "mL/min·kg"),
        (.height, .meterUnit(with: .centi), "cm"),
        (.heartRateRecoveryOneMinute, HKUnit.count().unitDivided(by: .minute()), "count/min"),
        (.atrialFibrillationBurden, .percent(), "%"),
        (.appleWalkingSteadiness, .percent(), "%"),
        (.sixMinuteWalkTestDistance, .meter(), "m"),
        (.waistCircumference, .meterUnit(with: .centi), "cm"),
    ] + (cycle ? [(.basalBodyTemperature, .degreeCelsius(), "degC")] : []) }

    /// Événements et périodes : alertes cardiaques, heures debout, pleine conscience, cycle menstruel.
    static var events: [HKCategoryTypeIdentifier] {
        var tension: [HKCategoryTypeIdentifier] = []
        if #available(iOS 26.2, *) { tension = [.hypertensionEvent] }
        return [.highHeartRateEvent, .lowHeartRateEvent, .irregularHeartRhythmEvent, .appleStandHour, .mindfulSession] + tension
            + (cycle ? [.menstrualFlow, .intermenstrualBleeding, .ovulationTestResult] : [])
    }

    // MARK: Le reste de Santé, pour l'iPhone et le Mac (jamais pour Android, qui ne le connaît pas)

    /// Cumuls du jour en plus : autres sports, fauteuil, souffle, vitamines et minéraux des repas.
    static var cumulsEnPlus: [(HKQuantityTypeIdentifier, HKUnit, String)] {
        let g = HKUnit.gram(), mg = HKUnit.gramUnit(with: .milli), ug = HKUnit.gramUnit(with: .micro)
        var l: [(HKQuantityTypeIdentifier, HKUnit, String)] = [
            (.distanceCycling, .meter(), "m"), (.distanceSwimming, .meter(), "m"), (.swimmingStrokeCount, .count(), "count"), (.distanceDownhillSnowSports, .meter(), "m"), (.pushCount, .count(), "count"), (.distanceWheelchair, .meter(), "m"),
            (.appleMoveTime, .minute(), "min"), (.numberOfTimesFallen, .count(), "count"), (.inhalerUsage, .count(), "count"), (.insulinDelivery, .internationalUnit(), "IU"),
            (.dietaryFatMonounsaturated, g, "g"), (.dietaryFatPolyunsaturated, g, "g"), (.dietaryCholesterol, mg, "mg"),
            (.dietaryVitaminA, ug, "mcg"), (.dietaryThiamin, mg, "mg"), (.dietaryRiboflavin, mg, "mg"), (.dietaryNiacin, mg, "mg"), (.dietaryPantothenicAcid, mg, "mg"), (.dietaryVitaminB6, mg, "mg"), (.dietaryBiotin, ug, "mcg"), (.dietaryFolate, ug, "mcg"),
            (.dietaryVitaminB12, ug, "mcg"), (.dietaryVitaminC, mg, "mg"), (.dietaryVitaminD, ug, "mcg"), (.dietaryVitaminE, mg, "mg"), (.dietaryVitaminK, ug, "mcg"), (.dietaryCalcium, mg, "mg"), (.dietaryIron, mg, "mg"), (.dietaryMagnesium, mg, "mg"),
            (.dietaryPhosphorus, mg, "mg"), (.dietaryPotassium, mg, "mg"), (.dietaryZinc, mg, "mg"), (.dietarySelenium, ug, "mcg"), (.dietaryIodine, ug, "mcg"), (.dietaryCopper, mg, "mg"), (.dietaryManganese, mg, "mg"), (.dietaryMolybdenum, ug, "mcg"),
            (.dietaryChromium, ug, "mcg"), (.dietaryChloride, mg, "mg"),
        ]
        if #available(iOS 18.0, *) { l += [(.distanceCrossCountrySkiing, .meter(), "m"), (.distanceRowing, .meter(), "m"), (.distancePaddleSports, .meter(), "m"), (.distanceSkatingSports, .meter(), "m")] }
        return l
    }

    static var moyennesEnPlus: [(HKQuantityTypeIdentifier, HKUnit, String)] { [
        (.physicalEffort, HKUnit(from: "kcal/(kg*hr)"), "count"), (.environmentalSoundReduction, .decibelAWeightedSoundPressureLevel(), "dBASPL"), (.uvExposure, .count(), "count"), (.underwaterDepth, .meter(), "m"), (.waterTemperature, .degreeCelsius(), "degC"),
    ] }

    static var pointsEnPlus: [(HKQuantityTypeIdentifier, HKUnit, String)] {
        var l: [(HKQuantityTypeIdentifier, HKUnit, String)] = [
            (.forcedExpiratoryVolume1, .liter(), "L"), (.forcedVitalCapacity, .liter(), "L"), (.peakExpiratoryFlowRate, HKUnit.liter().unitDivided(by: .minute()), "L/min"), (.peripheralPerfusionIndex, .percent(), "%"),
            (.electrodermalActivity, .siemenUnit(with: .micro), "mcS"), (.bloodAlcoholContent, .percent(), "%"), (.cyclingFunctionalThresholdPower, .watt(), "W"),
        ]
        if #available(iOS 27.3, *) { l.append((.hipCircumference, .meterUnit(with: .centi), "cm")) }
        return l
    }

    /// Les symptômes de Santé, et ce qui dure quelques minutes.
    static let symptomes: [HKCategoryTypeIdentifier] = [
        .abdominalCramps, .acne, .appetiteChanges, .bladderIncontinence, .bloating, .breastPain, .chestTightnessOrPain, .chills, .constipation, .coughing, .diarrhea, .dizziness, .drySkin, .fainting, .fatigue, .fever, .generalizedBodyAche, .hairLoss,
        .headache, .heartburn, .hotFlashes, .lossOfSmell, .lossOfTaste, .lowerBackPain, .memoryLapse, .moodChanges, .nausea, .nightSweats, .pelvicPain, .rapidPoundingOrFlutteringHeartbeat, .runnyNose, .shortnessOfBreath, .sinusCongestion, .skippedHeartbeat,
        .sleepChanges, .soreThroat, .vaginalDryness, .vomiting, .wheezing,
    ]
    static var evenementsEnPlus: [HKCategoryTypeIdentifier] {
        var l: [HKCategoryTypeIdentifier] = symptomes + [.lowCardioFitnessEvent, .appleWalkingSteadinessEvent, .environmentalAudioExposureEvent, .headphoneAudioExposureEvent, .toothbrushingEvent, .handwashingEvent]
        if #available(iOS 18.0, *) { l.append(.sleepApneaEvent) }
        // Plus intime : demandé seulement avec le suivi du cycle
        if cycle {
            l += [.irregularMenstrualCycles, .infrequentMenstrualCycles, .prolongedMenstrualPeriods, .persistentIntermenstrualBleeding, .pregnancy, .pregnancyTestResult, .progesteroneTestResult, .lactation, .contraceptive, .cervicalMucusQuality, .sexualActivity]
            if #available(iOS 18.0, *) { l += [.bleedingAfterPregnancy, .bleedingDuringPregnancy] }
            if #available(iOS 27.0, *) { l += [.menopausalState, .bleedingAfterMenopause] }
        }
        return l
    }
    /// Questionnaires d'anxiété et de dépression remplis dans Santé : seulement si la personne le demande.
    static var questionnaires: Bool { UserDefaults.standard.bool(forKey: "questionnaires") }

    /// Suivi du cycle menstruel : seulement si la personne l'a activé (rien n'est demandé à Santé sinon).
    static var cycle: Bool { UserDefaults.standard.bool(forKey: "cycle") }

    /// Mesures de séance (montre, capteurs) : moyenne et maximum.
    static let workoutStats: [(HKQuantityTypeIdentifier, HKUnit, String)] = [
        (.runningPower, .watt(), "W"),
        (.cyclingPower, .watt(), "W"),
        (.cyclingCadence, HKUnit.count().unitDivided(by: .minute()), "count/min"),
        (.runningStrideLength, .meter(), "m"),
        (.runningVerticalOscillation, .meterUnit(with: .centi), "cm"),
        (.runningGroundContactTime, .secondUnit(with: .milli), "ms"),
        (.runningSpeed, HKUnit.meterUnit(with: .kilo).unitDivided(by: .hour()), "km/hr"),
        (.cyclingSpeed, HKUnit.meterUnit(with: .kilo).unitDivided(by: .hour()), "km/hr"),
    ]

    var readTypes: Set<HKObjectType> {
        var s = Set<HKObjectType>()
        for (id, _, _) in Self.cumulative + Self.averaged + Self.points + Self.workoutStats + Self.cumulsEnPlus + Self.moyennesEnPlus + Self.pointsEnPlus { s.insert(HKQuantityType(id)) }
        for id in Self.events + Self.evenementsEnPlus { s.insert(HKCategoryType(id)) }
        s.insert(HKObjectType.audiogramSampleType())
        if #available(iOS 18.0, *) {
            for id in [HKQuantityTypeIdentifier.workoutEffortScore, .estimatedWorkoutEffortScore, .rowingSpeed, .paddleSportsSpeed, .crossCountrySkiingSpeed] { s.insert(HKQuantityType(id)) }
            if Self.questionnaires { s.insert(HKScoredAssessmentType(.GAD7)); s.insert(HKScoredAssessmentType(.PHQ9)) }
        }
        s.insert(HKCharacteristicType(.wheelchairUse))
        s.insert(HKCharacteristicType(.bloodType))
        s.insert(HKObjectType.electrocardiogramType())
        if #available(iOS 18.0, *) { s.insert(HKObjectType.stateOfMindType()) }
        s.insert(HKCategoryType(.sleepAnalysis))
        s.insert(HKObjectType.workoutType())
        s.insert(HKSeriesType.workoutRoute())
        s.insert(HKObjectType.activitySummaryType())
        // Âge et sexe : ils choisissent les repères de forme
        s.insert(HKCharacteristicType(.dateOfBirth))
        s.insert(HKCharacteristicType(.biologicalSex))
        return s
    }

    /// Santé prévient l'appli (même fermée) quand un entraînement, une nuit, une pesée ou un repas arrive, et au plus une fois par heure
    /// quand il y a de nouveaux pas : c'est ce qui garde les données à jour dans la journée.
    func watch(_ changed: @escaping @MainActor () async -> Void) {
        guard available else { return }
        for type in [HKObjectType.workoutType(), HKCategoryType(.sleepAnalysis), HKQuantityType(.bodyMass), HKQuantityType(.dietaryEnergyConsumed), HKQuantityType(.stepCount)] as [HKSampleType] {
            let q = HKObserverQuery(sampleType: type, predicate: nil) { _, done, error in
                guard error == nil else { done(); return }
                Task { @MainActor in await changed(); done() }
            }
            store.execute(q)
            store.enableBackgroundDelivery(for: type, frequency: type == HKQuantityType(.stepCount) ? .hourly : .immediate) { _, _ in }
        }
    }

    /// Accès en lecture à Santé. Déjà demandé : on passe tout de suite. Sinon iOS affiche sa fenêtre ;
    /// si rien ne se passe en 3 minutes (fenêtre jamais affichée), on abandonne avec un message au lieu d'attendre sans fin.
    @MainActor
    func authorize(background: Bool = false, asking: @escaping @MainActor () -> Void = {}) async throws {
        // Une seule fenêtre à la fois : l'affichage et l'envoi la demandent en même temps à l'ouverture
        while true {
            if let d = demande { _ = try? await d.value; continue }
            if await dejaDemande() { return }
            if demande == nil { break }
        }
        // Appli fermée : iOS n'afficherait rien
        if background { throw HealthError.openApp }
        asking()
        let t = Task { try await ouvreFenetre() }
        demande = t
        defer { demande = nil }
        try await t.value
    }
    @MainActor private var demande: Task<Void, Error>?

    /// Santé a déjà posé la question pour tout ce que lit l'appli (il ne dit jamais si la réponse était oui).
    func dejaDemande() async -> Bool {
        await withCheckedContinuation { cont in
            store.getRequestStatusForAuthorization(toShare: [], read: readTypes) { s, _ in cont.resume(returning: s == .unnecessary) }
        }
    }

    @MainActor private func ouvreFenetre() async throws {
        let once = Once()
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            store.requestAuthorization(toShare: [], read: readTypes) { _, e in
                once.run { if let e { cont.resume(throwing: e) } else { cont.resume() } }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 180) {
                once.run { cont.resume(throwing: HealthError.noAnswer) }
            }
        }
    }

    // MARK: Envoi principal

    /// Pour l'iPhone et DomoTech sur Mac : les repas, les objectifs des anneaux, et les 8 derniers jours heure par heure (pas, distance, calories, pouls).
    private func addMac(_ b: inout ExportBuilder, since: Date, now: Date) async throws {
        try await addFood(&b, since: since)
        let sexe = (try? store.biologicalSex())?.biologicalSex
        let fauteuil = (try? store.wheelchairUse())?.wheelchairUse, groupe = (try? store.bloodType())?.bloodType
        b.me(birth: try? store.dateOfBirthComponents(), male: sexe == .male ? true : sexe == .female ? false : nil, wheelchair: fauteuil == .yes ? true : fauteuil == .no ? false : nil,
             blood: groupe.flatMap { [.aPositive: "A+", .aNegative: "A-", .bPositive: "B+", .bNegative: "B-", .abPositive: "AB+", .abNegative: "AB-", .oPositive: "O+", .oNegative: "O-"][$0] })
        if let g = await goals() { b.goals(move: g.0, exercise: g.1, stand: g.2) }
        let cal = Calendar.current
        // Une lecture de tout l'historique reprend quatre semaines : la tension du corps se compare à elles
        let from = cal.date(byAdding: .day, value: now.timeIntervalSince(since) > 40 * 86_400 ? -28 : -7, to: cal.startOfDay(for: now))!
        for (id, unit, u) in Self.cumulative where [.stepCount, .distanceWalkingRunning, .activeEnergyBurned].contains(id) {
            for (d, s) in try await daily(id, options: .cumulativeSum, since: from, until: now, step: DateComponents(hour: 1)) {
                if let v = s.sumQuantity()?.doubleValue(for: unit), v > 0 { b.hourStat(type: "HKQuantityTypeIdentifier" + Self.name(id), at: d, unit: u, sum: v) }
            }
        }
        let bpm = HKUnit.count().unitDivided(by: .minute())
        for (d, s) in try await daily(.heartRate, options: [.discreteAverage, .discreteMin, .discreteMax], since: from, until: now, step: DateComponents(hour: 1)) {
            guard let avg = s.averageQuantity()?.doubleValue(for: bpm) else { continue }
            b.hourStat(type: "HKQuantityTypeIdentifierHeartRate", at: d, unit: "count/min", avg: avg, min: s.minimumQuantity()?.doubleValue(for: bpm), max: s.maximumQuantity()?.doubleValue(for: bpm))
        }
        // Les montres récentes relèvent l'oxygène et la variabilité jour et nuit
        for (id, unit, u) in [(.oxygenSaturation, .percent(), "%"), (.heartRateVariabilitySDNN, .secondUnit(with: .milli), "ms")] as [(HKQuantityTypeIdentifier, HKUnit, String)] {
            for (d, s) in try await daily(id, options: .discreteAverage, since: from, until: now, step: DateComponents(hour: 1)) {
                if let v = s.averageQuantity()?.doubleValue(for: unit) { b.hourStat(type: "HKQuantityTypeIdentifier" + Self.name(id), at: d, unit: u, avg: v) }
            }
        }
    }

    /// Variabilité et oxygène pendant le sommeil seulement, et le modèle de montre de chaque jour. Une montre récente en relève aussi toute
    /// la journée : la moyenne du jour ne se compare plus d'un modèle à l'autre, ni d'un jour calme à un jour actif ; la nuit, si.
    private func addNuits(_ b: inout ExportBuilder, endormi: [DateInterval], since: Date, now: Date) async throws {
        let cal = Calendar.current
        let nuits = Nuits(endormi)
        let an = cal.date(byAdding: .day, value: -400, to: now)!
        let debut = max(since, min(nuits.debut ?? an, an))
        var montres: [Date: (code: Double, nuit: Bool)] = [:]
        for (id, unit, u) in [(.heartRateVariabilitySDNN, .secondUnit(with: .milli), "ms"), (.oxygenSaturation, .percent(), "%")] as [(HKQuantityTypeIdentifier, HKUnit, String)] {
            var jours: [Date: (somme: Double, n: Double, min: Double)] = [:]
            // Par tranches : des années de relevés toutes les 5 minutes ne tiennent pas d'un coup en mémoire
            var a = debut
            while a < now {
                try Task.checkCancellation()
                let z = min(now, cal.date(byAdding: .day, value: 90, to: a)!)
                for case let q as HKQuantitySample in try await samples(HKQuantityType(id), since: a, until: z) where q.startDate >= a {
                    let nuit = nuits.contient(q.startDate)
                    // Une nuit va de 18 h à 18 h et porte la date du réveil, comme dans le moteur
                    let jour = cal.startOfDay(for: nuit ? cal.date(byAdding: .hour, value: 6, to: q.startDate)! : q.startDate)
                    if let c = Self.montre(q.sourceRevision.productType), nuit || montres[jour]?.nuit != true { montres[jour] = (c, nuit) }
                    guard nuit else { continue }
                    let v = q.quantity.doubleValue(for: unit), x = jours[jour] ?? (0, 0, v)
                    jours[jour] = (x.somme + v, x.n + 1, min(x.min, v))
                }
                a = z
            }
            for (d, x) in jours.sorted(by: { $0.key < $1.key }) { b.dayStat(type: "HKQuantityTypeIdentifier" + Self.name(id) + ".nuit", day: d, unit: u, avg: x.somme / x.n, min: x.min) }
        }
        for (d, m) in montres.sorted(by: { $0.key < $1.key }) { b.dayStat(type: "Montre", day: d, unit: "count", avg: m.code) }
    }

    /// « Watch8,2 » → 802 ; nil si ce n'est pas une Apple Watch.
    static func montre(_ produit: String?) -> Double? {
        guard let p = produit, p.hasPrefix("Watch") else { return nil }
        let n = p.dropFirst(5).split(separator: ",").compactMap { Int($0) }
        return n.count == 2 && n[1] < 100 ? Double(n[0] * 100 + n[1]) : nil
    }

    /// Les repas un par un, tels que l'appli de repas les a écrits dans Santé (MyFitnessPal, Bevel, Yazio, NutriFood…).
    /// Chaque nutriment y est une mesure à part : elles sont réunies par appli, heure et nom.
    private func addFood(_ b: inout ExportBuilder, since: Date) async throws {
        struct Cle: Hashable { let source: String, debut: Date, nom: String, repas: String }
        var l: [Cle: [String: Double]] = [:]
        for (id, unit, n) in [(.dietaryEnergyConsumed, .kilocalorie(), "kcal"), (.dietaryProtein, .gram(), "protein"), (.dietaryCarbohydrates, .gram(), "carbs"),
                              (.dietaryFatTotal, .gram(), "fat"), (.dietaryFiber, .gram(), "fiber"), (.dietarySugar, .gram(), "sugar")] as [(HKQuantityTypeIdentifier, HKUnit, String)] {
            for s in try await samples(HKQuantityType(id), since: since) {
                guard let q = s as? HKQuantitySample else { continue }
                let m = q.metadata ?? [:]
                // Le nom du repas n'a pas de clé officielle : chaque appli a la sienne (« HKFoodMeal », « meal »…)
                let repas = m.first { $0.key.lowercased().contains("meal") && $0.value is String }?.value as? String
                l[Cle(source: q.sourceRevision.source.name, debut: q.startDate, nom: m[HKMetadataKeyFoodType] as? String ?? "", repas: repas ?? ""), default: [:]][n, default: 0] += q.quantity.doubleValue(for: unit)
            }
        }
        for (c, v) in l.sorted(by: { $0.key.debut < $1.key.debut }) {
            b.food(start: c.debut, source: c.source, name: c.nom, meal: c.repas, values: ["kcal", "protein", "carbs", "fat", "fiber", "sugar"].map { ($0, v[$0] ?? 0) })
        }
    }

    /// Objectifs les plus récents (bouger en kcal, exercice en min, debout en h) ; nil sans Apple Watch.
    func goals() async -> (Double, Double, Double)? {
        let cal = Calendar(identifier: .gregorian)
        let units: Set<Calendar.Component> = [.era, .year, .month, .day]
        var a = cal.dateComponents(units, from: cal.date(byAdding: .day, value: -14, to: Date())!), z = cal.dateComponents(units, from: Date())
        a.calendar = cal; z.calendar = cal
        return await withCheckedContinuation { cont in
            store.execute(HKActivitySummaryQuery(predicate: HKQuery.predicate(forActivitySummariesBetweenStart: a, end: z)) { _, r, _ in
                guard let s = r?.last else { cont.resume(returning: nil); return }
                cont.resume(returning: (s.activeEnergyBurnedGoal.doubleValue(for: .kilocalorie()), (s.exerciseTimeGoal ?? s.appleExerciseTimeGoal).doubleValue(for: .minute()),
                                        (s.standHoursGoal ?? s.appleStandHoursGoal).doubleValue(for: .count())))
            })
        }
    }

    typealias Paquet = (xml: Data, records: Int, workouts: [HKWorkout])

    /// Ce que veulent l'affichage et les Mac, presque toujours en même temps à l'ouverture : Santé n'est lue qu'une fois pour tous.
    @MainActor func paquet(since: Date, progress: @escaping @MainActor (String) -> Void) async throws -> Paquet {
        if let l = lecture, l.depuis == since { lecture?.suivis.append(progress); return try await l.tache.value }
        let id = UUID()
        let t = Task { try await self.buildMain(since: since, mac: true) { s in if self.lecture?.id == id { self.lecture?.suivis.forEach { $0(s) } } else { progress(s) } } }
        lecture = Lecture(id: id, depuis: since, tache: t, suivis: [progress])
        do {
            let p = try await t.value
            // Gardé une minute, le temps des autres envois ; au-delà, Santé a pu changer
            Task { try? await Task.sleep(for: .seconds(60)); if self.lecture?.id == id { self.lecture = nil } }
            return p
        } catch { if lecture?.id == id { lecture = nil }; throw error }
    }
    private struct Lecture { let id: UUID, depuis: Date, tache: Task<Paquet, Error>; var suivis: [@MainActor (String) -> Void] }
    @MainActor private var lecture: Lecture?

    /// Tout sauf les tracés : totaux du jour, mesures, sommeil, entraînements (avec pouls et calories).
    /// Renvoie aussi les entraînements qui ont un tracé GPS, pour les envois de tracés qui suivent.
    func buildMain(since: Date, mac: Bool = false, progress: @escaping @MainActor (String) -> Void) async throws -> Paquet {
        var b = ExportBuilder()
        let now = Date()
        // Santé répond à plusieurs questions à la fois : bien plus court que l'une après l'autre. L'ordre d'écriture ne change pas
        let cumuls = Self.cumulative + (mac ? Self.cumulsEnPlus : []), moyennes = Self.averaged + (mac ? Self.moyennesEnPlus : []), points = Self.points + (mac ? Self.pointsEnPlus : [])
        // Garde-fous : une statistique ou une unité qui ne va pas avec le type fait planter Santé
        let jours = cumuls.filter { HKQuantityType($0.0).aggregationStyle == .cumulative && HKQuantityType($0.0).is(compatibleWith: $0.1) }.map { ($0, true) } + moyennes.filter { HKQuantityType($0.0).aggregationStyle != .cumulative && HKQuantityType($0.0).is(compatibleWith: $0.1) }.map { ($0, false) }
        let lus = try await Self.ensemble(jours, avance: { n in await progress("Mesures du jour… \(n)/\(jours.count)") }) { x, somme in
            let (id, unit, _) = x
            return try await self.daily(id, options: somme ? .cumulativeSum : id == .heartRate ? [.discreteAverage, .discreteMin, .discreteMax] : .discreteAverage, since: since, until: now).compactMap { d, s -> Releve? in
                if somme { return s.sumQuantity().map { $0.doubleValue(for: unit) }.flatMap { $0 > 0 ? Releve(jour: d, v: $0) : nil } }
                return s.averageQuantity().map { Releve(jour: d, v: $0.doubleValue(for: unit), min: s.minimumQuantity()?.doubleValue(for: unit), max: s.maximumQuantity()?.doubleValue(for: unit)) }
            }
        }
        for (((id, _, u), somme), l) in zip(jours, lus) {
            let type = "HKQuantityTypeIdentifier" + Self.name(id)
            for r in l { if somme { b.dayStat(type: type, day: r.jour, unit: u, sum: r.v) } else { b.dayStat(type: type, day: r.jour, unit: u, avg: r.v, min: r.min, max: r.max) } }
        }
        await progress("Pesées et mesures…")
        let compatibles = points.filter { HKQuantityType($0.0).is(compatibleWith: $0.1) }.map { ($0, false) }
        for (((id, unit, u), _), l) in zip(compatibles, try await Self.ensemble(compatibles) { x, _ in try await self.samples(HKQuantityType(x.0), since: since) }) {
            for case let q as HKQuantitySample in l {
                b.record(type: "HKQuantityTypeIdentifier" + Self.name(id), unit: u, value: String(q.quantity.doubleValue(for: unit)), start: q.startDate, end: q.endDate, source: q.sourceRevision.source.name)
            }
        }
        await progress("Sommeil…")
        var endormi: [DateInterval] = []
        for s in try await samples(HKCategoryType(.sleepAnalysis), since: since) {
            guard let c = s as? HKCategorySample, let v = Self.sleepValue(c.value) else { continue }
            if v.contains("Asleep"), c.endDate > c.startDate { endormi.append(DateInterval(start: c.startDate, end: c.endDate)) }
            b.record(type: "HKCategoryTypeIdentifierSleepAnalysis", value: v, start: c.startDate, end: c.endDate, source: c.sourceRevision.source.name)
        }
        await progress("Alertes, cycle, pleine conscience…")
        for c in try await categories(Self.events + (mac ? Self.evenementsEnPlus : []), since: since) {
            let id = HKCategoryTypeIdentifier(rawValue: c.categoryType.identifier)
            guard let v = Self.eventValue(id, c.value) else { continue }
            b.record(type: id.rawValue, value: v, start: c.startDate, end: c.endDate, source: c.sourceRevision.source.name)
        }
        if mac { try await addReste(&b, since: since) }
        await progress("Électrocardiogrammes…")
        for s in try await samples(HKObjectType.electrocardiogramType(), since: since) {
            guard let e = s as? HKElectrocardiogram else { continue }
            let v = switch e.classification {
            case .sinusRhythm: "sinusRhythm"
            case .atrialFibrillation: "atrialFibrillation"
            default: "inconclusive"
            }
            b.record(type: "HKDataTypeIdentifierElectrocardiogram", value: v, start: e.startDate, end: e.endDate, source: e.sourceRevision.source.name)
        }
        if #available(iOS 18.0, *) {
            await progress("Humeur…")
            for s in try await samples(HKObjectType.stateOfMindType(), since: since) {
                guard let m = s as? HKStateOfMind else { continue }
                b.record(type: "HKDataTypeIdentifierStateOfMind", value: String(m.valence), start: m.startDate, end: m.endDate, source: m.sourceRevision.source.name)
            }
        }
        if mac {
            await progress("Nuits…"); try await addNuits(&b, endormi: endormi, since: since, now: now)
            await progress("Heure par heure…"); try await addMac(&b, since: since, now: now)
        }
        await progress("Entraînements…")
        let workouts = try await samples(HKObjectType.workoutType(), since: since).compactMap { $0 as? HKWorkout }
        let efforts = mac ? try await self.efforts(workouts, since: since) : [:]
        for w in workouts {
            b.workout(activityType: "HKWorkoutActivityType" + Self.activityName(w.workoutActivityType), start: w.startDate, end: w.endDate,
                      source: w.sourceRevision.source.name, stats: Self.stats(w) + (efforts[w.uuid] ?? []), metadata: Self.metadata(w))
        }
        return (b.finish(), b.count, workouts)
    }

    /// Un relevé d'un jour, sorti de Santé.
    private struct Releve: Sendable { let jour: Date, v: Double; var min: Double?, max: Double? }

    /// Six lectures à la fois au plus, rendues dans l'ordre demandé.
    private static func ensemble<A, R>(_ l: [(A, Bool)], avance: (Int) async -> Void = { _ in }, _ f: @escaping (A, Bool) async throws -> R) async throws -> [R] {
        try await withThrowingTaskGroup(of: (Int, R).self) { g in
            var out = [R?](repeating: nil, count: l.count), suivant = 0, finis = 0
            func lance() { guard suivant < l.count else { return }; let i = suivant, x = l[i]; suivant += 1; g.addTask { (i, try await f(x.0, x.1)) } }
            for _ in 0..<6 { lance() }
            while let (i, r) = try await g.next() { out[i] = r; finis += 1; if finis % 10 == 0 { await avance(finis) }; lance() }
            return out.compactMap { $0 }
        }
    }

    /// Toutes ces catégories en une seule question.
    private func categories(_ ids: [HKCategoryTypeIdentifier], since: Date) async throws -> [HKCategorySample] {
        let quand = HKQuery.predicateForSamples(withStart: since, end: nil)
        let l: [HKSample]? = await withCheckedContinuation { cont in
            store.execute(HKSampleQuery(queryDescriptors: ids.map { HKQueryDescriptor(sampleType: HKCategoryType($0), predicate: quand) }, limit: HKObjectQueryNoLimit, sortDescriptors: [NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: true)]) { _, r, e in cont.resume(returning: e == nil ? r ?? [] : nil) })
        }
        if let l { return l.compactMap { $0 as? HKCategorySample } }
        // Un type refusé fait échouer la question commune : une par une alors
        var out: [HKCategorySample] = []
        for id in ids { out += try await samples(HKCategoryType(id), since: since).compactMap { $0 as? HKCategorySample } }
        return out
    }

    /// Audiogrammes, et questionnaires si la personne l'a demandé.
    private func addReste(_ b: inout ExportBuilder, since: Date) async throws {
        for case let a as HKAudiogramSample in try await samples(HKObjectType.audiogramSampleType(), since: since) {
            // Moyenne des fréquences de la parole, comme l'OMS et l'app Santé
            let parole = a.sensitivityPoints.filter { [500, 1000, 2000, 4000].contains($0.frequency.doubleValue(for: .hertz())) }
            for (nom, lit) in [("AudiogramLeft", { (p: HKAudiogramSensitivityPoint) in Self.seuil(p, gauche: true) }), ("AudiogramRight", { Self.seuil($0, gauche: false) })] {
                let v = parole.compactMap(lit)
                if v.count >= 3 { b.record(type: nom, unit: "dBHL", value: String(v.reduce(0, +) / Double(v.count)), start: a.startDate, end: a.endDate, source: a.sourceRevision.source.name) }
            }
        }
        if #available(iOS 18.0, *), Self.questionnaires {
            for case let s as HKGAD7Assessment in try await samples(HKScoredAssessmentType(.GAD7), since: since) { b.record(type: "GAD7", unit: "count", value: String(s.score), start: s.startDate, end: s.endDate, source: s.sourceRevision.source.name) }
            for case let s as HKPHQ9Assessment in try await samples(HKScoredAssessmentType(.PHQ9), since: since) { b.record(type: "PHQ9", unit: "count", value: String(s.score), start: s.startDate, end: s.endDate, source: s.sourceRevision.source.name) }
        }
    }
    private static func seuil(_ p: HKAudiogramSensitivityPoint, gauche: Bool) -> Double? {
        let u = HKUnit.decibelHearingLevel()
        if #available(iOS 18.1, *) { return p.tests.first { $0.side == (gauche ? .left : .right) }?.sensitivity.doubleValue(for: u) }
        return (gauche ? p.leftEarSensitivity : p.rightEarSensitivity)?.doubleValue(for: u)
    }

    /// L'effort noté après chaque séance (ou estimé par la montre), relié par l'heure : une seule question pour toutes.
    private func efforts(_ workouts: [HKWorkout], since: Date) async throws -> [UUID: [ExportBuilder.Stat]] {
        guard #available(iOS 18.0, *), !workouts.isEmpty else { return [:] }
        var out: [UUID: [ExportBuilder.Stat]] = [:]
        for id in [HKQuantityTypeIdentifier.workoutEffortScore, .estimatedWorkoutEffortScore] {
            let l = try await samples(HKQuantityType(id), since: since).compactMap { $0 as? HKQuantitySample }
            var i = 0
            for w in workouts {
                while i < l.count, l[i].startDate < w.startDate.addingTimeInterval(-60) { i += 1 }
                guard i < l.count, l[i].startDate <= w.endDate.addingTimeInterval(60) else { continue }
                out[w.uuid, default: []].append(.init(type: id.rawValue, unit: "appleEffortScore", average: l[i].quantity.doubleValue(for: .appleEffortScore())))
            }
        }
        return out
    }

    /// Pour Moni-sport : seulement les entraînements, et le poids (pour estimer les calories). Rien d'autre de Santé.
    func buildSport(since: Date, progress: @escaping @MainActor (String) -> Void) async throws -> Paquet {
        var b = ExportBuilder()
        await progress("Poids…")
        if let (id, unit, u) = Self.points.first(where: { $0.0 == .bodyMass }) {
            for s in try await samples(HKQuantityType(id), since: since) {
                guard let q = s as? HKQuantitySample else { continue }
                b.record(type: "HKQuantityTypeIdentifier" + Self.name(id), unit: u, value: String(q.quantity.doubleValue(for: unit)),
                         start: q.startDate, end: q.endDate, source: q.sourceRevision.source.name)
            }
        }
        await progress("Entraînements…")
        let workouts = try await samples(HKObjectType.workoutType(), since: since).compactMap { $0 as? HKWorkout }
        for w in workouts {
            b.workout(activityType: "HKWorkoutActivityType" + Self.activityName(w.workoutActivityType), start: w.startDate, end: w.endDate,
                      source: w.sourceRevision.source.name, stats: Self.stats(w), metadata: Self.metadata(w))
        }
        return (b.finish(), b.count, workouts)
    }

    static func stats(_ w: HKWorkout) -> [ExportBuilder.Stat] {
        var out: [ExportBuilder.Stat] = []
        let kcal = HKUnit.kilocalorie()
        if let e = w.statistics(for: HKQuantityType(.activeEnergyBurned))?.sumQuantity()?.doubleValue(for: kcal) {
            out.append(.init(type: "HKQuantityTypeIdentifierActiveEnergyBurned", unit: "kcal", sum: e))
        }
        var distances: [HKQuantityTypeIdentifier] = [.distanceWalkingRunning, .distanceCycling, .distanceSwimming, .distanceDownhillSnowSports, .distanceWheelchair]
        if #available(iOS 18.0, *) { distances += [.distanceCrossCountrySkiing, .distanceRowing, .distancePaddleSports, .distanceSkatingSports] }
        for id in distances {
            if let d = w.statistics(for: HKQuantityType(id))?.sumQuantity()?.doubleValue(for: .meter()), d > 0 {
                out.append(.init(type: "HKQuantityTypeIdentifier" + name(id), unit: "m", sum: d))
            }
        }
        let bpm = HKUnit.count().unitDivided(by: .minute())
        if let hr = w.statistics(for: HKQuantityType(.heartRate)) {
            out.append(.init(type: "HKQuantityTypeIdentifierHeartRate", unit: "count/min",
                             average: hr.averageQuantity()?.doubleValue(for: bpm), maximum: hr.maximumQuantity()?.doubleValue(for: bpm)))
        }
        var mesures = workoutStats
        if #available(iOS 18.0, *) { let kmh = HKUnit.meterUnit(with: .kilo).unitDivided(by: .hour()); mesures += [(.rowingSpeed, kmh, "km/hr"), (.paddleSportsSpeed, kmh, "km/hr"), (.crossCountrySkiingSpeed, kmh, "km/hr")] }
        for (id, unit, u) in mesures where HKQuantityType(id).is(compatibleWith: unit) {
            guard let st = w.statistics(for: HKQuantityType(id)), let avg = st.averageQuantity()?.doubleValue(for: unit) else { continue }
            out.append(.init(type: id.rawValue, unit: u, average: avg, maximum: st.maximumQuantity()?.doubleValue(for: unit)))
        }
        return out
    }

    /// Dénivelé positif mesuré par le baromètre (« 4523 cm », comme l'export d'Apple Santé).
    static func metadata(_ w: HKWorkout) -> [(String, String)] {
        guard let q = w.metadata?[HKMetadataKeyElevationAscended] as? HKQuantity, q.is(compatibleWith: .meter()) else { return [] }
        return [("HKElevationAscended", ExportBuilder.num(q.doubleValue(for: .meterUnit(with: .centi))) + " cm")]
    }

    /// Valeur d'un événement, comme dans l'export d'Apple Santé ; nil = rien à envoyer (« pas de règles »).
    static func eventValue(_ id: HKCategoryTypeIdentifier, _ v: Int) -> String? {
        if symptomes.contains(id) {
            // De 1 (léger) à 3 (fort) ; « absent » n'est pas un symptôme
            switch id {
            case .sleepChanges, .moodChanges: return v == HKCategoryValuePresence.notPresent.rawValue ? nil : "1"
            case .appetiteChanges: return v == HKCategoryValueAppetiteChanges.noChange.rawValue ? nil : v == 0 ? "1" : "2"
            default: return [0: "1", 2: "1", 3: "2", 4: "3"][v]
            }
        }
        if #available(iOS 18.0, *), [.bleedingAfterPregnancy, .bleedingDuringPregnancy].contains(id) { return v == 5 ? nil : "HKCategoryValueNotApplicable" }
        if #available(iOS 27.0, *) { if id == .bleedingAfterMenopause { return v == 5 ? nil : "HKCategoryValueNotApplicable" }; if id == .menopausalState { return v == 3 ? nil : "HKCategoryValueNotApplicable" } }
        switch id {
        case .cervicalMucusQuality: return String(v)
        case .pregnancyTestResult, .progesteroneTestResult: return v == 2 ? "HKCategoryValueNotApplicable" : nil
        case .appleStandHour: return v == 0 ? "HKCategoryValueAppleStandHourStood" : "HKCategoryValueAppleStandHourIdle"
        case .menstrualFlow:
            return [1: "HKCategoryValueMenstrualFlowUnspecified", 2: "HKCategoryValueMenstrualFlowLight",
                    3: "HKCategoryValueMenstrualFlowMedium", 4: "HKCategoryValueMenstrualFlowHeavy"][v]
        case .ovulationTestResult:
            return [1: "HKCategoryValueOvulationTestResultNegative", 2: "HKCategoryValueOvulationTestResultLuteinizingHormoneSurge",
                    3: "HKCategoryValueOvulationTestResultIndeterminate", 4: "HKCategoryValueOvulationTestResultEstrogenSurge"][v]
        default: return "HKCategoryValueNotApplicable"
        }
    }

    // MARK: Tracés

    /// Paquet de tracés (GPX avec le pouls) pour les entraînements donnés.
    func buildRoutes(_ workouts: [HKWorkout]) async throws -> (zip: Data, count: Int) {
        var b = ExportBuilder()
        var files: [(name: String, data: Data)] = []
        for w in workouts {
            let pts = try await route(for: w)
            guard pts.count >= 2 else { continue }
            let hr = try await heartRates(from: w.startDate, to: w.endDate)
            let id = workoutID(start: w.startDate).replacingOccurrences(of: "apple:", with: "")
            let path = "workout-routes/route_\(id).gpx"
            files.append((path, GPX.make(name: Self.activityName(w.workoutActivityType), points: GPX.withHeartRate(GPX.thin(pts), hr: hr))))
            b.workout(activityType: "HKWorkoutActivityType" + Self.activityName(w.workoutActivityType), start: w.startDate, end: w.endDate,
                      source: w.sourceRevision.source.name, stats: Self.stats(w), routePath: path, metadata: Self.metadata(w))
        }
        return (Zip.make([("apple_health_export/export.xml", b.finish())] + files), files.count)
    }

    /// L'entraînement a-t-il un tracé GPS ?
    func hasRoute(_ w: HKWorkout) async -> Bool {
        (try? await routeSamples(w).isEmpty == false) ?? false
    }

    private func routeSamples(_ w: HKWorkout) async throws -> [HKWorkoutRoute] {
        try await withCheckedThrowingContinuation { cont in
            let q = HKSampleQuery(sampleType: HKSeriesType.workoutRoute(), predicate: HKQuery.predicateForObjects(from: w),
                                  limit: HKObjectQueryNoLimit, sortDescriptors: nil) { _, r, e in
                if let e { cont.resume(throwing: e) } else { cont.resume(returning: (r as? [HKWorkoutRoute]) ?? []) }
            }
            store.execute(q)
        }
    }

    private func route(for w: HKWorkout) async throws -> [RoutePoint] {
        var all: [RoutePoint] = []
        for r in try await routeSamples(w) {
            let locs: [CLLocation] = try await withCheckedThrowingContinuation { cont in
                var acc: [CLLocation] = []
                let q = HKWorkoutRouteQuery(route: r) { _, locations, done, e in
                    if let e { cont.resume(throwing: e); return }
                    acc += locations ?? []
                    if done { cont.resume(returning: acc) }
                }
                store.execute(q)
            }
            all += locs.filter { $0.horizontalAccuracy >= 0 && $0.horizontalAccuracy < 50 }.map {
                RoutePoint(time: $0.timestamp, lat: $0.coordinate.latitude, lon: $0.coordinate.longitude,
                           ele: $0.verticalAccuracy >= 0 ? $0.altitude : nil, hr: nil)
            }
        }
        return all.sorted { $0.time < $1.time }
    }

    private func heartRates(from: Date, to: Date) async throws -> [(Date, Double)] {
        let bpm = HKUnit.count().unitDivided(by: .minute())
        let pred = HKQuery.predicateForSamples(withStart: from, end: to)
        let s: [HKSample] = try await withCheckedThrowingContinuation { cont in
            let q = HKSampleQuery(sampleType: HKQuantityType(.heartRate), predicate: pred, limit: HKObjectQueryNoLimit,
                                  sortDescriptors: [NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: true)]) { _, r, e in
                if let e { cont.resume(throwing: e) } else { cont.resume(returning: r ?? []) }
            }
            store.execute(q)
        }
        return s.compactMap { ($0 as? HKQuantitySample).map { ($0.startDate, $0.quantity.doubleValue(for: bpm)) } }
    }

    // MARK: Requêtes

    private func daily(_ id: HKQuantityTypeIdentifier, options: HKStatisticsOptions, since: Date, until: Date, step: DateComponents = DateComponents(day: 1)) async throws -> [(Date, HKStatistics)] {
        let cal = Calendar.current
        let anchor = cal.startOfDay(for: until)
        return try await withCheckedThrowingContinuation { cont in
            let q = HKStatisticsCollectionQuery(quantityType: HKQuantityType(id), quantitySamplePredicate: HKQuery.predicateForSamples(withStart: since, end: until),
                                                options: options, anchorDate: anchor, intervalComponents: step)
            q.initialResultsHandler = { _, results, e in
                // Type jamais autorisé ou sans donnée : simplement rien
                if let e = e as? HKError, e.code == .errorNoData || e.code == .errorAuthorizationDenied { cont.resume(returning: []); return }
                if let e { cont.resume(throwing: e); return }
                // Seulement les jours qui ont quelque chose : l'énumération, elle, passe aussi par des siècles de jours vides
                cont.resume(returning: (results?.statistics() ?? []).filter { $0.endDate > since && $0.startDate < until }.map { ($0.startDate, $0) })
            }
            store.execute(q)
        }
    }

    private func samples(_ type: HKSampleType, since: Date, until: Date? = nil) async throws -> [HKSample] {
        try await withCheckedThrowingContinuation { cont in
            let q = HKSampleQuery(sampleType: type, predicate: HKQuery.predicateForSamples(withStart: since, end: until), limit: HKObjectQueryNoLimit,
                                  sortDescriptors: [NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: true)]) { _, r, e in
                if let e = e as? HKError, e.code == .errorNoData || e.code == .errorAuthorizationDenied { cont.resume(returning: []); return }
                if let e { cont.resume(throwing: e) } else { cont.resume(returning: r ?? []) }
            }
            store.execute(q)
        }
    }

    // MARK: Noms (ceux de l'export d'Apple Santé)

    /// « HKQuantityTypeIdentifierStepCount » → « StepCount ».
    static func name(_ id: HKQuantityTypeIdentifier) -> String { id.rawValue.replacingOccurrences(of: "HKQuantityTypeIdentifier", with: "") }

    static func sleepValue(_ v: Int) -> String? {
        switch HKCategoryValueSleepAnalysis(rawValue: v) {
        case .inBed: "HKCategoryValueSleepAnalysisInBed"
        case .asleepUnspecified: "HKCategoryValueSleepAnalysisAsleepUnspecified"
        case .awake: "HKCategoryValueSleepAnalysisAwake"
        case .asleepCore: "HKCategoryValueSleepAnalysisAsleepCore"
        case .asleepDeep: "HKCategoryValueSleepAnalysisAsleepDeep"
        case .asleepREM: "HKCategoryValueSleepAnalysisAsleepREM"
        default: nil
        }
    }

    static func activityName(_ t: HKWorkoutActivityType) -> String {
        switch t {
        case .running: "Running"
        case .walking: "Walking"
        case .hiking: "Hiking"
        case .cycling: "Cycling"
        case .swimming: "Swimming"
        case .traditionalStrengthTraining: "TraditionalStrengthTraining"
        case .functionalStrengthTraining: "FunctionalStrengthTraining"
        case .highIntensityIntervalTraining: "HighIntensityIntervalTraining"
        case .yoga: "Yoga"
        case .pilates: "Pilates"
        case .elliptical: "Elliptical"
        case .rowing: "Rowing"
        case .soccer: "Soccer"
        case .basketball: "Basketball"
        case .tennis: "Tennis"
        case .badminton: "Badminton"
        case .climbing: "Climbing"
        case .boxing: "Boxing"
        case .martialArts: "MartialArts"
        case .kickboxing: "Kickboxing"
        case .socialDance: "SocialDance"
        case .cardioDance: "CardioDance"
        case .downhillSkiing: "DownhillSkiing"
        case .crossCountrySkiing: "CrossCountrySkiing"
        case .skatingSports: "SkatingSports"
        case .paddleSports: "PaddleSports"
        case .snowboarding: "Snowboarding"
        case .snowSports: "SnowSports"
        case .golf: "Golf"
        case .volleyball: "Volleyball"
        case .handball: "Handball"
        case .rugby: "Rugby"
        case .americanFootball, .australianFootball: "AmericanFootball"
        case .hockey: "Hockey"
        case .tableTennis: "TableTennis"
        case .squash, .racquetball: "Squash"
        case .pickleball: "Pickleball"
        case .gymnastics: "Gymnastics"
        case .coreTraining: "CoreTraining"
        case .barre: "Barre"
        case .flexibility: "Flexibility"
        case .cooldown, .preparationAndRecovery: "Cooldown"
        case .stairs, .stairClimbing, .stepTraining: "Stairs"
        case .jumpRope: "JumpRope"
        case .mindAndBody: "MindAndBody"
        case .taiChi: "TaiChi"
        case .mixedCardio: "MixedCardio"
        case .crossTraining: "CrossTraining"
        case .waterFitness: "WaterFitness"
        case .waterPolo: "WaterPolo"
        case .surfingSports: "SurfingSports"
        case .sailing: "Sailing"
        case .waterSports: "WaterSports"
        case .equestrianSports: "EquestrianSports"
        case .fencing: "Fencing"
        case .archery: "Archery"
        case .trackAndField: "TrackAndField"
        case .wrestling: "Wrestling"
        case .play: "Play"
        case .fitnessGaming: "FitnessGaming"
        case .wheelchairWalkPace: "WheelchairWalkPace"
        case .wheelchairRunPace: "WheelchairRunPace"
        case .handCycling: "HandCycling"
        case .baseball, .softball: "Baseball"
        case .cricket: "Cricket"
        case .bowling: "Bowling"
        case .curling: "Curling"
        case .fishing: "Fishing"
        case .hunting: "Hunting"
        case .underwaterDiving: "UnderwaterDiving"
        case .swimBikeRun: "SwimBikeRun"
        default: "Other"
        }
    }
}

enum HealthError: LocalizedError {
    case noAnswer, openApp
    var errorDescription: String? {
        self == .openApp ? "Ouvrez Moni-vie une fois : Santé doit autoriser de nouvelles mesures."
            : "Santé n'a pas répondu. Touchez « Envoyer maintenant » ; si la fenêtre d'autorisation n'apparaît pas, fermez l'appli et rouvrez-la."
    }
}

/// Exécute un bloc une seule fois, quel que soit le premier qui arrive (réponse ou délai dépassé).
final class Once: @unchecked Sendable {
    private let lock = NSLock()
    private var done = false
    func run(_ block: () -> Void) {
        lock.lock(); let first = !done; done = true; lock.unlock()
        if first { block() }
    }
}
