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
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private val bg = Color.rgb(16, 28, 43)
    private val card = Color.rgb(29, 48, 69)
    private val muted = Color.rgb(159, 180, 201)
    private val green = Color.rgb(74, 222, 128)
    private val blue = Color.rgb(96, 165, 250)
    private val orange = Color.rgb(251, 146, 60)
    private val red = Color.rgb(239, 100, 80)
    private val white = Color.WHITE

    private val serverUrl =
        "https://aquastop-tuya.rustamovjk04.workers.dev"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val networkExecutor = Executors.newSingleThreadExecutor()

    private val prefs by lazy {
        getSharedPreferences("aquastop_settings", MODE_PRIVATE)
    }

    private var page = "home"
    private var apiKey = ""
    private var loading = false

    private var controllerOnline: Boolean? = null
    private var deviceName = "Не получено"
    private var deviceId = "Не получено"

    private var waterSensorState = "НЕИЗВЕСТНО"
    private var pumpState = "НЕИЗВЕСТНО"
    private var buzzerState = "НЕИЗВЕСТНО"
    private var alarmLog = "НЕ ПОЛУЧЕНО"
    private var lowBatteryLog = "НЕ ПОЛУЧЕНО"

    private var lastMessage = "Сервер ещё не проверялся"
    private var specificationFunctions = 0
    private var lastCheckTime = "Нет проверки"

    private val sensorNames = listOf(
        "Посудомоечная машина",
        "Под мойкой",
        "Бойлер",
        "Стиральная машина",
        "Ванна"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        apiKey = prefs.getString("aquastop_api_key", "") ?: ""
        render()
    }

    override fun onDestroy() {
        super.onDestroy()
        networkExecutor.shutdownNow()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 14): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun makeText(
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

    private fun column(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

    private fun row(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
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

    private fun panel(): LinearLayout =
        column().apply {
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(card)
        }

    private fun actionButton(
        title: String,
        color: Int,
        enabled: Boolean = true,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = title
            textSize = 12f
            isAllCaps = false
            setTextColor(white)
            background = rounded(color, 10)
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.4f
            setOnClickListener {
                if (enabled) action()
            }
        }
    }

    private fun section(parent: LinearLayout, title: String) {
        add(parent, makeText(title, 17f, white, true))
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
            "connection" -> connectionScreen(root)
            "diagnostics" -> diagnosticsScreen(root)
        }

        setContentView(scroll)
    }

    private fun homeScreen(root: LinearLayout) {
        add(root, makeText("АКВАСТОП", 26f, white, true))
        add(root, makeText(
            "ZEISSLER · TUYA CLOUD · VERSION 5.1",
            10f,
            muted
        ))

        val status = panel()

        val stateText = when (controllerOnline) {
            true -> "КОНТРОЛЛЕР В СЕТИ"
            false -> "КОНТРОЛЛЕР НЕ В СЕТИ"
            null -> "СВЯЗЬ ЕЩЁ НЕ ПРОВЕРЕНА"
        }

        val stateColor = when (controllerOnline) {
            true -> green
            false -> red
            null -> orange
        }

        add(status, makeText(stateText, 18f, stateColor, true))
        add(status, makeText(lastMessage, 13f, muted))
        add(status, makeText(
            "Последняя проверка: $lastCheckTime",
            11f,
            muted
        ))
        add(root, status)

        section(root, "ДАННЫЕ КОНТРОЛЛЕРА")

        val device = panel()
        add(device, makeText(
            "Устройство: $deviceName",
            14f,
            white,
            true
        ))
        add(device, makeText(
            "Device ID: $deviceId",
            11f,
            muted
        ))
        add(device, makeText(
            "Состояние датчика протечки",
            13f,
            muted
        ))

        val waterColor = when (waterSensorState) {
            "ALARM" -> red
            "NORMAL" -> green
            else -> orange
        }

        add(device, makeText(
            waterSensorState,
            20f,
            waterColor,
            true
        ))

        add(device, makeText(
            "Это общий параметр контроллера. Он пока не определяет, какой именно датчик сработал.",
            11f,
            muted
        ))

        add(root, device)

        section(root, "ПАРАМЕТРЫ TUYA")

        val parameters = panel()

        add(parameters, makeText(
            "PUMP — состояние параметра",
            12f,
            muted
        ))
        add(parameters, makeText(
            pumpState,
            18f,
            stateColorFor(pumpState),
            true
        ))

        add(parameters, makeText(
            "BUZZER — звуковой сигнал",
            12f,
            muted
        ))
        add(parameters, makeText(
            buzzerState,
            18f,
            stateColorFor(buzzerState),
            true
        ))

        add(parameters, makeText(
            "ALARM_LOG — журнал тревог",
            12f,
            muted
        ))
        add(parameters, makeText(
            alarmLog,
            17f,
            white,
            true
        ))

        add(parameters, makeText(
            "LOW_BATTERY_LOG — журнал низкого заряда",
            12f,
            muted
        ))
        add(parameters, makeText(
            lowBatteryLog,
            17f,
            white,
            true
        ))

        add(parameters, makeText(
            "Значения отображаются как получены от Tuya. PUMP пока не считается подтверждённым состоянием кранов.",
            11f,
            orange
        ))

        add(root, parameters)

        section(root, "ДАТЧИКИ ПРОТЕЧКИ")

        sensorNames.forEachIndexed { index, name ->
            val box = panel()
            add(box, makeText(
                "${index + 1}. $name",
                14f,
                white,
                true
            ))
            add(box, makeText(
                "СОСТОЯНИЕ: НЕТ ОТДЕЛЬНЫХ ДАННЫХ",
                12f,
                orange
            ))
            add(root, box)
        }

        section(root, "КРАНЫ")

        val valves = panel()

        add(valves, makeText(
            "ХВС — состояние не подтверждено",
            14f,
            orange,
            true
        ))
        add(valves, makeText(
            "ГВС — состояние не подтверждено",
            14f,
            orange,
            true
        ))

        add(valves, makeText(
            "Управление клапанами пока заблокировано. Реальные команды ещё не проверены.",
            12f,
            muted
        ))

        val controls = row()

        controls.addView(
            actionButton("ОТКРЫТЬ ХВС", green, false) {},
            LinearLayout.LayoutParams(0, dp(50), 1f)
        )

        controls.addView(
            actionButton("ОТКРЫТЬ ГВС", green, false) {},
            LinearLayout.LayoutParams(0, dp(50), 1f)
        )

        add(valves, controls)
        add(root, valves)

        add(root, actionButton(
            if (loading) "ПОЛУЧЕНИЕ ДАННЫХ..." else "ОБНОВИТЬ ДАННЫЕ TUYA",
            blue,
            !loading
        ) {
            refreshTuya()
        })

        add(root, actionButton(
            "ПОДКЛЮЧЕНИЕ И API-КЛЮЧ",
            card
        ) {
            page = "connection"
            render()
        })

        add(root, actionButton(
            "ДИАГНОСТИКА",
            card
        ) {
            page = "diagnostics"
            render()
        })

        add(root, makeText(
            "Аппаратная защита контроллера должна продолжать работать без телефона и интернета.",
            11f,
            muted
        ))
    }

    private fun stateColorFor(value: String): Int {
        return when (value) {
            "ВКЛЮЧЁН" -> green
            "ВЫКЛЮЧЕН" -> muted
            else -> orange
        }
    }

    private fun connectionScreen(root: LinearLayout) {
        add(root, makeText(
            "ПОДКЛЮЧЕНИЕ TUYA CLOUD",
            22f,
            white,
            true
        ))

        add(root, makeText(
            "Адрес Worker уже настроен. Введите AQUASTOP_API_KEY, созданный в Cloudflare.",
            13f,
            muted
        ))

        val box = panel()

        add(box, makeText("Адрес сервера", 12f, muted))
        add(box, makeText(serverUrl, 13f, white, true))
        add(box, makeText("API-ключ приложения", 12f, muted))

        val keyInput = EditText(this).apply {
            setText(apiKey)
            hint = "Вставьте AQUASTOP_API_KEY"
            textSize = 14f
            setTextColor(white)
            setHintTextColor(muted)
            setSingleLine(true)
            inputType =
                android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        add(box, keyInput)

        add(box, actionButton(
            "СОХРАНИТЬ КЛЮЧ",
            blue
        ) {
            val value = keyInput.text.toString().trim()

            if (value.isEmpty()) {
                lastMessage = "Введите API-ключ"
                render()
            } else {
                apiKey = value
                prefs.edit()
                    .putString("aquastop_api_key", apiKey)
                    .apply()

                lastMessage = "API-ключ сохранён на этом устройстве"
                render()
            }
        })

        add(root, box)

        add(root, makeText(
            "Не отправляйте API-ключ в чат и не добавляйте его в исходный код приложения.",
            11f,
            orange
        ))

        add(root, actionButton(
            if (loading) "ПРОВЕРКА..." else "ПРОВЕРИТЬ TUYA CLOUD",
            blue,
            !loading
        ) {
            val value = keyInput.text.toString().trim()

            if (value.isNotEmpty()) {
                apiKey = value
                prefs.edit()
                    .putString("aquastop_api_key", apiKey)
                    .apply()
            }

            refreshTuya()
        })

        add(root, actionButton("НА ГЛАВНУЮ", card) {
            page = "home"
            render()
        })
    }

    private fun diagnosticsScreen(root: LinearLayout) {
        add(root, makeText(
            "ДИАГНОСТИКА",
            23f,
            white,
            true
        ))

        val box = panel()

        add(box, makeText(
            "Сервер: $serverUrl",
            12f,
            muted
        ))

        add(box, makeText(
            "Ключ сохранён: ${if (apiKey.isNotBlank()) "ДА" else "НЕТ"}",
            13f,
            white
        ))

        add(box, makeText(
            "Статус контроллера: ${
                controllerOnline?.let {
                    if (it) "ONLINE" else "OFFLINE"
                } ?: "НЕИЗВЕСТНО"
            }",
            13f,
            white
        ))

        add(box, makeText(
            "Функций в спецификации: $specificationFunctions",
            13f,
            white
        ))

        add(box, makeText(
            "water_sensor_state: $waterSensorState",
            13f,
            white
        ))

        add(box, makeText(
            "pump: $pumpState",
            13f,
            white
        ))

        add(box, makeText(
            "buzzer: $buzzerState",
            13f,
            white
        ))

        add(box, makeText(
            "alarm_log: $alarmLog",
            13f,
            white
        ))

        add(box, makeText(
            "low_battery_log: $lowBatteryLog",
            13f,
            white
        ))

        add(box, makeText(
            "Ответ: $lastMessage",
            12f,
            muted
        ))

        add(root, box)

        add(root, actionButton(
            "ПОВТОРИТЬ ПРОВЕРКУ",
            blue,
            !loading
        ) {
            refreshTuya()
        })

        add(root, actionButton("НА ГЛАВНУЮ", card) {
            page = "home"
            render()
        })
    }

    private fun refreshTuya() {
        if (loading) return

        if (apiKey.isBlank()) {
            lastMessage = "Сначала введите и сохраните API-ключ"
            page = "connection"
            render()
            return
        }

        loading = true
        lastMessage = "Запрашиваем данные у Tuya Cloud..."
        render()

        networkExecutor.execute {
            try {
                val api = TuyaApi(serverUrl, apiKey)
                val overview = api.getOverview()
                val parsed = parseOverview(overview)

                mainHandler.post {
                    controllerOnline = parsed.online
                    deviceName = parsed.name
                    deviceId = parsed.id

                    waterSensorState = parsed.waterState
                    pumpState = parsed.pump
                    buzzerState = parsed.buzzer
                    alarmLog = parsed.alarmLog
                    lowBatteryLog = parsed.lowBatteryLog

                    specificationFunctions = parsed.functions
                    lastMessage = parsed.message

                    lastCheckTime = java.text.SimpleDateFormat(
                        "dd.MM.yyyy HH:mm:ss",
                        java.util.Locale.getDefault()
                    ).format(java.util.Date())

                    loading = false
                    render()
                }

            } catch (e: Exception) {
                mainHandler.post {
                    controllerOnline = null
                    lastMessage =
                        e.message ?: "Неизвестная ошибка подключения"

                    lastCheckTime = java.text.SimpleDateFormat(
                        "dd.MM.yyyy HH:mm:ss",
                        java.util.Locale.getDefault()
                    ).format(java.util.Date())

                    loading = false
                    render()
                }
            }
        }
    }

    private data class ParsedOverview(
        val online: Boolean?,
        val name: String,
        val id: String,
        val waterState: String,
        val pump: String,
        val buzzer: String,
        val alarmLog: String,
        val lowBatteryLog: String,
        val functions: Int,
        val message: String
    )

    private fun parseOverview(root: JSONObject): ParsedOverview {
        val deviceResponse =
            root.optJSONObject("device") ?: JSONObject()

        val specResponse =
            root.optJSONObject("specification") ?: JSONObject()

        val statusResponse =
            root.optJSONObject("status") ?: JSONObject()

        if (!deviceResponse.optBoolean("success", false)) {
            throw Exception(
                "Tuya не вернула данные устройства: " +
                    deviceResponse.optString("msg", "ошибка device")
            )
        }

        if (!statusResponse.optBoolean("success", false)) {
            throw Exception(
                "Tuya не вернула статус: " +
                    statusResponse.optString("msg", "ошибка status")
            )
        }

        val device =
            deviceResponse.optJSONObject("result") ?: JSONObject()

        val deviceOnline = if (device.has("online")) {
            device.optBoolean("online")
        } else {
            null
        }

        val specification =
            specResponse.optJSONObject("result") ?: JSONObject()

        val functionsArray =
            specification.optJSONArray("functions") ?: JSONArray()

        val statusArray =
            statusResponse.optJSONArray("result") ?: JSONArray()

        var waterState = "НЕИЗВЕСТНО"
        var pump = "НЕИЗВЕСТНО"
        var buzzer = "НЕИЗВЕСТНО"
        var alarmLog = "НЕ ПОЛУЧЕНО"
        var lowBatteryLog = "НЕ ПОЛУЧЕНО"

        for (i in 0 until statusArray.length()) {
            val item = statusArray.optJSONObject(i) ?: continue

            val code = item.optString("code")
                .lowercase()
                .trim()

            val value = item.opt("value")

            when (code) {
                "water_sensor_state",
                "watersensor_state",
                "water_sensor_status" -> {
                    waterState = when (
                        value?.toString()?.lowercase()
                    ) {
                        "normal" -> "NORMAL"
                        "alarm" -> "ALARM"
                        else -> "НЕИЗВЕСТНО"
                    }
                }

                "pump" -> {
                    pump = parseBooleanState(value)
                }

                "buzzer" -> {
                    buzzer = parseBooleanState(value)
                }

                "alarm_log" -> {
                    alarmLog = parseNumber(value)
                }

                "low_battery_log" -> {
                    lowBatteryLog = parseNumber(value)
                }
            }
        }

        val message = if (deviceOnline == true) {
            "Ответ получен. Устройство сообщает ONLINE."
        } else if (deviceOnline == false) {
            "Ответ получен, но устройство сообщает OFFLINE."
        } else {
            "Ответ Tuya получен; поле online отсутствует."
        }

        return ParsedOverview(
            online = deviceOnline,
            name = device.optString("name", "Имя не передано"),
            id = device.optString("id", "ID не передан"),
            waterState = waterState,
            pump = pump,
            buzzer = buzzer,
            alarmLog = alarmLog,
            lowBatteryLog = lowBatteryLog,
            functions = functionsArray.length(),
            message = message
        )
    }

    private fun parseBooleanState(value: Any?): String {
        return when (value?.toString()?.lowercase()) {
            "true", "1" -> "ВКЛЮЧЁН"
            "false", "0" -> "ВЫКЛЮЧЕН"
            else -> "НЕИЗВЕСТНО"
        }
    }

    private fun parseNumber(value: Any?): String {
        if (value == null || value == JSONObject.NULL) {
            return "НЕ ПОЛУЧЕНО"
        }

        return value.toString()
    }
}
