package com.waqas.cardiagnostics.model

import java.util.Locale

/** Severity of a diagnostic finding or a single live measurement. */
enum class Severity(val arabic: String, val rank: Int) {
    OK("طبيعي", 0),
    INFO("معلومة", 1),
    WARNING("تحذير", 2),
    DANGER("خطر", 3)
}

/** A decoded diagnostic trouble code (DTC). */
data class Dtc(
    val code: String,
    val pending: Boolean = false
) {
    /** System letter: P powertrain, C chassis, B body, U network. */
    val system: Char get() = code.firstOrNull() ?: '?'

    val systemArabic: String
        get() = when (system) {
            'P' -> "المحرك وناقل الحركة"
            'C' -> "الهيكل والفرامل والتعليق"
            'B' -> "جسم السيارة والكهرباء الداخلية"
            'U' -> "شبكة الاتصال بين الوحدات"
            else -> "نظام غير معروف"
        }
}

/** Knowledge-base entry for one DTC. */
data class DtcInfo(
    val code: String,
    val titleArabic: String,
    val causesArabic: List<String>,
    val checksArabic: List<String>,
    val severity: Severity
)

/** One live-data measurement from Mode 01. */
data class Measurement(
    val pid: String,
    val nameArabic: String,
    val value: Double,
    val unit: String,
    val decimals: Int = 0
) {
    fun formatted(): String = String.format(Locale.US, "%.${decimals}f %s", value, unit).trim()
}

/** A rule-engine conclusion, ordered by probability and severity. */
data class Finding(
    val titleArabic: String,
    val explanationArabic: String,
    val checksArabic: List<String>,
    val severity: Severity,
    /** 0..100 estimated probability. */
    val probability: Int
)

/** Everything collected in one scan session. */
data class ScanResult(
    val timestampMillis: Long,
    val sourceArabic: String,
    val storedDtcs: List<Dtc>,
    val pendingDtcs: List<Dtc>,
    val measurements: List<Measurement>,
    val findings: List<Finding>
) {
    fun measurement(pid: String): Measurement? = measurements.firstOrNull { it.pid == pid }
}
