package app.monivie

import app.monivie.iphone.IphoneLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.ZipInputStream

/** L'envoi de référence fabriqué par Moni-vie pour iPhone (MoniKit, testReferenceEnvoi) se lit ici. */
class IphoneLinkTest {
    private val key = ByteArray(32) { it.toByte() }

    @Test fun readsWhatTheIphoneSent() {
        val sealed = javaClass.classLoader!!.getResource("iphone-envoi.bin")!!.readBytes()
        val zip = IphoneLink.inflate(IphoneLink.open(key, sealed, "/v1/envoi"))
        val names = mutableListOf<String>()
        ZipInputStream(zip.inputStream()).use { z -> while (true) { names += (z.nextEntry ?: break).name } }
        assertEquals(listOf("apple_health_export/export.xml", "workout-routes/route_1.gpx"), names)
        // Mauvais chemin (données associées) : refusé
        assertTrue(runCatching { IphoneLink.open(key, sealed, "/v1/etat") }.isFailure)
    }

    @Test fun sealOpenRoundTrip() {
        val box = IphoneLink.seal(key, "{\"ok\":true}".toByteArray(), "/v1/etat")
        assertEquals("{\"ok\":true}", String(IphoneLink.open(key, box, "/v1/etat")))
    }
}
