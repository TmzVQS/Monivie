package app.monivie.iphone

import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Protocole v2 entre l'iPhone et ce téléphone (le même que DomoTech sur Mac : `mac/moteur/src/iphone.rs` de TmzVQS/DomoTech,
 * et `MacLink.swift` côté iPhone).
 *
 * - Jumelage : l'iPhone donne d'abord l'empreinte de sa clé, et ne la montre qu'après avoir reçu celle d'Android. Quelqu'un
 *   placé entre les deux ne peut donc pas essayer des clés jusqu'à obtenir le même code à 6 chiffres des deux côtés.
 * - Messages : chacun porte un numéro croissant et un sceau (HMAC de l'en-tête), vérifiés avant de lire le corps. Un message
 *   copié sur le Wi-Fi, modifié ou renvoyé plus tard est refusé.
 */
object LinkV2 {
    const val SALT = "domotech-jumelage-v1"

    /** En-tête scellé d'un message, aussi lié au contenu chiffré (données associées). */
    class Head(path: String, val counter: Long, val kind: String, val since: String, val device: String, size: Long) {
        val text = "$path\n$counter\n$kind\n$since\n$device\n$size"

        companion object {
            fun read(path: String, headers: Map<String, String>): Head? {
                val n = headers["x-compteur"]?.toLongOrNull() ?: return null
                val size = headers["content-length"]?.toLongOrNull() ?: return null
                return Head(path, n, headers["x-envoi"].orEmpty(), headers["x-depuis"].orEmpty(), headers["x-appareil"].orEmpty(), size)
            }
        }
    }

    fun hmac(key: ByteArray, text: String): ByteArray = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(text.toByteArray())
    fun sign(key: ByteArray, h: Head): ByteArray = hmac(key, "sceau\n" + h.text)

    /** Comparaison en temps constant : ne dit pas combien d'octets sont justes. */
    fun signed(key: ByteArray, h: Head, given: ByteArray?): Boolean = given != null && MessageDigest.isEqual(sign(key, h), given)

    fun commitment(pub: ByteArray, salt: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(pub + salt)

    /** Demande de jumelage en cours, côté Android. */
    class Session(val name: String, private val committed: ByteArray) {
        val id: String = UUID.randomUUID().toString().replace("-", "")
        private val mine = Pairing.newKeyPair()
        val pub: ByteArray = Pairing.x963(mine.public as java.security.interfaces.ECPublicKey)
        private var used = false

        /** L'iPhone montre sa clé : la clé commune, ou null si ce n'est pas celle annoncée (la demande est alors perdue). */
        fun reveal(iphonePub: ByteArray, salt: ByteArray): ByteArray? {
            if (used) return null
            used = true
            if (salt.size < 16 || !MessageDigest.isEqual(commitment(iphonePub, salt), committed)) return null
            return runCatching { Pairing.sharedKey(mine, iphonePub, iphonePub, pub, SALT) }.getOrNull()
        }
    }
}
