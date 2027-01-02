#if DEBUG
import MoniKit
import UIKit
import UserNotifications

/// Données inventées, pour les essais et les captures au simulateur (« -demo »). Absentes des versions publiées.
enum Demo {
    static func sante() -> Data {
        var b = ExportBuilder(), graine: UInt64 = 42
        func h(_ a: Double, _ z: Double) -> Double { graine = graine &* 6364136223846793005 &+ 1442695040888963407; return a + (z - a) * Double(graine >> 33) / Double(1 << 31) }
        let cal = Calendar.current, auj = cal.startOfDay(for: Date()), q = "HKQuantityTypeIdentifier"
        b.me(birth: DateComponents(year: 1992, month: 4, day: 18), male: true)
        b.record(type: q + "Height", unit: "cm", value: "174", start: cal.date(byAdding: .day, value: -300, to: auj)!, end: cal.date(byAdding: .day, value: -300, to: auj)!, source: "Santé")
        b.goals(move: 520, exercise: 30, stand: 12)
        for i in (0..<400).reversed() {
            let d = cal.date(byAdding: .day, value: -i, to: auj)!, part = i == 0 ? 0.6 : 1.0, forme = 1 - Double(i) / 1600
            let pas = h(5200, 13500) * forme * part * (i < 7 ? 1.25 : 1)
            func somme(_ t: String, _ u: String, _ v: Double) { b.dayStat(type: q + t, day: d, unit: u, sum: v) }
            func moy(_ t: String, _ u: String, _ v: Double) { b.dayStat(type: q + t, day: d, unit: u, avg: v) }
            somme("StepCount", "count", pas.rounded()); somme("DistanceWalkingRunning", "m", pas * 0.74); somme("ActiveEnergyBurned", "kcal", pas * 0.048 + 90); somme("BasalEnergyBurned", "kcal", 1650)
            somme("AppleExerciseTime", "min", (pas / 260).rounded()); somme("FlightsClimbed", "count", h(2, 14).rounded()); somme("TimeInDaylight", "min", h(15, 110))
            var dormi = 0.0, t = d.addingTimeInterval(h(-75, -10) * 60)
            for (k, m) in [("Core", 45.0), ("Deep", 38), ("Core", 50), ("REM", 22), ("Awake", 3), ("Core", 62), ("Deep", 24), ("REM", 34), ("Core", 58), ("Awake", 5), ("REM", 40), ("Core", 36)] {
                let m = m * h(0.8, 1.25), f = t.addingTimeInterval(m * 60)
                b.record(type: "HKCategoryTypeIdentifierSleepAnalysis", value: "HKCategoryValueSleepAnalysis" + (k == "Awake" ? "Awake" : "Asleep" + k), start: t, end: f, source: "Apple Watch")
                if k != "Awake" { dormi += m }
                t = f
            }
            moy("RestingHeartRate", "count/min", 55 + (1 - forme) * 30 - (dormi - 420) * 0.02 + h(-1.6, 1.6)); moy("HeartRateVariabilitySDNN", "ms", 50 * forme + (dormi - 420) * 0.09 + h(-7, 7))
            moy("RespiratoryRate", "count/min", h(13.4, 14.8)); moy("AppleSleepingWristTemperature", "degC", h(35.2, 35.7)); moy("OxygenSaturation", "%", h(0.96, 0.986));
            b.dayStat(type: q + "HeartRateVariabilitySDNN.nuit", day: d, unit: "ms", avg: 58 * forme + (dormi - 420) * 0.09 + h(-6, 6)); b.dayStat(type: q + "OxygenSaturation.nuit", day: d, unit: "%", avg: h(0.955, 0.975), min: h(0.91, 0.94))
            b.dayStat(type: "Montre", day: d, unit: "count", avg: i < 120 ? 802 : 717)
            moy("WalkingSpeed", "km/hr", h(4.9, 5.5))
            b.dayStat(type: q + "HeartRate", day: d, unit: "count/min", avg: h(68, 79), min: h(47, 53), max: h(118, 172))
            if i % 3 == 0 { b.record(type: q + "BodyMass", unit: "kg", value: String(73 + (1 - forme) * 12 + h(-0.3, 0.3)), start: d.addingTimeInterval(27000), end: d.addingTimeInterval(27000), source: "Balance") }
            if i % 9 == 0 { for (t, v) in [("BloodPressureSystolic", h(114, 125)), ("BloodPressureDiastolic", h(72, 79))] { b.record(type: q + t, unit: "mmHg", value: String(v), start: d.addingTimeInterval(28000), end: d.addingTimeInterval(28000), source: "Tensiomètre") } }
            if i < 60, i > 0 {
                var k = 0.0
                for (heure, nom, repas, x) in [(8, "Flocons d'avoine", "Breakfast", 410.0), (12, "Poulet, riz, brocolis", "Lunch", 690), (16, "Pomme, amandes", "Snack", 240), (20, "Saumon, pâtes", "Dinner", 680)] {
                    let v = (x * h(0.85, 1.2)).rounded(); k += v
                    b.food(start: d.addingTimeInterval(Double(heure) * 3600), source: "Appli de repas", name: nom, meal: repas, values: [("kcal", v), ("protein", v * 0.055), ("carbs", v * 0.11), ("fat", v * 0.036), ("fiber", v * 0.012)])
                }
                somme("DietaryEnergyConsumed", "kcal", k); somme("DietaryProtein", "g", k * 0.055); somme("DietaryCarbohydrates", "g", k * 0.11); somme("DietaryFatTotal", "g", k * 0.036); somme("DietaryFiber", "g", k * 0.012)
            }
            for x in 7..<(i == 0 ? 14 : 23) {
                let t = d.addingTimeInterval(Double(x) * 3600)
                if i < 8, x % 2 == 0 { b.hourStat(type: q + "OxygenSaturation", at: t, unit: "%", avg: h(0.95, 0.99)) }
                if i < 8 { b.hourStat(type: q + "StepCount", at: t, unit: "count", sum: pas / 16 * h(0.2, 1.8)) }
                b.record(type: "HKCategoryTypeIdentifierAppleStandHour", value: "HKCategoryValueAppleStandHour" + (h(0, 1) < 0.75 ? "Stood" : "Idle"), start: t, end: t.addingTimeInterval(3600), source: "Apple Watch")
            }
            if i % 3 == 1 {
                let (s, km, min) = [("Running", 8.0, 46.0), ("TraditionalStrengthTraining", 0, 52), ("Cycling", 27, 72)][(i / 3) % 3], a = d.addingTimeInterval(64800), z = a.addingTimeInterval(min * h(0.8, 1.2) * 60)
                b.workout(activityType: "HKWorkoutActivityType" + s, start: a, end: z, source: "Apple Watch", stats: [.init(type: q + "ActiveEnergyBurned", unit: "kcal", sum: min * 9), .init(type: q + "HeartRate", unit: "count/min", average: h(128, 150), maximum: h(162, 184))] + (km > 0 ? [.init(type: q + "DistanceWalkingRunning", unit: "m", sum: km * 1000 * h(0.8, 1.2))] : []))
            }
        }
        return b.finish()
    }

    /// Traitements inventés (noms de substances, pas de marque), avec deux semaines de prises.
    @MainActor static func traitements() async {
        guard Modele.ici.traitement.vide.b else { return }
        let deb = Jour.texte(Jour.plus(Jour.aujourdhui, -20))
        func garde(_ a: [String: Any]) async { do { _ = try await Moteur.appel("traitement.garde", ["traitement": a]) } catch { print("TRAITEMENT \(error)") } }
        await garde(["nom": "Lévothyroxine 75 µg", "substances": ["lévothyroxine sodique"], "unite": "comprimé", "prises": [["minute": 420, "qte": 1]], "semaine": 127, "debut": deb, "pour": "thyroïde", "stock": 22, "par_boite": 30, "rappel": true])
        await garde(["nom": "Vitamine D", "substances": ["colécalciférol"], "unite": "goutte", "prises": [["minute": 750, "qte": 4]], "semaine": 127, "debut": deb, "pour": "", "rappel": true])
        await garde(["nom": "Magnésium", "substances": ["magnésium"], "unite": "gélule", "prises": [["minute": 1230, "qte": 2]], "semaine": 127, "debut": deb, "pour": "sommeil", "rappel": true])
        await garde(["nom": "Paracétamol 1 g", "substances": ["paracétamol"], "unite": "comprimé", "prises": [["minute": 0, "qte": 1]], "semaine": 127, "besoin": true, "max_jour": 3, "ecart": 360, "debut": deb, "pour": "douleur"])
        await Modele.ici.suitTraitements()
        for t in Modele.ici.traitement.actifs.l where !t.besoin.b {
            let l = (1..<20).filter { $0 % 7 != 3 }.map { k in ["ids": [t.id.t], "jour": Jour.texte(Jour.plus(Jour.aujourdhui, -k)), "minute": t.prises.l[0].minute.i, "saute": false, "t": Int(Jour.plus(Jour.aujourdhui, -k).timeIntervalSince1970 * 1000) + t.prises.l[0].minute.i * 60_000] as [String: Any] }
            _ = try? await Moteur.appel("traitement.notes", ["l": l])
        }
        await Modele.ici.suitTraitements()
    }

    /// Ce que les notifications contiennent, puis une réponse « Pris » et un report, sans toucher l'écran.
    @MainActor static func rappels() async {
        _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .provisional])
        await Modele.ici.suitTraitements(); try? await Task.sleep(for: .seconds(8))
        let l = await Rappels.ici.etat(); print("RAPPELS \(l.count)\n" + l.joined(separator: "\n"))
        let c = UNUserNotificationCenter.current(), att = await c.pendingNotificationRequests().filter { $0.identifier.hasPrefix("traitement-2") }.sorted { $0.identifier < $1.identifier }
        guard let r = att.first else { return }
        await Rappels.ici.essaie("tard", r); print("REPORT \(await Rappels.ici.etat().filter { $0.hasPrefix(r.identifier.dropLast()) })")
        await Rappels.ici.essaie("pris", r); try? await Task.sleep(for: .seconds(4))
        print("APRES \(await Rappels.ici.etat().map { $0.split(separator: " ")[0] })  \(Modele.ici.traitement.prises.l.map { $0.nom.t + " " + $0.etat.t })")
    }

    /// Quelques moments notés, aujourd'hui seulement (le moteur date lui-même).
    @MainActor static func ressenti() async {
        guard Modele.ici.soin.bien.aujourdhui.l.isEmpty else { return }
        for a: [String: Any] in [["humeur": 4, "energie": 3, "stress": 2], ["humeur": 2, "note": "Réunion tendue, marche au parc après."]] { await Modele.ici.fait("ressenti.ajoute", a) }
    }

    /// Trois comptes rendus inventés, en PDF, déposés dans le dossier comme le ferait la personne.
    @MainActor static func sang() async {
        // Valeur seule, ou « valeur|unité|référence » quand ce laboratoire écrit autrement ; vide : pas mesuré cette fois
        let l: [(String, String, String, [String])] = [
            ("Hémoglobine", "g/dL", "13,0 - 17,0", ["14,1", "144|g/L|130 - 170", "14,6"]), ("Leucocytes", "G/L", "4,0 - 10,0", ["6,8", "6,1", "6,4"]), ("Plaquettes", "G/L", "150 - 400", ["241", "252", "238"]),
            ("Indice de distribution des globules rouges", "%", "11,5 - 14,5", ["13,1", "", "15,2"]), ("Polynucléaires neutrophiles", "G/L", "1,80 - 7,50", ["3,90", "3,42", "3,61"]),
            ("Ferritine", "µg/L", "30 - 400", ["22", "41", "68"]), ("Vitamine D", "ng/mL", "30 - 60", ["17", "60|nmol/L|75 - 150", "26"]), ("Glycémie à jeun", "g/L", "0,70 - 1,10", ["0,94", "5,1|mmol/L|3,9 - 6,1", "0,92"]),
            ("Cholestérol total", "g/L", "< 2,00", ["2,34", "5,64|mmol/L|< 5,20", "1,92"]), ("Cholestérol LDL", "g/L", "< 1,60", ["1,71", "4,19|mmol/L|< 4,14", "1,28"]), ("Triglycérides", "g/L", "< 1,50", ["1,12", "1,05", "0,98"]),
            ("Créatinine", "mg/L", "7,0 - 12,0", ["9,1", "83|µmol/L|62 - 106", "9,2"]), ("Rapport albumine/créatinine urinaire", "mg/g", "< 30", ["", "12", "< 5"]), ("Acide urique", "µmol/L", "200 - 420", ["448", "455", "462"]),
            ("ALAT", "UI/L", "< 45", ["31", "29", "62"]), ("TSH", "mUI/L", "0,40 - 4,00", ["2,10", "1,95", "2,05"]), ("CRP", "mg/L", "< 5,0", ["2,1", "1,4", "1,8"]), ("Cortisol", "nmol/L", "", ["", "412", "388"]),
        ]
        var urls: [URL] = []
        for (n, date) in ["12/11/2025", "20/05/2026", "14/12/2026"].enumerated() {
            let page = CGRect(x: 0, y: 0, width: 595, height: 842)
            let pdf = UIGraphicsPDFRenderer(bounds: page).pdfData { c in
                c.beginPage()
                func ecrit(_ t: String, _ x: CGFloat, _ y: CGFloat, _ p: CGFloat = 11) { (t as NSString).draw(at: CGPoint(x: x, y: y), withAttributes: [.font: UIFont.systemFont(ofSize: p)]) }
                ecrit("Laboratoire des Essais", 40, 40, 16); ecrit("Compte rendu d'analyses", 40, 64); ecrit("Prélèvement du \(date)", 40, 84)
                ecrit("Analyse", 40, 120); ecrit("Résultat", 300, 120); ecrit("Valeurs de référence", 420, 120)
                for (i, (nom, u, r, v)) in l.enumerated() where !v[n].isEmpty {
                    let y = 146 + CGFloat(i) * 22, x = v[n].split(separator: "|").map(String.init)
                    ecrit(nom, 40, y); ecrit(x[0], 300, y); ecrit(x.count > 1 ? x[1] : u, 350, y); ecrit(x.count > 2 ? x[2] : r, 420, y)
                }
            }
            let u = URL.temporaryDirectory.appending(path: "Prise de sang \(date.replacingOccurrences(of: "/", with: "-")).pdf")
            try? pdf.write(to: u)
            urls.append(u)
        }
        await DossierSang.ici.ajoute(urls)
        print("SANG \(Modele.ici.message ?? "rien") \(DossierSang.ici.soucis.map(\.texte))")
    }
}
#endif
