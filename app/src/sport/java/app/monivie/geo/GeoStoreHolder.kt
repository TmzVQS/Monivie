package app.monivie.geo

import app.monivie.MonivieApp

private var store: GeoStore? = null

/** Séances avec trace et parcours (Moni-sport). */
val MonivieApp.geoStore: GeoStore
    get() = store ?: synchronized(GeoStore::class.java) { store ?: GeoStore(db, repo).also { store = it } }
