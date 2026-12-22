package com.waqas.cardiagnostics.demo

import com.waqas.cardiagnostics.model.Dtc
import com.waqas.cardiagnostics.model.Measurement
import kotlin.math.sin

/**
 * Simulated vehicle data for trying and testing the app without a car.
 *
 * The scenario plants a coherent set of faults so the rule engine has
 * something real to find: a lean mixture (dirty MAF / vacuum leak),
 * rising coolant temperature, weak charging voltage and a random
 * misfire, with matching DTCs P0171, P0300, P0128 and pending P0442.
 */
class DemoSource {

    private var tick = 0

    fun nextMeasurements(): List<Measurement> {
        tick++
        val t = tick.toDouble()
        val rpm = 780 + 60 * sin(t / 3.0)
        val coolant = 104 + 4 * sin(t / 9.0)
        val voltage = 12.3 + 0.2 * sin(t / 5.0)
        val maf = 2.6 + 0.3 * sin(t / 4.0)
        return listOf(
            Measurement("0C", "دورات المحرك", rpm, "rpm"),
            Measurement("0D", "سرعة السيارة", 0.0, "km/h"),
            Measurement("05", "حرارة سائل التبريد", coolant, "°C"),
            Measurement("0F", "حرارة هواء السحب", 46.0, "°C"),
            Measurement("11", "وضع الخانق", 6.0, "%"),
            Measurement("04", "حمل المحرك المحسوب", 24.0, "%"),
            Measurement("42", "جهد وحدة التحكم", voltage, "V", 2),
            Measurement("06", "تصحيح الوقود قصير المدى B1", 8.5, "%", 1),
            Measurement("07", "تصحيح الوقود طويل المدى B1", 17.5, "%", 1),
            Measurement("0B", "ضغط مجمع السحب", 48.0, "kPa"),
            Measurement("10", "تدفق الهواء MAF", maf, "g/s", 1),
            Measurement("2F", "مستوى الوقود", 38.0, "%")
        )
    }

    fun storedDtcs(): List<Dtc> = listOf(
        Dtc("P0171"),
        Dtc("P0300"),
        Dtc("P0128")
    )

    fun pendingDtcs(): List<Dtc> = listOf(
        Dtc("P0442", pending = true)
    )
}
