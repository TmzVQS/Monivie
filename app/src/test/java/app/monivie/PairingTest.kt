package app.monivie

import app.monivie.iphone.Pairing
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.interfaces.ECPublicKey
import java.security.spec.ECPrivateKeySpec

/** Même clé et même code que Moni-vie pour iPhone (MoniKit, PairingCryptoTests.testVector). */
class PairingTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private val iphonePub = hex("040217e617f0b6443928278f96999e69a23a4f2c152bdf6d6cdf66e5b80282d4ed194a7debcb97712d2dda3ca85aa8765a56f45fc758599652f2897c65306e5794")
    private val androidPub = hex("04d65a93977caa3d1b081852ff57a79e465f1660577304baead505dd3a48589cf350185e895372df6221ea3a137557e473fddb6755f05bd507c3c533fce9c91285")

    @Test fun sameKeyAndCodeAsIphone() {
        // Clé privée Android de test : 32 octets 0x22 ; sa clé publique doit être celle calculée par CryptoKit
        val params = (Pairing.newKeyPair().public as ECPublicKey).params
        val priv = KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(BigInteger(1, ByteArray(32) { 0x22 }), params))
        val pub = Pairing.publicFromX963(androidPub, params)
        val key = Pairing.sharedKey(KeyPair(pub, priv), iphonePub, iphonePub, androidPub)
        assertArrayEquals(hex("a0a5d92cdd268f92aedf80a6499b07b6c3ea12c3ef7a49eb1cf9f95f40440bfb"), key)
        assertEquals("547688", Pairing.code(key))
        assertArrayEquals(androidPub, Pairing.x963(pub))
    }
}
