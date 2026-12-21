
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
            URL("$serverUrl$path").openConnection() as HttpURLConnection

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

                connection.outputStream.use {
                    it.write(body.toByteArray(Charsets.UTF_8))
                }
            }

            val code = connection.responseCode

            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream
                ?.bufferedReader()
                ?.use { it.readText() } ?: "{}"

            if (code !in 200..299) {
                throw Exception("Ошибка сервера $code: $response")
            }

            val json = JSONObject(response)

            if (json.has("error")) {
                throw Exception(json.optString("error"))
            }

            return json
        } finally {
            connection.disconnect()
        }
    }

    fun getOverview(): JSONObject {
        return request("/api/overview")
    }

    // Получение списка подчинённых устройств Tuya
    fun getSubDevices(): JSONObject {
        return request("/api/sub-devices")
    }
 fun getSpecification(): JSONObject = request("/api/specification")

    fun sendCommand(code: String, value: Any): JSONObject {
        val body = JSONObject()
            .put("code", code)
            .put("value", value)
            .toString()

        return request(
            "/api/command",
            "POST",
            body
        )
    }
}
