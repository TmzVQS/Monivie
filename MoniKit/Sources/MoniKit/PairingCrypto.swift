import Foundation
import CryptoKit

/// Jumelage sans caméra : Diffie-Hellman P-256, clé commune HKDF-SHA256, code à 6 chiffres à comparer
/// des deux côtés (même calcul que `app.monivie.iphone.Pairing` sur Android).
public enum PairingCrypto {
    public static let salt = Data("monivie-jumelage-v1".utf8)

    /// Clé commune ; [iphonePub] et [androidPub] au format X9.63 (04 ‖ X ‖ Y).
    public static func sharedKey(mine: P256.KeyAgreement.PrivateKey, androidPub: Data) throws -> Data {
        let peer = try P256.KeyAgreement.PublicKey(x963Representation: androidPub)
        let secret = try mine.sharedSecretFromKeyAgreement(with: peer)
        let info = mine.publicKey.x963Representation + androidPub
        let key = secret.hkdfDerivedSymmetricKey(using: SHA256.self, salt: salt, sharedInfo: info, outputByteCount: 32)
        return key.withUnsafeBytes { Data($0) }
    }

    public static func code(_ key: Data) -> String {
        let h = Array(SHA256.hash(data: Data("code".utf8) + key))
        let n = (UInt32(h[0]) << 24 | UInt32(h[1]) << 16 | UInt32(h[2]) << 8 | UInt32(h[3])) % 1_000_000
        return String(format: "%06d", n)
    }
}
