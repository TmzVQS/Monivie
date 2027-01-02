#!/usr/bin/env python3
"""Reprend les calculs de DomoTech-Swift (mac/moteur), pour que l'iPhone et le Mac disent toujours la même chose.

    Moteur/reprend.py [dossier de DomoTech-Swift]

Ne jamais corriger les fichiers copiés ici : corriger dans DomoTech-Swift, puis relancer. Seul src/lib.rs est propre à l'iPhone.
Ce qui n'existe que sur le Mac (trousseau du Mac, sauvegardes Android) est retiré ; si le code a bougé, le script s'arrête.
"""
import pathlib, re, sys

ici = pathlib.Path(__file__).resolve().parent
domo = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ici.parent.parent / "DomoTech-Swift")
de = domo / "mac/moteur/src"


def retire(t, debut):
    """Enlève une fonction : ses commentaires, sa signature et son corps."""
    i = t.index(debut)
    while True:
        avant = t.rfind("\n", 0, i - 1)
        ligne = t[avant + 1:i].strip()
        if not (ligne.startswith("///") or ligne.startswith("#[")): break
        i = avant + 1
    indente = re.match(r" *", t[t.rfind("\n", 0, t.index(debut)) + 1:]).group()
    fin = t.index("\n" + indente + "}\n", t.index(debut)) + len(indente) + 3
    return t[:i] + t[fin:].lstrip("\n")


for nom in ["analyse", "bienetre", "conseils", "export", "forme", "ia", "mesures", "muscu", "repas", "sante", "sport", "tableau", "vie", "sang/mod", "sang/lecture", "sang/catalogue", "sang/tests"]:
    t = (de / f"{nom}.rs").read_text()
    if nom == "sante":
        for f in ["fn cle_du_trousseau(", "    pub fn ouvre(", "    pub fn reprend(", "    fn reprend_moni_vie("]: t = retire(t, f)
        t = t.replace("const B64: base64::engine::GeneralPurpose = base64::engine::general_purpose::STANDARD;\n", "").replace("use base64::Engine;\n", "").replace("{anyhow, bail, Context, Result}", "{anyhow, bail, Result}")
    if nom == "ia": t = t.replace("DomoTech", "Moni-vie").replace("l'IA du Mac", "l'IA de l'iPhone")
    (ici / "src" / f"{nom}.rs").write_text("// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.\n" + t)

# Périodes et nombres : le début de bureau/src/stats/mod.rs, jusqu'aux modèles de rapport
s = (domo / "bureau/src/stats/mod.rs").read_text()
s = s[s.index("use chrono::"):s.index("/// Variation relative")]
n = (domo / "bureau/src/stats/nutrifood.rs").read_text()
struct = lambda x: re.search(r"#\[derive[^\n]*\npub struct " + x + r" \{.*?\n\}\n", n, re.S).group()
p = (domo / "bureau/src/pairing.rs").read_text()
ecrit = p[p.index("/// Écrit un fichier lisible par soi seul"):]
ecrit = ecrit[:ecrit.index("\n}\n") + 3]
(ici / "entrepot/src/lib.rs").write_text(f"""// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.
//! Le peu de `bureau/` dont les calculs ont besoin : périodes, nombres écrits en français, fichier privé.
#![allow(dead_code)]

pub mod stats {{
{s}
/// Sauvegardes NutriFood : pas sur l'iPhone, où les repas viennent de Santé. Seule la forme reste.
pub mod nutrifood {{
use chrono::NaiveDate;
{struct("Nutrients")}
{struct("Entry")}
{struct("Goals")}
{struct("Data")}}}
}}

pub mod pairing {{
use std::path::Path;
{ecrit}}}
""")
# Cartes de « Bouger » et « Bien-être » : les mêmes sur les deux
for nom in ["Soin", "Vie", "Verre"]:
    cartes = (domo / f"mac/Sources/DomoTech/{nom}.swift").read_text()
    (ici.parent / f"Monivie/App/{nom}.swift").write_text("// Copié de DomoTech-Swift par Moteur/reprend.py : à corriger là-bas.\n" + cartes)
print("Repris de", domo)
