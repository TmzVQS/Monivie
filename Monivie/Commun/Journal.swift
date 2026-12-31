import Foundation

/// Pourquoi un envoi est parti (ou n'a pas pu partir).
enum Raison: String, Codable {
    case main, ouverture, sante, regulier, nuit, mac, raccourci, widget
    var texte: String {
        switch self {
        case .main: "à la main"
        case .ouverture: "à l'ouverture"
        case .sante: "tout seul, nouvelles données"
        case .regulier: "tout seul"
        case .nuit: "tout seul, en charge"
        case .mac: "demandé par le Mac"
        case .raccourci: "par un raccourci"
        case .widget: "par le widget"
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
        return garde(l)
    }
    private static func garde(_ e: [Envoi]) -> [Envoi] {
        let l = Array(e.prefix(40))
        if let d = try? JSONEncoder().encode(l) { UserDefaults.standard.set(d, forKey: cle) }
        return l
    }
    /// Les envois faits par le widget, remis à leur place dans le journal de l'appli.
    static func reprend(_ n: [Envoi]) -> [Envoi] {
        let l = lit(), plus = n.filter { x in !l.contains { $0.date == x.date } }
        return plus.isEmpty ? l : garde((l + plus).sorted { $0.date > $1.date })
    }
}
