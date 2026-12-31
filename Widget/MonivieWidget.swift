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
    let date: Date
    var pas: Int?
    var appareils: [Appareil] = []
    var resultat = EnvoiWidget.Resultat.pasEncore

    var dernier: Date? { appareils.compactMap(\.envoi).max() }
    static let exemple = Etat(date: Date(), pas: 6420, appareils: [.init(id: "a", nom: "Mac mini", envoi: Date().addingTimeInterval(-900)), .init(id: "b", nom: "Pixel", envoi: Date().addingTimeInterval(-3600))])

    /// Relit tout ; les pas connus restent affichés quand Santé est fermé à clé.
    static func lit(_ r: EnvoiWidget.Resultat = .pasEncore) async -> Etat {
        let d = UserDefaults.standard, jour = Calendar.current.startOfDay(for: Date())
        var pas = await EnvoiWidget.pas()
        if let pas { d.set(pas, forKey: "pas"); d.set(jour, forKey: "pasJour") } else if d.object(forKey: "pasJour") as? Date == jour { pas = d.object(forKey: "pas") as? Int }
        let r1 = Partage.reglages?.envois ?? [:], r2 = Partage.faits?.envois ?? [:]
        return Etat(date: Date(), pas: pas, appareils: Lien.lit().filter { !$0.ancien }.map { l in .init(id: l.id, nom: l.nom, envoi: [r1[l.id], r2[l.id]].compactMap { $0 }.max()) }, resultat: r)
    }
}

struct Fournisseur: TimelineProvider {
    func placeholder(in c: Context) -> Etat { .exemple }
    func getSnapshot(in c: Context, completion: @escaping (Etat) -> Void) {
        if c.isPreview { completion(.exemple) } else { Task { completion(await Etat.lit()) } }
    }
    func getTimeline(in c: Context, completion: @escaping (Timeline<Etat>) -> Void) {
        Task {
            let r = await EnvoiWidget.auPlus(22) { await EnvoiWidget.passe() }
            let e = await Etat.lit(r), reglages = Partage.reglages
            // Réveil pour le prochain envoi, ou un peu plus tard s'il a manqué quelque chose. iOS a le dernier mot.
            let attente: Double = switch r {
            case .verrouille, .absent, .rien: 20
            case .ouvrir: 120
            case .envoye, .pasEncore:
                if let g = reglages, g.actif { max(15, Double(g.minutes) - Date().timeIntervalSince(e.appareils.compactMap(\.envoi).min() ?? Date()) / 60) } else { 60 }
            }
            completion(Timeline(entries: [e], policy: .after(Date().addingTimeInterval(attente * 60))))
        }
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
    private var pas: String { e.pas.map { $0.formatted(.number.locale(fr)) } ?? "–" }
    private var envoi: String { e.appareils.isEmpty ? "Aucun appareil relié" : e.resultat == .ouvrir ? "Ouvrez Moni-vie" : "Envoyé : \(quand(e.dernier))" }

    var body: some View {
        Group {
            switch taille {
            case .accessoryInline: Label("\(pas) pas", systemImage: "figure.walk")
            case .accessoryCircular: ZStack { AccessoryWidgetBackground(); VStack(spacing: 0) { Image(systemName: "figure.walk"); Text(pas).font(.headline).minimumScaleFactor(0.5).lineLimit(1) }.padding(4) }
                    .accessibilityElement().accessibilityLabel("\(pas) pas")
            case .accessoryRectangular:
                VStack(alignment: .leading, spacing: 1) {
                    Label("Moni-vie", systemImage: "heart.fill").font(.headline).widgetAccentable()
                    Text("\(pas) pas"); Text(envoi).foregroundStyle(.secondary)
                }.frame(maxWidth: .infinity, alignment: .leading).lineLimit(1).minimumScaleFactor(0.8)
            case .systemMedium: HStack(alignment: .top, spacing: 16) { resume; appareils }
            default: resume
            }
        }
        .containerBackground(for: .widget) { LinearGradient(colors: [.monivie, .monivieOrange], startPoint: .topLeading, endPoint: .bottomTrailing) }
        .environment(\.locale, fr)
    }

    private var resume: some View {
        VStack(alignment: .leading, spacing: 2) {
            Label("Moni-vie", systemImage: "heart.fill").font(.caption.weight(.semibold)).widgetAccentable()
            Spacer(minLength: 0)
            Text(pas).font(.system(size: 32, weight: .bold, design: .rounded)).monospacedDigit().privacySensitive()
            Text("pas aujourd'hui").font(.caption).opacity(0.9)
            Spacer(minLength: 0)
            if taille == .systemSmall {
                HStack(spacing: 4) {
                    Text(envoi).font(.caption2).opacity(0.9)
                    Spacer(minLength: 0)
                    if !e.appareils.isEmpty { bouton }
                }
            }
        }
        .foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.7).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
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
        StaticConfiguration(kind: "envoi", provider: Fournisseur()) { Vue(e: $0) }
            .configurationDisplayName("Moni-vie").description("Vos pas du jour et vos derniers envois. Il envoie aussi de lui-même, de temps en temps.")
            .supportedFamilies([.systemSmall, .systemMedium, .accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}
