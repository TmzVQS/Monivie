import AVFoundation
import Network
import SwiftUI

/// La base publique des médicaments (ANSM), téléchargée entière sur l'iPhone : ce qui est cherché ici n'est envoyé à personne.
@MainActor @Observable
final class BaseMedicaments {
    static let ici = BaseMedicaments()
    private static let site = "https://base-donnees-publique.medicaments.gouv.fr/download/"
    /// Les trois premiers sont indispensables ; les autres (ruptures, génériques, alertes) peuvent manquer un jour de panne.
    private static let fichiers = ["file/CIS_bdpm.txt", "file/CIS_CIP_bdpm.txt", "file/CIS_COMPO_bdpm.txt", "file/CIS_CIP_Dispo_Spec.txt", "file/CIS_GENER_bdpm.txt", "file/CIS_CPD_bdpm.txt", "CIS_InfoImportantes.txt"]
    private let d = UserDefaults.standard

    private(set) var etape: String?
    private(set) var erreur: String?
    private(set) var date: Date? = UserDefaults.standard.object(forKey: "medicamentsDate") as? Date
    private(set) var nombre = UserDefaults.standard.integer(forKey: "medicamentsNombre")
    var installee: Bool { nombre > 0 }
    var auto: Bool = UserDefaults.standard.object(forKey: "medicamentsAuto") as? Bool ?? true { didSet { d.set(auto, forKey: "medicamentsAuto") } }

    private static let dossier = URL.applicationSupportDirectory.appending(path: "Medicaments", directoryHint: .isDirectory)

    func appel(_ m: String, _ a: [String: Any] = [:]) async throws -> J {
        try await Moteur.appel("medicament." + m, a.merging(["dossier": Self.dossier.path(percentEncoded: false)]) { $1 })
    }
    func page(_ m: String, _ a: [String: Any] = [:]) async -> J? { let r = (try? await appel(m, a)) ?? J(); return Task.isCancelled ? nil : r }

    /// Télécharge tout, puis remplace l'ancienne liste d'un coup.
    func telecharge(discret: Bool = false) async {
        guard etape == nil else { return }
        etape = "Connexion…"; erreur = nil
        defer { etape = nil }
        let tmp = URL.temporaryDirectory.appending(path: "bdpm-\(UUID().uuidString)", directoryHint: .isDirectory)
        defer { try? FileManager.default.removeItem(at: tmp) }
        do {
            try FileManager.default.createDirectory(at: tmp, withIntermediateDirectories: true)
            let c = URLSessionConfiguration.ephemeral
            c.timeoutIntervalForRequest = 60; c.allowsExpensiveNetworkAccess = !discret; c.allowsConstrainedNetworkAccess = !discret
            let s = URLSession(configuration: c)
            defer { s.finishTasksAndInvalidate() }
            for (i, f) in Self.fichiers.enumerated() {
                etape = "Téléchargement… \(i + 1)/\(Self.fichiers.count)"
                do {
                    let (u, r) = try await s.download(from: URL(string: Self.site + f)!)
                    guard (r as? HTTPURLResponse)?.statusCode == 200 else { throw Erreur("Le site de la base des médicaments ne répond pas bien. Réessayez plus tard.") }
                    try FileManager.default.moveItem(at: u, to: tmp.appending(path: String(f.split(separator: "/").last!)))
                } catch { if i < 3 || Task.isCancelled { throw error } }
            }
            etape = "Préparation…"
            try FileManager.default.createDirectory(at: Self.dossier, withIntermediateDirectories: true)
            var dossier = Self.dossier, v = URLResourceValues()
            v.isExcludedFromBackup = true; try? dossier.setResourceValues(v)
            nombre = try await appel("importe", ["de": tmp.path(percentEncoded: false)]).nombre.i
            date = Date()
            d.set(nombre, forKey: "medicamentsNombre"); d.set(date, forKey: "medicamentsDate")
        } catch {
            guard !discret else { return }
            erreur = (error as? URLError).map { [.notConnectedToInternet, .dataNotAllowed].contains($0.code) ? "Pas de connexion Internet." : "Le site de la base des médicaments ne répond pas. Réessayez plus tard." } ?? error.localizedDescription
        }
    }

    /// Ruptures et alertes changent chaque semaine : relues en Wi-Fi, et au plus un essai par jour.
    func actualise() async {
        guard installee, auto, date.map({ Date().timeIntervalSince($0) > 7 * 86_400 }) ?? true else { return }
        let essai = d.object(forKey: "medicamentsEssai") as? Date
        guard essai.map({ abs(Date().timeIntervalSince($0)) > 86_400 }) ?? true else { return }
        d.set(Date(), forKey: "medicamentsEssai")
        await telecharge(discret: true)
    }

    func oublie() { Task { _ = try? await Moteur.appel("medicament.oublie") } }
}

/// Lien vers un site officiel.
struct Dehors: View {
    let titre: String, url: String
    var symbole = "arrow.up.right.square"
    var body: some View { if let u = URL(string: url), u.scheme == "https" { SwiftUI.Link(destination: u) { Label(titre, systemImage: symbole).frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle()) } } }
}

/// Télécharger la liste, ou dire de quand elle date.
struct CarteBase: View {
    var body: some View {
        let b = BaseMedicaments.ici
        Carte(titre: b.installee ? "Base officielle des médicaments" : "Chercher parmi tous les médicaments", symbole: "cross.case.fill", couleur: Teinte.soins, note: b.date.map { "du \(Jour.ecrit($0, "d MMMM"))" }) {
            Text(b.installee ? "\(nombre(Double(b.nombre))) médicaments autorisés en France, avec leurs ruptures et les alertes officielles. Consultable sans connexion." : "La base publique de l'agence du médicament (ANSM) se télécharge une fois, environ 17 Mo, puis se consulte sans connexion. Ce que vous cherchez reste sur cet \(appareil).").font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            if let e = b.erreur { Label(e, systemImage: "exclamationmark.triangle.fill").font(.subheadline).foregroundStyle(Teinte.attention).fixedSize(horizontal: false, vertical: true) }
            if let e = b.etape { HStack(spacing: 10) { ProgressView(); Text(e).font(.subheadline).foregroundStyle(.secondary) } }
            else if b.installee { Button("Mettre à jour") { Task { await b.telecharge() } }.buttonStyle(.bordered) }
            else { Button { Task { await b.telecharge() } } label: { Text("Télécharger").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 4) }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).tint(Teinte.soins) }
        }
    }
}

/// Chercher un médicament par nom, par substance, ou par sa boîte.
struct PageMedicaments: View {
    /// Choisir pour un traitement, au lieu d'ouvrir la fiche.
    var choisit: ((J) -> Void)?
    @State private var texte = ""
    @State private var r = J()
    @State private var scanne = false
    @State private var trouve: Trouve?
    private struct Trouve: Identifiable, Hashable { let cis, cip13: String, fin: String?; var id: String { cis + cip13 } }

    var body: some View {
        let b = BaseMedicaments.ici
        List {
            if !b.installee { CarteBase().listRowInsets(EdgeInsets()).listRowBackground(Color.clear) }
            else {
                Section { Button { scanne = true } label: { Label("Scanner une boîte", systemImage: "barcode.viewfinder") } } footer: { Text("Le petit carré de points (Datamatrix) sur la boîte donne aussi la date de péremption. Vous pouvez aussi taper les 13 chiffres ci-dessus.") }
                if texte.count >= 2 {
                    groupe("Médicaments", r.noms.l)
                    groupe("Contiennent cette substance", r.substances.l)
                    if r.noms.l.isEmpty, r.substances.l.isEmpty, !r.nul { ContentUnavailableView.search(text: texte).listRowBackground(Color.clear) }
                    if r.total.i > r.noms.l.count + r.substances.l.count { Text("\(r.total.i) résultats : ajoutez un mot ou une dose pour préciser.").font(.footnote).foregroundStyle(.secondary) }
                } else { CarteBase().listRowInsets(EdgeInsets()).listRowBackground(Color.clear) }
            }
        }
        .listeLisible()
        .searchable(text: $texte, placement: .navigationBarDrawer(displayMode: .always), prompt: "Nom, substance ou code de la boîte").autocorrectionDisabled()
        .navigationTitle(choisit == nil ? "Médicaments" : "Choisir").navigationBarTitleDisplayMode(.inline)
        .task(id: texte + "\(b.nombre)") {
            guard b.installee, texte.count >= 2 else { r = J(); return }
            // Une frappe en suit une autre : on attend la dernière
            try? await Task.sleep(for: .milliseconds(180))
            guard !Task.isCancelled else { return }
            let t = texte.filter { !$0.isWhitespace }
            if t.count == 13, t.allSatisfy(\.isNumber) { await lit(t) }
            else if let x = await b.page("cherche", ["texte": texte]) { r = x }
        }
        .sheet(isPresented: $scanne) { ScanBoite { c in scanne = false; ouvre(c) } }
        .navigationDestination(item: $trouve) { t in FicheMedicament(cis: t.cis, cip13: t.cip13, fin: t.fin) }
        .task { await b.actualise() }
    }

    private func lit(_ code: String) async { do { ouvre(try await BaseMedicaments.ici.appel("code", ["code": code])) } catch { Modele.ici.message = error.localizedDescription } }
    private func ouvre(_ c: J) {
        guard let choisit else { trouve = Trouve(cis: c.cis.t, cip13: c.cip13.t, fin: c.fin.s); return }
        Task { if let f = await BaseMedicaments.ici.page("fiche", ["cis": c.cis.t, "cip13": c.cip13.t]), !f.nul { choisit(J(f.objet.merging(["boite": c.objet]) { $1 })) } }
    }

    @ViewBuilder private func groupe(_ t: String, _ l: [J]) -> some View {
        if !l.isEmpty {
            Section(t) {
                ForEach(l, id: \.cis.t) { m in
                    if let choisit { Button { choisit(m) } label: { LigneMedicament(m: m) }.foregroundStyle(Color.primary) }
                    else { NavigationLink { FicheMedicament(cis: m.cis.t) } label: { LigneMedicament(m: m) } }
                }
            }
        }
    }
}

private struct LigneMedicament: View {
    let m: J
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(m.nom.t).fontWeight(.medium)
            Text([m.forme.t, m.substances.textes.prefix(3).joined(separator: " + ").lowercased()].filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary).lineLimit(2)
            if !m.vendu.b { Text("N'est plus vendu").font(.caption.weight(.medium)).foregroundStyle(Teinte.attention) }
            else if !m.rupture.nul { Text(m.rupture.titre.t).font(.caption.weight(.medium)).foregroundStyle(Teinte.attention) }
        }.contentShape(Rectangle()).accessibilityElement(children: .combine)
    }
}

/// Alertes de l'appli sur un médicament : doublon, allergie, rupture, information officielle.
struct Verifications: View {
    let l: [J]
    var body: some View {
        ForEach(Array(l.enumerated()), id: \.offset) { _, x in
            let grave = x.niveau.i >= 2
            VStack(alignment: .leading, spacing: 4) {
                Label { Text(x.titre.t).fontWeight(.semibold).fixedSize(horizontal: false, vertical: true) } icon: { Image(systemName: x.niveau.i >= 3 ? "exclamationmark.octagon.fill" : grave ? "exclamationmark.triangle.fill" : "info.circle.fill").foregroundStyle((x.niveau.i >= 3 ? Teinte.mal : grave ? Teinte.attention : Teinte.soins).vif) }
                Text(x.texte.t).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                if let u = x.url.s, !u.isEmpty { Dehors(titre: "Lire sur le site de l'ANSM", url: u).font(.subheadline) }
            }.frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

let mentionMedicaments = "Moni-vie ne vérifie pas les interactions entre médicaments et ne remplace ni la notice, ni votre pharmacien. En cas de surdosage : 15 ou 112."

struct FicheMedicament: View {
    let cis: String
    var cip13 = ""
    var fin: String?
    @State private var f = J()
    @State private var v: [J] = []
    @State private var ajoute = false
    @State private var absent = false

    var body: some View {
        Defile(couleur: Teinte.soins) {
            if absent { Carte { Text("Ce médicament n'est plus dans la base.").foregroundStyle(.secondary) } }
            else if !f.nul {
                Carte(titre: f.nom.t, symbole: "pills.fill", couleur: Teinte.soins) {
                    LignePaire(nom: "Forme", valeur: f.forme.t)
                    ForEach(f.substances.textes, id: \.self) { s in LignePaire(nom: f.substances.l.count > 1 ? "Contient" : "Substance", valeur: s.lowercased().maj) }
                    if let d = fin.flatMap(Jour.lit) {
                        LignePaire(nom: "Cette boîte périme", valeur: Jour.ecrit(d, "MMMM yyyy").maj)
                        if d < Jour.aujourdhui { Label("Boîte périmée : rapportez-la en pharmacie, ne la prenez pas.", systemImage: "exclamationmark.octagon.fill").foregroundStyle(Teinte.mal).fixedSize(horizontal: false, vertical: true) }
                    }
                    if !f.vendu.b { Label("N'est plus vendu en France.", systemImage: "info.circle.fill").foregroundStyle(Teinte.attention) }
                    Button { ajoute = true } label: { Label("Ajouter à mes traitements", systemImage: "plus").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 4) }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).tint(Teinte.soins)
                }
                if !v.isEmpty { Carte(titre: "À vérifier", symbole: "checkmark.shield.fill", couleur: Teinte.attention) { Verifications(l: v) } }
                Carte(titre: "Textes officiels", symbole: "doc.text.fill", couleur: .secondary) {
                    Dehors(titre: "Notice et résumé complet", url: f.notice.t)
                    Dehors(titre: "Signaler un effet indésirable", url: "https://signalement.social-sante.gouv.fr/", symbole: "exclamationmark.bubble")
                    ForEach(f.conditions.textes, id: \.self) { c in Label(c.lowercased() == "liste i" || c.lowercased() == "liste ii" ? "Sur ordonnance (liste \(c.split(separator: " ").last!.uppercased()))" : c.maj, systemImage: "signature").font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
                }.demie()
                if !f.infos.l.isEmpty {
                    Carte(titre: "Informations de l'ANSM", symbole: "megaphone.fill", couleur: Teinte.attention) {
                        ForEach(Array(f.infos.l.enumerated()), id: \.offset) { _, i in
                            VStack(alignment: .leading, spacing: 2) { Dehors(titre: i.titre.t, url: i.url.t); Text(i.jour.dt.map { Jour.ecrit($0, "d MMMM yyyy") } ?? "").font(.caption).foregroundStyle(.secondary) }
                        }
                    }.demie()
                }
                if !f.boites.l.isEmpty {
                    Carte(titre: "Boîtes", symbole: "shippingbox.fill", couleur: .secondary) {
                        ForEach(Array(f.boites.l.enumerated()), id: \.offset) { _, b in
                            VStack(alignment: .leading, spacing: 1) { Text(b.libelle.t).font(.subheadline).fixedSize(horizontal: false, vertical: true); Text([b.prix.t.isEmpty ? "prix libre" : "\(b.prix.t) €", b.taux.t.isEmpty ? "non remboursé" : "remboursé à \(b.taux.t)"].joined(separator: ", ")).font(.caption).foregroundStyle(.secondary) }
                        }
                    }.demie()
                }
                if !f.generiques.l.isEmpty {
                    Carte(titre: "Équivalents officiels", symbole: "equal.circle.fill", couleur: Teinte.bien, aide: "Ces médicaments sont dans le même groupe générique : votre pharmacien peut remplacer l'un par l'autre. Ne prenez jamais les deux.") {
                        ForEach(f.generiques.l.prefix(8), id: \.cis.t) { g in NavigationLink { FicheMedicament(cis: g.cis.t) } label: { HStack { Text(g.nom.t).multilineTextAlignment(.leading); Spacer(); Image(systemName: "chevron.right").imageScale(.small).foregroundStyle(.tertiary) }.contentShape(Rectangle()) }.buttonStyle(.plain) }
                        if f.generiques.l.count > 8 { Text("Et \(f.generiques.l.count - 8) autres.").font(.caption).foregroundStyle(.secondary) }
                    }.demie()
                }
                Text("Source : base de données publique des médicaments. " + mentionMedicaments).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
        }
        .navigationTitle("Médicament").navigationBarTitleDisplayMode(.inline)
        .task {
            guard let x = await BaseMedicaments.ici.page("fiche", ["cis": cis, "cip13": cip13]) else { return }
            f = x; absent = x.nul
            v = await Moteur.page("traitement.verifie", ["cis": cis, "nom": x.complet.t, "substances": x.substances.textes])?.l.filter { $0.genre.t != "info" } ?? []
        }
        .sheet(isPresented: $ajoute) { EditeTraitement(b: Brouillon(medicament: f)) }
    }
}

// ---------- Scanner ----------

struct ScanBoite: View {
    let trouve: (J) -> Void
    @Environment(\.dismiss) private var ferme
    @State private var droit = AVCaptureDevice.authorizationStatus(for: .video)
    @State private var dit: String?
    @State private var lampe = false
    @State private var occupe = false
    @State private var dernier = ""
    var body: some View {
        NavigationStack {
            Group {
                if AVCaptureDevice.default(for: .video) == nil { ContentUnavailableView("Pas d'appareil photo", systemImage: "camera", description: Text("Tapez les 13 chiffres de la boîte dans la recherche.")) }
                else if droit == .denied || droit == .restricted {
                    ContentUnavailableView { Label("Appareil photo refusé", systemImage: "camera") } description: { Text("Autorisez-le dans Réglages, ou tapez les 13 chiffres de la boîte dans la recherche.") } actions: { Button("Ouvrir Réglages") { if let u = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(u) } } }
                } else if droit == .authorized {
                    ZStack(alignment: .bottom) {
                        Viseur(lampe: lampe) { lu($0) }.ignoresSafeArea()
                        Text(dit ?? "Visez le petit carré de points, ou le code-barres").font(.headline).multilineTextAlignment(.center).padding(16).verre(18).padding(24)
                    }
                } else { ProgressView() }
            }
            .navigationTitle("Scanner une boîte").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Annuler") { ferme() } }
                if droit == .authorized, AVCaptureDevice.default(for: .video)?.hasTorch == true { ToolbarItem(placement: .primaryAction) { Button { lampe.toggle() } label: { Image(systemName: lampe ? "flashlight.on.fill" : "flashlight.off.fill") }.accessibilityLabel(lampe ? "Éteindre la lampe" : "Allumer la lampe") } }
            }
            .task { if droit == .notDetermined { _ = await AVCaptureDevice.requestAccess(for: .video); droit = AVCaptureDevice.authorizationStatus(for: .video) } }
        }
    }
    private func lu(_ code: String) {
        guard !occupe, code != dernier else { return }
        occupe = true; dernier = code
        Task {
            do { let c = try await BaseMedicaments.ici.appel("code", ["code": code]); UINotificationFeedbackGenerator().notificationOccurred(.success); trouve(c) }
            catch { dit = error.localizedDescription; occupe = false }
        }
    }
}

/// L'image de l'appareil photo ; rien n'est enregistré.
private struct Viseur: UIViewRepresentable {
    let lampe: Bool
    let lu: (String) -> Void
    func makeUIView(context: Context) -> Vue { let v = Vue(); v.lu = lu; v.commence(); return v }
    func updateUIView(_ v: Vue, context: Context) { v.lu = lu; v.eclaire(lampe) }
    static func dismantleUIView(_ v: Vue, coordinator: ()) { v.arrete() }

    final class Vue: UIView, AVCaptureMetadataOutputObjectsDelegate {
        var lu: ((String) -> Void)?
        private let session = AVCaptureSession(), file = DispatchQueue(label: "scan")
        private var camera: AVCaptureDevice?
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        private var image: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }

        func commence() {
            image.session = session; image.videoGravity = .resizeAspectFill
            // L'objectif qui met au point de près, quand il y en a plusieurs
            let c = AVCaptureDevice.default(.builtInTripleCamera, for: .video, position: .back) ?? .default(.builtInDualWideCamera, for: .video, position: .back) ?? .default(for: .video)
            guard let c, let e = try? AVCaptureDeviceInput(device: c), session.canAddInput(e) else { return }
            camera = c
            let s = AVCaptureMetadataOutput()
            session.addInput(e)
            guard session.canAddOutput(s) else { return }
            session.addOutput(s)
            s.setMetadataObjectsDelegate(self, queue: .main)
            s.metadataObjectTypes = [.dataMatrix, .ean13].filter(s.availableMetadataObjectTypes.contains)
            if (try? c.lockForConfiguration()) != nil {
                if c.isFocusModeSupported(.continuousAutoFocus) { c.focusMode = .continuousAutoFocus }
                // Un code minuscule : agrandi, on ne colle pas la boîte à l'objectif
                c.videoZoomFactor = min(c.activeFormat.videoMaxZoomFactor, c.deviceType == .builtInWideAngleCamera ? 1.8 : 3)
                c.unlockForConfiguration()
            }
            file.async { [session] in session.startRunning() }
        }
        func arrete() { eclaire(false); file.async { [session] in session.stopRunning() } }
        func eclaire(_ oui: Bool) {
            guard let c = camera, c.hasTorch, c.isTorchActive != oui, (try? c.lockForConfiguration()) != nil else { return }
            c.torchMode = oui ? .on : .off; c.unlockForConfiguration()
        }
        override func layoutSubviews() {
            super.layoutSubviews()
            guard let o = window?.windowScene?.interfaceOrientation, let l = image.connection else { return }
            let angle: CGFloat = switch o { case .landscapeLeft: 180; case .landscapeRight: 0; case .portraitUpsideDown: 270; default: 90 }
            if l.isVideoRotationAngleSupported(angle) { l.videoRotationAngle = angle }
        }
        nonisolated func metadataOutput(_ o: AVCaptureMetadataOutput, didOutput l: [AVMetadataObject], from c: AVCaptureConnection) {
            let codes = l.compactMap { $0 as? AVMetadataMachineReadableCodeObject }
            // Le carré de points dit plus (lot, péremption) que le code-barres
            guard let t = (codes.first { $0.type == .dataMatrix } ?? codes.first)?.stringValue else { return }
            MainActor.assumeIsolated { lu?(t) }
        }
    }
}
