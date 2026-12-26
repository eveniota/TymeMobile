package com.meapi.tymemobile

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class MainActivity : AppCompatActivity() {
    private lateinit var permissionStatus: TextView
    private lateinit var permissionBtn: Button
    private lateinit var serverUrlInput: EditText
    private lateinit var apiKeyInput: EditText
    private lateinit var syncBtn: Button
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        permissionStatus = findViewById(R.id.permission_status)
        permissionBtn = findViewById(R.id.permission_btn)
        serverUrlInput = findViewById(R.id.server_url_input)
        apiKeyInput = findViewById(R.id.api_key_input)
        syncBtn = findViewById(R.id.sync_btn)
        statusText = findViewById(R.id.status_text)

        val prefs = getSharedPreferences(SyncWorker.PREFS_NAME, Context.MODE_PRIVATE)
        serverUrlInput.setText(prefs.getString(SyncWorker.KEY_SERVER_URL, ""))
        apiKeyInput.setText(prefs.getString(SyncWorker.KEY_API_KEY, ""))
        prefs.getString(SyncWorker.KEY_LAST_SYNC, null)?.let {
            statusText.text = "Last sync: $it"
        }

        permissionBtn.setOnClickListener {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }

        syncBtn.setOnClickListener {
            val serverUrl = serverUrlInput.text.toString().trim().trimEnd('/')
            val apiKey = apiKeyInput.text.toString().trim()

            if (!serverUrl.startsWith("https://")) {
                statusText.text = "URL must start with https://"
                return@setOnClickListener
            }

            prefs.edit()
                .putString(SyncWorker.KEY_SERVER_URL, serverUrl)
                .putString(SyncWorker.KEY_API_KEY, apiKey)
                .apply()

            SyncWorker.scheduleHourlySync(this)

            if (!UsageCollector.hasUsagePermission(this)) {
                statusText.text = "Saved! Now grant Usage Access first."
                return@setOnClickListener
            }

            statusText.text = "Syncing..."
            syncBtn.isEnabled = false

            Thread {
                val logs = UsageCollector.collectTodayHourlyLogs(this)
                val res = ApiClient.uploadMobileLogs(serverUrl, apiKey, logs)
                val timeStr = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                val summary = "$timeStr — ${res.message}"

                prefs.edit().putString(SyncWorker.KEY_LAST_SYNC, summary).apply()

                runOnUiThread {
                    statusText.text = summary
                    syncBtn.isEnabled = true
                }
            }.start()
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = UsageCollector.hasUsagePermission(this)
        permissionStatus.text = if (granted) {
            "Usage Access: Granted"
        } else {
            "Usage Access: Not granted"
        }
        permissionBtn.text = if (granted) "Usage Access Settings" else "Grant Usage Access"
    }
}
