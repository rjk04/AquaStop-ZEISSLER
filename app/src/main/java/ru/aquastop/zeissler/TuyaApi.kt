
package ru.aquastop.zeissler

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class TuyaApi(
    private val serverUrl: String,
    private val apiKey: String
) {
    companion object {
        private const val CONNECT_TIMEOUT = 8000
        private const val READ_TIMEOUT = 10000
    }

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
            connection.connectTimeout = CONNECT_TIMEOUT
            connection.readTimeout = READ_TIMEOUT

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
                connection.inputStream
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            } else {
                val errorText = connection.errorStream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: "Нет подробностей ошибки"

                throw Exception(
                    "Ошибка сервера $responseCode: $errorText"
                )
            }

            return JSONObject(responseText)

        } catch (e: Exception) {
            throw Exception(
                "Ошибка запроса $path: ${e.message ?: "нет ответа"}",
                e
            )
        } finally {
            connection.disconnect()
        }
    }

    fun getOverview(): JSONObject =
        request("/api/overview")

    fun getSubDevices(): JSONObject =
        request("/api/sub-devices")

    fun getSpecification(): JSONObject =
        request("/api/specification")

    fun getReportLogs(): JSONObject =
        request("/api/report-logs")

    fun sendCommand(code: String, value: Any): JSONObject {
        val body = JSONObject()
            .put("code", code)
            .put("value", value)
            .toString()

        return request(
            "/api/command",
            method = "POST",
            body = body
        )
    }
}
