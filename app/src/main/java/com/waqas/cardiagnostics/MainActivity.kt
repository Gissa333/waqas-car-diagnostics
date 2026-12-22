package com.waqas.cardiagnostics

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.waqas.cardiagnostics.data.ReportBuilder
import com.waqas.cardiagnostics.data.SessionStore
import com.waqas.cardiagnostics.demo.DemoSource
import com.waqas.cardiagnostics.diag.DiagnosticEngine
import com.waqas.cardiagnostics.diag.DtcDatabase
import com.waqas.cardiagnostics.model.Measurement
import com.waqas.cardiagnostics.model.ScanResult
import com.waqas.cardiagnostics.model.Severity
import com.waqas.cardiagnostics.obd.BluetoothTransport
import com.waqas.cardiagnostics.obd.ConnectionType
import com.waqas.cardiagnostics.obd.Elm327Client
import com.waqas.cardiagnostics.obd.WifiTransport
import java.util.concurrent.Executors

/**
 * Main screen: connection, live gauges, fault codes, rule-based report,
 * session history and about/copyright. UI is built programmatically with
 * only the Android SDK (no AndroidX) to keep the build minimal.
 */
class MainActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private var client: Elm327Client? = null
    private var connectionType = ConnectionType.BLUETOOTH
    private var demoMode = false
    private val demo = DemoSource()
    private var livePolling = false
    private var lastResult: ScanResult? = null
    private lateinit var store: SessionStore

    private lateinit var statusView: TextView
    private lateinit var gaugesGrid: GridLayout
    private lateinit var faultsView: TextView
    private lateinit var findingsView: TextView
    private lateinit var liveButton: Button
    private lateinit var connectionGroup: RadioGroup
    private lateinit var wifiFields: LinearLayout
    private lateinit var wifiHostInput: EditText
    private lateinit var wifiPortInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SessionStore(this)
        loadConnectionSettings()
        setContentView(buildUi())
        applyConnectionSettingsToUi()
        setStatus(
            "غير متصل. اختر وسيلة الاتصال: بلوتوث بعد الاقتران بالوحدة، أو واي فاي بعد الانضمام " +
                "لشبكة الوحدة، أو الوضع التجريبي دون سيارة، ثم اضغط «اتصال»."
        )
    }

    override fun onPause() {
        saveConnectionSettings()
        super.onPause()
    }

    override fun onDestroy() {
        livePolling = false
        io.execute { client?.close() }
        io.shutdown()
        super.onDestroy()
    }

    // ------------------------------------------------------- Connection prefs

    private fun loadConnectionSettings() {
        val prefs = getSharedPreferences(PREFS_CONNECTION, Context.MODE_PRIVATE)
        connectionType = try {
            ConnectionType.valueOf(
                prefs.getString(KEY_CONNECTION_TYPE, ConnectionType.BLUETOOTH.name)
                    ?: ConnectionType.BLUETOOTH.name
            )
        } catch (_: IllegalArgumentException) {
            ConnectionType.BLUETOOTH
        }
    }

    private fun savedWifiHost(): String =
        getSharedPreferences(PREFS_CONNECTION, Context.MODE_PRIVATE)
            .getString(KEY_WIFI_HOST, WifiTransport.DEFAULT_HOST)
            ?: WifiTransport.DEFAULT_HOST

    private fun savedWifiPort(): Int =
        getSharedPreferences(PREFS_CONNECTION, Context.MODE_PRIVATE)
            .getInt(KEY_WIFI_PORT, WifiTransport.DEFAULT_PORT)

    private fun saveConnectionSettings() {
        if (!::wifiHostInput.isInitialized) return
        val port = wifiPortInput.text.toString().trim().toIntOrNull()
        getSharedPreferences(PREFS_CONNECTION, Context.MODE_PRIVATE).edit()
            .putString(KEY_CONNECTION_TYPE, connectionType.name)
            .putString(KEY_WIFI_HOST, wifiHostInput.text.toString().trim())
            .apply {
                if (port != null && port in 1..65535) putInt(KEY_WIFI_PORT, port)
            }
            .apply()
    }

    private fun applyConnectionSettingsToUi() {
        wifiHostInput.setText(savedWifiHost())
        wifiPortInput.setText(savedWifiPort().toString())
        connectionGroup.check(
            when (connectionType) {
                ConnectionType.BLUETOOTH -> ID_RADIO_BLUETOOTH
                ConnectionType.WIFI -> ID_RADIO_WIFI
                ConnectionType.DEMO -> ID_RADIO_DEMO
            }
        )
        wifiFields.visibility =
            if (connectionType == ConnectionType.WIFI) View.VISIBLE else View.GONE
    }

    // ------------------------------------------------------------------ UI

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
            setBackgroundColor(COLOR_BG)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        root.addView(TextView(this).apply {
            text = "فحص السيارات المتقدم"
            textSize = 26f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "تشخيص OBD-II عبر ELM327 بلوتوث أو واي فاي • أكواد أعطال • بيانات حية • تحليل بالمقاييس"
            textSize = 13f
            setTextColor(COLOR_MUTED)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(12))
        })

        statusView = TextView(this).apply {
            textSize = 14f
            setTextColor(COLOR_ACCENT)
            background = rounded(COLOR_CARD, dp(12))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        root.addView(statusView)

        root.addView(sectionTitle("وسيلة الاتصال"))
        connectionGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            gravity = Gravity.CENTER
        }
        connectionGroup.addView(connectionRadio(ID_RADIO_BLUETOOTH, "بلوتوث"))
        connectionGroup.addView(connectionRadio(ID_RADIO_WIFI, "واي فاي"))
        connectionGroup.addView(connectionRadio(ID_RADIO_DEMO, "تجريبي"))
        connectionGroup.setOnCheckedChangeListener { _, checkedId ->
            connectionType = when (checkedId) {
                ID_RADIO_WIFI -> ConnectionType.WIFI
                ID_RADIO_DEMO -> ConnectionType.DEMO
                else -> ConnectionType.BLUETOOTH
            }
            wifiFields.visibility =
                if (connectionType == ConnectionType.WIFI) View.VISIBLE else View.GONE
            if (connectionType != ConnectionType.DEMO && demoMode) {
                demoMode = false
                setStatus("أُوقف الوضع التجريبي. اضغط «اتصال» للاتصال بالوحدة.")
            }
            saveConnectionSettings()
        }
        root.addView(connectionGroup)

        wifiFields = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
            visibility = View.GONE
        }
        wifiHostInput = wifiInput("عنوان IP", WifiTransport.DEFAULT_HOST, weight = 2f)
        wifiPortInput = wifiInput("المنفذ", WifiTransport.DEFAULT_PORT.toString(), weight = 1f)
        wifiFields.addView(wifiHostInput)
        wifiFields.addView(wifiPortInput)
        root.addView(wifiFields)
        root.addView(TextView(this).apply {
            text = "للواي فاي: انضم أولًا من إعدادات الهاتف إلى شبكة Wi-Fi الخاصة بالوحدة، " +
                "ثم اتصل. العنوان الافتراضي الشائع 192.168.0.10 والمنفذ 35000، وقد يختلف بحسب الوحدة."
            textSize = 12f
            setTextColor(COLOR_MUTED)
            setPadding(0, dp(6), 0, 0)
        })

        val buttons = GridLayout(this).apply {
            columnCount = 2
            setPadding(0, dp(12), 0, dp(4))
        }
        buttons.addView(actionButton("اتصال") { onConnectClicked() })
        buttons.addView(actionButton("قطع الاتصال") { disconnect() })
        buttons.addView(actionButton("فحص شامل الآن") { runScan() })
        liveButton = actionButton("بدء البيانات الحية") { toggleLive() }
        buttons.addView(liveButton)
        buttons.addView(actionButton("مسح أكواد الأعطال") { confirmClearCodes() })
        buttons.addView(actionButton("مشاركة التقرير") { shareReport() })
        buttons.addView(actionButton("نسخ التقرير") { copyReport() })
        buttons.addView(actionButton("سجل جلسات الفحص") { showHistory() })
        buttons.addView(actionButton("حول التطبيق والحقوق") { showAbout() })
        root.addView(buttons)

        root.addView(sectionTitle("لوحة المقاييس الحية"))
        gaugesGrid = GridLayout(this).apply { columnCount = 2 }
        root.addView(gaugesGrid)
        showGauges(emptyList())

        root.addView(sectionTitle("أكواد الأعطال"))
        faultsView = bodyText("لم يُجرَ فحص بعد.")
        root.addView(faultsView)

        root.addView(sectionTitle("تقرير التشخيص"))
        findingsView = bodyText("اضغط «فحص شامل الآن» بعد الاتصال أو تفعيل الوضع التجريبي.")
        root.addView(findingsView)

        root.addView(TextView(this).apply {
            text = "تنبيه: النتائج إرشادية مبنية على مقاييس OBD-II وقواعد عامة، ولا تغني عن فحص فني متخصص قبل استبدال أي قطعة."
            textSize = 12f
            setTextColor(COLOR_WARN)
            setPadding(0, dp(16), 0, 0)
        })

        return ScrollView(this).apply {
            setBackgroundColor(COLOR_BG)
            addView(root)
        }
    }

    private fun actionButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 14f
            setTextColor(Color.WHITE)
            background = rounded(COLOR_BUTTON, dp(12))
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(52)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            layoutParams = params
            setOnClickListener { onClick() }
        }

    private fun connectionRadio(id: Int, label: String): RadioButton =
        RadioButton(this).apply {
            this.id = id
            text = label
            textSize = 15f
            setTextColor(Color.WHITE)
            buttonTintList = ColorStateList.valueOf(COLOR_ACCENT)
            layoutParams = RadioGroup.LayoutParams(
                RadioGroup.LayoutParams.WRAP_CONTENT,
                RadioGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(8), 0, dp(8), 0) }
        }

    private fun wifiInput(hint: String, initial: String, weight: Float): EditText =
        EditText(this).apply {
            this.hint = hint
            setText(initial)
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(COLOR_MUTED)
            background = rounded(COLOR_CARD, dp(12))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
                .apply { setMargins(dp(4), 0, dp(4), 0) }
        }

    private fun sectionTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 18f
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(18), 0, dp(8))
    }

    private fun bodyText(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(COLOR_TEXT)
        background = rounded(COLOR_CARD, dp(12))
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setLineSpacing(0f, 1.25f)
    }

    private fun showGauges(measurements: List<Measurement>) {
        gaugesGrid.removeAllViews()
        if (measurements.isEmpty()) {
            gaugesGrid.addView(bodyText("لا بيانات حية بعد."))
            return
        }
        for (m in measurements) {
            val severity = DiagnosticEngine.severityOf(m)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(COLOR_CARD, dp(12))
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            }
            card.addView(TextView(this).apply {
                text = m.nameArabic
                textSize = 12f
                setTextColor(COLOR_MUTED)
            })
            card.addView(TextView(this).apply {
                text = m.formatted()
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(severityColor(severity))
            })
            card.addView(TextView(this).apply {
                text = severity.arabic
                textSize = 11f
                setTextColor(severityColor(severity))
            })
            gaugesGrid.addView(card)
        }
    }

    private fun severityColor(severity: Severity): Int = when (severity) {
        Severity.OK -> COLOR_ACCENT
        Severity.INFO -> COLOR_INFO
        Severity.WARNING -> COLOR_WARN
        Severity.DANGER -> COLOR_DANGER
    }

    private fun setStatus(text: String) {
        handler.post { statusView.text = text }
    }

    private fun toast(text: String) {
        handler.post { Toast.makeText(this, text, Toast.LENGTH_LONG).show() }
    }

    // ------------------------------------------------------------- Connect

    private fun onConnectClicked() {
        saveConnectionSettings()
        when (connectionType) {
            ConnectionType.BLUETOOTH -> onBluetoothConnectClicked()
            ConnectionType.WIFI -> connectWifi()
            ConnectionType.DEMO -> activateDemo()
        }
    }

    private fun disconnect() {
        livePolling = false
        liveButton.text = "بدء البيانات الحية"
        demoMode = false
        val old = client
        client = null
        io.execute { old?.close() }
        setStatus("قُطع الاتصال. اختر وسيلة واضغط «اتصال» عند الحاجة.")
    }

    private fun connectWifi() {
        val host = wifiHostInput.text.toString().trim()
        val port = wifiPortInput.text.toString().trim().toIntOrNull()
        if (host.isEmpty()) {
            toast("أدخل عنوان IP لوحدة ELM327 أولًا.")
            return
        }
        if (port == null || port !in 1..65535) {
            toast("أدخل منفذًا صحيحًا بين 1 و65535، والشائع 35000.")
            return
        }
        demoMode = false
        setStatus("جارٍ الاتصال بالوحدة عبر الواي فاي على $host:$port وتهيئة ELM327…")
        io.execute {
            try {
                val newClient = Elm327Client(WifiTransport(host, port))
                newClient.connect()
                client?.close()
                client = newClient
                setStatus("متصل بالوحدة عبر الواي فاي ($host:$port). شغّل إشعال السيارة ثم اضغط «فحص شامل الآن».")
            } catch (e: Exception) {
                setStatus(
                    "فشل اتصال الواي فاي: ${e.message ?: "خطأ غير معروف"} " +
                        "تأكد أن الهاتف منضم لشبكة الوحدة نفسها، فقد يقطع الهاتف الشبكة لعدم وجود إنترنت فيها."
                )
            }
        }
    }

    // ------------------------------------------------------------ Bluetooth

    private fun bluetoothAdapter(): BluetoothAdapter? {
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter
    }

    private fun ensureBluetoothPermissions(): Boolean {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                needed += Manifest.permission.BLUETOOTH_CONNECT
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                needed += Manifest.permission.BLUETOOTH_SCAN
            }
        } else {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                needed += Manifest.permission.ACCESS_FINE_LOCATION
            }
        }
        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), REQUEST_BLUETOOTH)
            toast("امنح صلاحيات البلوتوث ثم اضغط «اتصال» مرة أخرى.")
            return false
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun onBluetoothConnectClicked() {
        if (!ensureBluetoothPermissions()) return
        val adapter = bluetoothAdapter()
        if (adapter == null) {
            toast("هذا الجهاز لا يدعم البلوتوث.")
            return
        }
        if (!adapter.isEnabled) {
            toast("فعّل البلوتوث أولًا ثم حاول مجددًا.")
            return
        }
        val paired = adapter.bondedDevices?.toList().orEmpty()
        if (paired.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("لا أجهزة مقترنة")
                .setMessage("اقترن بوحدة ELM327 أولًا من إعدادات بلوتوث الهاتف (غالبًا رمز الاقتران 1234 أو 0000)، ثم عد واضغط «اتصال».")
                .setPositiveButton("حسنًا", null)
                .show()
            return
        }
        val names = paired.map { device ->
            val name = try { device.name } catch (_: SecurityException) { null }
            "${name ?: "جهاز بلوتوث"}\n${device.address}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("اختر وحدة ELM327")
            .setItems(names) { _, which -> connectTo(paired[which]) }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    @SuppressLint("MissingPermission")
    private fun connectTo(device: BluetoothDevice) {
        demoMode = false
        val name = try { device.name } catch (_: SecurityException) { null } ?: device.address
        setStatus("جارٍ الاتصال بـ $name عبر البلوتوث وتهيئة ELM327…")
        io.execute {
            try {
                bluetoothAdapter()?.cancelDiscovery()
                val newClient = Elm327Client(BluetoothTransport(device))
                newClient.connect()
                client?.close()
                client = newClient
                setStatus("متصل بـ $name. شغّل إشعال السيارة ثم اضغط «فحص شامل الآن».")
            } catch (e: Exception) {
                setStatus("فشل الاتصال: ${e.message ?: "خطأ غير معروف"}. تأكد أن الوحدة في منفذ OBD-II والإشعال يعمل وأنها غير متصلة بهاتف آخر.")
            }
        }
    }

    // ---------------------------------------------------------------- Demo

    private fun activateDemo() {
        demoMode = true
        setStatus("الوضع التجريبي يعمل ببيانات محاكاة وأعطال مزروعة للتجربة دون سيارة. لإيقافه اختر وسيلة أخرى أو اضغط «قطع الاتصال».")
        showGauges(demo.nextMeasurements())
    }

    // ---------------------------------------------------------------- Scan

    private fun runScan() {
        if (!demoMode && client?.isConnected != true) {
            toast("اتصل بوحدة ELM327 أولًا أو فعّل الوضع التجريبي.")
            return
        }
        setStatus("جارٍ الفحص: قراءة الأكواد والبيانات الحية وتحليلها…")
        io.execute {
            try {
                val result = if (demoMode) {
                    val measurements = demo.nextMeasurements()
                    val stored = demo.storedDtcs()
                    val pending = demo.pendingDtcs()
                    ScanResult(
                        System.currentTimeMillis(), "الوضع التجريبي (محاكاة)",
                        stored, pending, measurements,
                        DiagnosticEngine.diagnose(measurements, stored, pending)
                    )
                } else {
                    val c = client!!
                    val stored = c.readStoredDtcs()
                    val pending = c.readPendingDtcs()
                    val measurements = c.readLiveData()
                    ScanResult(
                        System.currentTimeMillis(), c.sourceArabic,
                        stored, pending, measurements,
                        DiagnosticEngine.diagnose(measurements, stored, pending)
                    )
                }
                lastResult = result
                store.save(result)
                handler.post { showResult(result) }
                setStatus("اكتمل الفحص وحُفظ في سجل الجلسات. راجع الاستنتاجات مرتبة بالأهمية.")
            } catch (e: Exception) {
                setStatus("تعذّر إكمال الفحص: ${e.message ?: "خطأ غير معروف"}")
            }
        }
    }

    private fun showResult(result: ScanResult) {
        showGauges(result.measurements)
        faultsView.text = buildString {
            appendLine("المخزنة:")
            if (result.storedDtcs.isEmpty()) appendLine("• لا أكواد مخزنة")
            result.storedDtcs.forEach {
                val info = DtcDatabase.lookup(it.code)
                appendLine("• ${it.code} — ${info.titleArabic} [${info.severity.arabic}]")
            }
            appendLine()
            appendLine("المعلقة:")
            if (result.pendingDtcs.isEmpty()) appendLine("• لا أكواد معلقة")
            result.pendingDtcs.forEach {
                val info = DtcDatabase.lookup(it.code)
                appendLine("• ${it.code} — ${info.titleArabic} [${info.severity.arabic}]")
            }
        }.trim()
        findingsView.text = result.findings.mapIndexed { index, f ->
            buildString {
                appendLine("${index + 1}. [${f.severity.arabic} | احتمال ${f.probability}%] ${f.titleArabic}")
                appendLine(f.explanationArabic)
                f.checksArabic.forEach { appendLine("• خطوة تحقق: $it") }
            }.trim()
        }.joinToString("\n\n")
    }

    // ------------------------------------------------------------- Live data

    private fun toggleLive() {
        if (livePolling) {
            livePolling = false
            liveButton.text = "بدء البيانات الحية"
            setStatus("أُوقفت البيانات الحية.")
            return
        }
        if (!demoMode && client?.isConnected != true) {
            toast("اتصل بوحدة ELM327 أولًا أو فعّل الوضع التجريبي.")
            return
        }
        livePolling = true
        liveButton.text = "إيقاف البيانات الحية"
        setStatus("البيانات الحية تعمل وتتحدث كل ثانية ونصف تقريبًا.")
        pollLive()
    }

    private fun pollLive() {
        if (!livePolling) return
        io.execute {
            val measurements = try {
                if (demoMode) demo.nextMeasurements() else client?.readLiveData().orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
            if (measurements.isNotEmpty()) {
                handler.post { showGauges(measurements) }
            }
            handler.postDelayed({ pollLive() }, 1500)
        }
    }

    // ------------------------------------------------------------ Clear DTCs

    private fun confirmClearCodes() {
        if (demoMode) {
            toast("مسح الأكواد لا يُنفذ في الوضع التجريبي.")
            return
        }
        if (client?.isConnected != true) {
            toast("اتصل بوحدة ELM327 أولًا.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("تحذير: مسح أكواد الأعطال")
            .setMessage(
                "سيؤدي المسح إلى حذف الأكواد المخزنة وبيانات الإطار المجمد وإطفاء لمبة الفحص مؤقتًا، " +
                    "دون إصلاح سبب العطل. قد يؤثر أيضًا على جاهزية فحص الانبعاثات حتى تكمل السيارة دورات قيادة جديدة.\n\n" +
                    "سجّل الأكواد والتقرير أولًا. هل أنت متأكد من المسح؟"
            )
            .setPositiveButton("نعم، امسح الأكواد") { _, _ -> clearCodes() }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun clearCodes() {
        setStatus("جارٍ مسح أكواد الأعطال (Mode 04)…")
        io.execute {
            try {
                val ok = client?.clearDtcs() == true
                setStatus(
                    if (ok) "مُسحت الأكواد. قُد السيارة دورة كاملة ثم أعد الفحص للتأكد من عدم عودتها."
                    else "لم تؤكد وحدة التحكم المسح. أعد المحاولة والإشعال يعمل والمحرك مطفأ إن لزم."
                )
            } catch (e: Exception) {
                setStatus("تعذّر المسح: ${e.message ?: "خطأ غير معروف"}")
            }
        }
    }

    // ------------------------------------------------------- Report & history

    private fun currentReport(): String? {
        val result = lastResult
        if (result == null) {
            toast("أجرِ فحصًا أولًا حتى يتوفر تقرير.")
            return null
        }
        return ReportBuilder.build(result)
    }

    private fun shareReport() {
        val report = currentReport() ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "تقرير فحص سيارة")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        startActivity(Intent.createChooser(intent, "مشاركة التقرير"))
    }

    private fun copyReport() {
        val report = currentReport() ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("تقرير فحص سيارة", report))
        toast("نُسخ التقرير.")
    }

    private fun showHistory() {
        val reports = store.loadReports()
        if (reports.isEmpty()) {
            toast("لا جلسات فحص محفوظة بعد.")
            return
        }
        val titles = reports.map { report ->
            report.lineSequence().firstOrNull { it.startsWith("التاريخ:") } ?: "جلسة فحص"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("سجل جلسات الفحص")
            .setItems(titles) { _, which ->
                AlertDialog.Builder(this)
                    .setTitle(titles[which])
                    .setMessage(reports[which])
                    .setPositiveButton("إغلاق", null)
                    .show()
            }
            .setNeutralButton("حذف السجل كله") { _, _ ->
                store.clear()
                toast("حُذف سجل الجلسات.")
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("حول التطبيق")
            .setMessage(
                "فحص السيارات المتقدم — الإصدار 1.0.0\n" +
                    "تطبيق أندرويد لفحص السيارات عبر OBD-II ووحدة ELM327 بالبلوتوث أو الواي فاي: أكواد أعطال، بيانات حية، " +
                    "وتشخيص بالقواعد والمقاييس مع قاعدة معرفة عربية تضم ${DtcDatabase.knownCount()} كودًا شائعًا.\n\n" +
                    "© 2026 وقاص عباس جاويش التوم\n" +
                    "جميع الحقوق محفوظة.\n" +
                    "البريد: wjaweesh@gmail.com\n" +
                    "الهاتف: +966545237041\n\n" +
                    "هذا البرنامج ملكية خاصة؛ لا يجوز نسخه أو توزيعه أو تعديله دون إذن كتابي من المالك. " +
                    "النتائج إرشادية ولا تغني عن فحص فني متخصص."
            )
            .setPositiveButton("إغلاق", null)
            .show()
    }

    // --------------------------------------------------------------- Helpers

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    companion object {
        private const val REQUEST_BLUETOOTH = 1001
        private const val PREFS_CONNECTION = "connection_settings"
        private const val KEY_CONNECTION_TYPE = "connection_type"
        private const val KEY_WIFI_HOST = "wifi_host"
        private const val KEY_WIFI_PORT = "wifi_port"
        private const val ID_RADIO_BLUETOOTH = 2001
        private const val ID_RADIO_WIFI = 2002
        private const val ID_RADIO_DEMO = 2003
        private val COLOR_BG = Color.parseColor("#0B1220")
        private val COLOR_CARD = Color.parseColor("#16233B")
        private val COLOR_BUTTON = Color.parseColor("#1D4ED8")
        private val COLOR_TEXT = Color.parseColor("#E5E7EB")
        private val COLOR_MUTED = Color.parseColor("#94A3B8")
        private val COLOR_ACCENT = Color.parseColor("#22C55E")
        private val COLOR_INFO = Color.parseColor("#38BDF8")
        private val COLOR_WARN = Color.parseColor("#F59E0B")
        private val COLOR_DANGER = Color.parseColor("#EF4444")
    }
}
