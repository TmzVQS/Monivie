import Charts
import PhotosUI
import QuickLook
import SwiftUI

/// Prises de sang : la dernière, résultat par résultat, contre celle d'avant. Lecture et calculs sur l'iPhone (`Moteur/src/sang/`).
struct Sang: View {
    private var m: Modele { .ici }
    private var d: DossierSang { .ici }
    @State private var r = J()
    @State private var date: String?
    @State private var avec: String?
    @State private var verifie: AVerifier?
    @State private var montre: URL?
    @State private var fichiers = false
    @State private var photos = false
    @State private var choisies: [PhotosPickerItem] = []
    @Environment(\.dynamicTypeSize) private var taille

    private struct AVerifier: Identifiable { let p: J; var id: String { p.id.t } }

    var body: some View {
        Defile(couleur: Teinte.sang) {
            if d.enCours { Carte { HStack(spacing: 12) { ProgressView(); Text("Lecture du compte rendu…").foregroundStyle(.secondary) } } }
            if case .bloque = m.etat { SanteAbsente() }
            else if r.jours.l.isEmpty && r.attente.l.isEmpty && d.soucis.isEmpty { if !d.enCours && !r.nul { vide } }
            else { page }
        }
        .navigationTitle("Prises de sang")
        .toolbar { ToolbarItem(placement: .primaryAction) { Menu {
            ajouts
            Divider()
            Button { Task { await d.relit() } } label: { Label("Relire tous les documents", systemImage: "arrow.clockwise") }
        } label: { Label("Ajouter", systemImage: "plus") } } }
        .fileImporter(isPresented: $fichiers, allowedContentTypes: [.pdf, .image], allowsMultipleSelection: true) { x in if case .success(let l) = x { Task { await d.ajoute(l) } } }
        .photosPicker(isPresented: $photos, selection: $choisies, maxSelectionCount: 10, matching: .images)
        .onChange(of: choisies) { _, l in
            guard !l.isEmpty else { return }
            choisies = []
            Task {
                var x: [Data] = []
                for i in l { if let b = try? await i.loadTransferable(type: Data.self) { x.append(b) } }
                if x.count < l.count { m.message = "Une photo n'a pas pu être lue." }
                await d.ajoute(photos: x)
            }
        }
        .quickLookPreview($montre)
        .sheet(item: $verifie) { x in FicheVerification(p: x.p) }
        .task(id: "\(m.version) \(date ?? "") \(avec ?? "")") {
            var a: [String: Any] = [:]
            a["date"] = date; a["avec"] = avec
            if let x = try? await Moteur.appel("sang", a), !Task.isCancelled { r = x }
        }
    }

    @ViewBuilder private var ajouts: some View {
        Button { fichiers = true } label: { Label("Choisir un PDF", systemImage: "doc.text") }
        Button { photos = true } label: { Label("Choisir une photo", systemImage: "photo") }
    }

    private var vide: some View {
        Carte(titre: "Suivez vos prises de sang", symbole: "drop.fill", couleur: Teinte.sang) {
            Text("Ajoutez les comptes rendus de votre laboratoire, en PDF ou en photo. Moni-vie lit chaque résultat sur cet \(appareil), dit simplement s'il est normal, et le compare à la fois d'avant.").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            Button { fichiers = true } label: { Label("Choisir un PDF", systemImage: "doc.text").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 4) }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
            Button { photos = true } label: { Label("Choisir une photo", systemImage: "photo").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 4) }.buttonStyle(.bordered).buttonBorderShape(.capsule)
            Text("Depuis Mail : ouvrez le PDF, touchez Partager, puis Moni-vie. Vous pouvez aussi ranger vos documents dans Fichiers › Sur mon \(appareil) › Moni-vie › Prises de sang.").font(.footnote).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
    }

    @ViewBuilder private var page: some View {
        ForEach(r.attente.l, id: \.id.t) { p in
            Carte(titre: "À vérifier", symbole: "doc.text.magnifyingglass", couleur: Teinte.attention, note: p.date.dt.map { Jour.ecrit($0, "d MMMM yyyy") }) {
                Text("Ce compte rendu attend votre accord : \(p.motif.t).").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                Button("Vérifier") { verifie = AVerifier(p: p) }.buttonStyle(.borderedProminent)
            }
        }
        ForEach(d.soucis) { CarteSouci(s: $0) }
        if !r.jours.l.isEmpty {
            entete
            CarteBilanSang(r: r, date: r.date.t, avec: avec)
            let l = r.lignes.l
            let surveille = l.filter { $0.groupe.t == "surveille" }, mieux = l.filter { $0.groupe.t == "mieux" }, reste = l.filter { $0.groupe.t == "reste" }
            if !surveille.isEmpty { TitreGroupe("À surveiller"); tableau(surveille.filter { $0.sens.i < 0 } + surveille.filter { $0.sens.i >= 0 }) }
            if !r.conseils.l.isEmpty {
                TitreGroupe("Que faire pour aller mieux ?")
                ForEach(Array(r.conseils.l.enumerated()), id: \.element.titre.t) { i, c in CarteConseil(c: c, couleur: Teinte.sang, symbole: "drop.fill", ouvert: i == 0).id("\(r.date.t) \(c.titre.t)").demie() }
                Text(mentionConseils).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
            if !mieux.isEmpty { TitreGroupe("De retour à la normale"); tableau(mieux) }
            if !reste.isEmpty {
                TitreGroupe(surveille.isEmpty && mieux.isEmpty ? "Vos résultats" : "Le reste")
                ForEach(reste.reduce(into: [String]()) { if $0.last != $1.famille.t { $0.append($1.famille.t) } }, id: \.self) { f in tableau(reste.filter { $0.famille.t == f }, titre: f).demie() }
            }
            if !r.manquent.l.isEmpty { Text("Pas mesurés cette fois : \(r.manquent.textes.joined(separator: ", ")).").font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
            Carte(titre: r.prises.l.count > 1 ? "Documents" : "Document") {
                ForEach(r.prises.l, id: \.id.t) { p in
                    VStack(alignment: .leading, spacing: 8) {
                        Label { Text(p.fichier.t).lineLimit(1).truncationMode(.middle) } icon: { Image(systemName: p.image.b ? "photo" : "doc.text").foregroundStyle(.secondary) }
                        HStack { if let u = d.ou[p.id.t] { Button("Voir") { montre = u } }; Button("Corriger ou retirer") { verifie = AVerifier(p: p) } }.buttonStyle(.bordered).controlSize(.small)
                    }.font(.subheadline)
                }
            }
            Text("« Mieux » veut dire ici : plus près des valeurs de référence imprimées par le laboratoire. « Stable » : resté dans ces valeurs, ou resté en dehors sans bouger plus que les variations habituelles du corps. Ces repères ne remplacent pas l'avis de votre médecin, qui connaît votre situation.").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
    }

    private var entete: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(ecrit(r.date, "d MMMM yyyy")).font(.title2.bold())
            Text([r.labo.s, "\(r.lignes.l.count) résultats"].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")).font(.subheadline).foregroundStyle(.secondary)
            let jours = r.jours.l, i = jours.firstIndex { $0.date.t == r.date.t } ?? 0
            if jours.count > 1 {
                let sens = taille.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8)) : AnyLayout(HStackLayout(spacing: 8))
                sens {
                    Menu { Picker("Prise de sang", selection: Binding(get: { r.date.t }, set: { date = $0; avec = nil })) { ForEach(jours, id: \.date.t) { Text(ecrit($0.date)).tag($0.date.t) } } } label: { Label("Changer de date", systemImage: "calendar") }
                    if i + 2 < jours.count {
                        Menu { Picker("Comparer à", selection: $avec) { Text("la fois d'avant").tag(String?.none); ForEach(jours[(i + 1)...], id: \.date.t) { Text(ecrit($0.date)).tag(String?.some($0.date.t)) } } } label: { Label(avec == nil ? "Comparer à…" : "Contre \(ecrit(r.avec))", systemImage: "arrow.left.arrow.right") }
                    }
                }.font(.subheadline).buttonStyle(.bordered).buttonBorderShape(.capsule).lineLimit(1).minimumScaleFactor(0.8).padding(.top, 8)
            }
        }
    }
    private func ecrit(_ d: J, _ f: String = "d MMM yyyy") -> String { d.dt.map { Jour.ecrit($0, f) } ?? "" }

    private func tableau(_ l: [J], titre: String? = nil) -> some View {
        Carte(titre: titre) { VStack(spacing: 0) { ForEach(Array(l.enumerated()), id: \.element.code.t) { i, x in if i > 0 { Divider() }; LigneSang(x: x) } } }
    }
}

private struct CarteSouci: View {
    let s: DossierSang.Souci
    @State private var mdp = ""
    @State private var erreur: String?
    @State private var enCours = false
    var body: some View {
        Carte(titre: s.url.lastPathComponent, symbole: s.protege ? "lock.doc" : "exclamationmark.triangle", couleur: Teinte.attention) {
            Text(erreur ?? (s.protege ? "Ce PDF est \(s.texte)." : "Ce document n'a pas pu être lu : \(s.texte).")).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            if s.protege { HStack { SecureField("Mot de passe", text: $mdp).textFieldStyle(.roundedBorder).onSubmit(ouvre); Button("Lire", action: ouvre).buttonStyle(.bordered).disabled(mdp.isEmpty || enCours) } }
        }
    }
    private func ouvre() { guard !mdp.isEmpty else { return }; enCours = true; Task { erreur = await DossierSang.ici.ouvre(s, mdp); mdp = ""; enCours = false } }
}

/// À quelle prise de sang chaque résultat est comparé.
private func compareA(_ r: J) -> String? {
    guard r.compares.i > 0, let d = r.avec.dt else { return nil }
    let j = Jour.ecrit(d, "d MMMM yyyy")
    return r.choisi.b ? "Comparé au \(j)." : "Comparé au \(j), ou à la dernière fois où l'analyse a été faite."
}

/// La réponse d'abord : mieux, pareil ou moins bien ; puis, sur demande, l'explication de l'IA de l'iPhone.
private struct CarteBilanSang: View {
    let r: J
    let date: String
    let avec: String?
    @State private var ia: String?
    @State private var erreur: String?
    @State private var enCours: Task<Void, Never>?

    var body: some View {
        let t = r.bilan.teinte.i, c = t > 0 ? Teinte.bien : t < 0 ? Teinte.attention : Color.secondary
        Carte {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: t > 0 ? "checkmark.circle.fill" : t < 0 ? "exclamationmark.circle.fill" : "equal.circle.fill").font(.system(size: 30)).foregroundStyle(c)
                VStack(alignment: .leading, spacing: 3) { Text(r.bilan.titre.t).font(.title3.bold()); Text(r.bilan.texte.t).font(.subheadline).foregroundStyle(.secondary) }.fixedSize(horizontal: false, vertical: true)
            }
            if r.compares.i > 0 { HStack { compte(r.mieux.i, "mieux", "arrow.up.heart.fill", Teinte.bien); compte(r.stable.i, "stables", "equal", .secondary); compte(r.moins.i, "moins bien", "exclamationmark.triangle.fill", Teinte.attention) } }
            if let c = compareA(r) { Text(c).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
            if let ia { Divider(); TexteIA(t: ia); MentionIA() }
            else if enCours != nil { Divider(); HStack(spacing: 8) { ProgressView(); Text("L'IA de cet \(appareil) relit vos résultats…").foregroundStyle(.secondary) } }
            else if IA.dispo == .prete {
                Divider()
                Button { explique() } label: { Label("Expliquer simplement", systemImage: "sparkles") }.buttonStyle(.bordered).buttonBorderShape(.capsule)
                Text(erreur ?? "Écrit par l'IA de cet \(appareil). Rien n'est envoyé sur Internet.").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            } else if IA.possible { Divider(); IAAbsente().font(.caption) }
        }
        .onChange(of: "\(date) \(avec ?? "") \(r.lignes.l.count)") { enCours?.cancel(); enCours = nil; ia = nil; erreur = nil }
    }

    private func compte(_ n: Int, _ nom: String, _ s: String, _ c: Color) -> some View {
        VStack(spacing: 1) { HStack(spacing: 4) { Image(systemName: s).font(.caption).foregroundStyle(n > 0 ? c : .secondary); Text("\(n)").font(.chiffre).monospacedDigit() }; Text(nom).font(.caption).foregroundStyle(.secondary) }.frame(maxWidth: .infinity).accessibilityElement(children: .combine)
    }

    private func explique() {
        erreur = nil
        enCours = Task {
            do {
                var a: [String: Any] = ["sujet": "sang", "date": date]
                a["avec"] = avec
                let faits = try await Moteur.appel("ia.faits", a).t
                let t = try await IA.repond("Explique cette prise de sang en 5 à 8 phrases courtes. Commence par ce qui s'améliore, avec la valeur d'avant et celle d'aujourd'hui. Continue avec chaque résultat TROP HAUT ou TROP BAS : sa valeur, à quoi il sert, et ses causes fréquentes citées dans les faits. Finis par une question utile à poser au médecin sur ces résultats-là.", faits: faits)
                if !Task.isCancelled { ia = t }
            } catch { if !Task.isCancelled { erreur = error.localizedDescription } }
            if !Task.isCancelled { enCours = nil }
        }
    }
}

/// Nom d'une analyse. La précision entre parenthèses passe dessous, en petit : « Cholestérol LDL », puis « mauvais ».
private struct NomSang: View {
    let t: String
    private var morceaux: (String, String?) {
        guard t.hasSuffix(")"), let r = t.range(of: " (", options: .backwards) else { return (t, nil) }
        let p = t[r.upperBound...].dropLast()
        return p.count > 2 ? (String(t[..<r.lowerBound]), String(p)) : (t, nil)
    }
    var body: some View {
        let (n, p) = morceaux
        VStack(alignment: .leading, spacing: 1) {
            Text(n).fontWeight(.medium)
            if let p { Text(p).font(.caption).foregroundStyle(.secondary) }
        }.multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
    }
}

/// Le résultat contre celui d'avant. Les mots viennent du moteur : les mêmes sur le Mac et l'iPhone.
private struct EvolutionSang: View {
    let x: J
    var body: some View {
        let s = x.sens.i
        VStack(alignment: .leading, spacing: 1) {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                if let v = x.verdict.s, v != "inconnu" { Image(systemName: s > 0 ? "arrow.up.heart.fill" : s < 0 ? "exclamationmark.triangle.fill" : "equal").imageScale(.small) }
                Text(x.court.t)
            }.foregroundStyle(s > 0 ? Teinte.bien : s < 0 ? Teinte.attention : .secondary)
            if let d = x.avant.dit.s { Text(d).foregroundStyle(.secondary).monospacedDigit() }
        }.font(.caption).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
    }
}

/// Un résultat : valeur, place dans les valeurs de référence, évolution. Un toucher ouvre l'historique et l'explication.
struct LigneSang: View {
    let x: J
    @State private var ouvert = false
    @Environment(\.dynamicTypeSize) private var taille

    private var fleche: some View { Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.tertiary).rotationEffect(.degrees(ouvert ? 90 : 0)) }
    private func valeur(_ cote: HorizontalAlignment) -> some View {
        VStack(alignment: cote, spacing: 3) {
            Text(x.texte.t).font(.system(.body, design: .rounded).weight(.semibold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.6)
            if let e = x.etat.d, e != 0 { Text(e > 0 ? "trop haut" : "trop bas").font(.caption.weight(.semibold)).foregroundStyle(Teinte.attention).padding(.horizontal, 7).padding(.vertical, 2).background(Teinte.attention.opacity(0.15), in: .capsule).fixedSize() }
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button { withAnimation(.snappy) { ouvert.toggle() } } label: {
                VStack(alignment: .leading, spacing: 7) {
                    if taille.isAccessibilitySize {
                        NomSang(t: x.nom.t); valeur(.leading); Reglette(x: x)
                        HStack { EvolutionSang(x: x); Spacer(minLength: 8); fleche }
                    } else {
                        // Le nom a toute la place que la valeur lui laisse, et passe à la ligne sans rien pousser
                        HStack(alignment: .firstTextBaseline, spacing: 12) { NomSang(t: x.nom.t); Spacer(minLength: 0); valeur(.trailing).layoutPriority(1) }
                        HStack(spacing: 12) { Reglette(x: x).frame(width: 100); EvolutionSang(x: x); Spacer(minLength: 0); fleche }
                    }
                }.padding(.vertical, 10).contentShape(Rectangle())
            }.buttonStyle(.plain).accessibilityElement(children: .combine).accessibilityAddTraits(.isButton).accessibilityHint(ouvert ? "Fermer le détail" : "Voir l'historique et l'explication")
            if ouvert { detail.padding(.bottom, 14).padding(.top, 4) }
        }
        #if DEBUG
        .onAppear { if ProcessInfo.processInfo.arguments.contains("-ouvre-\(x.code.t)") { ouvert = true } }
        #endif
    }

    /// « Se rapproche des valeurs de référence depuis le 20 mai 2026 (− 12 %). »
    private var evolue: String? {
        guard let a = x.avant.date.dt else { return nil }
        let depuis = "depuis le \(Jour.ecrit(a, "d MMMM yyyy"))", p = x.pourcent.d.map { abs($0) < 0.5 ? "moins de 1 % d'écart" : "\($0 > 0 ? "+" : "−") \(nombre(abs($0))) %" }
        if x.verdict.t == "inconnu" { return p.map { "\($0.maj) \(depuis)." } }
        let mot = x.court.t.hasPrefix("De trop") ? x.court.t : x.mot.t
        return "\(mot) \(depuis)" + (p.map { " (\($0)\(x.petit.b ? ", dans les variations habituelles" : ""))" } ?? "") + "."
    }

    private var detail: some View {
        VStack(alignment: .leading, spacing: 10) {
            if x.serie.l.count > 1 { CourbeSang(x: x).frame(height: 170) }
            VStack(alignment: .leading, spacing: 4) {
                if !x.bornes.t.isEmpty { Text("Valeurs de référence du laboratoire : \(x.bornes.t)").foregroundStyle(.secondary) }
                if let p = evolue { Text(p) }
                if let c = x.avant.converti.s { Text("Le laboratoire avait écrit \(x.avant.texte.t), soit environ \(c).").foregroundStyle(.secondary) }
                if !x.role.t.isEmpty { Text(x.role.t) }
                if !x.causes.t.isEmpty { Text("Causes fréquentes : \(x.causes.t)") }
            }.font(.subheadline).fixedSize(horizontal: false, vertical: true)
            if !x.gestes.l.isEmpty { Text("Que faire ?").font(.headline); Gestes(l: x.gestes.textes); AvisMedecin(t: x.medecin.t, presse: 0) }
        }
    }
}

/// Place du résultat par rapport aux valeurs de référence ; le point pâle est le résultat auquel on compare.
private struct Reglette: View {
    let x: J
    private func place(_ v: Double, _ b: Double?, _ h: Double?) -> Double {
        let p: Double
        switch (b, h) {
        case (let b?, let h?): p = 0.25 + 0.5 * (v - b) / max(h - b, 1e-9)
        case (nil, let h?): p = 0.7 * v / max(h, 1e-9)
        case (let b?, nil): p = v < b ? 0.3 * v / max(b, 1e-9) : 0.3 + 0.7 * (1 - b / max(v, 1e-9))
        default: return 0.5
        }
        return min(0.96, max(0.04, p))
    }
    var body: some View {
        let b = x.bas.d, h = x.haut.d
        if let v = x.v.d, b != nil || h != nil {
            let zone = b != nil && h != nil ? (0.25, 0.75) : h != nil ? (0.0, 0.7) : (0.3, 1.0)
            let avant = x.avant, pareil = (avant.bas.d == nil) == (b == nil) && (avant.haut.d == nil) == (h == nil)
            GeometryReader { g in
                let w = g.size.width, y = g.size.height / 2
                Capsule().fill(Teinte.piste).frame(height: 5).position(x: w / 2, y: y)
                Capsule().fill(Teinte.bien.opacity(0.38)).frame(width: w * (zone.1 - zone.0), height: 5).position(x: w * (zone.0 + zone.1) / 2, y: y)
                if let a = avant.v.d { Circle().fill(Color.secondary.opacity(0.5)).frame(width: 7, height: 7).position(x: w * place(a, pareil ? avant.bas.d : b, pareil ? avant.haut.d : h), y: y) }
                Circle().fill(x.etat.d.map { $0 == 0 ? Teinte.bien : Teinte.attention } ?? Color.secondary).stroke(Teinte.carte, lineWidth: 2).frame(width: 12, height: 12).position(x: w * place(v, b, h), y: y)
            }.frame(height: 14).accessibilityHidden(true)
        } else { Text("sans référence").font(.caption).foregroundStyle(.tertiary).frame(maxWidth: .infinity) }
    }
}

private struct CourbeSang: View {
    let x: J
    @State private var vu: Date?
    var body: some View {
        let l = x.serie.l.compactMap { p in p.date.dt.map { (d: $0, p: p) } }
        let proche = vu.flatMap { v in l.min { abs($0.d.timeIntervalSince(v)) < abs($1.d.timeIntervalSince(v)) } }
        let v = l.flatMap { [$0.p.v.d, $0.p.bas.d, $0.p.haut.d].compactMap { $0 } }
        let bas = v.min() ?? 0, haut = v.max() ?? 1, marge = max((haut - bas) * 0.15, abs(haut) * 0.02)
        Chart {
            if let f = l.last?.p, f.bas.d != nil || f.haut.d != nil {
                RectangleMark(yStart: .value("Bas", f.bas.d ?? max(0, bas - marge)), yEnd: .value("Haut", f.haut.d ?? haut + marge)).foregroundStyle(Teinte.bien.opacity(0.10))
            }
            ForEach(l, id: \.d) { LineMark(x: .value("Date", $0.d), y: .value("Valeur", $0.p.v.n)).lineStyle(StrokeStyle(lineWidth: 2)).foregroundStyle(Teinte.sang) }
            ForEach(l, id: \.d) { PointMark(x: .value("Date", $0.d), y: .value("Valeur", $0.p.v.n)).symbolSize(60).foregroundStyle(($0.p.etat.d ?? 0) == 0 ? Teinte.sang : Teinte.attention) }
            if let q = proche {
                RuleMark(x: .value("Date", q.d)).foregroundStyle(Color.secondary.opacity(0.35)).annotation(position: .top, overflowResolution: .init(x: .fit(to: .chart), y: .disabled)) { Bulle(titre: Jour.ecrit(q.d, "d MMMM yyyy"), lignes: [q.p.texte.t]) }
            }
        }
        .chartYScale(domain: max(0, bas - marge)...(haut + marge))
        .chartXScale(range: .plotDimension(padding: 14))
        .chartYAxis { AxisMarks(values: .automatic(desiredCount: 4)) { AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel() } }
        .chartYAxisLabel(x.unite.t)
        .survol($vu)
        .accessibilityLabel("Historique, zone verte : valeurs de référence")
    }
}

// ---------- Vérification ----------

/// Ce qui a été lu, à comparer au document : on corrige, on retire, on accepte.
private struct FicheVerification: View {
    let p: J
    @Environment(\.dismiss) private var ferme
    @State private var date = Jour.aujourdhui
    @State private var labo = ""
    @State private var l: [Resultat] = []
    @State private var erreur: String?
    @State private var retire = false
    @State private var montre: URL?
    @Environment(\.dynamicTypeSize) private var taille

    struct Resultat: Identifiable {
        let id = UUID(), brut: J
        var valeur, bas, haut: String
        init(_ j: J) { brut = j; valeur = Self.ecrit(j.valeur.d); bas = Self.ecrit(j.bas.d); haut = Self.ecrit(j.haut.d) }
        static func ecrit(_ v: Double?) -> String { v.map { $0.formatted(.number.precision(.fractionLength(0...5)).grouping(.never).locale(Locale(identifier: "fr_FR"))) } ?? "" }
        static func lit(_ s: String) -> Double? { Double(s.filter { !$0.isWhitespace }.replacingOccurrences(of: ",", with: ".")) }
        static func bon(_ s: String, vide: Bool) -> Bool { s.trimmingCharacters(in: .whitespaces).isEmpty ? vide : (lit(s).map { $0 >= 0 && $0.isFinite } ?? false) }
        var bon: Bool { Self.bon(valeur, vide: false) && Self.bon(bas, vide: true) && Self.bon(haut, vide: true) }
        var json: [String: Any] {
            var o = brut.objet
            o["valeur"] = Self.lit(valeur) ?? 0; o["bas"] = Self.lit(bas) as Any? ?? NSNull(); o["haut"] = Self.lit(haut) as Any? ?? NSNull()
            for k in ["douteuse", "texte", "bornes"] { o[k] = nil }
            return o
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    if !p.motif.t.isEmpty { Label("Vérification demandée : \(p.motif.t).", systemImage: "exclamationmark.triangle.fill").foregroundStyle(Teinte.attention) }
                    if let u = DossierSang.ici.ou[p.id.t] { Button { montre = u } label: { Label("Voir le document", systemImage: "doc.text.magnifyingglass") } }
                    DatePicker("Prélèvement du", selection: $date, in: ...Jour.aujourdhui, displayedComponents: .date)
                    LabeledContent("Laboratoire") { TextField("Nom", text: $labo).multilineTextAlignment(.trailing) }
                }.font(.subheadline)
                Section {
                    ForEach($l) { $x in
                        VStack(alignment: .leading, spacing: 8) {
                            HStack { if x.brut.douteuse.b { Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(Teinte.attention).accessibilityLabel("À vérifier de près") }; Text(x.brut.nom.t).fontWeight(.medium) }
                            let sens = taille.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8)) : AnyLayout(HStackLayout(spacing: 10))
                            sens {
                                HStack(spacing: 5) {
                                    if !x.brut.op.t.isEmpty { Text(x.brut.op.t) }
                                    champ("Résultat", $x.valeur, false)
                                    Text(x.brut.unite.t).font(.caption).foregroundStyle(.secondary).lineLimit(1).fixedSize()
                                }
                                HStack(spacing: 5) { champ("mini", $x.bas, true); Text("à").foregroundStyle(.secondary); champ("maxi", $x.haut, true) }
                            }.font(.subheadline)
                        }.padding(.vertical, 2)
                    }.onDelete { l.remove(atOffsets: $0) }
                } header: { Text("Résultat, puis valeurs de référence") } footer: { Text("Glissez une ligne vers la gauche pour l'enlever.") }
                if let erreur { Section { Text(erreur).foregroundStyle(Teinte.mal) } }
                Section { Button("Retirer cette prise de sang", role: .destructive) { retire = true } }
            }
            .scrollDismissesKeyboard(.interactively)
            .navigationTitle(p.valide.b ? "Corriger" : "Vérifier").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Annuler") { ferme() } }
                ToolbarItem(placement: .confirmationAction) { Button(p.valide.b ? "Enregistrer" : "C'est juste") { enregistre() }.disabled(l.isEmpty || !l.allSatisfy(\.bon)) }
            }
            .confirmationDialog("Retirer ces résultats de Moni-vie ?", isPresented: $retire, titleVisibility: .visible) {
                Button("Retirer les résultats", role: .destructive) { enleve(false) }
                Button("Supprimer aussi le document", role: .destructive) { enleve(true) }
            }
            .quickLookPreview($montre)
        }
        .interactiveDismissDisabled()
        .onAppear {
            guard l.isEmpty else { return }
            date = p.date.dt ?? Jour.aujourdhui; labo = p.labo.t
            // Les valeurs douteuses d'abord
            l = p.valeurs.l.filter(\.douteuse.b).map(Resultat.init) + p.valeurs.l.filter { !$0.douteuse.b }.map(Resultat.init)
        }
    }

    private func champ(_ nom: String, _ t: Binding<String>, _ vide: Bool) -> some View {
        TextField(nom, text: t).keyboardType(.decimalPad).textFieldStyle(.roundedBorder).multilineTextAlignment(.trailing).monospacedDigit().foregroundStyle(Resultat.bon(t.wrappedValue, vide: vide) ? Color.primary : Teinte.mal)
    }

    private func enregistre() {
        Task {
            do { _ = try await Moteur.appel("sang.corrige", ["id": p.id.t, "date": Jour.texte(date), "labo": labo, "valeurs": l.map(\.json)]); await Modele.ici.relit(); ferme() }
            catch { erreur = error.localizedDescription }
        }
    }
    private func enleve(_ document: Bool) { Task { do { try await DossierSang.ici.retire(p.id.t, document: document); ferme() } catch { erreur = error.localizedDescription } } }
}
