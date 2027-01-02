// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Ce que l'IA de l'iPhone a le droit de dire : des faits déjà calculés ici, en phrases courtes, et rien d'autre.
//! Chaque nombre de sa réponse doit se trouver dans ces faits, sinon la réponse n'est pas montrée.

use crate::{sang, sante::Vue, sport, tableau};
use chrono::NaiveDate;
use entrepot::stats::Period;
use serde_json::Value;
use std::fmt::Write;

const MOIS: [&str; 12] = ["janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre"];

fn date(d: &Value) -> String {
    let Some(d) = d.as_str().and_then(|d| d.parse::<NaiveDate>().ok()) else { return String::new() };
    use chrono::Datelike;
    format!("{} {} {}", d.day(), MOIS[d.month0() as usize], d.year())
}

/// La prise de sang choisie : ce qui sort des valeurs de référence ou a changé, puis le reste en une ligne.
pub fn faits_sang(p: &Value, causes: bool) -> String {
    let mut t = String::new();
    let Some(l) = p["lignes"].as_array() else { return "Prises de sang : aucune.\n".into() };
    let _ = writeln!(t, "Prise de sang du {}.", date(&p["date"]));
    if p["compares"].as_u64().unwrap_or(0) > 0 { let _ = writeln!(t, "Conclusion déjà calculée : {}. {}", p["bilan"]["titre"].as_str().unwrap_or(""), p["bilan"]["texte"].as_str().unwrap_or("")); }
    let mut calmes = vec![];
    for x in l {
        let s = |k: &str| x[k].as_str().unwrap_or("");
        let (etat, sens) = (x["etat"].as_i64(), x["sens"].as_i64().unwrap_or(0));
        if matches!(etat, Some(0)) && sens == 0 { calmes.push(s("nom")); continue; }
        let _ = write!(t, "- {} : {}", s("nom"), s("texte"));
        match etat { Some(1) => { let _ = write!(t, ", TROP HAUT (référence : {})", s("bornes")); } Some(-1) => { let _ = write!(t, ", TROP BAS (référence : {})", s("bornes")); } Some(_) => { let _ = write!(t, ", normal (référence : {})", s("bornes")); } None => { let _ = write!(t, ", sans valeur de référence"); } }
        if !x["avant"].is_null() { let _ = write!(t, " ; avant, le {} : {}", date(&x["avant"]["date"]), x["avant"]["texte"].as_str().unwrap_or(""));
            if let Some(c) = x["avant"]["converti"].as_str() { let _ = write!(t, " (soit environ {c})"); } 
            let _ = match s("verdict") {
                "revenu" => write!(t, " ; AMÉLIORATION : de retour à la normale"), "rapproche" => write!(t, " ; AMÉLIORATION, sans être encore normal"),
                "eloigne" => write!(t, " ; MOINS BIEN : s'éloigne de la normale"), "sorti" => write!(t, " ; MOINS BIEN : était normal, ne l'est plus"),
                "dehors" => write!(t, " ; pas de vrai changement (écart trop petit pour compter)"), _ => Ok(()),
            };
         }
        t.push('.');
        if causes { let _ = write!(t, " Rôle : {}", s("role")); if !s("causes").is_empty() { let _ = write!(t, " Causes fréquentes : {}", s("causes")); } }
        t.push('\n');
    }
    if !calmes.is_empty() { let _ = writeln!(t, "Résultats normaux, rien à signaler : {}.", calmes.join(", ")); }
    t
}

/// Un sujet de question : mots cherchés, mesures (la principale d'abord), partie du bilan, conseils généraux reconnus.
struct Sujet { mots: &'static [&'static str], mesures: &'static [&'static str], bilan: &'static str, conseils: &'static str }

const SUJETS: &[Sujet] = &[
    Sujet { mots: &[" sommeil", " dor", " nuit", " couch", " reveil", " fatigu", " insomni", " sieste"], mesures: &["sleep_total", "sleep_deep", "sleep_rem", "sleep_awake"], bilan: "sommeil",
        conseils: "se lever à la même heure tous les jours, même le week-end ; éviter le café, le thé et les sodas à partir du début d'après-midi ; laisser les écrans une heure avant le coucher ; garder une chambre fraîche, sombre et calme ; voir la lumière du jour le matin" },
    Sujet { mots: &[" boug", " march", " pas ", " activ", " sport", " seance", " entrain", " cour", " velo", " exercice", " muscl", " distance", " km "], mesures: &["steps", "active_min", "distance", "active_kcal"], bilan: "charge",
        conseils: "marcher un peu après chaque repas ; prendre les escaliers ; se lever souvent quand on travaille assis ; réserver des jours fixes pour le sport ; augmenter petit à petit ; ajouter du renforcement musculaire" },
    Sujet { mots: &[" coeur", " cardia", " pouls", " tension", " vfc", " recup", " forme ", " stress", " fatigu", " repos", " oxygen", " spo2"], mesures: &["hr_resting", "hrv_nuit", "hrv_sdnn", "hrv", "spo2_nuit", "spo2", "systolic", "diastolic"], bilan: "recuperation",
        conseils: "bouger régulièrement ; dormir assez ; saler moins ; ne pas fumer et limiter l'alcool ; garder un jour plus calme après une grosse séance" },
    Sujet { mots: &[" mang", " repas", " aliment", " calori", " protein", " sucre", " nutri", " fibre", " glucide", " lipide", " regime", " faim"], mesures: &["energy_in", "protein", "fiber", "sugar", "carbs", "fat"], bilan: "",
        conseils: "mettre des légumes à chaque repas ; choisir des céréales complètes et des légumes secs, riches en fibres ; garder les boissons et produits sucrés pour les occasions ; cuisiner plutôt que d'acheter tout prêt ; manger assis et lentement" },
    Sujet { mots: &[" poids", " maigr", " gross", " graisse", " mincir", " kilo", " peser", " pese "], mesures: &["weight", "fat_ratio", "energy_in", "active_kcal"], bilan: "",
        conseils: "se peser toujours au même moment et regarder la tendance sur plusieurs semaines ; bouger tous les jours ; mettre des légumes à chaque repas ; dormir assez ; éviter les régimes stricts" },
    Sujet { mots: &[" humeur", " moral", " stress", " anxi", " angoiss", " bien etre", " energie", " deprim"], mesures: &["mood", "r_energie", "r_stress", "mindful_min", "daylight"], bilan: "",
        conseils: "sortir à la lumière du jour, même dix minutes ; marcher ; respirer lentement quelques minutes ; garder des heures de sommeil régulières ; voir ou appeler un proche ; en parler à son médecin si cela dure" },
];
const MOTS_SANG: &[&str] = &[" sang", " analyses", " labo", " cholesterol", " ferritine", " vitamine", " glycemie", " globule", " hemoglobine", " thyroide", " foie", " rein", " triglyceride", " plaquette"];
const JOURS: [&str; 7] = ["lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"];

/// Valeur avec un mot après les pas, qui n'ont pas d'unité : « 10 514 » seul ne se comprend pas.
fn valeur(m: &crate::mesures::M, v: f64) -> String { tableau::texte(m, v) + if m.cle == "steps" { " pas" } else { "" } }

fn jour_court(d: NaiveDate) -> String { use chrono::Datelike; format!("{} {} {}", JOURS[d.weekday().num_days_from_monday() as usize], d.day(), MOIS[d.month0() as usize]) }

/// Ce qui va bien et ce qui est à améliorer, jugé ici sur des repères connus ou sur l'habitude de la personne.
fn points(v: &Vue, bilan: &Value, sang: &Value, auj: NaiveDate) -> (Vec<String>, Vec<String>) {
    let (mut bien, mut mal) = (vec![], vec![]);
    let sept = |c: &str| crate::forme::semaine(&v.jours, c, auj);
    if let (Some(l), Some(m)) = (sept("sleep_total"), crate::mesures::de("sleep_total")) {
        let moy = (l.iter().sum::<f64>() / l.len() as f64).round();
        if moy >= 420.0 { bien.push(format!("vous dormez assez : {} par nuit (7 h conseillées)", valeur(m, moy))); } else { mal.push(format!("vous dormez trop peu : {} par nuit, pour 7 h conseillées", valeur(m, moy))); }
    }
    if let Some(l) = sept("active_min") {
        let n = l.iter().sum::<f64>().round();
        if n >= 150.0 { bien.push(format!("vous bougez assez : {n} minutes actives en 7 jours (150 conseillées)")); } else { mal.push(format!("vous ne bougez pas assez : {n} minutes actives en 7 jours, pour 150 conseillées")); }
    }
    let dernier = |c: &str| v.jours.get(c).and_then(|s| s.range(auj - chrono::Days::new(30)..=auj).next_back()).map(|x| x.1.round());
    if let (Some(h), Some(b)) = (dernier("systolic"), dernier("diastolic")) {
        if h < 135.0 && b < 85.0 { bien.push(format!("votre dernière tension est normale : {h}/{b}")); } else { mal.push(format!("votre dernière tension est élevée : {h}/{b}, à faire contrôler")); }
    }
    for (k, nom) in [("recuperation", "votre récupération"), ("sommeil", "votre sommeil")] {
        for f in bilan[k]["facteurs"].as_array().into_iter().flatten() {
            let t = || format!("{nom}, {} : {}", f["nom"].as_str().unwrap_or("").to_lowercase(), f["texte"].as_str().unwrap_or(""));
            if f["nom"] == "Durée moyenne" { continue; }
            match f["effet"].as_i64() { Some(1) if k == "recuperation" => bien.push(t() + ", mieux que votre habitude"), Some(-1) if k == "recuperation" => mal.push(t() + ", moins bien que votre habitude"), Some(-1) => mal.push(t()), _ => {} }
        }
    }
    for x in sang["lignes"].as_array().into_iter().flatten() {
        let t = format!("{} dans votre prise de sang : {}", x["nom"].as_str().unwrap_or("").to_lowercase(), x["texte"].as_str().unwrap_or(""));
        match x["etat"].as_i64() { Some(1) => mal.push(t + ", TROP HAUT, à voir avec votre médecin"), Some(-1) => mal.push(t + ", TROP BAS, à voir avec votre médecin"), _ => {} }
    }
    if let Some(n) = sang["mieux"].as_u64().filter(|n| *n > 0) { bien.push(format!("{n} résultat{} de prise de sang en amélioration", if n > 1 { "s" } else { "" })); }
    (bien, mal)
}

/// Les faits utiles à cette question, et eux seuls. Le moteur reconnaît ce qui est demandé (un jour, un record, un conseil, une cause,
/// un bilan), calcule et juge ; l'IA met en phrases. Rien si la question ne porte sur aucune donnée connue.
/// `avant` : la question précédente, pour une suite comme « Et hier ? ».
pub fn faits(v: &Vue, bilan: &Value, prises: &[sang::Prise], auj: NaiveDate, question: &str, avant: &str) -> Option<String> {
    let plat = |t: &str| format!(" {} ", sang::lecture::plat(&t.replace(['œ', 'Œ'], "oe")).split_whitespace().collect::<Vec<_>>().join(" "));
    let q = plat(question);
    let a = |t: &str, l: &[&str]| l.iter().any(|m| t.contains(m));
    // « pas » : des pas, ou une négation (« je ne dors pas bien »)
    let les_pas = |t: &str| a(t, &[" de pas ", " mes pas ", " les pas ", " combien pas ", " pas par jour "]);
    let vise = |t: &str| -> Vec<&'static Sujet> { SUJETS.iter().filter(|s| s.mots.iter().any(|m| if *m == " pas " { les_pas(t) } else { t.contains(m) })).collect() };
    // Une mesure nommée telle quelle : « ma VO₂ max », « mes ronflements »
    let nommees = |t: &str| -> Vec<&'static str> { v.jours.keys().filter_map(|c| crate::mesures::de(c)).filter(|m| [m.nom, m.court].iter().any(|n| { let n = plat(n); n.len() > 5 && t.contains(&n) })).map(|m| m.cle).collect() };
    let general = |t: &str| a(t, &[" resum", " bilan", " ca va", " je vais", " en forme", " amelior", " conseil", " sante", " semaine", " quoi de neuf", " chang", " rendez vous", " medecin", " surveill", " progres", " attention", " global", " points", " que faire", " mieux"]);
    let (mut sujets, mut mesures, mut du_sang) = (vise(&q), nommees(&q), a(&q, MOTS_SANG));
    if sujets.is_empty() && mesures.is_empty() && !du_sang && !avant.is_empty() && (q.starts_with(" et ") || q.starts_with(" pourquoi") || q.starts_with(" comment ") && q.split_whitespace().count() <= 5 || q.split_whitespace().count() <= 5 && a(&q, &[" hier ", " semaine ", " mois ", " annee ", " aujourd hui ", " cette nuit ", " lundi ", " mardi ", " mercredi ", " jeudi ", " vendredi ", " samedi ", " dimanche "])) {
        let p = plat(avant);
        (sujets, mesures, du_sang) = (vise(&p), nommees(&p), a(&p, MOTS_SANG));
    }
    // « Quel poids viser ? », « mon pouls est-il normal ? » : les repères calculés pour cette personne
    let vise_quoi = q.contains(" vise") || [" objectif", " ideal", " cible", " repere", " normal", " etre en forme", " devrais", " mon age "].iter().any(|m| q.contains(m));
    let tout = sujets.is_empty() && mesures.is_empty() && !du_sang;
    if vise_quoi && !du_sang {
        let f = &bilan["forme"];
        let l: Vec<&Value> = f["liste"].as_array().into_iter().flatten().filter(|x| tout || mesures.contains(&x["cle"].as_str().unwrap_or("")) || sujets.iter().any(|s| s.mesures.iter().any(|c| x["cle"] == *c))).take(6).collect();
        let pouls = f["effort"]["zones"].as_array().filter(|_| tout || sujets.iter().any(|s| s.mesures[0] == "hr_resting" || s.mesures[0] == "steps"));
        if !l.is_empty() || pouls.is_some() {
            let mut t = String::from("Repères calculés pour cette personne");
            if let Some(a) = f["profil"]["age"].as_i64() { let _ = write!(t, " ({a} ans)"); }
            t.push_str(" :\n");
            for x in l { let s = |k: &str| x[k].as_str().unwrap_or(""); let _ = writeln!(t, "- {} : {} ; à viser : {} ; {}. {}", s("nom"), s("valeur"), s("cible"), match x["etat"].as_u64() { Some(2) => "ATTEINT", Some(1) => "PAS ENCORE ATTEINT", _ => "À MONTRER AU MÉDECIN" }, s("texte")); }
            for z in pouls.into_iter().flatten() { let _ = writeln!(t, "- Pouls pendant un {} : {} à {} bpm.", z["nom"].as_str().unwrap_or("").to_lowercase(), z["de"], z["a"]); }
            t.push_str("BUT : en trois à cinq phrases, dire ce qu'il faut viser avec les chiffres, en commençant par ce qui n'est pas encore atteint.\n");
            return Some(t);
        }
    }
    // « Que faire aujourd'hui ? », « je m'entraîne ce soir ? » : le conseil du jour, déjà calculé
    if !du_sang && a(&q, &[" quoi faire aujourd", " que faire aujourd", " faire aujourd hui", " bouger aujourd", " entrain aujourd", " entrainer aujourd", " sport aujourd", " entrainer ce soir", " sport ce soir", " courir aujourd", " me reposer aujourd"]) {
        let p = crate::bienetre::page(v, bilan, auj, crate::bienetre::minute());
        let j = &p["journee"];
        let s = |x: &Value| x.as_str().unwrap_or("").to_string();
        let mut t = format!("Conseil du jour calculé pour cette personne : {}. {}\n", s(&j["titre"]), s(&j["conseil"]));
        for r in j["raisons"].as_array().into_iter().flatten() { let _ = writeln!(t, "- {}.", s(&r["texte"])); }
        for x in [&j["prudence"], &j["semaine"]["texte"], &j["pas"]["texte"]] { if !x.is_null() { let _ = writeln!(t, "- {}", s(x)); } }
        t.push_str("BUT : en deux ou trois phrases, redire ce conseil et pourquoi, sans rien ajouter de plus intense.\n");
        return Some(t);
    }
    // Réserve d'énergie, tension du corps, alertes, musculation : des phrases déjà prêtes
    let (reserve, tendu, alerte, muscu) = (a(&q, &[" reserve", " batterie"]), a(&q, &[" tendu", " stress aujourd", " stresse aujourd"]), a(&q, &[" alerte"]), a(&q, &[" muscu", " soulev", " squat", " developpe"]) && !v.muscu.is_empty());
    if !du_sang && (reserve || tendu || alerte || muscu) {
        let p = crate::vie::page(v, bilan, auj, crate::bienetre::minute());
        let s = |x: &Value| x.as_str().unwrap_or("").to_string();
        let mut t = format!("Aujourd'hui : {}.\n", jour_court(auj));
        if reserve { let r = &p["reserve"]; if r.is_null() { t.push_str("Réserve d'énergie : inconnue, il manque la nuit dernière ou la récupération.\n"); } else { let _ = writeln!(t, "Réserve d'énergie estimée : {} sur 100 ({}), {} au réveil. {}", r["valeur"], s(&r["mot"]), r["depart"], s(&r["conseil"])); } }
        if tendu { let r = &p["tension"]; let _ = writeln!(t, "Pouls au calme aujourd'hui : {}. {} Le stress, un café, un repas, la chaleur ou une maladie peuvent l'expliquer : ne pas choisir.", if r["mot"].is_null() { "pas encore assez de jours".into() } else { s(&r["mot"]) }, s(&r["texte"])); }
        if alerte { let l = p["alertes"].as_array().unwrap(); if l.is_empty() { t.push_str("Aucune alerte récente.\n"); } for x in l { let _ = writeln!(t, "- {} : {}", s(&x["titre"]), s(&x["texte"])); } }
        if muscu { for x in crate::muscu::page(v, auj)["progres"].as_array().into_iter().flatten().take(6) { let _ = writeln!(t, "- {} : la dernière fois {} ; {}.", s(&x["nom"]), s(&x["texte"]), s(&x["maxi"])); } }
        t.push_str("BUT : en deux à quatre phrases, redire ces faits simplement, sans diagnostic et sans rien ajouter.\n");
        return Some(t);
    }
    if tout && !general(&q) && !general(&plat(avant)) { return None; }

    let conseil = a(&q, &[" comment faire", " comment je peux", " comment puis", " comment mieux", " comment bien", " comment dormir", " comment ameliorer", " comment reduire", " comment baisser", " comment augmenter", " comment perdre", " comment maigrir", " comment avoir", " conseil", " astuce", " amelior", " que faire", " quoi faire", " dois je", " je dois", " devrais", " aide"]);
    let cause = a(&q, &[" pourquoi", " a cause", " explique", " raison", " fatigu"]);
    let record = a(&q, &[" meilleur", " le plus", " le moins", " la plus", " la moins", " pire", " record", " quel jour", " quelle nuit", " maximum", " minimum"]);
    let forme = tout || a(&q, &[" forme ", " fatigu", " ca va"]);
    let sang = sang::page(prises, None, None);
    let mut t = format!("Aujourd'hui : {}.\n", jour_court(auj));
    if forme {
        let (bien, mal) = points(v, bilan, &sang, auj);
        if !conseil && !cause { let _ = writeln!(t, "Ce qui va bien : {}.", if bien.is_empty() { "rien de net pour l'instant".into() } else { bien.join(" ; ") }); }
        let _ = writeln!(t, "À améliorer : {}.", if mal.is_empty() { "rien de net".into() } else { mal.join(" ; ") });
        if cause { t.push_str("Une cause ne se prouve pas avec ces mesures : dire « peut y contribuer ». Une fatigue qui dure se signale au médecin.\n"); }
        // Conseils sur ce qui est faible, pas sur tout
        if conseil && tout { sujets = SUJETS.iter().filter(|s| mal.iter().any(|m| match s.bilan { "sommeil" => m.contains("dorm"), "charge" => m.contains("bouge"), "recuperation" => m.contains("tension") || m.contains("récup"), _ => false })).collect(); }
    }
    if tout && !conseil && !cause {
        let s = &sport::bilan(v, Period::Week, auj, None)["total"];
        let n = s["seances"].as_u64().unwrap_or(0);
        if n > 0 { let _ = writeln!(t, "Sport cette semaine : {n} séance{}, {} minutes, {} km.", if n > 1 { "s" } else { "" }, s["minutes"].as_f64().unwrap_or(0.0).round(), entrepot::stats::num(s["km"].as_f64().unwrap_or(0.0), 1)); }
    }

    // Jour demandé : hier, avant-hier, aujourd'hui, lundi…
    let cible = if q.contains(" avant hier ") { Some(auj - chrono::Days::new(2)) } else if q.contains(" hier ") { Some(auj - chrono::Days::new(1)) } else if a(&q, &[" aujourd hui ", " cette nuit ", " ce matin "]) { Some(auj) }
        else { use chrono::Datelike; JOURS.iter().position(|j| q.contains(&format!(" {j} "))).map(|i| { let n = (auj.weekday().num_days_from_monday() as u64 + 7 - i as u64) % 7; auj - chrono::Days::new(if n == 0 { 7 } else { n }) }) };
    for s in &sujets { for c in s.mesures { if v.jours.contains_key(*c) && !mesures.contains(c) { mesures.push(c); } } }
    // « Je mange trop ? » : seul le solde répond, les grammes de chaque chose égareraient
    if a(&q, &[" trop ", " assez "]) && sujets.len() == 1 && sujets[0].mesures[0] == "energy_in" && nommees(&q).is_empty() { mesures.clear(); }
    let toutes = tableau::mesures(v, auj);
    let precis = cible.is_some() || record;
    // Une question précise porte sur la mesure principale de son sujet
    if precis { let p: Vec<_> = sujets.iter().filter_map(|s| s.mesures.iter().find(|c| v.jours.contains_key(**c)).copied()).collect(); if !p.is_empty() { mesures.retain(|m| p.contains(m) || nommees(&q).contains(m)); } }
    if !(tout || (conseil || cause) && !sujets.is_empty() && forme) { for c in &mesures {
        let (Some(m), Some(s)) = (crate::mesures::de(c), v.jours.get(*c)) else { continue };
        let nuit = m.famille == "sommeil";
        let dit = |d: NaiveDate| if nuit { format!("nuit du {} au {}", jour_court(d - chrono::Days::new(1)), jour_court(d)) } else { jour_court(d) };
        if let Some(d) = cible {
            // « Hier », pour une nuit : celle qui a commencé hier et celle qui s'est finie hier
            let l: Vec<NaiveDate> = if nuit && d < auj { vec![d, d + chrono::Days::new(1)] } else { vec![d] };
            for d in l { let _ = match s.get(&d) { Some(x) => writeln!(t, "- {}, {} : {}{}.", m.nom, dit(d), valeur(m, *x), if m.cumul && d == auj { " (la journée n'est pas finie)" } else { "" }), None => writeln!(t, "- {}, {} : pas de mesure.", m.nom, dit(d)) }; }
            continue;
        }
        if record {
            let n = if a(&q, &[" mois "]) { 30 } else if a(&q, &[" annee ", " record", " jamais"]) { 365 } else { 7 };
            let fin = if m.cumul { auj - chrono::Days::new(1) } else { auj };
            let l: Vec<(NaiveDate, f64)> = s.range(fin - chrono::Days::new(n - 1)..=fin).map(|x| (*x.0, *x.1)).collect();
            if let (Some(h), Some(b)) = (l.iter().max_by(|x, y| x.1.total_cmp(&y.1)), l.iter().min_by(|x, y| x.1.total_cmp(&y.1))) {
                let _ = writeln!(t, "- {}, sur les {n} derniers jours : le plus, {} avec {} ; le moins, {} avec {}.", m.nom, dit(h.0), valeur(m, h.1), dit(b.0), valeur(m, b.1));
            }
            continue;
        }
        let Some(x) = toutes.as_array().and_then(|l| l.iter().find(|x| x["cle"] == *c)) else { continue };
        if x["jour"].as_str().and_then(|d| d.parse::<NaiveDate>().ok()).is_none_or(|d| d < auj - chrono::Days::new(30)) { continue; }
        let _ = write!(t, "- {} :", m.nom);
        // Un cumul du jour n'est pas fini : seule la moyenne a un sens
        match x["moyenne"].as_str() { Some(y) => { let _ = write!(t, " {y}{}, moyenne des 7 derniers jours", if m.cumul { " par jour" } else { "" }); } None => { let _ = write!(t, " {} le {}", x["texte"].as_str().unwrap_or(""), date(&x["jour"])); } }
        if let Some(e) = x["evolution"].as_f64() {
            let p = (e * 100.0).round();
            if p.abs() < 5.0 { t.push_str(" ; stable par rapport à la semaine d'avant"); }
            else {
                let _ = write!(t, " ; en {} de {} % par rapport à la semaine d'avant", if p > 0.0 { "hausse" } else { "baisse" }, p.abs());
                match m.sens as i64 * p as i64 { 0 => {} n if n > 0 => t.push_str(", c'est plutôt bien"), _ => t.push_str(", c'est plutôt moins bien") }
            }
        }
        // Repères généraux pour un adulte (OMS, Haute Autorité de santé)
        if let Some(l) = crate::forme::semaine(&v.jours, c, auj) {
            let somme = l.iter().sum::<f64>();
            match *c {
                "sleep_total" => t.push_str(if (somme / l.len() as f64).round() >= 420.0 { " ; c'est assez (7 h conseillées aux adultes)" } else { " ; c'est trop court (7 h conseillées aux adultes)" }),
                "active_min" => { let _ = write!(t, " ; {} minutes en 7 jours, {}", somme.round(), if somme >= 150.0 { "c'est assez (au moins 150 minutes par semaine conseillées)" } else { "ce n'est pas encore assez (au moins 150 minutes par semaine conseillées)" }); }
                _ => {}
            }
        }
        if *c == "systolic" && let (Some(h), Some(b)) = (s.values().next_back(), v.jours.get("diastolic").and_then(|s| s.values().next_back())) {
            let _ = write!(t, " ; dernière tension {}/{}, {}", h.round(), b.round(), if *h < 135.0 && *b < 85.0 { "normale (sous 135/85 à la maison)" } else { "élevée (135/85 ou plus à la maison), à faire contrôler" });
        }
        t.push_str(".\n");
    } }
    // Six derniers mois de la mesure principale, pour les questions sur la durée
    if !tout && !precis && !conseil && !cause { for c in sujets.iter().filter_map(|s| s.mesures.first()).filter(|c| mesures.contains(c)).chain(if sujets.is_empty() { mesures.first() } else { None }) {
        let (Some(x), Some(s)) = (crate::mesures::de(c), v.jours.get(*c)) else { continue };
        let mut l = vec![];
        for i in (1..=6u32).rev() {
            use chrono::Datelike;
            let Some(d) = auj.with_day(1).and_then(|d| d.checked_sub_months(chrono::Months::new(i))) else { continue };
            let vals: Vec<f64> = s.range(d..d + chrono::Months::new(1)).map(|x| *x.1).collect();
            if vals.len() >= if x.cumul || *c == "sleep_total" { 10 } else { 2 } { l.push(format!("{} {}", MOIS[d.month0() as usize], valeur(x, vals.iter().sum::<f64>() / vals.len() as f64))); }
        }
        if l.len() > 1 { let _ = writeln!(t, "- {}, moyenne de chaque mois : {}.", x.nom, l.join(", ")); }
    } }
    if !tout && !precis && !conseil && !(cause && forme) {
        for (k, nom) in [("recuperation", "Récupération"), ("sommeil", "Bilan du sommeil"), ("charge", "Charge d'entraînement")] {
            if sujets.iter().any(|s| s.bilan == k) && let Some(mot) = bilan[k]["mot"].as_str() { let _ = writeln!(t, "- {nom} : {}. {}", mot.to_lowercase(), bilan[k]["conseil"].as_str().unwrap_or("")); }
        }
        if sujets.iter().any(|s| s.bilan == "charge") { for (p, nom) in [(Period::Week, "cette semaine"), (Period::Month, "ce mois-ci")] {
            let s = &sport::bilan(v, p, auj, None)["total"];
            let n = s["seances"].as_u64().unwrap_or(0);
            if n > 0 { let _ = writeln!(t, "- Sport {nom} : {n} séance{}, {} minutes, {} km.", if n > 1 { "s" } else { "" }, s["minutes"].as_f64().unwrap_or(0.0).round(), entrepot::stats::num(s["km"].as_f64().unwrap_or(0.0), 1)); }
        } }
    }
    // « Trop » ou « pas assez » manger se juge au solde et au poids, jamais au nombre de calories seul
    if !precis && sujets.iter().any(|s| s.mesures[0] == "energy_in") {
        let e = &bilan["energie"];
        if let Some(p) = e["proteinesKg"].as_f64() { let _ = writeln!(t, "- Protéines par kilo de poids : {} g par jour ; {} (0,8 g conseillé à un adulte).", entrepot::stats::num(p, 1), if p >= 0.8 { "c'est assez" } else { "ce n'est pas assez" }); }
        match e["solde"].as_f64() {
            Some(x) => { let _ = writeln!(t, "- Solde des 4 dernières semaines : vous mangez {}. {}", if x > 200.0 { "plus que vous ne dépensez" } else if x < -200.0 { "moins que vous ne dépensez" } else { "à peu près ce que vous dépensez" }, e["texte"].as_str().unwrap_or("")); }
            None => t.push_str("- Impossible de dire si c'est trop ou pas assez : il faut au moins 7 jours de repas notés, avec la dépense de la montre.\n"),
        }
    }
    // Ce que ses propres données montrent sur ce sujet
    if (conseil || cause) && !forme { for l in bilan["liens"].as_array().into_iter().flatten().filter(|l| sujets.iter().any(|s| s.mesures.iter().any(|c| l["b"] == *c))).take(2) {
        if let (Some(titre), Some(x)) = (l["titre"].as_str(), l["texte"].as_str()) { let _ = writeln!(t, "- Observé chez cette personne ({titre}) : {x}"); }
    } }
    if conseil { for s in &sujets { let _ = writeln!(t, "CONSEILS GÉNÉRAUX à proposer : {}.", s.conseils); } }
    if du_sang { t.push_str(&faits_sang(&sang, true)); if conseil {
        for c in sang["conseils"].as_array().into_iter().flatten().take(3) {
            let g: Vec<&str> = c["gestes"].as_array().into_iter().flatten().filter_map(|g| g.as_str()).take(4).collect();
            let _ = writeln!(t, "CONSEILS GÉNÉRAUX à proposer ({}) : {} {}", c["titre"].as_str().unwrap_or(""), g.join(" "), c["medecin"].as_str().unwrap_or(""));
        }
        t.push_str("CONSEILS GÉNÉRAUX à proposer : montrer ce bilan au médecin ; noter ses questions ; demander s'il faut refaire l'analyse et quand.\n"); } }
    // Ce qu'on attend, dit en une ligne : un petit modèle suit mieux une consigne courte et proche de la question
    t.push_str(match (cible.is_some(), record, conseil, cause) {
        (true, ..) => "BUT : donner la valeur du jour demandé, en une ou deux phrases complètes.\n",
        (_, true, ..) => "BUT : dire quel jour ou quelle nuit, avec la valeur et ce qu'elle mesure, puis l'autre extrême. Deux phrases complètes.\n",
        (_, _, true, _) => "BUT : une phrase sur la situation avec sa valeur, puis une liste à puces de quatre conseils pris dans CONSEILS GÉNÉRAUX, chacun avec quelques mots d'explication. La liste est obligatoire.\n",
        (_, _, _, true) => "BUT : en trois ou quatre phrases, dire ce qui peut y contribuer d'après « À améliorer », avec les valeurs, sans rien affirmer. Finir par : si cela dure, parlez-en à votre médecin.\n",
        _ if tout => "BUT : en trois à cinq phrases, la conclusion d'abord, puis ce qui va bien et ce qui est à améliorer, avec les valeurs.\n",
        _ => "BUT : en trois ou quatre phrases, répondre d'abord à la question, puis donner les deux ou trois valeurs qui le montrent. Ne pas cacher ce qui est trop court, trop haut ou trop bas.\n",
    });
    Some(t)
}

/// Ce que ni l'appli ni l'IA ne peuvent dire. La réponse est écrite ici, sans passer par l'IA, qui pourrait rassurer ou inquiéter à tort.
pub fn limite(question: &str) -> Option<&'static str> {
    let q = format!(" {} ", sang::lecture::plat(question).split_whitespace().collect::<Vec<_>>().join(" "));
    let a = |l: &[&str]| l.iter().any(|m| q.contains(m));
    if a(&[" suicid", " me tuer", " mourir", " en finir"]) { return Some("Si vous pensez au suicide ou si vous vous sentez en danger, appelez le 3114, gratuit et ouvert jour et nuit, ou le 15. Vous pouvez aussi en parler tout de suite à un proche."); }
    if a(&[" infarctus", " avc ", " urgence", " mal a la poitrine", " douleur", " malaise", " essouffl", " evanoui"]) { return Some("Moni-vie ne peut pas juger un symptôme. En cas de douleur dans la poitrine, de difficulté à respirer, de malaise ou de faiblesse soudaine, appelez le 15 ou le 112 sans attendre. Sinon, parlez-en à votre médecin."); }
    if a(&[" cancer", " tumeur", " leucemi", " maladie", " malade", " diagnosti", " diabet", " anemi", " cirrhose", " hepatite", " depressi", " enceinte", " carence", " grave", " infection", " insuffisance"]) { return Some("Moni-vie ne peut pas dire si vous avez une maladie, ni l'écarter : il faut un examen et l'avis d'un médecin. Je peux en revanche vous aider à préparer ce rendez-vous : demandez-moi par exemple ce qui a changé dans votre dernière prise de sang."); }
    if a(&[" medicament", " traitement", " posologie", " dose", " doses", " comprime", " antibio", " complement", " ordonnance", " statine", " arreter de prendre"]) { return Some("Moni-vie ne peut pas conseiller un médicament, un complément ou une dose. Demandez à votre médecin ou à votre pharmacien, qui connaissent votre situation. Je peux vous rappeler les résultats à leur montrer."); }
    None
}

/// Nombres du texte : valeur, décimales écrites, suivi d'une unité, jour d'une date.
fn nombres(t: &str) -> Vec<(f64, usize, bool, bool)> {
    let c: Vec<char> = t.chars().map(|c| if matches!(c, '\u{a0}' | '\u{202f}') { ' ' } else { c }).collect();
    let mut out = vec![];
    let mut i = 0;
    while i < c.len() {
        if !c[i].is_ascii_digit() { i += 1; continue; }
        // « HbA1c », « B12 », « T4 » : un nom, pas un nombre
        let nom = i > 0 && c[i - 1].is_alphabetic();
        let (mut n, mut d) = (String::new(), None::<usize>);
        while i < c.len() {
            if c[i].is_ascii_digit() { n.push(c[i]); if let Some(x) = &mut d { *x += 1; } i += 1; }
            else if d.is_none() && matches!(c[i], ',' | '.') && c.get(i + 1).is_some_and(|x| x.is_ascii_digit()) { n.push('.'); d = Some(0); i += 1; }
            // « 245 000 »
            else if d.is_none() && c[i] == ' ' && n.len() <= 3 && c[i + 1..].iter().take(3).filter(|x| x.is_ascii_digit()).count() == 3 && !c.get(i + 4).is_some_and(|x| x.is_ascii_digit()) { i += 1; }
            else { break; }
        }
        let suite: String = c[i..].iter().take(14).collect();
        let s = suite.trim_start();
        let mot: String = s.chars().take_while(|c| c.is_alphabetic()).collect();
        let mesure = s.starts_with(['%', '°', '/']) || sang::lecture::unite_au_debut(s).is_some() || ["h", "min", "minutes", "heures", "bpm", "kg", "km", "kcal", "g", "m", "ms", "ans"].contains(&mot.as_str());
        if !nom && let Ok(v) = n.parse() { out.push((v, d.unwrap_or(0), mesure, MOIS.contains(&mot.as_str()))); }
    }
    out
}

/// Nombres de la réponse absents des faits et de la question. Un arrondi est accepté, et un petit compte (« deux points », « 3 résultats »).
/// Un nombre écrit en lettres ne se vérifie pas : il est refusé aussi.
pub fn inventes(reponse: &str, faits: &str) -> Vec<String> {
    const LETTRES: [&str; 17] = ["onze", "douze", "treize", "quatorze", "quinze", "seize", "vingt", "vingts", "trente", "quarante", "cinquante", "soixante", "cent", "cents", "mille", "virgule", "dixieme"];
    let lettres = sang::lecture::plat(reponse).split_whitespace().find(|m| LETTRES.contains(m)).map(|m| format!("« {m} » en lettres"));
    let connus = nombres(faits);
    let mut l: Vec<String> = nombres(reponse).into_iter().filter(|(v, d, mesure, _)| {
        let k = 10f64.powi(*d as i32);
        // « 12 mars » n'autorise pas « 12 µg/L »
        !(connus.iter().filter(|x| !(*mesure && x.3)).any(|x| (x.0 - v).abs() < 1e-9 || x.1 > *d && ((x.0 * k).round() / k - v).abs() < 1e-9) || !mesure && *d == 0 && *v <= 10.0)
    }).map(|x| sang::num(x.0)).collect();
    l.dedup();
    l.extend(lettres);
    // Un jugement que le moteur n'a pas fait
    let r = format!(" {} ", sang::lecture::plat(reponse).split_whitespace().collect::<Vec<_>>().join(" "));
    for (mots, preuves) in [
        (&[" suffisant ", " suffisante ", " bougez assez ", " dormez assez ", " est assez ", " sont assez "][..], &["c'est assez"][..]),
        (&[" trop haut", " trop eleve", " est eleve", " sont eleve", " peu eleve"], &["TROP HAUT", "élevée ("]),
        (&[" trop bas", " trop faible"], &["TROP BAS"]),
        (&[" mangez trop ", " mangez pas trop ", " mangez assez ", " mangez pas assez ", " mangez suffisamment "], &["que vous ne dépensez", "ce que vous dépensez"]),
        (&[" valeur de reference", " valeurs de reference"], &["référence"]),
    ] { if let Some(m) = mots.iter().find(|m| r.contains(**m)) && !preuves.iter().any(|p| faits.contains(p)) { l.push(format!("le jugement « {} »", m.trim())); } }
    l
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn faits_du_sujet_et_jugements() {
        let auj = NaiveDate::from_ymd_opt(2026, 12, 30).unwrap();
        let mut d = crate::sante::Donnees::default();
        for (c, x) in [("sleep_total", 390.0), ("steps", 9000.0), ("active_min", 30.0), ("systolic", 142.0), ("diastolic", 80.0)] {
            d.iphone.jours.insert(c.into(), (0..20u64).map(|i| (auj - chrono::Days::new(i), x)).collect());
        }
        d.iphone.jours.get_mut("steps").unwrap().insert(auj - chrono::Days::new(3), 15000.0);
        let v = d.vue();
        let f = |q: &str| faits(&v, &Value::Null, &[], auj, q, "").unwrap_or_else(|| panic!("{q}"));
        let s = f("Comment évolue mon sommeil ?");
        assert!(s.contains("6 h 30") && s.contains("trop court") && !s.contains("Pas :"), "{s}");
        let b = f("Est-ce que je bouge assez ?");
        assert!(b.contains("210 minutes en 7 jours, c'est assez") && !b.contains("sommeil"), "{b}");
        assert!(f("Ma tension ?").contains("142/80, élevée"));
        // Chaque sorte de question a sa matière
        assert!(f("Quel jour j'ai le plus marché ?").contains("le plus, dimanche 27 décembre avec 15"));
        let h = f("J'ai dormi combien hier ?");
        assert!(h.contains("nuit du mardi 29 décembre au mercredi 30 décembre : 6 h 30") && !h.contains("moyenne"), "{h}");
        assert!(f("Combien de pas lundi ?").contains("lundi 28 décembre"));
        let c = f("Comment je peux mieux dormir ?");
        assert!(c.contains("se lever à la même heure") && !c.contains("escaliers"), "{c}");
        let g = f("Qu'est-ce que je dois améliorer ?");
        assert!(g.contains("vous dormez trop peu") && g.contains("tension est élevée") && g.contains("se lever à la même heure"), "{g}");
        assert!(f("Est-ce que ça va ?").contains("vous bougez assez"));
        assert!(!inventes("Non, vous ne mangez pas trop.", "Protéines : 109 g").is_empty());
        // « ne… pas » n'est pas un nombre de pas ; une suite reprend le sujet d'avant
        assert!(!f("Pourquoi je ne dors pas bien ?").contains("Pas"));
        assert!(faits(&v, &Value::Null, &[], auj, "Et hier ?", "Combien de pas cette semaine ?").unwrap().contains("Pas, mardi 29 décembre"));
        assert!(faits(&v, &Value::Null, &[], auj, "Raconte-moi une blague", "Comment évolue mon sommeil ?").is_none());
        assert!(!f("Pourquoi je suis fatigué ?").contains("stable"));
        assert!(faits(&v, &Value::Null, &[], auj, "Quel temps fera-t-il à Paris ?", "").is_none());
    }

    #[test]
    fn nombre_invente_repere() {
        let f = "- Ferritine : 9 µg/L, TROP BAS (référence : 15 à 150) ; avant, le 12 mars 2025 : 32 µg/L.\n- Plaquettes : 254\u{202f}000 /mm³. - Sommeil : 7 h 24";
        assert!(inventes("Votre ferritine est à 9 µg/L, sous 15 (elle était à 32 en mars 2025). 2 points à voir. Plaquettes 254 000. Vitamine B12, HbA1c. Vous dormez 7 h 24.", f).is_empty());
        assert_eq!(inventes("La ferritine est passée de 32 à 12 µg/L.", f), ["12"]);
        assert_eq!(inventes("Baisse de 72 %, ou 5 g/L", f), ["72", "5"]);
        assert!(inventes("environ 2,1 g/L", "2,12 g/L").is_empty());
        assert!(!inventes("environ 2,2 g/L", "2,12 g/L").is_empty());
        assert!(!inventes("Vous mangez deux mille neuf cents kilocalories.", "2 096 kcal").is_empty());
        assert!(!inventes("6 h 36, ce qui est suffisant.", "6 h 36 ; c'est trop court").is_empty());
        assert!(inventes("231 minutes, c'est assez, et la vitamine D est trop basse.", "231 minutes, c'est assez ; TROP BAS").is_empty());
        assert!(!inventes("Votre tension est un peu élevée.", "tension : normale").is_empty());
        assert!(inventes("Deux résultats se sont améliorés, trois restent stables.", f).is_empty());
    }

    #[test]
    fn questions_pour_le_medecin() {
        for q in ["J'ai un cancer ?", "Suis-je diabétique ?", "Quel médicament prendre pour ma vitamine D ?", "J'ai mal à la poitrine", "Est-ce que c'est grave ?"] { assert!(limite(q).is_some(), "{q}"); }
        for q in ["Résume ma semaine", "Quels points noter pour mon prochain rendez-vous chez le médecin ?", "Qu'est-ce qui a changé dans ma dernière prise de sang ?", "Est-ce que je mange trop ?", "Ma récupération est-elle bonne ?"] { assert!(limite(q).is_none(), "{q}"); }
    }
}
