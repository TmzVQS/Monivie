// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Le peu de `bureau/` dont les calculs ont besoin : périodes, nombres écrits en français, fichier privé.
#![allow(dead_code)]

pub mod stats {
use chrono::{Datelike, Days, Months, NaiveDate};
use serde::Serialize;

/// Période affichée.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Period {
    Day,
    Week,
    Month,
    Year,
}

impl Period {
    pub const ALL: [Period; 4] = [Period::Day, Period::Week, Period::Month, Period::Year];

    pub fn id(self) -> &'static str {
        match self {
            Period::Day => "day",
            Period::Week => "week",
            Period::Month => "month",
            Period::Year => "year",
        }
    }

    pub fn from_id(id: &str) -> Option<Period> {
        Period::ALL.into_iter().find(|p| p.id() == id)
    }

    pub fn label(self) -> &'static str {
        match self {
            Period::Day => "Jour",
            Period::Week => "Semaine",
            Period::Month => "Mois",
            Period::Year => "Année",
        }
    }

    /// Premier et dernier jour de la période qui contient `d`.
    pub fn range(self, d: NaiveDate) -> (NaiveDate, NaiveDate) {
        match self {
            Period::Day => (d, d),
            Period::Week => {
                let start = d - Days::new(d.weekday().num_days_from_monday() as u64);
                (start, start + Days::new(6))
            }
            Period::Month => {
                let start = d.with_day(1).unwrap();
                (start, start + Months::new(1) - Days::new(1))
            }
            Period::Year => (NaiveDate::from_ymd_opt(d.year(), 1, 1).unwrap(), NaiveDate::from_ymd_opt(d.year(), 12, 31).unwrap()),
        }
    }

    pub fn shift(self, d: NaiveDate, n: i32) -> NaiveDate {
        let back = n < 0;
        let k = n.unsigned_abs();
        match (self, back) {
            (Period::Day, false) => d + Days::new(k as u64),
            (Period::Day, true) => d - Days::new(k as u64),
            (Period::Week, false) => d + Days::new(7 * k as u64),
            (Period::Week, true) => d - Days::new(7 * k as u64),
            (Period::Month, false) => d + Months::new(k),
            (Period::Month, true) => d - Months::new(k),
            (Period::Year, false) => d + Months::new(12 * k),
            (Period::Year, true) => d - Months::new(12 * k),
        }
    }

    /// Période d'avant, pour comparer. Tant que la période de `anchor` est en cours, seulement le même nombre de jours : le 3 du mois
    /// se compare aux 3 premiers jours du mois d'avant, pas au mois entier.
    pub fn previous_range(self, anchor: NaiveDate, today: NaiveDate) -> (NaiveDate, NaiveDate) {
        let (from, to) = self.range(anchor);
        let (pf, pt) = self.range(self.shift(anchor, -1));
        if from <= today && today < to { (pf, pt.min(pf + (today - from))) } else { (pf, pt) }
    }

    /// « avec la semaine d'avant »
    pub fn previous_label(self) -> &'static str {
        match self {
            Period::Day => "la veille",
            Period::Week => "la semaine d'avant",
            Period::Month => "le mois d'avant",
            Period::Year => "l'année d'avant",
        }
    }

    /// Titre de la période : « Jeudi 3 décembre », « Du 30 nov. au 6 déc. », « Décembre 2026 », « 2026 ».
    pub fn title(self, from: NaiveDate, to: NaiveDate) -> String {
        match self {
            Period::Day => format!("{} {} {} {}", weekday(from), from.day(), month(from.month()), from.year()),
            Period::Week => format!("Du {} {} au {} {} {}", from.day(), month_short(from.month()), to.day(), month_short(to.month()), to.year()),
            Period::Month => format!("{} {}", capitalize(month(from.month())), from.year()),
            Period::Year => from.year().to_string(),
        }
    }
}

pub fn month(m: u32) -> &'static str {
    ["janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre"][(m as usize).clamp(1, 12) - 1]
}

pub fn month_short(m: u32) -> &'static str {
    ["janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc."][(m as usize).clamp(1, 12) - 1]
}

pub fn weekday(d: NaiveDate) -> &'static str {
    ["Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche"][d.weekday().num_days_from_monday() as usize]
}

fn weekday_short(d: NaiveDate) -> &'static str {
    ["lun", "mar", "mer", "jeu", "ven", "sam", "dim"][d.weekday().num_days_from_monday() as usize]
}

pub fn capitalize(s: &str) -> String {
    let mut c = s.chars();
    c.next().map(|f| f.to_uppercase().collect::<String>() + c.as_str()).unwrap_or_default()
}

/// Nombre lisible : « 1 720 », « 4,4 ».
pub fn num(v: f64, decimals: usize) -> String {
    let s = format!("{:.*}", decimals, v);
    let (int, frac) = match s.split_once('.') {
        Some((i, f)) => (i.to_string(), Some(f.to_string())),
        None => (s.clone(), None),
    };
    let neg = int.starts_with('-');
    let digits: Vec<char> = int.trim_start_matches('-').chars().collect();
    let mut grouped = String::new();
    for (i, c) in digits.iter().enumerate() {
        if i > 0 && (digits.len() - i).is_multiple_of(3) {
            grouped.push('\u{202f}');
        }
        grouped.push(*c);
    }
    let mut out = if neg { format!("-{grouped}") } else { grouped };
    if let Some(f) = frac {
        out.push(',');
        out.push_str(&f);
    }
    out
}


/// Sauvegardes NutriFood : pas sur l'iPhone, où les repas viennent de Santé. Seule la forme reste.
pub mod nutrifood {
use chrono::NaiveDate;
#[derive(Clone, Debug, Default, PartialEq)]
pub struct Nutrients {
    pub kcal: Option<f64>,
    pub proteins: Option<f64>,
    pub carbs: Option<f64>,
    pub sugars: Option<f64>,
    pub fat: Option<f64>,
    pub saturated: Option<f64>,
    pub fiber: Option<f64>,
    pub salt: Option<f64>,
}

#[derive(Clone, Debug)]
pub struct Entry {
    pub day: NaiveDate,
    pub meal: usize,
    pub name: String,
    pub values: Nutrients,
    pub recipe: bool,
}

#[derive(Clone, Debug)]
pub struct Goals {
    pub kcal: f64,
    pub proteins: f64,
    pub carbs: f64,
    pub fat: f64,
}

#[derive(Clone, Debug)]
pub struct Data {
    pub entries: Vec<Entry>,
    pub weights: Vec<(NaiveDate, f64)>,
    pub goals: Goals,
    pub created: String,
}
}
}

pub mod pairing {
use std::path::Path;
/// Écrit un fichier lisible par soi seul, dès sa création (jamais lisible par un autre compte, même un instant).
pub fn write_private(file: &Path, data: &[u8]) -> std::io::Result<()> {
    use std::io::Write;
    let _ = std::fs::remove_file(file);
    let mut o = std::fs::OpenOptions::new();
    o.write(true).create_new(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        o.mode(0o600);
    }
    let mut f = o.open(file)?;
    f.write_all(data)?;
    f.sync_all()
}
}
