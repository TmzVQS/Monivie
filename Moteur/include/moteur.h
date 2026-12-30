#pragma once
#include <stddef.h>
#include <stdint.h>

/// Appelle le moteur : {"m": "méthode", …} → {"r": …} ou {"erreur": …}. À rendre avec mv_libere.
char *mv_appel(const char *json);
/// Range ce que Santé vient de donner (export.xml). `depuis` : premier jour remplacé (« 2026-12-24 »), ou NULL pour tout l'historique.
char *mv_sante(const uint8_t *xml, size_t taille, const char *depuis);
void mv_libere(char *reponse);
