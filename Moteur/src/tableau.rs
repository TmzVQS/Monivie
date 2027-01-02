// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Ce que montre l'onglet Santé : dernières valeurs, courbes, tendances, valeurs inhabituelles.

use crate::mesures::{self, M, MESURES};
use crate::sante::Vue;
use chrono::{Datelike, Days, Local, Months, NaiveDate};
use entrepot::stats::{month_short, num, Period};
use serde_json::{json, Value};
use std::collections::BTreeMap;

type Serie = BTreeMap<NaiveDate, f64>;

fn valeurs(s: &Serie, du: NaiveDate, au: NaiveDate) -> Vec<f64> {
    if du > au { return vec![]; }
    s.range(du..=au).map(|x| *x.1).collect()
}

fn moyenne(l: &[f64]) -> Option<f64> { (!l.is_empty()).then(|| l.iter().sum::<f64>() / l.len() as f64) }

/// « 7 h 24 », « 8 452 », « 72,4 kg ».
pub fn texte(m: &M, v: f64) -> String {
    if m.famille == "symptomes" { return if v < 1.5 { "léger" } else if v < 2.5 { "moyen" } else { "fort" }.into(); }
    if m.unite == "h" {
        let t = v.round() as i64;
        return if t < 60 { format!("{t} min") } else { format!("{} h {:02}", t / 60, t % 60) };
    }
    let n = num(m.affiche(v), m.decimales);
    if m.unite.is_empty() { n } else if m.unite.starts_with('/') { format!("{n}{}", m.unite) } else { format!("{n} {}", m.unite) }
}

/// Changement de `b` à `a`, en part de `b` : jamais du mauvais signe quand `b` est négatif. L'humeur va de −100 à +100 et passe
/// par zéro : son changement se compte sur cette échelle, sinon « 2 puis 40 » serait « 20 fois mieux ».
pub fn variation(m: &M, a: f64, b: f64) -> Option<f64> {
    if m.cle == "mood" { return Some((a - b) / 100.0); }
    // Un symptôme n'est noté que les jours où il est là : sa moyenne ne dit rien d'une amélioration
    if m.famille == "symptomes" || m.famille == "cycle" || m.cle.starts_with("alert_") { return None; }
    (b.abs() > 1e-9).then(|| (a - b) / b.abs())
}

/// La dernière nuit, si elle est assez récente pour dire quelque chose d'aujourd'hui (montre rangée depuis des mois : rien).
pub fn nuit_recente(v: &Vue, auj: NaiveDate) -> Value {
    if v.nuits.keys().next_back().is_some_and(|j| *j >= auj - Days::new(14)) { nuit(v, None) } else { Value::Null }
}

/// Toutes les mesures qui ont des données, avec leur dernière valeur et les 7 derniers jours.
pub fn mesures(v: &Vue, auj: NaiveDate) -> Value {
    let l: Vec<Value> = MESURES.iter().filter_map(|m| {
        let s = v.jours.get(m.cle)?;
        let (jour, val) = s.range(..=auj).next_back()?;
        let debut = auj - Days::new(6);
        let spark: Vec<Option<f64>> = (0..7).map(|i| s.get(&(debut + Days::new(i))).map(|x| m.affiche(*x))).collect();
        // Aujourd'hui n'est pas fini : les cumuls se comparent sur 7 jours entiers
        let depuis = if m.cumul { debut - Days::new(1) } else { debut };
        let recent = moyenne(&valeurs(s, depuis, depuis + Days::new(6)));
        let avant = moyenne(&valeurs(s, depuis - Days::new(7), depuis - Days::new(1)));
        Some(json!({
            "cle": m.cle, "nom": m.nom, "court": m.court, "unite": m.unite, "famille": m.famille, "cumul": m.cumul, "decimales": m.decimales, "sens": m.sens, "info": m.info,
            "jour": jour, "valeur": m.affiche(*val), "texte": texte(m, *val), "sparkline": spark, "moyenne": recent.map(|x| texte(m, x)),
            "evolution": recent.zip(avant).and_then(|(a, b)| variation(m, a, b)), "jours": s.len(),
        }))
    }).collect();
    json!(l)
}

/// Une tranche de la courbe (un jour, une semaine, un mois ou une heure).
fn tranches(periode: &str, jour: NaiveDate) -> (NaiveDate, NaiveDate, Vec<(NaiveDate, NaiveDate)>) {
    match periode {
        "jour" => (jour, jour, vec![(jour, jour)]),
        "semaine" | "mois" => {
            let (a, b) = if periode == "mois" { Period::Month } else { Period::Week }.range(jour);
            (a, b, a.iter_days().take_while(|d| *d <= b).map(|d| (d, d)).collect())
        }
        "6mois" => {
            let fin = Period::Week.range(jour).1;
            let debut = fin - Days::new(26 * 7 - 1);
            (debut, fin, (0..26).map(|i| { let a = debut + Days::new(i * 7); (a, a + Days::new(6)) }).collect())
        }
        _ => {
            let (a, b) = Period::Year.range(jour);
            (a, b, (0..12).map(|i| { let d = a + Months::new(i); (d, d + Months::new(1) - Days::new(1)) }).collect())
        }
    }
}

fn recule(periode: &str, jour: NaiveDate) -> NaiveDate {
    match periode {
        "jour" => jour - Days::new(1),
        "semaine" => jour - Days::new(7),
        "mois" => jour - Months::new(1),
        "6mois" => jour - Days::new(26 * 7),
        _ => jour - Months::new(12),
    }
}

/// Mesures qui ont un minimum et un maximum à part.
fn bornes(cle: &str) -> Option<(&'static str, &'static str)> {
    (cle == "hr_avg").then_some(("hr_min", "hr_max"))
}

pub fn courbe(v: &Vue, cles: &[String], periode: &str, jour: NaiveDate, auj: NaiveDate) -> Value {
    let (du, au, tr) = tranches(periode, jour);
    let (pdu, pau, _) = tranches(periode, recule(periode, jour));
    let vide = Serie::new();
    let series: Vec<Value> = cles.iter().filter_map(|c| {
        let m = mesures::de(c)?;
        let s = v.jours.get(m.cle).unwrap_or(&vide);
        let minmax = bornes(m.cle).and_then(|(a, b)| Some((v.jours.get(a)?, v.jours.get(b)?)));
        let mut points: Vec<Value> = vec![];
        let heures = |c: &str| (periode == "jour").then(|| v.heures.get(c)?.get(&jour)).flatten();
        if let Some(h) = heures(m.cle) {
            let (hmin, hmax) = bornes(m.cle).map(|(a, b)| (heures(a), heures(b))).unwrap_or_default();
            for (i, x) in h.iter().enumerate() {
                let lit = |l: Option<&Vec<Option<f32>>>| l.and_then(|l| l[i]).map(|x| m.affiche(x as f64));
                if let Some(x) = x { points.push(json!({ "date": jour, "heure": i, "v": m.affiche(*x as f64), "min": lit(hmin), "max": lit(hmax) })); }
            }
        } else {
            for (a, b) in &tr {
                // La journée en cours n'est pas finie : elle ne tire pas vers le bas la moyenne de sa semaine ou de son mois
                let mut l = valeurs(s, *a, if m.cumul && a < b && *b >= auj { auj - Days::new(1) } else { *b });
                if l.is_empty() { l = valeurs(s, *a, *b); }
                let Some(moy) = moyenne(&l) else { continue };
                let (min, max) = match minmax {
                    Some((i, x)) => (valeurs(i, *a, *b).into_iter().reduce(f64::min), valeurs(x, *a, *b).into_iter().reduce(f64::max)),
                    None => (l.iter().copied().reduce(f64::min), l.iter().copied().reduce(f64::max)),
                };
                points.push(json!({ "date": a, "v": m.affiche(moy), "min": min.map(|x| m.affiche(x)), "max": max.map(|x| m.affiche(x)), "texte": texte(m, moy) }));
            }
        }
        let tout = valeurs(s, du, au.min(auj));
        let en_cours = m.cumul && au >= auj;
        let finis = if en_cours && du < auj { valeurs(s, du, auj - Days::new(1)) } else { vec![] };
        // Rien que la journée en cours : la valeur s'affiche, mais ne se compare pas à une journée entière
        let seule = en_cours && finis.is_empty();
        let l = if finis.is_empty() { tout.clone() } else { finis };
        let (now, avant) = (moyenne(&l), if seule { None } else { moyenne(&valeurs(s, pdu, pau)) });
        Some(json!({
            "cle": m.cle, "nom": m.nom, "court": m.court, "unite": m.unite, "cumul": m.cumul, "decimales": m.decimales, "sens": m.sens, "points": points,
            "moyenne": now.map(|x| texte(m, x)), "moyenneValeur": now.map(|x| m.affiche(x)), "total": m.cumul.then(|| texte(m, tout.iter().sum())),
            "min": l.iter().copied().reduce(f64::min).map(|x| texte(m, x)), "max": l.iter().copied().reduce(f64::max).map(|x| texte(m, x)),
            "evolution": now.zip(avant).and_then(|(a, b)| variation(m, a, b)), "jours": l.len(), "sansAujourdhui": en_cours && !seule && tout.len() > l.len(),
        }))
    }).collect();
    let titre = match periode {
        "6mois" => format!("{} {} – {} {} {}", du.day(), month_short(du.month()), au.day(), month_short(au.month()), au.year()),
        "jour" => Period::Day.title(du, au),
        "semaine" => Period::Week.title(du, au),
        "mois" => Period::Month.title(du, au),
        _ => Period::Year.title(du, au),
    };
    json!({ "du": du, "au": au, "titre": titre, "series": series, "dernier": au >= auj })
}

pub fn nuit(v: &Vue, jour: Option<NaiveDate>) -> Value {
    let Some((j, n)) = (match jour { Some(j) => v.nuits.get_key_value(&j), None => v.nuits.iter().next_back() }) else { return Value::Null };
    json!({ "jour": j, "phases": n.phases.iter().map(|p| json!({ "du": p.0, "au": p.1, "phase": p.2 })).collect::<Vec<_>>() })
}

/// Mesures dont on surveille la tendance, avec le changement minimum pour en parler.
const TENDANCES: &[(&str, f64)] = &[
    ("steps", 0.07), ("active_kcal", 0.07), ("active_min", 0.10), ("distance", 0.07), ("sleep_total", 0.04), ("hr_resting", 0.03), ("hrv_nuit", 0.06), ("hrv_sdnn", 0.06), ("hrv", 0.06),
    ("weight", 0.01), ("fat_ratio", 0.02), ("vo2max", 0.02), ("hr_walking", 0.03), ("walk_speed", 0.03), ("daylight", 0.15), ("energy_in", 0.06), ("hydration", 0.1), ("floors", 0.1),
];

/// Les 4 dernières semaines comparées aux 3 mois d'avant.
pub fn tendances(v: &Vue, auj: NaiveDate) -> Value {
    let mut out = vec![];
    for (cle, seuil) in TENDANCES {
        if *cle == "hrv_sdnn" && vfc(&v.jours, auj) == "hrv_nuit" { continue; }
        let (Some(m), Some(s)) = (mesures::de(cle), meme_montre(&v.jours, cle)) else { continue };
        let s = &*s;
        // Aujourd'hui n'est pas fini : les cumuls s'arrêtent à hier
        let fin = if m.cumul { auj - Days::new(1) } else { auj };
        let milieu = fin - Days::new(27);
        let (r, a) = (valeurs(s, milieu, fin), valeurs(s, milieu - Days::new(90), milieu - Days::new(1)));
        let assez = if m.cumul || *cle == "sleep_total" { (14, 30) } else { (3, 5) };
        if r.len() < assez.0 || a.len() < assez.1 { continue; }
        let (r, a) = (moyenne(&r).unwrap(), moyenne(&a).unwrap());
        let Some(c) = variation(m, r, a) else { continue };
        if c.abs() < *seuil { continue; }
        out.push(json!({
            "cle": m.cle, "nom": m.nom, "famille": m.famille, "hausse": c > 0.0, "bien": if m.sens == 0 { Value::Null } else { json!((c > 0.0) == (m.sens > 0)) },
            "recent": m.affiche(r), "avant": m.affiche(a), "recentTexte": texte(m, r), "avantTexte": texte(m, a), "evolution": c,
            "texte": format!("{} en moyenne ces 4 dernières semaines, contre {} les 3 mois d'avant.", texte(m, r), texte(m, a)),
        }));
    }
    json!(out)
}

/// Valeurs de la dernière nuit comparées à l'habitude (28 jours) : dans la fourchette, ou pas.
pub fn signes(v: &Vue, auj: NaiveDate) -> Value {
    let mut out = vec![];
    let oxygene = if assez(&v.jours, "spo2_nuit", auj) { "spo2_nuit" } else { "spo2" };
    for cle in ["hr_resting", vfc(&v.jours, auj), "resp_rate", "skin_temp", oxygene, "sleep_total"] {
        let (Some(m), Some(s)) = (mesures::de(cle), meme_montre(&v.jours, cle)) else { continue };
        let s = &*s;
        let Some((j, x)) = s.range(auj - Days::new(1)..=auj).next_back() else { continue };
        let l = valeurs(s, *j - Days::new(28), *j - Days::new(1));
        if l.len() < 7 { continue; }
        let moy = moyenne(&l).unwrap();
        let ecart = (l.iter().map(|y| (y - moy).powi(2)).sum::<f64>() / (l.len() - 1) as f64).sqrt();
        // Fourchette jamais plus étroite que la précision affichée
        let marge = (2.0 * ecart).max(moy.abs() * 0.01).max(1e-6);
        let etat = if *x > moy + marge { 1 } else if *x < moy - marge { -1 } else { 0 };
        out.push(json!({ "cle": cle, "nom": m.nom, "court": m.court, "famille": m.famille, "info": m.info, "jour": j, "texte": texte(m, *x), "etat": etat, "position": ((x - moy) / marge).clamp(-2.0, 2.0),
            "fourchette": format!("{} à {}", texte(m, moy - marge), texte(m, moy + marge)) }));
    }
    json!(out)
}

// ---------- La montre ----------

type Jours = BTreeMap<String, Serie>;

/// Assez de nuits récentes pour se comparer à elles.
fn assez(j: &Jours, cle: &str, auj: NaiveDate) -> bool { j.get(cle).is_some_and(|s| s.range(auj - Days::new(60)..=auj).count() >= 14) }

/// La variabilité qui se compare le mieux d'un jour à l'autre. Une montre récente en relève toute la journée : la moyenne du jour
/// change alors avec l'activité, et avec le modèle ; celle du sommeil, non.
pub fn vfc(j: &Jours, auj: NaiveDate) -> &'static str {
    if assez(j, "hrv_nuit", auj) { "hrv_nuit" } else if j.contains_key("hrv_sdnn") { "hrv_sdnn" } else { "hrv" }
}

/// Une série, sans les jours mesurés par une autre montre quand le chiffre dépend du modèle. Deux montres portées en alternance
/// se comparent chacune à elle-même.
pub fn meme_montre<'a>(j: &'a Jours, cle: &str) -> Option<std::borrow::Cow<'a, Serie>> {
    use std::borrow::Cow;
    let s = j.get(cle)?;
    if !["hrv_nuit", "hrv_sdnn", "hrv_rmssd", "spo2", "spo2_nuit", "skin_temp"].contains(&cle) { return Some(Cow::Borrowed(s)); }
    let Some((m, actuelle)) = j.get("montre").and_then(|m| Some((m, *m.get(s.keys().next_back()?).or(m.values().next_back())?))) else { return Some(Cow::Borrowed(s)) };
    if m.values().all(|x| *x == actuelle) { return Some(Cow::Borrowed(s)); }
    Some(Cow::Owned(s.iter().filter(|(d, _)| m.get(d).is_none_or(|x| *x == actuelle)).map(|(d, v)| (*d, *v)).collect()))
}

/// Un modèle d'Apple Watch et ce qu'il sait mesurer (pages de caractéristiques d'Apple, janvier 2027).
struct Montre { nom: &'static str, oxygene: bool, ecg: bool, temperature: bool, apnee: bool, tension: bool, dense: bool }

/// « Watch8,2 » arrive sous la forme 802. `None` : modèle inconnu, sur lequel rien n'est affirmé.
fn modele(code: u32) -> Option<Montre> {
    let m = |nom, oxygene, ecg, temperature, apnee, tension, dense| Some(Montre { nom, oxygene, ecg, temperature, apnee, tension, dense });
    match code {
        401..=404 => m("Apple Watch Series 4", false, true, false, false, false, false),
        501..=504 => m("Apple Watch Series 5", false, true, false, false, false, false),
        509..=512 => m("Apple Watch SE", false, false, false, false, false, false),
        601..=604 => m("Apple Watch Series 6", true, true, false, false, false, false),
        606..=609 => m("Apple Watch Series 7", true, true, false, false, false, false),
        610..=613 => m("Apple Watch SE 2", false, false, false, false, false, false),
        614..=617 => m("Apple Watch Series 8", true, true, true, false, false, false),
        618 => m("Apple Watch Ultra", true, true, true, false, false, false),
        701..=704 => m("Apple Watch Series 9", true, true, true, true, true, false),
        705 => m("Apple Watch Ultra 2", true, true, true, true, true, false),
        708..=711 => m("Apple Watch Series 10", true, true, true, true, true, false),
        712 => m("Apple Watch Ultra 3", true, true, true, true, true, false),
        713..=716 => m("Apple Watch SE 3", false, false, true, true, false, false),
        717..=720 => m("Apple Watch Series 11", true, true, true, true, true, false),
        801 => m("Apple Watch Ultra 4", true, true, true, true, true, false),
        802..=805 => m("Apple Watch Series 12", true, true, true, true, true, true),
        _ => None,
    }
}

/// La montre portée, ce qu'elle sait mesurer, et ce qui arrive vraiment dans Santé depuis 30 jours.
pub fn montre(v: &Vue, auj: NaiveDate) -> Value {
    let Some(s) = v.jours.get("montre").filter(|s| !s.is_empty()) else { return Value::Null };
    let nom = |c: f64| modele(c as u32).map(|m| m.nom).unwrap_or("Apple Watch");
    let (dernier, code) = s.iter().next_back().unwrap();
    // Les montres l'une après l'autre ; une alternance au jour le jour ne fait pas une liste sans fin
    let mut suite: Vec<(NaiveDate, f64)> = vec![];
    for (d, c) in s { if suite.iter().all(|x| x.1 != *c) { suite.push((*d, *c)); } }
    let jours = |c: &str| v.jours.get(c).map_or(0, |s| s.range(auj - Days::new(29)..=auj).count());
    let m = modele(*code as u32);
    let sait = |f: fn(&Montre) -> bool| m.as_ref().map(f);
    let dense = m.as_ref().is_some_and(|m| m.dense);
    let l = [
        ("spo2", "Oxygène dans le sang", sait(|m| m.oxygene), jours("spo2"), "Des relevés espacés, jour et nuit, surtout quand vous ne bougez pas. Ce n'est pas une mesure en continu.", "Réglages de la montre › Oxygène sanguin : activez les mesures, et vérifiez les modes Sommeil et Cinéma.", "Cette montre n'a pas ce capteur."),
        ("hrv_sdnn", "Variabilité du cœur", Some(true), jours("hrv_sdnn"), if dense { "Jusqu'à toutes les 5 minutes sur ce modèle. Moni-vie compare vos nuits entre elles, pour que les relevés de la journée ne faussent rien." } else { "Quelques relevés par jour. Moni-vie compare surtout ceux de la nuit." }, "Portez la montre la nuit et faites une séance de respiration de temps en temps.", ""),
        ("hr_avg", "Pouls", Some(true), jours("hr_avg"), if dense { "Toutes les 5 secondes, toute la journée, sur ce modèle." } else { "Toutes les quelques minutes, et en continu pendant une séance." }, "App Watch › Confidentialité : activez la fréquence cardiaque.", ""),
        ("skin_temp", "Température du poignet", sait(|m| m.temperature), jours("skin_temp"), "Une valeur par nuit, avec le mode Sommeil.", "Activez le mode Sommeil et portez la montre au moins 5 nuits.", "Cette montre n'a pas ce capteur."),
        ("sleep_breathing", "Respiration troublée la nuit", sait(|m| m.apnee), jours("sleep_breathing"), "Sert aux alertes d'apnée du sommeil de la montre.", "App Santé › Respiration : configurez les notifications d'apnée du sommeil.", "Cette montre ne le mesure pas."),
        ("ecg_count", "Électrocardiogramme", sait(|m| m.ecg), jours("ecg_count"), "À la demande : 30 secondes, le doigt sur la couronne.", "Rien ces 30 jours : c'est normal si vous n'en avez pas fait.", "Cette montre ne sait pas en faire."),
        ("alert_apnea", "Alerte d'apnée du sommeil", sait(|m| m.apnee), jours("alert_apnea"), "La montre vous prévient si votre respiration est souvent troublée sur 30 jours.", "Aucune alerte, ce qui ne garantit rien. À configurer dans Santé › Respiration.", "Cette montre ne le propose pas."),
        ("alert_tension", "Alerte d'hypertension", sait(|m| m.tension), jours("alert_tension"), "La montre vous prévient si elle voit des signes sur 30 jours. Ne remplace pas un tensiomètre.", "Aucune alerte, ce qui ne garantit pas une tension normale. À configurer dans Santé › Cœur.", "Cette montre ne le propose pas."),
    ].into_iter().map(|(cle, nom, sait, n, quand, manque, non)| json!({
        // Des mesures sont là : un autre appareil, ou un modèle mal connu ; ce qui arrive l'emporte sur ce que dit la table
        "cle": cle, "nom": nom, "sait": if n > 0 { Some(true) } else { sait }, "jours": n, "texte": if n == 0 && sait == Some(false) { non } else if n == 0 { manque } else { quand },
    })).collect::<Vec<_>>();
    json!({ "nom": nom(*code), "connue": m.is_some(), "dernier": dernier, "dense": dense, "mesures": l,
        "historique": suite.iter().rev().map(|(d, c)| json!({ "nom": nom(*c), "depuis": d })).collect::<Vec<_>>() })
}

/// Anneaux du jour : bouger, exercice, debout.
pub fn anneaux(v: &Vue, jour: NaiveDate) -> Value {
    let lit = |c: &str| v.jours.get(c).and_then(|s| s.get(&jour)).copied().unwrap_or(0.0);
    let o = v.objectifs;
    let but = |x: Option<f64>, defaut: f64| x.filter(|v| *v > 0.0).unwrap_or(defaut);
    let donnees = ["active_kcal", "active_min", "stand_hours"].iter().any(|c| v.jours.get(*c).is_some_and(|s| s.contains_key(&jour)));
    json!({ "bouger": lit("active_kcal"), "butBouger": but(o.map(|o| o.bouger), 500.0), "exercice": lit("active_min"), "butExercice": but(o.map(|o| o.exercice), 30.0),
        "debout": lit("stand_hours"), "butDebout": but(o.map(|o| o.debout), 12.0), "connus": o.is_some(),
        "donnees": donnees })
}

pub fn aujourdhui() -> NaiveDate {
    if cfg!(debug_assertions) && let Some(d) = std::env::var("ENTREPOT_JOUR_ESSAI").ok().and_then(|d| d.parse().ok()) { return d; }
    Local::now().date_naive()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn vue(cle: &str, f: impl Fn(u64) -> Option<f64>) -> (Vue, NaiveDate) {
        let auj: NaiveDate = "2026-12-23".parse().unwrap();
        let mut v = Vue::default();
        v.jours.insert(cle.into(), (0..200).filter_map(|i| Some((auj - Days::new(i), f(i)?))).collect());
        (v, auj)
    }

    /// Une humeur qui remonte est une hausse, même quand la moyenne d'avant était négative ou nulle.
    #[test]
    fn evolution_du_bon_signe() {
        for (avant, apres) in [(-40.0, -10.0), (-20.0, 30.0), (0.0, 25.0), (10.0, 40.0)] {
            let (v, auj) = vue("mood", |i| Some(if i < 7 { apres } else { avant }));
            let e = mesures(&v, auj)[0]["evolution"].as_f64().unwrap();
            assert!((e - (apres - avant) / 100.0).abs() < 1e-9, "{avant} → {apres} : {e}");
            assert!(courbe(&v, &["mood".into()], "semaine", auj - Days::new(1), auj)["series"][0]["evolution"].as_f64().unwrap() > 0.0);
        }
        let m = mesures::de("steps").unwrap();
        assert_eq!((variation(m, 150.0, 100.0), variation(m, 5.0, 0.0)), (Some(0.5), None));
    }

    #[test]
    fn vieille_nuit_pas_montree_comme_la_derniere() {
        let auj: NaiveDate = "2026-12-23".parse().unwrap();
        let mut v = Vue::default();
        v.nuits.insert(auj - Days::new(60), Default::default());
        assert!(nuit_recente(&v, auj).is_null() && !nuit(&v, None).is_null());
        v.nuits.insert(auj - Days::new(1), Default::default());
        assert!(!nuit_recente(&v, auj).is_null());
    }

    #[test]
    fn courbes_de_chaque_periode() {
        let (v, auj) = vue("steps", |i| Some(1000.0 + i as f64));
        for (p, n) in [("jour", 1), ("semaine", 3), ("mois", 23), ("6mois", 26)] {
            let c = courbe(&v, &["steps".into()], p, auj, auj);
            assert_eq!(c["series"][0]["points"].as_array().unwrap().len(), n, "{p}");
        }
        let c = courbe(&v, &["steps".into(), "inconnue".into(), "weight".into()], "annee", auj, auj);
        assert_eq!(c["series"].as_array().unwrap().len(), 2);
        assert!(c["series"][1]["moyenne"].is_null());
        // Un 31 : le mois d'avant existe quand même
        courbe(&v, &["steps".into()], "mois", "2026-12-31".parse().unwrap(), auj);
    }

    #[test]
    fn tendance_vue_seulement_si_elle_est_nette() {
        let (v, auj) = vue("steps", |i| Some(if i < 29 { 9000.0 } else { 7000.0 }));
        let t = tendances(&v, auj);
        assert_eq!((t[0]["cle"].as_str(), t[0]["hausse"].as_bool(), t[0]["bien"].as_bool()), (Some("steps"), Some(true), Some(true)));
        let (v, auj) = vue("steps", |_| Some(8000.0));
        assert_eq!(tendances(&v, auj), json!([]));
        let (v, auj) = vue("steps", |i| (i < 5).then_some(8000.0));
        assert_eq!(tendances(&v, auj), json!([]), "trop peu de jours");
    }

    #[test]
    fn signe_inhabituel() {
        let (v, auj) = vue("hr_resting", |i| Some(if i == 0 { 70.0 } else { 54.0 + (i % 3) as f64 }));
        assert_eq!(signes(&v, auj)[0]["etat"], 1);
        let (v, auj) = vue("hr_resting", |i| Some(54.0 + (i % 3) as f64));
        assert_eq!(signes(&v, auj)[0]["etat"], 0);
    }

    /// Une journée pas finie ne se compare pas à une journée entière, et ne baisse pas la moyenne de la semaine.
    #[test]
    fn journee_en_cours() {
        let auj: NaiveDate = "2026-12-30".parse().unwrap(); // mercredi
        let mut v = Vue::default();
        for i in 1..15 { v.jours.entry("steps".into()).or_default().insert(auj - Days::new(i), 8000.0); }
        v.jours.get_mut("steps").unwrap().insert(auj, 1000.0);
        let c = |p: &str| courbe(&v, &["steps".into()], p, auj, auj)["series"][0].clone();
        assert!(c("jour")["evolution"].is_null());
        let s = c("semaine");
        assert_eq!((s["evolution"].as_f64(), s["moyenneValeur"].as_f64(), s["total"].as_str()), (Some(0.0), Some(8000.0), Some("17\u{202f}000")), "{s}");
    }

    /// Chaque montre ne se compare qu'à elle-même, et un modèle inconnu n'invente rien.
    #[test]
    fn montres() {
        let (mut v, auj) = vue("hrv_nuit", |i| Some(if i < 20 { 35.0 } else { 60.0 } + (i % 3) as f64));
        v.jours.insert("spo2_nuit".into(), (0..30).map(|i| (auj - Days::new(i), 96.0)).collect());
        assert_eq!(tendances(&v, auj)[0]["cle"], "hrv_nuit");
        v.jours.insert("montre".into(), (0..200).map(|i| (auj - Days::new(i), if i < 20 { 802.0 } else { 717.0 })).collect());
        assert_eq!(tendances(&v, auj), json!([]), "une autre montre n'est pas une baisse");
        assert_eq!(meme_montre(&v.jours, "hrv_nuit").unwrap().len(), 20);
        let s = signes(&v, auj);
        assert!(s.as_array().unwrap().iter().any(|x| x["cle"] == "hrv_nuit" && x["etat"] == 0) && s.as_array().unwrap().iter().any(|x| x["cle"] == "spo2_nuit"), "{s}");
        let m = montre(&v, auj);
        assert_eq!((m["nom"].as_str(), m["historique"].as_array().unwrap().len(), m["historique"][1]["nom"].as_str()), (Some("Apple Watch Series 12"), 2, Some("Apple Watch Series 11")));
        assert!(modele(999).is_none() && !modele(715).unwrap().oxygene && modele(606).unwrap().oxygene && !modele(606).unwrap().temperature);
        assert!(montre(&Vue::default(), auj).is_null());
    }

    #[test]
    fn textes() {
        let t = |c: &str, v: f64| texte(mesures::de(c).unwrap(), v);
        assert_eq!(t("sleep_total", 444.0), "7 h 24");
        assert_eq!(t("weight", 72.44), "72,4 kg");
        assert_eq!(t("distance", 5120.0), "5,1 km");
    }
}
