// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Mêmes cas que Médifiche (`LabTest.kt`, `LayoutTest.kt`) : comptes rendus inventés, écrits de toutes les façons rencontrées.

use super::{lecture::*, *};

fn j(a: i32, m: u32, d: u32) -> NaiveDate { NaiveDate::from_ymd_opt(a, m, d).unwrap() }
fn lis(t: &str) -> Lu { lit(t, j(2026, 12, 24), false) }
type Attendu = (&'static str, f64, &'static str, Option<f64>, Option<f64>, &'static str);
fn verifie(l: &Lu, attendus: &[Attendu]) {
    for a in attendus {
        let v = l.valeurs.iter().find(|v| v.code == a.0).unwrap_or_else(|| panic!("{} absent de {:?}", a.0, l.valeurs));
        assert_eq!((v.code.as_str(), v.valeur, v.unite.as_str(), v.bas, v.haut, v.op.as_str()), *a);
    }
}

#[test]
fn tableau_courant() {
    let r = lis(r#"BIOGROUP - Laboratoire de biologie médicale des Alpes
Mme DUPONT Camille        Née le 14/05/1988 (37 ans)
Prélevé le 12/03/2026 à 08h15     Edité le 13/03/2026
Prescrit par Dr MARTIN
HEMATOLOGIE
	Résultats	Valeurs de référence	Antériorités
				10/03/2025
Hématies	4,85 T/L	4,28 à 5,79	4,90
Hémoglobine	14,6 g/dL	13,4 à 16,7	14,9
Hématocrite	43,2 %	39,2 à 48,6	44,0
V.G.M.	89,1 fL	78,0 à 98,0	89,8
T.C.M.H.	30,1 pg	26,0 à 34,0
C.C.M.H.	33,8 g/dL	31,0 à 36,5
Leucocytes	6,45 G/L	4,05 à 11,00	7,12
Polynucléaires neutrophiles	56,3 %	3,63 G/L	1,80 à 7,50	4,01
Polynucléaires éosinophiles	2,1 %	0,14 G/L	< 0,60
Basophiles	0,6 %	0,04 G/L	< 0,20
Lymphocytes	33,0 %	2,13 G/L	1,00 à 4,00
Monocytes	8,0 %	0,52 G/L	0,20 à 1,00
Plaquettes	245 000 /mm3	150 000 à 400 000	251 000
BIOCHIMIE
Glycémie à jeun	0,92 g/L	0,74 à 1,06	0,95
	5,11 mmol/L	4,11 à 5,89	5,27
Cholestérol total	2,12 g/L	< 2,00	1,98
Cholestérol HDL	0,55 g/L	> 0,40
Cholestérol LDL calculé	1,34 g/L
LDL < 1,16 g/L si risque cardiovasculaire modéré
Triglycérides	1,15 g/L	< 1,50
Protéine C réactive (CRP)	< 4,0 mg/L	< 5,0
TSH ultrasensible	2,350 mUI/L	0,270 à 4,200"#);
    verifie(&r, &[
        ("rbc", 4.85, "T/L", Some(4.28), Some(5.79), ""),
        ("hb", 14.6, "g/dL", Some(13.4), Some(16.7), ""),
        ("ht", 43.2, "%", Some(39.2), Some(48.6), ""),
        ("mcv", 89.1, "fL", Some(78.0), Some(98.0), ""),
        ("mch", 30.1, "pg", Some(26.0), Some(34.0), ""),
        ("mchc", 33.8, "g/dL", Some(31.0), Some(36.5), ""),
        ("wbc", 6.45, "G/L", Some(4.05), Some(11.0), ""),
        ("neut", 3.63, "G/L", Some(1.8), Some(7.5), ""),
        ("eos", 0.14, "G/L", None, Some(0.6), ""),
        ("baso", 0.04, "G/L", None, Some(0.2), ""),
        ("lymph", 2.13, "G/L", Some(1.0), Some(4.0), ""),
        ("mono", 0.52, "G/L", Some(0.2), Some(1.0), ""),
        ("plt", 245000.0, "/mm3", Some(150000.0), Some(400000.0), ""),
        ("glucose", 0.92, "g/L", Some(0.74), Some(1.06), ""),
        ("chol", 2.12, "g/L", None, Some(2.0), ""),
        ("hdl", 0.55, "g/L", Some(0.4), None, ""),
        ("ldl", 1.34, "g/L", None, None, ""),
        ("tg", 1.15, "g/L", None, Some(1.5), ""),
        ("crp", 4.0, "mg/L", None, Some(5.0), "<"),
        ("tsh", 2.35, "mUI/L", Some(0.27), Some(4.2), ""),
    ]);
    assert_eq!((r.date, r.naissance, r.labo.as_str(), r.valeurs.len()), (Some(j(2026, 3, 12)), Some(j(1988, 5, 14)), "Biogroup", 20));
    assert!(r.valeurs.iter().all(|v| !v.douteuse()));
}

#[test]
fn resultat_sous_le_nom() {
    let r = lis(r#"LABORATOIRE DES TROIS RIVIERES
Date de naissance : 02/09/1950     Sexe : M
Dossier n° 2603150042 du 15 mars 2026
GLYCEMIE A JEUN
(Hexokinase - Roche Cobas 8000)
	1,28 g/L	(0,74-1,06)	1,19
	7,10 mmol/L	(4,11-5,89)
Créatinine (méthode enzymatique) :	104 µmol/L	(59 - 104)	soit 11,8 mg/L	(6,7 - 11,8)
D.F.G. estimé (CKD-EPI 2009) :	62 mL/min/1,73m²	(Supérieur à 60)
Interprétation du DFG : de 60 à 89 mL/min : insuffisance rénale légère
Hémoglobine glyquée (HbA1c)
HPLC
6,9 %	(4,0 - 6,0)
52 mmol/mol
ASAT (TGO) :	24 U/L	(Inf. à 40)
ALAT (TGP) :	31 U/L	(Inf. à 41)
Gamma GT	58 UI/L	10 - 71
Vitamine D (25-OH D2 + D3)	22,4 ng/mL	30,0 - 100,0
Vitamine B12 312 pg/mL 197 - 771
T4 libre	15,2 pmol/L	12,0 à 22,0
Potassium	4,1 mmol/L	3,5 - 5,1
INR	1,02
CA 19-9	12,3 U/mL	< 37,0"#);
    verifie(&r, &[
        ("glucose", 1.28, "g/L", Some(0.74), Some(1.06), ""),
        ("creat", 104.0, "µmol/L", Some(59.0), Some(104.0), ""),
        ("egfr", 62.0, "mL/min", Some(60.0), None, ""),
        ("hba1c", 6.9, "%", Some(4.0), Some(6.0), ""),
        ("ast", 24.0, "UI/L", None, Some(40.0), ""),
        ("alt", 31.0, "UI/L", None, Some(41.0), ""),
        ("ggt", 58.0, "UI/L", Some(10.0), Some(71.0), ""),
        ("vitd", 22.4, "µg/L", Some(30.0), Some(100.0), ""),
        ("b12", 312.0, "ng/L", Some(197.0), Some(771.0), ""),
        ("ft4", 15.2, "pmol/L", Some(12.0), Some(22.0), ""),
        ("k", 4.1, "mmol/L", Some(3.5), Some(5.1), ""),
        ("inr", 1.02, "", None, None, ""),
    ]);
    assert_eq!((r.date, r.labo.as_str(), r.valeurs.len()), (Some(j(2026, 3, 15)), "LABORATOIRE DES TROIS RIVIERES", 13));
    let ca = r.valeurs.iter().find(|v| v.code.starts_with("x:")).unwrap();
    assert_eq!((ca.nom.as_str(), ca.valeur, ca.haut), ("Ca 19-9", 12.3, Some(37.0)));
}

#[test]
fn urines_ecartees() {
    let r = lis(r#"Prélèvement du 03/02/2026
EXAMEN CYTOBACTERIOLOGIQUE DES URINES
Leucocytes	3 000 /mL
Hématies	< 1 000 /mL
BIOCHIMIE URINAIRE
Glucose	0,10 g/L	< 0,15
Créatinine urinaire	8 200 µmol/L	3 000 - 20 000
Microalbuminurie	12 mg/L	< 20
BIOCHIMIE SANGUINE
Glucose	0,99 g/L	0,74 - 1,06"#);
    verifie(&r, &[
        ("glucose", 0.99, "g/L", Some(0.74), Some(1.06), ""),
        ("ualb", 12.0, "mg/L", None, Some(20.0), ""),
    ]);
    assert_eq!(r.valeurs.len(), 2);
}

#[test]
fn unite_dans_sa_colonne() {
    let r = lis(r#"Ferritine	38	15 - 150	ng/mL
Leucocytes	6,2	4,0 - 10,0	10^9/L
Sodium	140	136 - 145	mmol/L"#);
    verifie(&r, &[
        ("ferritin", 38.0, "µg/L", Some(15.0), Some(150.0), ""),
        ("wbc", 6.2, "G/L", Some(4.0), Some(10.0), ""),
        ("na", 140.0, "mmol/L", Some(136.0), Some(145.0), ""),
    ]);
    assert_eq!(r.date, None);
}

#[test]
fn unites() {
    for (brut, voulu) in [
        ("10^9/L", "G/L"),
        ("10⁹/L", "G/L"),
        ("Giga/L", "G/L"),
        ("10³/mm³", "G/L"),
        ("10*12/L", "T/L"),
        ("10^6/mm3", "T/L"),
        ("M/mm3", "T/L"),
        ("Téra/L", "T/L"),
        ("g/100 mL", "g/dL"),
        ("g/100ml", "g/dL"),
        ("ng/mL", "µg/L"),
        ("pg/mL", "ng/L"),
        ("μmol/L", "µmol/L"),
        ("umol/L", "µmol/L"),
        ("µUI/mL", "mUI/L"),
        ("mUI/L", "mUI/L"),
        ("U/L", "UI/L"),
        ("UI/L", "UI/L"),
        ("mL/min/1,73m²", "mL/min"),
        ("mL/min/1.73 m2", "mL/min"),
        ("µ3", "fL"),
        ("fl", "fL"),
        ("g/L", "g/L"),
        ("G/L", "G/L"),
        ("/mm3", "/mm3"),
        ("mEq/L", "mmol/L"),
        ("mmol/mol", "mmol/mol"),
        ("%", "%"),
        ("mm", "mm"),
    ] { assert_eq!(unite_au_debut(brut), Some(brut)); assert_eq!(norme(brut), voulu, "{brut}"); }
    for m in ["selon", "sang", "mmHg", "pgx"] { assert_eq!(unite_au_debut(m), None, "{m}"); }
}

#[test]
fn ecritures_courantes() {
    let cas = [
        ("Leucocytes ..............\t6,45 Giga/L\t(4,00−11,00)\t6,10", "wbc 6,45 G/L [4 à 11]"),
        ("Leucocytes\t6.45\tG/L\t4.00 - 11.00\t6.10", "wbc 6,45 G/L [4 à 11]"),
        ("LEUCOCYTES\t6 450 /mm3\t(4 000 - 10 000)", "wbc 6450 /mm³ [4000 à 10 000]"),
        ("Hématies\t4,52 10^12/L\t3,80-5,90", "rbc 4,52 T/L [3,8 à 5,9]"),
        ("Hématies\t4,52 Tera/L\t(3,80 à 5,90)", "rbc 4,52 T/L [3,8 à 5,9]"),
        ("Hémoglobine\t* 11,2 g/dL\t11,5 à 16,0", "hb 11,2 g/dL [11,5 à 16]"),
        ("Hémoglobine\t11,2 L g/dL\t11,5 - 16,0", "hb 11,2 g/dL [11,5 à 16]"),
        ("Hémoglobine\t11,2 g/100mL\t(11,5 - 16,0)\t12,9", "hb 11,2 g/dL [11,5 à 16]"),
        ("Hémoglobine\t112 g/L\t115 à 160", "hb 112 g/L [115 à 160]"),
        ("V.G.M.\t79,9 fL\t80,0 à 100,0", "mcv 79,9 fL [80 à 100]"),
        ("Volume Globulaire Moyen\t79,9 µ3\t80,0 à 100,0", "mcv 79,9 fL [80 à 100]"),
        ("Plaquettes\t254 000 /mm3\t(150 000 à 400 000)", "plt 254 000 /mm³ [150 000 à 400 000]"),
        ("Plaquettes\t254 10*3/mm3\t150 - 400", "plt 254 G/L [150 à 400]"),
        ("Polynucléaires neutrophiles\t58,3 %\t3,76 Giga/L\t(1,80 à 7,50)", "neut 3,76 G/L [1,8 à 7,5]"),
        ("Polynucléaires Neutrophiles 58,3 % soit 3,76 G/L (1,80 - 7,50)", "neut 3,76 G/L [1,8 à 7,5]"),
        ("Lymphocytes\t30,1 %\t1,94 G/L\t1,00 - 4,00\t2,01", "lymph 1,94 G/L [1 à 4]"),
        ("Glycémie à jeun\t0,92 g/L\t(0,74 - 1,06)\t5,11 mmol/L\t(4,11 - 5,89)", "glucose 0,92 g/L [0,74 à 1,06]"),
        ("Glucose (Hexokinase - Roche Cobas 8000)\t5,11 mmol/L\t4,11 - 5,89", "glucose 5,11 mmol/L [4,11 à 5,89]"),
        ("GLYCEMIE A JEUN : 0,92 g/l   (N : 0,70 à 1,10)", "glucose 0,92 g/L [0,7 à 1,1]"),
        ("Créatinine\t62 µmol/L\t(45 - 84)\tsoit 7,0 mg/L\t(5,1 - 9,5)", "creat 62 µmol/L [45 à 84]"),
        ("Créatininémie\t7,0 mg/L\t5,1 à 9,5", "creat 7 mg/L [5,1 à 9,5]"),
        ("DFG estimé (CKD-EPI 2009)\t95 mL/min/1,73m²\t> 90", "egfr 95 mL/min [plus de 90]"),
        ("Cholestérol total\t2,12 g/L\tInf. à 2,00\t5,47 mmol/L", "chol 2,12 g/L [moins de 2]"),
        ("Cholestérol HDL\t0,56 g/L\tSup à 0,40", "hdl 0,56 g/L [plus de 0,4]"),
        ("Cholestérol LDL calculé (Friedewald)\t1,32 g/L", "ldl 1,32 g/L []"),
        ("LDL-Cholestérol (calculé)\t1,32 g/L\t3,41 mmol/L", "ldl 1,32 g/L []"),
        ("Triglycérides\t0,93 g/L\t< 1,50\t1,06 mmol/L\t< 1,70", "tg 0,93 g/L [moins de 1,5]"),
        ("ASAT (SGOT - TGO)\t22 UI/L\t(Inf. à 35)", "ast 22 UI/L [moins de 35]"),
        ("ALAT (SGPT/TGP) à 37°C\t18 U/L\t< 35", "alt 18 UI/L [moins de 35]"),
        ("Gamma GT\t18 U/L\t5 - 36", "ggt 18 UI/L [5 à 36]"),
        ("Gamma-Glutamyl Transférase\t18 UI/L\t(<38)", "ggt 18 UI/L [moins de 38]"),
        ("Hémoglobine glyquée (HbA1c)\t5,4 %\t(4,0 - 6,0)\t36 mmol/mol\t(20 - 42)", "hba1c 5,4 % [4 à 6]"),
        ("HbA1c\t5,4 %\t4,0 à 6,0", "hba1c 5,4 % [4 à 6]"),
        ("TSH ultra-sensible\t2,10 mUI/L\t0,27 - 4,20", "tsh 2,1 mUI/L [0,27 à 4,2]"),
        ("TSH 3ème génération\t2,10 µUI/mL\t0,27 à 4,20", "tsh 2,1 mUI/L [0,27 à 4,2]"),
        ("T4 libre\t12,3 pmol/L\t12,0 à 22,0", "ft4 12,3 pmol/L [12 à 22]"),
        ("Ferritine\t9 ng/mL\t15 à 150", "ferritin 9 µg/L [15 à 150]"),
        ("FERRITINE\t* 9\tµg/L\t15 - 150\t32", "ferritin 9 µg/L [15 à 150]"),
        ("Protéine C réactive (CRP)\t< 0,6 mg/L\tInférieur à 5,0", "crp < 0,6 mg/L [moins de 5]"),
        ("CRP ultrasensible\t1,2 mg/L\t<5", "crp 1,2 mg/L [moins de 5]"),
        ("25-OH Vitamine D (D2+D3)\t18,4 ng/mL\t30,0 à 100,0", "vitd 18,4 µg/L [30 à 100]"),
        ("Vitamine D (25-Hydroxy D2 + D3)\t46 nmol/L\t75 - 250", "vitd 46 nmol/L [75 à 250]"),
        ("Vitamine B12\t312 pg/mL\t197 à 771", "b12 312 ng/L [197 à 771]"),
        ("Potassium\t4,2 mmol/L\t3,5 - 5,1", "k 4,2 mmol/L [3,5 à 5,1]"),
        ("Sodium\t139 mEq/L\t136-145", "na 139 mmol/L [136 à 145]"),
        ("Urée\t0,28 g/L\t0,17 - 0,49\t4,7 mmol/L\t2,8 - 8,1", "urea 0,28 g/L [0,17 à 0,49]"),
        ("Fer sérique\t6,2 µmol/L\t10,7 à 32,2", "iron 6,2 µmol/L [10,7 à 32,2]"),
        ("Coefficient de saturation de la transferrine\t12 %\t15 à 45", "tsat 12 % [15 à 45]"),
        ("Transferrine\t2,9 g/L\t2,0 - 3,6", "transferrin 2,9 g/L [2 à 3,6]"),
        ("Phosphatases alcalines\t61 UI/L\t35 à 104", "alp 61 UI/L [35 à 104]"),
        ("Bilirubine totale\t8 µmol/L\t< 21", "bili 8 µmol/L [moins de 21]"),
        ("Calcium\t2,35 mmol/L\t2,15 - 2,50", "ca 2,35 mmol/L [2,15 à 2,5]"),
        ("Acide urique\t45 mg/L\t24 - 57\t268 µmol/L\t143 - 339", "uric 45 mg/L [24 à 57]"),
        ("PSA total\t1,20 ng/mL\t< 4,00", "psa 1,2 µg/L [moins de 4]"),
        ("Vitesse de sédimentation 1ère heure\t8 mm\t< 20", "esr 8 mm [moins de 20]"),
        ("INR\t1,02", "inr 1,02 []"),
        ("Taux de prothrombine (TP)\t98 %\t70 - 120", "tp 98 % [70 à 120]"),
        ("Glucose\t0.92\tg/L\t0.70 - 1.10\t0.85", "glucose 0,92 g/L [0,7 à 1,1]"),
        ("Potassium\t4.2 mmol/L\t3.5 – 5.1\t03/11/2025", "k 4,2 mmol/L [3,5 à 5,1]"),
        ("Plaquettes\t254 10^3/µL\t150 à 400", "plt 254 G/L [150 à 400]"),
        ("Ferritine\n(Electrochimiluminescence - Roche)\n9 µg/L\t15 à 150", "ferritin 9 µg/L [15 à 150]"),
        ("TSH\n(Chimiluminescence, Abbott Alinity)\t2,10 mUI/L\t0,35 - 4,94", "tsh 2,1 mUI/L [0,35 à 4,94]"),
        ("Objectif LDL : < 0,70 g/L en cas de risque élevé", ""),
        ("Carence : inférieure à 10 ng/mL ; insuffisance : 10 à 30 ng/mL", ""),
        ("Dossier 25-118834 édité le 03/11/2025 à 08:12 page 1/3", ""),
    ];
    let faux: Vec<String> = cas.iter().filter_map(|(t, voulu)| {
        let lu = lis(&format!("BIOCHIMIE\n{t}")).valeurs.iter().map(|v| format!("{} {} [{}]", v.code, v.texte(), v.bornes())).collect::<Vec<_>>().join(" | ").replace('\u{202f}', " ");
        (lu != *voulu).then(|| format!("{t}\n  voulu {voulu}\n  lu    {lu}"))
    }).collect();
    assert!(faux.is_empty(), "{} sur {}\n{}", faux.len(), cas.len(), faux.join("\n"));
}

#[test]
fn noms_jamais_confondus() {
    let code = |s: &str| cherche(&plat(s)).map(|x| x.0.code);
    for (c, n) in [
        ("ferritin", "Ferritine"),
        ("iron", "Fer sérique"),
        ("crp", "Protéine C réactive"),
        ("protein", "Protéines totales"),
        ("nonhdl", "Cholestérol non-HDL"),
        ("hdl", "HDL-Cholestérol"),
        ("tp", "Taux de prothrombine"),
        ("tsat", "Coefficient de saturation de la transferrine"),
        ("cac", "Calcium corrigé"),
        ("hba1c", "Hémoglobine glyquée"),
        ("hb", "Hémoglobine"),
        ("mpv", "V.P.M."),
        ("egfr", "Clairance de la créatinine"),
        ("uacr", "Rapport albumine/créatinine"),
        ("mcv", "Volume globulaire moyen"),
        ("bilic", "Bilirubine conjuguée"),
    ] { assert_eq!(code(n), Some(c), "{n}"); }
    for n in ["Kinésithérapie", "Commentaire", "Naissance"] { assert_eq!(code(n), None, "{n}"); }
    for a in catalogue::TOUTES { for n in a.noms { assert_eq!(code(n), Some(a.code), "{n}"); } }
}

fn va(code: &str, valeur: f64, unite: &str, bas: Option<f64>, haut: Option<f64>) -> Valeur { Valeur { code: code.into(), nom: code.into(), valeur, unite: unite.into(), bas, haut, ..Default::default() } }
fn sous(v: Valeur) -> Valeur { Valeur { op: "<".into(), ..v } }

#[test]
fn compare_deux_prises() {
    let v = |a: Valeur, b: Valeur| ecart(&a, &b).map(|e| (e.verdict, e.petit));
    let g = "g/L";
    // mmol/L ramenés en g/L
    assert_eq!(v(va("chol", 2.5, g, None, Some(2.0)), va("chol", 5.0, "mmol/L", None, Some(5.17))).unwrap().0, Revenu);
    assert_eq!(v(va("ferritin", 8.0, "µg/L", Some(15.0), Some(150.0)), va("ferritin", 12.0, "µg/L", Some(15.0), Some(150.0))).unwrap().0, Rapproche);
    assert_eq!(v(va("glucose", 0.95, g, Some(0.74), Some(1.06)), va("glucose", 1.20, g, Some(0.74), Some(1.06))).unwrap().0, Sorti);
    assert_eq!(v(va("creat", 9.0, "mg/L", Some(6.7), Some(11.8)), va("creat", 80.0, "µmol/L", Some(59.0), Some(104.0))), Some((Dedans, true)));
    // 10 % d'écart : rien de vrai
    assert_eq!(v(va("alt", 60.0, "UI/L", None, Some(41.0)), va("alt", 66.0, "UI/L", None, Some(41.0))), Some((Dehors, true)));
    let crp = || sous(va("crp", 4.0, "mg/L", None, Some(5.0)));
    assert_eq!(ecart(&crp(), &crp()).map(|e| (e.verdict, e.pourcent)), Some((Dedans, None)));
    assert_eq!(v(va("tsh", 5.0, "mUI/L", Some(0.27), Some(4.2)), va("tsh", 12.0, "mUI/L", Some(0.27), Some(4.2))).unwrap().0, Eloigne);
    assert_eq!(v(va("ldl", 1.5, g, None, None), va("ldl", 1.2, g, None, None)).unwrap().0, Inconnu);
    // Unités jamais mélangées
    assert!(v(va("x:ca 125", 10.0, "kUI/L", None, Some(35.0)), va("x:ca 125", 10.0, "µg/L", None, Some(35.0))).is_none());
    assert!(v(va("tsh", 1.0, g, None, None), va("tsh", 1.0, "mUI/L", None, None)).is_none());
    assert!((analyse("hba1c").unwrap().commune(52.0, "mmol/mol").unwrap() - 6.9).abs() < 0.03);
    assert!(va("hb", 142.0, "g/dL", Some(13.0), Some(17.0)).douteuse());
}

#[test]
fn image_abimee() {
    let im = |l: &[&str]| lit(&format!("HEMATOLOGIE\n{}", l.join("\n")), j(2026, 1, 1), true).valeurs;
    let v = im(&["Hémogiobine\t11,2 gdl\t11,5 à 16,0\t12,9", "Gilycémie à jeun\t0,92 gt\t0,70 à 1,10", "Trigtycérides\t0,84 g1L\t<1.50", "Plaquettes\t254 Giga\t150 à 400", "TSH mms:\t2,10 mUVL\t0,40 à 4,00"]);
    let lu: Vec<_> = v.iter().map(|v| (v.code.as_str(), v.valeur, v.unite.as_str(), v.douteuse())).collect();
    assert_eq!(lu, [("hb", 11.2, "g/dL", false), ("glucose", 0.92, "g/L", false), ("tg", 0.84, "g/L", false), ("plt", 254.0, "G/L", false), ("tsh", 2.1, "mUI/L", false)]);
    let v = im(&["G/ycemie à jeun ..\t0,95 g/L\t0,70 à 1,10", "Cholestérol total\t2,31 g/L\t€ 2,00", "V.G.M...\t79,9 tL\t80,0 à 100,0"]);
    assert_eq!(v.iter().map(|v| (v.code.as_str(), v.texte(), v.bornes(), v.douteuse())).collect::<Vec<_>>(), [("glucose", "0,95 g/L".into(), "0,7 à 1,1".into(), false), ("chol", "2,31 g/L".into(), "moins de 2".into(), false), ("mcv", "79,9 fL".into(), "80 à 100".into(), false)]);
    // Virgule perdue : toujours signalée
    let v = im(&["Hémoglobine\t112 g/dL\t11,5 à 16,0", "Hématocrite\t361 %\t34,0 à 47,0", "Cholestérol total\t198 g/L\t< 2,00", "TSH\t210 mUI/L\t0,40 à 4,00", "Potassium\t42 mmol/L\t3,5 à 5,1"]);
    assert!(v.len() == 5 && v.iter().all(|v| v.douteuse()), "{v:?}");
    assert!(cherche_flou("mdl cholesterol total").is_none() && cherche_flou("vitamine b7").is_none());
    // « µ » lu « 4 » : c'est bien 41, pas 4 ; et une unité qui ne va pas à l'analyse se vérifie
    let v = im(&["Ferritine\t41 4g/L\t30 - 400", "Sodium\t140 g/L\t136 à 145"]);
    assert_eq!((v[0].code.as_str(), v[0].texte()), ("ferritin", "41 µg/L".into()));
    assert!(v.len() == 2 && v[1].douteuse(), "{v:?}");
    assert_eq!(lis("Ferritine\t4 µg/L\t30 - 400").valeurs[0].valeur, 4.0);
    // Un texte propre n'est jamais deviné
    assert!(lis("Hémogiobine\t11,2 gdl\t11,5 à 16,0").valeurs.iter().all(|v| v.code != "hb"));
}

#[test]
fn accents_decomposes() {
    use unicode_normalization::UnicodeNormalization;
    let t: String = "Prélevé le 12/03/2026\nHémoglobine\t14,6 g/dL\t13,4 à 16,7\nCréatinine\t80 µmol/L\t59 à 104".nfd().collect();
    let r = lis(&t);
    assert_eq!((r.date, r.valeurs.len()), (Some(j(2026, 3, 12)), 2));
}

#[test]
fn page_et_verification() {
    let mut d = Donnees::default();
    let t = |date: &str, chol: &str, fer: &str, plus: &str| format!("Prélevé le {date}\nNé le 01/02/1990\nCholestérol total\t{chol} g/L\t< 2,00\nFerritine\t{fer} µg/L\t15 à 150\n{plus}");
    let auj = j(2026, 12, 24);
    assert_eq!(ajoute(&mut d, "a", "2024.pdf", &t("10/03/2024", "2,40", "60", "TSH\t2,1 mUI/L\t0,27 à 4,20"), false, auj), "ajoutee");
    assert_eq!(ajoute(&mut d, "b", "2025.pdf", &t("10/03/2025", "2,30", "40", ""), false, auj), "ajoutee");
    assert_eq!(ajoute(&mut d, "c", "2026.pdf", &t("10/03/2026", "1,80", "9", "TSH\t9,1 mUI/L\t0,27 à 4,20"), false, auj), "ajoutee");
    assert_eq!(ajoute(&mut d, "c", "copie.pdf", "", false, auj), "deja");
    assert_eq!(ajoute(&mut d, "f", "facture.pdf", "Facture du 10/03/2026\nTotal à payer\t45,00 €", false, auj), "autre");
    assert_eq!(ajoute(&mut d, "f", "facture.pdf", "", false, auj), "deja");
    // Un lecteur plus récent relit ce qui n'avait rien donné, jamais ce que la personne a retiré
    d.sang_autres.insert("g".into(), VERSION - 1);
    d.sang_ignores.insert("h".into());
    assert_eq!(connus(&d).collect::<Vec<_>>(), ["a", "b", "c", "h", "f"]);
    let p = page(&d.prises, None, None);
    let l = |c: &str| p["lignes"].as_array().unwrap().iter().find(|x| x["code"] == c).unwrap().clone();
    assert_eq!((l("chol")["verdict"].as_str(), l("ferritin")["verdict"].as_str()), (Some("revenu"), Some("sorti")));
    // Pas mesurée la dernière fois : comparée à la fois d'avant encore
    assert_eq!((l("tsh")["verdict"].as_str(), l("tsh")["avant"]["date"].as_str()), (Some("sorti"), Some("2024-03-10")));
    assert_eq!((p["mieux"].as_u64(), p["moins"].as_u64(), p["hors"].as_u64()), (Some(1), Some(2), Some(2)));
    assert_eq!(p["bilan"]["titre"], "Des progrès, et des points à surveiller");
    assert_eq!(l("chol")["serie"].as_array().unwrap().len(), 3);
    // Choisir la date de comparaison
    assert!(page(&d.prises, None, Some(j(2025, 3, 10)))["lignes"].as_array().unwrap().iter().find(|x| x["code"] == "tsh").unwrap()["avant"].is_null());
    // La photo d'un compte rendu déjà ajouté n'est pas redemandée
    assert_eq!(ajoute(&mut d, "c2", "photo2.jpg", &t("10/03/2026", "1,80", "9", ""), true, auj), "deja");
    // Photo, puis quelqu'un d'autre : rien ne compte avant l'accord
    assert_eq!(ajoute(&mut d, "p", "photo.jpg", &t("11/05/2026", "1,90", "20", ""), true, auj), "averifier");
    assert_eq!(ajoute(&mut d, "x", "enfant.pdf", &t("12/05/2026", "1,90", "20", "").replace("1990", "2019"), false, auj), "averifier");
    let p = page(&d.prises, None, None);
    assert_eq!((p["date"].as_str(), p["attente"].as_array().unwrap().len()), (Some("2026-03-10"), 2));
    let i = d.prises.iter().position(|p| p.id == "p").unwrap();
    let vals = json!(d.prises[i].valeurs);
    assert!(corrige(&mut d.prises[i], &json!({ "date": "2027-01-01", "valeurs": vals }), auj).is_err());
    corrige(&mut d.prises[i], &json!({ "date": "2026-05-11", "valeurs": vals }), auj).unwrap();
    assert_eq!(page(&d.prises, None, None)["date"], "2026-05-11");
    // Coffre écrit par une version sans prises de sang
    assert!(serde_json::from_str::<Donnees>("{}").unwrap().prises.is_empty());
}

#[test]
fn colonnes_remises_en_lignes() {
    let m = |t: &str, x: f32, y: f32| Morceau(t.into(), x, y, t.chars().count() as f32 * 5.0, 10.0);
    let p = [m("11,5 à 16,0", 300.0, 101.0), m("Hémoglobine", 20.0, 100.0), m("14,2", 180.0, 100.5), m("g/dL", 203.0, 100.0), m("VGM", 20.0, 115.0), m("VGM", 20.4, 115.0)];
    assert_eq!(en_lignes(&p), "Hémoglobine\t14,2 g/dL\t11,5 à 16,0\nVGM\n");
}
