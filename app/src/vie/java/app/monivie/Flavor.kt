package app.monivie

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import app.monivie.ui.Nav
import app.monivie.ui.Page
import app.monivie.ui.Route
import app.monivie.ui.Tab
import app.monivie.ui.WorkoutRow

/** Moni-vie : la santé. Les sorties GPS, cartes et partages sont dans Moni-sport. */
object Flavor {
    fun onCreate(app: MonivieApp) {}
    fun handleIntent(activity: Activity, intent: Intent, nav: Nav): Boolean = false
    @Composable fun RouteContent(r: Route) {}
    @Composable fun TabContent(t: Tab, padding: PaddingValues) {}
    @Composable fun PageContent(p: Page) {}
    @Composable fun Overlays(nav: Nav) {}
    @Composable fun ActivitiesHeader() { app.monivie.ui.CleanupCard(); app.monivie.ui.MoniSportCard() }
    /** Une séance s'ouvre ici en fiche (sans carte). */
    fun openWorkout(nav: Nav, r: WorkoutRow): Boolean = false
}
