package ru.aquastop.zeissler

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class TuyaApi(
    private val serverUrl: String,
    private val apiKey: String
) {

    private fun request(
        path: String,
        method: String = "GET",
        body: String? = null
    ): JSONObject {

        val connection =
            URL("${serverUrl.trimEnd('/')}$path")
                .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 15000
            connection.readTimeout = 20000

            connection.setRequestProperty("X-API-Key", apiKey)
            connection.setRequestProperty("Accept", "application/json")

            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
                )

                connection.outputStream.use { output ->
                    output.write(body.toByteArray(Charsets.UTF_8))
                }
            }

            val responseCode = connection.responseCode

            val responseText = if (responseCode in 200..299) {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                    it.readText()
                }
            } else {
                val errorStream = connection.errorStream
                val errorText = errorStream?.bufferedReader(Charsets.UTF_8)?.use {
                    it.readText()
                } ?: "Нет подробностей ошибки"

                throw Exception(
                    "Ошибка сервера $responseCode: $errorText"
                )
            }

            return JSONObject(responseText)

        } finally {
            connection.disconnect()
        }
    }

    // Основная информация о контроллере
    fun getOverview(): JSONObject {
        return request("/api/overview")
    }

    // Подчинённые устройства
    fun getSubDevices(): JSONObject {
        return request("/api/sub-devices")
    }

    // Спецификация контроллера
    fun getSpecification(): JSONObject {
        return request("/api/specification")
    }

    // История изменений параметров и тревог
    fun getReportLogs(): JSONObject {
        return request("/api/report-logs")
    }

    // Управление командами контроллера
    fun sendCommand(
        code: String,
        value: Any
    ): JSONObject {

        val body = JSONObject()
            .put("code", code)
            .put("value", value)
            .toString()

        return request(
            path = "/api/command",
            method = "POST",
            body = body
        )
    }
}
