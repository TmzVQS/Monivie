import AppIntents
import SwiftUI
import WidgetKit

private let fr = Locale(identifier: "fr_FR")
private extension Color {
    static let monivie = Color(red: 0.85, green: 0.20, blue: 0.23)
    static let monivieOrange = Color(red: 1.0, green: 0.54, blue: 0.30)
}

struct Etat: TimelineEntry {
    struct Appareil: Identifiable { let id: String, nom: String, envoi: Date? }
    var date: Date
    var mesures = Mesures()
    var bilan: Partage.Bilan?
    var appareils: [Appareil] = []
    var resultat = EnvoiWidget.Resultat.pasEncore
    var reglages = Reglages()
    var page = Page.pas
    /// Numéro de la copie, voir `copies`.
    var copie = 0

    var dernier: Date? { appareils.compactMap(\.envoi).max() }
    func chiffre(_ p: Page) -> Chiffre { Chiffre(p, mesures, bilan) }
    var pleines: Set<Page> { Set(Page.allCases.filter { chiffre($0).plein }) }

    static let exemple: Etat = {
        var m = Mesures()
        (m.pas, m.distance, m.kcal, m.butKcal, m.minutes, m.butMinutes, m.pouls, m.sommeil) = (6420, 4.8, 310, 520, 22, 30, 54, 442)
        return Etat(date: Date(), mesures: m, bilan: .init(date: Date(), recuperation: .init(valeur: "72", mot: "Bonne", part: 0.72), charge: .init(valeur: "× 1,1", mot: "Habituelle", part: 0.55)),
                    appareils: [.init(id: "a", nom: "Mac mini", envoi: Date().addingTimeInterval(-900)), .init(id: "b", nom: "Pixel", envoi: Date().addingTimeInterval(-3600))])
    }()

    /// [vite] : une flèche vient d'être touchée, les chiffres déjà lus suffisent.
    static func lit(_ r: EnvoiWidget.Resultat = .pasEncore, _ reglages: Reglages, vite: Bool = false) async -> Etat {
        let m: Mesures
        if vite, let g = Mesures.gardees { m = g } else { m = await Mesures.lit() }
        let r1 = Partage.reglages?.envois ?? [:], r2 = Partage.faits?.envois ?? [:]
        return Etat(date: Date(), mesures: m, bilan: Partage.bilan, appareils: Lien.lit().filter { !$0.ancien }.map { l in .init(id: l.id, nom: l.nom, envoi: [r1[l.id], r2[l.id]].compactMap { $0 }.max()) }, resultat: r, reglages: reglages)
    }

    func le(_ d: Date) -> Etat {
        var e = self
        e.date = d
        e.page = Defilement.page(reglages.pages, pleines: pleines, rythme: reglages.rythme, main: Defilement.choisie(reglages.cle), le: d)
        return e
    }

    /// iOS 27 garde à l'écran l'image d'avant tant qu'une autre ne la pousse pas : on lui redonne la même plusieurs fois.
    func copies(_ ecarts: [Double], avant fin: Date = .distantFuture) -> [Etat] {
        ecarts.filter { date.addingTimeInterval($0) < fin }.enumerated().map { i, s in var e = self; e.date = date.addingTimeInterval(s); e.copie = i; return e }
    }
}

/// « Modifier le widget »
struct Reglages: WidgetConfigurationIntent {
    static let title: LocalizedStringResource = "Moni-vie"
    static let description = IntentDescription("Choisissez les mesures qui défilent.")
    @Parameter(title: "Défilement", default: .heure) var rythme: Rythme
    @Parameter(title: "Pas", default: true) var pas: Bool
    @Parameter(title: "Récupération", default: true) var recuperation: Bool
    @Parameter(title: "Sommeil", default: true) var sommeil: Bool
    @Parameter(title: "Bouger (kcal)", default: true) var activite: Bool
    @Parameter(title: "M'entraîner (min)", default: true) var exercice: Bool
    @Parameter(title: "Distance", default: false) var distance: Bool
    @Parameter(title: "Pouls au repos", default: false) var pouls: Bool
    @Parameter(title: "Charge d'entraînement", default: false) var charge: Bool
    @Parameter(title: "Montrer les envois", default: true) var envois: Bool

    var pages: [Page] {
        let l: [(Page, Bool)] = [(.pas, pas), (.recuperation, recuperation), (.sommeil, sommeil), (.activite, activite), (.exercice, exercice), (.distance, distance), (.pouls, pouls), (.charge, charge)]
        let p = l.filter(\.1).map(\.0)
        return p.isEmpty ? [.pas] : p
    }
    var cle: String { rythme.rawValue + "." + pages.map(\.rawValue).joined(separator: "-") }

    static var parameterSummary: some ParameterSummary {
        Summary { \.$rythme; \.$pas; \.$recuperation; \.$sommeil; \.$activite; \.$exercice; \.$distance; \.$pouls; \.$charge; \.$envois }
    }
}

struct Fournisseur: AppIntentTimelineProvider {
    func placeholder(in c: Context) -> Etat { .exemple }
    func snapshot(for r: Reglages, in c: Context) async -> Etat {
        if c.isPreview { var e = Etat.exemple; e.reglages = r; return e }
        return await Etat.lit(.pasEncore, r).le(Date())
    }
    func timeline(for reglage: Reglages, in c: Context) async -> Timeline<Etat> {
        let vite = Defilement.vientDeToucher
        let r = vite ? .pasEncore : await EnvoiWidget.auPlus(22) { await EnvoiWidget.passe() }
        let e = await Etat.lit(r, reglage, vite: vite), g = Partage.reglages
        // Réveil pour le prochain envoi, ou un peu plus tard s'il a manqué quelque chose. iOS a le dernier mot.
        // Après une flèche, les chiffres montrés sont les anciens : on les relit peu après.
        let attente: Double = switch r {
        case _ where vite: 5
        case .verrouille, .absent, .rien, .ouvrir: 30
        case .envoye, .pasEncore:
            if let g, g.actif { max(15, Double(g.minutes) - Date().timeIntervalSince(e.appareils.compactMap(\.envoi).min() ?? Date()) / 60) } else { 60 }
        }
        let now = Date(), minuit = Calendar.current.startOfDay(for: now).addingTimeInterval(86_400 + 60)
        // Des pages prévues d'avance bien au-delà du réveil demandé : iOS est souvent en retard
        let instants = Defilement.instants(de: now, a: now.addingTimeInterval(6 * 3600), main: Defilement.choisie(reglage.cle)?.date)
        let debut = minuit.addingTimeInterval(-60)
        // Une image seulement quand la page change : chacune est dessinée d'avance, et coûte
        var pages: [Etat] = []
        for p in instants.map(e.le) where p.page != pages.last?.page { pages += pages.isEmpty ? p.copies([0, 1, 3], avant: instants.dropFirst().first ?? debut) : [p] }
        // Mise à jour en retard après minuit : des tirets plutôt que les chiffres de la veille
        var demain = e; demain.mesures = Mesures(); demain.bilan = nil
        pages.append(demain.le(debut))
        return Timeline(entries: pages, policy: .after(min(now.addingTimeInterval(min(attente, 30) * 60), minuit)))
    }
}

struct EnvoyerDepuisLeWidget: AppIntent {
    static let title: LocalizedStringResource = "Envoyer maintenant"
    static let isDiscoverable = false
    func perform() async throws -> some IntentResult {
        _ = await EnvoiWidget.auPlus(22) { await EnvoiWidget.passe(force: true) }
        return .result()
    }
}

struct Vue: View {
    @Environment(\.widgetFamily) private var taille
    let e: Etat

    private func quand(_ d: Date?) -> String {
        guard let d else { return "pas encore" }
        return Calendar.current.isDateInToday(d) ? d.formatted(.dateTime.hour().minute().locale(fr)) : d.formatted(.dateTime.weekday(.abbreviated).hour().minute().locale(fr))
    }
    private var c: Chiffre { e.chiffre(e.page) }
    /// Sur l'écran verrouillé, une valeur sans son nom ne dirait rien.
    private var court: String { e.page == .pas ? "\(c.valeur) pas" : "\(e.page.nom) : \(c.valeur)" }
    private var envoi: String { e.appareils.isEmpty ? "Aucun appareil relié" : e.resultat == .ouvrir ? "Ouvrez Moni-vie" : "Envoyé : \(quand(e.dernier))" }

    var body: some View {
        Group {
            switch taille {
            case .accessoryInline: Label(court, systemImage: e.page.symbole)
            case .accessoryCircular:
                Gauge(value: c.part ?? 0) { Image(systemName: e.page.symbole) } currentValueLabel: { Text(c.valeur).minimumScaleFactor(0.4).lineLimit(1) }
                    .gaugeStyle(.accessoryCircular).privacySensitive().accessibilityElement().accessibilityLabel(court)
            case .accessoryRectangular:
                VStack(alignment: .leading, spacing: 1) {
                    Label(e.page.nom, systemImage: e.page.symbole).font(.headline).widgetAccentable()
                    Text("\(c.valeur) \(c.dessous)").privacySensitive()
                    if e.reglages.envois { Text(envoi).foregroundStyle(.secondary) }
                }.frame(maxWidth: .infinity, alignment: .leading).lineLimit(1).minimumScaleFactor(0.8)
            case .systemMedium: HStack(alignment: .top, spacing: 16) { mesure; if e.reglages.envois { appareils } else { autres } }
            default: mesure
            }
        }
        .containerBackground(for: .widget) { LinearGradient(colors: [.monivie, .monivieOrange], startPoint: .topLeading, endPoint: .bottomTrailing) }
        .environment(\.locale, fr)
        // Un point invisible rend chaque copie différente, sans refaire les boutons : un appui en cours serait perdu.
        .overlay(alignment: .bottom) { Color.primary.opacity(0.004).frame(width: 2 + CGFloat(e.copie), height: 1).allowsHitTesting(false).accessibilityHidden(true) }
        // Une animation resterait bloquée sur sa première image.
        .transaction { $0.animation = nil; $0.disablesAnimations = true }
    }

    private var mesure: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 4) {
                Label(e.page.nom, systemImage: e.page.symbole).font(.caption.weight(.semibold)).widgetAccentable()
                Spacer(minLength: 0)
                if taille == .systemSmall, e.reglages.envois, !e.appareils.isEmpty { bouton }
            }.frame(height: 26)
            Spacer(minLength: 0)
            VStack(alignment: .leading, spacing: 2) {
                Text(c.valeur).font(.system(size: 32, weight: .bold, design: .rounded)).monospacedDigit().privacySensitive()
                Text(c.dessous).font(.caption).opacity(0.9)
                Capsule().fill(.white.opacity(0.25)).frame(height: 5).overlay(alignment: .leading) { GeometryReader { g in Capsule().fill(.white).frame(width: g.size.width * (c.part ?? 0)) } }.opacity(c.part == nil ? 0 : 1).padding(.top, 3).accessibilityHidden(true)
            }
            .accessibilityElement(children: .combine)
            Spacer(minLength: 0)
            if e.reglages.pages.count > 1 { fleches }
        }
        .foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.7).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private var fleches: some View {
        let l = e.reglages.pages, i = l.firstIndex(of: e.page) ?? 0
        return HStack(spacing: 0) {
            fleche("chevron.left", l[(i + l.count - 1) % l.count], "Mesure précédente")
            Spacer(minLength: 0)
            HStack(spacing: 4) { ForEach(l.indices, id: \.self) { Circle().fill(.white.opacity($0 == i ? 1 : 0.35)).frame(width: 5, height: 5) } }.accessibilityHidden(true)
            Spacer(minLength: 0)
            fleche("chevron.right", l[(i + 1) % l.count], "Mesure suivante")
        }
    }
    private func fleche(_ s: String, _ p: Page, _ dit: String) -> some View {
        Button(intent: ChangerDePage(p, e.reglages.cle)) { Image(systemName: s).font(.caption.weight(.bold)).frame(width: 40, height: 26).background(.white.opacity(0.18), in: .capsule).contentShape(Rectangle()) }
            .buttonStyle(.plain).accessibilityLabel(dit)
    }

    /// À droite, sans les envois : les autres mesures choisies, d'un coup d'œil.
    private var autres: some View {
        VStack(alignment: .leading, spacing: 7) {
            ForEach(e.reglages.pages.filter { $0 != e.page }.prefix(5), id: \.self) { p in
                HStack(spacing: 6) { Image(systemName: p.symbole).frame(width: 16); Text(p.nom); Spacer(minLength: 4); Text(e.chiffre(p).valeur).fontWeight(.semibold).monospacedDigit().privacySensitive() }
                    .font(.caption).accessibilityElement(children: .combine)
            }
        }
        .foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.75).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private var appareils: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(e.appareils.isEmpty ? "Aucun appareil relié" : e.resultat == .ouvrir ? "Ouvrez Moni-vie" : "Derniers envois").font(.caption.weight(.semibold))
            ForEach(e.appareils.prefix(3)) { a in
                HStack { Text(a.nom); Spacer(minLength: 6); Text(quand(a.envoi)).opacity(0.85) }.font(.caption)
            }
            Spacer(minLength: 0)
            if !e.appareils.isEmpty { HStack { Spacer(); bouton } }
        }
        .foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.8).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private var bouton: some View {
        Button(intent: EnvoyerDepuisLeWidget()) {
            Group { if taille == .systemMedium { Label("Envoyer", systemImage: "paperplane.fill") } else { Image(systemName: "paperplane.fill") } }
                .font(.caption.weight(.semibold)).padding(.horizontal, 10).padding(.vertical, 6).background(.white.opacity(0.25), in: .capsule)
        }
        .buttonStyle(.plain).accessibilityLabel("Envoyer maintenant")
    }
}

@main
struct MonivieWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "envoi", intent: Reglages.self, provider: Fournisseur()) { Vue(e: $0) }
            .configurationDisplayName("Moni-vie").description("Vos mesures du jour, une à une, et vos derniers envois. Il envoie aussi de lui-même, de temps en temps.")
            .supportedFamilies([.systemSmall, .systemMedium, .accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}
