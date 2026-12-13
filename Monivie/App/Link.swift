import Foundation
import Network
import CryptoKit
import MoniKit

/// Liaison avec Moni-vie Android sur le Wi-Fi : retrouver le téléphone, puis envoyer (tout est chiffré).
enum LinkError: LocalizedError {
    case notFound, refused, server(String)
    var errorDescription: String? {
        switch self {
        case .notFound: "Téléphone Android introuvable. Ouvrez Moni-vie dessus (ou activez « Toujours prêt »), sur le même Wi-Fi que l'iPhone."
        case .refused: "Le téléphone Android a refusé l'envoi : reliez-les à nouveau (Moni-vie › Réglages › iPhone et Apple Watch › Relier un iPhone)."
        case .server(let m): m
        }
    }
}

/// Adresse http d'un téléphone : IPv4 telle quelle, IPv6 entre crochets (zone « %en0 » encodée).
/// Jamais de plantage : une adresse impossible donne une URL qui échouera proprement (« introuvable »).
func httpURL(host: String, port: Int, path: String) -> URL {
    var h = host.trimmingCharacters(in: .whitespaces)
    if h.contains(":") && !h.hasPrefix("[") {
        h = "[" + h.replacingOccurrences(of: "%25", with: "%").replacingOccurrences(of: "%", with: "%25") + "]"
    }
    return URL(string: "http://\(h):\(port)\(path)") ?? URL(string: "http://0.0.0.0:\(port)\(path)")!
}

/// Connexions vers le téléphone : IPv4 de préférence (adresse simple et stable sur le Wi-Fi de la maison).
func ipv4Parameters() -> NWParameters {
    let p = NWParameters.tcp
    if let ip = p.defaultProtocolStack.internetProtocol as? NWProtocolIP.Options { ip.version = .v4 }
    return p
}

struct Link {
    var pairing: Pairing

    private static let session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 600
        c.timeoutIntervalForResource = 1800
        c.waitsForConnectivity = false
        return URLSession(configuration: c)
    }()

    private func url(_ host: String, _ path: String) -> URL { httpURL(host: host, port: pairing.port, path: path) }

    /// Le téléphone répond-il à cette adresse ?
    private func ping(_ host: String) async -> Bool {
        guard !host.isEmpty else { return false }
        var r = URLRequest(url: url(host, "/v1/bonjour"))
        r.timeoutInterval = 3
        guard let (_, resp) = try? await Self.session.data(for: r) else { return false }
        return (resp as? HTTPURLResponse)?.statusCode == 200
    }

    /// Adresse actuelle du téléphone : la dernière connue, sinon recherche Bonjour (« _monivie._tcp »).
    mutating func locate() async throws {
        if await ping(pairing.host) { return }
        if let found = await Self.browse(), await ping(found) { pairing.host = found; return }
        throw LinkError.notFound
    }

    /// Cherche Moni-vie sur le réseau local (5 s au plus) et renvoie son adresse IP.
    static func browse() async -> String? {
        await withCheckedContinuation { (cont: CheckedContinuation<String?, Never>) in
            let browser = NWBrowser(for: .bonjour(type: "_monivie._tcp", domain: nil), using: .tcp)
            let lock = NSLock()
            var done = false
            func finish(_ v: String?) {
                lock.lock(); defer { lock.unlock() }
                guard !done else { return }
                done = true
                browser.cancel()
                cont.resume(returning: v)
            }
            browser.browseResultsChangedHandler = { results, _ in
                guard let r = results.first else { return }
                // Résolution : on se connecte un instant pour connaître l'adresse réelle
                let c = NWConnection(to: r.endpoint, using: ipv4Parameters())
                c.stateUpdateHandler = { s in
                    if case .ready = s, case .hostPort(let h, _)? = c.currentPath?.remoteEndpoint {
                        c.cancel(); finish("\(h)")
                    } else if case .failed = s { c.cancel() }
                }
                c.start(queue: .global())
            }
            browser.start(queue: .global())
            DispatchQueue.global().asyncAfter(deadline: .now() + 5) { finish(nil) }
        }
    }

    private func post(_ path: String, body: Data, headers: [String: String] = [:]) async throws -> Data {
        var r = URLRequest(url: url(pairing.host, path))
        r.httpMethod = "POST"
        r.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
        headers.forEach { r.setValue($0.value, forHTTPHeaderField: $0.key) }
        r.httpBody = try Box.seal(body, key: pairing.key, path: path)
        let (data, resp) = try await Self.session.data(for: r)
        guard let code = (resp as? HTTPURLResponse)?.statusCode else { throw LinkError.notFound }
        if code == 401 { throw LinkError.refused }
        guard code == 200 else { throw LinkError.server("Erreur du téléphone Android (\(code)).") }
        guard let plain = try? Box.open(data, key: pairing.key, path: path) else { throw LinkError.refused }
        return plain
    }

    /// Séances qui ont déjà leur tracé sur Android (inutile de les renvoyer).
    func knownTracks() async throws -> Set<String> {
        let d = try await post("/v1/etat", body: Data("{}".utf8))
        let o = try JSONSerialization.jsonObject(with: d) as? [String: Any]
        return Set((o?["avecTrace"] as? [String]) ?? [])
    }

    /// Envoie un export (zip) ; `tracks` : seulement des tracés à ajouter ; `since` : envoi partiel (à partir de ce jour).
    func send(zip: Data, tracks: Bool, device: String, since: String? = nil) async throws -> String {
        var h = ["X-Envoi": tracks ? "traces" : "complet", "X-Appareil": device]
        if let since { h["X-Depuis"] = since }
        let d = try await post("/v1/envoi", body: try Box.deflate(zip), headers: h)
        let o = try JSONSerialization.jsonObject(with: d) as? [String: Any]
        if (o?["ok"] as? Bool) != true { throw LinkError.server((o?["message"] as? String) ?? "Échec de l'import sur Android.") }
        return (o?["message"] as? String) ?? ""
    }
}


/// Un téléphone Android trouvé sur le Wi-Fi.
struct Found: Identifiable, Hashable {
    let name: String
    let endpoint: NWEndpoint
    var id: String { name }
}

/// Recherche continue des téléphones (Bonjour), pour l'écran de jumelage.
@MainActor
@Observable
final class Finder {
    var found: [Found] = []
    private var browser: NWBrowser?

    func start() {
        let b = NWBrowser(for: .bonjour(type: "_monivie._tcp", domain: nil), using: .tcp)
        b.browseResultsChangedHandler = { [weak self] results, _ in
            let list = results.compactMap { r -> Found? in
                if case .service(let name, _, _, _) = r.endpoint { return Found(name: name, endpoint: r.endpoint) }
                return nil
            }.sorted { $0.name < $1.name }
            Task { @MainActor in self?.found = list }
        }
        b.start(queue: .main)
        browser = b
    }

    func stop() { browser?.cancel(); browser = nil }

    /// Adresse IP d'un téléphone trouvé (connexion d'un instant).
    nonisolated static func resolve(_ e: NWEndpoint) async -> String? {
        await withCheckedContinuation { (cont: CheckedContinuation<String?, Never>) in
            let c = NWConnection(to: e, using: ipv4Parameters())
            let lock = NSLock(); var done = false
            func finish(_ v: String?) { lock.lock(); defer { lock.unlock() }; if done { return }; done = true; c.cancel(); cont.resume(returning: v) }
            c.stateUpdateHandler = { s in
                if case .ready = s, case .hostPort(let h, _)? = c.currentPath?.remoteEndpoint {
                    finish("\(h)")
                } else if case .failed = s { finish(nil) }
            }
            c.start(queue: .global())
            DispatchQueue.global().asyncAfter(deadline: .now() + 5) { finish(nil) }
        }
    }
}

/// Jumelage : échange de clés avec le téléphone Android, puis attente de la confirmation du code.
struct Pairer {
    let host: String
    let port = 47821
    private let mine = P256.KeyAgreement.PrivateKey()
    private(set) var key = Data()
    private(set) var code = ""
    private(set) var id = ""
    private(set) var androidName = ""

    init(host: String) { self.host = host }

    private func url(_ p: String) -> URL { httpURL(host: host, port: port, path: p) }

    /// Envoie notre clé publique, reçoit celle du téléphone : les deux affichent alors le même code.
    mutating func start(deviceName: String) async throws {
        var r = URLRequest(url: url("/v1/jumelage"))
        r.httpMethod = "POST"; r.timeoutInterval = 8
        r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        r.httpBody = try JSONSerialization.data(withJSONObject: ["pub": mine.publicKey.x963Representation.base64EncodedString(), "nom": deviceName])
        let (d, resp) = try await URLSession.shared.data(for: r)
        let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any]
        guard (resp as? HTTPURLResponse)?.statusCode == 200, let pub = (o?["pub"] as? String).flatMap({ Data(base64Encoded: $0) }), let id = o?["id"] as? String else {
            throw LinkError.server((o?["erreur"] as? String) ?? "Le téléphone n'accepte pas de jumelage. Sur Android : Moni-vie › Réglages › iPhone et Apple Watch › « Relier un iPhone ».")
        }
        key = try PairingCrypto.sharedKey(mine: mine, androidPub: pub)
        code = PairingCrypto.code(key)
        self.id = id
        androidName = (o?["nom"] as? String) ?? "Android"
    }

    /// Attend la confirmation sur Android (2 minutes au plus). true = relié.
    func waitForAcceptance() async throws -> Bool {
        for _ in 0..<120 {
            try await Task.sleep(for: .seconds(1))
            guard let (d, _) = try? await URLSession.shared.data(from: url("/v1/jumelage/\(id)")),
                  let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any] else { continue }
            switch o["etat"] as? String {
            case "accepte":
                // Preuve : un message chiffré avec la clé commune (personne d'autre ne peut le fabriquer)
                guard let p = (o["preuve"] as? String).flatMap({ Data(base64Encoded: $0) }),
                      let plain = try? Box.open(p, key: key, path: "/v1/jumelage"), plain == Data("accepte".utf8) else { return false }
                return true
            case "refuse", "inconnu": return false
            default: continue
            }
        }
        return false
    }
}
