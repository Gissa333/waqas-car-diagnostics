package com.waqas.cardiagnostics

import com.waqas.cardiagnostics.demo.DemoSource
import com.waqas.cardiagnostics.diag.DiagnosticEngine
import com.waqas.cardiagnostics.diag.FarahAssistant
import com.waqas.cardiagnostics.model.Dtc
import com.waqas.cardiagnostics.model.Measurement
import com.waqas.cardiagnostics.model.ScanResult
import org.junit.Assert.assertTrue
import org.junit.Test

class FarahAssistantTest {

    private fun demoResult(): ScanResult {
        val demo = DemoSource()
        val measurements = demo.nextMeasurements()
        val stored = demo.storedDtcs()
        val pending = demo.pendingDtcs()
        return ScanResult(
            0L, "الوضع التجريبي (محاكاة)", stored, pending, measurements,
            DiagnosticEngine.diagnose(measurements, stored, pending)
        )
    }

    private fun healthyResult(): ScanResult {
        val measurements = listOf(
            Measurement("0C", "دورات المحرك", 750.0, "rpm"),
            Measurement("05", "حرارة سائل التبريد", 90.0, "°C"),
            Measurement("42", "جهد وحدة التحكم", 14.1, "V", 2)
        )
        return ScanResult(
            0L, "اختبار", emptyList(), emptyList(), measurements,
            DiagnosticEngine.diagnose(measurements, emptyList(), emptyList())
        )
    }

    @Test
    fun explainCode_withoutScan() {
        val answer = FarahAssistant.answer("اشرح كود P0171", null)
        assertTrue(answer.contains("P0171"))
        assertTrue(answer.contains(FarahAssistant.DISCLAIMER))
    }

    @Test
    fun explainCode_presentInScan() {
        val answer = FarahAssistant.answer("ما معنى p0300؟", demoResult())
        assertTrue(answer.contains("P0300"))
        assertTrue(answer.contains("ظاهر فعلًا"))
    }

    @Test
    fun noScan_asksForScanFirst() {
        val answer = FarahAssistant.answer("ما أخطر عطل؟", null)
        assertTrue(answer.contains("فحص شامل"))
    }

    @Test
    fun mostSerious_fromDemo() {
        val answer = FarahAssistant.answer("ما أخطر عطل؟", demoResult())
        assertTrue(answer.isNotBlank())
        assertTrue(answer.contains("أخطر ما وجدته") || answer.contains("لا عطل خطر"))
    }

    @Test
    fun canDrive_healthyCar() {
        val answer = FarahAssistant.answer("هل أستطيع القيادة؟", healthyResult())
        assertTrue(answer.contains("اطمئن"))
    }

    @Test
    fun canDrive_overheatingRefused() {
        val measurements = listOf(
            Measurement("05", "حرارة سائل التبريد", 118.0, "°C"),
            Measurement("42", "جهد وحدة التحكم", 14.0, "V", 2)
        )
        val result = ScanResult(
            0L, "اختبار", listOf(Dtc("P0217")), emptyList(), measurements,
            DiagnosticEngine.diagnose(measurements, listOf(Dtc("P0217")), emptyList())
        )
        val answer = FarahAssistant.answer("هل أستطيع القيادة؟", result)
        assertTrue(answer.contains("لا تقد"))
    }

    @Test
    fun battery_usesVoltageReading() {
        val answer = FarahAssistant.answer("ما حالة البطارية؟", healthyResult())
        assertTrue(answer.contains("14.10"))
        assertTrue(answer.contains("طبيعي"))
    }

    @Test
    fun summary_andFirstSteps() {
        val result = demoResult()
        assertTrue(FarahAssistant.answer("لخّص لي الفحص", result).contains("كود عطل"))
        assertTrue(FarahAssistant.answer("ماذا أفعل أولًا؟", result).isNotBlank())
    }

    @Test
    fun greetingAndIdentity() {
        assertTrue(FarahAssistant.answer("مرحبا", null).contains("فرح"))
        assertTrue(FarahAssistant.answer("من أنت؟", null).contains("محلية"))
    }
}
