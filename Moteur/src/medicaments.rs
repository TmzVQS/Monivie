//! Base publique des médicaments (ANSM, données ouvertes), gardée sur l'iPhone : chercher par nom, par substance ou par le code d'une
//! boîte, ruptures, génériques, informations de sécurité. Swift télécharge les fichiers entiers ; rien de ce qui est cherché ne sort d'ici.
//! Propre à l'iPhone ; les règles de lecture sont celles de Médifiche (`Bdpm.kt`, `Gs1.kt`).

use anyhow::{bail, Context, Result};
use chrono::{Days, NaiveDate};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::HashMap;
use std::path::Path;
use std::sync::{Arc, RwLock};
use unicode_normalization::UnicodeNormalization;

#[derive(Serialize, Deserialize, Clone, Default)]
pub struct Medicament { pub cis: String, pub nom: String, norme: String, pub forme: String, voies: String, labo: String, vendu: bool, pub substances: Vec<Substance> }
#[derive(Serialize, Deserialize, Clone, Default)]
pub struct Substance { code: String, pub nom: String, norme: String, dosage: String, traitante: bool }
#[derive(Serialize, Deserialize, Clone)]
struct Boite { cip13: String, cip7: String, cis: String, libelle: String, taux: String, prix: String }
#[derive(Serialize, Deserialize, Clone)]
struct Dispo { cip13: String, genre: u8, depuis: Option<NaiveDate>, retour: Option<NaiveDate>, url: String }
#[derive(Serialize, Deserialize, Clone, PartialEq)]
struct Info { du: NaiveDate, au: Option<NaiveDate>, titre: String, url: String }

#[derive(Serialize, Deserialize, Default)]
pub struct Base {
    version: u32,
    pub l: Vec<Medicament>,
    boites: Vec<Boite>,
    dispo: HashMap<String, Vec<Dispo>>,
    /// Chaque information une seule fois : elles concernent souvent des centaines de médicaments.
    infos: Vec<Info>,
    infos_de: HashMap<String, Vec<u32>>,
    conditions: Vec<String>,
    conditions_de: HashMap<String, Vec<u32>>,
    groupes: HashMap<String, Vec<String>>,
    groupe_de: HashMap<String, String>,
    #[serde(skip)]
    par_cis: HashMap<String, usize>,
}

const VERSION: u32 = 1;
const FICHIER: &str = "medicaments.json";
static BASE: RwLock<Option<Arc<Base>>> = RwLock::new(None);

/// Sans accents ni majuscules, un seul espace entre les mots.
pub fn norme(s: &str) -> String {
    let t: String = s.to_lowercase().replace('œ', "oe").nfd().filter(|c| !unicode_normalization::char::is_combining_mark(*c)).map(|c| if c.is_ascii_alphanumeric() { c } else { ' ' }).collect();
    t.split_whitespace().collect::<Vec<_>>().join(" ")
}

/// Les fichiers sont tantôt en UTF-8, tantôt en Windows-1252.
fn decode(b: &[u8]) -> String {
    const HAUT: [char; 32] = ['€', ' ', '‚', 'ƒ', '„', '…', '†', '‡', 'ˆ', '‰', 'Š', '‹', 'Œ', ' ', 'Ž', ' ', ' ', '‘', '’', '“', '”', '•', '–', '—', '˜', '™', 'š', '›', 'œ', ' ', 'ž', 'Ÿ'];
    match std::str::from_utf8(b) { Ok(t) => t.to_string(), Err(_) => b.iter().map(|&c| if (0x80..0xa0).contains(&c) { HAUT[(c - 0x80) as usize] } else { c as char }).collect() }
}

fn date_fr(s: &str) -> Option<NaiveDate> { NaiveDate::parse_from_str(s.trim(), "%d/%m/%Y").ok() }

/// « <a href='https://…'>Titre</a> » → adresse et titre en clair ; rien si ce n'est pas un lien sûr.
fn lien(h: &str) -> Option<(String, String)> {
    let i = h.find("href=")? + 5;
    let q = h[i..].chars().next().filter(|c| *c == '\'' || *c == '"')?;
    let url = h[i + 1..].split(q).next()?.trim().replace("&amp;", "&");
    let url = match url.strip_prefix("http://") { Some(r) => format!("https://{r}"), None => url };
    if !url.starts_with("https://") { return None; }
    let (mut t, mut dans) = (String::new(), false);
    for c in h.chars() { match c { '<' => dans = true, '>' if dans => dans = false, _ if !dans => t.push(c), _ => {} } }
    let t = entites(&t).split_whitespace().collect::<Vec<_>>().join(" ");
    (!t.is_empty()).then_some((url, t))
}

fn entites(s: &str) -> String {
    const NOMS: &[(&str, &str)] = &[("amp", "&"), ("quot", "\""), ("apos", "'"), ("nbsp", " "), ("lt", "<"), ("gt", ">"), ("eacute", "é"), ("egrave", "è"), ("ecirc", "ê"), ("agrave", "à"), ("acirc", "â"), ("ccedil", "ç"), ("ocirc", "ô"), ("icirc", "î"),
        ("iuml", "ï"), ("ugrave", "ù"), ("ucirc", "û"), ("Eacute", "É"), ("Agrave", "À"), ("rsquo", "’"), ("lsquo", "‘"), ("laquo", "«"), ("raquo", "»"), ("ndash", "–"), ("mdash", "—"), ("oelig", "œ"), ("reg", "®"), ("deg", "°"), ("micro", "µ"), ("hellip", "…"), ("euml", "ë"), ("trade", "™")];
    let mut out = String::new();
    let mut r = s;
    while let Some(i) = r.find('&') {
        out.push_str(&r[..i]);
        r = &r[i..];
        let lu = r[1..].find(';').filter(|n| *n <= 8).and_then(|n| {
            let k = &r[1..1 + n];
            let c = if let Some(x) = k.strip_prefix("#x").or(k.strip_prefix("#X")) { u32::from_str_radix(x, 16).ok().and_then(char::from_u32).map(String::from) }
                else if let Some(x) = k.strip_prefix('#') { x.parse().ok().and_then(char::from_u32).map(String::from) }
                else { NOMS.iter().find(|x| x.0 == k).map(|x| x.1.to_string()) };
            c.map(|c| (c, n + 2))
        });
        match lu { Some((c, n)) => { out.push_str(&c); r = &r[n..]; } None => { out.push('&'); r = &r[1..]; } }
    }
    out + r
}

impl Base {
    fn range(mut self) -> Self { self.par_cis = self.l.iter().enumerate().map(|(i, m)| (m.cis.clone(), i)).collect(); self }
    pub fn de(&self, cis: &str) -> Option<&Medicament> { self.par_cis.get(cis).map(|i| &self.l[*i]) }

    /// Lit les fichiers téléchargés dans [d]. Les ruptures, informations, génériques et conditions peuvent manquer, pas la liste.
    fn lit(d: &Path, auj: NaiveDate) -> Result<Base> {
        let f = |n: &str| std::fs::read(d.join(n)).map(|b| decode(&b)).with_context(|| format!("{n} manque"));
        let mut b = Base { version: VERSION, ..Default::default() };
        for x in f("CIS_bdpm.txt")?.lines().map(|l| l.split('\t').collect::<Vec<_>>()).filter(|f| f.len() >= 7 && !f[0].trim().is_empty()) {
            b.l.push(Medicament { cis: x[0].trim().into(), nom: x[1].trim().into(), norme: norme(x[1]), forme: x[2].trim().into(), voies: x[3].trim().replace(';', ", "), labo: x.get(10).unwrap_or(&"").trim().into(), vendu: x[6].trim().eq_ignore_ascii_case("commercialisée"), substances: vec![] });
        }
        b = b.range();
        for x in f("CIS_COMPO_bdpm.txt")?.lines().map(|l| l.split('\t').collect::<Vec<_>>()).filter(|f| f.len() >= 7) {
            let Some(&i) = b.par_cis.get(x[0].trim()) else { continue };
            b.l[i].substances.push(Substance { code: x[2].trim().into(), nom: x[3].trim().into(), norme: norme(x[3]), dosage: x[4].trim().into(), traitante: x[6].trim() == "FT" });
        }
        for x in f("CIS_CIP_bdpm.txt")?.lines().map(|l| l.split('\t').collect::<Vec<_>>()).filter(|f| f.len() >= 7 && !f[6].trim().is_empty()) {
            b.boites.push(Boite { cip13: x[6].trim().into(), cip7: x[1].trim().into(), cis: x[0].trim().into(), libelle: x[2].trim().into(), taux: x.get(8).unwrap_or(&"").trim().into(), prix: x.get(10).unwrap_or(&"").trim().into() });
        }
        if let Ok(t) = f("CIS_CIP_Dispo_Spec.txt") {
            for x in t.lines().map(|l| l.split('\t').collect::<Vec<_>>()).filter(|f| f.len() >= 6) {
                let Ok(genre) = x[2].trim().parse() else { continue };
                b.dispo.entry(x[0].trim().into()).or_default().push(Dispo { cip13: x[1].trim().into(), genre, depuis: date_fr(x[4]), retour: x.get(6).and_then(|d| date_fr(d)), url: x.get(7).map(|u| u.trim()).filter(|u| u.starts_with("https://")).unwrap_or("").into() });
            }
        }
        if let Ok(t) = f("CIS_InfoImportantes.txt") {
            let vieux = auj - Days::new(3 * 365);
            let mut vues: HashMap<(String, String), u32> = HashMap::new();
            for x in t.lines().map(|l| l.split('\t').collect::<Vec<_>>()).filter(|f| f.len() >= 4) {
                let Some(du) = x[1].trim().parse::<NaiveDate>().ok().filter(|d| *d >= vieux) else { continue };
                let Some((url, titre)) = lien(x[3]) else { continue };
                let n = *vues.entry((url.clone(), titre.clone())).or_insert_with(|| { b.infos.push(Info { du, au: x[2].trim().parse().ok(), titre, url }); b.infos.len() as u32 - 1 });
                let l = b.infos_de.entry(x[0].trim().into()).or_default();
                if !l.contains(&n) { l.push(n); }
            }
        }
        if let Ok(t) = f("CIS_CPD_bdpm.txt") {
            let mut vues: HashMap<String, u32> = HashMap::new();
            for x in t.lines().filter_map(|l| l.split_once('\t')).filter(|x| !x.1.trim().is_empty()) {
                let n = *vues.entry(x.1.trim().into()).or_insert_with(|| { b.conditions.push(x.1.trim().into()); b.conditions.len() as u32 - 1 });
                let l = b.conditions_de.entry(x.0.trim().into()).or_default();
                if !l.contains(&n) { l.push(n); }
            }
        }
        if let Ok(t) = f("CIS_GENER_bdpm.txt") {
            for x in t.lines().map(|l| l.split('\t').collect::<Vec<_>>()).filter(|f| f.len() >= 4) {
                let (g, cis) = (x[0].trim().to_string(), x[2].trim().to_string());
                b.groupes.entry(g.clone()).or_default().push(cis.clone());
                b.groupe_de.insert(cis, g);
            }
        }
        Ok(b)
    }

    fn rupture(&self, cis: &str, cip13: &str) -> Value {
        let Some(d) = self.dispo.get(cis).and_then(|l| l.iter().filter(|d| (1..=3).contains(&d.genre) && (d.cip13.is_empty() || cip13.is_empty() || d.cip13 == cip13)).max_by_key(|d| d.depuis)) else { return Value::Null };
        json!({ "genre": d.genre, "titre": match d.genre { 1 => "Rupture de stock", 2 => "Tension d'approvisionnement", _ => "N'est plus fabriqué" }, "depuis": d.depuis, "retour": d.retour, "url": d.url })
    }

    fn infos(&self, cis: &str, auj: NaiveDate) -> Vec<&Info> {
        let mut l: Vec<&Info> = self.infos_de.get(cis).into_iter().flatten().filter_map(|i| self.infos.get(*i as usize)).filter(|i| i.du <= auj && i.au.is_none_or(|a| a >= auj)).collect();
        l.sort_by_key(|i| std::cmp::Reverse(i.du));
        l
    }

    fn resume(&self, m: &Medicament) -> Value {
        json!({ "cis": m.cis, "nom": court(&m.nom), "complet": m.nom, "forme": m.forme, "vendu": m.vendu, "substances": m.substances_dites(), "rupture": self.rupture(&m.cis, ""), "unite": unite(&m.forme) })
    }

    /// Par nom (début de chaque mot), puis par substance : « paracétamol » trouve aussi Doliprane.
    fn cherche(&self, texte: &str) -> Value {
        let q = norme(texte);
        let mots: Vec<&str> = q.split(' ').filter(|m| !m.is_empty()).collect();
        if q.len() < 2 { return json!({ "noms": [], "substances": [] }); }
        let debute = |n: &str, mot: &str| n.starts_with(mot) || n.match_indices(mot).any(|(i, _)| n.as_bytes()[i - 1] == b' ');
        let mut noms: Vec<&Medicament> = vec![];
        let mut subs: Vec<&Medicament> = vec![];
        for m in &self.l {
            if mots.iter().all(|x| debute(&m.norme, x)) { noms.push(m); }
            else if m.vendu && mots.iter().all(|x| debute(&m.norme, x) || m.substances.iter().any(|s| debute(&s.norme, x))) { subs.push(m); }
        }
        noms.sort_by(|a, b| (!a.vendu, !a.norme.starts_with(mots[0]), &a.norme).cmp(&(!b.vendu, !b.norme.starts_with(mots[0]), &b.norme)));
        // Une seule substance d'abord : l'association vient après
        subs.sort_by_key(|m| (m.substances.len() > mots.len(), &m.norme));
        json!({ "total": noms.len() + subs.len(), "noms": noms.iter().take(50).map(|m| self.resume(m)).collect::<Vec<_>>(), "substances": subs.iter().take(50).map(|m| self.resume(m)).collect::<Vec<_>>() })
    }

    fn fiche(&self, cis: &str, cip13: &str, auj: NaiveDate) -> Result<Value> {
        let m = self.de(cis).context("Ce médicament n'est pas dans la base.")?;
        let mut r = self.resume(m);
        r["rupture"] = self.rupture(cis, cip13);
        r["voies"] = json!(m.voies);
        r["labo"] = json!(m.labo);
        r["infos"] = json!(self.infos(cis, auj).iter().take(6).map(|i| json!({ "titre": i.titre, "url": i.url, "jour": i.du })).collect::<Vec<_>>());
        r["conditions"] = json!(self.conditions_de.get(cis).into_iter().flatten().filter_map(|i| self.conditions.get(*i as usize)).collect::<Vec<_>>());
        r["boites"] = json!(self.boites.iter().filter(|b| b.cis == cis).map(|b| json!({ "cip13": b.cip13, "libelle": b.libelle, "taux": b.taux, "prix": b.prix, "par": par_boite(&b.libelle) })).collect::<Vec<_>>());
        let g: Vec<Value> = self.groupe_de.get(cis).and_then(|g| self.groupes.get(g)).into_iter().flatten().filter(|c| *c != cis).filter_map(|c| self.de(c)).filter(|m| m.vendu).map(|m| json!({ "cis": m.cis, "nom": court(&m.nom) })).collect();
        r["generiques"] = json!(g);
        r["notice"] = json!(format!("https://base-donnees-publique.medicaments.gouv.fr/medicament/{cis}/extrait"));
        Ok(r)
    }

    fn boite(&self, c: &Code) -> Option<&Boite> { self.boites.iter().find(|b| if c.cip13.is_empty() { !c.cip7.is_empty() && b.cip7 == c.cip7 } else { b.cip13 == c.cip13 }) }

    fn groupe(&self, cis: &str) -> Option<&String> { self.groupe_de.get(cis) }
}

impl Medicament {
    /// « PARACÉTAMOL 1000 mg », une fois chacune. La « fraction thérapeutique » dit mieux la dose réelle, mais seulement si chaque substance
    /// en a une : sinon une association perdrait l'autre.
    pub fn substances_dites(&self) -> Vec<String> {
        let prend = |t: bool| { let mut l: Vec<String> = vec![]; for s in self.substances.iter().filter(|s| s.traitante == t) { let x = format!("{} {}", s.nom, s.dosage).trim().to_string(); if !l.contains(&x) { l.push(x); } } l };
        let (actives, traitantes) = (prend(false), prend(true));
        if traitantes.len() >= actives.len() { traitantes } else { actives }
    }
}

/// « DOLIPRANE 1000 mg, comprimé » → « DOLIPRANE 1000 mg ».
fn court(nom: &str) -> &str { nom.split(", ").next().unwrap_or(nom).trim() }

/// Forme → unité de prise proposée.
pub fn unite(forme: &str) -> &'static str {
    let f = norme(forme);
    let a = |l: &[&str]| l.iter().any(|x| f.contains(x));
    if a(&["gelule"]) { "gélule" } else if a(&["injectable", "perfusion"]) { "injection" } else if a(&["inhal", "aerosol", "pulverisation"]) { "bouffée" } else if a(&["collyre", "gouttes"]) { "goutte" }
    else if a(&["comprime", "capsule", "lyophilisat"]) { "comprimé" } else if a(&["patch", "transdermique"]) { "patch" } else if a(&["creme", "pommade", "gel"]) { "application" } else if a(&["suppositoire"]) { "suppositoire" }
    else if a(&["solution buvable", "suspension buvable", "sirop"]) { "ml" } else if a(&["sachet", "granul", "poudre"]) { "sachet" } else { "unité" }
}

/// Unités dans la boîte : « 2 plaquettes de 15 comprimés » → 30.
fn par_boite(l: &str) -> Option<u32> {
    let re = |r: &str| fancy_regex::Regex::new(r).unwrap();
    let u = re(r"(?i)(\d+)\s+(comprimé|gélule|capsule|sachet|suppositoire|ampoule|dose|patch|pastille|ovule|lyophilisat|récipient|stylo|seringue)");
    let d = u.captures_iter(l).flatten().last()?;
    let par: u32 = d[1].parse().ok()?;
    let n = re(r"(?i)^(\d+)\s+(plaquette|tube|flacon|sachet|boîte)").captures(l.trim()).ok().flatten().and_then(|c| c[1].parse::<u32>().ok());
    Some(match n { Some(n) if n > 1 && d.get(0)?.start() > 0 => n.checked_mul(par)?, _ => par }).filter(|n| (1..=2000).contains(n))
}

// ---------- Code d'une boîte (GS1) ----------

#[derive(Default, Debug, PartialEq)]
pub struct Code { cip13: String, cip7: String, lot: String, fin: Option<NaiveDate> }

/// Clé de contrôle d'un EAN13 : un chiffre mal tapé ou mal lu est écarté.
fn ean(s: &str) -> bool {
    let d: Vec<u32> = s.chars().filter_map(|c| c.to_digit(10)).collect();
    d.len() == 13 && s.len() == 13 && (10 - d[..12].iter().enumerate().map(|(i, x)| x * if i % 2 == 0 { 1 } else { 3 }).sum::<u32>() % 10) % 10 == d[12]
}

fn code(brut: &str) -> Result<Code> {
    let mut s = brut.trim();
    if s.starts_with(']') && s.is_char_boundary(3) && s.len() > 3 { s = &s[3..]; }
    let s = s.trim_start_matches('\u{1d}');
    let chiffres: String = s.chars().filter(|c| !c.is_whitespace()).collect();
    if !chiffres.is_empty() && chiffres.len() <= 14 && chiffres.chars().all(|c| c.is_ascii_digit()) {
        return match chiffres.len() {
            7 => Ok(Code { cip7: chiffres, ..Default::default() }),
            13 if ean(&chiffres) => Ok(Code { cip13: chiffres, ..Default::default() }),
            14 if chiffres.starts_with('0') && ean(&chiffres[1..]) => Ok(Code { cip13: chiffres[1..].into(), ..Default::default() }),
            13 | 14 => bail!("Ce numéro contient une erreur : vérifiez chaque chiffre."),
            _ => bail!("Le code d'une boîte a 13 chiffres et commence par 3400."),
        };
    }
    if !s.is_ascii() { bail!("Ce n'est pas le code d'une boîte de médicament."); }
    let mut r = Code::default();
    // « (01)03400…(17)280831 » ou la forme brute
    let s: String = if s.starts_with('(') { s.replace('(', "\u{1d}").replace(')', "") } else { s.into() };
    let mut i = 0;
    while i + 2 <= s.len() {
        if s.as_bytes()[i] == 0x1d { i += 1; continue; }
        let ai = &s[i..i + 2];
        let fixe = match ai { "00" => 18, "01" | "02" => 14, "11" | "12" | "13" | "15" | "16" | "17" => 6, "20" => 2, _ => 0 };
        let (v, fin) = if fixe > 0 { let f = (i + 2 + fixe).min(s.len()); (&s[i + 2..f], f) } else {
            let n = match ai.as_bytes()[0] { b'1' | b'9' => 2, b'2' if ai == "21" || ai == "22" => 2, b'2' | b'4' | b'7' => 3, _ => 4 };
            let f = s[i..].find('\u{1d}').map_or(s.len(), |x| i + x);
            (if i + n <= f { &s[i + n..f] } else { "" }, f)
        };
        match ai {
            "01" if v.len() == 14 && v.starts_with('0') && ean(&v[1..]) => r.cip13 = v[1..].into(),
            "10" => r.lot = v.chars().take(20).collect(),
            "17" if v.len() == 6 => r.fin = v[..2].parse::<i32>().ok().zip(v[2..4].parse::<u32>().ok()).zip(v[4..].parse::<u32>().ok()).and_then(|((a, m), j)| {
                // Jour « 00 » : fin du mois
                if j > 0 { NaiveDate::from_ymd_opt(2000 + a, m, j) } else { NaiveDate::from_ymd_opt(2000 + a, m, 1).and_then(|d| (d + chrono::Months::new(1)).pred_opt()) }
            }),
            _ => {}
        }
        i = fin;
    }
    if r.cip13.is_empty() { bail!("Ce n'est pas le code d'une boîte de médicament française."); }
    Ok(r)
}

// ---------- Vérifier ----------

/// Ce qu'on prend déjà, pour comparer.
pub struct Pris<'a> { pub nom: &'a str, pub cis: &'a str, pub substances: &'a [String] }

/// La substance sans son sel ni sa dose : « AMLODIPINE (BÉSILATE D') » et « AMLODIPINE » sont la même.
fn racine(s: &str) -> String {
    let n = norme(s.split(['(', ',']).next().unwrap_or(s));
    n.split(' ').take_while(|m| !m.chars().next().is_some_and(|c| c.is_ascii_digit())).filter(|m| !["chlorhydrate", "sodique", "potassique", "calcique", "magnesique", "base", "anhydre", "monohydrate", "dihydrate", "trihydrate", "hydrate", "maleate", "besilate", "mesilate", "tartrate", "succinate", "phosphate", "sulfate", "acetate", "citrate", "fumarate", "de", "d"].contains(m)).collect::<Vec<_>>().join(" ")
}

/// Doublons et allergies déclarées, ruptures, alertes. Jamais « tout va bien » : les interactions ne sont pas dans cette base.
pub fn verifie(cis: &str, nom: &str, substances: &[String], deja: &[Pris], allergies: &[String], auj: NaiveDate) -> Vec<Value> {
    let base = BASE.read().unwrap_or_else(|e| e.into_inner()).clone();
    let mut l = vec![];
    for p in deja {
        // Le nom tel qu'écrit, avec ses accents et sans la dose
        let communes: Vec<String> = substances.iter().filter(|m| { let r = racine(m); r.len() > 2 && p.substances.iter().any(|s| racine(s) == r) })
            .map(|m| m.split(['(', ',']).next().unwrap_or(m).split(' ').take_while(|x| !x.starts_with(|c: char| c.is_ascii_digit())).collect::<Vec<_>>().join(" ").trim().to_lowercase()).collect();
        let groupe = !cis.is_empty() && p.cis != cis && base.as_ref().is_some_and(|b| b.groupe(cis).is_some() && b.groupe(cis) == b.groupe(p.cis));
        if !communes.is_empty() || groupe || (!cis.is_empty() && p.cis == cis) {
            let quoi = communes.first().map(|c| format!("la même substance ({c})")).unwrap_or("le même médicament".into());
            l.push(json!({ "genre": "doublon", "niveau": 2, "titre": format!("Déjà pris avec {}", p.nom), "texte": format!("Les deux contiennent {quoi} : les doses s'additionnent. Demandez à votre pharmacien avant de prendre les deux.") }));
        }
    }
    let tout = format!(" {} {} ", norme(nom), substances.iter().map(|s| norme(s)).collect::<Vec<_>>().join(" "));
    for a in allergies {
        let n = norme(a);
        if n.len() > 2 && tout.contains(&format!(" {n}")) { l.push(json!({ "genre": "allergie", "niveau": 3, "titre": format!("Allergie notée : {a}"), "texte": "Ce médicament semble contenir ce à quoi vous êtes allergique. Ne le prenez pas sans l'avis d'un médecin ou d'un pharmacien." })); }
    }
    if let Some(b) = base && !cis.is_empty() {
        let r = b.rupture(cis, "");
        if !r.is_null() { l.push(json!({ "genre": "rupture", "niveau": 1, "titre": r["titre"], "texte": "Demandez à votre pharmacien : il connaît les solutions de remplacement.", "url": r["url"] })); }
        for i in b.infos(cis, auj).into_iter().take(2) { l.push(json!({ "genre": "info", "niveau": 1, "titre": "Information de l'agence du médicament", "texte": i.titre, "url": i.url })); }
    }
    l.sort_by_key(|x| std::cmp::Reverse(x["niveau"].as_i64()));
    l
}

// ---------- Méthodes ----------

fn base(d: &Path) -> Result<Arc<Base>> {
    if let Some(b) = BASE.read().unwrap_or_else(|e| e.into_inner()).as_ref() { return Ok(b.clone()); }
    let b: Base = serde_json::from_slice(&std::fs::read(d.join(FICHIER)).context("La liste des médicaments n'est pas encore téléchargée.")?)?;
    if b.version != VERSION { bail!("La liste des médicaments est à télécharger à nouveau."); }
    let b = Arc::new(b.range());
    *BASE.write().unwrap_or_else(|e| e.into_inner()) = Some(b.clone());
    Ok(b)
}

pub fn appel(m: &str, a: &Value, auj: NaiveDate) -> Result<Value> {
    let t = |k: &str| a[k].as_str().unwrap_or("");
    let d = Path::new(t("dossier"));
    Ok(match m {
        // Rend la mémoire : la liste se relit en un instant
        "medicament.oublie" => { *BASE.write().unwrap_or_else(|e| e.into_inner()) = None; Value::Null }
        "medicament.charge" => json!({ "nombre": base(d)?.l.len() }),
        // Fichiers téléchargés dans `de` ; l'ancienne liste reste tant que la nouvelle n'est pas complète
        "medicament.importe" => {
            let neuve = Base::lit(Path::new(t("de")), auj)?;
            let avant = base(d).map(|b| b.l.len()).unwrap_or(0);
            if neuve.l.len() < 1000.max(avant * 8 / 10) || neuve.boites.len() < 1000 { bail!("La liste reçue est incomplète ({} médicaments) : l'ancienne est gardée.", neuve.l.len()); }
            std::fs::create_dir_all(d)?;
            let tmp = d.join("medicaments.part");
            std::fs::write(&tmp, serde_json::to_vec(&neuve)?)?;
            std::fs::rename(&tmp, d.join(FICHIER))?;
            let n = neuve.l.len();
            *BASE.write().unwrap_or_else(|e| e.into_inner()) = Some(Arc::new(neuve.range()));
            json!({ "nombre": n })
        }
        "medicament.cherche" => base(d)?.cherche(t("texte")),
        "medicament.fiche" => base(d)?.fiche(t("cis"), t("cip13"), auj)?,
        "medicament.code" => {
            let (c, b) = (code(t("code"))?, base(d)?);
            let x = b.boite(&c).context("Cette boîte n'est pas dans la base : ce n'est peut-être pas un médicament, ou il n'est plus vendu.")?;
            json!({ "cis": x.cis, "cip13": x.cip13, "lot": c.lot, "fin": c.fin, "perime": c.fin.is_some_and(|f| f < auj), "par": par_boite(&x.libelle), "libelle": x.libelle })
        }
        m => bail!("méthode inconnue : {m}"),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn codes_de_boite() {
        let c = code("010340093000012017280800102A4\u{1d}21SN1234").unwrap();
        assert_eq!((c.cip13.as_str(), c.fin, c.lot.as_str()), ("3400930000120", NaiveDate::from_ymd_opt(2028, 8, 31), "2A4"));
        assert_eq!(code("]d2010340093000012017280815").unwrap().fin, NaiveDate::from_ymd_opt(2028, 8, 15));
        assert_eq!(code("(01)03400930000120(17)280831(10)A12").unwrap().lot, "A12");
        assert_eq!(code("3400 9300 0012 0").unwrap().cip13, "3400930000120");
        for faux in ["3400930000121", "12345", "https://exemple.fr", "", "é", "(", "01034009300001", "]d2"] { assert!(code(faux).is_err(), "{faux}"); }
    }

    #[test]
    fn textes_de_la_base() {
        assert_eq!(par_boite("2 plaquettes de 15 comprimés"), Some(30));
        assert_eq!(par_boite("plaquette(s) PVC PVDC aluminium de 90 comprimé(s)"), Some(90));
        assert_eq!(par_boite("1 flacon en verre de 100 ml"), None);
        assert_eq!((unite("comprimé pelliculé"), unite("gélule"), unite("solution injectable"), unite("gel")), ("comprimé", "gélule", "injection", "application"));
        assert_eq!(decode(&[0x50, 0xc9, 0x45, 0x9c]), "PÉEœ");
        assert_eq!(lien("<a target='_blank' title=\"x\" href='http://ansm.sante.fr/a?b&amp;c'>Fen&ecirc;tre &amp; d&#39;autres</a>"), Some(("https://ansm.sante.fr/a?b&c".into(), "Fenêtre & d'autres".into())));
        assert_eq!(lien("<a href='javascript:alert(1)'>x</a>"), None);
        assert_eq!(racine("AMLODIPINE (BÉSILATE D') 5 mg"), racine("AMLODIPINE"));
        assert_ne!(racine("FER"), racine("FERITINE"));
    }

    /// Sur les vrais fichiers : `BDPM=dossier cargo test base_reelle -- --nocapture`.
    #[test]
    fn base_reelle() {
        let Ok(de) = std::env::var("BDPM") else { return };
        let (t, auj) = (tempfile::tempdir().unwrap(), crate::tableau::aujourdhui());
        let dossier = t.path().to_str().unwrap();
        let d = |m: &str, mut a: Value| { a["dossier"] = json!(dossier); let t = std::time::Instant::now(); let r = appel(m, &a, auj).unwrap(); println!("{m} {:?}", t.elapsed()); r };
        println!("{}", d("medicament.importe", json!({ "de": de })));
        println!("taille {}", std::fs::metadata(t.path().join(FICHIER)).unwrap().len());
        d("medicament.oublie", json!({}));
        d("medicament.charge", json!({}));
        let r = d("medicament.cherche", json!({ "texte": "doliprane 1000" }));
        assert!(r["noms"][0]["nom"].as_str().unwrap().starts_with("DOLIPRANE 1000"), "{r}");
        let f = d("medicament.fiche", json!({ "cis": r["noms"][0]["cis"] }));
        println!("{}", serde_json::to_string_pretty(&f).unwrap().chars().take(2500).collect::<String>());
        assert!(d("medicament.cherche", json!({ "texte": "paracétamol" }))["substances"].as_array().unwrap().iter().any(|m| m["nom"].as_str().unwrap().contains("DOLIPRANE")));
        let c = d("medicament.code", json!({ "code": f["boites"][0]["cip13"] }));
        assert_eq!(c["cis"], f["cis"]);
        let sub: Vec<String> = serde_json::from_value(f["substances"].clone()).unwrap();
        let e = ["PARACÉTAMOL 500 mg".to_string()];
        let v = verifie(f["cis"].as_str().unwrap(), "Doliprane", &sub, &[Pris { nom: "Efferalgan", cis: "", substances: &e }], &["Paracétamol".into()], auj);
        assert_eq!((v[0]["genre"].as_str(), v[1]["genre"].as_str()), (Some("allergie"), Some("doublon")));
    }
}
