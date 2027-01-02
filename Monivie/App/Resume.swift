import SwiftUI

/// Les onglets : ce que la santé dit d'abord, l'envoi aux autres appareils ensuite.
struct Racine: View {
    @Bindable private var m = Modele.ici
    @Environment(AppModel.self) private var app
    @State private var chemin: [Lieu] = Racine.depart

    /// « -ouvre mesure:steps » : page montrée au lancement (essais et captures).
    private static var depart: [Lieu] {
        #if DEBUG
        let a = ProcessInfo.processInfo.arguments
        if let i = a.firstIndex(of: "-ouvre"), i + 1 < a.count {
            let x = a[i + 1].split(separator: ":").map(String.init)
            switch x[0] { case "mesure": return [.mesure(x[1])]; case "famille": return [.famille(x[1])]; case "nuit": return [.nuit]; case "analyses": return [.analyses]; case "sport": return [.sport]; case "repas": return [.repas]; case "forme": return [.forme]; case "bouger": return [.bouger]; case "sang": return [.sang]; case "conseils": return [.conseils]; default: break }
        }
        #endif
        return []
    }

    var body: some View {
        TabView(selection: $m.onglet) {
            NavigationStack(path: $chemin) { Resume().lieux() }.tabItem { Label("Aujourd'hui", systemImage: "sun.max") }.tag(Modele.Onglet.resume)
            onglet("Bien-être", "face.smiling", .bienetre) { BienEtre() }
            NavigationStack(path: $m.cheminSante) { Sante().lieux() }.tabItem { Label("Santé", systemImage: "heart") }.tag(Modele.Onglet.sante)
            if IA.possible { onglet("Assistant", "sparkles", .assistant) { Assistant() } }
            HomeView().tabItem { Label("Envoi", systemImage: "paperplane") }.tag(Modele.Onglet.envoi).badge(app.error == nil ? nil : Text("!"))
        }
        .overlay(alignment: .top) {
            if let t = m.message {
                Text(t).font(.subheadline.weight(.medium)).multilineTextAlignment(.center).padding(.horizontal, 18).padding(.vertical, 12).verre(22).frame(maxWidth: 560).padding(.horizontal, 24).padding(.top, 6).transition(.move(edge: .top).combined(with: .opacity)).onTapGesture { m.message = nil }
                    .task(id: t) { AccessibilityNotification.Announcement(t).post(); try? await Task.sleep(for: .seconds(4)); if !Task.isCancelled { m.message = nil } }
            }
        }
        .animation(.snappy, value: m.message)
        // « Ouvrir dans Moni-vie » : un compte rendu reçu par Mail ou rangé dans Fichiers
        .onOpenURL { u in
            guard u.isFileURL else { return }
            m.ouvreSang()
            Task { if await m.ouvre() { await DossierSang.ici.ajoute([u]) } }
        }
    }

    private func onglet(_ nom: String, _ s: String, _ t: Modele.Onglet, @ViewBuilder _ c: () -> some View) -> some View {
        NavigationStack { c().lieux() }.tabItem { Label(nom, systemImage: s) }.tag(t)
    }
}

/// Où j'en suis aujourd'hui, en un coup d'œil.
struct Resume: View {
    private var m: Modele { .ici }

    var body: some View {
        Defile {
            Text(fraicheur).font(.subheadline).foregroundStyle(.secondary)
            SanteAbsente()
            let bilans = Bilan.lit(m.analyse), soin = m.soin
            if !m.vide, !soin.journee.nul { NavigationLink(value: Lieu.bouger) { CarteJournee(j: soin.journee).contentShape(Rectangle()) }.buttonStyle(.carte) }
            if let t = soin.bien.soutien.s { CarteSoutien(texte: t) }
            // Le dimanche et le lundi, le bilan attend son objectif
            if soin.semaine.choisi.nul, !soin.semaine.lignes.l.isEmpty, [1, 2].contains(Jour.cal.component(.weekday, from: Jour.aujourdhui)) { CarteBilanSemaine(s: soin.semaine).demie() }
            else if !soin.objectif.nul { NavigationLink(value: Lieu.bouger) { CarteObjectif(o: soin.objectif) }.buttonStyle(.carte).demie() }
            if !bilans.isEmpty {
                NavigationLink(value: Lieu.analyses) { CarteBilans(l: bilans) }.buttonStyle(.carte).demie()
            } else if !m.vide, !m.reprise { Patience().demie() }
            if m.sante.anneaux.donnees.b { NavigationLink(value: Lieu.famille("activite")) { CarteAnneaux(a: m.sante.anneaux).contentShape(Rectangle()) }.buttonStyle(.carte).demie() }
            if !m.sante.nuit.nul { NavigationLink(value: Lieu.nuit) { CarteNuit(nuit: m.sante.nuit) }.buttonStyle(.carte).demie() }
            if !m.suite.signes.l.isEmpty { TitreGroupe("Votre dernière nuit"); CarteSignes(l: m.suite.signes.l) }
            if !m.analyse.faits.l.isEmpty { TitreGroupe("À retenir cette semaine"); CarteFaits(l: m.analyse.faits.l, max: 4) }
            TitreGroupe("Pour aller mieux")
            if m.analyse.forme.total.i > 0 { NavigationLink(value: Lieu.forme) { CarteForme(f: m.analyse.forme) }.buttonStyle(.carte).demie() }
            NavigationLink(value: Lieu.conseils) { CarteConseils() }.buttonStyle(.carte).demie()
            if let d = m.sang.date.dt {
                TitreGroupe("Dernière prise de sang")
                NavigationLink(value: Lieu.sang) {
                    Carte(titre: m.sang.bilan.titre.t, symbole: "drop.fill", couleur: Teinte.sang, note: Jour.court(d)) { Text(m.sang.bilan.texte.t).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true) }.contentShape(Rectangle())
                }.buttonStyle(.carte)
            }
            if !m.suite.tendances.l.isEmpty {
                TitreGroupe("Tendances")
                ForEach(m.suite.tendances.l, id: \.cle.t) { x in NavigationLink(value: Lieu.mesure(x.cle.t)) { CarteTendance(x: x) }.buttonStyle(.carte).demie() }
            }
            if !m.vide {
                NavigationLink(value: Lieu.analyses) {
                    HStack { Label("Toutes les analyses", systemImage: "chart.xyaxis.line").fontWeight(.medium); Spacer(); Image(systemName: "chevron.right").foregroundStyle(.tertiary) }.padding(16).fondCarte()
                }.buttonStyle(.carte)
                Text("Calculé sur cet \(appareil). Ces repères ne remplacent pas un avis médical.").font(.caption).foregroundStyle(.secondary)
            }
        }
        .refreshable { await m.actualise(force: true) }
        .navigationTitle("Aujourd'hui")
    }

    private var fraicheur: String {
        let j = Jour.ecrit(Date(), "EEEE d MMMM").maj
        if m.etape != nil { return j + " · mise à jour…" }
        return m.recu.map { j + " · à jour à \(Jour.ecrit($0, "HH:mm"))" } ?? j
    }
}

/// Récupération, sommeil, entraînement : un mot et une jauge chacun.
private struct CarteBilans: View {
    let l: [Bilan]
    @Environment(\.dynamicTypeSize) private var taille
    var body: some View {
        Carte(titre: "Où vous en êtes", symbole: "sparkle.magnifyingglass", couleur: .monivie) {
            let g = taille.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 14)) : AnyLayout(HStackLayout(alignment: .top, spacing: 8))
            g {
                ForEach(l) { b in
                    VStack(spacing: 5) {
                        Jauge(b: b, taille: 70)
                        Text(b.id == "charge" ? "Entraînement" : b.nom).font(.caption).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.8)
                        Text(b.d.mot.t).font(.subheadline.weight(.semibold)).foregroundStyle(b.teinte).multilineTextAlignment(.center)
                    }.frame(maxWidth: .infinity).accessibilityElement(children: .combine)
                }
            }
            if let b = l.min(by: { $0.d.teinte.i < $1.d.teinte.i }) { Text(b.d.conseil.t).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true) }
        }.contentShape(Rectangle())
    }
}
