import UIKit
import UserNotifications

/// Rappels des médicaments. Chaque prise a une notification avec « Pris », « Dans 15 min » et « Sauter », répétée deux fois si rien n'est noté.
/// Répondre marche iPhone verrouillé : la réponse attend dans une petite file (sans nom de médicament), rangée à la prochaine ouverture.
@MainActor
final class Rappels: NSObject {
    static let ici = Rappels()
    private nonisolated static let prefixe = "traitement-", categorie = "traitement"
    private let centre = UNUserNotificationCenter.current()
    private let d = UserDefaults.standard

    /// iOS garde 64 notifications par appli : celles-ci, les 4 de « Bouger », et de la place pour les reports.
    static let moments = 40, repetes = 6, pauses = [10, 30]

    var discret: Bool { d.bool(forKey: "rappelDiscret") }

    /// À faire au lancement, même en arrière-plan : iOS livre la réponse tout de suite.
    func installe() {
        centre.delegate = self
        let a = { (id: String, t: String, s: String, o: UNNotificationActionOptions) in UNNotificationAction(identifier: id, title: t, options: o, icon: .init(systemImageName: s)) }
        centre.setNotificationCategories([UNNotificationCategory(identifier: Self.categorie, actions: [a("pris", "Pris", "checkmark", []), a("tard", "Dans 15 min", "clock", []), a("saute", "Sauter", "forward.end", [])], intentIdentifiers: [])])
    }

    static func demande() async -> Bool { (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])) ?? false }
    static func refuses() async -> Bool { await UNUserNotificationCenter.current().notificationSettings().authorizationStatus == .denied }

    // MARK: Réponses

    struct Reponse: Codable, Equatable { let ids: [String], jour: String, minute: Int, saute: Bool, t: Double }
    private var file: [Reponse] {
        get { d.data(forKey: "prisesEnAttente").flatMap { try? JSONDecoder().decode([Reponse].self, from: $0) } ?? [] }
        set { d.set(newValue.isEmpty ? nil : try? JSONEncoder().encode(newValue), forKey: "prisesEnAttente") }
    }

    /// Range ce qui a été répondu dans les notifications. La file n'est vidée qu'une fois le tout enregistré.
    func videLaFile() async {
        let l = file
        guard !l.isEmpty else { return }
        let a = l.map { ["ids": $0.ids, "jour": $0.jour, "minute": $0.minute, "saute": $0.saute, "t": Int($0.t * 1000)] as [String: Any] }
        guard (try? await Moteur.appel("traitement.notes", ["l": a])) != nil else { return }
        file.removeAll { l.contains($0) }
    }

    private func repond(_ action: String, _ n: UNNotificationContent, _ id: String) async {
        let i = n.userInfo
        guard let ids = i["ids"] as? [String], let jour = i["jour"] as? String, let minute = i["minute"] as? Int else { return }
        switch action {
        case "pris", "saute":
            file.append(Reponse(ids: ids, jour: jour, minute: minute, saute: action == "saute", t: Date().timeIntervalSince1970))
            await oublie(jour, minute)
            await Modele.ici.suitTraitements(siOuvert: true)
            // iOS rendort l'appli dès la fin de cette fonction : les rappels doivent être en place avant
            await attend()
        case "tard":
            await oublie(jour, minute)
            guard let c = n.mutableCopy() as? UNMutableNotificationContent else { return }
            try? await centre.add(UNNotificationRequest(identifier: Self.nom(jour, minute) + "s", content: c, trigger: UNTimeIntervalNotificationTrigger(timeInterval: 15 * 60, repeats: false)))
        default:
            Modele.ici.ouvreTraitements()
        }
    }

    // MARK: Programmer

    private nonisolated static func nom(_ jour: String, _ minute: Int) -> String { "\(prefixe)\(jour)_\(minute)-" }
    private static func moment(_ id: String) -> (jour: String, minute: Int)? {
        guard id.hasPrefix(prefixe) else { return nil }
        let p = id.dropFirst(prefixe.count).split(separator: "_")
        guard p.count == 2, let m = Int(p[1].prefix { $0.isNumber }) else { return nil }
        return (String(p[0]), m)
    }

    private func oublie(_ jour: String, _ minute: Int) async {
        let n = Self.nom(jour, minute)
        centre.removePendingNotificationRequests(withIdentifiers: await centre.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(n) })
        centre.removeDeliveredNotifications(withIdentifiers: await centre.deliveredNotifications().map(\.request.identifier).filter { $0.hasPrefix(n) })
    }

    /// Aligne les notifications sur les traitements. Une seule passe à la fois, la dernière l'emporte.
    func programme() {
        encore?.cancel()
        encore = Task {
            guard let prevus = await Moteur.page("traitement.rappels")?.l, !Task.isCancelled, let page = await Moteur.page("traitement.page"), !Task.isCancelled else { return }
            await range(prevus, page)
        }
    }
    private var encore: Task<Void, Never>?
    /// Jusqu'à ce que les rappels soient en place.
    func attend() async { await encore?.value }

    private func range(_ prevus: [J], _ page: J) async {
        let auj = Jour.texte(Jour.aujourdhui), c = Jour.cal.dateComponents([.hour, .minute], from: Date()), ici = (c.hour ?? 0) * 60 + (c.minute ?? 0)
        // Un moment passé garde ses relances tant qu'une de ses prises n'est pas notée
        let restent = Set(page.prises.l.filter { ["maintenant", "retard"].contains($0.etat.t) }.map { Self.nom($0.jour.t, $0.minute.i) })
        let passe = { (id: String) in Self.moment(id).map { $0.jour < auj || ($0.jour == auj && $0.minute <= ici) } ?? false }
        let garde = { (id: String) in passe(id) && restent.contains { id.hasPrefix($0) } }
        var voulus: [UNNotificationRequest] = []
        func ajoute(_ id: String, _ n: UNNotificationContent, _ quand: Date) {
            // En heure locale, sans fuseau : 8 h reste 8 h en voyage
            voulus.append(UNNotificationRequest(identifier: id, content: n, trigger: UNCalendarNotificationTrigger(dateMatching: Jour.cal.dateComponents([.year, .month, .day, .hour, .minute], from: quand), repeats: false)))
        }
        for (i, r) in prevus.prefix(Self.moments).enumerated() {
            guard let jour = r.jour.dt, let t = Jour.cal.date(bySettingHour: r.minute.i / 60, minute: r.minute.i % 60, second: 0, of: jour) else { continue }
            let n = UNMutableNotificationContent(), textes = r["textes"].textes
            n.title = discret ? "C'est l'heure" : textes.count == 1 ? textes[0] : "\(textes.count) médicaments à prendre"
            n.body = discret ? (textes.count == 1 ? "Un médicament à prendre." : "\(textes.count) médicaments à prendre.") : textes.count == 1 ? "Prévu à \(r.heure.t)." : textes.joined(separator: "\n")
            n.sound = .default; n.categoryIdentifier = Self.categorie; n.threadIdentifier = Self.categorie
            n.userInfo = ["ids": r.ids.textes, "jour": r.jour.t, "minute": r.minute.i]
            for (k, plus) in ([0] + (i < Self.repetes ? Self.pauses : [])).enumerated() { ajoute(Self.nom(r.jour.t, r.minute.i) + "\(k)", n, t.addingTimeInterval(Double(plus) * 60)) }
        }
        // Sans ouvrir l'appli, les rappels ont une fin : la dernière notification le dit
        if prevus.count > Self.moments, let d = prevus[Self.moments - 1].jour.dt, let t = Jour.cal.date(bySettingHour: prevus[Self.moments - 1].minute.i / 60, minute: prevus[Self.moments - 1].minute.i % 60, second: 0, of: d) {
            let n = UNMutableNotificationContent()
            n.title = "Ouvrez Moni-vie pour garder vos rappels"; n.body = "Vos prochains rappels seront programmés à l'ouverture."; n.sound = .default
            ajoute(Self.prefixe + "fin", n, t.addingTimeInterval(60))
        }
        // Seules les différences sont écrites : coupé au milieu, rien ne manque
        let la = Dictionary(await centre.pendingNotificationRequests().filter { $0.identifier.hasPrefix(Self.prefixe) }.map { ($0.identifier, $0) }, uniquingKeysWith: { $1 })
        let livrees = await centre.deliveredNotifications().map(\.request.identifier).filter { $0.hasPrefix(Self.prefixe) }
        guard !Task.isCancelled else { return }
        let noms = Set(voulus.map(\.identifier))
        centre.removePendingNotificationRequests(withIdentifiers: la.keys.filter { !garde($0) && !noms.contains($0) })
        centre.removeDeliveredNotifications(withIdentifiers: livrees.filter { !garde($0) })
        for r in voulus {
            if let a = la[r.identifier], a.content.title == r.content.title, a.content.body == r.content.body, a.content.userInfo["ids"] as? [String] == r.content.userInfo["ids"] as? [String], (a.trigger as? UNCalendarNotificationTrigger)?.dateComponents == (r.trigger as? UNCalendarNotificationTrigger)?.dateComponents { continue }
            try? await centre.add(r)
            if Task.isCancelled { return }
        }
    }

    /// Ce qui est programmé, en clair (essais).
    func etat() async -> [String] { await centre.pendingNotificationRequests().map { "\($0.identifier) \($0.content.title) | \($0.content.body.replacingOccurrences(of: "\n", with: " + "))" }.sorted() }
    #if DEBUG
    func essaie(_ action: String, _ r: UNNotificationRequest) async { await repond(action, r.content, r.identifier) }
    #endif
}

extension Rappels: UNUserNotificationCenterDelegate {
    nonisolated func userNotificationCenter(_ c: UNUserNotificationCenter, willPresent n: UNNotification) async -> UNNotificationPresentationOptions { [.banner, .list, .sound] }
    nonisolated func userNotificationCenter(_ c: UNUserNotificationCenter, didReceive r: UNNotificationResponse) async {
        guard r.notification.request.content.categoryIdentifier == Self.categorie else { return }
        let (a, n, id) = (r.actionIdentifier, r.notification.request.content, r.notification.request.identifier)
        await repond(a, n, id)
    }
}
