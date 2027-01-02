// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Bouger et se sentir bien : quoi faire aujourd'hui, l'objectif de la semaine, les heures sans bouger, le bilan du dimanche, le
//! ressenti noté par la personne, et ce qui va avec ses bons jours.
//!
//! Règles : le ressenti est toujours facultatif et peut changer dans la journée ; il adoucit le conseil du jour, il ne le durcit jamais,
//! et ne cache jamais une mesure. Un objectif part de ce que la personne fait déjà (un peu plus que son habitude), jusqu'aux repères
//! de l'OMS : 150 minutes par semaine, 60 par jour avant 18 ans. Pas de note globale ni de série à ne pas casser.

use crate::analyse;
use crate::mesures;
use crate::sante::{Donnees, Vue};
use crate::sport::quand;
use crate::tableau::texte;
use anyhow::{bail, Context, Result};
use chrono::{Datelike, Days, NaiveDate, Timelike};
use entrepot::stats::num;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::BTreeMap;

/// Un moment noté : chaque réponse est facultative, de 1 à 5. Plusieurs par jour.
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Ressenti {
    pub id: String,
    /// Millisecondes.
    pub t: i64,
    /// 1 très mal … 5 très bien.
    pub humeur: Option<u8>,
    /// 1 à plat … 5 plein d'énergie.
    pub energie: Option<u8>,
    /// 1 aucun … 5 très fort.
    pub stress: Option<u8>,
    pub courbatures: Option<u8>,
    pub note: String,
    /// Minutes de respiration guidée.
    pub calme: f64,
    /// Ce qui a marqué la journée : « Alcool », « Écran au lit »… de la liste ou écrit par la personne.
    pub marques: Vec<String>,
}

/// Proposées ; la personne peut en écrire d'autres.
pub const MARQUES: [&str; 14] = ["Alcool", "Café après 14 h", "Repas lourd le soir", "Écran au lit", "Grosse journée de travail", "Dispute ou contrariété", "Temps avec des proches", "Nature", "Lecture", "Sieste", "Bain ou douche chaude", "Voyage", "Malade", "Tabac"];
pub const RISQUES: [&str; 5] = ["Alcool", "Tabac", "Café après 14 h", "Écran au lit", "Repas lourd le soir"];
pub const SUBIS: [&str; 2] = ["Malade", "Voyage"];

/// Le petit objectif choisi pour une semaine : total (minutes actives, calme) ou moyenne par jour (pas, sommeil, lumière).
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Objectif { pub lundi: NaiveDate, pub cle: String, pub cible: f64, pub choisi: i64 }

const QUESTIONS: [&str; 4] = ["humeur", "energie", "stress", "courbatures"];
const BUTS: [&str; 5] = ["active_min", "steps", "sleep_total", "daylight", "mindful_min"];
const TOTAUX: [&str; 2] = ["active_min", "mindful_min"];

impl Ressenti {
    fn de(&self, q: &str) -> Option<u8> { match q { "humeur" => self.humeur, "energie" => self.energie, "stress" => self.stress, _ => self.courbatures } }
    /// Rien d'autre qu'une respiration guidée, notée toute seule par l'appli.
    fn vide_sans_calme(&self) -> bool { Ressenti { calme: 0.0, ..self.clone() }.vide() }
    fn vide(&self) -> bool { QUESTIONS.iter().all(|q| self.de(q).is_none()) && self.note.is_empty() && self.calme <= 0.0 && self.marques.is_empty() }
    /// Valeurs remises dans leurs bornes : le contenu vient d'une saisie, ou d'un autre appareil.
    pub fn propre(mut self) -> Option<Ressenti> {
        for x in [&mut self.humeur, &mut self.energie, &mut self.stress, &mut self.courbatures] { *x = x.filter(|v| (1..=5).contains(v)); }
        self.note = self.note.chars().filter(|c| !c.is_control() || *c == '\n').take(500).collect::<String>().trim().to_string();
        self.calme = if self.calme.is_finite() { self.calme.clamp(0.0, 120.0) } else { 0.0 };
        let mut vues: Vec<String> = vec![];
        for m in std::mem::take(&mut self.marques) { let m = m.chars().filter(|c| !c.is_control() && *c != '|').take(30).collect::<String>().trim().to_string(); if !m.is_empty() && !vues.contains(&m) && vues.len() < 12 { vues.push(m); } }
        self.marques = vues;
        (!self.vide() && self.t > 0 && !self.id.is_empty() && self.id.len() <= 40).then_some(self)
    }
}

fn lundi(d: NaiveDate) -> NaiveDate { d - Days::new(d.weekday().num_days_from_monday() as u64) }
fn moyenne(l: &[f64]) -> Option<f64> { (!l.is_empty()).then(|| l.iter().sum::<f64>() / l.len() as f64) }
fn plus(x: f64, pas: f64) -> f64 { (x / pas).ceil() * pas }
fn s(n: f64) -> &'static str { if n >= 2.0 { "s" } else { "" } }

// ---------- Ce qui est noté ----------

pub fn ajoute(d: &mut Donnees, a: &Value, t: i64) -> Result<Value> {
    let n = |k: &str| a[k].as_u64().and_then(|x| u8::try_from(x).ok());
    let mut id = [0u8; 8];
    rand::fill(&mut id);
    let r = Ressenti { id: hex::encode(id), t, humeur: n("humeur"), energie: n("energie"), stress: n("stress"), courbatures: n("courbatures"), note: a["note"].as_str().unwrap_or("").into(), calme: a["calme"].as_f64().unwrap_or(0.0), marques: a["marques"].as_array().map(|l| l.iter().filter_map(|x| x.as_str().map(str::to_string)).collect()).unwrap_or_default() };
    d.ressentis.push(r.propre().context("rien à noter")?);
    Ok(Value::Null)
}

pub fn retire(d: &mut Donnees, id: &str) -> Result<Value> {
    let avant = d.ressentis.len();
    d.ressentis.retain(|r| r.id != id);
    if d.ressentis.len() == avant { bail!("ce moment vient de l'iPhone : retirez-le là-bas"); }
    Ok(Value::Null)
}

/// Choisit l'objectif d'une semaine, ou le retire (`cle` absente).
pub fn choisit(d: &mut Donnees, a: &Value, auj: NaiveDate, t: i64) -> Result<Value> {
    let l = lundi(a["lundi"].as_str().and_then(|x| x.parse().ok()).unwrap_or(auj));
    if l < lundi(auj) { bail!("cette semaine est finie"); }
    let (cle, cible) = (a["cle"].as_str(), a["cible"].as_f64().unwrap_or(0.0));
    if let Some(c) = cle && (!BUTS.contains(&c) || !(cible > 0.0 && cible < 100_000.0)) { bail!("objectif inconnu"); }
    d.objectifs_semaine.retain(|o| o.lundi != l && o.lundi > auj - Days::new(400));
    if let Some(c) = cle { d.objectifs_semaine.push(Objectif { lundi: l, cle: c.into(), cible, choisi: t }); }
    Ok(Value::Null)
}

/// Reçu de l'iPhone : le dernier choix l'emporte.
pub fn recoit_objectif(d: &mut Donnees, o: Objectif) {
    if !BUTS.contains(&o.cle.as_str()) || !(o.cible > 0.0 && o.cible < 100_000.0) || d.objectifs_semaine.iter().any(|x| x.lundi == o.lundi && x.choisi >= o.choisi) { return; }
    d.objectifs_semaine.retain(|x| x.lundi != o.lundi);
    d.objectifs_semaine.push(o);
}

/// Ce que l'iPhone ajoute à son envoi vers le Mac, quand la personne l'a accepté ; sinon une liste vide, qui efface l'ancienne.
pub fn envoi(d: &Donnees, partage: bool) -> String {
    let e = |t: &str| t.replace('&', "&amp;").replace('<', "&lt;").replace('>', "&gt;").replace('"', "&quot;").replace('\n', "&#10;");
    let mut x = String::from("<Ressentis>\n");
    if partage {
        for r in &d.ressentis {
            x += &format!("<Ressenti id=\"{}\" t=\"{}\"", e(&r.id), r.t);
            for q in QUESTIONS { if let Some(v) = r.de(q) { x += &format!(" {q}=\"{v}\""); } }
            if r.calme > 0.0 { x += &format!(" calme=\"{}\"", r.calme); }
            if !r.marques.is_empty() { x += &format!(" marques=\"{}\"", e(&r.marques.join("|"))); }
            if !r.note.is_empty() { x += &format!(" note=\"{}\"", e(&r.note)); }
            x += "/>\n";
        }
    }
    x += "</Ressentis>\n";
    // Les séries vont au Mac avec les autres séances ; une remarque écrite à la main, seulement si la personne partage ce qu'elle note
    let muscu: Vec<_> = d.muscu.iter().map(|m| crate::muscu::Entrainement { note: if partage { m.note.clone() } else { String::new() }, ..m.clone() }).collect();
    x += &format!("<Muscu json=\"{}\"/>\n", e(&serde_json::to_string(&muscu).unwrap_or_default()));
    for o in &d.objectifs_semaine { x += &format!("<ObjectifSemaine lundi=\"{}\" cle=\"{}\" cible=\"{}\" choisi=\"{}\"/>\n", o.lundi, e(&o.cle), o.cible, o.choisi); }
    x
}

/// Moyennes du jour, rangées avec les mesures : courbes, tendances et liens les suivent comme les autres. L'humeur notée dans Santé passe
/// d'abord (même échelle : −100 à +100).
pub fn en_mesures(l: &[Ressenti], jours: &mut BTreeMap<String, BTreeMap<NaiveDate, f64>>) {
    let mut par: BTreeMap<(&str, NaiveDate), Vec<f64>> = BTreeMap::new();
    for r in l {
        let j = quand(r.t).date_naive();
        for (q, cle) in QUESTIONS.into_iter().zip(["mood", "r_energie", "r_stress", "r_courbatures"]) {
            if let Some(v) = r.de(q) { par.entry((cle, j)).or_default().push(if cle == "mood" { (v as f64 - 3.0) * 50.0 } else { v as f64 }); }
        }
        if r.calme > 0.0 { *jours.entry("mindful_min".into()).or_default().entry(j).or_insert(0.0) += r.calme; }
    }
    // Une marque se compare aux autres jours notés. Notée après minuit, elle parle de la soirée d'avant
    let soiree = |t: i64| quand(t - 4 * 3_600_000).date_naive();
    let notes: std::collections::BTreeSet<NaiveDate> = l.iter().filter(|r| r.calme <= 0.0 || !r.vide_sans_calme()).map(|r| soiree(r.t)).collect();
    for r in l { for m in &r.marques { let s = jours.entry(format!("m:{m}")).or_insert_with(|| notes.iter().map(|d| (*d, 0.0)).collect()); s.insert(soiree(r.t), 1.0); } }
    for ((cle, j), l) in par { jours.entry(cle.into()).or_default().entry(j).or_insert(moyenne(&l).unwrap()); }
}

// ---------- Activité ----------

fn lit(v: &Vue, c: &str, d: NaiveDate) -> Option<f64> { v.jours.get(c)?.get(&d).copied() }

/// Moyenne par jour. Santé ne note pas les minutes d'un jour sans effort ni sans calme : un jour avec des pas compte alors pour zéro.
fn par_jour(v: &Vue, c: &str, du: NaiveDate, au: NaiveDate, mini: usize) -> Option<f64> {
    if du > au { return None; }
    let l: Vec<f64> = if TOTAUX.contains(&c) {
        v.jours.get(c)?;
        v.jours.get("steps")?.range(du..=au).map(|(d, _)| lit(v, c, *d).unwrap_or(0.0)).collect()
    } else { v.jours.get(c)?.range(du..=au).map(|x| *x.1).collect() };
    (l.len() >= mini).then(|| moyenne(&l)).flatten()
}

fn total(v: &Vue, c: &str, du: NaiveDate, au: NaiveDate) -> f64 { if du > au { 0.0 } else { v.jours.get(c).map(|s| s.range(du..=au).map(|x| x.1).sum()).unwrap_or(0.0) } }

fn objectif(v: &Vue, l: NaiveDate) -> Option<&Objectif> { v.objectifs_semaine.iter().find(|o| o.lundi == l) }

/// Minutes actives à viser dans la semaine : un peu plus que l'habitude des quatre semaines d'avant, jusqu'au repère de l'OMS.
fn but_actif(v: &Vue, age: Option<i32>, l: NaiveDate, avant: NaiveDate) -> f64 {
    let oms = if age.is_some_and(|a| a < 18) { 420.0 } else { 150.0 };
    match par_jour(v, "active_min", avant - Days::new(28), avant - Days::new(1), 10).map(|m| m * 7.0) {
        _ if objectif(v, l).is_some_and(|o| o.cle == "active_min") => objectif(v, l).unwrap().cible,
        Some(h) if h < oms => plus((h * 1.1).max(h + 15.0), 5.0).clamp(30.0, oms),
        _ => oms,
    }
}

fn but_pas(v: &Vue, l: NaiveDate, avant: NaiveDate) -> f64 {
    if let Some(o) = objectif(v, l).filter(|o| o.cle == "steps") { return o.cible; }
    par_jour(v, "steps", avant - Days::new(28), avant - Days::new(1), 10).filter(|h| *h < 7000.0).map(|h| plus(h + 500.0, 250.0).min(7000.0)).unwrap_or(7000.0)
}

/// Quoi faire aujourd'hui. Niveau : 0 repos, 1 doux, 2 comme d'habitude, 3 en forme.
fn journee(v: &Vue, b: &Value, auj: NaiveDate, minute: u32) -> Value {
    let age = v.naissance.and_then(|n| crate::forme::age(n, auj));
    let l = lundi(auj);
    let suivi = |c: &str| v.jours.get(c).is_some_and(|s| s.range(auj - Days::new(14)..=auj).next().is_some());
    let (a_actif, a_pas) = (suivi("active_min"), suivi("steps") && !v.fauteuil);
    let (cible, fait, ce_jour) = (but_actif(v, age, l, l), total(v, "active_min", l, auj), lit(v, "active_min", auj).unwrap_or(0.0));
    let (cible_pas, pas) = (but_pas(v, l, l), lit(v, "steps", auj).unwrap_or(0.0));
    let reste = (cible - fait).round().max(0.0);
    let jours = 7 - auj.weekday().num_days_from_monday();
    // Ce qu'il reste, partagé entre aujourd'hui et les jours qui suivent
    let part = plus((cible - fait + ce_jour).max(0.0) / jours as f64, 5.0);

    // Ce qui compte ce matin : (texte, effet)
    let mut raisons: Vec<(String, i32)> = vec![];
    let nuit = lit(v, "sleep_total", auj);
    let frais = nuit.is_some() || ["hrv_sdnn", "hrv", "hr_resting"].iter().any(|c| lit(v, c, auj).is_some());
    if let Some(n) = nuit {
        let t = texte(mesures::de("sleep_total").unwrap(), n);
        raisons.push(if n < 360.0 { (format!("Nuit courte : {t}"), -1) } else if n >= 420.0 { (format!("Bonne nuit : {t}"), 1) } else { (format!("Nuit de {t}"), 0) });
    }
    let recup = frais.then(|| b["recuperation"]["score"].as_f64()).flatten();
    if let Some(r) = recup { raisons.push(if r < 34.0 { ("Récupération faible".into(), -1) } else if r >= 67.0 { ("Bonne récupération".into(), 1) } else { ("Récupération moyenne".into(), 0) }); }
    let (repos, max) = analyse::pouls(v);
    let points = |d: NaiveDate| v.seances.iter().filter(|s| quand(s.debut).date_naive() == d).map(|s| analyse::effort(s, repos, max)).sum::<f64>();
    if points(auj - Days::new(1)) >= (b["charge"]["pointsHabitude"].as_f64().unwrap_or(0.0) * 0.4).max(80.0) { raisons.push(("Grosse séance hier".into(), -1)); }
    let ratio = b["charge"]["score"].as_f64().map(|r| r / 100.0);
    if ratio.is_some_and(|r| r > 1.5) { raisons.push(("Beaucoup plus de sport que d'habitude cette semaine".into(), -1)); }
    // Le dernier mot de la personne, s'il date de moins de 24 heures ; l'humeur du jour seulement
    let maintenant = auj.and_time(chrono::NaiveTime::from_hms_opt(minute / 60 % 24, minute % 60, 0).unwrap());
    let recent = |q: &str| v.ressentis.iter().rev().find(|r| { let t = quand(r.t).naive_local(); t <= maintenant + chrono::Duration::minutes(2) && t > maintenant - chrono::Duration::hours(24) && r.de(q).is_some() });
    let dit = |q: &str| recent(q).filter(|r| q == "courbatures" || quand(r.t).date_naive() == auj).and_then(|r| r.de(q));
    if dit("courbatures").is_some_and(|x| x >= 4) { raisons.push(("Courbatures notées".into(), -1)); }
    if dit("energie").is_some_and(|x| x <= 2) { raisons.push(("Peu d'énergie, d'après vous".into(), -1)); }

    let inhabituels = b["recuperation"]["facteurs"].as_array().into_iter().flatten().filter(|f| ["hr_resting", "resp_rate", "skin_temp"].iter().any(|c| f["cle"] == *c) && f["effet"] == -1).count();
    let malade = frais && inhabituels >= 2;
    if malade { raisons.push(("Pouls, respiration ou température inhabituels".into(), -1)); }
    let bas = raisons.iter().filter(|r| r.1 < 0).count();
    let mut niveau = if malade || dit("courbatures") == Some(5) || (recup.is_some_and(|r| r < 34.0) && bas >= 2) { 0 } else if bas > 0 { 1 } else if recup.is_some_and(|r| r >= 67.0) && nuit.is_some_and(|n| n >= 420.0) && ratio.is_none_or(|r| r <= 1.3) { 3 } else { 2 };
    // Prudence : rien d'intense avec une tension haute ou une alerte du cœur toute récente
    let depuis = |c: &str, n: u64| v.jours.get(c).and_then(|s| s.range(auj - Days::new(n)..=auj).next_back()).map(|x| *x.1);
    let mut prudence = None;
    if depuis("systolic", 30).is_some_and(|x| x >= 160.0) || depuis("diastolic", 30).is_some_and(|x| x >= 100.0) { niveau = niveau.min(2); prudence = Some("Votre dernière tension est haute : pas d'effort intense avant d'en avoir parlé à votre médecin."); }
    if ["alert_high_hr", "alert_irregular", "ecg_afib"].iter().any(|c| depuis(c, 7).is_some_and(|x| x > 0.0)) { niveau = niveau.min(1); prudence = Some("Votre montre a signalé quelque chose sur votre cœur ces derniers jours : restez sur des efforts doux, et parlez-en à votre médecin."); }

    if crate::vie::prudence(v, auj) { niveau = niveau.min(0); prudence = Some("Vous avez noté un symptôme à prendre au sérieux : pas de sport avant d'en avoir parlé à un médecin. Douleur dans la poitrine ou malaise en ce moment : appelez le 15."); }
    let atteint = a_actif && reste <= 0.0;
    let duree = match niveau { 0 => 10.0, 1 => part.clamp(10.0, 30.0), 2 => part.clamp(15.0, 45.0), _ => part.clamp(20.0, 60.0) };
    let fini = a_actif && ce_jour >= duree;
    let soir = minute >= 21 * 60;
    let m = num(if a_actif { duree - ce_jour } else { duree }.max(5.0), 0);
    let (titre, conseil) = if soir && !fini { ("La journée se termine".to_string(), "Gardez l'élan pour demain. Ce soir, une heure de coucher régulière est ce qui vous aidera le plus.".to_string()) }
        else if fini { ("C'est fait pour aujourd'hui".into(), format!("Déjà {} minutes actives. Le reste de la journée est à vous.", num(ce_jour, 0))) }
        else { match niveau {
            0 => ("Repos aujourd'hui".into(), if malade { "Plusieurs mesures sortent de votre habitude. Si vous vous sentez malade, reposez-vous vraiment ; sinon, dix minutes de marche tranquille suffisent." } else { "Votre corps récupère : c'est aussi comme cela que l'on progresse. Dix minutes de marche tranquille, seulement si vous en avez envie." }.into()),
            1 => (format!("Doucement : {m} minutes"), "Une marche tranquille ou un peu de vélo sans forcer. Gardez la séance difficile pour un autre jour.".into()),
            2 if atteint => ("Semaine réussie : à votre envie".into(), "L'objectif de la semaine est atteint. Bougez pour le plaisir.".into()),
            2 => (format!("{m} minutes d'un bon pas"), "Assez vite pour parler sans pouvoir chanter. En une fois ou en morceaux de dix minutes.".into()),
            _ if atteint => ("En forme : faites-vous plaisir".into(), "L'objectif est atteint et votre corps est reposé : un bon jour pour la séance que vous aimez.".into()),
            _ => (format!("En forme : {m} minutes qui essoufflent"), "Course, vélo, côte ou natation : c'est le bon jour pour un effort soutenu.".into()),
        } };
    // Le ressenti et les mesures ne disent pas toujours la même chose, et c'est normal
    let nuance = match dit("humeur") {
        Some(h) if h >= 4 && niveau <= 1 && bas > 0 => Some("Vous vous sentez bien et vos mesures conseillent d'y aller doucement : les deux peuvent être vrais."),
        Some(h) if h <= 2 && niveau >= 1 && !soir => Some("Moral bas aujourd'hui : même dix minutes dehors peuvent faire du bien. Sans obligation."),
        _ => None,
    };
    let renfo = !v.seances.iter().any(|s| matches!(s.sport.as_str(), "strength" | "weightlifting" | "climbing") && { let d = quand(s.debut).date_naive(); d <= auj && d > auj - Days::new(4) });
    json!({
        "niveau": niveau, "titre": titre, "conseil": conseil, "connu": frais, "fini": fini, "prudence": prudence, "nuance": nuance,
        "raisons": raisons.iter().map(|r| json!({ "texte": r.0, "effet": r.1 })).collect::<Vec<_>>(),
        "idee": (niveau >= 2 && renfo && !fini && !soir).then_some("En plus, si vous voulez : quelques squats et des pompes contre un mur, pour les muscles."),
        "semaine": a_actif.then(|| json!({ "fait": fait.round(), "cible": cible, "part": (fait / cible).min(1.0), "aujourdhui": ce_jour.round(),
            "texte": if atteint { format!("Objectif atteint : {} minutes depuis lundi.", num(fait, 0)) } else if jours == 1 { format!("Encore {} minutes aujourd'hui pour finir la semaine.", num(reste, 0)) } else { format!("Encore {} minutes d'ici dimanche, soit environ {} par jour.", num(reste, 0), num(plus(reste / jours as f64, 5.0), 0)) },
            "pourquoi": if objectif(v, l).is_some_and(|o| o.cle == "active_min") { "C'est l'objectif que vous avez choisi.".to_string() } else if cible < if age.is_some_and(|a| a < 18) { 420.0 } else { 150.0 } { format!("Un peu plus que votre habitude des quatre dernières semaines. Il monte doucement vers {}.", if age.is_some_and(|a| a < 18) { "60 minutes par jour, le repère avant 18 ans" } else { "150 minutes, le repère des adultes" }) } else { "C'est le repère de l'Organisation mondiale de la santé pour votre âge.".to_string() } })),
        "pas": a_pas.then(|| json!({ "fait": pas.round(), "cible": cible_pas, "part": (pas / cible_pas).min(1.0),
            "texte": if pas >= cible_pas { "Objectif de pas atteint.".to_string() } else { format!("Encore {} pas, soit environ {} minutes de marche.", num(cible_pas - pas, 0), num(plus((cible_pas - pas) / 100.0, 5.0), 0)) } })),
    })
}

/// Longs moments presque sans pas, de 9 h à 21 h, sur les sept derniers jours entiers. Moins de 250 pas dans l'heure : on n'a presque pas bougé.
fn calmes(v: &Vue, auj: NaiveDate) -> Value {
    let Some(h) = v.heures.get("steps") else { return Value::Null };
    let jours: Vec<[bool; 12]> = h.range(auj - Days::new(7)..auj).filter(|(_, l)| l.len() == 24 && l.iter().flatten().sum::<f32>() >= 500.0)
        .map(|(_, l)| std::array::from_fn(|i| l[9 + i].unwrap_or(0.0) < 250.0)).collect();
    if jours.len() < 3 { return Value::Null; }
    let n = jours.len() as f64;
    let moy = jours.iter().map(|j| j.iter().filter(|x| **x).count() as f64).sum::<f64>() / n;
    let parts: Vec<f64> = (0..12).map(|i| jours.iter().filter(|j| j[i]).count() as f64 / n).collect();
    // Le plus long moment calme presque tous les jours
    let (mut mieux, mut debut) = ((0, 0), None);
    for i in 0..=12 {
        if i < 12 && parts[i] >= 0.7 { debut.get_or_insert(i); } else if let Some(d) = debut.take() && i - d > mieux.1 - mieux.0 { mieux = (d, i); }
    }
    let creux = (mieux.1 - mieux.0 >= 2).then(|| format!("de {} h à {} h", mieux.0 + 9, mieux.1 + 9));
    json!({ "moyenne": moy, "parts": parts.iter().enumerate().map(|(i, p)| json!({ "heure": i + 9, "part": p })).collect::<Vec<_>>(), "jours": jours.len(),
        "titre": format!("{} heure{} calme{} sur 12", num(moy, 0), s(moy.round()), s(moy.round())),
        "texte": match &creux { Some(c) => format!("Le plus souvent {c}. Se lever deux ou trois minutes dans ce créneau suffit à le couper."), None => "Elles sont réparties dans la journée : aucun long creux ne revient chaque jour.".into() } })
}

// ---------- Semaine ----------

fn valeur_du_but(v: &Vue, o: &Objectif, auj: NaiveDate) -> Option<f64> {
    let fin = (o.lundi + Days::new(6)).min(auj);
    if TOTAUX.contains(&o.cle.as_str()) { return Some(total(v, &o.cle, o.lundi, fin)); }
    // La journée en cours ferait baisser une moyenne de totaux
    let fin = if fin == auj && mesures::de(&o.cle).is_some_and(|m| m.cumul) { fin - Days::new(1) } else { fin };
    par_jour(v, &o.cle, o.lundi, fin, 1)
}

fn nomme_but(cle: &str, cible: f64) -> String {
    let n = num(cible, 0);
    match cle { "active_min" => format!("{n} minutes actives dans la semaine"), "steps" => format!("{n} pas par jour en moyenne"), "sleep_total" => format!("{} de sommeil par nuit en moyenne", texte(mesures::de(cle).unwrap(), cible)), "daylight" => format!("{n} minutes dehors par jour en moyenne"), _ => format!("{n} minutes de calme dans la semaine") }
}

fn montre_but(v: &Vue, o: &Objectif, auj: NaiveDate) -> Value {
    let x = valeur_du_but(v, o, auj);
    let m = mesures::de(&o.cle).unwrap();
    // Comparé comme à l'écran
    let ok = x.is_some_and(|x| x.round() >= o.cible);
    json!({ "cle": o.cle, "lundi": o.lundi, "cible": o.cible, "nom": nomme_but(&o.cle, o.cible), "famille": m.famille, "atteint": ok, "part": x.map(|x| (x / o.cible).min(1.0)).unwrap_or(0.0), "commence": o.lundi <= auj,
        "texte": x.map(|x| format!("{}{}", texte(m, x.round()), if TOTAUX.contains(&o.cle.as_str()) { " jusqu'ici" } else { " en moyenne" })).unwrap_or_else(|| "Pas encore de mesure.".into()) })
}

/// Ce qui a bougé la semaine finie (ou qui finit, le dimanche) face aux quatre d'avant, et un seul petit objectif à choisir pour la suite.
fn semaine(v: &Vue, auj: NaiveDate) -> Value {
    let dimanche = auj.weekday().num_days_from_monday() == 6;
    let l = if dimanche { lundi(auj) } else { lundi(auj) - Days::new(7) };
    let suite = lundi(auj) + Days::new(if dimanche { 7 } else { 0 });
    let fin = if dimanche { auj } else { l + Days::new(6) };
    let lignes: Vec<Value> = ["active_min", "steps", "sleep_total", "hr_resting", "daylight", "mood", "r_energie", "r_stress"].iter().filter_map(|c| {
        let m = mesures::de(c)?;
        let mini = if matches!(*c, "mood" | "r_energie" | "r_stress") { 2 } else { 4 };
        let x = par_jour(v, c, l, if m.cumul && fin == auj { fin - Days::new(1) } else { fin }, mini)?;
        let avant: Vec<f64> = (1..=4u64).filter_map(|i| { let d = l - Days::new(7 * i); par_jour(v, c, d, d + Days::new(6), mini) }).collect();
        if avant.len() < 2 { return None; }
        let moy = moyenne(&avant)?;
        let rel = crate::tableau::variation(m, x, moy).unwrap_or(0.0);
        let seuil = match *c { "hr_resting" => 0.02, "sleep_total" => 0.03, _ => 0.07 };
        let (tx, tm) = (texte(m, x), texte(m, moy));
        let etat = if rel.abs() < seuil || tx == tm { 0 } else if (rel > 0.0) == (m.sens > 0) { 1 } else { -1 };
        let unite = if m.cumul { " par jour" } else { "" };
        Some(json!({ "cle": c, "nom": m.nom, "famille": m.famille, "etat": etat, "texte": format!("{tx}{unite}"), "avant": tm }))
    }).collect();
    let (mieux, moins) = (lignes.iter().filter(|x| x["etat"] == 1).count(), lignes.iter().filter(|x| x["etat"] == -1).count());

    let age = v.naissance.and_then(|n| crate::forme::age(n, auj));
    let mut buts: Vec<(&str, f64, &str)> = vec![];
    // Calculés sans l'objectif déjà choisi : la proposition ne bouge pas quand on la choisit
    let sans = NaiveDate::MIN;
    // Rien à proposer sur ce qui est déjà acquis
    let acquis = |c: &str, n: f64, cible: f64| par_jour(v, c, auj - Days::new(28), auj - Days::new(1), 10).is_some_and(|h| h * n >= cible);
    let (ca, cp) = (but_actif(v, age, sans, suite.min(auj)), but_pas(v, sans, suite.min(auj)));
    if v.jours.contains_key("active_min") && !acquis("active_min", 7.0, ca) { buts.push(("active_min", ca, "Le plus utile pour le cœur et le souffle.")); }
    if !v.fauteuil && v.jours.contains_key("steps") && !acquis("steps", 1.0, cp) { buts.push(("steps", cp, "Le plus facile à glisser dans la journée.")); }
    let recent = |c: &str| par_jour(v, c, auj - Days::new(14), auj - Days::new(1), 5);
    if let Some(x) = recent("sleep_total").filter(|x| *x < 420.0) { buts.push(("sleep_total", plus(x + 15.0, 5.0).min(420.0), "Un quart d'heure de plus se sent déjà.")); }
    if let Some(x) = recent("daylight").filter(|x| *x < 60.0) { buts.push(("daylight", plus(x + 10.0, 5.0).min(60.0), "La lumière du jour aide à mieux dormir.")); }
    buts.push(("mindful_min", 10.0, "Deux ou trois respirations guidées dans la semaine."));
    json!({
        "du": l, "au": fin, "enCours": dimanche, "lignes": lignes, "suite": suite, "prochaine": dimanche,
        "titre": if lignes.is_empty() { "Pas encore assez de semaines à comparer".into() } else { match (mieux, moins) { (0, 0) => "Une semaine comme les autres".to_string(), (a, 0) => format!("{a} chose{} en mieux", s(a as f64)), (0, b) => format!("{b} chose{} en baisse", s(b as f64)), (a, b) => format!("{a} en mieux, {b} en baisse") } },
        "texte": if lignes.is_empty() { "Il faut au moins deux semaines entières avant celle-ci." } else if moins > mieux { "Une semaine plus creuse arrive à tout le monde. Un seul petit objectif suffit pour repartir." } else { "Comparée à vos quatre semaines d'avant." },
        "resultat": objectif(v, l).map(|o| montre_but(v, o, fin)),
        "choisi": objectif(v, suite).map(|o| montre_but(v, o, auj)),
        "choix": buts.iter().map(|(c, x, p)| json!({ "cle": c, "cible": x, "nom": nomme_but(c, *x), "famille": mesures::de(c).unwrap().famille, "pourquoi": p })).collect::<Vec<_>>(),
    })
}

// ---------- Bien-être ----------

/// « plutôt bien », « stress léger ».
pub fn mot(q: &str, v: u8) -> &'static str {
    let l = match q { "humeur" => ["Très mal", "Pas bien", "Entre les deux", "Bien", "Très bien"], "energie" => ["À plat", "Faible", "Moyenne", "Bonne", "Pleine"], "stress" => ["Aucun", "Léger", "Moyen", "Fort", "Très fort"], _ => ["Aucune", "Légères", "Moyennes", "Fortes", "Très fortes"] };
    l[(v.clamp(1, 5) - 1) as usize]
}

/// Celles proposées, puis celles que la personne a écrites, les plus récentes d'abord.
fn marques_connues(v: &Vue) -> Vec<String> {
    let mut l: Vec<String> = MARQUES.map(String::from).to_vec();
    for m in v.ressentis.iter().rev().take(400).flat_map(|r| &r.marques) { if l.len() < 30 && !l.contains(m) { l.push(m.clone()); } }
    l
}

fn bien(v: &Vue, b: &Value, auj: NaiveDate) -> Value {
    let montre = |r: &Ressenti| json!({ "id": r.id, "t": r.t, "note": r.note, "calme": r.calme, "marques": r.marques, "iphone": r.id.starts_with("i:"),
        "reponses": QUESTIONS.iter().filter_map(|q| r.de(q).map(|x| json!({ "q": q, "v": x, "nom": match *q { "humeur" => "Humeur", "energie" => "Énergie", "stress" => "Stress", _ => "Courbatures" }, "mot": mot(q, x) }))).collect::<Vec<_>>() });
    let du_jour: Vec<&Ressenti> = v.ressentis.iter().filter(|r| quand(r.t).date_naive() == auj).collect();
    let h: Vec<u8> = du_jour.iter().filter_map(|r| r.humeur).collect();
    let change = h.iter().max().zip(h.iter().min()).filter(|(a, b)| *a - *b >= 2).map(|(a, b)| format!("Votre humeur a bougé aujourd'hui, de « {} » à « {} ». C'est courant : chaque moment compte, aucun n'efface l'autre.", mot("humeur", *b).to_lowercase(), mot("humeur", *a).to_lowercase()));
    // Moral bas presque chaque jour noté, pendant deux semaines
    let humeurs: Vec<f64> = v.jours.get("mood").map(|s| s.range(auj - Days::new(13)..=auj).map(|x| *x.1).collect()).unwrap_or_default();
    let soutien = humeurs.len() >= 5 && humeurs.iter().filter(|x| **x <= -40.0).count() as f64 >= humeurs.len() as f64 * 0.7;
    let notes = v.jours.get("mood").map(|s| s.range(auj - Days::new(270)..auj).count()).unwrap_or(0);
    let liens = |x: bool| b["liens"].as_array().into_iter().flatten().filter(|l| l["bien"] == x).cloned().collect::<Vec<_>>();
    let tendu = du_jour.iter().rev().find_map(|r| r.stress).is_some_and(|x| x >= 4);
    let faible = b["recuperation"]["teinte"] == 0 && lit(v, "sleep_total", auj).is_some();
    json!({
        "aujourdhui": du_jour.iter().rev().map(|r| montre(r)).collect::<Vec<_>>(), "change": change,
        "avant": v.ressentis.iter().rev().filter(|r| { let d = quand(r.t).date_naive(); d < auj && d >= auj - Days::new(30) }).take(60).map(montre).collect::<Vec<_>>(),
        "marques": marques_connues(v),
        "notes": notes, "ilFaut": 40, "reussit": liens(true), "pese": liens(false),
        "soutien": soutien.then_some("Votre moral est souvent bas depuis deux semaines. En parler aide : à un proche, ou à votre médecin. Si vous pensez à vous faire du mal, appelez le 3114 : gratuit, jour et nuit."),
        "respire": if tendu { Some("Vous avez noté un stress fort : quelques minutes de respiration lente peuvent aider.") } else if faible { Some("Récupération faible aujourd'hui : un bon jour pour une pause au calme.") } else { None },
    })
}

pub fn page(v: &Vue, b: &Value, auj: NaiveDate, minute: u32) -> Value {
    json!({ "vie": crate::vie::page(v, b, auj, minute), "journee": journee(v, b, auj, minute), "calmes": calmes(v, auj), "semaine": semaine(v, auj), "bien": bien(v, b, auj), "objectif": objectif(v, lundi(auj)).map(|o| montre_but(v, o, auj)) })
}

pub fn minute() -> u32 { let t = chrono::Local::now(); t.hour() * 60 + t.minute() }

#[cfg(test)]
mod tests {
    use super::*;
    use crate::sante::{Aliment, Seance};
    use chrono::TimeZone;

    // Mercredi
    fn jour() -> NaiveDate { NaiveDate::from_ymd_opt(2026, 12, 30).unwrap() }
    fn ms(d: NaiveDate, h: u32) -> i64 { chrono::Local.from_local_datetime(&d.and_hms_opt(h, 0, 0).unwrap()).unwrap().timestamp_millis() }
    fn donnees(l: &[(&str, f64)]) -> Donnees {
        let mut d = Donnees { naissance: NaiveDate::from_ymd_opt(1990, 1, 1), ..Default::default() };
        // Une variation d'un jour à l'autre, sans tendance
        for (c, x) in l { d.iphone.jours.insert((*c).into(), (0..90u64).map(|i| (jour() - Days::new(i), x * (1.0 + 0.02 * ((i % 3) as f64 - 1.0)))).collect()); }
        d
    }
    fn calcule(d: &Donnees, auj: NaiveDate, h: u32) -> Value { let v = d.vue(); page(&v, &analyse::bilan(&v, None, auj), auj, h * 60) }
    fn note(d: &mut Donnees, j: NaiveDate, h: u32, a: Value) { ajoute(d, &a, ms(j, h)).unwrap(); }

    #[test]
    fn objectif_part_de_l_habitude() {
        // 10 minutes par jour : 70 par semaine, donc 85 à viser, pas 150
        let r = calcule(&donnees(&[("active_min", 10.0), ("steps", 4000.0), ("sleep_total", 450.0)]), jour(), 10);
        let j = &r["journee"];
        assert_eq!((j["semaine"]["cible"].as_f64(), j["pas"]["cible"].as_f64()), (Some(85.0), Some(4500.0)), "{j}");
        // Au-dessus du repère : 150, sans surenchère
        let r = calcule(&donnees(&[("active_min", 40.0), ("steps", 11000.0)]), jour(), 10);
        assert_eq!((r["journee"]["semaine"]["cible"].as_f64(), r["journee"]["pas"]["cible"].as_f64()), (Some(150.0), Some(7000.0)));
        // Santé ne note pas les jours sans effort : ils comptent pour zéro
        let mut d = donnees(&[("active_min", 30.0), ("steps", 4000.0)]);
        d.iphone.jours.get_mut("active_min").unwrap().retain(|x, _| x.ordinal() % 3 == 0);
        let c = calcule(&d, jour(), 10)["journee"]["semaine"]["cible"].as_f64().unwrap();
        assert!((80.0..=95.0).contains(&c), "{c}");
    }

    #[test]
    fn nuit_courte_adoucit_et_ressenti_ne_durcit_jamais() {
        let base = [("active_min", 20.0), ("steps", 6000.0), ("sleep_total", 450.0), ("hr_resting", 58.0), ("hrv_sdnn", 50.0)];
        let niveau = |d: &Donnees| calcule(d, jour(), 9)["journee"]["niveau"].as_i64().unwrap();
        let n0 = niveau(&donnees(&base));
        assert!(n0 >= 2);
        let mut court = donnees(&base);
        court.iphone.jours.get_mut("sleep_total").unwrap().insert(jour(), 300.0);
        let n1 = niveau(&court);
        assert!(n1 <= 1);
        // Toutes les réponses possibles : jamais plus dur qu'en ne répondant pas
        for (d, n) in [(donnees(&base), n0), (court, n1)] {
            for q in QUESTIONS { for x in 1..=5 { let mut d = d.clone(); note(&mut d, jour(), 8, json!({ q: x })); assert!(niveau(&d) <= n, "{q} {x}"); } }
        }
        // « Je vais bien » ne cache pas la nuit courte, et les deux sont dits
        let mut d = donnees(&base);
        d.iphone.jours.get_mut("sleep_total").unwrap().insert(jour(), 300.0);
        note(&mut d, jour(), 8, json!({ "humeur": 5 }));
        let r = calcule(&d, jour(), 9);
        assert!(r["journee"]["nuance"].as_str().unwrap().contains("les deux"));
        assert!(r["journee"]["raisons"][0]["texte"].as_str().unwrap().starts_with("Nuit courte"));
    }

    #[test]
    fn alerte_du_coeur_limite_l_effort() {
        let mut d = donnees(&[("active_min", 20.0), ("steps", 6000.0), ("sleep_total", 450.0)]);
        d.iphone.jours.insert("alert_irregular".into(), BTreeMap::from([(jour() - Days::new(2), 1.0)]));
        let j = &calcule(&d, jour(), 9)["journee"];
        assert!(j["niveau"].as_i64().unwrap() <= 1 && j["prudence"].as_str().unwrap().contains("médecin"));
    }

    #[test]
    fn humeur_qui_change_et_soutien() {
        let mut d = donnees(&[("steps", 6000.0)]);
        note(&mut d, jour(), 9, json!({ "humeur": 5 }));
        note(&mut d, jour(), 18, json!({ "humeur": 2, "note": "fatigué <&> \"bof\"" }));
        let r = calcule(&d, jour(), 20);
        assert!(r["bien"]["change"].as_str().unwrap().contains("« pas bien » à « très bien »"));
        assert_eq!(r["bien"]["aujourdhui"].as_array().unwrap().len(), 2);
        assert_eq!(d.vue().jours["mood"][&jour()], 25.0);
        assert!(r["bien"]["soutien"].is_null());
        for i in 1..9 { note(&mut d, jour() - Days::new(i), 12, json!({ "humeur": 1 })); }
        assert!(calcule(&d, jour(), 20)["bien"]["soutien"].as_str().unwrap().contains("3114"));
        // Rien de coché : rien n'est gardé ; hors bornes : ignoré
        assert!(ajoute(&mut d, &json!({}), 1).is_err() && ajoute(&mut d, &json!({ "humeur": 9 }), 1).is_err());
    }

    #[test]
    fn du_telephone_au_mac() {
        let mut tel = donnees(&[("steps", 6000.0)]);
        note(&mut tel, jour(), 9, json!({ "humeur": 4, "stress": 2, "note": "marche <&> \"parc\"\nsoleil" }));
        note(&mut tel, jour(), 10, json!({ "calme": 5.0 }));
        choisit(&mut tel, &json!({ "cle": "steps", "cible": 6500.0 }), jour(), 50).unwrap();
        let mut mac = donnees(&[("steps", 6000.0)]);
        note(&mut mac, jour(), 11, json!({ "energie": 3 }));
        let lu = |x: String| crate::export::lit_xml(format!("<HealthData>{x}</HealthData>").as_bytes()).unwrap();
        let depuis = Some(jour());
        mac.recoit(lu(envoi(&tel, true)), depuis);
        mac.recoit(lu(envoi(&tel, true)), depuis);
        let v = mac.vue();
        assert_eq!(v.ressentis.len(), 3);
        assert_eq!(v.ressentis[0].note, "marche <&> \"parc\"\nsoleil");
        assert_eq!((v.jours["mindful_min"][&jour()], v.objectifs_semaine[0].cible), (5.0, 6500.0));
        // Un moment venu de l'iPhone ne se retire pas sur le Mac
        assert!(retire(&mut mac, &v.ressentis[0].id).is_err());
        // Le widget n'envoie pas le ressenti : rien ne bouge. Partage coupé : la copie du Mac part, ses propres moments restent
        mac.recoit(lu(String::new()), depuis);
        assert_eq!(mac.vue().ressentis.len(), 3);
        mac.recoit(lu(envoi(&tel, false)), depuis);
        assert_eq!(mac.vue().ressentis.len(), 1);
        // Un choix plus récent sur le Mac n'est pas écrasé
        choisit(&mut mac, &json!({ "cle": "active_min", "cible": 90.0 }), jour(), 99).unwrap();
        mac.recoit(lu(envoi(&tel, true)), depuis);
        assert_eq!(mac.vue().objectifs_semaine[0].cle, "active_min");
    }

    #[test]
    fn heures_calmes_et_creux() {
        let mut d = donnees(&[("steps", 6000.0)]);
        // Presque rien de 14 h à 18 h
        let l: Vec<Option<f32>> = (0..24).map(|h| match h { 14..=17 => None, 8..=21 => Some(600.0), _ => None }).collect();
        d.iphone.heures.insert("steps".into(), (1..=5u64).map(|i| (jour() - Days::new(i), l.clone())).collect());
        let c = calcule(&d, jour(), 10)["calmes"].clone();
        assert_eq!(c["moyenne"], 4.0);
        assert!(c["texte"].as_str().unwrap().contains("de 14 h à 18 h"), "{c}");
        assert!(calcule(&donnees(&[("steps", 6000.0)]), jour(), 10)["calmes"].is_null());
    }

    #[test]
    fn bilan_de_la_semaine_et_choix() {
        let mut d = donnees(&[("active_min", 10.0), ("steps", 5000.0), ("sleep_total", 380.0), ("hr_resting", 60.0)]);
        let l = lundi(jour()) - Days::new(7);
        for i in 0..7 { d.iphone.jours.get_mut("steps").unwrap().insert(l + Days::new(i), 7000.0); d.iphone.jours.get_mut("hr_resting").unwrap().insert(l + Days::new(i), 66.0); }
        let r = calcule(&d, jour(), 10)["semaine"].clone();
        let de = |c: &str| r["lignes"].as_array().unwrap().iter().find(|x| x["cle"] == c).unwrap()["etat"].as_i64().unwrap();
        assert_eq!((de("steps"), de("hr_resting"), de("sleep_total"), r["titre"].as_str()), (1, -1, 0, Some("1 en mieux, 1 en baisse")));
        // Chaque choix proposé se choisit, et la proposition ne bouge pas ensuite
        for c in r["choix"].as_array().unwrap() {
            let mut d = d.clone();
            choisit(&mut d, c, jour(), 5).unwrap();
            let x = calcule(&d, jour(), 10);
            assert_eq!((&x["objectif"]["cle"], &x["semaine"]["choix"]), (&c["cle"], &r["choix"]));
        }
        // Dimanche : la semaine qui finit, et l'objectif de la suivante
        let dim = lundi(jour()) - Days::new(1);
        let r = calcule(&d, dim, 10)["semaine"].clone();
        assert_eq!((r["du"].as_str(), r["suite"].as_str(), r["prochaine"].as_bool()), (Some("2026-12-21"), Some("2026-12-28"), Some(true)));
        assert!(choisit(&mut d, &json!({ "cle": "steps", "cible": 5.0, "lundi": "2026-12-01" }), jour(), 1).is_err());
    }

    #[test]
    fn sans_donnees_ni_seance_rien_ne_casse() {
        let r = calcule(&Donnees::default(), jour(), 10);
        assert!(r["journee"]["semaine"].is_null() && r["calmes"].is_null() && r["semaine"]["lignes"].as_array().unwrap().is_empty());
        let mut d = donnees(&[("steps", 6000.0)]);
        d.iphone.seances.insert("a".into(), Seance { id: "a".into(), sport: "running".into(), debut: ms(jour() - Days::new(1), 10), fin: ms(jour() - Days::new(1), 12), fc_moy: Some(160.0), ..Default::default() });
        d.iphone.repas.insert(jour(), vec![Aliment::default()]);
        for h in 0..24 { calcule(&d, jour(), h); }
        assert!(calcule(&d, jour(), 9)["journee"]["raisons"].to_string().contains("Grosse séance hier"));
    }

    /// Le journal : une habitude notée se compare aux autres jours notés, et le lien trouvé n'encourage jamais un risque.
    #[test]
    fn marques_du_journal() {
        let mut d = donnees(&[("steps", 8000.0), ("sleep_total", 440.0), ("hr_resting", 55.0)]);
        for i in 1..85u64 {
            let j = jour() - Days::new(i);
            let boit = (i * 7) % 3 == 0;
            note(&mut d, j, 21, if boit { json!({ "humeur": 3, "marques": ["Alcool", "Alcool", "Jeu de société|"] }) } else { json!({ "humeur": 3 }) });
            if boit { *d.iphone.jours.get_mut("hr_resting").unwrap().get_mut(&(j + Days::new(1))).unwrap() += 7.0; *d.iphone.jours.get_mut("sleep_total").unwrap().get_mut(&(j + Days::new(1))).unwrap() += 60.0; }
        }
        assert_eq!(d.ressentis.iter().find(|r| !r.marques.is_empty()).unwrap().marques, ["Alcool", "Jeu de société"]);
        let b = calcule(&d, jour(), 10)["bien"].clone();
        assert!(b["pese"].as_array().unwrap().iter().any(|l| l["a"] == "m:Alcool" && l["b"] == "hr_resting" && l["titre"].as_str().unwrap().starts_with("Après « Alcool »")), "{}", b["pese"]);
        // Dormir plus après avoir bu n'est pas un conseil
        assert!(!b["reussit"].as_array().unwrap().iter().any(|l| l["a"] == "m:Alcool"));
        assert!(b["marques"].as_array().unwrap().contains(&json!("Jeu de société")));
        // Une respiration notée toute seule ne fait pas un « jour noté »
        note(&mut d, jour(), 9, json!({ "calme": 3 }));
        assert!(!d.vue().jours["m:Alcool"].contains_key(&jour()));
    }
}
