import SwiftUI
import UIKit
import UserNotifications

/// Quoi faire aujourd'hui, la semaine, et de quoi être poussé à bouger.
struct PageBouger: View {
    var body: some View {
        let r = Modele.ici.soin
        Defile(couleur: Teinte.bouge) {
            CarteJournee(j: r.journee)
            if !r.objectif.nul { CarteObjectif(o: r.objectif).demie() }
            CarteBilanSemaine(s: r.semaine).demie()
            if !r.calmes.nul { CarteCalmes(c: r.calmes).demie() }
            CartePousse().demie()
            Text(mentionConseils).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }.navigationTitle("Bouger")
    }
}

/// Onglet Bien-être : ce que la personne note quand elle veut, et ce que ses mesures disent de ses bons jours.
struct BienEtre: View {
    @AppStorage("partageRessenti") private var partage = false
    @Environment(AppModel.self) private var app
    @State private var efface = false
    var body: some View {
        let b = Modele.ici.soin.bien
        Defile(couleur: Teinte.calme) {
            if let t = b.soutien.s { CarteSoutien(texte: t) }
            CarteRessenti().demie()
            CarteRespire(pourquoi: b.respire.s).demie()
            if !(b.aujourdhui.l + b.avant.l).isEmpty { CarteMoments(b: b).demie() }
            TitreGroupe("Ce qui vous réussit")
            ExpliqueLiens(b: b)
            if b.reussit.l.isEmpty { Carte { Label("Rien d'assez net pour l'instant. Il faut au moins 40 jours avec les deux mesures, et un lien qui ne puisse pas être dû au hasard.", systemImage: "point.3.connected.trianglepath.dotted").foregroundStyle(.secondary) } }
            else { ForEach(b.reussit.l, id: \.titre.t) { CarteLien(l: $0).demie() } }
            if !b.pese.l.isEmpty { TitreGroupe("Ce qui vous pèse"); ForEach(b.pese.l, id: \.titre.t) { CarteLien(l: $0).demie() } }
            TitreGroupe("Vie privée")
            Carte {
                Text("Ce que vous notez est chiffré sur cet \(appareil). Santé, le widget et les applis Android ne le reçoivent jamais.").font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                if app.liens.contains(where: { $0.target == .mac }) {
                    Toggle("L'envoyer aussi à mon Mac", isOn: $partage)
                    Text(partage ? "Vos moments et vos notes partent, chiffrés, au prochain envoi fait par l'appli." : "Coupé : le Mac efface sa copie au prochain envoi fait par l'appli.").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                }
                if !(b.aujourdhui.l + b.avant.l).isEmpty || b.notes.i > 0 { Button("Effacer tout ce que j'ai noté…", role: .destructive) { efface = true } }
            }
        }
        .navigationTitle("Bien-être")
        .refreshable { await Modele.ici.actualise(force: true) }
        .confirmationDialog("Effacer tous vos moments notés ? Ils n'existent nulle part ailleurs.", isPresented: $efface, titleVisibility: .visible) {
            Button("Tout effacer", role: .destructive) { Task { await Modele.ici.fait("ressenti.efface", dit: "Tout est effacé.") } }
        }
    }
}

/// Un rappel par jour, à l'heure choisie, avec le conseil du jour. Rien si la dernière mise à jour dit repos ou déjà fait.
enum Pousse {
    private static let d = UserDefaults.standard
    static var actif: Bool { d.bool(forKey: "pousse") }
    static var minute: Int { d.object(forKey: "pousseMinute") as? Int ?? 17 * 60 + 30 }

    struct Rappel: Equatable { let quand: Date, titre, texte: String }

    /// Ce qui est prévu : aujourd'hui avec le vrai conseil ; les jours suivants sans chiffre, car ils auront changé.
    static func prevus(_ soin: J, maintenant: Date, minute: Int) -> [Rappel] {
        let cal = Jour.cal, auj = cal.startOfDay(for: maintenant), j = soin.journee
        return (0..<4).compactMap { i in
            guard let jour = cal.date(byAdding: .day, value: i, to: auj), let t = cal.date(bySettingHour: minute / 60, minute: minute % 60, second: 0, of: jour), t > maintenant.addingTimeInterval(60) else { return nil }
            if cal.component(.weekday, from: jour) == 1 { return Rappel(quand: t, titre: "Votre bilan du dimanche", texte: "Ce qui a bougé cette semaine, et un petit objectif à choisir pour la suite.") }
            guard i == 0 else { return Rappel(quand: t, titre: "Un moment pour bouger ?", texte: "Ouvrez Moni-vie pour voir le conseil du jour.") }
            guard !j.nul, !j.fini.b, j.niveau.i > 0, j.prudence.nul, j.semaine.part.n < 1 else { return nil }
            return Rappel(quand: t, titre: j.titre.t, texte: j.semaine.texte.s ?? j.conseil.t)
        }
    }

    private static let noms = (0..<4).map { "bouger-\($0)" }
    static func prevoit(_ soin: J) {
        let c = UNUserNotificationCenter.current()
        c.removePendingNotificationRequests(withIdentifiers: noms)
        guard actif else { return }
        for (nom, r) in zip(noms, prevus(soin, maintenant: Date(), minute: minute)) {
            let n = UNMutableNotificationContent()
            n.title = r.titre; n.body = r.texte; n.sound = .default
            c.add(UNNotificationRequest(identifier: nom, content: n, trigger: UNCalendarNotificationTrigger(dateMatching: Jour.cal.dateComponents([.year, .month, .day, .hour, .minute], from: r.quand), repeats: false)))
        }
    }
}

struct CartePousse: View {
    @AppStorage("pousse") private var actif = false
    @AppStorage("pousseMinute") private var minute = 17 * 60 + 30
    @State private var refuse = false
    var body: some View {
        Carte(titre: "Me pousser à bouger", symbole: "bell.badge.fill", couleur: Teinte.bouge) {
            Toggle("Un rappel par jour", isOn: Binding(get: { actif }, set: { v in
                guard v else { actif = false; Pousse.prevoit(Modele.ici.soin); return }
                Task {
                    let ok = (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])) ?? false
                    actif = ok; refuse = !ok
                    Pousse.prevoit(Modele.ici.soin)
                }
            }))
            if actif {
                DatePicker("À", selection: Binding(get: { Jour.cal.date(bySettingHour: minute / 60, minute: minute % 60, second: 0, of: Date()) ?? Date() }, set: { let c = Jour.cal.dateComponents([.hour, .minute], from: $0); minute = (c.hour ?? 17) * 60 + (c.minute ?? 30); Pousse.prevoit(Modele.ici.soin) }), displayedComponents: .hourAndMinute)
            }
            if refuse { Label("Les notifications sont refusées : Réglages › Apps › Moni-vie › Notifications.", systemImage: "exclamationmark.triangle.fill").font(.subheadline).foregroundStyle(Teinte.attention).fixedSize(horizontal: false, vertical: true) }
            Text("Rien si, à la dernière mise à jour, votre journée était déjà faite ou plutôt au repos. Le dimanche, il annonce votre bilan. Sans ouvrir Moni-vie, les rappels s'arrêtent au bout de quelques jours.").font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
    }
}

extension View {
    /// L'écran reste allumé pendant la respiration guidée.
    func ecranAllume(_ oui: Bool) -> some View {
        onChange(of: oui, initial: true) { _, v in UIApplication.shared.isIdleTimerDisabled = v }.onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
    }
}
