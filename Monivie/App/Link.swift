import Foundation
import Network
import MoniKit

/// Liaison avec Moni-vie Android sur le Wi-Fi : retrouver le téléphone, puis envoyer (tout est chiffré).
enum LinkError: LocalizedError {
    case notFound, refused, server(String)
    var errorDescription: String? {
        switch self {
        case .notFound: "Téléphone Android introuvable. Ouvrez Moni-vie dessus (ou activez « Toujours prêt »), sur le même Wi-Fi que l'iPhone."
        case .refused: "Le téléphone Android a refusé l'envoi : reliez-les à nouveau (QR code dans Moni-vie › Réglages › iPhone et Apple Watch)."
        case .server(let m): m
        }
    }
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

    private func url(_ host: String, _ path: String) -> URL { URL(string: "http://\(host):\(pairing.port)\(path)")! }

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
                let c = NWConnection(to: r.endpoint, using: .tcp)
                c.stateUpdateHandler = { s in
                    if case .ready = s, case .hostPort(let h, _)? = c.currentPath?.remoteEndpoint {
                        var host = "\(h)"
                        if let i = host.firstIndex(of: "%") { host = String(host[..<i]) }
                        c.cancel(); finish(host)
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

    /// Envoie un export (zip) ; `tracks` : seulement des tracés à ajouter.
    func send(zip: Data, tracks: Bool, device: String) async throws -> String {
        let d = try await post("/v1/envoi", body: try Box.deflate(zip),
                               headers: ["X-Envoi": tracks ? "traces" : "complet", "X-Appareil": device])
        let o = try JSONSerialization.jsonObject(with: d) as? [String: Any]
        if (o?["ok"] as? Bool) != true { throw LinkError.server((o?["message"] as? String) ?? "Échec de l'import sur Android.") }
        return (o?["message"] as? String) ?? ""
    }
}
