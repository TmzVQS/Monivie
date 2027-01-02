// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Musculation : ce que la personne note (exercices, séries, charges), ses progrès, et les muscles travaillés dans la semaine.
//!
//! Charge maximale : formule d'Epley (charge × (1 + répétitions / 30)), seulement jusqu'à 12 répétitions ; c'est une estimation, dite comme
//! telle. Séries par muscle : à partir de 4 par semaine les progrès sont nets, vers 10 ils sont meilleurs (Schoenfeld 2017).

use crate::sante::{Donnees, Seance, Vue};
use crate::sport::quand;
use anyhow::{bail, Context, Result};
use chrono::{Days, NaiveDate};
use entrepot::stats::num;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::BTreeMap;

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Serie { pub reps: u32, pub kg: f64 }
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Exercice { pub nom: String, pub series: Vec<Serie> }
/// Une séance. `debut` et `fin` en millisecondes.
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Entrainement { pub id: String, pub debut: i64, pub fin: i64, pub exercices: Vec<Exercice>, pub note: String }

/// (exercice, muscles, au poids du corps).
pub const CATALOGUE: &[(&str, &str, bool)] = &[
    ("Squat", "Jambes", false), ("Presse à cuisses", "Jambes", false), ("Fentes", "Jambes", false), ("Soulevé de terre", "Jambes", false), ("Soulevé de terre roumain", "Jambes", false), ("Leg extension", "Jambes", false), ("Leg curl", "Jambes", false), ("Mollets debout", "Jambes", false), ("Squat sans charge", "Jambes", true),
    ("Hip thrust", "Fessiers", false), ("Pont fessier", "Fessiers", true), ("Abduction de hanche", "Fessiers", false),
    ("Développé couché", "Pectoraux", false), ("Développé incliné", "Pectoraux", false), ("Écarté", "Pectoraux", false), ("Pompes", "Pectoraux", true), ("Pompes contre un mur", "Pectoraux", true), ("Dips", "Pectoraux", true),
    ("Tractions", "Dos", true), ("Tirage vertical", "Dos", false), ("Rowing barre", "Dos", false), ("Rowing haltère", "Dos", false), ("Tirage horizontal", "Dos", false), ("Extension lombaire", "Dos", true),
    ("Développé militaire", "Épaules", false), ("Élévations latérales", "Épaules", false), ("Oiseau", "Épaules", false), ("Face pull", "Épaules", false),
    ("Curl biceps", "Bras", false), ("Curl marteau", "Bras", false), ("Extension triceps", "Bras", false), ("Barre au front", "Bras", false),
    ("Crunch", "Abdos", true), ("Relevé de jambes", "Abdos", true), ("Gainage (secondes)", "Abdos", true), ("Rotation russe", "Abdos", true),
];
const GROUPES: [&str; 7] = ["Jambes", "Fessiers", "Pectoraux", "Dos", "Épaules", "Bras", "Abdos"];

fn groupe(nom: &str) -> &'static str { CATALOGUE.iter().find(|x| x.0 == nom).map_or("Autres", |x| x.1) }

impl Entrainement {
    /// Contenu remis dans ses bornes : il vient d'une saisie, ou d'un autre appareil.
    pub fn propre(mut self) -> Option<Entrainement> {
        let net = |t: &str, n: usize| t.chars().filter(|c| !c.is_control()).take(n).collect::<String>().trim().to_string();
        self.note = net(&self.note, 300);
        for e in &mut self.exercices { e.nom = net(&e.nom, 60); e.series.retain(|s| (1..=999).contains(&s.reps) && s.kg.is_finite() && (0.0..=1000.0).contains(&s.kg)); e.series.truncate(50); }
        self.exercices.retain(|e| !e.nom.is_empty() && !e.series.is_empty());
        self.exercices.truncate(60);
        self.fin = self.fin.clamp(self.debut, self.debut.saturating_add(8 * 3_600_000));
        (!self.exercices.is_empty() && self.debut > 0 && !self.id.is_empty() && self.id.len() <= 40).then_some(self)
    }
    fn volume(&self) -> f64 { self.exercices.iter().flat_map(|e| &e.series).map(|s| s.kg * s.reps as f64).sum() }
    fn series(&self) -> usize { self.exercices.iter().map(|e| e.series.len()).sum() }
    /// Comptée avec les autres séances : réunie à celle de la montre si les deux se recouvrent (`sante::fusionne`).
    pub fn seance(&self) -> Seance { Seance { id: format!("muscu:{}", self.id), sport: "strength".into(), source: "Moni-vie".into(), debut: self.debut, fin: self.fin, ..Default::default() } }
}

pub fn garde(d: &mut Donnees, a: &Value) -> Result<Value> {
    let mut e: Entrainement = serde_json::from_value(a["seance"].clone())?;
    if e.id.is_empty() { let mut id = [0u8; 8]; rand::fill(&mut id); e.id = hex::encode(id); }
    let e = e.propre().context("aucune série notée")?;
    d.muscu.retain(|x| x.id != e.id);
    d.muscu.push(e);
    d.muscu.sort_by_key(|x| x.debut);
    Ok(Value::Null)
}

pub fn retire(d: &mut Donnees, id: &str) -> Result<Value> {
    let n = d.muscu.len();
    d.muscu.retain(|x| x.id != id);
    if d.muscu.len() == n { bail!("cette séance vient de l'iPhone : retirez-la là-bas"); }
    Ok(Value::Null)
}

/// Charge maximale estimée pour une seule répétition.
fn maxi(s: &Serie) -> Option<f64> { (s.kg > 0.0 && s.reps <= 12).then(|| if s.reps == 1 { s.kg } else { s.kg * (1.0 + s.reps as f64 / 30.0) }) }
fn kg(x: f64) -> String { format!("{} kg", num(x, if (x - x.round()).abs() < 0.05 { 0 } else { 1 })) }
/// « 3 × 10 à 40 kg », ou chaque série quand elles diffèrent.
fn ecrit(nom: &str, l: &[Serie]) -> String {
    let u = if nom.ends_with("(secondes)") { " s" } else { "" };
    let un = |s: &Serie| if s.kg > 0.0 { format!("{}{u} à {}", s.reps, kg(s.kg)) } else { format!("{}{u}", s.reps) };
    match l { [a, ..] if l.len() > 1 && l.iter().all(|x| x == a) => format!("{} × {}", l.len(), un(a)), _ => l.iter().map(un).collect::<Vec<_>>().join(", ") }
}

pub fn page(v: &Vue, auj: NaiveDate) -> Value {
    let jour = |e: &Entrainement| quand(e.debut).date_naive();
    let mut exos: BTreeMap<&str, Vec<(NaiveDate, &Exercice)>> = BTreeMap::new();
    for e in &v.muscu { for x in &e.exercices { exos.entry(&x.nom).or_default().push((jour(e), x)); } }
    let mut progres: Vec<(NaiveDate, Value)> = exos.iter().map(|(nom, l)| {
        let (dernier, x) = l.last().unwrap();
        // La meilleure série du jour : charge estimée, ou répétitions sans charge
        let leste = l.iter().any(|(_, x)| x.series.iter().any(|s| maxi(s).is_some()));
        let note = |x: &Exercice| if leste { x.series.iter().filter_map(maxi).reduce(f64::max) } else { x.series.iter().map(|s| s.reps as f64).reduce(f64::max) };
        let points: Vec<(NaiveDate, f64)> = l.iter().filter_map(|(d, x)| Some((*d, note(x)?))).collect();
        let record = points.iter().map(|p| p.1).reduce(f64::max);
        let avant = points.iter().rev().skip(1).map(|p| p.1).reduce(f64::max);
        let neuf = points.len() > 1 && points.last().map(|p| p.1) > avant;
        // Toutes les séries à 12 ou plus, avec une charge : il est temps d'en mettre un peu plus
        let facile = leste && x.series.len() >= 2 && x.series.iter().all(|s| s.kg > 0.0 && s.reps >= 12);
        (*dernier, json!({ "nom": nom, "groupe": groupe(nom), "derniere": dernier, "texte": ecrit(nom, &x.series), "series": x.series, "fois": l.len(), "record": neuf,
            "maxi": record.map(|r| if leste { format!("{} estimés sur une répétition", kg(r)) } else { format!("{} {} d'affilée au mieux", num(r, 0), if nom.ends_with("(secondes)") { "secondes" } else { "répétitions" }) }),
            "conseil": facile.then_some("Douze répétitions partout : essayez un peu plus lourd, 2 kg de plus ou le cran suivant."),
            "points": points.iter().rev().take(40).rev().map(|p| json!({ "date": p.0, "v": p.1 })).collect::<Vec<_>>() }))
    }).collect();
    progres.sort_by(|a, b| b.0.cmp(&a.0));
    let debut = auj - Days::new(6);
    let mut par: BTreeMap<&str, usize> = BTreeMap::new();
    for e in v.muscu.iter().filter(|e| (debut..=auj).contains(&jour(e))) { for x in &e.exercices { *par.entry(groupe(&x.nom)).or_default() += x.series.len(); } }
    let recentes = v.muscu.iter().any(|e| jour(e) > auj - Days::new(28));
    let muscles: Vec<Value> = if !recentes { vec![] } else { GROUPES.iter().chain(["Autres"].iter().filter(|_| par.contains_key("Autres"))).map(|g| { let n = par.get(g).copied().unwrap_or(0); json!({ "nom": g, "series": n, "part": (n as f64 / 10.0).min(1.0), "etat": if n >= 10 { 2 } else if n >= 4 { 1 } else { 0 } }) }).collect() };
    json!({
        "seances": v.muscu.iter().rev().take(60).map(|e| json!({ "id": e.id, "iphone": e.id.starts_with("i:"), "debut": e.debut, "minutes": (e.fin - e.debut) as f64 / 60_000.0, "series": e.series(), "volume": if e.volume() > 0.0 { Some(format!("{} kg soulevés", num(e.volume(), 0))) } else { None }, "note": e.note,
            "exercices": e.exercices.iter().map(|x| json!({ "nom": x.nom, "texte": ecrit(&x.nom, &x.series), "series": x.series })).collect::<Vec<_>>() })).collect::<Vec<_>>(),
        "progres": progres.into_iter().map(|x| x.1).collect::<Vec<_>>(), "muscles": muscles, "total": v.muscu.len(),
        "catalogue": CATALOGUE.iter().map(|x| json!({ "nom": x.0, "groupe": x.1, "corps": x.2 })).collect::<Vec<_>>(),
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::TimeZone;

    #[test]
    fn note_progres_et_muscles() {
        let auj = NaiveDate::from_ymd_opt(2027, 1, 2).unwrap();
        let t = |i: u64| chrono::Local.from_local_datetime(&(auj - Days::new(i)).and_hms_opt(18, 0, 0).unwrap()).unwrap().timestamp_millis();
        let mut d = Donnees::default();
        let s = |i: u64, k: f64, r: u32| json!({ "seance": { "id": "", "debut": t(i), "fin": t(i) + 3_000_000, "exercices": [{ "nom": "Squat", "series": vec![json!({ "reps": r, "kg": k }); 4] }, { "nom": "Pompes", "series": [{ "reps": 15, "kg": 0 }] }, { "nom": "Vide", "series": [{ "reps": 0, "kg": 20 }] }] } });
        garde(&mut d, &s(9, 60.0, 8)).unwrap();
        garde(&mut d, &s(1, 60.0, 12)).unwrap();
        assert!(garde(&mut d, &json!({ "seance": { "debut": t(0), "exercices": [] } })).is_err());
        let v = d.vue();
        let p = page(&v, auj);
        let sq = p["progres"].as_array().unwrap().iter().find(|x| x["nom"] == "Squat").unwrap();
        // 60 × (1 + 12 / 30) = 84
        assert_eq!((sq["texte"].as_str(), sq["maxi"].as_str(), sq["record"].as_bool(), sq["conseil"].is_null()), (Some("4 × 12 à 60 kg"), Some("84 kg estimés sur une répétition"), Some(true), false));
        let m = p["muscles"].as_array().unwrap();
        assert_eq!((m[0]["series"].as_u64(), m[0]["etat"].as_u64(), m[2]["series"].as_u64()), (Some(4), Some(1), Some(1)));
        assert_eq!(p["seances"][0]["exercices"].as_array().unwrap().len(), 2);
        // Une séance notée compte comme une séance, et celle de la montre au même moment n'en fait pas deux
        assert_eq!(v.seances.len(), 2);
        d.iphone.seances.insert("apple:1".into(), Seance { id: "apple:1".into(), sport: "strength".into(), source: "Apple Watch".into(), debut: t(1) + 60_000, fin: t(1) + 2_900_000, fc_moy: Some(120.0), ..Default::default() });
        let v = d.vue();
        assert_eq!((v.seances.len(), v.seances[0].fc_moy), (2, Some(120.0)));
        // Aller et retour par l'envoi au Mac
        let x = format!("<HealthData>{}</HealthData>", crate::bienetre::envoi(&d, true));
        let lu = crate::export::lit_xml(x.as_bytes()).unwrap();
        assert_eq!(lu.muscu.as_ref().unwrap(), &d.muscu);
        let id = d.muscu[0].id.clone();
        retire(&mut d, &id).unwrap();
        assert!(retire(&mut d, "x").is_err());
    }
}
