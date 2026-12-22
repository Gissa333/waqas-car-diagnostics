package com.waqas.cardiagnostics.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID

/** وسيلة الاتصال بوحدة ELM327 أو مصدر البيانات. */
enum class ConnectionType(val arabic: String) {
    BLUETOOTH("بلوتوث"),
    WIFI("واي فاي"),
    DEMO("تجريبي")
}

/**
 * قناة نقل ثنائية الاتجاه إلى وحدة ELM327.
 *
 * توحّد هذه الواجهة Bluetooth SPP وWi-Fi TCP حتى يستعمل [Elm327Client]
 * منطق الأوامر والتهيئة والقراءة نفسه دون تكرار. كل الدوال حاجبة
 * (blocking) ويجب استدعاؤها من خيط خلفي.
 */
interface ElmTransport {
    /** وصف عربي لمصدر الاتصال يظهر في الحالة والتقرير. */
    val labelArabic: String

    val isConnected: Boolean

    /** تيار الإدخال بعد نجاح [open]، وnull قبلها أو بعد الإغلاق. */
    val input: InputStream?

    /** تيار الإخراج بعد نجاح [open]، وnull قبلها أو بعد الإغلاق. */
    val output: OutputStream?

    /** يفتح الاتصال فعليًا. @throws IOException برسالة عربية عند الفشل. */
    fun open()

    /** يغلق التيارات والمقبس؛ آمن للاستدعاء المتكرر. */
    fun close()
}

/** اتصال Bluetooth Classic (SPP) بوحدة ELM327 مقترنة. */
class BluetoothTransport(private val device: BluetoothDevice) : ElmTransport {

    private var socket: BluetoothSocket? = null
    override var input: InputStream? = null
        private set
    override var output: OutputStream? = null
        private set

    override val labelArabic: String
        @SuppressLint("MissingPermission")
        get() {
            val name = try {
                device.name
            } catch (_: SecurityException) {
                null
            }
            return "وحدة ELM327 عبر البلوتوث (${name ?: device.address})"
        }

    override val isConnected: Boolean get() = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    override fun open() {
        close()
        val s = device.createRfcommSocketToServiceRecord(SPP_UUID)
        try {
            // إلغاء البحث عن الأجهزة مسؤولية المستدعي قبل الاتصال.
            s.connect()
        } catch (e: IOException) {
            try { s.close() } catch (_: IOException) {}
            throw IOException(
                "تعذّر الاتصال بالوحدة عبر البلوتوث. تأكد أنها في منفذ OBD-II " +
                    "والإشعال يعمل وأنها غير متصلة بهاتف آخر.",
                e
            )
        }
        socket = s
        input = s.inputStream
        output = s.outputStream
    }

    override fun close() {
        try { input?.close() } catch (_: IOException) {}
        try { output?.close() } catch (_: IOException) {}
        try { socket?.close() } catch (_: IOException) {}
        input = null
        output = null
        socket = null
    }

    companion object {
        /** UUID القياسي لملف المنفذ التسلسلي SPP في وحدات ELM327. */
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}

/**
 * اتصال Wi-Fi TCP بوحدة ELM327 لاسلكية.
 *
 * أغلب الوحدات الشائعة تنشئ شبكة خاصة بها وتستمع على
 * 192.168.0.10 منفذ 35000، لكن العنوان يختلف بحسب الشركة،
 * لذلك يقبل التطبيق تعديل IP والمنفذ من الواجهة.
 */
class WifiTransport(
    private val host: String,
    private val port: Int,
    private val connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS
) : ElmTransport {

    private var socket: Socket? = null
    override var input: InputStream? = null
        private set
    override var output: OutputStream? = null
        private set

    override val labelArabic: String
        get() = "وحدة ELM327 عبر الواي فاي ($host:$port)"

    override val isConnected: Boolean
        get() = socket?.let { it.isConnected && !it.isClosed } == true

    override fun open() {
        close()
        val trimmedHost = host.trim()
        if (trimmedHost.isEmpty()) {
            throw IOException("أدخل عنوان IP لوحدة ELM327 أولًا.")
        }
        if (port !in 1..65535) {
            throw IOException("المنفذ غير صحيح؛ يجب أن يكون بين 1 و65535.")
        }
        val s = Socket()
        try {
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(trimmedHost, port), connectTimeoutMs)
        } catch (e: UnknownHostException) {
            closeQuietly(s)
            throw IOException(
                "عنوان IP غير معروف ($trimmedHost). تحقق من العنوان ومن انضمام الهاتف لشبكة الوحدة.",
                e
            )
        } catch (e: SocketTimeoutException) {
            closeQuietly(s)
            throw IOException(
                "انتهت مهلة الاتصال بالوحدة على $trimmedHost:$port. تأكد أن الهاتف منضم " +
                    "لشبكة Wi-Fi الخاصة بالوحدة وأن الإشعال يعمل، ثم حاول مجددًا.",
                e
            )
        } catch (e: ConnectException) {
            closeQuietly(s)
            throw IOException(
                "رفضت الوحدة الاتصال على $trimmedHost:$port. قد يكون المنفذ مختلفًا في وحدتك؛ " +
                    "راجع دليلها أو جرّب العنوان الافتراضي 192.168.0.10:35000.",
                e
            )
        } catch (e: IOException) {
            closeQuietly(s)
            throw IOException(
                "تعذّر الاتصال بالوحدة عبر الواي فاي على $trimmedHost:$port: " +
                    (e.message ?: "خطأ شبكة غير معروف"),
                e
            )
        }
        socket = s
        input = s.getInputStream()
        output = s.getOutputStream()
    }

    override fun close() {
        try { input?.close() } catch (_: IOException) {}
        try { output?.close() } catch (_: IOException) {}
        socket?.let { closeQuietly(it) }
        input = null
        output = null
        socket = null
    }

    private fun closeQuietly(s: Socket) {
        try { s.close() } catch (_: IOException) {}
    }

    companion object {
        const val DEFAULT_HOST = "192.168.0.10"
        const val DEFAULT_PORT = 35000
        const val DEFAULT_CONNECT_TIMEOUT_MS = 5000
    }
}
