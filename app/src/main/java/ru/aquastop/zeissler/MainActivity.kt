package ru.aquastop.zeissler

import android.app.Activity
import android.os.Bundle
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    // Состояния не задаются приложением.
    // Они должны поступать от реального контроллера.
    private var coldOpen: Boolean? = null
    private var hotOpen: Boolean? = null
    private var alarm: Boolean? = null
    private var controllerConnected = false

    private var batteryThreshold = 20
    private var connectionTimeout = 5

    private var page = "home"
    private val events = mutableListOf<String>()

    private var currentScroll: ScrollView? = null

    private val prefs by lazy {
        getSharedPreferences("aquastop_settings", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadSettings()
        render()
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

    private fun allSensorsKnown(): Boolean {
        return sensors.all {
            it.wet != null && isSensorAvailable(it)
        }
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
            "ZEISSLER · CONTROL SYSTEM · 4.8",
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

        valveCard(
            root,
            "ХОЛОДНАЯ ВОДА · ХВС · №1",
            coldOpen,
            blue
        )

        valveCard(
            root,
            "ГОРЯЧАЯ ВОДА · ГВС · №2",
            hotOpen,
            orange
        )

        add(root, section("ДАТЧИКИ ПРОТЕЧКИ"))

        sensors.forEach {
            sensorCard(root, it)
        }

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

        add(alarmPanel, button(
            "СБРОС АВАРИИ",
            red,
            {},
            false
        ))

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
            "Версия 4.8 · Реальная интеграция ожидает подключения",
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

        top.addView(text(
            stateText,
            12f,
            stateColor,
            true
        ))

        add(box, top)

        add(box, text(
            when {
                !available -> "СВЯЗЬ: НЕ ПОДТВЕРЖДЕНА"
                else -> "СВЯЗЬ: ПОДТВЕРЖДЕНА"
            },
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

    // ПОДКЛЮЧЕНИЕ КОНТРОЛЛЕРА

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

    private fun controllerScreen(root: LinearLayout) {

        add(root, text(
            "ПОДКЛЮЧЕНИЕ КОНТРОЛЛЕРА",
            22f,
            white,
            true
        ))

        add(root, text(
            "Состояние реального подключения оборудования.",
            13f,
            muted
        ))

        val warning = panel()

        add(warning, text(
            "РЕАЛЬНАЯ СВЯЗЬ НЕ УСТАНОВЛЕНА",
            17f,
            orange,
            true
        ))

        add(warning, text(
            "Приложение пока не получает подтверждённые данные от контроллера ZEISSLER. Автоматическое управление оборудованием не выполняется.",
            13f,
            muted
        ))

        add(root, warning)

        add(root, section("ОСНОВНОЕ ОБОРУДОВАНИЕ"))

        controllerInfo(
            root,
            "ZEISSLER ZSm.1300.02",
            "НЕТ ПОДТВЕРЖДЁННОГО ПОДКЛЮЧЕНИЯ",
            "Реальный обмен данными с контроллером ещё не реализован."
        )

        add(root, section("КАНАЛЫ СВЯЗИ"))

        controllerInfo(
            root,
            "Tuya / Smart Life",
            "НЕ НАСТРОЕНА",
            "Требуется интеграция официального Tuya SDK или подтверждённого локального интерфейса."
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
            "Для подключения необходим подтверждённый протокол обмена, адреса устройств и команды."
        )

        add(root, section("СЛЕДУЮЩИЕ ЭТАПЫ"))

        val steps = panel()

        add(steps, text(
            "1. Подтвердить способ подключения контроллера.",
            13f,
            white
        ))

        add(steps, text(
            "2. Получить доступ к протоколу Tuya или RS-485.",
            13f,
            white
        ))

        add(steps, text(
            "3. Получить реальные состояния датчиков.",
            13f,
            white
        ))

        add(steps, text(
            "4. Проверить идентификаторы и команды двух кранов.",
            13f,
            white
        ))

        add(steps, text(
            "5. Реализовать защищённое управление и подтверждение выполнения команд.",
            13f,
            white
        ))

        add(root, steps)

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

        add(root, text(
            "ЖУРНАЛ СОБЫТИЙ",
            23f,
            white,
            true
        ))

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

        add(root, text(
            "НАСТРОЙКИ",
            23f,
            white,
            true
        ))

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

        add(root, text(
            "ДИАГНОСТИКА",
            23f,
            white,
            true
        ))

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

        add(system, text(
            "Контроллер",
            15f,
            white,
            true
        ))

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

            // Не загружаем старые тестовые состояния.
            sensor.wet = null
            sensor.connected = null
            sensor.battery = null
            sensor.lastUpdate = null
        }

        // Старые состояния кранов и аварий
        // из демонстрационных версий не используются.
        coldOpen = null
        hotOpen = null
        alarm = null

        controllerConnected = false

        // Старые демонстрационные события не загружаются.
        events.clear()
    }

    private fun saveEvents() {
        prefs.edit()
            .putString(
                "real_events_v48",
                events.joinToString("\n")
            )
            .apply()
    }

    // Этот метод предназначен для будущего обработчика
    // реальных событий контроллера.
    // Он не вызывается никакими тестовыми кнопками.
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
