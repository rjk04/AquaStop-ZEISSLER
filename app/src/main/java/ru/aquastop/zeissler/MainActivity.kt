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

private data class Sensor(
    val number: Int,
    var name: String,
    val wireless: Boolean,
    var wet: Boolean = false,
    var connected: Boolean = true,
    var battery: Int = 100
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

    private val prefs by lazy {
        getSharedPreferences("aquastop_settings", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadState()
        render()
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
            LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                weight
            )
        } else {
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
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

    private fun render() {
        val root = column().apply {
            setBackgroundColor(bg)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val scroll = ScrollView(this)
        scroll.addView(root)

        when (page) {
            "home" -> homeScreen(root)
            "journal" -> journalScreen(root)
            "settings" -> settingsScreen(root)
            "diagnostics" -> diagnosticsScreen(root)
        }

        setContentView(scroll)
    }

    private fun homeScreen(root: LinearLayout) {
        val header = row()

        val titleBlock = column()
        add(titleBlock, text("АКВАСТОП", 25f, white, true))
        add(titleBlock, text("ZEISSLER · CONTROL SYSTEM · 4.4", 10f, muted))

        header.addView(
            titleBlock,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val status = if (alarm) "АВАРИЯ" else "НОРМА"
        val statusColor = if (alarm) red else green
        header.addView(
            text(status, 13f, statusColor, true)
        )
        add(root, header)

        add(root, section("СОСТОЯНИЕ СИСТЕМЫ"))

        val system = panel()
        add(system, text(
            if (alarm) "ТРЕБУЕТСЯ ВНИМАНИЕ" else "АВАРИЙ НЕТ",
            23f,
            if (alarm) red else green,
            true
        ))

        val wetCount = sensors.count { it.wet }
        add(system, text(
            "Мокрых датчиков: $wetCount из 5",
            13f,
            muted
        ))

        val disconnected = sensors.count { it.wireless && !it.connected }
        if (disconnected > 0) {
            add(system, text(
                "Потеря связи: $disconnected",
                13f,
                orange,
                true
            ))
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

        sensors.forEach { sensor ->
            sensorCard(root, sensor)
        }

        add(root, section("АВАРИЙНОЕ УПРАВЛЕНИЕ"))

        val alarmPanel = panel()
        add(alarmPanel, text(
            if (alarm) "Авария активна" else "Аварийный сброс",
            17f,
            if (alarm) orange else white,
            true
        ))

        add(alarmPanel, text(
            "Сброс возможен только после устранения протечки и высыхания всех датчиков. После сброса краны останутся закрытыми.",
            12f,
            muted
        ))

        val canReset = alarm && sensors.none { it.wet }

        add(alarmPanel, button(
            "СБРОС АВАРИИ",
            red,
            { resetAlarm() },
            canReset
        ))

        if (alarm && sensors.any { it.wet }) {
            add(alarmPanel, text(
                "Сначала необходимо устранить протечку.",
                12f,
                orange
            ))
        }

        add(root, alarmPanel)

        navigation(root)
        add(root, text(
            "Демонстрационный режим · Контроллер пока не подключён",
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

        val blocked = alarm || sensors.any { it.wet }

        val controls = row()
        controls.addView(
            button("ОТКРЫТЬ", green, { change(true) },
                !isOpen && !blocked),
            LinearLayout.LayoutParams(0, dp(52), 1f)
        )

        controls.addView(
            button("ЗАКРЫТЬ", red, { change(false) },
                isOpen),
            LinearLayout.LayoutParams(0, dp(52), 1f)
        )

        controls.getChildAt(0).setOnClickListener {
            if (!alarm && sensors.none { it.wet }) change(true)
        }

        add(box, controls)
        add(root, box)
    }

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
            if (sensor.wireless) "РАДИОДАТЧИК" else "ПРОВОДНОЙ ДАТЧИК",
            10f,
            muted
        ))

        top.addView(
            info,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        top.addView(text(
            if (sensor.wet) "ПРОТЕЧКА" else "СУХО",
            12f,
            if (sensor.wet) red else green,
            true
        ))

        add(box, top)

        if (sensor.wireless) {
            add(box, text(
                if (sensor.connected) "Связь: есть" else "НЕТ СВЯЗИ",
                12f,
                if (sensor.connected) green else red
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
                background = background(
                    if (low) orange else green,
                    5
                )
            }
            add(box, bar)

            if (low) {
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

    private fun resetAlarm() {
        if (sensors.any { it.wet }) {
            log("Сброс запрещён: датчики не сухие")
            render()
            return
        }

        if (!alarm) return

        alarm = false
        coldOpen = false
        hotOpen = false

        log("Авария сброшена вручную. Краны закрыты")
        saveState()
        render()
    }

    private fun triggerLeak(sensor: Sensor) {
        sensor.wet = !sensor.wet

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
        val time = java.text.SimpleDateFormat(
            "dd.MM.yyyy HH:mm:ss",
            java.util.Locale.getDefault()
        ).format(java.util.Date())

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

        add(thresholdBox, button(
            "УМЕНЬШИТЬ ПОРОГ",
            card,
            {
                batteryThreshold = (batteryThreshold - 5).coerceAtLeast(5)
                saveState()
                render()
            }
        ))

        add(thresholdBox, button(
            "УВЕЛИЧИТЬ ПОРОГ",
            card,
            {
                batteryThreshold = (batteryThreshold + 5).coerceAtMost(50)
                saveState()
                render()
            }
        ))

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
            "Демонстрационные проверки датчиков и радиосвязи.",
            13f,
            muted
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
                    log("Изменён заряд датчика №${sensor.number}: ${sensor.battery}%")
                    render()
                }))

                add(box, button(
                    if (sensor.connected) "ИМИТИРОВАТЬ ПОТЕРЮ СВЯЗИ"
                    else "ВОССТАНОВИТЬ СВЯЗЬ",
                    orange,
                    {
                        sensor.connected = !sensor.connected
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
        }

        events.clear()

        prefs.getString("events", "")?.let {
            if (it.isNotBlank()) {
                events.addAll(it.split("\n").take(20))
            }
        }

        if (alarm || sensors.any { it.wet }) {
            alarm = true
            coldOpen = false
            hotOpen = false
            saveState()
        }
    }

    override fun onDestroy() {
        toneGenerator?.release()
        toneGenerator = null
        super.onDestroy()
    }
}
