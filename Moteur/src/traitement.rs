//! Traitements de la personne : ce qui est prévu, ce qui a été pris, le stock, et si cela va mieux. Propre à l'iPhone.
//! Gardé à part de la santé (`traitements.dat`, chiffré avec la même clé) : effacer ou relire Santé n'y touche pas, et rien n'est envoyé.
//! Les heures sont celles de la montre au poignet (minutes depuis minuit) : 8 h reste 8 h en voyage et au changement d'heure.

use crate::medicaments::{self, Pris};
use crate::sante::{chiffre, dechiffre, Cle};
use anyhow::{bail, Context, Result};
use chrono::{Datelike, Days, Local, NaiveDate, Timelike};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::path::{Path, PathBuf};
use std::sync::RwLock;

#[derive(Clone, Copy, Debug, PartialEq, Serialize, Deserialize)]
pub struct Prise { pub minute: u16, pub qte: f64 }

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Traitement {
    pub id: String,
    pub nom: String,
    pub cis: String,
    pub substances: Vec<String>,
    pub unite: String,
    pub prises: Vec<Prise>,
    /// Lundi = bit 0. Sert quand `tous_les` vaut 0.
    pub semaine: u8,
    /// Tous les N jours depuis le début ; 0 : les jours de `semaine`.
    pub tous_les: u16,
    pub besoin: bool,
    /// Si besoin : prises par jour au plus, et minutes au moins entre deux (0 : pas indiqué).
    pub max_jour: u16,
    pub ecart: u16,
    pub debut: NaiveDate,
    pub fin: Option<NaiveDate>,
    pub ordonnance: Option<NaiveDate>,
    pub stock: Option<f64>,
    pub par_boite: u32,
    pub pour: String,
    pub medecin: String,
    pub notes: String,
    pub rappel: bool,
    pub arrete: Option<NaiveDate>,
    /// Depuis quand l'horaire est celui-ci : les prises d'avant ne sont pas « oubliées ».
    pub suivi: (NaiveDate, u16),
}

impl Default for Traitement {
    fn default() -> Self {
        let j = crate::tableau::aujourdhui();
        Traitement { id: String::new(), nom: String::new(), cis: String::new(), substances: vec![], unite: "comprimé".into(), prises: vec![], semaine: 127, tous_les: 0, besoin: false, max_jour: 0, ecart: 0, debut: j, fin: None, ordonnance: None,
            stock: None, par_boite: 0, pour: String::new(), medecin: String::new(), notes: String::new(), rappel: true, arrete: None, suivi: (j, 0) }
    }
}

/// Une prise notée, ou sautée volontairement. `prevu` : elle répond à une prise prévue ce jour-là à cette minute.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Fait { pub id: String, pub jour: NaiveDate, pub minute: u16, pub prevu: bool, pub t: i64, pub qte: f64, pub saute: bool }

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Changement { pub id: String, pub nom: String, pub jour: NaiveDate, pub genre: String, pub texte: String, pub avis: Option<i8> }

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Suivi { pub l: Vec<Traitement>, pub faits: Vec<Fait>, pub changements: Vec<Changement>, pub allergies: Vec<String> }

struct Coffre { f: PathBuf, cle: Cle, d: Suivi }
static COFFRE: RwLock<Option<Coffre>> = RwLock::new(None);
const NOM: &str = "traitements";

/// Ouvre le fichier des traitements. `true` : illisible avec cette clé, il est mis de côté (jamais effacé).
pub fn ouvre(d: &Path, cle: Cle) -> Result<bool> {
    let f = d.join("traitements.dat");
    let mut perdu = false;
    let s = if f.exists() {
        let b = std::fs::read(&f).context("traitements illisibles pour l'instant")?;
        match dechiffre(&cle, &b, NOM).and_then(|b| Ok(serde_json::from_slice(&b)?)) {
            Ok(s) => s,
            Err(_) => { std::fs::rename(&f, d.join("traitements.illisible"))?; perdu = true; Suivi::default() }
        }
    } else { Suivi::default() };
    *COFFRE.write().unwrap_or_else(|e| e.into_inner()) = Some(Coffre { f, cle, d: s });
    Ok(perdu)
}

fn lit<T>(f: impl FnOnce(&Suivi) -> T) -> Result<T> { COFFRE.read().unwrap_or_else(|e| e.into_inner()).as_ref().map(|c| f(&c.d)).context("données fermées") }

fn change<T>(f: impl FnOnce(&mut Suivi) -> Result<T>) -> Result<T> {
    let mut g = COFFRE.write().unwrap_or_else(|e| e.into_inner());
    let c = g.as_mut().context("données fermées")?;
    let mut d = c.d.clone();
    let r = f(&mut d)?;
    if d != c.d {
        let tmp = c.f.with_extension("part");
        entrepot::pairing::write_private(&tmp, &chiffre(&c.cle, &serde_json::to_vec(&d)?, NOM)?)?;
        std::fs::rename(&tmp, &c.f)?;
        c.d = d;
    }
    Ok(r)
}

// ---------- Calendrier ----------

impl Traitement {
    fn actif(&self, j: NaiveDate) -> bool { j >= self.debut && self.fin.is_none_or(|f| j <= f) && self.arrete.is_none_or(|a| j < a) }
    fn prevu(&self, j: NaiveDate) -> bool {
        !self.besoin && self.actif(j) && if self.tous_les > 0 { (j - self.debut).num_days() % self.tous_les as i64 == 0 } else { self.semaine >> j.weekday().num_days_from_monday() & 1 == 1 }
    }
    /// Les prises de ce jour, celles d'avant le début du suivi exceptées.
    fn prises_du(&self, j: NaiveDate) -> impl Iterator<Item = &Prise> { let oui = self.prevu(j); self.prises.iter().filter(move |p| oui && (j, p.minute) >= self.suivi) }
    fn par_jour(&self) -> f64 {
        if self.besoin { return 0.0; }
        let q: f64 = self.prises.iter().map(|p| p.qte).sum();
        if self.tous_les > 0 { q / self.tous_les as f64 } else { q * (self.semaine & 127).count_ones() as f64 / 7.0 }
    }
    /// Jours entiers que couvre le stock, en suivant l'horaire (et non une moyenne) : une prise par semaine ne finit pas « dans 3 jours ».
    fn reste(&self, auj: NaiveDate, deja: f64) -> Option<(i64, Option<NaiveDate>)> {
        let mut s = self.stock? + deja;
        if self.par_jour() <= 0.0 { return None; }
        for i in 0..400i64 {
            let j = auj + Days::new(i as u64);
            if self.prevu(j) { for p in &self.prises { s -= p.qte; if s < -1e-6 { return Some((i, Some(j))); } } }
        }
        Some((400, None))
    }
    fn horaire(&self) -> String {
        if self.besoin {
            let mut t = String::from("Si besoin");
            if self.max_jour > 0 { t += &format!(", {} fois par jour au plus", self.max_jour); }
            if self.ecart > 0 { t += &format!(", {} entre deux", duree(self.ecart)); }
            return t;
        }
        let h = self.prises.iter().map(|p| format!("{} à {}", quantite(p.qte, &self.unite), heure(p.minute))).collect::<Vec<_>>().join(", ");
        let j = match (self.tous_les, self.semaine & 127) {
            (1, _) | (0, 127) => "tous les jours".into(),
            (2, _) => "un jour sur deux".into(),
            (n, _) if n > 0 => format!("tous les {n} jours"),
            (_, s) => (0..7).filter(|i| s >> i & 1 == 1).map(|i| ["lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"][i]).collect::<Vec<_>>().join(", "),
        };
        format!("{h}, {j}")
    }
}

fn heure(m: u16) -> String { if m % 60 == 0 { format!("{} h", m / 60) } else { format!("{} h {:02}", m / 60, m % 60) } }
fn duree(m: u16) -> String { if m < 60 { format!("{m} min") } else { heure(m) } }
/// « 1 comprimé », « 2 gélules », « ½ comprimé », « 1,5 comprimé », « 5 ml ».
pub fn quantite(q: f64, u: &str) -> String {
    let n = if (q - 0.5).abs() < 1e-9 { "½".into() } else if (q - 0.25).abs() < 1e-9 { "¼".into() } else { format!("{}", (q * 100.0).round() / 100.0).replace('.', ",") };
    format!("{n} {u}{}", if q >= 2.0 && u != "ml" && !u.ends_with(['s', 'x']) { "s" } else { "" })
}
fn jour_dit(j: NaiveDate) -> String { format!("{}{} {}", j.day(), if j.day() == 1 { "er" } else { "" }, ["janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre"][j.month0() as usize]) }

// ---------- Ce que montre l'appli ----------

fn note<'a>(d: &'a Suivi, id: &str, j: NaiveDate, m: u16) -> Option<&'a Fait> { d.faits.iter().rev().find(|f| f.prevu && f.id == id && f.jour == j && f.minute == m) }

/// `maintenant` : minutes depuis minuit.
fn page(d: &Suivi, auj: NaiveDate, maintenant: u16) -> Value {
    let mut prises: Vec<Value> = vec![];
    for (j, hier) in [(auj - Days::new(1), true), (auj, false)] {
        for t in d.l.iter() {
            for p in t.prises_du(j) {
                let f = note(d, &t.id, j, p.minute);
                // Minutes de retard ; une prise d'hier soir oubliée reste visible jusqu'à midi au plus
                let retard = maintenant as i64 - p.minute as i64 + if hier { 1440 } else { 0 };
                if hier && (f.is_some() || retard > 720) { continue; }
                let etat = match f { Some(f) if f.saute => "saute", Some(_) => "pris", None if retard < -30 => "avenir", None if retard <= 60 => "maintenant", None => "retard" };
                prises.push(json!({ "id": t.id, "nom": t.nom, "jour": j, "hier": hier, "minute": p.minute, "heure": heure(p.minute), "qte": quantite(p.qte, &t.unite), "etat": etat, "t": f.map(|f| f.t), "pour": t.pour }));
            }
        }
    }
    prises.sort_by_key(|p| (!p["hier"].as_bool().unwrap(), p["minute"].as_u64()));
    let ms = Local::now().timestamp_millis();
    let besoin: Vec<Value> = d.l.iter().filter(|t| t.besoin && t.actif(auj)).map(|t| {
        let pris: Vec<&Fait> = d.faits.iter().filter(|f| f.id == t.id && f.jour == auj && !f.saute).collect();
        let dernier = d.faits.iter().filter(|f| f.id == t.id && !f.saute).map(|f| f.t).max();
        let des = dernier.map(|x| x + t.ecart as i64 * 60_000).filter(|x| t.ecart > 0 && *x > ms);
        json!({ "id": t.id, "nom": t.nom, "qte": quantite(t.prises.first().map_or(1.0, |p| p.qte), &t.unite), "nombre": pris.len(), "max": t.max_jour, "atteint": t.max_jour > 0 && pris.len() >= t.max_jour as usize, "dernier": dernier, "des": des, "pour": t.pour })
    }).collect();
    let fiches: Vec<Value> = d.l.iter().map(|t| fiche(d, t, auj)).collect();
    let (actifs, finis): (Vec<Value>, Vec<Value>) = fiches.into_iter().partition(|f| f["fini"] == false);
    let avis = d.changements.iter().enumerate().rev().find(|(_, c)| c.avis.is_none() && c.genre != "arret" && (14..=45).contains(&(auj - c.jour).num_days()) && d.l.iter().any(|t| t.id == c.id && !t.besoin && t.actif(auj)))
        .map(|(i, c)| json!({ "rang": i, "nom": c.nom, "texte": c.texte, "jour": c.jour }));
    let alertes: Vec<Value> = actifs.iter().flat_map(|f| f["alertes"].as_array().cloned().unwrap_or_default()).collect();
    let restent = prises.iter().filter(|p| ["maintenant", "retard"].contains(&p["etat"].as_str().unwrap())).count();
    json!({ "vide": d.l.is_empty(), "prises": prises, "besoin": besoin, "actifs": actifs, "finis": finis, "avis": avis, "alertes": alertes, "allergies": d.allergies, "restent": restent,
        "changements": d.changements.iter().rev().take(40).map(|c| json!({ "nom": c.nom, "jour": c.jour, "texte": c.texte, "avis": c.avis })).collect::<Vec<_>>() })
}

fn fiche(d: &Suivi, t: &Traitement, auj: NaiveDate) -> Value {
    let fini = t.arrete.is_some() || t.fin.is_some_and(|f| f < auj);
    // Sur 30 jours finis : pris, sautés, non notés
    let (mut pris, mut sautes, mut manques, mut jours) = (0, 0, 0, vec![]);
    for i in (1..=30u64).rev() {
        let j = auj - Days::new(i);
        let (mut a, mut n) = (0, 0);
        for p in t.prises_du(j) { n += 1; match note(d, &t.id, j, p.minute) { Some(f) if f.saute => sautes += 1, Some(_) => { pris += 1; a += 1; } None => manques += 1 } }
        if n > 0 { jours.push(json!({ "jour": j, "pris": a, "prevus": n })); }
    }
    let total = pris + sautes + manques;
    // Déjà pris aujourd'hui : le calcul du stock repart du matin
    let deja: f64 = d.faits.iter().filter(|f| f.id == t.id && f.jour == auj && f.prevu && !f.saute).map(|f| f.qte).sum();
    let reste = t.reste(auj, deja);
    let mut alertes = vec![];
    let mut alerte = |genre: &str, niveau: u8, texte: String| alertes.push(json!({ "id": t.id, "nom": t.nom, "genre": genre, "niveau": niveau, "texte": texte }));
    if !fini {
        if let Some((n, Some(j))) = reste && n <= 7 && t.fin.is_none_or(|f| j <= f) { alerte("stock", if n <= 2 { 2 } else { 1 }, if n == 0 { format!("{} : il n'en reste pas assez pour aujourd'hui.", t.nom) } else { format!("{} : il en manquera {}.", t.nom, if n == 1 { "demain".into() } else { format!("le {}", jour_dit(j)) }) }); }
        else if t.besoin && t.stock.is_some_and(|s| s <= 3.0) { alerte("stock", 1, format!("{} : il en reste {}.", t.nom, quantite(t.stock.unwrap_or(0.0), &t.unite))); }
        if let Some(o) = t.ordonnance { let n = (o - auj).num_days(); if n <= 14 { alerte("ordonnance", if n < 0 { 2 } else { 1 }, if n < 0 { format!("{} : l'ordonnance est finie depuis le {}.", t.nom, jour_dit(o)) } else { format!("{} : l'ordonnance se termine le {}. Pensez à la faire renouveler.", t.nom, jour_dit(o)) }); } }
    }
    let mut v = serde_json::to_value(t).unwrap();
    v["fini"] = json!(fini);
    v["horaire"] = json!(t.horaire());
    v["observance"] = json!({ "pris": pris, "sautes": sautes, "manques": manques, "part": (total > 0).then(|| pris as f64 / total as f64), "jours": jours });
    v["resteJours"] = json!(reste.map(|r| r.0));
    v["resteTexte"] = json!(t.stock.map(|s| { let q = quantite(s.max(0.0), &t.unite); match reste { Some((n, Some(j))) if n > 0 => format!("{q}, jusqu'au {}", jour_dit(j - Days::new(1))), _ => q } }));
    v["alertes"] = json!(alertes);
    v["historique"] = json!(d.faits.iter().rev().filter(|f| f.id == t.id).take(60).map(|f| json!({ "jour": f.jour, "minute": f.minute, "prevu": f.prevu, "heure": heure(f.minute), "t": f.t, "saute": f.saute, "qte": quantite(f.qte, &t.unite) })).collect::<Vec<_>>());
    v
}

/// Les prochains moments à rappeler, les médicaments de la même minute ensemble. Ce qui est déjà noté n'y est pas.
fn rappels(d: &Suivi, auj: NaiveDate, maintenant: u16) -> Value {
    let mut m: std::collections::BTreeMap<(NaiveDate, u16), Vec<&Traitement>> = Default::default();
    for i in 0..60u64 {
        let j = auj + Days::new(i);
        for t in d.l.iter().filter(|t| t.rappel) { for p in t.prises_du(j) { if (i > 0 || p.minute > maintenant) && note(d, &t.id, j, p.minute).is_none() { let l = m.entry((j, p.minute)).or_default(); if !l.iter().any(|x| x.id == t.id) { l.push(t); } } } }
        if m.len() > 60 { break; }
    }
    json!(m.into_iter().take(60).map(|((j, n), l)| json!({ "jour": j, "minute": n, "heure": heure(n), "ids": l.iter().map(|t| &t.id).collect::<Vec<_>>(),
        "textes": l.iter().map(|t| format!("{} : {}", t.nom, quantite(t.prises.iter().filter(|p| p.minute == n).map(|p| p.qte).sum(), &t.unite))).collect::<Vec<_>>() })).collect::<Vec<_>>())
}

/// La liste à montrer à un médecin, en texte simple.
fn liste(d: &Suivi, auj: NaiveDate) -> String {
    let mut t = format!("Mes traitements au {} {}\n", jour_dit(auj), auj.year());
    for x in d.l.iter().filter(|t| t.actif(auj)) {
        t += &format!("\n• {}\n  {}", x.nom, x.horaire());
        if !x.substances.is_empty() { t += &format!("\n  Substance : {}", x.substances.join(", ")); }
        t += &format!("\n  Depuis le {} {}", jour_dit(x.debut), x.debut.year());
        if let Some(f) = x.fin { t += &format!(", jusqu'au {} {}", jour_dit(f), f.year()); }
        if !x.pour.is_empty() { t += &format!("\n  Pour : {}", x.pour); }
        t += "\n";
    }
    if !d.allergies.is_empty() { t += &format!("\nAllergies : {}\n", d.allergies.join(", ")); }
    t
}

// ---------- Changer ----------

fn trouve<'a>(d: &'a mut Suivi, id: &str) -> Result<&'a mut Traitement> { d.l.iter_mut().find(|t| t.id == id).context("traitement introuvable") }

fn stock(d: &mut Suivi, id: &str, v: f64) { if let Some(s) = d.l.iter_mut().find(|t| t.id == id).and_then(|t| t.stock.as_mut()) { *s = ((*s + v) * 1000.0).round().max(0.0) / 1000.0; } }

/// Note une prise prévue. Notée deux fois (l'appli et la notification), elle ne compte qu'une ; notée autrement, elle se corrige.
fn pose(d: &mut Suivi, id: &str, jour: NaiveDate, minute: u16, saute: bool, t: i64) -> Result<()> {
    let x = trouve(d, id)?;
    let qte: f64 = x.prises.iter().filter(|p| p.minute == minute).map(|p| p.qte).sum();
    if qte <= 0.0 { bail!("cette prise n'est plus prévue"); }
    if note(d, id, jour, minute).is_some_and(|f| f.saute == saute) { return Ok(()); }
    retire(d, id, jour, minute, true);
    if !saute { stock(d, id, -qte); }
    d.faits.push(Fait { id: id.into(), jour, minute, prevu: true, t, qte, saute });
    Ok(())
}

fn retire(d: &mut Suivi, id: &str, jour: NaiveDate, minute: u16, prevu: bool) -> bool {
    let Some(i) = d.faits.iter().rposition(|f| f.id == id && f.jour == jour && f.minute == minute && f.prevu == prevu) else { return false };
    let f = d.faits.remove(i);
    if !f.saute { stock(d, id, f.qte); }
    true
}

fn garde(d: &mut Suivi, a: &Value, auj: NaiveDate, maintenant: u16) -> Result<Value> {
    let mut t: Traitement = serde_json::from_value(a.clone()).context("traitement incomplet")?;
    let net = |s: &str, n: usize| s.trim().chars().filter(|c| !c.is_control() || *c == '\n').take(n).collect::<String>();
    (t.nom, t.unite, t.pour, t.medecin, t.notes) = (net(&t.nom, 120), net(&t.unite, 30), net(&t.pour, 120), net(&t.medecin, 120), net(&t.notes, 2000));
    if t.nom.is_empty() { bail!("Donnez un nom au médicament."); }
    if t.unite.is_empty() { t.unite = "unité".into(); }
    t.prises.retain(|p| p.minute < 1440 && p.qte.is_finite() && p.qte > 0.0 && p.qte <= 1000.0);
    t.prises.sort_by_key(|p| p.minute);
    t.prises.dedup_by(|b, a| if a.minute == b.minute { a.qte += b.qte; true } else { false });
    if t.prises.is_empty() { if t.besoin { t.prises.push(Prise { minute: 0, qte: 1.0 }); } else { bail!("Ajoutez au moins une heure de prise."); } }
    t.semaine &= 127;
    if !t.besoin && t.tous_les == 0 && t.semaine == 0 { bail!("Choisissez au moins un jour."); }
    if t.fin.is_some_and(|f| f < t.debut) { bail!("La fin est avant le début."); }
    if t.stock.is_some_and(|s| !s.is_finite() || s < 0.0) { t.stock = None; }
    match d.l.iter().position(|x| x.id == t.id && !t.id.is_empty()) {
        Some(i) => {
            let v = &d.l[i];
            let change = (&v.prises, v.semaine, v.tous_les, v.besoin, v.debut) != (&t.prises, t.semaine, t.tous_les, t.besoin, t.debut);
            t.arrete = v.arrete;
            t.suivi = if change { (auj, maintenant) } else { v.suivi };
            // Une dose changée compte pour « ça va mieux ? » ; une heure déplacée, non
            let dose = |x: &Traitement| { let mut q: Vec<i64> = x.prises.iter().map(|p| (p.qte * 1000.0) as i64).collect(); q.sort(); (q, x.semaine, x.tous_les, x.besoin) };
            if dose(v) != dose(&t) { d.changements.push(Changement { id: t.id.clone(), nom: t.nom.clone(), jour: auj, genre: "dose".into(), texte: format!("Changé : {}. Avant : {}.", t.horaire(), v.horaire()), avis: None }); }
            // Les prises d'aujourd'hui déjà notées à une heure qui n'existe plus restent dans l'historique
            d.l[i] = t.clone();
        }
        None => {
            let mut b = [0u8; 6];
            rand::fill(&mut b);
            t.id = hex::encode(b);
            t.arrete = None;
            // Commencé un jour d'avant : seules les prises à venir sont attendues
            t.suivi = (auj, maintenant);
            d.changements.push(Changement { id: t.id.clone(), nom: t.nom.clone(), jour: t.debut, genre: "debut".into(), texte: format!("Commencé : {}.", t.horaire()), avis: None });
            d.l.push(t.clone());
        }
    }
    Ok(json!(t.id))
}

pub fn appel(m: &str, a: &Value, auj: NaiveDate) -> Result<Value> {
    let t = |k: &str| a[k].as_str().unwrap_or("");
    let n = |k: &str| a[k].as_u64().filter(|m| *m < 1440).map(|m| m as u16);
    let ici = Local::now();
    let maintenant = n("maintenant").unwrap_or((ici.hour() * 60 + ici.minute()) as u16);
    let ms = ici.timestamp_millis();
    let jour = |v: &Value| v.as_str().and_then(|d| d.parse::<NaiveDate>().ok()).context("jour");
    Ok(match m {
        "traitement.page" => lit(|d| page(d, auj, maintenant))?,
        "traitement.rappels" => lit(|d| rappels(d, auj, maintenant))?,
        "traitement.liste" => lit(|d| json!(liste(d, auj)))?,
        "traitement.garde" => change(|d| garde(d, &a["traitement"], auj, maintenant))?,
        "traitement.note" => { let (j, mi) = (jour(&a["jour"])?, n("minute").context("heure")?); change(|d| pose(d, t("id"), j, mi, a["saute"] == true, ms))?; Value::Null }
        // Plusieurs d'un coup : tout le moment, ou ce qui a été touché dans les notifications. Un traitement effacé depuis est ignoré
        "traitement.notes" => change(|d| {
            for x in a["l"].as_array().into_iter().flatten() {
                let (Ok(j), Some(mi)) = (jour(&x["jour"]), x["minute"].as_u64().filter(|m| *m < 1440)) else { continue };
                for id in x["ids"].as_array().into_iter().flatten().filter_map(Value::as_str) { let _ = pose(d, id, j, mi as u16, x["saute"] == true, x["t"].as_i64().unwrap_or(ms)); }
            }
            Ok(Value::Null)
        })?,
        "traitement.annule" => { let (j, mi) = (jour(&a["jour"])?, n("minute").context("heure")?); change(|d| Ok(json!(retire(d, t("id"), j, mi, a["prevu"] != false))))? }
        "traitement.prend" => change(|d| {
            let x = trouve(d, t("id"))?.clone();
            let pris = d.faits.iter().filter(|f| f.id == x.id && f.jour == auj && !f.saute).count();
            if a["force"] != true {
                if x.max_jour > 0 && pris >= x.max_jour as usize { return Ok(json!({ "demande": format!("Vous avez déjà noté {pris} prise{} aujourd'hui, et {} est le maximum que vous avez indiqué.", if pris > 1 { "s" } else { "" }, x.max_jour) })); }
                if let Some(f) = d.faits.iter().filter(|f| f.id == x.id && !f.saute).map(|f| f.t).max().map(|t| t + x.ecart as i64 * 60_000).filter(|f| x.ecart > 0 && *f > ms) {
                    let min = ((f - ms) / 60_000 + 1).min(1439) as u16;
                    return Ok(json!({ "demande": format!("Il faut {} entre deux prises : encore {} à attendre.", duree(x.ecart), duree(min)) }));
                }
            }
            let qte = x.prises.first().map_or(1.0, |p| p.qte);
            stock(d, &x.id, -qte);
            d.faits.push(Fait { id: x.id, jour: auj, minute: maintenant, prevu: false, t: ms, qte, saute: false });
            Ok(json!({ "pris": true }))
        })?,
        "traitement.stock" => change(|d| { let x = trouve(d, t("id"))?; x.stock = if a["boite"] == true { Some(x.stock.unwrap_or(0.0) + x.par_boite as f64) } else { a["stock"].as_f64().filter(|s| *s >= 0.0) }; Ok(Value::Null) })?,
        "traitement.arrete" => change(|d| {
            let x = trouve(d, t("id"))?;
            x.arrete = Some(auj);
            let c = Changement { id: x.id.clone(), nom: x.nom.clone(), jour: auj, genre: "arret".into(), texte: "Arrêté.".into(), avis: None };
            d.changements.push(c);
            Ok(Value::Null)
        })?,
        "traitement.reprend" => change(|d| {
            let x = trouve(d, t("id"))?;
            (x.arrete, x.suivi) = (None, (auj, maintenant));
            if x.fin.is_some_and(|f| f < auj) { x.fin = None; }
            let c = Changement { id: x.id.clone(), nom: x.nom.clone(), jour: auj, genre: "reprise".into(), texte: format!("Repris : {}.", x.horaire()), avis: None };
            d.changements.push(c);
            Ok(Value::Null)
        })?,
        "traitement.efface" => change(|d| { let id = t("id"); trouve(d, id)?; d.l.retain(|x| x.id != id); d.faits.retain(|x| x.id != id); d.changements.retain(|x| x.id != id); Ok(Value::Null) })?,
        "traitement.efface_tout" => change(|d| { *d = Suivi::default(); Ok(Value::Null) })?,
        "traitement.avis" => change(|d| { let c = a["rang"].as_u64().and_then(|i| d.changements.get_mut(i as usize)).context("changement introuvable")?; c.avis = a["avis"].as_i64().map(|x| x.clamp(-1, 1) as i8); Ok(Value::Null) })?,
        "traitement.allergies" => change(|d| { d.allergies = a["l"].as_array().into_iter().flatten().filter_map(Value::as_str).map(|s| s.trim().chars().take(80).collect::<String>()).filter(|s| !s.is_empty()).take(40).collect(); Ok(Value::Null) })?,
        // Un médicament de la base, ou une saisie libre, contre ce qui est déjà pris et les allergies notées
        "traitement.verifie" => {
            let s: Vec<String> = a["substances"].as_array().into_iter().flatten().filter_map(Value::as_str).map(str::to_string).collect();
            lit(|d| { let deja: Vec<Pris> = d.l.iter().filter(|x| x.id != t("id") && x.actif(auj)).map(|x| Pris { nom: &x.nom, cis: &x.cis, substances: &x.substances }).collect(); json!(medicaments::verifie(t("cis"), t("nom"), &s, &deja, &d.allergies, auj)) })?
        }
        m => bail!("méthode inconnue : {m}"),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    const AUJ: &str = "2027-01-06"; // mercredi
    fn auj() -> NaiveDate { AUJ.parse().unwrap() }
    fn ajoute(d: &mut Suivi, v: Value, jour: NaiveDate, m: u16) -> String { garde(d, &v, jour, m).unwrap().as_str().unwrap().into() }
    fn matin_soir() -> Value { json!({ "nom": "Essai 5 mg", "debut": "2026-12-01", "stock": 10.0, "par_boite": 30, "prises": [{ "minute": 1200, "qte": 1 }, { "minute": 480, "qte": 1 }] }) }

    #[test]
    fn journee_notee_corrigee_et_stock() {
        let mut d = Suivi::default();
        // Ajouté à 10 h : la prise de 8 h n'est pas « en retard »
        let id = ajoute(&mut d, matin_soir(), auj(), 600);
        let p = page(&d, auj(), 1230);
        assert_eq!((p["prises"].as_array().unwrap().len(), p["prises"][0]["etat"].as_str()), (1, Some("maintenant")), "{p}");
        pose(&mut d, &id, auj(), 1200, false, 1).unwrap();
        pose(&mut d, &id, auj(), 1200, false, 2).unwrap();
        assert_eq!((d.faits.len(), d.l[0].stock), (1, Some(9.0)), "notée deux fois, comptée une fois");
        pose(&mut d, &id, auj(), 1200, true, 3).unwrap();
        assert_eq!((d.faits.len(), d.l[0].stock), (1, Some(10.0)), "finalement sautée : le comprimé est rendu au stock");
        assert!(retire(&mut d, &id, auj(), 1200, true) && !retire(&mut d, &id, auj(), 1200, true));
        assert!(pose(&mut d, &id, auj(), 500, false, 1).is_err());
        // Le lendemain à 0 h 30, la prise d'hier soir se note encore ; l'après-midi, non
        let demain = auj() + Days::new(1);
        assert_eq!(page(&d, demain, 30)["prises"][0]["hier"], true);
        assert_eq!(page(&d, demain, 30)["prises"][0]["etat"], "retard");
        assert_eq!(page(&d, demain, 900)["prises"][0]["hier"], false);
        assert_eq!(page(&d, demain, 900)["prises"][0]["etat"], "retard");
    }

    #[test]
    fn jours_prevus_et_stock_qui_suit_l_horaire() {
        let mut d = Suivi::default();
        ajoute(&mut d, json!({ "nom": "Hebdo", "debut": "2027-01-01", "semaine": 1, "stock": 2.0, "prises": [{ "minute": 480, "qte": 1 }] }), auj(), 0);
        ajoute(&mut d, json!({ "nom": "Un sur deux", "debut": "2027-01-05", "tous_les": 2, "prises": [{ "minute": 480, "qte": 0.5 }] }), auj(), 0);
        let noms = |j: u64| page(&d, auj() + Days::new(j), 0)["prises"].as_array().unwrap().iter().filter(|p| p["hier"] == false).map(|p| p["nom"].as_str().unwrap().to_string()).collect::<Vec<_>>();
        assert_eq!((noms(0), noms(1), noms(5)), (vec![], vec!["Un sur deux".to_string()], vec!["Hebdo".to_string(), "Un sur deux".into()]));
        // Lundis 11 et 18 couverts, manque le 25
        assert_eq!(fiche(&d, &d.l[0], auj())["resteTexte"], "2 comprimés, jusqu'au 24 janvier");
        assert_eq!(d.l[1].horaire(), "½ comprimé à 8 h, un jour sur deux");
        assert!(garde(&mut d.clone(), &json!({ "nom": "x", "semaine": 0, "prises": [{ "minute": 1, "qte": 1 }] }), auj(), 0).is_err());
        assert!(garde(&mut d.clone(), &json!({ "nom": " ", "prises": [{ "minute": 1, "qte": 1 }] }), auj(), 0).is_err());
        assert!(garde(&mut d.clone(), &json!({ "nom": "x", "debut": "2027-02-01", "fin": "2027-01-01", "prises": [{ "minute": 1, "qte": 1 }] }), auj(), 0).is_err());
    }

    #[test]
    fn alertes_de_stock_et_d_ordonnance() {
        let mut d = Suivi::default();
        let id = ajoute(&mut d, json!({ "nom": "A", "stock": 3.0, "ordonnance": "2027-01-10", "prises": [{ "minute": 480, "qte": 1 }] }), auj(), 0);
        let a = |d: &Suivi| page(d, auj(), 600)["alertes"].as_array().unwrap().iter().map(|a| a["texte"].as_str().unwrap().to_string()).collect::<Vec<_>>();
        assert_eq!(a(&d), ["A : il en manquera le 9 janvier.", "A : l'ordonnance se termine le 10 janvier. Pensez à la faire renouveler."]);
        // Prendre celui d'aujourd'hui ne change pas la date
        pose(&mut d, &id, auj(), 480, false, 1).unwrap();
        assert_eq!(a(&d)[0], "A : il en manquera le 9 janvier.");
        d.l[0].stock = Some(100.0);
        assert_eq!(a(&d).len(), 1);
        d.l[0].arrete = Some(auj());
        assert!(a(&d).is_empty() && page(&d, auj(), 600)["finis"].as_array().unwrap().len() == 1);
    }

    #[test]
    fn rappels_groupes_sans_ce_qui_est_fait() {
        let mut d = Suivi::default();
        let a = ajoute(&mut d, matin_soir(), auj(), 0);
        ajoute(&mut d, json!({ "nom": "B", "fin": "2027-01-06", "prises": [{ "minute": 1200, "qte": 2 }] }), auj(), 0);
        ajoute(&mut d, json!({ "nom": "Muet", "rappel": false, "prises": [{ "minute": 1200, "qte": 2 }] }), auj(), 0);
        let r = rappels(&d, auj(), 600);
        assert_eq!((r.as_array().unwrap().len(), r[0]["textes"].as_array().unwrap().len(), r[0]["textes"][1].as_str()), (60, 2, Some("B : 2 comprimés")));
        assert_eq!((r[1]["jour"].as_str(), r[1]["minute"].as_u64()), (Some("2027-01-07"), Some(480)));
        pose(&mut d, &a, auj(), 1200, true, 1).unwrap();
        assert_eq!(rappels(&d, auj(), 600)[0]["textes"].as_array().unwrap().len(), 1);
        assert_eq!(rappels(&d, auj(), 1200)[0]["jour"], "2027-01-07", "l'heure passée ne sonne pas");
    }

    #[test]
    fn observance_et_avis() {
        let mut d = Suivi::default();
        let debut = auj() - Days::new(20);
        let id = ajoute(&mut d, json!({ "nom": "A", "debut": debut, "prises": [{ "minute": 480, "qte": 1 }] }), debut, 0);
        for i in 1..=18 { pose(&mut d, &id, auj() - Days::new(i), 480, i == 3, 1).unwrap(); }
        let o = &page(&d, auj(), 0)["actifs"][0]["observance"];
        assert_eq!((o["pris"].as_u64(), o["sautes"].as_u64(), o["manques"].as_u64()), (Some(17), Some(1), Some(2)), "{o}");
        assert_eq!(page(&d, auj(), 0)["avis"]["rang"], 0, "deux semaines après, on demande");
        d.changements[0].avis = Some(1);
        assert!(page(&d, auj(), 0)["avis"].is_null());
        // Heure déplacée : pas un changement de dose ; dose doublée : si
        let mut t = serde_json::to_value(&d.l[0]).unwrap();
        t["prises"] = json!([{ "minute": 500, "qte": 1 }]);
        garde(&mut d, &t, auj(), 600).unwrap();
        assert_eq!(d.changements.len(), 1);
        t["prises"] = json!([{ "minute": 500, "qte": 2 }]);
        garde(&mut d, &t, auj(), 600).unwrap();
        assert!(d.changements[1].texte.contains("2 comprimés à 8 h 20") && d.changements[1].texte.contains("Avant : 1 comprimé"), "{}", d.changements[1].texte);
    }

    #[test]
    fn textes() {
        assert_eq!((quantite(1.0, "comprimé"), quantite(2.0, "gélule"), quantite(1.5, "comprimé"), quantite(5.0, "ml")), ("1 comprimé".into(), "2 gélules".into(), "1,5 comprimé".into(), "5 ml".into()));
        assert_eq!(heure(485), "8 h 05");
        let mut d = Suivi::default();
        ajoute(&mut d, json!({ "nom": "A", "besoin": true, "max_jour": 3, "ecart": 360 }), auj(), 0);
        assert_eq!(d.l[0].horaire(), "Si besoin, 3 fois par jour au plus, 6 h entre deux");
        assert!(liste(&d, auj()).contains("• A"));
    }

    /// Fichier chiffré, gardé d'une ouverture à l'autre ; une autre clé ne l'efface pas. Un seul test touche au coffre commun.
    #[test]
    fn coffre() {
        let _seul = crate::SEUL.lock().unwrap_or_else(|e| e.into_inner());
        let t = tempfile::tempdir().unwrap();
        let fait = |m: &str, v: Value| appel(m, &v, crate::tableau::aujourdhui()).unwrap();
        assert!(!ouvre(t.path(), [1; 32]).unwrap());
        let id = fait("traitement.garde", json!({ "traitement": { "nom": "Secretol", "besoin": true, "max_jour": 2 } }));
        fait("traitement.prend", json!({ "id": id })); fait("traitement.prend", json!({ "id": id }));
        assert!(fait("traitement.prend", json!({ "id": id }))["demande"].as_str().unwrap().contains("maximum"));
        assert_eq!(fait("traitement.prend", json!({ "id": id, "force": true }))["pris"], true);
        fait("traitement.notes", json!({ "l": [{ "ids": ["inconnu"], "jour": "2027-01-01", "minute": 480 }, { "jour": "abc" }] }));
        fait("traitement.allergies", json!({ "l": ["Pénicilline", " "] }));
        let brut = std::fs::read(t.path().join("traitements.dat")).unwrap();
        assert!(!brut.windows(8).any(|w| w == b"Secretol"));
        ouvre(t.path(), [1; 32]).unwrap();
        let p = fait("traitement.page", json!({}));
        assert_eq!((p["besoin"][0]["nombre"].as_u64(), p["allergies"][0].as_str()), (Some(3), Some("Pénicilline")));
        assert!(ouvre(t.path(), [2; 32]).unwrap() && t.path().join("traitements.illisible").exists());
        assert_eq!(fait("traitement.page", json!({}))["vide"], true);
    }
}
