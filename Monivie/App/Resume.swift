import SwiftUI

/// Les onglets : ce que la santé dit d'abord, les réglages et l'envoi aux autres appareils ensuite.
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
            switch x[0] { case "mesure": return [.mesure(x[1])]; case "famille": return [.famille(x[1])]; case "nuit": return [.nuit]; case "analyses": return [.analyses]; case "sport": return [.sport]; case "repas": return [.repas]; case "forme": return [.forme]; case "bouger": return [.bouger]; case "sang": return [.sang]; case "conseils": return [.conseils]; case "traitements": return [.traitements]; case "medicaments": return [.medicaments]; case "montre": return [.montre]; case "muscu": return [.muscu]; default: break }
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
            Options().tabItem { Label("Options", systemImage: "gearshape") }.tag(Modele.Onglet.options).badge(app.error == nil ? nil : Text("!"))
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
            Blocs(page: "resume")
            if !m.vide {
                NavigationLink(value: Lieu.analyses) {
                    HStack { Label("Toutes les analyses", systemImage: "chart.xyaxis.line").fontWeight(.medium); Spacer(); Image(systemName: "chevron.right").foregroundStyle(.tertiary) }.padding(16).fondCarte()
                }.buttonStyle(.carte)
                Text("Calculé sur cet \(appareil). Ces repères ne remplacent pas un avis médical.").font(.caption).foregroundStyle(.secondary)
            }
            BoutonOrganiser()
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

/// Récupération, sommeil, entraînement : un mot et un repère chacun.
struct CarteBilans: View {
    let l: [Bilan]
    var visuel = "jauges"
    @Environment(\.dynamicTypeSize) private var taille
    var regle: CarteVisuelle?
    var body: some View {
        Carte(titre: "Où vous en êtes", symbole: "sparkle.magnifyingglass", couleur: .monivie, regle: regle) {
            switch visuel {
            case "barres": ForEach(l) { b in
                VStack(alignment: .leading, spacing: 5) {
                    HStack { Text(nom(b)); Spacer(minLength: 8); Text(b.d.mot.t).fontWeight(.semibold).foregroundStyle(b.teinte) }.font(.subheadline)
                    Barre(part: (b.d.score.d ?? 0) / (b.id == "charge" ? 200 : 100), couleur: b.teinte)
                }.accessibilityElement(children: .combine)
            }
            case "mots": ForEach(l) { b in
                HStack(alignment: .firstTextBaseline) { Image(systemName: b.signe).foregroundStyle(b.teinte); Text(nom(b)); Spacer(minLength: 8); Text(b.d.mot.t).fontWeight(.semibold) }.accessibilityElement(children: .combine)
            }
            default:
                let g = taille.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 14)) : AnyLayout(HStackLayout(alignment: .top, spacing: 8))
                g {
                    ForEach(l) { b in
                        VStack(spacing: 5) {
                            Jauge(b: b, taille: 70)
                            Text(nom(b)).font(.caption).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.8)
                            Text(b.d.mot.t).font(.subheadline.weight(.semibold)).foregroundStyle(b.teinte).multilineTextAlignment(.center)
                        }.frame(maxWidth: .infinity).accessibilityElement(children: .combine)
                    }
                }
            }
            if let b = l.min(by: { $0.d.teinte.i < $1.d.teinte.i }) { Text(b.d.conseil.t).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true) }
        }.contentShape(Rectangle())
    }
    private func nom(_ b: Bilan) -> String { b.id == "charge" ? "Entraînement" : b.nom }
}
