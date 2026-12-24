package app.monivie.geo

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import btools.routingapp.IBRouterService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume

/**
 * Calcul d'itinéraire hors ligne avec l'appli BRouter (libre, F-Droid / Google Play), si elle est installée
 * et a téléchargé les données de la région : le même moteur que brouter.de, mais sur le téléphone, sans réseau.
 */
object BRouterLocal {
    private const val PKG = "btools.routingapp"

    fun installed(c: Context) = runCatching { c.packageManager.getPackageInfo(PKG, 0) }.isSuccess

    /** Profils de repli quand celui demandé n'est pas dans BRouter (il en fournit une dizaine). */
    internal fun profiles(p: String) = (listOf(p) + when (p) {
        "mtb" -> listOf("trekking")
        "hiking-beta" -> listOf("shortest")
        "hiking-mountain" -> listOf("shortest")
        "skating" -> listOf("trekking")
        else -> listOf("trekking")
    }).distinct()

    /** Profils que l'appli BRouter ne fournit pas (ceux de brouter.de), livrés avec Moni-sport. */
    private fun bundled(c: Context, p: String): String? =
        runCatching { c.assets.open("brouter/$p.brf").bufferedReader().use { it.readText() } }.getOrNull()

    /** GeoJSON de l'itinéraire passant par [lonlats] (« lon,lat|lon,lat… »), ou null si BRouter n'a pas pu. */
    suspend fun route(c: Context, lonlats: String, profile: String): String? {
        if (!installed(c)) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                withTimeout(90_000) {
                    withService(c) { s ->
                        for (p in profiles(profile)) {
                            val r = s.getTrackFromParams(Bundle().apply {
                                putString("lonlats", lonlats); putString("profile", p); putString("trackFormat", "json")
                                bundled(c, p)?.let { putString("remoteProfile", it) }
                                putString("alternativeidx", "0"); putString("maxRunningTime", "60")
                            })
                            if (r != null && r.trimStart().startsWith("{")) return@withService r
                        }
                        null
                    }
                }
            }.getOrNull()
        }
    }

    private suspend fun <T> withService(c: Context, block: (IBRouterService) -> T): T? {
        var conn: ServiceConnection? = null
        val service = suspendCancellableCoroutine<IBRouterService?> { cont ->
            val sc = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    if (cont.isActive) cont.resume(binder?.let { IBRouterService.Stub.asInterface(it) })
                }
                override fun onServiceDisconnected(name: ComponentName?) {}
                override fun onNullBinding(name: ComponentName?) { if (cont.isActive) cont.resume(null) }
            }
            conn = sc
            val ok = runCatching {
                c.bindService(Intent().setComponent(ComponentName(PKG, "$PKG.BRouterService")), sc, Context.BIND_AUTO_CREATE)
            }.getOrDefault(false)
            if (!ok && cont.isActive) cont.resume(null)
            cont.invokeOnCancellation { runCatching { c.unbindService(sc) } }
        }
        return try { service?.let(block) } finally { conn?.let { runCatching { c.unbindService(it) } } }
    }
}
