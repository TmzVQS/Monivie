import Foundation
import Observation
import SwiftUI
import MoniKit
import WidgetKit

/// Ce que montre l'appli : Santé lue sur cet iPhone, rangée chiffrée, puis calculée par le moteur. Aucun appareil relié n'est nécessaire.
@MainActor @Observable
final class Modele {
    static let ici = Modele()

    enum Etat: Equatable { case ouvre, aAutoriser, pret, bloque(String) }
    private(set) var etat = Etat.ouvre
    /// Lecture en cours, en clair ; [reprise] : tout l'historique, la première fois.
    private(set) var etape: String?
    private(set) var reprise = false
    var message: String?
    var erreur: String?

    // Dernières réponses du moteur ; [version] change quand elles changent
    private(set) var version = 0
    /// Le jour en cours : à minuit, ou en changeant de pays, tout ce qui dit « aujourd'hui » se relit.
    private(set) var jour = Jour.aujourdhui
    private(set) var resume = J()
    private(set) var sante = J()
    private(set) var suite = J()
    private(set) var analyse = J()
    private(set) var sang = J()
    private(set) var sport = J()
    private(set) var repas = J()
    /// Journée, semaine et bien-être (`bienetre.rs`).
    private(set) var soin = J()
    /// Traitements et prises du jour (`traitement.rs`), et la liste à partager.
    private(set) var traitement = J()
    private(set) var listeTraitements = ""
    /// La montre portée et ce qu'elle mesure.
    private(set) var montre = J()
    var mesures: [J] { sante.mesures.l }
    func mesure(_ cle: String) -> J? { mesures.first { $0.cle.t == cle } }
    var vide: Bool { resume.vide.b || resume.nul }
    var recu: Date? { resume.recu.dt }

    enum Onglet: String, Hashable { case resume, bienetre, sante, assistant, options }
    var onglet = Onglet.resume
    /// Pages ouvertes dans l'onglet Santé.
    var cheminSante: [Lieu] = []
    func ouvreSang() { cheminSante = [.sang]; onglet = .sante }
    func ouvreTraitements() { cheminSante = [.traitements]; onglet = .sante }

    static let lecture = 3
    private var tourTraitements = 0
    private var ouverte = false
    private var derniere: Date?
    private var tache: Task<Void, Never>?
    private let d = UserDefaults.standard
    private var health: Health { AppModel.shared.health }

    #if DEBUG
    private var demo: Bool { ProcessInfo.processInfo.arguments.contains("-demo") }
    #else
    private let demo = false
    #endif

    /// À chaque passage au premier plan.
    func reveille() async {
        guard await ouvre() else { return }
        await Moteur.fuseau()
        await verifieLeJour()
        // Le conseil du jour suit l'heure, même sans nouvelle mesure
        let v = version
        if let s = await Moteur.page("bienetre"), v == version { soin = s }
        await Rappels.ici.videLaFile()
        await suitTraitements()
        await DossierSang.ici.scrute()
        await actualise()
    }

    private func verifieLeJour() async {
        guard ouverte, jour != Jour.aujourdhui else { return }
        jour = Jour.aujourdhui
        derniere = nil
        await relit()
    }

    /// Appli restée ouverte à l'écran quand le jour change.
    func suitLeJour() async {
        for await _ in NotificationCenter.default.notifications(named: .NSCalendarDayChanged).map({ _ in () }) where UIApplication.shared.applicationState == .active { await reveille() }
    }

    /// Une seule ouverture à la fois : deux au premier lancement fabriqueraient deux clés.
    func ouvre() async -> Bool {
        if ouverte { return true }
        if let t = ouverture { return await t.value }
        let t = Task { await ouvreCoffre() }
        ouverture = t
        defer { ouverture = nil }
        return await t.value
    }
    private var ouverture: Task<Bool, Never>?

    private func ouvreCoffre() async -> Bool {
        do {
            let r = try await Moteur.ouvre()
            if r.perdu.b { d.removeObject(forKey: "dernierToutLu") }
            if r.traitementsPerdus.b { message = "Vos traitements n'ont pas pu être relus. Le fichier est mis de côté, il n'est pas effacé." }
            ouverte = true
            await Rappels.ici.videLaFile()
            await relit()
            // Déjà lu une fois, ou un appareil est relié : Santé a déjà été demandée
            etat = !vide || AppModel.shared.anyPaired || demo ? .pret : await health.dejaDemande() ? .pret : .aAutoriser
            return true
        } catch { etat = .bloque(error.localizedDescription); return false }
    }

    /// Bouton « Autoriser Santé ».
    func autorise() async {
        etat = .pret
        await actualise(force: true)
    }

    /// Relit Santé : les derniers jours, ou tout l'historique la première fois puis une fois par mois.
    func actualise(force: Bool = false) async {
        if let t = tache { await t.value; return }
        guard ouverte, etat == .pret, force || derniere.map({ Date().timeIntervalSince($0) > 300 }) ?? true else { return }
        let t = Task { await lit() }
        tache = t
        await t.value
        tache = nil
    }

    private func lit() async {
        defer { etape = nil; reprise = false }
        erreur = nil
        do {
            #if DEBUG
            if demo { resume = try await Moteur.sante(Demo.sante(), depuis: nil); derniere = Date(); await relit(); return }
            #endif
            guard health.available else { throw Erreur("Santé n'existe pas sur cet appareil.") }
            etape = "Accès à Santé…"
            try await health.authorize()
            let cal = Calendar.current, auj = cal.startOfDay(for: Date())
            let dernierTout = d.object(forKey: "dernierToutLu") as? Date
            // Une version qui lit de nouvelles mesures relit l'historique une fois
            let tout = vide || d.integer(forKey: "lecture") < Self.lecture || dernierTout.map { Date().timeIntervalSince($0) > 30 * 86_400 } ?? true
            // La première fois, les quatre derniers mois d'abord : l'essentiel s'affiche vite, l'historique suit
            let semaine = cal.date(byAdding: .day, value: -7, to: auj)!
            let debut = vide ? cal.date(byAdding: .month, value: -4, to: auj)! : min(semaine, recu.map { cal.startOfDay(for: cal.date(byAdding: .day, value: -1, to: $0)!) } ?? semaine)
            try await range(depuis: debut)
            derniere = Date()
            if tout {
                reprise = true
                try await range(depuis: nil)
                if !vide { d.set(Date(), forKey: "dernierToutLu"); d.set(Self.lecture, forKey: "lecture") }
            }
        } catch is CancellationError {} catch { erreur = error.localizedDescription }
    }

    private func range(depuis: Date?) async throws {
        // Une nuit commence la veille : lue avec un jour de marge
        let since = depuis.map { Calendar.current.date(byAdding: .day, value: -1, to: $0)! } ?? health.store.earliestPermittedSampleDate()
        let p = try await health.paquet(since: since) { [weak self] s in self?.etape = s }
        etape = "Calculs…"
        _ = try await Moteur.sante(p.xml, depuis: depuis.map(Jour.texte))
        await relit()
    }

    /// Redemande tout au moteur (rapide : rien n'est relu dans Santé).
    func relit() async {
        @Sendable func a(_ m: String, _ p: [String: Any] = [:]) async -> J { (try? await Moteur.appel(m, p)) ?? J() }
        resume = await a("etat")
        async let x = a("sante.mesures"), y = a("sante.tendances"), z = a("analyse"), s = a("sang"), k = a("sport.bilan", ["periode": "month"]), r = a("repas.sante", ["periode": "week"]), w = a("sante.montre")
        let neuf = await (x, y, z, s, k, r)
        // Après l'analyse, qu'il reprend sans la refaire ; montrés ensemble, pour ne jamais conseiller sur les mesures d'avant
        let conseil = await a("bienetre")
        montre = await w
        (sante, suite, analyse, sang, sport, repas) = neuf
        soin = conseil
        // Lus en dernier : une prise notée pendant le calcul ne doit pas réapparaître « à prendre »
        await suitTraitements(programme: false)
        if !vide { Pousse.prevoit(soin) }
        version += 1
        confieLeBilan()
    }

    /// Relit seulement les traitements, et aligne les rappels. [siOuvert] : réponse à une notification, sans ouvrir les données exprès.
    func suitTraitements(siOuvert: Bool = false, programme: Bool = true) async {
        guard ouverte else { return }
        if siOuvert { await Rappels.ici.videLaFile() }
        tourTraitements += 1
        let tour = tourTraitements, page = await Moteur.page("traitement.page"), liste = await Moteur.page("traitement.liste")?.t
        if programme { Rappels.ici.programme() }
        // Deux lectures peuvent se croiser : seule la dernière demandée s'affiche
        guard tour == tourTraitements else { return }
        if let page, !page.nul { traitement = page }
        listeTraitements = liste ?? listeTraitements
    }

    /// Une action sur un traitement : rien d'autre n'a besoin d'être recalculé.
    @discardableResult
    func soigne(_ methode: String, _ a: [String: Any] = [:], dit: String? = nil) async -> J? {
        guard await ouvre() else { return nil }
        do {
            let r = try await Moteur.appel("traitement." + methode, a)
            await suitTraitements()
            if let dit { message = dit }
            return r
        } catch { message = error.localizedDescription; return nil }
    }

    /// Une action de la personne, puis tout se recalcule ; l'erreur s'affiche en haut.
    @discardableResult
    func fait(_ methode: String, _ a: [String: Any] = [:], dit: String? = nil) async -> J? {
        guard await ouvre() else { return nil }
        do {
            let r = try await Moteur.appel(methode, a)
            await relit()
            if let dit { message = dit }
            return r
        } catch { message = error.localizedDescription; return nil }
    }

    /// Récupération, entraînement et nuit pour le widget, qui n'a pas le moteur.
    private func confieLeBilan() {
        guard let recu, Jour.cal.isDateInToday(recu) else { return }
        func note(_ x: J, _ sur: Double) -> Partage.Note? {
            guard !x.nul else { return nil }
            let v = x.score.d
            return .init(valeur: v.map { sur == 100 ? nombre($0) : "× " + nombre($0 / 100, 1) } ?? x.mot.t, mot: v == nil ? "" : x.mot.t, part: v.map { min(1, $0 / sur) })
        }
        let bouts = BoutNuit.lit(sante.nuit).filter { ![.eveil, .auLit].contains($0.phase) }
        let nuit = sante.nuit.jour.dt.map(Jour.cal.isDateInToday) ?? false ? bouts.reduce(0) { $0 + $1.minutes } : 0
        let b = Partage.Bilan(date: recu, recuperation: note(analyse.recuperation, 100), charge: note(analyse.charge, 200), nuit: nuit > 0 ? nuit : nil)
        let avant = Partage.bilan
        guard b != avant else { return }
        Partage.bilan = b
        // iOS compte les mises à jour : seulement si ce qui se voit a changé
        var pareil = b; pareil.date = avant?.date ?? .distantPast
        if pareil != avant || !(avant.map { Jour.cal.isDateInToday($0.date) } ?? false) { WidgetCenter.shared.reloadAllTimelines() }
    }

    /// Appli réveillée par Santé (une nuit, une séance, des pas) : le bilan du widget suit, au plus deux fois par heure.
    func auFond() async {
        guard UIApplication.shared.isProtectedDataAvailable, await ouvre() else { return }
        // Les rappels se prolongent ainsi sans ouvrir l'appli
        await suitTraitements(); await Rappels.ici.attend()
        guard !vide, etat == .pret, recu.map({ Date().timeIntervalSince($0) > 25 * 60 }) ?? true else { return }
        await verifieLeJour()
        await actualise(force: true)
    }

    /// Efface ce que l'appli a gardé, et relit Santé.
    func recommence() async {
        guard tache == nil else { return }
        do { _ = try await Moteur.appel("sante.efface"); d.removeObject(forKey: "dernierToutLu"); await relit(); await actualise(force: true) } catch { erreur = error.localizedDescription }
    }
}

/// Pages ouvertes depuis un onglet.
enum Lieu: Hashable { case famille(String), mesure(String), nuit, analyses, sport, repas, conseils, forme, bouger, sang, traitements, traitement(String), medicaments, montre, muscu }

extension View {
    /// Une page restée ouverte sur « aujourd'hui » passe au jour suivant à minuit ; celle ouverte sur un autre jour n'y bouge pas.
    func suitLeJour(_ jour: Binding<Date>) -> some View { onChange(of: Modele.ici.jour) { avant, neuf in if jour.wrappedValue == avant { jour.wrappedValue = neuf } } }

    func lieux() -> some View {
        navigationDestination(for: Lieu.self) { l in
            switch l {
            case .famille(let f): PageFamille(famille: .de(f))
            case .mesure(let c): PageMesure(cle: c)
            case .nuit: PageNuit()
            case .analyses: Analyses()
            case .sport: Sport()
            case .repas: Repas()
            case .conseils: Conseils()
            case .forme: PageForme()
            case .bouger: PageBouger()
            case .sang: Sang()
            case .traitements: PageTraitements()
            case .traitement(let id): PageTraitement(id: id)
            case .medicaments: PageMedicaments()
            case .montre: PageMontre()
            case .muscu: PageMuscu()
            }
        }
    }
}
