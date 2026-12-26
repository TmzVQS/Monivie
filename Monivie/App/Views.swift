import SwiftUI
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
            HomeView()
                .environment(app)
                .tint(.monivie)
                .onChange(of: phase) { _, p in
                    if p == .active { Task { await app.sendIfDue() } }
                    if p == .background { TachesDeFond.prevoit() }
                }
                #if DEBUG
                // Versions de test : jumelage par argument, pour les essais au simulateur
                .task {
                    let args = ProcessInfo.processInfo.arguments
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
                        var p = Pairer(endpoint: LocalHTTP.endpoint(host: args[i + 1], port: target.port)!, target: target)
                        do {
                            try await p.start(deviceName: "iPhone (test)")
                            print("CODE-JUMELAGE \(p.code)")
                            if try await p.waitForAcceptance() {
                                app.paired(Pairing(key: p.key, host: args[i + 1], port: p.port, name: p.androidName, service: nil), target: target)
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
    var howTo: String { self == .mac ? "Sur le Mac : DomoTech › Relier › « Relier l'iPhone »." : "Sur le téléphone Android : \(appName) › Réglages › iPhone et Apple Watch › « Relier un iPhone »." }
}

extension Color {
    static let monivie = Color(red: 0.85, green: 0.20, blue: 0.23)
    static let monivieOrange = Color(red: 1.0, green: 0.54, blue: 0.30)
}

struct HomeView: View {
    @Environment(AppModel.self) private var app
    /// Écran de jumelage ouvert pour cette appli Android.
    @State private var pairing: Target?
    @State private var confirmUnpair: Target?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    hero
                    ForEach(Target.allCases) { t in targetCard(t) }
                    if app.anyPaired { sendCard }
                    whatCard
                    if app.anyPaired { settingsCard }
                }
                .padding(16)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Moni-vie")
            // Premier envoi seulement une fois l'écran de jumelage refermé : sinon iOS ne peut pas afficher
            // la fenêtre d'autorisation de Santé (une fenêtre déjà en train de se fermer), et tout reste bloqué
            .sheet(item: $pairing, onDismiss: {
                if app.pendingFirstSend { app.pendingFirstSend = false; Task { await app.send() } }
            }) { t in PairSheet(target: t) }
            .confirmationDialog("Délier \(confirmUnpair?.appName ?? "") ?", isPresented: Binding(get: { confirmUnpair != nil }, set: { if !$0 { confirmUnpair = nil } }),
                                titleVisibility: .visible, presenting: confirmUnpair) { t in
                Button("Délier", role: .destructive) { app.unpair(t) }
            } message: { t in Text("L'iPhone n'enverra plus rien à \(t.appName). Les données déjà reçues y restent.") }
        }
    }

    private var hero: some View {
        VStack(alignment: .leading, spacing: 8) {
            Image(systemName: "heart.text.square.fill").font(.system(size: 40)).foregroundStyle(.white)
            Text("Votre santé, chez vous").font(.title.bold()).foregroundStyle(.white)
            Text("Votre santé et vos entraînements Apple Watch vers DomoTech sur votre Mac, ou vers Moni-vie et Moni-sport sur Android, par le Wi-Fi de la maison. Rien ne passe par Internet.")
                .font(.subheadline).foregroundStyle(.white.opacity(0.92))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(20)
        .background(LinearGradient(colors: [.monivie, .monivieOrange], startPoint: .topLeading, endPoint: .bottomTrailing), in: .rect(cornerRadius: 24))
    }

    /// Un destinataire : à relier, ou reliée (avec ce qu'elle reçoit).
    private func targetCard(_ t: Target) -> some View {
        Card {
            HStack(spacing: 10) {
                Image(systemName: t.icon).foregroundStyle(t.color).font(.title3)
                VStack(alignment: .leading, spacing: 2) {
                    Text(t == .mac ? "DomoTech sur Mac" : "\(t.appName) sur Android").font(.headline)
                    Text(t.gets)
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
            if let p = app.pairings[t], app.outdated(t) {
                Label("Liaison à refaire une fois", systemImage: "lock.trianglebadge.exclamationmark").font(.subheadline).foregroundStyle(.orange)
                Text("La liaison avec « \(p.name) » est maintenant mieux protégée. Mettez \(t.appName) à jour sur Android (\(t == .vie ? "1.11" : "1.5") ou plus récente), puis reliez à nouveau. Rien n'est perdu ; en attendant, l'iPhone ne lui envoie plus rien.")
                    .font(.subheadline).foregroundStyle(.secondary)
                Button { pairing = t } label: { Label("Relier à nouveau", systemImage: "link").frame(maxWidth: .infinity).padding(.vertical, 6) }.buttonStyle(.borderedProminent).tint(t.color)
            } else if let p = app.pairings[t] {
                Label("Relié à « \(p.name) »", systemImage: "checkmark.circle.fill").font(.subheadline).foregroundStyle(.green)
                HStack {
                    Button("Relier à nouveau") { pairing = t }.font(.subheadline)
                    Spacer()
                    Button("Délier", role: .destructive) { confirmUnpair = t }.font(.subheadline)
                }
                if t == .mac {
                    @Bindable var app = app
                    Divider()
                    Toggle("Rendez-vous dans le calendrier", isOn: $app.agenda)
                    Text(app.agenda && Agenda.ici.refuse ? "Moni-vie n'a pas accès au calendrier : Réglages › Apps › Moni-vie › Calendriers › « Accès complet »."
                         : "Les rendez-vous de DomoTech arrivent dans un calendrier « DomoTech » de l'app Calendrier, avec leurs rappels. Changez-les sur le Mac : ici, ils seraient remplacés.")
                        .font(.caption).foregroundStyle(app.agenda && Agenda.ici.refuse ? Color.orange : .secondary)
                }
            } else {
                Text(t.howTo + " Puis touchez « Relier » ici : les deux écrans afficheront le même code.")
                    .font(.subheadline).foregroundStyle(.secondary)
                Button { pairing = t } label: {
                    Label("Relier \(t.appName)", systemImage: "link").frame(maxWidth: .infinity).padding(.vertical, 6)
                }.buttonStyle(.borderedProminent).tint(t.color)
            }
        }
    }

    private var sendCard: some View {
        Card {
            HStack {
                Image(systemName: "iphone.and.arrow.forward").foregroundStyle(Color.monivie)
                Text("Envoi").font(.headline)
            }
            if let d = app.lastSent {
                Text("Dernier envoi \(d.formatted(.relative(presentation: .named)))" + (app.lastSummary.isEmpty ? "" : " : \(app.lastSummary)."))
                    .font(.subheadline).foregroundStyle(.secondary)
            } else {
                Text("Pas encore d'envoi. Le premier reprend tout l'historique de Santé : comptez quelques minutes.")
                    .font(.subheadline).foregroundStyle(.secondary)
            }
            if app.sending {
                ProgressView(value: app.progress).tint(.monivie)
                Text(app.step).font(.footnote).foregroundStyle(.secondary)
                Text("Gardez l'appli ouverte pendant l'envoi.").font(.caption).foregroundStyle(.secondary)
            } else {
                Button { Task { await app.send() } } label: {
                    Label("Envoyer maintenant", systemImage: "paperplane.fill").frame(maxWidth: .infinity).padding(.vertical, 6)
                }.buttonStyle(.borderedProminent)
            }
            if let e = app.error { Text(e).font(.footnote).foregroundStyle(.red) }
            if !app.envois.isEmpty {
                Divider()
                DisclosureGroup("Derniers envois") {
                    ForEach(app.envois.prefix(12)) { e in
                        HStack(alignment: .firstTextBaseline, spacing: 8) {
                            Image(systemName: e.reussi ? "checkmark.circle.fill" : "clock.arrow.circlepath").foregroundStyle(e.reussi ? .green : .orange)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(e.date.formatted(.dateTime.weekday(.wide).hour().minute()) + ", " + e.raison.texte).font(.footnote.weight(.medium))
                                Text(e.resultat).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer(minLength: 0)
                        }.padding(.top, 8)
                    }
                }.font(.subheadline)
            }
        }
    }

    private var whatCard: some View {
        Card {
            Text("Ce qui est envoyé").font(.headline)
            ForEach([
                ("figure.walk", "Pas, distance, étages, dénivelé, minutes d'exercice et debout, calories"),
                ("bed.double.fill", "Sommeil et ses phases, troubles respiratoires"),
                ("heart.fill", "Pouls, au repos et en marchant, récupération, VFC, oxygène, respiration, ECG, alertes cardiaques, fibrillation"),
                ("scalemass.fill", "Poids, masse grasse, tour de taille, tension, glycémie, température"),
                ("figure.walk.motion", "Marche : vitesse, longueur de pas, asymétrie, stabilité, escaliers"),
                ("fork.knife", "Alimentation, eau, caféine, sodium, alcool"),
                ("sun.max.fill", "Lumière du jour, bruit, pleine conscience, humeur"),
                ("figure.run", "Entraînements : sport, durée, distance, calories, pouls, puissance, foulée ; le tracé GPS à DomoTech et à Moni-sport"),
            ], id: \.1) { icon, text in
                Label(text, systemImage: icon).font(.subheadline)
            }
            Text("Seulement ce que vous autorisez dans Santé. Tout est chiffré avec une clé créée au jumelage, que seul l'appareil relié connaît.")
                .font(.caption).foregroundStyle(.secondary)
        }
    }

    private var settingsCard: some View {
        @Bindable var app = app
        return Card {
            Text("Envois automatiques").font(.headline)
            Text("Appli fermée, l'iPhone envoie tout seul : après un entraînement, une nuit ou une pesée, environ une fois par heure quand vous marchez, et quand vous le demandez depuis DomoTech sur le Mac (Bluetooth activé). Il doit être déverrouillé : iOS ferme Santé à clé sinon. Sur Android, activez « Toujours prêt ».").font(.caption).foregroundStyle(.secondary)
            if UIApplication.shared.backgroundRefreshStatus != .available {
                Label("« Actualiser en arrière-plan » est coupé pour Moni-vie : les envois automatiques seront rares. Réglages › Général › Actualiser en arrière-plan.", systemImage: "exclamationmark.triangle.fill").font(.caption).foregroundStyle(.orange)
            }
            Text("Ne fermez pas Moni-vie en la faisant glisser vers le haut : iOS arrête alors tous ses envois jusqu'à la prochaine ouverture.").font(.caption).foregroundStyle(.secondary)
            Divider()
            Toggle("Envoyer à l'ouverture de l'appli", isOn: $app.autoSend)
            Divider()
            Toggle("Envoyer aussi en charge", isOn: $app.nightSend)
            Text("Une fois de plus quand l'iPhone est branché et sur le Wi-Fi : aucun effet sur la batterie.").font(.caption).foregroundStyle(.secondary)
            Divider()
            Text("À heure fixe").font(.subheadline.weight(.medium))
            Text("Dans l'app Raccourcis, une automatisation (« Heure de la journée », « Arrivée »…) peut lancer « Envoyer ma santé ». Dites aussi à Siri : « Envoyer ma santé avec Moni-vie ».").font(.caption).foregroundStyle(.secondary)
            Divider()
            Toggle("Suivi du cycle menstruel", isOn: $app.cycle)
            Text("Règles, ovulation, température basale. Santé vous demandera l'accès au prochain envoi.").font(.caption).foregroundStyle(.secondary)
            Divider()
        }
    }
}

struct Card<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 10) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 20))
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
                                Label(f.name, systemImage: target == .mac ? "desktopcomputer" : "iphone.gen3").foregroundStyle(.primary)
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
