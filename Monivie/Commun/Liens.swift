import CryptoKit
import Foundation
import MoniKit

/// Un appareil relié. Sur Android, un seul Moni-vie et un seul Moni-sport ; autant de Mac qu'on veut (DomoTech).
struct Lien: Identifiable, Equatable {
    let target: Target
    var pairing: Pairing

    /// Tiré de la clé : change si on relie à nouveau.
    var id: String { target == .mac ? "mac-" + SHA256.hash(data: pairing.key).prefix(4).map { String(format: "%02x", $0) }.joined() : target.rawValue }
    /// « Mac mini » ou « Pixel 6a ».
    var nom: String { pairing.name }
    /// Dans les messages : le nom du Mac, ou celui de l'appli Android.
    var titre: String { target == .mac ? nom : target.appName }
    /// Jumelage de l'ancien protocole (Android) : plus utilisé, à refaire une fois.
    var ancien: Bool { target != .mac && (pairing.version ?? 1) < 2 }

    /// Le même Mac, relié une deuxième fois : il remplace l'ancien au lieu de s'ajouter.
    func memeAppareil(_ p: Pairing) -> Bool {
        if let a = pairing.service, let b = p.service { return a == b }
        return pairing.name == p.name
    }

    // Suivi des envois, par appareil : un Mac éteint n'empêche pas les autres d'être à jour, et rattrape son retard ensuite
    private static let envois = "envoisParAppareil", complets = "completsParAppareil"
    private static func date(_ k: String, _ id: String) -> Date? { UserDefaults.standard.dictionary(forKey: k)?[id] as? Date }
    private static func note(_ k: String, _ id: String, _ d: Date?) {
        var t = UserDefaults.standard.dictionary(forKey: k) ?? [:]
        t[id] = d
        UserDefaults.standard.set(t, forKey: k)
    }
    var dernierEnvoi: Date? { get { Self.date(Self.envois, id) } nonmutating set { Self.note(Self.envois, id, newValue) } }
    var dernierComplet: Date? { get { Self.date(Self.complets, id) } nonmutating set { Self.note(Self.complets, id, newValue) } }
    func oublie() { dernierEnvoi = nil; dernierComplet = nil }

    static func lit() -> [Lien] {
        let d = UserDefaults.standard
        let macs = Keychain.macs(), autres = [Target.vie, .sport].compactMap { t in Keychain.load(t).map { Lien(target: t, pairing: $0) } }
        let l = macs.map { Lien(target: .mac, pairing: $0) } + autres
        // Jusqu'à la 1.6.0 : une date pour tous, et une clé par appli
        if !l.isEmpty, d.dictionary(forKey: envois) == nil {
            for x in l {
                x.dernierEnvoi = d.object(forKey: "dernierEnvoi") as? Date
                // (Mac : un envoi complet de plus, pour les repas un par un)
                x.dernierComplet = x.target == .mac ? nil : d.object(forKey: x.target == .vie ? "dernierComplet" : "dernierCompletSport") as? Date
            }
        }
        // 2.6.0 : les Mac reçoivent une fois tout l'historique, avec les mesures de la nuit et le modèle de la montre
        if !l.isEmpty, !d.bool(forKey: "nuitsAuMac") {
            for x in l where x.target == .mac { x.dernierComplet = nil }
            d.set(true, forKey: "nuitsAuMac")
        }
        return l
    }
}
