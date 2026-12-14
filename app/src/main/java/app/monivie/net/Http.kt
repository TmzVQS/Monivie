package app.monivie.net

import app.monivie.Edition
import app.monivie.BuildConfig
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Client HTTP unique : pas de cookies, pas d'identifiant, juste le nom de l'appli. */
object Http {
    val userAgent = "${Edition.name}/${BuildConfig.VERSION_NAME}"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .build()
    }
}
