package com.waqas.cardiagnostics.diag

import com.waqas.cardiagnostics.model.Finding
import com.waqas.cardiagnostics.model.ScanResult
import com.waqas.cardiagnostics.model.Severity

/**
 * "Farah", the on-device assistant.
 *
 * Pure Kotlin with no Android, network or API-key dependency: answers are
 * derived only from the latest [ScanResult], the rule engine findings and
 * the local DTC knowledge base. It never claims cloud intelligence.
 */
object FarahAssistant {

    const val DISCLAIMER =
        "تنبيه صغير مني: إجابتي إرشادية من بيانات الفحص، ولا تغني عن فحص فني متخصص قبل استبدال أي قطعة."

    private val DTC_REGEX = Regex("""(?i)\b([PBCU])(\d{4})\b""")

    /** Suggested questions shown as quick chips in the UI. */
    val SUGGESTIONS = listOf(
        "ما أخطر عطل؟",
        "هل أستطيع القيادة؟",
        "ما حالة البطارية؟",
        "لخّص لي الفحص",
        "ماذا أفعل أولًا؟"
    )

    fun answer(question: String, result: ScanResult?): String {
        val q = normalize(question)
        if (q.isBlank()) {
            return "اسألني عن سيارتك، مثل: ما أخطر عطل؟ هل أستطيع القيادة؟ ما حالة البطارية؟ " +
                "أو اكتب أي كود عطل مثل P0171 وسأشرحه لك بابتسامة."
        }

        // A DTC code anywhere in the question wins: explain that code.
        DTC_REGEX.find(question)?.let { match ->
            return explainCode(match.value.uppercase(), result)
        }

        return when {
            containsAny(q, "مرحبا", "سلام", "اهلا", "هلا", "صباح", "مساء") ->
                "أهلًا وسهلًا بك، أنا فرح مساعدتك في فحص السيارة. " +
                    if (result == null) {
                        "اتصل بالوحدة أو فعّل الوضع التجريبي واضغط «فحص شامل الآن»، ثم اسألني ما تشاء."
                    } else {
                        "فحصك الأخير عندي، اسألني عن أخطر عطل أو حالة البطارية أو هل تستطيع القيادة."
                    }

            containsAny(q, "من انت", "من أنت", "اسمك", "عرفي بنفسك", "عرفيني") ->
                "أنا فرح، مساعدة ذكية محلية داخل هذا التطبيق. أقرأ بيانات فحص سيارتك وأكواد أعطالها " +
                    "وأشرحها لك بالعربية، دون إنترنت ودون إرسال بياناتك لأي مكان."

            containsAny(q, "شكرا", "شكرًا", "يعطيك العافية", "ممتاز", "رائع") ->
                "العفو، هذا واجبي وفرحتي. سيارتك تستاهل العناية، وأنا هنا متى احتجتني."

            containsAny(q, "اتصال", "اتصل", "بلوتوث", "واي فاي", "وايفاي", "elm", "وحدة") ->
                "للاتصال: ركّب وحدة ELM327 في منفذ OBD-II وشغّل الإشعال. بالبلوتوث اقترن بها من إعدادات الهاتف أولًا " +
                    "(الرمز الشائع 1234 أو 0000) ثم اخترها من التطبيق. وبالواي فاي انضم لشبكة الوحدة من إعدادات الهاتف، " +
                    "وابقَ عليها حتى لو قال الهاتف إنها بلا إنترنت، ثم اتصل بالعنوان الشائع 192.168.0.10 والمنفذ 35000. " +
                    "وتأكد أن الوحدة غير متصلة بهاتف آخر."

            containsAny(q, "مسح", "امسح", "حذف الاكواد", "حذف الأكواد", "اطفاء اللمبة", "إطفاء اللمبة") ->
                "مسح الأكواد يطفئ لمبة الفحص مؤقتًا دون إصلاح السبب، ويحذف بيانات مفيدة للفني، " +
                    "ويؤثر على جاهزية فحص الانبعاثات. نصيحتي: سجّل الأكواد والتقرير أولًا، أصلح السبب، " +
                    "ثم امسح وأعد الفحص بعد دورة قيادة كاملة للتأكد من عدم عودة العطل."

            result == null ->
                "ليس عندي فحص بعد لأجيبك من بيانات سيارتك الفعلية. اتصل بالوحدة أو فعّل الوضع التجريبي، " +
                    "واضغط «فحص شامل الآن»، ثم عد واسألني وسأجيبك من النتائج مباشرة. " +
                    "وإن أردت شرح كود معين الآن، اكتبه لي مثل P0300."

            containsAny(q, "اخطر", "أخطر", "اسوا", "أسوأ", "اهم عطل", "أهم عطل", "الخطورة") ->
                mostSerious(result)

            containsAny(q, "قيادة", "اقود", "أقود", "امشي", "أمشي", "اسافر", "أسافر", "خطير") ->
                canDrive(result)

            containsAny(q, "بطارية", "دينامو", "شحن", "جهد", "كهرباء") ->
                battery(result)

            containsAny(q, "حرارة", "سخونة", "تبريد", "رديتر", "ثرموستات") ->
                coolant(result)

            containsAny(q, "وقود", "بنزين", "استهلاك", "خليط") ->
                fuel(result)

            containsAny(q, "اكواد", "أكواد", "اعطال", "أعطال", "لمبة") ->
                faultsSummary(result)

            containsAny(q, "افعل اولا", "أفعل أولا", "ابدأ", "ابدا", "الخطوة", "نصيحة", "اصلح", "أصلح") ->
                firstSteps(result)

            containsAny(q, "لخص", "لخّص", "ملخص", "حالة السيارة", "صحتها", "تقييم", "نتيجة") ->
                summary(result)

            else ->
                "سؤال جميل، لكني أجيب من بيانات الفحص الحالية. جرّب أن تسألني: ما أخطر عطل؟ هل أستطيع القيادة؟ " +
                    "ما حالة البطارية؟ ماذا أفعل أولًا؟ أو اكتب كود عطل مثل P0171. " +
                    "وإليك لمحة سريعة: " + summary(result)
        }
    }

    // ------------------------------------------------------------ Intents

    private fun explainCode(code: String, result: ScanResult?): String {
        val info = DtcDatabase.lookup(code)
        val present = result?.let {
            (it.storedDtcs + it.pendingDtcs).firstOrNull { dtc -> dtc.code == code }
        }
        return buildString {
            append("الكود $code يعني: ${info.titleArabic}، ودرجة خطورته ${info.severity.arabic}. ")
            append("الأسباب المحتملة: ${info.causesArabic.joinToString("؛ ")}. ")
            append("خطوات التحقق: ${info.checksArabic.joinToString("؛ ")}. ")
            when {
                present == null && result != null ->
                    append("وللعلم، هذا الكود لم يظهر في فحصك الأخير.")
                present?.pending == true ->
                    append("وهو ظاهر في فحصك الأخير ككود معلّق، أي لم يتأكد بعد.")
                present != null ->
                    append("وهو ظاهر فعلًا في فحصك الأخير، فلا تتجاهله.")
            }
            append("\n").append(DISCLAIMER)
        }
    }

    private fun mostSerious(result: ScanResult): String {
        val top = result.findings.maxWithOrNull(
            compareBy<Finding> { it.severity.rank }.thenBy { it.probability }
        )
        if (top == null || top.severity == Severity.OK) {
            return "خبر يفرح القلب: لا عطل خطر في فحصك الأخير، والمقاييس ضمن الحدود الطبيعية. " +
                "واصل الصيانة الدورية وأعد الفحص إن ظهرت أعراض."
        }
        return "أخطر ما وجدته: ${top.titleArabic} [${top.severity.arabic}، احتمال ${top.probability}%]. " +
            "${top.explanationArabic} " +
            "أول خطوات التحقق: ${top.checksArabic.joinToString("؛ ")}.\n$DISCLAIMER"
    }

    private fun canDrive(result: ScanResult): String {
        val danger = result.findings.filter { it.severity == Severity.DANGER }
        val warning = result.findings.filter { it.severity == Severity.WARNING }
        val coolant = result.measurement("05")?.value
        return when {
            coolant != null && coolant > 112 ->
                "لا، لا تقد السيارة الآن: حرارة سائل التبريد ${coolant.toInt()}°م فوق حد الخطر. " +
                    "توقف بأمان، أطفئ المحرك، واتركه يبرد تمامًا قبل أي فحص، ولا تفتح غطاء الرديتر وهو ساخن أبدًا."
            danger.isNotEmpty() ->
                "أنصحك ألا تقود إلا للضرورة القصوى ولمسافة قصيرة إلى فني: عندك ${danger.size} " +
                    "نتيجة بدرجة خطر، أبرزها ${danger.first().titleArabic}. " +
                    "القيادة الطويلة قد تفاقم الضرر وترفع كلفة الإصلاح.\n$DISCLAIMER"
            warning.isNotEmpty() ->
                "تستطيع القيادة بحذر ولمسافات معقولة، لكن لا تؤجل الإصلاح: عندك ${warning.size} " +
                    "تنبيه، أبرزها ${warning.first().titleArabic}. راقب حرارة المحرك ولمبة الفحص، " +
                    "وإن تغير صوت المحرك أو ضعفت قوته توقف وافحص.\n$DISCLAIMER"
            else ->
                "نعم، قُد واطمئن: لا أكواد خطر ولا تنبيهات في فحصك الأخير. " +
                    "يبقى الفحص الدوري عادة حسنة، وأنا هنا عند أي لمبة تظهر."
        }
    }

    private fun battery(result: ScanResult): String {
        val voltage = result.measurement("42")
            ?: return "لم تصلني قراءة جهد من سيارتك في هذا الفحص، فبعض السيارات لا تدعم هذا المقياس. " +
                "قياس الجهد بأداة خارجية عند البطارية هو البديل الأكيد."
        val v = voltage.value
        val verdict = when {
            v < 11.8 -> "منخفض جدًا وخطير؛ البطارية أو الشحن في حالة حرجة وقد لا تدور السيارة قريبًا."
            v < 13.0 -> "منخفض أثناء التشغيل؛ الشحن الطبيعي بين 13.5 و14.8V تقريبًا، فالدينامو أو البطارية أو التوصيلات تحتاج فحصًا."
            v <= 15.0 -> "ضمن الطبيعي، منظومة الشحن تبدو سليمة."
            else -> "مرتفع فوق الطبيعي؛ منظم شحن الدينامو قد يكون تالفًا ويهدد البطارية والوحدات الإلكترونية."
        }
        return "جهد وحدة التحكم عندك ${voltage.formatted()}، وهو $verdict " +
            "خطوات التحقق: قياس جهد البطارية مطفأ ومشغّلًا، فحص أطراف البطارية والأرضيات، واختبار البطارية تحت الحمل.\n$DISCLAIMER"
    }

    private fun coolant(result: ScanResult): String {
        val temp = result.measurement("05")
            ?: return "لم تصلني قراءة حرارة سائل التبريد في هذا الفحص. راقب مؤشر الحرارة في الطبلون، " +
                "وإن تجاوز المنتصف بكثير توقف بأمان وافحص مستوى السائل بعد أن يبرد المحرك تمامًا."
        val t = temp.value
        val verdict = when {
            t > 112 -> "فوق حد الخطر، توقف بأمان واترك المحرك يبرد، ولا تفتح غطاء الرديتر وهو ساخن."
            t > 102 -> "مرتفعة عن المعتاد، افحص المراوح ومستوى السائل والثرموستات قريبًا."
            t >= 70 -> "ضمن نطاق التشغيل الطبيعي، أحسنت."
            t >= 40 -> "منخفضة أثناء التشغيل؛ غالبًا الثرموستات عالق مفتوحًا ما يرفع استهلاك الوقود."
            else -> "باردة، وهذا طبيعي قبل إحماء المحرك؛ راقبها بعد عشر دقائق قيادة."
        }
        return "حرارة سائل التبريد عندك ${temp.formatted()}، وهي $verdict\n$DISCLAIMER"
    }

    private fun fuel(result: ScanResult): String {
        val level = result.measurement("2F")
        val ltft = result.measurement("07")
        val parts = mutableListOf<String>()
        level?.let {
            parts += "مستوى الوقود ${it.formatted()}" +
                if (it.value < 12) " وهو منخفض، عبّئ قريبًا حتى لا تجهد مضخة الوقود."
                else " وهو مريح."
        }
        ltft?.let {
            parts += "تصحيح الوقود طويل المدى ${it.formatted()}" + when {
                it.value > 12 -> "، أي أن وحدة التحكم تضيف وقودًا لتعويض خليط فقير؛ افحص تسرب الفراغ وحساس MAF وضغط الوقود."
                it.value < -12 -> "، أي خليط غني؛ افحص تسريب البخاخات وضغط الوقود وقراءة MAF."
                else -> "، ضمن الحدود الطبيعية تقريبًا."
            }
        }
        if (parts.isEmpty()) {
            return "لم تصلني قراءات وقود في هذا الفحص. أعد الفحص والمحرك يعمل، أو اسألني عن كود معين."
        }
        return parts.joinToString(" ") + "\n" + DISCLAIMER
    }

    private fun faultsSummary(result: ScanResult): String {
        val stored = result.storedDtcs
        val pending = result.pendingDtcs
        if (stored.isEmpty() && pending.isEmpty()) {
            return "لا أكواد أعطال مخزنة ولا معلقة في فحصك الأخير، ولمبة الفحص بريئة هذه المرة. " +
                "بعض الأعطال لا تظهر إلا أثناء القيادة، فأعد الفحص بعد رحلة كاملة إن وجدت أعراضًا."
        }
        return buildString {
            append("عندك ${stored.size} كود مخزن و${pending.size} كود معلق. ")
            (stored + pending).forEach { dtc ->
                val info = DtcDatabase.lookup(dtc.code)
                append("${dtc.code}: ${info.titleArabic} [${info.severity.arabic}]${if (dtc.pending) " (معلّق)" else ""}. ")
            }
            append("اسألني عن أي كود منها وسأشرحه بالتفصيل.\n").append(DISCLAIMER)
        }
    }

    private fun firstSteps(result: ScanResult): String {
        val ranked = result.findings
            .filter { it.severity.rank >= Severity.WARNING.rank }
            .sortedWith(compareByDescending<Finding> { it.severity.rank }.thenByDescending { it.probability })
        if (ranked.isEmpty()) {
            return "لا خطوات إصلاح عاجلة عندك، والحمد لله. حافظ على الصيانة الدورية: زيت وفلاتر وبواجي في مواعيدها، " +
                "وأعد الفحص كل فترة أو عند ظهور لمبة."
        }
        return buildString {
            append("ابدأ بالأهم، بهذا الترتيب:\n")
            ranked.take(3).forEachIndexed { index, finding ->
                append("${index + 1}. ${finding.titleArabic}: ")
                append(finding.checksArabic.joinToString("؛ "))
                append(".\n")
            }
            append(DISCLAIMER)
        }.trim()
    }

    private fun summary(result: ScanResult): String {
        val danger = result.findings.count { it.severity == Severity.DANGER }
        val warning = result.findings.count { it.severity == Severity.WARNING }
        val codes = result.storedDtcs.size + result.pendingDtcs.size
        val mood = when {
            danger > 0 -> "سيارتك تحتاج عناية عاجلة"
            warning > 0 -> "سيارتك تعمل لكن عندها ملاحظات لا تؤجلها"
            else -> "سيارتك في حال طيبة"
        }
        return "$mood: $codes كود عطل، و$danger نتيجة خطر، و$warning تنبيه، " +
            "من ${result.measurements.size} مقياسًا حيًا قرأته من مصدر: ${result.sourceArabic}. " +
            "اسألني «ماذا أفعل أولًا؟» وسأرتب لك الخطوات."
    }

    // ------------------------------------------------------------ Helpers

    private fun normalize(text: String): String = text
        .lowercase()
        .replace('إ', 'ا').replace('أ', 'ا').replace('آ', 'ا')
        .replace('ة', 'ه').replace('ى', 'ي')
        .trim()

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(normalize(it)) }
}
