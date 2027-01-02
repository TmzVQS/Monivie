import HealthKit
import SwiftUI

extension Teinte { static let soins = deux(0x0b7f74, 0x3fd0bf) }

/// Un traitement en cours de saisie.
struct Brouillon {
    struct Prise: Identifiable, Equatable { let id = UUID(); var minute: Int, qte: Double }
    enum Rythme: Hashable { case jours, semaine, tousLes, besoin }
    var id = "", nom = "", cis = "", substances: [String] = [], unite = "comprimé"
    var rythme = Rythme.jours, prises = [Prise(minute: 8 * 60, qte: 1)], semaine = 127, tousLes = 2
    var maxJour = 0, ecart = 0
    var debut = Jour.aujourdhui, fin: Date?, ordonnance: Date?
    var stock: Double?, parBoite = 0
    var pour = "", medecin = "", notes = "", rappel = true

    init(nom: String = "") { self.nom = nom }
    /// Depuis une fiche de la base.
    init(medicament m: J) { prend(m) }
    mutating func prend(_ m: J) {
        nom = m.nom.t; cis = m.cis.t; substances = m.substances.textes; unite = m.unite.s ?? "comprimé"
        let boite = m.boite.par.d ?? (m.boites.l.count == 1 ? m.boites.l[0].par.d : nil)
        parBoite = Int(boite ?? 0)
        if let b = boite { if !m.boite.nul, stock == nil { stock = b } }
    }
    init(_ t: J) {
        id = t.id.t; nom = t.nom.t; cis = t.cis.t; substances = t.substances.textes; unite = t.unite.t
        prises = t.prises.l.map { Prise(minute: $0.minute.i, qte: $0.qte.n) }
        semaine = t.semaine.i; tousLes = max(2, t.tous_les.i)
        rythme = t.besoin.b ? .besoin : t.tous_les.i > 1 ? .tousLes : t.semaine.i & 127 == 127 || t.tous_les.i == 1 ? .jours : .semaine
        maxJour = t.max_jour.i; ecart = t.ecart.i; debut = t.debut.dt ?? Jour.aujourdhui; fin = t.fin.dt; ordonnance = t.ordonnance.dt
        stock = t.stock.d; parBoite = t.par_boite.i; pour = t.pour.t; medecin = t.medecin.t; notes = t.notes.t; rappel = t.rappel.b
    }
    var dico: [String: Any] {
        var a: [String: Any] = ["id": id, "nom": nom, "cis": cis, "substances": substances, "unite": unite, "prises": prises.map { ["minute": $0.minute, "qte": $0.qte] as [String: Any] }, "semaine": rythme == .semaine ? semaine : 127, "tous_les": rythme == .tousLes ? tousLes : 0,
            "besoin": rythme == .besoin, "max_jour": maxJour, "ecart": ecart, "debut": Jour.texte(debut), "par_boite": parBoite, "pour": pour, "medecin": medecin, "notes": notes, "rappel": rappel]
        if let fin { a["fin"] = Jour.texte(fin) }
        if let ordonnance { a["ordonnance"] = Jour.texte(ordonnance) }
        if let stock { a["stock"] = stock }
        return a
    }
}

// ---------- Ce qu'il y a à prendre ----------

/// Les prises du jour, à cocher d'un geste. Sur Aujourd'hui et en haut des traitements.
struct CartePrises: View {
    var lien = false
    private var m: Modele { .ici }
    @State private var demande: (id: String, texte: String)?
    @State private var occupe = false
    @Environment(\.dynamicTypeSize) private var taille
    var body: some View {
        let t = m.traitement, l = t.prises.l, restent = t.restent.i
        Carte(titre: "Mes prises", symbole: "pills.fill", couleur: Teinte.soins, note: restent > 0 ? "\(restent) à prendre" : l.isEmpty ? nil : l.contains { $0.etat.t == "avenir" } ? "à jour" : "tout est noté") {
            if l.isEmpty, t.besoin.l.isEmpty { Text("Rien de prévu aujourd'hui.").foregroundStyle(.secondary) }
            ForEach(Array(l.enumerated()), id: \.offset) { i, p in if i > 0 { Divider() }; ligne(p) }
            if !t.besoin.l.isEmpty {
                if !l.isEmpty { Divider() }
                ForEach(t.besoin.l, id: \.id.t) { b in
                    (taille.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8)) : AnyLayout(HStackLayout(spacing: 12))) {
                        VStack(alignment: .leading, spacing: 1) {
                            Text(b.nom.t).fontWeight(.medium)
                            Text(detail(b)).font(.caption).foregroundStyle(b.atteint.b || !b.des.nul ? Teinte.attention : .secondary).fixedSize(horizontal: false, vertical: true)
                        }
                        if !taille.isAccessibilitySize { Spacer(minLength: 8) }
                        Button("J'en prends") { prend(b.id.t, false) }.buttonStyle(.bordered).buttonBorderShape(.capsule).tint(Teinte.soins).accessibilityLabel("J'en prends : \(b.nom.t)")
                    }
                }
            }
            ForEach(Array(t.alertes.l.enumerated()), id: \.offset) { _, a in Label { Text(a.texte.t).fixedSize(horizontal: false, vertical: true) } icon: { Image(systemName: a.genre.t == "stock" ? "shippingbox.fill" : "signature").foregroundStyle((a.niveau.i > 1 ? Teinte.mal : Teinte.attention).vif) }.font(.subheadline) }
            if l.contains(where: { $0.etat.t == "retard" }) { Text("En retard : ne doublez jamais une dose pour rattraper. La notice dit quoi faire ; sinon, demandez à votre pharmacien.").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
            if lien { NavigationLink(value: Lieu.traitements) { HStack { Text("Mes traitements"); Spacer(); Image(systemName: "chevron.right").imageScale(.small).foregroundStyle(.tertiary) }.font(.subheadline.weight(.medium)).contentShape(Rectangle()) }.buttonStyle(.plain).foregroundStyle(Teinte.soins) }
        }
        // À l'écran, « à venir » devient « à prendre » sans rien toucher
        .task { while !Task.isCancelled { try? await Task.sleep(for: .seconds(60)); if !Task.isCancelled { await m.suitTraitements(programme: false) } } }
        .alert("Prendre quand même ?", isPresented: Binding(get: { demande != nil }, set: { if !$0 { demande = nil } }), presenting: demande) { d in
            Button("Noter la prise") { prend(d.id, true) }
            Button("Annuler", role: .cancel) {}
        } message: { Text($0.texte + " Au-delà, demandez à un pharmacien ou un médecin.") }
    }

    private func detail(_ b: J) -> String {
        var l = [b.qte.t]
        if b.nombre.i > 0 || b.max.i > 0 { l.append(b.max.i > 0 ? "\(b.nombre.i) sur \(b.max.i) aujourd'hui" : "\(b.nombre.i) fois aujourd'hui") }
        if let d = b.des.dt { l.append("pas avant \(Jour.ecrit(d, "HH:mm"))") } else if let d = b.dernier.dt { l.append("dernière \(Jour.court(d)) à \(Jour.ecrit(d, "HH:mm"))") }
        return l.joined(separator: " · ")
    }
    private func prend(_ id: String, _ force: Bool) {
        // Un double appui ne compte pas deux prises
        guard !occupe else { return }
        occupe = true
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        Task { defer { occupe = false }; if let r = await m.soigne("prend", ["id": id, "force": force]), let d = r.demande.s { demande = (id, d) } }
    }
    private func note(_ p: J, _ saute: Bool) { Task { await m.soigne("note", ["id": p.id.t, "jour": p.jour.t, "minute": p.minute.i, "saute": saute]) } }

    private func ligne(_ p: J) -> some View {
        let fait = ["pris", "saute"].contains(p.etat.t)
        return HStack(spacing: 12) {
            Button { if fait { Task { await m.soigne("annule", ["id": p.id.t, "jour": p.jour.t, "minute": p.minute.i]) } } else { UIImpactFeedbackGenerator(style: .light).impactOccurred(); note(p, false) } } label: {
                Image(systemName: p.etat.t == "pris" ? "checkmark.circle.fill" : p.etat.t == "saute" ? "forward.end.circle.fill" : "circle").font(.title).foregroundStyle((p.etat.t == "pris" ? Teinte.bien : p.etat.t == "retard" ? Teinte.attention : .secondary).vif).frame(width: 44, height: 44).contentShape(Rectangle())
            }.buttonStyle(.plain).accessibilityLabel(fait ? "Annuler la note de \(p.nom.t)" : "Noter \(p.nom.t) comme pris").padding(-4)
            VStack(alignment: .leading, spacing: 1) {
                Text(p.nom.t).fontWeight(.medium).strikethrough(p.etat.t == "saute").fixedSize(horizontal: false, vertical: true)
                Text("\(p.hier.b ? "Hier, " : "")\(p.heure.t) · \(p.qte.t)" + (p.pour.t.isEmpty ? "" : " · \(p.pour.t)")).font(.caption).foregroundStyle(.secondary)
            }
            Spacer(minLength: 6)
            switch p.etat.t {
            case "pris": Text(p["t"].dt.map { "pris à \(Jour.ecrit($0, "HH:mm"))" } ?? "pris").font(.caption).foregroundStyle(Teinte.bien)
            case "saute": Text("sauté").font(.caption).foregroundStyle(.secondary)
            default:
                if p.etat.t == "retard" { Text("en retard").font(.caption.weight(.semibold)).foregroundStyle(Teinte.attention) }
                Menu { Button("Pris", systemImage: "checkmark") { note(p, false) }; Button("Sauter cette prise", systemImage: "forward.end") { note(p, true) } } label: { Image(systemName: "ellipsis").frame(width: 32, height: 36).contentShape(Rectangle()) }.accessibilityLabel("Autres choix pour \(p.nom.t)")
            }
        }
    }
}

/// « Ça va mieux ? » deux semaines après un début ou un changement de dose.
struct CarteAvis: View {
    let a: J
    @Environment(\.dynamicTypeSize) private var taille
    var body: some View {
        Carte(titre: "Depuis \(a.nom.t), ça va mieux ?", symbole: "questionmark.bubble.fill", couleur: Teinte.soins, note: a.jour.dt.map(Jour.court)) {
            Text(a.texte.t).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            (taille.isAccessibilitySize ? AnyLayout(VStackLayout(spacing: 8)) : AnyLayout(HStackLayout(spacing: 8))) { ForEach([(1, "Mieux"), (0, "Pareil"), (-1, "Moins bien")], id: \.0) { v, t in Button { repond(v) } label: { Text(t).lineLimit(1).minimumScaleFactor(0.7).frame(maxWidth: .infinity) }.buttonStyle(.bordered).tint(Teinte.soins) } }
        }
    }
    private func repond(_ v: Int) { Task { await Modele.ici.soigne("avis", ["rang": a.rang.i, "avis": v], dit: v < 0 ? "Noté. Parlez-en à votre médecin : n'arrêtez pas seul un traitement." : "Noté.") } }
}

// ---------- Page ----------

struct PageTraitements: View {
    private var m: Modele { .ici }
    @State private var saisie: Saisie?
    @State private var allergies = false
    @State private var sante = false
    @State private var refus = false
    @Environment(\.scenePhase) private var phase
    private struct Saisie: Identifiable { let id = UUID(); var b: Brouillon }

    var body: some View {
        let t = m.traitement
        Defile(couleur: Teinte.soins) {
            if t.vide.b {
                Carte(titre: "Suivre un traitement", symbole: "pills.fill", couleur: Teinte.soins) {
                    Text("Ajoutez un médicament : Moni-vie vous rappelle les prises, compte ce qu'il reste dans la boîte et garde l'historique. Tout est chiffré sur cet \(appareil), et n'est envoyé à aucun appareil.").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                    Button { saisie = Saisie(b: Brouillon()) } label: { Label("Ajouter un médicament", systemImage: "plus").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 4) }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).tint(Teinte.soins)
                }
            } else {
                if refus, t.actifs.l.contains(where: { $0.rappel.b && !$0.besoin.b }) { NotificationsRefusees() }
                CartePrises()
                if !t.avis.nul { CarteAvis(a: t.avis) }
                if !t.actifs.l.isEmpty { TitreGroupe("En cours"); ForEach(t.actifs.l, id: \.id.t) { x in lien(x) } }
            }
            TitreGroupe("Vérifier")
            NavigationLink(value: Lieu.medicaments) { Entree(titre: "Chercher un médicament", texte: "Notice, substance, ruptures, alertes, équivalents", symbole: "magnifyingglass", couleur: Teinte.soins) }.buttonStyle(.carte).demie()
            Button { allergies = true } label: { Entree(titre: "Mes allergies", texte: t.allergies.l.isEmpty ? "Notez-les : Moni-vie vous prévient si un médicament en contient" : t.allergies.textes.joined(separator: ", "), symbole: "allergens.fill", couleur: Teinte.attention) }.buttonStyle(.carte).demie()
            if !t.finis.l.isEmpty { TitreGroupe("Terminés"); ForEach(t.finis.l, id: \.id.t) { x in lien(x) } }
            if !t.changements.l.isEmpty {
                Carte(titre: "Ce qui a changé", symbole: "clock.arrow.circlepath", couleur: .secondary) {
                    ForEach(Array(t.changements.l.prefix(8).enumerated()), id: \.offset) { _, c in
                        VStack(alignment: .leading, spacing: 1) {
                            Text(c.nom.t).fontWeight(.medium) + Text(c.avis.d.map { $0 > 0 ? " · mieux depuis" : $0 < 0 ? " · moins bien depuis" : " · pareil depuis" } ?? "").foregroundStyle(.secondary)
                            Text([c.jour.dt.map { Jour.court($0).maj } ?? "", c.texte.t].joined(separator: " : ")).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
            }
            Text(mentionMedicaments + " Ne changez et n'arrêtez jamais seul un traitement prescrit.").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
        .navigationTitle("Traitements")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    Button("Ajouter un médicament", systemImage: "plus") { saisie = Saisie(b: Brouillon()) }
                    if #available(iOS 26, *) { Button("Reprendre de l'app Santé", systemImage: "heart.text.square") { sante = true } }
                    if !t.vide.b { ShareLink(item: m.listeTraitements) { Label("Partager ma liste", systemImage: "square.and.arrow.up") } }
                } label: { Image(systemName: "plus") }.accessibilityLabel("Ajouter ou partager")
            }
        }
        .sheet(item: $saisie) { s in EditeTraitement(b: s.b) }
        .sheet(isPresented: $allergies) { EditeAllergies(l: t.allergies.textes) }
        .sheet(isPresented: $sante) { if #available(iOS 26, *) { ImportSante { n in sante = false; saisie = Saisie(b: Brouillon(nom: n)) } } }
        .task(id: phase) { refus = await Rappels.refuses() }
        .task { await m.suitTraitements(); await BaseMedicaments.ici.actualise() }
    }

    private func lien(_ x: J) -> some View { NavigationLink(value: Lieu.traitement(x.id.t)) { CarteTraitement(t: x) }.buttonStyle(.carte).demie() }
}

/// Une ligne qui ouvre une page.
struct Entree: View {
    let titre, texte, symbole: String
    let couleur: Color
    var signal: String?
    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: symbole).foregroundStyle(couleur.vif).frame(width: 30)
            VStack(alignment: .leading, spacing: 1) { Text(titre).font(.headline); Text(texte).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }.multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            if let signal { Text(signal).font(.caption.weight(.semibold)).foregroundStyle(Teinte.attention) }
            Image(systemName: "chevron.right").foregroundStyle(.tertiary)
        }.padding(16).fondCarte().contentShape(Rectangle())
    }
}

private struct CarteTraitement: View {
    let t: J
    var body: some View {
        Carte(titre: t.nom.t, symbole: t.besoin.b ? "pills.circle" : "pills.fill", couleur: t.fini.b ? .secondary : Teinte.soins) {
            Text(t.horaire.t).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true).multilineTextAlignment(.leading)
            if !t.observance.jours.l.isEmpty { Semaines(l: t.observance.jours.l) }
            if let r = t.resteTexte.s, !t.fini.b { Label("Il reste \(r)", systemImage: "shippingbox").font(.caption).foregroundStyle(t.alertes.l.isEmpty ? Color.secondary : Teinte.attention) }
        }.contentShape(Rectangle())
    }
}

/// 30 jours : un trait plein par jour tout pris, à moitié s'il en manque.
private struct Semaines: View {
    let l: [J]
    var body: some View {
        let complets = l.filter { $0.pris.i >= $0.prevus.i }.count
        VStack(alignment: .leading, spacing: 5) {
            HStack(alignment: .bottom, spacing: 3) {
                ForEach(Array(l.enumerated()), id: \.offset) { _, j in
                    let p = j.pris.n / max(1, j.prevus.n)
                    ZStack(alignment: .bottom) { RoundedRectangle(cornerRadius: 2).fill(Teinte.piste); RoundedRectangle(cornerRadius: 2).fill((p >= 1 ? Teinte.bien : Teinte.attention).relief).frame(height: 22 * p) }.frame(maxWidth: 10).frame(height: 22)
                }
            }
            Text("Tout noté \(complets) jour\(complets > 1 ? "s" : "") sur \(l.count)").font(.caption).foregroundStyle(.secondary)
        }.accessibilityElement(children: .ignore).accessibilityLabel("Tout noté \(complets) jours sur \(l.count)")
    }
}

/// Un traitement : ce qui est prévu, ce qui a été pris, la boîte, et les changements.
struct PageTraitement: View {
    let id: String
    private var m: Modele { .ici }
    @Environment(\.dismiss) private var ferme
    @State private var edite = false
    @State private var confirme: String?
    @State private var compte = false
    @State private var nombreStock = ""
    @State private var v: [J] = []
    private var t: J { (m.traitement.actifs.l + m.traitement.finis.l).first { $0.id.t == id } ?? J() }

    var body: some View {
        let t = t
        Defile(couleur: Teinte.soins) {
            Carte(titre: t.fini.b ? "Terminé" : "Prévu", symbole: "calendar", couleur: Teinte.soins) {
                Text(t.horaire.t).font(.title3.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
                ForEach(lignes(t), id: \.0) { LignePaire(nom: $0.0, valeur: $0.1) }
                if !t.notes.t.isEmpty { Text(t.notes.t).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
            }
            if !v.isEmpty { Carte(titre: "À vérifier", symbole: "checkmark.shield.fill", couleur: Teinte.attention) { Verifications(l: v) } }
            if !t.fini.b {
                Carte(titre: "Dans la boîte", symbole: "shippingbox.fill", couleur: .secondary) {
                    if let r = t.resteTexte.s { Text(r.maj).font(.title3.weight(.semibold)) } else { Text("Indiquez ce qu'il reste : Moni-vie le décompte à chaque prise et vous prévient une semaine avant la fin.").font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
                    ForEach(Array(t.alertes.l.enumerated()), id: \.offset) { _, a in Label(a.texte.t, systemImage: "exclamationmark.triangle.fill").font(.subheadline).foregroundStyle(a.niveau.i > 1 ? Teinte.mal : Teinte.attention).fixedSize(horizontal: false, vertical: true) }
                    HStack { if t.par_boite.i > 0 { Button("+ 1 boîte (\(t.par_boite.i))") { agit("stock", ["boite": true]) } }; Button("Recompter") { nombreStock = t.stock.d.map { nombre($0, $0.rounded() == $0 ? 0 : 1) } ?? ""; compte = true } }.buttonStyle(.bordered).tint(Teinte.soins)
                }.demie()
            }
            if !t.observance.part.nul {
                let o = t.observance
                Carte(titre: "Ces 30 jours", symbole: "checkmark.circle.fill", couleur: Teinte.bien) {
                    Text("\(nombre(o.part.n * 100)) % des prises notées comme prises").font(.title3.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
                    Semaines(l: o.jours.l)
                    Text("\(o.pris.i) prises, \(o.sautes.i) sautées, \(o.manques.i) non notées.").font(.subheadline).foregroundStyle(.secondary)
                }.demie()
            }
            if !t.cis.t.isEmpty, BaseMedicaments.ici.installee { NavigationLink { FicheMedicament(cis: t.cis.t) } label: { Entree(titre: "Fiche du médicament", texte: t.substances.textes.joined(separator: ", ").lowercased(), symbole: "doc.text.fill", couleur: Teinte.soins) }.buttonStyle(.carte) }
            if !t.historique.l.isEmpty {
                Carte(titre: "Historique", symbole: "list.bullet", couleur: .secondary) {
                    ForEach(Array(t.historique.l.prefix(30).enumerated()), id: \.offset) { _, h in
                        HStack {
                            Image(systemName: h.saute.b ? "forward.end.circle" : "checkmark.circle.fill").foregroundStyle((h.saute.b ? Color.secondary : Teinte.bien).vif).accessibilityLabel(h.saute.b ? "Sautée" : "Prise")
                            Text([h.jour.dt.map { Jour.court($0).maj } ?? "", h.saute.b ? "sautée" : h["t"].dt.map { Jour.ecrit($0, "HH:mm") } ?? ""].joined(separator: ", "))
                            Spacer(minLength: 8)
                            Text(h.prevu.b ? "prévu \(h.heure.t)" : h.qte.t).foregroundStyle(.secondary)
                            Button { agit("annule", ["jour": h.jour.t, "minute": h.minute.i, "prevu": h.prevu.b]) } label: { Image(systemName: "xmark").imageScale(.small).foregroundStyle(.secondary).padding(8).contentShape(Rectangle()) }.buttonStyle(.plain).accessibilityLabel("Retirer cette note")
                        }.font(.subheadline)
                    }
                }
            }
            Carte {
                if t.fini.b { Button("Reprendre ce traitement", systemImage: "arrow.uturn.backward") { agit("reprend") } } else { Button("Arrêter ce traitement…", systemImage: "stop.circle") { confirme = "arrete" } }
                Divider()
                Button("Supprimer avec son historique…", systemImage: "trash", role: .destructive) { confirme = "efface" }.foregroundStyle(Teinte.mal)
            }
        }
        .navigationTitle(t.nom.t).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .primaryAction) { Button("Modifier") { edite = true }.disabled(t.nul) } }
        .sheet(isPresented: $edite) { EditeTraitement(b: Brouillon(t)) }
        .alert("Combien en reste-t-il ?", isPresented: $compte) {
            TextField("Nombre", text: $nombreStock).keyboardType(.decimalPad)
            Button("OK") { if let n = decimal(nombreStock) { agit("stock", ["stock": n]) } }
            Button("Ne plus compter", role: .destructive) { agit("stock") }
            Button("Annuler", role: .cancel) {}
        } message: { Text("En \(t.unite.t)s. Les prises déjà notées aujourd'hui ne sont plus dans la boîte.") }
        .confirmationDialog(confirme == "efface" ? "Supprimer \(t.nom.t) et tout son historique ?" : "Arrêter \(t.nom.t) ? Les rappels s'arrêtent, l'historique reste.", isPresented: Binding(get: { confirme != nil }, set: { if !$0 { confirme = nil } }), titleVisibility: .visible, presenting: confirme) { c in
            Button(c == "efface" ? "Supprimer" : "Arrêter", role: .destructive) { agit(c); if c == "efface" { ferme() } }
        } message: { Text($0 == "efface" ? "Ils n'existent nulle part ailleurs." : "Un traitement prescrit ne s'arrête qu'avec l'accord du médecin.") }
        .task(id: m.version) {
            guard !t.nul, !t.fini.b else { return }
            if BaseMedicaments.ici.installee { _ = await BaseMedicaments.ici.page("charge") }
            v = await Moteur.page("traitement.verifie", ["id": id, "cis": t.cis.t, "nom": t.nom.t, "substances": t.substances.textes])?.l ?? v
        }
    }
    private func lignes(_ t: J) -> [(String, String)] {
        [("Pour", t.pour.t), ("Substance", t.substances.textes.joined(separator: ", ").lowercased()), ("Depuis", t.debut.dt.map { Jour.ecrit($0, "d MMMM yyyy") } ?? ""), ("Jusqu'au", (t.arrete.dt ?? t.fin.dt).map { Jour.ecrit($0, "d MMMM yyyy") } ?? ""),
         ("Ordonnance jusqu'au", t.ordonnance.dt.map { Jour.ecrit($0, "d MMMM yyyy") } ?? ""), ("Prescrit par", t.medecin.t)].filter { !$0.1.isEmpty }
    }
    private func agit(_ quoi: String, _ a: [String: Any] = [:]) { Task { await m.soigne(quoi, a.merging(["id": id]) { $1 }) } }
}

/// « 1,5 » ou « 1.5 ».
func decimal(_ t: String) -> Double? { Double(t.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")).flatMap { $0.isFinite && $0 >= 0 && $0 < 100_000 ? $0 : nil } }

// ---------- Saisie ----------

struct EditeTraitement: View {
    @State var b: Brouillon
    @Environment(\.dismiss) private var ferme
    @State private var v: [J] = []
    @State private var choisit = false
    @State private var erreur: String?
    @State private var enregistre = false
    private static let unites = ["comprimé", "gélule", "goutte", "ml", "sachet", "bouffée", "injection", "application", "patch", "suppositoire", "unité"]
    private static let jours = ["L", "M", "M", "J", "V", "S", "D"], longs = ["Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche"]

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Nom du médicament", text: $b.nom).onChange(of: b.nom) { _, n in if !b.cis.isEmpty, n.isEmpty { b.cis = ""; b.substances = [] } }
                    Button { choisit = true } label: { Label(b.cis.isEmpty ? "Chercher dans la base officielle" : "Changer de médicament", systemImage: "magnifyingglass") }
                    if !b.substances.isEmpty { Text(b.substances.joined(separator: ", ").lowercased().maj).font(.subheadline).foregroundStyle(.secondary) }
                } footer: { if b.cis.isEmpty { Text("Avec la base, Moni-vie connaît la substance et repère les doublons, les allergies et les ruptures.") } }
                if !v.isEmpty { Section("À vérifier") { Verifications(l: v) } }
                Section("Quand") {
                    Picker("Rythme", selection: $b.rythme) { Text("Tous les jours").tag(Brouillon.Rythme.jours); Text("Certains jours").tag(Brouillon.Rythme.semaine); Text("Un jour sur…").tag(Brouillon.Rythme.tousLes); Text("Si besoin").tag(Brouillon.Rythme.besoin) }
                    if b.rythme == .semaine {
                        HStack(spacing: 6) { ForEach(0..<7, id: \.self) { i in
                            let oui = b.semaine >> i & 1 == 1
                            Button { b.semaine ^= 1 << i } label: { Text(Self.jours[i]).font(.subheadline.weight(.semibold)).frame(maxWidth: .infinity, minHeight: 36).background(oui ? Teinte.soins : Teinte.piste, in: .circle).foregroundStyle(oui ? Color.white : .primary) }.buttonStyle(.plain).accessibilityLabel(Self.longs[i]).accessibilityAddTraits(oui ? .isSelected : [])
                        } }
                    }
                    if b.rythme == .tousLes { Stepper(b.tousLes == 2 ? "Un jour sur deux" : "Tous les \(b.tousLes) jours", value: $b.tousLes, in: 2...90) }
                    if b.rythme == .besoin {
                        Quantite(qte: Binding(get: { b.prises.first?.qte ?? 1 }, set: { b.prises = [.init(minute: 0, qte: $0)] }), unite: b.unite, titre: "À chaque fois")
                        Stepper(b.maxJour == 0 ? "Maximum par jour : non indiqué" : "\(b.maxJour) fois par jour au plus", value: $b.maxJour, in: 0...24)
                        Picker("Entre deux prises", selection: $b.ecart) { Text("Non indiqué").tag(0); ForEach([1, 2, 3, 4, 6, 8, 12, 24].map { $0 * 60 }.filter { $0 < 1440 }, id: \.self) { Text("\($0 / 60) h au moins").tag($0) } }
                    } else {
                        ForEach($b.prises) { $p in
                            HStack(spacing: 14) {
                                DatePicker("Heure", selection: Binding(get: { Jour.cal.date(bySettingHour: p.minute / 60, minute: p.minute % 60, second: 0, of: Date()) ?? Date() }, set: { let c = Jour.cal.dateComponents([.hour, .minute], from: $0); p.minute = (c.hour ?? 8) * 60 + (c.minute ?? 0) }), displayedComponents: .hourAndMinute).labelsHidden()
                                Quantite(qte: $p.qte, unite: b.unite, titre: nil)
                            }
                        }.onDelete { i in b.prises.remove(atOffsets: i) }
                        Button("Ajouter une heure", systemImage: "plus") { let m = b.prises.last.map { min(23 * 60 + 30, $0.minute + 240) } ?? 480; b.prises.append(.init(minute: m, qte: b.prises.last?.qte ?? 1)) }
                    }
                    Picker("Se compte en", selection: $b.unite) { ForEach(Self.unites + (Self.unites.contains(b.unite) ? [] : [b.unite]), id: \.self) { Text($0).tag($0) } }
                }
                Section {
                    DatePicker("Début", selection: $b.debut, displayedComponents: .date)
                    Facultative(titre: "Date de fin", d: $b.fin, defaut: 7, des: b.debut)
                    Facultative(titre: "Fin de l'ordonnance", d: $b.ordonnance, defaut: 90, des: nil)
                }
                if b.rythme != .besoin { Section { Toggle("Me rappeler", isOn: $b.rappel) } footer: { Text("Une notification à l'heure, puis deux relances si vous n'avez rien noté. Le mode Silencieux et les modes de concentration peuvent les taire : pour un médicament vital, gardez aussi un autre moyen.") } }
                Section { Nombre(titre: "Il en reste", v: $b.stock); Nombre(titre: "Dans une boîte", v: Binding(get: { b.parBoite > 0 ? Double(b.parBoite) : nil }, set: { b.parBoite = Int(min(2000, $0 ?? 0)) })) } header: { Text("Stock (facultatif)") }
                Section("Notes (facultatif)") { TextField("Pour quoi ? (ex. tension)", text: $b.pour); TextField("Prescrit par", text: $b.medecin); TextField("Remarques", text: $b.notes, axis: .vertical).lineLimit(1...5) }
                if let erreur { Section { Label(erreur, systemImage: "exclamationmark.triangle.fill").foregroundStyle(Teinte.attention) } }
            }
            .navigationTitle(b.id.isEmpty ? "Ajouter" : "Modifier").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Annuler") { ferme() } }
                ToolbarItem(placement: .confirmationAction) { Button("Enregistrer") { Task { await garde() } }.disabled(enregistre || b.nom.trimmingCharacters(in: .whitespaces).isEmpty) }
            }
            .interactiveDismissDisabled(!b.nom.isEmpty && b.id.isEmpty)
            .navigationDestination(isPresented: $choisit) { PageMedicaments { m in b.prend(m); choisit = false } }
            .task(id: b.cis + "|" + b.nom) {
                try? await Task.sleep(for: .milliseconds(250))
                guard !Task.isCancelled, b.nom.count > 1 else { return }
                if BaseMedicaments.ici.installee, !b.cis.isEmpty { _ = await BaseMedicaments.ici.page("charge") }
                if let x = await Moteur.page("traitement.verifie", ["id": b.id, "cis": b.cis, "nom": b.nom, "substances": b.substances]) { v = x.l.filter { $0.genre.t != "info" } }
            }
        }
    }

    private func garde() async {
        enregistre = true; defer { enregistre = false }
        do { _ = try await Moteur.appel("traitement.garde", ["traitement": b.dico]) } catch { erreur = error.localizedDescription; return }
        // Demandé au moment où cela sert ; refusé, le traitement est gardé quand même
        let veut = b.rappel && b.rythme != .besoin, peut = veut ? await Rappels.demande() : true
        await Modele.ici.suitTraitements()
        if !peut { Modele.ici.message = "Enregistré, mais sans rappel : les notifications sont refusées dans Réglages › Apps › Moni-vie." }
        ferme()
    }
}

/// « 1 comprimé », par quarts pour ce qui se coupe.
private struct Quantite: View {
    @Binding var qte: Double
    let unite: String
    let titre: String?
    private var pas: Double { ["comprimé"].contains(unite) ? 0.5 : 1 }
    var body: some View {
        Stepper {
            HStack { if let titre { Text(titre); Spacer() }; Text("\(nombre(qte, qte.rounded() == qte ? 0 : 1)) \(unite)\(qte >= 2 && unite != "ml" ? "s" : "")").monospacedDigit() }
        } onIncrement: { qte = min(500, qte + pas) } onDecrement: { qte = max(pas, qte - pas) }
    }
}

private struct Facultative: View {
    let titre: String
    @Binding var d: Date?
    let defaut: Int
    let des: Date?
    var body: some View {
        Toggle(titre, isOn: Binding(get: { d != nil }, set: { d = $0 ? Jour.plus(max(des ?? Jour.aujourdhui, Jour.aujourdhui), defaut) : nil }))
        if d != nil { DatePicker(titre, selection: Binding(get: { d ?? Jour.aujourdhui }, set: { d = $0 }), in: (des ?? .distantPast)..., displayedComponents: .date).labelsHidden().datePickerStyle(.compact) }
    }
}

private struct Nombre: View {
    let titre: String
    @Binding var v: Double?
    @State private var t = ""
    var body: some View {
        LabeledContent(titre) { TextField("–", text: $t).keyboardType(.decimalPad).multilineTextAlignment(.trailing) }
            .onAppear { t = v.map { nombre($0, $0.rounded() == $0 ? 0 : 1).filter { !$0.isWhitespace } } ?? "" }
            .onChange(of: t) { _, x in v = decimal(x) }
            .onChange(of: v) { _, x in if let x, decimal(t) != x { t = nombre(x, x.rounded() == x ? 0 : 1).filter { !$0.isWhitespace } } }
    }
}

private struct EditeAllergies: View {
    @State var l: [String]
    @State private var neuf = ""
    @Environment(\.dismiss) private var ferme
    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(l, id: \.self) { Text($0) }.onDelete { l.remove(atOffsets: $0) }
                    HStack { TextField("Ex. pénicilline, amoxicilline, aspirine", text: $neuf).onSubmit(ajoute); Button("Ajouter", action: ajoute).disabled(neuf.trimmingCharacters(in: .whitespaces).isEmpty) }
                } footer: { Text("Écrivez le nom de la substance. Moni-vie prévient si ce mot se trouve dans le nom ou la composition d'un médicament. Elle ne connaît pas les familles : pour une allergie à la pénicilline, notez aussi « amoxicilline ».") }
            }
            .navigationTitle("Mes allergies").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("OK") { ajoute(); Task { await Modele.ici.soigne("allergies", ["l": l]); ferme() } } } }
        }
    }
    private func ajoute() { let t = neuf.trimmingCharacters(in: .whitespacesAndNewlines); neuf = ""; if !t.isEmpty, !l.contains(where: { $0.lowercased() == t.lowercased() }) { l.append(t) } }
}

// ---------- App Santé ----------

/// Les médicaments déjà inscrits dans Santé (iOS 26) : iOS demande lesquels montrer ; seul le nom est repris.
@available(iOS 26, *)
private struct ImportSante: View {
    let prend: (String) -> Void
    @Environment(\.dismiss) private var ferme
    @State private var l: [String]?
    @State private var erreur: String?
    var body: some View {
        NavigationStack {
            List {
                if let erreur { Label(erreur, systemImage: "exclamationmark.triangle.fill").foregroundStyle(Teinte.attention) }
                else if let l {
                    if l.isEmpty { ContentUnavailableView("Aucun médicament partagé", systemImage: "pills", description: Text("Ajoutez-les dans Santé › Médicaments, ou autorisez Moni-vie à les lire.")) }
                    else { Section { ForEach(l, id: \.self) { n in Button(n) { prend(n) } } } footer: { Text("Touchez-en un pour régler ses heures ici. Si Santé vous le rappelle déjà, coupez l'un des deux rappels.") } }
                } else { HStack { ProgressView(); Text("  Lecture de Santé…").foregroundStyle(.secondary) } }
            }
            .navigationTitle("Depuis Santé").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Annuler") { ferme() } } }
            .task { do { l = try await AppModel.shared.health.medicaments() } catch { erreur = error.localizedDescription } }
        }
    }
}

extension Health {
    @available(iOS 26, *)
    func medicaments() async throws -> [String] {
        try await store.requestPerObjectReadAuthorization(for: .userAnnotatedMedicationType(), predicate: nil)
        return try await HKUserAnnotatedMedicationQueryDescriptor().result(for: store).filter { !$0.isArchived }.map { m in
            if let n = m.nickname, !n.isEmpty { n } else { m.medication.displayText }
        }.sorted()
    }
}
