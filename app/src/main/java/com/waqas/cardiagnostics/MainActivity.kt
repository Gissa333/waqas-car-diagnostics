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
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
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
import com.waqas.cardiagnostics.diag.FarahAssistant
import com.waqas.cardiagnostics.model.Measurement
import com.waqas.cardiagnostics.model.ScanResult
import com.waqas.cardiagnostics.model.Severity
import com.waqas.cardiagnostics.obd.BluetoothTransport
import com.waqas.cardiagnostics.obd.ConnectionType
import com.waqas.cardiagnostics.obd.Elm327Client
import com.waqas.cardiagnostics.obd.WifiTransport
import com.waqas.cardiagnostics.ui.AppIcon
import com.waqas.cardiagnostics.ui.Design
import com.waqas.cardiagnostics.ui.FarahMood
import com.waqas.cardiagnostics.ui.FarahView
import com.waqas.cardiagnostics.ui.GaugeView
import com.waqas.cardiagnostics.ui.IconDrawable
import java.util.concurrent.Executors

/**
 * Main screen: luxury dark design with glowing interactive icons, Farah the
 * animated on-device assistant, connection, live ring gauges, fault codes,
 * rule-based report and session history. UI is built programmatically with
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
    private var farahTapCount = 0

    private lateinit var scrollView: ScrollView
    private lateinit var statusView: TextView
    private lateinit var farahView: FarahView
    private lateinit var farahBubble: TextView
    private lateinit var gaugesGrid: GridLayout
    private lateinit var faultsView: TextView
    private lateinit var findingsView: TextView
    private lateinit var assistantInput: EditText
    private lateinit var assistantAnswer: TextView
    private lateinit var liveButton: Button
    private lateinit var connectionGroup: RadioGroup
    private lateinit var wifiFields: LinearLayout
    private lateinit var wifiHostInput: EditText
    private lateinit var wifiPortInput: EditText
    private lateinit var homeSection: View
    private lateinit var gaugesSection: View
    private lateinit var faultsSection: View
    private lateinit var assistantSection: View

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
        setFarah(
            FarahMood.HAPPY,
            "أهلًا بك! أنا فرح، مساعدتك في فحص السيارة. اتصل بالوحدة أو جرّب الوضع التجريبي، " +
                "وأنا أشرح لك كل شيء بابتسامة."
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
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        homeSection = buildHeader()
        root.addView(homeSection)
        root.addView(buildFarahCard())

        statusView = TextView(this).apply {
            textSize = 14f
            setTextColor(Design.CYAN)
            background = Design.card(this@MainActivity, 16)
            elevation = dp(4).toFloat()
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setLineSpacing(0f, 1.25f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(12), 0, 0) }
        }
        root.addView(statusView)

        root.addView(sectionHeader(AppIcon.CONNECT, "وسيلة الاتصال", Design.CYAN))
        connectionGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            gravity = Gravity.CENTER
        }
        connectionGroup.addView(
            connectionRadio(ID_RADIO_BLUETOOTH, "بلوتوث", AppIcon.BLUETOOTH, Design.CYAN)
        )
        connectionGroup.addView(
            connectionRadio(ID_RADIO_WIFI, "واي فاي", AppIcon.WIFI, Design.GOLD)
        )
        connectionGroup.addView(
            connectionRadio(ID_RADIO_DEMO, "تجريبي", AppIcon.PLAY, Design.GREEN)
        )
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
            setPadding(0, dp(10), 0, 0)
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
            setTextColor(Design.MUTED)
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(0f, 1.25f)
        })

        val buttons = GridLayout(this).apply {
            columnCount = 2
            setPadding(0, dp(14), 0, dp(4))
        }
        buttons.addView(
            actionButton("اتصال", AppIcon.CONNECT, Design.ButtonStyle.GREEN) { onConnectClicked() }
        )
        buttons.addView(
            actionButton("قطع الاتصال", AppIcon.DISCONNECT, Design.ButtonStyle.NEUTRAL) { disconnect() }
        )
        buttons.addView(
            actionButton("فحص شامل الآن", AppIcon.SCAN, Design.ButtonStyle.GOLD) { runScan() }
        )
        liveButton = actionButton("بدء البيانات الحية", AppIcon.PULSE, Design.ButtonStyle.PRIMARY) {
            toggleLive()
        }
        buttons.addView(liveButton)
        buttons.addView(
            actionButton("مسح أكواد الأعطال", AppIcon.CLEAR, Design.ButtonStyle.DANGER) {
                confirmClearCodes()
            }
        )
        buttons.addView(
            actionButton("مشاركة التقرير", AppIcon.SHARE, Design.ButtonStyle.VIOLET) { shareReport() }
        )
        buttons.addView(
            actionButton("نسخ التقرير", AppIcon.COPY, Design.ButtonStyle.NEUTRAL) { copyReport() }
        )
        buttons.addView(
            actionButton("سجل جلسات الفحص", AppIcon.HISTORY, Design.ButtonStyle.NEUTRAL) { showHistory() }
        )
        buttons.addView(
            actionButton("حول التطبيق والحقوق", AppIcon.INFO, Design.ButtonStyle.NEUTRAL) { showAbout() }
        )
        root.addView(buttons)

        gaugesSection = sectionHeader(AppIcon.GAUGE, "لوحة المقاييس الحية", Design.CYAN)
        root.addView(gaugesSection)
        gaugesGrid = GridLayout(this).apply { columnCount = 2 }
        root.addView(gaugesGrid)
        showGauges(emptyList())

        faultsSection = sectionHeader(AppIcon.FAULT, "أكواد الأعطال", Design.DANGER)
        root.addView(faultsSection)
        faultsView = bodyText("لم يُجرَ فحص بعد.")
        root.addView(faultsView)

        root.addView(sectionHeader(AppIcon.REPORT, "تقرير التشخيص", Design.GOLD))
        findingsView = bodyText("اضغط «فحص شامل الآن» بعد الاتصال أو تفعيل الوضع التجريبي.")
        root.addView(findingsView)

        assistantSection = sectionHeader(AppIcon.CHAT, "اسأل فرح — المساعد الذكي المحلي", Design.VIOLET)
        root.addView(assistantSection)
        root.addView(buildAssistantCard())

        root.addView(TextView(this).apply {
            text = "تنبيه: النتائج إرشادية مبنية على مقاييس OBD-II وقواعد عامة، ولا تغني عن فحص فني متخصص قبل استبدال أي قطعة."
            textSize = 12f
            setTextColor(Design.WARN)
            setPadding(0, dp(18), 0, 0)
            setLineSpacing(0f, 1.25f)
        })

        scrollView = ScrollView(this).apply {
            background = Design.pageBackground()
            isFillViewport = true
            addView(root)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Design.pageBackground()
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(scrollView)
            addView(buildBottomNav())
        }
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Design.headerCard(this@MainActivity)
            elevation = dp(8).toFloat()
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val logo = ImageView(this).apply {
            setImageDrawable(IconDrawable(AppIcon.CAR, Design.GOLD, dp(54)))
            contentDescription = "شعار فحص السيارات"
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
        }
        Design.attachGlowPress(logo)
        logo.setOnClickListener {
            setFarah(FarahMood.LAUGHING, "هذه سيارتك تحت رعايتي، لا تقلق عليها وأنا معك.")
            restoreFarahMoodLater()
        }
        header.addView(logo)

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(this).apply {
            text = "فحص السيارات المتقدم"
            textSize = 24f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        texts.addView(TextView(this).apply {
            text = "تشخيص OBD-II عبر ELM327 بلوتوث أو واي فاي • أكواد أعطال • بيانات حية • تحليل بالمقاييس"
            textSize = 12.5f
            setTextColor(Design.MUTED)
            setPadding(0, dp(3), 0, 0)
            setLineSpacing(0f, 1.25f)
        })
        texts.addView(TextView(this).apply {
            text = "الإصدار 1.1.0  •  مع فرح مساعدتك الذكية"
            textSize = 11.5f
            setTextColor(Design.GOLD)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(6), 0, 0)
        })
        header.addView(texts)
        return header
    }

    private fun buildFarahCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Design.card(this@MainActivity, 22)
            elevation = dp(6).toFloat()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(12), 0, 0) }
        }
        farahView = FarahView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(112))
        }
        Design.attachGlowPress(farahView)
        farahView.setOnClickListener { onFarahTapped() }
        card.addView(farahView)

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        nameRow.addView(ImageView(this).apply {
            setImageDrawable(IconDrawable(AppIcon.SPARKLE, Design.GOLD, dp(18)))
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
        })
        nameRow.addView(TextView(this).apply {
            text = " فرح — مساعدتك الذكية"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Design.GOLD)
        })
        texts.addView(nameRow)
        farahBubble = TextView(this).apply {
            textSize = 14f
            setTextColor(Design.TEXT)
            background = Design.card(this@MainActivity, 16)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setLineSpacing(0f, 1.3f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(6), 0, 0) }
        }
        texts.addView(farahBubble)
        texts.addView(TextView(this).apply {
            text = "المسني لأضحك، واسألني في قسم «اسأل فرح» بالأسفل."
            textSize = 11.5f
            setTextColor(Design.MUTED)
            setPadding(0, dp(6), 0, 0)
        })
        card.addView(texts)
        return card
    }

    private fun buildAssistantCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Design.card(this@MainActivity, 20)
            elevation = dp(5).toFloat()
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        card.addView(TextView(this).apply {
            text = "أجيبك من بيانات فحص سيارتك الحالية وقاعدة الأكواد، داخل جهازك دون إنترنت."
            textSize = 12.5f
            setTextColor(Design.MUTED)
            setLineSpacing(0f, 1.25f)
        })

        val chips = GridLayout(this).apply {
            columnCount = 2
            setPadding(0, dp(10), 0, dp(2))
        }
        for (suggestion in FarahAssistant.SUGGESTIONS) {
            chips.addView(chipButton(suggestion) {
                assistantInput.setText(suggestion)
                askFarah()
            })
        }
        card.addView(chips)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        assistantInput = EditText(this).apply {
            hint = "اكتب سؤالك أو كود عطل مثل P0171"
            textSize = 14f
            setTextColor(Design.TEXT)
            setHintTextColor(Design.MUTED)
            background = Design.card(this@MainActivity, 14)
            setPadding(dp(12), dp(11), dp(12), dp(11))
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEND
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    askFarah()
                    true
                } else {
                    false
                }
            }
        }
        row.addView(assistantInput)
        val askButton = Button(this).apply {
            text = "اسأل"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = Design.glowButton(this@MainActivity, Design.ButtonStyle.VIOLET, 14)
            elevation = dp(4).toFloat()
            setCompoundDrawablesWithIntrinsicBounds(
                null,
                IconDrawable(AppIcon.CHAT, Color.WHITE, dp(20)),
                null, null
            )
            compoundDrawablePadding = dp(2)
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(58))
                .apply { setMargins(dp(8), 0, 0, 0) }
            setOnClickListener { askFarah() }
        }
        Design.attachGlowPress(askButton)
        row.addView(askButton)
        card.addView(row)

        assistantAnswer = TextView(this).apply {
            text = "أنا جاهزة. أجرِ فحصًا ثم اسألني، أو جرّب أحد الأسئلة الجاهزة أعلاه."
            textSize = 14f
            setTextColor(Design.TEXT)
            background = Design.card(this@MainActivity, 16)
            setPadding(dp(12), dp(11), dp(12), dp(11))
            setLineSpacing(0f, 1.35f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(10), 0, 0) }
        }
        card.addView(assistantAnswer)
        return card
    }

    private fun buildBottomNav(): View {
        val nav = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            gravity = Gravity.CENTER
            background = Design.card(this@MainActivity, 0)
            elevation = dp(10).toFloat()
            setPadding(dp(8), dp(6), dp(8), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val tabs = listOf(
            Triple(ID_NAV_HOME, "الرئيسية", AppIcon.HOME),
            Triple(ID_NAV_GAUGES, "المقاييس", AppIcon.GAUGE),
            Triple(ID_NAV_FAULTS, "الأعطال", AppIcon.FAULT),
            Triple(ID_NAV_FARAH, "فرح", AppIcon.CHAT)
        )
        for ((id, label, icon) in tabs) {
            val tab = RadioButton(this).apply {
                this.id = id
                text = label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Design.TEXT)
                gravity = Gravity.CENTER
                buttonDrawable = null
                background = Design.pill(this@MainActivity, Design.CYAN_DEEP)
                setCompoundDrawablesWithIntrinsicBounds(
                    null,
                    IconDrawable(icon, Design.GOLD, dp(24)),
                    null, null
                )
                compoundDrawablePadding = dp(1)
                setPadding(dp(4), dp(6), dp(4), dp(6))
                layoutParams = RadioGroup.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(dp(3), 0, dp(3), 0) }
            }
            Design.attachGlowPress(tab)
            nav.addView(tab)
        }
        nav.check(ID_NAV_HOME)
        nav.setOnCheckedChangeListener { _, checkedId ->
            val target = when (checkedId) {
                ID_NAV_GAUGES -> gaugesSection
                ID_NAV_FAULTS -> faultsSection
                ID_NAV_FARAH -> assistantSection
                else -> homeSection
            }
            handler.post {
                scrollView.smoothScrollTo(0, (target.top - dp(10)).coerceAtLeast(0))
            }
        }
        return nav
    }

    // ------------------------------------------------------------- Farah

    private fun setFarah(mood: FarahMood, phrase: String) {
        handler.post {
            if (::farahView.isInitialized) farahView.mood = mood
            if (::farahBubble.isInitialized) farahBubble.text = phrase
        }
    }

    private fun restoreFarahMoodLater() {
        handler.postDelayed({
            val result = lastResult
            when {
                result == null -> setFarah(
                    FarahMood.HAPPY,
                    "أنا معك خطوة بخطوة. اتصل بالوحدة أو فعّل التجريبي متى جاهز."
                )
                result.findings.any { it.severity == Severity.DANGER } -> setFarah(
                    FarahMood.WORRIED,
                    "عندي قلق من نتيجة الفحص الأخيرة، راجع الأعطال الخطرة أولًا ولا تؤجلها."
                )
                result.findings.any { it.severity == Severity.WARNING } -> setFarah(
                    FarahMood.ENCOURAGING,
                    "فيه ملاحظات بسيطة في فحصك، اسألني «ماذا أفعل أولًا؟» وأرتبها لك."
                )
                else -> setFarah(
                    FarahMood.LAUGHING,
                    "فحصك الأخير يفرح القلب، سيارتك في حال طيبة."
                )
            }
        }, 2600)
    }

    private fun onFarahTapped() {
        farahTapCount++
        val phrases = listOf(
            "هههه، دغدغتني! أنا فرح، وفرحتي تكبر حين تكون سيارتك سليمة.",
            "أضحك معك دائمًا، لكن لا تنسَ فحص سيارتك دوريًا يا بطل.",
            "ابتسامتك وصلتني. اسألني عن أي عطل وسأشرحه لك بلا تعقيد.",
            "أنا جاهزة للفحص متى جاهز أنت، والضحك علينا والتشخيص عليّ."
        )
        setFarah(FarahMood.LAUGHING, phrases[(farahTapCount - 1) % phrases.size])
        restoreFarahMoodLater()
    }

    private fun askFarah() {
        val question = assistantInput.text.toString().trim()
        if (question.isEmpty()) {
            toast("اكتب سؤالك لفرح أولًا.")
            return
        }
        setFarah(FarahMood.THINKING, "لحظة، أراجع بيانات سيارتك وأفكر في إجابتك…")
        handler.postDelayed({
            val answer = FarahAssistant.answer(question, lastResult)
            assistantAnswer.text = answer
            val result = lastResult
            when {
                result != null && result.findings.any { it.severity == Severity.DANGER } ->
                    setFarah(
                        FarahMood.WORRIED,
                        "أجبتك بالأسفل، لكن عندي قلق من عطل خطر في فحصك، انتبه له أولًا."
                    )
                result == null -> setFarah(
                    FarahMood.ENCOURAGING,
                    "أجبتك بما أستطيع الآن، وبعد أول فحص سأجيبك من بيانات سيارتك نفسها."
                )
                else -> setFarah(
                    FarahMood.HAPPY,
                    "أجبتك بالأسفل. اسألني المزيد متى شئت، أنا لا أملّ منك ولا من سيارتك."
                )
            }
        }, 450)
    }

    // ----------------------------------------------------------- UI helpers

    private fun actionButton(
        label: String,
        icon: AppIcon,
        style: Design.ButtonStyle,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = label
        textSize = 13.5f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        background = Design.glowButton(this@MainActivity, style, 16)
        elevation = dp(4).toFloat()
        setCompoundDrawablesWithIntrinsicBounds(
            null,
            IconDrawable(icon, Color.WHITE, dp(24)),
            null, null
        )
        compoundDrawablePadding = dp(1)
        setPadding(dp(6), dp(7), dp(6), dp(7))
        layoutParams = GridLayout.LayoutParams().apply {
            width = 0
            height = dp(72)
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            setMargins(dp(4), dp(4), dp(4), dp(4))
        }
        setOnClickListener { onClick() }
        Design.attachGlowPress(this)
    }

    private fun chipButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 12.5f
        setTextColor(Design.TEXT)
        background = Design.pill(this@MainActivity, Design.VIOLET_DEEP)
        elevation = dp(3).toFloat()
        setPadding(dp(8), dp(7), dp(8), dp(7))
        layoutParams = GridLayout.LayoutParams().apply {
            width = 0
            height = dp(44)
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            setMargins(dp(3), dp(3), dp(3), dp(3))
        }
        setOnClickListener { onClick() }
        Design.attachGlowPress(this)
    }

    private fun connectionRadio(
        id: Int,
        label: String,
        icon: AppIcon,
        accent: Int
    ): RadioButton = RadioButton(this).apply {
        this.id = id
        text = label
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Design.TEXT)
        gravity = Gravity.CENTER
        buttonDrawable = null
        background = Design.pill(this@MainActivity, accent)
        elevation = dp(4).toFloat()
        setCompoundDrawablesWithIntrinsicBounds(
            null,
            IconDrawable(icon, Color.WHITE, dp(26)),
            null, null
        )
        compoundDrawablePadding = dp(1)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        layoutParams = RadioGroup.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { setMargins(dp(4), 0, dp(4), 0) }
        Design.attachGlowPress(this)
    }

    private fun wifiInput(hint: String, initial: String, weight: Float): EditText =
        EditText(this).apply {
            this.hint = hint
            setText(initial)
            textSize = 15f
            setTextColor(Design.TEXT)
            setHintTextColor(Design.MUTED)
            background = Design.card(this@MainActivity, 14)
            elevation = dp(3).toFloat()
            setPadding(dp(12), dp(11), dp(12), dp(11))
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
                .apply { setMargins(dp(4), 0, dp(4), 0) }
        }

    private fun sectionHeader(icon: AppIcon, text: String, accent: Int): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(20), 0, dp(9))
            addView(ImageView(this@MainActivity).apply {
                setImageDrawable(IconDrawable(icon, accent, dp(24)))
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            })
            addView(TextView(this@MainActivity).apply {
                this.text = " $text"
                textSize = 18f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(View(this@MainActivity).apply {
                background = Design.pill(this@MainActivity, accent)
                layoutParams = LinearLayout.LayoutParams(0, dp(2), 1f)
                    .apply { setMargins(dp(10), 0, 0, 0) }
            })
        }

    private fun bodyText(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(Design.TEXT)
        background = Design.card(this@MainActivity, 18)
        elevation = dp(4).toFloat()
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setLineSpacing(0f, 1.3f)
    }

    private fun showGauges(measurements: List<Measurement>) {
        gaugesGrid.removeAllViews()
        if (measurements.isEmpty()) {
            gaugesGrid.addView(bodyText("لا بيانات حية بعد. اتصل بالوحدة أو فعّل التجريبي، وستظهر العدادات هنا متوهجة بألوان حالتها."))
            return
        }
        for (m in measurements) {
            val severity = DiagnosticEngine.severityOf(m)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = Design.card(this@MainActivity, 18)
                elevation = dp(5).toFloat()
                setPadding(dp(8), dp(10), dp(8), dp(10))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            }
            val gauge = GaugeView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(104), dp(104))
                setMeasurement(m, severity)
            }
            Design.attachGlowPress(gauge)
            gauge.setOnClickListener {
                assistantInput.setText("ما حالة ${m.nameArabic}؟")
                setFarah(
                    when (severity) {
                        Severity.DANGER -> FarahMood.WORRIED
                        Severity.WARNING -> FarahMood.ENCOURAGING
                        else -> FarahMood.HAPPY
                    },
                    "${m.nameArabic} الآن ${m.formatted()}، وحالته ${severity.arabic}. " +
                        "اسألني عنه في قسم «اسأل فرح» إن أردت تفاصيل."
                )
                restoreFarahMoodLater()
            }
            card.addView(gauge)
            card.addView(TextView(this).apply {
                text = m.nameArabic
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Design.MUTED)
                setPadding(0, dp(2), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = severity.arabic
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(severityColor(severity))
            })
            gaugesGrid.addView(card)
        }
    }

    private fun severityColor(severity: Severity): Int = when (severity) {
        Severity.OK -> Design.GREEN
        Severity.INFO -> Design.CYAN
        Severity.WARNING -> Design.WARN
        Severity.DANGER -> Design.DANGER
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
        setFarah(FarahMood.HAPPY, "قطعنا الاتصال بهدوء. أنا هنا متى أردت فحصًا جديدًا.")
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
        setFarah(FarahMood.ENCOURAGING, "أتصل بالوحدة عبر الواي فاي الآن، لحظات وأضحك لك عند النجاح.")
        io.execute {
            try {
                val newClient = Elm327Client(WifiTransport(host, port))
                newClient.connect()
                client?.close()
                client = newClient
                setStatus("متصل بالوحدة عبر الواي فاي ($host:$port). شغّل إشعال السيارة ثم اضغط «فحص شامل الآن».")
                setFarah(
                    FarahMood.LAUGHING,
                    "تم الاتصال بالواي فاي! شغّل الإشعال واضغط «فحص شامل الآن» ودع الباقي عليّ."
                )
            } catch (e: Exception) {
                setStatus(
                    "فشل اتصال الواي فاي: ${e.message ?: "خطأ غير معروف"} " +
                        "تأكد أن الهاتف منضم لشبكة الوحدة نفسها، فقد يقطع الهاتف الشبكة لعدم وجود إنترنت فيها."
                )
                setFarah(
                    FarahMood.WORRIED,
                    "لم ينجح اتصال الواي فاي. تأكد أنك منضم لشبكة الوحدة وباقٍ عليها، ثم حاول مجددًا وأنا معك."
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
            setFarah(FarahMood.ENCOURAGING, "فعّل البلوتوث من إعدادات الهاتف، ثم عد إليّ وسنكمل معًا.")
            return
        }
        val paired = adapter.bondedDevices?.toList().orEmpty()
        if (paired.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("لا أجهزة مقترنة")
                .setMessage("اقترن بوحدة ELM327 أولًا من إعدادات بلوتوث الهاتف (غالبًا رمز الاقتران 1234 أو 0000)، ثم عد واضغط «اتصال».")
                .setPositiveButton("حسنًا", null)
                .show()
            setFarah(
                FarahMood.ENCOURAGING,
                "اقترن بالوحدة من إعدادات البلوتوث أولًا، رمزها الشائع 1234 أو 0000، ثم عد إليّ."
            )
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
        setFarah(FarahMood.ENCOURAGING, "أتصل بـ $name عبر البلوتوث الآن، لحظات قليلة.")
        io.execute {
            try {
                bluetoothAdapter()?.cancelDiscovery()
                val newClient = Elm327Client(BluetoothTransport(device))
                newClient.connect()
                client?.close()
                client = newClient
                setStatus("متصل بـ $name. شغّل إشعال السيارة ثم اضغط «فحص شامل الآن».")
                setFarah(
                    FarahMood.LAUGHING,
                    "تم الاتصال! شغّل الإشعال واضغط «فحص شامل الآن» وسأقرأ سيارتك كتابًا مفتوحًا."
                )
            } catch (e: Exception) {
                setStatus("فشل الاتصال: ${e.message ?: "خطأ غير معروف"}. تأكد أن الوحدة في منفذ OBD-II والإشعال يعمل وأنها غير متصلة بهاتف آخر.")
                setFarah(
                    FarahMood.WORRIED,
                    "لم ينجح الاتصال. تأكد أن الوحدة في منفذها والإشعال يعمل وغير متصلة بهاتف آخر، ثم حاول مجددًا."
                )
            }
        }
    }

    // ---------------------------------------------------------------- Demo

    private fun activateDemo() {
        demoMode = true
        setStatus("الوضع التجريبي يعمل ببيانات محاكاة وأعطال مزروعة للتجربة دون سيارة. لإيقافه اختر وسيلة أخرى أو اضغط «قطع الاتصال».")
        setFarah(
            FarahMood.LAUGHING,
            "الوضع التجريبي يعمل! جرّب «فحص شامل الآن» واسألني عن الأعطال المزروعة، سأضحك وأشرح معًا."
        )
        showGauges(demo.nextMeasurements())
    }

    // ---------------------------------------------------------------- Scan

    private fun runScan() {
        if (!demoMode && client?.isConnected != true) {
            toast("اتصل بوحدة ELM327 أولًا أو فعّل الوضع التجريبي.")
            setFarah(
                FarahMood.ENCOURAGING,
                "اتصل بالوحدة أولًا أو فعّل التجريبي، ثم أفحص لك السيارة من أولها لآخرها."
            )
            return
        }
        setStatus("جارٍ الفحص: قراءة الأكواد والبيانات الحية وتحليلها…")
        setFarah(FarahMood.THINKING, "أفحص سيارتك الآن: أقرأ الأكواد والمقاييس وأحللها، لحظات وأخبرك.")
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
                val danger = result.findings.count { it.severity == Severity.DANGER }
                val warning = result.findings.count { it.severity == Severity.WARNING }
                when {
                    danger > 0 -> setFarah(
                        FarahMood.WORRIED,
                        "اكتمل الفحص، لكن عندي قلق: $danger نتيجة بدرجة خطر. اسألني «ما أخطر عطل؟» وسأدلك على البداية."
                    )
                    warning > 0 -> setFarah(
                        FarahMood.ENCOURAGING,
                        "اكتمل الفحص. فيه $warning تنبيه يستحق العناية، اسألني «ماذا أفعل أولًا؟» وأرتبها لك."
                    )
                    else -> setFarah(
                        FarahMood.LAUGHING,
                        "اكتمل الفحص والنتيجة تفرح القلب: لا أعطال خطرة. سيارتك تستاهل ابتسامة كبيرة."
                    )
                }
            } catch (e: Exception) {
                setStatus("تعذّر إكمال الفحص: ${e.message ?: "خطأ غير معروف"}")
                setFarah(
                    FarahMood.WORRIED,
                    "تعذّر إكمال الفحص هذه المرة. تأكد من الاتصال والإشعال ثم حاول مجددًا، أنا بانتظارك."
                )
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
            setFarah(FarahMood.HAPPY, "أوقفنا البيانات الحية. العدادات تستريح وأنا لا أستريح من خدمتك.")
            return
        }
        if (!demoMode && client?.isConnected != true) {
            toast("اتصل بوحدة ELM327 أولًا أو فعّل الوضع التجريبي.")
            return
        }
        livePolling = true
        liveButton.text = "إيقاف البيانات الحية"
        setStatus("البيانات الحية تعمل وتتحدث كل ثانية ونصف تقريبًا.")
        setFarah(
            FarahMood.ENCOURAGING,
            "البيانات الحية تعمل والعدادات تتحرك. المس أي عداد وسأخبرك بحالته."
        )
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
            setFarah(FarahMood.HAPPY, "في التجريبي لا نمسح شيئًا، الأعطال هنا للعب والتعلم فقط.")
            return
        }
        if (client?.isConnected != true) {
            toast("اتصل بوحدة ELM327 أولًا.")
            return
        }
        setFarah(
            FarahMood.WORRIED,
            "انتبه قبل المسح: سجل الأكواد والتقرير أولًا، فالمسح يخفي اللمبة ولا يصلح السبب."
        )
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
        setFarah(FarahMood.THINKING, "أمسح الأكواد الآن كما طلبت، ثم نراقب عودتها بعد دورة قيادة.")
        io.execute {
            try {
                val ok = client?.clearDtcs() == true
                setStatus(
                    if (ok) "مُسحت الأكواد. قُد السيارة دورة كاملة ثم أعد الفحص للتأكد من عدم عودتها."
                    else "لم تؤكد وحدة التحكم المسح. أعد المحاولة والإشعال يعمل والمحرك مطفأ إن لزم."
                )
                if (ok) {
                    setFarah(
                        FarahMood.HAPPY,
                        "مُسحت الأكواد. قُد دورة كاملة ثم عد إليّ لنفحص ونتأكد أنها لم ترجع."
                    )
                } else {
                    setFarah(
                        FarahMood.WORRIED,
                        "لم تؤكد وحدة التحكم المسح. جرّب والإشعال يعمل والمحرك مطفأ إن لزم."
                    )
                }
            } catch (e: Exception) {
                setStatus("تعذّر المسح: ${e.message ?: "خطأ غير معروف"}")
                setFarah(FarahMood.WORRIED, "تعذّر المسح هذه المرة، تأكد من الاتصال وحاول مجددًا.")
            }
        }
    }

    // ------------------------------------------------------- Report & history

    private fun currentReport(): String? {
        val result = lastResult
        if (result == null) {
            toast("أجرِ فحصًا أولًا حتى يتوفر تقرير.")
            setFarah(FarahMood.ENCOURAGING, "أجرِ فحصًا أولًا وسأجهز لك تقريرًا يليق بسيارتك.")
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
        setFarah(FarahMood.HAPPY, "التقرير جاهز للمشاركة، أرسله لمن يهمه أمر سيارتك.")
    }

    private fun copyReport() {
        val report = currentReport() ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("تقرير فحص سيارة", report))
        toast("نُسخ التقرير.")
        setFarah(FarahMood.HAPPY, "نُسخ التقرير، الصقه أينما تشاء.")
    }

    private fun showHistory() {
        val reports = store.loadReports()
        if (reports.isEmpty()) {
            toast("لا جلسات فحص محفوظة بعد.")
            setFarah(FarahMood.ENCOURAGING, "لا جلسات محفوظة بعد، أول فحص سيكون بداية سجل جميل.")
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
                "فحص السيارات المتقدم — الإصدار 1.1.0\n" +
                    "تطبيق أندرويد لفحص السيارات عبر OBD-II ووحدة ELM327 بالبلوتوث أو الواي فاي: أكواد أعطال، بيانات حية بعدّادات متحركة، " +
                    "وتشخيص بالقواعد والمقاييس مع قاعدة معرفة عربية تضم ${DtcDatabase.knownCount()} كودًا شائعًا، " +
                    "ومساعدة ذكية محلية اسمها فرح تشرح النتائج وتجيب عن أسئلتك دون إنترنت.\n\n" +
                    "© 2026 وقاص عباس جاويش التوم\n" +
                    "جميع الحقوق محفوظة.\n" +
                    "البريد: wjaweesh@gmail.com\n" +
                    "الهاتف: +966545237041\n\n" +
                    "هذا البرنامج ملكية خاصة؛ لا يجوز نسخه أو توزيعه أو تعديله دون إذن كتابي من المالك. " +
                    "النتائج إرشادية ولا تغني عن فحص فني متخصص."
            )
            .setPositiveButton("إغلاق", null)
            .show()
        setFarah(FarahMood.HAPPY, "هذا تطبيق وقاص، وأنا فرح في خدمتك وخدمة سيارتك دائمًا.")
    }

    // --------------------------------------------------------------- Helpers

    private fun dp(value: Int): Int = Design.dp(this, value)

    companion object {
        private const val REQUEST_BLUETOOTH = 1001
        private const val PREFS_CONNECTION = "connection_settings"
        private const val KEY_CONNECTION_TYPE = "connection_type"
        private const val KEY_WIFI_HOST = "wifi_host"
        private const val KEY_WIFI_PORT = "wifi_port"
        private const val ID_RADIO_BLUETOOTH = 2001
        private const val ID_RADIO_WIFI = 2002
        private const val ID_RADIO_DEMO = 2003
        private const val ID_NAV_HOME = 2101
        private const val ID_NAV_GAUGES = 2102
        private const val ID_NAV_FAULTS = 2103
        private const val ID_NAV_FARAH = 2104
    }
}
