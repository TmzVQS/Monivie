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
        for (id, _, _) in Self.cumulative + Self.averaged + Self.points + Self.workoutStats { s.insert(HKQuantityType(id)) }
        for id in Self.events { s.insert(HKCategoryType(id)) }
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
        b.me(birth: try? store.dateOfBirthComponents(), male: sexe == .male ? true : sexe == .female ? false : nil)
        if let g = await goals() { b.goals(move: g.0, exercise: g.1, stand: g.2) }
        let cal = Calendar.current
        let from = cal.date(byAdding: .day, value: -7, to: cal.startOfDay(for: now))!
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
        let averaged = Self.averaged
        for (i, (id, unit, u)) in Self.cumulative.enumerated() {
            await progress("Mesures du jour… \(i + 1)/\(Self.cumulative.count + averaged.count)")
            // Garde-fous : une statistique ou une unité qui ne va pas avec le type fait planter Santé
            guard HKQuantityType(id).aggregationStyle == .cumulative, HKQuantityType(id).is(compatibleWith: unit) else { continue }
            for (day, s) in try await daily(id, options: .cumulativeSum, since: since, until: now) {
                if let v = s.sumQuantity()?.doubleValue(for: unit), v > 0 {
                    b.dayStat(type: "HKQuantityTypeIdentifier" + Self.name(id), day: day, unit: u, sum: v)
                }
            }
        }
        for (i, (id, unit, u)) in averaged.enumerated() {
            await progress("Mesures du jour… \(Self.cumulative.count + i + 1)/\(Self.cumulative.count + averaged.count)")
            guard HKQuantityType(id).aggregationStyle != .cumulative, HKQuantityType(id).is(compatibleWith: unit) else { continue }
            let opts: HKStatisticsOptions = id == .heartRate ? [.discreteAverage, .discreteMin, .discreteMax] : .discreteAverage
            for (day, s) in try await daily(id, options: opts, since: since, until: now) {
                guard let avg = s.averageQuantity()?.doubleValue(for: unit) else { continue }
                b.dayStat(type: "HKQuantityTypeIdentifier" + Self.name(id), day: day, unit: u, avg: avg,
                          min: s.minimumQuantity()?.doubleValue(for: unit), max: s.maximumQuantity()?.doubleValue(for: unit))
            }
        }
        await progress("Pesées et mesures…")
        for (id, unit, u) in Self.points where HKQuantityType(id).is(compatibleWith: unit) {
            for s in try await samples(HKQuantityType(id), since: since) {
                guard let q = s as? HKQuantitySample else { continue }
                b.record(type: "HKQuantityTypeIdentifier" + Self.name(id), unit: u, value: String(q.quantity.doubleValue(for: unit)),
                         start: q.startDate, end: q.endDate, source: q.sourceRevision.source.name)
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
        for id in Self.events {
            for s in try await samples(HKCategoryType(id), since: since) {
                guard let c = s as? HKCategorySample, let v = Self.eventValue(id, c.value) else { continue }
                b.record(type: id.rawValue, value: v, start: c.startDate, end: c.endDate, source: c.sourceRevision.source.name)
            }
        }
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
        for w in workouts {
            b.workout(activityType: "HKWorkoutActivityType" + Self.activityName(w.workoutActivityType), start: w.startDate, end: w.endDate,
                      source: w.sourceRevision.source.name, stats: Self.stats(w), metadata: Self.metadata(w))
        }
        return (b.finish(), b.count, workouts)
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
        for id in [HKQuantityTypeIdentifier.distanceWalkingRunning, .distanceCycling, .distanceSwimming, .distanceDownhillSnowSports] {
            if let d = w.statistics(for: HKQuantityType(id))?.sumQuantity()?.doubleValue(for: .meter()), d > 0 {
                out.append(.init(type: "HKQuantityTypeIdentifier" + name(id), unit: "m", sum: d))
            }
        }
        let bpm = HKUnit.count().unitDivided(by: .minute())
        if let hr = w.statistics(for: HKQuantityType(.heartRate)) {
            out.append(.init(type: "HKQuantityTypeIdentifierHeartRate", unit: "count/min",
                             average: hr.averageQuantity()?.doubleValue(for: bpm), maximum: hr.maximumQuantity()?.doubleValue(for: bpm)))
        }
        for (id, unit, u) in workoutStats where HKQuantityType(id).is(compatibleWith: unit) {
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
        switch id {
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
                var out: [(Date, HKStatistics)] = []
                results?.enumerateStatistics(from: since, to: until) { s, _ in out.append((s.startDate, s)) }
                cont.resume(returning: out)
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
