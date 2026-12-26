import CryptoKit
import Foundation

/// Liaison avec DomoTech sur Mac, Moni-vie et Moni-sport sur Android (protocole v2, décrit dans `mac/moteur/src/iphone.rs`
/// de TmzVQS/DomoTech et dans `LinkV2.kt` de TmzVQS/Monivie).
///
/// Par rapport au premier protocole d'Android : l'iPhone s'engage sur sa clé (empreinte) avant de voir celle du Mac, pour
/// que personne ne puisse chercher une clé qui donnerait le même code ; et chaque message porte un numéro croissant
/// et un sceau, pour qu'un message copié sur le réseau ne puisse pas être renvoyé.
public enum MacPairing {
    static let salt = Data("domotech-jumelage-v1".utf8)

    /// Empreinte envoyée d'abord ; la clé publique et [salt] ne sont montrés qu'après la réponse du Mac.
    public static func commitment(pub: Data, salt: Data) -> Data { Data(SHA256.hash(data: pub + salt)) }

    public static func randomSalt() -> Data { SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) } }

    /// Identifiant Bluetooth par lequel le Mac réveille l'iPhone, tiré de la clé commune ([what] : « service » ou « signal »).
    public static func wakeID(key: Data, _ what: String) -> String {
        var b = Array(HMAC<SHA256>.authenticationCode(for: Data("reveil\n\(what)".utf8), using: SymmetricKey(data: key)).prefix(16))
        b[6] = b[6] & 0x0f | 0x40; b[8] = b[8] & 0x3f | 0x80
        return NSUUID(uuidBytes: b).uuidString
    }

    public static func sharedKey(mine: P256.KeyAgreement.PrivateKey, macPub: Data) throws -> Data {
        let secret = try mine.sharedSecretFromKeyAgreement(with: P256.KeyAgreement.PublicKey(x963Representation: macPub))
        return secret.hkdfDerivedSymmetricKey(using: SHA256.self, salt: salt, sharedInfo: mine.publicKey.x963Representation + macPub, outputByteCount: 32)
            .withUnsafeBytes { Data($0) }
    }

    static func seal(_ head: String, key: Data) -> Data { Data(HMAC<SHA256>.authenticationCode(for: Data(("sceau\n" + head).utf8), using: SymmetricKey(data: key))) }
}

/// Un message chiffré vers le Mac : en-têtes, corps, et de quoi lire la réponse.
public struct MacMessage {
    public let headers: [String: String]
    public let body: Data
    private let key: Data
    private let head: String

    /// [kind] : « complet », « traces » ou vide (« /v2/etat ») ; [since] : premier jour d'un envoi partiel, ou vide.
    public init(path: String, plain: Data, key: Data, counter: Int64, kind: String = "", since: String = "", device: String = "") throws {
        // Boîte = 12 (nonce) + clair + 16 (étiquette) : sa taille est connue avant de chiffrer
        let size = plain.count + 28
        head = "\(path)\n\(counter)\n\(kind)\n\(since)\n\(device)\n\(size)"
        self.key = key
        body = try Box.seal(plain, key: key, path: head)
        headers = ["X-Compteur": String(counter), "X-Envoi": kind, "X-Depuis": since, "X-Appareil": device, "X-Sceau": MacPairing.seal(head, key: key).base64EncodedString()]
    }

    public func open(_ answer: Data) throws -> Data { try Box.open(answer, key: key, path: "reponse\n" + head) }

    /// Numéro du prochain message : toujours plus grand que le dernier, même si l'heure de l'iPhone recule.
    public static func next(after last: Int64, now: Date = Date()) -> Int64 { max(last + 1, Int64(now.timeIntervalSince1970 * 1000)) }
}
