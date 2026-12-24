package app.monivie.ui

import androidx.compose.ui.text.style.TextOverflow
import app.monivie.geo.AroundService
import app.monivie.geo.geoStore
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.data.Fmt
import app.monivie.geo.Bounds
import app.monivie.geo.Geo
import app.monivie.geo.GeoPoint
import app.monivie.geo.OfflineMaps
import app.monivie.geo.Overpass
import app.monivie.geo.Elevation
import app.monivie.geo.Place
import app.monivie.geo.PlaceKind
import app.monivie.geo.Recorder
import app.monivie.geo.Trail
import app.monivie.geo.TrailKind
import app.monivie.ui.map.MapHandle
import app.monivie.ui.map.Marker
import app.monivie.ui.map.MvMap
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.SportsGymnastics
import androidx.compose.material.icons.filled.Skateboarding
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Stadium
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import app.monivie.geo.ExploreCache
import app.monivie.ui.map.mapDark
import kotlin.math.roundToInt
import java.time.LocalDate

/** Lieu ou itinéraire touché sur la carte. */
private sealed interface Picked {
    data class P(val place: Place) : Picked
    data class T(val trail: Trail) : Picked
}

/** Mémoire de la carte entre deux visites de l'onglet (zone, résultats), et ce qui a déjà été trouvé (gardé sur le téléphone). */
/**
 * Recherche « autour de moi », lancée par Explorer et menée par [app.monivie.geo.AroundService] : le cercle est
 * découpé en cases (les serveurs refusent les très grandes zones), fouillées une à une, les plus proches d'abord ;
 * une case déjà fouillée ce mois-ci n'est pas redemandée.
 */
internal object Around {
    class Request(val lat: Double, val lon: Double, val km: Double, val places: Set<PlaceKind>, val trails: Set<TrailKind>)
    /** Message de fin, pour la notification. */
    class Result(val title: String, val text: String)

    /** Demande en attente du service (passée sans la sérialiser). */
    @Volatile var pending: Request? = null
    /** Explorer est à l'écran (alors pas de notification de fin). */
    @Volatile var onScreen = false

    /** Fait la recherche ; null si elle a été annulée (✕, ou autre recherche lancée entre-temps). */
    suspend fun run(context: android.content.Context, r: Request, onProgress: (String) -> Unit): Result? {
        val m = ExploreMemory
        val cache = m.cache(context)
        cache.load()
        val me = Triple(r.lat, r.lon, r.km)
        val keys = r.places.map(ExploreCache::placeKey) + r.trails.map(ExploreCache::trailKey)
        val tiles = Overpass.tiles(r.lat, r.lon, r.km)
        var failed = 0
        var lastError: String? = null
        for ((i, t) in tiles.withIndex()) {
            if (m.radius.value != me) break
            if (cache.covered(keys, t)) continue
            val text = if (tiles.size > 1) "zone ${i + 1} sur ${tiles.size}" else null
            m.progress.value = text
            onProgress(text ?: "Lieux et itinéraires d'OpenStreetMap…")
            runCatching { Overpass.search(r.places, r.trails, t, Overpass.TILE_DEG) }
                .onSuccess { f -> cache.putPlaces(r.places, t, f.places); cache.putTrails(r.trails, t, f.trails); m.show() }
                .onFailure { failed++; lastError = it.message }
        }
        val cancelled = m.radius.value != me
        // Sauf si une recherche plus récente tourne : c'est elle qui dira quand elle a fini
        if (!cancelled || m.radius.value == null) { m.progress.value = null; m.aroundRunning.value = false }
        if (cancelled) return null
        m.show()
        val km = r.km.roundToInt()
        // Vrais totaux dans le cercle (la carte, elle, en montre au plus 3000 et 600)
        val area = Overpass.around(r.lat, r.lon, r.km)
        fun inside(lat: Double, lon: Double, slack: Double = 1.0) = Geo.distance(r.lat, r.lon, lat, lon) <= r.km * 1000 * slack
        val places = cache.places(r.places, area, max = Int.MAX_VALUE).count { inside(it.lat, it.lon) }
        val trails = cache.trails(r.trails, area, max = Int.MAX_VALUE).count { inside(it.lat, it.lon, 1.15) }
        m.error.value = when {
            failed == 0 -> if (places == 0 && trails == 0) "Rien trouvé à moins de $km km pour ces catégories." else null
            failed == tiles.size -> lastError
            else -> "$failed zone${if (failed > 1) "s" else ""} sur ${tiles.size} n'${if (failed > 1) "ont" else "a"} pas répondu : relancez pour compléter (le reste est gardé)."
        }
        fun count(n: Int, one: String, many: String) = "$n ${if (n > 1) many else one}"
        return when {
            failed == tiles.size -> Result("Recherche impossible", "Les serveurs OpenStreetMap n'ont pas répondu. Touchez pour réessayer dans Explorer.")
            places == 0 && trails == 0 -> Result("Recherche terminée", "Rien trouvé à moins de $km km pour ces catégories.")
            else -> Result("Recherche terminée à $km km",
                listOf(count(places, "lieu", "lieux"), count(trails, "itinéraire", "itinéraires")).filter { !it.startsWith("0 ") }.joinToString(" et ") +
                    (if (failed > 0) ". $failed zone${if (failed > 1) "s" else ""} sans réponse : relancez pour compléter." else ". Touchez pour voir la carte."))
        }
    }
}

internal object ExploreMemory {
    var center: Triple<Double, Double, Double>? = null
    /** Zone affichée et catégories choisies, pour montrer ce qu'on connaît déjà. */
    @Volatile var view: Bounds? = null
    @Volatile var placeKinds: Set<PlaceKind> = emptySet()
    @Volatile var trailKinds: Set<TrailKind> = emptySet()
    /** Recherche « autour de moi » en cours d'affichage : centre et rayon (km). Null : la zone affichée. */
    val radius = kotlinx.coroutines.flow.MutableStateFlow<Triple<Double, Double, Double>?>(null)
    /** Avancement d'une recherche par rayon (« zone 3 sur 12 »). */
    val progress = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** Recherche par rayon en cours (indépendante de celle de la zone affichée). */
    val aroundRunning = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** La zone affichée n'a pas encore été fouillée (pour ces catégories) depuis un mois. */
    val needSearch = kotlinx.coroutines.flow.MutableStateFlow(false)
    private var cache: ExploreCache? = null
    @Synchronized fun cache(context: android.content.Context): ExploreCache =
        cache ?: ExploreCache(java.io.File(context.applicationContext.filesDir, "explorer.json")).also { cache = it }

    /** Affiche ce qui est connu dans la zone, et dit s'il reste à chercher. Utilisable depuis n'importe quel fil. */
    fun show() {
        val c = cache ?: return
        val pk = placeKinds; val tk = trailKinds
        val r = radius.value
        if (r != null) {
            // Autour de moi : ce qui est dans le cercle, les plus proches d'abord
            val (la, lo, km) = r
            val area = Overpass.around(la, lo, km)
            fun inside(lat: Double, lon: Double, slack: Double = 1.0) = Geo.distance(la, lo, lat, lon) <= km * 1000 * slack
            places.value = c.places(pk, area, max = 3000).filter { inside(it.lat, it.lon) }
            trails.value = c.trails(tk, area, max = 600).filter { inside(it.lat, it.lon, 1.15) }
            needSearch.value = false
            return
        }
        val v = view ?: return
        places.value = c.places(pk, v)
        trails.value = c.trails(tk, v)
        needSearch.value = !c.covered(pk.map(ExploreCache::placeKey) + tk.map(ExploreCache::trailKey), Overpass.clamp(v))
    }
    // Les recherches tournent dans la portée de l'appli : elles continuent écran quitté ou verrouillé,
    // et les résultats sont là au retour.
    val places = kotlinx.coroutines.flow.MutableStateFlow<List<Place>>(emptyList())
    val trails = kotlinx.coroutines.flow.MutableStateFlow<List<Trail>>(emptyList())
    val loadingPlaces = kotlinx.coroutines.flow.MutableStateFlow(false)
    val loadingTrails = kotlinx.coroutines.flow.MutableStateFlow(false)
    val error = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

/** Ouvrir Explorer réglé pour une activité (depuis « Débuter ») : ces catégories, cherchées à [km] autour de soi. */
data class ExplorePreset(val trails: Set<TrailKind>, val places: Set<PlaceKind>, val km: Int)
val explorePreset = kotlinx.coroutines.flow.MutableStateFlow<ExplorePreset?>(null)

/** Explorer : lieux de sport et itinéraires balisés autour de soi (OpenStreetMap). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreView(bottomPadding: androidx.compose.ui.unit.Dp) {
    val c = Palette.colors
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Notifications (Android 13+) : pour suivre la recherche autour de moi et savoir quand elle est finie
    val askNotif = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    // Explorer à l'écran : pas de notification « terminée » (et celle qui reste s'efface)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> { Around.onScreen = true; AroundService.clearDone(context) }
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> Around.onScreen = false
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); Around.onScreen = false }
    }
    var placeKinds by rememberSaveable { mutableStateOf(setOf(PlaceKind.GYM.key, PlaceKind.WORKOUT.key, PlaceKind.SKATE.key)) }
    var trailKinds by rememberSaveable { mutableStateOf(setOf(TrailKind.HIKING.key, TrailKind.MTB.key)) }
    val places by ExploreMemory.places.collectAsState()
    val trails by ExploreMemory.trails.collectAsState()
    val loadingPlaces by ExploreMemory.loadingPlaces.collectAsState()
    val loadingTrails by ExploreMemory.loadingTrails.collectAsState()
    val error by ExploreMemory.error.collectAsState()
    val aroundRunning by ExploreMemory.aroundRunning.collectAsState()
    val loading = loadingPlaces || loadingTrails || aroundRunning
    val needSearch by ExploreMemory.needSearch.collectAsState()
    val radius by ExploreMemory.radius.collectAsState()
    val progress by ExploreMemory.progress.collectAsState()
    var showKinds by remember { mutableStateOf(false) }
    var showAround by remember { mutableStateOf(false) }
    var aroundKm by rememberSaveable { mutableStateOf(20f) }
    val cache = remember { ExploreMemory.cache(context) }
    var cacheReady by remember { mutableStateOf(false) }
    var autoSearch by remember { mutableStateOf(false) }
    val pins = rememberPins()
    var askReset by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Picked?>(null) }
    var pickedGeom by remember { mutableStateOf<List<GeoPoint>>(emptyList()) }
    var map by remember { mutableStateOf<MapHandle?>(null) }
    var askOffline by remember { mutableStateOf<Bounds?>(null) }
    val offline by OfflineMaps.progress.collectAsState()
    fun search(h: MapHandle) {
        val m = ExploreMemory
        // Chercher dans la zone affichée : on quitte le mode « autour de moi »
        m.radius.value = null; m.aroundRunning.value = false; m.progress.value = null
        if (h.zoom < 9.5) { m.error.value = "Zoomez sur une ville ou une région pour chercher."; return }
        // Zone réellement fouillée (Overpass limite la taille) : c'est elle qui est retenue comme « déjà vue »
        val area = Overpass.clamp(h.visible())
        m.error.value = null
        val pk = PlaceKind.entries.filter { it.key in placeKinds }.toSet()
        val tk = TrailKind.entries.filter { it.key in trailKinds }.toSet()
        // Lieux et itinéraires en parallèle : chacun s'affiche dès qu'il arrive
        m.loadingPlaces.value = pk.isNotEmpty(); m.loadingTrails.value = tk.isNotEmpty()
        fun nothing() { if (!m.loadingPlaces.value && !m.loadingTrails.value && m.places.value.isEmpty() && m.trails.value.isEmpty() && m.error.value == null) m.error.value = "Rien trouvé ici pour ces catégories." }
        if (pk.isNotEmpty()) app.scope.launch(Dispatchers.IO) {
            runCatching { Overpass.places(pk, area) }.onSuccess { cache.putPlaces(pk, area, it) }.onFailure { m.error.value = it.message }
            m.loadingPlaces.value = false; m.show(); nothing()
        }
        if (tk.isNotEmpty()) app.scope.launch(Dispatchers.IO) {
            runCatching { Overpass.trails(tk, area) }.onSuccess { cache.putTrails(tk, area, it) }.onFailure { m.error.value = it.message }
            m.loadingTrails.value = false; m.show(); nothing()
        }
    }

    /**
     * Autour de moi, jusqu'à [km] : le cercle est découpé en cases (les serveurs refusent les très grandes zones),
     * fouillées une à une, les plus proches d'abord ; une case déjà fouillée ce mois-ci n'est pas redemandée.
     */
    fun searchAround(lat: Double, lon: Double, km: Double) {
        val m = ExploreMemory
        val pk = PlaceKind.entries.filter { it.key in placeKinds }.toSet()
        val tk = TrailKind.entries.filter { it.key in trailKinds }.toSet()
        if (pk.isEmpty() && tk.isEmpty()) { m.error.value = "Choisissez au moins une catégorie."; return }
        m.error.value = null
        m.radius.value = Triple(lat, lon, km)
        m.aroundRunning.value = true
        m.show()
        // Au premier plan (notification) : continue appli en fond ou écran verrouillé
        if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context,
                android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            askNotif.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        AroundService.start(context, Around.Request(lat, lon, km, pk, tk))
    }
    // Position, puis recherche autour (la position est demandée si besoin)
    fun aroundMe(km: Double) {
        if (!Recorder.hasPermission(context)) { ExploreMemory.error.value = "Autorisez la position pour chercher autour de vous."; return }
        var first = true
        currentLocation(context) { la, lo ->
            if (!first) return@currentLocation
            first = false
            map?.me(la, lo, null, c.accent)
            searchAround(la, lo, km)
        }
    }

    // Cercle de la recherche autour de moi
    LaunchedEffect(map, radius) {
        val h = map ?: return@LaunchedEffect
        val r = radius
        if (r == null) { h.remove("rayon"); return@LaunchedEffect }
        val (la, lo, km) = r
        val pts = (0..72).map { i ->
            val a = Math.toRadians(i * 5.0)
            val dLat = km / 111.2 * kotlin.math.cos(a)
            val dLon = km / (111.2 * kotlin.math.cos(Math.toRadians(la))) * kotlin.math.sin(a)
            GeoPoint(la + dLat, lo + dLon)
        }
        h.line("rayon", pts, c.accent, 2.5f, dashed = true, opacity = 0.8f)
        // Tout le cercle à l'écran (après le premier placement de la carte, qui sinon l'emporte)
        kotlinx.coroutines.delay(400)
        h.fit(Overpass.around(la, lo, km), intArrayOf(24, 150, 24, 160), animate = true)
    }

    // Ce qui a déjà été trouvé : lu une fois (fichier sur le téléphone), puis affiché tout de suite
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { cache.load() }
        cacheReady = true
    }
    // Catégories choisies : on montre ce qu'on connaît déjà, sans rechercher
    LaunchedEffect(placeKinds, trailKinds, cacheReady) {
        ExploreMemory.placeKinds = PlaceKind.entries.filter { it.key in placeKinds }.toSet()
        ExploreMemory.trailKinds = TrailKind.entries.filter { it.key in trailKinds }.toSet()
        if (cacheReady) ExploreMemory.show()
    }
    // Première position connue : on ne cherche que si la zone autour n'a pas déjà été fouillée récemment
    LaunchedEffect(autoSearch, cacheReady, map) {
        val h = map ?: return@LaunchedEffect
        if (!autoSearch || !cacheReady) return@LaunchedEffect
        autoSearch = false
        if (ExploreMemory.radius.value != null) return@LaunchedEffect
        ExploreMemory.view = h.visible()
        ExploreMemory.show()
        if (ExploreMemory.needSearch.value) search(h)
    }

    // Position : demandée une fois, pour centrer la carte autour de soi
    val askLocation = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { r ->
        var first = true
        if (r.values.any { it }) currentLocation(context) { la, lo -> map?.let { h -> h.me(la, lo, null, c.accent); if (first) { first = false; h.center(la, lo, 13.0, animate = false); autoSearch = true } } }
    }
    LaunchedEffect(Unit) {
        if (lastLocation(context) == null && !Recorder.hasPermission(context) && ExploreMemory.center == null)
            askLocation.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    // Venu de « Débuter » : catégories de l'activité, puis recherche autour de soi
    val preset by explorePreset.collectAsState()
    LaunchedEffect(preset, map, cacheReady) {
        val p = preset ?: return@LaunchedEffect
        if (map == null || !cacheReady) return@LaunchedEffect
        explorePreset.value = null
        trailKinds = p.trails.map { it.key }.toSet(); placeKinds = p.places.map { it.key }.toSet()
        ExploreMemory.trailKinds = p.trails; ExploreMemory.placeKinds = p.places
        aroundKm = p.km.toFloat()
        if (Recorder.hasPermission(context)) aroundMe(p.km.toDouble())
        else askLocation.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    // Repères sur la carte
    LaunchedEffect(map, places, trails, picked, pickedGeom) {
        val h = map ?: return@LaunchedEffect
        h.pins("trails", trails.map { Marker("t${it.relationId}", it.lat, it.lon, Color(it.kind.color), it.ref ?: it.name, icon = "pin-t-${it.kind.key}") }, pins)
        h.pins("places", places.map { Marker(it.id, it.lat, it.lon, Color(it.kind.color), it.name, icon = "pin-p-${it.kind.key}") }, pins)
        val p = picked
        if (p is Picked.T && pickedGeom.isNotEmpty()) h.line("picked", pickedGeom, Color(p.trail.kind.color), 5f) else h.remove("picked")
    }

    Box(Modifier.fillMaxSize()) {
        MvMap(Modifier.fillMaxSize(), dark = mapDark(), compassTopDp = 112,
            onReady = { h ->
                map = h
                val mem = ExploreMemory.center
                if (mem != null) {
                    h.map.moveCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(org.maplibre.android.geometry.LatLng(mem.first, mem.second), mem.third))
                    ExploreMemory.view = h.visible()
                    if (cacheReady) ExploreMemory.show()
                    // Retour sur la carte : le point de ma position est redessiné (sans recentrer)
                    currentLocation(context) { la, lo -> h.me(la, lo, null, c.accent) }
                } else {
                    h.center(46.6, 2.4, 5.0, animate = false)
                    var first = true
                    currentLocation(context) { la, lo ->
                        h.me(la, lo, null, c.accent)
                        if (first && ExploreMemory.radius.value == null) { first = false; h.center(la, lo, 13.0, animate = false); autoSearch = true }
                    }
                }
            },
            onMove = { h, idle ->
                if (idle) {
                    ExploreMemory.center = Triple(h.map.cameraPosition.target?.latitude ?: 0.0, h.map.cameraPosition.target?.longitude ?: 0.0, h.zoom)
                    ExploreMemory.view = h.visible()
                    if (cacheReady) ExploreMemory.show()
                }
            },
            onClick = { h, at ->
                val id = h.hit(at, "places", "trails")
                picked = when {
                    id == null -> null
                    id.startsWith("t") -> trails.firstOrNull { "t${it.relationId}" == id }?.let { Picked.T(it) }
                    else -> places.firstOrNull { it.id == id }?.let { Picked.P(it) }
                }
            })

        if (askReset) AlertDialog(
            onDismissRequest = { askReset = false }, containerColor = c.card,
            title = { Text("Réinitialiser Explorer ?", color = c.text) },
            text = { Text("Moni-sport oublie les lieux, itinéraires et zones déjà trouvés. Les prochaines recherches repartiront d'OpenStreetMap.", color = c.textSecondary) },
            confirmButton = { TextButton(onClick = {
                askReset = false
                cache.clear()
                ExploreMemory.error.value = null
                ExploreMemory.show()
                picked = null; pickedGeom = emptyList()
            }) { Text("Réinitialiser", color = c.bad) } },
            dismissButton = { TextButton(onClick = { askReset = false }) { Text("Annuler", color = c.text) } },
        )

        // Filtres : deux boutons (catégories cochées dans une feuille, recherche autour de moi)
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val n = trailKinds.size + placeKinds.size
                TopPill(Icons.Default.Tune, if (n == 0) "Catégories" else "Catégories · $n", on = false) { showKinds = true }
                val r = radius
                if (r != null) TopPill(Icons.Default.NearMe, "À ${r.third.roundToInt()} km", on = true, onClear = {
                    ExploreMemory.radius.value = null; ExploreMemory.aroundRunning.value = false; ExploreMemory.progress.value = null
                    ExploreMemory.error.value = null; ExploreMemory.show()
                }) { showAround = true }
                else TopPill(Icons.Default.NearMe, "Autour de moi", on = false) { showAround = true }
            }
            // Catégories choisies, en petit (la légende des repères)
            val chosen = TrailKind.entries.filter { it.key in trailKinds }.map { it.label to Color(it.color) } +
                PlaceKind.entries.filter { it.key in placeKinds }.map { it.label to Color(it.color) }
            if (chosen.isNotEmpty()) LazyRow(Modifier.padding(top = 6.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(chosen) { (label, color) ->
                    Row(Modifier.clip(CircleShape).background(c.card.copy(alpha = 0.92f)).clickable { showKinds = true }.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                        Text(" $label", style = MaterialTheme.typography.labelSmall, color = c.text)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                AnimatedVisibility((needSearch && cacheReady && radius == null) || loading, enter = fadeIn(), exit = fadeOut()) {
                    Row(Modifier.shadow(8.dp, CircleShape).clip(CircleShape).background(c.accent).clickable(enabled = !loading) { map?.let { search(it) } }
                        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = c.onAccent, strokeWidth = 2.dp)
                        else Icon(Icons.Default.Search, null, tint = c.onAccent, modifier = Modifier.size(18.dp))
                        Text(if (loading) "  Recherche dans OpenStreetMap…" + (progress?.let { " ($it)" } ?: "") else "  Chercher dans cette zone",
                            style = MaterialTheme.typography.labelLarge, color = c.onAccent)
                    }
                }
                Spacer(Modifier.weight(1f))
            }
            error?.let { e ->
                Text(e, style = MaterialTheme.typography.labelLarge, color = c.text, modifier = Modifier.align(Alignment.CenterHorizontally)
                    .shadow(4.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)).background(c.card).padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }

        // Boutons à droite : ma position, carte hors ligne
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundButton(Icons.Default.MyLocation, "Ma position") {
                currentLocation(context) { la, lo -> map?.me(la, lo, null, c.accent); map?.center(la, lo, 14.0) }
            }
            RoundButton(Icons.Default.DownloadForOffline, "Carte hors ligne") { map?.let { askOffline = it.visible() } }
            // Chercher à nouveau ici (nouveaux lieux dans OpenStreetMap…), ou tout oublier
            Box {
                var menu by remember { mutableStateOf(false) }
                RoundButton(Icons.Default.Refresh, "Actualiser ou réinitialiser") { menu = true }
                androidx.compose.material3.DropdownMenu(menu, { menu = false }, containerColor = c.card) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Chercher à nouveau ici", color = c.text) },
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = c.text) },
                        enabled = !loading,
                        onClick = { menu = false; map?.let { search(it) } })
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Chercher dans cette zone", color = c.text) },
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = c.text) },
                        enabled = !loading && radius != null,
                        onClick = { menu = false; map?.let { search(it) } })
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Réinitialiser Explorer", color = c.bad) },
                        leadingIcon = { Icon(Icons.Default.DeleteSweep, null, tint = c.bad) },
                        onClick = { menu = false; askReset = true })
                }
            }
        }

        // Bas : itinéraires trouvés, ou le détail de ce qui est touché
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = bottomPadding + 12.dp)) {
            offline?.let { p -> OfflineProgress(p) }
            when (val p = picked) {
                is Picked.P -> PlaceCard(p.place) { picked = null }
                is Picked.T -> {
                    LaunchedEffect(p.trail.relationId) {
                        pickedGeom = emptyList()
                        runCatching { Overpass.trailGeometry(p.trail.relationId) }.onSuccess { g ->
                            pickedGeom = g; map?.fit(g, intArrayOf(40, 130, 40, 330), animate = true)
                            // Relief (pour le dénivelé, la durée et les calories) : ajouté dès qu'il arrive
                            runCatching { Elevation.fill(g) }.getOrNull()?.takeIf { e -> e.any { it.ele != null } }?.let { pickedGeom = it }
                        }.onFailure { ExploreMemory.error.value = it.message }
                    }
                    TrailCard(p.trail, pickedGeom, onClose = { picked = null; pickedGeom = emptyList() }) { geom ->
                        scope.launch {
                            val r = app.geoStore.saveRoute(p.trail.name, p.trail.kind.kind, "osm:relation/${p.trail.relationId}", geom, p.trail.osmUrl, p.trail.description)
                            nav.push(Route.RouteDetail(r.id))
                        }
                    }
                }
                null -> if (trails.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(trails.take(40), key = { it.relationId }) { t -> TrailChipCard(t) { picked = Picked.T(t) } }
                }
            }
        }
    }

    askOffline?.let { b -> OfflineDialog(b) { askOffline = null } }

    if (showKinds) KindsSheet(trailKinds, placeKinds, onDismiss = {
        showKinds = false
        // Nouvelles catégories autour de moi : on complète la recherche (les cases déjà fouillées ne sont pas redemandées)
        radius?.let { (la, lo, km) -> searchAround(la, lo, km) }
    }) { t, p -> trailKinds = t; placeKinds = p }
    if (showAround) AroundSheet(aroundKm, aroundRunning, onKm = { aroundKm = it }, onDismiss = { showAround = false }) {
        showAround = false
        aroundMe(aroundKm.toDouble())
    }
}

/** Bouton du haut de la carte ; [onClear] : petite croix pour l'annuler. */
@Composable
private fun TopPill(icon: ImageVector, label: String, on: Boolean, onClear: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = Palette.colors
    Row(Modifier.shadow(4.dp, CircleShape).clip(CircleShape).background(if (on) c.accent else c.card).clickable(onClick = onClick)
        .padding(start = 12.dp, end = if (onClear != null) 4.dp else 14.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (on) c.onAccent else c.text, modifier = Modifier.size(18.dp))
        Text("  $label", style = MaterialTheme.typography.labelLarge, color = if (on) c.onAccent else c.text)
        if (onClear != null) Box(Modifier.padding(start = 4.dp).size(26.dp).clip(CircleShape).clickable(onClick = onClear), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Close, "Annuler", tint = if (on) c.onAccent else c.text, modifier = Modifier.size(16.dp))
        }
    }
}

/** Ce qu'on veut voir sur la carte : itinéraires balisés et lieux de sport, à cocher. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindsSheet(trails: Set<String>, places: Set<String>, onDismiss: () -> Unit, onChange: (Set<String>, Set<String>) -> Unit) {
    val c = Palette.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Que chercher ?", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
                TextButton(onClick = { onChange(TrailKind.entries.map { it.key }.toSet(), PlaceKind.entries.map { it.key }.toSet()) }) { Text("Tout", color = c.accent) }
                TextButton(onClick = { onChange(emptySet(), emptySet()) }) { Text("Rien", color = c.accent) }
            }
            Text("Itinéraires balisés", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            TrailKind.entries.forEach { k ->
                KindRow(k.label, trailIcon(k), Color(k.color), k.key in trails) { onChange(if (k.key in trails) trails - k.key else trails + k.key, places) }
            }
            Text("Lieux de sport", style = MaterialTheme.typography.labelLarge, color = c.textSecondary, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            PlaceKind.entries.forEach { k ->
                KindRow(k.label, placeIcon(k), Color(k.color), k.key in places) { onChange(trails, if (k.key in places) places - k.key else places + k.key) }
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) { Text("Voir sur la carte") }
        }
    }
}

@Composable
private fun KindRow(label: String, icon: ImageVector, color: Color, on: Boolean, onClick: () -> Unit) {
    val c = Palette.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        // Même pictogramme et même couleur que les repères sur la carte
        Box(Modifier.size(32.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Text(label, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f).padding(start = 14.dp))
        Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(if (on) c.accent else Color.Transparent)
            .then(if (on) Modifier else Modifier.border(2.dp, c.textSecondary, RoundedCornerShape(6.dp))), contentAlignment = Alignment.Center) {
            if (on) Icon(Icons.Default.Check, null, tint = c.onAccent, modifier = Modifier.size(18.dp))
        }
    }
}

/** Distance de la recherche autour de moi, de 1 à 100 km. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AroundSheet(km: Float, busy: Boolean, onKm: (Float) -> Unit, onDismiss: () -> Unit, onSearch: () -> Unit) {
    val c = Palette.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Autour de moi", style = MaterialTheme.typography.titleLarge, color = c.text)
            Text("Jusqu'à ${km.roundToInt()} km", style = MaterialTheme.typography.displaySmall, color = c.accent, modifier = Modifier.padding(top = 8.dp))
            Slider(value = km, onValueChange = { onKm(it.roundToInt().toFloat()) }, valueRange = 1f..100f,
                colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 10, 20, 50, 100).forEach { v ->
                    val on = km.roundToInt() == v
                    Text("$v km", style = MaterialTheme.typography.labelLarge, color = if (on) c.onAccent else c.text,
                        modifier = Modifier.clip(CircleShape).background(if (on) c.accent else c.background).clickable { onKm(v.toFloat()) }
                            .padding(horizontal = 12.dp, vertical = 7.dp))
                }
            }
            val tiles = remember(km) { Overpass.tiles(46.0, 2.0, km.toDouble()).size }
            Text(if (tiles > 1) "Une grande zone se cherche par morceaux ($tiles) : comptez une à quelques minutes la première fois. Ce qui est trouvé est gardé un mois."
                 else "Les catégories cochées, dans ce cercle. Ce qui est trouvé est gardé un mois.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 12.dp))
            Button(onClick = onSearch, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                Icon(Icons.Default.NearMe, null, modifier = Modifier.size(18.dp)); Text("  Chercher autour de moi")
            }
        }
    }
}

/** Pictogrammes des catégories (filtres et repères). */
private fun placeIcon(k: PlaceKind): ImageVector = when (k) {
    PlaceKind.GYM -> Icons.Default.FitnessCenter
    PlaceKind.WORKOUT -> Icons.Default.SportsGymnastics
    PlaceKind.SKATE -> Icons.Default.Skateboarding
    PlaceKind.POOL -> Icons.Default.Pool
    PlaceKind.CLIMB -> Icons.Default.Landscape
    PlaceKind.FIELD -> Icons.Default.SportsSoccer
    PlaceKind.TRACK -> Icons.Default.Stadium
    PlaceKind.PARK -> Icons.Default.Park
    PlaceKind.WATER -> Icons.Default.WaterDrop
}

private fun trailIcon(k: TrailKind): ImageVector = when (k) {
    TrailKind.HIKING -> Icons.Default.Hiking
    TrailKind.MTB -> Icons.Default.PedalBike
    TrailKind.BIKE -> Icons.Default.DirectionsBike
    TrailKind.RUNNING -> Icons.Default.DirectionsRun
}

/**
 * Repères de la carte, dessinés une fois : pastille de la couleur de la catégorie, liseré blanc, pictogramme blanc.
 * Les itinéraires ont une pastille carrée arrondie, les lieux une ronde : on les distingue d'un coup d'œil.
 */
@Composable
private fun rememberPins(): Map<String, android.graphics.Bitmap> {
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val specs = PlaceKind.entries.map { Triple("pin-p-${it.key}", Color(it.color), false) } +
        TrailKind.entries.map { Triple("pin-t-${it.key}", Color(it.color), true) }
    val painters = PlaceKind.entries.map { rememberVectorPainter(placeIcon(it)) } + TrailKind.entries.map { rememberVectorPainter(trailIcon(it)) }
    return remember(density) {
        specs.zip(painters).associate { (spec, painter) ->
            val (name, color, square) = spec
            val px = with(density) { 30.dp.toPx() }.roundToInt()
            val ring = with(density) { 2.5.dp.toPx() }
            val img = ImageBitmap(px, px)
            CanvasDrawScope().draw(density, dir, androidx.compose.ui.graphics.Canvas(img), Size(px.toFloat(), px.toFloat())) {
                val corner = if (square) CornerRadius(px * 0.28f) else CornerRadius(px / 2f)
                drawRoundRect(Color.White, cornerRadius = corner)
                drawRoundRect(color, topLeft = Offset(ring, ring), size = Size(px - 2 * ring, px - 2 * ring),
                    cornerRadius = CornerRadius(corner.x - ring * 0.8f))
                val ic = px * 0.56f
                translate((px - ic) / 2, (px - ic) / 2) { with(painter) { draw(Size(ic, ic), colorFilter = ColorFilter.tint(Color.White)) } }
            }
            name to img.asAndroidBitmap()
        }
    }
}

@Composable
private fun TrailChipCard(t: Trail, onClick: () -> Unit) {
    val c = Palette.colors
    Column(Modifier.width(220.dp).shadow(8.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(c.card)
        .clickable(onClick = onClick).padding(14.dp)) {
        Pill(t.kind.label, Color(t.kind.color))
        Text(t.name, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 2, modifier = Modifier.padding(top = 8.dp).heightIn(min = 40.dp))
        Text(listOfNotNull(t.distanceKm?.let { Fmt.num(it, 1) + " km" }, t.network, t.ref).joinToString(" · ").ifEmpty { "Itinéraire balisé" },
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SheetCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val c = Palette.colors
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().shadow(16.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp))
        .background(c.card).heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(18.dp), content = content)
}

@Composable
private fun TrailCard(t: Trail, geom: List<GeoPoint>, onClose: () -> Unit, onSave: (List<GeoPoint>) -> Unit) {
    val c = Palette.colors
    SheetCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Pill(t.kind.label, Color(t.kind.color))
                Text(t.name, style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(top = 8.dp))
            }
            Icon(Icons.Default.Close, "Fermer", tint = c.textSecondary, modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(4.dp))
        }
        val length = if (geom.isNotEmpty()) Geo.length(geom) / 1000 else t.distanceKm
        Text(listOfNotNull(length?.let { Fmt.num(it, 1) + " km" }, t.network, t.ref?.let { "réf. $it" },
            t.tags["roundtrip"]?.let { if (it == "yes") "boucle" else null }).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
        t.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.text, modifier = Modifier.padding(top = 8.dp), maxLines = 4) }
        t.tags["from"]?.let { f -> t.tags["to"]?.let { Text("De $f à $it", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp)) } }
        if (geom.isNotEmpty()) {
            val hasEle = geom.any { it.ele != null }
            if (!hasEle) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = c.accent)
                Text("  Calcul du dénivelé et de la durée…", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            } else {
                val (up, down) = remember(geom) { Geo.climb(geom) }
                val dist = remember(geom) { Geo.length(geom) }
                val effort by load(geom) { geoStore.effort(t.kind.kind, dist, up, down) }
                Text("D+ ${Fmt.num(up, 0)} m · D− ${Fmt.num(down, 0)} m", style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.padding(top = 10.dp))
                effort?.let { EffortSummary(it, t.kind.kind, Modifier.padding(top = 10.dp)) }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (geom.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.accent)
            Text("  Chargement du tracé…", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        } else Button(onClick = { onSave(geom) }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) { Text("Garder ce parcours et le voir") }
        Text("Itinéraire balisé d'OpenStreetMap. Le tracé peut être incomplet : vérifiez le balisage sur place.",
            style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun PlaceCard(p: Place, onClose: () -> Unit) {
    val c = Palette.colors
    val context = LocalContext.current
    val here = remember { lastLocation(context) }
    SheetCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Pill(p.kind.label.removeSuffix("s"), Color(p.kind.color))
                Text(p.title, style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(top = 8.dp))
                here?.let { (la, lo) ->
                    val d = Geo.distance(la, lo, p.lat, p.lon)
                    Text("À " + (if (d < 1000) Fmt.num(d, 0) + " m" else Fmt.num(d / 1000, 1) + " km") + " de vous",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
            Icon(Icons.Default.Close, "Fermer", tint = c.textSecondary, modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(4.dp))
        }
        Spacer(Modifier.height(10.dp))
        p.facts().forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(k, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.width(110.dp))
                Text(v, style = MaterialTheme.typography.bodySmall, color = c.text, modifier = Modifier.weight(1f))
            }
        }
        if (app.monivie.geo.Topo.isSite(p)) {
            // Toutes les voies gardées autour du site (la carte n'en affiche qu'une partie)
            val routes by androidx.compose.runtime.produceState(emptyList<app.monivie.geo.Topo.Route>(), p) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val cache = ExploreMemory.cache(context).also { it.load() }
                    app.monivie.geo.Topo.routesNear(p, cache.places(listOf(PlaceKind.CLIMB), Overpass.around(p.lat, p.lon, 0.5), max = Int.MAX_VALUE))
                }
            }
            if (routes.isNotEmpty()) {
                var more by remember(p) { mutableStateOf(false) }
                Text("Voies (${routes.size})", style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.padding(top = 10.dp))
                (if (more) routes else routes.take(10)).forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(r.grade ?: "?", style = MaterialTheme.typography.bodySmall, color = c.accent, modifier = Modifier.width(64.dp))
                        Text(r.name, style = MaterialTheme.typography.bodySmall, color = c.text, modifier = Modifier.weight(1f), maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(listOfNotNull(r.lengthM?.let { "$it m" }, r.bolts?.let { "$it dég." }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                if (routes.size > 10 && !more) Text("Voir les ${routes.size - 10} autres", style = MaterialTheme.typography.labelLarge, color = c.accent,
                    modifier = Modifier.clickable { more = true }.padding(vertical = 6.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(Icons.Default.Directions, "Y aller", Modifier.weight(1f)) {
                val label = Uri.encode(p.title)
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}($label)"))) }
                    .onFailure { toast(context, "Aucune appli de cartes installée (Organic Maps, OsmAnd…).") }
            }
            p.website?.let { url -> ActionButton(Icons.Default.OpenInNew, "Site", Modifier.weight(1f)) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (url.startsWith("http")) url else "https://$url"))) }
            } }
            p.phone?.let { tel -> ActionButton(Icons.Default.Phone, "Appeler", Modifier.weight(1f)) {
                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + tel.replace(" ", "")))) }
            } }
        }
        Text("Données OpenStreetMap, modifiables par tous : une info manque ou est fausse ? Corrigez-la sur openstreetmap.org.",
            style = MaterialTheme.typography.labelSmall, color = c.textSecondary,
            modifier = Modifier.padding(top = 10.dp).clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.osmUrl))) } })
    }
}

@Composable
private fun OfflineProgress(p: OfflineMaps.Progress) {
    val c = Palette.colors
    Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 10.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(18.dp))
        .clip(RoundedCornerShape(18.dp)).background(c.card).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.DownloadForOffline, null, tint = c.accent, modifier = Modifier.size(20.dp))
            Text(when {
                p.error != null -> "  " + p.error
                p.finished -> "  « ${p.name} » disponible hors ligne (" + Fmt.num(p.bytes / 1_048_576.0, 1) + " Mo)"
                else -> "  Téléchargement de « ${p.name} »… " + Fmt.num(p.bytes / 1_048_576.0, 1) + " Mo"
            }, style = MaterialTheme.typography.labelLarge, color = if (p.error != null) c.bad else c.text, modifier = Modifier.weight(1f))
            if (p.finished) Icon(Icons.Default.Close, "Fermer", tint = c.textSecondary, modifier = Modifier.clip(CircleShape).clickable { OfflineMaps.clearProgress() }.padding(2.dp))
        }
        if (!p.finished) LinearProgressIndicator(progress = { if (p.required > 0) p.done.toFloat() / p.required else 0f },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = c.accent, trackColor = c.field)
    }
}

@Composable
private fun OfflineDialog(b: Bounds, onDismiss: () -> Unit) {
    val c = Palette.colors
    val context = LocalContext.current
    val app = LocalApp.current
    val tiles = remember(b) { OfflineMaps.tileCount(b) }
    var name by remember { mutableStateOf("Zone du " + Fmt.dayShort(LocalDate.now())) }
    val tooBig = tiles > OfflineMaps.MAX_TILES
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = c.card,
        title = { Text("Garder cette carte hors ligne") },
        text = {
            Column {
                Text(if (tooBig) "La zone affichée est trop grande ($tiles tuiles, 3 000 au plus). Zoomez un peu, puis recommencez : vous pouvez garder plusieurs zones."
                else "La zone affichée sera utilisable sans réseau, jusqu'au niveau des chemins ($tiles tuiles, quelques dizaines de Mo au plus).",
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                if (!tooBig) OutlinedTextField(name, { name = it }, label = { Text("Nom") }, singleLine = true, modifier = Modifier.padding(top = 12.dp))
                Text("Pour tout un pays, l'appli Organic Maps (libre) est idéale : vos parcours s'y ouvrent en un geste.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
            }
        },
        confirmButton = {
            if (!tooBig) TextButton(onClick = {
                onDismiss()
                app.scope.launch { OfflineMaps.download(context, name.ifBlank { "Zone" }, b) }
            }) { Text("Télécharger", color = c.accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (tooBig) "OK" else "Annuler", color = c.textSecondary) } },
    )
}

/** Dernière position connue (GPS ou réseau), sans allumer le GPS. */
@SuppressLint("MissingPermission")
fun lastLocation(context: Context): Pair<Double, Double>? {
    if (!Recorder.hasPermission(context) && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        != android.content.pm.PackageManager.PERMISSION_GRANTED) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val l = runCatching {
        lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
    }.getOrNull() ?: return null
    return l.latitude to l.longitude
}

/** Position actuelle (une seule mesure, GPS ou réseau) ; [onFix] est rappelée sur le fil principal. */
@SuppressLint("MissingPermission")
fun currentLocation(context: Context, onFix: (Double, Double) -> Unit) {
    lastLocation(context)?.let { (la, lo) -> onFix(la, lo) }
    if (!Recorder.hasPermission(context) && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        != android.content.pm.PackageManager.PERMISSION_GRANTED) return
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = lm.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }
    var done = false
    for (p in providers) runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            lm.getCurrentLocation(p, null, context.mainExecutor) { l -> if (l != null && !done) { done = true; onFix(l.latitude, l.longitude) } }
        } else {
            @Suppress("DEPRECATION")
            lm.requestSingleUpdate(p, { l -> if (!done) { done = true; onFix(l.latitude, l.longitude) } }, android.os.Looper.getMainLooper())
        }
    }
}
