import Foundation
import Observation
import Security
import UIKit
import HealthKit
import MoniKit
import WidgetKit

/// État de l'appli : jumelages, envoi en cours, dernier envoi.
@Observable
@MainActor
final class AppModel {
    static let shared = AppModel()

    /// Appareils reliés : DomoTech sur un ou plusieurs Mac (tout), Moni-vie (la santé) et Moni-sport (les entraînements) sur Android.
    private(set) var liens: [Lien] = Lien.lit()
    var anyPaired: Bool { !liens.isEmpty }
    private var usable: [Lien] { liens.filter { !$0.ancien } }
    var macs: [Lien] { liens.filter { $0.target == .mac } }
    func lien(_ id: String) -> Lien? { liens.first { $0.id == id } }
    /// Introuvables au dernier essai (éteints, ailleurs…).
    var absents: Set<String> = []
    var envois = Envoi.lit()
    /// Rendez-vous de DomoTech dans le calendrier de l'iPhone : d'un seul Mac, sinon deux agendas s'y mélangeraient.
    private(set) var agenda: Bool = Agenda.actif
    private var agendaChoisi: String? = UserDefaults.standard.string(forKey: "agendaMac")
    var agendaMac: Lien? { agenda ? macs.first { $0.id == agendaChoisi } ?? macs.first : nil }
    func regleAgenda(_ l: Lien, _ oui: Bool) {
        agenda = oui
        UserDefaults.standard.set(oui, forKey: "agenda")
        guard oui else { Agenda.ici.retire(); return }
        choisitAgenda(l.id)
        Task { await syncAgenda() }
    }
    private func choisitAgenda(_ id: String?) {
        agendaChoisi = id
        UserDefaults.standard.set(id, forKey: "agendaMac")
        Agenda.ici.oublie()
    }
    private var agendaEncore = false
    private var nouveauxEncore = false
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
        didSet { UserDefaults.standard.set(cycle, forKey: "cycle"); confieAuWidget() }
    }
    /** Le widget envoie lui aussi de temps en temps, sans ouvrir l'appli (activé par défaut, sans effet tant qu'il n'est pas posé). */
    var widgetEnvoie: Bool = UserDefaults.standard.object(forKey: "widget") as? Bool ?? true {
        didSet { UserDefaults.standard.set(widgetEnvoie, forKey: "widget"); confieAuWidget() }
    }
    var widgetMinutes: Int = UserDefaults.standard.object(forKey: "widgetMinutes") as? Int ?? 60 {
        didSet { UserDefaults.standard.set(widgetMinutes, forKey: "widgetMinutes"); confieAuWidget() }
    }

    /// Réglages et dates d'envoi pour le widget, qui se redessine s'ils ont changé.
    func confieAuWidget() {
        let r = Partage.Reglages(actif: widgetEnvoie, minutes: widgetMinutes, cycle: cycle,
                                 envois: Dictionary(usable.compactMap { l in l.dernierEnvoi.map { (l.id, $0) } }) { $1 })
        guard r != Partage.reglages else { return }
        Partage.reglages = r
        WidgetCenter.shared.reloadAllTimelines()
    }

    /// Le widget relit les chiffres du jour. iOS compte ces demandes quand l'appli est fermée : au plus une toutes les [pause] minutes.
    func relanceLeWidget(pause: Double) {
        let cle = "widgetRelance", avant = UserDefaults.standard.object(forKey: cle) as? Date ?? .distantPast
        guard abs(avant.timeIntervalSinceNow) >= pause * 60 else { return }
        UserDefaults.standard.set(Date(), forKey: cle)
        WidgetCenter.shared.reloadAllTimelines()
    }

    /// Ce que le widget a envoyé pendant que l'appli dormait : dates et journal repris.
    private func reprendLeWidget() {
        guard let f = Partage.faits else { return }
        for l in liens { if let d = f.envois[l.id], d > l.dernierEnvoi ?? .distantPast { l.dernierEnvoi = d } }
        envois = Envoi.reprend(f.journal)
        if let e = f.journal.first(where: \.reussi), e.date > lastSent ?? .distantPast {
            lastSent = e.date; lastSummary = e.resultat
            UserDefaults.standard.set(lastSent, forKey: "dernierEnvoi"); UserDefaults.standard.set(lastSummary, forKey: "resume")
        }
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
        Reveil.ici.signal = { [weak self] id, quoi in
            guard let self else { return }
            if quoi == 1 { await self.backgroundSend(.mac, vers: id) }
            else if self.agendaMac?.id == id { await self.enArrierePlan { await self.syncAgenda() } }
        }
        if !macs.isEmpty { Reveil.ici.suit(liens) }
    }

    /// Juste après un redémarrage, l'appli peut être réveillée avant que le trousseau soit lisible.
    private func relit() {
        defer { reprendLeWidget() }
        guard liens.isEmpty else { return }
        liens = Lien.lit()
        if !macs.isEmpty { Reveil.ici.suit(liens) }
    }

    /// Appareils servis il y a plus de [pause] secondes, le plus récemment joint d'abord (iOS peut couper avant la fin).
    private func enRetard(_ pause: TimeInterval) -> [Lien] {
        usable.filter { $0.dernierEnvoi.map { Date().timeIntervalSince($0) >= pause } ?? true }.sorted { ($0.dernierEnvoi ?? .distantPast) > ($1.dernierEnvoi ?? .distantPast) }
    }

    /// Santé signale un changement. Elle le fait aussi à chaque ouverture de l'appli : appli ouverte,
    /// on suit donc le réglage « Envoyer à l'ouverture » (au plus une fois par heure) ; appli fermée (réveillée par Santé), on envoie.
    func healthChanged() async {
        if UIApplication.shared.applicationState != .background { await sendIfDue(); return }
        await backgroundSend(.sante)
        await enArrierePlan { await Modele.ici.auFond() }
        if UIApplication.shared.isProtectedDataAvailable { relanceLeWidget(pause: 25) }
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
    func backgroundSend(_ raison: Raison, vers id: String? = nil) async -> String {
        relit()
        guard !usable.isEmpty else { return "Aucun appareil relié : ouvrez Moni-vie." }
        guard !sending else { return "Un envoi est déjà en cours." }
        // Demandé par quelqu'un : presque toujours. Tout seul : au plus toutes les 15 minutes
        let pause: TimeInterval = raison == .mac || raison == .raccourci ? 45 : 15 * 60
        let cibles = enRetard(pause).filter { id == nil || $0.id == id }
        guard !cibles.isEmpty else { return "Déjà envoyé à l'instant." }
        var dit = ""
        await enArrierePlan { [self] in
            guard UIApplication.shared.isProtectedDataAvailable else {
                // iOS ferme Santé à clé quand l'iPhone est verrouillé ; le calendrier, lui, peut être mis à jour
                await previentVerrouille(cibles)
                dit = "iPhone verrouillé : Santé est illisible, l'envoi se fera plus tard."
                note(raison, dit, false)
                return
            }
            dit = await send(raison, vers: cibles)
        }
        TachesDeFond.prevoit()
        return dit
    }

    private func note(_ r: Raison, _ t: String, _ ok: Bool) { envois = Envoi.ajoute(Envoi(date: Date(), raison: r, resultat: t, reussi: ok)) }

    /// Rendez-vous du Mac choisi vers le calendrier de l'iPhone.
    func syncAgenda() async {
        guard let l = agendaMac else { return }
        // Un envoi en cours s'en occupe déjà ; un changement arrivé entre-temps est repris à la fin
        if sending { agendaEncore = true; return }
        guard let link = await joint(l) else { return }
        await syncAgenda(link)
    }

    private func joint(_ l: Lien) async -> Link? {
        var link = Link(pairing: l.pairing, target: l.target, seul: l.target != .mac || macs.count == 1)
        return (try? await link.locate()) != nil ? link : nil
    }

    /// Les Mac qui attendent la santé savent ainsi qu'il faut patienter, au lieu de croire l'iPhone absent.
    private func previentVerrouille(_ l: [Lien]) async {
        for m in l where m.target == .mac {
            guard let link = await joint(m) else { continue }
            if agendaMac?.id == m.id { await syncAgenda(link, verrouille: true) } else { _ = try? await link.agenda(empreinte: nil, verrouille: true) }
        }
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

    /// Jumelage réussi (code vérifié sur les deux écrans). Un Mac s'ajoute aux autres ; relié une deuxième fois, il se remplace.
    func paired(_ p: Pairing, target: Target) {
        let nouveau = Lien(target: target, pairing: p)
        // Son premier envoi est complet : rien à rattraper
        UserDefaults.standard.set(true, forKey: "nuitsAuMac")
        let vieux = liens.filter { $0.target == target && (target != .mac || $0.memeAppareil(p)) }
        let agendaDessus = vieux.contains { $0.id == agendaMac?.id }
        vieux.forEach { $0.oublie() }
        if let i = liens.firstIndex(where: { x in vieux.contains { $0.id == x.id } }) { liens[i] = nouveau } else { liens.append(nouveau) }
        liens.sort { Target.allCases.firstIndex(of: $0.target)! < Target.allCases.firstIndex(of: $1.target)! }
        garde(target)
        error = nil
        // Le prochain envoi part tout de suite, avec tout l'historique pour cet appareil
        nouveau.oublie()
        if target == .mac {
            if agendaDessus || macs.count == 1 { choisitAgenda(nouveau.id) } else if agendaChoisi == nil { choisitAgenda(macs.first?.id) }
            Reveil.ici.suit(liens)
        }
    }

    private func garde(_ t: Target) {
        if t == .mac { Keychain.save(macs: macs.map(\.pairing)) }
        else if let l = liens.first(where: { $0.target == t }) { Keychain.save(l.pairing, t) } else { Keychain.delete(t) }
    }

    func unpair(_ l: Lien) {
        let source = agendaMac?.id == l.id
        l.oublie()
        liens.removeAll { $0.id == l.id }
        absents.remove(l.id)
        garde(l.target)
        if l.target == .mac {
            // Le calendrier continue avec un autre Mac, s'il y en a un
            if source { choisitAgenda(macs.first?.id); if !macs.isEmpty { Task { await syncAgenda() } } }
            Reveil.ici.suit(liens)
        }
        confieAuWidget()
        if liens.isEmpty {
            lastSent = nil; lastSummary = ""
            UserDefaults.standard.removeObject(forKey: "dernierEnvoi"); UserDefaults.standard.removeObject(forKey: "resume")
        }
    }

    /// À l'ouverture : envoi automatique si le dernier date d'il y a plus de 10 minutes, sinon au moins le calendrier.
    func sendIfDue() async {
        relit()
        if !macs.isEmpty { Reveil.ici.suit(liens) }
        confieAuWidget()
        guard !usable.isEmpty, !sending else { return }
        let l = autoSend ? enRetard(600) : []
        if !l.isEmpty { await send(.ouverture, vers: l) }
        if let a = agendaMac, !l.contains(where: { $0.id == a.id }) { await syncAgenda() }
    }

    /// Après un jumelage : seulement à l'appareil qui vient d'arriver.
    func sendNew() async {
        // Un envoi en cours (à un autre appareil) finit d'abord
        if sending { nouveauxEncore = true; return }
        await send(.main, vers: usable.filter { $0.dernierEnvoi == nil })
    }

    /// Envoie à chaque appli reliée : tout à DomoTech sur Mac ; la santé à Moni-vie, les entraînements et leurs tracés à Moni-sport.
    /// Le résultat (en clair) va aussi dans le journal ; seul un envoi à la main affiche une alerte si l'appareil est absent.
    @discardableResult
    func send(_ raison: Raison = .main, vers cibles: [Lien]? = nil) async -> String {
        let r = await envoie(raison, cibles ?? usable)
        if !r.0.isEmpty { note(raison, r.0, r.1) }
        confieAuWidget()
        if nouveauxEncore { nouveauxEncore = false; await sendNew() }
        if agendaEncore { agendaEncore = false; await syncAgenda() }
        return r.0
    }

    private func envoie(_ raison: Raison, _ targets: [Lien]) async -> (String, Bool) {
        let ferme = UIApplication.shared.applicationState == .background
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
        var absent = 0, graves: [String] = []
        for (i, t) in targets.enumerated() {
            let base = Double(i) / Double(targets.count), span = 1 / Double(targets.count)
            do {
                parts.append(try await send(to: t, partiel: ferme) { [weak self] f in self?.progress = base + span * f })
                t.dernierEnvoi = Date()
                absents.remove(t.id)
            } catch {
                let dit = t.target == .mac && macs.count > 1 ? "\(t.nom) : \(error.localizedDescription)" : error.localizedDescription
                problems.append(dit)
                if case LinkError.notFound = error { absent += 1; absents.insert(t.id) } else { graves.append(dit) }
            }
        }
        progress = 1
        if !parts.isEmpty {
            lastSent = Date(); lastSummary = parts.joined(separator: " · ")
            UserDefaults.standard.set(lastSent, forKey: "dernierEnvoi"); UserDefaults.standard.set(lastSummary, forKey: "resume")
        }
        if Task.isCancelled { return (parts.isEmpty ? "Coupé par iOS avant la fin, on réessaiera." : lastSummary, !parts.isEmpty) }
        // Envoi automatique et appareil absent, ou appli fermée : pas d'alerte, on réessaiera
        // (un appareil absent pendant que les autres sont servis : la liste des appareils le montre)
        if !problems.isEmpty, !ferme, absent < problems.count || (raison == .main && parts.isEmpty) { error = (parts.isEmpty ? problems : graves).joined(separator: "\n") }
        return ((parts + problems).joined(separator: " · "), !parts.isEmpty)
    }

    /// Vers le Mac seulement : l'objectif de la semaine, et les moments notés si la personne l'a accepté (sinon le Mac efface sa copie).
    private func avecRessenti(_ xml: Data) async -> Data {
        guard await Modele.ici.ouvre(), let x = try? await Moteur.appel("ressenti.envoi", ["partage": UserDefaults.standard.bool(forKey: "partageRessenti")]).s else { return xml }
        return ExportBuilder.ajoute(x, a: xml)
    }

    /// Un envoi vers une appli ; [progress] de 0 à 1.
    private func send(to l: Lien, partiel: Bool, progress: @escaping (Double) -> Void) async throws -> String {
        let t = l.target, n = l.titre
        step = "Recherche de \(n)…"
        var link = Link(pairing: l.pairing, target: t, seul: t != .mac || macs.count == 1)
        try await link.locate()
        // Nouvelle adresse sur le Wi-Fi : gardée (sauf s'il vient d'être délié)
        if link.pairing != l.pairing, let i = liens.firstIndex(where: { $0.id == l.id }) { liens[i].pairing = link.pairing; garde(t) }
        if agendaMac?.id == l.id { step = "\(n) : calendrier…"; await syncAgenda(link) }
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-demo") { return try await sendDemo(link, t, n) }
        #endif
        // Tout l'historique au premier envoi puis une fois par mois ; sinon les 7 derniers jours, ou depuis le dernier envoi
        // s'il est plus ancien (Mac resté éteint)
        // (jamais tout l'historique appli fermée : iOS ne laisse qu'une trentaine de secondes)
        let neuf = t == .mac && UserDefaults.standard.integer(forKey: "lectureEnvoyee-" + l.id) < Modele.lecture
        let full = !partiel && (neuf || l.dernierComplet.map { Date().timeIntervalSince($0) > 30 * 86_400 } ?? true)
        let cal = Calendar.current
        let semaine = cal.date(byAdding: .day, value: -7, to: Date())!
        let fromDay = cal.startOfDay(for: min(semaine, l.dernierEnvoi.flatMap { cal.date(byAdding: .day, value: -1, to: $0) } ?? semaine))
        let since = full ? health.store.earliestPermittedSampleDate() : cal.date(byAdding: .day, value: -1, to: fromDay)!
        let partial = full ? nil : ExportBuilder().day(fromDay)
        let device = UIDevice.current.name
        if t == .vie {
            let main = try await health.buildMain(since: since) { [weak self] s in self?.step = "Moni-vie : " + s }
            progress(0.6)
            step = "Moni-vie : envoi des mesures (\(main.records) éléments)…"
            let summary = try await link.send(zip: Zip.make([("apple_health_export/export.xml", main.xml)]), tracks: false, device: device, since: partial)
            if full { l.dernierComplet = Date() }
            return "Moni-vie : " + summary
        }
        // Moni-sport et DomoTech : l'envoi principal, puis les tracés GPS qu'ils n'ont pas encore
        let known = try await link.knownTracks()
        let say: @MainActor (String) -> Void = { [weak self] s in self?.step = "\(n) : " + s }
        let main: Health.Paquet
        if t == .mac { main = try await health.paquet(since: since, progress: say) }
        else { main = try await health.buildSport(since: since, progress: say) }
        step = "\(n) : envoi (\(main.records) éléments)…"
        var summary = try await link.send(zip: Zip.make([("apple_health_export/export.xml", t == .mac ? await avecRessenti(main.xml) : main.xml)]), tracks: false, device: device, since: partial)
        if full { l.dernierComplet = Date(); if t == .mac { UserDefaults.standard.set(Modele.lecture, forKey: "lectureEnvoyee-" + l.id) } }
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
    func sendDemo(_ link: Link, _ t: Target, _ n: String) async throws -> String {
        // « -tout » : les 400 jours inventés, avec vitamines, symptômes et alertes, par le même chemin qu'un vrai envoi
        if t == .mac, ProcessInfo.processInfo.arguments.contains("-tout") { return try await link.send(zip: Zip.make([("apple_health_export/export.xml", await avecRessenti(Demo.sante()))]), tracks: false, device: "iPhone (essai)", since: nil) }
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
                for i in 0..<30 {
                    let d = cal.date(byAdding: .day, value: -i, to: cal.startOfDay(for: Date()))!
                    for (h, nom, repas, k) in [(8, "Flocons d'avoine, banane", "Petit déjeuner", 420.0), (12, "Poulet, riz, brocolis", "Déjeuner", 680), (16, "Yaourt grec, amandes", "Collation", 260), (20, "Saumon, patates douces", "Dîner", 640 + Double(i * 37 % 200))] {
                        b.food(start: d.addingTimeInterval(Double(h) * 3600), source: "Appli de repas (démo)", name: nom, meal: repas, values: [("kcal", k), ("protein", k * 0.07), ("carbs", k * 0.11), ("fat", k * 0.031), ("fiber", k * 0.014)])
                    }
                    b.dayStat(type: "HKQuantityTypeIdentifierDietaryEnergyConsumed", day: d, unit: "kcal", sum: 2000 + Double(i * 37 % 200))
                }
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
        var summary = try await link.send(zip: Zip.make([("apple_health_export/export.xml", t == .mac ? await avecRessenti(b.finish()) : b.finish())]), tracks: false, device: "iPhone (démo)")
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
        return "\(n) : " + summary
    }
}
#endif
