import SwiftUI
import UserNotifications
import WidgetKit
import Network
import MoniKit

@main
struct MonivieApp: App {
    @State private var app: AppModel
    @Environment(\.scenePhase) private var phase

    init() {
        _app = State(initialValue: AppModel.shared)
        TachesDeFond.enregistre()
    }

    var body: some Scene {
        WindowGroup {
            Racine()
                .environment(app)
                .tint(.monivie)
                .onChange(of: phase) { _, p in
                    if p == .active { Task { await Modele.ici.reveille() }; Task { await app.sendIfDue() } }
                    if p == .background { TachesDeFond.prevoit(); app.relanceLeWidget(pause: 2) }
                }
                .task { await Modele.ici.suitLeJour() }
                #if DEBUG
                // Versions de test : jumelage par argument, pour les essais au simulateur
                .task {
                    let args = ProcessInfo.processInfo.arguments
                    // « -onglet sang », « -ouvre mesure:steps » : page montrée ; « -sang-demo » : prises de sang inventées
                    if let i = args.firstIndex(of: "-onglet"), i + 1 < args.count { Modele.ici.onglet = ["sante": .sante, "bienetre": .bienetre, "assistant": .assistant, "envoi": .envoi][args[i + 1]] ?? .resume }
                    // « -pousse-essai » : ce que les rappels diraient (samedi, 8 h puis 20 h), et ce qui est programmé
                    if args.contains("-pousse-essai") {
                        let j = { (fini: Bool, n: Int) in J(["journee": ["titre": "20 minutes", "conseil": "c", "fini": fini, "niveau": n, "semaine": ["part": 0.4, "texte": "Encore 40"]]] as [String: Any]) }
                        let s = { (h: Int) in Jour.cal.date(from: DateComponents(year: 2027, month: 1, day: 2, hour: h))! }
                        for (nom, x, h) in [("matin", j(false, 2), 8), ("fini", j(true, 2), 8), ("repos", j(false, 0), 8), ("soir", j(false, 2), 20)] { print("POUSSE \(nom) \(Pousse.prevus(x, maintenant: s(h), minute: 1050).map { Jour.ecrit($0.quand, "EEE HH:mm") + " " + $0.titre })") }
                        // Autorisation discrète : pas de question à l'écran pendant l'essai
                        _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .provisional])
                        try? await Task.sleep(for: .seconds(14))
                        Pousse.prevoit(Modele.ici.soin)
                        try? await Task.sleep(for: .seconds(2))
                        print("PROGRAMMES \(await UNUserNotificationCenter.current().pendingNotificationRequests().map { "\($0.identifier) \($0.content.title)" }.sorted())")
                    }
                    if args.contains("-ressenti-demo") { await Modele.ici.reveille(); await Demo.ressenti() }
                    if args.contains("-sang-demo") { await Modele.ici.reveille(); await Demo.sang() }
                    if let i = args.firstIndex(of: "-question"), i + 1 < args.count { await Modele.ici.reveille(); Conversation.ici.pose(args[i + 1]); await Conversation.ici.enCours?.value; print("IA \(Conversation.ici.l.last?.reponse ?? Conversation.ici.l.last?.erreur ?? "rien")") }
                    // « -agenda » : rendez-vous seulement
                    // « -fond » : attend que l'appli passe en arrière-plan, puis fait comme si le Mac l'avait réveillée
                    if args.contains("-fond") {
                        while UIApplication.shared.applicationState != .background { try? await Task.sleep(for: .milliseconds(300)) }
                        for r in [Raison.regulier, .mac] {
                            let t = Date(), dit = await app.backgroundSend(r)
                            print("FOND \(r.rawValue) \(UIApplication.shared.applicationState == .background) \(String(format: "%.1f", Date().timeIntervalSince(t))) s : \(dit) | journal : \(app.envois.first?.raison.rawValue ?? "vide")")
                            try? await Task.sleep(for: .seconds(1))
                        }
                    }
                    if args.contains("-agenda-essai") { await Agenda.ici.essai() }
                    if args.contains("-agenda") { await app.syncAgenda(); print("AGENDA \(app.envois.first?.resultat ?? "rien")") }
                    // « -essai-lien 127.0.0.1:47900 » : relié d'office, avec une clé connue, à un faux Mac (essais du widget)
                    if let i = args.firstIndex(of: "-essai-lien"), i + 1 < args.count {
                        let m = args[i + 1].split(separator: ":")
                        app.paired(Pairing(key: Data(repeating: 7, count: 32), host: String(m[0]), port: Int(m[1])!, name: "Mac essai"), target: .mac)
                        await app.send(); print("ENVOI \(app.error ?? "ok") \(app.lastSummary)")
                    }
                    // Demande d'accès à Santé seule (vérifie que tous les types sont acceptés par iOS)
                    if args.contains("-sante") {
                        do { try await app.health.authorize(); print("SANTE-OK") } catch { print("SANTE-ERREUR \(error)") }
                    }
                    // Comme toucher le premier téléphone trouvé sur le Wi-Fi (Bonjour)
                    // « -cible sport » : jumelage avec Moni-sport (sinon Moni-vie)
                    let target: Target = args.firstIndex(of: "-cible").flatMap { $0 + 1 < args.count ? Target(rawValue: args[$0 + 1]) : nil } ?? .vie
                    if let i = args.firstIndex(of: "-relier-wifi") {
                        let wanted = i + 1 < args.count && !args[i + 1].hasPrefix("-") ? args[i + 1] : nil
                        guard let f = await Finder.first(preferring: wanted, target: target), wanted == nil || f.name == wanted else { print("JUMELAGE-ERREUR rien trouvé"); return }
                        print("TROUVE \(f.name)")
                        var p = Pairer(endpoint: f.endpoint, target: target)
                        do {
                            try await p.start(deviceName: "iPhone (test wifi)")
                            print("CODE-JUMELAGE \(p.code)")
                            if try await p.waitForAcceptance() {
                                let host = await Finder.resolve(f.endpoint) ?? ""
                                print("ADRESSE \(host)")
                                app.paired(Pairing(key: p.key, host: host, port: p.port, name: p.androidName, service: f.name), target: target)
                                await app.send()
                                print("ENVOI \(app.error ?? "ok") \(app.lastSummary)")
                            } else { print("JUMELAGE-REFUSE") }
                        } catch { print("JUMELAGE-ERREUR \(error)") }
                    }
                    // Jumelage par code, comme le bouton « Relier », vers une adresse donnée
                    if let i = args.firstIndex(of: "-relier"), i + 1 < args.count {
                        // « 127.0.0.1:47900 » : un autre port, pour essayer deux Mac sur un seul
                        let morceaux = args[i + 1].split(separator: ":"), hote = String(morceaux[0])
                        var p = Pairer(endpoint: LocalHTTP.endpoint(host: hote, port: morceaux.count > 1 ? Int(morceaux[1])! : target.port)!, target: target)
                        do {
                            try await p.start(deviceName: "iPhone (test)")
                            print("CODE-JUMELAGE \(p.code)")
                            if try await p.waitForAcceptance() {
                                app.paired(Pairing(key: p.key, host: hote, port: p.port, name: p.androidName, service: nil), target: target)
                                await app.send()
                                print("ENVOI \(app.error ?? "ok") \(app.lastSummary)")
                            } else { print("JUMELAGE-REFUSE") }
                        } catch { print("JUMELAGE-ERREUR \(error)") }
                    }
                }
                #endif
        }
    }
}

extension Target {
    var icon: String { switch self { case .mac: "desktopcomputer"; case .vie: "heart.fill"; case .sport: "figure.run" } }
    var color: Color { switch self { case .mac: .blue; case .vie: .monivie; case .sport: .monivieOrange } }
    var gets: String {
        switch self {
        case .mac: "Tout : santé, sommeil, séances et leur tracé GPS, anneaux d'activité"
        case .vie: "Santé : pas, sommeil, cœur, poids, mesures, séances (sans tracé GPS)"
        case .sport: "Sport : entraînements, leur tracé GPS, et le poids pour les calories"
        }
    }
    var ou: String { self == .mac ? "DomoTech sur Mac" : "\(appName) sur Android" }
    var howTo: String { self == .mac ? "Sur le Mac : DomoTech › Relier › « Relier l'iPhone »." : "Sur le téléphone Android : \(appName) › Réglages › iPhone et Apple Watch › « Relier un iPhone »." }
}

extension Color {
    static let monivie = Color(red: 0.85, green: 0.20, blue: 0.23)
    static let monivieOrange = Color(red: 1.0, green: 0.54, blue: 0.30)
}

/// Onglet Envoi : l'état, les appareils, et le reste derrière des lignes.
struct HomeView: View {
    @Environment(AppModel.self) private var app
    /// Écran de jumelage ouvert pour cette appli.
    @State private var pairing: Target?
    @State private var chemin = NavigationPath()

    var body: some View {
        NavigationStack(path: $chemin) {
            List {
                if app.anyPaired {
                    Section { StatutView() }
                    Section("Appareils") {
                        ForEach(app.liens) { l in NavigationLink(value: Page.appareil(l.id)) { LienRow(lien: l) } }
                        ajout
                    }
                    Section {
                        NavigationLink(value: Page.journal) { ligne("Historique des envois", "clock.arrow.circlepath", .blue, app.envois.first.map { $0.date.formatted(.relative(presentation: .named, unitsStyle: .abbreviated)) }) }
                        NavigationLink(value: Page.auto) { ligne("Envois automatiques", "arrow.triangle.2.circlepath", .green, fondCoupe ? "À activer" : nil) }
                        NavigationLink(value: Page.donnees) { ligne("Données envoyées", "heart.text.square.fill", .monivie, nil) }
                    }
                } else {
                    Section { accueil }.listRowBackground(LinearGradient(colors: [.monivie, .monivieOrange], startPoint: .topLeading, endPoint: .bottomTrailing))
                    Section("Relier un appareil") {
                        ForEach(Target.allCases) { t in
                            Button { pairing = t } label: {
                                HStack(spacing: 12) {
                                    Pastille(icon: t.icon, color: t.color)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(t.ou).font(.body.weight(.medium)).foregroundStyle(Color.primary)
                                        Text(t.gets).font(.caption).foregroundStyle(Color.secondary)
                                    }
                                    Spacer(minLength: 0)
                                    Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Color.secondary.opacity(0.5))
                                }
                            }
                        }
                    }
                }
            }
            .listSectionSpacing(.compact).listeLisible()
            .navigationTitle("Envoi")
            .navigationDestination(for: Page.self) { p in
                switch p {
                case .appareil(let id): if let l = app.lien(id) { AppareilView(lien: l, relie: { pairing = l.target }, fini: { chemin = NavigationPath() }) } else { Color.clear.onAppear { chemin = NavigationPath() } }
                case .journal: JournalView()
                case .auto: AutoView()
                case .donnees: DonneesView()
                }
            }
            .refreshable { await app.send() }
            #if DEBUG
            // « -page auto » : ouvre cette page (captures d'écran)
            .onAppear {
                let a = ProcessInfo.processInfo.arguments
                guard chemin.isEmpty, let i = a.firstIndex(of: "-page"), i + 1 < a.count else { return }
                switch a[i + 1] { case "auto": chemin.append(Page.auto); case "journal": chemin.append(Page.journal); case "donnees": chemin.append(Page.donnees)
                default: if let l = app.liens.first { chemin.append(Page.appareil(l.id)) } }
            }
            #endif
        }
        // Premier envoi seulement une fois l'écran de jumelage refermé : sinon iOS ne peut pas afficher
        // la fenêtre d'autorisation de Santé (une fenêtre déjà en train de se fermer), et tout reste bloqué
        .sheet(item: $pairing, onDismiss: {
            if app.pendingFirstSend { app.pendingFirstSend = false; chemin = NavigationPath(); Task { await app.sendNew() } }
        }) { t in PairSheet(target: t) }
    }

    private var fondCoupe: Bool { UIApplication.shared.backgroundRefreshStatus != .available }

    /// Autant de Mac qu'on veut ; un Moni-vie et un Moni-sport.
    private var ajout: some View {
        Menu {
            ForEach(Target.allCases.filter { t in t == .mac || !app.liens.contains { $0.target == t } }) { t in Button { pairing = t } label: { Label(t.ou, systemImage: t.icon) } }
        } label: {
            HStack(spacing: 12) { Image(systemName: "plus").font(.body.weight(.semibold)).frame(width: 30); Text("Ajouter un appareil"); Spacer(minLength: 0) }.contentShape(.rect)
        }
    }

    private func ligne(_ titre: String, _ icon: String, _ c: Color, _ detail: String?) -> some View {
        HStack(spacing: 12) {
            Pastille(icon: icon, color: c)
            Text(titre)
            Spacer(minLength: 8)
            if let detail { Text(detail).foregroundStyle(.secondary).lineLimit(1) }
        }
    }

    private var accueil: some View {
        VStack(alignment: .leading, spacing: 6) {
            Image(systemName: "paperplane.fill").font(.largeTitle)
            Text("Envoyer vers un autre appareil").font(.title2.bold())
            Text("Facultatif : votre santé peut aussi aller vers votre Mac ou votre Android, chiffrée, par le Wi-Fi de la maison. Rien ne passe par Internet.").font(.subheadline).opacity(0.92)
        }.foregroundStyle(.white).padding(.vertical, 8)
    }
}

enum Page: Hashable { case appareil(String), journal, auto, donnees }

/// Icône dans un carré de couleur, comme dans Réglages.
struct Pastille: View {
    let icon: String, color: Color
    var body: some View { Image(systemName: icon).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white).frame(width: 30, height: 30).background(color.gradient, in: .rect(cornerRadius: 7)).accessibilityHidden(true) }
}

/// En haut : est-ce à jour ? Et le bouton pour envoyer.
struct StatutView: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Image(systemName: icone).font(.system(size: 34)).foregroundStyle(couleur).symbolEffect(.pulse, isActive: app.sending)
                VStack(alignment: .leading, spacing: 2) {
                    Text(titre).font(.title3.bold())
                    Text(detail).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
                }
            }
            if app.sending {
                ProgressView(value: app.progress)
                Text("Gardez l'appli ouverte pendant l'envoi.").font(.caption).foregroundStyle(.secondary)
            } else {
                Button { Task { await app.send() } } label: { Label("Envoyer maintenant", systemImage: "paperplane.fill").font(.headline).foregroundStyle(.white).labelStyle(.titleAndIcon).frame(maxWidth: .infinity).padding(.vertical, 5) }
                    .buttonStyle(.borderedProminent).buttonBorderShape(.capsule).disabled(app.liens.allSatisfy(\.ancien))
            }
            if let e = app.error { Label(e, systemImage: "exclamationmark.triangle.fill").font(.footnote).foregroundStyle(.red) }
        }.padding(.vertical, 6)
    }
    private var frais: Bool { app.lastSent.map { Date().timeIntervalSince($0) < 86_400 } ?? false }
    private var titre: String { app.sending ? "Envoi en cours" : app.lastSent == nil ? "Prêt à envoyer" : frais ? "À jour" : "Envoi en retard" }
    private var icone: String { app.sending ? "arrow.up.circle.fill" : app.lastSent == nil ? "paperplane.circle.fill" : frais ? "checkmark.circle.fill" : "clock.badge.exclamationmark.fill" }
    private var couleur: Color { app.sending || app.lastSent == nil ? .monivie : frais ? .green : .orange }
    private var detail: String {
        if app.sending { return app.step }
        guard let d = app.lastSent else { return "Le premier envoi reprend tout l'historique : quelques minutes." }
        return "Dernier envoi " + d.formatted(.relative(presentation: .named))
    }
}

struct LienRow: View {
    @Environment(AppModel.self) private var app
    let lien: Lien
    var body: some View {
        HStack(spacing: 12) {
            Pastille(icon: lien.target.icon, color: lien.target.color)
            VStack(alignment: .leading, spacing: 1) {
                Text(lien.nom).lineLimit(1)
                Text(detail).font(.caption).foregroundStyle(lien.ancien ? .orange : .secondary).lineLimit(1)
            }
        }
    }
    private var detail: String {
        if lien.ancien { return "\(lien.target.appName) · liaison à refaire une fois" }
        // Relu quand un envoi se termine
        _ = app.lastSent
        let quand = lien.dernierEnvoi.map { $0.formatted(.relative(presentation: .named)) } ?? "pas encore d'envoi"
        return "\(lien.target.appName) · " + quand + (app.absents.contains(lien.id) ? " · introuvable" : "")
    }
}

/// Un appareil relié : ce qu'il reçoit, son calendrier (Mac), relier à nouveau, délier.
struct AppareilView: View {
    @Environment(AppModel.self) private var app
    let lien: Lien
    let relie: () -> Void, fini: () -> Void
    @State private var confirme = false

    var body: some View {
        List {
            if lien.ancien {
                Section {
                    Label("Liaison à refaire une fois", systemImage: "lock.trianglebadge.exclamationmark").foregroundStyle(.orange)
                    Text("Elle est maintenant mieux protégée. Mettez \(lien.target.appName) à jour sur Android (\(lien.target == .vie ? "1.11" : "1.5") ou plus récente), puis reliez à nouveau. Rien n'est perdu.").font(.subheadline).foregroundStyle(.secondary)
                }
            }
            Section {
                LabeledContent("Appli", value: lien.target.ou)
                LabeledContent("Dernier envoi", value: lien.dernierEnvoi.map { $0.formatted(date: .abbreviated, time: .shortened) } ?? "Aucun")
            } footer: { Text("Reçoit : " + lien.target.gets.prefix(1).lowercased() + lien.target.gets.dropFirst() + ".") }
            if lien.target == .mac {
                Section {
                    Toggle("Rendez-vous dans Calendrier", isOn: Binding(get: { app.agendaMac?.id == lien.id }, set: { app.regleAgenda(lien, $0) }))
                    if app.agendaMac?.id == lien.id, Agenda.ici.refuse {
                        Label("Accès refusé : Réglages › Apps › Moni-vie › Calendriers › « Accès complet ».", systemImage: "exclamationmark.triangle.fill").font(.footnote).foregroundStyle(.orange)
                    }
                } footer: {
                    Text("Les rendez-vous de ce Mac vont dans un calendrier « DomoTech » de l'\(appareil), avec leurs rappels. Changez-les sur le Mac : ici, ils seraient remplacés." + (app.macs.count > 1 ? " Un seul Mac à la fois remplit ce calendrier." : ""))
                }
            }
            if lien.target == .mac {
                Section {
                    LabeledContent("Demandes du Mac") {
                        switch Reveil.ici.etat(lien) {
                        case .connecte: Label("À portée", systemImage: "checkmark.circle.fill").foregroundStyle(.green)
                        case .attend: Text("Mac pas à portée")
                        case .coupe: Text("Bluetooth coupé").foregroundStyle(.orange)
                        case .refuse: Text("Bluetooth refusé").foregroundStyle(.orange)
                        case .indisponible: Text("Indisponible")
                        }
                    }
                } footer: {
                    switch Reveil.ici.etat(lien) {
                    case .connecte: Text("« Demander à l'iPhone » fonctionne, même quand Moni-vie est fermée.")
                    case .attend: Text("Ce Mac doit être allumé, avec DomoTech ouvert (2.2 ou plus récent) et le Bluetooth autorisé.")
                    case .coupe: Text("Rallumez-le dans Réglages › Bluetooth. Le bouton du Centre de contrôle le coupe pour les applis jusqu'au lendemain.")
                    case .refuse: Text("Réglages › Apps › Moni-vie › Bluetooth.")
                    case .indisponible: Text("")
                    }
                }
            }
            Section {
                Button("Relier à nouveau", action: relie)
                Button("Délier cet appareil", role: .destructive) { confirme = true }
            }
        }
        .listeLisible().navigationTitle(lien.nom).navigationBarTitleDisplayMode(.inline)
        .confirmationDialog("Délier « \(lien.nom) » ?", isPresented: $confirme, titleVisibility: .visible) {
            Button("Délier", role: .destructive) { app.unpair(lien); fini() }
        } message: { Text("L'\(appareil) ne lui enverra plus rien. Les données déjà reçues y restent.") }
    }
}

struct JournalView: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        List(app.envois) { e in
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Image(systemName: e.reussi ? "checkmark.circle.fill" : "clock.arrow.circlepath").foregroundStyle(e.reussi ? .green : .orange)
                VStack(alignment: .leading, spacing: 2) {
                    Text(e.date.formatted(.dateTime.weekday(.wide).hour().minute()) + ", " + e.raison.texte).font(.subheadline.weight(.medium))
                    Text(e.resultat).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .overlay { if app.envois.isEmpty { ContentUnavailableView("Aucun envoi", systemImage: "paperplane", description: Text("Les envois s'affichent ici, même ceux partis appli fermée.")) } }
        .listeLisible().navigationTitle("Historique").navigationBarTitleDisplayMode(.inline)
    }
}

struct AutoView: View {
    @Environment(AppModel.self) private var app
    @State private var pose = true
    var body: some View {
        @Bindable var app = app
        List {
            if UIApplication.shared.backgroundRefreshStatus != .available {
                Section { Label("« Actualiser en arrière-plan » est coupé pour Moni-vie : les envois automatiques seront rares. Réglages › Général › Actualiser en arrière-plan.", systemImage: "exclamationmark.triangle.fill").font(.subheadline).foregroundStyle(.orange) }
            }
            Section {
                Toggle("À l'ouverture de l'appli", isOn: $app.autoSend)
                Toggle("Quand l'\(appareil) est en charge", isOn: $app.nightSend)
            }
            Section {
                Toggle("Depuis le widget", isOn: $app.widgetEnvoie)
                if app.widgetEnvoie {
                    Picker("Au plus une fois", selection: $app.widgetMinutes) {
                        ForEach([(30, "toutes les 30 min"), (60, "par heure"), (120, "toutes les 2 h"), (240, "toutes les 4 h"), (720, "toutes les 12 h")], id: \.0) { Text($0.1).tag($0.0) }
                    }
                }
            } footer: {
                Text(pose ? "Le widget envoie de lui-même, sans ouvrir Moni-vie. iOS choisit le moment exact : plus l'écran d'accueil où il se trouve est regardé, plus il est ponctuel."
                     : "Ajoutez d'abord le widget : appui long sur l'écran d'accueil, Modifier, Ajouter un widget, Moni-vie.")
            }
            .onAppear { WidgetCenter.shared.getCurrentConfigurations { r in if case .success(let l) = r { let oui = !l.isEmpty; Task { @MainActor in pose = oui } } } }
            Section("Appli fermée") {
                Label("Après une séance, une nuit, une pesée ou un repas", systemImage: "figure.run")
                Label("Environ une fois par heure si vous marchez", systemImage: "figure.walk")
                Label("Quand un Mac le demande, par Bluetooth", systemImage: "desktopcomputer")
            }
            Section {
                Label("L'\(appareil) doit être déverrouillé : iOS ferme Santé à clé sinon.", systemImage: "lock.fill")
                Label("Ne fermez pas Moni-vie en la glissant vers le haut : plus rien ne partirait avant sa prochaine ouverture.", systemImage: "hand.raised.fill")
                Label("À heure fixe : dans l'app Raccourcis, une automatisation peut lancer « Envoyer ma santé ». Siri aussi.", systemImage: "clock.fill")
            } header: { Text("Bon à savoir") }.font(.subheadline)
        }
        .listeLisible().navigationTitle("Envois automatiques").navigationBarTitleDisplayMode(.inline)
    }
}

struct DonneesView: View {
    @Environment(AppModel.self) private var app
    var body: some View {
        @Bindable var app = app
        List {
            Section {
                ForEach([
                    ("figure.walk", "Activité", "Pas, distance, étages, dénivelé, exercice, heures debout, calories"),
                    ("bed.double.fill", "Sommeil", "Phases, troubles respiratoires"),
                    ("heart.fill", "Cœur", "Pouls, variabilité, récupération, oxygène, respiration, ECG, alertes"),
                    ("scalemass.fill", "Corps", "Poids, masse grasse, tour de taille, tension, glycémie, température"),
                    ("figure.walk.motion", "Marche", "Vitesse, longueur de pas, asymétrie, stabilité"),
                    ("fork.knife", "Repas", "Calories, protéines, glucides, lipides, fibres, eau, caféine, alcool (de vos applis de repas, si elles écrivent dans Santé)"),
                    ("sun.max.fill", "Bien-être", "Lumière du jour, bruit, pleine conscience, humeur"),
                    ("figure.run", "Séances", "Durée, distance, calories, pouls, puissance, foulée, tracé GPS (Mac et Moni-sport)"),
                ], id: \.1) { icon, titre, texte in
                    Label { VStack(alignment: .leading, spacing: 1) { Text(titre); Text(texte).font(.caption).foregroundStyle(.secondary) } } icon: { Image(systemName: icon) }
                }
            } footer: { Text("Seulement ce que vous autorisez dans Santé. Tout est chiffré avec une clé que seul l'appareil relié connaît.") }
            Section { Text("Ce que vous notez dans Bien-être ne part que vers le Mac, et seulement si vous l'activez dans cet onglet.").font(.subheadline).foregroundStyle(.secondary) }
            Section { Text("Les prises de sang restent sur cet \(appareil) : elles ne sont envoyées à aucun appareil.").font(.subheadline).foregroundStyle(.secondary) }
            Section {
                Toggle("Suivi du cycle menstruel", isOn: $app.cycle)
            } footer: { Text("Règles, ovulation, température basale. Santé demandera l'accès au prochain envoi.") }
        }
        .listeLisible().navigationTitle("Données envoyées").navigationBarTitleDisplayMode(.inline)
    }
}

struct PairSheet: View {
    let target: Target
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    @State private var finder: Finder

    init(target: Target) {
        self.target = target
        _finder = State(initialValue: Finder(target: target))
    }
    @State private var manual = ""
    @State private var pairer: Pairer?
    @State private var working = false
    @State private var error: String?

    var body: some View {
        NavigationStack {
            List {
                if let p = pairer {
                    Section {
                        VStack(spacing: 14) {
                            Text("Vérifiez que « \(p.androidName) » affiche le même code, puis confirmez sur \(target == .mac ? "le Mac" : "le téléphone Android").")
                                .font(.subheadline).multilineTextAlignment(.center).foregroundStyle(.secondary)
                            Text(spaced(p.code))
                                .font(.system(size: 48, weight: .bold, design: .rounded).monospacedDigit()).tracking(4)
                            ProgressView("En attente de la confirmation…").font(.footnote)
                        }
                        .frame(maxWidth: .infinity).padding(.vertical, 8)
                    }
                } else {
                    Section {
                        if finder.found.isEmpty {
                            HStack { ProgressView(); Text("  Recherche sur le Wi-Fi…").foregroundStyle(.secondary) }
                        }
                        ForEach(finder.found) { f in
                            Button { Task { await connect(endpoint: f.endpoint, service: f.name) } } label: {
                                HStack {
                                    Label(f.name, systemImage: target == .mac ? "desktopcomputer" : "iphone.gen3").foregroundStyle(Color.primary)
                                    Spacer(minLength: 8)
                                    if app.liens.contains(where: { $0.target == target && $0.pairing.service == f.name }) { Text("Déjà relié").font(.footnote).foregroundStyle(.secondary) }
                                }
                            }.disabled(working)
                        }
                    } header: { Text(target == .mac ? "Mac trouvés" : "Téléphones Android trouvés") } footer: {
                        Text(target.howTo + " Les deux sur le même Wi-Fi.")
                    }
                    Section("Ou par son adresse") {
                        TextField("Adresse affichée sur \(target == .mac ? "le Mac" : "Android") (ex. 192.168.1.20)", text: $manual)
                            .keyboardType(.numbersAndPunctuation).textInputAutocapitalization(.never).autocorrectionDisabled()
                        Button("Relier") {
                            let h = manual.trimmingCharacters(in: .whitespaces)
                            if let e = LocalHTTP.endpoint(host: h, port: target.port) { Task { await connect(endpoint: e, service: nil, typed: h) } }
                            else { error = "Adresse invalide." }
                        }
                            .disabled(manual.trimmingCharacters(in: .whitespaces).isEmpty || working)
                    }
                }
                if let error { Section { Text(error).font(.footnote).foregroundStyle(.red) } }
            }
            .navigationTitle("Relier \(target.appName)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Annuler") { dismiss() } } }
            .onAppear { finder.start() }
            .onDisappear { finder.stop() }
        }
    }

    private func connect(endpoint: NWEndpoint, service: String?, typed: String? = nil) async {
        working = true; error = nil
        defer { working = false }
        var p = Pairer(endpoint: endpoint, target: target)
        do {
            try await p.start(deviceName: UIDevice.current.name)
            pairer = p
            if try await p.waitForAcceptance() {
                // Adresse gardée pour aller plus vite ensuite (sinon : recherche par le nom sur le Wi-Fi)
                let resolved = await Finder.resolve(endpoint)
                let host = resolved ?? typed ?? ""
                app.paired(Pairing(key: p.key, host: host, port: p.port, name: p.androidName, service: service), target: target)
                app.pendingFirstSend = true
                dismiss()
            } else {
                pairer = nil
                error = "Jumelage refusé ou expiré. Recommencez, en vérifiant que les codes sont identiques."
            }
        } catch {
            pairer = nil
            self.error = error.localizedDescription
        }
    }
}

/// « 402359 » → « 402 359 ».
private func spaced(_ code: String) -> String { String(code.prefix(3)) + " " + String(code.suffix(3)) }
