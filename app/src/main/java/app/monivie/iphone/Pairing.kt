package app.monivie.iphone

import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Jumelage sans caméra : échange de clés Diffie-Hellman (P-256) sur le Wi-Fi, puis les deux
 * écrans affichent le même code à 6 chiffres, tiré de la clé commune. Si quelqu'un s'interposait,
 * les codes seraient différents : la personne compare et confirme sur Android.
 */
object Pairing {
    fun newKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    /** Clé publique au format X9.63 non compressé (04 ‖ X ‖ Y), comme CryptoKit. */
    fun x963(k: ECPublicKey): ByteArray = byteArrayOf(4) + fixed(k.w.affineX) + fixed(k.w.affineY)

    private fun fixed(v: BigInteger): ByteArray {
        val b = v.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        require(b.size <= 32)
        return ByteArray(32 - b.size) + b
    }

    fun publicFromX963(raw: ByteArray, params: java.security.spec.ECParameterSpec): ECPublicKey {
        require(raw.size == 65 && raw[0] == 4.toByte()) { "clé publique invalide" }
        val x = BigInteger(1, raw.copyOfRange(1, 33)); val y = BigInteger(1, raw.copyOfRange(33, 65))
        // Le point doit être sur la courbe (sinon la clé commune pourrait être devinée)
        val p = (params.curve.field as java.security.spec.ECFieldFp).p
        require(x < p && y < p && (y * y - (x * x * x + params.curve.a * x + params.curve.b)).mod(p).signum() == 0) { "clé publique invalide" }
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), params)) as ECPublicKey
    }

    /** Clé de 256 bits commune : HKDF-SHA256 du secret ECDH, lié aux deux clés publiques (iPhone puis Android). */
    fun sharedKey(mine: KeyPair, peerX963: ByteArray, iphonePub: ByteArray, androidPub: ByteArray, salt: String): ByteArray {
        val peer = publicFromX963(peerX963, (mine.public as ECPublicKey).params)
        val secret = KeyAgreement.getInstance("ECDH").apply { init(mine.private); doPhase(peer, true) }.generateSecret()
        return hkdf(secret, salt.toByteArray(), iphonePub + androidPub, 32)
    }

    /** Code à comparer : 6 chiffres. */
    fun code(key: ByteArray): String {
        val h = MessageDigest.getInstance("SHA-256").digest("code".toByteArray() + key)
        val n = ((h[0].toLong() and 0xFF) shl 24 or ((h[1].toLong() and 0xFF) shl 16) or ((h[2].toLong() and 0xFF) shl 8) or (h[3].toLong() and 0xFF)) % 1_000_000
        return "%06d".format(n)
    }

    /** HKDF (RFC 5869), comme `SharedSecret.hkdfDerivedSymmetricKey` de CryptoKit. */
    fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        fun hmac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)
        val prk = hmac(salt, ikm)
        var t = ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        var i = 1
        while (out.size() < length) {
            t = hmac(prk, t + info + byteArrayOf(i.toByte()))
            out.write(t); i++
        }
        return out.toByteArray().copyOf(length)
    }
}
