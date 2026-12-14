package app.monivie.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SensorTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun heartRate() {
        assertEquals(72, SensorParse.heartRate(b(0x00, 72)))          // 8 bits
        assertEquals(300, SensorParse.heartRate(b(0x01, 0x2C, 0x01))) // 16 bits (0x012C)
        assertNull(SensorParse.heartRate(b()))
    }

    @Test fun cyclingCadence() {
        // Pédalier seulement : 100 tours à 1024 (1 s), puis 101 tours à 1638 (0,6 s plus tard) → 100 tr/min
        val a = SensorParse.cycling(b(0x02, 100, 0, 0x00, 0x04))
        val c = SensorParse.cycling(b(0x02, 101, 0, 0x66, 0x06))
        assertEquals(100, a.crank); assertEquals(1024, a.crankTime)
        assertEquals(100.0, SensorParse.rpm(a.crank!!, a.crankTime!!, c.crank!!, c.crankTime!!)!!, 0.5)
        // Compteur de temps qui repasse par zéro
        assertEquals(60.0, SensorParse.rpm(5, 65000, 6, 65000 + 1024 - 65536)!!, 0.5)
        // Roue + pédalier : la roue d'abord (6 octets)
        val w = SensorParse.cycling(b(0x03, 0x10, 0, 0, 0, 0x00, 0x04, 7, 0, 0x00, 0x08))
        assertEquals(16L, w.wheel); assertEquals(7, w.crank); assertEquals(2048, w.crankTime)
    }

    @Test fun power() {
        // 250 W, avec équilibre des pédales (1 octet) et données de pédalier
        val (w, r) = SensorParse.power(b(0x21, 0x00, 0xFA, 0x00, 50, 12, 0, 0x00, 0x04))
        assertEquals(250, w); assertEquals(12, r.crank); assertEquals(1024, r.crankTime)
    }

    @Test fun running() {
        // 3,5 m/s (896/256), 85 foulées/min → 170 pas/min
        val (s, c) = SensorParse.running(b(0x00, 0x80, 0x03, 85))!!
        assertEquals(3.5, s, 0.001); assertEquals(170, c)
    }
}
