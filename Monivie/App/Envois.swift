import AppIntents
import BackgroundTasks
import Foundation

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
