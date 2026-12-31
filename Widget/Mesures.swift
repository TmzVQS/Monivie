import Foundation
import HealthKit

/// Les chiffres du jour, lus dans Santé par le widget ; la récupération, l'entraînement et la nuit viennent des calculs de l'appli.
struct Mesures: Codable {
    var jour = Calendar.current.startOfDay(for: Date())
    var pas, distance, kcal, minutes, pouls, sommeil: Double?
    var butKcal, butMinutes: Double?

    private static let cle = "mesures"
    static var gardees: Mesures? {
        guard let d = UserDefaults.standard.data(forKey: cle), let m = try? JSONDecoder().decode(Mesures.self, from: d), Calendar.current.isDateInToday(m.jour) else { return nil }
        return m
    }

    /// iPhone verrouillé, Santé ne répond pas : les derniers chiffres du jour restent.
    static func lit() async -> Mesures {
        let s = HKHealthStore(), cal = Calendar.current, now = Date(), jour = cal.startOfDay(for: now)
        func jourDe(_ id: HKQuantityTypeIdentifier, _ u: HKUnit, _ o: HKStatisticsOptions = .cumulativeSum) async -> Double? {
            await withCheckedContinuation { c in
                s.execute(HKStatisticsQuery(quantityType: HKQuantityType(id), quantitySamplePredicate: HKQuery.predicateForSamples(withStart: jour, end: now), options: o) { _, r, _ in
                    c.resume(returning: (o == .cumulativeSum ? r?.sumQuantity() : r?.averageQuantity())?.doubleValue(for: u))
                })
            }
        }
        async let a = jourDe(.stepCount, .count()), b = jourDe(.distanceWalkingRunning, .meterUnit(with: .kilo)), c = jourDe(.activeEnergyBurned, .kilocalorie())
        async let e = jourDe(.appleExerciseTime, .minute()), f = jourDe(.restingHeartRate, HKUnit.count().unitDivided(by: .minute()), .discreteAverage)
        async let n = nuit(s, jour), g = Health().goals()
        let v = gardees
        var m = Mesures()
        (m.pas, m.distance, m.kcal, m.minutes, m.pouls, m.sommeil) = await (a ?? v?.pas, b ?? v?.distance, c ?? v?.kcal, e ?? v?.minutes, f ?? v?.pouls, n ?? v?.sommeil)
        let buts = await g
        m.butKcal = buts.map(\.0) ?? v?.butKcal; m.butMinutes = buts.map(\.1) ?? v?.butMinutes
        if let d = try? JSONEncoder().encode(m) { UserDefaults.standard.set(d, forKey: cle) }
        return m
    }

    /// Minutes dormies entre hier 18 h et aujourd'hui 14 h. La montre et l'iPhone notent parfois la même heure : comptée une fois.
    private static func nuit(_ s: HKHealthStore, _ jour: Date) async -> Double? {
        let p = HKQuery.predicateForSamples(withStart: jour.addingTimeInterval(-6 * 3600), end: jour.addingTimeInterval(14 * 3600), options: .strictStartDate)
        let dort = Set(HKCategoryValueSleepAnalysis.allAsleepValues.map(\.rawValue))
        let l: [HKCategorySample] = await withCheckedContinuation { c in
            s.execute(HKSampleQuery(sampleType: HKCategoryType(.sleepAnalysis), predicate: p, limit: 1000, sortDescriptors: [NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: true)]) { _, r, _ in c.resume(returning: r as? [HKCategorySample] ?? []) })
        }
        return union(l.filter { dort.contains($0.value) }.map { ($0.startDate, $0.endDate) })
    }

    static func union(_ l: [(Date, Date)]) -> Double? {
        var total = 0.0, fin = Date.distantPast
        for (a, z) in l.sorted(by: { $0.0 < $1.0 }) where z > fin { total += z.timeIntervalSince(max(a, fin)); fin = z }
        return total > 0 ? total / 60 : nil
    }
}

/// Ce qu'une page écrit : la valeur, ce qui va dessous, et une barre s'il y a un but.
struct Chiffre {
    var valeur = "–", dessous = "", part: Double?
    var plein: Bool { valeur != "–" }

    init(_ p: Page, _ m: Mesures, _ b: Partage.Bilan?) {
        func n(_ v: Double, _ dec: Int = 0) -> String { v.formatted(.number.precision(.fractionLength(0...dec)).locale(Locale(identifier: "fr_FR"))) }
        func but(_ v: Double?, _ g: Double?, _ u: String) {
            if let v { valeur = n(v) }
            if let g, g > 0 { dessous = "\(u) sur \(n(g))"; if let v { part = min(1, v / g) } } else { dessous = "\(u) aujourd'hui" }
        }
        func note(_ x: Partage.Note?) {
            if let x { valeur = x.valeur; dessous = x.mot; part = x.part } else { dessous = "Ouvrez Moni-vie" }
        }
        // Un bilan d'hier ne dit rien d'aujourd'hui
        let b = b.flatMap { Calendar.current.isDateInToday($0.date) ? $0 : nil }
        switch p {
        case .pas: if let v = m.pas { valeur = n(v) }; dessous = "pas aujourd'hui"
        case .distance: if let v = m.distance { valeur = n(v, 1) + " km" }; dessous = "à pied aujourd'hui"
        case .activite: but(m.kcal, m.butKcal, "kcal")
        case .exercice: but(m.minutes, m.butMinutes, "min")
        case .pouls: if let v = m.pouls { valeur = n(v) }; dessous = "battements par minute"
        case .sommeil:
            if let v = b?.nuit ?? m.sommeil { let t = Int(v.rounded()); valeur = t < 60 ? "\(t) min" : "\(t / 60) h \(String(format: "%02d", t % 60))" }
            dessous = "la nuit dernière"
        case .recuperation: note(b?.recuperation)
        case .charge: note(b?.charge)
        }
    }
}
