package app.monivie

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.monivie.ui.FloatingTabs
import app.monivie.ui.IconButton
import app.monivie.ui.SideTabs
import app.monivie.ui.SoftCurve
import app.monivie.ui.TopAppBar
import app.monivie.ui.glassSource
import androidx.health.connect.client.PermissionController
import app.monivie.ui.LocalApp
import app.monivie.ui.LocalHcRequest
import app.monivie.ui.LocalNav
import app.monivie.ui.ManualEntrySheet
import app.monivie.ui.MetricScreen
import app.monivie.ui.MonivieTheme
import app.monivie.ui.Nav
import app.monivie.ui.Page
import app.monivie.ui.Palette
import app.monivie.ui.ReportScreen
import app.monivie.ui.Route
import app.monivie.ui.SettingsScreen
import app.monivie.ui.SubScreen
import app.monivie.ui.Tab
import app.monivie.ui.TodayScreen
import app.monivie.ui.TrendsScreen
import app.monivie.ui.immersive
import app.monivie.iphone.IphoneLink

class MainActivity : ComponentActivity() {

    /** Gardée quand Android recrée l'écran (thème clair/sombre, téléphone tourné) : on reste où l'on était. */
    class NavHolder : androidx.lifecycle.ViewModel() { val nav = Nav() }
    private val holder: NavHolder by viewModels()
    private val nav get() = holder.nav
    private lateinit var hcLauncher: ActivityResultLauncher<Set<String>>

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as MonivieApp
        hcLauncher = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
            if (granted.any { it.contains(".READ_") }) {
                // Nouvelles autorisations de lecture : on relit tout l'historique
                app.prefs.hcSyncedUntil = null
                app.repo.syncInBackground()
            }
            app.repo.changed()
        }
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            val theme by app.prefs.theme.collectAsState()
            MonivieTheme(theme) {
                CompositionLocalProvider(
                    LocalApp provides app,
                    LocalNav provides nav,
                    LocalHcRequest provides { perms -> if (perms.isNotEmpty()) hcLauncher.launch(perms) },
                ) { Root() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Health Connect ouvre Moni-vie pour montrer pourquoi elle demande l'accès. */
    private fun handleIntent(intent: Intent?) {
        // Moni-sport : enregistrement en cours, fichiers de traces ouverts ou partagés
        if (intent != null && Flavor.handleIntent(this, intent, nav)) return
        when (intent?.action) {
            "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE", "android.intent.action.VIEW_PERMISSION_USAGE" -> {
                nav.tab = Tab.SETTINGS
                nav.stack.clear()
                nav.push(Route.Sub(Page.ABOUT))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val app = application as MonivieApp
        app.updater.onAppVisible()
        if (app.prefs.autoCheckUpdates) app.updater.checkIfDue()
        // Appli gardée ouverte depuis la veille : « Aujourd'hui » montre bien aujourd'hui
        val today = java.time.LocalDate.now()
        if (nav.day == nav.openedOn) nav.day = today
        nav.openedOn = today
        // Moni-vie ouvert : prêt à recevoir les envois de l'iPhone jumelé
        IphoneLink.acquire(this)
        // Synchronisation à l'ouverture (pas plus d'une fois toutes les 2 minutes)
        if (System.currentTimeMillis() - app.prefs.lastSync > 120_000) app.repo.syncInBackground()
    }

    override fun onStop() {
        (application as MonivieApp).updater.onAppHidden()
        IphoneLink.release()
        super.onStop()
    }
}

/** Où l'on est : la profondeur (pour le sens du glissement), l'écran ouvert, l'onglet dessous. */
private class Place(val depth: Int, val route: Route?, val tab: Tab) {
    private val key: Any = route ?: tab
    override fun equals(other: Any?) = other is Place && other.key == key
    override fun hashCode() = key.hashCode()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Root() {
    val nav = LocalNav.current
    val c = Palette.colors
    val top = nav.stack.lastOrNull()
    BackHandler(enabled = top != null) { nav.pop() }
    BackHandler(enabled = top == null && nav.tab != Tab.shown.first()) { nav.tab = Tab.shown.first() }
    val behind = rememberGraphicsLayer()
    // Un onglet retrouve sa position et ses choix (période, notes du rapport…) au retour d'un autre écran
    val kept = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val low = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val typing = WindowInsets.isImeVisible

    BoxWithConstraints(Modifier.fillMaxSize().background(c.background)) {
        val wide = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize()) {
            if (wide && top?.immersive != true) SideTabs(nav)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                // Un écran ouvert arrive de la droite et repart par là, comme une feuille posée sur l'autre
                AnimatedContent(Place(nav.stack.size, top, nav.tab), Modifier.fillMaxSize().then(if (top == null && !wide) Modifier.glassSource(behind) else Modifier), label = "écran", transitionSpec = {
                    val t = tween<IntOffset>(320, easing = SoftCurve)
                    when {
                        targetState.depth > initialState.depth -> (slideInHorizontally(t) { it } togetherWith slideOutHorizontally(t) { -it / 4 }).apply { targetContentZIndex = 1f }
                        targetState.depth < initialState.depth -> (slideInHorizontally(t) { -it / 4 } togetherWith slideOutHorizontally(t) { it }).apply { targetContentZIndex = -1f }
                        else -> EnterTransition.None togetherWith ExitTransition.None
                    }.using(null)
                }) { place ->
                    val route = place.route
                    val padding = PaddingValues(bottom = if (route == null && !wide) low + 76.dp else low + 8.dp)
                    // Grand écran (pliant ouvert) : contenu centré, pas plus large qu'un grand téléphone
                    Box(Modifier.fillMaxSize().background(c.background), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                            when (route) {
                                is Route.Detail, is Route.Sub -> Column(Modifier.fillMaxSize().imePadding()) {
                                    TopAppBar(
                                        title = { Text(if (route is Route.Detail) route.metric.label else (route as Route.Sub).page.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        // Deux appuis rapides pendant le glissement ne ferment qu'un écran
                                        navigationIcon = { IconButton(onClick = { if (nav.stack.lastOrNull() == route) nav.pop() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") } },
                                    )
                                    Box(Modifier.weight(1f)) { if (route is Route.Detail) MetricScreen(route, padding) else SubScreen((route as Route.Sub).page, padding) }
                                }
                                is Route.Activity, is Route.RouteDetail, is Route.Record -> Flavor.RouteContent(route)
                                // Onglets : le contenu défile sous la barre d'état sans la chevaucher
                                null -> kept.SaveableStateProvider(place.tab.name) { Box(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
                                    when (place.tab) {
                                        Tab.TODAY -> TodayScreen(padding)
                                        Tab.TRENDS -> TrendsScreen(padding)
                                        Tab.SPORT, Tab.ACTIVITIES -> app.monivie.ui.SportScreen(padding)
                                        Tab.EXPLORE, Tab.ROUTES, Tab.GUIDES -> Flavor.TabContent(place.tab, padding)
                                        Tab.REPORT -> ReportScreen(padding)
                                        Tab.SETTINGS -> SettingsScreen(padding)
                                    }
                                } }
                            }
                        }
                    }
                }
                if (top == null && !wide && !typing) FloatingTabs(nav, behind, Modifier.align(Alignment.BottomCenter).padding(bottom = maxOf(low, 10.dp)))
            }
        }
    }
    if (nav.manualOpen) ManualEntrySheet(nav.manualEntry) { nav.manualOpen = false }
    Flavor.Overlays(nav)
}
