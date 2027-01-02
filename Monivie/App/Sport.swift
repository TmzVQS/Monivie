import Charts
import SwiftUI

enum SportUI {
    static func symbole(_ s: String) -> String {
        ["running": "figure.run", "treadmill": "figure.run", "trail": "figure.run", "walking": "figure.walk", "hiking": "figure.hiking", "cycling": "figure.outdoor.cycle", "biking": "figure.outdoor.cycle", "mtb": "figure.outdoor.cycle", "bmx": "figure.outdoor.cycle", "indoor_cycling": "figure.indoor.cycle",
         "swimming": "figure.pool.swim", "strength": "figure.strengthtraining.traditional", "weightlifting": "figure.strengthtraining.traditional", "street_workout": "figure.strengthtraining.functional", "hiit": "figure.highintensity.intervaltraining", "yoga": "figure.yoga", "pilates": "figure.pilates",
         "elliptical": "figure.elliptical", "rowing": "figure.rower", "football": "figure.soccer", "basketball": "figure.basketball", "tennis": "figure.tennis", "badminton": "figure.badminton", "climbing": "figure.climbing", "boxing": "figure.boxing", "dancing": "figure.dance", "skiing": "figure.skiing.downhill", "skateboard": "figure.skating", "roller": "figure.skating", "kayak": "figure.outdoor.rowing"][s] ?? "figure.mixed.cardio"
    }
    /// Course et marche : min/km ; le reste : km/h.
    static func allure(_ sport: String, km: Double, minutes: Double) -> String? {
        guard km > 0.05, minutes > 0 else { return nil }
        if ["running", "treadmill", "trail", "walking", "hiking"].contains(sport) {
            let s = Int((minutes * 60 / km).rounded())
            return "\(s / 60)'\(String(format: "%02d", s % 60))\"/km"
        }
        return "\(nombre(km / minutes * 60, 1)) km/h"
    }
}

/// Séances de sport : le mois, la semaine ou l'année, comparés à la période d'avant.
struct Sport: View {
    @AppStorage("periodeSport") private var periode = "month"
    @State private var jour = Jour.aujourdhui
    @State private var r = J()
    @State private var records = J()

    var body: some View {
        Defile(couleur: Teinte.sport) {
            ChoixPeriode(periode: $periode)
            Navigation(titre: r.titre.t, dernier: (r.au.dt ?? .now) >= Jour.aujourdhui) { d in jour = min(Jour.aujourdhui, Jour.plus(jour, d, ["week": .weekOfYear, "month": .month][periode] ?? .year)) }
            Paire {
                kpi("Séances", r.total.seances.n, r.avant.seances.n, nombre(r.total.seances.n))
                kpi("Durée", r.total.minutes.n, r.avant.minutes.n, duree(minutes: r.total.minutes.n))
                if r.total.km.n > 0 || r.avant.km.n > 0 { kpi("Distance", r.total.km.n, r.avant.km.n, "\(nombre(r.total.km.n, 1)) km") }
                if r.total.denivele.n > 0 || r.avant.denivele.n > 0 { kpi("Montée", r.total.denivele.n, r.avant.denivele.n, "\(nombre(r.total.denivele.n)) m") }
            }
            if r.sports.l.count > 1 {
                Carte(titre: "Par sport") {
                    ForEach(r.sports.l, id: \.sport.t) { s in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack { Image(systemName: SportUI.symbole(s.sport.t)).foregroundStyle(Teinte.sport).frame(width: 24); Text(s.nom.t); Spacer(); Text(duree(minutes: s.total.minutes.n)).foregroundStyle(.secondary).monospacedDigit() }.font(.subheadline)
                            Barre(part: s.total.minutes.n / max(1, r.total.minutes.n), couleur: Teinte.sport)
                        }
                    }
                }
            }
            Carte(titre: "Séances") {
                if r.seances.l.isEmpty { Text("Aucune séance sur cette période.").foregroundStyle(.secondary) }
                LazyVStack(spacing: 10) { ForEach(r.seances.l, id: \.id.t) { s in LigneSeance(s: s); if s.id.t != r.seances.l.last?.id.t { Divider() } } }
            }
            NavigationLink(value: Lieu.muscu) { Entree(titre: "Musculation", texte: "Votre carnet : séries, charges et progrès", symbole: "dumbbell.fill", couleur: Teinte.bouge) }.buttonStyle(.carte)
            if !records.l.isEmpty {
                TitreGroupe("Records")
                ForEach(records.l.prefix(6), id: \.sport.t) { x in
                    Carte(titre: x.nom.t, symbole: SportUI.symbole(x.sport.t), couleur: Teinte.sport, note: x.seances.i > 1 ? "\(x.seances.i) séances" : "1 séance") {
                        ForEach(x.records.l, id: \.nom.t) { y in LignePaire(nom: y.nom.t, valeur: y.unite.t == "min" ? duree(minutes: y.valeur.n) : "\(nombre(y.valeur.n, y.unite.t == "km" ? 1 : 0)) \(y.unite.t)") }
                    }.demie()
                }
            }
        }
        .navigationTitle("Séances").navigationBarTitleDisplayMode(.inline)
        .task(id: "\(periode) \(Jour.texte(jour)) \(Modele.ici.version)") {
            if let x = try? await Moteur.appel("sport.bilan", ["periode": periode, "date": Jour.texte(jour)]), !Task.isCancelled { r = x }
        }
        .task(id: Modele.ici.version) { if let x = await Moteur.page("sport.records") { records = x } }
        .suitLeJour($jour)
    }

    private func kpi(_ nom: String, _ v: Double, _ avant: Double, _ t: String) -> some View {
        Carte { VStack(alignment: .leading, spacing: 3) { Chiffre(nom: nom, valeur: t); if avant > 0 { Evolution(v: v / avant - 1) } } }
    }
}

struct ChoixPeriode: View {
    @Binding var periode: String
    var jour = false
    var body: some View { Picker("Période", selection: $periode) { if jour { Text("Jour").tag("day") }; Text("Semaine").tag("week"); Text("Mois").tag("month"); Text("Année").tag("year") }.pickerStyle(.segmented) }
}

struct LigneSeance: View {
    let s: J
    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: SportUI.symbole(s.sport.t)).foregroundStyle(Teinte.sport).frame(width: 34, height: 34).background(Teinte.sport.opacity(0.13), in: .circle)
            VStack(alignment: .leading, spacing: 2) {
                HStack { Text(s.nom.t).fontWeight(.medium); Spacer(minLength: 6); Text(s.debut.dt.map { Jour.court($0) } ?? "").font(.caption).foregroundStyle(.secondary) }
                Text([duree(minutes: s.minutes.n), s.km.d.flatMap { $0 > 0.05 ? "\(nombre($0, 1)) km" : nil }, s.km.d.flatMap { SportUI.allure(s.sport.t, km: $0, minutes: s.minutes.n) }, s.kcal.d.map { "\(nombre($0)) kcal" }, s.fcMoy.d.map { "pouls \(nombre($0))" }].compactMap { $0 }.joined(separator: " · ")).font(.subheadline).foregroundStyle(.secondary).monospacedDigit().fixedSize(horizontal: false, vertical: true)
            }
        }.accessibilityElement(children: .combine)
    }
}

/// Repas écrits dans Santé par les applis de repas (MyFitnessPal, Yazio, Bevel…).
struct Repas: View {
    @AppStorage("periodeRepas") private var periode = "week"
    @State private var jour = Jour.aujourdhui
    @State private var r = J()

    var body: some View {
        let x = r.moyenne, a = r.avant, s = r.jours.i > 1 ? "s" : ""
        Defile(couleur: Teinte.repas) {
            ChoixPeriode(periode: $periode, jour: true)
            Navigation(titre: r.titre.t, dernier: r.dernier.b) { d in jour = min(Jour.aujourdhui, Jour.plus(jour, d, ["day": .day, "week": .weekOfYear, "month": .month][periode] ?? .year)) }
            if r.jours.i == 0 { Carte { Label("Aucun repas noté sur cette période.", systemImage: "fork.knife").foregroundStyle(.secondary) } }
            else {
                if periode != "day" { Text("Moyenne par jour, sur \(r.jours.i) jour\(s) noté\(s)").font(.subheadline).foregroundStyle(.secondary) }
                Paire {
                    kpi("Énergie", x.kcal.n, a.kcal.d, "kcal", 0)
                    kpi("Protéines", x.proteines.n, a.proteines.d, "g", 1, r.proteinesKg.d.map { "\(nombre($0, 1)) g par kg de poids" })
                    kpi("Glucides", x.glucides.n, a.glucides.d, "g", 0)
                    kpi("Lipides", x.lipides.n, a.lipides.d, "g", 0)
                    if x.fibres.n > 0 { kpi("Fibres", x.fibres.n, a.fibres.d, "g", 1, x.fibres.n < 24.5 ? "25 g conseillés" : nil) }
                    if x.sucres.n > 0 { kpi("Sucres", x.sucres.n, a.sucres.d, "g", 0) }
                }
            }
            if !Modele.ici.soin.vie.micro.nul { CarteMicro(m: Modele.ici.soin.vie.micro).demie() }
            if !r.repas.l.isEmpty {
                TitreGroupe(periode == "day" ? "Au menu" : "Par repas")
                ForEach(r.repas.l, id: \.nom.t) { p in
                    Carte(titre: p.nom.t, note: "\(nombre(p.total.kcal.n)) kcal") {
                        if periode == "day" { ForEach(Array(p.aliments.l.enumerated()), id: \.offset) { _, y in LignePaire(nom: y.nom.t.isEmpty ? "Sans nom" : y.nom.t, valeur: "\(nombre(y.total.kcal.n)) kcal").font(.subheadline) } }
                        else { Barre(part: p.part.n, couleur: Teinte.repas); Text("\(nombre(p.part.n * 100)) % de la journée").font(.caption).foregroundStyle(.secondary) }
                    }.demie()
                }
            }
            if periode != "day", !r.aliments.l.isEmpty {
                TitreGroupe("Ce qui apporte le plus")
                let haut = r.aliments[0].kcal.n
                Carte { ForEach(r.aliments.l, id: \.nom.t) { y in VStack(spacing: 4) { LignePaire(nom: y.nom.t, valeur: "\(y.fois.i) fois · \(nombre(y.kcal.n)) kcal").font(.subheadline); Barre(part: y.kcal.n / max(1, haut), couleur: Teinte.repas) } } }
            }
            if !r.sources.l.isEmpty { Text("Repas notés dans \(r.sources.textes.joined(separator: ", ")), lus dans Santé.").font(.caption).foregroundStyle(.secondary) }
        }
        .navigationTitle("Repas").navigationBarTitleDisplayMode(.inline)
        .task(id: "\(periode) \(Jour.texte(jour)) \(Modele.ici.version)") {
            if let x = try? await Moteur.appel("repas.sante", ["periode": periode, "date": Jour.texte(jour)]), !Task.isCancelled { r = x }
        }
        .suitLeJour($jour)
    }

    private func kpi(_ nom: String, _ v: Double, _ avant: Double?, _ u: String, _ sens: Int, _ note: String? = nil) -> some View {
        Carte { VStack(alignment: .leading, spacing: 3) {
            Chiffre(nom: nom, valeur: nombre(v), unite: u)
            if let avant, avant > 0, !(periode == "day" && jour >= Jour.aujourdhui) { Evolution(v: v / avant - 1, sens: sens) }
            if let note { Text(note).font(.caption).foregroundStyle(.secondary) }
        } }
    }
}
