package com.waqas.cardiagnostics.diag

import com.waqas.cardiagnostics.model.Dtc
import com.waqas.cardiagnostics.model.Finding
import com.waqas.cardiagnostics.model.Measurement
import com.waqas.cardiagnostics.model.Severity
import java.util.Locale

/**
 * Rule-based diagnostic engine.
 *
 * Two layers:
 *  1. Per-measurement thresholds (normal / warning / danger).
 *  2. Combination rules that correlate several measurements and DTCs to
 *     infer probable root causes, ranked by probability and severity.
 *
 * Results are advisory only and never replace a technician's inspection.
 */
object DiagnosticEngine {

    /** Normal operating band for one PID, used by the dashboard coloring. */
    data class Band(
        val warnLow: Double? = null,
        val warnHigh: Double? = null,
        val dangerLow: Double? = null,
        val dangerHigh: Double? = null
    ) {
        fun severityOf(value: Double): Severity = when {
            dangerLow != null && value < dangerLow -> Severity.DANGER
            dangerHigh != null && value > dangerHigh -> Severity.DANGER
            warnLow != null && value < warnLow -> Severity.WARNING
            warnHigh != null && value > warnHigh -> Severity.WARNING
            else -> Severity.OK
        }
    }

    val BANDS: Map<String, Band> = mapOf(
        "0C" to Band(warnHigh = 5500.0, dangerHigh = 6500.0),
        "05" to Band(warnLow = 70.0, warnHigh = 102.0, dangerHigh = 112.0),
        "0F" to Band(warnHigh = 60.0, dangerHigh = 80.0),
        "42" to Band(warnLow = 13.0, warnHigh = 15.0, dangerLow = 11.8, dangerHigh = 15.8),
        "06" to Band(warnLow = -10.0, warnHigh = 10.0, dangerLow = -20.0, dangerHigh = 20.0),
        "07" to Band(warnLow = -10.0, warnHigh = 10.0, dangerLow = -20.0, dangerHigh = 20.0),
        "08" to Band(warnLow = -10.0, warnHigh = 10.0, dangerLow = -20.0, dangerHigh = 20.0),
        "09" to Band(warnLow = -10.0, warnHigh = 10.0, dangerLow = -20.0, dangerHigh = 20.0),
        "04" to Band(warnHigh = 85.0),
        "11" to Band(warnHigh = 92.0),
        "2F" to Band(warnLow = 12.0, dangerLow = 6.0),
        "10" to Band(warnHigh = 120.0),
        "0B" to Band(warnLow = 20.0, warnHigh = 105.0)
    )

    fun severityOf(m: Measurement): Severity = BANDS[m.pid]?.severityOf(m.value) ?: Severity.OK

    fun diagnose(
        measurements: List<Measurement>,
        storedDtcs: List<Dtc>,
        pendingDtcs: List<Dtc>
    ): List<Finding> {
        val byPid = measurements.associateBy { it.pid }
        fun v(pid: String): Double? = byPid[pid]?.value
        val codes = (storedDtcs + pendingDtcs).map { it.code }.toSet()
        val findings = mutableListOf<Finding>()

        val rpm = v("0C")
        val coolant = v("05")
        val voltage = v("42")
        val ltft1 = v("07")
        val stft1 = v("06")
        val maf = v("10")
        val load = v("04")
        val throttle = v("11")
        val speed = v("0D")
        val intake = v("0F")
        val map = v("0B")
        val fuelLevel = v("2F")

        // ---------- Combination rules ----------
        if (coolant != null && coolant > 105 && voltage != null && voltage < 13.0) {
            findings += Finding(
                "ارتفاع حرارة مع ضعف شحن كهربائي",
                "حرارة سائل التبريد ${coolant.toInt()}°م مع جهد ${String.format(Locale.US, "%.1f", voltage)}V يشيران معًا إلى احتمال ضعف الدينامو أو البطارية، ما يبطئ مراوح التبريد ويرفع الحرارة.",
                listOf("قياس جهد الشحن والمحرك يعمل", "فحص أطراف البطارية والأرضيات", "التأكد من سرعة المراوح عند ارتفاع الحرارة"),
                Severity.DANGER, 78
            )
        }
        if (coolant != null && coolant > 112) {
            findings += Finding(
                "حرارة محرك خطرة",
                "حرارة سائل التبريد ${coolant.toInt()}°م فوق حد الخطر؛ الاستمرار بالقيادة قد يتلف رأس المحرك والحشية.",
                listOf("توقف بأمان واترك المحرك يبرد", "افحص مستوى سائل التبريد بعد البرود فقط", "افحص المراوح والثرموستات والرديتر"),
                Severity.DANGER, 92
            )
        }
        if (coolant != null && coolant in 40.0..70.0 && (rpm ?: 0.0) > 600) {
            findings += Finding(
                "المحرك لا يصل لحرارة التشغيل",
                "الحرارة ${coolant.toInt()}°م منخفضة أثناء التشغيل؛ غالبًا الثرموستات عالق مفتوحًا، ما يرفع استهلاك الوقود والتآكل.",
                listOf("راقب الحرارة بعد 10 دقائق قيادة", "افحص الثرموستات", "تحقق أن المراوح لا تعمل باستمرار"),
                Severity.WARNING, 70
            )
        }
        val totalTrim1 = (ltft1 ?: 0.0) + (stft1 ?: 0.0)
        if (ltft1 != null && ltft1 > 12 && maf != null && rpm != null && rpm > 600 && maf < 4.0) {
            findings += Finding(
                "خليط فقير مع قراءة هواء منخفضة",
                "تصحيح الوقود طويل المدى +${ltft1.toInt()}% مع تدفق هواء ${String.format(Locale.US, "%.1f", maf)} g/s منخفض عند الخمول؛ الاحتمال الأقوى اتساخ حساس MAF أو تسرب فراغ بعد الحساس.",
                listOf("تنظيف حساس MAF بمنظف مخصص", "اختبار تسرب الفراغ بالدخان", "قياس ضغط الوقود إن استمرت القراءة"),
                Severity.WARNING, 82
            )
        } else if (ltft1 != null && ltft1 > 12) {
            findings += Finding(
                "خليط فقير (تصحيح وقود موجب مرتفع)",
                "وحدة التحكم تضيف وقودًا إضافيًا بنسبة ${ltft1.toInt()}% لتعويض هواء زائد أو وقود ناقص.",
                listOf("افحص تسرب الفراغ وخراطيم السحب", "قياس ضغط الوقود", "نظّف حساس MAF"),
                Severity.WARNING, 75
            )
        }
        if (ltft1 != null && ltft1 < -12) {
            findings += Finding(
                "خليط غني (تصحيح وقود سالب مرتفع)",
                "وحدة التحكم تخفض الوقود بنسبة ${ltft1.toInt()}%؛ قد يكون بخاخًا يسرب أو ضغط وقود مرتفعًا أو قراءة MAF مبالغًا فيها.",
                listOf("قياس ضغط الوقود", "فحص البخاخات من التسريب", "مقارنة قراءة MAF مع المتوقع"),
                Severity.WARNING, 74
            )
        }
        if (codes.any { it.startsWith("P030") } && totalTrim1 > 10) {
            findings += Finding(
                "اختلال إشعال مرتبط بخليط فقير",
                "وجود كود اختلال إشعال مع تصحيح وقود موجب مرتفع يرجّح أن سبب الاختلال نقص الوقود أو تسرب هواء، لا البواجي وحدها.",
                listOf("عالج سبب الخليط الفقير أولًا", "ثم افحص البواجي والكويلات", "لا تؤجل الإصلاح لحماية المحفز"),
                Severity.DANGER, 76
            )
        }
        if (voltage != null && voltage < 12.4 && (rpm ?: 0.0) > 600) {
            findings += Finding(
                "جهد شحن منخفض أثناء التشغيل",
                "الجهد ${String.format(Locale.US, "%.1f", voltage)}V والمحرك يعمل؛ الشحن الطبيعي بين 13.5 و14.8V تقريبًا، فالدينامو أو البطارية أو التوصيلات ضعيفة.",
                listOf("قياس جهد البطارية مطفأ ومشغّلًا", "فحص سير الدينامو وأطراف البطارية", "اختبار البطارية تحت الحمل"),
                Severity.WARNING, 80
            )
        }
        if (voltage != null && voltage > 15.2) {
            findings += Finding(
                "جهد شحن مرتفع",
                "الجهد ${String.format(Locale.US, "%.1f", voltage)}V فوق الطبيعي؛ منظم شحن الدينامو قد يكون تالفًا ويهدد الوحدات الإلكترونية والبطارية.",
                listOf("قياس جهد الشحن بأداة خارجية", "افحص الدينامو فورًا"),
                Severity.DANGER, 84
            )
        }
        if (rpm != null && rpm > 1100 && (speed ?: 0.0) < 1 && (throttle ?: 100.0) < 8) {
            findings += Finding(
                "سرعة خمول مرتفعة",
                "دورات المحرك ${rpm.toInt()} rpm والسيارة واقفة والخانق شبه مغلق؛ قد يكون تسرب فراغ أو بوابة خانق متسخة أو معايرة خمول مفقودة.",
                listOf("افحص تسرب الفراغ", "نظّف بوابة الخانق وأعد معايرة الخمول"),
                Severity.WARNING, 68
            )
        }
        if (map != null && rpm != null && rpm > 600 && (throttle ?: 100.0) < 10 && map > 55) {
            findings += Finding(
                "فراغ مجمع سحب منخفض عند الخمول",
                "ضغط المجمع ${map.toInt()} kPa مرتفع عند الخمول؛ يشير لتسرب هواء أو توقيت صمامات أو عادم مسدود جزئيًا.",
                listOf("اختبار تسرب الفراغ", "فحص العادم والمحفز من الانسداد", "التحقق من توقيت الصمامات"),
                Severity.WARNING, 66
            )
        }
        if (intake != null && intake > 60 && (speed ?: 0.0) > 30) {
            findings += Finding(
                "حرارة هواء سحب مرتفعة أثناء القيادة",
                "حرارة الهواء الداخل ${intake.toInt()}°م تخفض كثافة الهواء والأداء؛ افحص مسار سحب الهواء البارد وفلتر الهواء.",
                listOf("افحص فلتر الهواء ومسار السحب", "تأكد من عدم سحب هواء ساخن من حوض المحرك"),
                Severity.INFO, 55
            )
        }
        if (load != null && load > 80 && (throttle ?: 0.0) < 40) {
            findings += Finding(
                "حمل محرك مرتفع مقابل خانق منخفض",
                "الحمل المحسوب ${load.toInt()}% مع خانق ${throttle?.toInt()}%؛ قد يدل على انسداد عادم أو فرامل عالقة أو قراءة MAF غير دقيقة.",
                listOf("افحص انسداد المحفز والعادم", "تأكد أن العجلات تدور بحرية", "قارن قراءة MAF"),
                Severity.WARNING, 60
            )
        }
        if (fuelLevel != null && fuelLevel < 8) {
            findings += Finding(
                "مستوى وقود منخفض جدًا",
                "الوقود ${fuelLevel.toInt()}%؛ التشغيل المتكرر على مستوى منخفض يجهد مضخة الوقود وقد يسبب تقطيعًا يشبه الأعطال.",
                listOf("عبّئ الوقود ثم أعد الفحص قبل الحكم على أعطال التقطيع"),
                Severity.INFO, 90
            )
        }

        // ---------- DTC-driven findings ----------
        for (dtc in storedDtcs + pendingDtcs) {
            val info = DtcDatabase.lookup(dtc.code)
            findings += Finding(
                "${dtc.code} — ${info.titleArabic}${if (dtc.pending) " (معلّق)" else ""}",
                "الأسباب المحتملة: " + info.causesArabic.joinToString("؛ "),
                info.checksArabic,
                info.severity,
                if (dtc.pending) 55 else 85
            )
        }

        if (findings.isEmpty()) {
            findings += Finding(
                "لا مؤشرات عطل واضحة في هذه الجلسة",
                "المقاييس المقروءة ضمن الحدود الطبيعية ولا أكواد أعطال مخزنة أو معلقة. بعض الأعطال لا تظهر إلا أثناء القيادة أو في ظروف معينة.",
                listOf("أعد الفحص أثناء القيادة إن وجدت أعراضًا", "افحص الأكواد بعد رحلة كاملة"),
                Severity.OK, 80
            )
        }

        return findings.sortedWith(
            compareByDescending<Finding> { it.severity.rank }
                .thenByDescending { it.probability }
        )
    }
}
