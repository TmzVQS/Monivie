import AppIntents
import Foundation

/// Une page du widget : une mesure à la fois.
enum Page: String, CaseIterable, Codable {
    case pas, recuperation, sommeil, activite, exercice, distance, pouls, charge

    var nom: String {
        switch self {
        case .pas: "Pas"; case .recuperation: "Récupération"; case .sommeil: "Sommeil"; case .activite: "Bouger"
        case .exercice: "M'entraîner"; case .distance: "Distance"; case .pouls: "Pouls au repos"; case .charge: "Entraînement"
        }
    }
    var symbole: String {
        switch self {
        case .pas: "figure.walk"; case .recuperation: "bolt.heart.fill"; case .sommeil: "bed.double.fill"; case .activite: "flame.fill"
        case .exercice: "figure.run"; case .distance: "map.fill"; case .pouls: "heart.fill"; case .charge: "chart.bar.fill"
        }
    }

    /// Ce qui parle le plus à cette heure : la nuit et la forme le matin, le mouvement dans la journée, le bilan le soir.
    static func moment(_ heure: Int) -> [Page] {
        switch heure {
        case 4..<11: [.sommeil, .recuperation, .pouls, .charge]
        case 11..<18: [.pas, .activite, .distance, .exercice]
        default: [.pas, .activite, .exercice, .charge]
        }
    }
}

enum Rythme: String, AppEnum {
    case heure, quart, main
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Défilement"
    static let caseDisplayRepresentations: [Rythme: DisplayRepresentation] = [.heure: "Selon l'heure", .quart: "Tout, chaque quart d'heure", .main: "Avec les flèches seulement"]
}

/// Quelle page montrer, et quand. iOS n'accepte aucun glissement du doigt dans un widget : des flèches, et un défilement prévu d'avance.
enum Defilement {
    static let pas = 15.0 * 60
    /// Une page choisie avec les flèches reste ce temps-là.
    static let tenue = 10.0 * 60

    /// [pleines] : les pages qui ont quelque chose à montrer ; les autres ne viennent qu'avec les flèches.
    static func page(_ choisies: [Page], pleines: Set<Page>, rythme: Rythme, main: (page: Page, date: Date)?, le d: Date, cal: Calendar = .current) -> Page {
        let m = main.flatMap { choisies.contains($0.page) && cal.isDate($0.date, inSameDayAs: d) ? $0 : nil }
        if let m, rythme == .main || d.timeIntervalSince(m.date) < tenue { return m.page }
        let utiles = choisies.filter(pleines.contains), base = utiles.isEmpty ? choisies : utiles
        guard rythme != .main else { return base.first ?? .pas }
        let duMoment = rythme == .heure ? Page.moment(cal.component(.hour, from: d)).filter(base.contains) : []
        let l = duMoment.isEmpty ? base : duMoment
        guard !l.isEmpty else { return .pas }
        return l[Int(d.timeIntervalSince(cal.startOfDay(for: d)) / pas) % l.count]
    }

    /// Les instants où la page peut changer, jusqu'à [fin] et jamais au-delà de minuit : les chiffres sont ceux du jour.
    static func instants(de d: Date, a fin: Date, main: Date?, cal: Calendar = .current) -> [Date] {
        let jour = cal.startOfDay(for: d), minuit = cal.date(byAdding: .day, value: 1, to: jour)!, borne = min(fin, minuit)
        var l = [d], t = jour.addingTimeInterval((floor(d.timeIntervalSince(jour) / pas) + 1) * pas)
        while t < borne { l.append(t); t += pas }
        if let r = main?.addingTimeInterval(tenue), r > d, r < borne { l.append(r) }
        return Array(Set(l)).sorted()
    }

    // Page choisie avec les flèches : gardée par réglage, car iOS ne dit pas quel widget est touché
    static func choisie(_ cle: String) -> (page: Page, date: Date)? {
        guard let s = UserDefaults.standard.string(forKey: "page." + cle), let p = Page(rawValue: s), let d = UserDefaults.standard.object(forKey: "pageLe." + cle) as? Date else { return nil }
        return (p, d)
    }
    static func choisit(_ p: Page, _ cle: String) {
        UserDefaults.standard.set(p.rawValue, forKey: "page." + cle); UserDefaults.standard.set(Date(), forKey: "pageLe." + cle)
        UserDefaults.standard.set(Date(), forKey: "touche")
    }
    /// Une flèche vient d'être touchée : la page change tout de suite, l'envoi attendra.
    static var vientDeToucher: Bool { (UserDefaults.standard.object(forKey: "touche") as? Date).map { abs($0.timeIntervalSinceNow) < 4 } ?? false }
}

/// Les flèches ‹ et ›.
struct ChangerDePage: AppIntent {
    static let title: LocalizedStringResource = "Changer de mesure"
    static let isDiscoverable = false
    @Parameter(title: "Page") var page: String
    @Parameter(title: "Widget") var cle: String
    init() {}
    init(_ p: Page, _ cle: String) { page = p.rawValue; self.cle = cle }
    func perform() async throws -> some IntentResult {
        if let p = Page(rawValue: page) { Defilement.choisit(p, cle) }
        return .result()
    }
}
