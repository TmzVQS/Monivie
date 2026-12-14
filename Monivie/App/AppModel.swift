import Foundation
import BackgroundTasks
import Observation
import Security
import UIKit
import HealthKit
import MoniKit

/// État de l'appli : jumelage, envoi en cours, dernier envoi.
@Observable
@MainActor
final class AppModel {
    var pairing: Pairing? = Keychain.load()
    var sending = false
    var step = ""
    var progress: Double = 0
    /** Relié à l'instant : envoyer dès que l'écran de jumelage est fermé. */
    var pendingFirstSend = false
    var lastSent: Date? = UserDefaults.standard.object(forKey: "dernierEnvoi") as? Date
    var lastSummary: String = UserDefaults.standard.string(forKey: "resume") ?? ""
    /// Dernier envoi complet (tout l'historique) : un par mois, sinon seulement les 7 derniers jours.
    var lastFull: Date? = UserDefaults.standard.object(forKey: "dernierComplet") as? Date
    var error: String?
    var autoSend: Bool = UserDefaults.standard.object(forKey: "auto") as? Bool ?? true {
        didSet { UserDefaults.standard.set(autoSend, forKey: "auto") }
    }
    /** Option : envoi régulier quand l'iPhone est en charge et sur le Wi-Fi (désactivé par défaut). */
    var cycle: Bool = UserDefaults.standard.bool(forKey: "cycle") {
        didSet { UserDefaults.standard.set(cycle, forKey: "cycle") }
    }
    var nightSend: Bool = UserDefaults.standard.bool(forKey: "nuit") {
        didSet { UserDefaults.standard.set(nightSend, forKey: "nuit"); NightSend.schedule(enabled: nightSend) }
    }

    let health = Health()

    init() {
        // Nouveaux entraînements ou mesures : Santé réveille l'appli, qui envoie (si Android est joignable)
        health.watch { [weak self] in await self?.backgroundSend() }
    }

    /// Envoi discret en arrière-plan (pas d'alerte : on réessaiera à la prochaine occasion).
    func backgroundSend() async {
        guard pairing != nil, !sending else { return }
        if let d = lastSent, Date().timeIntervalSince(d) < 15 * 60 { return }
        let id = UIApplication.shared.beginBackgroundTask(withName: "envoi-sante")
        await send(quietlyIfAbsent: true)
        UIApplication.shared.endBackgroundTask(id)
    }

    /// Jumelage réussi (code vérifié sur les deux écrans).
    func paired(_ p: Pairing) {
        Keychain.save(p)
        pairing = p
        error = nil
        lastSent = nil; lastSummary = ""; lastFull = nil
        UserDefaults.standard.removeObject(forKey: "dernierEnvoi"); UserDefaults.standard.removeObject(forKey: "dernierComplet")
    }

    func pair(link: String) -> String? {
        guard let p = Pairing(link: link) else { return "Ce QR code ne vient pas de Moni-vie (Réglages › iPhone et Apple Watch)." }
        Keychain.save(p)
        pairing = p
        error = nil
        return nil
    }

    func unpair() {
        Keychain.delete()
        pairing = nil
        lastSent = nil; lastSummary = ""
        UserDefaults.standard.removeObject(forKey: "dernierEnvoi"); UserDefaults.standard.removeObject(forKey: "resume")
    }

    /// À l'ouverture : envoi automatique si le dernier date d'il y a plus d'une heure.
    func sendIfDue() async {
        guard autoSend, pairing != nil, !sending else { return }
        if let d = lastSent, Date().timeIntervalSince(d) < 3600 { return }
        await send(quietlyIfAbsent: true)
    }

    /// Mesures et entraînements (tout l'historique, ou les 7 derniers jours), puis les tracés manquants par paquets.
    func send(quietlyIfAbsent: Bool = false) async {
        guard var p = pairing, !sending else { return }
        sending = true; error = nil; progress = 0
        UIApplication.shared.isIdleTimerDisabled = true
        defer { sending = false; step = ""; UIApplication.shared.isIdleTimerDisabled = false }
        do {
            #if DEBUG
            // Versions de test seulement : données inventées, tout le reste (réseau, chiffrement) est réel
            if ProcessInfo.processInfo.arguments.contains("-demo") { try await sendDemo(p); return }
            #endif
            step = "Accès à Santé…"
            try await health.authorize { [weak self] in
                self?.step = "Autorisez l'accès à Santé dans la fenêtre d'iOS…"
            }
            step = "Recherche du téléphone Android…"
            var link = Link(pairing: p)
            try await link.locate()
            if link.pairing != p { p = link.pairing; Keychain.save(p); pairing = p }
            let known = try await link.knownTracks()
            // Tout l'historique au premier envoi puis une fois par mois ; sinon les 7 derniers jours
            let full = lastFull.map { Date().timeIntervalSince($0) > 30 * 86_400 } ?? true
            let cal = Calendar.current
            let fromDay = cal.startOfDay(for: cal.date(byAdding: .day, value: -7, to: Date())!)
            let since = full ? health.store.earliestPermittedSampleDate() : cal.date(byAdding: .day, value: -1, to: fromDay)!
            let main = try await health.buildMain(since: since) { [weak self] s in self?.step = s }
            progress = 0.3
            step = "Envoi des mesures (\(main.records) éléments)…"
            let zip = Zip.make([("apple_health_export/export.xml", main.xml)])
            var summary = try await link.send(zip: zip, tracks: false, device: UIDevice.current.name,
                                              since: full ? nil : ExportBuilder().day(fromDay))
            if full { lastFull = Date(); UserDefaults.standard.set(lastFull, forKey: "dernierComplet") }
            progress = 0.5
            // Tracés GPS des entraînements qui n'en ont pas encore sur Android
            step = "Recherche des tracés GPS…"
            var missing: [HKWorkout] = []
            for w in main.workouts where !known.contains(workoutID(start: w.startDate)) {
                if await health.hasRoute(w) { missing.append(w) }
            }
            var sent = 0
            for chunk in stride(from: 0, to: missing.count, by: 20).map({ Array(missing[$0..<min($0 + 20, missing.count)]) }) {
                step = "Tracés GPS : \(sent)/\(missing.count)…"
                let r = try await health.buildRoutes(chunk)
                if r.count > 0 { _ = try await link.send(zip: r.zip, tracks: true, device: UIDevice.current.name) }
                sent += chunk.count
                progress = 0.5 + 0.5 * Double(sent) / Double(max(missing.count, 1))
            }
            if !missing.isEmpty { summary += ", \(missing.count) tracé\(missing.count > 1 ? "s" : "") GPS ajouté\(missing.count > 1 ? "s" : "")" }
            progress = 1
            lastSent = Date(); lastSummary = summary
            UserDefaults.standard.set(lastSent, forKey: "dernierEnvoi"); UserDefaults.standard.set(summary, forKey: "resume")
        } catch {
            // Envoi automatique et Android absent : pas d'alerte, on réessaiera
            if quietlyIfAbsent, case LinkError.notFound = error { return }
            self.error = error.localizedDescription
        }
    }
}

#if DEBUG
extension AppModel {
    /// Envoi de démonstration (simulateur, sans données de Santé) : 30 jours de pas et de pouls, une course avec son tracé.
    func sendDemo(_ pairing: Pairing) async throws {
        var link = Link(pairing: pairing)
        step = "Recherche du téléphone Android…"
        try await link.locate()
        let known = try await link.knownTracks()
        var b = ExportBuilder()
        let cal = Calendar.current
        for i in 0..<30 {
            let d = cal.date(byAdding: .day, value: -i, to: cal.startOfDay(for: Date()))!
            b.dayStat(type: "HKQuantityTypeIdentifierStepCount", day: d, unit: "count", sum: Double(6000 + (i * 397) % 6000))
            b.dayStat(type: "HKQuantityTypeIdentifierHeartRate", day: d, unit: "count/min", avg: 68, min: 50, max: 150)
            b.dayStat(type: "HKQuantityTypeIdentifierRestingHeartRate", day: d, unit: "count/min", avg: 54 + Double(i % 5))
        }
        let start = cal.date(byAdding: .hour, value: -20, to: Date())!, end = start.addingTimeInterval(1800)
        let stats: [ExportBuilder.Stat] = [.init(type: "HKQuantityTypeIdentifierActiveEnergyBurned", unit: "kcal", sum: 380),
                                           .init(type: "HKQuantityTypeIdentifierDistanceWalkingRunning", unit: "m", sum: 5100),
                                           .init(type: "HKQuantityTypeIdentifierHeartRate", unit: "count/min", average: 148, maximum: 171)]
        b.workout(activityType: "HKWorkoutActivityTypeRunning", start: start, end: end, source: "Apple Watch (démo)", stats: stats)
        step = "Envoi des mesures…"
        var summary = try await link.send(zip: Zip.make([("apple_health_export/export.xml", b.finish())]), tracks: false, device: "iPhone (démo)")
        progress = 0.5
        if !known.contains(workoutID(start: start)) {
            step = "Tracés GPS : 0/1…"
            var pts: [RoutePoint] = []
            for i in 0..<300 {
                let x = Double(i)
                let lat: Double = 45.899 - x * 0.00009
                let lon: Double = 6.1296 + sin(x / 40) * 0.002
                let ele: Double = 450 + Double(i % 100) * 0.4
                let hr: Double = 140 + Double(i % 30)
                pts.append(RoutePoint(time: start.addingTimeInterval(x * 6), lat: lat, lon: lon, ele: ele, hr: hr))
            }
            var t = ExportBuilder()
            t.workout(activityType: "HKWorkoutActivityTypeRunning", start: start, end: end, source: "Apple Watch (démo)", stats: stats, routePath: "workout-routes/route_demo.gpx")
            _ = try await link.send(zip: Zip.make([("apple_health_export/export.xml", t.finish()), ("workout-routes/route_demo.gpx", GPX.make(name: "Course", points: pts))]),
                                    tracks: true, device: "iPhone (démo)")
            summary += ", 1 tracé GPS ajouté"
        }
        progress = 1
        lastSent = Date(); lastSummary = summary
        UserDefaults.standard.set(lastSent, forKey: "dernierEnvoi"); UserDefaults.standard.set(summary, forKey: "resume")
    }
}
#endif

/// Le jumelage (et sa clé) dans le trousseau de l'iPhone, jamais dans les fichiers de l'appli.
enum Keychain {
    private static let account = "jumelage-android"
    private static let base: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "io.github.tmzvqs.monivie",
                                              kSecAttrAccount as String: account]

    static func save(_ p: Pairing) {
        guard let d = try? JSONEncoder().encode(p) else { return }
        SecItemDelete(base as CFDictionary)
        var q = base
        q[kSecValueData as String] = d
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(q as CFDictionary, nil)
    }

    static func load() -> Pairing? {
        var q = base
        q[kSecReturnData as String] = true
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return try? JSONDecoder().decode(Pairing.self, from: d)
    }

    static func delete() { SecItemDelete(base as CFDictionary) }
}

/// Envoi de nuit (option) : une tâche de fond qu'iOS ne lance que l'iPhone branché et sur le réseau.
enum NightSend {
    static let id = "io.github.tmzvqs.monivie.nuit"

    static func register(_ model: AppModel) {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: id, using: nil) { task in
            guard let task = task as? BGProcessingTask else { task.setTaskCompleted(success: false); return }
            let work = Task { @MainActor in
                await model.backgroundSend()
                task.setTaskCompleted(success: true)
                schedule(enabled: model.nightSend)
            }
            task.expirationHandler = { work.cancel() }
        }
    }

    static func schedule(enabled: Bool) {
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: id)
        guard enabled else { return }
        let r = BGProcessingTaskRequest(identifier: id)
        r.requiresExternalPower = true          // jamais sur batterie
        r.requiresNetworkConnectivity = true
        r.earliestBeginDate = Date().addingTimeInterval(4 * 3600)
        try? BGTaskScheduler.shared.submit(r)
    }
}
