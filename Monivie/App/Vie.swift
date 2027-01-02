// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
import Charts
import SwiftUI

// Réserve d'énergie, tension du corps, alertes, vitamines, endurance et musculation : les mêmes cartes sur le Mac et sur l'iPhone (copiées
// par `Moteur/reprend.py` de Moni-vie, à corriger dans DomoTech-Swift). Tout est calculé par le moteur, `vie.rs` et `muscu.rs`.

/// 2 bien, 1 à surveiller, 0 bas ou tendu : toujours avec un mot à côté.
private func teinte(_ n: Int) -> Color { n > 1 ? Teinte.bien : n > 0 ? Teinte.attention : Teinte.mal }
extension View { fileprivate func lit() -> some View { fixedSize(horizontal: false, vertical: true).multilineTextAlignment(.leading) } }

// ---------- Réserve et tension ----------

/// Ce qu'il reste d'énergie aujourd'hui, et la courbe depuis le réveil.
struct CarteReserve: View {
    let r: J
    var body: some View {
        let c = teinte(r.teinte.i), p = r.points.l
        Carte(titre: "Votre réserve d'énergie", symbole: "battery.75percent", couleur: c, note: "estimation", aide: "Elle part de votre nuit et de votre récupération, puis baisse avec les heures, le sport et les moments tendus. Un moment calme la remonte un peu. C'est une estimation faite à partir de vos mesures, pas une mesure : si vous vous sentez autrement, c'est vous qui avez raison.") {
            HStack(spacing: 14) {
                Text("\(r.valeur.i)").font(.system(size: 44, weight: .semibold, design: .rounded)).monospacedDigit().foregroundStyle(c).accessibilityLabel("\(r.valeur.i) sur 100")
                VStack(alignment: .leading, spacing: 2) { Text(r.mot.t).font(.title3.weight(.semibold)).lit(); Text(r.conseil.t).font(.callout).foregroundStyle(.secondary).lit() }
                Spacer(minLength: 0)
            }
            if p.count > 2 {
                TraitJour(points: p.map { ($0.minute.n, $0.v.n) }, couleur: c).frame(height: 62).accessibilityHidden(true)
                HStack { Text("Réveil, \(heure(p[0].minute.i))"); Spacer(); Text("Maintenant") }.font(.caption).foregroundStyle(.secondary)
            }
            Coule { ForEach(r.detail.l, id: \.nom.t) { x in Text("\(Text(x.nom.t).foregroundStyle(.secondary)) \(Text(x.texte.t).fontWeight(.medium))").font(.callout).padding(.horizontal, 10).padding(.vertical, 5).background(Teinte.piste.opacity(0.6), in: .rect(cornerRadius: 14)) } }
        }
    }
    private func heure(_ m: Int) -> String { "\(m / 60) h \(String(format: "%02d", m % 60))" }
}

/// Une courbe de 0 à 100, dessinée d'un trait : plus léger qu'un graphique complet pour une carte qui défile.
private struct TraitJour: View {
    let points: [(Double, Double)], couleur: Color
    var body: some View {
        Canvas { c, t in
            guard let a = points.first?.0, let z = points.last?.0, z > a else { return }
            let l = points.map { CGPoint(x: 4 + (t.width - 8) * ($0.0 - a) / (z - a), y: 4 + (t.height - 8) * (1 - $0.1 / 100)) }
            var trait = Path(); trait.addLines(l)
            var fond = trait; fond.addLine(to: CGPoint(x: l.last!.x, y: t.height)); fond.addLine(to: CGPoint(x: l[0].x, y: t.height)); fond.closeSubpath()
            c.fill(fond, with: .linearGradient(Gradient(colors: [couleur.opacity(0.28), couleur.opacity(0.03)]), startPoint: .zero, endPoint: CGPoint(x: 0, y: t.height)))
            c.stroke(trait, with: .color(couleur), style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
            c.fill(Path(ellipseIn: CGRect(x: l.last!.x - 4, y: l.last!.y - 4, width: 8, height: 8)), with: .color(couleur))
        }
    }
}

/// Le pouls des heures calmes, comparé à celui d'habitude.
struct CarteTension: View {
    let t: J
    private static let mots = ["Plus calme que d'habitude", "Comme d'habitude", "Un peu tendu", "Tendu"]
    private static func couleur(_ n: Int) -> Color { n == 0 ? Teinte.calme : n == 1 ? Teinte.calme.opacity(0.45) : n == 2 ? Teinte.attention : Teinte.mal }
    var body: some View {
        Carte(titre: "La tension de votre corps", symbole: "waveform.path.ecg", couleur: Teinte.calme, aide: "Quand vous ne bougez pas, votre pouls devrait être bas. S'il reste plus haut que d'habitude, votre corps est tendu. Le stress n'est qu'une des raisons : un café, un repas copieux, la chaleur ou un début de maladie font pareil. Les heures de marche, de sport et de sommeil ne sont pas jugées. Ce n'est pas votre tension artérielle.") {
            if let n = t.attend.d {
                Label { Text("Il faut encore \(nombre(n)) jour\(n > 1 ? "s" : "") avec la montre au poignet pour connaître votre pouls habituel au calme.").lit() } icon: { Image(systemName: "hourglass") }.font(.callout).foregroundStyle(.secondary)
            } else {
                Text(t.mot.t).font(.title3.weight(.semibold)).foregroundStyle(t.connues.i < 2 ? Color.primary : teinte(t.teinte.i))
                Text(t.texte.t).font(.callout).foregroundStyle(.secondary).lit()
                HStack(alignment: .bottom, spacing: 3) {
                    ForEach(t.heures.l, id: \.heure.i) { h in
                        VStack(spacing: 4) {
                            ZStack(alignment: .bottom) {
                                RoundedRectangle(cornerRadius: 3).fill(Teinte.piste.opacity(0.6))
                                if let n = h.niveau.d { RoundedRectangle(cornerRadius: 3).fill(Self.couleur(Int(n))).frame(height: 10 + 11 * n) }
                            }.frame(height: 44)
                            Text(h.heure.i % 6 == 0 ? "\(h.heure.i) h" : " ").font(.caption2).foregroundStyle(.secondary).fixedSize().frame(width: 1, alignment: .leading)
                        }.frame(maxWidth: .infinity)
                    }
                }.accessibilityElement(children: .ignore).accessibilityLabel(t.texte.t)
                Coule { ForEach([0, 1, 2, 3], id: \.self) { n in HStack(spacing: 5) { Circle().fill(Self.couleur(n)).frame(width: 8, height: 8); Text(Self.mots[n]) }.font(.caption).foregroundStyle(.secondary) } }
                if t.jours.l.count > 2 {
                    Divider()
                    Text("Part des heures calmes passées tendu, ces derniers jours").font(.caption).foregroundStyle(.secondary).lit()
                    HStack(alignment: .bottom, spacing: 8) {
                        ForEach(t.jours.l, id: \.date.t) { j in
                            VStack(spacing: 3) {
                                Text("\(nombre(j.part.n * 100)) %").font(.caption2).monospacedDigit().minimumScaleFactor(0.7).lineLimit(1)
                                RoundedRectangle(cornerRadius: 4).fill(j.part.n >= 0.5 ? Teinte.mal : j.part.n >= 0.25 ? Teinte.attention : Teinte.calme).frame(height: max(3, 34 * j.part.n))
                                Text(j.date.dt.map { Jour.ecrit($0, "EEE") } ?? "").font(.caption2).foregroundStyle(.secondary)
                            }.frame(maxWidth: .infinity).accessibilityElement(children: .combine)
                        }
                    }
                }
                if t.respire.b { Text("Deux minutes de respiration lente aident souvent. Si cela dure plusieurs jours sans raison, levez le pied.").font(.callout).lit() }
            }
        }
    }
}

// ---------- Alertes ----------

/// Ce que Santé ou la montre a signalé, et quoi faire. Les plus pressantes d'abord.
struct CarteAlertes: View {
    let l: [J]
    /// « J'ai vu » : rangée jusqu'à la prochaine du même genre.
    @AppStorage("alertesVues") private var vues = ""
    private static func jeton(_ a: J) -> String { a.cle.t + "@" + a.jour.t }
    static func restent(_ l: [J], _ vues: String) -> [J] { let v = Set(vues.split(separator: " ").map(String.init)); return l.filter { !v.contains(jeton($0)) } }
    @State private var tout = false
    var body: some View {
        let pressant = l.contains { $0.urgence.i > 1 }
        Carte(titre: l.count > 1 ? "À ne pas laisser passer" : "À savoir", symbole: pressant ? "exclamationmark.triangle.fill" : "bell.fill", couleur: pressant ? Teinte.mal : Teinte.attention, aide: "Des alertes de votre montre ou de votre iPhone, et des symptômes que vous avez notés dans Santé. Elles disparaissent d'ici après quelques semaines. Ce ne sont pas des diagnostics.") {
            ForEach(tout ? l : Array(l.prefix(3)), id: \.cle.t) { a in
                HStack(alignment: .top, spacing: 10) {
                    Image(systemName: a.urgence.i > 1 ? "phone.fill" : a.urgence.i > 0 ? "stethoscope" : "info.circle.fill").foregroundStyle(a.urgence.i > 1 ? Teinte.mal : a.urgence.i > 0 ? Teinte.attention : .secondary).frame(width: 24)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(a.titre.t).fontWeight(.semibold).lit()
                        Text((a.jour.dt.map { Jour.court($0).maj } ?? "") + (a.fois.i > 1 ? " · \(a.fois.i) jours" : "")).font(.caption).foregroundStyle(.secondary)
                        Text(a.texte.t).font(.callout).lit()
                    }
                    Spacer(minLength: 0)
                }.accessibilityElement(children: .combine)
                Button("J'ai vu") { withAnimation(.snappy) { vues = (vues.split(separator: " ").suffix(60).map(String.init) + [Self.jeton(a)]).joined(separator: " ") } }.font(.callout).padding(.leading, 34).accessibilityLabel("J'ai vu : \(a.titre.t)")
            }
            if l.count > 3 { Button(tout ? "Voir moins" : "Voir les \(l.count)") { withAnimation(.snappy) { tout.toggle() } }.font(.callout) }
        }
    }
}

// ---------- Vitamines et endurance ----------

struct CarteMicro: View {
    let m: J
    @State private var tout = false
    private static func etat(_ e: Int) -> (String, String, Color) { switch e { case 0: ("Bas", "arrow.down.circle.fill", Teinte.attention); case 1: ("Un peu bas", "arrow.down.right.circle.fill", Teinte.attention); case 2: ("Bien", "checkmark.circle.fill", Teinte.bien); default: ("Trop", "exclamationmark.circle.fill", Teinte.mal) } }
    var body: some View {
        // Ce qui dépasse, puis ce qui manque
        let l = m.liste.l.filter { $0.etat.i == 3 } + m.liste.l.filter { $0.etat.i != 3 }
        Carte(titre: "Vitamines et minéraux", symbole: "pills.circle.fill", couleur: Famille.de("micro").couleur, note: "sur \(m.jours.i) jours", aide: "Vos apports comparés à ceux conseillés pour un adulte de votre sexe par l'autorité européenne de sécurité des aliments (EFSA).") {
            Text(m.titre.t).font(.title3.weight(.semibold)).lit()
            ForEach(tout ? l : Array(l.prefix(5)), id: \.cle.t) { x in
                let e = Self.etat(x.etat.i)
                VStack(alignment: .leading, spacing: 4) {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 6) { nom(x); Spacer(minLength: 6); mot(e) }
                        VStack(alignment: .leading, spacing: 2) { nom(x); mot(e) }
                    }.font(.callout)
                    GeometryReader { g in ZStack(alignment: .leading) { Capsule().fill(Teinte.piste); Capsule().fill(e.2).frame(width: max(5, g.size.width * min(1, x.part.n))) } }.frame(height: 6).accessibilityHidden(true)
                    Text("\(x.texte.t) par jour, \(x.but.t) conseillés").font(.caption).foregroundStyle(.secondary).monospacedDigit().lit()
                }
            }
            if l.count > 5 { Button(tout ? "Voir moins" : "Voir les \(l.count)") { withAnimation(.snappy) { tout.toggle() } }.font(.callout) }
            Text(m.texte.t).font(.caption).foregroundStyle(.secondary).lit()
        }
    }
    private func nom(_ x: J) -> some View { HStack(spacing: 6) { Text(x.nom.t).fontWeight(.medium); Explique(titre: x.nom.t, texte: x.info.t) } }
    private func mot(_ e: (String, String, Color)) -> some View { HStack(spacing: 5) { Image(systemName: e.1).foregroundStyle(e.2); Text(e.0) } }
}

struct CarteEndurance: View {
    let e: J
    var body: some View {
        Carte(titre: "L'âge de votre endurance", symbole: "lungs.fill", couleur: teinte(e.teinte.i), aide: e.pourquoi.t) {
            Text(e.nom.t).font(.system(.largeTitle, design: .rounded).weight(.semibold)).lit()
            Text(e.texte.t).lit()
            Text("Vous avez \(e.age.i) ans, VO₂ max \(e.vo2.t). Ce qui le fait baisser : bouger plus vite, deux ou trois fois par semaine, assez pour être essoufflé.").font(.callout).foregroundStyle(.secondary).lit()
        }
    }
}

// ---------- Musculation ----------

/// Tout le carnet de musculation : commencer, muscles de la semaine, progrès, séances.
struct ContenuMuscu: View {
    let r: J
    @State private var saisie: Saisie?
    @Environment(\.dynamicTypeSize) private var taille
    struct Saisie: Identifiable { let id = UUID(); var seance: J? }
    var body: some View {
        Group {
            Carte(titre: "Votre carnet", symbole: "dumbbell.fill", couleur: Teinte.bouge) {
                Text(r.total.i == 0 ? "Notez vos séries pendant la séance : l'appli garde vos charges, vous rappelle celles de la dernière fois et montre vos progrès." : "Vos charges de la dernière fois sont déjà là : il n'y a qu'à valider chaque série.").foregroundStyle(.secondary).lit()
                Button { saisie = Saisie() } label: { Label("Commencer une séance", systemImage: "play.fill").frame(maxWidth: 320) }.buttonStyle(.borderedProminent).tint(Teinte.bouge).controlSize(.large)
            }
            if !r.muscles.l.isEmpty { muscles }
            if !r.progres.l.isEmpty { TitreGroupe("Vos progrès"); ForEach(r.progres.l.prefix(20), id: \.nom.t) { CarteProgres(p: $0) } }
            if !r.seances.l.isEmpty {
                TitreGroupe("Vos séances")
                ForEach(r.seances.l, id: \.id.t) { s in seance(s) }
            }
        }
        .sheet(item: $saisie) { x in NoteMuscu(r: r, reprise: x.seance) }
        #if DEBUG
        .onAppear { if UserDefaults.standard.string(forKey: "soinEssai") == "muscu", saisie == nil { saisie = Saisie() } }
        #endif
    }
    private var muscles: some View {
        Carte(titre: "Muscles des 7 derniers jours", symbole: "figure.strengthtraining.traditional", couleur: Teinte.bouge, aide: "Nombre de séries par groupe de muscles. Les progrès deviennent nets à partir de 4 par semaine, et meilleurs vers 10 (synthèse d'études de Schoenfeld, 2017). Seul le muscle principal de chaque exercice est compté.") {
            ForEach(r.muscles.l, id: \.nom.t) { m in
                let combien = Text("\(m.series.i) série\(m.series.i > 1 ? "s" : "")").foregroundStyle(.secondary).monospacedDigit()
                Group {
                    if taille.isAccessibilitySize { VStack(alignment: .leading, spacing: 4) { HStack { Text(m.nom.t); Spacer(); combien }; barre(m) } }
                    else { HStack(spacing: 10) { Text(m.nom.t).frame(width: 92, alignment: .leading).lineLimit(1).minimumScaleFactor(0.7); barre(m); combien.frame(width: 66, alignment: .trailing).lineLimit(1).minimumScaleFactor(0.7) } }
                }.font(.callout).accessibilityElement(children: .combine)
            }
        }
    }
    private func barre(_ m: J) -> some View {
        GeometryReader { g in ZStack(alignment: .leading) { Capsule().fill(Teinte.piste); if m.series.i > 0 { Capsule().fill(m.etat.i > 1 ? Teinte.bien : Teinte.bouge.opacity(m.etat.i > 0 ? 1 : 0.55)).frame(width: max(8, g.size.width * m.part.n)) } } }.frame(height: 8)
    }
    private func seance(_ s: J) -> some View {
        Carte(titre: s.debut.dt.map { Jour.court($0).maj } ?? "Séance", symbole: "calendar", couleur: Teinte.bouge, note: [duree(minutes: s.minutes.n), "\(s.series.i) série\(s.series.i > 1 ? "s" : "")", s.volume.s].compactMap { $0 }.joined(separator: " · ")) {
            ForEach(Array(s.exercices.l.enumerated()), id: \.offset) { _, x in
                HStack(alignment: .firstTextBaseline) { Text(x.nom.t).lit(); Spacer(minLength: 10); Text(x.texte.t).foregroundStyle(.secondary).monospacedDigit().multilineTextAlignment(.trailing) }.font(.callout)
            }
            if !s.note.t.isEmpty { Text("« \(s.note.t) »").font(.callout).foregroundStyle(.secondary).lit() }
            if s.iphone.b { Label("Notée sur l'iPhone", systemImage: "iphone").font(.caption).foregroundStyle(.secondary) }
            else { Button("Modifier") { saisie = Saisie(seance: s) }.font(.callout) }
        }
    }
}

struct CarteProgres: View {
    let p: J
    var body: some View {
        Carte(titre: p.nom.t, symbole: "chart.line.uptrend.xyaxis", couleur: Teinte.bouge, note: p.groupe.t) {
            if p.record.b { Label("Votre meilleur jusqu'ici", systemImage: "trophy.fill").font(.callout.weight(.semibold)).foregroundStyle(Teinte.bien) }
            Text("La dernière fois : \(p.texte.t)").font(.callout).lit()
            if let t = p.maxi.s { Text(t.maj).font(.callout).foregroundStyle(.secondary).lit() }
            let l = p.points.l
            if l.count > 2 {
                Chart(l, id: \.date.t) { x in
                    LineMark(x: .value("Date", x.date.dt ?? .now), y: .value("Charge", x.v.n)).foregroundStyle(Teinte.bouge)
                    PointMark(x: .value("Date", x.date.dt ?? .now), y: .value("Charge", x.v.n)).foregroundStyle(Teinte.bouge).symbolSize(24)
                }.chartYScale(domain: .automatic(includesZero: false)).chartYAxis { AxisMarks(values: .automatic(desiredCount: 3)) { AxisGridLine().foregroundStyle(Teinte.trait); AxisValueLabel() } }.chartXAxis { AxisMarks(values: .automatic(desiredCount: 4)) { AxisValueLabel(format: .dateTime.day().month(.abbreviated)) } }.frame(height: 110)
            }
            if let c = p.conseil.s { Label { Text(c).lit() } icon: { Image(systemName: "lightbulb.fill").foregroundStyle(Teinte.attention) }.font(.callout) }
        }
    }
}

/// La séance en cours : valider chaque série, souffler, recommencer. Chaque série validée est gardée tout de suite, appli fermée ou non.
struct NoteMuscu: View {
    let r: J
    let reprise: J?
    @Environment(\.dismiss) private var ferme
    struct Ligne: Identifiable { let id = UUID(); var reps: Int, kg: Double, faite = false }
    struct Exo: Identifiable { let id = UUID(); let nom: String; var series: [Ligne] }
    @State private var id = UUID().uuidString
    @State private var debut = Date()
    /// Durée d'une séance déjà finie ; `nil` : en direct.
    @State private var minutes: Int?
    @State private var exos: [Exo] = []
    @State private var note = ""
    @State private var choisit = false
    @State private var repos: Date?
    @State private var retire = false
    @State private var occupe = false
    @AppStorage("reposMuscu") private var pause = 90

    private var faites: Int { exos.reduce(0) { $0 + $1.series.filter(\.faite).count } }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    entete
                    if exos.isEmpty, let d = r.seances.l.first {
                        Button { for x in d.exercices.l { ajoute(x.nom.t) } } label: { Label("Refaire la dernière : \(d.exercices.l.map(\.nom.t).joined(separator: ", "))", systemImage: "arrow.clockwise").lineLimit(2).frame(maxWidth: .infinity).padding(.vertical, 6) }.buttonStyle(.borderedProminent).tint(Teinte.bouge).controlSize(.large)
                    }
                    ForEach($exos) { $e in carte($e) }
                    Button { choisit = true } label: { Label("Ajouter un exercice", systemImage: "plus").frame(maxWidth: .infinity).padding(.vertical, 6) }.buttonStyle(.bordered).controlSize(.large)
                    if faites > 0 {
                        TextField("Une remarque, si vous voulez", text: $note, axis: .vertical).lineLimit(1...4).textFieldStyle(.roundedBorder)
                        Button("Ne pas garder cette séance", role: .destructive) { retire = true }.font(.callout)
                    }
                }.padding(16).frame(maxWidth: 620).frame(maxWidth: .infinity)
            }
            .background(Teinte.fond)
            .navigationTitle(reprise == nil ? "Séance" : "Modifier la séance")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { if faites == 0 { Button("Fermer") { ferme() } } }
                ToolbarItem(placement: .confirmationAction) { Button("Terminer") { termine() }.disabled(faites == 0 || occupe) }
            }
            .safeAreaInset(edge: .bottom) { if let f = repos { Repos(fin: f, pause: $pause, ajoute: { repos = f.addingTimeInterval(30) }, passe: { repos = nil }) } }
        }
        .sheet(isPresented: $choisit) { ChoixExercice(r: r, pris: exos.map(\.nom)) { ajoute($0) } }
        .confirmationDialog("Effacer cette séance et ses \(faites) série\(faites > 1 ? "s" : "") ?", isPresented: $retire, titleVisibility: .visible) { Button("Effacer", role: .destructive) { Task { await Modele.ici.fait("muscu.retire", ["id": id]); ferme() } } }
        .interactiveDismissDisabled(faites > 0)
        .grandeFeuille()
        .ecranAllume(minutes == nil)
        .sensoryFeedback(.success, trigger: faites)
        .onAppear(perform: prepare)
    }

    private var entete: some View {
        VStack(alignment: .leading, spacing: 8) {
            if minutes == nil {
                HStack { Label { Text(debut, style: .timer).monospacedDigit() } icon: { Image(systemName: "stopwatch") }.font(.title3.weight(.semibold)); Spacer(); Button("Déjà faite ?") { minutes = 45 }.font(.callout) }
            } else {
                DatePicker("Commencée", selection: $debut, in: ...Date())
                Stepper("Durée : \(minutes ?? 45) min", value: Binding(get: { minutes ?? 45 }, set: { minutes = $0 }), in: 5...300, step: 5)
            }
        }
    }

    private func carte(_ e: Binding<Exo>) -> some View {
        let nom = e.wrappedValue.nom, avant = r.progres.l.first { $0.nom.t == nom }
        return Carte(titre: nom) {
            if let avant, reprise == nil { Text("La dernière fois : \(avant.texte.t)").font(.callout).foregroundStyle(.secondary).lit() }
            ForEach(e.series) { $s in
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 10) { valeurs($s, nom); Spacer(minLength: 4); coche(e, $s) }
                    VStack(alignment: .leading, spacing: 8) { valeurs($s, nom); coche(e, $s) }
                }
            }
            HStack {
                Button("Une série de plus", systemImage: "plus") { let d = e.wrappedValue.series.last; e.wrappedValue.series.append(Ligne(reps: d?.reps ?? 10, kg: d?.kg ?? 0)) }.font(.callout)
                Spacer()
                Button { let i = e.wrappedValue.id; exos.removeAll { $0.id == i }; enregistre() } label: { Image(systemName: "trash").padding(6).contentShape(Rectangle()) }.buttonStyle(.plain).foregroundStyle(.secondary).accessibilityLabel("Retirer \(nom)")
            }
        }
    }
    private func valeurs(_ s: Binding<Ligne>, _ nom: String) -> some View {
        HStack(spacing: 10) {
            Compteur(nom: nom.hasSuffix("(secondes)") ? "s" : "fois", valeur: Binding(get: { Double(s.wrappedValue.reps) }, set: { s.wrappedValue.reps = Int($0) }), pas: nom.hasSuffix("(secondes)") ? 5 : 1, mini: 1, maxi: 999)
            Compteur(nom: "kg", valeur: s.kg, pas: 2.5, mini: 0, maxi: 1000)
        }
    }
    private func coche(_ e: Binding<Exo>, _ s: Binding<Ligne>) -> some View {
        Button {
            s.wrappedValue.faite.toggle()
            if s.wrappedValue.faite {
                // Les séries qui suivent reprennent ce qui vient d'être fait
                if let i = e.wrappedValue.series.firstIndex(where: { $0.id == s.wrappedValue.id }) { for k in e.wrappedValue.series.indices where k > i && !e.wrappedValue.series[k].faite { e.wrappedValue.series[k].reps = s.wrappedValue.reps; e.wrappedValue.series[k].kg = s.wrappedValue.kg } }
                if minutes == nil { repos = Date().addingTimeInterval(Double(pause)) }
            }
            enregistre()
        } label: { Image(systemName: s.wrappedValue.faite ? "checkmark.circle.fill" : "circle").font(.title).foregroundStyle(s.wrappedValue.faite ? Teinte.bien : .secondary).frame(width: 44, height: 44).contentShape(Rectangle()) }
            .buttonStyle(.plain).accessibilityLabel(s.wrappedValue.faite ? "Série faite" : "Valider la série")
    }

    private func prepare() {
        guard exos.isEmpty, let s = reprise else { return }
        id = s.id.t; debut = s.debut.dt ?? .now; minutes = max(5, Int(s.minutes.n.rounded())); note = s.note.t
        exos = s.exercices.l.map { x in Exo(nom: x.nom.t, series: x.series.l.map { Ligne(reps: $0.reps.i, kg: $0.kg.n, faite: true) }) }
    }
    private func ajoute(_ nom: String) {
        guard !exos.contains(where: { $0.nom == nom }) else { return }
        let avant = r.progres.l.first { $0.nom.t == nom }?.series.l.map { Ligne(reps: $0.reps.i, kg: $0.kg.n) } ?? []
        withAnimation(.snappy) { exos.append(Exo(nom: nom, series: avant.isEmpty ? (0..<3).map { _ in Ligne(reps: nom.hasSuffix("(secondes)") ? 30 : 10, kg: 0) } : avant)) }
    }
    private var contenu: [String: Any] {
        let t = Int(debut.timeIntervalSince1970 * 1000), f = minutes.map { t + $0 * 60_000 } ?? Int(Date().timeIntervalSince1970 * 1000)
        return ["id": id, "debut": t, "fin": f, "note": note, "exercices": exos.map { e in ["nom": e.nom, "series": e.series.filter(\.faite).map { ["reps": $0.reps, "kg": $0.kg] as [String: Any] }] as [String: Any] }]
    }
    /// L'une après l'autre : deux écritures croisées remettraient l'ancienne.
    @State private var ecriture: Task<Void, Never>?
    private func enregistre() {
        let x = contenu, vide = faites == 0, id = id, avant = ecriture
        ecriture = Task { await avant?.value; _ = try? await (vide ? Moteur.appel("muscu.retire", ["id": id]) : Moteur.appel("muscu.garde", ["seance": x])) }
    }
    private func termine() {
        occupe = true
        Task { await ecriture?.value; if await Modele.ici.fait("muscu.garde", ["seance": contenu], dit: "Séance gardée.") != nil { ferme() }; occupe = false }
    }
}

/// « − 40 kg + » : gros boutons, et le chiffre se tape aussi.
private struct Compteur: View {
    let nom: String
    @Binding var valeur: Double
    let pas, mini, maxi: Double
    var body: some View {
        HStack(spacing: 2) {
            bouton("minus", -pas)
            VStack(spacing: 0) {
                TextField(nom, value: Binding(get: { valeur }, set: { valeur = min(maxi, max(mini, $0)) }), format: .number.precision(.fractionLength(0...2))).textFieldStyle(.plain).multilineTextAlignment(.center).font(.title3.weight(.semibold)).monospacedDigit().clavierNombre().minimumScaleFactor(0.7).frame(width: 54)
                Text(nom).font(.caption2).foregroundStyle(.secondary).lineLimit(1).fixedSize()
            }
            bouton("plus", pas)
        }.padding(.vertical, 4).background(Teinte.piste.opacity(0.6), in: .rect(cornerRadius: 12))
    }
    private func bouton(_ s: String, _ d: Double) -> some View {
        Button { valeur = min(maxi, max(mini, valeur + d)) } label: { Image(systemName: s).fontWeight(.semibold).frame(width: 29, height: 40).contentShape(Rectangle()) }.buttonStyle(.plain).buttonRepeatBehavior(.enabled).accessibilityLabel("\(d > 0 ? "Plus" : "Moins") de \(nom)")
    }
}

/// Le repos entre deux séries.
private struct Repos: View {
    let fin: Date
    @Binding var pause: Int
    let ajoute, passe: () -> Void
    @State private var sonne = false
    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: sonne ? "figure.strengthtraining.traditional" : "hourglass").font(.title3).foregroundStyle(Teinte.bouge)
            VStack(alignment: .leading, spacing: 0) {
                Text(sonne ? "C'est reparti" : "Repos").font(.caption).foregroundStyle(.secondary)
                if sonne { Text("Série suivante").fontWeight(.semibold) } else { Text(timerInterval: Date()...max(Date(), fin), countsDown: true).font(.title3.weight(.semibold)).monospacedDigit() }
            }
            Spacer()
            if !sonne {
                Menu("\(pause) s") { Picker("Repos", selection: $pause) { ForEach([45, 60, 90, 120, 180], id: \.self) { Text("\($0) secondes").tag($0) } } }.fixedSize()
                Button("+ 30 s", action: ajoute)
            }
            Button(sonne ? "OK" : "Passer", action: passe)
        }
        .padding(14).background(.regularMaterial, in: .rect(cornerRadius: 20)).padding(.horizontal, 12).padding(.bottom, 8)
        .sensoryFeedback(.warning, trigger: sonne) { _, n in n }
        .task(id: fin) { sonne = false; try? await Task.sleep(for: .seconds(max(0, fin.timeIntervalSinceNow))); if !Task.isCancelled { sonne = true } }
    }
}

private struct ChoixExercice: View {
    let r: J
    let pris: [String]
    let choisi: (String) -> Void
    @Environment(\.dismiss) private var ferme
    @State private var cherche = ""
    private func va(_ n: String) -> Bool { cherche.isEmpty || n.localizedStandardContains(cherche) }
    var body: some View {
        let connus = r.progres.l.map(\.nom.t), cat = r.catalogue.l
        let groupes = cat.reduce(into: [String]()) { if !$0.contains($1.groupe.t) { $0.append($1.groupe.t) } }
        let libre = cherche.trimmingCharacters(in: .whitespacesAndNewlines)
        NavigationStack {
            List {
                if !libre.isEmpty, !(connus + cat.map(\.nom.t)).contains(where: { $0.localizedCaseInsensitiveCompare(libre) == .orderedSame }) { Section { ligne(libre, "Ajouter « \(libre) »") } }
                section("Les vôtres", connus.filter(va))
                ForEach(groupes, id: \.self) { g in section(g, cat.filter { $0.groupe.t == g }.map(\.nom.t).filter { va($0) && !connus.contains($0) }) }
            }
            .searchable(text: $cherche, prompt: "Chercher, ou écrire le vôtre")
            .navigationTitle("Exercice")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Fermer") { ferme() } } }
        }.grandeFeuille()
    }
    @ViewBuilder private func section(_ t: String, _ l: [String]) -> some View { let l = l.filter { !pris.contains($0) }; if !l.isEmpty { Section(t) { ForEach(l, id: \.self) { ligne($0, $0) } } } }
    private func ligne(_ n: String, _ t: String) -> some View { Button { choisi(n); ferme() } label: { Text(t).frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle()) }.buttonStyle(.plain) }
}

// ---------- Journal ----------

/// Ce qui a marqué la journée : plusieurs à la fois, et les siennes.
struct ChoixMarques: View {
    let proposees: [String]
    @Binding var choisies: [String]
    @State private var autre = ""
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) { Text("Ce qui a marqué la journée").font(.callout.weight(.medium)); Explique(titre: "Ce qui a marqué la journée", texte: "Notez-les quand elles arrivent. Après quelques semaines, l'appli compare vos nuits et vos lendemains avec et sans, et vous dit ce qui change vraiment. Les jours où vous notez quelque chose sans une de ces étiquettes comptent comme des jours sans.") }
            Coule { ForEach(proposees + choisies.filter { !proposees.contains($0) }, id: \.self) { m in
                let oui = choisies.contains(m)
                Button { if oui { choisies.removeAll { $0 == m } } else { choisies.append(m) } } label: {
                    HStack(spacing: 4) { if oui { Image(systemName: "checkmark").imageScale(.small) }; Text(m) }.font(.callout).padding(.horizontal, 11).padding(.vertical, 7).background(oui ? Teinte.calme.opacity(0.28) : Teinte.piste.opacity(0.7), in: .capsule).contentShape(.capsule)
                }.buttonStyle(.plain).accessibilityAddTraits(oui ? .isSelected : [])
            } }
            HStack { TextField("Autre chose", text: $autre).textFieldStyle(.roundedBorder).onSubmit(ajoute); if !autre.isEmpty { Button("Ajouter", action: ajoute) } }
        }
    }
    private func ajoute() { let t = String(autre.trimmingCharacters(in: .whitespacesAndNewlines).prefix(30)); if !t.isEmpty, !choisies.contains(t) { choisies.append(t) }; autre = "" }
}
