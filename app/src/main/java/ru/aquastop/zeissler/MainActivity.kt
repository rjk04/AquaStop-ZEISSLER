package ru.aquastop.zeissler

import android.app.Activity
import android.os.Bundle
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

class MainActivity : Activity() {

    private data class Sensor(
        val number: Int,
        var name: String,
        val wireless: Boolean,
        var wet: Boolean = false,
        var connected: Boolean = true,
        var battery: Int = 100
    )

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
    private var showSettings = false

    private val events = mutableListOf<String>()

    private var toneGenerator: ToneGenerator? = null

    private val prefs by lazy {
        getSharedPreferences("aquastop_settings", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        loadState()
        render()
    }

    override fun onDestroy() {
        toneGenerator?.release()
        toneGenerator = null
        super.onDestroy()
    }

    // Загрузка сохранённых данных

    private fun loadState() {

        val savedEvents = prefs.getString("events", "") ?: ""

        events.addAll(
            savedEvents.split("\n").filter { it.isNotBlank() }
        )

        coldOpen = prefs.getBoolean("coldOpen", false)
        hotOpen = prefs.getBoolean("hotOpen", false)
        alarm = prefs.getBoolean("alarm", false)

        batteryThreshold = prefs.getInt(
            "batteryThreshold", 20
        ).coerceIn(5, 50)

        connectionTimeout = prefs.getInt(
            "connectionTimeout", 5
        ).coerceIn(1, 60)

        soundEnabled = prefs.getBoolean(
            "soundEnabled", true
        )

        sensors.forEach { sensor ->

            val prefix = "sensor_${sensor.number}_"

            sensor.name = prefs.getString(
                prefix + "name",
                sensor.name
            ) ?: sensor.name

            sensor.wet = prefs.getBoolean(
                prefix + "wet", false
            )

            sensor.connected = prefs.getBoolean(
                prefix + "connected", true
            )

            sensor.battery = prefs.getInt(
                prefix + "battery",
                sensor.battery
            ).coerceIn(0, 100)
        }

        // Безопасное состояние после аварии

        if (alarm || sensors.any { it.wet }) {
            alarm = true
            coldOpen = false
            hotOpen = false
        }

        saveState()
    }

    // Сохранение всех данных

    private fun saveState() {

        val editor = prefs.edit()

        editor.putString(
            "events",
            events.take(20).joinToString("\n")
        )

        editor.putBoolean("coldOpen", coldOpen)
        editor.putBoolean("hotOpen", hotOpen)
        editor.putBoolean("alarm", alarm)

        editor.putInt(
            "batteryThreshold", batteryThreshold
        )

        editor.putInt(
            "connectionTimeout", connectionTimeout
        )

        editor.putBoolean(
            "soundEnabled", soundEnabled
        )

        sensors.forEach { sensor ->

            val prefix = "sensor_${sensor.number}_"

            editor.putString(
                prefix + "name",
                sensor.name
            )

            editor.putBoolean(
                prefix + "wet",
                sensor.wet
            )

            editor.putBoolean(
                prefix + "connected",
                sensor.connected
            )

            editor.putInt(
                prefix + "battery",
                sensor.battery
            )
        }

        editor.apply()
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    // Создание карточки

    private fun card(): LinearLayout {

        val box = LinearLayout(this)

        box.orientation = LinearLayout.VERTICAL

        box.setPadding(
            dp(14), dp(12), dp(14), dp(12)
        )

        box.background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(14).toFloat()
            setStroke(
                dp(1),
                Color.rgb(225, 230, 238)
            )
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 0, 0, dp(12))

        box.layoutParams = params

        return box
    }

    // Создание текста

    private fun text(
        value: String,
        size: Float = 15f,
        color: Int = Color.rgb(35, 45, 60),
        bold: Boolean = false
    ): TextView {

        return TextView(this).apply {

            text = value
            textSize = size
            setTextColor(color)

            if (bold) {
                setTypeface(null, Typeface.BOLD)
            }

            setPadding(
                0, dp(3), 0, dp(3)
            )
        }
    }

    // Создание кнопок

    private fun action(
        caption: String,
        color: Int = Color.rgb(30, 110, 190),
        callback: () -> Unit
    ): Button {

        return Button(this).apply {

            text = caption
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)

            background = GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(9).toFloat()
            }

            setPadding(
                dp(8), 0, dp(8), 0
            )

            setOnClickListener {
                callback()
            }
        }
    }

    private fun addTitle(
        parent: LinearLayout,
        value: String
    ) {

        parent.addView(
            text(
                value,
                19f,
                Color.rgb(25, 45, 70),
                true
            )
        )
    }

    private fun addSpace(parent: LinearLayout) {

        parent.addView(
            View(this),
            LinearLayout.LayoutParams(
                1,
                dp(8)
            )
        )
    }

    // Журнал событий

    private fun log(value: String) {

        events.add(
            0,
            value
        )

        if (events.size > 20) {
            events.removeAt(events.lastIndex)
        }

        saveState()
    }

    // Звуковой сигнал

    private fun playAlarmSound() {

        if (!soundEnabled) return

        try {

            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(
                    AudioManager.STREAM_ALARM,
                    100
                )
            }

            toneGenerator?.startTone(
                ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,
                1000
            )

        } catch (_: Exception) {
            // Звук недоступен
        }
    }

    // Имитация протечки

    private fun triggerLeak(sensor: Sensor) {

        sensor.wet = !sensor.wet

        if (sensor.wet) {

            alarm = true

            coldOpen = false
            hotOpen = false

            playAlarmSound()

            log(
                "ТРЕВОГА: ${sensor.name}. Оба крана закрыты."
            )

        } else {

            log(
                "${sensor.name}: датчик сухой."
            )
        }

        saveState()
        render()
    }

    // Сброс аварии

    private fun resetAlarm() {

        if (sensors.any { it.wet }) {

            log(
                "Сброс невозможен: есть активный датчик."
            )

        } else if (alarm) {

            alarm = false

            coldOpen = false
            hotOpen = false

            log(
                "Авария сброшена. Краны остаются закрытыми."
            )

        } else {

            log(
                "Активной аварии нет."
            )
        }

        saveState()
        render()
    }

    // Управление кранами

    private fun setValve(
        cold: Boolean,
        open: Boolean
    ) {

        if (alarm || sensors.any { it.wet }) {

            log(
                "Открытие запрещено: авария не сброшена."
            )

        } else if (cold) {

            coldOpen = open

            log(
                "Кран ХВС " +
                "${if (open) "открыт" else "закрыт"} вручную."
            )

        } else {

            hotOpen = open

            log(
                "Кран ГВС " +
                "${if (open) "открыт" else "закрыт"} вручную."
            )
        }

        saveState()
        render()
    }

    // Имитация потери связи

    private fun toggleConnection(sensor: Sensor) {

        sensor.connected = !sensor.connected

        log(
            "Радиодатчик №${sensor.number}: " +
            if (sensor.connected)
                "связь восстановлена."
            else
                "ПОТЕРЯ СВЯЗИ!"
        )

        saveState()
        render()
    }

    // Изменение заряда батареи

    private fun changeBattery(
        sensor: Sensor,
        amount: Int
    ) {

        val oldValue = sensor.battery

        sensor.battery = (
            sensor.battery + amount
        ).coerceIn(0, 100)

        if (oldValue == sensor.battery) {

            log(
                "Датчик №${sensor.number}: заряд уже ${sensor.battery}%."
            )

        } else {

            log(
                "Датчик №${sensor.number}: заряд батареи ${sensor.battery}%."
            )
        }

        if (
            oldValue > batteryThreshold &&
            sensor.battery <= batteryThreshold
        ) {

            log(
                "ВНИМАНИЕ: низкий заряд батареи " +
                "датчика №${sensor.number}!"
            )
        }

        saveState()
        render()
    }

    // Настройка порога батареи

    private fun changeBatteryThreshold(amount: Int) {

        batteryThreshold = (
            batteryThreshold + amount
        ).coerceIn(5, 50)

        log(
            "Порог низкого заряда установлен: $batteryThreshold%."
        )

        saveState()
        render()
    }

    // Настройка тайм-аута

    private fun changeTimeout(amount: Int) {

        connectionTimeout = (
            connectionTimeout + amount
        ).coerceIn(1, 60)

        log(
            "Тайм-аут потери связи: $connectionTimeout мин."
        )

        saveState()
        render()
    }

    // Экран приложения

    private fun render() {

        val scroll = ScrollView(this)

        scroll.setBackgroundColor(
            Color.rgb(242, 245, 249)
        )

        val page = LinearLayout(this)

        page.orientation = LinearLayout.VERTICAL

        page.setPadding(
            dp(16), dp(18), dp(16), dp(24)
        )

        scroll.addView(page)

        // Заголовок

        page.addView(
            text(
                "АкваСтоп ZEISSLER",
                25f,
                Color.rgb(20, 55, 95),
                true
            )
        )

        page.addView(
            text(
                "Система защиты от протечек • Версия 4.3",
                13f,
                Color.GRAY
            )
        )

        addSpace(page)

        // Демонстрационный режим

        val demo = card()

        demo.setBackgroundColor(
            Color.rgb(255, 246, 220)
        )

        demo.addView(
            text(
                "ДЕМО-РЕЖИМ\n" +
                "Контроллер ZEISSLER не подключён. " +
                "Все действия выполняются только внутри приложения.",
                14f,
                Color.rgb(135, 85, 10),
                true
            )
        )

        page.addView(demo)

        // Состояние системы

        val status = card()

        addTitle(
            status,
            "Состояние системы"
        )

        status.addView(
            text(
                if (alarm)
                    "● АВАРИЯ — ОБА КРАНА ЗАКРЫТЫ"
                else
                    "● Система в режиме наблюдения",
                16f,
                if (alarm)
                    Color.RED
                else
                    Color.rgb(20, 140, 75),
                true
            )
        )

        status.addView(
            text(
                "Датчики с протечкой: " +
                "${sensors.count { it.wet }} из 5"
            )
        )

        val offlineCount = sensors.count {
            it.wireless && !it.connected
        }

        val lowBatteryCount = sensors.count {
            it.wireless &&
            it.battery <= batteryThreshold
        }

        status.addView(
            text(
                "Радиодатчики без связи: $offlineCount из 2",
                13f,
                if (offlineCount > 0)
                    Color.RED
                else
                    Color.DKGRAY
            )
        )

        status.addView(
            text(
                "Низкий заряд батареи: $lowBatteryCount из 2",
                13f,
                if (lowBatteryCount > 0)
                    Color.rgb(190, 105, 25)
                else
                    Color.DKGRAY
            )
        )

        page.addView(status)

        // Датчики

        val sensorCard = card()

        addTitle(
            sensorCard,
            "Датчики протечки"
        )

        sensors.forEach { sensor ->

            val row = LinearLayout(this)

            row.orientation = LinearLayout.VERTICAL
            row.gravity = Gravity.CENTER_VERTICAL

            row.addView(
                text(
                    "№${sensor.number} • ${sensor.name}",
                    14f,
                    Color.rgb(35, 45, 60),
                    true
                )
            )

            row.addView(
                text(
                    if (sensor.wet)
                        "ПРОТЕЧКА!"
                    else
                        "Норма • Сухо",
                    13f,
                    if (sensor.wet)
                        Color.RED
                    else
                        Color.rgb(20, 140, 75)
                )
            )

            if (sensor.wireless) {

                row.addView(
                    text(
                        "Связь: " +
                        if (sensor.connected)
                            "На связи"
                        else
                            "НЕТ СВЯЗИ",
                        13f,
                        if (sensor.connected)
                            Color.rgb(20, 140, 75)
                        else
                            Color.RED,
                        true
                    )
                )

                row.addView(
                    text(
                        "Батарея: ${sensor.battery}%" +
                        if (sensor.battery <= batteryThreshold)
                            " • НИЗКИЙ ЗАРЯД"
                        else
                            "",
                        13f,
                        if (sensor.battery <= batteryThreshold)
                            Color.rgb(190, 105, 25)
                        else
                            Color.DKGRAY
                    )
                )

                row.addView(
                    action(
                        if (sensor.connected)
                            "Имитировать потерю связи"
                        else
                            "Восстановить связь",
                        Color.rgb(100, 110, 125)
                    ) {
                        toggleConnection(sensor)
                    }
                )

                addSpace(row)

                val batteryButtons = LinearLayout(this)

                batteryButtons.orientation =
                    LinearLayout.HORIZONTAL

                batteryButtons.gravity =
                    Gravity.CENTER_VERTICAL

                batteryButtons.addView(
                    action(
                        "Разрядить −10%",
                        Color.rgb(190, 105, 25)
                    ) {
                        changeBattery(sensor, -10)
                    },
                    LinearLayout.LayoutParams(
                        0,
                        dp(48),
                        1f
                    )
                )

                batteryButtons.addView(
                    View(this),
                    LinearLayout.LayoutParams(
                        dp(8),
                        1
                    )
                )

                batteryButtons.addView(
                    action(
                        "Зарядить +10%",
                        Color.rgb(30, 140, 85)
                    ) {
                        changeBattery(sensor, 10)
                    },
                    LinearLayout.LayoutParams(
                        0,
                        dp(48),
                        1f
                    )
                )

                row.addView(batteryButtons)

            } else {

                row.addView(
                    text(
                        "Проводной датчик",
                        12f,
                        Color.GRAY
                    )
                )
            }

            addSpace(row)

            row.addView(
                action(
                    if (sensor.wet)
                        "Высушить"
                    else
                        "Тест тревоги",
                    if (sensor.wet)
                        Color.rgb(30, 140, 85)
                    else
                        Color.rgb(190, 75, 55)
                ) {
                    triggerLeak(sensor)
                }
            )

            sensorCard.addView(row)

            addSpace(sensorCard)
        }

        page.addView(sensorCard)

        // Краны

        val valveCard = card()

        addTitle(
            valveCard,
            "Управление кранами"
        )

        valveCard.addView(
            text(
                "ХВС: ${if (coldOpen) "ОТКРЫТ" else "ЗАКРЫТ"}",
                15f,
                if (coldOpen)
                    Color.rgb(20, 130, 70)
                else
                    Color.RED,
                true
            )
        )

        valveCard.addView(
            action(
                if (coldOpen)
                    "Закрыть ХВС"
                else
                    "Открыть ХВС"
            ) {
                setValve(
                    true,
                    !coldOpen
                )
            }
        )

        addSpace(valveCard)

        valveCard.addView(
            text(
                "ГВС: ${if (hotOpen) "ОТКРЫТ" else "ЗАКРЫТ"}",
                15f,
                if (hotOpen)
                    Color.rgb(20, 130, 70)
                else
                    Color.RED,
                true
            )
        )

        valveCard.addView(
            action(
                if (hotOpen)
                    "Закрыть ГВС"
                else
                    "Открыть ГВС"
            ) {
                setValve(
                    false,
                    !hotOpen
                )
            }
        )

        page.addView(valveCard)

        // Сброс аварии

        val resetCard = card()

        addTitle(
            resetCard,
            "Аварийное управление"
        )

        resetCard.addView(
            text(
                "После устранения протечки выполните ручной сброс. " +
                "Краны после сброса останутся закрытыми."
            )
        )

        resetCard.addView(
            action(
                "СБРОСИТЬ АВАРИЮ",
                Color.rgb(190, 105, 25)
            ) {
                resetAlarm()
            }
        )

        page.addView(resetCard)

        // Журнал событий

        val logCard = card()

        addTitle(
            logCard,
            "Журнал событий"
        )

        if (events.isEmpty()) {

            logCard.addView(
                text(
                    "Событий пока нет.",
                    13f,
                    Color.GRAY
                )
            )

        } else {

            events.forEach { event ->

                logCard.addView(
                    text(
                        "• $event",
                        13f
                    )
                )
            }
        }

        logCard.addView(
            action(
                "Очистить журнал",
                Color.rgb(100, 110, 125)
            ) {

                events.clear()
                saveState()
                render()
            }
        )

        page.addView(logCard)

        // Настройки

        val settingsCard = card()

        addTitle(
            settingsCard,
            "Настройки приложения"
        )

        settingsCard.addView(
            action(
                if (showSettings)
                    "Закрыть настройки"
                else
                    "ОТКРЫТЬ НАСТРОЙКИ",
                Color.rgb(45, 100, 160)
            ) {

                showSettings = !showSettings
                render()
            }
        )

        if (showSettings) {

            addSpace(settingsCard)

            settingsCard.addView(
                text(
                    "Названия датчиков",
                    16f,
                    Color.BLACK,
                    true
                )
            )

            sensors.forEach { sensor ->

                settingsCard.addView(
                    text(
                        "Датчик №${sensor.number}",
                        13f
                    )
                )

                val nameInput = EditText(this)

                nameInput.setSingleLine(true)

                nameInput.setText(
                    sensor.name
                )

                nameInput.hint = "Название датчика"

                settingsCard.addView(nameInput)

                settingsCard.addView(
                    action(
                        "Сохранить название"
                    ) {

                        val newName =
                            nameInput.text.toString().trim()

                        if (newName.isNotEmpty()) {

                            sensor.name = newName

                            saveState()
                            render()
                        }
                    }
                )

                addSpace(settingsCard)
            }

            // Порог батареи

            settingsCard.addView(
                text(
                    "Порог низкого заряда батареи",
                    15f,
                    Color.BLACK,
                    true
                )
            )

            settingsCard.addView(
                text(
                    "Текущее значение: $batteryThreshold%"
                )
            )

            settingsCard.addView(
                action(
                    "Уменьшить порог на 5%"
                ) {
                    changeBatteryThreshold(-5)
                }
            )

            settingsCard.addView(
                action(
                    "Увеличить порог на 5%"
                ) {
                    changeBatteryThreshold(5)
                }
            )

            addSpace(settingsCard)

            // Тайм-аут связи

            settingsCard.addView(
                text(
                    "Тайм-аут потери связи",
                    15f,
                    Color.BLACK,
                    true
                )
            )

            settingsCard.addView(
                text(
                    "Текущее значение: $connectionTimeout минут"
                )
            )

            settingsCard.addView(
                action(
                    "Уменьшить на 1 минуту"
                ) {
                    changeTimeout(-1)
                }
            )

            settingsCard.addView(
                action(
                    "Увеличить на 1 минуту"
                ) {
                    changeTimeout(1)
                }
            )

            addSpace(settingsCard)

            // Звуковой сигнал

            settingsCard.addView(
                text(
                    "Звуковые уведомления",
                    15f,
                    Color.BLACK,
                    true
                )
            )

            val soundCheck = CheckBox(this)

            soundCheck.text =
                "Звуковой сигнал при тестовой тревоге"

            soundCheck.isChecked = soundEnabled

            soundCheck.setOnCheckedChangeListener {
                _, checked ->

                soundEnabled = checked
                saveState()
            }

            settingsCard.addView(soundCheck)

            addSpace(settingsCard)

            settingsCard.addView(
                text(
                    "Все настройки сохраняются в памяти телефона. " +
                    "Тайм-аут пока является демонстрационным параметром " +
                    "и не измеряет реальное время отсутствия связи.",
                    12f,
                    Color.GRAY
                )
            )
        }

        page.addView(settingsCard)

        // Нижняя надпись

        page.addView(
            text(
                "Демонстрационная версия. Реальная работа требует " +
                "подключения и настройки контроллера ZEISSLER.",
                12f,
                Color.GRAY
            )
        )

        setContentView(scroll)
    }
}
