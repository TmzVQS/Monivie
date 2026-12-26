package app.monivie.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AColor
import android.view.Gravity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.monivie.geo.Bounds
import app.monivie.ui.Palette
import app.monivie.geo.GeoPoint
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory as P
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Fonds de carte OpenFreeMap (OpenStreetMap, gratuits, sans clé ni compte). */
object MapStyles {
    const val LIGHT = "https://tiles.openfreemap.org/styles/liberty"
    const val DARK = "https://tiles.openfreemap.org/styles/dark"
    fun url(dark: Boolean) = if (dark) DARK else LIGHT

    private var ready = false
    fun init(context: Context) {
        if (ready) return
        MapLibre.getInstance(context.applicationContext)
        ready = true
    }
}

fun Color.hex(): String = String.format("#%06X", 0xFFFFFF and toArgb())

/** Accès simple à une carte chargée : tracés, repères, cadrage. */
class MapHandle(val map: MapLibreMap, val style: Style, private val density: Float, val dark: Boolean) {
    /** Faux une fois la carte fermée ou son fond remplacé : une position GPS arrivée en retard ne touche plus à rien. */
    @Volatile var alive = true

    private fun source(id: String, fc: FeatureCollection) {
        val s = style.getSourceAs<GeoJsonSource>(id)
        if (s == null) style.addSource(GeoJsonSource(id, fc)) else s.setGeoJson(fc)
    }

    private fun add(layer: Layer, below: String? = null) {
        if (style.getLayer(layer.id) != null) return
        if (below != null && style.getLayer(below) != null) style.addLayerBelow(layer, below) else style.addLayer(layer)
    }

    /** Tracé d'une trace ou d'un parcours, avec un liseré pour ressortir sur la carte. */
    fun line(id: String, points: List<GeoPoint>, color: Color, width: Float = 5f, dashed: Boolean = false, opacity: Float = 1f) {
        if (!alive) return
        val fc = FeatureCollection.fromFeatures(points.groupBy { it.seg }.values.filter { it.size >= 2 }.map { seg ->
            Feature.fromGeometry(LineString.fromLngLats(seg.map { Point.fromLngLat(it.lon, it.lat) }))
        })
        source(id, fc)
        add(LineLayer("$id-casing", id).withProperties(
            P.lineColor(if (dark) "#0E1114" else "#FFFFFF"), P.lineWidth(width + 3f), P.lineOpacity(opacity * 0.9f),
            P.lineCap(Property.LINE_CAP_ROUND), P.lineJoin(Property.LINE_JOIN_ROUND),
        ), "me-halo")
        add(LineLayer(id, id).withProperties(
            P.lineColor(color.hex()), P.lineWidth(width), P.lineOpacity(opacity),
            P.lineCap(Property.LINE_CAP_ROUND), P.lineJoin(Property.LINE_JOIN_ROUND),
            *(if (dashed) arrayOf(P.lineDasharray(arrayOf(1.5f, 1.5f))) else emptyArray()),
        ), "me-halo")
    }

    fun remove(id: String) {
        if (!alive) return
        listOf("$id-label", id, "$id-casing", "$id-halo").forEach { l -> style.getLayer(l)?.let { style.removeLayer(it) } }
        style.getSource(id)?.let { style.removeSource(it) }
    }

    /**
     * Repères ronds colorés. Chaque repère : identifiant, position, couleur, nom (affiché de près).
     */
    fun markers(id: String, items: List<Marker>, radius: Float = 7f, labels: Boolean = true) {
        if (!alive) return
        val fc = FeatureCollection.fromFeatures(items.map { m ->
            Feature.fromGeometry(Point.fromLngLat(m.lon, m.lat)).apply {
                addStringProperty("id", m.id); addStringProperty("color", m.color.hex()); addStringProperty("name", m.label.orEmpty())
            }
        })
        source(id, fc)
        add(CircleLayer(id, id).withProperties(
            P.circleColor(Expression.get("color")), P.circleRadius(radius),
            P.circleStrokeColor(if (dark) "#0E1114" else "#FFFFFF"), P.circleStrokeWidth(2.5f),
        ))
        if (labels) add(SymbolLayer("$id-label", id).withProperties(
            P.textField(Expression.get("name")), P.textFont(arrayOf("Noto Sans Regular")), P.textSize(11.5f),
            P.textOffset(arrayOf(0f, 1.3f)), P.textAnchor(Property.TEXT_ANCHOR_TOP), P.textOptional(true),
            P.textColor(if (dark) "#F2F4F7" else "#14171A"), P.textHaloColor(if (dark) "#0E1114" else "#FFFFFF"), P.textHaloWidth(1.4f),
        ).withFilter(Expression.gte(Expression.zoom(), Expression.literal(13.5f))))
    }

    /**
     * Repères à icône (pastille de couleur avec un pictogramme blanc), nom affiché de près.
     * [images] : pictogrammes par nom, ajoutés au fond de carte s'il ne les a pas encore.
     */
    fun pins(id: String, items: List<Marker>, images: Map<String, android.graphics.Bitmap>) {
        if (!alive) return
        images.forEach { (k, b) -> if (style.getImage(k) == null) style.addImage(k, b) }
        val fc = FeatureCollection.fromFeatures(items.map { m ->
            Feature.fromGeometry(Point.fromLngLat(m.lon, m.lat)).apply {
                addStringProperty("id", m.id); addStringProperty("icon", m.icon.orEmpty()); addStringProperty("name", m.label.orEmpty())
            }
        })
        source(id, fc)
        add(SymbolLayer(id, id).withProperties(
            // De loin, les repères qui se chevauchent s'effacent (les premiers, les plus proches, restent) ; tous dès le zoom 12
            P.iconImage(Expression.get("icon")),
            P.iconAllowOverlap(Expression.step(Expression.zoom(), Expression.literal(false), Expression.stop(12, true))),
            P.iconIgnorePlacement(Expression.step(Expression.zoom(), Expression.literal(false), Expression.stop(12, true))),
        ))
        add(SymbolLayer("$id-label", id).withProperties(
            P.textField(Expression.get("name")), P.textFont(arrayOf("Noto Sans Regular")), P.textSize(12f),
            P.textOffset(arrayOf(0f, 1.4f)), P.textAnchor(Property.TEXT_ANCHOR_TOP), P.textOptional(true),
            P.textColor(if (dark) "#F2F4F7" else "#14171A"), P.textHaloColor(if (dark) "#0E1114" else "#FFFFFF"), P.textHaloWidth(1.6f),
        ).withFilter(Expression.gte(Expression.zoom(), Expression.literal(13.5f))))
    }

    /** Ma position : point de couleur, halo de précision. */
    fun me(lat: Double, lon: Double, accuracy: Double?, color: Color) {
        if (!alive) return
        val f = Feature.fromGeometry(Point.fromLngLat(lon, lat)).apply { addNumberProperty("acc", accuracy ?: 0.0) }
        source("me", FeatureCollection.fromFeature(f))
        // Rayon du halo en pixels = précision (m) / mètres par pixel au niveau de zoom actuel
        val metersPerPx = 156543.03392 * Math.cos(Math.toRadians(lat)) / Math.pow(2.0, map.cameraPosition.zoom) / density
        val r = ((accuracy ?: 0.0) / metersPerPx).toFloat().coerceIn(0f, 120f)
        val halo = style.getLayerAs<CircleLayer>("me-halo")
        if (halo == null) {
            add(CircleLayer("me-halo", "me").withProperties(P.circleColor(color.hex()), P.circleOpacity(0.15f), P.circleRadius(r)))
            add(CircleLayer("me", "me").withProperties(
                P.circleColor(color.hex()), P.circleRadius(8f), P.circleStrokeColor("#FFFFFF"), P.circleStrokeWidth(3f),
            ))
        } else halo.setProperties(P.circleRadius(r))
    }

    /** Cadre sur des points ; marges en dp dans l'ordre gauche, haut, droite, bas. */
    fun fit(points: List<GeoPoint>, paddingDp: IntArray = intArrayOf(48, 48, 48, 48), animate: Boolean = false) {
        if (points.isEmpty()) return
        val b = Bounds.of(points)!!
        fit(b, paddingDp, animate)
    }

    fun fit(b: Bounds, paddingDp: IntArray = intArrayOf(48, 48, 48, 48), animate: Boolean = false) {
        if (!alive) return
        if (b.north - b.south < 0.0005 && b.east - b.west < 0.0005) { center(b.centerLat, b.centerLon, 15.0, animate); return }
        val bounds = LatLngBounds.from(b.north, b.east, b.south, b.west)
        val px = paddingDp.map { (it * density).toInt() }
        val u = CameraUpdateFactory.newLatLngBounds(bounds, px[0], px[1], px[2], px[3])
        if (animate) map.animateCamera(u, 600) else map.moveCamera(u)
    }

    /** [bottomPx] : hauteur cachée par un panneau en bas ; le point est centré dans la partie visible. */
    fun center(lat: Double, lon: Double, zoom: Double? = null, animate: Boolean = true, bottomPx: Int = 0) {
        if (!alive) return
        val u = if (bottomPx > 0) CameraUpdateFactory.newCameraPosition(org.maplibre.android.camera.CameraPosition.Builder(map.cameraPosition).target(LatLng(lat, lon))
            .zoom(zoom ?: map.cameraPosition.zoom).padding(0.0, 0.0, 0.0, bottomPx.toDouble()).build())
        else if (zoom != null) CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), zoom) else CameraUpdateFactory.newLatLng(LatLng(lat, lon))
        if (animate) map.animateCamera(u, 500) else map.moveCamera(u)
    }

    fun visible(): Bounds {
        val r = map.projection.visibleRegion.latLngBounds
        return Bounds(r.latitudeSouth, r.longitudeWest, r.latitudeNorth, r.longitudeEast)
    }

    val zoom: Double get() = map.cameraPosition.zoom

    /** Identifiant du repère touché (couche [layer]) près de l'écran au point touché, ou null. */
    fun hit(at: LatLng, vararg layers: String): String? {
        val pt = map.projection.toScreenLocation(at)
        val r = 14 * density
        val box = android.graphics.RectF(pt.x - r, pt.y - r, pt.x + r, pt.y + r)
        return map.queryRenderedFeatures(box, *layers).firstOrNull()?.getStringProperty("id")
    }
}

data class Marker(val id: String, val lat: Double, val lon: Double, val color: Color, val label: String? = null, val icon: String? = null)

/** Fond de carte sombre quand l'appli est en thème sombre. */
@Composable
fun mapDark(): Boolean = Palette.colors.isDark

/**
 * Le style sombre d'OpenFreeMap est presque noir : routes #181818 sur fond #0C0C0C, on ne les distingue pas.
 * On garde le style (et les cartes hors ligne téléchargées avec), mais avec des couleurs de nuit plus lisibles :
 * fond gris-bleu, routes nettement plus claires, eau bleue, parcs et bois verts.
 */
private val NIGHT: Map<String, List<Pair<String, String>>> = mapOf(
    "background" to listOf("background-color" to "#1E232A"),
    "water" to listOf("fill-color" to "#173049"),
    "waterway" to listOf("line-color" to "#1F4566"),
    "landcover_ice_shelf" to listOf("fill-color" to "#2A3038"),
    "landcover_glacier" to listOf("fill-color" to "#2A3038"),
    "landuse_residential" to listOf("fill-color" to "#232930"),
    "landcover_wood" to listOf("fill-color" to "#1E3426"),
    "landuse_park" to listOf("fill-color" to "#213D2B"),
    "building" to listOf("fill-color" to "#2C323A", "fill-outline-color" to "#394049"),
    "aeroway-taxiway" to listOf("line-color" to "#3A414A"),
    "aeroway-runway-casing" to listOf("line-color" to "#4A525C"),
    "aeroway-area" to listOf("fill-color" to "#262C33"),
    "aeroway-runway" to listOf("line-color" to "#3A414A"),
    "road_area_pier" to listOf("fill-color" to "#2A3038"),
    "road_pier" to listOf("line-color" to "#3A414A"),
    "highway_path" to listOf("line-color" to "#5E6875"),
    "highway_minor" to listOf("line-color" to "#434B56"),
    "highway_major_casing" to listOf("line-color" to "#5F6875"),
    "highway_major_inner" to listOf("line-color" to "#4C5561"),
    "highway_major_subtle" to listOf("line-color" to "#434B56"),
    "highway_motorway_casing" to listOf("line-color" to "#75694F"),
    "highway_motorway_inner" to listOf("line-color" to "#5E553F"),
    "highway_motorway_subtle" to listOf("line-color" to "#4A4535"),
    "railway_transit" to listOf("line-color" to "#4A5059"),
    "railway_minor" to listOf("line-color" to "#4A5059"),
    "railway" to listOf("line-color" to "#4A5059"),
    "railway_transit_dashline" to listOf("line-color" to "#1E232A"),
    "railway_minor_dashline" to listOf("line-color" to "#1E232A"),
    "railway_dashline" to listOf("line-color" to "#1E232A"),
    "water_name" to listOf("text-color" to "#7FA7C9", "text-halo-color" to "#173049"),
    "highway_name_other" to listOf("text-color" to "#A9B0BA", "text-halo-color" to "#1E232A"),
    "highway_name_motorway" to listOf("text-color" to "#C2B9A4"),
    "boundary_state" to listOf("line-color" to "#5A616B"),
    "boundary_country_z0-4" to listOf("line-color" to "#6A717B"),
    "boundary_country_z5-" to listOf("line-color" to "#6A717B"),
) + listOf("place_other", "place_suburb", "place_village", "place_town", "place_city", "place_city_large", "place_state",
    "place_country_other", "place_country_minor", "place_country_major").associateWith { listOf("text-color" to "#C9CFD6") }

private fun soften(style: Style) {
    for ((id, props) in NIGHT) {
        val layer = style.getLayer(id) ?: continue
        // Une couche qui n'a pas la propriété (style modifié chez OpenFreeMap) est simplement laissée telle quelle
        runCatching { layer.setProperties(*props.map { (k, v) -> org.maplibre.android.style.layers.PropertyValue(k, v) }.toTypedArray()) }
    }
}

/**
 * Carte MapLibre dans Compose. [onReady] est rappelée à chaque fond chargé (et au changement
 * clair/sombre : les couches sont à redessiner).
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun MvMap(
    modifier: Modifier = Modifier,
    dark: Boolean,
    interactive: Boolean = true,
    compassTopDp: Int = 12,
    /** Suivi d'une position : 20 images par seconde suffisent et économisent la batterie. */
    calm: Boolean = false,
    onReady: (MapHandle) -> Unit,
    onMove: ((MapHandle, Boolean) -> Unit)? = null,
    onClick: ((MapHandle, LatLng) -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val ready by rememberUpdatedState(onReady)
    val move by rememberUpdatedState(onMove)
    val click by rememberUpdatedState(onClick)
    var handle by remember { mutableStateOf<MapHandle?>(null) }
    val wired = remember { booleanArrayOf(false) }
    val view = remember {
        MapStyles.init(context)
        // TextureView plutôt que SurfaceView : la carte suit les fondus entre écrans et le défilement,
        // au lieu de rester affichée par-dessus un instant en changeant d'onglet
        MapView(context, org.maplibre.android.maps.MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(null) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onResume()
        onDispose {
            lifecycle.removeObserver(obs)
            handle?.alive = false
            view.onPause(); view.onStop(); view.onDestroy()
        }
    }
    LaunchedEffect(calm) { view.setMaximumFps(if (calm) 20 else 120) }
    LaunchedEffect(dark) {
        view.getMapAsync { map ->
            map.uiSettings.apply {
                isLogoEnabled = false
                isAttributionEnabled = true
                attributionGravity = Gravity.BOTTOM or Gravity.START
                setAttributionMargins((8 * density).toInt(), 0, 0, (6 * density).toInt())
                setCompassMargins(0, (compassTopDp * density).toInt(), (12 * density).toInt(), 0)
                isRotateGesturesEnabled = interactive
                isScrollGesturesEnabled = interactive
                isZoomGesturesEnabled = interactive
                isTiltGesturesEnabled = false
                isDoubleTapGesturesEnabled = interactive
            }
            handle?.alive = false
            map.setStyle(Style.Builder().fromUri(MapStyles.url(dark))) { style ->
                if (dark) soften(style)
                val h = MapHandle(map, style, density, dark)
                handle = h
                ready(h)
            }
            if (wired[0]) return@getMapAsync
            wired[0] = true
            map.addOnCameraIdleListener { handle?.let { h -> move?.invoke(h, true) } }
            map.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) handle?.let { h -> move?.invoke(h, false) }
            }
            map.addOnMapClickListener { at -> handle?.let { h -> click?.invoke(h, at) }; false }
        }
    }
    AndroidView({ view }, modifier)
}

/** Couleur Android d'une couleur Compose (pour les rares API qui en veulent une). */
fun Color.argb(): Int = AColor.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())
