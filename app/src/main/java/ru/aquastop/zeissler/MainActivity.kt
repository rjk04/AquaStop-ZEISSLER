package ru.aquastop.zeissler

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.net.wifi.WifiManager
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

private data class Sensor(
    val number: Int,
    var name: String,
    val wireless: Boolean,
    var wet: Boolean? = null,
    var connected: Boolean? = null,
    var battery: Int? = null,
    var lastUpdate: Long? = null
)

class MainActivity : Activity() {

    private val bg = Color.rgb(16, 28, 43)
    private val card = Color.rgb(29, 48, 69)
    private val muted = Color.rgb(159, 180, 201)
    private val green = Color.rgb(74, 222, 128)
    private val blue = Color.rgb(96, 165, 250)
    private val orange = Color.rgb(251, 146, 60)
    private val red = Color.rgb(239, 100, 80)
    private val white = Color.WHITE

    private val sensors = mutableListOf(
        Sensor(1, "Посудомоечная машина", false),
        Sensor(2, "Под мойкой", false),
        Sensor(3, "Бойлер", false),
        Sensor(4, "Стиральная машина", true),
        Sensor(5, "Ванна", true)
    )

    private var coldOpen: Boolean? = null
    private var hotOpen: Boolean? = null
    private var alarm: Boolean? = null
    private var controllerConnected = false

    private var batteryThreshold = 20
    private var connectionTimeout = 5

    private var page = "home"
    private val events = mutableListOf<String>()
    private var currentScroll: ScrollView? = null

    // DIRECT WI-FI
    private val mainHandler = Handler(Looper.getMainLooper())
    private val networkExecutor = Executors.newSingleThreadExecutor()

    private var wifiChecking = false
    private var wifiChecked = false
    private var wifiName = "НЕ ОПРЕДЕЛЕНО"
    private var phoneIp = "НЕ ОПРЕДЕЛЁН"
    private var gatewayIp = "НЕ ОПРЕДЕЛЁН"
    private var wifiResult = "ПРОВЕРКА НЕ ВЫПОЛНЯЛАСЬ"
    private var portResults = mutableMapOf<Int, String>()

    private val prefs by lazy {
        getSharedPreferences("aquastop_settings", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadSettings()
        render()
    }

    override fun onDestroy() {
        super.onDestroy()
        networkExecutor.shutdownNow()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun background(
        color: Int,
        radius: Int = 14
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun text(
        value: String,
        size: Float = 16f,
        color: Int = white,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(dp(2), dp(3), dp(2), dp(3))
        }
    }

    private fun column(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
    }

    private fun row(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun add(
        parent: LinearLayout,
        view: View,
        weight: Float = 0f
    ) {
        val params = if (weight > 0f) {
            LinearLayout.LayoutParams(0, -2, weight)
        } else {
            LinearLayout.LayoutParams(-1, -2)
        }
        params.bottomMargin = dp(8)
        parent.addView(view, params)
    }

    private fun section(title: String): TextView {
        return text(title, 17f, white, true).apply {
            setPadding(dp(3), dp(12), dp(3), dp(8))
        }
    }

    private fun panel(): LinearLayout {
        return column().apply {
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = this@MainActivity.background(card)
        }
    }

    private fun button(
        title: String,
        color: Int,
        action: () -> Unit,
        enabled: Boolean = true
    ): Button {
        return Button(this).apply {
            text = title
            textSize = 12f
            isAllCaps = false
            setTextColor(white)
            background = this@MainActivity.background(color, 10)
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.4f
            setOnClickListener {
                if (enabled) action()
            }
        }
    }

    // DIRECT WI-FI: ПОЛУЧЕНИЕ ПАРАМЕТРОВ

    private fun ipFromInt(value: Int): String {
        return listOf(
            value and 0xff,
            (value shr 8) and 0xff,
            (value shr 16) and 0xff,
            (value shr 24) and 0xff
        ).joinToString(".")
    }

    private fun readWifiInfo(): Boolean {
        return try {
            val manager = applicationContext.getSystemService(
                WIFI_SERVICE
            ) as WifiManager

            val info = manager.connectionInfo
            val dhcp = manager.dhcpInfo

            wifiName = info.ssid
                ?.replace("\"", "")
                ?.takeIf {
                    it.isNotBlank() &&
                    it != "<unknown ssid>"
                } ?: "ИМЯ СЕТИ НЕ ДОСТУПНО"

            phoneIp = if (dhcp.ipAddress != 0) {
                ipFromInt(dhcp.ipAddress)
            } else {
                "НЕ ОПРЕДЕЛЁН"
            }

            gatewayIp = if (dhcp.gateway != 0) {
                ipFromInt(dhcp.gateway)
            } else {
                "НЕ ОПРЕДЕЛЁН"
            }

            dhcp.ipAddress != 0 && dhcp.gateway != 0
        } catch (e: Exception) {
            wifiResult = "ОШИБКА ЧТЕНИЯ WI-FI: ${e.message}"
            false
        }
    }

    // DIRECT WI-FI: ПРОВЕРКА TCP-ПОРТОВ

    private fun checkPort(
        host: String,
        port: Int
    ): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(
                    InetSocketAddress(
                        InetAddress.getByName(host),
                        port
                    ),
                    1800
                )
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun startWifiCheck() {

        if (wifiChecking) return

        wifiChecking = true
        wifiChecked = false
        wifiResult = "ПОЛУЧЕНИЕ СЕТЕВЫХ ПАРАМЕТРОВ..."
        portResults.clear()
        render()

        networkExecutor.execute {

            val infoAvailable = readWifiInfo()

            if (!infoAvailable) {
                mainHandler.post {
                    wifiChecking = false
                    wifiChecked = true
                    wifiResult =
                        "НЕ УДАЛОСЬ ПОЛУЧИТЬ ПАРАМЕТРЫ WI-FI"
                    render()
                }
                return@execute
            }

            val host = gatewayIp
            val ports = listOf(80, 6668, 8080)
            val results = mutableMapOf<Int, String>()

            for (port in ports) {
                val opened = checkPort(host, port)
                results[port] = if (opened) {
                    "ОТКРЫТ"
                } else {
                    "НЕ ОТВЕЧАЕТ"
                }
            }

            mainHandler.post {
                portResults = results
                wifiChecking = false
                wifiChecked = true

                val openedCount = results.values.count {
                    it == "ОТКРЫТ"
                }

                wifiResult = when {
                    openedCount > 0 ->
                        "ОБНАРУЖЕНЫ ДОСТУПНЫЕ ПОРТЫ"
                    else ->
                        "TCP-ПОРТЫ НЕ ОТВЕЧАЮТ"
                }

                render()
            }
        }
    }

    private fun isSensorAvailable(sensor: Sensor): Boolean {
        if (sensor.connected != true) return false

        val timestamp = sensor.lastUpdate ?: return false
        val age = System.currentTimeMillis() - timestamp

        return age >= 0 &&
            age <= connectionTimeout * 60_000L
    }

    private fun unavailableCount(): Int {
        return sensors.count { !isSensorAvailable(it) }
    }

    private fun formatLastUpdate(timestamp: Long?): String {
        if (timestamp == null) return "Нет данных"

        return SimpleDateFormat(
            "dd.MM.yyyy HH:mm:ss",
            Locale.getDefault()
        ).format(Date(timestamp))
    }

    private fun render() {
        val previousScroll = currentScroll?.scrollY ?: 0

        val root = column().apply {
            setBackgroundColor(bg)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val scroll = ScrollView(this)
        scroll.addView(root)
        currentScroll = scroll

        when (page) {
            "home" -> homeScreen(root)
            "journal" -> journalScreen(root)
            "settings" -> settingsScreen(root)
            "diagnostics" -> diagnosticsScreen(root)
            "controller" -> controllerScreen(root)
        }

        setContentView(scroll)

        scroll.post {
            scroll.scrollTo(0, previousScroll)
        }
    }

    // ГЛАВНЫЙ ЭКРАН

    private fun homeScreen(root: LinearLayout) {

        val header = row()
        val titleBlock = column()

        add(titleBlock, text("АКВАСТОП", 25f, white, true))
        add(titleBlock, text(
            "ZEISSLER · CONTROL SYSTEM · 4.9",
            10f,
            muted
        ))

        header.addView(
            titleBlock,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        header.addView(text(
            if (controllerConnected) "СВЯЗЬ ЕСТЬ"
            else "НЕТ СВЯЗИ",
            13f,
            if (controllerConnected) green else orange,
            true
        ))

        add(root, header)
        add(root, section("СОСТОЯНИЕ СИСТЕМЫ"))

        val system = panel()

        add(system, text(
            when {
                alarm == true -> "АВАРИЯ"
                !controllerConnected -> "КОНТРОЛЛЕР НЕ ПОДКЛЮЧЁН"
                alarm == false -> "СОСТОЯНИЕ ПОЛУЧЕНО"
                else -> "СОСТОЯНИЕ НЕИЗВЕСТНО"
            },
            19f,
            when {
                alarm == true -> red
                controllerConnected -> green
                else -> orange
            },
            true
        ))

        add(system, text(
            "Подтверждённых данных от контроллера: " +
                if (controllerConnected) "есть" else "нет",
            13f,
            muted
        ))

        add(system, text(
            "Недоступных датчиков: ${unavailableCount()} из 5",
            13f,
            orange
        ))

        add(system, text(
            "Мокрых датчиков: " +
                "${sensors.count { it.wet == true }} из 5",
            13f,
            muted
        ))

        add(root, system)

        add(root, section("УПРАВЛЕНИЕ КРАНАМИ"))

        valveCard(root, "ХОЛОДНАЯ ВОДА · ХВС · №1", coldOpen, blue)
        valveCard(root, "ГОРЯЧАЯ ВОДА · ГВС · №2", hotOpen, orange)

        add(root, section("ДАТЧИКИ ПРОТЕЧКИ"))
        sensors.forEach { sensorCard(root, it) }

        add(root, section("АВАРИЙНОЕ УПРАВЛЕНИЕ"))

        val alarmPanel = panel()

        add(alarmPanel, text(
            when (alarm) {
                true -> "АВАРИЯ ПОДТВЕРЖДЕНА"
                false -> "АВАРИЯ НЕ ПОДТВЕРЖДЕНА"
                null -> "НЕТ ДАННЫХ О СОСТОЯНИИ АВАРИИ"
            },
            16f,
            if (alarm == true) red else orange,
            true
        ))

        add(alarmPanel, text(
            "Сброс аварии будет доступен после реализации реального обмена с контроллером и получения подтверждённых состояний всех датчиков.",
            12f,
            muted
        ))

        add(alarmPanel, button("СБРОС АВАРИИ", red, {}, false))
        add(root, alarmPanel)

        add(root, button(
            "ПОДКЛЮЧЕНИЕ КОНТРОЛЛЕРА",
            blue,
            {
                page = "controller"
                render()
            }
        ))

        navigation(root)

        add(root, text(
            "Версия 4.9 · DIRECT WI-FI · Проверка локальной сети",
            10f,
            muted
        ))
    }

    // КАРТОЧКИ КРАНОВ

    private fun valveCard(
        root: LinearLayout,
        name: String,
        isOpen: Boolean?,
        color: Int
    ) {
        val box = panel()

        add(box, text(name, 14f, white, true))

        add(box, text(
            when (isOpen) {
                true -> "СОСТОЯНИЕ: ОТКРЫТ"
                false -> "СОСТОЯНИЕ: ЗАКРЫТ"
                null -> "СОСТОЯНИЕ: НЕИЗВЕСТНО"
            },
            18f,
            if (isOpen == null) orange else color,
            true
        ))

        add(box, text(
            "Управление недоступно: нет подтверждённого канала связи с контроллером.",
            12f,
            muted
        ))

        val controls = row()

        controls.addView(
            button("ОТКРЫТЬ", green, {}, false),
            LinearLayout.LayoutParams(0, dp(52), 1f)
        )

        controls.addView(
            button("ЗАКРЫТЬ", red, {}, false),
            LinearLayout.LayoutParams(0, dp(52), 1f)
        )

        add(box, controls)
        add(root, box)
    }

    // КАРТОЧКИ ДАТЧИКОВ

    private fun sensorCard(
        root: LinearLayout,
        sensor: Sensor
    ) {
        val box = panel()
        val top = row()
        val info = column()

        add(info, text(
            "${sensor.number}. ${sensor.name}",
            14f,
            white,
            true
        ))

        add(info, text(
            if (sensor.wireless) "РАДИОДАТЧИК"
            else "ПРОВОДНОЙ ДАТЧИК",
            10f,
            muted
        ))

        top.addView(
            info,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val available = isSensorAvailable(sensor)

        val stateText = when {
            sensor.wet == true -> "ПРОТЕЧКА"
            sensor.wet == false && available -> "СУХО"
            else -> "НЕИЗВЕСТНО"
        }

        val stateColor = when {
            sensor.wet == true -> red
            sensor.wet == false && available -> green
            else -> orange
        }

        top.addView(text(stateText, 12f, stateColor, true))
        add(box, top)

        add(box, text(
            if (available) "СВЯЗЬ: ПОДТВЕРЖДЕНА"
            else "СВЯЗЬ: НЕ ПОДТВЕРЖДЕНА",
            12f,
            if (available) green else orange,
            true
        ))

        add(box, text(
            "Последний реальный сигнал: " +
                formatLastUpdate(sensor.lastUpdate),
            11f,
            muted
        ))

        if (sensor.wireless) {
            val battery = sensor.battery

            add(box, text(
                "Заряд аккумулятора: " +
                    (battery?.let { "$it%" } ?: "НЕТ ДАННЫХ"),
                13f,
                if (battery == null) orange
                else if (battery <= batteryThreshold) orange
                else green,
                true
            ))

            if (battery != null && battery <= batteryThreshold) {
                add(box, text(
                    "НИЗКИЙ ЗАРЯД АККУМУЛЯТОРА",
                    11f,
                    orange,
                    true
                ))
            }
        }

        add(root, box)
    }

    // НАВИГАЦИЯ

    private fun navigation(root: LinearLayout) {
        add(root, section("РАЗДЕЛЫ"))

        val nav = row()

        val items = listOf(
            "Главная" to "home",
            "Журнал" to "journal",
            "Настройки" to "settings",
            "Диагностика" to "diagnostics"
        )

        items.forEach { item ->
            val b = button(
                item.first,
                if (page == item.second) blue else card,
                {
                    page = item.second
                    render()
                }
            )

            nav.addView(
                b,
                LinearLayout.LayoutParams(0, dp(48), 1f)
            )
        }

        add(root, nav)
    }

    // ИНФОРМАЦИОННАЯ КАРТОЧКА

    private fun controllerInfo(
        root: LinearLayout,
        title: String,
        status: String,
        description: String
    ) {
        val box = panel()
        add(box, text(title, 16f, white, true))
        add(box, text(status, 14f, orange, true))
        add(box, text(description, 12f, muted))
        add(root, box)
    }

    // DIRECT WI-FI: ЭКРАН ПОДКЛЮЧЕНИЯ

    private fun controllerScreen(root: LinearLayout) {

        add(root, text(
            "ПОДКЛЮЧЕНИЕ КОНТРОЛЛЕРА",
            22f,
            white,
            true
        ))

        add(root, text(
            "ZEISSLER · DIRECT WI-FI · VERSION 4.9",
            12f,
            blue,
            true
        ))

        val warning = panel()

        add(warning, text(
            "ПРЯМОЕ WI-FI-ПОДКЛЮЧЕНИЕ",
            17f,
            blue,
            true
        ))

        add(warning, text(
            "Приложение проверяет локальную сеть телефона и доступность сетевых портов шлюза. Эта проверка не является подтверждением протокола управления ZEISSLER.",
            13f,
            muted
        ))

        add(root, warning)

        add(root, button(
            if (wifiChecking) "ИДЁТ ПРОВЕРКА..."
            else "НАЙТИ КОНТРОЛЛЕР",
            blue,
            {
                startWifiCheck()
            },
            !wifiChecking
        ))

        add(root, section("ПАРАМЕТРЫ WI-FI"))

        val network = panel()

        add(network, text(
            "Имя сети",
            12f,
            muted
        ))
        add(network, text(wifiName, 16f, white, true))

        add(network, text(
            "IP-адрес телефона",
            12f,
            muted
        ))
        add(network, text(phoneIp, 16f, white, true))

        add(network, text(
            "Шлюз Wi-Fi",
            12f,
            muted
        ))
        add(network, text(gatewayIp, 18f, blue, true))

        add(root, network)

        add(root, section("РЕЗУЛЬТАТ ПРОВЕРКИ"))

        val result = panel()

        add(result, text(
            wifiResult,
            16f,
            if (wifiChecking) blue
            else if (wifiChecked && portResults.values.any { it == "ОТКРЫТ" })
                green
            else orange,
            true
        ))

        if (wifiChecking) {
            add(result, text(
                "Проверяем сетевые порты. Подождите...",
                12f,
                muted
            ))
        }

        if (wifiChecked) {
            listOf(80, 6668, 8080).forEach { port ->
                add(result, text(
                    "TCP $port: " +
                        (portResults[port] ?: "НЕ ПРОВЕРЕН"),
                    13f,
                    if (portResults[port] == "ОТКРЫТ")
                        green else orange,
                    true
                ))
            }

            add(result, text(
                "Открытый порт показывает только доступность TCP-соединения. Назначение службы ещё не установлено.",
                11f,
                muted
            ))
        }

        add(root, result)

        add(root, section("ОСНОВНОЕ ОБОРУДОВАНИЕ"))

        controllerInfo(
            root,
            "ZEISSLER ZSm.1300.02",
            "ПРОТОКОЛ УПРАВЛЕНИЯ НЕ ПОДТВЕРЖДЁН",
            "Локальное сетевое обнаружение проверяется. Реальные команды пока не отправляются."
        )

        controllerInfo(
            root,
            "Модуль радиодатчиков",
            "НЕТ ДАННЫХ",
            "Состояния трёх проводных и двух радиодатчиков пока не поступают в приложение."
        )

        controllerInfo(
            root,
            "Модуль RS-485",
            "ОБМЕН НЕ РЕАЛИЗОВАН",
            "Для подключения необходим подтверждённый протокол обмена."
        )

        add(root, button(
            "ВЕРНУТЬСЯ НА ГЛАВНУЮ",
            blue,
            {
                page = "home"
                render()
            }
        ))

        navigation(root)
    }

    // ЖУРНАЛ

    private fun journalScreen(root: LinearLayout) {

        add(root, text("ЖУРНАЛ СОБЫТИЙ", 23f, white, true))

        if (events.isEmpty()) {
            val box = panel()

            add(box, text(
                "Реальных событий пока нет.",
                15f,
                muted
            ))

            add(box, text(
                "Журнал будет заполняться после подключения контроллера и получения подтверждённых событий.",
                12f,
                muted
            ))

            add(root, box)
        }

        events.forEach {
            val box = panel()
            add(box, text(it, 13f, white))
            add(root, box)
        }

        add(root, button(
            "ОЧИСТИТЬ ЖУРНАЛ",
            red,
            {
                events.clear()
                saveEvents()
                render()
            }
        ))

        navigation(root)
    }

    // НАСТРОЙКИ

    private fun settingsScreen(root: LinearLayout) {

        add(root, text("НАСТРОЙКИ", 23f, white, true))

        sensors.forEach { sensor ->

            val box = panel()

            add(box, text(
                "Название датчика №${sensor.number}",
                13f,
                muted
            ))

            val input = EditText(this).apply {
                setText(sensor.name)
                textSize = 14f
                setTextColor(white)
                setHintTextColor(muted)
                setSingleLine(true)
            }

            add(box, input)

            add(box, button(
                "СОХРАНИТЬ НАЗВАНИЕ",
                blue,
                {
                    val newName = input.text.toString().trim()

                    if (newName.isNotEmpty()) {
                        sensor.name = newName
                        saveSettings()
                        render()
                    }
                }
            ))

            add(root, box)
        }

        val thresholdBox = panel()

        add(thresholdBox, text(
            "Порог низкого заряда: $batteryThreshold%",
            14f,
            white
        ))

        add(thresholdBox, button(
            "УМЕНЬШИТЬ ПОРОГ",
            card,
            {
                batteryThreshold =
                    (batteryThreshold - 5).coerceAtLeast(5)
                saveSettings()
                render()
            }
        ))

        add(thresholdBox, button(
            "УВЕЛИЧИТЬ ПОРОГ",
            card,
            {
                batteryThreshold =
                    (batteryThreshold + 5).coerceAtMost(50)
                saveSettings()
                render()
            }
        ))

        add(root, thresholdBox)

        val timeoutBox = panel()

        add(timeoutBox, text(
            "Тайм-аут радиодатчиков: $connectionTimeout мин.",
            14f,
            white
        ))

        add(timeoutBox, button(
            "УМЕНЬШИТЬ",
            card,
            {
                connectionTimeout =
                    (connectionTimeout - 1).coerceAtLeast(1)
                saveSettings()
                render()
            }
        ))

        add(timeoutBox, button(
            "УВЕЛИЧИТЬ",
            card,
            {
                connectionTimeout =
                    (connectionTimeout + 1).coerceAtMost(60)
                saveSettings()
                render()
            }
        ))

        add(root, timeoutBox)

        add(root, text(
            "Эти настройки сохраняются в приложении. Они не изменяют настройки самого контроллера.",
            12f,
            muted
        ))

        navigation(root)
    }

    // ДИАГНОСТИКА

    private fun diagnosticsScreen(root: LinearLayout) {

        add(root, text("ДИАГНОСТИКА", 23f, white, true))

        add(root, text(
            "Только отображение подтверждённых данных. Тестовые переключатели и имитация оборудования удалены.",
            13f,
            muted
        ))

        add(root, button(
            "ПОДКЛЮЧЕНИЕ КОНТРОЛЛЕРА",
            blue,
            {
                page = "controller"
                render()
            }
        ))

        val system = panel()

        add(system, text("Контроллер", 15f, white, true))

        add(system, text(
            if (controllerConnected) "ПОДКЛЮЧЁН"
            else "НЕТ СВЯЗИ",
            13f,
            if (controllerConnected) green else orange,
            true
        ))

        add(system, text(
            "Доступность датчиков: " +
                "${sensors.size - unavailableCount()} из ${sensors.size}",
            13f,
            muted
        ))

        add(root, system)

        sensors.forEach { sensor ->

            val box = panel()

            add(box, text(
                "Датчик №${sensor.number}: ${sensor.name}",
                14f,
                white,
                true
            ))

            add(box, text(
                when (sensor.wet) {
                    true -> "ПРОТЕЧКА ПОДТВЕРЖДЕНА"
                    false -> "СУХО — ПОДТВЕРЖДЕНО"
                    null -> "СОСТОЯНИЕ НЕИЗВЕСТНО"
                },
                12f,
                when (sensor.wet) {
                    true -> red
                    false -> green
                    null -> orange
                },
                true
            ))

            add(box, text(
                if (isSensorAvailable(sensor))
                    "Связь подтверждена"
                else
                    "Связь не подтверждена",
                12f,
                if (isSensorAvailable(sensor)) green else orange
            ))

            if (sensor.wireless) {
                add(box, text(
                    "Заряд: " +
                        (sensor.battery?.let { "$it%" }
                            ?: "НЕТ ДАННЫХ"),
                    12f,
                    muted
                ))
            }

            add(box, text(
                "Последний сигнал: ${formatLastUpdate(sensor.lastUpdate)}",
                11f,
                muted
            ))

            add(root, box)
        }

        navigation(root)
    }

    // СОХРАНЕНИЕ НАСТРОЕК

    private fun saveSettings() {
        val editor = prefs.edit()

        editor.putInt("threshold", batteryThreshold)
        editor.putInt("timeout", connectionTimeout)

        sensors.forEach { sensor ->
            editor.putString(
                "sensor_${sensor.number}_name",
                sensor.name
            )
        }

        editor.apply()
    }

    private fun loadSettings() {

        batteryThreshold = prefs.getInt("threshold", 20)
        connectionTimeout = prefs.getInt("timeout", 5)

        sensors.forEach { sensor ->

            sensor.name = prefs.getString(
                "sensor_${sensor.number}_name",
                sensor.name
            ) ?: sensor.name

            sensor.wet = null
            sensor.connected = null
            sensor.battery = null
            sensor.lastUpdate = null
        }

        coldOpen = null
        hotOpen = null
        alarm = null
        controllerConnected = false
        events.clear()
    }

    private fun saveEvents() {
        prefs.edit()
            .putString(
                "real_events_v49",
                events.joinToString("\n")
            )
            .apply()
    }

    private fun recordRealEvent(message: String) {
        val time = SimpleDateFormat(
            "dd.MM.yyyy HH:mm:ss",
            Locale.getDefault()
        ).format(Date())

        events.add(0, "$time — $message")

        while (events.size > 20) {
            events.removeAt(events.lastIndex)
        }

        saveEvents()
    }
}
