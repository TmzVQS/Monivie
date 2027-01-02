import SwiftUI

/// Options : l'envoi vers les autres appareils, l'affichage, les rappels et la vie privée.
struct Options: View {
    @Environment(AppModel.self) private var app
    /// Écran de jumelage ouvert pour cette appli.
    @State private var pairing: Target?
    @State private var chemin = NavigationPath()
    private var m: Modele { .ici }

    var body: some View {
        NavigationStack(path: $chemin) {
            List {
                if app.anyPaired {
                    Section("Envoi") { StatutView() }
                    Section {
                        ForEach(app.liens) { l in NavigationLink(value: Page.appareil(l.id)) { LienRow(lien: l) } }
                        ajout
                        lien(.journal, "Historique des envois", "clock.arrow.circlepath", .blue, app.envois.first.map { $0.date.formatted(.relative(presentation: .named, unitsStyle: .abbreviated)) })
                        lien(.auto, "Envois automatiques", "arrow.triangle.2.circlepath", .green, UIApplication.shared.backgroundRefreshStatus != .available ? "À activer" : nil)
                        lien(.donnees, "Données envoyées", "heart.text.square.fill", .monivie, nil)
                    }
                } else { Section { lien(.relier, "Envoyer vers un autre appareil", "paperplane.fill", .monivie, nil) } footer: { Text("Facultatif : vers votre Mac ou votre Android, chiffré, par le Wi-Fi de la maison.") } }
                Section("Affichage") {
                    lien(.organiser, "Organiser les pages", "arrow.up.arrow.down", .indigo, Disposition.ici.changee ? "Personnalisé" : nil)
                    lien(.visuels, "Visuels", "paintbrush.fill", .purple, nil)
                }
                Section("Suivi") {
                    lien(.rappels, "Rappels", "bell.badge.fill", .red, nil)
                    lien(.traitements, "Traitements et médicaments", "pills.fill", Teinte.soins, nil)
                    lien(.montre, "Ma montre", "applewatch", .gray, m.montre.nom.s?.replacingOccurrences(of: "Apple Watch ", with: ""))
                }
                Section("Vie privée et données") { lien(.confidentialite, "Confidentialité", "hand.raised.fill", .blue, nil) }
                Section {
                    LabeledContent("Version", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
                    SwiftUI.Link("Code source sur GitHub", destination: URL(string: "https://github.com/TmzVQS/Monivie/tree/iOS")!)
                } header: { Text("À propos") } footer: { Text("Moni-vie n'est pas un dispositif médical et ne remplace pas un avis médical.") }
            }
            .listSectionSpacing(.compact).listeLisible()
            .navigationTitle("Options")
            .navigationDestination(for: Page.self) { p in
                switch p {
                case .appareil(let id): if let l = app.lien(id) { AppareilView(lien: l, relie: { pairing = l.target }, fini: { chemin = NavigationPath() }) } else { Color.clear.onAppear { chemin = NavigationPath() } }
                case .journal: JournalView()
                case .auto: AutoView()
                case .donnees: DonneesView()
                case .relier: RelierView { pairing = $0 }
                case .organiser: PageOrganise()
                case .visuels: PageVisuels()
                case .rappels: PageRappels()
                case .traitements: PageTraitements()
                case .montre: PageMontre()
                case .confidentialite: PageConfidentialite()
                }
            }
            .lieux()
            .refreshable { if app.anyPaired { await app.send() } }
            #if DEBUG
            // « -page auto » : ouvre cette page (captures d'écran)
            .onAppear {
                let a = ProcessInfo.processInfo.arguments
                guard chemin.isEmpty, let i = a.firstIndex(of: "-page"), i + 1 < a.count else { return }
                let l: [String: Page] = ["auto": .auto, "journal": .journal, "donnees": .donnees, "relier": .relier, "organiser": .organiser, "visuels": .visuels, "rappels": .rappels, "montre": .montre, "confidentialite": .confidentialite]
                if let p = l[a[i + 1]] { chemin.append(p) } else if let l = app.liens.first { chemin.append(Page.appareil(l.id)) }
            }
            #endif
        }
        // Premier envoi seulement une fois l'écran de jumelage refermé : sinon iOS ne peut pas afficher
        // la fenêtre d'autorisation de Santé (une fenêtre déjà en train de se fermer), et tout reste bloqué
        .sheet(item: $pairing, onDismiss: {
            if app.pendingFirstSend { app.pendingFirstSend = false; chemin = NavigationPath(); Task { await app.sendNew() } }
        }) { t in PairSheet(target: t) }
    }

    /// Autant de Mac qu'on veut ; un Moni-vie et un Moni-sport.
    private var ajout: some View {
        Menu {
            ForEach(Target.allCases.filter { t in t == .mac || !app.liens.contains { $0.target == t } }) { t in Button { pairing = t } label: { Label(t.ou, systemImage: t.icon) } }
        } label: {
            HStack(spacing: 12) { Image(systemName: "plus").font(.body.weight(.semibold)).frame(width: 30); Text("Ajouter un appareil"); Spacer(minLength: 0) }.contentShape(.rect)
        }
    }

    private func lien(_ p: Page, _ titre: String, _ icon: String, _ c: Color, _ detail: String?) -> some View {
        NavigationLink(value: p) {
            HStack(spacing: 12) {
                Pastille(icon: icon, color: c); Text(titre)
                Spacer(minLength: 8)
                if let detail { Text(detail).foregroundStyle(.secondary).lineLimit(1) }
            }
        }
    }
}

enum Page: Hashable { case appareil(String), journal, auto, donnees, relier, organiser, visuels, rappels, traitements, montre, confidentialite }

private struct RelierView: View {
    let choisit: (Target) -> Void
    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 6) {
                    Image(systemName: "paperplane.fill").font(.largeTitle).accessibilityHidden(true)
                    Text("Envoyer vers un autre appareil").font(.title2.bold())
                    Text("Votre santé peut aussi aller vers votre Mac ou votre Android, chiffrée, par le Wi-Fi de la maison. Elle ne passe pas par Internet.").font(.subheadline).opacity(0.92)
                }.foregroundStyle(.white).padding(.vertical, 8)
            }.listRowBackground(LinearGradient(colors: [.monivie, .monivieOrange], startPoint: .topLeading, endPoint: .bottomTrailing))
            Section("Relier un appareil") {
                ForEach(Target.allCases) { t in
                    Button { choisit(t) } label: {
                        HStack(spacing: 12) {
                            Pastille(icon: t.icon, color: t.color)
                            VStack(alignment: .leading, spacing: 2) { Text(t.ou).font(.body.weight(.medium)).foregroundStyle(Color.primary); Text(t.gets).font(.caption).foregroundStyle(Color.secondary) }
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Color.secondary.opacity(0.5))
                        }
                    }
                }
            }
        }.listeLisible().navigationTitle("Relier").navigationBarTitleDisplayMode(.inline)
    }
}

struct NotificationsRefusees: View {
    var body: some View {
        Carte(titre: "Notifications refusées", symbole: "bell.slash.fill", couleur: Teinte.attention) {
            Text("Aucun rappel ne peut s'afficher.").foregroundStyle(.secondary)
            Button("Ouvrir Réglages") { if let u = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(u) } }.buttonStyle(.bordered)
        }
    }
}

struct PageRappels: View {
    @AppStorage("rappelDiscret") private var discret = false
    @State private var refus = false
    @Environment(\.scenePhase) private var phase
    var body: some View {
        Defile {
            if refus {
                NotificationsRefusees()
            }
            Carte(titre: "Médicaments", symbole: "pills.fill", couleur: Teinte.soins) {
                Text("Chaque traitement a son interrupteur « Me rappeler ». Depuis la notification : « Pris », « Dans 15 min » ou « Sauter », même \(appareil) verrouillé.").font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                Toggle("Cacher le nom des médicaments", isOn: $discret).onChange(of: discret) { Rappels.ici.programme() }
                Text("La notification dit seulement « Un médicament à prendre ».").font(.caption).foregroundStyle(.secondary)
                NavigationLink(value: Lieu.traitements) { HStack { Text("Mes traitements"); Spacer(); Image(systemName: "chevron.right").imageScale(.small) }.contentShape(Rectangle()) }.buttonStyle(.plain).foregroundStyle(Teinte.soins)
            }
            CartePousse()
        }
        .navigationTitle("Rappels").navigationBarTitleDisplayMode(.inline)
        .task(id: phase) { refus = await Rappels.refuses() }
    }
}

struct PageConfidentialite: View {
    @Environment(AppModel.self) private var app
    @AppStorage("questionnaires") private var questionnaires = false
    @AppStorage("partageRessenti") private var partage = false
    @State private var demande: String?
    private var m: Modele { .ici }
    var body: some View {
        @Bindable var app = app
        @Bindable var base = BaseMedicaments.ici
        List {
            Section {
                Label("Vos données de santé, prises de sang et traitements sont chiffrés sur cet \(appareil).", systemImage: "lock.fill")
                Label("Les prises de sang et les traitements ne sont envoyés à aucun appareil.", systemImage: "nosign")
                Label("Internet ne sert qu'à télécharger la base publique des médicaments, toujours entière : ce que vous cherchez reste ici. Seuls les liens que vous ouvrez (notice, ANSM) vont sur leur site.", systemImage: "globe")
            }.font(.subheadline)
            if app.liens.contains(where: { $0.target == .mac }) { Section { Toggle("Envoyer mes ressentis à mon Mac", isOn: $partage) } footer: { Text("Coupé, le Mac efface sa copie au prochain envoi fait par l'appli.") } }
            Section { Toggle("Suivi du cycle menstruel", isOn: $app.cycle) } footer: { Text("Règles, ovulation, température basale. Santé demandera l'accès au prochain envoi.") }
            if #available(iOS 18.0, *) { Section { Toggle("Lire mes questionnaires de moral", isOn: $questionnaires) } footer: { Text("Les questionnaires d'anxiété et de dépression remplis dans Santé. Santé demandera l'accès à la prochaine lecture. Ils vont aussi sur votre Mac s'il est relié.") } }
            if base.installee { Section { Toggle("Actualiser la base des médicaments", isOn: $base.auto) } footer: { Text("Une fois par semaine au plus, en Wi-Fi, quand vous ouvrez les traitements. Ruptures et alertes restent ainsi à jour.") } }
            Section {
                Button("Relire toute l'app Santé…") { demande = "relire" }
                Button("Effacer mes traitements…", role: .destructive) { demande = "traitements" }.disabled(m.traitement.vide.b)
            } footer: { Text("Relire efface ce que Moni-vie a calculé et recommence depuis Santé. Vos ressentis, prises de sang et traitements restent.") }
        }
        .listeLisible().navigationTitle("Confidentialité").navigationBarTitleDisplayMode(.inline)
        .confirmationDialog(demande == "relire" ? "Relire toute l'app Santé ? Cela prend une minute ou deux." : "Effacer tous les traitements, leur historique et vos allergies ?", isPresented: Binding(get: { demande != nil }, set: { if !$0 { demande = nil } }), titleVisibility: .visible, presenting: demande) { d in
            if d == "relire" { Button("Relire") { Task { await m.recommence() } } }
            else { Button("Effacer", role: .destructive) { Task { await m.soigne("efface_tout", dit: "Traitements effacés.") } } }
        } message: { Text($0 == "relire" ? "Rien n'est effacé dans Santé." : "Ils n'existent nulle part ailleurs.") }
    }
}

/// Ce que la montre portée sait mesurer, et ce qui arrive vraiment.
struct PageMontre: View {
    private var m: Modele { .ici }
    var body: some View {
        let w = m.montre
        Defile(couleur: .gray) {
            if w.nul { Carte(titre: "Aucune montre pour l'instant", symbole: "applewatch.slash", couleur: .secondary) { Text("Dès que Santé contient des mesures d'une Apple Watch, son modèle et ce qu'elle mesure s'affichent ici.").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) } }
            else {
                Carte(titre: w.nom.t, symbole: "applewatch", couleur: .monivie, note: w.dernier.dt.map { "vue \(Jour.court($0))" }) {
                    Text(!w.connue.b ? "Moni-vie ne connaît pas encore ce modèle : elle se fie à ce qui arrive vraiment." : w.dense.b ? "Ce modèle mesure le cœur bien plus souvent que les précédents. Vos nuits ne sont comparées qu'à des nuits avec cette même montre." : "Vos nuits ne sont comparées qu'à des nuits avec cette même montre : changer de modèle ne passe pas pour un changement de santé.").font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                }
                TitreGroupe("Ce qu'elle mesure")
                ForEach(w.mesures.l, id: \.cle.t) { x in
                    if x.jours.i > 0 { NavigationLink(value: Lieu.mesure(x.cle.t)) { carte(x) }.buttonStyle(.carte).demie() } else { carte(x).demie() }
                }
                if w.historique.l.count > 1 {
                    Carte(titre: "Vos montres", symbole: "clock.arrow.circlepath", couleur: .secondary) { ForEach(Array(w.historique.l.enumerated()), id: \.offset) { _, h in LignePaire(nom: h.nom.t, valeur: h.depuis.dt.map { "depuis le \(Jour.ecrit($0, "d MMMM yyyy"))" } ?? "") } }
                }
                Text("La note « Readiness » calculée par la montre n'est pas partagée avec les autres applis. Celle de Moni-vie, « Récupération », est calculée à part et peut différer.").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
        }
        .navigationTitle("Ma montre").navigationBarTitleDisplayMode(.inline)
    }
    private func carte(_ x: J) -> some View {
        let n = x.jours.i, non = n == 0 && !x.sait.nul && !x.sait.b
        return Carte(titre: x.nom.t, symbole: n > 0 ? "checkmark.circle.fill" : non ? "minus.circle" : "questionmark.circle", couleur: n > 0 ? Teinte.bien : .secondary, note: n > 0 ? "\(n) jour\(n > 1 ? "s" : "") sur 30" : nil) {
            Text(x.texte.t).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
        }.contentShape(Rectangle())
    }
}
