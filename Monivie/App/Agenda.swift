import EventKit
import Foundation

/// Rendez-vous de DomoTech (Mac) dans l'app Calendrier de l'iPhone : un calendrier « DomoTech » à part, tenu à jour par
/// Moni-vie. Seuls les évènements créés par Moni-vie y sont modifiés ou effacés ; les autres calendriers ne sont pas lus.
@MainActor
final class Agenda {
    struct Rdv: Decodable {
        let cle, titre, lieu, notes, debut, fin: String
        let journee: Bool
        let rappels: [Int]
    }
    struct Reponse: Decodable { let etat: String; let empreinte: String?; let evenements: [Rdv]? }

    static let ici = Agenda()
    private let store = EKEventStore()
    private let def = UserDefaults.standard

    /// Option (activée par défaut, dès qu'un Mac est relié). Un seul Mac remplit le calendrier.
    static var actif: Bool { UserDefaults.standard.object(forKey: "agenda") as? Bool ?? true }
    var refuse: Bool { [.denied, .restricted, .writeOnly].contains(EKEventStore.authorizationStatus(for: .event)) }

    /// [demande] : l'appli est à l'écran, iOS peut montrer sa fenêtre d'autorisation.
    func pret(demande: Bool) async -> Bool {
        guard Self.actif else { return false }
        switch EKEventStore.authorizationStatus(for: .event) {
        case .fullAccess: return true
        case .notDetermined: return demande ? ((try? await store.requestFullAccessToEvents()) ?? false) : false
        default: return false
        }
    }

    /// Empreinte de ce qui est déjà là ; vide si le calendrier a été effacé (il sera refait).
    var empreinte: String { calendrier() == nil ? "" : def.string(forKey: "agendaEmpreinte") ?? "" }

    private static let marque = "domotech://rdv/"
    private static func lien(_ cle: String) -> URL? {
        URL(string: marque + Data(cle.utf8).base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: ""))
    }

    private func calendrier() -> EKCalendar? { def.string(forKey: "agendaId").flatMap { store.calendar(withIdentifier: $0) } }

    private func cree() throws -> EKCalendar {
        // Appli réinstallée : reprend le calendrier déjà fait, reconnu à ses évènements marqués (jamais un autre du même nom)
        let debut = Date().addingTimeInterval(-30 * 86_400), fin = Date().addingTimeInterval(365 * 86_400)
        for c in store.calendars(for: .event) where c.title == "DomoTech" && c.allowsContentModifications {
            let l = store.events(matching: store.predicateForEvents(withStart: debut, end: fin, calendars: [c]))
            if !l.isEmpty, l.allSatisfy({ $0.url?.absoluteString.hasPrefix(Self.marque) == true }) { def.set(c.calendarIdentifier, forKey: "agendaId"); return c }
        }
        // Là où vont déjà les nouveaux évènements (souvent iCloud), sinon sur l'iPhone seulement
        let sources = [store.defaultCalendarForNewEvents?.source].compactMap { $0 } + store.sources.filter { $0.sourceType == .calDAV } + store.sources.filter { $0.sourceType == .local }
        var derniere: Error = EKError(.calendarHasNoSource)
        for s in sources {
            let c = EKCalendar(for: .event, eventStore: store)
            c.title = "DomoTech"; c.source = s; c.cgColor = CGColor(red: 0.29, green: 0.23, blue: 0.65, alpha: 1)
            do { try store.saveCalendar(c, commit: true); def.set(c.calendarIdentifier, forKey: "agendaId"); return c } catch { derniere = error }
        }
        throw derniere
    }

    private static let format: DateFormatter = {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd'T'HH:mm"; return f
    }()

    /// Rend le calendrier identique à [liste]. Renvoie le nombre d'évènements ajoutés, changés ou effacés.
    @discardableResult
    func applique(_ liste: [Rdv], empreinte: String) throws -> Int {
        store.refreshSourcesIfNecessary()
        let c = try calendrier() ?? cree()
        Self.format.timeZone = .current
        let debut = Date().addingTimeInterval(-31 * 86_400), fin = Date().addingTimeInterval(367 * 86_400)
        var la: [String: EKEvent] = [:]
        var enTrop: [EKEvent] = []
        for e in store.events(matching: store.predicateForEvents(withStart: debut, end: fin, calendars: [c])) {
            guard let u = e.url?.absoluteString, u.hasPrefix(Self.marque) else { continue }
            if la[u] == nil { la[u] = e } else { enTrop.append(e) }
        }
        var n = 0
        for r in liste {
            guard let u = Self.lien(r.cle), let d = Self.format.date(from: r.debut), let f = Self.format.date(from: r.fin) else { continue }
            let vieux = la.removeValue(forKey: u.absoluteString)
            let e = vieux ?? EKEvent(eventStore: store)
            let alarmes = r.rappels.map { TimeInterval(-$0 * 60) }.sorted()
            // Une journée entière est rendue par iOS avec sa propre heure de fin : seuls les jours comptent
            let jours = Calendar.current
            let memeHeure = r.journee ? (vieux.map { jours.isDate($0.startDate, inSameDayAs: d) && jours.isDate($0.endDate, inSameDayAs: f) } ?? false) : (vieux?.startDate == d && vieux?.endDate == f)
            if vieux != nil, memeHeure, e.title == r.titre, (e.location ?? "") == r.lieu, (e.notes ?? "") == r.notes, e.isAllDay == r.journee,
               (e.alarms ?? []).map(\.relativeOffset).sorted() == alarmes { continue }
            e.calendar = c; e.url = u
            e.title = r.titre; e.location = r.lieu.isEmpty ? nil : r.lieu; e.notes = r.notes.isEmpty ? nil : r.notes
            e.isAllDay = r.journee; e.startDate = d; e.endDate = max(f, d)
            e.alarms = alarmes.isEmpty ? nil : alarmes.map { EKAlarm(relativeOffset: $0) }
            try store.save(e, span: .thisEvent, commit: false)
            n += 1
        }
        // Effacés sur le Mac ; les plus anciens que ce que le Mac envoie restent
        for e in enTrop + la.values where e.startDate > Date().addingTimeInterval(-29 * 86_400) { try store.remove(e, span: .thisEvent, commit: false); n += 1 }
        do { try store.commit() } catch { store.reset(); throw error }
        def.set(empreinte, forKey: "agendaEmpreinte")
        return n
    }

    /// Option coupée : retire ce que Moni-vie a mis (et le calendrier, s'il n'y reste rien).
    func retire() {
        defer { oublie() }
        guard EKEventStore.authorizationStatus(for: .event) == .fullAccess, let c = calendrier() else { return }
        var reste = false
        // iOS ne cherche que sur 4 ans à la fois
        for e in store.events(matching: store.predicateForEvents(withStart: Date().addingTimeInterval(-2 * 365 * 86_400), end: Date().addingTimeInterval(400 * 86_400), calendars: [c])) {
            if e.url?.absoluteString.hasPrefix(Self.marque) == true { try? store.remove(e, span: .thisEvent, commit: false) } else { reste = true }
        }
        try? store.commit()
        if !reste { try? store.removeCalendar(c, commit: true); def.removeObject(forKey: "agendaId") }
    }

    func oublie() { def.removeObject(forKey: "agendaEmpreinte") }
}

#if DEBUG
extension Agenda {
    /// « -agenda-essai » : ajout, rien à refaire, changement, suppression, évènement personnel gardé, appli réinstallée.
    func essai() async {
        guard await pret(demande: true) else { print("ESSAI-AGENDA refusé"); return }
        retire()
        let j = Self.format.string(from: Date().addingTimeInterval(86_400)).prefix(10)
        func r(_ cle: String, _ t: String, _ a: String, _ b: String, jour: Bool = false, _ rappels: [Int] = []) -> Rdv { Rdv(cle: cle, titre: t, lieu: "Lyon", notes: "", debut: "\(j)T\(a)", fin: "\(j)T\(b)", journee: jour, rappels: rappels) }
        let un = r("a", "Dentiste", "09:30", "10:15", [15, 1440]), fete = r("b|é/+", "Congé", "00:00", "00:00", jour: true, [-540]), trois = r("c", "Sans durée", "12:00", "12:00")
        func passe(_ l: [Rdv]) -> String { do { return "\(try applique(l, empreinte: "x"))" } catch { return "\(error)" } }
        print("ESSAI-AGENDA ajout", passe([un, fete, trois]), "refait", passe([un, fete, trois]), "changé", passe([r("a", "Dentiste", "10:30", "11:00", [15]), fete, trois]))
        let c = calendrier()!, perso = EKEvent(eventStore: store)
        perso.calendar = c; perso.title = "À moi"; perso.startDate = Date(); perso.endDate = Date().addingTimeInterval(60)
        try? store.save(perso, span: .thisEvent)
        print("ESSAI-AGENDA effacé", passe([fete]), "reste", store.events(matching: store.predicateForEvents(withStart: Date().addingTimeInterval(-86_400), end: Date().addingTimeInterval(4 * 86_400), calendars: [c])).map { "\($0.title!) \($0.isAllDay) \(($0.alarms ?? []).map(\.relativeOffset))" })
        try? store.remove(perso, span: .thisEvent)
        let id = c.calendarIdentifier
        def.removeObject(forKey: "agendaId")
        print("ESSAI-AGENDA réinstallée", passe([fete]), calendrier()?.calendarIdentifier == id)
        retire()
        print("ESSAI-AGENDA retiré", store.calendars(for: .event).filter { $0.title == "DomoTech" }.count)
    }
}
#endif

extension Link {
    /// Rendez-vous du Mac (seulement s'ils ont changé), et dit s'il faut attendre que l'iPhone soit déverrouillé.
    func agenda(empreinte: String?, verrouille: Bool) async throws -> Agenda.Reponse {
        var o: [String: Any] = ["calendrier": empreinte != nil, "verrouille": verrouille]
        o["empreinte"] = empreinte
        return try JSONDecoder().decode(Agenda.Reponse.self, from: try await post("/v2/agenda", body: try JSONSerialization.data(withJSONObject: o), timeout: 20))
    }
}
