import Charts
import SwiftUI

/// Onglet Santé, organisé comme l'app Santé : épinglés, catégories, puis une mesure. Mêmes mots et mêmes calculs que DomoTech.
struct Sante: View {
    private var m: Modele { .ici }
    var body: some View {
        Defile(couleur: Famille.de("coeur").couleur) {
            SanteAbsente()
            Blocs(page: "sante")
            if !m.mesures.isEmpty {
                Text("Ces données restent chiffrées sur cet \(appareil). Elles aident à suivre des habitudes, elles ne remplacent pas un avis médical.").font(.caption).foregroundStyle(.secondary).padding(.top, 6)
            }
            BoutonOrganiser()
        }
        .refreshable { await m.actualise(force: true) }
        .navigationTitle("Santé")
    }
}

/// Les mesures que la personne garde sous les yeux.
struct Epingles: View {
    private var m: Modele { .ici }
    @State private var choisit = false
    @AppStorage("epingles") private var epingles = epinglesDefaut
    var body: some View {
        HStack(alignment: .firstTextBaseline) { TitreGroupe("Épinglés"); Spacer(); Button("Modifier") { choisit = true } }.sheet(isPresented: $choisit) { ChoixEpingles(epingles: $epingles) }
        let l = epingles.split(separator: ",").compactMap { m.mesure(String($0)) }
        if l.isEmpty { Text("Touchez « Modifier » pour choisir les mesures à garder sous les yeux.").foregroundStyle(.secondary) }
        else { Paire { ForEach(l, id: \.cle.t) { x in NavigationLink(value: Lieu.mesure(x.cle.t)) { CarteMesure(x: x) }.buttonStyle(.carte) } } }
    }
}
let epinglesDefaut = "steps,sleep_total,hr_resting,weight,hrv_sdnn,active_kcal"

struct Categories: View {
    private var m: Modele { .ici }
    var body: some View {
        TitreGroupe("Toutes les catégories")
        Paire {
            ForEach(Famille.toutes) { f in
                if let v = principale(f) { NavigationLink(value: Lieu.famille(f.id)) { Tuile(nom: f.nom, symbole: f.symbole, couleur: f.couleur, detail: "\(v.court.t) : \(v.texte.t)") }.buttonStyle(.carte) }
            }
            if !m.sport.connus.l.isEmpty { NavigationLink(value: Lieu.sport) { Tuile(nom: "Séances", symbole: "figure.run", couleur: Teinte.sport, detail: m.sport.total.seances.i == 0 ? "Aucune ce mois-ci" : "\(m.sport.total.seances.i) ce mois-ci") }.buttonStyle(.carte) }
            if m.resume.repas.b { NavigationLink(value: Lieu.repas) { Tuile(nom: "Repas", symbole: "fork.knife", couleur: Teinte.repas, detail: m.repas.jours.i > 0 ? "\(nombre(m.repas.moyenne.kcal.n)) kcal par jour" : "Semaine en cours") }.buttonStyle(.carte) }
        }
    }
    private func principale(_ f: Famille) -> J? {
        let l = m.mesures.filter { $0.famille.t == f.id }
        return f.essentiel.lazy.compactMap { c in l.first { $0.cle.t == c } }.first ?? l.first
    }
}

/// Rien à montrer encore : dit pourquoi, et quoi faire.
struct SanteAbsente: View {
    private var m: Modele { .ici }
    var body: some View {
        if case .bloque(let e) = m.etat {
            Carte(titre: "Données fermées", symbole: "lock.fill", couleur: Teinte.attention) { Text(e).foregroundStyle(.secondary); Button("Réessayer") { Task { await m.reveille() } }.buttonStyle(.borderedProminent) }
        } else if m.etat == .aAutoriser {
            Carte(titre: "Votre santé, en clair", symbole: "heart.text.square.fill", couleur: .monivie) {
                Text("Moni-vie lit Santé et vous dit simplement où vous en êtes : sommeil, cœur, activité, repas. Tout est calculé sur cet \(appareil), rien ne part sur Internet.").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                Text("Dans la fenêtre qui s'ouvre, choisissez « Sélectionner les rubriques » en haut, puis « Toutes les données » : avec 30 jours seulement, Moni-vie ne peut pas vous comparer à votre habitude.").font(.subheadline).fixedSize(horizontal: false, vertical: true)
                Button { Task { await m.autorise() } } label: { Text("Autoriser Santé").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 4) }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
            }
        } else {
            if let e = m.erreur { Carte { Label(e, systemImage: "exclamationmark.triangle.fill").foregroundStyle(Teinte.attention).fixedSize(horizontal: false, vertical: true); Button("Réessayer") { Task { await m.actualise(force: true) } } } }
            if let e = m.etape, m.vide || m.reprise {
                Carte { HStack(spacing: 12) { ProgressView(); VStack(alignment: .leading, spacing: 2) { Text(m.vide ? "Lecture de Santé…" : "Reprise de tout l'historique…").fontWeight(.medium); Text(e).font(.caption).foregroundStyle(.secondary) } } }
            } else if m.vide, m.etat == .pret, m.etape == nil, m.erreur == nil {
                Carte(titre: "Aucune donnée trouvée", symbole: "heart.slash", couleur: .secondary) {
                    Text("Vérifiez que Moni-vie a le droit de lire Santé : app Santé › votre photo › Apps › Moni-vie › « Tout activer ».").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                    Button("Relire Santé") { Task { await m.actualise(force: true) } }.buttonStyle(.bordered)
                }
            }
        }
    }
}

/// Une catégorie, en couleur, avec sa mesure principale.
struct Tuile: View {
    let nom, symbole: String
    let couleur: Color
    let detail: String
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Image(systemName: symbole).font(.title2.weight(.semibold))
            Spacer(minLength: 12)
            Text(nom).font(.headline)
            Text(detail).font(.footnote.weight(.medium)).lineLimit(2).minimumScaleFactor(0.85)
        }
        .foregroundStyle(.white).padding(14).frame(maxWidth: .infinity, minHeight: 116, alignment: .leading)
        .background(alignment: .bottomTrailing) { Image(systemName: symbole).font(.system(size: 76, weight: .bold)).foregroundStyle(.white.opacity(0.16)).rotationEffect(.degrees(-10)).offset(x: 14, y: 14) }
        .background { ZStack { LinearGradient(colors: [couleur.vif.voisine(0.03), couleur.vif, couleur.vif.voisine(-0.05)], startPoint: .topTrailing, endPoint: .bottomLeading); LinearGradient(colors: [.black.opacity(0.06), .black.opacity(0.26)], startPoint: .top, endPoint: .bottom) } }
        .overlay { RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(LinearGradient(colors: [.white.opacity(0.75), .white.opacity(0.08), .white.opacity(0.25)], startPoint: .topLeading, endPoint: .bottomTrailing), lineWidth: 1.2) }
        .clipShape(.rect(cornerRadius: 20, style: .continuous)).contentShape(Rectangle()).accessibilityElement(children: .combine)
    }
}

/// En-tête d'une catégorie ou d'une mesure : ce qu'on regarde, en une phrase.
struct EnTete: View {
    let symbole, phrase: String
    let couleur: Color
    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            Image(systemName: symbole).font(.system(size: 22, weight: .semibold)).foregroundStyle(couleur.vif).frame(width: 50, height: 50).verre(16).accessibilityHidden(true)
            Text(phrase).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true).frame(minHeight: 50)
        }.padding(.bottom, 4)
    }
}

/// Une mesure et ce qu'elle veut dire : pages de catégorie.
struct CarteExpliquee: View {
    let x: J
    var body: some View {
        let f = Famille.de(x.famille.t)
        // Les deux premières phrases suffisent ici ; la suite est sur la page de la mesure
        let p = x.info.t.components(separatedBy: ". ").prefix(2).joined(separator: ". "), dit = p.isEmpty || p.hasSuffix(".") ? p : p + "."
        VStack(alignment: .leading, spacing: 8) {
            HStack { Text(x.nom.t).font(.headline).foregroundStyle(f.couleur); Spacer(minLength: 6); Text(x.jour.dt.map(Jour.court) ?? "").font(.caption).foregroundStyle(.secondary); Image(systemName: "chevron.right").imageScale(.small).foregroundStyle(.tertiary) }
            HStack(alignment: .bottom, spacing: 16) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(x.texte.t).font(.system(.title, design: .rounded).weight(.semibold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7)
                    if let e = x.evolution.d { Evolution(v: e, sens: x.sens.i, contre: "sur 7 jours") }
                }
                Spacer(minLength: 8)
                if x.sparkline.l.count(where: { $0.d != nil }) > 1 { Etincelle(v: x.sparkline.l.map(\.d), barres: x.cumul.b, couleur: f.couleur).frame(width: 110, height: 44) }
            }
            if !dit.isEmpty { Text(dit).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
        }
        .padding(16).frame(maxWidth: .infinity, alignment: .topLeading).fondCarte().contentShape(Rectangle()).accessibilityElement(children: .combine)
    }
}

struct CarteMesure: View {
    let x: J
    var body: some View {
        let f = Famille.de(x.famille.t)
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 5) { Image(systemName: f.symbole).imageScale(.small); Text(x.court.t).lineLimit(1).minimumScaleFactor(0.8) }.font(.subheadline.weight(.semibold)).foregroundStyle(f.couleur)
            Text(x.texte.t).font(.chiffre).monospacedDigit().lineLimit(1).minimumScaleFactor(0.6)
            if let e = x.evolution.d { Evolution(v: e, sens: x.sens.i, contre: "7 j") } else { Text(x.jour.dt.map(Jour.court) ?? " ").font(.caption).foregroundStyle(.secondary) }
            Etincelle(v: x.sparkline.l.map(\.d), barres: x.cumul.b, couleur: f.couleur).frame(height: 30)
        }
        .padding(14).frame(maxWidth: .infinity, alignment: .leading).fondCarte().contentShape(Rectangle()).accessibilityElement(children: .combine)
    }
}

/// 7 derniers jours, sans axe.
struct Etincelle: View {
    let v: [Double?]
    let barres: Bool
    let couleur: Color
    var body: some View {
        Canvas { c, t in
            let l = v.compactMap { $0 }
            guard let haut = l.max(), let bas = l.min(), v.count > 1 else { return }
            let pas = t.width / CGFloat(v.count)
            if barres {
                for (i, x) in v.enumerated() {
                    guard let x, haut > 0 else { continue }
                    let h = max(2, t.height * x / haut)
                    c.fill(Path(roundedRect: CGRect(x: CGFloat(i) * pas + 1.5, y: t.height - h, width: pas - 3, height: h), cornerRadius: 2), with: .color(i == v.count - 1 ? couleur.vif : couleur.vif.opacity(0.4)))
                }
            } else {
                let y = { (x: Double) in haut == bas ? t.height / 2 : 4 + (t.height - 8) * (1 - (x - bas) / (haut - bas)) }
                var p = Path(), dernier: CGPoint?
                for (i, x) in v.enumerated() {
                    guard let x else { continue }
                    let q = CGPoint(x: (CGFloat(i) + 0.5) * pas, y: y(x))
                    if dernier == nil { p.move(to: q) } else { p.addLine(to: q) }
                    dernier = q
                }
                c.stroke(p, with: .color(couleur.vif.opacity(0.6)), style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
                if let d = dernier { c.fill(Path(ellipseIn: CGRect(x: d.x - 3.5, y: d.y - 3.5, width: 7, height: 7)), with: .color(couleur.vif)) }
            }
        }.accessibilityHidden(true)
    }
}

struct Anneaux: View {
    let a: J
    var trait: CGFloat = 15
    var body: some View {
        let l: [(Double, Color)] = [(a.bouger.n / max(1, a.butBouger.n), Teinte.bouger), (a.exercice.n / max(1, a.butExercice.n), Teinte.exercice), (a.debout.n / max(1, a.butDebout.n), Teinte.debout)]
        ZStack {
            ForEach(0..<3, id: \.self) { i in
                let (v, c) = l[i]
                ZStack {
                    ArcVerre(part: v, couleur: c, trait: trait)
                    // Deuxième tour : l'objectif est dépassé
                    if v > 1 { Circle().trim(from: 0, to: min(1, v - 1)).stroke(c.eclat, style: StrokeStyle(lineWidth: trait, lineCap: .round)).rotationEffect(.degrees(-90)).shadow(color: .black.opacity(0.35), radius: 2) }
                }.padding(CGFloat(i) * (trait + 2) + trait / 2)
            }
        }.accessibilityHidden(true)
    }
}

struct CarteAnneaux: View {
    let a: J
    var visuel = "anneaux"
    var regle: CarteVisuelle?
    var body: some View {
        Carte(titre: "Activité", symbole: "flame.fill", couleur: Teinte.bouger, note: "aujourd'hui", regle: regle) {
            if visuel == "barres" {
                ForEach([("Bouger", a.bouger.n, a.butBouger.n, "kcal", Teinte.bouger), ("M'entraîner", a.exercice.n, a.butExercice.n, "min", Teinte.exercice), ("Me lever", a.debout.n, a.butDebout.n, "h", Teinte.debout)], id: \.0) { n, v, but, u, c in
                    VStack(alignment: .leading, spacing: 5) {
                        HStack { Text(n).foregroundStyle(.secondary); Spacer(minLength: 8); Text("\(nombre(v)) / \(nombre(but)) \(u)").fontWeight(.semibold).monospacedDigit() }.font(.subheadline)
                        Barre(part: v / max(1, but), couleur: c)
                    }.accessibilityElement(children: .combine)
                }
            } else {
            HStack(spacing: 20) {
                if visuel == "anneaux" { Anneaux(a: a, trait: 14).frame(width: 118, height: 118) }
                VStack(alignment: .leading, spacing: 8) {
                    ligne("Bouger", a.bouger.n, a.butBouger.n, "kcal", Teinte.bouger)
                    ligne("M'entraîner", a.exercice.n, a.butExercice.n, "min", Teinte.exercice)
                    ligne("Me lever", a.debout.n, a.butDebout.n, "h", Teinte.debout)
                }
                Spacer(minLength: 0)
            }
            }
        }
    }
    private func ligne(_ nom: String, _ v: Double, _ but: Double, _ u: String, _ c: Color) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 5) { Circle().fill(c.relief).frame(width: 9, height: 9); Text(nom).font(.footnote).foregroundStyle(.secondary) }
            Text("\(nombre(v)) / \(nombre(but)) \(u)").font(.system(.body, design: .rounded).weight(.semibold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7)
        }.accessibilityElement(children: .combine)
    }
}

// ---------- Sommeil ----------

enum Phase: Int, CaseIterable {
    case profond, paradoxal, leger, endormi, eveil, auLit
    var nom: String { ["Profond", "Paradoxal", "Léger", "Endormi", "Éveillé", "Au lit"][rawValue] }
    var couleur: Color { [Teinte.profond, Teinte.paradoxal, Teinte.leger, Teinte.leger, Teinte.eveil, Color.gray.opacity(0.4)][rawValue] }
}

struct BoutNuit: Identifiable {
    let id: Int
    let du, au: Date
    let phase: Phase
    static func lit(_ n: J) -> [BoutNuit] {
        n.phases.l.enumerated().compactMap { i, p in Phase(rawValue: p.phase.i).map { BoutNuit(id: i, du: Date(timeIntervalSince1970: p.du.n), au: Date(timeIntervalSince1970: p.au.n), phase: $0) } }
    }
    var minutes: Double { au.timeIntervalSince(du) / 60 }
}

struct Hypnogramme: View {
    let bouts: [BoutNuit]
    var axes = true
    var body: some View {
        // « Au lit » n'est montré que si on n'a rien de plus précis
        let precis = bouts.contains { $0.phase != .auLit }
        let l = bouts.filter { !precis || $0.phase != .auLit }
        let lignes = [Phase.eveil, .paradoxal, .leger, .endormi, .profond, .auLit].filter { p in l.contains { $0.phase == p } }
        Chart(l) { b in
            BarMark(xStart: .value("Début", b.du), xEnd: .value("Fin", b.au), y: .value("Phase", b.phase.nom), height: .fixed(axes ? 16 : 12)).foregroundStyle(b.phase.couleur.gradient).cornerRadius(3)
        }
        .chartYScale(domain: lignes.map(\.nom))
        .chartXAxis { if axes { AxisMarks(values: .stride(by: .hour, count: 2)) { AxisGridLine(); AxisValueLabel(format: .dateTime.hour()) } } }
        .chartXScale(domain: (l.map(\.du).min() ?? .now)...(l.map(\.au).max() ?? .now))
        .chartYAxis { AxisMarks(preset: .extended, position: .leading) { AxisValueLabel() } }
    }
}

struct CarteNuit: View {
    let nuit: J
    var visuel = "phases"
    var regle: CarteVisuelle?
    var body: some View {
        let b = BoutNuit.lit(nuit)
        let dort = b.filter { ![.eveil, .auLit].contains($0.phase) }.reduce(0) { $0 + $1.minutes }
        Carte(titre: "Sommeil", symbole: "bed.double.fill", couleur: Famille.de("sommeil").couleur, note: nuit.jour.dt.map { "nuit du \(Jour.ecrit(Jour.plus($0, -1), "d")) au \(Jour.ecrit($0, "d MMMM"))" }, regle: regle) {
            HStack(alignment: .firstTextBaseline) {
                Text(duree(minutes: dort > 0 ? dort : b.reduce(0) { $0 + $1.minutes })).font(.chiffre)
                if let a = b.map(\.du).min(), let z = b.map(\.au).max() { Text("de \(Jour.ecrit(a, "HH:mm")) à \(Jour.ecrit(z, "HH:mm"))").font(.subheadline).foregroundStyle(.secondary) }
            }
            // Sans phases (téléphone seul), seul le déroulé veut dire quelque chose
            if phases(b).count < 2 || visuel == "phases" { Hypnogramme(bouts: b).frame(height: 110) }
            else if visuel == "anneau" { NuitAnneau(b: b) } else if visuel == "bande" { NuitBande(b: b) } else { NuitChiffres(b: b) }
        }.contentShape(Rectangle())
    }
}

struct PageNuit: View {
    @State private var jour: Date?
    @State private var n = J()
    @State private var mois = J()

    var body: some View {
        Defile(couleur: Famille.de("sommeil").couleur) {
            Navigation(titre: titre, dernier: montre >= Jour.aujourdhui) { d in jour = Jour.plus(montre, d) }
            let b = BoutNuit.lit(n)
            if b.isEmpty { Carte { Text("Pas de phases de sommeil pour cette nuit.").foregroundStyle(.secondary) } }
            else {
                Carte { Hypnogramme(bouts: b).frame(height: 190) }
                Paire {
                    let total = b.filter { $0.phase != .auLit }.reduce(0) { $0 + $1.minutes }
                    ForEach([Phase.profond, .paradoxal, .leger, .endormi, .eveil], id: \.self) { p in
                        let t = b.filter { $0.phase == p }.reduce(0) { $0 + $1.minutes }
                        if t > 0 {
                            Carte { VStack(alignment: .leading, spacing: 3) {
                                HStack(spacing: 6) { Circle().fill(p.couleur.relief).frame(width: 9, height: 9); Text(p.nom).font(.subheadline) }
                                Text(duree(minutes: t)).font(.chiffre)
                                Text("\(nombre(t / max(1, total) * 100)) % de la nuit").font(.caption).foregroundStyle(.secondary)
                            } }
                        }
                    }
                }
            }
            if mois.series.l.contains(where: { !$0.points.l.isEmpty }) { Carte(titre: "Le mois : \(mois.titre.t.lowercased())") { BarresSommeil(r: mois).frame(height: 230) } }
        }
        .navigationTitle("Sommeil").navigationBarTitleDisplayMode(.inline)
        .task(id: "\(jour.map(Jour.texte) ?? "") \(Modele.ici.version)") {
            var a: [String: Any] = [:]
            if let jour { a["date"] = Jour.texte(jour) }
            guard let x = await Moteur.page("sante.nuit", a) else { return }
            n = x
            if let x = await Moteur.page("sante.courbe", ["cles": ["sleep_deep", "sleep_rem", "sleep_light", "sleep_awake"], "periode": "mois", "date": Jour.texte(montre)]) { mois = x }
        }
    }
    /// La nuit montrée : celle choisie, sinon la dernière connue.
    private var montre: Date { jour ?? n.jour.dt ?? Jour.aujourdhui }
    private var titre: String { (jour ?? n.jour.dt).map { "Nuit du \(Jour.ecrit(Jour.plus($0, -1), "d")) au \(Jour.ecrit($0, "d MMMM"))" } ?? "Dernière nuit" }
}

struct BarresSommeil: View {
    let r: J
    @State private var vu: Date?
    private let ordre: [(String, String, Color)] = [("sleep_deep", "Profond", Teinte.profond), ("sleep_rem", "Paradoxal", Teinte.paradoxal), ("sleep_light", "Léger", Teinte.leger), ("sleep_awake", "Éveillé", Teinte.eveil)]
    /// Tout en heures (les éveils arrivent en minutes).
    private func h(_ cle: String, _ v: Double) -> Double { cle == "sleep_awake" ? v / 60 : v }
    private func points(_ cle: String) -> [J] { r.series.l.first { $0.cle.t == cle }?.points.l ?? [] }
    private func lignes(_ d: Date) -> [String] {
        ordre.compactMap { cle, nom, _ -> String? in
            let p = points(cle).first { p in p.date.dt.map { Jour.cal.isDate($0, inSameDayAs: d) } ?? false }
            return p.map { "\(nom) : \(duree(minutes: h(cle, $0.v.n) * 60))" }
        }
    }
    var body: some View {
        Chart {
            ForEach(ordre, id: \.0) { cle, nom, _ in
                ForEach(Array(points(cle).enumerated()), id: \.offset) { _, p in
                    BarMark(x: .value("Nuit", p.date.dt ?? .now, unit: .day), y: .value("Heures", h(cle, p.v.n)), width: .ratio(0.7)).foregroundStyle(by: .value("Phase", nom))
                }
            }
            if let vu {
                RuleMark(x: .value("Nuit", vu, unit: .day)).foregroundStyle(Color.secondary.opacity(0.4)).annotation(position: .top, overflowResolution: .init(x: .fit(to: .chart), y: .disabled)) {
                    Bulle(titre: Jour.ecrit(vu, "EEEE d MMMM"), lignes: lignes(vu))
                }
            }
        }
        .chartForegroundStyleScale(domain: ordre.map(\.1), range: ordre.map(\.2))
        .chartYAxisLabel("heures")
        .chartXScale(domain: (r.du.dt ?? .now)...Jour.plus(r.au.dt ?? .now, 1))
        .survol($vu)
    }
}

// ---------- Signes, tendances ----------

/// La dernière nuit contre l'habitude : une règle par signe, qui se lit sans mode d'emploi.
struct CarteSignes: View {
    let l: [J]
    var visuel = "regles"
    var body: some View {
        let hors = l.filter { $0.etat.i != 0 }.count
        Carte {
            Label(hors == 0 ? "Nuit normale : tout est comme d'habitude." : hors == 1 ? "Un signe sort de votre habitude." : "\(hors) signes sortent de votre habitude.", systemImage: hors == 0 ? "checkmark.circle.fill" : "exclamationmark.circle.fill")
                .foregroundStyle(hors == 0 ? Teinte.bien : Teinte.attention).font(.headline)
            let points = ["regles", "colonnes"].contains(visuel)
            Text(hors == 0 ? points ? "Le point est la valeur de cette nuit. La zone colorée est là où il se trouve d'habitude, d'après vos 4 dernières semaines." : "Comparé à vos 4 dernières semaines." : (points ? "Le point est la valeur de cette nuit, la zone colorée votre habitude. " : "") + "Un écart isolé arrive souvent : effort, repas tardif, alcool, mauvais sommeil ou début de maladie. S'il dure ou si vous vous sentez mal, parlez-en à un médecin.")
                .font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            switch visuel {
            case "colonnes": SignesColonnes(l: l)
            case "tuiles": SignesTuiles(l: l)
            case "bref": SignesBref(l: l)
            default: ForEach(Array(l.enumerated()), id: \.offset) { _, x in Divider(); ligne(x) }
            }
        }
    }
    private func ligne(_ x: J) -> some View {
        let f = Famille.de(x.famille.t), c = x.etat.i == 0 ? f.couleur : Teinte.attention
        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                NavigationLink(value: Lieu.mesure(x.cle.t)) { Text(x.court.t).fontWeight(.medium) }.buttonStyle(.plain)
                Explique(titre: x.nom.t, texte: x.info.t)
                Spacer(minLength: 8)
                Text(x.texte.t).font(.system(.body, design: .rounded).weight(.semibold)).monospacedDigit()
            }
            GeometryReader { g in
                let w = g.size.width
                ZStack(alignment: .leading) {
                    Capsule().fill(Teinte.piste).frame(height: 8)
                    Capsule().fill(f.couleur.vif.opacity(0.3)).frame(width: w / 2, height: 8).offset(x: w / 4)
                    PointVerre(couleur: c, taille: 18).offset(x: (w - 16) * (0.5 + x.position.n / 4))
                }.frame(maxHeight: .infinity)
            }.frame(height: 18).accessibilityHidden(true)
            HStack { Text("D'habitude : \(x.fourchette.t)").foregroundStyle(.secondary); Spacer(minLength: 6); Text(x.etat.i == 0 ? "comme d'habitude" : x.etat.i > 0 ? "plus haut" : "plus bas").foregroundStyle(x.etat.i == 0 ? Color.secondary : Teinte.attention) }.font(.caption)
        }
    }
}

struct CarteTendance: View {
    let x: J
    var body: some View {
        let f = Famille.de(x.famille.t)
        Carte(titre: x.nom.t, symbole: x.hausse.b ? "arrow.up.circle.fill" : "arrow.down.circle.fill", couleur: x.bien.nul ? .secondary : x.bien.b ? Teinte.bien : Teinte.attention) {
            Text(x.texte.t).font(.callout).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            // Deux barres sur la même échelle, avec leur valeur
            let haut = max(x.recent.n, x.avant.n, 0.0001)
            barre("3 mois d'avant", x.avant.n / haut, x.avantTexte.t, f.couleur.opacity(0.4))
            barre("4 semaines", x.recent.n / haut, x.recentTexte.t, f.couleur)
        }.contentShape(Rectangle())
    }
    private func barre(_ nom: String, _ v: Double, _ t: String, _ c: Color) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            HStack { Text(nom).foregroundStyle(.secondary); Spacer(); Text(t).monospacedDigit() }.font(.caption)
            Barre(part: v, couleur: c)
        }
    }
}

struct ChoixEpingles: View {
    @Binding var epingles: String
    @Environment(\.dismiss) private var ferme
    @State private var mode = EditMode.active
    @State private var demande = false
    @State private var ouverte: Famille?
    private var cles: [String] { epingles.split(separator: ",").map(String.init) }
    var body: some View {
        let mesures = Modele.ici.mesures, noms = Dictionary(mesures.map { ($0.cle.t, $0.nom.t) }) { a, _ in a }, vues = cles.filter { noms[$0] != nil }
        NavigationStack {
            List {
                Section {
                    Button("Remettre les épingles d'origine", systemImage: "arrow.counterclockwise") { demande = true }.disabled(epingles == epinglesDefaut).foregroundStyle(epingles == epinglesDefaut ? Color.secondary : .monivie)
                        .confirmationDialog("Remettre les 6 épingles d'origine ?", isPresented: $demande, titleVisibility: .visible) { Button("Remettre") { withAnimation { epingles = epinglesDefaut } } } message: { Text("Pas, sommeil, pouls au repos, poids, variabilité du cœur et calories actives.") }
                }
                Section {
                    ForEach(vues, id: \.self) { Text(noms[$0] ?? "") }
                        .onDelete { i in range(vues.enumerated().filter { !i.contains($0.offset) }.map(\.element), vues) }
                        .onMove { de, vers in var l = vues; l.move(fromOffsets: de, toOffset: vers); range(l, vues) }
                } header: { Text("Épinglées : \(vues.count)") } footer: { Text("Retirer une épingle n'efface rien : la mesure reste dans sa catégorie, sur la page Santé.") }
                Section("Ajouter depuis une catégorie") {
                    ForEach(Famille.toutes) { f in
                        let l = mesures.filter { $0.famille.t == f.id }, n = l.filter { vues.contains($0.cle.t) }.count
                        if !l.isEmpty {
                            // (un NavigationLink est éteint tant que la liste se réordonne)
                            Button { ouverte = f } label: { HStack { Label { Text(f.nom) } icon: { Image(systemName: f.symbole).foregroundStyle(f.couleur.vif) }; Spacer(minLength: 8); if n > 0 { Text("\(n) sur \(l.count)").foregroundStyle(.secondary) }; Image(systemName: "chevron.right").imageScale(.small).foregroundStyle(.tertiary) }.contentShape(Rectangle()) }.foregroundStyle(Color.primary)
                        }
                    }
                }
            }
            .environment(\.editMode, $mode)
            .navigationDestination(item: $ouverte) { ChoixFamille(epingles: $epingles, famille: $0) }
            .navigationTitle("Mesures épinglées").navigationBarTitleDisplayMode(.inline).toolbar { ToolbarItem(placement: .confirmationAction) { Button("OK") { ferme() } } }
        }
    }
    /// Une épingle dont la mesure manque en ce moment garde sa place à la fin.
    private func range(_ l: [String], _ vues: [String]) { epingles = (l + cles.filter { !vues.contains($0) }).joined(separator: ",") }
}

private struct ChoixFamille: View {
    @Binding var epingles: String
    let famille: Famille
    var body: some View {
        List { ForEach(Modele.ici.mesures.filter { $0.famille.t == famille.id }, id: \.cle.t) { x in Toggle(x.nom.t, isOn: .epingle($epingles, x.cle.t)) } }
            .navigationTitle(famille.nom).navigationBarTitleDisplayMode(.inline)
    }
}

extension Binding where Value == Bool {
    static func epingle(_ e: Binding<String>, _ c: String) -> Binding<Bool> {
        Binding(get: { e.wrappedValue.split(separator: ",").contains(Substring(c)) }, set: { oui in
            var l = e.wrappedValue.split(separator: ",").map(String.init).filter { $0 != c }
            if oui { l.append(c) }
            e.wrappedValue = l.joined(separator: ",")
        })
    }
}

struct PageFamille: View {
    let famille: Famille
    var body: some View {
        let mesures = Modele.ici.mesures.filter { $0.famille.t == famille.id }, nuit = Modele.ici.sante.nuit
        let tete = famille.essentiel.compactMap { c in mesures.first { $0.cle.t == c } }, reste = mesures.filter { x in !famille.essentiel.contains(x.cle.t) }
        Defile(couleur: famille.couleur) {
            EnTete(symbole: famille.symbole, phrase: famille.phrase, couleur: famille.couleur)
            if famille.id == "sommeil", !nuit.nul { NavigationLink(value: Lieu.nuit) { CarteNuit(nuit: nuit, visuel: Visuels.ici.de(.sommeil), regle: .sommeil) }.buttonStyle(.carte) }
            if famille.id == "nutrition", Modele.ici.resume.repas.b { NavigationLink(value: Lieu.repas) { Label("Voir les repas en détail", systemImage: "fork.knife").frame(maxWidth: .infinity).padding(14).fondCarte() }.buttonStyle(.carte) }
            groupe(tete.isEmpty || reste.isEmpty ? nil : "L'essentiel", tete)
            groupe(tete.isEmpty || reste.isEmpty ? nil : "Pour aller plus loin", reste)
        }.navigationTitle(famille.nom)
    }
    @ViewBuilder private func groupe(_ t: String?, _ l: [J]) -> some View {
        if let t { TitreGroupe(t) }
        ForEach(l, id: \.cle.t) { x in NavigationLink(value: Lieu.mesure(x.cle.t)) { CarteExpliquee(x: x) }.buttonStyle(.carte).demie() }
    }
}

// ---------- Une mesure ----------

struct PageMesure: View {
    let cle: String
    @AppStorage("epingles") private var epingles = epinglesDefaut
    @AppStorage("periodeSante") private var periode = "semaine"
    @State private var jour = Jour.aujourdhui
    @State private var r = J()
    /// Une seule valeur par jour : la vue « Jour » n'aurait qu'un point, elle n'est pas proposée.
    @State private var parJour = false
    private var vue: String { parJour && periode == "jour" ? "semaine" : periode }

    /// La tension se lit à deux.
    private var cles: [String] { ["systolic", "diastolic"].contains(cle) ? ["systolic", "diastolic"] : [cle] }
    private static let periodes = [("jour", "J"), ("semaine", "S"), ("mois", "M"), ("6mois", "6 M"), ("annee", "A")]

    var body: some View {
        let mesure = Modele.ici.mesure(cle) ?? J(), f = Famille.de(mesure.famille.t), s = r.series.l
        Defile(couleur: f.couleur) {
            EnTete(symbole: f.symbole, phrase: cles.count > 1 ? "Le chiffre du haut est la force du sang quand le cœur bat, celui du bas entre deux battements. À la maison, restez sous 135 et 85 ; au-dessus de façon répétée, parlez-en à votre médecin." : mesure.info.t, couleur: f.couleur)
            Picker("Période", selection: Binding(get: { vue }, set: { periode = $0 })) { ForEach(Self.periodes.filter { !parJour || $0.0 != "jour" }, id: \.0) { Text($0.1).tag($0.0) } }.pickerStyle(.segmented)
            Navigation(titre: r.titre.t, dernier: r.dernier.b) { d in
                let (u, n): (Calendar.Component, Int) = ["jour": (.day, 1), "semaine": (.day, 7), "mois": (.month, 1), "6mois": (.day, 182)][vue] ?? (.year, 1)
                jour = min(Jour.aujourdhui, Jour.plus(jour, d * n, u))
            }
            Carte {
                HStack(alignment: .top, spacing: 18) {
                    ForEach(s, id: \.cle.t) { x in
                        VStack(alignment: .leading, spacing: 1) {
                            Text(vue == "jour" && x.cumul.b ? "Total" : s.count > 1 ? x.court.t : "Moyenne").font(.caption).foregroundStyle(.secondary)
                            Text(x.moyenne.s ?? "Aucune donnée").font(.system(.title, design: .rounded).weight(.semibold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.6)
                        }
                    }
                }
                if s.count == 1, let e = s[0].evolution.d { Evolution(v: e, sens: s[0].sens.i, contre: "par rapport à avant") }
                Courbe(r: r, periode: vue, couleur: f.couleur).frame(height: 240)
            }
            ForEach(vue == "jour" ? [] : s.filter { $0.jours.i > 0 }, id: \.cle.t) { x in
                Carte(titre: s.count > 1 ? x.court.t : "Sur la période") {
                    if x.cumul.b, let t = x.total.s { LignePaire(nom: "Total", valeur: t) }
                    LignePaire(nom: "Plus haut", valeur: x.max.t)
                    LignePaire(nom: "Plus bas", valeur: x.min.t)
                    LignePaire(nom: "Jours mesurés", valeur: "\(x.jours.i)")
                    if x.sansAujourdhui.b { Text("Aujourd'hui n'est pas fini : il compte dans le total, pas dans la moyenne.").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
                }.demie()
            }
            Carte { Toggle("Épinglée dans Santé", isOn: .epingle($epingles, cle)) }.demie()
            if !(s.first?.points.l.isEmpty ?? true) {
                Carte { DisclosureGroup("Voir les valeurs") {
                    ForEach(Array(s.enumerated()), id: \.offset) { _, x in
                        VStack(spacing: 8) { ForEach(Array(x.points.l.enumerated()), id: \.offset) { _, p in LignePaire(nom: (s.count > 1 ? x.court.t + " · " : "") + Courbe.titre(p, vue), valeur: p.texte.s ?? "\(nombre(p.v.n, x.decimales.i)) \(x.unite.t)") } }.padding(.top, 8)
                    }
                }.font(.subheadline) }
            }
        }
        .navigationTitle(cles.count > 1 ? "Tension" : mesure.nom.s ?? "Mesure").navigationBarTitleDisplayMode(.inline)
        .task(id: "\(vue) \(Jour.texte(jour)) \(Modele.ici.version)") {
            if let x = try? await Moteur.appel("sante.courbe", ["cles": cles, "periode": vue, "date": Jour.texte(jour)]), !Task.isCancelled {
                // Une seule valeur par jour : la journée n'aurait qu'un point, la semaine dit quelque chose
                if vue == "jour", jour > Jour.plus(Jour.aujourdhui, -7), let l = x.series.l.first?.points.l, l.count == 1, l[0].heure.nul { parJour = true; return }
                r = x
            }
        }
        .suitLeJour($jour)
    }
}

/// Barres pour les cumuls, fourchettes pour le pouls, ligne pour le reste.
struct Courbe: View {
    let r: J
    let periode: String
    let couleur: Color
    @State private var vu: Date?

    private var unite: Calendar.Component { ["jour": .hour, "6mois": .weekOfYear, "annee": .month][periode] ?? .day }
    private static func date(_ p: J) -> Date { let d = p.date.dt ?? .now; return p.heure.nul ? d : Jour.plus(d, p.heure.i, .hour) }

    static func titre(_ p: J, _ periode: String) -> String {
        let d = date(p)
        switch periode {
        case "jour": return p.heure.nul ? "Journée" : "\(p.heure.i) h – \(p.heure.i + 1) h"
        case "6mois": return "Semaine du \(Jour.ecrit(d, "d MMMM")), en moyenne"
        case "annee": return Jour.ecrit(d, "MMMM yyyy").maj + ", en moyenne"
        default: return Jour.ecrit(d, "EEEE d MMMM").maj
        }
    }

    var body: some View {
        let s = r.series.l
        let cumul = s.first?.cumul.b ?? true
        let plage = s.first?.cle.t == "hr_avg"
        let valeurs = s.flatMap { $0.points.l.flatMap { plage ? [$0.min.d ?? $0.v.n, $0.max.d ?? $0.v.n] : [$0.v.n] } }
        let (bas, haut) = (valeurs.min() ?? 0, valeurs.max() ?? 1)
        let marge = max((haut - bas) * 0.15, abs(haut) * 0.01, 0.5)
        Chart {
            ForEach(Array(s.enumerated()), id: \.offset) { i, x in
                let c = i == 0 ? couleur : Teinte.serie(0)
                ForEach(Array(x.points.l.enumerated()), id: \.offset) { _, p in marque(x, p, c, cumul, plage) }
                if s.count == 1, periode != "jour", let m = x.moyenneValeur.d, x.points.l.count > 1 {
                    RuleMark(y: .value("Moyenne", m)).foregroundStyle(Color.secondary.opacity(0.7)).lineStyle(StrokeStyle(lineWidth: 1, dash: [4, 4]))
                }
            }
            if let vu, let p = proche(vu) {
                RuleMark(x: .value("Date", Self.date(p), unit: unite)).foregroundStyle(Color.secondary.opacity(0.4)).annotation(position: .top, spacing: 0, overflowResolution: .init(x: .fit(to: .chart), y: .fit(to: .chart))) {
                    Bulle(titre: Self.titre(p, periode), lignes: lignes(p, plage))
                }
            }
        }
        .chartXScale(domain: debut...fin)
        .chartYScale(domain: cumul ? 0...max(haut * 1.08, 0.001) : (bas - marge)...(haut + marge))
        .chartYAxis { AxisMarks { v in AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel { if let d = v.as(Double.self) { Text(nombre(d, haut - bas < 5 && haut < 1000 ? 1 : 0)) } } } }
        .chartXAxis { axe }
        .chartLegend(.hidden)
        .overlay(alignment: .topLeading) {
            if s.count > 1 { HStack(spacing: 12) { ForEach(Array(s.enumerated()), id: \.offset) { i, x in HStack(spacing: 4) { Circle().fill(i == 0 ? couleur : Teinte.serie(0)).frame(width: 8, height: 8); Text(x.court.t).font(.caption) } } } }
        }
        .overlay { if valeurs.isEmpty { Text("Aucune donnée sur cette période").foregroundStyle(.secondary) } }
        .survol($vu)
    }

    @ChartContentBuilder private func marque(_ x: J, _ p: J, _ c: Color, _ cumul: Bool, _ plage: Bool) -> some ChartContent {
        let d = Self.date(p)
        if cumul {
            BarMark(x: .value("Date", d, unit: unite), y: .value(x.nom.t, p.v.n), width: .ratio(0.7)).foregroundStyle(c.vif.gradient).cornerRadius(5)
        } else if plage, let a = p.min.d, let b = p.max.d {
            BarMark(x: .value("Date", d, unit: unite), yStart: .value("Plus bas", a), yEnd: .value("Plus haut", b), width: .ratio(0.35)).foregroundStyle(c.opacity(0.35)).cornerRadius(4)
            PointMark(x: .value("Date", d, unit: unite), y: .value(x.nom.t, p.v.n)).foregroundStyle(c).symbolSize(36)
        } else {
            LineMark(x: .value("Date", d, unit: unite), y: .value("Valeur", p.v.n), series: .value("Mesure", x.court.t)).foregroundStyle(c).lineStyle(StrokeStyle(lineWidth: 2)).interpolationMethod(.monotone)
            PointMark(x: .value("Date", d, unit: unite), y: .value("Valeur", p.v.n)).foregroundStyle(c).symbolSize(x.points.l.count > 20 ? 18 : 50)
        }
    }

    private func lignes(_ p: J, _ plage: Bool) -> [String] {
        let s = r.series.l
        return s.compactMap { x -> String? in
            guard let q = x.points.l.first(where: { Self.date($0) == Self.date(p) }) else { return nil }
            let v = q.texte.s ?? "\(nombre(q.v.n, x.decimales.i)) \(x.unite.t)"
            if plage && q.min.d != nil { return "\(v) (de \(nombre(q.min.n)) à \(nombre(q.max.n)))" }
            return s.count > 1 ? "\(x.court.t) : \(v)" : v
        }
    }

    private var debut: Date { r.du.dt ?? Jour.aujourdhui }
    private var fin: Date { Jour.plus(r.au.dt ?? Jour.aujourdhui, 1) }

    private func proche(_ d: Date) -> J? {
        r.series.l.flatMap(\.points.l).first { p in Jour.cal.dateInterval(of: unite, for: Self.date(p))?.contains(d) ?? false }
    }

    @AxisContentBuilder private var axe: some AxisContent {
        switch periode {
        case "jour": AxisMarks(values: .stride(by: .hour, count: 6)) { AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel(format: .dateTime.hour()) }
        case "semaine": AxisMarks(values: .stride(by: .day)) { AxisValueLabel(format: .dateTime.weekday(.abbreviated), centered: true) }
        case "mois": AxisMarks(values: .stride(by: .day, count: 7)) { AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel(format: .dateTime.day()) }
        case "6mois": AxisMarks(values: .stride(by: .month)) { AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel(format: .dateTime.month(.abbreviated)) }
        default: AxisMarks(values: .stride(by: .month)) { AxisValueLabel(format: .dateTime.month(.narrow), centered: true) }
        }
    }
}
