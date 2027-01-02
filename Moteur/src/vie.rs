// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Ce qui se lit dans la journée : réserve d'énergie, tension du corps heure par heure, alertes de la montre, vitamines et minéraux, et
//! l'âge de l'endurance.
//!
//! La réserve et la tension sont des estimations faites maison, toujours présentées comme telles : aucune n'est une mesure médicale. La
//! tension compare le pouls des heures calmes à celui des heures calmes des quatre dernières semaines de la même personne.
//! Sources : vitamines et minéraux, EFSA (apports conseillés et limites de sécurité de l'adulte) ; endurance, Cooper Institute (milieu entre les
//! 40e et 60e centiles).

use crate::analyse;
use crate::mesures;
use crate::sante::{Sexe, Vue};
use crate::sport::quand;
use crate::tableau::texte;
use chrono::{Days, NaiveDate, TimeZone};
use entrepot::stats::num;
use serde_json::{json, Value};

fn lit(v: &Vue, c: &str, d: NaiveDate) -> Option<f64> { v.jours.get(c)?.get(&d).copied() }

/// Début d'une heure du jour, en secondes.
fn instant(d: NaiveDate, h: u32) -> Option<i64> { chrono::Local.from_local_datetime(&d.and_hms_opt(h, 0, 0)?).earliest().map(|t| t.timestamp()) }

// ---------- Tension du corps ----------

/// Pouls moyen de chaque heure éveillée et calme : peu de pas, pas de séance pendant ni juste avant, pas de sommeil.
fn heures_calmes(v: &Vue, d: NaiveDate) -> [Option<f64>; 24] {
    let mut r = [None; 24];
    let Some(pouls) = v.heures.get("hr_avg").and_then(|s| s.get(&d)) else { return r };
    let pas = v.heures.get("steps").and_then(|s| s.get(&d));
    let dort: Vec<(i64, i64)> = [d, d + Days::new(1)].iter().filter_map(|j| v.nuits.get(j)).flat_map(|n| n.phases.iter().filter(|p| p.2 < 4).map(|p| (p.0, p.1))).collect();
    for (h, x) in pouls.iter().enumerate().take(24) {
        let (Some(x), Some(a)) = (x, instant(d, h as u32)) else { continue };
        let z = a + 3600;
        if pas.and_then(|p| p.get(h).copied().flatten()).unwrap_or(0.0) >= 400.0 { continue; }
        if dort.iter().map(|(u, w)| (w.min(&z) - u.max(&a)).max(0)).sum::<i64>() > 900 { continue; }
        // Le pouls reste haut dans l'heure qui suit un effort
        if v.seances.iter().take_while(|s| s.debut / 1000 > a - 86_400 * 2).any(|s| s.debut / 1000 < z && s.fin / 1000 + 3600 > a) { continue; }
        r[h] = Some(*x as f64);
    }
    r
}

fn mediane(l: &mut [f64]) -> f64 { l.sort_by(f64::total_cmp); l[l.len() / 2] }

/// Niveau de chaque heure : 0 plus calme que d'habitude, 1 comme d'habitude, 2 un peu tendu, 3 tendu ; `None` : en mouvement, endormi ou inconnu.
fn niveaux(v: &Vue, d: NaiveDate, repere: (f64, f64)) -> [Option<u8>; 24] {
    heures_calmes(v, d).map(|x| x.map(|x| { let z = (x - repere.0) / repere.1; if z >= 1.8 { 3 } else if z >= 0.9 { 2 } else if z >= -0.6 { 1 } else { 0 } }))
}

/// Pouls calme habituel (médiane) et sa variation, sur les 28 jours d'avant. Il faut au moins quatre jours.
fn repere(v: &Vue, d: NaiveDate) -> Option<(f64, f64)> {
    let jours: Vec<Vec<f64>> = (1..=28u64).map(|i| heures_calmes(v, d - Days::new(i)).into_iter().flatten().collect::<Vec<_>>()).filter(|l| l.len() >= 3).collect();
    if jours.len() < 4 { return None; }
    let mut l = jours.concat();
    let m = mediane(&mut l);
    let mut e: Vec<f64> = l.iter().map(|x| (x - m).abs()).collect();
    Some((m, (mediane(&mut e) * 1.4826).max(3.5)))
}

fn tension(v: &Vue, auj: NaiveDate, rep: Option<(f64, f64)>) -> Value {
    let Some(rep) = rep else {
        let n = (1..=28u64).filter(|i| heures_calmes(v, auj - Days::new(*i)).iter().flatten().count() >= 3).count();
        return if v.heures.contains_key("hr_avg") { json!({ "attend": 4usize.saturating_sub(n) }) } else { Value::Null };
    };
    let n = niveaux(v, auj, rep);
    let connues = n.iter().flatten().count();
    let compte = |l: &[Option<u8>; 24], x: u8| l.iter().flatten().filter(|y| **y >= x).count();
    let (fortes, tendues, calmes) = (compte(&n, 3), compte(&n, 2), n.iter().flatten().filter(|x| **x == 0).count());
    let part = tendues as f64 / connues.max(1) as f64;
    let (mot, teinte) = if connues < 2 { ("Trop tôt pour le dire", 1) } else if fortes >= 3 || part >= 0.5 { ("Journée tendue", 0) } else if part >= 0.25 { ("Un peu de tension", 1) } else if calmes as f64 >= connues as f64 * 0.5 { ("Très calme", 2) } else { ("Calme", 2) };
    let s = |n: usize| if n > 1 { "s" } else { "" };
    let fait = if connues < 2 { "Il faut au moins deux heures calmes et éveillées.".to_string() } else if tendues == 0 { "Aucune heure tendue pour l'instant.".into() }
        else { format!("{tendues} heure{} sur {connues} avec un pouls plus haut que d'habitude, alors que vous bougiez peu.", s(tendues)) };
    json!({
        "mot": mot, "teinte": teinte, "texte": fait, "connues": connues, "tendues": tendues, "respire": teinte == 0, "repere": rep.0.round(),
        "heures": n.iter().enumerate().map(|(h, x)| json!({ "heure": h, "niveau": x })).collect::<Vec<_>>(),
        "jours": (0..7u64).rev().filter_map(|i| { let d = auj - Days::new(i); let l = niveaux(v, d, rep); let c = l.iter().flatten().count(); (c >= 3).then(|| json!({ "date": d, "part": compte(&l, 2) as f64 / c as f64 })) }).collect::<Vec<_>>(),
    })
}

// ---------- Réserve d'énergie ----------

fn reserve(v: &Vue, b: &Value, auj: NaiveDate, minute: u32, rep: Option<(f64, f64)>) -> Value {
    let (Some(score), Some(nuit)) = (b["recuperation"]["score"].as_f64(), lit(v, "sleep_total", auj)) else { return Value::Null };
    let Some(lever) = v.nuits.get(&auj).and_then(|n| n.phases.iter().filter(|p| p.2 < 4).map(|p| p.1).max()) else { return Value::Null };
    let l = quand(lever * 1000);
    use chrono::Timelike;
    if l.date_naive() != auj { return Value::Null; }
    let (debut, fin) = (l.hour() * 60 + l.minute(), minute.min(1439));
    if fin < debut { return Value::Null; }
    let depart = (0.55 * score + 0.45 * (nuit / 450.0 * 100.0).min(100.0)).clamp(25.0, 100.0);
    let niv = rep.map(|r| niveaux(v, auj, r)).unwrap_or([None; 24]);
    let pas = v.heures.get("steps").and_then(|s| s.get(&auj));
    let (repos, max) = analyse::pouls(v);
    let (mut x, mut points, mut sport, mut tendu) = (depart, vec![json!({ "minute": debut, "v": depart.round() })], 0.0, 0.0);
    let mut t = debut;
    while t < fin {
        let h = t / 60;
        let z = ((h + 1) * 60).min(fin);
        let part = (z - t) as f64 / 60.0;
        let Some(a) = instant(auj, h) else { break };
        // L'effort d'une séance, réparti sur ses heures
        let effort: f64 = v.seances.iter().take_while(|s| s.debut / 1000 > a - 2 * 86_400).map(|s| { let d = (s.fin - s.debut).max(1) as f64 / 1000.0; let commun = ((s.fin / 1000).min(a + 3600) - (s.debut / 1000).max(a)).max(0) as f64; analyse::effort(s, repos, max) * commun / d }).sum::<f64>() * 0.22;
        let marche = pas.and_then(|p| p.get(h as usize).copied().flatten()).unwrap_or(0.0) as f64 / 1000.0 * 0.6;
        let (perd, rend) = match niv[h as usize] { Some(3) => (2.0, 0.0), Some(2) => (1.0, 0.0), Some(0) => (0.0, 1.2), _ => (0.0, 0.0) };
        sport += effort; tendu += perd * part;
        x = (x - 3.2 * part - effort - marche - (perd - rend) * part).clamp(5.0, 100.0);
        points.push(json!({ "minute": z, "v": x.round() }));
        t = z;
    }
    for r in v.ressentis.iter().filter(|r| r.calme > 0.0 && quand(r.t).date_naive() == auj) { x = (x + r.calme * 0.3).min(100.0); }
    let x = x.round();
    let soir = minute >= 20 * 60;
    let (mot, teinte, conseil) = if x >= 60.0 { ("Bonne réserve", 2, "De quoi faire quelque chose qui vous tient à cœur.") } else if x >= 30.0 { ("Réserve moyenne", 1, if soir { "Normal à cette heure : gardez une soirée tranquille." } else { "Avancez à votre rythme, avec de vraies pauses." }) }
        else { ("Réserve basse", 0, if soir { "La journée a demandé : couchez-vous tôt si vous pouvez." } else { "Ralentissez si vous pouvez : une pause, un peu de calme, et remettez l'effort à demain." }) };
    json!({ "valeur": x, "depart": depart.round(), "mot": mot, "teinte": teinte, "conseil": conseil, "points": points,
        "detail": [json!({ "nom": "Au réveil", "texte": format!("{} sur 100", num(depart, 0)) }), json!({ "nom": "Nuit", "texte": texte(mesures::de("sleep_total").unwrap(), nuit) }), json!({ "nom": "Sport", "texte": if sport >= 1.0 { format!("− {}", num(sport, 0)) } else { "aucun".into() } }), json!({ "nom": "Heures tendues", "texte": if tendu >= 1.0 { format!("− {}", num(tendu, 0)) } else { "aucune".into() } })] })
}

// ---------- Alertes ----------

/// (mesure, jours regardés, valeur à partir de laquelle en parler, titre, quoi faire, urgence : 0 à savoir, 1 médecin, 2 vite).
const ALERTES: &[(&str, u64, f64, &str, &str, u8)] = &[
    ("s_chest", 3, 1.0, "Douleur ou gêne dans la poitrine", "Si elle est là maintenant, forte, ou avec un essoufflement, des sueurs ou un malaise : appelez le 15. Sinon, voyez un médecin rapidement.", 2),
    ("s_faint", 7, 1.0, "Évanouissement", "Un évanouissement se signale toujours à un médecin, rapidement.", 2),
    ("bleed_pregnancy", 14, 1.0, "Saignement pendant la grossesse", "Appelez votre maternité ou votre sage-femme sans attendre.", 2),
    ("s_breath", 3, 3.0, "Essoufflement fort", "S'il est brutal ou présent au repos, appelez le 15. Sinon, voyez un médecin rapidement.", 2),
    ("ecg_afib", 30, 1.0, "Électrocardiogramme à montrer", "La montre y a vu une fibrillation atriale. Exportez-le en PDF depuis Santé › Cœur et montrez-le à un médecin.", 1),
    ("alert_irregular", 30, 1.0, "Rythme du cœur irrégulier", "Plusieurs relevés irréguliers. Montrez cette alerte à un médecin, même si vous ne sentez rien.", 1),
    ("alert_high_hr", 30, 1.0, "Pouls élevé au repos", "Fièvre, stress ou café peuvent suffire. Si cela revient ou si vous vous sentez mal, parlez-en à un médecin.", 1),
    ("alert_low_hr", 30, 1.0, "Pouls très bas", "Fréquent chez les sportifs. Avec des malaises ou une grande fatigue, parlez-en à un médecin.", 1),
    ("alert_tension", 60, 1.0, "Hypertension possible", "Prenez votre tension avec un tensiomètre, matin et soir pendant une semaine, et montrez les chiffres à votre médecin.", 1),
    ("alert_apnea", 60, 1.0, "Apnée du sommeil possible", "Parlez-en à votre médecin : un examen simple, la nuit, permet de savoir. Ronflements et fatigue en journée sont à lui signaler.", 1),
    ("falls", 30, 1.0, "Chute", "Même sans blessure, parlez-en à votre médecin si cela s'est déjà produit.", 1),
    ("alert_steady", 60, 1.0, "Marche moins stable", "Parlez-en à votre médecin. Des exercices d'équilibre, dix minutes par jour, aident vraiment.", 1),
    ("bleed_menopause", 90, 1.0, "Saignement après la ménopause", "À montrer à un médecin, même s'il est léger.", 1),
    ("phq9", 30, 10.0, "Questionnaire de dépression : score élevé", "Montrez-le à votre médecin. Si vous pensez à vous faire du mal, appelez le 3114 : gratuit, jour et nuit.", 1),
    ("gad7", 30, 10.0, "Questionnaire d'anxiété : score élevé", "Montrez-le à votre médecin : des solutions efficaces existent.", 1),
    ("cycle_irregular", 60, 1.0, "Cycles irréguliers", "Signalé par Santé. À montrer à votre médecin ou à votre sage-femme.", 1),
    ("cycle_long", 60, 1.0, "Règles longues", "Signalé par Santé. À montrer à votre médecin ou à votre sage-femme.", 1),
    ("cycle_rare", 60, 1.0, "Règles rares", "Signalé par Santé. À montrer à votre médecin ou à votre sage-femme.", 1),
    ("cycle_spotting", 60, 1.0, "Saignements répétés hors règles", "Signalé par Santé. À montrer à votre médecin ou à votre sage-femme.", 1),
    ("alert_cardio", 60, 1.0, "Endurance basse pour votre âge", "Elle remonte : trois marches rapides de vingt minutes par semaine suffisent pour commencer.", 0),
    ("alert_headphone", 14, 1.0, "Volume au casque trop fort", "Baissez d'un ou deux crans : l'oreille fatiguée récupère, l'oreille abîmée non.", 0),
    ("alert_noise", 7, 1.0, "Bruit trop fort autour de vous", "Éloignez-vous de la source, ou gardez des bouchons sur vous.", 0),
];

/// Alertes récentes, les plus pressantes d'abord, avec quoi faire.
pub fn alertes(v: &Vue, auj: NaiveDate) -> Vec<Value> {
    let mut l: Vec<(u8, NaiveDate, Value)> = ALERTES.iter().filter_map(|(cle, n, seuil, titre, quoi, urgence)| {
        let s = v.jours.get(*cle)?;
        // Un questionnaire refait remplace le précédent
        let jours: Vec<NaiveDate> = if cle.ends_with('7') || cle.ends_with('9') { s.iter().next_back().filter(|x| *x.1 >= *seuil && *x.0 > auj - Days::new(*n)).map(|x| *x.0).into_iter().collect() } else { s.range(auj - Days::new(n - 1)..=auj).filter(|x| *x.1 >= *seuil).map(|x| *x.0).collect() };
        let d = *jours.last()?;
        Some((*urgence, d, json!({ "cle": cle, "famille": mesures::de(cle)?.famille, "titre": titre, "texte": quoi, "urgence": urgence, "jour": d, "fois": jours.len() })))
    }).collect();
    l.sort_by(|a, b| b.0.cmp(&a.0).then(b.1.cmp(&a.1)));
    l.into_iter().map(|x| x.2).collect()
}

/// Une alerte du cœur ou un symptôme sérieux tout récent : rien d'intense aujourd'hui.
pub fn prudence(v: &Vue, auj: NaiveDate) -> bool { [("s_chest", 3), ("s_faint", 7), ("s_palpitations", 2)].iter().any(|(c, n)| v.jours.get(*c).is_some_and(|s| s.range(auj - Days::new(*n)..=auj).any(|x| *x.1 >= if *c == "s_palpitations" { 2.0 } else { 1.0 }))) }

// ---------- Vitamines et minéraux ----------

/// (mesure, homme, femme, limite de sécurité).
const APPORTS: &[(&str, f64, f64, Option<f64>)] = &[
    ("vit_d", 15.0, 15.0, Some(100.0)), ("iron", 11.0, 16.0, None), ("calcium", 950.0, 950.0, Some(2500.0)), ("magnesium", 350.0, 300.0, None), ("vit_b12", 4.0, 4.0, None), ("vit_b9", 330.0, 330.0, None), ("vit_c", 110.0, 95.0, None),
    ("potassium", 3500.0, 3500.0, None), ("zinc", 11.7, 9.3, Some(25.0)), ("iodine", 150.0, 150.0, Some(600.0)), ("selenium", 70.0, 70.0, Some(255.0)), ("vit_a", 750.0, 650.0, Some(3000.0)), ("vit_e", 13.0, 11.0, Some(300.0)), ("vit_k", 70.0, 70.0, None),
    ("vit_b2", 1.6, 1.6, None), ("vit_b5", 5.0, 5.0, None), ("vit_b6", 1.7, 1.6, Some(12.0)), ("vit_b8", 40.0, 40.0, None), ("phosphorus", 550.0, 550.0, None), ("copper", 1.6, 1.3, Some(5.0)), ("manganese", 3.0, 3.0, None), ("molybdenum", 65.0, 65.0, Some(600.0)),
];

fn micro(v: &Vue, auj: NaiveDate) -> Value {
    let Some(e) = v.jours.get("energy_in") else { return Value::Null };
    // Seulement les journées notées presque en entier
    let jours: Vec<NaiveDate> = e.range(auj - Days::new(30)..auj).filter(|x| *x.1 >= 1000.0).map(|x| *x.0).collect();
    let age = v.naissance.and_then(|n| crate::forme::age(n, auj));
    if jours.len() < 5 || age.is_some_and(|a| a < 18) { return Value::Null; }
    let enceinte = lit(v, "pregnancy", auj).is_some() || lit(v, "lactation", auj).is_some();
    let mut l: Vec<(f64, Value)> = APPORTS.iter().filter_map(|(cle, h, f, limite)| {
        let (m, s) = (mesures::de(cle)?, v.jours.get(*cle)?);
        let x: Vec<f64> = jours.iter().filter_map(|d| s.get(d).copied()).collect();
        // Une vitamine connue un jour sur deux seulement ne dit rien
        if x.len() < 5 || x.len() * 2 < jours.len() { return None; }
        let moy = x.iter().sum::<f64>() / x.len() as f64;
        let but = match v.sexe { Some(Sexe::Femme) if *cle == "iron" && age.is_some_and(|a| a >= 51) => 11.0, Some(Sexe::Femme) => *f, Some(Sexe::Homme) => *h, None => h.min(*f) };
        let part = moy / but;
        let etat = if limite.is_some_and(|l| moy > l) { 3 } else if part >= 0.9 { 2 } else if part >= 0.6 { 1 } else { 0 };
        Some((part, json!({ "cle": cle, "nom": m.nom, "texte": texte(m, moy), "but": texte(m, but).replace(",0 ", " "), "part": part, "etat": etat, "info": m.info })))
    }).collect();
    if l.is_empty() { return Value::Null; }
    l.sort_by(|a, b| a.0.total_cmp(&b.0));
    let bas = l.iter().filter(|x| x.1["etat"].as_u64().is_some_and(|e| e < 1)).count();
    let trop = l.iter().filter(|x| x.1["etat"] == 3).count();
    json!({ "jours": jours.len(), "bas": bas, "total": l.len(), "liste": l.iter().map(|x| &x.1).collect::<Vec<_>>(),
        "titre": if trop > 0 { "Un apport dépasse la limite conseillée" } else if bas == 0 { "Rien de très bas" } else if bas == 1 { "Un apport souvent bas" } else { "Quelques apports souvent bas" },
        "texte": format!("Moyenne de {} jours bien notés, sur un mois. L'appli de repas ne connaît pas toutes les vitamines de chaque aliment : un chiffre bas peut venir de là. Seule une prise de sang dit s'il vous manque quelque chose.{}", jours.len(), if enceinte { " Pendant la grossesse et l'allaitement, les besoins sont différents : voyez avec votre sage-femme ou votre médecin." } else { "" }) })
}

// ---------- Âge de l'endurance ----------

/// VO₂ max du milieu de la population, à 25, 35… 75 ans.
const MILIEU: [[f64; 6]; 2] = [[43.55, 42.25, 40.45, 37.4, 33.9, 30.85], [37.8, 36.1, 34.65, 31.55, 28.75, 27.0]];

pub fn endurance(v: &Vue, auj: NaiveDate) -> Value {
    let (Some(a), Some(s)) = (v.naissance.and_then(|n| crate::forme::age(n, auj)).filter(|a| *a >= 20), v.sexe) else { return Value::Null };
    let Some(serie) = v.jours.get("vo2max") else { return Value::Null };
    let l: Vec<f64> = serie.range(auj - Days::new(120)..=auj).rev().take(5).map(|x| *x.1).collect();
    if l.is_empty() { return Value::Null; }
    let x = l.iter().sum::<f64>() / l.len() as f64;
    let t = &MILIEU[s as usize];
    let eq = if x >= t[0] { 25.0 } else if x <= t[5] { 75.0 } else { let i = (0..5).find(|i| x <= t[*i] && x >= t[i + 1]).unwrap_or(4); 25.0 + 10.0 * (i as f64 + (t[i] - x) / (t[i] - t[i + 1])) };
    let eq = eq.round();
    let (jeune, vieux) = (x >= t[0], x <= t[5]);
    let ecart = eq - a as f64;
    let nom = if jeune { "25 ans ou moins".to_string() } else if vieux { "75 ans ou plus".into() } else { format!("{} ans", num(eq, 0)) };
    let texte = if (jeune && a <= 27) || ecart.abs() < 3.0 || (vieux && a >= 73) { "À peu près comme votre âge.".to_string() } else if ecart < 0.0 { format!("Votre souffle est celui d'une personne {} plus jeune, en moyenne.", if jeune { "nettement".into() } else { format!("de {} ans", num(-ecart, 0)) }) }
        else { "Plus que votre âge, et cela se rattrape : deux à trois mois d'activité régulière suffisent à le faire baisser.".into() };
    json!({ "nom": nom, "valeur": eq, "age": a, "teinte": if ecart <= 2.0 || (vieux && a >= 73) { 2 } else { 1 }, "texte": texte, "vo2": num(x, 1),
        "pourquoi": "L'âge auquel votre endurance (VO₂ max) serait juste au milieu de la population de votre sexe. L'endurance est l'un des meilleurs reflets de la santé du cœur ; ce n'est pas un âge du corps entier, et la montre se trompe de quelques points." })
}

pub fn page(v: &Vue, b: &Value, auj: NaiveDate, minute: u32) -> Value {
    let rep = repere(v, auj);
    json!({ "reserve": reserve(v, b, auj, minute, rep), "tension": tension(v, auj, rep), "alertes": alertes(v, auj), "micro": micro(v, auj), "endurance": endurance(v, auj) })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::sante::{Donnees, Nuit, Seance};

    fn jour() -> NaiveDate { NaiveDate::from_ymd_opt(2026, 12, 30).unwrap() }
    fn donnees(pouls: impl Fn(u64, usize) -> f32) -> Donnees {
        let mut d = Donnees { naissance: NaiveDate::from_ymd_opt(1986, 1, 1), sexe: Some(Sexe::Homme), ..Default::default() };
        for i in 0..20u64 {
            let j = jour() - Days::new(i);
            d.iphone.heures.entry("hr_avg".into()).or_default().insert(j, (0..24).map(|h| (i > 0 || h < 15).then(|| pouls(i, h))).collect());
            d.iphone.heures.entry("steps".into()).or_default().insert(j, (0..24).map(|h| Some(if h == 12 { 2500.0 } else { 100.0 })).collect());
            d.iphone.nuits.insert(j, Nuit { phases: vec![(instant(j, 0).unwrap(), instant(j, 7).unwrap(), 2)] });
        }
        for (c, x) in [("sleep_total", 430.0), ("hr_resting", 55.0), ("hrv_sdnn", 50.0), ("steps", 8000.0)] { d.iphone.jours.insert(c.into(), (0..40u64).map(|i| (jour() - Days::new(i), x * (1.0 + 0.03 * ((i % 3) as f64 - 1.0)))).collect()); }
        d
    }
    fn calcule(d: &Donnees, h: u32) -> Value { let v = d.vue(); page(&v, &analyse::bilan(&v, None, jour()), jour(), h * 60) }

    #[test]
    fn journee_calme_ou_tendue() {
        let base = |i: u64, h: usize| 68.0 + ((i as usize + h) % 5) as f32;
        let (calme, tendu) = (donnees(base), donnees(|i, h| if i == 0 && (8..14).contains(&h) { 92.0 } else { base(i, h) }));
        let (a, b) = (calcule(&calme, 15), calcule(&tendu, 15));
        assert_eq!((a["tension"]["teinte"].as_i64(), b["tension"]["teinte"].as_i64()), (Some(2), Some(0)), "{}", b["tension"]);
        // Endormi, ou en train de marcher : pas jugé
        assert!(b["tension"]["heures"][3]["niveau"].is_null() && b["tension"]["heures"][12]["niveau"].is_null());
        // Une journée tendue vide plus vite la réserve ; elle ne remonte pas toute seule
        let r = |v: &Value| v["reserve"]["valeur"].as_f64().unwrap();
        assert!(r(&b) < r(&a) && r(&calcule(&calme, 22)) < r(&a), "{} {}", a["reserve"], b["reserve"]);
        // Une grosse séance aussi, et ses heures ne comptent pas comme tendues
        let mut s = donnees(|i, h| if i == 0 && h == 9 { 150.0 } else { base(i, h) });
        let t = instant(jour(), 9).unwrap() * 1000;
        s.iphone.seances.insert("a".into(), Seance { id: "a".into(), sport: "running".into(), debut: t, fin: t + 3_600_000, fc_moy: Some(150.0), ..Default::default() });
        let s = calcule(&s, 15);
        assert!(r(&s) < r(&a) - 8.0 && s["tension"]["tendues"] == 0, "{s}");
        // Pas assez de jours : rien d'affirmé
        let mut peu = donnees(base);
        for l in peu.iphone.heures.values_mut() { l.retain(|d, _| *d > jour() - Days::new(3)); }
        assert_eq!(calcule(&peu, 15)["tension"]["attend"], 2);
        // Pas de nuit aujourd'hui : pas de réserve inventée
        let mut sans = donnees(base);
        sans.iphone.nuits.remove(&jour());
        assert!(calcule(&sans, 15)["reserve"].is_null());
    }

    #[test]
    fn alertes_vitamines_et_endurance() {
        let mut d = donnees(|_, _| 70.0);
        let mut met = |c: &str, l: &[(u64, f64)]| { d.iphone.jours.insert(c.into(), l.iter().map(|(i, v)| (jour() - Days::new(*i), *v)).collect()); };
        met("alert_apnea", &[(20, 1.0)]); met("s_chest", &[(1, 2.0)]); met("alert_noise", &[(40, 1.0)]); met("phq9", &[(20, 14.0), (2, 3.0)]);
        met("vo2max", &[(3, 42.25), (30, 42.25)]);
        let trente = |x: f64| (1..=20u64).map(|i| (i, x)).collect::<Vec<_>>();
        met("energy_in", &trente(2100.0)); met("vit_d", &trente(3.0)); met("calcium", &trente(980.0)); met("zinc", &trente(40.0)); met("vit_c", &[(1, 2.0)]);
        let r = calcule(&d, 15);
        // La douleur à la poitrine d'abord ; le bruit d'il y a 40 jours et le questionnaire refait depuis ne comptent plus
        assert_eq!(r["alertes"].as_array().unwrap().iter().map(|x| x["cle"].as_str().unwrap()).collect::<Vec<_>>(), ["s_chest", "alert_apnea"]);
        let m = r["micro"]["liste"].as_array().unwrap();
        assert_eq!(m.iter().map(|x| (x["cle"].as_str().unwrap(), x["etat"].as_u64().unwrap())).collect::<Vec<_>>(), [("vit_d", 0), ("calcium", 2), ("zinc", 3)]);
        // 40 ans, l'endurance du milieu à 35 ans
        assert_eq!((r["endurance"]["valeur"].as_f64(), r["endurance"]["teinte"].as_i64()), (Some(35.0), Some(2)), "{}", r["endurance"]);
        assert!(prudence(&d.vue(), jour()));
    }

    /// L'assistant reçoit les mêmes phrases que les cartes.
    #[test]
    fn faits_pour_l_assistant() {
        let d = donnees(|_, h| 68.0 + (h % 5) as f32);
        let v = d.vue();
        let f = |q: &str| crate::ia::faits(&v, &analyse::bilan(&v, None, jour()), &[], jour(), q, "").unwrap();
        assert!(f("Il me reste combien de réserve d'énergie ?").contains("sur 100"));
        assert!(f("Ai-je des alertes ?").contains("Aucune alerte récente"));
        assert!(f("Je suis tendu ?").contains("ne pas choisir"));
    }
}
