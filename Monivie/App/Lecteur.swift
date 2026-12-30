import CryptoKit
import Foundation
import ImageIO
import Observation
import PDFKit
import Vision

/// Lit un compte rendu (PDF, photo ou scan) entièrement sur cet iPhone. Le texte d'un PDF est repris tel quel, avec sa place dans la page ;
/// la reconnaissance de texte d'iOS ne sert qu'aux images. Le moteur remet ensuite le tableau en lignes et cherche les résultats.
enum Lecteur {
    struct Lu { let id: String; let pages: [[[Any]]]; let image: Bool }
    struct Protege: Error { let essaye: Bool }

    static let extensions: Set<String> = ["pdf", "jpg", "jpeg", "png", "heic", "heif", "tif", "tiff", "webp"]
    static let tailleMax = 40 * 1024 * 1024

    static func empreinte(_ d: Data) -> String { SHA256.hash(data: d).map { String(format: "%02x", $0) }.joined() }

    static func lit(_ d: Data, id: String, motDePasse: String? = nil) throws -> Lu {
        guard d.prefix(1024).range(of: Data("%PDF-".utf8)) != nil else {
            guard let s = CGImageSourceCreateWithData(d as CFData, nil), let i = image(s) else { throw Erreur("ce n'est ni un PDF ni une photo lisible") }
            return Lu(id: id, pages: [try reconnait(i)], image: true)
        }
        guard let doc = PDFDocument(data: d) else { throw Erreur("ce PDF est abîmé") }
        if doc.isLocked { guard let m = motDePasse, doc.unlock(withPassword: m) else { throw Protege(essaye: motDePasse != nil) } }
        let pages = (0..<min(30, doc.pageCount)).compactMap { doc.page(at: $0) }
        let texte = pages.map(morceaux)
        // Une vraie page de résultats a des centaines de lettres ; un scan n'en a (presque) aucune
        if texte.joined().reduce(0, { $0 + (($1[0] as? String)?.count ?? 0) }) >= 80 { return Lu(id: id, pages: texte, image: false) }
        return Lu(id: id, pages: try pages.prefix(10).compactMap(dessine).map(reconnait), image: true)
    }

    /// Chaque mot de la page et sa place : [texte, x, bas, largeur, hauteur], `y` vers le bas. (Pas `characterBounds` : ses rangs
    /// ne comptent pas les retours à la ligne de `string`, et se décalent à chaque ligne.)
    private static func morceaux(_ p: PDFPage) -> [[Any]] {
        guard let t = p.string as NSString? else { return [] }
        let tr = p.transform(for: .cropBox)
        let haut = p.bounds(for: .cropBox).applying(tr).height
        var out: [[Any]] = []
        mots.enumerateMatches(in: t as String, range: NSRange(location: 0, length: min(t.length, 40_000))) { m, _, _ in
            guard let m, let r = p.selection(for: m.range)?.bounds(for: p).applying(tr), r.width > 0, r.height > 0 else { return }
            // Texte écrit de travers (mention dans la marge, filigrane)
            if m.range.length > 2, r.height > r.width * 1.6 { return }
            out.append([t.substring(with: m.range), r.minX, haut - r.minY, r.width, r.height])
        }
        return out
    }
    private static let mots = try! NSRegularExpression(pattern: "\\S+")

    /// Page scannée, à environ 300 points par pouce : en dessous, les petits caractères sont mal lus.
    private static func dessine(_ p: PDFPage) -> CGImage? {
        let b = p.bounds(for: .cropBox).applying(p.transform(for: .cropBox))
        let k = min(4.2, 3500 / max(b.width, b.height))
        guard b.width > 1, b.height > 1, let c = CGContext(data: nil, width: Int(b.width * k), height: Int(b.height * k), bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return nil }
        c.setFillColor(CGColor(gray: 1, alpha: 1))
        c.fill(CGRect(x: 0, y: 0, width: c.width, height: c.height))
        c.scaleBy(x: k, y: k)
        p.draw(with: .cropBox, to: c)
        return c.makeImage()
    }

    /// Photo remise à l'endroit, à une taille raisonnable.
    private static func image(_ s: CGImageSource) -> CGImage? {
        CGImageSourceCreateThumbnailAtIndex(s, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceThumbnailMaxPixelSize: 4000] as CFDictionary)
    }

    private static func reconnait(_ i: CGImage) throws -> [[Any]] {
        let r = VNRecognizeTextRequest()
        r.recognitionLevel = .accurate
        r.recognitionLanguages = ["fr-FR"]
        // Des nombres et des unités, pas des phrases : aucun « mot probable » à la place de ce qui est écrit
        r.usesLanguageCorrection = false
        try VNImageRequestHandler(cgImage: i).perform([r])
        let w = CGFloat(i.width), h = CGFloat(i.height)
        let l = (r.results ?? []).compactMap { o in o.topCandidates(1).first.map { (o, $0.string) } }
        // Photo prise un peu de travers : la page est redressée avec la pente de ses lignes les plus longues
        let pentes = l.map(\.0).filter { ($0.bottomRight.x - $0.bottomLeft.x) * w > 8 * ($0.topLeft.y - $0.bottomLeft.y) * h }
            .map { atan2(($0.bottomRight.y - $0.bottomLeft.y) * h, ($0.bottomRight.x - $0.bottomLeft.x) * w) }.sorted()
        let a = pentes.isEmpty ? 0 : -pentes[pentes.count / 2]
        return l.map { o, t in
            func p(_ q: CGPoint) -> CGPoint { let x = q.x * w, y = q.y * h; return CGPoint(x: x * cos(a) - y * sin(a), y: x * sin(a) + y * cos(a)) }
            let g = p(o.bottomLeft), d = p(o.bottomRight), haut = p(o.topLeft)
            return [t, g.x, -g.y, max(1, d.x - g.x), max(1, haut.y - g.y)]
        }
    }
}

/// Dossier « Prises de sang » de l'appli, visible dans l'app Fichiers : chaque nouveau document est lu à l'ouverture. Aucun n'est modifié.
@MainActor @Observable
final class DossierSang {
    static let ici = DossierSang()

    struct Souci: Identifiable { let url: URL; let texte: String; let protege: Bool; var id: String { url.path } }
    let dossier = URL.documentsDirectory.appending(path: "Prises de sang", directoryHint: .isDirectory)
    private(set) var enCours = false
    private(set) var soucis: [Souci] = []
    /// Où se trouve chaque document lu, pour le montrer.
    private(set) var ou: [String: URL] = [:]

    @ObservationIgnored private var vus: [String: (Date, Int, String)] = [:]
    @ObservationIgnored private var tache: Task<Void, Never>?
    @ObservationIgnored private var encore = false

    private func prepare() throws { try FileManager.default.createDirectory(at: dossier, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.complete]) }

    /// Lit les documents pas encore connus. Un seul passage à la fois ; une demande pendant la lecture en relance un.
    func scrute() async {
        if let t = tache { encore = true; await t.value; return }
        let t = Task { repeat { encore = false; await passe() } while encore }
        tache = t
        await t.value
        tache = nil
    }

    private func passe() async {
        try? prepare()
        let d = dossier
        let fichiers = await Task.detached { Self.liste(d) }.value
        guard let connus = try? await Moteur.appel("sang.connus").textes else { return }
        var deja = Set(connus), restent: [Souci] = [], ajoutes = 0, averifier = 0
        defer { enCours = false }
        for f in fichiers {
            if let v = vus[f.url.path], v.0 == f.date, v.1 == f.taille {
                if !v.2.isEmpty { ou[v.2] = f.url }
                if deja.contains(v.2) { continue }
                if let s = soucis.first(where: { $0.url == f.url }) { restent.append(s); continue }
            }
            do {
                let (id, connu) = try await Task.detached { [deja] () throws -> (String, Bool) in
                    if f.taille > Lecteur.tailleMax { throw Erreur("il est trop gros") }
                    let id = Lecteur.empreinte(try Data(contentsOf: f.url))
                    return (id, deja.contains(id))
                }.value
                vus[f.url.path] = (f.date, f.taille, id)
                ou[id] = f.url
                if connu { continue }
                enCours = true
                let lu = try await Task.detached(priority: .userInitiated) { try Lecteur.lit(try Data(contentsOf: f.url), id: id) }.value
                switch try await envoie(lu, f.url) { case "ajoutee": ajoutes += 1; case "averifier": averifier += 1; default: break }
                deja.insert(id)
            } catch let e as Lecteur.Protege {
                vus[f.url.path] = (f.date, f.taille, "")
                restent.append(Souci(url: f.url, texte: e.essaye ? "mot de passe incorrect" : "protégé par un mot de passe (souvent la date de naissance)", protege: true))
            } catch {
                vus[f.url.path] = (f.date, f.taille, "")
                restent.append(Souci(url: f.url, texte: error.localizedDescription, protege: false))
            }
        }
        soucis = restent
        guard ajoutes + averifier > 0 else { return }
        await Modele.ici.relit()
        if averifier > 0 { Modele.ici.message = averifier > 1 ? "\(averifier) prises de sang lues : vérifiez-les pour les ajouter." : "Prise de sang lue : vérifiez-la pour l'ajouter." }
        else { Modele.ici.message = ajoutes > 1 ? "\(ajoutes) prises de sang ajoutées." : "Prise de sang ajoutée." }
    }

    private func envoie(_ l: Lecteur.Lu, _ u: URL) async throws -> String { try await Moteur.appel("sang.lit", ["id": l.id, "fichier": u.lastPathComponent, "pages": l.pages, "image": l.image]).t }

    /// Ouvre un PDF protégé. Le mot de passe n'est gardé nulle part. Renvoie l'erreur à montrer.
    func ouvre(_ s: Souci, _ mdp: String) async -> String? {
        do {
            let lu = try await Task.detached { let b = try Data(contentsOf: s.url); return try Lecteur.lit(b, id: Lecteur.empreinte(b), motDePasse: mdp) }.value
            let r = try await envoie(lu, s.url)
            ou[lu.id] = s.url
            if let v = vus[s.url.path] { vus[s.url.path] = (v.0, v.1, lu.id) }
            soucis.removeAll { $0.id == s.id }
            await Modele.ici.relit()
            if r == "autre" { Modele.ici.message = "Aucun résultat d'analyse trouvé dans ce document." }
            return nil
        } catch is Lecteur.Protege { return "Mot de passe incorrect." } catch { return error.localizedDescription }
    }

    /// Copie les documents choisis dans le dossier, puis les lit.
    func ajoute(_ l: [URL]) async {
        for u in l {
            let acces = u.startAccessingSecurityScopedResource()
            defer { if acces { u.stopAccessingSecurityScopedResource() } }
            if u.standardizedFileURL.path.hasPrefix(dossier.standardizedFileURL.path + "/") { continue }
            do { try await range(try Data(contentsOf: u), nom: u.lastPathComponent) } catch { Modele.ici.message = "« \(u.lastPathComponent) » n'a pas pu être ajouté : \(error.localizedDescription)" }
        }
        await finit()
    }
    func ajoute(photos: [Data]) async {
        for (i, d) in photos.enumerated() {
            do { try await range(d, nom: "Photo du \(Jour.ecrit(Date(), "yyyy-MM-dd HH.mm"))\(photos.count > 1 ? " (\(i + 1))" : "").jpg") } catch { Modele.ici.message = "La photo n'a pas pu être ajoutée : \(error.localizedDescription)" }
        }
        await finit()
    }

    private var nouveaux: [String] = []
    private func range(_ d: Data, nom: String) async throws {
        try prepare()
        let id = Lecteur.empreinte(d)
        nouveaux.append(id)
        // Retiré autrefois, ajouté de nouveau exprès : à relire
        _ = try? await Moteur.appel("sang.reprend", ["id": id])
        // Le même document, déjà dans le dossier sous un autre nom
        if let u = ou[id], FileManager.default.fileExists(atPath: u.path) { return }
        let n = nom as NSString
        var vers = dossier.appending(path: nom), i = 2
        while FileManager.default.fileExists(atPath: vers.path) {
            if (try? Data(contentsOf: vers)) == d { return }
            vers = dossier.appending(path: "\(n.deletingPathExtension) \(i).\(n.pathExtension)"); i += 1
        }
        try d.write(to: vers, options: [.atomic, .completeFileProtection])
    }

    /// Ajouté à la main : on dit toujours ce que ça a donné.
    private func finit() async {
        let l = nouveaux
        nouveaux = []
        guard !l.isEmpty else { return }
        Modele.ici.message = nil
        await scrute()
        if Modele.ici.message == nil, soucis.isEmpty {
            let prises = Set((Modele.ici.sang.prises.l + Modele.ici.sang.attente.l).map(\.id.t))
            Modele.ici.message = l.contains(where: prises.contains) ? "Ce compte rendu est déjà là." : "Aucun nouveau résultat d'analyse trouvé dans ce document."
        }
    }

    func relit() async {
        _ = try? await Moteur.appel("sang.relit")
        vus = [:]; soucis = []
        Modele.ici.message = nil
        await scrute()
        if Modele.ici.message == nil { Modele.ici.message = "Aucun nouveau résultat trouvé dans vos documents." }
    }

    /// Retire les résultats, et le document si on le demande.
    func retire(_ id: String, document: Bool) async throws {
        _ = try await Moteur.appel("sang.retire", ["id": id])
        if document, let u = ou[id] { try? FileManager.default.removeItem(at: u); ou[id] = nil }
        await Modele.ici.relit()
    }

    nonisolated private struct Fichier: Sendable { let url: URL; let date: Date; let taille: Int }
    /// PDF et photos du dossier, sous-dossiers compris.
    nonisolated private static func liste(_ d: URL) -> [Fichier] {
        let cles: [URLResourceKey] = [.contentModificationDateKey, .fileSizeKey, .isRegularFileKey]
        guard let e = FileManager.default.enumerator(at: d, includingPropertiesForKeys: cles, options: [.skipsHiddenFiles]) else { return [] }
        var out: [Fichier] = []
        for case let u as URL in e {
            if e.level > 4 { e.skipDescendants(); continue }
            guard Lecteur.extensions.contains(u.pathExtension.lowercased()), let v = try? u.resourceValues(forKeys: Set(cles)), v.isRegularFile == true else { continue }
            out.append(Fichier(url: u, date: v.contentModificationDate ?? .distantPast, taille: v.fileSize ?? 0))
            if out.count >= 1000 { break }
        }
        return out.sorted { $0.url.path < $1.url.path }
    }
}
