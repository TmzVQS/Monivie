import Foundation
import Network
import CryptoKit
import MoniKit

/// Liaison avec Android ou le Mac sur le Wi-Fi : retrouver l'appareil, puis envoyer (tout est chiffré).
enum LinkError: LocalizedError {
    /// Nom de l'appli Android concernée (Moni-vie ou Moni-sport).
    case notFound(Target), refused(Target), server(String)
    /// Connexion impossible ou coupée (réseau local).
    case unreachable
    var errorDescription: String? {
        switch self {
        case .notFound(.mac): "DomoTech introuvable sur le Wi-Fi : le Mac est-il allumé, DomoTech ouvert, sur le même Wi-Fi que l'iPhone ?"
        case .refused(.mac): "DomoTech a refusé l'envoi : reliez à nouveau l'iPhone (sur le Mac : DomoTech › Relier)."
        case .notFound(let t): "\(t.appName) introuvable sur le Wi-Fi. Ouvrez \(t.appName) sur le téléphone Android (ou activez « Toujours prêt »), sur le même Wi-Fi que l'iPhone."
        case .refused(let t): "\(t.appName) a refusé l'envoi : reliez-les à nouveau (\(t.appName) › Réglages › iPhone et Apple Watch › Relier un iPhone)."
        case .server(let m): m
        case .unreachable: "Appareil injoignable sur le Wi-Fi : vérifiez que les deux sont sur le même réseau."
        }
    }
}

/// Petit client HTTP sur Network.framework, pour le réseau local seulement.
/// Pas le chargeur web d'iOS (URLSession) : sa règle « App Transport Security » refuse le http vers une
/// adresse IPv6 ou un nom local, alors qu'ici tout le contenu est déjà chiffré par l'appli (AES-256-GCM).
enum LocalHTTP {
    struct Response { let status: Int; let body: Data }

    /// Adresse tapée ou mémorisée (IPv4, IPv6 avec ou sans « %en0 », nom .local) → point de connexion.
    static func endpoint(host: String, port: Int) -> NWEndpoint? {
        let h = host.trimmingCharacters(in: .whitespaces).trimmingCharacters(in: CharacterSet(charactersIn: "[]"))
        guard !h.isEmpty, let p = NWEndpoint.Port(rawValue: UInt16(clamping: port)) else { return nil }
        return .hostPort(host: NWEndpoint.Host(h), port: p)
    }

    /// Une requête, une connexion (le téléphone répond « Connection: close »).
    static func send(_ endpoint: NWEndpoint, method: String, path: String, headers: [String: String] = [:],
                     body: Data = Data(), timeout: TimeInterval) async throws -> Response {
        let exchange = Exchange(endpoint: endpoint)
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { cont in
                exchange.run(request: request(method: method, path: path, headers: headers, body: body), timeout: timeout, cont: cont)
            }
        } onCancel: { exchange.cancel() }
    }

    static func request(method: String, path: String, headers: [String: String], body: Data) -> Data {
        var head = "\(method) \(path) HTTP/1.1\r\nHost: monivie\r\nConnection: close\r\nContent-Length: \(body.count)\r\n"
        for (k, v) in headers { head += "\(k): \(v)\r\n" }
        return Data((head + "\r\n").utf8) + body
    }

    /// Réponse complète dans [buffer] ? (en-têtes, puis Content-Length octets ; [ended] : connexion fermée).
    static func parse(_ buffer: Data, ended: Bool) -> Response? {
        guard let sep = buffer.range(of: Data("\r\n\r\n".utf8)) else { return nil }
        let head = String(decoding: buffer[buffer.startIndex..<sep.lowerBound], as: UTF8.self)
        let lines = head.components(separatedBy: "\r\n")
        let parts = lines.first?.split(separator: " ") ?? []
        guard parts.count >= 2, let status = Int(parts[1]) else { return nil }
        var length: Int?
        for l in lines.dropFirst() {
            let kv = l.split(separator: ":", maxSplits: 1).map { $0.trimmingCharacters(in: .whitespaces) }
            if kv.count == 2, kv[0].lowercased() == "content-length" { length = Int(kv[1]) }
        }
        let rest = Data(buffer[sep.upperBound...])
        if let length {
            return rest.count >= length ? Response(status: status, body: Data(rest.prefix(length))) : nil
        }
        return ended ? Response(status: status, body: rest) : nil
    }

    /// Une connexion et sa réponse ; une seule issue (réponse, erreur ou délai dépassé).
    private final class Exchange: @unchecked Sendable {
        private let connection: NWConnection
        private let queue = DispatchQueue(label: "monivie.http")
        private var buffer = Data()
        private var done = false
        private var cont: CheckedContinuation<Response, Error>?

        init(endpoint: NWEndpoint) { connection = NWConnection(to: endpoint, using: .tcp) }

        func run(request: Data, timeout: TimeInterval, cont: CheckedContinuation<Response, Error>) {
            queue.async {
                self.cont = cont
                self.connection.stateUpdateHandler = { [weak self] s in
                    guard let self else { return }
                    switch s {
                    case .ready:
                        self.connection.send(content: request, completion: .contentProcessed { e in
                            if let e { self.finish(.failure(e)) } else { self.receive() }
                        })
                    case .waiting, .failed: self.finish(.failure(LinkError.unreachable))
                    default: break
                    }
                }
                self.connection.start(queue: self.queue)
                self.queue.asyncAfter(deadline: .now() + timeout) { self.finish(.failure(LinkError.unreachable)) }
            }
        }

        private func receive() {
            connection.receive(minimumIncompleteLength: 1, maximumLength: 1 << 20) { [weak self] data, _, complete, error in
                guard let self else { return }
                if let data { self.buffer.append(data) }
                if let r = LocalHTTP.parse(self.buffer, ended: complete || error != nil) { self.finish(.success(r)); return }
                if complete || error != nil { self.finish(.failure(LinkError.unreachable)); return }
                self.receive()
            }
        }

        func cancel() { queue.async { self.finish(.failure(CancellationError())) } }

        private func finish(_ r: Result<Response, Error>) {
            guard !done else { return }
            done = true
            connection.cancel()
            cont?.resume(with: r)
            cont = nil
        }
    }
}

/// Où envoyer. DomoTech sur Mac reçoit tout ; sur Android, la santé va à Moni-vie et les entraînements (avec leur tracé) à Moni-sport.
enum Target: String, CaseIterable, Identifiable {
    case mac, vie, sport
    var id: String { rawValue }
    var appName: String { switch self { case .mac: "DomoTech"; case .vie: "Moni-vie"; case .sport: "Moni-sport" } }
    var bonjour: String { switch self { case .mac: "_domotech._tcp"; case .vie: "_monivie._tcp"; case .sport: "_monisport._tcp" } }
    var port: Int { switch self { case .mac: 47823; case .vie: 47821; case .sport: 47822 } }
    var keychainAccount: String { switch self { case .mac: "jumelage-mac"; case .vie: "jumelage-android"; case .sport: "jumelage-sport" } }
    /// Version du protocole, en tête des chemins.
    var api: String { self == .mac ? "/v2" : "/v1" }
}

struct Link {
    var pairing: Pairing
    let target: Target
    /// Là où le téléphone a répondu pendant cette session.
    private(set) var endpoint: NWEndpoint?

    init(pairing: Pairing, target: Target) { self.pairing = pairing; self.target = target }

    private func ping(_ e: NWEndpoint) async -> Bool {
        (try? await LocalHTTP.send(e, method: "GET", path: target.api + "/bonjour", timeout: 4))?.status == 200
    }

    /// Retrouve le téléphone : à sa dernière adresse, sinon sur le Wi-Fi (Bonjour, « _monivie._tcp » ou « _monisport._tcp »).
    mutating func locate() async throws {
        if let e = LocalHTTP.endpoint(host: pairing.host, port: pairing.port), await ping(e) { endpoint = e; return }
        if let f = await Finder.first(preferring: pairing.service, target: target), await ping(f.endpoint) {
            endpoint = f.endpoint
            pairing.service = f.name
            if let h = await Finder.resolve(f.endpoint) { pairing.host = h }
            return
        }
        throw LinkError.notFound(target)
    }

    private func post(_ path: String, body: Data, headers: [String: String] = [:]) async throws -> Data {
        guard let e = endpoint else { throw LinkError.notFound(target) }
        if target == .mac { return try await postMac(e, path, body: body, headers: headers) }
        var h = headers
        h["Content-Type"] = "application/octet-stream"
        let r = try await LocalHTTP.send(e, method: "POST", path: path, headers: h,
                                         body: try Box.seal(body, key: pairing.key, path: path), timeout: 900)
        if r.status == 401 { throw LinkError.refused(target) }
        guard r.status == 200 else { throw LinkError.server("Erreur de \(target.appName) (\(r.status)).") }
        guard let plain = try? Box.open(r.body, key: pairing.key, path: path) else { throw LinkError.refused(target) }
        return plain
    }

    /// Vers le Mac : chaque message a son numéro et son sceau (voir `MacMessage`).
    private func postMac(_ e: NWEndpoint, _ path: String, body: Data, headers: [String: String]) async throws -> Data {
        let counter = MacMessage.next(after: Int64(UserDefaults.standard.integer(forKey: "compteurMac")))
        UserDefaults.standard.set(Int(counter), forKey: "compteurMac")
        let m = try MacMessage(path: path, plain: body, key: pairing.key, counter: counter, kind: headers["X-Envoi"] ?? "", since: headers["X-Depuis"] ?? "", device: headers["X-Appareil"] ?? "")
        let r = try await LocalHTTP.send(e, method: "POST", path: path, headers: m.headers.merging(["Content-Type": "application/octet-stream"]) { a, _ in a }, body: m.body, timeout: 900)
        if r.status == 401 { throw LinkError.refused(target) }
        guard r.status == 200 else { throw LinkError.server("Erreur de DomoTech (\(r.status)).") }
        guard let plain = try? m.open(r.body) else { throw LinkError.refused(target) }
        return plain
    }

    /// Séances qui ont déjà leur tracé sur Android (inutile de les renvoyer).
    func knownTracks() async throws -> Set<String> {
        let d = try await post(target.api + "/etat", body: Data("{}".utf8))
        let o = try JSONSerialization.jsonObject(with: d) as? [String: Any]
        return Set((o?["avecTrace"] as? [String]) ?? [])
    }

    /// Envoie un export (zip) ; `tracks` : seulement des tracés à ajouter ; `since` : envoi partiel (à partir de ce jour).
    func send(zip: Data, tracks: Bool, device: String, since: String? = nil) async throws -> String {
        // En-têtes HTTP : ASCII seulement (le nom de l'iPhone, avec ses accents, est encodé)
        var h = ["X-Envoi": tracks ? "traces" : "complet",
                 "X-Appareil": device.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "iPhone"]
        if let since { h["X-Depuis"] = since }
        let d = try await post(target.api + "/envoi", body: try Box.deflate(zip), headers: h)
        let o = try JSONSerialization.jsonObject(with: d) as? [String: Any]
        if (o?["ok"] as? Bool) != true { throw LinkError.server((o?["message"] as? String) ?? "Échec de la réception.") }
        return (o?["message"] as? String) ?? ""
    }
}

/// Un téléphone Android trouvé sur le Wi-Fi.
struct Found: Identifiable, Hashable {
    let name: String
    let endpoint: NWEndpoint
    var id: String { name }
}

/// Recherche des téléphones (Bonjour) : en continu pour l'écran de jumelage, ou une fois pour un envoi.
@MainActor
@Observable
final class Finder {
    var found: [Found] = []
    private var browser: NWBrowser?
    let target: Target

    init(target: Target) { self.target = target }

    func start() {
        let b = NWBrowser(for: .bonjour(type: target.bonjour, domain: nil), using: .tcp)
        b.browseResultsChangedHandler = { [weak self] results, _ in
            let list = Finder.list(results)
            Task { @MainActor in self?.found = list }
        }
        b.start(queue: .main)
        browser = b
    }

    func stop() { browser?.cancel(); browser = nil }

    nonisolated static func list(_ results: Set<NWBrowser.Result>) -> [Found] {
        results.compactMap { r -> Found? in
            if case .service(let name, _, _, _) = r.endpoint { return Found(name: name, endpoint: r.endpoint) }
            return nil
        }.sorted { $0.name < $1.name }
    }

    /// Premier téléphone trouvé en 5 s au plus (celui qui porte [name] s'il est là).
    nonisolated static func first(preferring name: String?, target: Target) async -> Found? {
        await withCheckedContinuation { (cont: CheckedContinuation<Found?, Never>) in
            let browser = NWBrowser(for: .bonjour(type: target.bonjour, domain: nil), using: .tcp)
            let lock = NSLock()
            var done = false
            func finish(_ v: Found?) {
                lock.lock(); defer { lock.unlock() }
                guard !done else { return }
                done = true
                browser.cancel()
                cont.resume(returning: v)
            }
            browser.browseResultsChangedHandler = { results, _ in
                let l = list(results)
                if let n = name { if let f = l.first(where: { $0.name == n }) { finish(f) } }
                else if let f = l.first { finish(f) }
            }
            browser.start(queue: .global())
            // Délai écoulé : le téléphone attendu n'a pas ce nom-là (renommé ?), on prend le premier venu
            DispatchQueue.global().asyncAfter(deadline: .now() + 5) { finish(list(browser.browseResults).first) }
        }
    }

    /// Adresse d'un téléphone trouvé (connexion d'un instant), gardée pour aller plus vite la fois suivante.
    nonisolated static func resolve(_ e: NWEndpoint) async -> String? {
        await withCheckedContinuation { (cont: CheckedContinuation<String?, Never>) in
            let c = NWConnection(to: e, using: .tcp)
            let lock = NSLock(); var done = false
            func finish(_ v: String?) { lock.lock(); defer { lock.unlock() }; if done { return }; done = true; c.cancel(); cont.resume(returning: v) }
            c.stateUpdateHandler = { s in
                if case .ready = s, case .hostPort(let h, _)? = c.currentPath?.remoteEndpoint { finish("\(h)") }
                else if case .failed = s { finish(nil) }
            }
            c.start(queue: .global())
            DispatchQueue.global().asyncAfter(deadline: .now() + 5) { finish(nil) }
        }
    }
}

/// Jumelage : échange de clés avec le téléphone Android, puis attente de la confirmation du code.
struct Pairer {
    let endpoint: NWEndpoint
    let target: Target
    var port: Int { target.port }
    private let mine = P256.KeyAgreement.PrivateKey()
    private(set) var key = Data()
    private(set) var code = ""
    private(set) var id = ""
    private(set) var androidName = ""
    private var proof: String { target.api + "/jumelage" }

    init(endpoint: NWEndpoint, target: Target) { self.endpoint = endpoint; self.target = target }

    /// Envoie notre clé publique, reçoit celle du téléphone : les deux affichent alors le même code.
    mutating func start(deviceName: String) async throws {
        if target == .mac { try await startMac(deviceName: deviceName); return }
        let body = try JSONSerialization.data(withJSONObject: ["pub": mine.publicKey.x963Representation.base64EncodedString(), "nom": deviceName])
        let r = try await LocalHTTP.send(endpoint, method: "POST", path: "/v1/jumelage",
                                         headers: ["Content-Type": "application/json"], body: body, timeout: 10)
        let o = (try? JSONSerialization.jsonObject(with: r.body)) as? [String: Any]
        guard r.status == 200, let pub = (o?["pub"] as? String).flatMap({ Data(base64Encoded: $0) }), let id = o?["id"] as? String else {
            throw LinkError.server((o?["erreur"] as? String) ?? "Le téléphone n'accepte pas de jumelage. Sur Android : \(target.appName) › Réglages › iPhone et Apple Watch › « Relier un iPhone ».")
        }
        key = try PairingCrypto.sharedKey(mine: mine, androidPub: pub)
        code = PairingCrypto.code(key)
        self.id = id
        androidName = (o?["nom"] as? String) ?? "Android"
    }

    /// Mac : l'empreinte de notre clé d'abord, la clé elle-même une fois celle du Mac reçue (voir `MacPairing`).
    private mutating func startMac(deviceName: String) async throws {
        let pub = mine.publicKey.x963Representation, salt = MacPairing.randomSalt()
        func ask(_ path: String, _ o: [String: String]) async throws -> [String: Any] {
            let r = try await LocalHTTP.send(endpoint, method: "POST", path: path, headers: ["Content-Type": "application/json"], body: try JSONSerialization.data(withJSONObject: o), timeout: 10)
            let a = (try? JSONSerialization.jsonObject(with: r.body)) as? [String: Any] ?? [:]
            guard r.status == 200 else { throw LinkError.server((a["erreur"] as? String) ?? "Le Mac n'accepte pas de jumelage. Sur le Mac : DomoTech › Relier › « Relier l'iPhone ».") }
            return a
        }
        let o = try await ask("/v2/jumelage", ["engagement": MacPairing.commitment(pub: pub, salt: salt).base64EncodedString(), "nom": deviceName])
        guard let mac = (o["pub"] as? String).flatMap({ Data(base64Encoded: $0) }), let id = o["id"] as? String, id.allSatisfy(\.isHexDigit) else { throw LinkError.server("Réponse du Mac illisible.") }
        _ = try await ask("/v2/jumelage/\(id)/cle", ["pub": pub.base64EncodedString(), "sel": salt.base64EncodedString()])
        key = try MacPairing.sharedKey(mine: mine, macPub: mac)
        code = PairingCrypto.code(key)
        self.id = id
        androidName = (o["nom"] as? String) ?? "Mac"
    }

    /// Attend la confirmation sur l'autre écran (2 minutes au plus). true = relié.
    func waitForAcceptance() async throws -> Bool {
        for _ in 0..<120 {
            try await Task.sleep(for: .seconds(1))
            guard let r = try? await LocalHTTP.send(endpoint, method: "GET", path: "\(proof)/\(id)", timeout: 5),
                  let o = (try? JSONSerialization.jsonObject(with: r.body)) as? [String: Any] else { continue }
            switch o["etat"] as? String {
            case "accepte":
                // Preuve : un message chiffré avec la clé commune (personne d'autre ne peut le fabriquer)
                guard let p = (o["preuve"] as? String).flatMap({ Data(base64Encoded: $0) }),
                      let plain = try? Box.open(p, key: key, path: proof), plain == Data("accepte".utf8) else { return false }
                return true
            case "refuse", "inconnu": return false
            default: continue
            }
        }
        return false
    }
}
