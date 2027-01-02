import Charts
import SwiftUI

/// Les cartes qui se montrent de plusieurs façons.
enum CarteVisuelle: String, CaseIterable, Identifiable {
    case signes, sommeil, activite, bilans, tendances
    var id: String { rawValue }
    var nom: String { switch self { case .signes: "Votre dernière nuit"; case .sommeil: "Sommeil"; case .activite: "Activité"; case .bilans: "Où vous en êtes"; case .tendances: "Tendances" } }
    /// Le premier est celui d'origine.
    var choix: [(id: String, nom: String, symbole: String)] {
        switch self {
        case .signes: [("regles", "Réglettes", "slider.horizontal.3"), ("colonnes", "Colonnes", "chart.bar.xaxis"), ("tuiles", "Tuiles", "square.grid.2x2"), ("bref", "En bref", "text.alignleft")]
        case .sommeil: [("phases", "Déroulé de la nuit", "chart.bar.doc.horizontal"), ("anneau", "Anneau", "circle.dashed"), ("bande", "Bande", "rectangle.split.3x1"), ("chiffres", "Chiffres", "textformat.123")]
        case .activite: [("anneaux", "Anneaux", "circle.circle"), ("barres", "Barres", "chart.bar.fill"), ("chiffres", "Chiffres", "textformat.123")]
        case .bilans: [("jauges", "Jauges", "gauge.medium"), ("barres", "Barres", "chart.bar.fill"), ("mots", "Mots", "text.alignleft")]
        case .tendances: [("cartes", "Cartes", "rectangle.grid.1x2"), ("liste", "Liste", "list.bullet")]
        }
    }
}

@MainActor @Observable
final class Visuels {
    static let ici = Visuels()
    private var l = UserDefaults.standard.dictionary(forKey: "visuels") as? [String: String] ?? [:]
    func de(_ c: CarteVisuelle) -> String { l[c.rawValue].flatMap { x in c.choix.first { $0.id == x }?.id } ?? c.choix[0].id }
    func met(_ c: CarteVisuelle, _ v: String) { l[c.rawValue] = v; UserDefaults.standard.set(l, forKey: "visuels") }
}

struct ChoixVisuel: View {
    let c: CarteVisuelle
    var body: some View {
        Picker("Affichage", selection: Binding(get: { Visuels.ici.de(c) }, set: { v in withAnimation(.snappy) { Visuels.ici.met(c, v) } })) { ForEach(c.choix, id: \.id) { Label($0.nom, systemImage: $0.symbole).tag($0.id) } }
    }
}

/// Le même bouton sur toutes les cartes qui ont un choix.
struct Pinceau: View {
    let c: CarteVisuelle
    var body: some View {
        Menu { ChoixVisuel(c: c) } label: { Image(systemName: "paintbrush").font(.body.weight(.medium)).foregroundStyle(Color.monivie).frame(width: 40, height: 36).contentShape(Rectangle()) }.accessibilityLabel("Changer l'affichage de \(c.nom)")
    }
}

/// Titre d'un groupe, avec le choix du visuel à portée de doigt.
struct TitreVisuel: View {
    let titre: String
    let c: CarteVisuelle
    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            TitreGroupe(titre); Spacer()
            Pinceau(c: c)
        }
    }
}

// ---------- Votre dernière nuit ----------

/// Chaque signe dans sa colonne : la bande du milieu est l'habitude, le point est cette nuit.
struct SignesColonnes: View {
    let l: [J]
    var body: some View {
        HStack(alignment: .top, spacing: 4) {
            ForEach(Array(l.enumerated()), id: \.offset) { _, x in
                let f = Famille.de(x.famille.t), c = x.etat.i == 0 ? f.couleur : Teinte.attention
                NavigationLink(value: Lieu.mesure(x.cle.t)) {
                    VStack(spacing: 6) {
                        GeometryReader { g in
                            let h = g.size.height
                            ZStack {
                                Capsule().fill(Teinte.piste).frame(width: 6)
                                RoundedRectangle(cornerRadius: 8).fill(f.couleur.opacity(0.22)).frame(height: h / 2)
                                Circle().fill(c).frame(width: 18, height: 18).overlay { Circle().strokeBorder(Teinte.carte, lineWidth: 2.5) }.offset(y: -(h - 18) * x.position.n / 4)
                            }.frame(maxWidth: .infinity)
                        }.frame(height: 130)
                        Text(x.texte.t).font(.caption.weight(.semibold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.6).foregroundStyle(x.etat.i == 0 ? Color.primary : Teinte.attention)
                        Text(x.court.t).font(.caption2).foregroundStyle(.secondary).multilineTextAlignment(.center).lineLimit(3).minimumScaleFactor(0.75)
                    }.contentShape(Rectangle())
                }.buttonStyle(.plain).accessibilityElement(children: .ignore).accessibilityLabel("\(x.nom.t) : \(x.texte.t), \(motSigne(x))")
            }
        }.dynamicTypeSize(...DynamicTypeSize.xLarge)
    }
}

struct SignesTuiles: View {
    let l: [J]
    var body: some View {
        Paire { ForEach(Array(l.enumerated()), id: \.offset) { _, x in
            let f = Famille.de(x.famille.t)
            NavigationLink(value: Lieu.mesure(x.cle.t)) {
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 4) { Image(systemName: f.symbole).imageScale(.small); Text(x.court.t).lineLimit(1).minimumScaleFactor(0.75) }.font(.caption.weight(.semibold)).foregroundStyle(f.couleur)
                    Text(x.texte.t).font(.chiffre).monospacedDigit().lineLimit(1).minimumScaleFactor(0.6)
                    Label(motSigne(x), systemImage: x.etat.i == 0 ? "equal" : x.etat.i > 0 ? "arrow.up" : "arrow.down").font(.caption2).foregroundStyle(x.etat.i == 0 ? Color.secondary : Teinte.attention)
                }.padding(12).frame(maxWidth: .infinity, alignment: .leading).background(f.couleur.opacity(0.1), in: .rect(cornerRadius: 14, style: .continuous)).contentShape(Rectangle())
            }.buttonStyle(.plain).accessibilityElement(children: .combine)
        } }
    }
}

struct SignesBref: View {
    let l: [J]
    var body: some View {
        VStack(spacing: 9) { ForEach(Array(l.enumerated()), id: \.offset) { _, x in
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Image(systemName: x.etat.i == 0 ? "checkmark.circle.fill" : x.etat.i > 0 ? "arrow.up.circle.fill" : "arrow.down.circle.fill").foregroundStyle(x.etat.i == 0 ? Teinte.bien : Teinte.attention).accessibilityLabel(motSigne(x))
                Text(x.court.t); Spacer(minLength: 8); Text(x.texte.t).fontWeight(.semibold).monospacedDigit()
            }.accessibilityElement(children: .combine)
        } }
    }
}

func motSigne(_ x: J) -> String { x.etat.i == 0 ? "comme d'habitude" : x.etat.i > 0 ? "plus haut" : "plus bas" }

// ---------- Sommeil ----------

/// Minutes de chaque phase, dans l'ordre du sommeil.
func phases(_ b: [BoutNuit]) -> [(phase: Phase, minutes: Double)] {
    [Phase.profond, .paradoxal, .leger, .endormi, .eveil].compactMap { p in let t = b.filter { $0.phase == p }.reduce(0) { $0 + $1.minutes }; return t > 0 ? (p, t) : nil }
}

struct NuitAnneau: View {
    let b: [BoutNuit]
    @Environment(\.dynamicTypeSize) private var taille
    var body: some View {
        let l = phases(b), dort = l.filter { $0.phase != .eveil }.reduce(0) { $0 + $1.minutes }
        (taille.isAccessibilitySize ? AnyLayout(VStackLayout(spacing: 14)) : AnyLayout(HStackLayout(spacing: 18))) {
            Chart(l, id: \.phase) { SectorMark(angle: .value("Minutes", $0.minutes), innerRadius: .ratio(0.72), angularInset: 1.5).foregroundStyle($0.phase.couleur).cornerRadius(3) }
                .frame(width: 130, height: 130).overlay { Text(duree(minutes: dort)).font(.system(size: 21, weight: .semibold, design: .rounded)) }.accessibilityHidden(true)
            LegendePhases(l: l)
        }
    }
}

struct LegendePhases: View {
    let l: [(phase: Phase, minutes: Double)]
    var body: some View {
        VStack(alignment: .leading, spacing: 6) { ForEach(l, id: \.phase) { x in
            HStack(spacing: 7) { Circle().fill(x.phase.couleur).frame(width: 9, height: 9); Text(x.phase.nom).foregroundStyle(.secondary); Spacer(minLength: 6); Text(duree(minutes: x.minutes)).fontWeight(.medium).monospacedDigit() }.accessibilityElement(children: .combine)
        } }.font(.subheadline)
    }
}

struct NuitBande: View {
    let b: [BoutNuit]
    var body: some View {
        let l = phases(b), total = max(1, l.reduce(0) { $0 + $1.minutes })
        VStack(alignment: .leading, spacing: 12) {
            GeometryReader { g in HStack(spacing: 2) { ForEach(l, id: \.phase) { x in RoundedRectangle(cornerRadius: 4).fill(x.phase.couleur).frame(width: max(3, (g.size.width - 2 * Double(l.count - 1)) * x.minutes / total)) } } }.frame(height: 26).accessibilityHidden(true)
            LegendePhases(l: l)
        }
    }
}

struct NuitChiffres: View {
    let b: [BoutNuit]
    var body: some View { Paire { ForEach(phases(b), id: \.phase) { x in VStack(alignment: .leading, spacing: 1) { Text(duree(minutes: x.minutes)).font(.chiffre).monospacedDigit(); Text(x.phase.nom).font(.caption).foregroundStyle(x.phase.couleur) }.frame(maxWidth: .infinity, alignment: .leading).accessibilityElement(children: .combine) } } }
}

// ---------- Tendances ----------

struct CarteTendances: View {
    let l: [J]
    var body: some View {
        Carte { ForEach(Array(l.enumerated()), id: \.offset) { i, x in
            if i > 0 { Divider() }
            NavigationLink(value: Lieu.mesure(x.cle.t)) {
                HStack {
                    Image(systemName: Famille.de(x.famille.t).symbole).foregroundStyle(Famille.de(x.famille.t).couleur).frame(width: 26)
                    VStack(alignment: .leading, spacing: 1) { Text(x.nom.t).fontWeight(.medium); Text("\(x.recentTexte.t), contre \(x.avantTexte.t)").font(.caption).foregroundStyle(.secondary) }.multilineTextAlignment(.leading)
                    Spacer(minLength: 8)
                    Evolution(v: x.evolution.n, sens: x.bien.nul ? 0 : x.bien.b == x.hausse.b ? 1 : -1)
                }.contentShape(Rectangle())
            }.buttonStyle(.plain)
        } }
    }
}

// ---------- Choisir ----------

/// Chaque façon de montrer une carte, avec les vraies données quand il y en a.
struct PageVisuels: View {
    private var m: Modele { .ici }
    @State private var c = CarteVisuelle.signes
    var body: some View {
        Defile {
            Picker("Carte", selection: $c) { ForEach(CarteVisuelle.allCases) { Text($0.nom).tag($0) } }.pickerStyle(.menu)
            ForEach(c.choix, id: \.id) { x in
                let oui = Visuels.ici.de(c) == x.id
                Button { withAnimation(.snappy) { Visuels.ici.met(c, x.id) } } label: {
                    VStack(alignment: .leading, spacing: 8) {
                        Label { Text(x.nom).font(.headline) } icon: { Image(systemName: oui ? "checkmark.circle.fill" : "circle").foregroundStyle(oui ? Color.monivie : .secondary) }
                        apercu(x.id).allowsHitTesting(false).accessibilityHidden(true)
                            .overlay { if oui { RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(Color.monivie, lineWidth: 2.5) } }
                    }.contentShape(Rectangle())
                }.buttonStyle(.carte).accessibilityAddTraits(oui ? .isSelected : []).demie()
            }
            Text("Astuce : touchez le pinceau d'une carte pour changer sans passer par ici.").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
        .navigationTitle("Visuels").navigationBarTitleDisplayMode(.inline)
    }
    @ViewBuilder private func apercu(_ v: String) -> some View {
        switch c {
        case .signes: CarteSignes(l: m.suite.signes.l.isEmpty ? Self.signes : m.suite.signes.l, visuel: v)
        case .sommeil: CarteNuit(nuit: m.sante.nuit.nul ? Self.nuit : m.sante.nuit, visuel: v)
        case .activite: CarteAnneaux(a: m.sante.anneaux.donnees.b ? m.sante.anneaux : Self.anneaux, visuel: v)
        case .bilans: let l = Bilan.lit(m.analyse); CarteBilans(l: l.isEmpty ? Bilan.lit(Self.bilans) : l, visuel: v)
        case .tendances: let l = m.suite.tendances.l.isEmpty ? Self.tendances : Array(m.suite.tendances.l.prefix(2)); if v == "liste" { CarteTendances(l: l) } else if let x = l.first { CarteTendance(x: x) }
        }
    }
    // Exemples, tant qu'il n'y a pas de mesures
    private static let signes = [("hr_resting", "Pouls au repos", "coeur", "56 bpm", 0, 0.3), ("hrv_nuit", "Variabilité (nuit)", "coeur", "52 ms", 0, -0.2), ("resp_rate", "Respiration", "vitaux", "14,2 /min", 1, 1.3), ("sleep_total", "Sommeil", "sommeil", "7 h 20", 0, 0.1)]
        .map { J(["cle": $0.0, "nom": $0.1, "court": $0.1, "famille": $0.2, "texte": $0.3, "etat": $0.4, "position": $0.5, "fourchette": "comme d'habitude", "info": ""] as [String: Any]) }
    private static let nuit: J = {
        var t = Jour.aujourdhui.timeIntervalSince1970 - 1800
        let l: [[String: Any]] = [(2, 45.0), (0, 40), (2, 50), (1, 25), (4, 5), (2, 70), (0, 25), (1, 40), (2, 60), (1, 35)].map { p, m in defer { t += m * 60 }; return ["phase": p, "du": t, "au": t + m * 60] }
        return J(["jour": Jour.texte(Jour.aujourdhui), "phases": l])
    }()
    private static let anneaux = J(["bouger": 380, "butBouger": 520, "exercice": 24, "butExercice": 30, "debout": 9, "butDebout": 12])
    private static let bilans = J(["recuperation": ["score": 72, "mot": "Bonne", "teinte": 2, "conseil": "Votre corps a bien récupéré."], "sommeil": ["score": 61, "mot": "Moyen", "teinte": 1, "conseil": "Couchez-vous un peu plus tôt."], "charge": ["score": 105, "mot": "Comme d'habitude", "teinte": 2, "conseil": "Votre corps est habitué."]])
    private static let tendances = [J(["cle": "steps", "nom": "Pas", "famille": "activite", "hausse": true, "bien": true, "recent": 8900, "avant": 7600, "recentTexte": "8 900", "avantTexte": "7 600", "evolution": 0.17, "texte": "8 900 en moyenne ces 4 dernières semaines, contre 7 600 les 3 mois d'avant."] as [String: Any])]
}
