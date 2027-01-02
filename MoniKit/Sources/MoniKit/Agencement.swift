import Foundation

/// Où va chaque bloc : une liste par page, dans l'ordre choisi par la personne. La dernière page est celle des blocs masqués.
/// Un bloc ajouté par une mise à jour prend sa place d'origine ; un bloc qui n'existe plus disparaît.
public struct Agencement: Equatable {
    public let pages: [String]
    public private(set) var blocs: [String: [String]]

    public init(texte: String, defaut: [(page: String, blocs: [String])]) {
        pages = defaut.map(\.page)
        let connus = Set(defaut.flatMap(\.blocs))
        let garde = (try? JSONDecoder().decode([String: [String]].self, from: Data(texte.utf8))) ?? [:]
        var vus = Set<String>(), r: [String: [String]] = [:]
        for p in pages { r[p] = (garde[p] ?? []).filter { connus.contains($0) && vus.insert($0).inserted } }
        for (page, l) in defaut {
            for (i, b) in l.enumerated() where !vus.contains(b) {
                // Juste après le plus proche de ses voisins d'origine encore sur cette page
                let avant = l[..<i].last { r[page]!.contains($0) }
                let ou = avant.map { r[page]!.firstIndex(of: $0)! + 1 } ?? 0
                r[page]!.insert(b, at: ou); vus.insert(b)
            }
        }
        blocs = r
    }

    public var texte: String {
        let e = JSONEncoder(); e.outputFormatting = .sortedKeys
        return (try? e.encode(blocs)).map { String(decoding: $0, as: UTF8.self) } ?? ""
    }

    /// Les pages l'une sous l'autre, chacune avec son titre : c'est cette liste que l'on réordonne au doigt.
    public enum Ligne: Hashable { case page(String), bloc(String) }
    public var lignes: [Ligne] { pages.flatMap { [.page($0)] + (blocs[$0] ?? []).map { .bloc($0) } } }

    /// Déplacement tel que le donne `onMove`. Déposé au-dessus du premier titre, un bloc va en tête de la première page.
    public mutating func deplace(_ de: IndexSet, vers: Int) {
        var l = lignes
        let pris = de.filter { if case .bloc = l[$0] { true } else { false } }
        guard !pris.isEmpty else { return }
        let bouge = pris.map { l[$0] }, place = vers - pris.filter { $0 < vers }.count
        for i in pris.reversed() { l.remove(at: i) }
        l.insert(contentsOf: bouge, at: min(max(0, place), l.count))
        var r = Dictionary(uniqueKeysWithValues: pages.map { ($0, [String]()) }), page = pages[0]
        for x in l { switch x { case .page(let p): page = p; case .bloc(let b): r[page]!.append(b) } }
        blocs = r
    }

    /// Met un bloc au début ou à la fin d'une page.
    public mutating func met(_ b: String, dans page: String, enTete: Bool) {
        guard blocs[page] != nil, blocs.values.contains(where: { $0.contains(b) }) else { return }
        for p in pages { blocs[p]?.removeAll { $0 == b } }
        blocs[page]!.insert(b, at: enTete ? 0 : blocs[page]!.count)
    }
}
