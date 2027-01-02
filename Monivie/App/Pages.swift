import MoniKit
import SwiftUI

/// Un morceau de page que la personne peut placer où elle veut, ou masquer.
enum Bloc: String, CaseIterable {
    case prises, journee, soutien, semaine, bilans, anneaux, nuit, signes, faits, mieux, sangDernier, tendances
    case alertes, reserve, tension, endurance, muscu
    case ressenti, respire, moments, reussit, pese
    case traitements, sang, montre, epingles, categories

    var nom: String { Self.textes[self]!.0 }
    var symbole: String { Self.textes[self]!.1 }
    private static let textes: [Bloc: (String, String)] = [
        .prises: ("Mes prises du jour", "pills.fill"), .journee: ("Votre journée", "sun.max.fill"), .soutien: ("Un mot de soutien", "heart.text.square.fill"), .semaine: ("Objectif et bilan de la semaine", "flag.fill"), .bilans: ("Où vous en êtes", "sparkle.magnifyingglass"),
        .anneaux: ("Activité", "flame.fill"), .nuit: ("Sommeil", "bed.double.fill"), .signes: ("Votre dernière nuit", "moon.stars.fill"), .faits: ("À retenir cette semaine", "lightbulb.fill"), .mieux: ("Pour aller mieux", "arrow.up.heart.fill"),
        .sangDernier: ("Dernière prise de sang", "drop.fill"), .tendances: ("Tendances", "chart.line.uptrend.xyaxis"), .ressenti: ("Comment ça va, là ?", "face.smiling"), .respire: ("Respirer", "wind"), .moments: ("Vos moments notés", "calendar"),
        .reussit: ("Ce qui vous réussit", "hand.thumbsup.fill"), .pese: ("Ce qui vous pèse", "scalemass"), .traitements: ("Traitements et médicaments", "cross.case.fill"), .sang: ("Prises de sang", "drop"), .montre: ("Ma montre", "applewatch"),
        .alertes: ("Alertes récentes", "bell.fill"), .reserve: ("Réserve d'énergie", "battery.75percent"), .tension: ("Tension du corps", "waveform.path.ecg"), .endurance: ("Âge de l'endurance", "lungs.fill"), .muscu: ("Musculation", "dumbbell.fill"),
        .epingles: ("Mesures épinglées", "pin.fill"), .categories: ("Toutes les catégories", "square.grid.2x2.fill"),
    ]
}

/// L'ordre des pages, choisi par la personne et gardé sur l'appareil.
@MainActor @Observable
final class Disposition {
    static let ici = Disposition()
    static let pages = [("resume", "Aujourd'hui", "sun.max"), ("bienetre", "Bien-être", "face.smiling"), ("sante", "Santé", "heart"), ("masques", "Masqués", "eye.slash")]
    private static let defaut: [(page: String, blocs: [String])] = [
        ("resume", [.alertes, .prises, .journee, .reserve, .soutien, .semaine, .bilans, .anneaux, .nuit, .signes, .faits, .mieux, .sangDernier, .tendances]),
        ("bienetre", [.ressenti, .respire, .tension, .moments, .reussit, .pese]), ("sante", [.traitements, .sang, .muscu, .endurance, .epingles, .categories, .montre]), ("masques", []),
    ].map { ($0.0, ($0.1 as [Bloc]).map(\.rawValue)) }
    private static let cle = "agencement"

    var a = Agencement(texte: UserDefaults.standard.string(forKey: cle) ?? "", defaut: defaut) { didSet { UserDefaults.standard.set(a.texte, forKey: Self.cle) } }
    func blocs(_ page: String) -> [Bloc] { (a.blocs[page] ?? []).compactMap(Bloc.init) }
    var changee: Bool { a != Agencement(texte: "", defaut: Self.defaut) }
    func remet() { a = Agencement(texte: "", defaut: Self.defaut) }
}

/// Les blocs d'une page, dans l'ordre choisi, puis le lien pour le changer.
struct Blocs: View {
    let page: String
    var body: some View {
        ForEach(Disposition.ici.blocs(page), id: \.self) { VueBloc(b: $0) }
    }
}

struct BoutonOrganiser: View {
    @State private var ouvert = false
    var body: some View {
        Button { ouvert = true } label: { Label("Organiser les pages", systemImage: "arrow.up.arrow.down").font(.subheadline.weight(.medium)).frame(maxWidth: .infinity).padding(.vertical, 8) }.buttonStyle(.bordered).buttonBorderShape(.capsule).padding(.top, 8)
            .sheet(isPresented: $ouvert) { NavigationStack { PageOrganise().toolbar { ToolbarItem(placement: .confirmationAction) { Button("OK") { ouvert = false } } } } }
    }
}

/// Un bloc et ses cartes. Sans donnée, il ne montre rien, où qu'il soit placé.
struct VueBloc: View {
    let b: Bloc
    @AppStorage("alertesVues") private var alertesVues = ""
    private var m: Modele { .ici }
    private var v: Visuels { .ici }
    var body: some View {
        switch b {
        case .prises: if !m.traitement.actifs.l.isEmpty { CartePrises(lien: true).demie(); if !m.traitement.avis.nul { CarteAvis(a: m.traitement.avis).demie() } }
        case .journee: if !m.vide, !m.soin.journee.nul { NavigationLink(value: Lieu.bouger) { CarteJournee(j: m.soin.journee).contentShape(Rectangle()) }.buttonStyle(.carte) }
        case .soutien: if let t = m.soin.bien.soutien.s { CarteSoutien(texte: t) }
        case .semaine:
            // Le dimanche et le lundi, le bilan attend son objectif
            if m.soin.semaine.choisi.nul, !m.soin.semaine.lignes.l.isEmpty, [1, 2].contains(Jour.cal.component(.weekday, from: Jour.aujourdhui)) { CarteBilanSemaine(s: m.soin.semaine).demie() }
            else if !m.soin.objectif.nul { NavigationLink(value: Lieu.bouger) { CarteObjectif(o: m.soin.objectif) }.buttonStyle(.carte).demie() }
        case .bilans:
            let l = Bilan.lit(m.analyse)
            if !l.isEmpty { NavigationLink(value: Lieu.analyses) { CarteBilans(l: l, visuel: v.de(.bilans), regle: .bilans) }.buttonStyle(.carte).contextMenu { ChoixVisuel(c: .bilans) }.demie() }
            else if !m.vide, !m.reprise { Patience().demie() }
        case .anneaux: if m.sante.anneaux.donnees.b { NavigationLink(value: Lieu.famille("activite")) { CarteAnneaux(a: m.sante.anneaux, visuel: v.de(.activite), regle: .activite).contentShape(Rectangle()) }.buttonStyle(.carte).contextMenu { ChoixVisuel(c: .activite) }.demie() }
        case .nuit: if !m.sante.nuit.nul { NavigationLink(value: Lieu.nuit) { CarteNuit(nuit: m.sante.nuit, visuel: v.de(.sommeil), regle: .sommeil) }.buttonStyle(.carte).contextMenu { ChoixVisuel(c: .sommeil) }.demie() }
        case .signes: if !m.suite.signes.l.isEmpty { TitreVisuel(titre: "Votre dernière nuit", c: .signes); CarteSignes(l: m.suite.signes.l, visuel: v.de(.signes)) }
        case .faits: if !m.analyse.faits.l.isEmpty { TitreGroupe("À retenir cette semaine"); CarteFaits(l: m.analyse.faits.l, max: 4) }
        case .mieux:
            TitreGroupe("Pour aller mieux")
            if m.analyse.forme.total.i > 0 { NavigationLink(value: Lieu.forme) { CarteForme(f: m.analyse.forme) }.buttonStyle(.carte).demie() }
            NavigationLink(value: Lieu.conseils) { CarteConseils() }.buttonStyle(.carte).demie()
        case .sangDernier:
            if let d = m.sang.date.dt {
                TitreGroupe("Dernière prise de sang")
                NavigationLink(value: Lieu.sang) {
                    Carte(titre: m.sang.bilan.titre.t, symbole: "drop.fill", couleur: Teinte.sang, note: Jour.court(d)) { Text(m.sang.bilan.texte.t).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true) }.contentShape(Rectangle())
                }.buttonStyle(.carte)
            }
        case .tendances:
            if !m.suite.tendances.l.isEmpty {
                TitreVisuel(titre: "Tendances", c: .tendances)
                if v.de(.tendances) == "liste" { CarteTendances(l: m.suite.tendances.l) }
                else { ForEach(m.suite.tendances.l, id: \.cle.t) { x in NavigationLink(value: Lieu.mesure(x.cle.t)) { CarteTendance(x: x) }.buttonStyle(.carte).demie() } }
            }
        case .alertes: let l = CarteAlertes.restent(m.soin.vie.alertes.l, alertesVues); if !l.isEmpty { CarteAlertes(l: l).demie() }
        case .reserve: if !m.soin.vie.reserve.nul { CarteReserve(r: m.soin.vie.reserve).demie() }
        case .tension: if !m.soin.vie.tension.nul { CarteTension(t: m.soin.vie.tension).demie() }
        case .endurance: if !m.soin.vie.endurance.nul { NavigationLink(value: Lieu.forme) { CarteEndurance(e: m.soin.vie.endurance).contentShape(Rectangle()) }.buttonStyle(.carte).demie() }
        case .muscu: NavigationLink(value: Lieu.muscu) { Entree(titre: "Musculation", texte: "Votre carnet : séries, charges et progrès", symbole: "dumbbell.fill", couleur: Teinte.bouge) }.buttonStyle(.carte).demie()
        case .ressenti: CarteRessenti(marques: m.soin.bien.marques.textes).demie()
        case .respire: CarteRespire(pourquoi: m.soin.bien.respire.s).demie()
        case .moments: if !(m.soin.bien.aujourdhui.l + m.soin.bien.avant.l).isEmpty { CarteMoments(b: m.soin.bien).demie() }
        case .reussit:
            let b = m.soin.bien
            TitreGroupe("Ce qui vous réussit")
            ExpliqueLiens(b: b)
            if b.reussit.l.isEmpty { Carte { Label("Rien d'assez net pour l'instant. Il faut au moins 40 jours avec les deux mesures, et un lien qui ne puisse pas être dû au hasard.", systemImage: "point.3.connected.trianglepath.dotted").foregroundStyle(.secondary) } }
            else { ForEach(b.reussit.l, id: \.titre.t) { CarteLien(l: $0).demie() } }
        case .pese: if !m.soin.bien.pese.l.isEmpty { TitreGroupe("Ce qui vous pèse"); ForEach(m.soin.bien.pese.l, id: \.titre.t) { CarteLien(l: $0).demie() } }
        case .traitements:
            let t = m.traitement
            NavigationLink(value: Lieu.traitements) { Entree(titre: "Traitements", texte: t.actifs.l.isEmpty ? "Rappels de prises, et vérifier un médicament" : "\(t.actifs.l.count) en cours", symbole: "pills.fill", couleur: Teinte.soins, signal: t.restent.i > 0 ? "\(t.restent.i) à prendre" : t.alertes.l.isEmpty ? nil : "À voir") }.buttonStyle(.carte).demie()
        case .sang:
            NavigationLink(value: Lieu.sang) { Entree(titre: "Prises de sang", texte: m.sang.date.dt.map { "Dernière : \(Jour.court($0))" } ?? "Ajoutez vos comptes rendus en PDF ou en photo", symbole: "drop.fill", couleur: Teinte.sang, signal: m.sang.attente.l.isEmpty ? nil : "À vérifier") }.buttonStyle(.carte).demie()
        case .montre: if !m.montre.nul { NavigationLink(value: Lieu.montre) { Entree(titre: m.montre.nom.t, texte: "Ce qu'elle mesure, et ce qui arrive ici", symbole: "applewatch", couleur: .secondary) }.buttonStyle(.carte) }
        case .epingles: if !m.mesures.isEmpty { Epingles() }
        case .categories: if !m.mesures.isEmpty { Categories() }
        }
    }
}

// ---------- Organiser ----------

struct PageOrganise: View {
    @State private var mode = EditMode.active
    private var d: Disposition { .ici }
    var body: some View {
        List {
            Section {
                ForEach(d.a.lignes, id: \.self) { l in
                    switch l {
                    case .page(let p): titre(p).moveDisabled(true)
                    case .bloc(let x): if let b = Bloc(rawValue: x) { ligne(b) }
                    }
                }.onMove { d.a.deplace($0, vers: $1) }
            } header: { Text("Glissez un bloc par sa poignée, dans une page, vers une autre, ou tout en bas pour le masquer.").textCase(nil).font(.subheadline) } footer: { Text("Un bloc sans donnée ne s'affiche pas, même placé en haut.") }
        }
        .environment(\.editMode, $mode).listeLisible()
        .navigationTitle("Organiser les pages").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .bottomBar) { Button("Remettre l'ordre d'origine") { withAnimation { d.remet() } }.disabled(!d.changee) } }
    }
    private func titre(_ p: String) -> some View {
        let x = Disposition.pages.first { $0.0 == p }!
        return Label(x.1, systemImage: x.2).font(.headline).foregroundStyle(p == "masques" ? Color.secondary : .monivie).listRowBackground(Color.clear).listRowSeparator(.hidden).accessibilityAddTraits(.isHeader)
    }
    private func ligne(_ b: Bloc) -> some View {
        let ou = d.a.pages.first { d.a.blocs[$0]?.contains(b.rawValue) ?? false } ?? "resume"
        return HStack {
            Label(b.nom, systemImage: b.symbole).foregroundStyle(ou == "masques" ? .secondary : .primary)
            Spacer(minLength: 8)
            // Sans glisser : pour VoiceOver, et pour changer vite de page
            Menu {
                Button("Tout en haut", systemImage: "arrow.up.to.line") { withAnimation { d.a.met(b.rawValue, dans: ou, enTete: true) } }
                ForEach(Disposition.pages.filter { $0.0 != ou }, id: \.0) { p in Button(p.0 == "masques" ? "Masquer" : "Mettre dans \(p.1)", systemImage: p.2) { withAnimation { d.a.met(b.rawValue, dans: p.0, enTete: false) } } }
            } label: { Image(systemName: "ellipsis.circle").foregroundStyle(.secondary).frame(width: 36, height: 36).contentShape(Rectangle()) }.buttonStyle(.borderless).accessibilityLabel("Déplacer \(b.nom)")
        }
    }
}
