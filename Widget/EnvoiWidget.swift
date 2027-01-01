import Foundation
import HealthKit
import MoniKit
import Network
import UIKit

/// L'envoi fait par le widget lui-même, appli fermée : les derniers jours seulement, sans les tracés GPS (l'appli les ajoute).
/// iOS n'accorde qu'une trentaine de secondes et peu de mémoire.
enum EnvoiWidget {
    enum Resultat { case envoye, pasEncore, rien, verrouille, absent, ouvrir }

    /// [force] : demandé d'un appui sur le bouton.
    static func passe(force: Bool = false) async -> Resultat {
        let liens = Lien.lit().filter { !$0.ancien }
        guard !liens.isEmpty, let r = Partage.reglages else { return .ouvrir }
        // Le widget a ses propres préférences : la date la plus récente des deux compte, et le suivi du cycle suit l'appli
        UserDefaults.standard.set(r.cycle, forKey: "cycle")
        for l in liens { if let d = r.envois[l.id], d > l.dernierEnvoi ?? .distantPast { l.dernierEnvoi = d } }
        // Le premier envoi (tout l'historique) et un long retard reviennent à l'appli
        let servis = liens.filter { l in r.envois[l.id] != nil && l.dernierEnvoi.map { Date().timeIntervalSince($0) < 8 * 86_400 } ?? false }
        guard !servis.isEmpty else { return .ouvrir }
        guard force || r.actif else { return .pasEncore }
        let pause: TimeInterval = force ? 45 : Double(r.minutes) * 60 - 60
        let cibles = servis.filter { Date().timeIntervalSince($0.dernierEnvoi ?? .distantPast) >= pause }.sorted { ($0.dernierEnvoi ?? .distantPast) > ($1.dernierEnvoi ?? .distantPast) }
        guard !cibles.isEmpty else { return .pasEncore }

        // Dehors, sans Wi-Fi ni VPN, chercher le Mac ne sert presque jamais (sauf partage de connexion) : un essai toutes les 2 heures
        if !force, await mobileSeul() {
            let cle = "essaiMobile", avant = UserDefaults.standard.object(forKey: cle) as? Date ?? .distantPast
            guard abs(avant.timeIntervalSinceNow) > 2 * 3600 else { return .absent }
            UserDefaults.standard.set(Date(), forKey: cle)
        }

        let health = Health()
        guard await health.dejaDemande() else { return .ouvrir }
        var faits = Partage.faits ?? Partage.Faits(), dits: [String] = [], fin = Resultat.absent
        for l in cibles {
            if Task.isCancelled { break }
            do {
                guard let dit = try await envoie(l, health, seul: l.target != .mac || liens.filter { $0.target == .mac }.count == 1) else { if fin != .envoye { fin = .rien }; continue }
                let d = Date()
                l.dernierEnvoi = d; faits.envois[l.id] = d
                dits.append("\(l.titre) : \(dit)"); fin = .envoye
            } catch let e as HKError where e.code == .errorDatabaseInaccessible { return .verrouille
            } catch LinkError.notFound { continue
            } catch { if !Task.isCancelled { dits.append("\(l.titre) : \(error.localizedDescription)") } }
        }
        if !dits.isEmpty {
            faits.journal = Array(([Envoi(date: Date(), raison: .widget, resultat: dits.joined(separator: " · "), reussi: fin == .envoye)] + faits.journal).prefix(20))
            Partage.faits = faits
        }
        return fin
    }

    private static func mobileSeul() async -> Bool {
        for await p in NWPathMonitor() { return p.status != .satisfied || !(p.usesInterfaceType(.wifi) || p.usesInterfaceType(.wiredEthernet) || p.usesInterfaceType(.other)) }
        return false
    }

    /// nil : Santé n'a rien donné. Un envoi vide effacerait les derniers jours sur l'autre appareil.
    private static func envoie(_ l: Lien, _ health: Health, seul: Bool) async throws -> String? {
        var link = Link(pairing: l.pairing, target: l.target, seul: seul)
        try await link.locate()
        let cal = Calendar.current
        let debut = cal.startOfDay(for: cal.date(byAdding: .day, value: -1, to: l.dernierEnvoi ?? Date())!)
        let depuis = cal.date(byAdding: .day, value: -1, to: debut)!
        let p = l.target == .sport ? try await health.buildSport(since: depuis) { _ in } : try await health.buildMain(since: depuis, mac: l.target == .mac) { _ in }
        guard p.records > 0 else { return nil }
        try Task.checkCancellation()
        return try await link.send(zip: Zip.make([("apple_health_export/export.xml", p.xml)]), tracks: false, device: UIDevice.current.name, since: ExportBuilder().day(debut))
    }

    /// Au bout de [s] secondes, on arrête proprement : iOS couperait net.
    static func auPlus(_ s: Double, _ travail: @escaping @Sendable () async -> Resultat) async -> Resultat {
        let t = Task { await travail() }
        let garde = Task { try await Task.sleep(for: .seconds(s)); t.cancel() }
        defer { garde.cancel() }
        return await t.value
    }
}
