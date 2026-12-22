package com.waqas.cardiagnostics

import com.waqas.cardiagnostics.demo.DemoSource
import com.waqas.cardiagnostics.diag.DiagnosticEngine
import com.waqas.cardiagnostics.diag.DtcDatabase
import com.waqas.cardiagnostics.model.Dtc
import com.waqas.cardiagnostics.model.Measurement
import com.waqas.cardiagnostics.model.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticEngineTest {

    private fun m(pid: String, value: Double) =
        Measurement(pid, pid, value, "")

    @Test
    fun healthyCar_noDangerFindings() {
        val measurements = listOf(
            m("0C", 750.0), m("0D", 0.0), m("05", 90.0), m("42", 14.1),
            m("06", 1.0), m("07", 2.0), m("10", 3.2), m("11", 5.0), m("2F", 60.0)
        )
        val findings = DiagnosticEngine.diagnose(measurements, emptyList(), emptyList())
        assertTrue(findings.none { it.severity == Severity.DANGER })
        assertTrue(findings.none { it.severity == Severity.WARNING })
    }

    @Test
    fun leanWithLowMaf_pointsToMafOrVacuumLeak() {
        val measurements = listOf(
            m("0C", 800.0), m("05", 90.0), m("42", 14.0),
            m("06", 8.0), m("07", 18.0), m("10", 2.4)
        )
        val findings = DiagnosticEngine.diagnose(
            measurements, listOf(Dtc("P0171")), emptyList()
        )
        assertTrue(findings.any { it.titleArabic.contains("MAF") })
        assertTrue(findings.any { it.titleArabic.startsWith("P0171") })
    }

    @Test
    fun hotAndLowVoltage_combinationIsDanger() {
        val measurements = listOf(
            m("0C", 800.0), m("05", 108.0), m("42", 12.2)
        )
        val findings = DiagnosticEngine.diagnose(measurements, emptyList(), emptyList())
        assertTrue(findings.any {
            it.severity == Severity.DANGER && it.titleArabic.contains("شحن")
        })
    }

    @Test
    fun findingsSortedBySeverityThenProbability() {
        val demo = DemoSource()
        val findings = DiagnosticEngine.diagnose(
            demo.nextMeasurements(), demo.storedDtcs(), demo.pendingDtcs()
        )
        val ranks = findings.map { it.severity.rank }
        assertEquals(ranks.sortedDescending(), ranks)
        assertTrue(findings.any { it.titleArabic.startsWith("P0300") })
    }

    @Test
    fun dtcDatabase_knownAndUnknown() {
        assertEquals(Severity.DANGER, DtcDatabase.lookup("P0300").severity)
        val unknown = DtcDatabase.lookup("P1234")
        assertTrue(unknown.titleArabic.contains("خاص بالشركة"))
        assertTrue(DtcDatabase.knownCount() >= 40)
    }

    @Test
    fun bands_classifyVoltage() {
        assertEquals(Severity.OK, DiagnosticEngine.severityOf(m("42", 14.2)))
        assertEquals(Severity.WARNING, DiagnosticEngine.severityOf(m("42", 12.6)))
        assertEquals(Severity.DANGER, DiagnosticEngine.severityOf(m("42", 11.5)))
    }
}
