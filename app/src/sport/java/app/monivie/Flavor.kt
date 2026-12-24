package app.monivie

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import app.monivie.geo.RecordService
import app.monivie.ui.Nav
import app.monivie.ui.Page
import app.monivie.ui.Route
import app.monivie.ui.Tab
import app.monivie.ui.WorkoutRow

/** Moni-sport : sorties GPS, Explorer, parcours, capteurs, cartes hors ligne, classement. */
object Flavor {
    fun onCreate(a: MonivieApp) {
        app.monivie.geo.Overpass.init(a)
        runCatching { app.monivie.geo.Reminder.arm(a) }
        app.monivie.geo.Suggest.context = a
        // Cartes : client HTTP de l'appli (nom, 4 requêtes à la fois au plus)
        runCatching { app.monivie.ui.map.MapStyles.init(a); app.monivie.geo.OfflineMaps.configureHttp() }
        // Widget : redessiné quand les séances changent (regroupé : un import de 500 sorties = un seul dessin)
        a.scope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            a.repo.version.drop(1).debounce(1500).collect { app.monivie.geo.SportWidget.refresh(a) }
        }
    }

    fun handleIntent(activity: Activity, intent: Intent, nav: Nav): Boolean {
        when (intent.action) {
            // Notification d'enregistrement : retour à l'écran de l'activité en cours
            RecordService.OPEN -> {
                nav.tab = Tab.ACTIVITIES
                if (nav.stack.lastOrNull() !is Route.Record) nav.push(Route.Record())
            }
            // Notification « recherche terminée » : Explorer, avec le résultat
            app.monivie.geo.AroundService.OPEN -> {
                nav.tab = Tab.EXPLORE
                nav.stack.clear()
            }
            // Fichier de trace ouvert ou partagé (GPX, FIT, KML…)
            Intent.ACTION_VIEW -> {
                val u = intent.data ?: return false
                if (u.scheme != "content" && u.scheme != "file") return false
                nav.tab = Tab.ROUTES; nav.importUri = u
            }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                if (uri != null) { nav.tab = Tab.ROUTES; nav.importUri = uri }
                else if (intent.getStringExtra(Intent.EXTRA_TEXT)?.contains("http") == true) {
                    Toast.makeText(activity, "Moni-sport lit les fichiers de traces, pas les pages web : téléchargez le GPX sur le site, puis ouvrez-le avec Moni-sport.", Toast.LENGTH_LONG).show()
                }
            }
            else -> return false
        }
        return true
    }

    @Composable fun RouteContent(r: Route) {
        when (r) {
            is Route.Activity -> app.monivie.ui.ActivityScreen(r.trackId)
            is Route.RouteDetail -> app.monivie.ui.RouteDetailScreen(r.routeId)
            is Route.Record -> app.monivie.ui.RecordScreen(r.routeId)
            else -> Unit
        }
    }

    @Composable fun TabContent(t: Tab, padding: PaddingValues) {
        when (t) {
            Tab.EXPLORE -> app.monivie.ui.SportTab("Explorer") { app.monivie.ui.ExploreView(padding.calculateBottomPadding()) }
            Tab.ROUTES -> app.monivie.ui.SportTab("Parcours") { app.monivie.ui.RoutesView(padding.calculateBottomPadding()) }
            Tab.GUIDES -> app.monivie.ui.SportTab("Débuter") { app.monivie.ui.GuidesView(padding.calculateBottomPadding()) }
            else -> Unit
        }
    }

    @Composable fun PageContent(p: Page) {
        when (p) {
            Page.OFFLINE -> app.monivie.ui.OfflinePage()
            Page.SENSORS -> app.monivie.ui.SensorsPage()
            Page.LEADERBOARD -> app.monivie.ui.LeaderboardPage()
            Page.PROGRESS -> app.monivie.ui.ProgressPage()
            Page.GEAR -> app.monivie.ui.GearPage()
            Page.COACH -> app.monivie.ui.CoachPage()
            Page.SEGMENTS -> app.monivie.ui.SegmentsPage()
            Page.HEATMAP -> app.monivie.ui.HeatmapPage()
            else -> Unit
        }
    }

    @Composable fun Overlays(nav: Nav) {
        nav.importUri?.let { u -> app.monivie.ui.ImportSheet(u) { nav.importUri = null } }
        app.monivie.ui.openLog?.let { id -> app.monivie.ui.LogDetailDialog(id) { app.monivie.ui.openLog = null } }
    }

    @Composable fun ActivitiesHeader() = app.monivie.ui.SportHeader()

    /** Séance avec trace : la carte ; sinon la fiche. */
    fun openWorkout(nav: Nav, r: WorkoutRow): Boolean {
        if (r.w.id.startsWith("seance-")) { app.monivie.ui.openLog = r.w.id; return true }
        val id = r.w.trackId ?: return false
        nav.push(Route.Activity(id)); return true
    }
}
