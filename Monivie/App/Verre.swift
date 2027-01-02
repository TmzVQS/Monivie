// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
import SwiftUI

// Couleurs vives et relief de verre : le même fichier sur Mac et iPhone (copié par Moteur/reprend.py du dépôt iPhone).
// `Teinte.attention` et ses sœurs sont assombries pour rester lisibles en texte ; tout ce qui est dessiné (anneaux, barres, points, icônes) passe par `.vif`.
// Le relief est peint (dégradés, reflets) et non fait de `glassEffect` : des dizaines de vrais verres dans une page qui défile la ralentiraient.

#if os(macOS)
typealias CouleurSysteme = NSColor
#else
typealias CouleurSysteme = UIColor
#endif

extension Color {
    /// Change teinte, saturation et luminosité, en clair (sombre = false) comme en sombre. Les gris restent tels quels.
    private func change(_ f: @escaping @Sendable (_ t: CGFloat, _ s: CGFloat, _ l: CGFloat, _ sombre: Bool) -> (CGFloat, CGFloat, CGFloat)) -> Color {
        let n = CouleurSysteme(self)
        #if os(macOS)
        return Color(nsColor: NSColor(name: nil) { a in
            var r = n
            a.performAsCurrentDrawingAppearance {
                guard let c = n.usingColorSpace(.sRGB), c.saturationComponent > 0.12 else { return }
                let (t, s, l) = f(c.hueComponent, c.saturationComponent, c.brightnessComponent, a.bestMatch(from: [.aqua, .darkAqua]) == .darkAqua)
                r = NSColor(hue: (t + 1).truncatingRemainder(dividingBy: 1), saturation: min(1, s), brightness: min(1, l), alpha: c.alphaComponent)
            }
            return r
        })
        #else
        return Color(uiColor: UIColor { a in
            let c = n.resolvedColor(with: a)
            var t: CGFloat = 0, s: CGFloat = 0, l: CGFloat = 0, o: CGFloat = 0
            guard c.getHue(&t, saturation: &s, brightness: &l, alpha: &o), s > 0.12 else { return c }
            let (t2, s2, l2) = f(t, s, l, a.userInterfaceStyle == .dark)
            return UIColor(hue: (t2 + 1).truncatingRemainder(dividingBy: 1), saturation: min(1, s2), brightness: min(1, l2), alpha: o)
        })
        #endif
    }

    /// La même couleur, un peu plus loin sur le cercle des teintes.
    func voisine(_ d: CGFloat) -> Color { change { t, s, l, _ in (t + d, s, l) } }

    /// Lumières de fond : un orange poussé vers le vert deviendrait olive, il reste dans le doré.
    func alentour(_ d: CGFloat) -> Color { change { t, s, l, _ in (t + (t > 0.03 && t < 0.2 ? d * 0.3 : d), s, l) } }

    /// La version à dessiner, jamais à écrire en petit : franche et lumineuse.
    var vif: Color {
        if self == Teinte.attention { return Teinte.ambre }
        if self == Teinte.bien { return Teinte.emeraude }
        if self == Teinte.mal { return Teinte.corail }
        return change { t, s, l, _ in
            // Les verts et les cyans paraissent vite fluorescents : ils montent moins haut
            let haut: CGFloat = t > 0.2 && t < 0.55 ? 0.84 : 1
            return (t, s, max(l, l + (haut - l) * 0.85))
        }
    }
    /// Plus clair, vers la lumière : le haut d'une forme éclairée.
    var eclat: Color { vif.change { t, s, l, _ in (t > 0.03 && t < 0.13 ? t + 0.025 : t - 0.015, s * 0.72, l + 0.12) } }
    /// Pour les très grands chiffres : plus vif que le texte courant, encore bien lisible sur une carte claire.
    var grand: Color { self == Teinte.attention ? Teinte.deux(0xea6a00, 0xffb224) : self == Teinte.bien ? Teinte.deux(0x149a41, 0x3ddc6b) : self == Teinte.mal ? Teinte.deux(0xe8322a, 0xff6961) : self }
    /// Une forme éclairée par le haut.
    var relief: LinearGradient { LinearGradient(colors: [eclat, vif], startPoint: .topLeading, endPoint: .bottomTrailing) }
}

extension Teinte {
    static let ambre = deux(0xffa200, 0xffb224), emeraude = deux(0x2bc95a, 0x3ddc6b), corail = deux(0xff453a, 0xff5f55)
}

/// Arc épais en verre teinté : piste translucide, couleur éclairée, reflet sur la tranche et lueur autour.
struct ArcVerre: View {
    /// Part remplie, de 0 à 1 ; nil : piste seule.
    let part: Double?
    let couleur: Color
    let trait: CGFloat
    /// Longueur de la piste (0,75 : jauge ouverte en bas) et angle du départ.
    var tour = 1.0
    var depart = -90.0
    var lueur = true
    var body: some View {
        ZStack {
            arc(1, trait).foregroundStyle(couleur.vif.opacity(0.17))
            // Le creux de la piste : un filet sombre dedans, un filet clair dehors
            arc(1, 0.8).padding(-trait / 2 + 0.6).foregroundStyle(LinearGradient(colors: [couleur.vif.opacity(0.35), .white.opacity(0.5)], startPoint: .top, endPoint: .bottom))
            if let part {
                let p = min(1, max(0.012, part))
                arc(p, trait).foregroundStyle(couleur.relief).shadow(color: couleur.vif.opacity(lueur ? 0.45 : 0), radius: trait * 0.55, y: trait * 0.22)
                // Ombre douce sur le bord intérieur, reflet sur le bord extérieur : l'épaisseur du verre
                arc(p, trait * 0.2).padding(trait * 0.3).foregroundStyle(couleur.voisine(-0.03).opacity(0.28))
                arc(p, trait * 0.2).padding(-trait * 0.24).foregroundStyle(LinearGradient(colors: [.white.opacity(0.85), .white.opacity(0.22)], startPoint: .top, endPoint: .bottom))
            }
        }
    }
    private func arc(_ p: Double, _ l: CGFloat) -> some View { Circle().trim(from: 0, to: tour * p).stroke(style: StrokeStyle(lineWidth: l, lineCap: .round)).rotationEffect(.degrees(depart)) }
}

/// Barre remplie, en tube de verre.
struct BarreVerre: View {
    let part: Double, couleur: Color
    var haut: CGFloat = 8
    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(couleur.vif.opacity(0.16)).overlay { Capsule().strokeBorder(couleur.vif.opacity(0.14), lineWidth: 0.6) }
                if part > 0 {
                    Capsule().fill(LinearGradient(colors: [couleur.vif, couleur.eclat], startPoint: .leading, endPoint: .trailing))
                        .overlay(alignment: .top) { Capsule().fill(LinearGradient(colors: [.white.opacity(0.75), .white.opacity(0.1)], startPoint: .top, endPoint: .bottom)).frame(height: haut * 0.36).padding(.horizontal, haut * 0.4).padding(.top, haut * 0.1) }
                        .frame(width: max(haut, g.size.width * min(1, part))).shadow(color: couleur.vif.opacity(0.4), radius: haut * 0.45, y: haut * 0.2)
                }
            }
        }.frame(height: haut).accessibilityHidden(true)
    }
}

/// Repère posé sur une échelle : une goutte de verre.
struct PointVerre: View {
    let couleur: Color
    var taille: CGFloat = 18
    var body: some View {
        Circle().fill(RadialGradient(colors: [couleur.eclat, couleur.vif], center: .init(x: 0.35, y: 0.28), startRadius: 0, endRadius: taille * 0.6))
            .overlay(alignment: .top) { Ellipse().fill(LinearGradient(colors: [.white.opacity(0.9), .white.opacity(0)], startPoint: .top, endPoint: .bottom)).frame(width: taille * 0.5, height: taille * 0.32).padding(.top, taille * 0.14) }
            .overlay { Circle().strokeBorder(.white, lineWidth: taille * 0.11) }
            .frame(width: taille, height: taille).shadow(color: couleur.vif.opacity(0.5), radius: taille * 0.2, y: taille * 0.1)
    }
}

/// Un mot sur sa couleur : le texte garde la couleur normale, toujours lisible.
struct MotVerre: View {
    let mot: String, couleur: Color
    var body: some View {
        Text(mot).multilineTextAlignment(.center).padding(.horizontal, 9).padding(.vertical, 3)
            .background { Capsule().fill(couleur.vif.opacity(0.22)).overlay { Capsule().strokeBorder(LinearGradient(colors: [.white.opacity(0.7), couleur.vif.opacity(0.35)], startPoint: .top, endPoint: .bottom), lineWidth: 0.8) } }
    }
}

extension View {
    /// Symbole blanc dans une bille de verre colorée.
    func billeVerre(_ c: Color, _ taille: CGFloat) -> some View {
        foregroundStyle(.white).shadow(color: .black.opacity(0.25), radius: 1, y: 0.5).frame(width: taille, height: taille).background {
            Circle().fill(LinearGradient(colors: [c.vif, c.vif.voisine(-0.02), c.grand], startPoint: .topLeading, endPoint: .bottomTrailing))
                .overlay(alignment: .top) { Ellipse().fill(LinearGradient(colors: [.white.opacity(0.6), .white.opacity(0)], startPoint: .top, endPoint: .bottom)).frame(width: taille * 0.72, height: taille * 0.42).padding(.top, taille * 0.04) }
                .overlay { Circle().strokeBorder(LinearGradient(colors: [.white.opacity(0.85), .white.opacity(0.15)], startPoint: .top, endPoint: .bottom), lineWidth: max(0.8, taille * 0.025)) }
                .shadow(color: c.vif.opacity(0.4), radius: taille * 0.12, y: taille * 0.06)
        }
    }
    /// Fond d'une carte : translucide, pour que la lumière de la page passe, avec un bord éclairé par le haut.
    func fondCarte(_ rayon: CGFloat = 22) -> some View { modifier(FondCarte(rayon: rayon)) }
}

private struct FondCarte: ViewModifier {
    let rayon: CGFloat
    @Environment(\.colorScheme) private var mode
    @Environment(\.accessibilityReduceTransparency) private var sobre
    func body(content: Content) -> some View {
        let f = RoundedRectangle(cornerRadius: rayon, style: .continuous), nuit = mode == .dark
        content
            .background { f.fill(Teinte.carte.opacity(sobre ? 1 : nuit ? 0.72 : 0.78)).background { f.fill(.black.opacity(nuit ? 0.2 : 0.05)).offset(y: 3).blur(radius: 7) } }
            .overlay { f.strokeBorder(LinearGradient(colors: [.white.opacity(nuit ? 0.28 : 1), .white.opacity(nuit ? 0.05 : 0.35)], startPoint: .top, endPoint: .bottom), lineWidth: 1).allowsHitTesting(false) }
    }
}
