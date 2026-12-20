
package ru.aquastop.zeissler

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private data class Sensor(
        val number: Int,
        val name: String,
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

    private val events = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val saved = getSharedPreferences(
            "aquastop_settings", MODE_PRIVATE
        ).getString("events", "") ?: ""

        events.addAll(
            saved.split("\n").filter { it.isNotBlank() }
        )

        render()
    }

    private fun saveEvents() {
        getSharedPreferences(
            "aquastop_settings", MODE_PRIVATE
        ).edit()
            .putString("events", events.joinToString("\n"))
            .apply()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun card(): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL

        box.setPadding(
            dp(14), dp(12), dp(14), dp(12)
        )

        box.background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), Color.rgb(225, 230, 238))
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 0, 0, dp(12))
        box.layoutParams = params

        return box
    }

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

            setPadding(0, dp(3), 0, dp(3))
        }
    }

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

            setPadding(dp(8), 0, dp(8), 0)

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
            LinearLayout.LayoutParams(1, dp(8))
        )
    }

    private fun log(value: String) {
        events.add(0, value)

        if (events.size > 20) {
            events.removeAt(events.lastIndex)
        }

        saveEvents()
    }

    private fun triggerLeak(sensor: Sensor) {
        sensor.wet = !sensor.wet

        if (sensor.wet) {
            alarm = true
            coldOpen = false
            hotOpen = false

            log(
                "ТРЕВОГА: ${sensor.name}. Оба крана закрыты."
            )
        } else {
            log("${sensor.name}: датчик сухой.")
        }

        render()
    }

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

            log("Активной аварии нет.")
        }

        render()
    }

    private fun setValve(
        cold: Boolean,
        open: Boolean
    ) {

        if (alarm) {

            log(
                "Открытие запрещено: авария не сброшена."
            )

        } else if (cold) {

            coldOpen = open

            log(
                "Кран ХВС ${if (open) "открыт" else "закрыт"} вручную."
            )

        } else {

            hotOpen = open

            log(
                "Кран ГВС ${if (open) "открыт" else "закрыт"} вручную."
            )
        }

        render()
    }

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
                "Система защиты от протечек • Версия 4.1",
                13f,
                Color.GRAY
            )
        )

        addSpace(page)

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

        val status = card()

        addTitle(status, "Состояние системы")

        status.addView(
            text(
                if (alarm)
                    "● АВАРИЯ — ОБА КРАНА ЗАКРЫТЫ"
                else
                    "● Система в режиме наблюдения",
                16f,
                if (alarm) Color.RED
                else Color.rgb(20, 140, 75),
                true
            )
        )

        status.addView(
            text(
                "Датчики с протечкой: " +
                "${sensors.count { it.wet }} из 5"
            )
        )

        page.addView(status)

        val sensorCard = card()

        addTitle(sensorCard, "Датчики протечки")

        sensors.forEach { sensor ->

            val row = LinearLayout(this)

            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL

            val info = LinearLayout(this)

            info.orientation = LinearLayout.VERTICAL

            info.layoutParams =
                LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )

            info.addView(
                text(
                    "№${sensor.number} • ${sensor.name}",
                    14f,
                    Color.rgb(35, 45, 60),
                    true
                )
            )

            val state =
                if (sensor.wet) "ПРОТЕЧКА!"
                else "Норма • Сухо"

            val stateColor =
                if (sensor.wet) Color.RED
                else Color.rgb(20, 140, 75)

            var details = state

            if (sensor.wireless) {

                details +=
                    " • ${if (sensor.connected) "Связь есть" else "Нет связи"}"

                details +=
                    " • Батарея ${sensor.battery}%"

            } else {

                details += " • Проводной"
            }

            info.addView(
                text(details, 12f, stateColor)
            )

            row.addView(info)

            row.addView(
                action(
                    if (sensor.wet) "Высушить"
                    else "Тест тревоги",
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

        val valveCard = card()

        addTitle(valveCard, "Управление кранами")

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
                setValve(true, !coldOpen)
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
                setValve(false, !hotOpen)
            }
        )

        page.addView(valveCard)

        val resetCard = card()

        addTitle(resetCard, "Аварийное управление")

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

        val logCard = card()

        addTitle(logCard, "Журнал событий")

        if (events.isEmpty()) {

            logCard.addView(
                text(
                    "Событий пока нет.",
                    13f,
                    Color.GRAY
                )
            )

        } else {

            events.forEach {
                logCard.addView(
                    text("• $it", 13f)
                )
            }
        }

        logCard.addView(
            action(
                "Очистить журнал",
                Color.rgb(100, 110, 125)
            ) {

                events.clear()
                saveEvents()
                render()
            }
        )

        page.addView(logCard)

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
