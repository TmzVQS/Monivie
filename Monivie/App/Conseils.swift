import SwiftUI

/// Un conseil : le constat chiffré, ce que l'on peut faire soi-même, et quand voir le médecin. Un toucher déplie les gestes.
struct CarteConseil: View {
    let c: J
    var couleur: Color
    var symbole: String
    @State var ouvert: Bool

    var body: some View {
        Carte {
            Button { withAnimation(.snappy) { ouvert.toggle() } } label: {
                HStack(alignment: .firstTextBaseline, spacing: 10) {
                    Image(systemName: symbole).foregroundStyle(couleur.vif).frame(width: 24).accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(c.titre.t).font(.headline)
                        Text(c.constat.t).font(.subheadline).foregroundStyle(.secondary)
                    }.multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 6)
                    Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.tertiary).rotationEffect(.degrees(ouvert ? 90 : 0)).accessibilityHidden(true)
                }.contentShape(Rectangle())
            }.buttonStyle(.plain).accessibilityHint(ouvert ? "Fermer les conseils" : "Voir les conseils")
            if ouvert || c.presse.i > 0 { VStack(alignment: .leading, spacing: 10) { if ouvert { Gestes(l: c.gestes.textes) }; AvisMedecin(t: c.medecin.t, presse: c.presse.i) } }
        }
    }
}

/// Ce que l'on peut faire soi-même, un geste par ligne.
struct Gestes: View {
    let l: [String]
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(l, id: \.self) { g in
                Label { Text(g).fixedSize(horizontal: false, vertical: true) } icon: { Image(systemName: "checkmark").font(.caption.weight(.bold)).foregroundStyle(Teinte.bien.vif) }
            }
        }.font(.subheadline).multilineTextAlignment(.leading)
    }
}

/// Quand et pourquoi en parler au médecin ; en rouge si c'est pour aujourd'hui.
struct AvisMedecin: View {
    let t: String
    let presse: Int
    var body: some View {
        if !t.isEmpty {
            let c = presse > 1 ? Teinte.mal : presse > 0 ? Teinte.attention : Color.secondary
            Label { Text(t).fontWeight(presse > 0 ? .medium : .regular).foregroundStyle(presse > 0 ? .primary : .secondary).fixedSize(horizontal: false, vertical: true) } icon: { Image(systemName: "stethoscope").foregroundStyle(c) }
                .font(.subheadline).multilineTextAlignment(.leading)
                .padding(10).frame(maxWidth: .infinity, alignment: .leading).background(c.opacity(0.1), in: .rect(cornerRadius: 12))
        }
    }
}

/// Repères valables pour tous, même sans mesure.
struct CarteBases: View {
    let l: [String]
    var body: some View { Carte(titre: "Les bases, pour tout le monde", symbole: "leaf.fill", couleur: Teinte.bien) { Gestes(l: l) } }
}

let mentionConseils = "Repères de l'Assurance maladie, de Santé publique France, de la Haute Autorité de santé, de l'Anses et de l'OMS, pour un adulte. En cas de grossesse, de maladie suivie ou de traitement, les consignes de votre médecin passent avant."

/// Ce que l'on peut améliorer : la prise de sang d'abord, puis les mesures, puis les bases (calculs : `Moteur/src/conseils.rs`).
struct Conseils: View {
    var body: some View {
        let m = Modele.ici, s = m.sang.conseils.l, c = m.analyse.conseils, l = c.liste.l
        Defile(couleur: Teinte.bien) {
            if s.isEmpty && l.isEmpty {
                Carte { Label(m.vide && m.sang.date.nul ? "Pas encore de mesures : voici déjà les bases." : "Rien à corriger dans ce que Moni-vie mesure. Continuez comme ça.", systemImage: "checkmark.circle.fill").foregroundStyle(.secondary) }
            }
            if !l.isEmpty { TitreGroupe("D'après vos mesures"); ForEach(Array(l.enumerated()), id: \.element.titre.t) { i, x in let f = Famille.de(x.cle.t); CarteConseil(c: x, couleur: f.couleur, symbole: f.symbole, ouvert: i == 0).demie() } }
            if !s.isEmpty {
                TitreGroupe("D'après votre prise de sang" + (m.sang.date.dt.map { " du \(Jour.ecrit($0, "d MMMM yyyy"))" } ?? ""))
                ForEach(Array(s.enumerated()), id: \.element.titre.t) { i, x in CarteConseil(c: x, couleur: Teinte.sang, symbole: "drop.fill", ouvert: i == 0).demie() }
            }
            if !c.bien.l.isEmpty { TitreGroupe("Ce qui va bien"); Carte { Gestes(l: c.bien.textes) } }
            TitreGroupe("Pour rester en forme")
            CarteBases(l: c.bases.textes)
            Text(mentionConseils).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
        .navigationTitle("Conseils")
    }
}

/// Les premiers conseils, sur le Résumé.
struct CarteConseils: View {
    var body: some View {
        let l = (Modele.ici.sang.conseils.l + Modele.ici.analyse.conseils.liste.l).enumerated().sorted { ($0.element.presse.i, $1.offset) > ($1.element.presse.i, $0.offset) }.map(\.element)
        Carte(titre: "Conseils pour vous", symbole: "lightbulb.fill", couleur: Teinte.attention) {
            if l.isEmpty { Text("Les bons gestes pour rester en forme.").font(.subheadline).foregroundStyle(.secondary) }
            VStack(alignment: .leading, spacing: 8) {
                ForEach(l.prefix(3), id: \.titre.t) { x in
                    let f = x.cle.s.map { Famille.de($0) }
                    Label { Text(f == nil ? "Prise de sang : \(x.titre.t)" : x.titre.t).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true) } icon: { Image(systemName: x.presse.i > 1 ? "exclamationmark.triangle.fill" : f?.symbole ?? "drop.fill").foregroundStyle((x.presse.i > 1 ? Teinte.mal : f?.couleur ?? Teinte.sang).vif) }
                }
            }.font(.subheadline)
            HStack { Text(l.count > 3 ? "Voir les \(l.count) conseils" : "Voir les conseils").font(.subheadline.weight(.medium)).foregroundStyle(.tint); Spacer(); Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.tertiary) }
        }.contentShape(Rectangle())
    }
}
