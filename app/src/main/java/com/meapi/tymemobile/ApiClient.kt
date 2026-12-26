package com.meapi.tymemobile

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class SyncResult(val ok: Boolean, val message: String)

object ApiClient {
    fun uploadMobileLogs(
        serverUrl: String,
        apiKey: String,
        logs: List<HourlyUsageLog>
    ): SyncResult {
        if (logs.isEmpty()) {
            return SyncResult(true, "No usage logs to sync today.")
        }

        val cleanUrl = serverUrl.trim().trimEnd('/')
        val url = URL("$cleanUrl/api/v1/wellbeing/mobile")

        val jsonLogs = JSONArray()
        for (log in logs) {
            val item = JSONObject().apply {
                put("domain", log.domain)
                put("date", log.date)
                put("hour", log.hour)
                put("duration_sec", log.durationSec)
            }
            jsonLogs.put(item)
        }

        val body = JSONObject().apply {
            put("source", "android")
            put("logs", jsonLogs)
        }.toString()

        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (apiKey.isNotBlank()) {
                setRequestProperty("X-API-Key", apiKey.trim())
            }
        }

        return try {
            conn.outputStream.use { out ->
                out.write(body.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            if (code in 200..299) {
                SyncResult(true, "Synced ${logs.size} hourly entries.")
            } else {
                SyncResult(false, "Server returned HTTP $code.")
            }
        } catch (e: Exception) {
            SyncResult(false, e.message ?: "Network error")
        } finally {
            conn.disconnect()
        }
    }
}
