//! Moteur de Moni-vie pour iPhone. Les calculs sont ceux de DomoTech-Swift, copiés par `reprend.py` ; ici, seulement
//! l'interface avec Swift : trois fonctions C (JSON → JSON). Rien ici ne touche au réseau.

pub mod analyse;
pub mod bienetre;
pub mod conseils;
pub mod export;
pub mod forme;
pub mod ia;
pub mod medicaments;
pub mod mesures;
pub mod muscu;
pub mod repas;
pub mod sang;
pub mod sante;
pub mod sport;
pub mod tableau;
pub mod traitement;
pub mod vie;

use anyhow::{anyhow, bail, Context, Result};
use base64::Engine;
use entrepot::stats::Period;
use sante::{Coffre, Donnees, Vue};
use serde_json::{json, Value};
use std::ffi::{c_char, CStr, CString};
use std::path::Path;
use std::sync::{Arc, Mutex, MutexGuard, RwLock, RwLockReadGuard, RwLockWriteGuard};

static COFFRE: RwLock<Option<Coffre>> = RwLock::new(None);
static ANALYSE: Mutex<Option<(chrono::NaiveDate, Arc<Vue>, Value)>> = Mutex::new(None);

// Une erreur interne pendant un calcul ne doit pas condamner les suivants
fn lit_coffre() -> RwLockReadGuard<'static, Option<Coffre>> { COFFRE.read().unwrap_or_else(|e| e.into_inner()) }
fn ecrit_coffre() -> RwLockWriteGuard<'static, Option<Coffre>> { COFFRE.write().unwrap_or_else(|e| e.into_inner()) }
fn garde_analyse() -> MutexGuard<'static, Option<(chrono::NaiveDate, Arc<Vue>, Value)>> { ANALYSE.lock().unwrap_or_else(|e| e.into_inner()) }

fn lit<T>(f: impl FnOnce(&Coffre) -> T) -> Result<T> { lit_coffre().as_ref().map(f).context("données fermées") }

/// Change les données et les enregistre. Rien n'est changé en mémoire si l'enregistrement échoue.
fn change<T>(f: impl FnOnce(&mut Donnees) -> Result<T>) -> Result<T> {
    let mut g = ecrit_coffre();
    let c = g.as_mut().context("données fermées")?;
    let avant = c.donnees.clone();
    let r = f(&mut c.donnees).and_then(|r| { c.garde()?; Ok(r) });
    if r.is_err() { c.donnees = avant; }
    r
}

/// Ouvre le coffre (dossier privé de l'appli, clé gardée par Swift dans le trousseau). Un fichier que cette clé n'ouvre pas est mis de
/// côté : la santé se relit dans Santé, et les prises de sang dans leurs documents.
fn ouvre(dossier: &str, cle: &str) -> Result<Value> {
    let cle: sante::Cle = base64::engine::general_purpose::STANDARD.decode(cle)?.try_into().map_err(|_| anyhow!("clé abîmée"))?;
    let d = Path::new(dossier);
    let f = d.join("sante.dat");
    // Fichier illisible parce que l'iPhone est verrouillé : on ne touche à rien
    if f.exists() { std::fs::read(&f).context("données illisibles pour l'instant")?; }
    let (c, perdu) = match Coffre::avec(d.to_path_buf(), cle) {
        Ok(c) => (c, false),
        Err(_) if f.exists() => { std::fs::rename(&f, d.join("sante.illisible"))?; (Coffre::avec(d.to_path_buf(), cle)?, true) }
        Err(e) => return Err(e),
    };
    // Les traitements n'existent qu'ici : leur fichier est à part
    let traitements = traitement::ouvre(d, cle)?;
    *ecrit_coffre() = Some(c);
    Ok(json!({ "perdu": perdu, "traitementsPerdus": traitements }))
}

/// Santé vient d'être lue : tout l'historique (`depuis` absent), ou seulement les derniers jours.
fn recoit(xml: &[u8], depuis: Option<&str>) -> Result<Value> {
    let depuis = depuis.map(|d| d.parse::<chrono::NaiveDate>()).transpose()?;
    let lu = export::lit_xml(xml)?;
    change(|d| { d.recoit(lu, depuis); d.recu = Some(chrono::Local::now().timestamp_millis()); Ok(()) })?;
    etat()
}

fn etat() -> Result<Value> {
    lit(|c| { let v = c.vue(); json!({ "vide": c.donnees.sans_mesures(), "recu": c.donnees.recu, "jours": v.jours.values().map(|s| s.len()).max().unwrap_or(0), "seances": v.seances.len(), "repas": repas::connus(&v), "prises": c.donnees.prises.len() }) })
}

fn appel(texte: &str) -> Result<Value> {
    let a: Value = serde_json::from_str(texte)?;
    let jour = |k: &str| a[k].as_str().and_then(|d| d.parse::<chrono::NaiveDate>().ok());
    let t = |k: &str| a[k].as_str().unwrap_or("");
    let auj = tableau::aujourdhui();
    let vue = || lit(|c| c.vue());
    let prises = || lit(|c| c.donnees.prises.clone());
    let periode = |d: Period| a["periode"].as_str().and_then(Period::from_id).unwrap_or(d);
    Ok(match t("m") {
        "ouvre" => ouvre(t("dossier"), t("cle"))?,
        "etat" => etat()?,
        // Décalage horaire vu par les calculs : l'appli le compare à celui de l'iPhone
        "fuseau" => json!(chrono::Local::now().offset().local_minus_utc()),
        // ---------- Santé ----------
        "sante.mesures" => { let v = vue()?; json!({ "mesures": tableau::mesures(&v, auj), "anneaux": tableau::anneaux(&v, jour("date").unwrap_or(auj)), "nuit": tableau::nuit_recente(&v, auj) }) }
        "sante.courbe" => {
            let c: Vec<String> = a["cles"].as_array().map(|l| l.iter().filter_map(|x| x.as_str().map(str::to_string)).collect()).unwrap_or_default();
            tableau::courbe(&*vue()?, &c, a["periode"].as_str().unwrap_or("semaine"), jour("date").unwrap_or(auj).min(auj), auj)
        }
        "sante.nuit" => tableau::nuit(&*vue()?, jour("date")),
        "sante.tendances" => { let v = vue()?; json!({ "tendances": tableau::tendances(&v, auj), "signes": tableau::signes(&v, auj) }) }
        "analyse" => {
            let v = vue()?;
            // Toutes les séries sont relues : gardé tant que rien n'a changé
            let mut g = garde_analyse();
            if g.as_ref().is_none_or(|x| x.0 != auj || !Arc::ptr_eq(&x.1, &v)) { let b = analyse::bilan(&v, None, auj); *g = Some((auj, v, b)); }
            g.as_ref().unwrap().2.clone()
        }
        "repas.sante" => repas::bilan(&*vue()?, periode(Period::Week), jour("date").unwrap_or(auj).min(auj), auj),
        "sport.bilan" => sport::bilan(&*vue()?, periode(Period::Month), jour("date").unwrap_or(auj).min(auj), a["sport"].as_str()),
        "sport.records" => sport::records(&*vue()?),
        // Efface ce que cette appli a calculé et gardé ; Santé et les documents ne sont pas touchés
        "sante.efface" => change(|d| { *d = Donnees { prises: std::mem::take(&mut d.prises), sang_ignores: std::mem::take(&mut d.sang_ignores), sang_autres: std::mem::take(&mut d.sang_autres), ressentis: std::mem::take(&mut d.ressentis), objectifs_semaine: std::mem::take(&mut d.objectifs_semaine), muscu: std::mem::take(&mut d.muscu), ..Default::default() }; Ok(Value::Null) })?,
        // ---------- Bouger et bien-être ----------
        "bienetre" => { let b = appel(r#"{"m":"analyse"}"#)?; bienetre::page(&*vue()?, &b, auj, bienetre::minute()) }
        "muscu" => muscu::page(&*vue()?, auj),
        "muscu.garde" => change(|d| muscu::garde(d, &a))?,
        "muscu.retire" => change(|d| muscu::retire(d, t("id")))?,
        "ressenti.ajoute" => change(|d| bienetre::ajoute(d, &a, chrono::Local::now().timestamp_millis()))?,
        "ressenti.retire" => change(|d| bienetre::retire(d, t("id")))?,
        "ressenti.efface" => change(|d| { d.ressentis.clear(); Ok(Value::Null) })?,
        // Ajouté à l'envoi vers le Mac seulement
        "ressenti.envoi" => lit(|c| json!(bienetre::envoi(&c.donnees, a["partage"] == true)))?,
        "objectif.choisit" => change(|d| bienetre::choisit(d, &a, auj, chrono::Local::now().timestamp_millis()))?,
        // ---------- Prises de sang ----------
        "sang" => sang::page(&prises()?, jour("date"), jour("avec")),
        "sang.connus" => lit(|c| json!(sang::connus(&c.donnees).collect::<Vec<_>>()))?,
        "sang.lit" => {
            let id = a["id"].as_str().context("id")?;
            let pages: Vec<Vec<sang::lecture::Morceau>> = serde_json::from_value(a["pages"].clone())?;
            let texte = pages.iter().map(|p| sang::lecture::en_lignes(p)).collect::<Vec<_>>().join("\n");
            change(|d| Ok(json!(sang::ajoute(d, id, t("fichier"), &texte, a["image"] == true, auj))))?
        }
        "sang.corrige" => change(|d| { let p = d.prises.iter_mut().find(|p| p.id == t("id")).context("prise de sang introuvable")?; sang::corrige(p, &a, auj)?; Ok(Value::Null) })?,
        "sang.retire" => { let id = a["id"].as_str().context("id")?; change(|d| { d.prises.retain(|p| p.id != id); d.sang_ignores.insert(id.into()); Ok(Value::Null) })? }
        "sang.reprend" => { if lit(|c| c.donnees.sang_ignores.contains(t("id")))? { change(|d| { d.sang_ignores.remove(t("id")); Ok(()) })?; } Value::Null }
        // Relire aussi les documents retirés ou qui n'avaient rien donné
        "sang.relit" => change(|d| { d.sang_ignores.clear(); d.sang_autres.clear(); Ok(Value::Null) })?,
        // ---------- IA de l'iPhone : seulement des faits calculés ici ----------
        "ia.faits" => {
            if a["sujet"] == "sang" { json!(ia::faits_sang(&sang::page(&prises()?, jour("date"), jour("avec")), true)) }
            else { let b = appel(r#"{"m":"analyse"}"#)?; json!(ia::faits(&*vue()?, &b, &prises()?, auj, t("question"), t("avant"))) }
        }
        "ia.limite" => json!(ia::limite(t("question"))),
        "ia.verifie" => json!(ia::inventes(t("texte"), t("faits"))),
        "sante.montre" => tableau::montre(&*vue()?, auj),
        m if m.starts_with("traitement.") => traitement::appel(m, &a, auj)?,
        m if m.starts_with("medicament.") => medicaments::appel(m, &a, auj)?,
        m => bail!("méthode inconnue : {m}"),
    })
}

fn reponse(f: impl FnOnce() -> Result<Value>) -> *mut c_char {
    // Une panique du moteur ne doit pas traverser vers Swift
    let r = std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)).unwrap_or_else(|_| Err(anyhow!("erreur interne du moteur")));
    let t = match r { Ok(v) => json!({ "r": v }), Err(e) => json!({ "erreur": format!("{e:#}") }) };
    CString::new(t.to_string()).unwrap_or_default().into_raw()
}

/// # Safety
/// `texte` : chaîne C valide, en UTF-8.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn mv_appel(texte: *const c_char) -> *mut c_char {
    if texte.is_null() { return reponse(|| bail!("appel vide")); }
    let t = unsafe { CStr::from_ptr(texte) }.to_string_lossy().into_owned();
    reponse(|| appel(&t))
}

/// # Safety
/// `xml` : `taille` octets lisibles ; `depuis` : chaîne C valide, ou NULL.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn mv_sante(xml: *const u8, taille: usize, depuis: *const c_char) -> *mut c_char {
    if xml.is_null() { return reponse(|| bail!("envoi vide")); }
    let x = unsafe { std::slice::from_raw_parts(xml, taille) };
    let d = (!depuis.is_null()).then(|| unsafe { CStr::from_ptr(depuis) }.to_string_lossy().into_owned());
    reponse(|| recoit(x, d.as_deref()))
}

/// # Safety
/// `p` : une réponse du moteur, rendue une seule fois.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn mv_libere(p: *mut c_char) {
    if !p.is_null() { drop(unsafe { CString::from_raw(p) }); }
}

/// Les essais qui ouvrent le coffre commun passent l'un après l'autre.
#[cfg(test)]
static SEUL: Mutex<()> = Mutex::new(());

#[cfg(test)]
mod tests_iphone {
    use super::*;

    /// Tout le chemin de l'iPhone : ouvrir, ranger Santé, lire une prise de sang, comparer ; une clé perdue ne bloque rien.
    #[test]
    fn de_sante_aux_analyses() {
        let _seul = SEUL.lock().unwrap_or_else(|e| e.into_inner());
        let t = tempfile::tempdir().unwrap();
        let cle = |n: u8| base64::engine::general_purpose::STANDARD.encode([n; 32]);
        let demande = |v: Value| appel(&v.to_string()).unwrap();
        let ouvrir = |n: u8| demande(json!({ "m": "ouvre", "dossier": t.path().join("s"), "cle": cle(n) }));
        assert!(appel(r#"{"m":"sante.mesures"}"#).is_err());
        ouvrir(1);
        let auj = tableau::aujourdhui();
        let jour = |i: u64, n: u32| format!(r#"<DayStat type="HKQuantityTypeIdentifierStepCount" date="{}" unit="count" sourceName="Santé" sum="{n}"/>"#, auj - chrono::Days::new(i));
        let xml = |l: &[String]| format!("<?xml version=\"1.0\"?><HealthData>{}</HealthData>", l.join(""));
        assert_eq!(recoit(xml(&(0..40).map(|i| jour(i, 8000)).collect::<Vec<_>>()).as_bytes(), None).unwrap()["jours"], 40);
        // Mise à jour des derniers jours : le reste de l'historique ne bouge pas
        let e = recoit(xml(&[jour(0, 9100)]).as_bytes(), Some(&(auj - chrono::Days::new(1)).to_string())).unwrap();
        assert_eq!(e["jours"], 39);
        assert_eq!(demande(json!({ "m": "sante.mesures" }))["mesures"][0]["texte"], "9\u{202f}100");

        let page = |d: &str, crp: &str| json!([[["Prélèvement du ", 10, 20, 90, 10], [d, 105, 20, 60, 10], ["Hémoglobine", 10, 60, 70, 10], ["14,2", 200, 60, 20, 10], ["g/dL", 230, 60, 20, 10], ["13,0", 300, 60, 20, 10], ["-", 325, 60, 4, 10], ["17,0", 335, 60, 20, 10],
            ["Cholestérol LDL", 10, 80, 90, 10], [crp, 200, 80, 20, 10], ["g/L", 230, 80, 20, 10], ["<", 300, 80, 6, 10], ["1,60", 310, 80, 20, 10]]]);
        for (id, d, v) in [("a", "10/01/2026", "1,90"), ("b", "10/06/2026", "1,40")] { assert_eq!(demande(json!({ "m": "sang.lit", "id": id, "fichier": "x.pdf", "pages": page(d, v), "image": false })), "ajoutee"); }
        let r = demande(json!({ "m": "sang" }));
        assert_eq!((r["date"].as_str(), r["mieux"].as_u64(), r["bilan"]["titre"].as_str()), (Some("2026-06-10"), Some(1), Some("Mieux que la fois d'avant")), "{r}");
        assert!(demande(json!({ "m": "ia.faits", "sujet": "sang" })).as_str().unwrap().contains("LDL"));

        demande(json!({ "m": "sante.efface" }));
        assert_eq!((etat().unwrap()["vide"].as_bool(), etat().unwrap()["prises"].as_u64()), (Some(true), Some(2)));
        ouvrir(1);
        assert_eq!(etat().unwrap()["prises"], 2);
        assert_eq!(ouvrir(2)["perdu"], true);
        assert_eq!(etat().unwrap()["prises"], 0);
        assert!(t.path().join("s/sante.illisible").exists());
    }
}
