// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Que faire pour aller mieux : un conseil pour chaque résultat de prise de sang en dehors des valeurs de référence, et des conseils
//! généraux choisis d'après les mesures. Repères : Assurance maladie (ameli.fr), Santé publique France (mangerbouger.fr), Haute Autorité
//! de santé, Anses, OMS. Jamais de diagnostic, de médicament ni de complément à prendre de soi-même : le médecin décide.

use crate::sante::Vue;
use chrono::{Days, NaiveDate};
use serde_json::{Value, json};
use std::collections::BTreeMap;

type Serie = BTreeMap<NaiveDate, f64>;

/// Quand consulter : au prochain rendez-vous, dans les jours qui viennent, aujourd'hui.
const DELAI: [&str; 3] = ["À montrer à votre médecin au prochain rendez-vous.", "Prenez rendez-vous avec votre médecin dans les jours qui viennent.", "Appelez votre médecin aujourd'hui. S'il n'est pas joignable, le 15 peut vous conseiller à toute heure."];

struct Theme { titre: &'static str, gestes: &'static [&'static str], medecin: &'static str }

const REPAS_COEUR: &str = "Remplacez le beurre, la charcuterie et les viennoiseries par de l'huile d'olive ou de colza, des noix et du poisson (deux fois par semaine, dont une fois un poisson gras).";
const FIBRES: &str = "Mangez plus de fibres : légumes à chaque repas, légumes secs au moins deux fois par semaine, pain et pâtes complets.";
const MARCHE: &str = "Bougez au moins 30 minutes par jour, par exemple en marchant d'un bon pas.";
const ALCOOL: &str = "Limitez l'alcool : au plus 10 verres par semaine, 2 par jour, et des jours sans.";
const TABAC: &str = "Si vous fumez, faites-vous aider pour arrêter : le 39 89 est gratuit.";
const BOIRE: &str = "Buvez de l'eau tout au long de la journée, environ 1,5 litre, sauf si un médecin vous a dit de boire moins.";
const PAS_SEUL: &str = "N'arrêtez et ne changez aucun traitement de vous-même.";

/// Le thème d'un résultat trop haut (`haut`) ou trop bas. Une analyse inconnue a aussi sa réponse.
#[rustfmt::skip]
fn theme(code: &str, haut: bool, reserves: bool) -> Theme {
    let t = |titre, gestes, medecin| Theme { titre, gestes, medecin };
    match (code, haut) {
        // Ferritine normale ou haute le même jour : le fer ne manque pas, manger plus de fer serait un mauvais conseil
        ("rbc" | "hb" | "ht" | "mch" | "mchc" | "mcv" | "iron" | "tsat", false) | ("transferrin" | "rdw", true) if reserves => t("Globules rouges", &[
            "Mangez varié : viande, poisson ou œufs, légumes secs et légumes verts.",
            "Ne prenez pas de fer sans avis : vos réserves (la ferritine) ne sont pas basses."],
            "Il cherchera la cause s'il le faut : manque de vitamines, inflammation, particularité de famille. Dites-lui si vous êtes fatigué ou essoufflé."),
        ("rbc" | "hb" | "ht" | "mch" | "mchc" | "mcv" | "ferritin" | "iron" | "tsat", false) | ("transferrin" | "rdw", true) => t("Fer et globules rouges", &[
            "Mangez régulièrement des aliments riches en fer : viande et poisson, lentilles, pois chiches, haricots.",
            "Ajoutez un fruit ou un légume cru riche en vitamine C au même repas (agrumes, kiwi, poivron) : le fer des végétaux passe mieux.",
            "Buvez le thé et le café loin des repas : ils gênent le passage du fer.",
            "Ne prenez pas de fer sans avis : il faut d'abord savoir d'où vient le manque."],
            "Dites-lui si vous êtes fatigué ou essoufflé, si vos règles sont abondantes, si vous avez vu du sang dans les selles ou si vous ne mangez pas de viande."),
        ("mcv", true) | ("b12" | "folate", false) => t("Vitamines B9 et B12", &[
            "Pour la vitamine B9 : légumes verts à feuilles, légumes secs, œufs.",
            "Pour la vitamine B12 : viande, poisson, œufs, produits laitiers. Sans aucun produit animal, un complément est indispensable : demandez lequel à votre médecin ou à votre pharmacien.",
            ALCOOL],
            "Dites-lui ce que vous mangez, vos médicaments, et si vous avez des fourmillements dans les mains ou les pieds."),
        ("rbc" | "hb" | "ht", true) => t("Globules rouges nombreux", &[BOIRE, TABAC],
            "Dites-lui si vous fumez, si vous ronflez ou si vous revenez d'un séjour en altitude."),
        ("wbc" | "neut" | "lymph" | "mono" | "baso", true) => t("Globules blancs", &[
            "Une infection, même un rhume, suffit souvent à les faire monter : notez si vous étiez malade dans les jours d'avant.", TABAC],
            "Demandez-lui quand refaire la prise de sang pour vérifier que c'est redescendu. Fièvre, ganglions ou amaigrissement : dites-le-lui sans attendre."),
        ("wbc" | "neut" | "lymph", false) => t("Globules blancs", &[
            "Un virus récent suffit souvent à les faire baisser : notez si vous étiez malade dans les jours d'avant.",
            "Lavez-vous souvent les mains et vérifiez que vos vaccins sont à jour."],
            "Donnez-lui la liste de vos médicaments. Avec une fièvre au-dessus de 38 °C, appelez-le le jour même."),
        ("eos", true) => t("Allergies", &[
            "Notez ce qui vous fait éternuer, tousser ou vous gratter, et quand.",
            "Aérez la chambre 10 minutes par jour et lavez les draps chaque semaine à 60 °C."],
            "Dites-lui si vous avez de l'asthme, de l'eczéma, un nouveau médicament ou si vous revenez d'un voyage lointain."),
        ("plt", true) => t("Plaquettes", &["Elles montent souvent après une infection, une opération ou quand le fer manque : notez ce qui s'est passé ces dernières semaines."],
            "Demandez-lui quand refaire la prise de sang."),
        ("plt", false) => t("Plaquettes", &["Évitez l'aspirine et l'ibuprofène tant que vous n'avez pas son avis.", ALCOOL, "Évitez les sports où l'on prend des coups en attendant l'avis du médecin."],
            "Bleus sans raison, saignements de nez ou des gencives : appelez le jour même."),
        ("vitd", false) => t("Vitamine D", &[
            "Mangez du poisson gras une fois par semaine (sardine, maquereau, hareng, saumon), des œufs et des produits laitiers enrichis.",
            "Sortez chaque jour à la lumière, par exemple pour marcher, sans vous laisser brûler par le soleil.",
            "Demandez à votre médecin s'il vous faut un complément, et à quelle dose : trop de vitamine D est dangereux."],
            "Une ampoule ou des gouttes suffisent souvent ; c'est lui qui choisit la dose."),
        ("vitd" | "ca" | "cac", true) => t("Calcium et vitamine D", &["Faites la liste de vos compléments, gouttes et ampoules : plusieurs peuvent contenir de la vitamine D ou du calcium.", BOIRE],
            "Demandez-lui si vous devez arrêter un complément. Soif forte, nausées ou confusion : appelez le jour même."),
        ("ca" | "cac" | "p", false) => t("Calcium et phosphore", &["Mangez chaque jour deux produits laitiers, ou des équivalents enrichis en calcium.", "Certaines eaux minérales sont riches en calcium : regardez l'étiquette."],
            "Fourmillements autour de la bouche ou crampes : appelez le jour même."),
        ("b12" | "folate", true) => t("Vitamines", &["Notez vos compléments : une prise récente suffit souvent à expliquer ce résultat."],
            "Sans complément, demandez-lui s'il faut chercher une cause."),
        ("ferritin" | "iron" | "tsat", true) => t("Fer en trop", &["Ne prenez aucun complément de fer.", ALCOOL, MARCHE],
            "Demandez-lui s'il faut vérifier la saturation de la transferrine et le foie, et dites-lui si quelqu'un de votre famille a trop de fer."),
        ("glucose" | "hba1c" | "insulin", true) => t("Sucre dans le sang", &[
            "Remplacez les sodas, jus de fruits et boissons sucrées par de l'eau : c'est ce qui change le plus.",
            "Choisissez du pain complet et des légumes secs plutôt que du pain blanc, et mettez des légumes à chaque repas.",
            "Bougez au moins 30 minutes par jour ; marcher après le repas fait baisser le sucre.",
            "Si vous avez du poids à perdre, en perdre un peu (5 à 10 %) aide déjà beaucoup."],
            "Demandez-lui de contrôler ce résultat à jeun. Soif intense, envies d'uriner fréquentes ou amaigrissement : appelez le jour même."),
        ("glucose", false) => t("Sucre trop bas", &["Ne sautez pas de repas.", "Sueurs, tremblements, faim soudaine : prenez trois morceaux de sucre ou un jus de fruits, puis mangez un peu de pain."],
            "Si vous prenez un traitement contre le diabète, appelez-le : la dose est peut-être à revoir."),
        ("chol" | "ldl" | "nonhdl" | "apob", true) => t("Cholestérol", &[
            REPAS_COEUR, FIBRES, MARCHE, TABAC,
            "Évitez les compléments à la levure rouge de riz : peu efficaces, et pas sans danger."],
            "L'objectif dépend de votre âge, de votre tension et de votre famille : demandez-lui le vôtre. Un infarctus ou un AVC jeune chez un proche est important à dire."),
        ("hdl", false) => t("Bon cholestérol", &["Bougez davantage : c'est ce qui le fait le mieux monter. Au moins 30 minutes par jour.", TABAC, REPAS_COEUR],
            "Il le lira avec les autres graisses du sang."),
        ("tg", true) => t("Triglycérides", &[
            "Réduisez d'abord l'alcool, les boissons sucrées, les jus de fruits et les sucreries : ce sont eux qui les font monter.",
            "Mangez du poisson deux fois par semaine, dont une fois un poisson gras.", MARCHE,
            "Vérifiez que vous étiez bien à jeun ce jour-là : un repas suffit à fausser ce résultat."],
            "Demandez-lui s'il faut refaire l'analyse à jeun. Forte douleur au ventre : appelez le 15."),
        ("lpa", true) => t("Lipoprotéine (a)", &["Elle est héritée et ne change presque pas avec le mode de vie : agissez sur le reste.", TABAC, REPAS_COEUR, MARCHE],
            "Il en tiendra compte pour fixer votre objectif de cholestérol. Parlez-en aussi à vos frères, sœurs et enfants."),
        ("creat" | "urea" | "ualb" | "uacr", true) | ("egfr", false) => t("Reins", &[
            BOIRE,
            "Évitez l'ibuprofène et les autres anti-inflammatoires sans avis médical : ils fatiguent les reins.",
            "Salez moins : au plus 5 g par jour, soit une cuillère à café, sel des plats tout prêts compris.",
            "Faites contrôler votre tension : bien réglée, elle protège les reins.",
            "Avant la prochaine prise de sang, évitez la veille le sport intense et les gros repas de viande."],
            "Un seul résultat ne suffit pas : demandez-lui quand le refaire. Dites-lui si vous prenez de la créatine ou des protéines en poudre."),
        ("uric", true) => t("Acide urique", &[
            "Évitez la bière, même sans alcool, et les alcools forts.",
            "Évitez les sodas et les jus de fruits, riches en fructose.",
            "Mangez moins d'abats, de charcuterie, de viande et de fruits de mer.", BOIRE],
            "Gros orteil ou autre articulation rouge, chaude et très douloureuse : c'est peut-être une crise de goutte, consultez vite."),
        ("alt" | "ast" | "ggt", true) => t("Foie", &[
            "Faites une pause d'alcool jusqu'au prochain contrôle : c'est le plus utile, et cela aide à trouver la cause.",
            "Remplacez les sodas, jus de fruits et sucreries par de l'eau et des fruits entiers.",
            MARCHE,
            "Si vous avez du poids à perdre, en perdre un peu (5 à 10 % en 6 mois) soulage le foie.",
            "Notez vos médicaments, plantes et compléments, et ne dépassez jamais la dose de paracétamol. Évitez le sport intense deux ou trois jours avant le contrôle."],
            "Demandez-lui quand refaire l'analyse. Peau ou yeux jaunes, urines foncées : appelez le jour même."),
        ("bili" | "bilil", true) => t("Bilirubine", &["Elle monte souvent quand on est à jeun, fatigué ou malade, sans gravité.", "Ne sautez pas de repas et reposez-vous."],
            "Peau ou yeux jaunes, urines foncées, fièvre ou mal au ventre : appelez le jour même."),
        ("bilic" | "alp" | "ldh", true) => t("Foie et bile", &["Faites une pause d'alcool jusqu'au prochain contrôle.", "Notez vos médicaments, plantes et compléments, et montrez-lui la liste."],
            "Peau ou yeux jaunes, urines foncées, fièvre ou mal au ventre : appelez le jour même."),
        ("lipase", true) => t("Pancréas", &["Ne buvez pas d'alcool en attendant son avis.", "Prenez des repas légers et peu gras."],
            "Forte douleur au ventre, surtout si elle va dans le dos, ou vomissements : appelez le 15."),
        ("albumin" | "protein", false) => t("Protéines du sang", &["Mangez une source de protéines à chaque repas : œufs, poisson, viande, laitages ou légumes secs.", "Pesez-vous chaque semaine, toujours au même moment."],
            "Dites-lui si vous avez perdu du poids ou de l'appétit, ou si vos chevilles gonflent."),
        ("albumin" | "protein" | "na", true) => t("Manque d'eau", &[BOIRE, "Buvez davantage quand il fait chaud, en cas de fièvre ou de sport."],
            "Grande soif, fatigue ou confusion : appelez le jour même."),
        ("na", false) => t("Sodium", &["Ne buvez pas beaucoup plus que votre soif.", "Ne supprimez pas le sel et n'en rajoutez pas sans son avis.", PAS_SEUL],
            "Maux de tête, nausées ou confusion : appelez le 15."),
        ("k", true) => t("Potassium", &["N'utilisez pas de sel de régime : il est fait de potassium.", "Limitez en attendant bananes, fruits secs, chocolat et pommes de terre.", PAS_SEUL],
            "Le prélèvement est souvent en cause : demandez s'il faut le refaire vite. Palpitations ou grande faiblesse : appelez le 15."),
        ("k" | "mg", false) => t("Potassium et magnésium", &["Mangez des légumes, des légumes secs, des bananes et des fruits à coque.", "N'utilisez pas de laxatifs sans avis médical.", PAS_SEUL],
            "Dites-lui si vous avez eu des vomissements ou de la diarrhée. Palpitations ou grande faiblesse : appelez le 15."),
        ("tsh" | "ft4" | "ft3", _) => t("Thyroïde", &[
            "Si vous avez un traitement, prenez-le chaque jour à la même heure, à jeun, et notez les oublis.",
            "Dites au laboratoire si vous prenez de la biotine (vitamine B8, cheveux et ongles) : elle fausse ce résultat.",
            "Évitez les compléments à base d'algues ou d'iode."],
            "Le mode de vie ne règle pas la thyroïde : c'est lui qui décide. Dites-lui si vous êtes fatigué, si votre poids change ou si votre cœur bat vite."),
        ("psa", true) => t("Prostate", &["Avant de refaire l'analyse, évitez deux jours le vélo et les rapports sexuels : ils la font monter."],
            "Un seul résultat ne suffit pas à conclure. Fièvre ou brûlures en urinant : appelez le jour même."),
        ("cortisol" | "testo" | "pth", _) => t("Hormones", &["Dormez assez et à des heures régulières.", "Notez l'heure de la prise de sang et vos médicaments : ces résultats changent beaucoup dans la journée."],
            "Demandez-lui s'il faut refaire l'analyse, et à quelle heure."),
        ("crp" | "esr" | "fib", true) => t("Inflammation", &["Un rhume, un mal de dents ou une blessure suffisent : notez ce que vous aviez ces jours-là.", "Reposez-vous, et refaites l'analyse une fois guéri si le médecin le demande.", TABAC],
            "Fièvre qui dure, douleur ou grande fatigue : appelez sans attendre."),
        ("inr" | "tp", _) | ("fib", false) => t("Coagulation", &[
            "Si vous prenez un anticoagulant, ne changez pas la dose seul et notez les oublis.",
            "Gardez la même quantité de choux, d'épinards et de salade d'une semaine à l'autre.",
            "Évitez l'aspirine et l'ibuprofène sans avis médical."],
            "Saignement qui ne s'arrête pas, selles noires ou choc à la tête : appelez le 15."),
        ("ddimer", true) => t("D-dimères", &["Ce résultat monte pour beaucoup de raisons (âge, infection, opération) et ne dit rien à lui seul."],
            "Essoufflement, douleur dans la poitrine, ou mollet gonflé et douloureux : appelez le 15 tout de suite."),
        ("ck", true) => t("Muscles", &["Le sport intense le fait beaucoup monter : reposez-vous quelques jours avant de refaire l'analyse.", BOIRE, PAS_SEUL],
            "Dites-lui si vous prenez un médicament contre le cholestérol. Douleurs fortes ou urines foncées : appelez le jour même."),
        ("hdl" | "egfr", true) | ("chol" | "ldl" | "nonhdl" | "apob" | "tg" | "lpa" | "creat" | "urea" | "uric" | "alt" | "ast" | "ggt" | "crp" | "esr" | "insulin" | "hba1c", false) => t("En général sans souci", &["Rien à changer de votre côté : dans ce sens, ce résultat est le plus souvent sans gravité.", PAS_SEUL],
            "Parlez-lui-en si vous avez maigri ou si vous êtes très fatigué."),
        _ => t("À lire avec le reste", &["Ce résultat ne se corrige pas seul : il se lit avec les autres.", "Notez vos médicaments, vos compléments et si vous étiez malade ce jour-là."],
            "Demandez-lui ce qu'il en pense et s'il faut refaire l'analyse."),
    }
}

/// À quel point il faut se presser : 0, 1 ou 2. `v` et les bornes dans l'unité commune de l'analyse. En cas de doute, plus tôt.
fn presse(code: &str, haut: bool, v: Option<f64>, borne: Option<f64>) -> usize {
    let Some(v) = v else { return usize::from(matches!(code, "k" | "na" | "inr" | "ddimer")) };
    // (à partir de, dans les jours qui viennent ; aujourd'hui)
    let n = |a: f64, b: f64| if haut { if v >= b { 2 } else { usize::from(v >= a) } } else if v <= b { 2 } else { usize::from(v <= a) };
    let fois = |a: f64, b: f64| match borne.filter(|x| *x > 0.0) { Some(x) => if v >= b * x { 2 } else { usize::from(v >= a * x) }, None => 0 };
    match (code, haut) {
        ("hb", false) => n(10.0, 8.0), ("hb", true) => n(18.5, 20.0),
        ("wbc", true) => n(15.0, 30.0), ("wbc", false) => n(2.5, 1.0), ("neut", false) => n(1.0, 0.5), ("lymph", true) => n(8.0, 30.0),
        ("plt", false) => n(100.0, 50.0), ("plt", true) => n(600.0, 1000.0),
        ("glucose", true) => n(1.26, 2.5), ("glucose", false) => n(0.6, 0.5), ("hba1c", true) => n(6.5, 10.0),
        ("k", true) => n(0.0, 6.0), ("k", false) => n(9.0, 3.0), ("na", true) => n(0.0, 150.0), ("na", false) => n(999.0, 130.0),
        ("ca" | "cac", true) => n(0.0, 3.0), ("ca" | "cac", false) => n(9.0, 1.9), ("mg", false) => n(0.6, 0.4),
        ("tg", true) => n(5.0, 10.0), ("ldl", true) => n(1.9, f64::INFINITY),
        ("egfr", false) => n(59.0, 15.0), ("creat", true) => fois(1.3, 3.0),
        ("alt" | "ast" | "ggt", true) => fois(3.0, 10.0), ("bili" | "bilic", true) => fois(2.0, 5.0), ("lipase", true) => fois(1.0, 3.0), ("ck", true) => fois(5.0, 20.0),
        ("crp", true) => n(20.0, 100.0), ("tsh", true) => n(10.0, f64::INFINITY), ("tsh", false) => n(0.1, 0.0), ("ferritin", true) => n(1000.0, f64::INFINITY),
        ("inr", true) => n(0.0, 5.0), ("inr" | "tp", false) => 1, ("ddimer" | "psa", true) => 1,
        _ => 0,
    }
}

pub struct Conseil { pub titre: &'static str, pub presse: usize, pub gestes: &'static [&'static str], pub medecin: String }

/// Le conseil pour un résultat hors des valeurs de référence. Toujours une réponse.
/// `reserves` : la ferritine du même jour n'est pas basse.
pub fn resultat(code: &str, haut: bool, v: Option<f64>, borne: Option<f64>, reserves: bool) -> Conseil {
    let (t, p) = (theme(code, haut, reserves), presse(code, haut, v, borne));
    Conseil { titre: t.titre, presse: p, gestes: t.gestes, medecin: format!("{} {}", DELAI[p], t.medecin) }
}

/// Les résultats d'une page qui demandent quelque chose, réunis par sujet : le plus pressé d'abord. `l` : (nom, valeur écrite, trop haut, conseil).
pub fn du_sang(l: &[(String, String, bool, Conseil)]) -> Vec<Value> {
    let mut sujets: Vec<(&Conseil, Vec<String>)> = vec![];
    for (nom, texte, haut, c) in l {
        let pour = format!("{nom} : {}, trop {}", texte.replace(' ', "\u{a0}"), if *haut { "haut" } else { "bas" });
        // Même sujet : une seule carte, avec le délai le plus court
        match sujets.iter_mut().find(|s| s.0.titre == c.titre && s.0.gestes == c.gestes) { Some(s) => { s.1.push(pour); if c.presse > s.0.presse { s.0 = c; } } None => sujets.push((c, vec![pour])) }
    }
    sujets.sort_by_key(|s| std::cmp::Reverse(s.0.presse));
    sujets.iter().map(|(c, pour)| json!({ "titre": c.titre, "constat": pour.join("\n"), "presse": c.presse, "gestes": c.gestes, "medecin": c.medecin })).collect()
}

// ---------- Conseils généraux, d'après les mesures ----------

/// `j` : séries du jour (repas compris) ; `bilan` : ce que `analyse` a déjà calculé.
pub fn sante(v: &Vue, j: &BTreeMap<String, Serie>, bilan: &Value, auj: NaiveDate) -> Value {
    let ecrit = |c: &str, x: f64| crate::mesures::de(c).map(|m| crate::tableau::texte(m, x)).unwrap_or_default();
    let sept = |c: &str| crate::forme::semaine(j, c, auj);
    let moy = |c: &str| sept(c).map(|l| l.iter().sum::<f64>() / l.len() as f64);
    let dernier = |c: &str, n: u64| j.get(c).and_then(|s| s.range(auj - Days::new(n)..=auj).next_back()).map(|x| (*x.0, *x.1));
    let mut out: Vec<(usize, Value)> = vec![];
    let mut bien: Vec<String> = vec![];
    // presse : 0 habitude à changer, 1 médecin dans les jours qui viennent, 2 aujourd'hui
    let mut dis = |cle: &str, titre: &str, constat: String, presse: usize, gestes: &[&str], medecin: &str| out.push((presse, json!({ "cle": cle, "titre": titre, "constat": constat, "presse": presse, "gestes": gestes, "medecin": medecin })));

    // Cœur
    if let (Some((d, h)), Some((d2, b))) = (dernier("systolic", 30), dernier("diastolic", 30)) && d == d2 {
        let (h, b) = (h.round(), b.round());
        if h >= 180.0 || b >= 110.0 {
            dis("coeur", "Votre tension est très élevée", format!("Dernière mesure : {h}/{b}. À la maison, elle devrait rester sous 135/85."), 2, &["Restez assis cinq minutes, au calme, puis reprenez-la.", PAS_SEUL],
                "Si elle reste aussi haute, appelez votre médecin aujourd'hui. Avec un mal de tête violent, une douleur dans la poitrine, un trouble de la vue ou de la parole : appelez le 15 tout de suite.");
        } else if h >= 135.0 || b >= 85.0 {
            dis("coeur", "Faire baisser votre tension", format!("Dernière mesure : {h}/{b}. À la maison, elle devrait rester sous 135/85."), 1, &[
                "Mesurez-la 3 jours de suite, 3 fois le matin et 3 fois le soir, assis au calme depuis 5 minutes : une seule mesure ne suffit pas.",
                "Salez moins : au plus 5 g par jour. Le pain, la charcuterie, le fromage et les plats tout prêts en apportent le plus.", MARCHE, ALCOOL],
                "Montrez ces mesures à votre médecin dans les jours qui viennent.");
        } else { bien.push(format!("Votre dernière tension est normale : {h}/{b}.")); }
    }
    let somme30 = |c: &str| j.get(c).map(|s| s.range(auj - Days::new(30)..=auj).map(|x| *x.1).sum::<f64>()).unwrap_or(0.0);
    if somme30("ecg_afib") > 0.0 || somme30("alert_irregular") > 0.0 {
        dis("coeur", "Montrer votre rythme cardiaque", "Votre montre a signalé un rythme irrégulier ces 30 derniers jours.".into(), 1, &["Refaites un électrocardiogramme avec la montre si vous sentez votre cœur battre de travers.", "Exportez-le depuis l'app Santé pour le montrer."],
            "Prenez rendez-vous dans les jours qui viennent. Malaise, douleur dans la poitrine ou essoufflement : appelez le 15.");
    }
    if let Some(x) = moy("hr_resting").map(f64::round) && x >= 100.0 {
        dis("coeur", "Votre pouls au repos est rapide", format!("{} en moyenne sur 7 jours. Au repos, il reste d'habitude sous 100.", ecrit("hr_resting", x)), 1, &["Réduisez le café, les boissons énergisantes, l'alcool et le tabac.", "Dormez assez et buvez de l'eau régulièrement."], "Prenez rendez-vous dans les jours qui viennent. Malaise ou douleur dans la poitrine : appelez le 15.");
    }

    // Sommeil
    let nuit = moy("sleep_total").map(f64::round);
    let irregulier = bilan["sommeil"]["facteurs"].as_array().into_iter().flatten().find(|f| f["nom"] == "Heure du coucher" && f["effet"] == -1).and_then(|f| f["texte"].as_str()).map(|t| t.trim_start_matches("± ").to_string());
    if let Some(x) = nuit && x < 420.0 {
        dis("sommeil", "Dormir plus longtemps", format!("{} par nuit en moyenne cette semaine, pour au moins 7 h conseillées.{}", ecrit("sleep_total", x), if irregulier.is_some() { " Vos heures de coucher changent aussi beaucoup." } else { "" }), 0, &[
            "Avancez votre coucher de 15 minutes tous les deux ou trois jours, et levez-vous à heure fixe, même le week-end.",
            "Pas de café, de thé ni de soda après 14 heures.", "Laissez les écrans une heure avant de dormir, hors de la chambre.",
            "Gardez la chambre sombre, calme et fraîche : 18 à 20 °C.", "Sortez à la lumière du jour le matin."],
            "Si vous dormez mal depuis plus de trois mois, ou si vous vous endormez dans la journée, parlez-en à votre médecin.");
    } else if let Some(i) = irregulier {
        dis("sommeil", "Vous coucher à des heures plus régulières", format!("Votre heure de coucher varie d'environ {i} d'une nuit à l'autre."), 0, &["Levez-vous à la même heure tous les jours, même le week-end : le coucher suivra.", "Préparez la nuit de la même façon chaque soir : lumière douce, pas d'écran la dernière heure.", "Une sieste ? Vingt minutes au plus, en début d'après-midi."], "");
    } else if let Some(x) = nuit { bien.push(format!("Vous dormez assez : {} par nuit.", ecrit("sleep_total", x))); }
    if let Some(s) = j.get("ahi") {
        let l: Vec<f64> = s.range(auj - Days::new(14)..=auj).map(|x| *x.1).collect();
        let x = (l.iter().sum::<f64>() / l.len().max(1) as f64).round();
        if l.len() >= 3 && x >= 15.0 {
            dis("sommeil", "Parler de votre respiration la nuit", format!("{} pauses de la respiration par heure en moyenne ces deux dernières semaines.", entrepot::stats::num(x.round(), 0)), 1, &["Dormez sur le côté plutôt que sur le dos.", "Évitez l'alcool le soir.", "Si vous avez du poids à perdre, en perdre un peu aide souvent."], "Montrez ces mesures à votre médecin : un examen du sommeil dira s'il faut un traitement. En cas de somnolence, ne conduisez pas.");
        }
    }

    // Bouger
    let actif = sept("active_min").map(|l| l.iter().sum::<f64>().round());
    let pas = moy("steps");
    if let Some(n) = actif && n < 150.0 {
        dis("activite", "Bouger un peu plus", format!("{n} minutes actives en 7 jours, pour au moins 150 conseillées."), 0, &[
            "Ajoutez 10 minutes de marche rapide après un repas, puis deux fois par jour.", "Prenez les escaliers et descendez un arrêt plus tôt.",
            "Assis longtemps ? Levez-vous et marchez un peu, au moins toutes les deux heures.", "Deux fois par semaine, faites travailler vos muscles : se lever d'une chaise, pompes contre un mur, porter des charges légères."],
            "Douleur dans la poitrine ou essoufflement inhabituel à l'effort : arrêtez et appelez le 15. Si vous reprenez après une longue pause ou avec une maladie du cœur, demandez d'abord son avis à votre médecin.");
    } else if actif.is_none() && let Some(p) = pas && p < 5000.0 {
        dis("activite", "Marcher un peu plus", format!("{} pas par jour en moyenne cette semaine.", ecrit("steps", p)), 0, &["Ajoutez 1 000 pas par jour, soit environ 10 minutes, puis recommencez la semaine suivante.", "Prenez les escaliers et descendez un arrêt plus tôt.", "Levez-vous et marchez un peu, au moins toutes les deux heures."], "");
    } else if let Some(n) = actif { bien.push(format!("Vous bougez assez : {n} minutes actives en 7 jours, pour 150 conseillées.")); }
    if bilan["charge"]["teinte"] == 0 {
        dis("activite", "Lever un peu le pied", "Nettement plus de sport que d'habitude ces 7 derniers jours.".into(), 0, &["Prévoyez un ou deux jours de repos, ou une sortie très facile.", "Augmentez petit à petit d'une semaine à l'autre.", "Dormez assez : c'est là que les muscles se réparent."], "Une douleur qui dure plus de quelques jours mérite un avis médical.");
    }

    // Manger et boire
    let energie = moy("energy_in").filter(|x| *x >= 800.0);
    if energie.is_some() {
        if let Some(x) = moy("fiber").map(f64::round) { if x < 25.0 {
            dis("nutrition", "Manger plus de fibres", format!("{} par jour en moyenne, pour au moins 25 g conseillés.", ecrit("fiber", x)), 0, &["Des légumes secs deux fois par semaine : lentilles, pois chiches, haricots.", "Du pain complet et des pâtes complètes à la place des blancs.", "Cinq fruits et légumes par jour, et une petite poignée de noix ou d'amandes sans sel.", "Augmentez doucement, en buvant assez, pour éviter les ballonnements."], "");
        } else { bien.push(format!("Vous mangez assez de fibres : {} par jour.", ecrit("fiber", x))); } }
        if let Some(x) = moy("sugar").map(f64::round) && x > 100.0 {
            dis("nutrition", "Réduire le sucre", format!("{} de sucres par jour en moyenne, pour 100 g au plus conseillés.", ecrit("sugar", x)), 0, &["Commencez par les boissons : de l'eau à la place des sodas et des jus.", "Un fruit plutôt qu'un dessert sucré.", "Regardez les étiquettes : céréales du matin, yaourts aux fruits et sauces en cachent beaucoup."], "");
        }
        if let (Some(s), Some(e)) = (moy("saturated_fat"), energie) && (s * 900.0 / e).round() > 12.0 {
            dis("nutrition", "Choisir de meilleures graisses", format!("{} de graisses saturées par jour en moyenne, soit {} % de ce que vous mangez, pour 12 % au plus conseillés.", ecrit("saturated_fat", s), (s * 900.0 / e).round()), 0, &[REPAS_COEUR, "Du fromage une fois par jour au plus.", "Cuisinez plutôt que d'acheter des plats tout prêts."], "");
        }
        if let Some(p) = bilan["energie"]["proteinesKg"].as_f64().map(|p| (p * 10.0).round() / 10.0) && p < 0.8 {
            dis("nutrition", "Manger assez de protéines", format!("{} g par kilo de poids et par jour, pour 0,8 g conseillé.", entrepot::stats::num(p, 1)), 0, &["Une source de protéines à chaque repas : œufs, poisson, viande, laitages ou légumes secs.", "Lentilles et riz, ou pois chiches et semoule, se complètent bien."], "Avec une maladie des reins, demandez d'abord son avis à votre médecin.");
        }
    }
    // 5 g de sel : 2 g de sodium
    if let Some(x) = moy("sodium").map(|x| (x * 2.5 / 100.0).round() / 10.0) && x > 5.0 {
        dis("nutrition", "Saler moins", format!("Environ {} g de sel par jour en moyenne, pour 5 g au plus conseillés.", entrepot::stats::num(x, 1)), 0, &["Goûtez avant de saler, et remplacez le sel par des herbes, des épices ou du citron.", "Moins de charcuterie, de plats tout prêts, de soupes en brique et de biscuits apéritifs.", "Comparez les étiquettes : plus de 1,5 g de sel pour 100 g, c'est beaucoup."], "");
    }
    if let Some(s) = j.get("alcohol") {
        let l: Vec<f64> = s.range(auj - Days::new(7)..auj).map(|x| *x.1).collect();
        let (n, max) = (l.iter().sum::<f64>().round(), l.iter().copied().fold(0.0, f64::max).round());
        if n > 10.0 || max > 2.0 {
            dis("nutrition", "Boire moins d'alcool", format!("{n} verres en 7 jours, jusqu'à {max} le même jour. Au plus 10 par semaine et 2 par jour, avec des jours sans."), 0, &["Choisissez à l'avance vos jours sans alcool.", "Alternez avec un grand verre d'eau.", "Pas d'alcool du tout pendant une grossesse ou avant de conduire."], "Du mal à réduire, ou des tremblements quand vous arrêtez ? N'arrêtez pas d'un coup : parlez-en à votre médecin, ou appelez Alcool Info Service au 0 980 980 930.");
        }
    }
    if let Some(x) = moy("caffeine").map(f64::round) && x > 400.0 {
        dis("nutrition", "Boire moins de café", format!("{} de caféine par jour en moyenne, pour 400 mg au plus conseillés.", ecrit("caffeine", x)), 0, &["Retirez une tasse tous les trois ou quatre jours pour éviter les maux de tête.", "Passez au décaféiné après 14 heures."], "Enceinte, la limite est de 200 mg par jour.");
    }

    // Poids
    let perte = bilan["energie"]["poidsSemaine"].as_f64().map(|p| (p * 10.0).round() / 10.0).filter(|p| *p < -1.0);
    // Repères d'adulte ; dès 70 ans, le poids suffisant commence plus haut et un léger surpoids n'est pas à corriger
    let age = v.naissance.and_then(|n| crate::forme::age(n, auj)).unwrap_or(40);
    let senior = age >= 70;
    if age >= 18 && let Some(x) = crate::forme::imc(v, j, auj) {
        let dit = entrepot::stats::num(x, 1);
        if x < crate::forme::plancher(age) {
            dis("corps", "Retrouver un poids suffisant", format!("Indice de masse corporelle : {dit}. {}", if senior { "Au moins 22 à partir de 70 ans." } else { "Entre 18,5 et 25 chez un adulte." }), 1, &["Ne sautez pas de repas et ajoutez une collation : fruits à coque, laitage, tartine.", "Enrichissez vos plats : huile d'olive, œuf, fromage."], "Prenez rendez-vous dans les jours qui viennent, surtout si vous avez maigri sans le vouloir.");
        } else if x >= 30.0 && senior {
            dis("corps", "Parler de votre poids à votre médecin", format!("Indice de masse corporelle : {dit}."), 0, &["Ne commencez pas de régime seul : après 70 ans, on perd aussi du muscle.", "Bougez chaque jour et mangez des protéines à chaque repas."], "À voir au prochain rendez-vous.");
        } else if x >= 25.0 && !senior {
            dis("corps", if x >= 30.0 { "Perdre un peu de poids, avec de l'aide" } else { "Perdre un peu de poids" }, format!("Indice de masse corporelle : {dit}. Entre 18,5 et 25 chez un adulte ; il compte aussi les muscles, donc un sportif peut dépasser sans souci."), 0, &[
                "Visez 5 à 10 % de poids en moins en six mois, pas plus vite : c'est déjà très utile.", "De l'eau à la place des boissons sucrées et de l'alcool.", "La moitié de l'assiette en légumes ; mangez lentement, sans écran.", "Bougez chaque jour et dormez assez : le manque de sommeil donne faim.", "Évitez les régimes stricts : le poids revient presque toujours."],
                if x >= 30.0 { "Votre médecin peut vous accompagner et chercher ce qui freine : parlez-lui-en au prochain rendez-vous." } else { "" });
        } else if perte.is_none() { bien.push(format!("Votre poids est dans la zone conseillée (indice de masse corporelle : {dit}).")); }
    }
    if let Some(p) = perte {
        dis("corps", "Vous maigrissez vite", format!("Environ {} kg de moins par semaine ces quatre dernières semaines.", entrepot::stats::num(-p, 1)), 1, &["Ne sautez pas de repas et mangez des protéines à chaque repas.", "Si c'est voulu, ralentissez : un demi-kilo par semaine suffit."], "Si vous ne cherchez pas à maigrir, prenez rendez-vous dans les jours qui viennent.");
    }
    if let Some(x) = moy("headphone_noise").map(f64::round) && x >= 80.0 {
        dis("bienetre", "Baisser le volume du casque", format!("{} en moyenne cette semaine.", ecrit("headphone_noise", x)), 0, &["Réglez le volume à 60 % au plus.", "Faites une pause de 10 minutes toutes les heures.", "Activez la limite de volume de l'iPhone : Réglages › Sons et vibrations › Sécurité du casque."], "Sifflements ou baisse d'audition qui durent plus d'un jour : consultez sans attendre.");
    }
    out.sort_by_key(|x| std::cmp::Reverse(x.0));
    json!({ "liste": out.into_iter().map(|x| x.1).collect::<Vec<_>>(), "bien": bien, "rien": v.jours.is_empty(), "bases": BASES })
}

/// Valables pour presque tout adulte, même sans aucune mesure.
const BASES: [&str; 8] = [
    "Bouger au moins 30 minutes par jour, et travailler ses muscles deux fois par semaine.",
    "Se lever et marcher un peu au moins toutes les deux heures.",
    "Dormir au moins 7 heures, à des heures régulières.",
    "Manger cinq fruits et légumes par jour, et des légumes secs deux fois par semaine.",
    "Boire de l'eau, et garder les boissons sucrées pour les occasions.",
    "Au plus 5 g de sel par jour, et au plus 2 verres d'alcool par jour, pas tous les jours.",
    "Ne pas fumer : le 39 89 aide gratuitement à arrêter.",
    "Garder ses vaccins, sa tension et ses dépistages à jour avec son médecin.",
];

#[cfg(test)]
mod tests {
    use super::*;

    fn jour() -> NaiveDate { NaiveDate::from_ymd_opt(2026, 12, 30).unwrap() }
    fn conseils(l: &[(&str, f64)]) -> Value {
        let mut d = crate::sante::Donnees::default();
        for (c, x) in l { d.iphone.jours.insert((*c).into(), (0..40u64).map(|i| (jour() - Days::new(i), *x)).collect()); }
        crate::analyse::bilan(&d.vue(), None, jour())["conseils"].clone()
    }
    fn titres(v: &Value) -> Vec<String> { v["liste"].as_array().unwrap().iter().map(|x| x["titre"].as_str().unwrap().to_string()).collect() }

    #[test]
    fn chaque_resultat_a_son_conseil() {
        for a in crate::sang::TOUTES.iter().map(|a| a.code).chain(["inconnue"]) { for haut in [true, false] {
            let c = resultat(a, haut, Some(1.0), Some(1.0), false);
            assert!(!c.titre.is_empty() && !c.gestes.is_empty() && c.gestes.len() <= 5 && c.medecin.ends_with('.'), "{a}");
            for g in c.gestes { assert!(g.ends_with('.') && g.chars().next().unwrap().is_uppercase(), "{a} : {g}"); }
        } }
        // Une cause connue écrite dans le catalogue : le conseil ne peut pas être « sans souci » si elle parle d'un organe
        for (c, h) in [("alt", true), ("egfr", false), ("hb", false), ("k", true), ("glucose", true), ("ldl", true), ("vitd", false), ("tsh", false), ("plt", false)] {
            let t = resultat(c, h, None, None, false).titre;
            assert!(!t.contains("sans souci") && !t.contains("avec le reste"), "{c}");
        }
    }

    #[test]
    fn pas_de_fer_quand_il_ne_manque_pas() {
        for c in ["hb", "mcv", "iron"] { assert!(resultat(c, false, None, None, false).gestes[0].contains("riches en fer") && !resultat(c, false, None, None, true).gestes[0].contains("fer"), "{c}"); }
    }

    #[test]
    fn conseil_jamais_contredit_par_son_chiffre() {
        // Juste sous ou juste sur le repère : ce qui s'affiche arrondi ne doit pas égaler le repère
        let c = conseils(&[("sleep_total", 419.7), ("energy_in", 2000.0), ("fiber", 24.8), ("sugar", 100.3), ("sodium", 2010.0), ("caffeine", 400.4), ("bmi", 24.97), ("hr_resting", 99.4)]);
        assert_eq!(titres(&c), ["Perdre un peu de poids"], "{c}");
    }

    #[test]
    fn delai_selon_le_resultat() {
        let p = |c: &str, h: bool, v: f64, b: f64| resultat(c, h, Some(v), Some(b), false).presse;
        assert_eq!([p("k", true, 5.3, 5.0), p("k", true, 6.4, 5.0), p("k", false, 3.3, 3.5), p("k", false, 2.8, 3.5)], [1, 2, 1, 2]);
        assert_eq!([p("hb", false, 11.9, 12.0), p("hb", false, 9.5, 12.0), p("hb", false, 7.5, 12.0)], [0, 1, 2]);
        assert_eq!([p("alt", true, 62.0, 45.0), p("alt", true, 150.0, 45.0), p("alt", true, 900.0, 45.0)], [0, 1, 2]);
        assert_eq!([p("glucose", true, 1.12, 1.1), p("glucose", true, 1.3, 1.1), p("glucose", true, 3.0, 1.1)], [0, 1, 2]);
        assert_eq!([p("na", false, 134.0, 136.0), p("na", false, 128.0, 136.0), p("na", true, 146.0, 145.0), p("na", true, 152.0, 145.0)], [1, 2, 1, 2]);
        assert_eq!([p("egfr", false, 70.0, 90.0), p("egfr", false, 52.0, 60.0), p("egfr", false, 12.0, 60.0)], [0, 1, 2]);
        assert_eq!([p("plt", false, 140.0, 150.0), p("plt", false, 90.0, 150.0), p("plt", false, 40.0, 150.0)], [0, 1, 2]);
        assert_eq!([p("ca", false, 2.1, 2.2), p("ca", false, 1.8, 2.2), p("ca", true, 2.7, 2.6), p("ca", true, 3.1, 2.6)], [1, 2, 1, 2]);
        // Plus loin des bornes n'est jamais moins pressé
        for a in crate::sang::TOUTES { for h in [true, false] {
            let l: Vec<usize> = (1..400).map(|i| if h { 0.05 * i as f64 * a.possible.1 / 20.0 } else { a.possible.1 / i as f64 }).map(|v| resultat(a.code, h, Some(v), Some(1.0), false).presse).collect();
            assert!(l.windows(2).all(|w| w[0] <= w[1]), "{} {h}", a.code);
        } }
    }

    #[test]
    fn conseils_selon_les_mesures() {
        let c = conseils(&[("sleep_total", 360.0), ("active_min", 10.0), ("systolic", 142.0), ("diastolic", 80.0), ("energy_in", 2000.0), ("fiber", 12.0), ("sodium", 3200.0), ("alcohol", 3.0), ("bmi", 27.0)]);
        assert_eq!(titres(&c), ["Faire baisser votre tension", "Dormir plus longtemps", "Bouger un peu plus", "Manger plus de fibres", "Saler moins", "Boire moins d'alcool", "Perdre un peu de poids"]);
        assert!(c["liste"][0]["constat"].as_str().unwrap().contains("142/80") && c["liste"][2]["constat"].as_str().unwrap().starts_with("70 minutes") && c["liste"][4]["constat"].as_str().unwrap().contains("8,0 g") && c["liste"][5]["constat"].as_str().unwrap().starts_with("21 verres"), "{c}");
        let c = conseils(&[("sleep_total", 460.0), ("active_min", 40.0), ("systolic", 121.0), ("diastolic", 76.0), ("energy_in", 2000.0), ("fiber", 31.0), ("bmi", 22.0)]);
        assert!(titres(&c).is_empty() && c["bien"].as_array().unwrap().len() == 5, "{c}");
        assert_eq!(conseils(&[("systolic", 185.0), ("diastolic", 100.0)])["liste"][0]["presse"], 2);
        // Aucune mesure : rien d'inventé, les repères restent
        let c = conseils(&[]);
        assert!(titres(&c).is_empty() && c["bien"].as_array().unwrap().is_empty() && c["bases"].as_array().unwrap().len() == 8);
    }
}
