import UIKit
import SwiftUI
#if canImport(FoundationModels)
import FoundationModels
#endif

/// L'IA d'Apple, sur cet iPhone : elle met en phrases des faits déjà calculés par le moteur. Rien ne part sur Internet.
/// Un nombre absent des faits rend la réponse suspecte : elle est refaite une fois, puis écartée.
enum IA {
    /// Cet iPhone pourra-t-il un jour répondre ? Sinon l'assistant n'est pas montré du tout.
    @MainActor static var possible: Bool { if case .impossible = dispo { false } else { true } }

    enum Dispo: Equatable { case prete, aActiver, seTelecharge, impossible(String) }

    @MainActor static var dispo: Dispo {
        #if canImport(FoundationModels)
        if #available(iOS 26, *) {
            switch SystemLanguageModel.default.availability {
            case .available: return SystemLanguageModel.default.supportsLocale(Locale(identifier: "fr_FR")) ? .prete : .impossible("L'IA de cet \(appareil) ne parle pas encore français.")
            case .unavailable(.appleIntelligenceNotEnabled): return .aActiver
            case .unavailable(.modelNotReady): return .seTelecharge
            default: return .impossible("L'IA d'Apple n'est pas disponible sur cet \(appareil).")
            }
        }
        #endif
        return .impossible("L'IA d'Apple demande iOS 26 ou plus récent.")
    }

    static let regles = """
    Tu aides une personne à comprendre ses propres données de santé, dans l'application Moni-vie. Réponds en français simple, en la vouvoyant, sans jargon, sans titre et sans tableau.
    Utilise uniquement les FAITS fournis. Les CONSEILS GÉNÉRAUX, quand il y en a, en font partie : propose-les. Écris les nombres en chiffres, exactement comme dans les faits, avec leur unité. Ne calcule rien, n'invente aucun nombre, aucune date et aucun événement.
    Les faits disent déjà si un résultat est trop haut, trop bas, trop court, normal, assez ou stable : reprends exactement ces mots, sans les changer. Quand ils ne le disent pas, donne la valeur et son évolution, sans juger.
    Seules les prises de sang ont des valeurs de référence.
    Réponds seulement à la question. Si les faits ne permettent pas d'y répondre, dis-le en une seule phrase, et rien d'autre.
    Ne pose jamais de diagnostic, ne conseille aucun médicament, aucun complément et aucune dose. Conseille d'en parler au médecin seulement pour un résultat TROP HAUT, TROP BAS ou élevé.
    """

    /// Les repères en majuscules des faits, remis en écriture normale.
    private static func propre(_ t: String) -> String {
        [("TROP HAUT", "trop haut"), ("TROP BAS", "trop bas"), ("AMÉLIORATION", "amélioration"), ("MOINS BIEN", "moins bien")].reduce(t.trimmingCharacters(in: .whitespacesAndNewlines)) { $0.replacingOccurrences(of: $1.0, with: $1.1) }
    }

    /// Réponse vérifiée, ou une erreur à montrer.
    static func repond(_ demande: String, faits: String, deja: [String] = []) async throws -> String {
        #if canImport(FoundationModels)
        if #available(iOS 26, *) {
            var consigne = "FAITS\n\(faits)\n\nDEMANDE\n\(demande)"
            for essai in 0..<2 {
                let s = LanguageModelSession(model: SystemLanguageModel(guardrails: .permissiveContentTransformations), instructions: regles)
                let r: String
                do { r = try await s.respond(to: consigne, options: GenerationOptions(temperature: essai == 0 ? 0.1 : 0.5, maximumResponseTokens: 700)).content }
                catch is CancellationError { throw CancellationError() }
                catch { throw Erreur("L'IA de cet \(appareil) n'a pas pu répondre à cette demande. Essayez de la formuler autrement.") }
                let faux = try await Moteur.appel("ia.verifie", ["texte": r, "faits": faits + "\n" + demande]).textes
                let repete = deja.contains(propre(r))
                if faux.isEmpty, !repete || essai == 1 { return propre(r) }
                if faux.isEmpty { consigne += "\n\nCette réponse a déjà été donnée à une autre question. Réponds précisément à celle-ci."; continue }
                consigne += "\n\nAttention : ceci n'est pas dans les faits, ne l'écris pas, et garde tous les nombres en chiffres : \(faux.joined(separator: " ; "))."
            }
            throw Erreur("L'IA a écrit un chiffre ou un jugement qui n'est pas dans vos données : sa réponse n'est pas affichée. Posez la question autrement.")
        }
        #endif
        throw Erreur("L'IA de cet \(appareil) n'est pas disponible.")
    }
}

/// Pourquoi l'IA n'est pas là, et quoi faire.
struct IAAbsente: View {
    var body: some View {
        switch IA.dispo {
        case .prete: EmptyView()
        case .aActiver:
            Text("Pour des explications écrites sur cet \(appareil), activez Apple Intelligence : Réglages › Apple Intelligence et Siri.").foregroundStyle(.secondary)
        case .seTelecharge: Text("Apple Intelligence se télécharge encore : réessayez dans quelques minutes.").foregroundStyle(.secondary)
        case .impossible(let t): Text(t).foregroundStyle(.secondary)
        }
    }
}

struct MentionIA: View {
    var body: some View { Label("Écrit par l'IA de cet \(appareil), sans Internet. Elle peut se tromper : vos chiffres font foi, votre médecin aussi.", systemImage: "sparkles").font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
}

/// Les faits donnés à l'IA, pour vérifier sa réponse.
struct FaitsUtilises: View {
    let t: String
    @State private var ouvert = false
    var body: some View {
        DisclosureGroup("Faits utilisés", isExpanded: $ouvert) { Text(t.trimmingCharacters(in: .whitespacesAndNewlines)).font(.callout).foregroundStyle(.secondary).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true).padding(.top, 4) }.font(.callout)
    }
}

/// Texte de l'IA : « **gras** » et listes simples.
struct TexteIA: View {
    let t: String
    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            ForEach(Array(t.split(separator: "\n", omittingEmptySubsequences: true).enumerated()), id: \.offset) { _, l in
                let l = l.trimmingCharacters(in: .whitespaces), puce = l.hasPrefix("- ") || l.hasPrefix("* ") || l.hasPrefix("• ")
                let x = (puce ? String(l.dropFirst(2)) : l).trimmingCharacters(in: CharacterSet(charactersIn: "# "))
                HStack(alignment: .firstTextBaseline, spacing: 7) {
                    if puce { Text("•").foregroundStyle(.secondary) }
                    Text((try? AttributedString(markdown: x)) ?? AttributedString(x)).fixedSize(horizontal: false, vertical: true)
                }
            }
        }.textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
    }
}

// ---------- Assistant ----------

/// Questions sur ses propres données. La conversation n'est pas enregistrée.
@MainActor @Observable
final class Conversation {
    static let ici = Conversation()
    struct Echange: Identifiable { let id = UUID(); let question: String; var reponse: String?; var erreur: String?; var fixe = false; var faits = "" }
    var l: [Echange] = []
    var enCours: Task<Void, Never>?

    func pose(_ q: String) {
        let q = q.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty, enCours == nil else { return }
        let avant = l.last { $0.reponse != nil }
        let e = Echange(question: q)
        // Une réponse déjà donnée à une autre question n'est pas une réponse
        let deja = l.filter { !$0.fixe && $0.question != q }.compactMap(\.reponse)
        l.append(e)
        enCours = Task {
            defer { enCours = nil }
            do {
                // Diagnostic, traitement, urgence : réponse écrite d'avance, jamais par l'IA
                if let t = try await Moteur.appel("ia.limite", ["question": q]).s {
                    if let i = l.firstIndex(where: { $0.id == e.id }) { l[i].reponse = t; l[i].fixe = true }
                    return
                }
                // La réponse précédente n'est pas redonnée à l'IA : elle la recopiait. Le moteur retrouve seul le sujet d'une suite (« Et hier ? »).
                let f = try await Moteur.appel("ia.faits", ["question": q, "avant": avant?.question ?? ""])
                guard let tout = f.s else {
                    if let i = l.firstIndex(where: { $0.id == e.id }) { l[i].reponse = "Je ne réponds qu'à partir de vos données : sommeil, activité et sport, cœur et tension, poids, repas et prises de sang. Dites-moi laquelle vous intéresse, par exemple « Comment évolue mon poids ? »."; l[i].fixe = true }
                    return
                }
                let x = tout.components(separatedBy: "BUT : "), faits = x[0]
                let r = try await IA.repond(q + "\n(Ce qu'il faut faire : \(x.last!.trimmingCharacters(in: .whitespacesAndNewlines)))", faits: faits, deja: deja)
                if let i = l.firstIndex(where: { $0.id == e.id }) { l[i].reponse = r; l[i].faits = faits }
            } catch { if let i = l.firstIndex(where: { $0.id == e.id }) { if Task.isCancelled { l.remove(at: i) } else { l[i].erreur = error.localizedDescription } } }
        }
    }
}

struct Assistant: View {
    @Bindable private var c = Conversation.ici
    @State private var texte = ""
    @FocusState private var saisie: Bool
    private let idees = ["Résume ma semaine en quelques phrases.", "Comment évolue mon sommeil ?", "Qu'est-ce qui a changé dans ma dernière prise de sang ?", "Est-ce que je bouge assez en ce moment ?", "Quels points noter pour mon prochain rendez-vous chez le médecin ?"]

    var body: some View {
        ScrollViewReader { p in
            Defile(couleur: Teinte.assistant) {
                if IA.dispo != .prete { Carte(titre: "Posez vos questions", symbole: "sparkles", couleur: Teinte.assistant) { IAAbsente() } }
                else if c.l.isEmpty {
                    Text("Il répond à partir de vos mesures, de vos séances, de vos repas et de vos prises de sang. Tout se passe sur cet \(appareil), sans Internet, et la conversation n'est pas gardée.").foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                    ForEach(idees, id: \.self) { i in Button { c.pose(i) } label: { Label(i, systemImage: "text.bubble").multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading).padding(14).fondCarte(16) }.buttonStyle(.carte).demie() }
                }
                ForEach(c.l) { e in
                    Text(e.question).padding(.horizontal, 14).padding(.vertical, 9).background(Teinte.assistant.opacity(0.18), in: .rect(cornerRadius: 18)).frame(maxWidth: .infinity, alignment: .trailing).padding(.leading, 50)
                    if let r = e.reponse { Carte { TexteIA(t: r); if !e.fixe { MentionIA(); FaitsUtilises(t: e.faits) } } }
                    else if let x = e.erreur { Label(x, systemImage: "exclamationmark.bubble").foregroundStyle(.secondary) }
                    else { HStack(spacing: 8) { ProgressView(); Text("Réflexion sur cet \(appareil)…").foregroundStyle(.secondary) } }
                }
                Color.clear.frame(height: 1).id("fin")
            }
            .scrollDismissesKeyboard(.interactively)
            .onChange(of: c.l.last?.reponse) { withAnimation { p.scrollTo("fin") } }
            .onChange(of: c.l.count) { withAnimation { p.scrollTo("fin") } }
        }
        .safeAreaInset(edge: .bottom) { if IA.dispo == .prete { champ } }
        .navigationTitle("Assistant")
        .toolbar { if !c.l.isEmpty { ToolbarItem(placement: .primaryAction) { Button { c.enCours?.cancel(); c.l = [] } label: { Label("Nouvelle conversation", systemImage: "square.and.pencil") } } } }
    }

    private var champ: some View {
        HStack(spacing: 10) {
            TextField("Une question sur vos données…", text: $texte, axis: .vertical).lineLimit(1...4).focused($saisie).submitLabel(.send)
            if c.enCours != nil { Button { c.enCours?.cancel() } label: { Image(systemName: "stop.circle.fill").font(.title) }.accessibilityLabel("Arrêter") }
            else { Button { c.pose(texte); texte = ""; saisie = false } label: { Image(systemName: "arrow.up.circle.fill").font(.title).foregroundStyle(texte.isEmpty ? Color.secondary : Teinte.assistant) }.disabled(texte.isEmpty).accessibilityLabel("Envoyer") }
        }.padding(.leading, 16).padding(.trailing, 8).padding(.vertical, 7).verre(24).frame(maxWidth: 760).padding(.horizontal, 16).padding(.bottom, 8)
    }
}
