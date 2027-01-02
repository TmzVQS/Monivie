// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
import SwiftUI

// Cartes de « Bouger » et « Bien-être » : les mêmes sur le Mac et sur l'iPhone (copiées par `Moteur/reprend.py` de Moni-vie, à
// corriger dans DomoTech-Swift). Tout est calculé par le moteur, `bienetre.rs`.

extension Teinte {
    static let bouge = deux(0xd9480f, 0xff8a4c), calme = deux(0x1580a8, 0x5cc3ea)
}

private func niveau(_ n: Int) -> (symbole: String, couleur: Color) {
    switch n { case 0: ("bed.double.fill", Teinte.calme); case 1: ("leaf.fill", Teinte.calme); case 2: ("figure.walk", Teinte.bouge); default: ("figure.run", Teinte.bien) }
}

extension View {
    fileprivate func lit() -> some View { fixedSize(horizontal: false, vertical: true).multilineTextAlignment(.leading) }
}

/// Quoi faire aujourd'hui, pourquoi, et où en est la semaine.
struct CarteJournee: View {
    let j: J
    var body: some View {
        let n = niveau(j.niveau.i)
        Carte(titre: "Votre journée", symbole: "sun.max.fill", couleur: Teinte.bouge, aide: "Ce conseil croise votre nuit, votre récupération, vos séances récentes et ce que vous avez noté. Votre ressenti peut l'adoucir, jamais le durcir. Ce n'est pas un avis médical : si votre corps dit non, écoutez-le.") {
            HStack(alignment: .top, spacing: 14) {
                Image(systemName: j.fini.b ? "checkmark" : n.symbole).font(.title2.weight(.semibold)).foregroundStyle(j.fini.b ? Teinte.bien : n.couleur).frame(width: 52, height: 52).background((j.fini.b ? Teinte.bien : n.couleur).opacity(0.14), in: .circle).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 4) {
                    Text(j.titre.t).font(.title2.bold()).lit()
                    Text(j.conseil.t).foregroundStyle(.secondary).lit()
                }
                Spacer(minLength: 0)
            }
            if let p = j.prudence.s { Label { Text(p).lit() } icon: { Image(systemName: "stethoscope").foregroundStyle(Teinte.mal) }.font(.callout.weight(.medium)) }
            if j.connu.b || !j.raisons.l.isEmpty {
                Coule { ForEach(Array(j.raisons.l.enumerated()), id: \.offset) { _, r in
                    Label { Text(r.texte.t) } icon: { Image(systemName: r.effet.i > 0 ? "plus.circle.fill" : r.effet.i < 0 ? "minus.circle.fill" : "circle.fill").foregroundStyle(r.effet.i > 0 ? Teinte.bien : r.effet.i < 0 ? Teinte.attention : .secondary) }
                        .font(.callout).padding(.horizontal, 10).padding(.vertical, 5).background(Teinte.piste.opacity(0.6), in: .rect(cornerRadius: 14))
                } }
            } else { Text("Pas encore de mesures de la nuit : conseil d'après votre semaine.").font(.callout).foregroundStyle(.secondary).lit() }
            if let t = j.nuance.s { Label { Text(t).lit() } icon: { Image(systemName: "heart.text.square.fill").foregroundStyle(Teinte.calme) }.font(.callout) }
            if !j.semaine.nul || !j.pas.nul { Divider() }
            if !j.semaine.nul { Avance(nom: "Cette semaine", valeur: "\(nombre(j.semaine.fait.n)) sur \(nombre(j.semaine.cible.n)) min actives", part: j.semaine.part.n, texte: j.semaine.texte.t, aide: j.semaine.pourquoi.s) }
            if !j.pas.nul { Avance(nom: "Pas aujourd'hui", valeur: "\(nombre(j.pas.fait.n)) sur \(nombre(j.pas.cible.n))", part: j.pas.part.n, texte: j.pas.texte.t) }
            if let t = j.idee.s { Text(t).font(.callout).foregroundStyle(.secondary).lit() }
        }
    }
}

/// Un progrès : ce qui est fait, et ce qu'il reste en clair.
struct Avance: View {
    let nom, valeur: String
    let part: Double
    let texte: String
    var aide: String?
    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 6) { titre; Spacer(minLength: 8); chiffre }
                VStack(alignment: .leading, spacing: 2) { titre; chiffre }
            }
            GeometryReader { g in ZStack(alignment: .leading) { Capsule().fill(Teinte.piste); Capsule().fill(part >= 1 ? Teinte.bien : Teinte.bouge).frame(width: max(8, g.size.width * min(1, part))) } }.frame(height: 8).accessibilityHidden(true)
            Text(texte).font(.callout).foregroundStyle(.secondary).lit()
        }
    }
    private var titre: some View { HStack(spacing: 6) { Text(nom).fontWeight(.medium); if let aide { Explique(titre: nom, texte: aide) } } }
    private var chiffre: some View { HStack(spacing: 5) { if part >= 1 { Image(systemName: "checkmark.circle.fill").foregroundStyle(Teinte.bien).accessibilityLabel("Atteint") }; Text(valeur).monospacedDigit().foregroundStyle(.secondary) } }
}

/// De petites étiquettes qui passent à la ligne quand la place manque.
struct Coule: Layout {
    private let espace: CGFloat = 8
    private func range(_ l: CGFloat, _ s: Subviews) -> ([CGRect], CGSize) {
        var r: [CGRect] = [], x: CGFloat = 0, y: CGFloat = 0, h: CGFloat = 0, large: CGFloat = 0
        for v in s {
            let t = v.sizeThatFits(.init(width: l, height: nil))
            if x > 0, x + t.width > l { x = 0; y += h + espace; h = 0 }
            r.append(CGRect(x: x, y: y, width: min(t.width, l), height: t.height))
            x += t.width + espace; h = max(h, t.height); large = max(large, x - espace)
        }
        return (r, CGSize(width: min(large, l), height: y + h))
    }
    func sizeThatFits(proposal p: ProposedViewSize, subviews s: Subviews, cache: inout ()) -> CGSize { range(p.width ?? 320, s).1 }
    func placeSubviews(in b: CGRect, proposal: ProposedViewSize, subviews s: Subviews, cache: inout ()) {
        for (v, c) in zip(s, range(b.width, s).0) { v.place(at: CGPoint(x: b.minX + c.minX, y: b.minY + c.minY), proposal: .init(c.size)) }
    }
}

/// Les heures presque sans pas, de 9 h à 21 h.
struct CarteCalmes: View {
    let c: J
    var body: some View {
        Carte(titre: "Les heures sans bouger", symbole: "chair.fill", couleur: Teinte.bouge, aide: "Une heure est « calme » quand vous y faites moins de 250 pas, de 9 h à 21 h. Sans montre, seul l'iPhone compte les pas : posé sur la table, il ne voit pas ceux que vous faites.") {
            Text(c.titre.t).font(.title3.weight(.semibold))
            Text(c.texte.t).font(.callout).foregroundStyle(.secondary).lit()
            HStack(alignment: .bottom, spacing: 4) {
                ForEach(c.parts.l, id: \.heure.i) { p in
                    VStack(spacing: 4) {
                        ZStack(alignment: .bottom) {
                            RoundedRectangle(cornerRadius: 4).fill(Teinte.piste)
                            RoundedRectangle(cornerRadius: 4).fill(p.part.n >= 0.7 ? Teinte.attention : Teinte.calme.opacity(0.6)).frame(height: max(2, 48 * p.part.n))
                        }.frame(height: 48)
                        Text(p.heure.i % 3 == 0 ? "\(p.heure.i) h" : " ").font(.caption2).foregroundStyle(.secondary).fixedSize()
                    }.frame(maxWidth: .infinity)
                }
            }.accessibilityElement(children: .ignore).accessibilityLabel(c.texte.t)
            Text("Plus la barre est haute, plus cette heure est souvent calme (\(c.jours.i) derniers jours).").font(.caption).foregroundStyle(.secondary).lit()
        }
    }
}

/// L'objectif choisi pour la semaine.
struct CarteObjectif: View {
    let o: J
    var titre = "Votre objectif de la semaine"
    var body: some View {
        let f = Famille.de(o.famille.t)
        Carte(titre: titre, symbole: "flag.fill", couleur: f.couleur) {
            if o.commence.b { Avance(nom: o.nom.t, valeur: o.atteint.b ? "Atteint" : "", part: o.part.n, texte: o.texte.t) }
            else { Text(o.nom.t).fontWeight(.medium).lit(); Text("Il commence lundi.").font(.callout).foregroundStyle(.secondary) }
        }
    }
}

/// Ce qui a bougé cette semaine, puis un seul petit objectif à choisir.
struct CarteBilanSemaine: View {
    let s: J
    @State private var change = false
    var body: some View {
        Carte(titre: s.enCours.b ? "Votre bilan du dimanche" : "Votre semaine dernière", symbole: "calendar.badge.checkmark", couleur: Teinte.bouge, note: s.du.dt.flatMap { a in s.au.dt.map { "\(Jour.ecrit(a, "d MMM")) au \(Jour.ecrit($0, "d MMM"))" } }) {
            Text(s.titre.t).font(.title3.weight(.semibold)).lit()
            Text(s.texte.t).font(.callout).foregroundStyle(.secondary).lit()
            ForEach(s.lignes.l, id: \.cle.t) { x in
                HStack(alignment: .firstTextBaseline, spacing: 10) {
                    Image(systemName: x.etat.i > 0 ? "arrow.up.heart.fill" : x.etat.i < 0 ? "arrow.down.circle.fill" : "equal.circle.fill").foregroundStyle(x.etat.i > 0 ? Teinte.bien : x.etat.i < 0 ? Teinte.attention : .secondary).frame(width: 22)
                        .accessibilityLabel(x.etat.i > 0 ? "En mieux" : x.etat.i < 0 ? "En baisse" : "Comme d'habitude")
                    Text(x.nom.t).lit()
                    Spacer(minLength: 8)
                    VStack(alignment: .trailing, spacing: 0) { Text(x.texte.t).fontWeight(.medium); Text("d'habitude \(x.avant.t)").font(.caption).foregroundStyle(.secondary) }.monospacedDigit()
                }.font(.callout).accessibilityElement(children: .combine)
            }
            if !s.resultat.nul { Divider(); Label { Text("\(s.resultat.nom.t) : \(s.resultat.atteint.b ? "objectif atteint" : "pas cette fois, et ce n'est pas grave") (\(s.resultat.texte.t))").lit() } icon: { Image(systemName: s.resultat.atteint.b ? "checkmark.circle.fill" : "flag").foregroundStyle(s.resultat.atteint.b ? Teinte.bien : .secondary) }.font(.callout) }
            Divider()
            let pour = s.prochaine.b ? "la semaine prochaine" : "cette semaine"
            if !s.choisi.nul, !change {
                HStack(alignment: .firstTextBaseline) {
                    Label { Text("Choisi pour \(pour) : \(s.choisi.nom.t)").fontWeight(.medium).lit() } icon: { Image(systemName: "flag.fill").foregroundStyle(Teinte.bouge) }
                    Spacer(minLength: 8)
                    Button("Changer") { withAnimation(.snappy) { change = true } }
                }
            } else {
                Text("Un seul petit objectif pour \(pour) ?").fontWeight(.medium).lit()
                ForEach(s.choix.l, id: \.cle.t) { c in
                    Button { choisit(["cle": c.cle.t, "cible": c.cible.n]) } label: {
                        HStack(spacing: 10) {
                            Image(systemName: Famille.de(c.famille.t).symbole).foregroundStyle(Famille.de(c.famille.t).couleur).frame(width: 24)
                            VStack(alignment: .leading, spacing: 1) { Text(c.nom.t).lit(); Text(c.pourquoi.t).font(.caption).foregroundStyle(.secondary).lit() }
                            Spacer(minLength: 6)
                            Image(systemName: s.choisi.cle.t == c.cle.t ? "checkmark.circle.fill" : "circle").foregroundStyle(s.choisi.cle.t == c.cle.t ? Teinte.bien : .secondary)
                        }.padding(10).background(Teinte.piste.opacity(0.5), in: .rect(cornerRadius: 12)).contentShape(Rectangle())
                    }.buttonStyle(.plain)
                }
                if !s.choisi.nul { Button("Sans objectif") { choisit([:]) } }
            }
        }
    }
    private func choisit(_ a: [String: Any]) {
        var a = a; a["lundi"] = s.suite.t
        Task { await Modele.ici.fait("objectif.choisit", a); change = false }
    }
}

// ---------- Ressenti ----------

private let visages = ["😣", "🙁", "😐", "🙂", "😄"]

/// « Comment ça va, là ? » : un appui suffit, le reste est facultatif. Autant de fois par jour qu'on veut.
struct CarteRessenti: View {
    /// Étiquettes proposées pour le journal.
    var marques: [String] = []
    @State private var choisies: [String] = []
    @State private var humeur: Int?
    @State private var autres: [String: Int] = [:]
    @State private var note = ""
    @State private var ouvert = false
    @State private var envoie = false
    private static let questions: [(String, String, [String])] = [
        ("energie", "Énergie", ["À plat", "Faible", "Moyenne", "Bonne", "Pleine"]), ("stress", "Stress", ["Aucun", "Léger", "Moyen", "Fort", "Très fort"]),
        ("courbatures", "Courbatures", ["Aucune", "Légères", "Moyennes", "Fortes", "Très fortes"]),
    ]
    private static let humeurs = ["Très mal", "Pas bien", "Entre les deux", "Bien", "Très bien"]

    var body: some View {
        Carte(titre: "Comment ça va, là ?", symbole: "face.smiling", couleur: Teinte.calme, note: "facultatif", aide: "Notez un moment quand vous en avez envie, plusieurs fois par jour si votre humeur change. Ne rien noter ne change rien : l'appli continue avec vos mesures.") {
            HStack(alignment: .top, spacing: 6) {
                ForEach(1...5, id: \.self) { i in
                    Button { withAnimation(.snappy) { humeur = humeur == i ? nil : i; ouvert = true } } label: {
                        VStack(spacing: 3) { Text(visages[i - 1]).font(.system(size: 30)); Text(Self.humeurs[i - 1]).font(.caption2).foregroundStyle(.secondary).multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.8) }
                            .frame(maxWidth: .infinity).padding(.vertical, 6).background(humeur == i ? Teinte.calme.opacity(0.22) : .clear, in: .rect(cornerRadius: 12)).contentShape(Rectangle())
                    }.buttonStyle(.plain).accessibilityLabel(Self.humeurs[i - 1]).accessibilityAddTraits(humeur == i ? .isSelected : [])
                }
            }
            if ouvert {
                ForEach(Self.questions, id: \.0) { q, nom, mots in
                    VStack(alignment: .leading, spacing: 5) {
                        HStack { Text(nom).font(.callout.weight(.medium)); Spacer(); Text(autres[q].map { mots[$0 - 1] } ?? "sans réponse").font(.callout).foregroundStyle(.secondary) }
                        HStack(spacing: 5) {
                            ForEach(1...5, id: \.self) { i in
                                Button { autres[q] = autres[q] == i ? nil : i } label: { RoundedRectangle(cornerRadius: 7).fill(i <= (autres[q] ?? 0) ? Teinte.calme : Teinte.piste).frame(height: 26).contentShape(Rectangle()) }
                                    .buttonStyle(.plain).accessibilityLabel("\(nom) : \(mots[i - 1])").accessibilityAddTraits(autres[q] == i ? .isSelected : [])
                            }
                        }
                    }
                }
                if !marques.isEmpty { ChoixMarques(proposees: marques, choisies: $choisies) }
                TextField("Un mot, si vous voulez", text: $note, axis: .vertical).lineLimit(1...4).textFieldStyle(.roundedBorder)
                HStack {
                    Button("Annuler") { vide() }
                    Spacer()
                    Button("Noter ce moment") { garde() }.buttonStyle(.borderedProminent).tint(Teinte.calme).disabled(envoie || rien)
                }
            } else { Button("Noter autre chose que l'humeur") { withAnimation(.snappy) { ouvert = true } }.font(.callout) }
        }
        #if DEBUG
        // « -soinEssai note » ou « respire » : captures d'écran
        .onAppear { if UserDefaults.standard.string(forKey: "soinEssai") == "note" { humeur = 2; autres = ["energie": 3]; ouvert = true } }
        #endif
    }
    private var rien: Bool { humeur == nil && autres.isEmpty && choisies.isEmpty && note.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    private func vide() { withAnimation(.snappy) { humeur = nil; autres = [:]; choisies = []; note = ""; ouvert = false } }
    private func garde() {
        var a: [String: Any] = autres
        if let humeur { a["humeur"] = humeur }
        a["note"] = note; a["marques"] = choisies
        envoie = true
        Task { if await Modele.ici.fait("ressenti.ajoute", a, dit: "C'est noté.") != nil { vide() }; envoie = false }
    }
}

/// Les moments notés, du plus récent au plus ancien.
struct CarteMoments: View {
    let b: J
    @State private var tout = false
    var body: some View {
        let l = b.aujourdhui.l + b.avant.l
        Carte(titre: "Vos moments", symbole: "text.bubble.fill", couleur: Teinte.calme) {
            if let t = b.change.s { Text(t).font(.callout).lit() }
            ForEach(tout ? l : Array(l.prefix(4)), id: \.id.t) { r in
                HStack(alignment: .top, spacing: 10) {
                    Text(visage(r)).font(.title3).frame(width: 28).accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(r["t"].dt.map { "\(Jour.court($0)) à \(Jour.ecrit($0, "HH:mm"))".maj } ?? "").font(.caption).foregroundStyle(.secondary)
                        let t = dit(r)
                        if !t.isEmpty { Text(t).font(.callout).lit() }
                        if !r.marques.textes.isEmpty { Text(r.marques.textes.joined(separator: " · ")).font(.callout.weight(.medium)).foregroundStyle(Teinte.calme).lit() }
                        if !r.note.t.isEmpty { Text("« \(r.note.t) »").font(.callout).foregroundStyle(.secondary).lit() }
                    }
                    Spacer(minLength: 6)
                    if r.iphone.b { Image(systemName: "iphone").font(.caption).foregroundStyle(.secondary).accessibilityLabel("Noté sur l'iPhone") }
                    else { Button { Task { await Modele.ici.fait("ressenti.retire", ["id": r.id.t]) } } label: { Image(systemName: "trash").font(.callout).padding(6).contentShape(Rectangle()) }.buttonStyle(.plain).foregroundStyle(.secondary).accessibilityLabel("Retirer ce moment") }
                }
            }
            if l.count > 4 { Button(tout ? "Voir moins" : "Voir les \(l.count) derniers") { withAnimation(.snappy) { tout.toggle() } }.font(.callout) }
        }
    }
}

private func visage(_ r: J) -> String {
    if let h = r.reponses.l.first(where: { $0.q.t == "humeur" }) { return visages[max(1, min(5, h.v.i)) - 1] }
    return r.calme.n > 0 ? "🌬️" : "•"
}
private func dit(_ r: J) -> String {
    var t: [String] = r.reponses.l.map { (x: J) -> String in x.nom.t + " : " + x.mot.t.lowercased() }
    if r.calme.n > 0 { t.append("Respiration : \(nombre(r.calme.n)) min") }
    return t.joined(separator: " · ")
}

/// Moral bas qui dure : en parler.
struct CarteSoutien: View {
    let texte: String
    var body: some View {
        Carte(titre: "Vous n'êtes pas seul", symbole: "hand.raised.fingers.spread.fill", couleur: Teinte.calme) { Text(texte).lit() }
    }
}

// ---------- Respirer ----------

struct CarteRespire: View {
    let pourquoi: String?
    @State private var ouvert = false
    var body: some View {
        Carte(titre: "Un moment de calme", symbole: "wind", couleur: Teinte.calme) {
            Text(pourquoi ?? "Quelques minutes de respiration lente, quand vous en avez envie.").font(.callout).foregroundStyle(.secondary).lit()
            Button("Respirer") { ouvert = true }.buttonStyle(.borderedProminent).tint(Teinte.calme)
        }.sheet(isPresented: $ouvert) { Respire() }
        #if DEBUG
        .onAppear { if UserDefaults.standard.string(forKey: "soinEssai")?.hasPrefix("respire") ?? false { ouvert = true } }
        #endif
    }
}

/// Respiration guidée : 4 secondes pour inspirer, 6 pour souffler.
struct Respire: View {
    @Environment(\.dismiss) private var ferme
    @Environment(\.accessibilityReduceMotion) private var sobre
    @State private var minutes = 3
    @State private var debut: Date?
    @State private var fini = false

    var body: some View {
        VStack(spacing: 22) {
            if fini {
                Spacer()
                Image(systemName: "checkmark.circle.fill").font(.system(size: 60)).foregroundStyle(Teinte.bien)
                Text("C'est fait").font(.title.bold())
                Text("Ce moment est noté avec votre bien-être.").foregroundStyle(.secondary).multilineTextAlignment(.center)
                Spacer()
                Button("Fermer") { ferme() }.buttonStyle(.borderedProminent).tint(Teinte.calme).controlSize(.large)
            } else if let d = debut {
                TimelineView(.animation(minimumInterval: sobre ? 0.5 : 1.0 / 30)) { c in
                    let t = max(0, c.date.timeIntervalSince(d)), x = t.truncatingRemainder(dividingBy: 10), inspire = x < 4
                    let part = inspire ? x / 4 : 1 - (x - 4) / 6, doux = part * part * (3 - 2 * part), reste = max(0, Int((Double(minutes) * 60 - t).rounded(.up)))
                    VStack(spacing: 26) {
                        ZStack {
                            Circle().fill(Teinte.calme.opacity(0.14)).frame(width: 240, height: 240)
                            Circle().fill(Teinte.calme.opacity(0.45)).frame(width: 240, height: 240).scaleEffect(sobre ? 0.75 : 0.42 + 0.58 * doux)
                            VStack(spacing: 2) { Text(inspire ? "Inspirez" : "Soufflez").font(.title2.bold()); Text("\(Int((inspire ? 4 - x : 10 - x).rounded(.up)))").font(.title3).monospacedDigit() }
                        }.accessibilityElement(children: .ignore).accessibilityLabel("Inspirez quatre secondes, soufflez six secondes")
                        Text("Encore \(reste / 60) min \(String(format: "%02d", reste % 60))").foregroundStyle(.secondary).monospacedDigit()
                    }.frame(maxHeight: .infinity)
                }
                Button("Arrêter") { arrete() }.controlSize(.large)
            } else {
                Spacer()
                Image(systemName: "wind").font(.system(size: 50)).foregroundStyle(Teinte.calme)
                Text("Respirer lentement").font(.title.bold())
                Text("Installez-vous, épaules basses. Inspirez par le nez 4 secondes, soufflez 6 secondes, sans forcer. Si la tête tourne, arrêtez et reprenez votre souffle normal.").foregroundStyle(.secondary).multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
                Picker("Durée", selection: $minutes) { ForEach([2, 3, 5], id: \.self) { Text("\($0) min").tag($0) } }.pickerStyle(.segmented).labelsHidden().frame(maxWidth: 280)
                Spacer()
                HStack { Button("Plus tard") { ferme() }; Button("Commencer") { debut = Date() }.buttonStyle(.borderedProminent).tint(Teinte.calme) }.controlSize(.large)
            }
        }
        .padding(28).frame(minWidth: 320, idealWidth: 420, minHeight: 460, idealHeight: 520)
        #if DEBUG
        .onAppear { if UserDefaults.standard.string(forKey: "soinEssai") == "respire2" { debut = Date() } }
        #endif
        .ecranAllume(debut != nil && !fini)
        .task(id: debut) {
            guard debut != nil, (try? await Task.sleep(for: .seconds(Double(minutes) * 60))) != nil else { return }
            await note(minutes); fini = true
        }
    }
    /// Arrêté avant la fin : les minutes entières comptent.
    private func arrete() {
        let m = debut.map { Int(Date().timeIntervalSince($0) / 60) } ?? 0
        debut = nil
        Task { if m > 0 { await note(m) }; ferme() }
    }
    private func note(_ m: Int) async { await Modele.ici.fait("ressenti.ajoute", ["calme": m]) }
}

/// Ce qui va avec vos bons jours, et ce qui pèse : des constats, tirés aussi des seules mesures.
struct ExpliqueLiens: View {
    let b: J
    var body: some View {
        let n = b.notes.i, f = b.ilFaut.i
        VStack(alignment: .leading, spacing: 8) {
            Text("Des liens observés dans vos données des neuf derniers mois. Ils montrent ce qui va ensemble, pas forcément ce qui cause quoi.").foregroundStyle(.secondary).lit()
            if n < f {
                Text(n == 0 ? "Ces liens viennent de vos mesures : sommeil, cœur, activité. Si vous notez votre humeur de temps en temps, elle s'y ajoutera au bout de \(f) jours notés." : "Votre humeur s'y ajoutera au bout de \(f) jours notés : vous en êtes à \(n).").font(.callout).foregroundStyle(.secondary).lit()
            }
        }
    }
}
