package com.waqas.cardiagnostics

import com.waqas.cardiagnostics.obd.ObdParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdParserTest {

    @Test
    fun decodeDtc_powertrain() {
        // 0x01 0x71 -> P0171
        assertEquals("P0171", ObdParser.decodeDtc(0x01, 0x71))
        // 0x03 0x00 -> P0300
        assertEquals("P0300", ObdParser.decodeDtc(0x03, 0x00))
    }

    @Test
    fun decodeDtc_systems() {
        assertEquals("C0035", ObdParser.decodeDtc(0x40, 0x35))
        assertEquals("B0028", ObdParser.decodeDtc(0x80, 0x28))
        assertEquals("U0100", ObdParser.decodeDtc(0xC1, 0x00))
    }

    @Test
    fun decodeDtc_paddingIsNull() {
        assertNull(ObdParser.decodeDtc(0x00, 0x00))
    }

    @Test
    fun parseDtcs_mode03() {
        val dtcs = ObdParser.parseDtcs("43 01 71 03 00 00 00\r>", pending = false)
        assertEquals(listOf("P0171", "P0300"), dtcs.map { it.code })
        assertTrue(dtcs.none { it.pending })
    }

    @Test
    fun parseDtcs_canCountByte() {
        // CAN format: 43 <count=02> 0171 0300
        val dtcs = ObdParser.parseDtcs("430201710300>", pending = false)
        assertEquals(listOf("P0171", "P0300"), dtcs.map { it.code })
    }

    @Test
    fun parseDtcs_pendingMode07() {
        val dtcs = ObdParser.parseDtcs("47 04 42>", pending = true)
        assertEquals(listOf("P0442"), dtcs.map { it.code })
        assertTrue(dtcs[0].pending)
    }

    @Test
    fun parseDtcs_noData() {
        assertTrue(ObdParser.parseDtcs("NO DATA>", pending = false).isEmpty())
    }

    @Test
    fun parsePid_rpm() {
        // (0x1A * 256 + 0xF8) / 4 = 1726 rpm
        val m = ObdParser.parsePid("41 0C 1A F8>", "0C")
        assertEquals(1726.0, m!!.value, 0.01)
    }

    @Test
    fun parsePid_coolant() {
        // 0x7B - 40 = 83 C
        val m = ObdParser.parsePid("41057B>", "05")
        assertEquals(83.0, m!!.value, 0.01)
    }

    @Test
    fun parsePid_fuelTrim() {
        // (0xA0 - 128) * 100 / 128 = 25%
        val m = ObdParser.parsePid("4107A0>", "07")
        assertEquals(25.0, m!!.value, 0.01)
    }

    @Test
    fun parsePid_voltage() {
        // (0x36 * 256 + 0xB0) / 1000 = 14.0 V
        val m = ObdParser.parsePid("414236B0>", "42")
        assertEquals(14.0, m!!.value, 0.01)
    }

    @Test
    fun parsePid_maf() {
        // (0x01 * 256 + 0xF4) / 100 = 5.0 g/s
        val m = ObdParser.parsePid("411001F4>", "10")
        assertEquals(5.0, m!!.value, 0.01)
    }

    @Test
    fun parsePid_mismatchOrShortIsNull() {
        assertNull(ObdParser.parsePid("410D50>", "0C"))
        assertNull(ObdParser.parsePid("410C1A>", "0C"))
        assertNull(ObdParser.parsePid("NO DATA>", "0C"))
    }
}
