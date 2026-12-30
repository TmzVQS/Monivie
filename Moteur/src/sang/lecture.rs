// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Lit le texte d'un compte rendu de laboratoire : une ligne par ligne imprimée, les colonnes séparées par une tabulation.
//! Rien n'est deviné : sans nombre, unité comprise et nom reconnu sur la même ligne (ou juste au-dessus), la ligne est laissée de côté.
//! Repris de Médifiche (`LabParser.kt`, `Units.kt`, `Catalog.kt`, `TextLayout.kt`), même auteur et même licence.

use super::{Analyte, Valeur, analyse, catalogue::TOUTES};
use chrono::{Datelike, NaiveDate};
use fancy_regex::Regex;
use std::sync::LazyLock;
use unicode_normalization::UnicodeNormalization;

/// À augmenter quand le lecteur sait lire de nouveaux documents : ceux qui n'avaient rien donné sont alors relus.
pub const VERSION: u32 = 1;

fn re(p: &str) -> Regex { Regex::new(p).expect("expression du lecteur") }
fn a(r: &Regex, s: &str) -> bool { r.is_match(s).unwrap_or(false) }

// ---------- Unités ----------

const L: &str = r"\s?/\s?";

static UNITE: LazyLock<String> = LazyLock::new(|| {
    let exp = r"10\s?[\^*x]?\s?(?:12|9|6|3|¹²|⁹|⁶|³)";
    // Les plus longues d'abord
    [
        format!(r"(?:m[lL]{L}min(?:{L}1[.,]73\s?(?:m\s?[²2]?)?)?"),
        format!(r"(?:mmol|[µμu]mol|nmol|pmol){L}(?:24\s?h|mol|[lL](?![a-z]))"),
        format!(r"mg{L}(?:mmol|g(?![a-zA-Z]))"),
        format!(r"(?:mg|g){L}24\s?h"),
        format!(r"g{L}100\s?m[lL]|(?:[µμu]g|mg|ng|pg|g|G){L}(?:d[lL]|m[lL]|[lL])"),
        format!(r"(?:[µμu]|m|k)?(?:UI|U|ui|IU){L}(?:m[lL]|[lL])"),
        format!(r"(?:[Gg]iga|GIGA|[Tt][eé]ra|TERA|T){L}[lL]"),
        format!(r"{exp}{L}(?:[lL]|mm\s?[3³]|[µμu][lL])"),
        format!(r"(?:M|millions?){L}mm\s?[3³]|/\s?mm\s?[3³]|/\s?[µμu][lL]"),
        format!(r"mEq{L}[lL]|mm{L}h|mm|fl|f[lL]|FL|[µμu]m?\s?[3³]|pg|%|sec(?:ondes?)?\.?|s)(?![\p{{L}}\d])"),
    ].join("|")
});
static UNITE_ICI: LazyLock<Regex> = LazyLock::new(|| re(&format!("^{}", *UNITE)));
static UNITE_RE: LazyLock<Regex> = LazyLock::new(|| re(&UNITE));

/// Unité écrite au tout début de `s`.
pub fn unite_au_debut(s: &str) -> Option<&str> { UNITE_ICI.find(s).ok().flatten().map(|m| m.as_str()) }

/// Forme unique d'une unité ; « G » (giga) et « g » (gramme) restent distincts.
pub fn norme(brut: &str) -> String {
    let mut s: String = brut.trim().trim_end_matches('.').replace('μ', "µ").split_whitespace().collect();
    if s.starts_with("umol") || s.starts_with("ug") || s.starts_with("uU") || s == "u3" || s == "/uL" || s == "/ul" { s = s.replacen('u', "µ", 1); }
    let l = s.to_lowercase();
    if l.starts_with("ml/min") { return "mL/min".into(); }
    if l.starts_with("10") && let Some((tete, fin)) = l.split_once('/') {
        let e = [("¹²", 12), ("⁹", 9), ("⁶", 6), ("³", 3)].iter().find(|(x, _)| tete.contains(x)).map(|x| x.1)
            .or_else(|| tete[2..].trim_start_matches(['^', '*', 'x']).parse().ok()).unwrap_or(0);
        return match (fin == "l", e) { (true, 9) | (false, 3) => "G/L".into(), (true, 12) | (false, 6) => "T/L".into(), _ => s };
    }
    if l.starts_with("million") { return "T/L".into(); }
    match (s.as_str(), l.as_str()) {
        ("G/L" | "G/l", _) | (_, "giga/l") => "G/L",
        ("T/L" | "T/l", _) | (_, "tera/l" | "téra/l" | "m/mm3" | "m/mm³") => "T/L",
        (_, "/mm3" | "/mm³" | "/µl") => "/mm3",
        (_, "g/dl" | "g/100ml") => "g/dL",
        (_, "g/l") => "g/L", (_, "mg/dl") => "mg/dL", (_, "mg/l") => "mg/L",
        (_, "µg/dl") => "µg/dL", (_, "µg/l" | "ng/ml") => "µg/L",
        (_, "ng/l" | "pg/ml") => "ng/L", (_, "ng/dl") => "ng/dL",
        (_, "mmol/l" | "meq/l") => "mmol/L",
        (_, "µmol/l") => "µmol/L", (_, "nmol/l") => "nmol/L", (_, "pmol/l") => "pmol/L", (_, "mmol/mol") => "mmol/mol",
        // 1 mUI/L = 1 µUI/mL
        (_, "mui/l" | "mu/l" | "miu/l" | "µui/ml" | "µu/ml" | "µiu/ml") => "mUI/L",
        (_, "ui/l" | "u/l" | "iu/l") => "UI/L",
        (_, "ui/ml" | "u/ml" | "ku/l" | "kui/l" | "iu/ml") => "kUI/L",
        (_, "fl" | "µ3" | "µ³" | "µm3" | "µm³") => "fL",
        (_, "mm" | "mm/h") => "mm",
        (_, x) if x.starts_with('s') => "s",
        _ => return s,
    }.into()
}

// ---------- Noms des analyses ----------

/// Texte sans accents ni ponctuation, en minuscules, avec autant de caractères que l'original.
pub fn plat(s: &str) -> String {
    s.chars().map(|c| {
        let b = if c.is_ascii() { c } else { c.nfd().next().unwrap_or(c) };
        if b.is_alphanumeric() { b.to_lowercase().next().unwrap_or(b) } else { ' ' }
    }).collect()
}

/// Suite de `s` après ses `n` premiers caractères.
fn apres(s: &str, n: usize) -> &str { s.char_indices().nth(n).map(|(i, _)| &s[i..]).unwrap_or("") }

struct Nom { analyte: &'static Analyte, mots: Vec<String>, abrege: bool }
static NOMS: LazyLock<Vec<Nom>> = LazyLock::new(|| TOUTES.iter().flat_map(|x| x.noms.iter().map(move |n| {
    let abrege = n.chars().any(|c| c.is_uppercase());
    // Abréviation : « VGM » se lit aussi « V.G.M. »
    let mots = if abrege { n.to_lowercase().chars().filter(|c| *c != ' ').map(String::from).collect() } else { plat(n).split_whitespace().map(String::from).collect() };
    Nom { analyte: x, mots, abrege }
})).collect());

/// Longueur (octets) de ce nom au début de `s`, s'il y est en entier.
fn lit_nom(n: &Nom, s: &str) -> Option<usize> {
    let mut i = 0;
    for (k, m) in n.mots.iter().enumerate() {
        if k > 0 {
            let e = s[i..].len() - s[i..].trim_start_matches(' ').len();
            if n.abrege { i += e.min(1); } else if e == 0 { return None; } else { i += e; }
        }
        if !s[i..].starts_with(m.as_str()) { return None; }
        i += m.len();
    }
    (!s[i..].starts_with(|c: char| c.is_ascii_lowercase() || c.is_ascii_digit())).then_some(i)
}

static DEVANT: LazyLock<Regex> = LazyLock::new(|| re(r"^(?: |(?:dosage|taux|titre|mesure|calcul|concentration|serum|plasma|sang|de|du|des|d|la|le|l)(?![a-z0-9]))*"));

/// L'analyse nommée au début de la ligne (passée par `plat`) et la fin de son nom, en octets ; le nom le plus long l'emporte.
pub fn cherche(plat: &str) -> Option<(&'static Analyte, usize)> {
    let essaie = |de: usize| {
        let mut mieux: Option<(&'static Analyte, usize)> = None;
        for n in NOMS.iter() {
            if let Some(f) = lit_nom(n, &plat[de..]) && mieux.is_none_or(|m| de + f > m.1) { mieux = Some((n.analyte, de + f)); }
        }
        mieux
    };
    // « Taux de prothrombine » est un nom complet : essayé avant d'ôter « taux de »
    essaie(plat.len() - plat.trim_start_matches(' ').len()).or_else(|| {
        let f = DEVANT.find(plat).ok().flatten()?.end();
        if f > 0 && f < plat.len() { essaie(f) } else { None }
    })
}

/// Pour une image seulement : « Hémogiobine », « Trigtycérides ». Une ou deux lettres fausses dans un mot long, aucune dans un mot court
/// (« HDL » et « LDL » ne doivent jamais être confondus) ; rien si deux analyses conviennent autant.
pub fn cherche_flou(plat: &str) -> Option<(&'static Analyte, usize)> {
    let mut mots: Vec<(usize, &str)> = vec![];
    let mut de = None;
    for (i, c) in plat.char_indices().chain([(plat.len(), ' ')]) {
        let lettre = c.is_ascii_lowercase() || c.is_ascii_digit();
        match (de, lettre) { (None, true) => de = Some(i), (Some(d), false) => { mots.push((d, &plat[d..i])); de = None; } _ => {} }
    }
    mots.truncate(6);
    let (mut mieux, mut cout_min, mut long_max, mut egal) = (None::<(&'static Analyte, usize)>, usize::MAX, 0, false);
    for n in NOMS.iter().filter(|n| !n.abrege && n.mots.iter().any(|m| m.len() >= 6) && n.mots.len() <= mots.len()) {
        let mut cout = 0;
        let bon = n.mots.iter().zip(&mots).all(|(x, (_, t))| {
            let d = if t == x { 0 } else if x.len() < 6 { 9 } else { distance(t, x) };
            cout += d;
            d <= if x.len() >= 10 { 2 } else { 1 }
        });
        if !bon { continue; }
        let long: usize = n.mots.iter().map(|m| m.len()).sum();
        if long > long_max || long == long_max && cout < cout_min {
            let (d, t) = mots[n.mots.len() - 1];
            (mieux, cout_min, long_max, egal) = (Some((n.analyte, d + t.len())), cout, long, false);
        } else if long == long_max && cout == cout_min && mieux.is_some_and(|m| m.0.code != n.analyte.code) { egal = true; }
    }
    mieux.filter(|_| !egal)
}

/// Nombre de lettres à changer, ajouter ou ôter ; au-delà de 3, peu importe combien.
fn distance(a: &str, b: &str) -> usize {
    let (a, b): (Vec<char>, Vec<char>) = (a.chars().collect(), b.chars().collect());
    if a.len().abs_diff(b.len()) > 3 { return 9; }
    let mut avant: Vec<usize> = (0..=b.len()).collect();
    for (i, x) in a.iter().enumerate() {
        let mut l = vec![i + 1];
        for (j, y) in b.iter().enumerate() { l.push((avant[j + 1] + 1).min(l[j] + 1).min(avant[j] + (x != y) as usize)); }
        avant = l;
    }
    avant[b.len()]
}

// ---------- Résultats ----------

const SP: &str = "[ \u{a0}\u{202f}]";
const INF: &str = r"(?:<\s?=?|≤|[Ii]nf(?:\.|[ée]rieure?s?)?\s?(?:ou [ée]gale?s?\s?)?(?:à|a)|[Mm]oins de)";
const SUP: &str = r"(?:>\s?=?|≥|[Ss]up(?:\.|[ée]rieure?s?)?\s?(?:ou [ée]gale?s?\s?)?(?:à|a)|[Pp]lus de)";
static NB: LazyLock<String> = LazyLock::new(|| format!(r"(?<![\d.,/])(?:\d{{1,3}}(?:{SP}\d{{3}}){{1,2}}(?![\d]|{SP}\d{{3}}(?!\d))|\d+)(?:[.,]\d+)?(?![\d]|/\d)"));
/// « 4,28 à 5,79 », « (13,0 - 17,0) », « 0,74 g/L à 1,06 g/L ».
static BORNES: LazyLock<Regex> = LazyLock::new(|| re(&format!(r"({0})\s*(?:{1})?\s*(?:à|a|-|–|—|et)\s*({0})", *NB, *UNITE)));
static UN_COTE: LazyLock<Regex> = LazyLock::new(|| re(&format!(r"({INF}|{SUP})\s*({})", *NB)));
static NOMBRE: LazyLock<Regex> = LazyLock::new(|| re(&format!(r"({INF}|{SUP})?\s*({})", *NB)));
static INF_ICI: LazyLock<Regex> = LazyLock::new(|| re(&format!("^{INF}")));
/// Le même séparateur deux fois : « 4.00 - 11.00 » n'est pas le 4 novembre.
static DATES: LazyLock<Regex> = LazyLock::new(|| re(r"(?<![\d.,])(\d{1,2})\s?([/.-])\s?(\d{1,2})\s?\2\s?(\d{4}|\d{2})(?![\d.,])"));
static DATES_LONGUES: LazyLock<Regex> = LazyLock::new(|| re(r"(?i)(?<!\d)(\d{1,2})(?:er)?\s+(janvier|f[ée]vrier|mars|avril|mai|juin|juillet|ao[uû]t|septembre|octobre|novembre|d[ée]cembre)\s+(\d{4})"));
const MOIS: [&str; 12] = ["janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout", "septembre", "octobre", "novembre", "decembre"];

pub fn nombre(s: &str) -> Option<f64> { s.chars().filter(|c| c.is_ascii_digit() || *c == ',' || *c == '.').map(|c| if c == ',' { '.' } else { c }).collect::<String>().parse().ok() }

pub struct Lu { pub date: Option<NaiveDate>, pub labo: String, pub valeurs: Vec<Valeur>, pub naissance: Option<NaiveDate> }

/// `image` : texte reconnu sur une photo ou un scan, où quelques lettres sont fausses.
pub fn lit(texte: &str, auj: NaiveDate, image: bool) -> Lu {
    let t: String = texte.nfc().map(|c| if ('\u{2010}'..='\u{2015}').contains(&c) || c == '\u{2212}' { '-' } else { c }).collect();
    let t = if image { redresse(&t) } else { t };
    let lignes: Vec<&str> = t.lines().map(|l| l.trim_matches([' ', '\u{a0}', '\r'])).filter(|l| !l.trim().is_empty()).take(5000).collect();
    let naissance = naissance(&lignes);
    Lu { date: date_prise(&lignes, naissance, auj), labo: labo(&lignes), valeurs: valeurs(&lignes, image), naissance }
}

/// Signes que la lecture d'une image confond : « < 2,00 » lu « € 2,00 », « Glycémie » lu « G/ycémie ».
fn redresse(t: &str) -> String {
    static EURO: LazyLock<Regex> = LazyLock::new(|| re(r"[€‹«](?=\s?\d)"));
    static BARRE_NOM: LazyLock<Regex> = LazyLock::new(|| re(r"(?m)^(\p{L}{1,3})[/|](?=\p{Ll}{4})"));
    // « 41 µg/L » lu « 41 4g/L » : un second nombre collé à l'unité n'existe pas, c'est le µ
    static MICRO: LazyLock<Regex> = LazyLock::new(|| re(r"(?<=\d)([ \t]+)4(?=(?:g|mol)/[a-zA-Z])"));
    MICRO.replace_all(&BARRE_NOM.replace_all(&EURO.replace_all(t, "<"), "${1}l"), "${1}µ").into_owned()
}

/// Titres de partie : dans les urines, « Glucose » et « Leucocytes » ne sont pas ceux du sang.
static URINES: LazyLock<Regex> = LazyLock::new(|| re(r"\b(urines?|urinaires?|ecbu|cytobacteriologi\w*|bandelette|coproculture|selles|spermogramme|spermocytogramme|lcr|cephalo rachidien)\b"));
static SANG: LazyLock<Regex> = LazyLock::new(|| re(r"\b(hematologie|hemogramme|numeration|biochimie|chimie|sang|serum|serique|plasma|hormonologie|hormones|immunologie|hemostase|coagulation|endocrinologie|bilan (?:lipidique|hepatique|martial|thyroidien|renal)|vitamines|proteines specifiques|marqueurs)\b"));
/// Phrases de commentaire : seuils, objectifs, recommandations… jamais des résultats.
static COMMENTAIRE: LazyLock<Regex> = LazyLock::new(|| re(r"\b(objectifs?|cibles?|risques?|recommand\w*|patients?|seuils?|interpretation|si |selon l|ans\b|grossesse|trimestre|semaines|commentaires?|prelevement|preleve|page|tel|fax|adeli|rpps|normes? de|stade|carence|insuffisance|deficit|suffisan\w*|modere\w*|severe)"));

fn ajoute(l: &mut Vec<Valeur>, v: Valeur) { if !l.iter().any(|x| x.code == v.code) { l.push(v); } }

fn valeurs(lignes: &[&str], image: bool) -> Vec<Valeur> {
    let mut out: Vec<Valeur> = vec![];
    let mut urines = false;
    let mut attend: Option<(&'static Analyte, u8)> = None;
    for brut in lignes {
        let ligne = sans_dates(brut);
        let p = plat(&ligne);
        let chiffre = ligne.chars().any(|c| c.is_ascii_digit());
        if !chiffre { if a(&URINES, &p) { urines = true; } else if urines && a(&SANG, &p) { urines = false; } }
        let trouve = cherche(&p).or_else(|| if image && chiffre { cherche_flou(&p) } else { None });
        if let Some((t, fin)) = trouve {
            let avant_nb: String = p[fin..].chars().take_while(|c| !c.is_ascii_digit()).collect();
            // « Albumine » dans les urines est une autre analyse que celle du sang ; le reste des urines est laissé de côté
            let x = if t.urine { Some(t) } else if urines || a(&URINES, &avant_nb) { if t.code == "albumin" { analyse("ualb") } else { None } } else { Some(t) };
            attend = None;
            let Some(x) = x else { continue };
            let reste = apres(&ligne, p[..fin].chars().count());
            match lit_valeur(reste, x, image) {
                // « LDL < 1,0 g/L si risque élevé » : un objectif, pas un résultat
                Some(v) if !v.op.is_empty() && a(&COMMENTAIRE, &p) => {}
                Some(v) => ajoute(&mut out, v),
                // « CA 19-9 … U/mL » n'est pas le calcium : une unité étrangère à cette analyse en désigne une autre
                None if nombres(reste).0.iter().any(|n| !n.unite.is_empty() && n.unite != "%") => {
                    if !a(&COMMENTAIRE, &p) && let Some(v) = inconnue(&ligne) { ajoute(&mut out, Valeur { verifier: image, ..v }); }
                }
                // Nom seul (la méthode est entre parenthèses) : le résultat est sur une des lignes suivantes
                None if !a(&COMMENTAIRE, &avant_nb) => attend = Some((x, 3)),
                None => {}
            }
            continue;
        }
        let commentaire = a(&COMMENTAIRE, &p);
        if let Some((x, reste)) = attend {
            if let Some(v) = if commentaire { None } else { lit_valeur(&ligne, x, image) } { ajoute(&mut out, v); attend = None; continue; }
            attend = (reste > 1).then_some((x, reste - 1));
        }
        // Sur une image, un nom inconnu est souvent un nom mal lu : toujours à vérifier
        if chiffre && !urines && !commentaire && let Some(v) = inconnue(&ligne) { ajoute(&mut out, Valeur { verifier: image, ..v }); }
    }
    out
}

/// Un nombre de la ligne : `de`..`a` en octets, et la fin de l'unité qui le suit.
struct Nb { de: usize, a: usize, v: f64, op: &'static str, unite: String, fin: usize }
struct Entre { de: usize, a: usize, bas: Option<f64>, haut: Option<f64> }

fn signe(s: &str) -> &'static str { let s = s.trim(); if s.is_empty() { "" } else if a(&INF_ICI, s) { "<" } else { ">" } }

/// Nombres de la ligne qui ne sont pas des bornes « a à b », avec l'unité qui les suit.
fn nombres(ligne: &str) -> (Vec<Nb>, Vec<Entre>) {
    let bornes: Vec<Entre> = BORNES.captures_iter(ligne).flatten().map(|c| { let m = c.get(0).unwrap(); Entre { de: m.start(), a: m.end(), bas: nombre(&c[1]), haut: nombre(&c[2]) } }).collect();
    let nb = NOMBRE.captures_iter(ligne).flatten().filter_map(|c| {
        let m = c.get(0)?;
        if bornes.iter().any(|b| (b.de..b.a).contains(&m.start()) || (b.de..b.a).contains(&(m.end() - 1))) { return None; }
        let v = nombre(&c[2])?;
        let suite = ligne[m.end()..].trim_start_matches(|c: char| c.is_whitespace() || c == '*');
        let i = ligne.len() - suite.len();
        let u = unite_au_debut(suite);
        Some(Nb { de: m.start(), a: m.end(), v, op: signe(c.get(1).map(|x| x.as_str()).unwrap_or("")), unite: u.map(norme).unwrap_or_default(), fin: u.map(|u| i + u.len()).unwrap_or(m.end()) })
    }).collect();
    (nb, bornes)
}

/// Résultat de l'analyse `x` dans la suite de sa ligne ; rien si aucun nombre n'a une unité qui lui convient.
fn lit_valeur(ligne: &str, x: &'static Analyte, image: bool) -> Option<Valeur> {
    let (nb, bornes) = nombres(ligne);
    if nb.is_empty() { return None; }
    let accepte = |u: &str| x.accepte(u).unwrap_or(u).to_string();
    let mut n: Option<(&Nb, String)> = None;
    if x.sans_unite { n = nb.iter().find(|n| n.unite.is_empty()).map(|n| (n, String::new())); }
    else {
        if let Some(t) = nb.iter().find(|n| !n.unite.is_empty() && x.commune(n.v, &n.unite).is_some()) { n = Some((t, accepte(&t.unite))); }
        // Unité dans sa propre colonne, après les valeurs de référence
        if n.is_none() {
            let u = UNITE_RE.find_iter(ligne).flatten().map(|m| (m.start(), norme(m.as_str())))
                .find(|(d, u)| x.commune(1.0, u).is_some() && !ligne[..*d].chars().next_back().is_some_and(|c| c.is_alphabetic()));
            if let Some((d, u)) = u { n = nb.iter().find(|n| n.unite.is_empty() && n.de < d).map(|n| (n, accepte(&u))); }
        }
    }
    // Image : « gl », « mgil », « mUVL ». Seulement une unité que cette analyse accepte, et une seule possible
    if n.is_none() && image && let Some(p) = nb.first() { n = unite_floue(&ligne[p.a..], x, p.v).map(|u| (p, u.to_string())); }
    let (r, unite) = n?;
    let (bas, haut) = reference(ligne, r, &nb, &bornes);
    let verifier = image && virgule_perdue(r.v, &ligne[r.de..r.a], bas, haut, x, &unite);
    Some(Valeur { code: x.code.into(), nom: x.nom.into(), valeur: r.v, op: r.op.into(), unite, bas, haut, verifier })
}

static BARRE: LazyLock<Regex> = LazyLock::new(|| re(r"(?<=\p{L})[1|!.,](?=\p{L})"));
static FIN_L: LazyLock<Regex> = LazyLock::new(|| re(r"(?<=[gG])[t1|!]$"));

fn unite_floue(suite: &str, x: &'static Analyte, v: f64) -> Option<&'static str> {
    let aplat = |s: &str| s.to_lowercase().replace('{', "f").replace('é', "e").chars().filter(|c| c.is_alphanumeric() || *c == '%').collect::<String>();
    // La barre de « g/L » lue comme un 1, un i ou un point ; le L final lu comme un t
    let brut: String = suite.trim_start_matches([' ', '\t', '*']).chars().take_while(|c| !c.is_whitespace()).collect();
    let t = aplat(&FIN_L.replace_all(&BARRE.replace_all(&brut, ""), "l"));
    if t.is_empty() || t.starts_with(|c: char| c.is_ascii_digit()) { return None; }
    let mut pres: Vec<(&'static str, usize)> = vec![];
    for (u, _) in x.unites {
        for nom in [Some(*u), match *u { "G/L" => Some("giga/l"), "T/L" => Some("tera/l"), "fL" => Some("tl"), _ => None }].into_iter().flatten() {
            let f = aplat(nom);
            match distance(&t, &f) { 0 => pres.push((u, 0)), 1 if f.chars().count() >= 3 => pres.push((u, 1)), _ => {} }
        }
    }
    let mieux = pres.iter().map(|p| p.1).min()?;
    let mut l: Vec<_> = pres.into_iter().filter(|p| p.1 == mieux && (mieux == 0 || x.commune(v, p.0).is_some_and(|v| x.est_possible(v)))).map(|p| p.0).collect();
    l.dedup();
    (l.len() == 1).then(|| l[0])
}

/// Résultat sans virgule alors que ses bornes en ont une, ou borne impossible : la virgule a pu disparaître à la lecture.
fn virgule_perdue(v: f64, imprime: &str, bas: Option<f64>, haut: Option<f64>, x: &Analyte, unite: &str) -> bool {
    let b: Vec<f64> = bas.into_iter().chain(haut).collect();
    if !imprime.contains([',', '.']) && (x.decimales > 0 && b.is_empty() && v != 0.0 || b.iter().any(|b| b % 1.0 != 0.0)) { return true; }
    b.iter().any(|b| x.commune(*b, unite).is_some_and(|c| c > x.possible.1))
}

/// Valeurs de référence : les premières bornes écrites après le résultat, et avant un autre résultat avec unité.
fn reference(ligne: &str, r: &Nb, nb: &[Nb], bornes: &[Entre]) -> (Option<f64>, Option<f64>) {
    let suivant = nb.iter().find(|n| n.de >= r.fin.max(r.a) && !n.unite.is_empty() && n.op.is_empty()).map(|n| n.de).unwrap_or(ligne.len());
    if let Some(b) = bornes.iter().find(|b| b.de + 1 >= r.a && b.de < suivant) && let (Some(x), Some(y)) = (b.bas, b.haut) && x < y { return (b.bas, b.haut); }
    let de = r.fin.min(ligne.len());
    if let Some(c) = UN_COTE.captures_iter(ligne).flatten().find(|c| c.get(0).is_some_and(|m| m.start() >= de)) && c.get(0).unwrap().start() < suivant {
        let v = nombre(&c[2]);
        return if signe(&c[1]) == "<" { (None, v) } else { (v, None) };
    }
    (None, None)
}

static DECOR: LazyLock<Regex> = LazyLock::new(|| re(r"\([^)]*\)?|[.:*_]{2,}|[:*]"));

/// Analyse absente du catalogue : gardée si la ligne est sans ambiguïté (nom, résultat avec unité, valeurs de référence).
fn inconnue(ligne: &str) -> Option<Valeur> {
    let (nb, bornes) = nombres(ligne);
    let r = nb.iter().find(|n| !n.unite.is_empty())?;
    let brut = ligne[..r.de].replace('\t', " ");
    let nom = DECOR.replace_all(&brut, " ").split_whitespace().collect::<Vec<_>>().join(" ");
    let nom = nom.trim_matches([' ', '-', '.', '–']);
    let c = nom.chars().next()?;
    if nom.chars().filter(|c| c.is_alphabetic()).count() < 2 || nom.chars().count() > 60 || !c.is_alphanumeric() || c.is_lowercase() { return None; }
    let (bas, haut) = reference(ligne, r, &nb, &bornes);
    if bas.is_none() && haut.is_none() { return None; }
    let b = nom.to_lowercase();
    let propre: String = b.chars().next()?.to_uppercase().chain(b.chars().skip(1)).collect();
    Some(Valeur { code: format!("x:{}", plat(nom).split_whitespace().collect::<Vec<_>>().join(" ")), nom: propre, valeur: r.v, op: r.op.into(), unite: r.unite.clone(), bas, haut, verifier: false })
}

// ---------- Date, laboratoire ----------

fn sans_dates(s: &str) -> String {
    let vide = |c: &fancy_regex::Captures<str>| " ".repeat(c[0].chars().count());
    let x = DATES.replace_all(s, vide);
    DATES_LONGUES.replace_all(&x, vide).into_owned()
}

/// Dates de la ligne, avec leur position en caractères.
fn dates(s: &str) -> Vec<(usize, NaiveDate)> {
    let pos = |i: usize| s[..i].chars().count();
    let mut l: Vec<(usize, NaiveDate)> = DATES.captures_iter(s).flatten().filter_map(|c| {
        let y: i32 = c[4].parse().ok()?;
        Some((pos(c.get(0)?.start()), NaiveDate::from_ymd_opt(if y < 100 { 2000 + y } else { y }, c[3].parse().ok()?, c[1].parse().ok()?)?))
    }).collect();
    l.extend(DATES_LONGUES.captures_iter(s).flatten().filter_map(|c| {
        let m = MOIS.iter().position(|m| *m == plat(&c[2]))? as u32 + 1;
        Some((pos(c.get(0)?.start()), NaiveDate::from_ymd_opt(c[3].parse().ok()?, m, c[1].parse().ok()?)?))
    }));
    l.sort();
    l
}

static NE_LE: LazyLock<Regex> = LazyLock::new(|| re(r"\b(nee? ?(?:e )?le|ne e le|date de naissance|naissance|ddn|d d n)\b"));

fn ou(r: &Regex, s: &str) -> Option<usize> { r.find(s).ok().flatten().map(|m| s[..m.start()].chars().count()) }

fn naissance(lignes: &[&str]) -> Option<NaiveDate> {
    for (i, l) in lignes.iter().enumerate() {
        let Some(m) = ou(&NE_LE, &plat(l)) else { continue };
        if let Some(d) = dates(l).into_iter().find(|d| d.0 >= m).or_else(|| lignes.get(i + 1).and_then(|n| dates(n).into_iter().next())) { return Some(d.1); }
    }
    None
}

/// Date de la prise de sang : « prélevé le » d'abord, puis l'enregistrement du dossier, puis l'édition.
static MOTS_DATE: LazyLock<[Regex; 3]> = LazyLock::new(|| [re(r"\b(preleve\w*|prelevements?)\b"), re(r"\b(dossier|demande|enregistre\w*|recu\w*|reception|examens? du|visite)\b"), re(r"\b(edite\w*|edition|imprime\w*|valide\w*|compte rendu)\b")]);

fn date_prise(lignes: &[&str], ne: Option<NaiveDate>, auj: NaiveDate) -> Option<NaiveDate> {
    let ok = |d: &NaiveDate| Some(*d) != ne && *d <= auj && d.year() >= 1980;
    for w in MOTS_DATE.iter() {
        for (i, l) in lignes.iter().enumerate() {
            let Some(m) = ou(w, &plat(l)) else { continue };
            let ici = dates(l);
            if let Some(d) = ici.iter().find(|d| d.0 > m && ok(&d.1)) { return Some(d.1); }
            // Étiquette au-dessus de la date
            if ici.is_empty() && let Some(n) = lignes.get(i + 1).filter(|n| !a(&NE_LE, &plat(n))) && let Some(d) = dates(n).into_iter().find(|d| ok(&d.1)) { return Some(d.1); }
        }
    }
    // Une seule date plausible dans tout le document : c'est elle ; sinon on demande
    let mut l: Vec<NaiveDate> = lignes.iter().filter(|l| !a(&NE_LE, &plat(l))).flat_map(|l| dates(l)).map(|d| d.1).filter(ok).collect();
    l.sort(); l.dedup();
    (l.len() == 1).then(|| l[0])
}

const MARQUES: [&str; 24] = ["Biogroup", "Cerballiance", "Inovie", "Synlab", "Eurofins", "Unilabs", "Labosud", "Bioclinic", "Dynabio", "Novescia", "LxBIO", "Biofusion", "Laborizon", "Dyomedea",
    "Neolab", "Ouilab", "Bio-Evolution", "Oriade", "Noviale", "Biolam", "Medilys", "Labazur", "Cerba", "Biomnis"];
static LABO: LazyLock<Regex> = LazyLock::new(|| re(r"\b(laboratoires?|lbm|centre hospitalier|hopital|chu)\b"));

fn labo(lignes: &[&str]) -> String {
    let tout = format!(" {} ", lignes.iter().map(|l| plat(l)).collect::<Vec<_>>().join(" "));
    if let Some(m) = MARQUES.iter().find(|m| tout.contains(&format!(" {} ", plat(m)))) { return m.to_string(); }
    lignes.iter().take(25).find(|l| l.chars().count() < 90 && a(&LABO, &plat(l))).map(|l| l.split_whitespace().collect::<Vec<_>>().join(" ").chars().take(60).collect()).unwrap_or_default()
}

// ---------- Mise en lignes ----------

/// Morceau de texte d'une page : coin bas gauche (`y` vers le bas), largeur, hauteur du caractère.
#[derive(serde::Deserialize, Clone)]
pub struct Morceau(pub String, pub f32, pub f32, pub f32, pub f32);

/// Remet en lignes les morceaux d'une page d'après leur position : un compte rendu est un tableau,
/// et l'ordre du texte dans un PDF n'est pas toujours celui que l'on voit.
pub fn en_lignes(page: &[Morceau]) -> String {
    let mut l: Vec<&Morceau> = page.iter().filter(|m| !m.0.trim().is_empty() && m.1.is_finite() && m.2.is_finite()).collect();
    l.sort_by(|a, b| a.2.total_cmp(&b.2).then(a.1.total_cmp(&b.1)));
    let mut rangs: Vec<Vec<&Morceau>> = vec![];
    for m in l {
        // Même ligne si le bas du texte tombe à moins d'une demi-hauteur (petits caractères et exposants compris)
        match rangs.iter_mut().rev().take(3).find(|r| (r[0].2 - m.2).abs() <= r[0].4.max(m.4) * 0.45) { Some(r) => r.push(m), None => rangs.push(vec![m]) }
    }
    let mut out = String::new();
    for mut r in rangs {
        r.sort_by(|a, b| a.1.total_cmp(&b.1));
        let mut t = String::new();
        let mut fin = f32::MIN;
        let mut avant: Option<&Morceau> = None;
        for m in r {
            if let Some(p) = avant {
                // Gras simulé : la même lettre dessinée deux fois presque au même endroit
                if p.0 == m.0 && m.1 - p.1 < p.3.min(m.3) * 0.35 { continue; }
                let (trou, taille) = (m.1 - fin, p.4.max(m.4));
                if trou > taille * 1.3 { t.push('\t'); } else if trou > taille * 0.18 && !t.ends_with(' ') && !m.0.starts_with(' ') { t.push(' '); }
            }
            t.push_str(&m.0);
            fin = fin.max(m.1 + m.3);
            avant = Some(m);
        }
        let t = t.split('\t').map(str::trim).filter(|x| !x.is_empty()).collect::<Vec<_>>().join("\t");
        if !t.is_empty() { out.push_str(&t); out.push('\n'); }
    }
    out
}
