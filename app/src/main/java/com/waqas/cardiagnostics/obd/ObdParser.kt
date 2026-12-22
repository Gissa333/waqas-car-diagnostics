package com.waqas.cardiagnostics.obd

import com.waqas.cardiagnostics.model.Dtc
import com.waqas.cardiagnostics.model.Measurement

/**
 * Pure parsing/decoding helpers for ELM327 responses.
 * Kept free of Android APIs so they can be unit-tested on the JVM.
 */
object ObdParser {

    /** Removes whitespace, prompt characters and common ELM noise, upper-cases hex. */
    fun cleanHex(raw: String): String =
        raw.uppercase()
            .replace("SEARCHING...", "")
            .replace("BUS INIT: OK", "")
            .filter { it in '0'..'9' || it in 'A'..'F' }

    /**
     * Extracts the payload bytes that follow [modeResponse] (e.g. "41" for
     * Mode 01, "43" for Mode 03, "47" for Mode 07) in a raw ELM response.
     * Returns an empty list when the response is missing or negative.
     */
    fun payloadBytes(raw: String, modeResponse: String): List<Int> {
        val hex = cleanHex(raw)
        if (hex.contains("NODATA") || hex.startsWith("7F")) return emptyList()
        val idx = hex.indexOf(modeResponse.uppercase())
        if (idx < 0) return emptyList()
        val rest = hex.substring(idx + modeResponse.length)
        val bytes = mutableListOf<Int>()
        var i = 0
        while (i + 1 < rest.length) {
            bytes.add(rest.substring(i, i + 2).toInt(16))
            i += 2
        }
        return bytes
    }

    /** Decodes one DTC from its two bytes. Returns null for the 0x0000 padding. */
    fun decodeDtc(high: Int, low: Int): String? {
        if (high == 0 && low == 0) return null
        val system = when ((high shr 6) and 0x03) {
            0 -> 'P'
            1 -> 'C'
            2 -> 'B'
            else -> 'U'
        }
        val digit1 = (high shr 4) and 0x03
        val digit2 = high and 0x0F
        val digit3 = (low shr 4) and 0x0F
        val digit4 = low and 0x0F
        return "%c%d%X%X%X".format(system, digit1, digit2, digit3, digit4)
    }

    /**
     * Parses a Mode 03 ("43") or Mode 07 ("47") response into DTCs.
     * Handles both the classic format (pairs of bytes directly) and the
     * CAN format where a count byte follows the mode response.
     */
    fun parseDtcs(raw: String, pending: Boolean): List<Dtc> {
        val mode = if (pending) "47" else "43"
        var bytes = payloadBytes(raw, mode)
        if (bytes.isEmpty()) return emptyList()
        // CAN ECUs often send a DTC count byte first; when the remaining
        // length matches count*2 exactly, drop the count byte.
        if (bytes.size >= 3 && bytes.size - 1 == bytes[0] * 2) {
            bytes = bytes.drop(1)
        }
        val result = mutableListOf<Dtc>()
        var i = 0
        while (i + 1 < bytes.size) {
            decodeDtc(bytes[i], bytes[i + 1])?.let { result.add(Dtc(it, pending)) }
            i += 2
        }
        return result.distinctBy { it.code }
    }

    /** Definition of a supported Mode 01 PID and how to decode it. */
    data class PidDef(
        val pid: String,
        val nameArabic: String,
        val unit: String,
        val decimals: Int,
        val byteCount: Int,
        val decode: (List<Int>) -> Double
    )

    val PIDS: List<PidDef> = listOf(
        PidDef("0C", "دورات المحرك", "rpm", 0, 2) { (it[0] * 256 + it[1]) / 4.0 },
        PidDef("0D", "سرعة السيارة", "km/h", 0, 1) { it[0].toDouble() },
        PidDef("05", "حرارة سائل التبريد", "°C", 0, 1) { it[0] - 40.0 },
        PidDef("0F", "حرارة هواء السحب", "°C", 0, 1) { it[0] - 40.0 },
        PidDef("11", "وضع الخانق", "%", 0, 1) { it[0] * 100.0 / 255.0 },
        PidDef("04", "حمل المحرك المحسوب", "%", 0, 1) { it[0] * 100.0 / 255.0 },
        PidDef("42", "جهد وحدة التحكم", "V", 2, 2) { (it[0] * 256 + it[1]) / 1000.0 },
        PidDef("06", "تصحيح الوقود قصير المدى B1", "%", 1, 1) { (it[0] - 128) * 100.0 / 128.0 },
        PidDef("07", "تصحيح الوقود طويل المدى B1", "%", 1, 1) { (it[0] - 128) * 100.0 / 128.0 },
        PidDef("08", "تصحيح الوقود قصير المدى B2", "%", 1, 1) { (it[0] - 128) * 100.0 / 128.0 },
        PidDef("09", "تصحيح الوقود طويل المدى B2", "%", 1, 1) { (it[0] - 128) * 100.0 / 128.0 },
        PidDef("0B", "ضغط مجمع السحب", "kPa", 0, 1) { it[0].toDouble() },
        PidDef("10", "تدفق الهواء MAF", "g/s", 1, 2) { (it[0] * 256 + it[1]) / 100.0 },
        PidDef("2F", "مستوى الوقود", "%", 0, 1) { it[0] * 100.0 / 255.0 },
        PidDef("0A", "ضغط الوقود", "kPa", 0, 1) { it[0] * 3.0 },
        PidDef("0E", "تقدم توقيت الشرارة", "°", 0, 1) { it[0] / 2.0 - 64.0 }
    )

    fun pidDef(pid: String): PidDef? = PIDS.firstOrNull { it.pid.equals(pid, true) }

    /**
     * Decodes a Mode 01 response for [pid] (e.g. raw "41 0C 1A F8" -> RPM).
     * Returns null when the PID is unsupported or the data is incomplete.
     */
    fun parsePid(raw: String, pid: String): Measurement? {
        val def = pidDef(pid) ?: return null
        val bytes = payloadBytes(raw, "41")
        // First payload byte must echo the requested PID.
        if (bytes.isEmpty() || bytes[0] != pid.toInt(16)) return null
        val data = bytes.drop(1)
        if (data.size < def.byteCount) return null
        return Measurement(
            pid = def.pid,
            nameArabic = def.nameArabic,
            value = def.decode(data.take(def.byteCount)),
            unit = def.unit,
            decimals = def.decimals
        )
    }
}
