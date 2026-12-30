import CMoteur
import Foundation
import Security

/// Les calculs (mesures, analyses, prises de sang) : les mêmes que DomoTech sur Mac, en Rust (`Moteur/`). Tout se passe sur l'iPhone.
enum Moteur {
    private static let file = DispatchQueue(label: "moteur", qos: .userInitiated, attributes: .concurrent)

    private static func lit(_ p: UnsafeMutablePointer<CChar>?) throws -> J {
        guard let p else { throw Erreur("le moteur n'a pas répondu") }
        defer { mv_libere(p) }
        let j = J(try JSONSerialization.jsonObject(with: Data(bytes: p, count: strlen(p)), options: .fragmentsAllowed))
        if let e = j.erreur.s { throw Erreur(e) }
        return j.r
    }

    private static func horsEcran(_ f: @escaping () throws -> J) async throws -> J {
        try await withCheckedThrowingContinuation { c in file.async { c.resume(with: Result { try f() }) } }
    }

    /// Pour une page : vide en cas d'erreur, et `nil` si elle a déjà demandé autre chose (une réponse en retard ne s'affiche pas).
    static func page(_ m: String, _ a: [String: Any] = [:]) async -> J? {
        let r = (try? await appel(m, a)) ?? J()
        return Task.isCancelled ? nil : r
    }

    static func appel(_ m: String, _ a: [String: Any] = [:]) async throws -> J {
        var a = a
        a["m"] = m
        let t = String(decoding: try JSONSerialization.data(withJSONObject: a), as: UTF8.self)
        return try await horsEcran { try lit(t.withCString { mv_appel($0) }) }
    }

    /// Range une lecture de Santé ; [depuis] : premier jour remplacé, ou nil pour tout l'historique.
    static func sante(_ xml: Data, depuis: String?) async throws -> J {
        try await horsEcran {
            try xml.withUnsafeBytes { b in
                let p = b.bindMemory(to: UInt8.self)
                guard let depuis else { return try lit(mv_sante(p.baseAddress, p.count, nil)) }
                return try depuis.withCString { try lit(mv_sante(p.baseAddress, p.count, $0)) }
            }
        }
    }

    /// Ouvre les données gardées sur l'iPhone : chiffrées, avec une clé rangée dans le trousseau, et jamais dans une sauvegarde iCloud.
    static func ouvre() async throws -> J {
        var d = URL.applicationSupportDirectory.appending(path: "Sante", directoryHint: .isDirectory)
        try FileManager.default.createDirectory(at: d, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.complete])
        var v = URLResourceValues()
        v.isExcludedFromBackup = true
        try? d.setResourceValues(v)
        await fuseau()
        return try await appel("ouvre", ["dossier": d.path(percentEncoded: false), "cle": try cle().base64EncodedString()])
    }

    /// Les calculs lisent l'heure locale eux-mêmes : s'ils ne trouvent pas le fuseau de l'iPhone, on le leur donne.
    static func fuseau() async {
        let z = TimeZone.current, ecart = z.secondsFromGMT()
        guard let vu = try? await appel("fuseau").i, vu != ecart else { return }
        for t in [":/var/db/timezone/zoneinfo/\(z.identifier)", ":/usr/share/zoneinfo/\(z.identifier)", "MVT\(ecart > 0 ? "-" : "")\(abs(ecart) / 3600):\(abs(ecart) / 60 % 60)"] {
            setenv("TZ", t, 1)
            // Le moteur garde le fuseau une seconde par fil d'exécution
            try? await Task.sleep(for: .milliseconds(1100))
            if (try? await appel("fuseau").i) == ecart { return }
        }
    }

    private static func cle() throws -> Data {
        let base: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "io.github.tmzvqs.monivie", kSecAttrAccount as String: "coffre-sante"]
        var out: AnyObject?
        switch SecItemCopyMatching(base.merging([kSecReturnData as String: true]) { $1 } as CFDictionary, &out) {
        case errSecSuccess: if let d = out as? Data, d.count == 32 { return d }
        case errSecItemNotFound: break
        // Trousseau fermé (iPhone verrouillé) : surtout ne pas fabriquer une autre clé
        default: throw Erreur("Déverrouillez l'\(appareil), puis rouvrez Moni-vie.")
        }
        var d = Data(count: 32)
        guard d.withUnsafeMutableBytes({ SecRandomCopyBytes(kSecRandomDefault, 32, $0.baseAddress!) }) == errSecSuccess else { throw Erreur("impossible de créer la clé") }
        SecItemDelete(base as CFDictionary)
        guard SecItemAdd(base.merging([kSecValueData as String: d, kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly]) { $1 } as CFDictionary, nil) == errSecSuccess else { throw Erreur("le trousseau refuse de garder la clé") }
        return d
    }
}

/// Valeur JSON renvoyée par le moteur, lue par nom : `r.total.km.d`.
@dynamicMemberLookup
struct J: @unchecked Sendable {
    let brut: Any?
    init(_ v: Any? = nil) { self.brut = v is NSNull ? nil : v }

    subscript(dynamicMember k: String) -> J { self[k] }
    subscript(k: String) -> J { J((brut as? [String: Any])?[k]) }
    subscript(i: Int) -> J { let l = brut as? [Any]; return J(l.flatMap { $0.indices.contains(i) ? $0[i] : nil }) }

    var s: String? { brut as? String }
    var t: String { s ?? "" }
    var d: Double? { (brut as? NSNumber)?.doubleValue }
    var n: Double { d ?? 0 }
    var i: Int { (brut as? NSNumber)?.intValue ?? 0 }
    var b: Bool { (brut as? NSNumber)?.boolValue ?? false }
    var l: [J] { (brut as? [Any])?.map { J($0) } ?? [] }
    var textes: [String] { l.compactMap(\.s) }
    var objet: [String: Any] { brut as? [String: Any] ?? [:] }
    var nul: Bool { brut == nil }
    /// « 2026-12-26 », « 2026-12-26T09:30:00 » ou un nombre de millisecondes.
    var dt: Date? {
        if let s { return Jour.lit(s) }
        return d.map { Date(timeIntervalSince1970: $0 / 1000) }
    }
}

struct Erreur: LocalizedError {
    let texte: String
    init(_ t: String) { texte = t }
    var errorDescription: String? { texte }
}

// ---------- Dates ----------

enum Jour {
    static let cal: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.locale = Locale(identifier: "fr_FR")
        c.firstWeekday = 2
        return c
    }()

    static func lit(_ s: String) -> Date? {
        let n = s.split(whereSeparator: { "-T:.".contains($0) }).compactMap { Int($0) }
        guard n.count >= 3 else { return nil }
        return cal.date(from: DateComponents(year: n[0], month: n[1], day: n[2], hour: n.count > 3 ? n[3] : 0, minute: n.count > 4 ? n[4] : 0))
    }
    static func texte(_ d: Date) -> String {
        let c = cal.dateComponents([.year, .month, .day], from: d)
        return String(format: "%04d-%02d-%02d", c.year!, c.month!, c.day!)
    }
    static func plus(_ d: Date, _ n: Int, _ u: Calendar.Component = .day) -> Date { cal.date(byAdding: u, value: n, to: d) ?? d }
    static func debut(_ d: Date, _ u: Calendar.Component) -> Date { cal.dateInterval(of: u, for: d)?.start ?? d }
    static var aujourdhui: Date {
        cal.startOfDay(for: Date())
    }
    /// `format` : gabarit « EEEE d MMMM », « HH:mm »…
    static func ecrit(_ d: Date, _ format: String) -> String {
        if let f = formats[format] { return f.string(from: d) }
        let f = DateFormatter()
        f.locale = Locale(identifier: "fr_FR")
        f.dateFormat = format
        formats[format] = f
        return f.string(from: d)
    }
    nonisolated(unsafe) private static var formats: [String: DateFormatter] = [:]
    /// « aujourd'hui », « hier », « lundi 3 », « 12 nov. 2025 ».
    static func court(_ d: Date) -> String {
        let n = cal.dateComponents([.day], from: cal.startOfDay(for: d), to: aujourdhui).day ?? 0
        switch n {
        case 0: return "aujourd'hui"
        case 1: return "hier"
        case 2...6: return ecrit(d, "EEEE d")
        default: return ecrit(d, cal.component(.year, from: d) == cal.component(.year, from: aujourdhui) ? "d MMM" : "d MMM yyyy")
        }
    }
}

extension String {
    /// Majuscule au début seulement.
    var maj: String { prefix(1).uppercased() + dropFirst() }
}

/// Jamais « -0 » : une somme vide ou un écart minuscule donne 0.
func nombre(_ v: Double, _ dec: Int = 0) -> String { (abs(v) * pow(10, Double(dec)) < 0.5 ? 0 : v).formatted(.number.precision(.fractionLength(dec)).locale(Locale(identifier: "fr_FR"))) }
func duree(minutes m: Double) -> String { let t = Int(m.rounded()); return t < 60 ? "\(t) min" : "\(t / 60) h \(String(format: "%02d", t % 60))" }

/// « iPhone » ou « iPad », pour les textes : l'appli est la même sur les deux.
let appareil: String = {
    #if targetEnvironment(simulator)
    let m = ProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] ?? ""
    #else
    var i = utsname(); uname(&i)
    let m = withUnsafeBytes(of: &i.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
    #endif
    return m.hasPrefix("iPad") ? "iPad" : "iPhone"
}()
