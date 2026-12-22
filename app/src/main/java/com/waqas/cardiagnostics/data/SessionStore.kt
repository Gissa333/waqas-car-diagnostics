package com.waqas.cardiagnostics.data

import android.content.Context
import com.waqas.cardiagnostics.model.ScanResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Builds the plain-text diagnostic report shared/copied by the user. */
object ReportBuilder {

    fun build(result: ScanResult): String {
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            .format(Date(result.timestampMillis))
        val sb = StringBuilder()
        sb.appendLine("تقرير فحص سيارة — فحص السيارات المتقدم")
        sb.appendLine("التاريخ: $date")
        sb.appendLine("المصدر: ${result.sourceArabic}")
        sb.appendLine()
        sb.appendLine("== أكواد الأعطال المخزنة ==")
        if (result.storedDtcs.isEmpty()) sb.appendLine("لا أكواد مخزنة")
        result.storedDtcs.forEach { sb.appendLine("- ${it.code} (${it.systemArabic})") }
        sb.appendLine()
        sb.appendLine("== أكواد الأعطال المعلقة ==")
        if (result.pendingDtcs.isEmpty()) sb.appendLine("لا أكواد معلقة")
        result.pendingDtcs.forEach { sb.appendLine("- ${it.code} (${it.systemArabic})") }
        sb.appendLine()
        sb.appendLine("== البيانات الحية ==")
        result.measurements.forEach { sb.appendLine("- ${it.nameArabic}: ${it.formatted()}") }
        sb.appendLine()
        sb.appendLine("== الاستنتاجات مرتبة بالأهمية ==")
        result.findings.forEachIndexed { index, f ->
            sb.appendLine("${index + 1}. [${f.severity.arabic} | احتمال ${f.probability}%] ${f.titleArabic}")
            sb.appendLine("   ${f.explanationArabic}")
            f.checksArabic.forEach { sb.appendLine("   • خطوة تحقق: $it") }
        }
        sb.appendLine()
        sb.appendLine("تنبيه: هذا التشخيص إرشادي مبني على مقاييس OBD-II وقواعد عامة، ولا يغني عن فحص فني متخصص قبل استبدال أي قطعة.")
        sb.appendLine("© 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة")
        return sb.toString()
    }
}

/** Persists scan-session reports locally in SharedPreferences. */
class SessionStore(context: Context) {

    private val prefs = context.getSharedPreferences("scan_sessions", Context.MODE_PRIVATE)

    fun save(result: ScanResult) {
        val report = ReportBuilder.build(result)
        val existing = loadReports().toMutableList()
        existing.add(0, report)
        val trimmed = existing.take(MAX_SESSIONS)
        prefs.edit()
            .putString(KEY, trimmed.joinToString(SEPARATOR))
            .apply()
    }

    fun loadReports(): List<String> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split(SEPARATOR).filter { it.isNotBlank() }
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    companion object {
        private const val KEY = "reports"
        private const val SEPARATOR = "\n<<<SESSION>>>\n"
        private const val MAX_SESSIONS = 30
    }
}
