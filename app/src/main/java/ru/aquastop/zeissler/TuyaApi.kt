package ru.aquastop.zeissler

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class TuyaApi(
    private val serverUrl: String,
    private val apiKey: String
) {
    fun getOverview(): JSONObject {
        val url = URL("$serverUrl/api/overview")
        val connection = url.openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("X-API-Key", apiKey)
            connection.setRequestProperty("Accept", "application/json")

            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream.bufferedReader().use { it.readText() }

            if (code !in 200..299) {
                throw Exception("Ошибка сервера $code: $response")
            }

            return JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }
}
