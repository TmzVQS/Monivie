package app.monivie

import app.monivie.iphone.LinkV2
import app.monivie.iphone.Pairing
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        val key = Pairing.sharedKey(KeyPair(pub, priv), iphonePub, iphonePub, androidPub, "monivie-jumelage-v1")
        assertArrayEquals(hex("a0a5d92cdd268f92aedf80a6499b07b6c3ea12c3ef7a49eb1cf9f95f40440bfb"), key)
        assertEquals("547688", Pairing.code(key))
        assertArrayEquals(androidPub, Pairing.x963(pub))
    }

    /** Les mêmes valeurs sont vérifiées par MoniKit (iPhone) et DomoTech (Mac). */
    @Test fun sharedValues() {
        val k = ByteArray(32) { it.toByte() }
        val h = LinkV2.Head("/v2/envoi", 42, "complet", "2026-12-20", "iPhone", 100)
        assertArrayEquals(hex("fd98d3766b8f59e37e449f2e2328fa3558b50cda2a7f974b721fc5df3871e33b"), LinkV2.sign(k, h))
        assertEquals("558419", Pairing.code(k))
        assertArrayEquals(hex("ad4d3b07acf7116f79b327c4e976a59c5e06f7cfa6520bdc0593cecfbd76f0ad"),
            Pairing.hkdf(ByteArray(32) { 0x22 }, LinkV2.SALT.toByteArray(), byteArrayOf(1, 2, 3), 32))
        assertTrue(LinkV2.signed(k, h, LinkV2.sign(k, h)))
        assertFalse(LinkV2.signed(k, LinkV2.Head("/v2/envoi", 43, "complet", "2026-12-20", "iPhone", 100), LinkV2.sign(k, h)))
        assertFalse(LinkV2.signed(k, h, null))
    }

    /** L'iPhone ne peut montrer que la clé annoncée, une seule fois. */
    @Test fun commitmentBindsTheKey() {
        val phone = Pairing.newKeyPair(); val pub = Pairing.x963(phone.public as ECPublicKey); val salt = ByteArray(16) { 7 }
        val s = LinkV2.Session("iPhone", LinkV2.commitment(pub, salt))
        val k = s.reveal(pub, salt)
        assertArrayEquals(Pairing.sharedKey(phone, s.pub, pub, s.pub, LinkV2.SALT), k)
        assertNull("une seule fois", s.reveal(pub, salt))
        val other = Pairing.x963(Pairing.newKeyPair().public as ECPublicKey)
        assertNull(LinkV2.Session("i", LinkV2.commitment(pub, salt)).reveal(other, salt))
        assertNull(LinkV2.Session("i", LinkV2.commitment(pub, ByteArray(4))).reveal(pub, ByteArray(4)))
        val off = pub.copyOf().also { it[64] = (it[64] + 1).toByte() }
        assertNull("hors de la courbe", LinkV2.Session("i", LinkV2.commitment(off, salt)).reveal(off, salt))
    }
}
