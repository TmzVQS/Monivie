import Charts
import SwiftUI

/// Où j'en suis, ce qui a changé, et les liens entre mes habitudes et mes mesures (calculs : `Moteur/src/analyse.rs`).
struct Analyses: View {
    var body: some View {
        let r = Modele.ici.analyse, bilans = Bilan.lit(r)
        Defile(couleur: Teinte.analyses) {
            if bilans.isEmpty && r.energie.nul { Patience() }
            else {
                TitreGroupe("Où vous en êtes")
                ForEach(bilans) { CarteBilan(b: $0).demie() }
                if !r.charge.serie.l.isEmpty { CarteCharge(c: r.charge).demie() }
                if !r.energie.nul { CarteEnergie(e: r.energie).demie() }
            }
            TitreGroupe("Cette semaine")
            CarteFaits(l: r.faits.l)
            let neutres = r.liens.l.filter { $0.bien.nul }
            if !neutres.isEmpty {
                TitreGroupe("Vos habitudes et vos mesures")
                Text("Des liens observés dans vos données des neuf derniers mois. Ils montrent ce qui va ensemble, pas forcément ce qui cause quoi.").font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                ForEach(neutres, id: \.titre.t) { CarteLien(l: $0).demie() }
            }
            Button { Modele.ici.onglet = .bienetre } label: { Carte { Label("Ce qui vous réussit et ce qui vous pèse : dans Bien-être", systemImage: "face.smiling").multilineTextAlignment(.leading) }.contentShape(Rectangle()) }.buttonStyle(.carte)
            if !r.habitudes.l.isEmpty {
                TitreGroupe("Votre semaine type")
                ForEach(r.habitudes.l, id: \.cle.t) { CarteSemaine(h: $0).demie() }
            }
            Text("Calculé sur cet \(appareil), à partir de vos seules données. Ces repères aident à suivre des habitudes ; ils ne remplacent pas un avis médical.").font(.caption).foregroundStyle(.secondary).padding(.top, 6)
        }
        .navigationTitle("Analyses")
    }
}

struct Patience: View {
    var body: some View {
        Carte(titre: "Encore un peu de patience", symbole: "hourglass", couleur: .secondary) {
            Text("Moni-vie vous compare à votre propre habitude. Il lui faut environ deux semaines de sommeil et de pouls au repos (avec une Apple Watch), et un mois de séances pour la charge d'entraînement.").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// Un score, comparé à l'habitude de la personne.
struct Bilan: Identifiable {
    let id, nom, symbole: String
    let couleur: Color
    let d: J
    static func lit(_ r: J) -> [Bilan] {
        [Bilan(id: "recuperation", nom: "Récupération", symbole: "bolt.heart.fill", couleur: Famille.de("coeur").couleur, d: r.recuperation),
         Bilan(id: "sommeil", nom: "Sommeil", symbole: "bed.double.fill", couleur: Famille.de("sommeil").couleur, d: r.sommeil),
         Bilan(id: "charge", nom: "Charge d'entraînement", symbole: "figure.run", couleur: Teinte.sport, d: r.charge)].filter { !$0.d.nul }
    }
    var aide: String {
        switch id {
        case "recuperation": "Votre corps est-il reposé ? Moni-vie compare la variabilité de votre cœur, votre pouls au repos, votre sommeil, votre respiration et votre température à vos 60 derniers jours. 60 est votre journée ordinaire ; au-dessus, vous êtes mieux que d'habitude. « + » veut dire que le signe joue en votre faveur, « − » l'inverse."
        case "sommeil": "Une note sur vos 7 dernières nuits : surtout la durée, puis la régularité de l'heure du coucher et la part du temps au lit passée à dormir. « Manque sur 7 nuits » additionne ce qui manque pour atteindre 7 heures chaque nuit."
        default: "Tout l'effort de vos séances des 7 derniers jours, comparé à une semaine habituelle (la moyenne de vos 4 dernières). « × 1 » : comme d'habitude. « × 2 » : deux fois plus. Une séance longue ou à pouls élevé compte davantage. Entre × 0,8 et × 1,3, votre corps est dans ses habitudes."
        }
    }
    var teinte: Color { [Teinte.mal, Teinte.attention, Teinte.bien][max(0, min(2, d.teinte.i))] }
    var signe: String { ["exclamationmark.triangle.fill", "minus.circle.fill", "checkmark.circle.fill"][max(0, min(2, d.teinte.i))] }
}

/// Anneau d'un score sur 100 ; la charge est un nombre de fois l'habitude (« × 1 » au milieu).
struct Jauge: View {
    let b: Bilan
    var taille: CGFloat = 84
    var body: some View {
        let v = b.d.score.d
        let part = (v ?? 0) / (b.id == "charge" ? 200 : 100)
        ZStack {
            // Le cœur du cadran : un disque de verre, à peine teinté
            Circle().fill(RadialGradient(colors: [b.teinte.vif.opacity(0.02), b.teinte.vif.opacity(0.16)], center: .init(x: 0.5, y: 0.3), startRadius: 0, endRadius: taille * 0.4)).overlay { Circle().strokeBorder(LinearGradient(colors: [.white.opacity(0.8), .white.opacity(0.1)], startPoint: .top, endPoint: .bottom), lineWidth: 1) }.padding(taille * 0.11)
            ArcVerre(part: v == nil ? nil : part, couleur: b.teinte, trait: taille / 7.5, tour: 0.75, depart: 135)
            Text(v.map { b.id == "charge" ? "× \(nombre($0 / 100, 1))" : nombre($0) } ?? "–").font(.system(size: taille * (b.id == "charge" ? 0.26 : 0.33), weight: .semibold, design: .rounded)).monospacedDigit()
        }.frame(width: taille, height: taille).padding(taille / 18).accessibilityHidden(true)
    }
}

struct CarteBilan: View {
    let b: Bilan
    var body: some View {
        Carte(titre: b.nom, symbole: b.symbole, couleur: b.couleur, aide: b.aide) {
            HStack(spacing: 16) {
                Jauge(b: b)
                VStack(alignment: .leading, spacing: 4) {
                    Label { Text(b.d.mot.t) } icon: { Image(systemName: b.signe).foregroundStyle(b.teinte.vif) }.font(.title3.weight(.semibold))
                    Text(b.d.conseil.t).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
            Divider()
            ForEach(b.d.facteurs.l, id: \.nom.t) { f in
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Image(systemName: f.effet.i > 0 ? "plus.circle.fill" : f.effet.i < 0 ? "minus.circle.fill" : "circle.fill").foregroundStyle(f.effet.i > 0 ? Teinte.bien : f.effet.i < 0 ? Teinte.mal : Color.secondary.opacity(0.4)).imageScale(.small)
                        .accessibilityLabel(f.effet.i > 0 ? "Joue en votre faveur" : f.effet.i < 0 ? "Joue en votre défaveur" : "Comme d'habitude")
                    Text(f.nom.t).foregroundStyle(.secondary)
                    Spacer(minLength: 8)
                    VStack(alignment: .trailing, spacing: 0) {
                        Text(f.texte.t).fontWeight(.medium).monospacedDigit().multilineTextAlignment(.trailing)
                        if let h = f.habitude.s { Text("d'habitude \(h)").font(.caption).foregroundStyle(.secondary).monospacedDigit() }
                    }
                }.font(.subheadline).accessibilityElement(children: .combine)
            }
        }
    }
}

/// Charge des 7 derniers jours contre la semaine habituelle, sur 3 mois.
struct CarteCharge: View {
    let c: J
    @State private var vu: Date?
    @State private var ouvert = false
    private func seance(_ s: J) -> some View {
        let d = s["doublons"].textes
        return HStack(spacing: 10) {
            Image(systemName: SportUI.symbole(s.sport.t)).foregroundStyle(Teinte.sport.vif).frame(width: 26)
            VStack(alignment: .leading, spacing: 1) {
                Text(s.nom.t).fontWeight(.medium)
                Text([s.debut.dt.map { "\(Jour.court($0)) à \(Jour.ecrit($0, "HH:mm"))".maj }, s.source.t.isEmpty ? nil : s.source.t, d.isEmpty ? nil : "aussi dans \(d.joined(separator: ", ")), compté une fois", s.fcMoy.d == nil ? "sans pouls : effort estimé" : "pouls moyen \(nombre(s.fcMoy.n))"].compactMap { $0 }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 1) { Text(s.duree.t); Text("\(nombre(s.points.n)) points").font(.caption).foregroundStyle(.secondary) }
        }.font(.callout).monospacedDigit().padding(.vertical, 6)
    }
    var body: some View {
        let l = c.serie.l
        let survole = vu.flatMap { v in l.first { $0.date.dt.map { Jour.cal.isDate($0, inSameDayAs: v) } ?? false } }
        Carte(titre: "Votre effort sur 3 mois", symbole: "chart.line.uptrend.xyaxis", couleur: Teinte.sport, aide: "La ligne est l'effort de vos 7 derniers jours, en points : plus la séance est longue et le pouls haut, plus elle rapporte. La bande grise est ce à quoi votre corps est habitué. Au-dessus, vous en faites plus que d'habitude ; en dessous, moins.") {
            Chart {
                ForEach(Array(l.enumerated()), id: \.offset) { _, x in
                    AreaMark(x: .value("Jour", x.date.dt ?? .now), yStart: .value("Bas", x.habitude.n * 0.8), yEnd: .value("Haut", x.habitude.n * 1.3)).foregroundStyle(by: .value("Série", "Votre habitude"))
                }
                ForEach(Array(l.enumerated()), id: \.offset) { _, x in
                    LineMark(x: .value("Jour", x.date.dt ?? .now), y: .value("Charge", x.semaine.n)).foregroundStyle(by: .value("Série", "7 derniers jours")).lineStyle(StrokeStyle(lineWidth: 2)).interpolationMethod(.monotone)
                }
                if let s = survole {
                    RuleMark(x: .value("Jour", s.date.dt ?? .now)).foregroundStyle(Color.secondary.opacity(0.4)).annotation(position: .top, overflowResolution: .init(x: .fit(to: .chart), y: .fit(to: .chart))) {
                        Bulle(titre: Jour.ecrit(s.date.dt ?? .now, "EEEE d MMMM").maj, lignes: ["Ces 7 jours : \(nombre(s.semaine.n)) points", "Votre habitude : \(nombre(s.habitude.n * 0.8)) à \(nombre(s.habitude.n * 1.3))"])
                    }
                }
            }
            .chartForegroundStyleScale(["7 derniers jours": Teinte.sport.vif, "Votre habitude": Color.secondary.opacity(0.18)])
            .chartYAxis { AxisMarks(values: .automatic(desiredCount: 4)) { AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel() } }
            .chartXAxis { AxisMarks(values: .stride(by: .month)) { AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel(format: .dateTime.month(.abbreviated)) } }
            .survol($vu).frame(height: 180)
            if !c.detail.l.isEmpty {
                DisclosureGroup("Séances comptées ces 7 jours (\(c.detail.l.count))", isExpanded: $ouvert) {
                    VStack(spacing: 0) { ForEach(Array(c.detail.l.enumerated()), id: \.offset) { i, s in if i > 0 { Divider() }; seance(s) } }.padding(.top, 6)
                    Text("Une séance vous semble fausse ? Corrigez-la ou supprimez-la dans l'app Forme ou Santé : Moni-vie suivra. La même séance notée par plusieurs applis ne compte qu'une fois.").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true).frame(maxWidth: .infinity, alignment: .leading).padding(.top, 6)
                }
            }
        }
    }
}

struct CarteEnergie: View {
    let e: J
    private func signe(_ v: Double, _ d: Int = 0) -> String { (v > 0 ? "+" : v < 0 ? "−" : "") + nombre(abs(v), d) }
    var body: some View {
        Carte(titre: "Énergie et poids", symbole: "flame.fill", couleur: Teinte.repas, note: "4 dernières semaines") {
            Paire {
                if let a = e.apports.d { Chiffre(nom: "Mangé par jour", valeur: nombre(a), unite: "kcal") }
                if let d = e.depenses.d { Chiffre(nom: "Dépensé par jour", valeur: nombre(d), unite: "kcal") }
                if let s = e.solde.d { Chiffre(nom: "Solde", valeur: signe(s), unite: "kcal/jour") }
                if let p = e.poidsSemaine.d { Chiffre(nom: "Poids", valeur: signe(p, 2), unite: "kg/semaine") }
                if let p = e.proteinesKg.d { Chiffre(nom: "Protéines", valeur: nombre(p, 1), unite: "g/kg") }
            }
            if let t = e.texte.s { Text(t).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
            else { Text("Notez vos repas au moins 7 jours dans une appli reliée à Santé (MyFitnessPal, Yazio…) pour comparer ce que vous mangez à ce que vous dépensez.").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
        }
    }
}

struct Chiffre: View {
    let nom, valeur: String
    var unite = ""
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(nom).font(.callout).foregroundStyle(.secondary).lineLimit(1)
            HStack(alignment: .firstTextBaseline, spacing: 4) { Text(valeur).font(.chiffre).monospacedDigit(); Text(unite).font(.callout).foregroundStyle(.secondary) }.lineLimit(1).minimumScaleFactor(0.7)
        }.frame(maxWidth: .infinity, alignment: .leading).accessibilityElement(children: .combine)
    }
}

/// Ce qui sort de l'ordinaire cette semaine ; un toucher ouvre la mesure.
struct CarteFaits: View {
    let l: [J]
    var max = 6
    var body: some View {
        Carte {
            if l.isEmpty { Label("Rien d'inhabituel : cette semaine ressemble aux précédentes.", systemImage: "checkmark.circle").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
            ForEach(Array(l.prefix(max).enumerated()), id: \.offset) { i, f in
                let fam = Famille.de(f.famille.t)
                if i > 0 { Divider() }
                NavigationLink(value: Lieu.mesure(f.cle.t)) {
                    HStack(alignment: .top, spacing: 12) {
                        Image(systemName: fam.symbole).font(.footnote).billeVerre(fam.couleur, 30)
                        VStack(alignment: .leading, spacing: 2) {
                            HStack { Text(f.nom.t).fontWeight(.medium); Spacer(minLength: 6); Evolution(v: f.evolution.d ?? 0, sens: f.bien.nul ? 0 : f.bien.b == f.hausse.b ? 1 : -1) }
                            Text(f.texte.t).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true).multilineTextAlignment(.leading)
                        }
                    }.contentShape(Rectangle())
                }.buttonStyle(.plain)
            }
        }
    }
}

struct CarteLien: View {
    let l: J
    @State private var ouvert = false
    var body: some View {
        let f = Famille.de(l.famille.t)
        Carte {
            Label { Text(l.titre.t).font(.headline).fixedSize(horizontal: false, vertical: true) } icon: { Image(systemName: f.symbole).foregroundStyle(f.couleur.vif) }
            Text(l.texte.t).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            HStack(spacing: 6) {
                let force = abs(l.force.n)
                HStack(spacing: 2) { ForEach(0..<3, id: \.self) { i in Capsule().fill(i < (force >= 0.45 ? 3 : force >= 0.28 ? 2 : 1) ? f.couleur.vif : Teinte.piste).frame(width: 14, height: 5) } }.accessibilityHidden(true)
                Text(force >= 0.45 ? "Lien fort" : force >= 0.28 ? "Lien net" : "Lien léger")
                Text("· \(l.jours.i) jours comparés")
                Spacer(minLength: 8)
                Button(ouvert ? "Masquer" : "Voir les jours") { withAnimation(.snappy) { ouvert.toggle() } }
            }.font(.caption).foregroundStyle(.secondary)
            if ouvert {
                let p = l.points.l
                Chart(Array(p.enumerated()), id: \.offset) { _, x in
                    PointMark(x: .value(l.nomA.t, x[0].n), y: .value(l.nomB.t, x[1].n)).foregroundStyle(f.couleur.opacity(0.45)).symbolSize(28)
                }
                .chartXScale(domain: .automatic(includesZero: false)).chartYScale(domain: .automatic(includesZero: false))
                .chartXAxis { AxisMarks(values: .automatic(desiredCount: 5)) { v in AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel { if let d = v.as(Double.self) { Text(etiquette(d)) } } } }
                .chartYAxis { AxisMarks(values: .automatic(desiredCount: 4)) { AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel() } }
                .chartXAxisLabel(l.nomA.t).chartYAxisLabel(l.nomB.t).frame(height: 200)
            }
        }
    }
    private func etiquette(_ d: Double) -> String {
        guard ["coucher", "diner"].contains(l.a.t) else { return nombre(d, d.rounded() == d ? 0 : 1) }
        let t = ((Int(d) % 1440) + 1440) % 1440
        return "\(t / 60) h \(String(format: "%02d", t % 60))"
    }
}

struct CarteSemaine: View {
    let h: J
    @State private var vu: String?
    private static let jours = ["lun.", "mar.", "mer.", "jeu.", "ven.", "sam.", "dim."]
    var body: some View {
        let f = Famille.de(h.famille.t), v = h.valeurs.l.map(\.n), haut = v.max() ?? 1
        Carte(titre: h.nom.t, symbole: f.symbole, couleur: f.couleur, note: "moyenne sur 12 semaines") {
            Chart(Array(v.enumerated()), id: \.offset) { i, x in
                BarMark(x: .value("Jour", Self.jours[i]), y: .value(h.nom.t, x), width: .ratio(0.62)).foregroundStyle(x == haut ? f.couleur.vif : f.couleur.vif.opacity(0.45)).cornerRadius(4)
                    .annotation(position: .top, spacing: 2) { if vu == Self.jours[i] { Text(h["textes"][i].t).font(.caption2.weight(.semibold)).fixedSize() } }
            }
            .chartXScale(domain: Self.jours).chartYScale(domain: 0...(haut * 1.15)).chartYAxis(.hidden).chartXSelection(value: $vu).frame(height: 120)
            Text(h.texte.t).font(.callout).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
    }
}
