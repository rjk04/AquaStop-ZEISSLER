package ru.aquastop.zeissler

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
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
    var wet: Boolean = false,
    var connected: Boolean = true,
    var battery: Int = 100,
    var lastUpdate: Long = System.currentTimeMillis()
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
        Sensor(4, "Стиральная машина", true, battery = 92),
        Sensor(5, "Ванна", true, battery = 86)
    )

    private var coldOpen = false
    private var hotOpen = false
    private var alarm = false

    private var batteryThreshold = 20
    private var connectionTimeout = 5
    private var soundEnabled = true

    private var page = "home"
    private val events = mutableListOf<String>()
    private var toneGenerator: ToneGenerator? = null
    private var currentScroll: ScrollView? = null

    private val handler = Handler(Looper.getMainLooper())

    private val freshnessChecker = object : Runnable {
        override fun run() {
            if (page == "home") render()
            handler.postDelayed(this, 30_000)
        }
    }

    private val prefs by lazy {
        getSharedPreferences("aquastop_settings", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadState()
        render()
        handler.postDelayed(freshnessChecker, 30_000)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun background(color: Int, radius: Int = 14): GradientDrawable {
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
            background = background(card)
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
            background = background(color, 10)
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.4f
            setOnClickListener { action() }
        }
    }

    private fun isSensorAvailable(sensor: Sensor): Boolean {
        if (!sensor.wireless) return true
        if (!sensor.connected) return false

        val age = System.currentTimeMillis() - sensor.lastUpdate
        val timeoutMillis = connectionTimeout * 60_000L

        return age >= 0 && age <= timeoutMillis
    }

    private fun unavailableCount(): Int {
        return sensors.count { !isSensorAvailable(it) }
    }

    private fun systemUnsafe(): Boolean {
        return alarm ||
            sensors.any { it.wet } ||
            sensors.any { !isSensorAvailable(it) }
    }

    private fun formatLastUpdate(timestamp: Long): String {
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

    private fun homeScreen(root: LinearLayout) {
        val header = row()
        val titleBlock = column()

        add(titleBlock, text("АКВАСТОП", 25f, white, true))
        add(titleBlock, text("ZEISSLER · CONTROL SYSTEM · 4.6", 10f, muted))

        header.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))

        val unavailable = unavailableCount()

        val status = when {
            alarm -> "АВАРИЯ"
            unavailable > 0 -> "НЕТ СВЯЗИ"
            else -> "НОРМА"
        }

        val statusColor = when {
            alarm -> red
            unavailable > 0 -> orange
            else -> green
        }

        header.addView(text(status, 13f, statusColor, true))
        add(root, header)

        add(root, section("СОСТОЯНИЕ СИСТЕМЫ"))

        val system = panel()
        val systemWarning = alarm ||
            sensors.any { it.wet } ||
            unavailable > 0

        add(system, text(
            when {
                alarm -> "ТРЕБУЕТСЯ ВНИМАНИЕ"
                unavailable > 0 -> "НЕ ВСЕ ДАТЧИКИ ДОСТУПНЫ"
                else -> "АВАРИЙ НЕТ"
            },
            23f,
            if (systemWarning) orange else green,
            true
        ))

        val wetCount = sensors.count { it.wet }

        add(system, text(
            "Мокрых датчиков: $wetCount из 5",
            13f,
            muted
        ))

        if (unavailable > 0) {
            add(system, text(
                "Недоступных датчиков: $unavailable",
                13f,
                orange,
                true
            ))
        } else {
            add(system, text("Все датчики доступны", 13f, green))
        }

        add(root, system)

        add(root, section("УПРАВЛЕНИЕ КРАНАМИ"))

        valveCard(root, "ХОЛОДНАЯ ВОДА · ХВС · №1", coldOpen, blue) {
            coldOpen = it
            saveState()
            log(if (it) "ХВС открыта" else "ХВС закрыта")
            render()
        }

        valveCard(root, "ГОРЯЧАЯ ВОДА · ГВС · №2", hotOpen, orange) {
            hotOpen = it
            saveState()
            log(if (it) "ГВС открыта" else "ГВС закрыта")
            render()
        }

        add(root, section("ДАТЧИКИ ПРОТЕЧКИ"))
        sensors.forEach { sensor -> sensorCard(root, sensor) }

        add(root, section("АВАРИЙНОЕ УПРАВЛЕНИЕ"))

        val alarmPanel = panel()

        add(alarmPanel, text(
            if (alarm) "Авария активна" else "Аварийный сброс",
            17f,
            if (alarm) orange else white,
            true
        ))

        add(alarmPanel, text(
            "Перед сбросом устраните причину протечки, осмотрите место аварии и убедитесь, что все датчики сухие и доступны. После сброса краны останутся закрытыми.",
            12f,
            muted
        ))

        val allDry = sensors.none { it.wet }
        val allAvailable = sensors.all { isSensorAvailable(it) }
        val canReset = alarm && allDry && allAvailable

        add(alarmPanel, button(
            "СБРОС АВАРИИ",
            red,
            { resetAlarm() },
            canReset
        ))

        if (alarm && !allDry) {
            add(alarmPanel, text(
                "Сброс запрещён: обнаружена протечка.",
                12f,
                orange,
                true
            ))
        }

        if (alarm && !allAvailable) {
            add(alarmPanel, text(
                "Сброс запрещён: дождитесь восстановления связи со всеми радиодатчиками.",
                12f,
                orange,
                true
            ))
        }

        if (!alarm && unavailable > 0) {
            add(alarmPanel, text(
                "Открытие кранов заблокировано до восстановления связи.",
                12f,
                orange
            ))
        }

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
            "Демонстрационный режим · Реальный контроллер не подключён",
            10f,
            muted
        ))
    }

    private fun valveCard(
        root: LinearLayout,
        name: String,
        isOpen: Boolean,
        color: Int,
        change: (Boolean) -> Unit
    ) {
        val box = panel()

        add(box, text(name, 14f, white, true))

        add(box, text(
            if (isOpen) "СОСТОЯНИЕ: ОТКРЫТ" else "СОСТОЯНИЕ: ЗАКРЫТ",
            19f,
            color,
            true
        ))

        val blocked = systemUnsafe()
        val controls = row()

        controls.addView(
            button("ОТКРЫТЬ", green, { change(true) }, !isOpen && !blocked),
            LinearLayout.LayoutParams(0, dp(52), 1f)
        )

        controls.addView(
            button("ЗАКРЫТЬ", red, { change(false) }, isOpen),
            LinearLayout.LayoutParams(0, dp(52), 1f)
        )

        controls.getChildAt(0).setOnClickListener {
            if (!systemUnsafe()) change(true)
        }

        add(box, controls)
        add(root, box)
    }

    private fun sensorCard(root: LinearLayout, sensor: Sensor) {
        val box = panel()
        val top = row()
        val info = column()

        add(info, text("${sensor.number}. ${sensor.name}", 14f, white, true))
        add(info, text(
            if (sensor.wireless) "РАДИОДАТЧИК" else "ПРОВОДНОЙ ДАТЧИК",
            10f,
            muted
        ))

        top.addView(info, LinearLayout.LayoutParams(0, -2, 1f))

        val available = isSensorAvailable(sensor)

        val stateText = when {
            sensor.wet -> "ПРОТЕЧКА"
            !available -> "НЕТ СВЯЗИ"
            else -> "СУХО"
        }

        val stateColor = when {
            sensor.wet -> red
            !available -> orange
            else -> green
        }

        top.addView(text(stateText, 12f, stateColor, true))
        add(box, top)

        if (sensor.wireless) {
            add(box, text(
                if (available) "Связь: есть"
                else "СОСТОЯНИЕ НЕИЗВЕСТНО · НЕТ СВЯЗИ",
                12f,
                if (available) green else red,
                !available
            ))

            add(box, text(
                "Последний сигнал: ${formatLastUpdate(sensor.lastUpdate)}",
                11f,
                muted
            ))

            val batteryRow = row()

            batteryRow.addView(
                text("Аккумулятор", 12f, muted),
                LinearLayout.LayoutParams(0, -2, 1f)
            )

            val low = sensor.battery <= batteryThreshold

            batteryRow.addView(text(
                "${sensor.battery}%",
                15f,
                if (low) orange else green,
                true
            ))

            add(box, batteryRow)

            val bar = View(this).apply {
                background = background(if (low) orange else green, 5)
            }

            val barParams = LinearLayout.LayoutParams(-1, dp(6))
            barParams.bottomMargin = dp(8)
            box.addView(bar, barParams)

            if (low) {
                add(box, text(
                    "НИЗКИЙ ЗАРЯД АККУМУЛЯТОРА",
                    11f,
                    orange,
                    true
                ))
            }
        } else {
            add(box, text(
                "Последнее обновление: ${formatLastUpdate(sensor.lastUpdate)}",
                11f,
                muted
            ))
        }

        add(root, box)
    }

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

            nav.addView(b, LinearLayout.LayoutParams(0, dp(48), 1f))
        }

        add(root, nav)
    }

    private fun controllerInfo(
        root: LinearLayout,
        title: String,
        status: String,
        description: String,
        statusColor: Int
    ) {
        val box = panel()

        add(box, text(title, 16f, white, true))
        add(box, text(status, 14f, statusColor, true))
        add(box, text(description, 12f, muted))

        add(root, box)
    }

    private fun controllerScreen(root: LinearLayout) {
        add(root, text("ПОДКЛЮЧЕНИЕ КОНТРОЛЛЕРА", 22f, white, true))

        add(root, text(
            "Информация о подготовке оборудования и каналов связи.",
            13f,
            muted
        ))

        val warning = panel()

        add(warning, text(
            "ДЕМОСТРАЦИОННЫЙ РЕЖИМ",
            18f,
            orange,
            true
        ))

        add(warning, text(
            "Контроллер пока не подключён к питанию и приложению. Информация на этом экране не является результатом реальной проверки оборудования.",
            13f,
            muted
        ))

        add(root, warning)

        add(root, section("ОСНОВНОЕ ОБОРУДОВАНИЕ"))

        controllerInfo(
            root,
            "Контроллер ZEISSLER ZSm.1300.02",
            "НЕ ПОДКЛЮЧЁН",
            "Контроллер пока не включён в работу. Обмен данными с приложением не выполняется.",
            orange
        )

        add(root, section("КАНАЛЫ СВЯЗИ"))

        controllerInfo(
            root,
            "Tuya / Smart Life",
            "НЕ НАСТРОЕНА И НЕ ПРОВЕРЕНА",
            "Подключение аккаунта, привязка устройства и проверка доступных функций ещё не выполнены.",
            orange
        )

        controllerInfo(
            root,
            "Модуль радиодатчиков",
            "РЕАЛЬНАЯ СВЯЗЬ НЕ ПРОВЕРЕНА",
            "В системе предусмотрены пять датчиков: три проводных и два радиодатчика. Их реальные состояния пока не поступают в приложение.",
            orange
        )

        controllerInfo(
            root,
            "Модуль расширения RS-485",
            "ОБМЕН ДАННЫМИ НЕ ПРОВЕРЕН",
            "Модуль предусмотрен в комплектации. Для интеграции потребуется подтвердить протокол обмена и команды контроллера.",
            orange
        )

        add(root, section("СЛЕДУЮЩИЕ ЭТАПЫ"))

        val steps = panel()

        add(steps, text(
            "1. Подключить питание контроллера.",
            13f,
            white
        ))

        add(steps, text(
            "2. Проверить работу оборудования и добавить контроллер в Smart Life, если поддерживается выбранная схема подключения.",
            13f,
            white
        ))

        add(steps, text(
            "3. Проверить доступные функции Tuya и фактические идентификаторы параметров устройства.",
            13f,
            white
        ))

        add(steps, text(
            "4. Отдельно изучить протокол RS-485, если потребуется использовать этот канал.",
            13f,
            white
        ))

        add(steps, text(
            "5. Проверить получение состояний датчиков и управление кранами на реальном оборудовании.",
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

    private fun resetAlarm() {
        if (sensors.any { it.wet }) {
            log("Сброс запрещён: обнаружена протечка")
            render()
            return
        }

        if (sensors.any { !isSensorAvailable(it) }) {
            log("Сброс запрещён: не все датчики доступны")
            render()
            return
        }

        if (!alarm) return

        alarm = false
        coldOpen = false
        hotOpen = false

        log("Авария сброшена вручную. Оба крана закрыты")
        saveState()
        render()
    }

    private fun triggerLeak(sensor: Sensor) {
        sensor.wet = !sensor.wet
        sensor.lastUpdate = System.currentTimeMillis()

        if (sensor.wet) {
            alarm = true
            coldOpen = false
            hotOpen = false

            log("ПРОТЕЧКА: ${sensor.name}. Оба крана закрыты")

            if (soundEnabled) {
                try {
                    toneGenerator?.release()

                    toneGenerator = ToneGenerator(
                        AudioManager.STREAM_ALARM,
                        100
                    )

                    toneGenerator?.startTone(
                        ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,
                        1000
                    )
                } catch (_: Exception) {
                }
            }
        } else {
            log("Датчик высох: ${sensor.name}")
        }

        saveState()
        render()
    }

    private fun log(message: String) {
        val time = SimpleDateFormat(
            "dd.MM.yyyy HH:mm:ss",
            Locale.getDefault()
        ).format(Date())

        events.add(0, "$time — $message")

        while (events.size > 20) {
            events.removeAt(events.lastIndex)
        }

        saveState()
    }

    private fun journalScreen(root: LinearLayout) {
        add(root, text("ЖУРНАЛ СОБЫТИЙ", 23f, white, true))

        if (events.isEmpty()) {
            add(root, text("Событий пока нет", 14f, muted))
        }

        events.forEach {
            val box = panel()
            add(box, text(it, 13f, white))
            add(root, box)
        }

        add(root, button("ОЧИСТИТЬ ЖУРНАЛ", red, {
            events.clear()
            saveState()
            render()
        }))

        navigation(root)
    }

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

            add(box, button("СОХРАНИТЬ НАЗВАНИЕ", blue, {
                val newName = input.text.toString().trim()

                if (newName.isNotEmpty()) {
                    sensor.name = newName
                    log("Изменено название датчика №${sensor.number}")
                    render()
                }
            }))

            add(root, box)
        }

        val thresholdBox = panel()

        add(thresholdBox, text(
            "Порог низкого заряда аккумулятора: $batteryThreshold%",
            14f,
            white
        ))

        add(thresholdBox, button("УМЕНЬШИТЬ ПОРОГ", card, {
            batteryThreshold = (batteryThreshold - 5).coerceAtLeast(5)
            saveState()
            render()
        }))

        add(thresholdBox, button("УВЕЛИЧИТЬ ПОРОГ", card, {
            batteryThreshold = (batteryThreshold + 5).coerceAtMost(50)
            saveState()
            render()
        }))

        add(root, thresholdBox)

        val timeoutBox = panel()

        add(timeoutBox, text(
            "Тайм-аут потери связи: $connectionTimeout мин.",
            14f,
            white
        ))

        add(timeoutBox, button("УМЕНЬШИТЬ", card, {
            connectionTimeout = (connectionTimeout - 1).coerceAtLeast(1)
            saveState()
            render()
        }))

        add(timeoutBox, button("УВЕЛИЧИТЬ", card, {
            connectionTimeout = (connectionTimeout + 1).coerceAtMost(60)
            saveState()
            render()
        }))

        add(root, timeoutBox)

        val sound = CheckBox(this).apply {
            text = "Звуковая сигнализация"
            setTextColor(white)
            isChecked = soundEnabled

            setOnCheckedChangeListener { _, checked ->
                soundEnabled = checked
                saveState()
            }
        }

        add(root, sound)

        navigation(root)
    }

    private fun diagnosticsScreen(root: LinearLayout) {
        add(root, text("ДИАГНОСТИКА", 23f, white, true))

        add(root, text(
            "Демонстрационные проверки датчиков и радиосвязи. Изменения не управляют реальным контроллером.",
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

        sensors.forEach { sensor ->
            val box = panel()

            add(box, text(
                "Датчик №${sensor.number}: ${sensor.name}",
                14f,
                white,
                true
            ))

            add(box, button(
                if (sensor.wet) "ИМИТИРОВАТЬ ВЫСЫХАНИЕ"
                else "ИМИТИРОВАТЬ ПРОТЕЧКУ",
                if (sensor.wet) green else red,
                { triggerLeak(sensor) }
            ))

            if (sensor.wireless) {
                add(box, text(
                    "Заряд: ${sensor.battery}%",
                    12f,
                    muted
                ))

                add(box, button("ИЗМЕНИТЬ ЗАРЯД", blue, {
                    sensor.battery = (sensor.battery - 10).coerceAtLeast(0)
                    sensor.lastUpdate = System.currentTimeMillis()

                    log("Изменён заряд датчика №${sensor.number}: ${sensor.battery}%")
                    render()
                }))

                add(box, button(
                    if (sensor.connected) "ИМИТИРОВАТЬ ПОТЕРЮ СВЯЗИ"
                    else "ВОССТАНОВИТЬ СВЯЗЬ",
                    orange,
                    {
                        sensor.connected = !sensor.connected

                        if (sensor.connected) {
                            sensor.lastUpdate = System.currentTimeMillis()
                        }

                        log(
                            if (sensor.connected)
                                "Связь восстановлена: ${sensor.name}"
                            else
                                "Потеря связи: ${sensor.name}"
                        )

                        render()
                    }
                ))
            }

            add(root, box)
        }

        navigation(root)
    }

    private fun saveState() {
        val editor = prefs.edit()

        editor.putBoolean("cold", coldOpen)
        editor.putBoolean("hot", hotOpen)
        editor.putBoolean("alarm", alarm)

        editor.putInt("threshold", batteryThreshold)
        editor.putInt("timeout", connectionTimeout)
        editor.putBoolean("sound", soundEnabled)

        sensors.forEach { sensor ->
            val p = "sensor_${sensor.number}_"

            editor.putString(p + "name", sensor.name)
            editor.putBoolean(p + "wet", sensor.wet)
            editor.putBoolean(p + "connected", sensor.connected)
            editor.putInt(p + "battery", sensor.battery)
            editor.putLong(p + "lastUpdate", sensor.lastUpdate)
        }

        editor.putString("events", events.joinToString("\n"))
        editor.apply()
    }

    private fun loadState() {
        coldOpen = prefs.getBoolean("cold", false)
        hotOpen = prefs.getBoolean("hot", false)
        alarm = prefs.getBoolean("alarm", false)

        batteryThreshold = prefs.getInt("threshold", 20)
        connectionTimeout = prefs.getInt("timeout", 5)
        soundEnabled = prefs.getBoolean("sound", true)

        sensors.forEach { sensor ->
            val p = "sensor_${sensor.number}_"

            sensor.name = prefs.getString(
                p + "name",
                sensor.name
            ) ?: sensor.name

            sensor.wet = prefs.getBoolean(p + "wet", false)
            sensor.connected = prefs.getBoolean(p + "connected", true)

            sensor.battery = prefs.getInt(
                p + "battery",
                sensor.battery
            )

            sensor.lastUpdate = prefs.getLong(
                p + "lastUpdate",
                System.currentTimeMillis()
            )
        }

        events.clear()

        prefs.getString("events", "")?.let {
            if (it.isNotBlank()) {
                events.addAll(it.split("\n").take(20))
            }
        }

        if (alarm || sensors.any { it.wet } ||
            sensors.any { !isSensorAvailable(it) }) {

            if (alarm || sensors.any { it.wet }) {
                alarm = true
            }

            coldOpen = false
            hotOpen = false
            saveState()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(freshnessChecker)

        toneGenerator?.release()
        toneGenerator = null

        super.onDestroy()
    }
}
  
