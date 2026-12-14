package app.monivie.geo

import android.content.Context
import app.monivie.net.Http
import app.monivie.ui.map.MapStyles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Dispatcher
import org.json.JSONObject
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * Cartes hors ligne : une zone choisie sur la carte, enregistrée sur le téléphone (fond clair et
 * sombre). Règles d'OpenFreeMap respectées : au plus 3 000 tuiles et 50 Mo par téléchargement,
 * 4 requêtes à la fois, et l'appli se nomme (User-Agent).
 */
object OfflineMaps {
    const val MAX_TILES = 3000
    const val MAX_BYTES = 50L * 1024 * 1024
    private const val MIN_ZOOM = 6.0
    private const val MAX_ZOOM = 14.0

    data class Zone(val group: String, val name: String, val created: Long, val bounds: Bounds, val bytes: Long, val complete: Boolean, val regions: List<OfflineRegion>)
    data class Progress(val name: String, val done: Long, val required: Long, val bytes: Long, val error: String? = null, val finished: Boolean = false)

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()

    /** Client des cartes : nom de l'appli et 4 requêtes à la fois au plus. */
    fun configureHttp() {
        val client = Http.client.newBuilder()
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = 4; maxRequests = 8 })
            .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", Http.userAgent + " (Android)").build()) }
            .build()
        HttpRequestUtil.setOkHttpClient(client)
    }

    /** Nombre de tuiles d'une zone, du zoom 6 au zoom 14. */
    fun tileCount(b: Bounds): Long {
        var n = 0L
        for (z in MIN_ZOOM.toInt()..MAX_ZOOM.toInt()) {
            val (x0, y0) = tile(b.north, b.west, z); val (x1, y1) = tile(b.south, b.east, z)
            n += (x1 - x0 + 1).toLong() * (y1 - y0 + 1).toLong()
        }
        return n
    }

    private fun tile(lat: Double, lon: Double, z: Int): Pair<Int, Int> {
        val n = 1 shl z
        val x = floor((lon + 180) / 360 * n).toInt().coerceIn(0, n - 1)
        val r = Math.toRadians(lat.coerceIn(-85.0, 85.0))
        val y = floor((1 - ln(tan(r) + 1 / Math.cos(r)) / PI) / 2 * n).toInt().coerceIn(0, n - 1)
        return x to y
    }

    private fun manager(c: Context): OfflineManager {
        MapStyles.init(c)
        return OfflineManager.getInstance(c.applicationContext).apply { setOfflineMapboxTileCountLimit(MAX_TILES.toLong()) }
    }

    suspend fun zones(c: Context): List<Zone> {
        val regions = suspendCancellableCoroutine { cont ->
            manager(c).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
                override fun onList(offlineRegions: Array<OfflineRegion>?) = cont.resume(offlineRegions?.toList().orEmpty())
                override fun onError(error: String) = cont.resume(emptyList())
            })
        }
        return regions.groupBy { meta(it).optString("group", it.id.toString()) }.map { (group, list) ->
            val m = meta(list.first())
            var bytes = 0L; var complete = true
            for (r in list) {
                val s = status(r)
                bytes += s?.completedResourceSize ?: 0
                if (s?.isComplete != true) complete = false
            }
            val b = (list.first().definition as? OfflineTilePyramidRegionDefinition)?.bounds
            Zone(group, m.optString("name", "Zone"), m.optLong("created"),
                b?.let { Bounds(it.latitudeSouth, it.longitudeWest, it.latitudeNorth, it.longitudeEast) } ?: Bounds(0.0, 0.0, 0.0, 0.0),
                bytes, complete, list)
        }.sortedByDescending { it.created }
    }

    private fun meta(r: OfflineRegion) = runCatching { JSONObject(String(r.metadata)) }.getOrDefault(JSONObject())

    private suspend fun status(r: OfflineRegion): OfflineRegionStatus? = suspendCancellableCoroutine { cont ->
        r.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
            override fun onStatus(status: OfflineRegionStatus?) = cont.resume(status)
            override fun onError(error: String?) = cont.resume(null)
        })
    }

    suspend fun delete(z: Zone) {
        for (r in z.regions) suspendCancellableCoroutine { cont ->
            r.setDownloadState(OfflineRegion.STATE_INACTIVE)
            r.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                override fun onDelete() = cont.resume(Unit)
                override fun onError(error: String) = cont.resume(Unit)
            })
        }
    }

    /** Télécharge une zone (fond clair puis sombre : les tuiles sont communes, seul le style change). */
    suspend fun download(c: Context, name: String, b: Bounds): Boolean {
        val group = System.currentTimeMillis().toString()
        val density = c.resources.displayMetrics.density
        var total = 0L
        for ((i, style) in listOf(MapStyles.LIGHT, MapStyles.DARK).withIndex()) {
            val def = OfflineTilePyramidRegionDefinition(style, LatLngBounds.from(b.north, b.east, b.south, b.west), MIN_ZOOM, MAX_ZOOM, density)
            val meta = JSONObject().put("name", name).put("group", group).put("created", System.currentTimeMillis()).put("style", style)
            val region = suspendCancellableCoroutine<OfflineRegion?> { cont ->
                manager(c).createOfflineRegion(def, meta.toString().toByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
                    override fun onCreate(offlineRegion: OfflineRegion) = cont.resume(offlineRegion)
                    override fun onError(error: String) = cont.resume(null)
                })
            } ?: run { _progress.value = Progress(name, 0, 0, 0, "Impossible de créer la zone.", true); return false }
            val ok = suspendCancellableCoroutine<Boolean> { cont ->
                var done = false
                fun end(result: Boolean, error: String? = null) {
                    if (done) return
                    done = true
                    region.setObserver(null)
                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    if (error != null) _progress.value = _progress.value?.copy(error = error, finished = true)
                    cont.resume(result)
                }
                region.setObserver(object : OfflineRegion.OfflineRegionObserver {
                    override fun onStatusChanged(status: OfflineRegionStatus) {
                        val bytes = total + status.completedResourceSize
                        // Le second style ne retélécharge presque rien : la progression suit le premier
                        if (i == 0) _progress.value = Progress(name, status.completedResourceCount, status.requiredResourceCount, bytes)
                        // Plafond d'OpenFreeMap : sur les tuiles (les polices et icônes de la carte ne se téléchargent qu'une fois)
                        if (status.completedTileSize > MAX_BYTES) { end(false, "Zone trop lourde (plus de 50 Mo de carte) : choisissez une zone plus petite."); return }
                        if (status.isComplete) { total = bytes; end(true) }
                    }
                    override fun onError(error: OfflineRegionError) {
                        // Erreurs passagères (réseau) : MapLibre réessaie tout seul
                        if (error.reason == OfflineRegionError.REASON_NOT_FOUND) return
                    }
                    override fun mapboxTileCountLimitExceeded(limit: Long) = end(false, "Zone trop grande (plus de $limit tuiles) : zoomez davantage.")
                })
                region.setDownloadState(OfflineRegion.STATE_ACTIVE)
                cont.invokeOnCancellation { end(false) }
            }
            if (!ok) {
                runCatching { suspendCancellableCoroutine { cont -> region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                    override fun onDelete() = cont.resume(Unit); override fun onError(error: String) = cont.resume(Unit) }) } }
                return false
            }
        }
        _progress.value = _progress.value?.copy(finished = true, bytes = total)
        return true
    }

    fun clearProgress() { _progress.value = null }
}
