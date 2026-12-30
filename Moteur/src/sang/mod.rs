// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Prises de sang : résultats lus dans les comptes rendus de laboratoire, gardés chiffrés, comparés d'une fois à l'autre.
//! « Mieux » a un seul sens ici : plus près des valeurs de référence imprimées par le laboratoire. Un écart plus petit que
//! les variations habituelles du corps est dit « stable ». Aucun diagnostic.

mod catalogue;
#[cfg(test)]
pub use catalogue::TOUTES;
pub mod lecture;
#[cfg(test)]
mod tests;

use crate::sante::Donnees;
use chrono::{Datelike, NaiveDate};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::collections::BTreeMap;

#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Debug)]
pub enum Famille { Sang, Fer, Sucre, Graisses, Reins, Foie, Sels, Hormones, Inflammation, Coagulation, Autres }

impl Famille {
    pub fn nom(self) -> &'static str {
        ["Globules et plaquettes", "Fer et vitamines", "Sucre", "Graisses du sang", "Reins", "Foie", "Sels minéraux", "Thyroïde et hormones", "Inflammation", "Coagulation", "Autres analyses"][self as usize]
    }
}

/// Une analyse connue. `unites` : unités comprises, et facteur pour revenir à `unite`. `habituel` : écart courant (%) entre deux prises
/// de sang chez une même personne. `possible` : en dehors, la lecture est à vérifier. `noms` en majuscules : abréviations.
pub struct Analyte {
    pub code: &'static str, pub nom: &'static str, pub famille: Famille, pub unite: &'static str, pub decimales: u8,
    pub noms: &'static [&'static str], pub unites: &'static [(&'static str, f64)], pub habituel: f64, pub possible: (f64, f64),
    pub sans_unite: bool, pub urine: bool, pub role: &'static str, pub haut: &'static str, pub bas: &'static str,
}

impl Analyte {
    /// « G/L » et « g/L » ne diffèrent que par la casse : l'analyse tranche.
    fn accepte(&self, u: &str) -> Option<&'static str> {
        let de = |u: &str| self.unites.iter().find(|x| x.0 == u).map(|x| x.0);
        de(u).or_else(|| match u { "G/L" => de("g/L"), "g/L" => de("G/L"), _ => None })
    }
    fn commune(&self, v: f64, u: &str) -> Option<f64> {
        if self.code == "hba1c" && u == "mmol/mol" { return Some(v * 0.0915 + 2.15); }
        if self.sans_unite && u.is_empty() { return Some(v); }
        let u = self.accepte(u)?;
        self.unites.iter().find(|x| x.0 == u).map(|x| v * x.1)
    }
    /// L'inverse de `commune` : une valeur commune, réécrite dans l'unité `u`.
    fn dans(&self, v: f64, u: &str) -> Option<f64> {
        if self.code == "hba1c" && u == "mmol/mol" { return Some((v - 2.15) / 0.0915); }
        let u = self.accepte(u)?;
        self.unites.iter().find(|x| x.0 == u).map(|x| v / x.1)
    }
    fn est_possible(&self, v: f64) -> bool { v >= self.possible.0 && v <= self.possible.1 }
}

pub fn analyse(code: &str) -> Option<&'static Analyte> { catalogue::TOUTES.iter().find(|a| a.code == code) }

/// Un résultat, tel qu'écrit par le laboratoire (unité et valeurs de référence comprises).
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Valeur {
    /// Code du catalogue, ou « x:nom » pour une analyse inconnue.
    pub code: String,
    pub nom: String,
    pub valeur: f64,
    /// "", "<" ou ">" : « < 4,0 » (sous ce que l'appareil sait mesurer).
    pub op: String,
    pub unite: String,
    pub bas: Option<f64>,
    pub haut: Option<f64>,
    /// Lecture d'image où une virgule a pu se perdre.
    pub verifier: bool,
}

#[derive(Clone, Debug)]
struct Commune { v: f64, bas: Option<f64>, haut: Option<f64>, unite: String }

/// Nombre écrit en français, sans arrondir ce que le laboratoire a imprimé (3 décimales, 5 pour les très petits nombres).
pub fn num(v: f64) -> String {
    let t = format!("{:.*}", if v.abs() >= 1000.0 { 1 } else if v.abs() < 0.1 { 5 } else { 3 }, v);
    let t = if t.contains('.') { t.trim_end_matches('0').trim_end_matches('.') } else { &t };
    let (e, d) = t.split_once('.').unwrap_or((t, ""));
    let mut o = String::new();
    for (i, c) in e.chars().enumerate() { if e.len() > 4 && i > 0 && (e.len() - i) % 3 == 0 { o.push('\u{202f}'); } o.push(c); }
    if d.is_empty() { o } else { format!("{o},{d}") }
}

impl Valeur {
    fn analyte(&self) -> Option<&'static Analyte> { analyse(&self.code) }
    fn libelle(&self) -> &str { self.analyte().map(|a| a.nom).unwrap_or(&self.nom) }
    fn decimales(&self) -> u8 { self.analyte().map(|a| a.decimales).unwrap_or(2) }

    /// -1, 0 ou 1 par rapport aux valeurs de référence du laboratoire ; rien sans elles (ou si on ne peut pas trancher).
    pub fn etat(&self) -> Option<i8> {
        let (v, b, h) = (self.valeur, self.bas, self.haut);
        if b.is_none() && h.is_none() { return None; }
        match self.op.as_str() {
            "<" => if b.is_some_and(|b| v <= b) { Some(-1) } else if h.is_none_or(|h| v <= h) { Some(0) } else { None },
            ">" => if h.is_some_and(|h| v >= h) { Some(1) } else if b.is_none_or(|b| v >= b) { Some(0) } else { None },
            _ => Some(if h.is_some_and(|h| v > h) { 1 } else if b.is_some_and(|b| v < b) { -1 } else { 0 }),
        }
    }

    /// Dans l'unité commune de l'analyse ; rien si l'unité n'est pas convertible (jamais comparée alors).
    fn commune(&self) -> Option<Commune> {
        let Some(a) = self.analyte() else { return Some(Commune { v: self.valeur, bas: self.bas, haut: self.haut, unite: self.unite.clone() }) };
        let c = |x: f64| a.commune(x, &self.unite);
        Some(Commune { v: c(self.valeur)?, bas: self.bas.and_then(c), haut: self.haut.and_then(c), unite: a.unite.into() })
    }

    /// « 1,28 g/L », « < 4 mg/L ».
    pub fn texte(&self) -> String {
        format!("{}{}{}", if self.op.is_empty() { String::new() } else { format!("{} ", self.op) }, num(self.valeur), if self.unite.is_empty() { String::new() } else { format!(" {}", self.unite.replace("/mm3", "/mm³")) })
    }
    /// La même valeur dans l'unité d'un autre compte rendu, à trois chiffres significatifs ; rien si l'unité est déjà la même.
    fn converti(&self, u: &str) -> Option<String> {
        let a = self.analyte()?;
        if self.unite == u || a.accepte(&self.unite) == a.accepte(u) { return None; }
        let v = a.dans(self.commune()?.v, u)?;
        if v == 0.0 { return Some(format!("0 {u}")); }
        let p = 10f64.powi(2 - v.abs().log10().floor() as i32);
        Some(Valeur { valeur: (v * p).round() / p, unite: u.into(), ..self.clone() }.texte())
    }
    pub fn bornes(&self) -> String {
        match (self.bas, self.haut) { (Some(b), Some(h)) => format!("{} à {}", num(b), num(h)), (None, Some(h)) => format!("moins de {}", num(h)), (Some(b), None) => format!("plus de {}", num(b)), _ => String::new() }
    }
    /// Lecture à vérifier : virgule peut-être perdue, valeur impossible ou unité inattendue.
    pub fn douteuse(&self) -> bool { self.verifier || self.analyte().is_some_and(|a| !self.commune().is_some_and(|c| a.est_possible(c.v))) }
}

/// Un compte rendu lu. Il ne compte dans les comparaisons qu'une fois `valide`.
#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Prise {
    /// Empreinte du fichier : le même compte rendu n'est jamais ajouté deux fois.
    pub id: String,
    pub date: Option<NaiveDate>,
    pub labo: String,
    pub fichier: String,
    pub naissance: Option<NaiveDate>,
    pub valeurs: Vec<Valeur>,
    /// Lue sur une photo ou un scan.
    pub image: bool,
    pub valide: bool,
    /// Pourquoi une vérification est demandée.
    pub motif: String,
}

// ---------- Ajout et correction ----------

/// Documents à ne pas relire.
pub fn connus(d: &Donnees) -> impl Iterator<Item = &str> {
    d.prises.iter().map(|p| p.id.as_str()).chain(d.sang_ignores.iter().map(String::as_str)).chain(d.sang_autres.iter().filter(|x| *x.1 >= lecture::VERSION).map(|x| x.0.as_str()))
}

/// Lit un document. Renvoie « ajoutee », « averifier », « autre » (pas une prise de sang) ou « deja ».
pub fn ajoute(d: &mut Donnees, id: &str, fichier: &str, texte: &str, image: bool, auj: NaiveDate) -> &'static str {
    if connus(d).any(|x| x == id) { return "deja"; }
    let lu = lecture::lit(texte, auj, image);
    if lu.valeurs.is_empty() { d.sang_autres.insert(id.into(), lecture::VERSION); return "autre"; }
    d.sang_autres.remove(id);
    // Photo ou copie d'un compte rendu déjà ajouté : mêmes résultats, le même jour
    let double = |p: &Prise| p.valide && p.date.is_some() && p.date == lu.date && lu.valeurs.iter().all(|v| p.valeurs.iter().any(|x| x.code == v.code && x.valeur == v.valeur));
    if d.prises.iter().any(double) { d.sang_autres.insert(id.into(), lecture::VERSION); return "deja"; }
    let autre = lu.naissance.is_some_and(|n| d.prises.iter().any(|p| p.valide && p.naissance.is_some_and(|x| x != n)));
    let mut motif = vec![];
    if autre { motif.push("la date de naissance n'est pas la même que sur vos autres comptes rendus"); }
    if lu.date.is_none() { motif.push("la date de la prise de sang n'a pas été trouvée"); }
    if image { motif.push("il a été lu sur une image, où un chiffre peut être mal reconnu"); }
    if lu.valeurs.iter().any(|v| v.douteuse()) { motif.push("une valeur paraît étonnante"); }
    if lu.valeurs.len() < 2 { motif.push("un seul résultat a été trouvé"); }
    let valide = motif.is_empty();
    d.prises.push(Prise { id: id.into(), date: lu.date, labo: lu.labo, fichier: fichier.into(), naissance: lu.naissance, valeurs: lu.valeurs, image, valide, motif: motif.join(" ; ") });
    if valide { "ajoutee" } else { "averifier" }
}

/// Valeurs relues par la personne : le compte rendu entre dans les comparaisons.
pub fn corrige(p: &mut Prise, a: &Value, auj: NaiveDate) -> anyhow::Result<()> {
    let date: NaiveDate = a["date"].as_str().and_then(|d| d.parse().ok()).ok_or_else(|| anyhow::anyhow!("indiquez la date de la prise de sang"))?;
    if date > auj { anyhow::bail!("cette date n'est pas encore passée"); }
    let mut l: Vec<Valeur> = serde_json::from_value(a["valeurs"].clone())?;
    if l.is_empty() { anyhow::bail!("gardez au moins un résultat"); }
    if l.iter().any(|v| !v.valeur.is_finite() || v.valeur < 0.0) { anyhow::bail!("une valeur n'est pas un nombre"); }
    for v in &mut l { v.verifier = false; }
    (p.date, p.valeurs, p.valide) = (Some(date), l, true);
    p.motif.clear();
    if let Some(t) = a["labo"].as_str() { p.labo = t.trim().into(); }
    Ok(())
}

// ---------- Comparaison ----------

#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Verdict { Revenu, Rapproche, Dedans, Dehors, Eloigne, Sorti, Inconnu }
use Verdict::*;

impl Verdict {
    fn id(self) -> &'static str { ["revenu", "rapproche", "dedans", "dehors", "eloigne", "sorti", "inconnu"][self as usize] }
    pub fn mot(self) -> &'static str {
        ["Revenu dans les valeurs de référence", "Se rapproche des valeurs de référence", "Reste dans les valeurs de référence", "Toujours en dehors, sans vrai changement",
            "S'éloigne des valeurs de référence", "Sorti des valeurs de référence", "Pas de valeurs de référence"][self as usize]
    }
    /// 1 : mieux ; -1 : moins bien.
    fn sens(self) -> i8 { match self { Revenu | Rapproche => 1, Eloigne | Sorti => -1, _ => 0 } }
}

pub struct Ecart { pub verdict: Verdict, /// en % de l'ancienne valeur ; rien si l'écart n'a pas de sens (« < 4 »).
    pub pourcent: Option<f64>, /// ne dépasse pas les variations habituelles
    pub petit: bool }

pub fn ecart(avant: &Valeur, apres: &Valeur) -> Option<Ecart> {
    let (a, b) = (avant.commune()?, apres.commune()?);
    if a.unite != b.unite { return None; }
    let exact = avant.op.is_empty() && apres.op.is_empty();
    let pourcent = (exact && a.v > 0.0).then(|| (b.v - a.v) / a.v * 100.0);
    // « > 100 » après 12 : l'écart exact est inconnu, mais il est au moins de tant, et dans ce sens
    let sur = exact || match (avant.op.as_str(), apres.op.as_str()) { ("", ">") | ("<", "") => b.v > a.v, ("", "<") | (">", "") => b.v < a.v, _ => false };
    let petit = pourcent.map(|p| p.abs() <= apres.analyte().map(|x| x.habituel).unwrap_or(20.0)).unwrap_or(!avant.op.is_empty() && avant.op == apres.op);
    // Chaque résultat est jugé avec les valeurs de référence de son propre laboratoire, sinon avec celles de l'autre
    let vrai = sur && if a.v > 0.0 { ((b.v - a.v) / a.v * 100.0).abs() > apres.analyte().map(|x| x.habituel).unwrap_or(20.0) } else { b.v != a.v };
    let avec = |v: &Valeur, soi: &Commune, l: &Commune| if l.bas.is_none() && l.haut.is_none() { None } else { Valeur { valeur: soi.v, bas: l.bas, haut: l.haut, ..v.clone() }.etat() };
    let (ea, eb) = (avant.etat().or_else(|| avec(avant, &a, &b)), apres.etat().or_else(|| avec(apres, &b, &a)));
    // Distance à la borne dépassée, avec ses propres bornes (à défaut celles de l'autre)
    let distance = |c: &Commune, l: &Commune| {
        let bas = c.bas.or(if c.haut.is_none() { l.bas } else { None });
        let haut = c.haut.or(if c.bas.is_none() { l.haut } else { None });
        match (bas, haut) { (_, Some(h)) if c.v > h => (c.v - h) / h.max(1e-9), (Some(b), _) if c.v < b => (b - c.v) / b, _ => 0.0 }
    };
    let verdict = match (ea, eb) {
        (None, _) | (_, None) => Inconnu,
        (Some(0), Some(0)) => Dedans,
        (_, Some(0)) => Revenu,
        (Some(0), _) => Sorti,
        (x, y) if x != y => Eloigne, // de trop haut à trop bas (ou l'inverse) : à montrer
        _ if !vrai => Dehors,
        _ => if distance(&b, &a) < distance(&a, &b) { Rapproche } else { Eloigne },
    };
    Some(Ecart { verdict, pourcent, petit })
}

/// Une prise de sang par jour : un résultat arrivé plus tard, dans un second document, complète le premier.
pub struct JourSang<'a> { pub date: NaiveDate, pub labo: &'a str, pub prises: Vec<&'a Prise>, pub valeurs: Vec<&'a Valeur> }

/// Du plus récent au plus ancien.
pub fn par_jour(l: &[Prise]) -> Vec<JourSang<'_>> {
    let mut j: BTreeMap<NaiveDate, Vec<&Prise>> = BTreeMap::new();
    for p in l.iter().filter(|p| p.valide) { if let Some(d) = p.date { j.entry(d).or_default().push(p); } }
    j.into_iter().rev().map(|(date, mut p)| {
        p.sort_by_key(|p| std::cmp::Reverse(p.valeurs.len()));
        let mut valeurs: Vec<&Valeur> = vec![];
        for v in p.iter().flat_map(|p| &p.valeurs) { if !valeurs.iter().any(|x| x.code == v.code) { valeurs.push(v); } }
        JourSang { date, labo: p.iter().map(|p| p.labo.as_str()).find(|l| !l.is_empty()).unwrap_or(""), prises: p, valeurs }
    }).collect()
}

fn ordre(v: &Valeur) -> (usize, usize) {
    catalogue::TOUTES.iter().enumerate().find(|(_, a)| a.code == v.code).map(|(i, a)| (a.famille as usize, i)).unwrap_or((Famille::Autres as usize, usize::MAX))
}

fn le(d: NaiveDate) -> String { format!("le {} {} {}", if d.day() == 1 { "1er".into() } else { d.day().to_string() }, entrepot::stats::month(d.month()).to_lowercase(), d.year()) }

/// Le résultat contre celui d'avant, en quelques mots. `deja` : l'analyse avait déjà été faite, mais ne se compare pas.
fn court(e: Option<&Ecart>, avant: Option<i8>, etat: Option<i8>, deja: bool, choisi: bool) -> &'static str {
    match e.map(|e| e.verdict) {
        Some(Revenu) => "De retour à la normale", Some(Rapproche) => "S'améliore", Some(Dedans) => "Normal, comme avant", Some(Dehors) => "Sans vrai changement", Some(Sorti) => "Sorti de la norme",
        Some(Eloigne) => match (avant, etat) { (Some(1), Some(-1)) => "De trop haut à trop bas", (Some(-1), Some(1)) => "De trop bas à trop haut", _ => "S'éloigne" },
        Some(Inconnu) => "Pas de référence",
        None if deja && choisi => "Pas mesuré ce jour-là", None if deja => "Unité différente d'avant",
        None => if etat == Some(0) { "Normal, première mesure" } else { "Première mesure" },
    }
}

/// Tout ce que montre la page : la prise choisie (la dernière par défaut), et chaque résultat contre celui d'avant.
/// `avec` : comparer à ce jour-là seulement ; sinon à la dernière fois où l'analyse a été faite.
pub fn page(l: &[Prise], date: Option<NaiveDate>, avec: Option<NaiveDate>) -> Value {
    let jours = par_jour(l);
    let attente: Vec<Value> = l.iter().filter(|p| !p.valide).map(prise).collect();
    let i = date.and_then(|d| jours.iter().position(|j| j.date == d)).unwrap_or(0);
    let Some(j) = jours.get(i) else { return json!({ "jours": [], "attente": attente }) };
    let anciens = &jours[i + 1..];
    // Date de comparaison retirée depuis : la fois d'avant
    let avec = avec.filter(|d| anciens.iter().any(|x| x.date == *d));
    let base = avec.and_then(|d| anciens.iter().find(|x| x.date == d));
    let reference = base.or(anciens.first()).map(|x| x.date);
    let mut valeurs = j.valeurs.clone();
    valeurs.sort_by_key(|v| ordre(v));
    let mut n = [0usize; 3];
    let mut compares = 0;
    let mut a_faire = vec![];
    let reserves = valeurs.iter().any(|v| v.code == "ferritin" && v.etat().is_some_and(|e| e >= 0));
    let lignes: Vec<Value> = valeurs.iter().map(|v| {
        let trouve = |x: &&JourSang| x.valeurs.iter().any(|y| y.code == v.code && ecart(y, v).is_some());
        let avant = match (avec, base) { (Some(_), b) => b.filter(trouve), _ => anciens.iter().find(trouve) }.and_then(|x| x.valeurs.iter().find(|y| y.code == v.code).map(|y| (x.date, *y)));
        let e = avant.and_then(|(_, y)| ecart(y, v));
        // Sans valeurs de référence, on ne sait pas si c'est mieux ou stable : pas compté
        if let Some(e) = e.as_ref().filter(|e| e.verdict != Inconnu) { compares += 1; n[(1 - e.verdict.sens()) as usize] += 1; }
        let (c, a) = (v.commune(), v.analyte());
        // Suite des valeurs dans la même unité, de la plus ancienne à celle-ci
        let serie: Vec<Value> = jours[i..].iter().rev().filter_map(|x| {
            let y = x.valeurs.iter().find(|y| y.code == v.code)?;
            let k = y.commune().filter(|k| c.as_ref().is_some_and(|c| c.unite == k.unite))?;
            Some(json!({ "date": x.date, "v": k.v, "bas": k.bas, "haut": k.haut, "etat": y.etat(), "texte": y.texte() }))
        }).collect();
        let etat = v.etat();
        let deja = anciens.iter().any(|x| x.valeurs.iter().any(|y| y.code == v.code));
        let verdict = e.as_ref().map(|e| e.verdict);
        let groupe = if etat.is_some_and(|x| x != 0) || matches!(verdict, Some(Rapproche | Dehors | Eloigne | Sorti)) { "surveille" } else if verdict == Some(Revenu) { "mieux" } else { "reste" };
        // Que faire : pour tout ce qui est en dehors, même si seule l'autre prise de sang donnait des valeurs de référence
        let k = avant.and_then(|(_, y)| y.commune());
        let (bas, haut) = c.as_ref().map(|c| if c.bas.is_none() && c.haut.is_none() { k.as_ref().map(|k| (k.bas, k.haut)).unwrap_or_default() } else { (c.bas, c.haut) }).unwrap_or_default();
        let cote = etat.filter(|x| *x != 0).map(|x| x > 0).or_else(|| if groupe != "surveille" { None } else { c.as_ref().map(|c| haut.is_some_and(|h| c.v > h)) });
        let conseil = cote.map(|h| crate::conseils::resultat(&v.code, h, c.as_ref().map(|c| c.v), if h { haut } else { bas }, reserves));
        let (gestes, medecin) = (conseil.as_ref().map(|c| c.gestes), conseil.as_ref().map(|c| c.medecin.clone()));
        if let (Some(h), Some(x)) = (cote, conseil) { a_faire.push((v.libelle().to_string(), v.texte(), h, x)); }
        json!({
            "gestes": gestes, "medecin": medecin, "groupe": groupe, "court": court(e.as_ref(), avant.and_then(|(_, y)| y.etat()), etat, deja, avec.is_some()),
            "code": v.code, "nom": v.libelle(), "famille": a.map(|a| a.famille.nom()).unwrap_or(Famille::Autres.nom()), "texte": v.texte(), "bornes": v.bornes(), "etat": etat, "decimales": v.decimales(),
            "v": c.as_ref().map(|c| c.v), "bas": c.as_ref().and_then(|c| c.bas), "haut": c.as_ref().and_then(|c| c.haut), "unite": c.as_ref().map(|c| c.unite.as_str()),
            "avant": avant.map(|(d, y)| { let k = y.commune(); let converti = y.converti(&v.unite); json!({ "date": d, "texte": y.texte(), "converti": converti, "etat": y.etat(),
                // « avant » : la date de comparaison de la page ; sinon le jour est écrit
                "dit": format!("{} : {}", if Some(d) == reference { "avant".into() } else { le(d) }, converti.as_ref().map(|c| format!("≈ {c}")).unwrap_or_else(|| y.texte())),
                "v": k.as_ref().map(|k| k.v), "bas": k.as_ref().and_then(|k| k.bas), "haut": k.as_ref().and_then(|k| k.haut) }) }),
            "verdict": e.as_ref().map(|e| e.verdict.id()), "mot": e.as_ref().map(|e| e.verdict.mot()), "sens": e.as_ref().map(|e| e.verdict.sens()),
            "pourcent": e.as_ref().and_then(|e| e.pourcent), "petit": e.as_ref().map(|e| e.petit), "serie": serie,
            "role": a.map(|a| a.role).unwrap_or(""), "causes": a.map(|a| match etat { Some(1) => a.haut, Some(-1) => a.bas, _ => "" }).unwrap_or(""),
        })
    }).collect();
    let hors = valeurs.iter().filter(|v| matches!(v.etat(), Some(x) if x != 0)).count();
    let manquent: Vec<&str> = if avec.is_some() { base } else { anciens.first() }.map(|x| x.valeurs.iter().filter(|y| !valeurs.iter().any(|v| v.code == y.code)).map(|y| y.libelle()).collect()).unwrap_or_default();
    let sans = valeurs.iter().filter(|v| v.etat().is_none()).count();
    let quand = avec.map(le).unwrap_or_else(|| "la fois d'avant".into());
    json!({
        "date": j.date, "labo": j.labo, "avec": reference, "choisi": avec.is_some(), "prises": j.prises.iter().map(|p| prise(p)).collect::<Vec<_>>(), "lignes": lignes, "conseils": crate::conseils::du_sang(&a_faire), "manquent": manquent,
        "hors": hors, "sansBornes": sans, "compares": compares, "mieux": n[0], "stable": n[1], "moins": n[2], "bilan": bilan(compares, n[0], n[2], hors, sans, valeurs.len(), anciens.is_empty(), &quand),
        "jours": jours.iter().map(|x| json!({ "date": x.date, "labo": x.labo, "nombre": x.valeurs.len(), "hors": x.valeurs.iter().filter(|v| matches!(v.etat(), Some(e) if e != 0)).count() })).collect::<Vec<_>>(),
        "attente": attente,
    })
}

/// La réponse à « est-ce que ça va mieux ? », sur les seules valeurs de référence.
#[allow(clippy::too_many_arguments)]
fn bilan(compares: usize, mieux: usize, moins: usize, hors: usize, sans: usize, total: usize, premiere: bool, quand: &str) -> Value {
    let s = |n: usize| if n > 1 { "s" } else { "" };
    let (titre, teinte) = match (compares, mieux, moins) {
        (0, _, _) if sans == total => ("Pas de valeurs de référence".to_string(), 0),
        (0, _, _) if hors == 0 && sans == 0 => ("Tout est dans les valeurs de référence".into(), 1),
        (0, _, _) if hors == 0 => ("Rien en dehors des valeurs de référence".into(), 1),
        (0, _, _) if premiere => ("Première prise de sang enregistrée".into(), 0),
        (0, _, _) => ("Rien à comparer cette fois".into(), 0),
        (_, 0, 0) if hors == 0 => ("Stable, dans les valeurs de référence".into(), 1),
        (_, 0, 0) => ("Pas de vrai changement".into(), 0),
        (_, _, 0) => (format!("Mieux que {quand}"), 1),
        (_, 0, _) => (format!("Moins bien que {quand}"), -1),
        _ => ("Des progrès, et des points à surveiller".into(), 0),
    };
    let mut t = vec![];
    if mieux > 0 { t.push(format!("{mieux} résultat{} en amélioration", s(mieux))); }
    if moins > 0 { t.push(format!("{moins} qui s'éloigne{} des valeurs de référence", if moins > 1 { "nt" } else { "" })); }
    t.push(match hors { 0 => "aucun résultat en dehors des valeurs de référence".into(), n => format!("{n} résultat{} en dehors des valeurs de référence", s(n)) });
    if sans > 0 { t.push(format!("{sans} sans valeurs de référence")); }
    let t = t.join(", ");
    json!({ "titre": titre, "teinte": teinte, "texte": format!("{}{}.", t.chars().next().unwrap_or(' ').to_uppercase(), t.chars().skip(1).collect::<String>()) })
}

fn prise(p: &Prise) -> Value {
    json!({ "id": p.id, "date": p.date, "labo": p.labo, "fichier": p.fichier, "image": p.image, "valide": p.valide, "motif": p.motif,
        "valeurs": p.valeurs.iter().map(|v| { let mut j = json!(v); j["nom"] = json!(v.libelle()); j["douteuse"] = json!(v.douteuse()); j["texte"] = json!(v.texte()); j["bornes"] = json!(v.bornes()); j }).collect::<Vec<_>>() })
}
