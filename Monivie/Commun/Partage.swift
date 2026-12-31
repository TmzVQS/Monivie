import Foundation
import Security

/// Ce que l'appli et le widget se disent, par le trousseau : c'est le seul endroit commun sans rien demander à Apple.
/// Chacun n'écrit que sa fiche. Le bilan du jour (trois notes, rien d'autre) y passe pour le widget : chiffré, et jamais hors de l'appareil.
enum Partage {
    /// Écrit par l'appli : les réglages, et quand chaque appareil a été servi.
    struct Reglages: Codable, Equatable {
        var actif = true, minutes = 60, cycle = false
        var envois: [String: Date] = [:]
    }
    /// Écrit par le widget : ce qu'il a envoyé.
    struct Faits: Codable {
        var envois: [String: Date] = [:]
        var journal: [Envoi] = []
    }

    /// Écrit par l'appli : ce que seul son moteur sait calculer.
    struct Note: Codable, Equatable { var valeur: String, mot: String, part: Double? }
    struct Bilan: Codable, Equatable {
        /// Quand Santé a été lue pour ce calcul.
        var date: Date
        var recuperation, charge: Note?
        var nuit: Double?
    }

    static var bilan: Bilan? { get { lit("widget-bilan") } set { ecrit(newValue, "widget-bilan") } }
    static var reglages: Reglages? { get { lit("widget-reglages") } set { ecrit(newValue, "widget-reglages") } }
    static var faits: Faits? { get { lit("widget-faits") } set { ecrit(newValue, "widget-faits") } }

    private static func base(_ c: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "io.github.tmzvqs.monivie", kSecAttrAccount as String: c]
    }
    private static func lit<T: Decodable>(_ c: String) -> T? {
        var q = base(c), out: AnyObject?
        q[kSecReturnData as String] = true
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return try? JSONDecoder().decode(T.self, from: d)
    }
    private static func ecrit<T: Encodable>(_ v: T?, _ c: String) {
        guard let v, let d = try? JSONEncoder().encode(v) else { SecItemDelete(base(c) as CFDictionary); return }
        // Mise à jour sur place : jamais un instant sans la fiche
        if SecItemUpdate(base(c) as CFDictionary, [kSecValueData as String: d] as CFDictionary) == errSecSuccess { return }
        var q = base(c)
        q[kSecValueData as String] = d
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(q as CFDictionary, nil)
    }
}
