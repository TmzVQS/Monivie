import AppIntents
import BackgroundTasks
import Foundation

/// Pourquoi un envoi est parti (ou n'a pas pu partir).
enum Raison: String, Codable {
    case main, ouverture, sante, regulier, nuit, mac, raccourci
    var texte: String {
        switch self {
        case .main: "à la main"
        case .ouverture: "à l'ouverture"
        case .sante: "tout seul, nouvelles données"
        case .regulier: "tout seul"
        case .nuit: "tout seul, en charge"
        case .mac: "demandé par le Mac"
        case .raccourci: "par un raccourci"
        }
    }
}

/// Journal des derniers envois, appli fermée compris : de quoi vérifier que tout part bien.
struct Envoi: Codable, Identifiable {
    var date: Date
    let raison: Raison
    let resultat: String
    let reussi: Bool
    var id: Date { date }

    private static let cle = "journalEnvois"
    static func lit() -> [Envoi] { UserDefaults.standard.data(forKey: cle).flatMap { try? JSONDecoder().decode([Envoi].self, from: $0) } ?? [] }
    /// Deux échecs identiques de suite n'en font qu'un (iPhone verrouillé, Mac éteint…).
    static func ajoute(_ e: Envoi) -> [Envoi] {
        var l = lit()
        if !e.reussi, let d = l.first, !d.reussi, d.resultat == e.resultat { l[0].date = e.date } else { l.insert(e, at: 0) }
        l = Array(l.prefix(40))
        if let d = try? JSONEncoder().encode(l) { UserDefaults.standard.set(d, forKey: cle) }
        return l
    }
}

/// Tâches de fond : iOS choisit le moment. « actualise » revient dans la journée ; « nuit » demande l'iPhone en charge.
enum TachesDeFond {
    static let nuit = "io.github.tmzvqs.monivie.nuit", actualise = "io.github.tmzvqs.monivie.actualise"

    /// À enregistrer avant la fin du lancement (exigence d'iOS).
    @MainActor static func enregistre() {
        for id in [nuit, actualise] {
            BGTaskScheduler.shared.register(forTaskWithIdentifier: id, using: .main) { task in
                MainActor.assumeIsolated {
                    let model = AppModel.shared
                    prevoit()
                    let work = Task { @MainActor in
                        await model.backgroundSend(id == nuit ? .nuit : .regulier)
                        task.setTaskCompleted(success: !Task.isCancelled)
                    }
                    task.expirationHandler = { work.cancel() }
                }
            }
        }
    }

    @MainActor static func prevoit() {
        let s = BGTaskScheduler.shared, model = AppModel.shared
        s.cancel(taskRequestWithIdentifier: nuit)
        guard model.anyPaired else { s.cancel(taskRequestWithIdentifier: actualise); return }
        let a = BGAppRefreshTaskRequest(identifier: actualise)
        a.earliestBeginDate = Date().addingTimeInterval(3600)
        try? s.submit(a)
        guard model.nightSend else { return }
        let n = BGProcessingTaskRequest(identifier: nuit)
        n.requiresExternalPower = true          // jamais sur batterie
        n.requiresNetworkConnectivity = true
        n.earliestBeginDate = Date().addingTimeInterval(4 * 3600)
        try? s.submit(n)
    }
}

/// « Envoyer ma santé » : pour Siri, le bouton Action, et surtout les automatisations de Raccourcis (chaque jour à telle heure,
/// en arrivant à la maison, en branchant l'iPhone…), sans ouvrir l'appli.
struct EnvoyerMaSante: AppIntent {
    static let title: LocalizedStringResource = "Envoyer ma santé"
    static let description = IntentDescription("Envoie les dernières données de Santé au Mac et au téléphone Android reliés, par le Wi-Fi.")
    static let openAppWhenRun = false

    @MainActor func perform() async throws -> some IntentResult & ProvidesDialog {
        .result(dialog: "\(await AppModel.shared.backgroundSend(.raccourci))")
    }
}

struct Raccourcis: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: EnvoyerMaSante(), phrases: ["Envoyer ma santé avec \(.applicationName)", "Envoie ma santé avec \(.applicationName)"], shortTitle: "Envoyer ma santé", systemImageName: "paperplane.fill")
    }
}
