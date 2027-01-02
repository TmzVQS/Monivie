// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Ce que la personne peut viser pour être en forme : ses mesures face à des repères choisis d'après son âge, son sexe et sa taille.
//! Un repère n'est jamais montré sans la mesure ni le profil qu'il lui faut. Repères d'adulte : rien sur le corps ni le cœur avant 18 ans.
//!
//! Sources : poids, IMC et tour de taille : OMS, Haute Autorité de santé (70 ans et plus : dénutrition sous 22). Tension à la maison :
//! Assurance maladie. Activité : OMS. Pas : Ding 2025 (Lancet Public Health). Sommeil : National Sleep Foundation. Endurance : Cooper
//! Institute (« bon » : mieux que 60 % des gens du même âge et du même sexe). Masse grasse : Gallagher 2000. Pouls maximal : Tanaka 2001
//! (208 − 0,7 × âge) ; intensités : CDC (64 à 76 %, puis 77 à 93 %). Pouls au repos : normal de 60 à 100 ; Zhang 2016 pour « plus bas, mieux ».

use crate::sante::{Sexe, Vue};
use chrono::{Datelike, Days, NaiveDate};
use entrepot::stats::num;
use serde_json::{json, Value};
use std::collections::BTreeMap;

type Serie = BTreeMap<NaiveDate, f64>;

pub fn age(naissance: NaiveDate, auj: NaiveDate) -> Option<i32> {
    let a = auj.year() - naissance.year() - i32::from((auj.month(), auj.day()) < (naissance.month(), naissance.day()));
    (5..=115).contains(&a).then_some(a)
}

/// Pouls maximal estimé d'après l'âge ; à dix battements près.
pub fn pouls_max_estime(age: i32) -> f64 { (208.0 - 0.7 * age as f64).round() }

fn dernier(j: &BTreeMap<String, Serie>, c: &str, auj: NaiveDate, n: u64) -> Option<(NaiveDate, f64)> { j.get(c)?.range(auj - Days::new(n)..=auj).next_back().map(|x| (*x.0, *x.1)) }

/// Les sept derniers jours d'une mesure, s'il y en a au moins cinq. La journée en cours ne compte pas pour un total (pas, minutes) ; la
/// dernière nuit et le pouls du matin, si. Une seule définition pour les repères, les conseils et l'assistant : mêmes chiffres partout.
pub fn semaine(j: &BTreeMap<String, Serie>, c: &str, auj: NaiveDate) -> Option<Vec<f64>> {
    let fin = if crate::mesures::de(c).is_some_and(|m| m.cumul) { auj - Days::new(1) } else { auj };
    let l: Vec<f64> = j.get(c)?.range(fin - Days::new(6)..=fin).map(|x| *x.1).collect();
    (l.len() >= 5).then_some(l)
}

fn taille(v: &Vue) -> Option<f64> { v.taille_cm.filter(|t| (100.0..=230.0).contains(t)) }

/// Indice de masse corporelle des 90 derniers jours, arrondi comme à l'écran. Poids et taille connus : calculé sur le poids affiché, pour
/// que le poids et l'indice ne se contredisent jamais au bord d'un repère.
pub fn imc(v: &Vue, j: &BTreeMap<String, Serie>, auj: NaiveDate) -> Option<f64> {
    let brut = match (dernier(j, "weight", auj, 90), taille(v)) { (Some((_, p)), Some(t)) => dixieme(p) / (t / 100.0).powi(2), _ => dernier(j, "bmi", auj, 90)?.1 };
    Some(dixieme(brut))
}

fn dixieme(x: f64) -> f64 { (x * 10.0).round() / 10.0 }

/// Poids (kg, au dixième) qui donnent un indice affiché de 18,5 (22 dès 70 ans) à 24,9.
fn poids_conseille(taille_cm: f64, age: i32) -> (f64, f64) {
    let t2 = (taille_cm / 100.0).powi(2);
    ((((plancher(age) - 0.05) * t2 * 10.0) - 1e-6).ceil() / 10.0, ((24.95 * t2 * 10.0) - 1e-6).floor() / 10.0)
}
/// Indice sous lequel le poids est insuffisant.
pub fn plancher(age: i32) -> f64 { if age >= 70 { 22.0 } else { 18.5 } }

/// Endurance « bonne », puis « excellente », de 20 à 79 ans par dizaine.
const ENDURANCE: [[(f64, f64); 6]; 2] = [
    [(45.4, 51.1), (44.0, 48.3), (42.4, 46.4), (39.2, 43.4), (35.5, 39.5), (32.3, 36.7)],
    [(39.5, 43.9), (37.8, 42.4), (36.3, 39.7), (33.0, 36.7), (30.0, 33.0), (28.1, 30.9)],
];
/// Masse grasse, en % : 20 à 39 ans, 40 à 59, 60 et plus.
const GRAISSE: [[(f64, f64); 3]; 2] = [[(8.0, 20.0), (11.0, 22.0), (13.0, 25.0)], [(21.0, 33.0), (23.0, 34.0), (24.0, 36.0)]];

/// État d'un repère : atteint, à viser, à montrer au médecin.
const BIEN: u8 = 2;
const VISER: u8 = 1;
const MEDECIN: u8 = 0;

struct R { cle: &'static str, famille: &'static str, nom: &'static str, valeur: String, cible: String, etat: u8, texte: String, pourquoi: String, v: f64, bas: Option<f64>, haut: Option<f64>, echelle: (f64, f64) }

pub fn reperes(v: &Vue, j: &BTreeMap<String, Serie>, auj: NaiveDate) -> Value {
    let age = v.naissance.and_then(|n| age(n, auj));
    let (t, poids) = (taille(v), dernier(j, "weight", auj, 90).map(|(d, p)| (d, dixieme(p))));
    let adulte = age.is_none_or(|a| a >= 18);
    let s = v.sexe.map(|s| s as usize);
    let sept = |c: &str| semaine(j, c, auj);
    let moy = |c: &str| sept(c).map(|l| (l.iter().sum::<f64>() / l.len() as f64).round());
    let ecrit = |c: &str, x: f64| crate::mesures::de(c).map(|m| crate::tableau::texte(m, x)).unwrap_or_default();
    let kg = |x: f64| format!("{} kg", num(x, 1));
    let mut l: Vec<R> = vec![];

    let enceinte = v.jours.get("pregnancy").is_some_and(|s| s.contains_key(&auj));
    if adulte {
        if !enceinte && let Some(i) = imc(v, j, auj) {
            let a = age.unwrap_or(40);
            let bas = plancher(a);
            // Après 70 ans, un léger surpoids n'est pas à corriger : maigrir y fait perdre du muscle
            let haut = if a >= 70 { 30.0 } else { 25.0 };
            let etat = if i < bas || i >= 30.0 { MEDECIN } else if i >= haut { VISER } else { BIEN };
            if let (Some((_, p)), Some(t)) = (poids, t) {
                let (pb, ph) = poids_conseille(t, a);
                let ph = if a >= 70 { None } else { Some(ph) };
                let texte = if i < bas { format!("Il manque environ {} pour arriver à {}. Parlez-en à votre médecin, surtout si vous avez maigri sans le vouloir.", kg(dixieme(pb - p).max(0.1)), kg(pb)) }
                    else if let Some(h) = ph.filter(|h| p > *h) {
                        // Une étape raisonnable d'abord : 5 % du poids
                        let etape = dixieme(p * 0.95).max(h);
                        let mois = ((p - etape) / 2.0).ceil().max(1.0);
                        format!("{} : {}, soit {} de moins, en {} mois environ sans dépasser un demi-kilo par semaine.{}{}", if etape > h { "Première étape" } else { "À viser" }, kg(etape), kg(dixieme(p - etape)), num(mois, 0),
                            if etape > h { " Cette étape fait déjà beaucoup de bien." } else { "" }, if i >= 30.0 { " Votre médecin peut vous accompagner." } else { " Très musclé, vous pouvez dépasser sans souci." })
                    }
                    else if i >= 30.0 { "Après 70 ans, ne cherchez pas à maigrir sans votre médecin : le muscle part aussi.".into() }
                    else { "Vous y êtes : gardez ce poids, sans chercher à descendre.".into() };
                l.push(R { cle: "weight", famille: "corps", nom: "Poids", valeur: kg(p), cible: match ph { Some(h) => format!("{} à {}", num(pb, 1), kg(h)), None => format!("au moins {}", kg(pb)) }, etat, texte,
                    pourquoi: format!("Calculé pour votre taille, {} cm{}. La balance varie de 1 à 2 kg dans la semaine : regardez la tendance.", num(t, 0), if a >= 70 { ", et votre âge" } else { "" }), v: p, bas: Some(pb), haut: ph, echelle: (pb * 0.85, (24.95 * (t / 100.0).powi(2) * 1.3).max(p * 1.03)) });
            }
            l.push(R { cle: "bmi", famille: "corps", nom: "Indice de masse corporelle", valeur: num(i, 1), cible: if a >= 70 { "au moins 22".into() } else { "18,5 à 24,9".into() }, etat,
                texte: if i < bas { "Poids insuffisant pour votre taille : à voir avec votre médecin.".into() } else if i >= 30.0 { "Au-dessus de 30 : votre médecin peut chercher ce qui freine et vous accompagner.".into() } else if i >= haut { "Un peu au-dessus. Le tour de taille dit mieux si cela compte pour vous : les muscles pèsent aussi.".into() } else { "Dans la zone conseillée.".into() },
                pourquoi: "C'est le poids divisé par la taille au carré. Il ne distingue pas le muscle de la graisse : un sportif peut dépasser 25 sans souci.".into(), v: i, bas: Some(bas), haut: (a < 70).then_some(24.9), echelle: (15.0, 35f64.max(i + 1.0)) });
        }
        if !enceinte && let Some((_, x)) = dernier(j, "waist", auj, 180).map(|(d, x)| (d, x.round())) && let Some((haut, dou)) = s.map(|s| (if s == 0 { 94.0 } else { 80.0 }, if s == 0 { "pour un homme" } else { "pour une femme" })).or(t.map(|t| ((t / 2.0).floor(), "la moitié de votre taille"))) {
            l.push(R { cle: "waist", famille: "corps", nom: "Tour de taille", valeur: format!("{} cm", num(x, 0)), cible: format!("{} cm au plus", num(haut, 0)), etat: if x <= haut { BIEN } else { VISER },
                texte: if x <= haut { "Sous le repère.".into() } else { format!("{} cm de trop : bouger chaque jour agit d'abord sur cette graisse-là.", num(x - haut, 0)) },
                pourquoi: format!("Repère : {dou}. La graisse du ventre pèse plus sur le cœur que le poids lui-même. Mesurez entre la dernière côte et le haut de la hanche, sans serrer."), v: x, bas: None, haut: Some(haut), echelle: (haut * 0.7, (haut * 1.3).max(x + 2.0)) });
        }
        if !enceinte && let (Some(a), Some(s), Some((_, x))) = (age, s, dernier(j, "fat_ratio", auj, 90)) {
            let (x, (bas, haut)) = (dixieme(x), GRAISSE[s][if a < 40 { 0 } else if a < 60 { 1 } else { 2 }]);
            l.push(R { cle: "fat_ratio", famille: "corps", nom: "Masse grasse", valeur: ecrit("fat_ratio", x), cible: format!("{bas} à {haut} %"), etat: if (bas..=haut).contains(&x) { BIEN } else { VISER },
                texte: if x < bas { "Plutôt basse. Ne cherchez pas à descendre, et parlez-en à votre médecin si vous êtes souvent fatigué.".into() } else if x > haut { "Au-dessus du repère : musculation et marche la font baisser en gardant le muscle.".into() } else { "Dans le repère de votre âge.".into() },
                pourquoi: "Repère pour votre âge et votre sexe. Les balances se trompent facilement de quelques points : suivez l'évolution plutôt que le chiffre.".into(), v: x, bas: Some(bas), haut: Some(haut), echelle: (0.0, 50f64.max(x + 1.0)) });
        }
        if let Some(x) = moy("hr_resting") {
            l.push(R { cle: "hr_resting", famille: "coeur", nom: "Pouls au repos", valeur: ecrit("hr_resting", x), cible: "70 bpm au plus".into(), etat: if x >= 100.0 { MEDECIN } else if x > 70.0 { VISER } else { BIEN },
                texte: if x >= 100.0 { "Rapide au repos : à montrer à votre médecin dans les jours qui viennent.".into() } else if x > 70.0 { "C'est normal. Pour le faire descendre : marche rapide, vélo ou natation, trois fois par semaine pendant deux à trois mois.".into() } else if x < 50.0 { "Bas, comme souvent chez les sportifs. Avec des malaises ou une fatigue inhabituelle, parlez-en à votre médecin.".into() } else { "C'est une bonne zone.".into() },
                pourquoi: "De 60 à 100, c'est normal à tout âge. 70 est un but de forme, pas une limite médicale : en moyenne, un pouls plus bas au repos va avec une meilleure santé du cœur. Certains médicaments le changent.".into(), v: x, bas: None, haut: Some(70.0), echelle: (35.0, 110f64.max(x + 2.0)) });
        }
        if let (Some(a), Some(s), Some((_, x))) = (age, s, dernier(j, "vo2max", auj, 180)) {
            let (x, (bon, tres)) = (dixieme(x), ENDURANCE[s][((a.clamp(20, 79) - 20) / 10) as usize]);
            l.push(R { cle: "vo2max", famille: "coeur", nom: "Endurance (VO₂ max)", valeur: num(x, 1), cible: format!("{} ou plus", num(if x >= bon && x < tres { tres } else { bon }, 1)), etat: if x >= bon { BIEN } else { VISER },
                texte: if x >= tres { "Excellente pour votre âge.".into() } else if x >= bon { format!("Bonne pour votre âge (à partir de {}). L'étape suivante, excellente, commence à {}.", num(bon, 1), num(tres, 1)) } else { format!("Encore {} pour une bonne endurance à votre âge. Une séance par semaine qui essouffle vraiment la fait monter, avec deux sorties faciles.", num(dixieme(bon - x), 1)) },
                pourquoi: "« Bonne » : mieux que 6 personnes sur 10 du même âge et du même sexe. La montre l'estime pendant les marches et courses dehors.".into(), v: x, bas: Some(bon), haut: None, echelle: (bon - 20.0, (tres + 12.0).max(x + 1.0)) });
        }
        if let (Some((d, h)), Some((d2, b))) = (dernier(j, "systolic", auj, 30), dernier(j, "diastolic", auj, 30)) && d == d2 {
            let (h, b) = (h.round(), b.round());
            let bon = h < 135.0 && b < 85.0;
            l.push(R { cle: "systolic", famille: "coeur", nom: "Tension", valeur: format!("{h}/{b}"), cible: "moins de 135/85".into(), etat: if bon { BIEN } else { MEDECIN }, texte: if bon { "Normale à la maison.".into() } else { "Trop haute : reprenez-la trois jours de suite, au calme, et montrez les chiffres à votre médecin.".into() },
                pourquoi: "Repère pour une mesure à la maison, assis au calme depuis cinq minutes. Chez le médecin, le repère est 140/90.".into(), v: h, bas: None, haut: Some(134.0), echelle: (90.0, 180f64.max(h + 2.0)) });
        }
        if let Some(n) = sept("active_min").map(|l| l.iter().sum::<f64>().round()) {
            l.push(R { cle: "active_min", famille: "activite", nom: "Temps actif", valeur: format!("{} min en 7 jours", num(n, 0)), cible: "150 min ou plus".into(), etat: if n >= 150.0 { BIEN } else { VISER },
                texte: if n >= 300.0 { "Deux fois le minimum conseillé.".into() } else if n >= 150.0 { "Le minimum est atteint. Jusqu'à 300 minutes, les bienfaits augmentent encore.".into() } else { format!("Encore {} minutes par semaine, soit environ {} par jour.", num(150.0 - n, 0), num(((150.0 - n) / 7.0).ceil(), 0)) },
                pourquoi: "Les minutes où vous bougez au moins comme en marchant d'un bon pas.".into(), v: n, bas: Some(150.0), haut: None, echelle: (0.0, 320f64.max(n * 1.05)) });
        }
        if !v.fauteuil && let Some(x) = moy("steps") {
            l.push(R { cle: "steps", famille: "activite", nom: "Pas", valeur: format!("{} par jour", num(x, 0)), cible: "7 000 ou plus".into(), etat: if x >= 7000.0 { BIEN } else { VISER },
                texte: if x >= 7000.0 { "L'essentiel des bienfaits est là. 10 000 n'est pas une obligation.".into() } else { format!("Encore {} par jour. Ajoutez-en 1 000 à la fois, soit dix minutes de marche.", num(7000.0 - x, 0)) },
                pourquoi: "Dans les grandes études, l'essentiel du bénéfice est atteint vers 7 000 pas par jour.".into(), v: x, bas: Some(7000.0), haut: None, echelle: (0.0, 14000f64.max(x * 1.05)) });
        }
        // Seulement pour qui note ses séances : sinon « 0 » serait faux
        if v.seances.iter().any(|s| crate::sport::quand(s.debut).date_naive() > auj - Days::new(28)) {
            let n = v.seances.iter().filter(|s| matches!(s.sport.as_str(), "strength" | "weightlifting" | "climbing")).map(|s| crate::sport::quand(s.debut).date_naive()).filter(|d| *d <= auj && *d > auj - Days::new(7)).collect::<std::collections::BTreeSet<_>>().len() as f64;
            l.push(R { cle: "muscles", famille: "activite", nom: "Renforcement musculaire", valeur: format!("{n} jour{} sur 7", if n > 1.0 { "s" } else { "" }), cible: "2 jours ou plus".into(), etat: if n >= 2.0 { BIEN } else { VISER },
                texte: if n >= 2.0 { "Le compte y est.".into() } else { "Squats, pompes contre un mur ou charges légères : 20 minutes suffisent.".into() },
                pourquoi: "Seules les séances de musculation ou d'escalade notées dans Santé comptent ici. Le muscle protège les os, le dos et l'équilibre.".into(), v: n, bas: Some(2.0), haut: None, echelle: (0.0, 4f64.max(n)) });
        }
        if let Some(x) = moy("sleep_total") {
            let h = if age.is_some_and(|a| a >= 65) { 8.0 } else { 9.0 };
            l.push(R { cle: "sleep_total", famille: "sommeil", nom: "Sommeil", valeur: format!("{} par nuit", ecrit("sleep_total", x)), cible: format!("7 à {h} h"), etat: if (420.0..=h * 60.0).contains(&x) { BIEN } else { VISER },
                texte: if x < 420.0 { format!("Il manque {} par nuit. Avancez le coucher d'un quart d'heure tous les deux ou trois jours.", ecrit("sleep_total", 420.0 - x)) } else if x > h * 60.0 { "Plus long que la plupart des gens, ce qui peut être votre besoin. Si vous restez fatigué malgré tout, parlez-en à votre médecin.".into() } else { "Vous dormez assez.".into() },
                pourquoi: if h < 9.0 { "Durée conseillée à partir de 65 ans.".into() } else { "Durée conseillée à un adulte.".into() }, v: x / 60.0, bas: Some(7.0), haut: Some(h), echelle: (3.0, 12.0) });
        }
    }

    // Le pouls à viser pendant l'effort : d'après l'âge, ou plus haut s'il a déjà été dépassé
    let effort = age.filter(|a| *a >= 18).map(|a| {
        let (est, max) = (pouls_max_estime(a), crate::sport::pouls_max(v, auj));
        let p = |x: f64| (max * x).round() as i64;
        json!({ "max": max, "estime": max <= est, "zones": [
            { "nom": "Effort modéré", "de": p(0.64), "a": p(0.76), "texte": "Vous pouvez parler, pas chanter. Pour la plupart de vos sorties." },
            { "nom": "Effort soutenu", "de": p(0.76) + 1, "a": p(0.93), "texte": "Quelques mots à la fois. Une minute compte comme deux." }],
            "note": format!("{}, à dix battements près. Un médicament qui ralentit le cœur, comme un bêtabloquant, rend ces chiffres faux.", if max <= est { format!("Pouls maximal estimé pour {a} ans : {est} bpm") } else { format!("Pouls maximal déjà vu dans vos séances : {max} bpm, plus que l'estimation pour {a} ans ({est})") }) })
    });

    let ou = "Sur l'iPhone : app Santé › votre photo › Détails de santé";
    let mut manque: Vec<String> = vec![];
    match (age, v.sexe) {
        (None, None) => manque.push(format!("Votre âge et votre sexe ne sont pas encore connus : il manque le pouls à l'effort, l'endurance et la masse grasse. {ou}.")),
        (None, _) => manque.push(format!("Votre date de naissance manque. {ou}.")),
        (_, None) => manque.push(format!("Votre sexe n'est pas renseigné : il sert à l'endurance, à la masse grasse et au tour de taille. {ou}.")),
        _ => {}
    }
    if adulte && t.is_none() { manque.push(format!("Votre taille manque pour calculer le poids conseillé. {ou}.")); }
    if adulte && poids.is_none() { manque.push(if j.get("weight").is_some_and(|s| !s.is_empty()) { "Votre dernière pesée a plus de trois mois : pesez-vous pour avoir un repère juste.".into() } else { "Aucun poids dans Santé : notez-le dans l'app Santé, ou utilisez une balance reliée.".into() }); }
    if enceinte { manque.push("Grossesse en cours : les repères de poids et de corpulence ne s'appliquent pas. Votre sage-femme ou votre médecin suit votre poids.".into()); }
    if !adulte { manque = vec!["Ces repères sont faits pour les adultes. Avant 18 ans, le poids et le cœur se jugent avec des courbes d'âge : demandez à votre médecin.".into()]; }

    l.sort_by_key(|r| match r.etat { MEDECIN => 0, VISER => 1, _ => 2 });
    let atteints = l.iter().filter(|r| r.etat == BIEN).count();
    json!({
        "profil": { "age": age, "sexe": v.sexe.map(|s| if s == Sexe::Homme { "homme" } else { "femme" }), "taille": t.map(|t| t.round()), "poids": poids.map(|p| p.1), "pesee": poids.map(|p| p.0) },
        "manque": manque, "effort": effort, "atteints": atteints, "total": l.len(),
        "liste": l.into_iter().map(|r| json!({ "cle": r.cle, "famille": r.famille, "nom": r.nom, "valeur": r.valeur, "cible": r.cible, "etat": r.etat, "texte": r.texte, "pourquoi": r.pourquoi, "v": r.v, "bas": r.bas, "haut": r.haut, "min": r.echelle.0, "max": r.echelle.1 })).collect::<Vec<_>>(),
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::sante::{Donnees, Seance};

    fn jour() -> NaiveDate { NaiveDate::from_ymd_opt(2027, 1, 2).unwrap() }
    fn donnees(naissance: Option<(i32, u32, u32)>, sexe: Option<Sexe>, taille: Option<f64>, l: &[(&str, f64)]) -> Donnees {
        let mut d = Donnees { naissance: naissance.and_then(|(a, m, j)| NaiveDate::from_ymd_opt(a, m, j)), sexe, taille_cm: taille, ..Default::default() };
        for (c, x) in l { d.iphone.jours.insert((*c).into(), (0..40u64).map(|i| (jour() - Days::new(i), *x)).collect()); }
        d
    }
    fn calcule(d: &Donnees) -> Value { crate::analyse::bilan(&d.vue(), None, jour()) }
    fn de<'a>(r: &'a Value, c: &str) -> &'a Value { r["liste"].as_array().unwrap().iter().find(|x| x["cle"] == c).unwrap_or(&Value::Null) }

    #[test]
    fn age_au_jour_pres() {
        let n = NaiveDate::from_ymd_opt(1990, 1, 3).unwrap();
        assert_eq!((age(n, jour()), age(n, jour() + Days::new(1))), (Some(36), Some(37)));
        assert_eq!(age(NaiveDate::from_ymd_opt(2000, 2, 29).unwrap(), NaiveDate::from_ymd_opt(2027, 2, 28).unwrap()), Some(26));
        assert_eq!(age(jour(), jour()), None);
    }

    #[test]
    fn reperes_d_un_homme_de_35_ans() {
        let d = donnees(Some((1991, 6, 1)), Some(Sexe::Homme), Some(180.0), &[("weight", 90.0), ("hr_resting", 74.0), ("vo2max", 41.0), ("steps", 5200.0), ("active_min", 30.0), ("sleep_total", 400.0), ("fat_ratio", 18.0), ("waist", 97.0)]);
        let r = &calcule(&d)["forme"];
        assert_eq!((&r["profil"]["age"], &r["profil"]["sexe"]), (&json!(35), &json!("homme")));
        assert!(r["manque"].as_array().unwrap().is_empty());
        // L'assistant répond avec ces mêmes chiffres, et seulement le sujet demandé
        let q = |q: &str| crate::ia::faits(&d.vue(), &calcule(&d), &[], jour(), q, "").unwrap();
        assert!(q("Quel poids je devrais viser ?").contains("à viser : 59,8 à 80,8 kg ; PAS ENCORE ATTEINT") && !q("Quel poids je devrais viser ?").contains("Sommeil"));
        assert!(q("Quel pouls viser pendant le sport ?").contains("effort modéré : 118 à 140 bpm") && q("Que dois-je viser pour être en forme ?").contains("(35 ans)"));
        // 90 / 1,8² = 27,8 ; 18,5 à 24,9 : 59,8 à 80,8 kg ; 5 % de moins : 85,5 kg
        let p = de(r, "weight");
        assert_eq!((p["cible"].as_str(), p["etat"].as_u64()), (Some("59,8 à 80,8 kg"), Some(1)));
        assert!(p["texte"].as_str().unwrap().contains("85,5 kg, soit 4,5 kg de moins, en 3 mois"), "{p}");
        assert_eq!(de(r, "bmi")["valeur"], "27,8");
        assert!(de(r, "vo2max")["texte"].as_str().unwrap().starts_with("Encore 3,0 "));
        assert!(de(r, "steps")["texte"].as_str().unwrap().starts_with("Encore 1\u{202f}800") || de(r, "steps")["texte"].as_str().unwrap().contains("800 par jour"), "{}", de(r, "steps"));
        assert_eq!([de(r, "active_min")["etat"].as_u64(), de(r, "fat_ratio")["etat"].as_u64(), de(r, "waist")["etat"].as_u64(), de(r, "sleep_total")["etat"].as_u64()], [Some(2), Some(2), Some(1), Some(1)]);
        // 208 − 0,7 × 35 = 183,5
        assert_eq!((&r["effort"]["max"], &r["effort"]["zones"][0]["de"], &r["effort"]["zones"][0]["a"], &r["effort"]["zones"][1]["a"]), (&json!(184.0), &json!(118), &json!(140), &json!(171)));
    }

    /// Tout poids et toute taille : le poids conseillé, l'indice et le conseil disent la même chose.
    #[test]
    fn poids_indice_et_conseils_d_accord() {
        for t in (150..=200).step_by(5) { for dg in 400..1300 {
            let p = dg as f64 / 10.0;
            let d = donnees(Some((1991, 6, 1)), None, Some(t as f64), &[]);
            let (v, j) = (d.vue(), BTreeMap::from([("weight".to_string(), Serie::from([(jour(), p + 0.04)]))]));
            let r = reperes(&v, &j, jour());
            let (x, i) = (de(&r, "weight"), de(&r, "bmi"));
            let (bas, haut) = poids_conseille(t as f64, 35);
            assert_eq!((bas..=haut).contains(&p), x["etat"] == 2, "{t} cm {p} kg : {x}");
            assert_eq!(x["etat"], i["etat"]);
            let c = crate::conseils::sante(&v, &j, &json!({}), jour());
            assert_eq!(c["liste"].as_array().unwrap().is_empty(), x["etat"] == 2, "{t} cm {p} kg");
        } }
    }

    #[test]
    fn age_sexe_et_trous() {
        // Rien de connu : les repères communs restent, et ce qui manque est dit
        let r = calcule(&donnees(None, None, None, &[("weight", 70.0), ("vo2max", 40.0), ("hr_resting", 60.0), ("sleep_total", 450.0)]))["forme"].clone();
        assert!(de(&r, "weight").is_null() && de(&r, "vo2max").is_null() && r["effort"].is_null() && r["manque"].as_array().unwrap().len() == 2, "{r}");
        assert_eq!(de(&r, "hr_resting")["etat"], 2);
        // Mineur : aucun repère d'adulte, ni ici ni dans les conseils
        let b = calcule(&donnees(Some((2012, 6, 1)), Some(Sexe::Femme), Some(160.0), &[("weight", 45.0)]));
        assert!(b["forme"]["liste"].as_array().unwrap().is_empty() && b["forme"]["effort"].is_null() && b["conseils"]["liste"].as_array().unwrap().is_empty(), "{b}");
        // 75 ans : 27 n'est pas à corriger, 21 est trop bas ; 7 à 8 h de sommeil
        let b = calcule(&donnees(Some((1951, 6, 1)), Some(Sexe::Femme), Some(160.0), &[("weight", 69.0), ("sleep_total", 430.0)]));
        assert_eq!((&de(&b["forme"], "weight")["etat"], &de(&b["forme"], "sleep_total")["cible"]), (&json!(2), &json!("7 à 8 h")));
        assert!(b["conseils"]["liste"].as_array().unwrap().is_empty(), "{}", b["conseils"]);
        let b = calcule(&donnees(Some((1951, 6, 1)), Some(Sexe::Femme), Some(160.0), &[("weight", 53.0)]));
        assert_eq!((&de(&b["forme"], "weight")["etat"], &b["conseils"]["liste"][0]["titre"]), (&json!(0), &json!("Retrouver un poids suffisant")));
        // Pesée trop vieille
        let mut d = donnees(None, None, Some(170.0), &[]);
        d.iphone.jours.insert("weight".into(), Serie::from([(jour() - Days::new(200), 70.0)]));
        assert!(calcule(&d)["forme"]["manque"].as_array().unwrap().iter().any(|m| m.as_str().unwrap().contains("plus de trois mois")));
    }

    #[test]
    fn pouls_maximal_deja_depasse() {
        let mut d = donnees(Some((1967, 6, 1)), Some(Sexe::Homme), None, &[]);
        for i in 0..3 { let t = (jour() - Days::new(i + 1)).and_hms_opt(12, 0, 0).unwrap().and_utc().timestamp_millis(); d.iphone.seances.insert(format!("{i}"), Seance { id: format!("{i}"), sport: "strength".into(), debut: t, fin: t + 3_600_000, fc_max: Some(176.0), ..Default::default() }); }
        let r = calcule(&d)["forme"].clone();
        // 59 ans : 167 estimés, 176 vus
        assert_eq!((&r["effort"]["max"], &r["effort"]["estime"], &de(&r, "muscles")["etat"]), (&json!(176.0), &json!(false), &json!(2)));
    }
}
