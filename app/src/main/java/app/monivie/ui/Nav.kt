package app.monivie.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import app.monivie.MonivieApp
import app.monivie.data.Metric
import app.monivie.data.Period
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class Tab(val label: String) {
    TODAY("Aujourd'hui"), TRENDS("Tendances"), SPORT("Séances"), REPORT("Rapport"),
    ACTIVITIES("Activités"), EXPLORE("Explorer"), ROUTES("Parcours"), GUIDES("Débuter"), SETTINGS("Réglages");
    companion object {
        /** Onglets de l'appli : santé pour Moni-vie, sorties pour Moni-sport. */
        val shown: List<Tab> = if (app.monivie.Edition.sport) listOf(ACTIVITIES, EXPLORE, ROUTES, GUIDES, SETTINGS)
            else listOf(TODAY, TRENDS, SPORT, REPORT, SETTINGS)
    }
}

enum class Page(val title: String) {
    PROFILE("Profil"),
    HEALTH_CONNECT("Health Connect"),
    WITHINGS("Withings"),
    DATA("Sources et données"),
    BACKUP("Sauvegarde"),
    APPEARANCE("Apparence"),
    TODAY_LAYOUT("Écran Aujourd'hui"),
    UPDATES("Mises à jour"),
    OFFLINE("Cartes hors ligne"),
    SENSORS("Capteurs Bluetooth"),
    LEADERBOARD("Classement public"),
    PROGRESS("Progrès"),
    GEAR("Matériel"),
    COACH("Coach et sécurité"),
    SEGMENTS("Segments"),
    HEATMAP("Carte de chaleur"),
    IPHONE("iPhone et Apple Watch"),
    WEEK("Résumé de la semaine"),
    ABOUT("À propos et confidentialité"),
}

sealed interface Route {
    data class Detail(val metric: Metric, val period: Period, val day: LocalDate) : Route
    data class Sub(val page: Page) : Route
    /** Séance avec trace GPS : carte, profil, kilomètres. */
    data class Activity(val trackId: String) : Route
    /** Parcours enregistré (importé, OpenStreetMap, tiré d'une séance). */
    data class RouteDetail(val routeId: String) : Route
    /** Enregistrement GPS (en suivant un parcours si [routeId]). */
    data class Record(val routeId: String? = null) : Route
}

/** Écrans plein cadre, sans barre de titre (ils ont la leur, sur la carte). */
val Route.immersive get() = this is Route.Activity || this is Route.RouteDetail || this is Route.Record

/** Navigation : un onglet, plus une pile d'écrans par-dessus. */
class Nav {
    var tab by androidx.compose.runtime.mutableStateOf(Tab.shown.first())
    val stack = mutableStateListOf<Route>()
    /** Jour affiché sur « Aujourd'hui » (garde le jour choisi en revenant d'un détail). */
    var day by androidx.compose.runtime.mutableStateOf(LocalDate.now())
    /** Un jour de la semaine résumée (page « Résumé de la semaine »). */
    var weekDay by androidx.compose.runtime.mutableStateOf(LocalDate.now())
    /** Date du jour à la dernière ouverture de l'appli (pour passer au jour suivant après minuit). */
    var openedOn: LocalDate = LocalDate.now()
    /** Formulaire de saisie manuelle ouvert (mesure proposée par défaut). */
    var manualEntry by androidx.compose.runtime.mutableStateOf<Metric?>(null)
    var manualOpen by androidx.compose.runtime.mutableStateOf(false)
    /** Fichier de trace reçu (« Ouvrir avec », « Partager ») à importer. */
    var importUri by androidx.compose.runtime.mutableStateOf<android.net.Uri?>(null)

    fun push(r: Route) { stack += r }
    /** Ferme [r] s'il est encore devant : deux appuis rapides sur « Retour » ne ferment qu'un écran. */
    fun close(r: Route) { if (stack.lastOrNull() == r) pop() }
    fun pop(): Boolean = if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); true } else false
    fun openMetric(m: Metric, period: Period = Period.MONTH, day: LocalDate = LocalDate.now()) = push(Route.Detail(m, period, day))
    fun openWeek(day: LocalDate) { weekDay = day; push(Route.Sub(Page.WEEK)) }
    fun openManual(m: Metric? = null) { manualEntry = m; manualOpen = true }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav") }
val LocalApp = staticCompositionLocalOf<MonivieApp> { error("App") }

/** Charge des données hors du fil principal ; recharge quand la base change ou quand une clé change. */
@Composable
fun <T> load(vararg keys: Any?, block: suspend MonivieApp.() -> T): State<T?> {
    val app = LocalApp.current
    val version by app.repo.version.collectAsState()
    return produceState<T?>(null, version, *keys) {
        value = withContext(Dispatchers.IO) { app.block() }
    }
}
