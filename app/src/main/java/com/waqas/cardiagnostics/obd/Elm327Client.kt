package com.waqas.cardiagnostics.obd

import android.bluetooth.BluetoothDevice
import com.waqas.cardiagnostics.model.Dtc
import com.waqas.cardiagnostics.model.Measurement
import java.io.IOException

/**
 * عميل ELM327 لوحدات OBD-II، يعمل فوق أي [ElmTransport]:
 * Bluetooth Classic SPP أو Wi-Fi TCP، بمنطق أوامر واحد.
 *
 * كل الاستدعاءات حاجبة (blocking) ويجب أن تعمل على خيط خلفي.
 * المستدعي مسؤول عن صلاحيات البلوتوث عند استعماله.
 */
class Elm327Client(private val transport: ElmTransport) {

    /** توافق خلفي: اتصال بلوتوث مباشر بجهاز مقترن. */
    constructor(device: BluetoothDevice) : this(BluetoothTransport(device))

    val isConnected: Boolean get() = transport.isConnected

    /** وصف عربي لوسيلة الاتصال الحالية يظهر في التقرير. */
    val sourceArabic: String get() = transport.labelArabic

    fun connect() {
        transport.open()
        try {
            initialize()
        } catch (e: Exception) {
            transport.close()
            throw e
        }
    }

    /** تسلسل تهيئة ELM327 القياسي. */
    private fun initialize() {
        sendCommand("ATZ", timeoutMs = 3000)   // إعادة ضبط
        sendCommand("ATE0")                    // إيقاف الصدى
        sendCommand("ATL0")                    // إيقاف فواصل الأسطر
        sendCommand("ATS0")                    // إيقاف المسافات
        sendCommand("ATH0")                    // إيقاف الترويسات
        sendCommand("ATSP0")                   // بروتوكول تلقائي
    }

    /**
     * يرسل أمرًا واحدًا ويقرأ حتى علامة ELM ‏('>') أو انتهاء المهلة.
     * @throws IOException عند فشل النقل أو انتهاء المهلة.
     */
    @Synchronized
    fun sendCommand(command: String, timeoutMs: Long = 2500): String {
        val out = transport.output ?: throw IOException("غير متصل بوحدة ELM327")
        val inp = transport.input ?: throw IOException("غير متصل بوحدة ELM327")
        // تصريف أي بايتات قديمة قبل الإرسال.
        try {
            while (inp.available() > 0) inp.read()
        } catch (_: IOException) {
        }
        out.write((command + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()

        val deadline = System.currentTimeMillis() + timeoutMs
        val buffer = StringBuilder()
        val chunk = ByteArray(256)
        // مقبس البلوتوث لا يدعم مهلة قراءة، فنستطلع available() حتى
        // تصل علامة ELM أو تنتهي المهلة الكلية؛ يعمل ذلك مع TCP أيضًا.
        while (System.currentTimeMillis() < deadline) {
            val available = inp.available()
            if (available > 0) {
                val read = inp.read(chunk, 0, minOf(available, chunk.size))
                if (read > 0) {
                    buffer.append(String(chunk, 0, read, Charsets.US_ASCII))
                    if (buffer.contains('>')) break
                }
            } else {
                Thread.sleep(25)
            }
        }
        val response = buffer.toString()
        if (response.isBlank()) {
            throw IOException("لا رد من وحدة ELM327 على الأمر $command (مهلة ${timeoutMs}ms)")
        }
        return response
    }

    /** يقرأ مقياسًا حيًا واحدًا (Mode 01)؛ null إن لم تدعمه السيارة. */
    fun readPid(pid: String): Measurement? {
        val raw = try {
            sendCommand("01$pid")
        } catch (_: IOException) {
            return null
        }
        if (raw.contains("NO DATA", ignoreCase = true)) return null
        return ObdParser.parsePid(raw, pid)
    }

    /** يقرأ كل المقاييس الحية المدعومة، متخطيًا غير المدعوم. */
    fun readLiveData(): List<Measurement> =
        ObdParser.PIDS.mapNotNull { readPid(it.pid) }

    /** أكواد الأعطال المخزنة (Mode 03). */
    fun readStoredDtcs(): List<Dtc> =
        ObdParser.parseDtcs(sendCommand("03", timeoutMs = 4000), pending = false)

    /** أكواد الأعطال المعلقة (Mode 07). */
    fun readPendingDtcs(): List<Dtc> = try {
        ObdParser.parseDtcs(sendCommand("07", timeoutMs = 4000), pending = true)
    } catch (_: IOException) {
        emptyList()
    }

    /**
     * يمسح أكواد الأعطال وبيانات الإطار المجمد (Mode 04).
     * لا يُستدعى إلا بعد تأكيد صريح من المستخدم في الواجهة.
     * يعيد true عندما تؤكد وحدة التحكم بـ "44".
     */
    fun clearDtcs(): Boolean {
        val raw = sendCommand("04", timeoutMs = 4000)
        return ObdParser.cleanHex(raw).contains("44")
    }

    fun close() = transport.close()
}
