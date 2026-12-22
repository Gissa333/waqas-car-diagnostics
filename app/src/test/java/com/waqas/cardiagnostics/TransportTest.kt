package com.waqas.cardiagnostics

import com.waqas.cardiagnostics.obd.ConnectionType
import com.waqas.cardiagnostics.obd.WifiTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class TransportTest {

    @Test
    fun wifiDefaults_areCommonElm327Address() {
        assertEquals("192.168.0.10", WifiTransport.DEFAULT_HOST)
        assertEquals(35000, WifiTransport.DEFAULT_PORT)
    }

    @Test
    fun wifiLabel_showsHostAndPort() {
        val transport = WifiTransport("192.168.0.10", 35000)
        assertTrue(transport.labelArabic.contains("192.168.0.10:35000"))
        assertFalse(transport.isConnected)
    }

    @Test
    fun wifiOpen_blankHostFailsInArabic() {
        try {
            WifiTransport("  ", 35000).open()
            fail("كان يجب أن يفشل الاتصال بعنوان فارغ")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("عنوان IP"))
        }
    }

    @Test
    fun wifiOpen_invalidPortFailsInArabic() {
        try {
            WifiTransport("192.168.0.10", 70000).open()
            fail("كان يجب أن يفشل الاتصال بمنفذ غير صحيح")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("المنفذ"))
        }
    }

    @Test
    fun connectionTypes_haveArabicLabels() {
        assertEquals("بلوتوث", ConnectionType.BLUETOOTH.arabic)
        assertEquals("واي فاي", ConnectionType.WIFI.arabic)
        assertEquals("تجريبي", ConnectionType.DEMO.arabic)
    }
}
