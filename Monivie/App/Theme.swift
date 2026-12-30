import Charts
import SwiftUI
import UIKit

/// Couleurs et briques de l'appli : les mêmes que DomoTech sur Mac, à la taille de l'iPhone.
enum Teinte {
    static func deux(_ clair: UInt32, _ sombre: UInt32) -> Color {
        Color(uiColor: UIColor { a in
            let c = a.userInterfaceStyle == .dark ? sombre : clair
            return UIColor(red: CGFloat(c >> 16 & 255) / 255, green: CGFloat(c >> 8 & 255) / 255, blue: CGFloat(c & 255) / 255, alpha: 1)
        })
    }
    static let fond = deux(0xf2f2f7, 0x000000)
    static let carte = deux(0xffffff, 0x1c1c1e)
    static let trait = deux(0xe3e3e8, 0x3f3f42)
    static let piste = deux(0xe8e8ed, 0x3a3a3c)
    static let bien = deux(0x1f8a3b, 0x30d158)
    static let attention = deux(0xb85f00, 0xff9f0a)
    static let mal = deux(0xd12c22, 0xff6961)

    /// Séries des graphiques : même ordre fixe que l'appli Rust (`look.rs`).
    static let series: [Color] = [deux(0x257de0, 0x338ced), deux(0xf47230, 0xe76624), deux(0x00b894, 0x00a888), deux(0xf2a600, 0xd28e05), deux(0xee7fac, 0xe24d8b), deux(0x008a17, 0x0aac23), deux(0x6a4ce2, 0x9887ef), deux(0xec4647, 0xeb6263)]
    static func serie(_ i: Int) -> Color { i < series.count ? series[max(0, i)] : deux(0xb4bac3, 0x5b616b) }

    // Une couleur par page
    static let sang = deux(0xc8102e, 0xff5a5f), assistant = deux(0x0a7ea4, 0x40c8e0), analyses = deux(0x8944ab, 0xbf5af2)
    static let sport = deux(0xd95f00, 0xff9f0a), repas = deux(0x1f8f3a, 0x30d158)
    static let bouger = deux(0xe5174f, 0xff375f), exercice = deux(0x3f9b0b, 0x92e82a), debout = deux(0x0a9fb5, 0x40cbe0)
    // Phases de sommeil (palette vérifiée pour les daltoniens, en clair et en sombre)
    static let profond = deux(0x4a3aa7, 0x7a6bf0), paradoxal = deux(0x1baf7a, 0x199e70), leger = deux(0x2a78d6, 0x3987e5), eveil = deux(0xeb6834, 0xd95926)
}

/// Familles de mesures, dans l'ordre et avec les couleurs de l'app Santé.
struct Famille: Identifiable, Hashable {
    let id, nom, symbole: String
    let couleur: Color
    /// Ce qu'on y trouve, en une phrase ; et les mesures à regarder d'abord.
    var phrase: String { Self.textes[id]?.0 ?? "" }
    var essentiel: [String] { Self.textes[id]?.1 ?? [] }
    private static let textes: [String: (String, [String])] = [
        "activite": ("Tout ce que vous bougez dans la journée, même sans faire de sport.", ["steps", "active_min", "active_kcal", "distance"]),
        "coeur": ("Comment votre cœur se comporte au repos, à l'effort et la nuit.", ["hr_resting", "hrv_sdnn", "systolic", "vo2max"]),
        "sommeil": ("Combien de temps vous dormez, et de quoi vos nuits sont faites.", ["sleep_total", "sleep_deep", "sleep_rem", "sleep_awake"]),
        "corps": ("Votre poids et ce qui le compose. Regardez la tendance, pas le chiffre du jour.", ["weight", "fat_ratio", "muscle_mass", "bmi"]),
        "vitaux": ("Respiration et température : elles bougent peu, et une hausse nette mérite attention.", ["resp_rate", "skin_temp", "body_temp"]),
        "mobilite": ("Votre façon de marcher : vitesse, équilibre et régularité.", ["walk_speed", "walk_steadiness", "step_length"]),
        "nutrition": ("Ce que vous mangez et buvez, d'après vos applis de repas.", ["energy_in", "protein", "fiber", "hydration"]),
        "bienetre": ("Lumière du jour, bruit, humeur et moments de calme.", ["daylight", "mood", "mindful_min", "headphone_noise"]),
        "cycle": ("Vos règles et les signes notés autour.", ["menstruation", "basal_temp"]),
    ]
    static let toutes = [
        Famille(id: "activite", nom: "Activité", symbole: "flame.fill", couleur: Teinte.deux(0xe8501a, 0xff7a45)),
        Famille(id: "coeur", nom: "Cœur", symbole: "heart.fill", couleur: Teinte.deux(0xe8274b, 0xff4f6d)),
        Famille(id: "sommeil", nom: "Sommeil", symbole: "bed.double.fill", couleur: Teinte.deux(0x5b4fd0, 0x8f86ff)),
        Famille(id: "corps", nom: "Mensurations", symbole: "figure.arms.open", couleur: Teinte.deux(0xa03fc4, 0xc977ea)),
        Famille(id: "vitaux", nom: "Signes vitaux", symbole: "waveform.path.ecg", couleur: Teinte.deux(0x0f8fa3, 0x3fc3d8)),
        Famille(id: "mobilite", nom: "Mobilité", symbole: "figure.walk.motion", couleur: Teinte.deux(0xb8730a, 0xf0a53a)),
        Famille(id: "nutrition", nom: "Nutrition", symbole: "carrot.fill", couleur: Teinte.deux(0x2f8f3a, 0x4cd05f)),
        Famille(id: "bienetre", nom: "Bien-être", symbole: "brain.head.profile", couleur: Teinte.deux(0x1580a8, 0x5cc3ea)),
        Famille(id: "cycle", nom: "Suivi du cycle", symbole: "circle.dotted", couleur: Teinte.deux(0xc93d78, 0xf778a8)),
    ]
    static func de(_ id: String) -> Famille { toutes.first { $0.id == id } ?? toutes[0] }
}

// ---------- Briques communes ----------

/// Lumière de la page : sa couleur en haut, qui s'efface vers le bas.
struct FondPage: View {
    let couleur: Color
    @Environment(\.colorScheme) private var mode
    @Environment(\.accessibilityReduceTransparency) private var sobre
    var body: some View {
        ZStack(alignment: .top) {
            Teinte.fond
            if !sobre { LinearGradient(colors: [couleur.opacity(mode == .dark ? 0.38 : 0.22), couleur.opacity(0.08), .clear], startPoint: .top, endPoint: .bottom).frame(height: 420) }
        }.ignoresSafeArea().accessibilityHidden(true)
    }
}

/// Carte à toucher : elle s'enfonce un peu.
struct StyleCarte: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var calme
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.foregroundStyle(Color.primary).scaleEffect(calme || !configuration.isPressed ? 1 : 0.98).opacity(configuration.isPressed ? 0.85 : 1).animation(.snappy(duration: 0.15), value: configuration.isPressed)
    }
}
extension ButtonStyle where Self == StyleCarte { static var carte: StyleCarte { StyleCarte() } }

/// « ? » : une explication en français courant, à côté de ce qu'elle explique.
struct Explique: View {
    let titre, texte: String
    @State private var ouvert = false
    var body: some View {
        Button { ouvert = true } label: { Image(systemName: "questionmark.circle").foregroundStyle(.secondary).padding(8).contentShape(Rectangle()) }.buttonStyle(.plain).padding(-8).accessibilityLabel("Explication : \(titre)")
            .popover(isPresented: $ouvert) {
                ScrollView { VStack(alignment: .leading, spacing: 6) { Text(titre).font(.headline); Text(texte).font(.subheadline).fixedSize(horizontal: false, vertical: true) }.padding(18).frame(maxWidth: .infinity, alignment: .leading) }
                    .scrollBounceBehavior(.basedOnSize).frame(idealWidth: 320, maxWidth: 340).presentationCompactAdaptation(.popover)
            }
    }
}

extension View {
    /// Fond d'une carte.
    func fondCarte(_ rayon: CGFloat = 20) -> some View { background(Teinte.carte, in: .rect(cornerRadius: rayon, style: .continuous)) }
    /// Ce qui flotte au-dessus de la page : verre d'iOS 26 et plus récent, matière translucide avant.
    @ViewBuilder func verre(_ rayon: CGFloat) -> some View {
        if #available(iOS 26, *) { glassEffect(.regular, in: .rect(cornerRadius: rayon)) }
        else { background(.regularMaterial, in: .rect(cornerRadius: rayon)) }
    }
}

extension Font {
    /// Grands chiffres, arrondis comme dans Santé et Forme.
    static let chiffre = Font.system(.title2, design: .rounded).weight(.semibold)
}

struct Carte<C: View>: View {
    var titre: String?
    var symbole: String?
    var couleur: Color = .accentColor
    var note: String?
    /// Explication ouverte par le « ? » de l'en-tête.
    var aide: String?
    @ViewBuilder var contenu: C
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if let titre {
                HStack(spacing: 6) {
                    if let symbole { Image(systemName: symbole).foregroundStyle(couleur) }
                    Text(titre).font(.headline).fixedSize(horizontal: false, vertical: true)
                    if let aide { Explique(titre: titre, texte: aide) }
                    Spacer(minLength: 8)
                    if let note { Text(note).font(.caption).foregroundStyle(.secondary).multilineTextAlignment(.trailing) }
                }
            }
            contenu
        }
        .padding(16).frame(maxWidth: .infinity, alignment: .topLeading).fondCarte()
    }
}

/// Page qui défile, sur la lumière de sa couleur.
struct Defile<C: View>: View {
    var couleur: Color = .monivie
    @ViewBuilder var contenu: C
    /// « -decale 900 » : montre le bas d'une page dans les captures.
    private static var decale: CGFloat {
        #if DEBUG
        CGFloat(UserDefaults.standard.double(forKey: "decale"))
        #else
        0
        #endif
    }
    var body: some View {
        ScrollView { VStack(alignment: .leading, spacing: 14) { contenu }.padding(.horizontal, 16).padding(.top, 8 - Self.decale).padding(.bottom, 24).frame(maxWidth: 700).frame(maxWidth: .infinity) }
            .background { FondPage(couleur: couleur) }
    }
}

/// Deux colonnes ; une seule quand le texte est agrandi.
struct Paire<C: View>: View {
    @Environment(\.dynamicTypeSize) private var taille
    @ViewBuilder var contenu: C
    var body: some View { LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12, alignment: .top), count: taille.isAccessibilitySize ? 1 : 2), spacing: 12) { contenu } }
}

struct TitreGroupe: View {
    let t: String
    init(_ t: String) { self.t = t }
    var body: some View { Text(t).font(.title2.bold()).padding(.top, 10).accessibilityAddTraits(.isHeader) }
}

struct Barre: View {
    let part: Double, couleur: Color
    var body: some View { GeometryReader { g in ZStack(alignment: .leading) { Capsule().fill(Teinte.piste); Capsule().fill(couleur).frame(width: max(5, g.size.width * min(1, part))) } }.frame(height: 6).accessibilityHidden(true) }
}

/// « + 12 % », en couleur seulement si une hausse est bonne ou mauvaise.
struct Evolution: View {
    let v: Double
    var sens = 0
    var contre: String?
    var body: some View {
        let nul = abs(v) < 0.005
        let c: Color = nul || sens == 0 ? .secondary : (v > 0) == (sens > 0) ? Teinte.bien : Teinte.mal
        HStack(spacing: 3) {
            Image(systemName: nul ? "equal" : v > 0 ? "arrow.up.right" : "arrow.down.right").imageScale(.small)
            Text(nul ? "stable" : v >= 9.995 ? "× \(nombre(1 + v))" : "\(nombre(abs(v) * 100)) %")
            if let contre { Text(contre).foregroundStyle(Color.secondary) }
        }.font(.caption).foregroundStyle(c).lineLimit(1)
    }
}

/// Période affichée, flèches pour changer.
struct Navigation: View {
    let titre: String
    let dernier: Bool
    let bouge: (Int) -> Void
    var body: some View {
        HStack(spacing: 4) {
            Text(titre).font(.title3.bold()).lineLimit(2).minimumScaleFactor(0.8)
            Spacer(minLength: 8)
            Button { bouge(-1) } label: { Image(systemName: "chevron.left").frame(width: 36, height: 36) }.accessibilityLabel("Période d'avant")
            Button { bouge(1) } label: { Image(systemName: "chevron.right").frame(width: 36, height: 36) }.disabled(dernier).accessibilityLabel("Période d'après")
        }.fontWeight(.semibold)
    }
}

extension View {
    /// Doigt posé sur un graphique : la date dessous.
    func survol(_ d: Binding<Date?>) -> some View { chartXSelection(value: d) }
}

/// Bulle de survol.
struct Bulle: View {
    let titre: String
    var lignes: [String] = []
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(titre).font(.caption).foregroundStyle(.secondary)
            ForEach(lignes, id: \.self) { Text($0).font(.callout.weight(.semibold)) }
        }
        .padding(.horizontal, 9).padding(.vertical, 6).background(Teinte.carte, in: .rect(cornerRadius: 8)).overlay { RoundedRectangle(cornerRadius: 8).strokeBorder(Teinte.trait) }
        .shadow(color: .black.opacity(0.12), radius: 4, y: 1).fixedSize()
    }
}

struct LignePaire: View {
    let nom, valeur: String
    var body: some View {
        HStack(alignment: .firstTextBaseline) { Text(nom).foregroundStyle(.secondary); Spacer(minLength: 12); Text(valeur).fontWeight(.medium).monospacedDigit() }
    }
}
