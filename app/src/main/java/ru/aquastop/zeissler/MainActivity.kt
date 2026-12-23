package ru.aquastop.zeissler

import android.app.Activity
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import com.google.firebase.messaging.FirebaseMessaging
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var polling = false

    private var activityResumed = false

    private val autoRefreshRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed || !activityResumed) {
                return
            }

            if (apiKey.isBlank() ||
                page == "connection" ||
                loading ||
                polling ||
                historyLoading
            ) {
                scheduleNextAutoRefresh()
                return
            }

            refreshTuya(
                includeSubDevices = false,
                silent = true
            )
        }
    }

    private fun scheduleNextAutoRefresh() {
        handler.removeCallbacks(autoRefreshRunnable)

        if (activityResumed &&
            !isFinishing &&
            !isDestroyed
        ) {
            handler.postDelayed(autoRefreshRunnable, 1000)
        }
    }

    private val prefs by lazy {
        getSharedPreferences("aquastop_settings", MODE_PRIVATE)
    }

    private var page = "home"
    private var apiKey = ""
    private var loading = false
    private var historyLoading = false
    private var controllerOnline: Boolean? = null

    private var deviceName = "Не получено"
    private var deviceId = "Не получено"
    private var waterState = "НЕИЗВЕСТНО"
    private var message = "Сервер ещё не проверялся"
    private var lastCheck = "Нет проверки"
    private var lastDataChange = "Изменения ещё не проверялись"

    private var functions = JSONArray()
    private var statusItems = JSONArray()
    private var subDevices = JSONArray()
    private var subDevicesMessage = "Список ещё не запрашивался"

    private var reportLogs = JSONObject()
    private var reportLogsMessage = "История ещё не запрашивалась"
    private var reportLogsTime = "Нет загрузки"

    private var pumpValue: Boolean? = null
    private var alarmLatched = false

    private var sensorNames = mutableListOf<String>()
    private var lastDataFingerprint = ""

    private data class SensorInfo(
        val name: String,
        val aliases: List<String>
    )

    private val knownSensors = listOf(
        SensorInfo(
            "Посудомоечная машина",
            listOf("dishwasher", "dish_washer")
        ),
        SensorInfo(
            "Под мойкой",
            listOf("under_sink", "undersink", "sink_sensor")
        ),
        SensorInfo(
            "Бойлер",
            listOf("boiler", "water_heater")
        ),
        SensorInfo(
            "Стиральная машина",
            listOf("washing_machine", "washingmachine", "washer")
        ),
        SensorInfo(
            "Ванна",
            listOf("bathtub", "bath_tub", "bathroom")
        )
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    2001
                )
            }
        }

        FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result

                    getSharedPreferences("aquastop_fcm", MODE_PRIVATE)
                        .edit()
                        .putString("fcm_token", token)
                        .apply()
                }
            }

        apiKey = prefs.getString("aquastop_api_key", "") ?: ""
        alarmLatched = prefs.getBoolean("alarm_latched", false)

        lastDataFingerprint =
            prefs.getString("last_data_fingerprint", "") ?: ""

        val saved = prefs.getString("custom_sensors", "[]") ?: "[]"

        try {
            val array = JSONArray(saved)
            for (i in 0 until array.length()) {
                sensorNames.add(array.optString(i))
            }
        } catch (_: Exception) {
        }

        render()

        if (apiKey.isNotBlank()) {
            refreshTuya(includeSubDevices = true)
        }
    }

    override fun onResume() {
        super.onResume()

        activityResumed = true
        scheduleNextAutoRefresh()
    }

    override fun onPause() {
        activityResumed = false
        handler.removeCallbacks(autoRefreshRunnable)

        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoRefreshRunnable)
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun dp(v: Int): Int {
        return (v * resources.displayMetrics.density).toInt()
    }

    private fun rounded(color: Int, radius: Int = 14) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun text(
        value: String,
        size: Float = 15f,
        color: Int = white,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)

        if (bold) {
            setTypeface(null, Typeface.BOLD)
        }

        setPadding(dp(2), dp(3), dp(2), dp(3))
    }

    private fun column() =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

    private fun row() =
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

    private fun panel() =
        column().apply {
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(card)
        }

    private fun button(
        label: String,
        color: Int,
        enabled: Boolean = true,
        action: () -> Unit
    ) = Button(this).apply {
        text = label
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

    private fun section(root: LinearLayout, title: String) {
        add(root, text(title, 17f, white, true))
    }

    private fun render() {
        val root = column().apply {
            setBackgroundColor(bg)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.addView(root)

        when (page) {
            "connection" -> connectionScreen(root)
            "diagnostics" -> diagnosticsScreen(root)
            else -> homeScreen(root)
        }

        val swipe = SwipeRefreshLayout(this).apply {
            setColorSchemeColors(blue, green)

            isEnabled = !loading && !polling && !historyLoading

            setOnRefreshListener {
                refreshTuya(includeSubDevices = true)
            }

            isRefreshing = loading
            addView(scroll)
        }

        setContentView(swipe)
    }

    private fun findSensorStatus(sensor: SensorInfo): String {
        val aliases = sensor.aliases.map {
            it.lowercase(Locale.ROOT)
        }

        for (i in 0 until statusItems.length()) {
            val item = statusItems.optJSONObject(i) ?: continue

            val code = item.optString("code")
                .lowercase(Locale.ROOT)

            if (aliases.none { code.contains(it) }) continue

            val value = item.opt("value") ?: continue
            if (value == JSONObject.NULL) continue

            val normalized = value.toString()
                .lowercase(Locale.ROOT)
                .trim()

            return when (normalized) {
                "offline", "unavailable", "disconnected",
                "inactive", "0" -> "INACTIVE"

                "online", "connected", "active", "1",
                "true" -> "ACTIVE"

                "alarm", "wet", "leak", "leakage" -> "ALARM"

                "normal", "dry", "no_leak", "false" -> "ACTIVE"

                else -> "UNKNOWN"
            }
        }

        return "NO_DATA"
    }

    private fun sensorStateText(state: String): String {
        return when (state) {
            "ACTIVE" -> "АКТИВЕН · СВЯЗЬ ЕСТЬ"
            "INACTIVE" -> "НЕАКТИВЕН · НЕТ СВЯЗИ"
            "ALARM" -> "ТРЕВОГА · ОБНАРУЖЕНА ВОДА"
            "UNKNOWN" -> "НЕИЗВЕСТНО · НУЖНА ПРОВЕРКА"
            else -> "НЕТ ДАННЫХ ОТ КОНТРОЛЛЕРА"
        }
    }

    private fun sensorStateColor(state: String): Int {
        return when (state) {
            "ACTIVE" -> green
            "INACTIVE", "ALARM" -> red
            else -> orange
        }
    }

    private fun homeScreen(root: LinearLayout) {

        add(root, text("АКВАСТОП", 26f, white, true))

        add(
            root,
            text(
                "ZEISSLER · TUYA CLOUD · VERSION 6.2",
                11f,
                blue,
                true
            )
        )

        val status = panel()

        val onlineText = when (controllerOnline) {
            true -> "КОНТРОЛЛЕР ONLINE"
            false -> "КОНТРОЛЛЕР OFFLINE"
            null -> "СВЯЗЬ НЕ ПРОВЕРЕНА"
        }

        add(
            status,
            text(
                onlineText,
                18f,
                when (controllerOnline) {
                    true -> green
                    false -> red
                    null -> orange
                },
                true
            )
        )

        add(status, text(message, 12f, muted))
        add(status, text("Последняя проверка: $lastCheck", 11f, muted))
        add(status, text("Последнее изменение данных: $lastDataChange", 11f, muted))
        add(status, text("Автоматическое обновление: КАЖДЫЕ 5 СЕКУНД", 11f, blue))

        add(root, status)

        section(root, "СОСТОЯНИЕ ЗАЩИТЫ")

        val protection = panel()
        val alarm = waterState == "ALARM"

        add(
            protection,
            text(
                when {
                    alarm -> "ТРЕВОГА: ОБНАРУЖЕНА ПРОТЕЧКА"
                    waterState == "NORMAL" ->
                        "Общий датчик контроллера: НОРМА"
                    else -> "Состояние датчика неизвестно"
                },
                17f,
                when {
                    alarm -> red
                    waterState == "NORMAL" -> green
                    else -> orange
                },
                true
            )
        )

        add(
            protection,
            text(
                if (alarmLatched) {
                    "БЛОКИРОВКА ОТКРЫТИЯ АКТИВНА. После тревоги требуется ручной сброс."
                } else {
                    "Автоматическое открытие после высыхания приложением не выполняется."
                },
                12f,
                muted
            )
        )

        add(root, protection)

        section(root, "КРАНЫ ХВС И ГВС")

        val valves = panel()

        add(
            valves,
            text("Общее управление: Tuya DP pump", 13f, white, true)
        )

        add(
            valves,
            text(
                when (pumpValue) {
                    true -> "Последнее значение pump: ON (не подтверждает положение клапанов)"
                    false -> "Последнее значение pump: OFF (не подтверждает положение клапанов)"
                    null -> "Значение pump пока неизвестно"
                },
                12f,
                muted
            )
        )

        add(
            valves,
            text(
                "ХВС и ГВС управляются одновременно одной командой.",
                12f,
                muted
            )
        )

        val controls = row()

        controls.addView(
            button(
                "ЗАКРЫТЬ ОБА",
                red,
                controllerOnline == true && !loading && !polling
            ) {
                sendPump(false, automatic = false)
            },
            LinearLayout.LayoutParams(0, dp(50), 1f)
        )

        controls.addView(
            button(
                "ОТКРЫТЬ ОБА",
                green,
                controllerOnline == true &&
                    !loading &&
                    !polling &&
                    waterState == "NORMAL" &&
                    !alarmLatched
            ) {
                sendPump(true, automatic = false)
            },
            LinearLayout.LayoutParams(0, dp(50), 1f)
        )

        add(valves, controls)

        add(
            valves,
            button(
                "СБРОС ТРЕВОГИ + ЗАКРЫТИЕ",
                blue,
                waterState == "NORMAL" &&
                    controllerOnline == true &&
                    !loading &&
                    !polling &&
                    alarmLatched
            ) {
                resetAlarm()
            }
        )

        add(
            valves,
            text(
                "Сброс: buzzer=false, затем немедленно pump=false. После этого приложение проверяет состояние и при необходимости повторяет pump=false. Команда pump=true при сбросе не отправляется. Значение pump не подтверждает физическое положение клапанов.",
                11f,
                orange
            )
        )

        add(root, valves)

        section(root, "ПЯТЬ ОСНОВНЫХ ДАТЧИКОВ")

        knownSensors.forEachIndexed { index, sensor ->

            val state = findSensorStatus(sensor)
            val box = panel()

            add(
                box,
                text("${index + 1}. ${sensor.name}", 15f, white, true)
            )

            add(
                box,
                text(
                    sensorStateText(state),
                    12f,
                    sensorStateColor(state),
                    true
                )
            )

            add(
                box,
                text(
                    "Тип: ${if (index == 3 || index == 4) "радиодатчик" else "проводной датчик"}",
                    11f,
                    muted
                )
            )

            add(root, box)
        }

        if (sensorNames.isNotEmpty()) {
            section(root, "ДОПОЛНИТЕЛЬНЫЕ ДАТЧИКИ")

            sensorNames.forEachIndexed { index, name ->
                val box = panel()

                add(box, text("${index + 1}. $name", 14f, white, true))
                add(
                    box,
                    text("НЕТ ДАННЫХ ОТ КОНТРОЛЛЕРА", 11f, orange)
                )

                add(root, box)
            }
        }

        add(
            root,
            button("ДОБАВИТЬ ДАТЧИК", blue) {
                addSensorDialog()
            }
        )

        add(
            root,
            text(
                "Индивидуальное состояние датчика отображается только при наличии соответствующего DP от контроллера.",
                11f,
                muted
            )
        )

        add(
            root,
            button(
                if (loading) "ОБНОВЛЕНИЕ..." else "ОБНОВИТЬ ДАННЫЕ TUYA",
                blue,
                !loading && !polling && !historyLoading
            ) {
                refreshTuya(includeSubDevices = true)
            }
        )

        add(
            root,
            button("ПОДКЛЮЧЕНИЕ И API-КЛЮЧ", card) {
                page = "connection"
                render()
            }
        )

        add(
            root,
            button("ДИАГНОСТИКА: DP И КОМАНДЫ", card) {
                page = "diagnostics"
                render()
            }
        )

        add(
            root,
            text(
                "Аппаратная защита контроллера должна работать независимо от телефона, приложения и интернета. Ручное обновление приложения не заменяет аппаратную защиту.",
                11f,
                orange
            )
        )
    }

    private fun connectionScreen(root: LinearLayout) {

        add(root, text("ПОДКЛЮЧЕНИЕ TUYA CLOUD", 22f, white, true))

        val box = panel()

        add(box, text("Worker: $serverUrl", 12f, muted))
        add(box, text("AQUASTOP_API_KEY", 12f, white, true))

        val input = EditText(this).apply {
            setText(apiKey)
            hint = "Вставьте API-ключ"
            textSize = 14f
            setTextColor(white)
            setHintTextColor(muted)
            setSingleLine(true)

            inputType =
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        add(box, input)

        add(
            box,
            button("СОХРАНИТЬ КЛЮЧ", blue) {
                val value = input.text.toString().trim()

                if (value.isBlank()) {
                    message = "Введите API-ключ"
                } else {
                    apiKey = value

                    prefs.edit()
                        .putString("aquastop_api_key", apiKey)
                        .apply()

                    message = "Ключ сохранён на устройстве"
                }

                render()
            }
        )

        add(root, box)

        add(
            root,
            button("ПРОВЕРИТЬ TUYA", blue, !loading && !polling) {
                val value = input.text.toString().trim()

                if (value.isNotBlank()) {
                    apiKey = value

                    prefs.edit()
                        .putString("aquastop_api_key", apiKey)
                        .apply()
                }

                refreshTuya(includeSubDevices = true)
            }
        )

        add(
            root,
            button("НА ГЛАВНУЮ", card) {
                page = "home"
                render()
            }
        )
    }

    private fun diagnosticsScreen(root: LinearLayout) {

        add(root, text("ДИАГНОСТИКА TUYA", 22f, white, true))

        val box = panel()

        add(box, text("Устройство: $deviceName", 13f, white))
        add(box, text("ID: $deviceId", 11f, muted))

        add(
            box,
            text("ONLINE: ${controllerOnline ?: "неизвестно"}", 13f, white)
        )

        add(box, text("Общий water state: $waterState", 13f, white))
        add(box, text("Блокировка приложения: $alarmLatched", 13f, white))
        add(box, text("Последняя проверка: $lastCheck", 11f, muted))
        add(box, text("Последнее изменение: $lastDataChange", 11f, muted))

        add(
            box,
            text("DP status, полученные от Tuya:", 14f, blue, true)
        )

        for (i in 0 until statusItems.length()) {
            val item = statusItems.optJSONObject(i) ?: continue

            add(
                box,
                text(
                    "${item.optString("code")}: ${item.opt("value")}",
                    12f,
                    muted
                )
            )
        }

        add(
            box,
            text(
                "Доступные команды из specification.functions:",
                14f,
                blue,
                true
            )
        )

        for (i in 0 until functions.length()) {
            val item = functions.optJSONObject(i) ?: continue

            add(
                box,
                text(
                    "${item.optString("code")} (${item.optString("type")}) ${item.optString("values")}",
                    11f,
                    muted
                )
            )
        }

        add(
            box,
            text("ПОДЧИНЁННЫЕ УСТРОЙСТВА TUYA", 14f, blue, true)
        )

        add(box, text(subDevicesMessage, 12f, orange))

        if (subDevices.length() == 0) {
            add(
                box,
                text(
                    "Список пуст или устройства не переданы API.",
                    11f,
                    muted
                )
            )
        }

        for (i in 0 until subDevices.length()) {
            val item = subDevices.optJSONObject(i) ?: continue

            val name = item.optString(
                "name",
                item.optString("id", "Без названия")
            )

            val online = item.optBoolean("online", false)

            add(
                box,
                text(
                    name + if (online) " · ONLINE" else " · OFFLINE",
                    12f,
                    if (online) green else red,
                    true
                )
            )

            add(
                box,
                text(
                    "ID: ${item.optString("id", "не передан")}",
                    10f,
                    muted
                )
            )
        }

        add(root, box)

        val historyBox = panel()

        add(
            historyBox,
            text("ИСТОРИЯ ОТЧЁТОВ TUYA", 16f, white, true)
        )

        add(
            historyBox,
            text(
                "История нужна, чтобы проверить, какие параметры контроллер отправляет в облако.",
                11f,
                muted
            )
        )

        add(
            historyBox,
            text(reportLogsMessage, 12f, orange)
        )

        add(
            historyBox,
            text("Последняя загрузка: $reportLogsTime", 11f, muted)
        )

        if (reportLogs.length() > 0) {
            val prettyHistory = try {
                reportLogs.toString(2)
            } catch (_: Exception) {
                reportLogs.toString()
            }

            add(
                historyBox,
                text(prettyHistory, 10f, white)
            )
        }

        add(
            historyBox,
            button(
                if (historyLoading) "ЗАГРУЗКА ИСТОРИИ..." else "ЗАГРУЗИТЬ ИСТОРИЮ TUYA",
                blue,
                !historyLoading && !loading && !polling
            ) {
                loadReportLogs()
            }
        )

        add(root, historyBox)

        add(
            root,
            button("ОБНОВИТЬ ДАННЫЕ УСТРОЙСТВА", blue, !loading && !polling) {
                refreshTuya(includeSubDevices = true)
            }
        )

        add(
            root,
            button("НА ГЛАВНУЮ", card) {
                page = "home"
                render()
            }
        )
    }

    private fun loadReportLogs() {

        if (historyLoading || loading) return

        if (polling) {
            handler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    loadReportLogs()
                }
            }, 300)
            return
        }

        if (apiKey.isBlank()) {
            reportLogsMessage = "Сначала сохраните API-ключ"
            render()
            return
        }

        historyLoading = true
        reportLogsMessage = "Запрашиваем историю у Tuya Cloud..."
        render()

        executor.execute {

            try {
                val response =
                    TuyaApi(serverUrl, apiKey).getReportLogs()

                handler.post {

                    reportLogs = response
                    historyLoading = false

                    reportLogsMessage =
                        if (response.optBoolean("success", false)) {
                            "История получена от сервера. Проверьте содержимое ниже."
                        } else {
                            "Сервер вернул ответ, но запрос не подтверждён как успешный."
                        }

                    reportLogsTime = SimpleDateFormat(
                        "dd.MM.yyyy HH:mm:ss",
                        Locale.getDefault()
                    ).format(Date())

                    render()
                }

            } catch (e: Exception) {

                handler.post {

                    historyLoading = false
                    reportLogsMessage =
                        "Ошибка получения истории: ${e.message ?: "неизвестная ошибка"}"

                    reportLogsTime = SimpleDateFormat(
                        "dd.MM.yyyy HH:mm:ss",
                        Locale.getDefault()
                    ).format(Date())

                    render()
                }
            }
        }
    }

    private fun addSensorDialog() {

        val input = EditText(this).apply {
            hint = "Например: датчик в котельной"
            inputType = InputType.TYPE_CLASS_TEXT
        }

        AlertDialog.Builder(this)
            .setTitle("Добавить карточку датчика")
            .setView(input)
            .setPositiveButton("Добавить") { _, _ ->

                val name = input.text.toString().trim()

                if (name.isNotBlank()) {
                    sensorNames.add(name)

                    val array = JSONArray()
                    sensorNames.forEach {
                        array.put(it)
                    }

                    prefs.edit()
                        .putString("custom_sensors", array.toString())
                        .apply()

                    render()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun makeFingerprint(
        device: JSONObject,
        newFunctions: JSONArray,
        newStatus: JSONArray,
        newSubDevices: JSONArray
    ): String {

        val result = JSONObject()

        result.put("device_id", device.optString("id"))
        result.put("device_name", device.optString("name"))

        if (device.has("online")) {
            result.put("online", device.opt("online"))
        }

        result.put("functions", newFunctions)
        result.put("status", newStatus)
        result.put("sub_devices", newSubDevices)

        return result.toString()
    }

    private fun refreshTuya(
        includeSubDevices: Boolean = false,
        silent: Boolean = false
    ) {

        if (loading || historyLoading) return

        if (polling) {

            if (!silent) {
                handler.postDelayed({
                    if (!isFinishing && !isDestroyed) {
                        refreshTuya(
                            includeSubDevices = includeSubDevices,
                            silent = false
                        )
                    }
                }, 300)
            }

            return
        }

        if (apiKey.isBlank()) {
            if (!silent) {
                message = "Сначала введите и сохраните API-ключ"
                page = "connection"
                render()
            }
            return
        }

        if (silent) {
            polling = true
        } else {
            loading = true
            message = "Проверяем данные Tuya Cloud вручную..."
            render()
        }

        executor.execute {

            try {

                val api = TuyaApi(serverUrl, apiKey)
                val overview = api.getOverview()

                val deviceResponse =
                    overview.optJSONObject("device") ?: JSONObject()

                val statusResponse =
                    overview.optJSONObject("status") ?: JSONObject()

                if (!deviceResponse.optBoolean("success", false)) {
                    throw Exception(
                        deviceResponse.optString(
                            "msg",
                            "Ошибка получения устройства"
                        )
                    )
                }

                if (!statusResponse.optBoolean("success", false)) {
                    throw Exception(
                        statusResponse.optString(
                            "msg",
                            "Ошибка получения статуса"
                        )
                    )
                }

                val device =
                    deviceResponse.optJSONObject("result") ?: JSONObject()

                var specResponse =
                    overview.optJSONObject("specification")

                if (specResponse == null ||
                    !specResponse.optBoolean("success", false)
                ) {
                    try {
                        specResponse = api.getSpecification()
                    } catch (_: Exception) {
                        specResponse = null
                    }
                }

                val spec =
                    if (specResponse?.optBoolean("success", false) == true) {
                        specResponse.optJSONObject("result") ?: JSONObject()
                    } else {
                        JSONObject()
                    }

                val newFunctions =
                    spec.optJSONArray("functions") ?: functions

                val newStatus =
                    statusResponse.optJSONArray("result")
                        ?: throw Exception("В ответе Tuya отсутствует список status")

                val online: Boolean? =
                    if (device.has("online")) {
                        device.optBoolean("online")
                    } else {
                        null
                    }

                val state = readWaterState(newStatus)
                val pump = readPumpValue(newStatus)

                var newSubDevices = subDevices
                var newSubDevicesMessage = subDevicesMessage

                if (includeSubDevices) {
                    try {
                        val response = api.getSubDevices()

                        if (!response.optBoolean("success", false)) {
                            throw Exception(
                                response.optString(
                                    "msg",
                                    "Ошибка получения подчинённых устройств"
                                )
                            )
                        }

                        val result = response.opt("result")

                        newSubDevices = when (result) {
                            is JSONArray -> result

                            is JSONObject -> {
                                result.optJSONArray("list")
                                    ?: result.optJSONArray("devices")
                                    ?: JSONArray()
                            }

                            else -> JSONArray()
                        }

                        newSubDevicesMessage =
                            "Список получен от Tuya Cloud"

                    } catch (e: Exception) {
                        newSubDevicesMessage =
                            "Не удалось получить список: ${e.message ?: "ошибка API"}"
                    }
                }

                val fingerprint = makeFingerprint(
                    device,
                    newFunctions,
                    newStatus,
                    newSubDevices
                )

                handler.post {

                    val oldOnline = controllerOnline
                    val oldAlarmLatched = alarmLatched

                    val changed =
                        fingerprint != lastDataFingerprint

                    // Обновляем полученные значения при каждой успешной проверке.
                    // Fingerprint используется только для определения изменений.

                    controllerOnline = online

                    deviceName =
                        device.optString("name", "Имя не передано")

                    deviceId =
                        device.optString("id", "ID не передан")

                    waterState = state
                    functions = newFunctions
                    statusItems = newStatus
                    pumpValue = pump

                    subDevices = newSubDevices
                    subDevicesMessage = newSubDevicesMessage

                    if (changed) {

                        lastDataFingerprint = fingerprint

                        prefs.edit()
                            .putString(
                                "last_data_fingerprint",
                                fingerprint
                            )
                            .apply()

                        lastDataChange = SimpleDateFormat(
                            "dd.MM.yyyy HH:mm:ss",
                            Locale.getDefault()
                        ).format(Date())
                    }

                    if (state == "ALARM") {
                        alarmLatched = true

                        prefs.edit()
                            .putBoolean("alarm_latched", true)
                            .apply()

                        message =
                            "ТРЕВОГА: получен сигнал от контроллера. Приложение не отправляет автоматические команды клапанам."

                    } else if (!silent) {
                        message =
                            if (changed) {
                                "Обнаружены изменения данных Tuya Cloud."
                            } else {
                                "Проверка завершена. Изменений данных нет."
                            }
                    }

                    lastCheck = SimpleDateFormat(
                        "dd.MM.yyyy HH:mm:ss",
                        Locale.getDefault()
                    ).format(Date())

                    // При тихой проверке не сбрасываем loading:
                    // пользовательская операция могла быть поставлена в очередь.
                    if (!silent) {
                        loading = false
                    }

                    polling = false

                    if (silent) {
                        scheduleNextAutoRefresh()
                    }

                    val mustRender =
                        !silent ||
                            changed ||
                            oldOnline != controllerOnline ||
                            oldAlarmLatched != alarmLatched

                    if (mustRender) {
                        render()
                    }
                }

            } catch (e: Exception) {

                handler.post {

                    val oldOnline = controllerOnline

                    controllerOnline = null

                    if (!silent) {
                        loading = false
                    }

                    polling = false

                    if (silent) {
                        scheduleNextAutoRefresh()
                    }

                    message = e.message ?: "Ошибка подключения"

                    lastCheck = SimpleDateFormat(
                        "dd.MM.yyyy HH:mm:ss",
                        Locale.getDefault()
                    ).format(Date())

                    if (!silent || oldOnline != null) {
                        render()
                    }
                }
            }
        }
    }

    private fun readWaterState(items: JSONArray): String {
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue

            when (item.optString("code").lowercase(Locale.ROOT)) {
                "water_sensor_state",
                "watersensor_state",
                "water_sensor_status" -> {
                    return when (
                        item.optString("value").lowercase(Locale.ROOT)
                    ) {
                        "normal" -> "NORMAL"
                        "alarm" -> "ALARM"
                        else -> "НЕИЗВЕСТНО"
                    }
                }
            }
        }

        return "НЕИЗВЕСТНО"
    }

    private fun readPumpValue(items: JSONArray): Boolean? {
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue

            if (item.optString("code").equals("pump", true)) {
                return when (val value = item.opt("value")) {
                    is Boolean -> value
                    null, JSONObject.NULL -> null
                    else -> when (value.toString().lowercase(Locale.ROOT)) {
                        "true", "1", "on" -> true
                        "false", "0", "off" -> false
                        else -> null
                    }
                }
            }
        }

        return null
    }

    private fun resetAlarm() {

        if (loading) return

        // Если идёт тихая проверка, ждём её завершения.
        // После ожидания все условия безопасности проверяются заново.
        if (polling) {
            handler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    resetAlarm()
                }
            }, 300)
            return
        }

        if (!alarmLatched) {
            message = "Активной блокировки приложения нет."
            render()
            return
        }

        if (apiKey.isBlank()) {
            message = "Сброс невозможен: не сохранён API-ключ."
            render()
            return
        }

        if (controllerOnline != true || waterState != "NORMAL") {
            message = "Сброс запрещён: контроллер не в сети или состояние датчика не NORMAL."
            render()
            return
        }

        val buzzerExists = (0 until functions.length()).any { i ->
            functions.optJSONObject(i)
                ?.optString("code")
                ?.equals("buzzer", true) == true
        }

        val pumpExists = (0 until functions.length()).any { i ->
            functions.optJSONObject(i)
                ?.optString("code")
                ?.equals("pump", true) == true
        }

        if (!buzzerExists || !pumpExists) {
            message = "Сброс запрещён: в specification.functions должны присутствовать buzzer и pump. Блокировка сохранена."
            render()
            return
        }

        loading = true
        message = "Сбрасываем сигнал и немедленно отправляем команду закрытия обоих кранов..."
        render()

        executor.execute {
            try {
                val api = TuyaApi(serverUrl, apiKey)

                val buzzerResult = api.sendCommand("buzzer", false)

                if (!buzzerResult.optBoolean("success", false)) {
                    throw Exception(
                        buzzerResult.optString(
                            "msg",
                            "Tuya не подтвердила buzzer=false"
                        )
                    )
                }

                val closeResult = api.sendCommand("pump", false)

                if (!closeResult.optBoolean("success", false)) {
                    throw Exception(
                        closeResult.optString(
                            "msg",
                            "Tuya не подтвердила команду pump=false"
                        )
                    )
                }

                val firstOverview = api.getOverview()

                val firstStatus = firstOverview.optJSONObject("status")
                    ?: throw Exception("В ответе нет блока status после сброса")

                if (!firstStatus.optBoolean("success", false)) {
                    throw Exception(
                        firstStatus.optString(
                            "msg",
                            "Не удалось прочитать состояние после сброса"
                        )
                    )
                }

                var checkedItems =
                    firstStatus.optJSONArray("result") ?: JSONArray()

                var checkedWaterState = readWaterState(checkedItems)
                var checkedPump = readPumpValue(checkedItems)

                if (checkedPump == true) {

                    val retryCloseResult =
                        api.sendCommand("pump", false)

                    if (!retryCloseResult.optBoolean("success", false)) {
                        throw Exception(
                            retryCloseResult.optString(
                                "msg",
                                "Повторная команда pump=false не подтверждена"
                            )
                        )
                    }

                    val verifyOverview = api.getOverview()

                    val verifyStatus =
                        verifyOverview.optJSONObject("status")
                            ?: throw Exception("Нет status при повторной проверке pump")

                    if (!verifyStatus.optBoolean("success", false)) {
                        throw Exception(
                            verifyStatus.optString(
                                "msg",
                                "Повторная проверка состояния не удалась"
                            )
                        )
                    }

                    checkedItems =
                        verifyStatus.optJSONArray("result") ?: JSONArray()

                    checkedWaterState = readWaterState(checkedItems)
                    checkedPump = readPumpValue(checkedItems)
                }

                val finalWaterState = checkedWaterState
                val finalPumpValue = checkedPump
                val finalStatusItems = checkedItems

                handler.post {

                    loading = false
                    statusItems = finalStatusItems
                    waterState = finalWaterState
                    pumpValue = finalPumpValue

                    lastCheck = SimpleDateFormat(
                        "dd.MM.yyyy HH:mm:ss",
                        Locale.getDefault()
                    ).format(Date())

                    if (finalWaterState == "NORMAL" &&
                        finalPumpValue == false
                    ) {

                        alarmLatched = false

                        prefs.edit()
                            .putBoolean("alarm_latched", false)
                            .apply()

                        message = "Сигнал сброшен, Tuya приняла pump=false, water state=NORMAL и pump=OFF. Блокировка приложения снята. pump=OFF не подтверждает физическое положение клапанов; перед открытием проверьте, что оба крана закрыты."

                    } else {

                        alarmLatched = true

                        prefs.edit()
                            .putBoolean("alarm_latched", true)
                            .apply()

                        message = when {
                            finalWaterState == "ALARM" ->
                                "Сброс не завершён: контроллер всё ещё сообщает ALARM. Блокировка сохранена."

                            finalWaterState != "NORMAL" ->
                                "Сброс не завершён: состояние датчика неизвестно. Блокировка сохранена."

                            finalPumpValue == true ->
                                "Сброс не завершён: pump всё ещё ON после команды закрытия. Блокировка сохранена."

                            else ->
                                "Сброс не завершён: состояние pump не подтверждено. Блокировка сохранена."
                        }
                    }

                    render()
                }

            } catch (e: Exception) {

                handler.post {

                    loading = false
                    alarmLatched = true

                    prefs.edit()
                        .putBoolean("alarm_latched", true)
                        .apply()

                    message = "Ошибка сброса. Блокировка сохранена: ${e.message ?: "неизвестная ошибка"}"

                    render()
                }
            }
        }
    }

    private fun sendPump(
        open: Boolean,
        automatic: Boolean
    ) {

        if (loading) return

        // Не отправляем команду параллельно с опросом.
        // Дожидаемся его окончания и повторно проверяем безопасность.
        if (polling) {
            handler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    sendPump(open, automatic)
                }
            }, 300)
            return
        }

        if (controllerOnline != true) {
            message = "Команда запрещена: контроллер не в сети"
            render()
            return
        }

        if (open && (waterState != "NORMAL" || alarmLatched)) {
            message =
                "Открытие запрещено: тревога не сброшена или состояние датчика неизвестно"
            render()
            return
        }

        val pumpExists =
            (0 until functions.length()).any { i ->
                functions.optJSONObject(i)
                    ?.optString("code")
                    ?.equals("pump", true) == true
            }

        if (!pumpExists) {
            message =
                "Команда pump отсутствует в specification.functions. Команда не отправлена."
            render()
            return
        }

        loading = true

        message = when {
            automatic ->
                "АВТОМАТИЧЕСКОЕ ЗАКРЫТИЕ ОБОИХ КРАНОВ..."

            open ->
                "Отправляем команду ОТКРЫТЬ ОБА КРАНА..."

            else ->
                "Отправляем команду ЗАКРЫТЬ ОБА КРАНА..."
        }

        render()

        executor.execute {

            try {

                val result =
                    TuyaApi(serverUrl, apiKey)
                        .sendCommand("pump", open)

                handler.post {

                    loading = false

                    // pumpValue здесь не подменяем командой.
                    // Фактическое значение будет получено следующим опросом Tuya.

                    message =
                        if (result.optBoolean("success", false)) {
                            if (open) {
                                "Tuya приняла команду открыть оба крана. Физическое положение клапанов отдельно не подтверждено."
                            } else {
                                "Tuya приняла команду закрыть оба крана. Физическое положение клапанов отдельно не подтверждено."
                            }
                        } else {
                            "Ответ сервера получен; проверьте журнал Tuya."
                        }

                    render()
                }

            } catch (e: Exception) {

                handler.post {
                    loading = false

                    message =
                        "Ошибка команды: ${e.message ?: "неизвестная ошибка"}"

                    render()
                }
            }
        }
    }
}
