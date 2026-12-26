import Foundation
import Observation
import Security
import UIKit
import HealthKit
import MoniKit

/// État de l'appli : jumelages, envoi en cours, dernier envoi.
@Observable
@MainActor
final class AppModel {
    static let shared = AppModel()

    /// Jumelages, chacun facultatif : DomoTech sur Mac (tout), Moni-vie (la santé) et Moni-sport (les entraînements et leur tracé GPS).
    var pairings: [Target: Pairing] = Dictionary(uniqueKeysWithValues: Target.allCases.compactMap { t in Keychain.load(t).map { (t, $0) } })
    var anyPaired: Bool { !pairings.isEmpty }
    /// Jumelages de l'ancien protocole : plus utilisés, à refaire une fois.
    func outdated(_ t: Target) -> Bool { t != .mac && pairings[t].map { ($0.version ?? 1) < 2 } ?? false }
    private var usable: [Target] { Target.allCases.filter { pairings[$0] != nil && !outdated($0) } }
    var envois = Envoi.lit()
    /// Rendez-vous de DomoTech dans le calendrier de l'iPhone.
    var agenda: Bool = Agenda.actif {
        didSet {
            UserDefaults.standard.set(agenda, forKey: "agenda")
            if agenda { Task { await syncAgenda() } } else { Agenda.ici.retire() }
        }
    }
    private var agendaEncore = false
    var sending = false
    var step = ""
    var progress: Double = 0
    /** Relié à l'instant : envoyer dès que l'écran de jumelage est fermé. */
    var pendingFirstSend = false
    var lastSent: Date? = UserDefaults.standard.object(forKey: "dernierEnvoi") as? Date
    var lastSummary: String = UserDefaults.standard.string(forKey: "resume") ?? ""
    var error: String?
    var autoSend: Bool = UserDefaults.standard.object(forKey: "auto") as? Bool ?? true {
        didSet { UserDefaults.standard.set(autoSend, forKey: "auto") }
    }
    /** Suivi du cycle menstruel (désactivé par défaut). */
    var cycle: Bool = UserDefaults.standard.bool(forKey: "cycle") {
        didSet { UserDefaults.standard.set(cycle, forKey: "cycle") }
    }
    /** Option : envoi régulier quand l'iPhone est en charge et sur le Wi-Fi (activé par défaut). */
    var nightSend: Bool = UserDefaults.standard.object(forKey: "nuit") as? Bool ?? true {
        didSet { UserDefaults.standard.set(nightSend, forKey: "nuit"); TachesDeFond.prevoit() }
    }

    let health = Health()

    init() {
        // Nouveaux entraînements ou mesures : Santé réveille l'appli, qui envoie (si Android est joignable)
        health.watch { [weak self] in await self?.healthChanged() }
        // Le Mac fait signe par Bluetooth : à préparer dès le lancement, iOS rouvre l'appli pour ça
        Reveil.ici.signal = { [weak self] quoi in
            guard let self else { return }
            if quoi == 2 { await self.enArrierePlan { await self.syncAgenda() } } else { await self.backgroundSend(.mac) }
        }
        Reveil.ici.suit(pairings[.mac])
    }

    /// Dernier envoi complet (tout l'historique), par appli : un par mois, sinon seulement les 7 derniers jours.
    private static func fullKey(_ t: Target) -> String { switch t { case .mac: "dernierCompletMac"; case .vie: "dernierComplet"; case .sport: "dernierCompletSport" } }
    private func lastFull(_ t: Target) -> Date? { UserDefaults.standard.object(forKey: Self.fullKey(t)) as? Date }

    /// Santé signale un changement. Elle le fait aussi à chaque ouverture de l'appli : appli ouverte,
    /// on suit donc le réglage « Envoyer à l'ouverture » (au plus une fois par heure) ; appli fermée (réveillée par Santé), on envoie.
    func healthChanged() async {
        if UIApplication.shared.applicationState != .background { await sendIfDue(); return }
        await backgroundSend(.sante)
    }

    /// Demande à iOS le temps de finir. Sans gestionnaire d'expiration, il tuerait l'appli si le travail dépassait le temps
    /// accordé : le travail est alors annulé proprement (on réessaiera à la prochaine occasion) et la tâche rendue une seule fois.
    private func enArrierePlan(_ travail: @escaping @MainActor () async -> Void) async {
        var id = UIBackgroundTaskIdentifier.invalid
        let work = Task { @MainActor in await travail() }
        id = UIApplication.shared.beginBackgroundTask(withName: "envoi-sante") {
            work.cancel()
            MainActor.assumeIsolated {
                if id != .invalid { UIApplication.shared.endBackgroundTask(id); id = .invalid }
            }
        }
        await withTaskCancellationHandler { await work.value } onCancel: { work.cancel() }
        if id != .invalid { UIApplication.shared.endBackgroundTask(id); id = .invalid }
    }

    /// Envoi appli fermée (pas d'alerte : le résultat va dans le journal). Renvoie ce qui s'est passé, en clair.
    @discardableResult
    func backgroundSend(_ raison: Raison) async -> String {
        guard !usable.isEmpty else { return "Aucun appareil relié : ouvrez Moni-vie." }
        guard !sending else { return "Un envoi est déjà en cours." }
        // Demandé par quelqu'un : presque toujours. Tout seul : au plus toutes les 15 minutes
        let pause: TimeInterval = raison == .mac || raison == .raccourci ? 45 : 15 * 60
        if let d = lastSent, Date().timeIntervalSince(d) < pause { return "Déjà envoyé à l'instant." }
        var dit = ""
        await enArrierePlan { [self] in
            guard UIApplication.shared.isProtectedDataAvailable else {
                // iOS ferme Santé à clé quand l'iPhone est verrouillé ; le calendrier, lui, peut être mis à jour
                await syncAgenda(verrouille: true)
                dit = "iPhone verrouillé : Santé est illisible, l'envoi se fera plus tard."
                note(raison, dit, false)
                return
            }
            dit = await send(raison)
        }
        TachesDeFond.prevoit()
        return dit
    }

    private func note(_ r: Raison, _ t: String, _ ok: Bool) { envois = Envoi.ajoute(Envoi(date: Date(), raison: r, resultat: t, reussi: ok)) }

    /// Rendez-vous du Mac vers le calendrier de l'iPhone.
    func syncAgenda(verrouille: Bool = false) async {
        guard let p = pairings[.mac] else { return }
        // Un envoi en cours s'en occupe déjà ; un changement arrivé entre-temps est repris à la fin
        if sending { agendaEncore = true; return }
        var link = Link(pairing: p, target: .mac)
        guard (try? await link.locate()) != nil else { return }
        await syncAgenda(link, verrouille: verrouille)
    }

    private func syncAgenda(_ link: Link, verrouille: Bool = false) async {
        let pret = await Agenda.ici.pret(demande: UIApplication.shared.applicationState == .active)
        guard pret || verrouille else { return }
        guard let r = try? await link.agenda(empreinte: pret ? Agenda.ici.empreinte : nil, verrouille: verrouille), r.etat == "pret", let l = r.evenements, let e = r.empreinte else { return }
        do {
            let n = try Agenda.ici.applique(l, empreinte: e)
            if n > 0 { note(UIApplication.shared.applicationState == .active ? .ouverture : .mac, "Calendrier : \(n) rendez-vous mis à jour", true) }
        } catch { note(.mac, "Calendrier : " + error.localizedDescription, false) }
    }

    /// Jumelage réussi (code vérifié sur les deux écrans).
    func paired(_ p: Pairing, target: Target) {
        Keychain.save(p, target)
        pairings[target] = p
        error = nil
        if target == .mac { UserDefaults.standard.set(true, forKey: "relieMac"); Agenda.ici.oublie(); Reveil.ici.suit(p) }
        // Le prochain envoi part tout de suite, avec tout l'historique pour cette appli
        lastSent = nil
        UserDefaults.standard.removeObject(forKey: "dernierEnvoi"); UserDefaults.standard.removeObject(forKey: Self.fullKey(target))
    }

    func unpair(_ t: Target) {
        Keychain.delete(t)
        pairings[t] = nil
        UserDefaults.standard.removeObject(forKey: Self.fullKey(t))
        if t == .mac { UserDefaults.standard.set(false, forKey: "relieMac"); Agenda.ici.oublie(); Reveil.ici.suit(nil) }
        if pairings.isEmpty {
            lastSent = nil; lastSummary = ""
            UserDefaults.standard.removeObject(forKey: "dernierEnvoi"); UserDefaults.standard.removeObject(forKey: "resume")
        }
    }

    /// À l'ouverture : envoi automatique si le dernier date d'il y a plus de 10 minutes, sinon au moins le calendrier.
    func sendIfDue() async {
        guard !usable.isEmpty, !sending else { return }
        if !autoSend || lastSent.map({ Date().timeIntervalSince($0) < 600 }) ?? false { await syncAgenda(); return }
        await send(.ouverture)
    }

    /// Envoie à chaque appli reliée : tout à DomoTech sur Mac ; la santé à Moni-vie, les entraînements et leurs tracés à Moni-sport.
    /// Le résultat (en clair) va aussi dans le journal ; seul un envoi à la main affiche une alerte si l'appareil est absent.
    @discardableResult
    func send(_ raison: Raison = .main) async -> String {
        let r = await envoie(raison)
        if !r.0.isEmpty { note(raison, r.0, r.1) }
        if agendaEncore { agendaEncore = false; await syncAgenda() }
        return r.0
    }

    private func envoie(_ raison: Raison) async -> (String, Bool) {
        let ferme = UIApplication.shared.applicationState == .background
        let targets = usable
        guard !targets.isEmpty, !sending else { return ("", false) }
        sending = true; error = nil; progress = 0
        UIApplication.shared.isIdleTimerDisabled = true
        defer { sending = false; step = ""; UIApplication.shared.isIdleTimerDisabled = false }
        do {
            step = "Accès à Santé…"
            #if DEBUG
            let demo = ProcessInfo.processInfo.arguments.contains("-demo")
            #else
            let demo = false
            #endif
            if !demo {
                try await health.authorize(background: ferme) { [weak self] in
                    self?.step = "Autorisez l'accès à Santé dans la fenêtre d'iOS…"
                }
            }
        } catch {
            if !ferme { self.error = error.localizedDescription }
            return (error.localizedDescription, false)
        }
        var parts: [String] = [], problems: [String] = []
        var absent = 0
        for (i, t) in targets.enumerated() {
            let base = Double(i) / Double(targets.count), span = 1 / Double(targets.count)
            do {
                parts.append(try await send(to: t, partiel: ferme) { [weak self] f in self?.progress = base + span * f })
            } catch {
                if case LinkError.notFound = error { absent += 1 }
                problems.append(error.localizedDescription)
            }
        }
        progress = 1
        if !parts.isEmpty {
            lastSent = Date(); lastSummary = parts.joined(separator: " · ")
            UserDefaults.standard.set(lastSent, forKey: "dernierEnvoi"); UserDefaults.standard.set(lastSummary, forKey: "resume")
        }
        if Task.isCancelled { return (parts.isEmpty ? "Coupé par iOS avant la fin, on réessaiera." : lastSummary, !parts.isEmpty) }
        // Envoi automatique et appareil absent, ou appli fermée : pas d'alerte, on réessaiera
        if !problems.isEmpty, raison == .main || !(ferme || absent == problems.count) { error = problems.joined(separator: "\n") }
        return ((parts + problems).joined(separator: " · "), !parts.isEmpty)
    }

    /// Un envoi vers une appli ; [progress] de 0 à 1.
    private func send(to t: Target, partiel: Bool, progress: @escaping (Double) -> Void) async throws -> String {
        guard var p = pairings[t] else { return "" }
        step = "Recherche de \(t.appName)…"
        var link = Link(pairing: p, target: t)
        try await link.locate()
        if link.pairing != p { p = link.pairing; Keychain.save(p, t); pairings[t] = p }
        if t == .mac { step = "DomoTech : calendrier…"; await syncAgenda(link) }
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-demo") { return try await sendDemo(link, t) }
        #endif
        // Tout l'historique au premier envoi puis une fois par mois ; sinon les 7 derniers jours
        // (jamais tout l'historique appli fermée : iOS ne laisse qu'une trentaine de secondes)
        let full = !partiel && (lastFull(t).map { Date().timeIntervalSince($0) > 30 * 86_400 } ?? true)
        let cal = Calendar.current
        let fromDay = cal.startOfDay(for: cal.date(byAdding: .day, value: -7, to: Date())!)
        let since = full ? health.store.earliestPermittedSampleDate() : cal.date(byAdding: .day, value: -1, to: fromDay)!
        let partial = full ? nil : ExportBuilder().day(fromDay)
        let device = UIDevice.current.name
        if t == .vie {
            let main = try await health.buildMain(since: since) { [weak self] s in self?.step = "Moni-vie : " + s }
            progress(0.6)
            step = "Moni-vie : envoi des mesures (\(main.records) éléments)…"
            let summary = try await link.send(zip: Zip.make([("apple_health_export/export.xml", main.xml)]), tracks: false, device: device, since: partial)
            if full { UserDefaults.standard.set(Date(), forKey: Self.fullKey(t)) }
            return "Moni-vie : " + summary
        }
        // Moni-sport et DomoTech : l'envoi principal, puis les tracés GPS qu'ils n'ont pas encore
        let n = t.appName
        let known = try await link.knownTracks()
        let say: (String) -> Void = { [weak self] s in self?.step = "\(n) : " + s }
        let main = t == .mac ? try await health.buildMain(since: since, mac: true, progress: say) : try await health.buildSport(since: since, progress: say)
        step = "\(n) : envoi (\(main.records) éléments)…"
        var summary = try await link.send(zip: Zip.make([("apple_health_export/export.xml", main.xml)]), tracks: false, device: device, since: partial)
        if full { UserDefaults.standard.set(Date(), forKey: Self.fullKey(t)) }
        progress(0.3)
        step = "\(n) : recherche des tracés GPS…"
        var missing: [HKWorkout] = []
        for w in main.workouts where !known.contains(workoutID(start: w.startDate)) {
            if await health.hasRoute(w) { missing.append(w) }
        }
        var sent = 0
        for chunk in stride(from: 0, to: missing.count, by: 20).map({ Array(missing[$0..<min($0 + 20, missing.count)]) }) {
            step = "\(n) : tracés GPS \(sent)/\(missing.count)…"
            let r = try await health.buildRoutes(chunk)
            if r.count > 0 { _ = try await link.send(zip: r.zip, tracks: true, device: device) }
            sent += chunk.count
            progress(0.3 + 0.7 * Double(sent) / Double(max(missing.count, 1)))
        }
        if !missing.isEmpty { summary += ", \(missing.count) tracé\(missing.count > 1 ? "s" : "") GPS ajouté\(missing.count > 1 ? "s" : "")" }
        return "\(n) : " + summary
    }
}

#if DEBUG
extension AppModel {
    /// Envoi de démonstration (simulateur, sans données de Santé), le réseau et le chiffrement étant réels.
    /// Moni-vie : 30 jours de pas et de pouls, et une course ; Moni-sport : la course et son tracé.
    func sendDemo(_ link: Link, _ t: Target) async throws -> String {
        var b = ExportBuilder()
        let cal = Calendar.current
        if t != .sport {
            for i in 0..<30 {
                let d = cal.date(byAdding: .day, value: -i, to: cal.startOfDay(for: Date()))!
                b.dayStat(type: "HKQuantityTypeIdentifierStepCount", day: d, unit: "count", sum: Double(6000 + (i * 397) % 6000))
                b.dayStat(type: "HKQuantityTypeIdentifierHeartRate", day: d, unit: "count/min", avg: 68, min: 50, max: 150)
                b.dayStat(type: "HKQuantityTypeIdentifierRestingHeartRate", day: d, unit: "count/min", avg: 54 + Double(i % 5))
                let coucher = cal.date(byAdding: .minute, value: -30, to: d)!
                for (k, v) in ["AsleepCore", "AsleepDeep", "AsleepCore", "AsleepREM", "Awake", "AsleepCore", "AsleepREM"].enumerated() {
                    b.record(type: "HKCategoryTypeIdentifierSleepAnalysis", value: "HKCategoryValueSleepAnalysis" + v, start: coucher.addingTimeInterval(Double(k) * 3600), end: coucher.addingTimeInterval(Double(k + 1) * 3600), source: "Apple Watch (démo)")
                }
            }
            if t == .mac {
                b.goals(move: 520, exercise: 30, stand: 12)
                for h in 8..<20 { b.hourStat(type: "HKQuantityTypeIdentifierStepCount", at: cal.date(byAdding: .hour, value: h - 24, to: cal.startOfDay(for: Date()))!, unit: "count", sum: Double(300 + h * 41)) }
            }
        }
        let start = cal.date(byAdding: .hour, value: -20, to: Date())!, end = start.addingTimeInterval(1800)
        let stats: [ExportBuilder.Stat] = [.init(type: "HKQuantityTypeIdentifierActiveEnergyBurned", unit: "kcal", sum: 380),
                                           .init(type: "HKQuantityTypeIdentifierDistanceWalkingRunning", unit: "m", sum: 5100),
                                           .init(type: "HKQuantityTypeIdentifierHeartRate", unit: "count/min", average: 148, maximum: 171),
                                           .init(type: "HKQuantityTypeIdentifierRunningPower", unit: "W", average: 245, maximum: 410)]
        b.workout(activityType: "HKWorkoutActivityTypeRunning", start: start, end: end, source: "Apple Watch (démo)", stats: stats,
                  metadata: [("HKElevationAscended", "4523 cm")])
        step = "\(t.appName) : envoi…"
        var summary = try await link.send(zip: Zip.make([("apple_health_export/export.xml", b.finish())]), tracks: false, device: "iPhone (démo)")
        if t != .vie, !(try await link.knownTracks()).contains(workoutID(start: start)) {
            var pts: [RoutePoint] = []
            for i in 0..<300 {
                let x = Double(i)
                let lat: Double = 45.899 - x * 0.00009
                let lon: Double = 6.1296 + sin(x / 40) * 0.002
                let ele: Double = 450 + Double(i % 100) * 0.4
                let hr: Double = 140 + Double(i % 30)
                pts.append(RoutePoint(time: start.addingTimeInterval(x * 6), lat: lat, lon: lon, ele: ele, hr: hr))
            }
            var tr = ExportBuilder()
            tr.workout(activityType: "HKWorkoutActivityTypeRunning", start: start, end: end, source: "Apple Watch (démo)", stats: stats,
                       routePath: "workout-routes/route_demo.gpx", metadata: [("HKElevationAscended", "4523 cm")])
            _ = try await link.send(zip: Zip.make([("apple_health_export/export.xml", tr.finish()), ("workout-routes/route_demo.gpx", GPX.make(name: "Course", points: pts))]),
                                    tracks: true, device: "iPhone (démo)")
            summary += ", 1 tracé GPS ajouté"
        }
        return "\(t.appName) : " + summary
    }
}
#endif

/// Le jumelage (et sa clé) dans le trousseau de l'iPhone, jamais dans les fichiers de l'appli.
enum Keychain {
    private static func base(_ t: Target) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "io.github.tmzvqs.monivie", kSecAttrAccount as String: t.keychainAccount]
    }

    static func save(_ p: Pairing, _ t: Target) {
        guard let d = try? JSONEncoder().encode(p) else { return }
        SecItemDelete(base(t) as CFDictionary)
        var q = base(t)
        q[kSecValueData as String] = d
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(q as CFDictionary, nil)
    }

    static func load(_ t: Target) -> Pairing? {
        var q = base(t)
        q[kSecReturnData as String] = true
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return try? JSONDecoder().decode(Pairing.self, from: d)
    }

    static func delete(_ t: Target) { SecItemDelete(base(t) as CFDictionary) }
}
