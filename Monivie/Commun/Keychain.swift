import Foundation
import MoniKit
import Security

/// Le jumelage (et sa clé) dans le trousseau de l'iPhone, jamais dans les fichiers de l'appli.
enum Keychain {
    private static func base(_ t: Target) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "io.github.tmzvqs.monivie", kSecAttrAccount as String: t.keychainAccount]
    }

    static func save(_ p: Pairing, _ t: Target) {
        guard let d = try? JSONEncoder().encode(p) else { return }
        SecItemDelete(base(t) as CFDictionary)
        var q = base(t)
        q[kSecValueData as String] = d
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(q as CFDictionary, nil)
    }

    /// Les Mac, ensemble. Un seul (jusqu'à la 1.6.0) : repris une fois.
    private static let compteMacs: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "io.github.tmzvqs.monivie", kSecAttrAccount as String: "jumelages-mac"]
    static func macs() -> [Pairing] {
        var q = compteMacs
        q[kSecReturnData as String] = true
        var out: AnyObject?
        switch SecItemCopyMatching(q as CFDictionary, &out) {
        case errSecSuccess: return (out as? Data).flatMap { try? JSONDecoder().decode([Pairing].self, from: $0) } ?? []
        case errSecItemNotFound:
            guard let p = load(.mac) else { return [] }
            if save(macs: [p]) { delete(.mac) }
            return [p]
        default: return []
        }
    }
    @discardableResult
    static func save(macs: [Pairing]) -> Bool {
        SecItemDelete(compteMacs as CFDictionary)
        guard !macs.isEmpty else { return true }
        guard let d = try? JSONEncoder().encode(macs) else { return false }
        var q = compteMacs
        q[kSecValueData as String] = d
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        return SecItemAdd(q as CFDictionary, nil) == errSecSuccess
    }

    static func load(_ t: Target) -> Pairing? {
        var q = base(t)
        q[kSecReturnData as String] = true
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return try? JSONDecoder().decode(Pairing.self, from: d)
    }

    static func delete(_ t: Target) { SecItemDelete(base(t) as CFDictionary) }
}
